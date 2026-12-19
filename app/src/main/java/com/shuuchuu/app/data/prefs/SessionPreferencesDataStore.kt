package com.shuuchuu.app.data.prefs

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import com.shuuchuu.app.domain.engine.PhaseAnchors
import com.shuuchuu.app.domain.model.ActiveSessionState
import com.shuuchuu.app.domain.model.ShuuchuuMode
import com.shuuchuu.app.domain.model.ThemeMode
import com.shuuchuu.app.domain.model.ThemeSelectionPolicy
import com.shuuchuu.app.domain.model.validatePrepareSleepMinutes
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Snapshot typed seluruh preferensi Shuuchuu. Nilai default persis kontrak
 * data: mode STANDBY, target fokus 60 mnt, tidur 23:00, kunci pre-sleep
 * 60 mnt, bangun 06:00, semua toggle fitur OS mati (opt-in bertahap,
 * BR-12), tema DARK (Sumi), onboarding belum selesai.
 */
data class SessionPreferences(
    // Sesi aktif
    val activeMode: ShuuchuuMode = ShuuchuuMode.STANDBY,
    val activeBlockId: String = "",
    val activePresetId: Long = 0L,
    val cycleIndex: Int = 1,
    val phaseStartElapsedMs: Long = 0L,
    val phaseEndElapsedMs: Long = 0L,
    val phaseStartEpochMs: Long = 0L,
    val phaseEndEpochMs: Long = 0L,
    /** Akumulasi pause Flip-to-Tick fase ini (tidak menambah EXP). */
    val flipPausedMs: Long = 0L,
    val isOvertime: Boolean = false,
    val currentPhaseClean: Boolean = true,
    val blockedNotifCounter: Int = 0,
    val sleepNightDate: String = "",
    val snoozeUsedDate: String = "",
    val preLockDndFilter: Int = -1,
    val focusGateBypassed: Boolean = false,
    /** Transisi selesai yang menunggu confirm user (persisten). */
    val pendingTransitionTo: ShuuchuuMode? = null,
    val pendingTransitionSinceEpochMs: Long = 0L,
    // Gamifikasi
    val allTimeExp: Long = 0L,
    val seasonExp: Long = 0L,
    val currentSeasonId: Int = 1,
    /** ISO yyyy-MM-dd; kosong sampai [SessionPreferencesDataStore.initializeDefaults]. */
    val seasonStartDate: String = "",
    val currentStreak: Int = 0,
    val bestStreak: Int = 0,
    val lastActiveDate: String = "",
    val dailyFocusTargetMin: Int = 60,
    // Jadwal Prepare Sleep
    val sleepBedtimeHour: Int = 23,
    val sleepBedtimeMinute: Int = 0,
    val sleepPreDurationMin: Int = 60,
    val wakeHour: Int = 6,
    val wakeMinute: Int = 0,
    val sleepScheduleEnabled: Boolean = false,
    // Toggle fitur OS (semua opt-in, default mati)
    val focusModeGateEnabled: Boolean = false,
    val flipPhoneEnabled: Boolean = false,
    val dndEnabled: Boolean = false,
    /** Pill Dynamic Island selama sesi; island confirm selalu tampil. */
    val dynamicIslandEnabled: Boolean = true,
    /** Wajib flip saat istirahat; getar sampai telungkup. */
    val flipRequiredEnabled: Boolean = true,
    // Antarmuka & penanda sistem
    val themeMode: ThemeMode = ThemeMode.SYSTEM,
    val onboardingCompleted: Boolean = false,
    val lastUsageRollupDate: String = "",
    val softCapNotifiedDate: String = "",
) {
    /** Proyeksi sesi aktif untuk TimerEngine/state machine. */
    fun toActiveSessionState(cyclesPerBlock: Int = 1): ActiveSessionState =
        ActiveSessionState(
            mode = activeMode,
            blockId = activeBlockId,
            presetId = activePresetId,
            cycleIndex = cycleIndex,
            cyclesPerBlock = cyclesPerBlock,
            phaseStartElapsedMs = phaseStartElapsedMs,
            phaseEndElapsedMs = phaseEndElapsedMs,
            phaseStartEpochMs = phaseStartEpochMs,
            phaseEndEpochMs = phaseEndEpochMs,
            isOvertime = isOvertime,
            currentPhaseClean = currentPhaseClean,
            blockedNotifCounter = blockedNotifCounter,
            sleepNightDate = sleepNightDate,
        )
}

