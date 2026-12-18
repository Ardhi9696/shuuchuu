package com.shuuchuu.app.domain.engine

import com.shuuchuu.app.domain.model.ShuuchuuMode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

class ShuuchuuStateMachineTest {

    private fun assertAllowed(result: TransitionResult) {
        assertTrue("Diharapkan Allowed, diterima $result", result is TransitionResult.Allowed)
    }

    private fun assertRejected(result: TransitionResult) {
        assertTrue("Diharapkan Rejected, diterima $result", result is TransitionResult.Rejected)
    }

    /** TC-SM-01: urutan 1 siklus penuh STANDBY→FOCUS→REST→REWARD→COOLDOWN→STANDBY. */
    @Test
    fun tcSm01_satuSiklusPenuhBerurutan() {
        val sequence = mutableListOf(ShuuchuuMode.STANDBY)

        sequence += ShuuchuuStateMachine.requireTransition(
            ShuuchuuMode.STANDBY, ShuuchuuMode.FOCUS, TransitionTrigger.USER_START,
        )
        var current = ShuuchuuMode.FOCUS
        while (current != ShuuchuuMode.STANDBY) {
            val next = ShuuchuuStateMachine.nextModeAfterTimerFinished(
                current, cycleIndex = 1, cyclesPerBlock = 1,
            ) ?: throw AssertionError("Tidak ada kelanjutan dari $current")
            assertAllowed(
                ShuuchuuStateMachine.evaluate(
                    current, next, TransitionTrigger.PHASE_TIMER_FINISHED,
                    cycleIndex = 1, cyclesPerBlock = 1,
                ),
            )
            sequence += next
            current = next
        }

        assertEquals(
            listOf(
                ShuuchuuMode.STANDBY,
                ShuuchuuMode.FOCUS,
                ShuuchuuMode.OFFLINE_REST,
                ShuuchuuMode.REWARD,
                ShuuchuuMode.COOLDOWN,
                ShuuchuuMode.STANDBY,
            ),
            sequence,
        )
    }

    /** TC-SM-02: Blok 2x tidak loncat ke REWARD setelah REST pertama. */
    @Test
    fun tcSm02_blokDuaSiklusTidakLoncatKeReward() {
        // REST siklus 1 dari 2: berikutnya FOCUS, REWARD ditolak.
        assertEquals(
            ShuuchuuMode.FOCUS,
            ShuuchuuStateMachine.nextModeAfterTimerFinished(
                ShuuchuuMode.OFFLINE_REST, cycleIndex = 1, cyclesPerBlock = 2,
            ),
        )
        assertRejected(
            ShuuchuuStateMachine.evaluate(
                ShuuchuuMode.OFFLINE_REST, ShuuchuuMode.REWARD,
                TransitionTrigger.PHASE_TIMER_FINISHED,
                cycleIndex = 1, cyclesPerBlock = 2,
            ),
        )
        assertAllowed(
            ShuuchuuStateMachine.evaluate(
                ShuuchuuMode.OFFLINE_REST, ShuuchuuMode.FOCUS,
                TransitionTrigger.PHASE_TIMER_FINISHED,
                cycleIndex = 1, cyclesPerBlock = 2,
            ),
        )

        // REST siklus 2 dari 2: berikutnya REWARD, FOCUS ditolak.
        assertEquals(
            ShuuchuuMode.REWARD,
            ShuuchuuStateMachine.nextModeAfterTimerFinished(
                ShuuchuuMode.OFFLINE_REST, cycleIndex = 2, cyclesPerBlock = 2,
            ),
        )
        assertRejected(
            ShuuchuuStateMachine.evaluate(
                ShuuchuuMode.OFFLINE_REST, ShuuchuuMode.FOCUS,
                TransitionTrigger.PHASE_TIMER_FINISHED,
                cycleIndex = 2, cyclesPerBlock = 2,
            ),
        )

        // Urutan penuh Blok.
        val sequence = listOf(
            ShuuchuuMode.FOCUS to 1,
            ShuuchuuMode.OFFLINE_REST to 1,
            ShuuchuuMode.FOCUS to 2,
            ShuuchuuMode.OFFLINE_REST to 2,
            ShuuchuuMode.REWARD to 2,
            ShuuchuuMode.COOLDOWN to 2,
            ShuuchuuMode.STANDBY to 2,
        )
        for (i in 0 until sequence.lastIndex) {
            val (from, cycle) = sequence[i]
            val (to, _) = sequence[i + 1]
            assertAllowed(
                ShuuchuuStateMachine.evaluate(
                    from, to, TransitionTrigger.PHASE_TIMER_FINISHED,
                    cycleIndex = cycle, cyclesPerBlock = 2,
                ),
            )
        }
    }

