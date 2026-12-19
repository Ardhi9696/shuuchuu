package com.shuuchuu.app.domain.session

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class NotificationTimerPolicyTest {

    @Test
    fun timerBerjalan_chronometerCountdownTanpaShortText() {
        val display = NotificationTimerPolicy.decide(
            awaitingConfirm = false,
            awaitingFocusDecision = false,
            awaitingRewardGate = false,
            pausedForFlip = false,
            overtime = false,
        )
        assertTrue(display.useChronometer)
        assertTrue(display.countDown)
        // Short text statis ("10m") menimpa chronometer chip; OS
        // harus menghitung mm:ss sendiri dari anchor akhir fase.
        assertNull(display.shortCriticalText)
    }

    @Test
    fun overtime_chronometerCountUpTanpaShortText() {
        val display = NotificationTimerPolicy.decide(
            awaitingConfirm = false,
            awaitingFocusDecision = false,
            awaitingRewardGate = false,
            pausedForFlip = false,
            overtime = true,
        )
        assertTrue(display.useChronometer)
        assertFalse(display.countDown)
        assertNull(display.shortCriticalText)
    }

    @Test
    fun pauseFlip_tampilKeadaanBukanHitungMundur() {
        val display = NotificationTimerPolicy.decide(
            awaitingConfirm = false,
            awaitingFocusDecision = false,
            awaitingRewardGate = false,
            pausedForFlip = true,
            overtime = false,
        )
        assertFalse(display.useChronometer)
        assertEquals("Flip", display.shortCriticalText)
    }

    @Test
    fun menungguConfirm_tampilOkeBukanHitungMundur() {
        val confirm = NotificationTimerPolicy.decide(
            awaitingConfirm = true,
            awaitingFocusDecision = false,
            awaitingRewardGate = false,
            pausedForFlip = false,
            overtime = false,
        )
        val focusDecision = NotificationTimerPolicy.decide(
            awaitingConfirm = false,
            awaitingFocusDecision = true,
            awaitingRewardGate = false,
            pausedForFlip = false,
            overtime = false,
        )
        assertFalse(confirm.useChronometer)
        assertEquals("Oke", confirm.shortCriticalText)
        assertFalse(focusDecision.useChronometer)
        assertEquals("Oke", focusDecision.shortCriticalText)
    }

    @Test
    fun gerbangReward_tampilFocusBukanHitungMundur() {
        val display = NotificationTimerPolicy.decide(
            awaitingConfirm = false,
            awaitingFocusDecision = false,
            awaitingRewardGate = true,
            pausedForFlip = false,
            overtime = false,
        )
        assertFalse(display.useChronometer)
        assertEquals("Focus", display.shortCriticalText)
    }
}