/**
 * Penyimpanan status runtime timer, profil gamifikasi, jadwal tidur, dan
 * toggle sistem di DataStore Preferences. Semua kunci kontrak data ada di
 * [Keys]; tidak ada kunci liar di luar daftar ini.
 */
@Singleton
class SessionPreferencesDataStore @Inject constructor(
    private val dataStore: DataStore<Preferences>,
) {
    val preferences: Flow<SessionPreferences> = dataStore.data.map { it.toSessionPreferences() }

    /**
     * Isi default yang bergantung waktu install (tanggal mulai season)
     * sekali saja; pemanggilan berikutnya tidak menimpa nilai yang ada.
     */
    suspend fun initializeDefaults(todayIsoDate: String) {
        dataStore.edit { prefs ->
            if (prefs[Keys.SEASON_START_DATE].isNullOrEmpty()) {
                prefs[Keys.SEASON_START_DATE] = todayIsoDate
            }
        }
    }

    /** Tulis mode + dual anchor fase secara atomik dalam satu edit. */
    suspend fun savePhase(
        mode: ShuuchuuMode,
        blockId: String,
        presetId: Long,
        cycleIndex: Int,
        anchors: PhaseAnchors,
        sleepNightDate: String = "",
    ) {
        dataStore.edit { prefs ->
            prefs[Keys.ACTIVE_MODE] = mode.name
            prefs[Keys.ACTIVE_BLOCK_ID] = blockId
            prefs[Keys.ACTIVE_PRESET_ID] = presetId
            prefs[Keys.CYCLE_INDEX] = cycleIndex
            prefs[Keys.PHASE_START_ELAPSED_MS] = anchors.phaseStartElapsedMs
            prefs[Keys.PHASE_END_ELAPSED_MS] = anchors.phaseEndElapsedMs
            prefs[Keys.PHASE_START_EPOCH_MS] = anchors.phaseStartEpochMs
            prefs[Keys.PHASE_END_EPOCH_MS] = anchors.phaseEndEpochMs
            prefs[Keys.FLIP_PAUSED_MS] = 0L
            prefs[Keys.IS_OVERTIME] = false
            prefs[Keys.CURRENT_PHASE_CLEAN] = true
            prefs[Keys.SLEEP_NIGHT_DATE] = sleepNightDate
            prefs.remove(Keys.PENDING_TRANSITION_TO)
            prefs.remove(Keys.PENDING_TRANSITION_SINCE_EPOCH_MS)
        }
    }

    /**
     * Pasang ulang anchor monotonic saja (pemulihan pasca-reboot, BR-10):
     * anchor wall-clock dipertahankan agar durasi terencana fase tetap
     * terbaca dari selisih epoch, dan flag fase tidak direset.
     */
    suspend fun updatePhaseElapsedAnchors(startElapsedMs: Long, endElapsedMs: Long) {
        dataStore.edit { prefs ->
            prefs[Keys.PHASE_START_ELAPSED_MS] = startElapsedMs
            prefs[Keys.PHASE_END_ELAPSED_MS] = endElapsedMs
        }
    }

    /** Kembalikan ke STANDBY dan bersihkan anchor sesi. */
    suspend fun clearActiveSession() {
        dataStore.edit { prefs ->
            prefs[Keys.ACTIVE_MODE] = ShuuchuuMode.STANDBY.name
            prefs[Keys.ACTIVE_BLOCK_ID] = ""
            prefs[Keys.ACTIVE_PRESET_ID] = 0L
            prefs[Keys.CYCLE_INDEX] = 1
            prefs[Keys.PHASE_START_ELAPSED_MS] = 0L
            prefs[Keys.PHASE_END_ELAPSED_MS] = 0L
            prefs[Keys.PHASE_START_EPOCH_MS] = 0L
            prefs[Keys.PHASE_END_EPOCH_MS] = 0L
            prefs[Keys.IS_OVERTIME] = false
            prefs[Keys.CURRENT_PHASE_CLEAN] = true
            prefs[Keys.BLOCKED_NOTIF_COUNTER] = 0
            prefs[Keys.SLEEP_NIGHT_DATE] = ""
            prefs[Keys.FOCUS_GATE_BYPASSED] = false
            prefs.remove(Keys.PENDING_TRANSITION_TO)
            prefs.remove(Keys.PENDING_TRANSITION_SINCE_EPOCH_MS)
        }
    }

    /** Geser akhir fase karena pause flip; awal tetap (hard-timeout utuh). */
    suspend fun shiftPhaseEndForFlipPause(deltaMs: Long) {
        if (deltaMs <= 0L) return
        dataStore.edit { prefs ->
            prefs[Keys.PHASE_END_ELAPSED_MS] =
                (prefs[Keys.PHASE_END_ELAPSED_MS] ?: 0L) + deltaMs
            prefs[Keys.PHASE_END_EPOCH_MS] =
                (prefs[Keys.PHASE_END_EPOCH_MS] ?: 0L) + deltaMs
            prefs[Keys.FLIP_PAUSED_MS] =
                (prefs[Keys.FLIP_PAUSED_MS] ?: 0L) + deltaMs
        }
    }

    suspend fun setPendingTransition(to: ShuuchuuMode, sinceEpochMs: Long) {
        dataStore.edit { prefs ->
            prefs[Keys.PENDING_TRANSITION_TO] = to.name
            prefs[Keys.PENDING_TRANSITION_SINCE_EPOCH_MS] = sinceEpochMs
        }
    }

    suspend fun clearPendingTransition() {
        dataStore.edit { prefs ->
            prefs.remove(Keys.PENDING_TRANSITION_TO)
            prefs.remove(Keys.PENDING_TRANSITION_SINCE_EPOCH_MS)
        }
    }

    suspend fun setOvertime(isOvertime: Boolean) {
        dataStore.edit { it[Keys.IS_OVERTIME] = isOvertime }
    }

    suspend fun setCurrentPhaseClean(clean: Boolean) {
        dataStore.edit { it[Keys.CURRENT_PHASE_CLEAN] = clean }
    }

    /** Increment atomik penghitung notifikasi tertahan (counter saja, BR-28). */
    suspend fun incrementBlockedNotifCounter() {
        dataStore.edit { prefs ->
            prefs[Keys.BLOCKED_NOTIF_COUNTER] =
                (prefs[Keys.BLOCKED_NOTIF_COUNTER] ?: 0) + 1
        }
    }

    suspend fun setSnoozeUsedDate(isoDate: String) {
        dataStore.edit { it[Keys.SNOOZE_USED_DATE] = isoDate }
    }

    suspend fun setPreLockDndFilter(filter: Int) {
        dataStore.edit { it[Keys.PRE_LOCK_DND_FILTER] = filter }
    }

    suspend fun setFocusGateBypassed(bypassed: Boolean) {
        dataStore.edit { it[Keys.FOCUS_GATE_BYPASSED] = bypassed }
    }

    suspend fun updateGamification(
        allTimeExp: Long,
        seasonExp: Long,
        currentStreak: Int,
        bestStreak: Int,
        lastActiveDate: String,
    ) {
        dataStore.edit { prefs ->
            prefs[Keys.ALL_TIME_EXP] = allTimeExp.coerceAtLeast(0L)
            prefs[Keys.SEASON_EXP] = seasonExp.coerceAtLeast(0L)
            prefs[Keys.CURRENT_STREAK] = currentStreak.coerceAtLeast(0)
            prefs[Keys.BEST_STREAK] = bestStreak.coerceAtLeast(0)
            prefs[Keys.LAST_ACTIVE_DATE] = lastActiveDate
        }
    }

    suspend fun startNewSeason(newSeasonId: Int, startIsoDate: String) {
        dataStore.edit { prefs ->
            prefs[Keys.CURRENT_SEASON_ID] = newSeasonId
            prefs[Keys.SEASON_START_DATE] = startIsoDate
            prefs[Keys.SEASON_EXP] = 0L
        }
    }

    suspend fun setDailyFocusTargetMin(minutes: Int) {
        require(minutes > 0) { "Target fokus harian harus > 0 menit" }
        dataStore.edit { it[Keys.DAILY_FOCUS_TARGET_MIN] = minutes }
    }

    suspend fun setSleepSchedule(
        bedtimeHour: Int,
        bedtimeMinute: Int,
        preDurationMin: Int,
        wakeHour: Int,
        wakeMinute: Int,
        enabled: Boolean,
    ) {
        require(bedtimeHour in 0..23 && wakeHour in 0..23) { "Jam harus 0–23" }
        require(bedtimeMinute in 0..59 && wakeMinute in 0..59) { "Menit harus 0–59" }
        validatePrepareSleepMinutes(preDurationMin)?.let { error ->
            throw IllegalArgumentException(error)
        }
        dataStore.edit { prefs ->
            prefs[Keys.SLEEP_BEDTIME_HOUR] = bedtimeHour
            prefs[Keys.SLEEP_BEDTIME_MINUTE] = bedtimeMinute
            prefs[Keys.SLEEP_PRE_DURATION_MIN] = preDurationMin
            prefs[Keys.WAKE_HOUR] = wakeHour
            prefs[Keys.WAKE_MINUTE] = wakeMinute
            prefs[Keys.SLEEP_SCHEDULE_ENABLED] = enabled
        }
    }

    suspend fun setFocusModeGateEnabled(enabled: Boolean) {
        dataStore.edit { it[Keys.FOCUS_MODE_GATE_ENABLED] = enabled }
    }

    suspend fun setFlipPhoneEnabled(enabled: Boolean) {
        dataStore.edit { it[Keys.FLIP_PHONE_ENABLED] = enabled }
    }

    suspend fun setDndEnabled(enabled: Boolean) {
        dataStore.edit { it[Keys.DND_ENABLED] = enabled }
    }

    suspend fun setDynamicIslandEnabled(enabled: Boolean) {
        dataStore.edit { it[Keys.DYNAMIC_ISLAND_ENABLED] = enabled }
    }

    suspend fun setFlipRequiredEnabled(enabled: Boolean) {
        dataStore.edit { it[Keys.FLIP_REQUIRED_ENABLED] = enabled }
    }

    suspend fun setThemeMode(themeMode: ThemeMode) {
        dataStore.edit { it[Keys.THEME_MODE] = themeMode.name }
    }

    suspend fun setOnboardingCompleted(completed: Boolean) {
        dataStore.edit { it[Keys.ONBOARDING_COMPLETED] = completed }
    }

    suspend fun setLastUsageRollupDate(isoDate: String) {
        dataStore.edit { it[Keys.LAST_USAGE_ROLLUP_DATE] = isoDate }
    }

    suspend fun setSoftCapNotifiedDate(isoDate: String) {
        dataStore.edit { it[Keys.SOFT_CAP_NOTIFIED_DATE] = isoDate }
    }

    /** Hapus seluruh preferensi (bagian dari Hapus Semua Data, BR-29). */
    suspend fun resetAll() {
        dataStore.edit { it.clear() }
    }

    object Keys {
        val ACTIVE_MODE = stringPreferencesKey("active_mode")
        val ACTIVE_BLOCK_ID = stringPreferencesKey("active_block_id")
        val ACTIVE_PRESET_ID = longPreferencesKey("active_preset_id")
        val CYCLE_INDEX = intPreferencesKey("cycle_index")
        val PHASE_START_ELAPSED_MS = longPreferencesKey("phase_start_elapsed_ms")
        val PHASE_END_ELAPSED_MS = longPreferencesKey("phase_end_elapsed_ms")
        val PHASE_START_EPOCH_MS = longPreferencesKey("phase_start_epoch_ms")
        val PHASE_END_EPOCH_MS = longPreferencesKey("phase_end_epoch_ms")
        val IS_OVERTIME = booleanPreferencesKey("is_overtime")
        val CURRENT_PHASE_CLEAN = booleanPreferencesKey("current_phase_clean")
        val BLOCKED_NOTIF_COUNTER = intPreferencesKey("blocked_notif_counter")
        val SLEEP_NIGHT_DATE = stringPreferencesKey("sleep_night_date")
        val SNOOZE_USED_DATE = stringPreferencesKey("snooze_used_date")
        val PRE_LOCK_DND_FILTER = intPreferencesKey("pre_lock_dnd_filter")
        val FOCUS_GATE_BYPASSED = booleanPreferencesKey("focus_gate_bypassed")
        val PENDING_TRANSITION_TO = stringPreferencesKey("pending_transition_to")
        val PENDING_TRANSITION_SINCE_EPOCH_MS = longPreferencesKey("pending_transition_since_epoch_ms")
        val ALL_TIME_EXP = longPreferencesKey("all_time_exp")
        val SEASON_EXP = longPreferencesKey("season_exp")
        val CURRENT_SEASON_ID = intPreferencesKey("current_season_id")
        val SEASON_START_DATE = stringPreferencesKey("season_start_date")
        val CURRENT_STREAK = intPreferencesKey("current_streak")
        val BEST_STREAK = intPreferencesKey("best_streak")
        val LAST_ACTIVE_DATE = stringPreferencesKey("last_active_date")
        val DAILY_FOCUS_TARGET_MIN = intPreferencesKey("daily_focus_target_min")
        val SLEEP_BEDTIME_HOUR = intPreferencesKey("sleep_bedtime_hour")
        val SLEEP_BEDTIME_MINUTE = intPreferencesKey("sleep_bedtime_minute")
        val SLEEP_PRE_DURATION_MIN = intPreferencesKey("sleep_pre_duration_min")
        val WAKE_HOUR = intPreferencesKey("wake_hour")
        val WAKE_MINUTE = intPreferencesKey("wake_minute")
        val SLEEP_SCHEDULE_ENABLED = booleanPreferencesKey("sleep_schedule_enabled")
        val FOCUS_MODE_GATE_ENABLED = booleanPreferencesKey("focus_mode_gate_enabled")
        val FLIP_PHONE_ENABLED = booleanPreferencesKey("flip_phone_enabled")
        val DND_ENABLED = booleanPreferencesKey("dnd_enabled")
        val DYNAMIC_ISLAND_ENABLED = booleanPreferencesKey("dynamic_island_enabled")
        val FLIP_REQUIRED_ENABLED = booleanPreferencesKey("flip_required_enabled")
        val FLIP_PAUSED_MS = longPreferencesKey("flip_paused_ms")
        val THEME_MODE = stringPreferencesKey("theme_mode")
        val ONBOARDING_COMPLETED = booleanPreferencesKey("onboarding_completed")
        val LAST_USAGE_ROLLUP_DATE = stringPreferencesKey("last_usage_rollup_date")
        val SOFT_CAP_NOTIFIED_DATE = stringPreferencesKey("soft_cap_notified_date")
    }
}

