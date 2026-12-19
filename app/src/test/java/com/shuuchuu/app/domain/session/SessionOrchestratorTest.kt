package com.shuuchuu.app.domain.session

import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import app.cash.sqldelight.driver.jdbc.sqlite.JdbcSqliteDriver
import com.shuuchuu.app.data.db.ShuuchuuDatabase
import com.shuuchuu.app.data.prefs.SessionPreferencesDataStore
import com.shuuchuu.app.domain.engine.FakeClockProvider
import com.shuuchuu.app.domain.model.Preset
import com.shuuchuu.app.domain.model.ShuuchuuMode
import java.io.File
import java.time.Instant
import java.time.ZoneId
import java.util.UUID
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/**
 * Test orkestrasi sesi M2 lewat jalur nyata: SQLDelight in-memory +
 * DataStore file sementara + jam palsu. Memvalidasi EXP blok penuh,
 * urutan fase, batal <10 menit, emergency exit, overtime cap,
 * pemulihan anchor, season rollover, dan Prepare Sleep.
 */
class SessionOrchestratorTest {

    private lateinit var driver: JdbcSqliteDriver
    private lateinit var database: ShuuchuuDatabase
    private lateinit var dataStoreScope: CoroutineScope
    private lateinit var preferencesStore: SessionPreferencesDataStore
    private lateinit var clock: FakeClockProvider
    private lateinit var orchestrator: SessionOrchestrator

    private val queries get() = database.shuuchuuDatabaseQueries

    @Before
    fun setUp() {
        driver = JdbcSqliteDriver(JdbcSqliteDriver.IN_MEMORY)
        ShuuchuuDatabase.Schema.create(driver)
        database = ShuuchuuDatabase(driver)
        dataStoreScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        val file = File(
            System.getProperty("java.io.tmpdir"),
            "shuuchuu-test-" + UUID.randomUUID() + ".preferences_pb",
        )
        preferencesStore = SessionPreferencesDataStore(
            PreferenceDataStoreFactory.create(
                scope = dataStoreScope,
                produceFile = { file },
            ),
        )
        clock = FakeClockProvider(
            elapsedMs = 1_000_000L,
            epochMs = Instant.parse("2026-12-18T08:00:00Z").toEpochMilli(),
        )
        orchestrator = SessionOrchestrator(
            database = database,
            preferencesStore = preferencesStore,
            clock = clock,
            zoneId = ZoneId.of("UTC"),
        )
    }

    @After
    fun tearDown() {
        dataStoreScope.cancel()
        driver.close()
    }

    private fun preset(name: String): Preset =
        orchestrator.loadPresets().first { it.name == name }

    /**
     * Jalankan blok sampai selesai dengan memajukan jam palsu per fase.
     * FOCUS yang menyentuh 00:00 menunggu keputusan; helper memilih
     * masuk jeda (tanpa overtime).
     */
    private suspend fun runBlockToCompletion(
        start: OrchestratorOutcome,
    ): Pair<BlockResult, List<ShuuchuuMode>> {
        var outcome = start
        val visited = mutableListOf<ShuuchuuMode>()
        repeat(30) {
            when (val current = outcome) {
                is OrchestratorOutcome.Finished -> return current.result to visited
                is OrchestratorOutcome.Running -> {
                    val snapshot = current.snapshot
                    if (visited.lastOrNull() != snapshot.state.mode) {
                        visited += snapshot.state.mode
                    }
                    outcome = when {
                        snapshot.awaitingFocusDecision ->
                            orchestrator.finishEarly()
                        snapshot.awaitingConfirm ->
                            orchestrator.confirmTransition()
                        else -> {
                            clock.advanceBy(snapshot.remainingMs)
                            orchestrator.tick()
                        }
                    }
                }
                OrchestratorOutcome.Idle ->
                    throw AssertionError("Blok berhenti di Idle sebelum selesai")
            }
        }
        throw AssertionError("Blok tidak selesai dalam 30 langkah: $visited")
    }

