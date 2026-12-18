package com.shuuchuu.app.domain.engine

import com.shuuchuu.app.domain.model.RankTier
import com.shuuchuu.app.domain.model.ShuuchuuMode
import java.time.LocalDate
import java.time.temporal.ChronoUnit

/**
 * Kalkulator EXP, rank, dan season (BR-19 s.d. BR-24).
 *
 * Formula dasar:
 * - FOCUS +10 EXP/menit (hanya bila sesi ≥ 10 menit, BR-08; overtime
 *   dihitung sampai batas +30 menit oleh TimerEngine).
 * - OFFLINE_REST bersih +50 EXP flat, COOLDOWN bersih +30 EXP flat.
 * - Bonus blok utuh +100 EXP bila seluruh fase bersih, tanpa emergency
 *   exit, dan REWARD tidak di-bypass.
 * - REWARD 0 EXP. PREPARE_SLEEP bersih +200 EXP, maks 1x per malam.
 * - EXP FOCUS harian dibatasi 360 menit (BR-20); EXP tidak pernah
 *   negatif (BR-24).
 *
 * Contoh wajib (streak 0%): Anti-Mager 280, Harian 480, Blok 830 EXP.
 */
object ExpRankCalculator {

    const val DAILY_FOCUS_EXP_CAP_MINUTES = 360
    const val EXP_PER_FOCUS_MINUTE = 10
    const val MINIMUM_FOCUS_MINUTES_FOR_EXP = 10
    const val CLEAN_REST_EXP = 50
    const val CLEAN_COOLDOWN_EXP = 30
    const val BLOCK_COMPLETION_BONUS_EXP = 100
    const val PREPARE_SLEEP_EXP = 200
    const val SEASON_LENGTH_DAYS = 90L

    /** Fase yang wajib tercatat agar bonus blok utuh berlaku. */
    private val REQUIRED_BLOCK_MODES = listOf(
        ShuuchuuMode.FOCUS,
        ShuuchuuMode.OFFLINE_REST,
        ShuuchuuMode.REWARD,
        ShuuchuuMode.COOLDOWN,
    )

    /**
     * EXP fokus satu sesi terhadap kuota harian 360 menit (BR-20).
     * Sesi di bawah 10 menit memberi 0 EXP (BR-08).
     *
     * @param focusMinutesTodayBefore total menit fokus yang sudah
     *   menghasilkan EXP hari ini sebelum sesi ini.
     * @param sessionMinutesWithOvertimeCap menit sesi ini, overtime sudah
     *   dibatasi +30 menit oleh pemanggil/TimerEngine.
     */
    fun calcFocusExp(focusMinutesTodayBefore: Int, sessionMinutesWithOvertimeCap: Int): Int {
        if (sessionMinutesWithOvertimeCap < MINIMUM_FOCUS_MINUTES_FOR_EXP) return 0
        val remainingQuota = (DAILY_FOCUS_EXP_CAP_MINUTES - focusMinutesTodayBefore)
            .coerceAtLeast(0)
        val eligibleMinutes = sessionMinutesWithOvertimeCap.coerceAtMost(remainingQuota)
        return eligibleMinutes * EXP_PER_FOCUS_MINUTE
    }

    /**
     * Satu fase tercatat dalam blok. Kontrak [earnedExp]: hanya EXP yang
     * sudah dihitung per fase (FOCUS dari [calcFocusExp]; REWARD 0).
     * Bonus flat OFFLINE_REST/COOLDOWN bersih ditambahkan oleh
     * [calcBlockCompletionExp], jadi earnedExp kedua fase itu harus 0
     * agar tidak terhitung ganda.
     */
    data class PhaseRecord(
        val mode: ShuuchuuMode,
        val wasClean: Boolean,
        val earnedExp: Int,
    )

