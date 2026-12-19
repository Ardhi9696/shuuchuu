package com.shuuchuu.app.domain.session

import com.shuuchuu.app.core.clock.ClockProvider
import com.shuuchuu.app.data.db.ShuuchuuDatabase
import com.shuuchuu.app.data.prefs.SessionPreferences
import com.shuuchuu.app.data.prefs.SessionPreferencesDataStore
import com.shuuchuu.app.domain.engine.ExpRankCalculator
import com.shuuchuu.app.domain.engine.RebootRecovery
import com.shuuchuu.app.domain.engine.ShuuchuuStateMachine
import com.shuuchuu.app.domain.engine.StreakCalculator
import com.shuuchuu.app.domain.engine.TimerEngine
import com.shuuchuu.app.domain.engine.TimerEvaluation
import com.shuuchuu.app.domain.engine.TransitionTrigger
import com.shuuchuu.app.domain.model.ActiveSessionState
import com.shuuchuu.app.domain.model.Preset
import com.shuuchuu.app.domain.model.ShuuchuuMode
import com.shuuchuu.app.domain.model.validatePrepareSleepMinutes
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/** Snapshot sesi aktif untuk UI; semua angka diturunkan dari anchor. */
data class SessionSnapshot(
    val state: ActiveSessionState,
    val presetName: String,
    val remainingMs: Long,
    val overtimeSec: Long,
    /** FOCUS menyentuh 00:00 dan menunggu pilihan overtime / istirahat. */
    val awaitingFocusDecision: Boolean,
    /** Transisi timer selesai menunggu confirm user. */
    val awaitingConfirm: Boolean = false,
    val pendingTransitionTo: ShuuchuuMode? = null,
    val confirmWaitSec: Long = 0L,
    /** REST selesai tapi REWARD menunggu Focus Mode OS dimatikan. */
    val awaitingRewardGate: Boolean = false,
    /** Sudah berapa detik menunggu gerbang Reward. */
    val rewardGateWaitSec: Long = 0L,
    val plannedPhaseMs: Long,
)

/** Hasil akhir satu blok (atau malam Prepare Sleep) untuk modal ringkasan. */
data class BlockResult(
    val presetName: String,
    val expEarned: Int,
    val streakBonusPct: Int,
    val streakDays: Int,
    val focusMinutes: Int,
    val completed: Boolean,
    val emergencyExit: Boolean,
    val cancelledEarly: Boolean,
    val prepareSleep: Boolean,
)

/** Hasil satu tick / aksi orkestrasi. */
sealed interface OrchestratorOutcome {
    /** Tidak ada sesi aktif. */
    data object Idle : OrchestratorOutcome

    /** Sesi berjalan (atau baru berpindah fase); [phaseChanged] untuk haptics. */
    data class Running(
        val snapshot: SessionSnapshot,
        val phaseChanged: Boolean = false,
        /** Perpindahan fase otomatis yang baru terjadi (untuk alarm). */
        val transition: PhaseTransition? = null,
    ) : OrchestratorOutcome

    /** Blok/malam selesai; UI menampilkan ringkasan lalu kembali STANDBY. */
    data class Finished(
        val result: BlockResult,
        val transition: PhaseTransition? = null,
    ) : OrchestratorOutcome
}

/**
 * Orkestrasi sesi nyata M2: menjalankan blok penuh
 * FOCUS → OFFLINE_REST → (siklus berikut) → REWARD → COOLDOWN → STANDBY
 * memakai TimerEngine + StateMachine, mencatat tiap fase ke
 * `session_logs`, dan mengakhiri blok dengan update `daily_summaries`,
 * EXP all-time/season, serta streak.
 *
 * Keputusan yang dicatat:
 * - Bonus streak yang diterapkan adalah bonus yang sudah terkumpul
 *   SEBELUM blok ini (streak kemarin/hari ini). Blok pertama user
 *   memberi EXP dasar persis contoh spec (280/480/830 pada streak 0);
 *   blok hari ini menaikkan streak untuk blok berikutnya.
 * - REWARD selesai lebih cepat lewat tombol resmi BUKAN bypass;
 *   bonus blok utuh tetap berlaku. Bypass hanya bila fase REWARD
 *   dilewati paksa (tidak ada jalurnya di M2).
 * - Emergency Exit di OFFLINE_REST/COOLDOWN mencatat fase itu
 *   was_clean = 1 dengan is_emergency_exit = 1, supaya bonus flat fase
 *   yang sudah dijalani ikut terhitung sebelum penalti 50% (TC-EE-05).
 *   Statistik jeda bersih tetap mengecualikan log emergency.
 * - Bila aplikasi mati melewati akhir fase, fase ditutup saat aplikasi
 *   dibuka lagi dan fase berikutnya beranchor dari saat itu (blok
 *   terjeda di antara fase). Penegakan latar belakang adalah M3.
 */