    @Test
    fun blokPenuhTigaPresetExpPersisSpec() = runBlocking {
        val expected = mapOf("Anti-Mager" to 280, "Harian" to 480, "Blok" to 830)
        for ((name, exp) in expected) {
            // Database & preferensi segar per preset agar streak 0.
            setUp()
            val (result, visited) = runBlockToCompletion(
                orchestrator.startBlock(preset(name)),
            )
            assertEquals("EXP $name", exp, result.expEarned)
            assertTrue(result.completed)
            assertEquals(0, result.streakBonusPct)
            val prefs = orchestrator.currentPreferences()
            assertEquals(exp.toLong(), prefs.allTimeExp)
            assertEquals(exp.toLong(), prefs.seasonExp)
            assertEquals(ShuuchuuMode.STANDBY, prefs.activeMode)
            assertEquals(1, prefs.currentStreak)
            val summary = orchestrator.dailySummary("2026-12-18")
            assertEquals(exp.toLong(), summary?.earned_exp)
            assertEquals(1L, summary?.completed_blocks)
            if (name == "Blok") {
                assertEquals(
                    listOf(
                        ShuuchuuMode.FOCUS, ShuuchuuMode.OFFLINE_REST,
                        ShuuchuuMode.FOCUS, ShuuchuuMode.OFFLINE_REST,
                        ShuuchuuMode.REWARD, ShuuchuuMode.COOLDOWN,
                    ),
                    visited,
                )
                assertEquals(60, result.focusMinutes)
            } else {
                assertEquals(
                    listOf(
                        ShuuchuuMode.FOCUS, ShuuchuuMode.OFFLINE_REST,
                        ShuuchuuMode.REWARD, ShuuchuuMode.COOLDOWN,
                    ),
                    visited,
                )
            }
            tearDown()
        }
    }

    @Test
    fun batalFocusDiBawahSepuluhMenitNolExp() = runBlocking {
        orchestrator.startBlock(preset("Harian"))
        clock.advanceBy(9 * 60_000L)
        val outcome = orchestrator.finishEarly()
        val result = (outcome as OrchestratorOutcome.Finished).result
        assertTrue(result.cancelledEarly)
        assertEquals(0, result.expEarned)
        assertEquals(0L, orchestrator.currentPreferences().allTimeExp)
        assertEquals(
            ShuuchuuMode.STANDBY,
            orchestrator.currentPreferences().activeMode,
        )
        val logs = queries.getSessionLogsByDate("2026-12-18").executeAsList()
        assertEquals(1, logs.size)
        assertEquals(0L, logs[0].was_clean)
        assertEquals(0L, logs[0].earned_exp)
    }

    @Test
    fun emergencyDiCooldownHarianDuaRatusEmpatPuluh() = runBlocking {
        // TC-EE-05: Harian (480) emergency saat COOLDOWN -> 240 EXP.
        var outcome = orchestrator.startBlock(preset("Harian"))
        // FOCUS 30 -> keputusan -> REST 5 -> REWARD 10 -> COOLDOWN.
        clock.advanceBy(30 * 60_000L)
        orchestrator.tick()
        outcome = orchestrator.finishEarly()
        clock.advanceBy(5 * 60_000L)
        outcome = orchestrator.tick()
        outcome = orchestrator.confirmTransition()
        clock.advanceBy(10 * 60_000L)
        val waitingCooldown = orchestrator.tick() as OrchestratorOutcome.Running
        assertTrue(waitingCooldown.snapshot.awaitingConfirm)
        outcome = orchestrator.confirmTransition()
        val running = outcome as OrchestratorOutcome.Running
        assertEquals(ShuuchuuMode.COOLDOWN, running.snapshot.state.mode)
        clock.advanceBy(60_000L)
        val finished = orchestrator.emergencyExit() as OrchestratorOutcome.Finished
        assertEquals(240, finished.result.expEarned)
        assertTrue(finished.result.emergencyExit)
        val summary = orchestrator.dailySummary("2026-12-18")
        assertEquals(1L, summary?.emergency_unlocks)
        assertEquals(240L, summary?.earned_exp)
        assertEquals(0L, summary?.completed_blocks)
    }

