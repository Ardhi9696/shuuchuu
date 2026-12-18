package com.shuuchuu.app.domain.engine

import java.time.LocalDate
import java.time.temporal.ChronoUnit
import kotlin.math.min

/**
 * Streak harian (BR-21).
 *
 * Satu hari kalender dihitung aktif bila user menyelesaikan minimal 1 blok
 * utuh (termasuk Anti-Mager) atau total FOCUS ≥ 20 menit. Bonus EXP harian
 * +5% per hari beruntun, dibatasi +30% (tercapai hari ke-6, bertahan di
 * hari ke-7 dan seterusnya). Satu hari terlewat mengembalikan bonus ke 0%,
 * tetapi all-time EXP dan rank tidak pernah berkurang.
 */
object StreakCalculator {

    const val BONUS_PCT_PER_DAY = 5
    const val MAX_BONUS_PCT = 30
    const val MIN_FOCUS_MINUTES_FOR_ACTIVE_DAY = 20

    data class StreakResult(
        val streak: Int,
        val bonusPct: Int,
        /** True bila target hari ini sudah tercapai. */
        val activeToday: Boolean,
    )

    fun bonusPctForStreak(streak: Int): Int =
        min(streak.coerceAtLeast(0) * BONUS_PCT_PER_DAY, MAX_BONUS_PCT)

    fun isActiveDay(blockCompletedToday: Boolean, totalFocusMinToday: Int): Boolean =
        blockCompletedToday || totalFocusMinToday >= MIN_FOCUS_MINUTES_FOR_ACTIVE_DAY

    /**
     * Evaluasi streak pada [todayDateStr] (ISO yyyy-MM-dd).
     *
     * - Target tercapai: streak naik bila kemarin aktif, mulai dari 1 bila
     *   ini hari aktif pertama atau setelah jeda ≥ 2 hari, tetap bila hari
     *   ini sudah tercatat aktif.
     * - Target belum tercapai: streak masih hidup bila hari aktif terakhir
     *   adalah kemarin/hari ini; bila sudah ada satu hari penuh terlewat,
     *   streak putus dan bonus kembali 0%.
     */
    fun evaluate(
        currentStreak: Int,
        lastActiveDateStr: String,
        todayDateStr: String,
        blockCompletedToday: Boolean,
        totalFocusMinToday: Int,
    ): StreakResult {
        val activeToday = isActiveDay(blockCompletedToday, totalFocusMinToday)

        if (lastActiveDateStr.isEmpty()) {
            return if (activeToday) {
                StreakResult(streak = 1, bonusPct = bonusPctForStreak(1), activeToday = true)
            } else {
                StreakResult(streak = 0, bonusPct = 0, activeToday = false)
            }
        }

        val daysBetween = ChronoUnit.DAYS.between(
            LocalDate.parse(lastActiveDateStr),
            LocalDate.parse(todayDateStr),
        )

        return if (activeToday) {
            val newStreak = when {
                daysBetween == 0L -> currentStreak.coerceAtLeast(1)
                daysBetween == 1L -> currentStreak + 1
                else -> 1
            }
            StreakResult(
                streak = newStreak,
                bonusPct = bonusPctForStreak(newStreak),
                activeToday = true,
            )
        } else {
            // Belum aktif hari ini: streak hanya putus setelah satu hari
            // penuh terlewat (hari aktif terakhir >= 2 hari lalu).
            if (daysBetween >= 2L) {
                StreakResult(streak = 0, bonusPct = 0, activeToday = false)
            } else {
                StreakResult(
                    streak = currentStreak,
                    bonusPct = bonusPctForStreak(currentStreak),
                    activeToday = false,
                )
            }
        }
    }
}
