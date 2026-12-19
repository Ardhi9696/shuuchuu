package com.shuuchuu.app.domain.oslogic

import com.shuuchuu.app.domain.model.ShuuchuuMode

import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Flip grace BR-15 dan jadwal Prepare Sleep BR-04/BR-26/BR-30. */
class FlipAndSleepTest {

    @Test
    fun `BR-15 ambang telungkup gravitasi`() {
        assertTrue(FlipGraceTracker.isFaceDown(0f, 0f, -9.8f))
        assertTrue(FlipGraceTracker.isFaceDown(3.9f, -3.9f, -8.1f))
        assertFalse(FlipGraceTracker.isFaceDown(0f, 0f, 9.8f))
        assertFalse(FlipGraceTracker.isFaceDown(0f, 0f, -8.0f))
        assertFalse(FlipGraceTracker.isFaceDown(4.0f, 0f, -9.8f))
        assertFalse(FlipGraceTracker.isFaceDown(0f, -4.5f, -9.8f))
    }

    @Test
    fun `BR-15 peringatan detik 2 dan 8 lalu hangus detik 10`() {
        val tracker = FlipGraceTracker()
        assertEquals(FlipEvent.NONE, tracker.onSample(faceDown = true, nowMs = 0L))
        assertEquals(FlipEvent.NONE, tracker.onSample(faceDown = false, nowMs = 1_000L))
        assertTrue(tracker.isLifted)
        assertEquals(FlipEvent.WARN, tracker.onSample(faceDown = false, nowMs = 3_000L))
        assertEquals(FlipEvent.NONE, tracker.onSample(faceDown = false, nowMs = 5_000L))
        assertEquals(FlipEvent.WARN, tracker.onSample(faceDown = false, nowMs = 9_000L))
        assertEquals(
            FlipEvent.GRACE_EXPIRED,
            tracker.onSample(faceDown = false, nowMs = 11_000L),
        )
        assertTrue(tracker.expired)
        // Sekali hangus tetap hangus sampai reset fase berikutnya.
        assertEquals(FlipEvent.NONE, tracker.onSample(faceDown = true, nowMs = 12_000L))
        assertTrue(tracker.expired)
        tracker.reset()
        assertFalse(tracker.expired)
    }

    @Test
    fun `BR-15 balik sebelum batas membatalkan grace`() {
        val tracker = FlipGraceTracker()
        tracker.onSample(faceDown = false, nowMs = 0L)
        assertEquals(FlipEvent.WARN, tracker.onSample(faceDown = false, nowMs = 2_500L))
        assertEquals(FlipEvent.NONE, tracker.onSample(faceDown = true, nowMs = 4_000L))
        assertFalse(tracker.isLifted)
        assertNull(tracker.remainingGraceMs(4_000L))
        // Terangkat lagi: hitungan mulai dari nol.
        tracker.onSample(faceDown = false, nowMs = 10_000L)
        assertEquals(9_000L, tracker.remainingGraceMs(11_000L))
        assertFalse(tracker.expired)
    }

    @Test
    fun `BR-04 jendela tidur standar lintas tengah malam`() {
        val window = SleepScheduleCalculator.windowForBedtimeDate(
            bedtimeDate = LocalDate.of(2026, 12, 18),
            bedtime = LocalTime.of(23, 0),
            preDurationMin = 60,
            wakeTime = LocalTime.of(6, 0),
        )
        assertEquals(LocalDateTime.of(2026, 12, 18, 21, 45), window.reminderAt)
        assertEquals(LocalDateTime.of(2026, 12, 18, 22, 0), window.lockStartAt)
        assertEquals(LocalDateTime.of(2026, 12, 19, 6, 0), window.wakeAt)
        assertEquals(LocalDate.of(2026, 12, 18), window.nightDate)
        assertEquals(8L * 3600L, window.lockDurationSec)
        assertTrue(window.contains(LocalDateTime.of(2026, 12, 19, 3, 0)))
        assertFalse(window.contains(LocalDateTime.of(2026, 12, 19, 6, 0)))
    }

    @Test
    fun `BR-04 bedtime lewat tengah malam dan pre duration menyeberang hari`() {
        val window = SleepScheduleCalculator.windowForBedtimeDate(
            bedtimeDate = LocalDate.of(2026, 12, 19),
            bedtime = LocalTime.of(0, 30),
            preDurationMin = 90,
            wakeTime = LocalTime.of(7, 0),
        )
        assertEquals(LocalDateTime.of(2026, 12, 18, 23, 0), window.lockStartAt)
        assertEquals(LocalDateTime.of(2026, 12, 19, 7, 0), window.wakeAt)
        // Night date = tanggal mulai kunci (BR-26).
        assertEquals(LocalDate.of(2026, 12, 18), window.nightDate)
    }