    @Test
    fun emergencyDiRestAntiMagerTujuhPuluhLima() = runBlocking {
        orchestrator.startBlock(preset("Anti-Mager"))
        clock.advanceBy(10 * 60_000L)
        orchestrator.tick()
        orchestrator.finishEarly() // masuk OFFLINE_REST
        clock.advanceBy(60_000L)
        val finished = orchestrator.emergencyExit() as OrchestratorOutcome.Finished
        // (100 fokus + 50 jeda) / 2, tanpa bonus blok karena belum utuh.
        assertEquals(75, finished.result.expEarned)
    }

    @Test
    fun overtimeCapTigaPuluhMenitPaksaIstirahat() = runBlocking {
        orchestrator.startBlock(preset("Anti-Mager"))
        clock.advanceBy(10 * 60_000L)
        val awaiting = orchestrator.tick() as OrchestratorOutcome.Running
        assertTrue(awaiting.snapshot.awaitingFocusDecision)
        orchestrator.chooseOvertime()
        clock.advanceBy(31 * 60_000L)
        val waiting = orchestrator.tick() as OrchestratorOutcome.Running
        assertEquals(ShuuchuuMode.FOCUS, waiting.snapshot.state.mode)
        assertTrue(waiting.snapshot.awaitingConfirm)
        val after = orchestrator.confirmTransition() as OrchestratorOutcome.Running
        assertEquals(ShuuchuuMode.OFFLINE_REST, after.snapshot.state.mode)
        val focusLog = queries.getSessionLogsByDate("2026-12-18")
            .executeAsList().first { it.mode == "FOCUS" }
        assertEquals(1_800L, focusLog.overtime_sec)
        assertEquals(2_400L, focusLog.actual_sec)
        // 40 menit fokus x 10 EXP.
        assertEquals(400L, focusLog.earned_exp)
    }

    @Test
    fun keputusanFokusTidakPindahOtomatis() = runBlocking {
        orchestrator.startBlock(preset("Anti-Mager"))
        clock.advanceBy(10 * 60_000L)
        val awaiting = orchestrator.tick() as OrchestratorOutcome.Running
        assertTrue(awaiting.snapshot.awaitingFocusDecision)
        clock.advanceBy(5 * 60_000L)
        val still = orchestrator.tick() as OrchestratorOutcome.Running
        assertEquals(ShuuchuuMode.FOCUS, still.snapshot.state.mode)
        assertTrue(still.snapshot.awaitingFocusDecision)
        val after = orchestrator.chooseRest() as OrchestratorOutcome.Running
        assertEquals(ShuuchuuMode.OFFLINE_REST, after.snapshot.state.mode)
        val focusLog = queries.getSessionLogsByDate("2026-12-18")
            .executeAsList().first { it.mode == "FOCUS" }
        assertEquals(150L, focusLog.earned_exp)
    }