/** Pemetaan Preferences mentah → snapshot typed dengan default kontrak. */
internal fun Preferences.toSessionPreferences(): SessionPreferences {
    val defaults = SessionPreferences()
    val keys = SessionPreferencesDataStore.Keys
    return SessionPreferences(
        activeMode = ShuuchuuMode.fromStoredName(this[keys.ACTIVE_MODE]),
        activeBlockId = this[keys.ACTIVE_BLOCK_ID] ?: defaults.activeBlockId,
        activePresetId = this[keys.ACTIVE_PRESET_ID] ?: defaults.activePresetId,
        cycleIndex = this[keys.CYCLE_INDEX] ?: defaults.cycleIndex,
        phaseStartElapsedMs = this[keys.PHASE_START_ELAPSED_MS] ?: defaults.phaseStartElapsedMs,
        phaseEndElapsedMs = this[keys.PHASE_END_ELAPSED_MS] ?: defaults.phaseEndElapsedMs,
        phaseStartEpochMs = this[keys.PHASE_START_EPOCH_MS] ?: defaults.phaseStartEpochMs,
        phaseEndEpochMs = this[keys.PHASE_END_EPOCH_MS] ?: defaults.phaseEndEpochMs,
        isOvertime = this[keys.IS_OVERTIME] ?: defaults.isOvertime,
        currentPhaseClean = this[keys.CURRENT_PHASE_CLEAN] ?: defaults.currentPhaseClean,
        blockedNotifCounter = this[keys.BLOCKED_NOTIF_COUNTER] ?: defaults.blockedNotifCounter,
        sleepNightDate = this[keys.SLEEP_NIGHT_DATE] ?: defaults.sleepNightDate,
        snoozeUsedDate = this[keys.SNOOZE_USED_DATE] ?: defaults.snoozeUsedDate,
        preLockDndFilter = this[keys.PRE_LOCK_DND_FILTER] ?: defaults.preLockDndFilter,
        focusGateBypassed = this[keys.FOCUS_GATE_BYPASSED] ?: defaults.focusGateBypassed,
        pendingTransitionTo = this[keys.PENDING_TRANSITION_TO]
            ?.let { runCatching { ShuuchuuMode.valueOf(it) }.getOrNull() },
        pendingTransitionSinceEpochMs =
            this[keys.PENDING_TRANSITION_SINCE_EPOCH_MS] ?: 0L,
        allTimeExp = this[keys.ALL_TIME_EXP] ?: defaults.allTimeExp,
        seasonExp = this[keys.SEASON_EXP] ?: defaults.seasonExp,
        currentSeasonId = this[keys.CURRENT_SEASON_ID] ?: defaults.currentSeasonId,
        seasonStartDate = this[keys.SEASON_START_DATE] ?: defaults.seasonStartDate,
        currentStreak = this[keys.CURRENT_STREAK] ?: defaults.currentStreak,
        bestStreak = this[keys.BEST_STREAK] ?: defaults.bestStreak,
        lastActiveDate = this[keys.LAST_ACTIVE_DATE] ?: defaults.lastActiveDate,
        dailyFocusTargetMin = this[keys.DAILY_FOCUS_TARGET_MIN] ?: defaults.dailyFocusTargetMin,
        sleepBedtimeHour = this[keys.SLEEP_BEDTIME_HOUR] ?: defaults.sleepBedtimeHour,
        sleepBedtimeMinute = this[keys.SLEEP_BEDTIME_MINUTE] ?: defaults.sleepBedtimeMinute,
        sleepPreDurationMin = this[keys.SLEEP_PRE_DURATION_MIN] ?: defaults.sleepPreDurationMin,
        wakeHour = this[keys.WAKE_HOUR] ?: defaults.wakeHour,
        wakeMinute = this[keys.WAKE_MINUTE] ?: defaults.wakeMinute,
        sleepScheduleEnabled = this[keys.SLEEP_SCHEDULE_ENABLED] ?: defaults.sleepScheduleEnabled,
        focusModeGateEnabled = this[keys.FOCUS_MODE_GATE_ENABLED] ?: defaults.focusModeGateEnabled,
        flipPhoneEnabled = this[keys.FLIP_PHONE_ENABLED] ?: defaults.flipPhoneEnabled,
        dndEnabled = this[keys.DND_ENABLED] ?: defaults.dndEnabled,
        dynamicIslandEnabled = this[keys.DYNAMIC_ISLAND_ENABLED] ?: defaults.dynamicIslandEnabled,
        flipRequiredEnabled = this[keys.FLIP_REQUIRED_ENABLED] ?: defaults.flipRequiredEnabled,
        flipPausedMs = this[keys.FLIP_PAUSED_MS] ?: 0L,
        themeMode = ThemeSelectionPolicy.initialTheme(this[keys.THEME_MODE]),
        onboardingCompleted = this[keys.ONBOARDING_COMPLETED] ?: defaults.onboardingCompleted,
        lastUsageRollupDate = this[keys.LAST_USAGE_ROLLUP_DATE] ?: defaults.lastUsageRollupDate,
        softCapNotifiedDate = this[keys.SOFT_CAP_NOTIFIED_DATE] ?: defaults.softCapNotifiedDate,
    )
}