    @Test
    fun `BR-04 next window memilih jendela berjalan atau terdekat`() {
        val bedtime = LocalTime.of(23, 0)
        val wake = LocalTime.of(6, 0)
        // Siang hari: jendela malam ini.
        val afternoon = SleepScheduleCalculator.nextWindow(
            now = LocalDateTime.of(2026, 12, 18, 15, 0),
            bedtime = bedtime, preDurationMin = 60, wakeTime = wake,
        )
        assertEquals(LocalDateTime.of(2026, 12, 18, 22, 0), afternoon.lockStartAt)
        // Dini hari di dalam kunci: jendela yang sedang berjalan.
        val earlyMorning = SleepScheduleCalculator.nextWindow(
            now = LocalDateTime.of(2026, 12, 19, 3, 0),
            bedtime = bedtime, preDurationMin = 60, wakeTime = wake,
        )
        assertEquals(LocalDateTime.of(2026, 12, 18, 22, 0), earlyMorning.lockStartAt)
        assertEquals(LocalDateTime.of(2026, 12, 19, 6, 0), earlyMorning.wakeAt)
        // Setelah bangun: jendela malam berikutnya.
        val morning = SleepScheduleCalculator.nextWindow(
            now = LocalDateTime.of(2026, 12, 19, 7, 0),
            bedtime = bedtime, preDurationMin = 60, wakeTime = wake,
        )
        assertEquals(LocalDateTime.of(2026, 12, 19, 22, 0), morning.lockStartAt)
        // Antara pengingat dan mulai kunci: tetap jendela malam ini.
        val reminderWindow = SleepScheduleCalculator.nextWindow(
            now = LocalDateTime.of(2026, 12, 18, 21, 50),
            bedtime = bedtime, preDurationMin = 60, wakeTime = wake,
        )
        assertEquals(LocalDateTime.of(2026, 12, 18, 22, 0), reminderWindow.lockStartAt)
    }

    @Test
    fun `BR-04 snooze hanya sekali per malam`() {
        val night = LocalDate.of(2026, 12, 18)
        assertTrue(SleepScheduleCalculator.canSnooze("", night))
        assertTrue(SleepScheduleCalculator.canSnooze("2026-12-17", night))
        assertFalse(SleepScheduleCalculator.canSnooze("2026-12-18", night))
        assertEquals(
            LocalDateTime.of(2026, 12, 18, 22, 10),
            SleepScheduleCalculator.snoozeUntil(
                LocalDateTime.of(2026, 12, 18, 22, 0),
            ),
        )
    }

    @Test
    fun `BR-09 durasi kunci tidur dibatasi 10 jam`() {
        val window = SleepScheduleCalculator.windowForBedtimeDate(
            bedtimeDate = LocalDate.of(2026, 12, 18),
            bedtime = LocalTime.of(20, 0),
            preDurationMin = 90,
            wakeTime = LocalTime.of(12, 0),
        )
        assertEquals(SleepWindow.MAX_LOCK_SEC, window.lockDurationSec)
    }

    @Test
    fun `flip wajib grace lalu getar sampai telungkup`() {
        fun decide(
            faceDown: Boolean?,
            since: Long?,
            now: Long,
            flipped: Boolean = false,
            call: Boolean = false,
            enabled: Boolean = true,
            mode: ShuuchuuMode = ShuuchuuMode.OFFLINE_REST,
        ) = RequiredFlipPolicy.decide(
            enabled, mode, faceDown, since, now, call, flipped,
        )
        assertEquals(RequiredFlipDecision.PAUSED_GRACE, decide(false, 0L, 9_999L))
        assertEquals(RequiredFlipDecision.PAUSED_BUZZ, decide(false, 0L, 10_000L))
        assertEquals(RequiredFlipDecision.QUIET, decide(true, 0L, 20_000L))
        // Diangkat lagi: grace pendek 5 detik lalu getar lagi.
        assertEquals(
            RequiredFlipDecision.PAUSED_GRACE,
            decide(false, 20_000L, 24_999L, flipped = true),
        )
        assertEquals(
            RequiredFlipDecision.PAUSED_BUZZ,
            decide(false, 20_000L, 25_000L, flipped = true),
        )
        assertEquals(
            RequiredFlipDecision.QUIET,
            decide(false, 0L, 99_000L, call = true),
        )
        assertEquals(
            RequiredFlipDecision.QUIET,
            decide(false, 0L, 99_000L, enabled = false),
        )
        assertEquals(
            RequiredFlipDecision.QUIET,
            decide(false, 0L, 99_000L, mode = ShuuchuuMode.FOCUS),
        )
        // Emergency Exit terbuka: timer tetap pause, getar mati total
        // walau grace lama lewat; dialog tutup -> getar normal lagi.
        assertEquals(
            RequiredFlipDecision.PAUSED_GRACE,
            RequiredFlipPolicy.decide(
                enabled = true,
                mode = ShuuchuuMode.OFFLINE_REST,
                faceDown = false,
                liftedSinceMs = 0L,
                nowMs = 99_000L,
                callActive = false,
                hasFlippedThisPhase = false,
                emergencyExitOpen = true,
            ),
        )
        assertEquals(
            RequiredFlipDecision.PAUSED_BUZZ,
            RequiredFlipPolicy.decide(
                enabled = true,
                mode = ShuuchuuMode.OFFLINE_REST,
                faceDown = false,
                liftedSinceMs = 0L,
                nowMs = 99_000L,
                callActive = false,
                hasFlippedThisPhase = false,
                emergencyExitOpen = false,
            ),
        )
    }
}