    @Test
    fun rewardMenungguConfirmDanPulihSetelahProcessDeath() = runBlocking {
        orchestrator.startBlock(preset("Anti-Mager"))
        clock.advanceBy(10 * 60_000L); orchestrator.tick(); orchestrator.chooseRest()
        clock.advanceBy(3 * 60_000L)
        val waitingReward = orchestrator.tick() as OrchestratorOutcome.Running
        assertTrue(waitingReward.snapshot.awaitingConfirm)
        assertEquals(ShuuchuuMode.REWARD, waitingReward.snapshot.pendingTransitionTo)
        orchestrator.confirmTransition()
        clock.advanceBy(5 * 60_000L)
        val waiting = orchestrator.tick() as OrchestratorOutcome.Running
        assertEquals(ShuuchuuMode.REWARD, waiting.snapshot.state.mode)
        assertTrue(waiting.snapshot.awaitingConfirm)
        assertEquals(ShuuchuuMode.COOLDOWN, waiting.snapshot.pendingTransitionTo)
        clock.advanceBy(10 * 60_000L)
        val revived = SessionOrchestrator(
            database, preferencesStore, clock, ZoneId.of("UTC"),
        )
        val recovered = revived.recover() as OrchestratorOutcome.Running
        assertTrue(recovered.snapshot.awaitingConfirm)
        assertEquals(600L, recovered.snapshot.confirmWaitSec)
        val cooldown = revived.confirmTransition() as OrchestratorOutcome.Running
        assertEquals(ShuuchuuMode.COOLDOWN, cooldown.snapshot.state.mode)
        assertEquals(2L * 60_000L, cooldown.snapshot.remainingMs)
    }

    @Test
    fun pilihOkeIstirahatDanOvertimeSebelumJendelaHabis() = runBlocking {
        orchestrator.startBlock(preset("Anti-Mager"))
        clock.advanceBy(10 * 60_000L)
        orchestrator.tick()
        val rest = orchestrator.chooseRest() as OrchestratorOutcome.Running
        assertEquals(ShuuchuuMode.OFFLINE_REST, rest.snapshot.state.mode)

        setUp()
        orchestrator.startBlock(preset("Anti-Mager"))
        clock.advanceBy(10 * 60_000L)
        orchestrator.tick()
        clock.advanceBy(30_000L)
        orchestrator.chooseOvertime()
        // Lewat jendela keputusan pun overtime tetap jalan.
        clock.advanceBy(120_000L)
        val overtime = orchestrator.tick() as OrchestratorOutcome.Running
        assertEquals(ShuuchuuMode.FOCUS, overtime.snapshot.state.mode)
        assertFalse(overtime.snapshot.awaitingFocusDecision)
        assertEquals(150L, overtime.snapshot.overtimeSec)
    }

    @Test
    fun gerbangRewardMenungguFocusMatiLaluMulaiOtomatis() = runBlocking {
        var focusActive = true
        val gated = SessionOrchestrator(
            database, preferencesStore, clock, ZoneId.of("UTC"),
            focusModeActive = { focusActive },
            focusModeAvailable = { true },
        )
        preferencesStore.setFocusModeGateEnabled(true)
        gated.startBlock(preset("Anti-Mager"))
        clock.advanceBy(10 * 60_000L)
        gated.tick()
        gated.chooseRest()
        clock.advanceBy(3 * 60_000L)
        // REST selesai tapi Focus masih ON: REWARD belum mulai.
        val waiting = gated.tick() as OrchestratorOutcome.Running
        assertEquals(ShuuchuuMode.OFFLINE_REST, waiting.snapshot.state.mode)
        assertTrue(waiting.snapshot.awaitingRewardGate)
        clock.advanceBy(45_000L)
        val still = gated.tick() as OrchestratorOutcome.Running
        assertTrue(still.snapshot.awaitingRewardGate)
        assertEquals(45L, still.snapshot.rewardGateWaitSec)
        // Confirm saat Focus masih ON tidak memulai Reward.
        val blocked = gated.confirmTransition() as OrchestratorOutcome.Running
        assertEquals(ShuuchuuMode.OFFLINE_REST, blocked.snapshot.state.mode)
        assertTrue(blocked.snapshot.awaitingRewardGate)
        // Focus dimatikan: tetap perlu confirm, baru REWARD mulai.
        focusActive = false
        val ready = gated.tick() as OrchestratorOutcome.Running
        assertEquals(ShuuchuuMode.OFFLINE_REST, ready.snapshot.state.mode)
        assertFalse(ready.snapshot.awaitingRewardGate)
        val reward = gated.confirmTransition() as OrchestratorOutcome.Running
        assertEquals(ShuuchuuMode.REWARD, reward.snapshot.state.mode)
        // REWARD selesai: menunggu confirm, COOLDOWN belum jalan.
        clock.advanceBy(5 * 60_000L)
        val waitingCooldown = gated.tick() as OrchestratorOutcome.Running
        assertEquals(ShuuchuuMode.REWARD, waitingCooldown.snapshot.state.mode)
        assertTrue(waitingCooldown.snapshot.awaitingConfirm)
        val cooldown = gated.confirmTransition() as OrchestratorOutcome.Running
        assertEquals(ShuuchuuMode.COOLDOWN, cooldown.snapshot.state.mode)
    }

