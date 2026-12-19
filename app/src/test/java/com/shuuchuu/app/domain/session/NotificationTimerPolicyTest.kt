package com.shuuchuu.app.domain.session

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class NotificationTimerPolicyTest {

    @Test
    fun timerBerjalan_shortTextMmSsSisa() {
        val display = NotificationTimerPolicy.decide(
            awaitingConfirm = false,
            awaitingFocusDecision = false,
            awaitingRewardGate = false,
            pausedForFlip = false,
            overtime = false,
            remainingMs = 529_000L,
        )
        assertTrue(display.useChronometer)
        assertTrue(display.countDown)
        // HyperOS tidak meneruskan chronometer ke capsule (1.0.9);
        // short text mm:ss yang terbukti tampil.
        assertEquals("08:49", display.shortCriticalText)
    }

    fun sisaSubDetik_pembulatanCeil() {
        val display = NotificationTimerPolicy.decide(
            awaitingConfirm = false,
            awaitingFocusDecision = false,
            awaitingRewardGate = false,
            pausedForFlip = false,
            overtime = false,
            remainingMs = 59_200L,
        )
        assertEquals("01:00", display.shortCriticalText)
    }

    @Test
    fun overtime_shortTextCountUp() {
        val display = NotificationTimerPolicy.decide(
            awaitingConfirm = false,
            awaitingFocusDecision = false,
            awaitingRewardGate = false,
            pausedForFlip = false,
            overtime = true,
            overtimeSec = 83L,
        )
        assertTrue(display.useChronometer)
        assertFalse(display.countDown)
        assertEquals("+01:23", display.shortCriticalText)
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

    private fun key(remainingMs: Long, screenOn: Boolean, overtimeSec: Long = 0L) =
        NotificationTimerPolicy.updateKey(
            mode = "FOCUS",
            awaitingConfirm = false,
            awaitingFocusDecision = false,
            awaitingRewardGate = false,
            pausedForFlip = false,
            remainingMs = remainingMs,
            overtimeSec = overtimeSec,
            phaseEndEpochMs = 1_000_000L,
            screenOn = screenOn,
        )

    @Test
    fun layarMenyala_kunciBerubahTiapDetikTampil() {
        assertTrue(key(529_000L, screenOn = true) != key(528_000L, screenOn = true))
        // Dalam detik tampil yang sama tidak posting ulang.
        assertEquals(key(528_400L, screenOn = true), key(528_900L, screenOn = true))
    }

    @Test
    fun layarMati_kunciHanyaBerubahPerMenit() {
        assertEquals(key(529_000L, screenOn = false), key(505_000L, screenOn = false))
        assertTrue(key(529_000L, screenOn = false) != key(479_000L, screenOn = false))
    }

    @Test
    fun overtime_kunciPerDetikSaatLayarMenyala() {
        assertTrue(
            key(0L, screenOn = true, overtimeSec = 83L) !=
                key(0L, screenOn = true, overtimeSec = 84L),
        )
        assertEquals(
            key(0L, screenOn = false, overtimeSec = 83L),
            key(0L, screenOn = false, overtimeSec = 119L),
        )
    }
}