    /**
     * Total EXP penyelesaian satu blok (BR-17, BR-19, BR-24).
     *
     * Bonus streak diterapkan pada total dasar; emergency exit memotong
     * 50% EXP blok berjalan saja, dan hasil akhir tidak pernah negatif.
     *
     * Bonus blok utuh hanya bila seluruh fase blok tercatat (FOCUS,
     * OFFLINE_REST, REWARD, COOLDOWN) dan bersih. Emergency exit yang
     * terjadi di COOLDOWN — blok sudah utuh sampai fase penutup — tetap
     * menghitung bonus itu sebelum dipotong 50% (TC-EE-05: Harian
     * emergency di COOLDOWN = 480 / 2 = 240 EXP); emergency sebelum
     * COOLDOWN tidak mendapat bonus karena blok belum utuh.
     */
    fun calcBlockCompletionExp(
        blockLogs: List<PhaseRecord>,
        isEmergencyExit: Boolean,
        isRewardBypassed: Boolean,
        streakBonusPct: Int,
    ): Int {
        var baseExp = 0
        var allPhasesClean = true

        for (log in blockLogs) {
            baseExp += log.earnedExp
            if (!log.wasClean) allPhasesClean = false
            when {
                log.mode == ShuuchuuMode.OFFLINE_REST && log.wasClean ->
                    baseExp += CLEAN_REST_EXP
                log.mode == ShuuchuuMode.COOLDOWN && log.wasClean ->
                    baseExp += CLEAN_COOLDOWN_EXP
            }
        }

        val blockComplete = REQUIRED_BLOCK_MODES.all { mode ->
            blockLogs.any { it.mode == mode }
        }
        if (allPhasesClean && !isRewardBypassed && blockComplete) {
            baseExp += BLOCK_COMPLETION_BONUS_EXP
        }

        val totalWithStreak = (baseExp * (1.0 + streakBonusPct / 100.0)).toInt()

        return if (isEmergencyExit) {
            applyEmergencyPenalty(totalWithStreak)
        } else {
            totalWithStreak.coerceAtLeast(0)
        }
    }

    /** Penalti emergency exit: potong 50%, floor 0 (BR-17, BR-24). */
    fun applyEmergencyPenalty(exp: Int): Int = (exp * 0.5).toInt().coerceAtLeast(0)

    /**
     * Bonus PREPARE_SLEEP +200 EXP (BR-19): hanya bila bersih, belum
     * diberikan malam ini (maks 1x per sleep_night_date), dan bukan
     * emergency exit (yang membatalkan bonus malam tersebut, BR-17).
     */
    fun calcPrepareSleepExp(
        wasClean: Boolean,
        alreadyAwardedTonight: Boolean,
        isEmergencyExit: Boolean,
    ): Int =
        if (isEmergencyExit || !wasClean || alreadyAwardedTonight) 0 else PREPARE_SLEEP_EXP

    /** Rank all-time dari total EXP (BR-22); tidak ada demotion. */
    fun resolveRankTier(allTimeExp: Long): RankTier = RankTier.forExp(allTimeExp)

    data class SeasonRolloverResult(
        val shouldRollover: Boolean,
        val newSeasonId: Int,
        val newSeasonStartDate: String,
        val archivedPeakRank: RankTier?,
        val archivedTotalExp: Long,
    )

    /**
     * Evaluasi rollover season 90 hari (BR-23). Saat rollover, season_exp
     * direset pemanggil ke 0 dan hasil ini diarsipkan ke season_archives;
     * all_time_exp tidak pernah direset.
     */
    fun checkSeasonRollover(
        currentDateStr: String,
        seasonStartDateStr: String,
        currentSeasonId: Int,
        seasonExp: Long,
    ): SeasonRolloverResult {
        val startDate = LocalDate.parse(seasonStartDateStr)
        val currentDate = LocalDate.parse(currentDateStr)
        val daysElapsed = ChronoUnit.DAYS.between(startDate, currentDate)

        return if (daysElapsed >= SEASON_LENGTH_DAYS) {
            SeasonRolloverResult(
                shouldRollover = true,
                newSeasonId = currentSeasonId + 1,
                newSeasonStartDate = currentDateStr,
                archivedPeakRank = resolveRankTier(seasonExp),
                archivedTotalExp = seasonExp,
            )
        } else {
            SeasonRolloverResult(
                shouldRollover = false,
                newSeasonId = currentSeasonId,
                newSeasonStartDate = seasonStartDateStr,
                archivedPeakRank = null,
                archivedTotalExp = 0L,
            )
        }
    }
}