    @Test
    fun pemulihanAnchorSetelahProcessDeathDanReboot() = runBlocking {
        orchestrator.startBlock(preset("Harian"))
        clock.advanceBy(10 * 60_000L)
        // Orkestrator baru (process baru) membaca anchor yang sama.
        val revived = SessionOrchestrator(
            database, preferencesStore, clock, ZoneId.of("UTC"),
        )
        val recovered = revived.recover() as OrchestratorOutcome.Running
        assertEquals(ShuuchuuMode.FOCUS, recovered.snapshot.state.mode)
        assertEquals(20 * 60_000L, recovered.snapshot.remainingMs)

        // Reboot: monotonic tereset, wall-clock maju 5 menit lagi.
        clock.elapsedMs = 5_000L
        clock.epochMs += 5 * 60_000L
        val afterReboot = revived.recover() as OrchestratorOutcome.Running
        assertEquals(15 * 60_000L, afterReboot.snapshot.remainingMs)
        clock.advanceBy(15 * 60_000L)
        val awaiting = revived.tick() as OrchestratorOutcome.Running
        assertTrue(awaiting.snapshot.awaitingFocusDecision)
    }

    @Test
    fun bonusStreakTerkumpulDiterapkanPadaBlokBerikutnya() = runBlocking {
        preferencesStore.updateGamification(
            allTimeExp = 0L,
            seasonExp = 0L,
            currentStreak = 4,
            bestStreak = 4,
            lastActiveDate = "2026-12-17",
        )
        val (result, _) = runBlockToCompletion(
            orchestrator.startBlock(preset("Anti-Mager")),
        )
        // Bonus terkumpul 4 hari = +20%: 280 x 1,2 = 336; streak naik ke 5.
        assertEquals(20, result.streakBonusPct)
        assertEquals(336, result.expEarned)
        assertEquals(5, result.streakDays)
    }

    @Test
    fun capExpFocusHarianTigaRatusEnamPuluhMenit() = runBlocking {
        queries.upsertDailySummary(
            localDate = "2026-12-18",
            focusMin = 350L,
            cleanRestCount = 0L,
            totalRestCount = 0L,
            completedBlocks = 0L,
            sleepLockClean = 0L,
            emergencyUnlocks = 0L,
            blockedNotifTotal = 0L,
            earnedExp = 0L,
            streakBonusPct = 0L,
            standbyScreenMs = 0L,
        )
        val (result, _) = runBlockToCompletion(
            orchestrator.startBlock(preset("Harian")),
        )
        // Kuota tersisa 10 menit: 100 + 50 + 30 + 100 = 280.
        assertEquals(280, result.expEarned)
    }

    @Test
    fun prepareSleepBonusSekaliPerMalam() = runBlocking {
        var outcome = orchestrator.startPrepareSleep(60)
        clock.advanceBy(60 * 60_000L)
        outcome = orchestrator.tick()
        assertTrue((outcome as OrchestratorOutcome.Running).snapshot.awaitingConfirm)
        val first = (orchestrator.confirmTransition() as OrchestratorOutcome.Finished).result
        assertEquals(200, first.expEarned)
        assertTrue(first.prepareSleep)
        assertEquals(
            1L,
            orchestrator.dailySummary("2026-12-18")?.sleep_lock_clean,
        )

        // Malam yang sama, sesi kedua tidak memberi bonus lagi.
        orchestrator.startPrepareSleep(60)
        clock.advanceBy(60 * 60_000L)
        orchestrator.tick()
        val second = (orchestrator.confirmTransition() as OrchestratorOutcome.Finished).result
        assertEquals(0, second.expEarned)
        assertEquals(200L, orchestrator.currentPreferences().allTimeExp)
    }

