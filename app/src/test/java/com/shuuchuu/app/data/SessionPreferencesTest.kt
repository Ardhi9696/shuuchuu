package com.shuuchuu.app.data

import androidx.datastore.preferences.core.preferencesOf
import com.shuuchuu.app.data.prefs.SessionPreferences
import com.shuuchuu.app.data.prefs.SessionPreferencesDataStore
import com.shuuchuu.app.data.prefs.toSessionPreferences
import com.shuuchuu.app.domain.model.ShuuchuuMode
import com.shuuchuu.app.domain.model.ThemeMode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SessionPreferencesTest {

    @Test
    fun defaultSesuaiKontrakData() {
        val defaults = preferencesOf().toSessionPreferences()
        assertEquals(SessionPreferences(), defaults)

        assertEquals(ShuuchuuMode.STANDBY, defaults.activeMode)
        assertEquals("", defaults.activeBlockId)
        assertEquals(0L, defaults.activePresetId)
        assertEquals(1, defaults.cycleIndex)
        assertEquals(0L, defaults.phaseStartElapsedMs)
        assertEquals(0L, defaults.phaseEndElapsedMs)
        assertEquals(0L, defaults.phaseStartEpochMs)
        assertEquals(0L, defaults.phaseEndEpochMs)
        assertFalse(defaults.isOvertime)
        assertTrue(defaults.currentPhaseClean)
        assertEquals(0, defaults.blockedNotifCounter)
        assertEquals(-1, defaults.preLockDndFilter)
        assertFalse(defaults.focusGateBypassed)

        assertEquals(0L, defaults.allTimeExp)
        assertEquals(0L, defaults.seasonExp)
        assertEquals(1, defaults.currentSeasonId)
        assertEquals(0, defaults.currentStreak)
        assertEquals(0, defaults.bestStreak)
        assertEquals(60, defaults.dailyFocusTargetMin)

        assertEquals(23, defaults.sleepBedtimeHour)
        assertEquals(0, defaults.sleepBedtimeMinute)
        assertEquals(60, defaults.sleepPreDurationMin)
        assertEquals(6, defaults.wakeHour)
        assertEquals(0, defaults.wakeMinute)
        assertFalse(defaults.sleepScheduleEnabled)

        // Semua toggle fitur OS opt-in, default mati (BR-12).
        assertFalse(defaults.focusModeGateEnabled)
        assertFalse(defaults.flipPhoneEnabled)
        assertFalse(defaults.dndEnabled)

        assertEquals(ThemeMode.SYSTEM, defaults.themeMode)
        assertFalse(defaults.onboardingCompleted)
    }

    @Test
    fun nilaiTersimpanTerbacaTyped() {
        val keys = SessionPreferencesDataStore.Keys
        val prefs = preferencesOf(
            keys.ACTIVE_MODE to "OFFLINE_REST",
            keys.CYCLE_INDEX to 2,
            keys.PHASE_END_EPOCH_MS to 1_700_000_600_000L,
            keys.ALL_TIME_EXP to 6_500L,
            keys.THEME_MODE to "LIGHT",
            keys.ONBOARDING_COMPLETED to true,
        ).toSessionPreferences()

        assertEquals(ShuuchuuMode.OFFLINE_REST, prefs.activeMode)
        assertEquals(2, prefs.cycleIndex)
        assertEquals(1_700_000_600_000L, prefs.phaseEndEpochMs)
        assertEquals(6_500L, prefs.allTimeExp)
        assertEquals(ThemeMode.LIGHT, prefs.themeMode)
        assertTrue(prefs.onboardingCompleted)

        val state = prefs.toActiveSessionState(cyclesPerBlock = 2)
        assertEquals(ShuuchuuMode.OFFLINE_REST, state.mode)
        assertTrue(state.isActive)
        assertEquals(2, state.cyclesPerBlock)
    }

    @Test
    fun nilaiModeTidakDikenalJatuhKeStandby() {
        val keys = SessionPreferencesDataStore.Keys
        val prefs = preferencesOf(keys.ACTIVE_MODE to "MODE_ANEH").toSessionPreferences()
        assertEquals(ShuuchuuMode.STANDBY, prefs.activeMode)
    }
}
