package com.shuuchuu.app.domain.oslogic

import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime

/**
 * Satu jendela PREPARE_SLEEP terjadwal (BR-04, BR-26):
 * pengingat H-15 → kunci mulai (bedtime − preDuration) → jam bangun.
 * [nightDate] adalah tanggal dimulainya mode malam; seluruh durasi
 * malam diatribusikan ke tanggal ini walau melewati tengah malam.
 */
data class SleepWindow(
    val reminderAt: LocalDateTime,
    val lockStartAt: LocalDateTime,
    val bedtimeAt: LocalDateTime,
    val wakeAt: LocalDateTime,
    val nightDate: LocalDate,
) {
    /** Durasi kunci penuh dari mulai sampai bangun, dalam detik. */
    val lockDurationSec: Long
        get() = java.time.Duration.between(lockStartAt, wakeAt).seconds
            .coerceIn(0L, MAX_LOCK_SEC)

    fun contains(moment: LocalDateTime): Boolean =
        !moment.isBefore(lockStartAt) && moment.isBefore(wakeAt)

    companion object {
        /** Hard-timeout PREPARE_SLEEP 10 jam (BR-09). */
        const val MAX_LOCK_SEC = 36_000L
        const val REMINDER_BEFORE_MIN = 15L
    }
}

/**
 * Kalkulator jadwal Prepare Sleep murni (BR-04, BR-30): semua hitungan
 * dalam waktu lokal perangkat, jadi perubahan zona waktu cukup
 * menjadwalkan ulang dari preferensi yang sama.
 */
object SleepScheduleCalculator {

    /**
     * Jendela untuk tanggal bedtime tertentu. Jam bangun adalah
     * kemunculan pertama [wakeTime] setelah bedtime, sehingga
     * bedtime 23:00 → bangun 06:00 besoknya dan bedtime 00:30 →
     * bangun 07:00 hari yang sama sama-sama benar.
     */
    fun windowForBedtimeDate(
        bedtimeDate: LocalDate,
        bedtime: LocalTime,
        preDurationMin: Int,
        wakeTime: LocalTime,
    ): SleepWindow {
        val bedtimeAt = LocalDateTime.of(bedtimeDate, bedtime)
        val lockStartAt = bedtimeAt.minusMinutes(preDurationMin.toLong())
        var wakeAt = LocalDateTime.of(bedtimeDate, wakeTime)
        if (!wakeAt.isAfter(bedtimeAt)) {
            wakeAt = wakeAt.plusDays(1)
        }
        return SleepWindow(
            reminderAt = lockStartAt.minusMinutes(SleepWindow.REMINDER_BEFORE_MIN),
            lockStartAt = lockStartAt,
            bedtimeAt = bedtimeAt,
            wakeAt = wakeAt,
            nightDate = lockStartAt.toLocalDate(),
        )
    }

    /**
     * Jendela berikutnya yang relevan pada [now]: jendela yang sedang
     * berjalan bila [now] di dalamnya, selain itu jendela terdekat
     * yang pengingatnya belum lewat.
     */
    fun nextWindow(
        now: LocalDateTime,
        bedtime: LocalTime,
        preDurationMin: Int,
        wakeTime: LocalTime,
    ): SleepWindow {
        // Bedtime kemarin bisa menghasilkan jendela yang masih berjalan
        // dini hari ini (mis. kunci 22:00–06:00).
        for (offset in -1L..2L) {
            val window = windowForBedtimeDate(
                bedtimeDate = now.toLocalDate().plusDays(offset),
                bedtime = bedtime,
                preDurationMin = preDurationMin,
                wakeTime = wakeTime,
            )
            // Jendela pertama yang jam bangunnya belum lewat: mencakup
            // sebelum pengingat, antara pengingat dan mulai kunci,
            // dan di dalam kunci itu sendiri.
            if (window.wakeAt.isAfter(now)) {
                return window
            }
        }
        // Tidak terjangkau secara matematis; jaga-jaga eksplisit.
        return windowForBedtimeDate(
            bedtimeDate = now.toLocalDate().plusDays(1),
            bedtime = bedtime,
            preDurationMin = preDurationMin,
            wakeTime = wakeTime,
        )
    }

    /** Snooze hanya 1× per malam (BR-04). */
    fun canSnooze(snoozeUsedDate: String, nightDate: LocalDate): Boolean =
        snoozeUsedDate != nightDate.toString()

    /** Akhir snooze 10 menit dari [now]. */
    fun snoozeUntil(now: LocalDateTime): LocalDateTime =
        now.plusMinutes(SNOOZE_MINUTES)

    const val SNOOZE_MINUTES = 10L

    /** Batas prompt intersep FOCUS sebelum masuk tidur paksa: 1 menit. */
    const val PROMPT_TIMEOUT_SEC = 60L
}