    @Test
    fun emergencyPrepareSleepBonusHangus() = runBlocking {
        orchestrator.startPrepareSleep(60)
        clock.advanceBy(10 * 60_000L)
        val result = (orchestrator.emergencyExit()
            as OrchestratorOutcome.Finished).result
        assertEquals(0, result.expEarned)
        assertTrue(result.emergencyExit)
        assertEquals(
            1L,
            orchestrator.dailySummary("2026-12-18")?.emergency_unlocks,
        )
    }

    @Test
    fun seasonRolloverSembilanPuluhHariMengarsip() = runBlocking {
        preferencesStore.startNewSeason(1, "2026-09-01")
        preferencesStore.updateGamification(
            allTimeExp = 9_000L,
            seasonExp = 7_500L,
            currentStreak = 0,
            bestStreak = 0,
            lastActiveDate = "",
        )
        assertTrue(orchestrator.checkSeasonRollover())
        val prefs = orchestrator.currentPreferences()
        assertEquals(2, prefs.currentSeasonId)
        assertEquals(0L, prefs.seasonExp)
        assertEquals(9_000L, prefs.allTimeExp)
        val archives = orchestrator.seasonArchives()
        assertEquals(1, archives.size)
        assertEquals(7_500L, archives[0].total_exp)
        assertEquals("MASTER", archives[0].peak_rank)
    }

    @Test
    fun tidurTerjadwalDurasiPanjangSampaiBangun() = runBlocking {
        // Kunci 22:00-06:00 = 8 jam, di luar batas manual 30-90 menit.
        val outcome = orchestrator.startScheduledPrepareSleep(
            durationSec = 8L * 3600L,
            nightDate = "2026-12-18",
        )
        val snapshot = (outcome as OrchestratorOutcome.Running).snapshot
        assertEquals(ShuuchuuMode.PREPARE_SLEEP, snapshot.state.mode)
        assertEquals(8L * 3600_000L, snapshot.plannedPhaseMs)
        clock.advanceBy(8L * 3600_000L)
        orchestrator.tick()
        val result = (orchestrator.confirmTransition() as OrchestratorOutcome.Finished).result
        assertEquals(200, result.expEarned)
        assertTrue(result.completed)
    }

    @Test
    fun jadwalTidurMemotongFocusExpParsialTanpaBonusBlok() = runBlocking {
        orchestrator.startBlock(preset("Harian"))
        clock.advanceBy(20 * 60_000L)
        val outcome = orchestrator.enterPrepareSleep(
            durationSec = 7L * 3600L,
            nightDate = "2026-12-18",
        )
        val snapshot = (outcome as OrchestratorOutcome.Running).snapshot
        assertEquals(ShuuchuuMode.PREPARE_SLEEP, snapshot.state.mode)
        // Fokus 20 menit = 200 EXP parsial, tanpa bonus blok utuh +100.
        assertEquals(200L, orchestrator.currentPreferences().allTimeExp)
        val logs = orchestrator.sessionLogsByDate("2026-12-18")
        assertEquals(1, logs.size)
        assertEquals("FOCUS", logs[0].mode)
        assertEquals(1200L, logs[0].actual_sec)
    }

