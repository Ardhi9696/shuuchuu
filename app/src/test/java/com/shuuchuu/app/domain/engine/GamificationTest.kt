package com.shuuchuu.app.domain.engine

import com.shuuchuu.app.domain.engine.ExpRankCalculator.PhaseRecord
import com.shuuchuu.app.domain.model.Preset
import com.shuuchuu.app.domain.model.RankTier
import com.shuuchuu.app.domain.model.ShuuchuuMode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class GamificationTest {

    /**
     * Bangun catatan fase satu blok bersih dari preset, persis kontrak
     * PhaseRecord: earnedExp hanya EXP fokus; bonus flat rest/cooldown
     * ditambahkan kalkulator.
     */
    private fun cleanBlockLogs(preset: Preset): List<PhaseRecord> {
        val logs = mutableListOf<PhaseRecord>()
        repeat(preset.cyclesPerBlock) {
            logs += PhaseRecord(
                ShuuchuuMode.FOCUS,
                wasClean = true,
                earnedExp = ExpRankCalculator.calcFocusExp(0, preset.focusMin),
            )
            logs += PhaseRecord(ShuuchuuMode.OFFLINE_REST, wasClean = true, earnedExp = 0)
        }
        logs += PhaseRecord(ShuuchuuMode.REWARD, wasClean = true, earnedExp = 0)
        logs += PhaseRecord(ShuuchuuMode.COOLDOWN, wasClean = true, earnedExp = 0)
        return logs
    }

    /** TC-GM-01: EXP 3 preset bawaan bersih, streak 0%: 280 / 480 / 830. */
    @Test
    fun tcGm01_expTigaPresetBawaan() {
        val expected = mapOf("Anti-Mager" to 280, "Harian" to 480, "Blok" to 830)
        for (preset in Preset.BUILT_INS) {
            val exp = ExpRankCalculator.calcBlockCompletionExp(
                blockLogs = cleanBlockLogs(preset),
                isEmergencyExit = false,
                isRewardBypassed = false,
                streakBonusPct = 0,
            )
            assertEquals("Preset ${preset.name}", expected[preset.name], exp)
        }
    }

    /** TC-GM-02: bonus PREPARE_SLEEP +200 hanya 1x per malam. */
    @Test
    fun tcGm02_bonusPrepareSleepSekaliPerMalam() {
        assertEquals(
            200,
            ExpRankCalculator.calcPrepareSleepExp(
                wasClean = true, alreadyAwardedTonight = false, isEmergencyExit = false,
            ),
        )
        assertEquals(
            0,
            ExpRankCalculator.calcPrepareSleepExp(
                wasClean = true, alreadyAwardedTonight = true, isEmergencyExit = false,
            ),
        )
        assertEquals(
            0,
            ExpRankCalculator.calcPrepareSleepExp(
                wasClean = false, alreadyAwardedTonight = false, isEmergencyExit = false,
            ),
        )
        assertEquals(
            0,
            ExpRankCalculator.calcPrepareSleepExp(
                wasClean = true, alreadyAwardedTonight = false, isEmergencyExit = true,
            ),
        )
    }

    /** TC-GM-03: bonus blok +100 gugur bila REWARD di-bypass / fase kotor. */
    @Test
    fun tcGm03_bonusBlokGugurBilaRewardBypass() {
        val blok = Preset.BUILT_INS.first { it.name == "Blok" }
        val bypassed = ExpRankCalculator.calcBlockCompletionExp(
            blockLogs = cleanBlockLogs(blok),
            isEmergencyExit = false,
            isRewardBypassed = true,
            streakBonusPct = 0,
        )
        assertEquals(830 - 100, bypassed)

        val dirtyRest = cleanBlockLogs(blok).map {
            if (it.mode == ShuuchuuMode.OFFLINE_REST) it.copy(wasClean = false) else it
        }
        val dirty = ExpRankCalculator.calcBlockCompletionExp(
            blockLogs = dirtyRest,
            isEmergencyExit = false,
            isRewardBypassed = false,
            streakBonusPct = 0,
        )
        // Kehilangan 2x bonus rest bersih (100) + bonus blok (100).
        assertEquals(830 - 200, dirty)
    }

    /** TC-GM-04: cap EXP FOCUS 360 menit/hari (3.600 EXP dasar). */
    @Test
    fun tcGm04_capFocus360MenitPerHari() {
        assertEquals(3_600, ExpRankCalculator.calcFocusExp(0, 400))
        assertEquals(3_600, ExpRankCalculator.calcFocusExp(0, 360))
        // Sudah 350 menit hari ini: sesi 30 menit hanya 10 menit yang dihitung.
        assertEquals(100, ExpRankCalculator.calcFocusExp(350, 30))
        // Kuota habis: 0 EXP tambahan.
        assertEquals(0, ExpRankCalculator.calcFocusExp(360, 30))
        assertEquals(0, ExpRankCalculator.calcFocusExp(400, 30))
    }

    /** TC-GM-05: streak +5%/hari, cap +30% di hari ke-6 dan bertahan. */
    @Test
    fun tcGm05_streakNaikSampaiCap30Persen() {
        var streak = 0
        var lastActive = ""
        val expectedBonus = listOf(5, 10, 15, 20, 25, 30, 30)
        for (day in 1..7) {
            val today = "2026-12-%02d".format(day)
            val result = StreakCalculator.evaluate(
                currentStreak = streak,
                lastActiveDateStr = lastActive,
                todayDateStr = today,
                blockCompletedToday = true,
                totalFocusMinToday = 10,
            )
            assertEquals("Hari ke-$day streak", day, result.streak)
            assertEquals("Hari ke-$day bonus", expectedBonus[day - 1], result.bonusPct)
            assertTrue(result.activeToday)
            streak = result.streak
            lastActive = today
        }
    }

    @Test
    fun streakAktifJugaLewat20MenitFokus() {
        val result = StreakCalculator.evaluate(
            currentStreak = 0,
            lastActiveDateStr = "",
            todayDateStr = "2026-12-18",
            blockCompletedToday = false,
            totalFocusMinToday = 20,
        )
        assertEquals(1, result.streak)
        assertEquals(5, result.bonusPct)

        val notYet = StreakCalculator.evaluate(
            currentStreak = 0,
            lastActiveDateStr = "",
            todayDateStr = "2026-12-18",
            blockCompletedToday = false,
            totalFocusMinToday = 19,
        )
        assertEquals(0, notYet.streak)
        assertEquals(0, notYet.bonusPct)
        assertFalse(notYet.activeToday)
    }

    /** TC-GM-06: lewat 1 hari streak reset ke 0%, rank/EXP tidak turun. */
    @Test
    fun tcGm06_lewatSehariStreakResetRankTetap() {
        // Streak 6 hari, terakhir aktif 2026-12-10, hari ini 2026-12-12
        // belum aktif: 11 Des terlewat penuh → bonus kembali 0%.
        val broken = StreakCalculator.evaluate(
            currentStreak = 6,
            lastActiveDateStr = "2026-12-10",
            todayDateStr = "2026-12-12",
            blockCompletedToday = false,
            totalFocusMinToday = 0,
        )
        assertEquals(0, broken.streak)
        assertEquals(0, broken.bonusPct)

        // Aktif lagi setelah jeda: streak mulai dari 1.
        val restarted = StreakCalculator.evaluate(
            currentStreak = 6,
            lastActiveDateStr = "2026-12-10",
            todayDateStr = "2026-12-12",
            blockCompletedToday = true,
            totalFocusMinToday = 10,
        )
        assertEquals(1, restarted.streak)
        assertEquals(5, restarted.bonusPct)

        // Rank all-time tidak mengenal demotion.
        assertEquals(RankTier.MASTER, ExpRankCalculator.resolveRankTier(6_000L))
        assertEquals(RankTier.MASTER, ExpRankCalculator.resolveRankTier(17_999L))
    }

    /** TC-GM-07: ambang 10 rank tepat di threshold dan threshold-1. */
    @Test
    fun tcGm07_ambangSepuluhRank() {
        val tiers = RankTier.entries
        assertEquals(10, tiers.size)
        for ((index, tier) in tiers.withIndex()) {
            assertEquals(tier, ExpRankCalculator.resolveRankTier(tier.thresholdExp))
            if (index > 0) {
                assertEquals(
                    tiers[index - 1],
                    ExpRankCalculator.resolveRankTier(tier.thresholdExp - 1),
                )
            }
        }
        assertEquals(
            listOf(0L, 1_500L, 6_000L, 18_000L, 40_000L, 85_000L, 160_000L, 270_000L, 420_000L, 650_000L),
            tiers.map { it.thresholdExp },
        )
    }

    /** TC-GM-08: season rollover pada hari ke-90. */
    @Test
    fun tcGm08_seasonRolloverHariKe90() {
        val before = ExpRankCalculator.checkSeasonRollover(
            currentDateStr = "2027-03-17", // 89 hari setelah 2026-12-18
            seasonStartDateStr = "2026-12-18",
            currentSeasonId = 1,
            seasonExp = 7_500L,
        )
        assertFalse(before.shouldRollover)

        val rollover = ExpRankCalculator.checkSeasonRollover(
            currentDateStr = "2027-03-18", // tepat 90 hari
            seasonStartDateStr = "2026-12-18",
            currentSeasonId = 1,
            seasonExp = 7_500L,
        )
        assertTrue(rollover.shouldRollover)
        assertEquals(2, rollover.newSeasonId)
        assertEquals("2027-03-18", rollover.newSeasonStartDate)
        assertEquals(RankTier.MASTER, rollover.archivedPeakRank)
        assertEquals(7_500L, rollover.archivedTotalExp)
    }

    /** TC-GM-09: floor nol — EXP akhir tidak pernah negatif. */
    @Test
    fun tcGm09_floorNol() {
        assertEquals(0, ExpRankCalculator.applyEmergencyPenalty(0))
        assertEquals(0, ExpRankCalculator.applyEmergencyPenalty(-100))
        assertEquals(140, ExpRankCalculator.applyEmergencyPenalty(280))

        val emergency = ExpRankCalculator.calcBlockCompletionExp(
            blockLogs = cleanBlockLogs(Preset.BUILT_INS.first()),
            isEmergencyExit = true,
            isRewardBypassed = false,
            streakBonusPct = 0,
        )
        // Log blok utuh sampai COOLDOWN: bonus blok ikut terhitung lalu
        // dipotong 50% (TC-EE-05): (100 + 50 + 30 + 100) / 2 = 140.
        assertEquals(140, emergency)
        assertTrue(emergency >= 0)

        val empty = ExpRankCalculator.calcBlockCompletionExp(
            blockLogs = emptyList(),
            isEmergencyExit = true,
            isRewardBypassed = false,
            streakBonusPct = 30,
        )
        assertEquals(0, empty)
    }

    @Test
    fun bonusStreakDiterapkanPadaTotalBlok() {
        val harian = Preset.BUILT_INS.first { it.name == "Harian" }
        val withStreak = ExpRankCalculator.calcBlockCompletionExp(
            blockLogs = cleanBlockLogs(harian),
            isEmergencyExit = false,
            isRewardBypassed = false,
            streakBonusPct = 30,
        )
        assertEquals((480 * 1.30).toInt(), withStreak)
    }
}