@Singleton
class SessionOrchestrator(
    private val database: ShuuchuuDatabase,
    private val preferencesStore: SessionPreferencesDataStore,
    private val clock: ClockProvider,
    private val zoneId: ZoneId,
    private val focusModeActive: () -> Boolean = { false },
    private val focusModeAvailable: () -> Boolean = { false },
) {
    @Inject
    constructor(
        database: ShuuchuuDatabase,
        preferencesStore: SessionPreferencesDataStore,
        clock: ClockProvider,
        focusModeGateDetector:
            com.shuuchuu.app.platform.detector.FocusModeGateDetector,
    ) : this(
        database, preferencesStore, clock, ZoneId.systemDefault(),
        focusModeActive = focusModeGateDetector::isFocusModeActive,
        focusModeAvailable = focusModeGateDetector::isFocusModeAvailable,
    )

    private val timerEngine = TimerEngine(clock)
    private val mutex = Mutex()
    private val queries get() = database.shuuchuuDatabaseQueries

    fun today(): LocalDate =
        Instant.ofEpochMilli(clock.currentTimeMillis()).atZone(zoneId).toLocalDate()

    suspend fun currentPreferences(): SessionPreferences =
        preferencesStore.preferences.first()

    /** Preset dari database (seed bawaan + kustom bila ada). */
    fun loadPresets(): List<Preset> =
        queries.getAllPresets().executeAsList().map { row ->
            Preset(
                id = row.id,
                name = row.name,
                focusMin = row.focus_min.toInt(),
                restMin = row.rest_min.toInt(),
                rewardMin = row.reward_min.toInt(),
                cooldownMin = row.cooldown_min.toInt(),
                cyclesPerBlock = row.cycles_per_block.toInt(),
                isBuiltIn = row.is_built_in == 1L,
                sortOrder = row.sort_order.toInt(),
            )
        }

    fun presetById(id: Long): Preset? =
        queries.getPresetById(id).executeAsOneOrNull()?.let { row ->
            Preset(
                id = row.id,
                name = row.name,
                focusMin = row.focus_min.toInt(),
                restMin = row.rest_min.toInt(),
                rewardMin = row.reward_min.toInt(),
                cooldownMin = row.cooldown_min.toInt(),
                cyclesPerBlock = row.cycles_per_block.toInt(),
                isBuiltIn = row.is_built_in == 1L,
                sortOrder = row.sort_order.toInt(),
            )
        }

    /** Ringkasan harian mentah untuk tab Statistik/Beranda; null bila kosong. */
    fun dailySummary(localDate: String) =
        queries.getDailySummary(localDate).executeAsOneOrNull()

    fun seasonArchives() = queries.getSeasonArchives().executeAsList()

    fun sessionLogsByDate(localDate: String) =
        queries.getSessionLogsByDate(localDate).executeAsList()

    /**
     * Cek rollover season 90 hari (BR-23) dan arsipkan bila perlu.
     * Dipanggil saat aplikasi dibuka dan sebelum blok dimulai.
     */
    suspend fun checkSeasonRollover(): Boolean = mutex.withLock {
        val prefs = currentPreferences()
        if (prefs.seasonStartDate.isEmpty()) return@withLock false
        val result = ExpRankCalculator.checkSeasonRollover(
            currentDateStr = today().toString(),
            seasonStartDateStr = prefs.seasonStartDate,
            currentSeasonId = prefs.currentSeasonId,
            seasonExp = prefs.seasonExp,
        )
        if (!result.shouldRollover) return@withLock false
        queries.insertSeasonArchive(
            seasonId = prefs.currentSeasonId.toLong(),
            title = "Season ${prefs.currentSeasonId}",
            startDate = prefs.seasonStartDate,
            endDate = today().toString(),
            totalExp = result.archivedTotalExp,
            peakRank = result.archivedPeakRank?.name ?: "WARRIOR",
            archivedAtMs = clock.currentTimeMillis(),
        )
        preferencesStore.startNewSeason(result.newSeasonId, result.newSeasonStartDate)
        true
    }

    /** Mulai blok preset dari STANDBY. Melempar bila sesi lain aktif. */
    suspend fun startBlock(preset: Preset): OrchestratorOutcome = mutex.withLock {
        preset.requireValid()
        val prefs = currentPreferences()
        check(prefs.activeMode == ShuuchuuMode.STANDBY) {
            "Sesi ${prefs.activeMode} masih aktif; selesaikan dulu sebelum mulai blok baru"
        }
        ShuuchuuStateMachine.requireTransition(
            ShuuchuuMode.STANDBY, ShuuchuuMode.FOCUS, TransitionTrigger.USER_START,
            cycleIndex = 1, cyclesPerBlock = preset.cyclesPerBlock,
        )
        val blockId = UUID.randomUUID().toString()
        preferencesStore.savePhase(
            mode = ShuuchuuMode.FOCUS,
            blockId = blockId,
            presetId = preset.id,
            cycleIndex = 1,
            anchors = timerEngine.createAnchors(preset.focusMin * 60L),
        )
        runningOutcome(phaseChanged = true)
    }

    /** Mulai kunci Prepare Sleep manual (durasi dari preferensi, BR-06). */
    suspend fun startPrepareSleep(durationMin: Int): OrchestratorOutcome = mutex.withLock {
        validatePrepareSleepMinutes(durationMin)?.let { throw IllegalArgumentException(it) }
        val prefs = currentPreferences()
        check(prefs.activeMode == ShuuchuuMode.STANDBY) {
            "Sesi ${prefs.activeMode} masih aktif; Prepare Sleep belum bisa dimulai"
        }
        ShuuchuuStateMachine.requireTransition(
            ShuuchuuMode.STANDBY, ShuuchuuMode.PREPARE_SLEEP,
            TransitionTrigger.PREPARE_SLEEP_DUE,
        )
        preferencesStore.savePhase(
            mode = ShuuchuuMode.PREPARE_SLEEP,
            blockId = "sleep-" + UUID.randomUUID().toString(),
            presetId = 0L,
            cycleIndex = 1,
            anchors = timerEngine.createAnchors(durationMin * 60L),
            sleepNightDate = today().toString(),
        )
        runningOutcome(phaseChanged = true)
    }

    /**
     * Mulai PREPARE_SLEEP terjadwal (M3, BR-04): durasi kunci dari
     * jadwal (mulai kunci sampai jam bangun, bisa berjam-jam, dibatasi
     * hard-timeout 10 jam BR-09), bukan batas manual 30–90 menit.
     * [nightDate] adalah sleep_night_date (BR-26).
     */
    suspend fun startScheduledPrepareSleep(
        durationSec: Long,
        nightDate: String,
    ): OrchestratorOutcome = mutex.withLock {
        val prefs = currentPreferences()
        check(prefs.activeMode == ShuuchuuMode.STANDBY) {
            "Sesi ${prefs.activeMode} masih aktif; Prepare Sleep terjadwal " +
                "masuk lewat enterPrepareSleep"
        }
        ShuuchuuStateMachine.requireTransition(
            ShuuchuuMode.STANDBY, ShuuchuuMode.PREPARE_SLEEP,
            TransitionTrigger.PREPARE_SLEEP_DUE,
        )
        saveSleepPhaseLocked(durationSec, nightDate)
        runningOutcome(phaseChanged = true)
    }

    /**
     * Jadwal tidur tiba (BR-04): dari STANDBY langsung kunci; dari
     * REWARD langsung pindah; dari FOCUS dipanggil setelah prompt
     * 1 menit / snooze habis. Blok berjalan diselesaikan parsial:
     * EXP fase yang sudah dijalani tetap dihitung, bonus blok utuh
     * tidak berlaku karena blok tidak tuntas.
     */
    suspend fun enterPrepareSleep(
        durationSec: Long,
        nightDate: String,
    ): OrchestratorOutcome = mutex.withLock {
        val prefs = currentPreferences()
        when (prefs.activeMode) {
            ShuuchuuMode.STANDBY -> {
                ShuuchuuStateMachine.requireTransition(
                    ShuuchuuMode.STANDBY, ShuuchuuMode.PREPARE_SLEEP,
                    TransitionTrigger.PREPARE_SLEEP_DUE,
                )
                saveSleepPhaseLocked(durationSec, nightDate)
                runningOutcome(phaseChanged = true)
            }
            ShuuchuuMode.FOCUS, ShuuchuuMode.REWARD -> {
                ShuuchuuStateMachine.requireTransition(
                    prefs.activeMode, ShuuchuuMode.PREPARE_SLEEP,
                    TransitionTrigger.PREPARE_SLEEP_DUE,
                )
                // Tutup fase + selesaikan blok parsial, lalu kunci tidur.
                finishCurrentPhaseLocked(
                    TransitionTrigger.PREPARE_SLEEP_DUE,
                    settlePartialBlock = true,
                )
                saveSleepPhaseLocked(durationSec, nightDate)
                runningOutcome(phaseChanged = true)
            }
            ShuuchuuMode.PREPARE_SLEEP -> runningOutcome()
            ShuuchuuMode.OFFLINE_REST, ShuuchuuMode.COOLDOWN -> {
                // Sedang jeda/transisi: jangan potong blok; pemanggil
                // (alarm) akan mengevaluasi lagi setelah blok selesai.
                runningOutcome()
            }
        }
    }

    private suspend fun saveSleepPhaseLocked(durationSec: Long, nightDate: String) {
        val cappedSec = durationSec.coerceIn(60L, TimerEngine.SLEEP_HARD_TIMEOUT_MS / 1_000L)
        preferencesStore.savePhase(
            mode = ShuuchuuMode.PREPARE_SLEEP,
            blockId = "sleep-" + UUID.randomUUID().toString(),
            presetId = 0L,
            cycleIndex = 1,
            anchors = timerEngine.createAnchors(cappedSec),
            sleepNightDate = nightDate,
        )
    }

    /** Tandai fase berjalan tidak bersih (mis. flip grace lewat, BR-15). */
    suspend fun markCurrentPhaseUnclean() {
        preferencesStore.setCurrentPhaseClean(false)
    }

    /** Aturan aplikasi dari DB untuk keputusan overlay/notifikasi. */
    fun appRules(): Map<String, com.shuuchuu.app.domain.oslogic.AppRuleFlags> =
        queries.getAppRules().executeAsList().associate { row ->
            row.package_name to com.shuuchuu.app.domain.oslogic.AppRuleFlags(
                blockedInFocus = row.is_blocked_in_focus == 1L,
                notifMuted = row.is_notif_muted == 1L,
                alwaysAllowed = row.is_always_allowed == 1L,
            )
        }

    /** Simpan satu aturan aplikasi (seeding whitelist sistem, M3). */
    fun upsertAppRule(
        packageName: String,
        blockedInFocus: Boolean,
        notifMuted: Boolean,
        alwaysAllowed: Boolean,
    ) {
        queries.upsertAppRule(
            packageName = packageName,
            isBlockedInFocus = if (blockedInFocus) 1L else 0L,
            isNotifMuted = if (notifMuted) 1L else 0L,
            isAlwaysAllowed = if (alwaysAllowed) 1L else 0L,
            updatedAtMs = clock.currentTimeMillis(),
        )
    }

    /**
     * Pulihkan sesi setelah process death / reboot (BR-10 versi M2,
     * tanpa receiver): anchor monotonic yang tereset (reboot) dipasang
     * ulang dari sisa wall-clock; fase yang sudah lewat ditutup.
     */
    suspend fun recover(): OrchestratorOutcome = mutex.withLock {
        val prefs = currentPreferences()
        if (prefs.activeMode == ShuuchuuMode.STANDBY) return@withLock OrchestratorOutcome.Idle
        val state = activeState(prefs)
        val rebooted = clock.elapsedRealtimeMs() < prefs.phaseStartElapsedMs
        if (rebooted) {
            when (val recovery = timerEngine.recoverAfterReboot(state)) {
                is RebootRecovery.Resume -> {
                    val nowElapsed = clock.elapsedRealtimeMs()
                    preferencesStore.updatePhaseElapsedAnchors(
                        startElapsedMs = nowElapsed,
                        endElapsedMs = nowElapsed + recovery.remainingMs,
                    )
                }
                is RebootRecovery.CloseAsRecovered -> {
                    // Fase berakhir saat perangkat mati: jangan pindah
                    // diam-diam; masuk menunggu confirm persisten.
                    setPendingForCurrentPhaseLocked(prefs)
                    return@withLock runningOutcome()
                }
                RebootRecovery.NoActiveSession -> return@withLock OrchestratorOutcome.Idle
            }
        }
        tickLocked()
    }

    /** Satu tick timer; dipanggil UI berkala selama sesi aktif. */
    suspend fun tick(): OrchestratorOutcome = mutex.withLock { tickLocked() }

    /**
     * Flip-to-Tick Disiplin Ketat: timer istirahat/transisi pause
     * selama HP belum telungkup. Akhir fase digeser, awal tetap
     * sehingga hard-timeout BR-09 30 menit tetap failsafe dan EXP
     * dari durasi terencana tidak bertambah.
     */
    suspend fun pausePhaseForFlip(deltaMs: Long): OrchestratorOutcome =
        mutex.withLock {
            val prefs = currentPreferences()
            if ((prefs.activeMode == ShuuchuuMode.OFFLINE_REST ||
                    prefs.activeMode == ShuuchuuMode.COOLDOWN) &&
                prefs.pendingTransitionTo == null
            ) {
                preferencesStore.shiftPhaseEndForFlipPause(deltaMs)
            }
            runningOutcome()
        }

    /** User memilih overtime saat FOCUS menyentuh 00:00 (BR-07). */
    suspend fun chooseOvertime(): OrchestratorOutcome = mutex.withLock {
        val prefs = currentPreferences()
        check(prefs.activeMode == ShuuchuuMode.FOCUS) { "Overtime hanya tersedia di FOCUS" }
        preferencesStore.setOvertime(true)
        runningOutcome()
    }

    /** User memilih Oke saat FOCUS selesai: masuk OFFLINE_REST. */
    suspend fun chooseRest(): OrchestratorOutcome = mutex.withLock {
        val prefs = currentPreferences()
        check(prefs.activeMode == ShuuchuuMode.FOCUS) { "Pilihan istirahat hanya di FOCUS" }
        finishCurrentPhaseLocked(TransitionTrigger.USER_FINISH_EARLY)
    }

    /** Confirm transisi yang menunggu; timer fase berikutnya baru mulai. */
    suspend fun confirmTransition(): OrchestratorOutcome = mutex.withLock {
        val prefs = currentPreferences()
        val to = prefs.pendingTransitionTo
            ?: throw IllegalStateException("Tidak ada transisi menunggu confirm")
        if (to == ShuuchuuMode.REWARD && RewardGatePolicy.decide(
                gateEnabled = prefs.focusModeGateEnabled,
                focusModeActive = focusModeActive(),
                focusModeAvailable = focusModeAvailable(),
            ) == RewardGateDecision.WAIT_FOCUS_OFF
        ) {
            return@withLock runningOutcome()
        }
        preferencesStore.clearPendingTransition()
        finishCurrentPhaseLocked(
            TransitionTrigger.PHASE_TIMER_FINISHED,
            suppressTransitionAlarm = true,
        )
    }

    private suspend fun setPendingForCurrentPhaseLocked(
        prefs: SessionPreferences,
    ): OrchestratorOutcome {
        val cycles = presetById(prefs.activePresetId)?.cyclesPerBlock ?: 1
        val to = when (prefs.activeMode) {
            ShuuchuuMode.COOLDOWN, ShuuchuuMode.PREPARE_SLEEP -> ShuuchuuMode.STANDBY
            else -> ShuuchuuStateMachine.nextModeAfterTimerFinished(
                prefs.activeMode, prefs.cycleIndex, cycles,
            ) ?: throw IllegalStateException(
                "Mode ${prefs.activeMode} tidak punya fase berikutnya",
            )
        }
        if (prefs.pendingTransitionTo != to) {
            preferencesStore.setPendingTransition(to, clock.currentTimeMillis())
        }
        return runningOutcome()
    }

    /**
     * Selesai lebih cepat:
     * - FOCUS ≥ 10 menit → lanjut OFFLINE_REST.
     * - FOCUS < 10 menit → batal, 0 EXP, kembali STANDBY (BR-08);
     *   UI wajib konfirmasi anti-guilt sebelum memanggil ini.
     * - REWARD → COOLDOWN (bukan bypass, bonus blok tetap berlaku).
     */
    suspend fun finishEarly(): OrchestratorOutcome = mutex.withLock {
        val prefs = currentPreferences()
        when (prefs.activeMode) {
            ShuuchuuMode.FOCUS -> {
                val actualSec = elapsedPhaseSec(prefs)
                if (actualSec < TimerEngine.MIN_FOCUS_SEC_FOR_EXP) {
                    finishCurrentPhaseLocked(
                        TransitionTrigger.USER_FINISH_EARLY,
                        cancelBlock = true,
                    )
                } else {
                    finishCurrentPhaseLocked(TransitionTrigger.USER_FINISH_EARLY)
                }
            }
            ShuuchuuMode.REWARD -> {
                val pending = prefs.pendingTransitionTo != null
                if (pending) preferencesStore.clearPendingTransition()
                finishCurrentPhaseLocked(
                    if (pending) TransitionTrigger.PHASE_TIMER_FINISHED
                    else TransitionTrigger.USER_FINISH_EARLY,
                    suppressTransitionAlarm = pending,
                )
            }
            else -> throw IllegalStateException(
                "Selesai lebih cepat tidak tersedia di mode ${prefs.activeMode}",
            )
        }
    }

    /** Emergency Exit valid (kode cocok diverifikasi UI, BR-16/BR-17). */
    suspend fun emergencyExit(): OrchestratorOutcome = mutex.withLock {
        val prefs = currentPreferences()
        check(prefs.activeMode.isLockMode) {
            "Emergency Exit hanya untuk mode kunci, bukan ${prefs.activeMode}"
        }
        finishCurrentPhaseLocked(TransitionTrigger.EMERGENCY_EXIT, emergency = true)
    }

    // -- Internal (semua dipanggil sambil memegang mutex) ---------------

    private suspend fun tickLocked(): OrchestratorOutcome {
        val prefs = currentPreferences()
        if (prefs.activeMode == ShuuchuuMode.STANDBY) return OrchestratorOutcome.Idle
        val state = activeState(prefs)
        // Menunggu confirm persisten: fase berikutnya belum jalan dan
        // tidak pindah diam-diam. Pengecualian keselamatan BR-09:
        // mode kunci yang melewati hard-timeout tetap failsafe.
        if (prefs.pendingTransitionTo != null) {
            val hardMs = timerEngine.hardTimeoutMs(prefs.activeMode)
            val elapsedMs = clock.elapsedRealtimeMs() - prefs.phaseStartElapsedMs
            if (hardMs != null && elapsedMs >= hardMs) {
                preferencesStore.clearPendingTransition()
                return finishCurrentPhaseLocked(
                    TransitionTrigger.HARD_TIMEOUT_FAILSAFE,
                    hardTimeout = true,
                )
            }
            return runningOutcome()
        }
        return when (timerEngine.evaluate(state)) {
            is TimerEvaluation.Running -> runningOutcome()
            is TimerEvaluation.OvertimeRunning -> runningOutcome()
            TimerEvaluation.OvertimeLimitReached ->
                setPendingForCurrentPhaseLocked(prefs)
            is TimerEvaluation.HardTimeoutFailsafe ->
                finishCurrentPhaseLocked(
                    TransitionTrigger.HARD_TIMEOUT_FAILSAFE,
                    hardTimeout = true,
                )
            TimerEvaluation.PhaseFinished ->
                // FOCUS 00:00 adalah pilihan Oke/Overtime, bukan pending
                // generik; fase lain menunggu confirm eksplisit.
                if (prefs.activeMode == ShuuchuuMode.FOCUS) {
                    runningOutcome()
                } else {
                    setPendingForCurrentPhaseLocked(prefs)
                }
        }
    }

    private fun activeState(prefs: SessionPreferences): ActiveSessionState {
        val cycles = presetById(prefs.activePresetId)?.cyclesPerBlock ?: 1
        return prefs.toActiveSessionState(cyclesPerBlock = cycles)
    }

    private suspend fun runningOutcome(
        phaseChanged: Boolean = false,
        transition: PhaseTransition? = null,
    ): OrchestratorOutcome {
        val prefs = currentPreferences()
        if (prefs.activeMode == ShuuchuuMode.STANDBY) return OrchestratorOutcome.Idle
        val state = activeState(prefs)
        val remaining = timerEngine.remainingMs(state)
        val overtime = timerEngine.overtimeSec(state)
        return OrchestratorOutcome.Running(
            snapshot = SessionSnapshot(
                state = state,
                presetName = presetById(prefs.activePresetId)?.name
                    ?: if (prefs.activeMode == ShuuchuuMode.PREPARE_SLEEP) {
                        "Prepare Sleep"
                    } else {
                        "Sesi Fokus"
                    },
                remainingMs = remaining,
                overtimeSec = overtime,
                awaitingFocusDecision =
                    prefs.activeMode == ShuuchuuMode.FOCUS &&
                        remaining == 0L && !prefs.isOvertime &&
                        prefs.pendingTransitionTo == null,
                awaitingConfirm = prefs.pendingTransitionTo != null,
                pendingTransitionTo = prefs.pendingTransitionTo,
                confirmWaitSec = if (prefs.pendingTransitionSinceEpochMs > 0L) {
                    ((clock.currentTimeMillis() -
                        prefs.pendingTransitionSinceEpochMs) / 1_000L)
                        .coerceAtLeast(0L)
                } else {
                    0L
                },
                awaitingRewardGate = prefs.activeMode ==
                    ShuuchuuMode.OFFLINE_REST &&
                    prefs.pendingTransitionTo == ShuuchuuMode.REWARD &&
                    remaining == 0L &&
                    RewardGatePolicy.decide(
                        gateEnabled = prefs.focusModeGateEnabled,
                        focusModeActive = focusModeActive(),
                        focusModeAvailable = focusModeAvailable(),
                    ) == RewardGateDecision.WAIT_FOCUS_OFF,
                rewardGateWaitSec = if (prefs.activeMode ==
                    ShuuchuuMode.OFFLINE_REST && remaining == 0L
                ) {
                    ((clock.currentTimeMillis() -
                        prefs.pendingTransitionSinceEpochMs) / 1_000L)
                        .coerceAtLeast(0L)
                } else {
                    0L
                },
                plannedPhaseMs = (prefs.phaseEndEpochMs -
                    prefs.phaseStartEpochMs - prefs.flipPausedMs)
                    .coerceAtLeast(0L),
            ),
            phaseChanged = phaseChanged,
            transition = transition,
        )
    }

    private fun elapsedPhaseSec(prefs: SessionPreferences): Long =
        ((clock.elapsedRealtimeMs() - prefs.phaseStartElapsedMs) / 1_000L)
            .coerceAtLeast(0L)

    /**
     * Tutup fase berjalan: catat log, lalu pindah fase / akhiri blok /
     * akhiri malam tidur sesuai pemicu.
     */
    private suspend fun finishCurrentPhaseLocked(
        trigger: TransitionTrigger,
        cancelBlock: Boolean = false,
        emergency: Boolean = false,
        hardTimeout: Boolean = false,
        settlePartialBlock: Boolean = false,
        suppressTransitionAlarm: Boolean = false,
    ): OrchestratorOutcome {
        val prefs = currentPreferences()
        val mode = prefs.activeMode
        check(mode != ShuuchuuMode.STANDBY) { "Tidak ada fase aktif untuk ditutup" }
        val preset = presetById(prefs.activePresetId)
        val cyclesPerBlock = preset?.cyclesPerBlock ?: 1
        val plannedSec = ((prefs.phaseEndEpochMs -
            prefs.phaseStartEpochMs - prefs.flipPausedMs) / 1_000L)
            .coerceAtLeast(0L)
        val elapsedSec = elapsedPhaseSec(prefs)
        val todayStr = today().toString()
        // TC-DT-03: pencatatan mengikuti tanggal MULAI fase, bukan
        // tanggal selesai — FOCUS 23:50→00:10 tetap milik hari mulai
        // dan summary harian tidak terduplikasi ke hari berikutnya.
        val phaseStartDateStr = if (prefs.phaseStartEpochMs > 0L) {
            Instant.ofEpochMilli(prefs.phaseStartEpochMs)
                .atZone(zoneId).toLocalDate().toString()
        } else {
            todayStr
        }

        val actualSec: Long = when {
            mode == ShuuchuuMode.FOCUS ->
                elapsedSec.coerceAtMost(plannedSec + TimerEngine.MAX_OVERTIME_SEC)
            trigger == TransitionTrigger.PHASE_TIMER_FINISHED -> plannedSec
            hardTimeout -> elapsedSec.coerceAtMost(
                (timerEngine.hardTimeoutMs(mode) ?: elapsedSec * 1_000L) / 1_000L,
            )
            else -> elapsedSec.coerceAtMost(plannedSec)
        }
        val overtimeSec: Long = if (mode == ShuuchuuMode.FOCUS) {
            (actualSec - plannedSec).coerceIn(0L, TimerEngine.MAX_OVERTIME_SEC)
        } else {
            0L
        }

        val wasClean: Boolean = when {
            mode == ShuuchuuMode.FOCUS ->
                actualSec >= TimerEngine.MIN_FOCUS_SEC_FOR_EXP && prefs.currentPhaseClean
            mode == ShuuchuuMode.PREPARE_SLEEP ->
                !emergency && !hardTimeout && prefs.currentPhaseClean
            emergency -> true // bonus flat fase yang dijalani ikut dihitung (TC-EE-05)
            hardTimeout -> false
            else -> prefs.currentPhaseClean
        }

        val earnedExp: Int = when (mode) {
            ShuuchuuMode.FOCUS -> ExpRankCalculator.calcFocusExp(
                focusMinutesTodayBefore = focusMinutesCountedToday(prefs, phaseStartDateStr),
                sessionMinutesWithOvertimeCap = (actualSec / 60L).toInt(),
            )
            ShuuchuuMode.OFFLINE_REST ->
                if (wasClean) ExpRankCalculator.CLEAN_REST_EXP else 0
            ShuuchuuMode.COOLDOWN ->
                if (wasClean) ExpRankCalculator.CLEAN_COOLDOWN_EXP else 0
            ShuuchuuMode.REWARD -> 0
            ShuuchuuMode.PREPARE_SLEEP -> ExpRankCalculator.calcPrepareSleepExp(
                wasClean = wasClean,
                alreadyAwardedTonight = prefs.sleepNightDate.isNotEmpty() &&
                    queries.hasCleanSleepNight(prefs.sleepNightDate).executeAsOne() > 0L,
                isEmergencyExit = emergency,
            )
            ShuuchuuMode.STANDBY -> 0
        }

        queries.insertSessionLog(
            blockId = prefs.activeBlockId,
            presetId = prefs.activePresetId.takeIf { it != 0L },
            cycleIndex = prefs.cycleIndex.toLong(),
            localDate = if (mode == ShuuchuuMode.PREPARE_SLEEP &&
                prefs.sleepNightDate.isNotEmpty()
            ) {
                // TC-DT-02: malam tidur diatribusikan utuh ke tanggal
                // awal malam (sleep_night_date), lintas tengah malam.
                prefs.sleepNightDate
            } else {
                phaseStartDateStr
            },
            sleepNightDate = prefs.sleepNightDate.ifEmpty { null },
            mode = mode.name,
            plannedSec = plannedSec,
            actualSec = actualSec,
            overtimeSec = overtimeSec,
            wasClean = if (wasClean) 1L else 0L,
            isEmergencyExit = if (emergency) 1L else 0L,
            isRewardBypassed = 0L,
            blockedNotifCount = prefs.blockedNotifCounter.toLong(),
            earnedExp = earnedExp.toLong(),
            startedAtMs = prefs.phaseStartEpochMs,
            endedAtMs = clock.currentTimeMillis(),
        )

        fun transitionTo(to: ShuuchuuMode): PhaseTransition? =
            if (suppressTransitionAlarm) {
                null
            } else {
                PhaseTransition(
                    from = mode,
                    to = to,
                    trigger = trigger,
                    blockId = prefs.activeBlockId,
                    phaseStartEpochMs = prefs.phaseStartEpochMs,
                )
            }

        // Akhir blok / malam.
        if (mode == ShuuchuuMode.PREPARE_SLEEP) {
            return finishSleepLocked(
                prefs, earnedExp, wasClean, emergency,
                transition = transitionTo(ShuuchuuMode.STANDBY),
            )
        }
        if (cancelBlock || emergency || hardTimeout || settlePartialBlock) {
            return finishBlockLocked(
                prefs = prefs,
                presetName = preset?.name ?: "Sesi Fokus",
                completed = false,
                emergency = emergency,
                cancelledEarly = cancelBlock,
                todayStr = phaseStartDateStr,
                // Blok terpotong jadwal tidur: EXP fase tetap dihitung,
                // bonus blok utuh tidak (blok tidak tuntas).
                suppressWholeBlockBonus = settlePartialBlock,
                transition = transitionTo(ShuuchuuMode.STANDBY),
            )
        }
        if (mode == ShuuchuuMode.COOLDOWN) {
            return finishBlockLocked(
                prefs = prefs,
                presetName = preset?.name ?: "Sesi Fokus",
                completed = true,
                emergency = false,
                cancelledEarly = false,
                todayStr = phaseStartDateStr,
                transition = transitionTo(ShuuchuuMode.STANDBY),
            )
        }

        // Pindah fase berikutnya.
        val nextMode = ShuuchuuStateMachine.nextModeAfterTimerFinished(
            mode, prefs.cycleIndex, cyclesPerBlock,
        ) ?: throw IllegalStateException("Mode $mode tidak punya fase berikutnya")
        ShuuchuuStateMachine.requireTransition(
            mode, nextMode, trigger,
            cycleIndex = prefs.cycleIndex, cyclesPerBlock = cyclesPerBlock,
        )
        val nextCycle = if (mode == ShuuchuuMode.OFFLINE_REST &&
            nextMode == ShuuchuuMode.FOCUS
        ) {
            prefs.cycleIndex + 1
        } else {
            prefs.cycleIndex
        }
        val nextDurationSec = phaseDurationSec(nextMode, preset)
        preferencesStore.savePhase(
            mode = nextMode,
            blockId = prefs.activeBlockId,
            presetId = prefs.activePresetId,
            cycleIndex = nextCycle,
            anchors = timerEngine.createAnchors(nextDurationSec),
            sleepNightDate = prefs.sleepNightDate,
        )
        return runningOutcome(phaseChanged = true, transition = transitionTo(nextMode))
    }

    private fun phaseDurationSec(mode: ShuuchuuMode, preset: Preset?): Long {
        val p = preset ?: throw IllegalStateException(
            "Preset sesi aktif tidak ditemukan; fase $mode tidak bisa dilanjutkan",
        )
        return when (mode) {
            ShuuchuuMode.FOCUS -> p.focusMin * 60L
            ShuuchuuMode.OFFLINE_REST -> p.restMin * 60L
            ShuuchuuMode.REWARD -> p.rewardMin * 60L
            ShuuchuuMode.COOLDOWN -> p.cooldownMin * 60L
            else -> throw IllegalStateException("Durasi fase $mode bukan bagian preset")
        }
    }

    /** Menit fokus yang sudah terhitung hari ini (summary + blok berjalan). */
    private fun focusMinutesCountedToday(
        prefs: SessionPreferences,
        todayStr: String,
    ): Int {
        val summaryMin = dailySummary(todayStr)?.focus_min?.toInt() ?: 0
        val blockFocusMin = queries.getSessionLogsByBlock(prefs.activeBlockId)
            .executeAsList()
            .filter { it.mode == ShuuchuuMode.FOCUS.name && it.actual_sec >= 600L }
            .sumOf { (it.actual_sec / 60L).toInt() }
        return summaryMin + blockFocusMin
    }

    private suspend fun finishBlockLocked(
        prefs: SessionPreferences,
        presetName: String,
        completed: Boolean,
        emergency: Boolean,
        cancelledEarly: Boolean,
        todayStr: String,
        suppressWholeBlockBonus: Boolean = false,
        transition: PhaseTransition? = null,
    ): OrchestratorOutcome {
        val logs = queries.getSessionLogsByBlock(prefs.activeBlockId).executeAsList()
        // TC-DT-03: summary/streak blok milik tanggal fase pertama
        // blok dimulai, walau fase terakhir selesai lewat tengah malam.
        val blockDateStr = logs.minOfOrNull { it.local_date } ?: todayStr
        val records = logs.map { log ->
            ExpRankCalculator.PhaseRecord(
                mode = ShuuchuuMode.fromStoredName(log.mode),
                wasClean = log.was_clean == 1L,
                // Kontrak calculator: flat rest/cooldown ditambahkannya
                // sendiri, jadi earnedExp fase itu diteruskan sebagai 0.
                earnedExp = if (log.mode == ShuuchuuMode.FOCUS.name) {
                    log.earned_exp.toInt()
                } else {
                    0
                },
            )
        }
        val streakBonusPct = appliedStreakBonusPct(prefs, blockDateStr)
        val expEarned = if (cancelledEarly) {
            0
        } else {
            ExpRankCalculator.calcBlockCompletionExp(
                blockLogs = records,
                isEmergencyExit = emergency,
                isRewardBypassed = suppressWholeBlockBonus ||
                    logs.any { it.is_reward_bypassed == 1L },
                streakBonusPct = streakBonusPct,
            )
        }
        val focusMinutes = logs
            .filter { it.mode == ShuuchuuMode.FOCUS.name && it.actual_sec >= 600L }
            .sumOf { (it.actual_sec / 60L).toInt() }
        val cleanRests = logs.count {
            it.mode == ShuuchuuMode.OFFLINE_REST.name &&
                it.was_clean == 1L && it.is_emergency_exit == 0L
        }
        val totalRests = logs.count { it.mode == ShuuchuuMode.OFFLINE_REST.name }

        val existing = dailySummary(blockDateStr)
        val newFocusMin = (existing?.focus_min?.toInt() ?: 0) + focusMinutes
        queries.upsertDailySummary(
            localDate = blockDateStr,
            focusMin = newFocusMin.toLong(),
            cleanRestCount = (existing?.clean_rest_count ?: 0L) + cleanRests,
            totalRestCount = (existing?.total_rest_count ?: 0L) + totalRests,
            completedBlocks = (existing?.completed_blocks ?: 0L) +
                if (completed) 1L else 0L,
            sleepLockClean = existing?.sleep_lock_clean ?: 0L,
            emergencyUnlocks = (existing?.emergency_unlocks ?: 0L) +
                if (emergency) 1L else 0L,
            blockedNotifTotal = (existing?.blocked_notif_total ?: 0L) +
                prefs.blockedNotifCounter,
            earnedExp = (existing?.earned_exp ?: 0L) + expEarned,
            streakBonusPct = streakBonusPct.toLong(),
            standbyScreenMs = existing?.standby_screen_ms ?: 0L,
        )

        val streak = StreakCalculator.evaluate(
            currentStreak = prefs.currentStreak,
            lastActiveDateStr = prefs.lastActiveDate,
            todayDateStr = blockDateStr,
            blockCompletedToday = completed ||
                (existing?.completed_blocks ?: 0L) > 0L,
            totalFocusMinToday = newFocusMin,
        )
        preferencesStore.updateGamification(
            allTimeExp = prefs.allTimeExp + expEarned,
            seasonExp = prefs.seasonExp + expEarned,
            currentStreak = streak.streak,
            bestStreak = maxOf(prefs.bestStreak, streak.streak),
            lastActiveDate = if (streak.activeToday) blockDateStr else prefs.lastActiveDate,
        )
        preferencesStore.clearActiveSession()
        return OrchestratorOutcome.Finished(
            BlockResult(
                presetName = presetName,
                expEarned = expEarned,
                streakBonusPct = streakBonusPct,
                streakDays = streak.streak,
                focusMinutes = focusMinutes,
                completed = completed,
                emergencyExit = emergency,
                cancelledEarly = cancelledEarly,
                prepareSleep = false,
            ),
            transition = transition,
        )
    }

    private suspend fun finishSleepLocked(
        prefs: SessionPreferences,
        earnedExp: Int,
        wasClean: Boolean,
        emergency: Boolean,
        transition: PhaseTransition? = null,
    ): OrchestratorOutcome {
        val nightDate = prefs.sleepNightDate.ifEmpty { today().toString() }
        val existing = dailySummary(nightDate)
        queries.upsertDailySummary(
            localDate = nightDate,
            focusMin = existing?.focus_min ?: 0L,
            cleanRestCount = existing?.clean_rest_count ?: 0L,
            totalRestCount = existing?.total_rest_count ?: 0L,
            completedBlocks = existing?.completed_blocks ?: 0L,
            sleepLockClean = if (wasClean && !emergency) {
                1L
            } else {
                existing?.sleep_lock_clean ?: 0L
            },
            emergencyUnlocks = (existing?.emergency_unlocks ?: 0L) +
                if (emergency) 1L else 0L,
            blockedNotifTotal = (existing?.blocked_notif_total ?: 0L) +
                prefs.blockedNotifCounter,
            earnedExp = (existing?.earned_exp ?: 0L) + earnedExp,
            streakBonusPct = existing?.streak_bonus_pct ?: 0L,
            standbyScreenMs = existing?.standby_screen_ms ?: 0L,
        )
        preferencesStore.updateGamification(
            allTimeExp = prefs.allTimeExp + earnedExp,
            seasonExp = prefs.seasonExp + earnedExp,
            currentStreak = prefs.currentStreak,
            bestStreak = prefs.bestStreak,
            lastActiveDate = prefs.lastActiveDate,
        )
        preferencesStore.clearActiveSession()
        return OrchestratorOutcome.Finished(
            BlockResult(
                presetName = "Prepare Sleep",
                expEarned = earnedExp,
                streakBonusPct = 0,
                streakDays = prefs.currentStreak,
                focusMinutes = 0,
                completed = wasClean && !emergency,
                emergencyExit = emergency,
                cancelledEarly = false,
                prepareSleep = true,
            ),
            transition = transition,
        )
    }

    /**
     * Bonus streak yang sudah terkumpul sebelum blok ini: berlaku bila
     * hari aktif terakhir adalah kemarin atau hari ini (BR-21).
     */
    private fun appliedStreakBonusPct(prefs: SessionPreferences, todayStr: String): Int {
        if (prefs.lastActiveDate.isEmpty() || prefs.currentStreak <= 0) return 0
        val last = runCatching { LocalDate.parse(prefs.lastActiveDate) }.getOrNull()
            ?: return 0
        val today = LocalDate.parse(todayStr)
        return if (last == today || last == today.minusDays(1)) {
            StreakCalculator.bonusPctForStreak(prefs.currentStreak)
        } else {
            0
        }
    }
}