    @Test
    fun jadwalTidurDariRewardLangsungKunci() = runBlocking {
        orchestrator.startBlock(preset("Anti-Mager"))
        // FOCUS 10 -> REST 3 -> REWARD
        clock.advanceBy(10 * 60_000L)
        orchestrator.finishEarly()
        clock.advanceBy(3 * 60_000L)
        orchestrator.tick()
        val reward = orchestrator.confirmTransition() as OrchestratorOutcome.Running
        assertEquals(ShuuchuuMode.REWARD, reward.snapshot.state.mode)
        clock.advanceBy(2 * 60_000L)
        val outcome = orchestrator.enterPrepareSleep(
            durationSec = 6L * 3600L,
            nightDate = "2026-12-18",
        )
        assertEquals(
            ShuuchuuMode.PREPARE_SLEEP,
            (outcome as OrchestratorOutcome.Running).snapshot.state.mode,
        )
        // 100 fokus + 50 rest bersih, tanpa bonus blok utuh.
        assertEquals(150L, orchestrator.currentPreferences().allTimeExp)
    }

    @Test
    fun flipGraceHangusMenghapusBonusJedaBersih() = runBlocking {
        orchestrator.startBlock(preset("Anti-Mager"))
        clock.advanceBy(10 * 60_000L)
        orchestrator.finishEarly()
        // Di OFFLINE_REST: flip grace lewat -> fase tidak bersih.
        orchestrator.markCurrentPhaseUnclean()
        val (result, _) = runBlockToCompletion(orchestrator.tick())
        // 280 - 50 bonus rest - 100 bonus blok utuh = 130.
        assertEquals(130, result.expEarned)
    }

    @Test
    fun tcDt03_focusMelintasiTengahMalamMilikTanggalMulai() = runBlocking {
        // FOCUS Harian mulai 23:50, selesai 00:20 hari berikutnya.
        clock.epochMs = Instant.parse("2026-12-18T23:50:00Z").toEpochMilli()
        val (result, _) = runBlockToCompletion(
            orchestrator.startBlock(preset("Harian")),
        )
        assertEquals(480, result.expEarned)
        val logsMulai = orchestrator.sessionLogsByDate("2026-12-18")
        assertTrue(logsMulai.any { it.mode == "FOCUS" })
        // Summary blok utuh di tanggal mulai; tidak ada duplikasi
        // summary blok di tanggal selesai.
        val summaryMulai = orchestrator.dailySummary("2026-12-18")
        assertEquals(480L, summaryMulai?.earned_exp)
        assertEquals(1L, summaryMulai?.completed_blocks)
        assertEquals(30L, summaryMulai?.focus_min)
        val summaryBerikut = orchestrator.dailySummary("2026-12-19")
        assertTrue(
            summaryBerikut == null ||
                (summaryBerikut.completed_blocks == 0L &&
                    summaryBerikut.earned_exp == 0L),
        )
    }

    @Test
    fun tcDt02_prepareSleepLintasTengahMalamSatuTanggalMalam() = runBlocking {
        clock.epochMs = Instant.parse("2026-12-18T22:00:00Z").toEpochMilli()
        orchestrator.startScheduledPrepareSleep(
            durationSec = 8L * 3600L,
            nightDate = "2026-12-18",
        )
        clock.advanceBy(8L * 3600_000L) // bangun 06:00 keesokan hari
        val outcome = orchestrator.tick()
        assertTrue((outcome as OrchestratorOutcome.Running).snapshot.awaitingConfirm)
        val result = (orchestrator.confirmTransition() as OrchestratorOutcome.Finished).result
        assertEquals(200, result.expEarned)
        val logs = orchestrator.sessionLogsByDate("2026-12-18")
        assertEquals(1, logs.size)
        assertEquals("2026-12-18", logs[0].sleep_night_date)
        assertTrue(orchestrator.sessionLogsByDate("2026-12-19").isEmpty())
        val summary = orchestrator.dailySummary("2026-12-18")
        assertEquals(1L, summary?.sleep_lock_clean)
        assertEquals(200L, summary?.earned_exp)
        assertNull(orchestrator.dailySummary("2026-12-19"))
    }
}