    @Test
    fun br01_focusTidakBolehMelompatiOfflineRest() {
        assertRejected(
            ShuuchuuStateMachine.evaluate(
                ShuuchuuMode.FOCUS, ShuuchuuMode.REWARD,
                TransitionTrigger.PHASE_TIMER_FINISHED,
            ),
        )
        try {
            ShuuchuuStateMachine.requireTransition(
                ShuuchuuMode.FOCUS, ShuuchuuMode.REWARD,
                TransitionTrigger.PHASE_TIMER_FINISHED,
            )
            fail("requireTransition harus melempar untuk transisi ilegal")
        } catch (expected: IllegalStateTransitionException) {
            assertEquals(ShuuchuuMode.FOCUS, expected.from)
            assertEquals(ShuuchuuMode.REWARD, expected.to)
        }
    }

    @Test
    fun offlineRestKeStandbyHanyaEmergencyAtauHardTimeout() {
        assertRejected(
            ShuuchuuStateMachine.evaluate(
                ShuuchuuMode.OFFLINE_REST, ShuuchuuMode.STANDBY,
                TransitionTrigger.PHASE_TIMER_FINISHED,
            ),
        )
        assertRejected(
            ShuuchuuStateMachine.evaluate(
                ShuuchuuMode.OFFLINE_REST, ShuuchuuMode.STANDBY,
                TransitionTrigger.USER_FINISH_EARLY,
            ),
        )
        assertAllowed(
            ShuuchuuStateMachine.evaluate(
                ShuuchuuMode.OFFLINE_REST, ShuuchuuMode.STANDBY,
                TransitionTrigger.EMERGENCY_EXIT,
            ),
        )
        assertAllowed(
            ShuuchuuStateMachine.evaluate(
                ShuuchuuMode.OFFLINE_REST, ShuuchuuMode.STANDBY,
                TransitionTrigger.HARD_TIMEOUT_FAILSAFE,
            ),
        )
    }

    @Test
    fun br04_prepareSleepMasukDariStandbyFocusReward() {
        for (from in listOf(ShuuchuuMode.STANDBY, ShuuchuuMode.FOCUS, ShuuchuuMode.REWARD)) {
            assertAllowed(
                ShuuchuuStateMachine.evaluate(
                    from, ShuuchuuMode.PREPARE_SLEEP,
                    TransitionTrigger.PREPARE_SLEEP_DUE,
                ),
            )
        }
        // Bukan dari fase kunci lain.
        for (from in listOf(ShuuchuuMode.OFFLINE_REST, ShuuchuuMode.COOLDOWN)) {
            assertRejected(
                ShuuchuuStateMachine.evaluate(
                    from, ShuuchuuMode.PREPARE_SLEEP,
                    TransitionTrigger.PREPARE_SLEEP_DUE,
                ),
            )
        }
        // Kembali ke STANDBY saat jam bangun.
        assertAllowed(
            ShuuchuuStateMachine.evaluate(
                ShuuchuuMode.PREPARE_SLEEP, ShuuchuuMode.STANDBY,
                TransitionTrigger.WAKE_TIME_REACHED,
            ),
        )
    }

    @Test
    fun transisiIlegalLainDitolakEksplisit() {
        // STANDBY tidak bisa langsung ke fase tengah.
        for (to in listOf(
            ShuuchuuMode.OFFLINE_REST, ShuuchuuMode.REWARD, ShuuchuuMode.COOLDOWN,
        )) {
            assertRejected(
                ShuuchuuStateMachine.evaluate(
                    ShuuchuuMode.STANDBY, to, TransitionTrigger.USER_START,
                ),
            )
        }
        // Mode sama ditolak.
        assertRejected(
            ShuuchuuStateMachine.evaluate(
                ShuuchuuMode.FOCUS, ShuuchuuMode.FOCUS, TransitionTrigger.USER_START,
            ),
        )
        // COOLDOWN hanya ke STANDBY.
        assertRejected(
            ShuuchuuStateMachine.evaluate(
                ShuuchuuMode.COOLDOWN, ShuuchuuMode.FOCUS,
                TransitionTrigger.PHASE_TIMER_FINISHED,
            ),
        )
        // Parameter siklus tidak valid ditolak, bukan crash diam-diam.
        assertRejected(
            ShuuchuuStateMachine.evaluate(
                ShuuchuuMode.OFFLINE_REST, ShuuchuuMode.REWARD,
                TransitionTrigger.PHASE_TIMER_FINISHED,
                cycleIndex = 3, cyclesPerBlock = 2,
            ),
        )
        assertNull(ShuuchuuStateMachine.nextModeAfterTimerFinished(ShuuchuuMode.STANDBY))
    }
}
