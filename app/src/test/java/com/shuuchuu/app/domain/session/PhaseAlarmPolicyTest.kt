package com.shuuchuu.app.domain.session

import com.shuuchuu.app.domain.engine.TransitionTrigger
import com.shuuchuu.app.domain.model.ShuuchuuMode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Kontrak alarm transisi + jendela keputusan Oke/Overtime. */
class PhaseAlarmPolicyTest {

    private fun transition(
        from: ShuuchuuMode,
        to: ShuuchuuMode,
        trigger: TransitionTrigger,
    ) = PhaseTransition(from, to, trigger, blockId = "blok-1", phaseStartEpochMs = 123L)

    @Test
    fun transisiOtomatisBerbunyiManualTidak() {
        assertTrue(
            PhaseAlarmPolicy.shouldRing(
                transition(
                    ShuuchuuMode.OFFLINE_REST, ShuuchuuMode.REWARD,
                    TransitionTrigger.PHASE_TIMER_FINISHED,
                ),
            ),
        )
        assertTrue(
            PhaseAlarmPolicy.shouldRing(
                transition(
                    ShuuchuuMode.FOCUS, ShuuchuuMode.OFFLINE_REST,
                    TransitionTrigger.OVERTIME_LIMIT_REACHED,
                ),
            ),
        )
        assertTrue(
            PhaseAlarmPolicy.shouldRing(
                transition(
                    ShuuchuuMode.COOLDOWN, ShuuchuuMode.STANDBY,
                    TransitionTrigger.HARD_TIMEOUT_FAILSAFE,
                ),
            ),
        )
        assertFalse(
            PhaseAlarmPolicy.shouldRing(
                transition(
                    ShuuchuuMode.REWARD, ShuuchuuMode.COOLDOWN,
                    TransitionTrigger.USER_FINISH_EARLY,
                ),
            ),
        )
        assertFalse(
            PhaseAlarmPolicy.shouldRing(
                transition(
                    ShuuchuuMode.OFFLINE_REST, ShuuchuuMode.STANDBY,
                    TransitionTrigger.EMERGENCY_EXIT,
                ),
            ),
        )
        assertFalse(
            PhaseAlarmPolicy.shouldRing(
                transition(
                    ShuuchuuMode.STANDBY, ShuuchuuMode.FOCUS,
                    TransitionTrigger.USER_START,
                ),
            ),
        )
    }

    @Test
    fun jendelaKeputusanEnamPuluhDetikLaluOtomatisIstirahat() {
        assertFalse(PhaseAlarmPolicy.focusDecisionExpired(0L, overtimeChosen = false))
        assertFalse(PhaseAlarmPolicy.focusDecisionExpired(59L, overtimeChosen = false))
        assertTrue(PhaseAlarmPolicy.focusDecisionExpired(60L, overtimeChosen = false))
        // Sudah memilih overtime: tidak pernah dipaksa istirahat oleh
        // jendela keputusan (cap +30 BR-07 yang berlaku).
        assertFalse(PhaseAlarmPolicy.focusDecisionExpired(600L, overtimeChosen = true))
        assertEquals(60L, PhaseAlarmPolicy.focusDecisionRemainingSec(0L))
        assertEquals(1L, PhaseAlarmPolicy.focusDecisionRemainingSec(59L))
        assertEquals(0L, PhaseAlarmPolicy.focusDecisionRemainingSec(90L))
    }

    @Test
    fun gerbangRewardKombinasiToggleDanFocus() {
        // Toggle mati: reward langsung mulai walau Focus ON.
        assertEquals(
            RewardGateDecision.START_REWARD,
            RewardGatePolicy.decide(false, focusModeActive = true, focusModeAvailable = true),
        )
        // Toggle aktif + Focus ON: tunggu dimatikan.
        assertEquals(
            RewardGateDecision.WAIT_FOCUS_OFF,
            RewardGatePolicy.decide(true, focusModeActive = true, focusModeAvailable = true),
        )
        // Toggle aktif + Focus OFF: mulai.
        assertEquals(
            RewardGateDecision.START_REWARD,
            RewardGatePolicy.decide(true, focusModeActive = false, focusModeAvailable = true),
        )
        // Tidak terdeteksi di perangkat: lanjut jujur, tidak buntu.
        assertEquals(
            RewardGateDecision.START_UNDETECTABLE,
            RewardGatePolicy.decide(true, focusModeActive = false, focusModeAvailable = false),
        )
    }

    @Test
    fun copyAlarmMenyebutFaseBerikutnya() {
        val rest = transition(
            ShuuchuuMode.FOCUS, ShuuchuuMode.OFFLINE_REST,
            TransitionTrigger.PHASE_TIMER_FINISHED,
        )
        assertEquals("Fokus selesai", PhaseAlarmPolicy.titleFor(rest))
        assertTrue(PhaseAlarmPolicy.bodyFor(rest).contains("Istirahat No HP"))
        val done = transition(
            ShuuchuuMode.COOLDOWN, ShuuchuuMode.STANDBY,
            TransitionTrigger.PHASE_TIMER_FINISHED,
        )
        assertEquals("Blok selesai", PhaseAlarmPolicy.titleFor(done))
        // Kunci dedupe stabil untuk transisi yang sama.
        assertEquals(rest.dedupeKey, rest.copy().dedupeKey)
    }
}
