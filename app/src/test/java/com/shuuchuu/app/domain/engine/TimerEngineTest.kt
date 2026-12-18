package com.shuuchuu.app.domain.engine

import com.shuuchuu.app.domain.model.ActiveSessionState
import com.shuuchuu.app.domain.model.ShuuchuuMode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class TimerEngineTest {

    private fun stateAt(
        clock: FakeClockProvider,
        mode: ShuuchuuMode,
        plannedSec: Long,
    ): ActiveSessionState {
        val anchors = TimerEngine(clock).createAnchors(plannedSec)
        return ActiveSessionState(
            mode = mode,
            blockId = "block-1",
            phaseStartElapsedMs = anchors.phaseStartElapsedMs,
            phaseEndElapsedMs = anchors.phaseEndElapsedMs,
            phaseStartEpochMs = anchors.phaseStartEpochMs,
            phaseEndEpochMs = anchors.phaseEndEpochMs,
        )
    }

    @Test
    fun dualAnchorKonsisten() {
        val clock = FakeClockProvider(elapsedMs = 100_000L, epochMs = 1_700_000_000_000L)
        val anchors = TimerEngine(clock).createAnchors(plannedSec = 30 * 60)
        assertEquals(100_000L, anchors.phaseStartElapsedMs)
        assertEquals(100_000L + 1_800_000L, anchors.phaseEndElapsedMs)
        assertEquals(1_700_000_000_000L, anchors.phaseStartEpochMs)
        assertEquals(1_700_000_000_000L + 1_800_000L, anchors.phaseEndEpochMs)
    }

    @Test
    fun remainingMengikutiMonotonic() {
        val clock = FakeClockProvider(elapsedMs = 0L)
        val engine = TimerEngine(clock)
        val state = stateAt(clock, ShuuchuuMode.FOCUS, plannedSec = 600)
        clock.advanceBy(60_000L)
        assertEquals(540_000L, engine.remainingMs(state))
        clock.advanceBy(600_000L)
        assertEquals(0L, engine.remainingMs(state))
    }

    /** BR-11: jam dinding dimundurkan tidak memanjangkan sesi kunci. */
    @Test
    fun br11_jamDindingMundurDiabaikan() {
        val clock = FakeClockProvider(elapsedMs = 0L)
        val engine = TimerEngine(clock)
        val state = stateAt(clock, ShuuchuuMode.OFFLINE_REST, plannedSec = 300)
        clock.advanceBy(60_000L)
        // User memundurkan jam 1 jam: sisa wall-clock membengkak.
        clock.shiftWallClockBy(-3_600_000L)

        val remaining = engine.remainingTime(state)
        assertEquals(240_000L, remaining.remainingMs)
        assertTrue(remaining.wallClockManipulationDetected)
    }

    @Test
    fun br11_jamDindingMajuTidakMemotongSesi() {
        val clock = FakeClockProvider(elapsedMs = 0L)
        val engine = TimerEngine(clock)
        val state = stateAt(clock, ShuuchuuMode.OFFLINE_REST, plannedSec = 300)
        clock.advanceBy(60_000L)
        clock.shiftWallClockBy(3_600_000L)
        assertEquals(240_000L, engine.remainingMs(state))
    }

    /** TC-TM-02: overtime khusus FOCUS, cap +30 menit lalu paksa istirahat. */
    @Test
    fun tcTm02_overtimeFocusCap30Menit() {
        val clock = FakeClockProvider(elapsedMs = 0L)
        val engine = TimerEngine(clock)
        val state = stateAt(clock, ShuuchuuMode.FOCUS, plannedSec = 600)

        clock.advanceBy(600_000L) // tepat 00:00
        assertEquals(TimerEvaluation.OvertimeRunning(0L), engine.evaluate(state))

        clock.advanceBy(5 * 60_000L) // +5 menit overtime
        assertEquals(300L, engine.overtimeSec(state))
        assertEquals(TimerEvaluation.OvertimeRunning(300L), engine.evaluate(state))

        clock.advanceBy(26 * 60_000L) // total +31 menit melewati cap
        assertEquals(1_800L, engine.overtimeSec(state))
        assertEquals(TimerEvaluation.OvertimeLimitReached, engine.evaluate(state))
    }

    /** TC-TM-03: REWARD tidak punya overtime; habis langsung selesai. */
    @Test
    fun tcTm03_rewardTanpaOvertime() {
        val clock = FakeClockProvider(elapsedMs = 0L)
        val engine = TimerEngine(clock)
        val state = stateAt(clock, ShuuchuuMode.REWARD, plannedSec = 300)

        clock.advanceBy(300_000L)
        assertEquals(0L, engine.overtimeSec(state))
        assertEquals(TimerEvaluation.PhaseFinished, engine.evaluate(state))

        clock.advanceBy(600_000L)
        assertEquals(0L, engine.overtimeSec(state))
        assertEquals(TimerEvaluation.PhaseFinished, engine.evaluate(state))
        assertFalse(ShuuchuuMode.REWARD.allowsOvertime)
        assertTrue(ShuuchuuMode.FOCUS.allowsOvertime)
    }

    /** TC-TM-04: batal FOCUS sebelum 10 menit → was_clean=0, 0 EXP. */
    @Test
    fun tcTm04_batalFocusSebelum10Menit() {
        val engine = TimerEngine(FakeClockProvider())
        val outcome = engine.focusOutcome(actualSec = 9 * 60 + 59)
        assertFalse(outcome.wasClean)
        assertFalse(outcome.expEligible)
        assertEquals(0, ExpRankCalculator.calcFocusExp(0, 9))
    }

    /** TC-TM-05: FOCUS tepat 10 menit sah, EXP dasar +100. */
    @Test
    fun tcTm05_focusTepat10MenitSah() {
        val engine = TimerEngine(FakeClockProvider())
        val outcome = engine.focusOutcome(actualSec = 600)
        assertTrue(outcome.wasClean)
        assertTrue(outcome.expEligible)
        assertEquals(100, ExpRankCalculator.calcFocusExp(0, 10))
    }

    /** TC-TM-06: hard-timeout REST/COOLDOWN tepat 30 menit nonstop. */
    @Test
    fun tcTm06_hardTimeoutRestCooldown30Menit() {
        for (mode in listOf(ShuuchuuMode.OFFLINE_REST, ShuuchuuMode.COOLDOWN)) {
            val clock = FakeClockProvider(elapsedMs = 0L)
            val engine = TimerEngine(clock)
            // Planned sengaja jauh melewati batas keras (anomali timer).
            val state = stateAt(clock, mode, plannedSec = 2 * 60 * 60)

            clock.advanceBy(TimerEngine.LOCK_HARD_TIMEOUT_MS - 1_000L)
            assertTrue(engine.evaluate(state) is TimerEvaluation.Running)

            clock.advanceBy(1_000L)
            assertEquals(
                TimerEvaluation.HardTimeoutFailsafe(mode),
                engine.evaluate(state),
            )
        }
    }

    /** TC-TM-07: hard-timeout PREPARE_SLEEP maksimal 10 jam. */
    @Test
    fun tcTm07_hardTimeoutPrepareSleep10Jam() {
        val clock = FakeClockProvider(elapsedMs = 0L)
        val engine = TimerEngine(clock)
        val state = stateAt(clock, ShuuchuuMode.PREPARE_SLEEP, plannedSec = 14 * 60 * 60)

        clock.advanceBy(TimerEngine.SLEEP_HARD_TIMEOUT_MS - 1_000L)
        assertTrue(engine.evaluate(state) is TimerEvaluation.Running)

        clock.advanceBy(1_000L)
        assertEquals(
            TimerEvaluation.HardTimeoutFailsafe(ShuuchuuMode.PREPARE_SLEEP),
            engine.evaluate(state),
        )
    }

    /** BR-10: reboot saat fase masih berjalan → lanjutkan sisa waktu. */
    @Test
    fun br10_rebootSaatTimerBerjalanMelanjutkan() {
        val clock = FakeClockProvider(elapsedMs = 0L, epochMs = 1_700_000_000_000L)
        val engine = TimerEngine(clock)
        val state = stateAt(clock, ShuuchuuMode.OFFLINE_REST, plannedSec = 600)

        // Perangkat reboot di menit ke-2; monotonic tereset, epoch berjalan.
        clock.elapsedMs = 5_000L
        clock.epochMs += 120_000L

        val recovery = engine.recoverAfterReboot(state)
        assertEquals(
            RebootRecovery.Resume(ShuuchuuMode.OFFLINE_REST, 480_000L),
            recovery,
        )
    }

    /** BR-10: reboot setelah phaseEndEpochMs lewat → tutup sebagai pulih. */
    @Test
    fun br10_rebootSetelahFaseLewatMenutupSesi() {
        val clock = FakeClockProvider(elapsedMs = 0L, epochMs = 1_700_000_000_000L)
        val engine = TimerEngine(clock)
        val state = stateAt(clock, ShuuchuuMode.OFFLINE_REST, plannedSec = 180)

        clock.elapsedMs = 5_000L
        clock.epochMs += 300_000L // mati 5 menit, fase 3 menit sudah lewat

        assertEquals(
            RebootRecovery.CloseAsRecovered(ShuuchuuMode.OFFLINE_REST),
            engine.recoverAfterReboot(state),
        )
    }

    @Test
    fun br10_rebootTanpaSesiAktifDanCapHardTimeout() {
        val clock = FakeClockProvider(elapsedMs = 0L, epochMs = 1_700_000_000_000L)
        val engine = TimerEngine(clock)
        assertEquals(
            RebootRecovery.NoActiveSession,
            engine.recoverAfterReboot(ActiveSessionState()),
        )

        // Fase kunci anomali 2 jam: sisa setelah reboot dibatasi hard-timeout.
        val state = stateAt(clock, ShuuchuuMode.COOLDOWN, plannedSec = 2 * 60 * 60)
        clock.elapsedMs = 5_000L
        clock.epochMs += 600_000L
        val recovery = engine.recoverAfterReboot(state)
        assertEquals(
            RebootRecovery.Resume(
                ShuuchuuMode.COOLDOWN,
                TimerEngine.LOCK_HARD_TIMEOUT_MS - 600_000L,
            ),
            recovery,
        )
    }
}
