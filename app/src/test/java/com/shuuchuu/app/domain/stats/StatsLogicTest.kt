package com.shuuchuu.app.domain.stats

import com.shuuchuu.app.domain.model.Preset
import com.shuuchuu.app.domain.oslogic.AppRuleFlags
import java.time.LocalDate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Test logic murni M4: agregasi, heatmap, rasio, season, app list. */
class StatsLogicTest {

    private val today: LocalDate = LocalDate.of(2026, 12, 18)

    private fun day(offset: Long, focus: Int, blocks: Int = 0, exp: Long = 0) =
        DaySummary(
            date = today.plusDays(offset),
            focusMin = focus,
            completedBlocks = blocks,
            earnedExp = exp,
        )

    @Test
    fun levelHeatmapBatasPersisDok02() {
        assertEquals(0, StatsLogic.heatmapLevel(0))
        assertEquals(0, StatsLogic.heatmapLevel(-5))
        assertEquals(1, StatsLogic.heatmapLevel(1))
        assertEquals(1, StatsLogic.heatmapLevel(29))
        assertEquals(2, StatsLogic.heatmapLevel(30))
        assertEquals(2, StatsLogic.heatmapLevel(59))
        assertEquals(3, StatsLogic.heatmapLevel(60))
        assertEquals(3, StatsLogic.heatmapLevel(119))
        assertEquals(4, StatsLogic.heatmapLevel(120))
        assertEquals(4, StatsLogic.heatmapLevel(360))
    }

    @Test
    fun agregasiMingguanMengisiHariKosong() {
        val summaries = listOf(
            day(0, focus = 60, blocks = 2, exp = 960),
            day(-2, focus = 30, blocks = 1, exp = 480),
            day(-10, focus = 999, blocks = 9, exp = 9_999),
        )
        val week = StatsLogic.lastSevenDays(summaries, today)
        assertEquals(7, week.days.size)
        assertEquals(today.minusDays(6), week.days.first().date)
        assertEquals(today, week.days.last().date)
        assertEquals(90, week.totalFocusMin)
        assertEquals(3, week.totalBlocks)
        assertEquals(1_440L, week.totalExp)
        assertEquals(2, week.activeDays)
        assertEquals(today, week.bestDay?.date)
        assertEquals(90.0 / 7, week.averageFocusMinPerDay, 0.001)
    }

    @Test
    fun agregasiBulananDariTanggalSatu() {
        val summaries = listOf(
            day(0, focus = 10),
            day(-17, focus = 20), // 1 Des 2026
            day(-18, focus = 500), // 30 Nov, di luar bulan
        )
        val month = StatsLogic.currentMonth(summaries, today)
        assertEquals(18, month.days.size)
        assertEquals(LocalDate.of(2026, 12, 1), month.days.first().date)
        assertEquals(30, month.totalFocusMin)
    }

    @Test
    fun heatmap365HariUtuh() {
        val days = StatsLogic.last365Days(listOf(day(0, focus = 120)), today)
        assertEquals(365, days.size)
        assertEquals(today.minusDays(364), days.first().date)
        assertEquals(120, days.last().focusMin)
        assertEquals(364, days.count { it.focusMin == 0 })
    }

    @Test
    fun rasioBelajar() {
        assertNull(StatsLogic.learningRatioPct(0, 0L))
        assertEquals(100, StatsLogic.learningRatioPct(60, 0L))
        assertEquals(0, StatsLogic.learningRatioPct(0, 60_000L))
        // 60 mnt belajar vs 60 mnt screen time = 50%.
        assertEquals(50, StatsLogic.learningRatioPct(60, 3_600_000L))
        // 90 vs 30 = 75%.
        assertEquals(75, StatsLogic.learningRatioPct(90, 1_800_000L))
    }

    @Test
    fun countdownSeason90Hari() {
        val start = LocalDate.of(2026, 12, 1)
        val countdown = StatsLogic.seasonCountdown(start, today)
        assertEquals(17L, countdown.daysElapsed)
        assertEquals(73L, countdown.daysRemaining)
        assertEquals(LocalDate.of(2027, 3, 1), countdown.endDate)

        val overdue = StatsLogic.seasonCountdown(start, start.plusDays(200))
        assertEquals(0L, overdue.daysRemaining)
    }

    @Test
    fun kategoriAplikasiEksklusifDanPengecualianMenang() {
        assertEquals(AppCategory.NONE, AppListLogic.categoryOf(null))
        assertEquals(
            AppCategory.BLOCKED,
            AppListLogic.categoryOf(AppRuleFlags(blockedInFocus = true)),
        )
        assertEquals(
            AppCategory.NOTIF_MUTED,
            AppListLogic.categoryOf(AppRuleFlags(notifMuted = true)),
        )
        assertEquals(
            AppCategory.ALWAYS_ALLOWED,
            AppListLogic.categoryOf(
                AppRuleFlags(blockedInFocus = true, alwaysAllowed = true),
            ),
        )
        AppCategory.entries.forEach { category ->
            assertEquals(
                category,
                AppListLogic.categoryOf(AppListLogic.flagsFor(category)),
            )
        }
    }

    @Test
    fun filterAppListTigaKategori() {
        val apps = listOf("a.app", "b.app", "c.app", "d.app")
        val rules = mapOf(
            "a.app" to AppRuleFlags(blockedInFocus = true),
            "b.app" to AppRuleFlags(notifMuted = true),
            "c.app" to AppRuleFlags(alwaysAllowed = true),
        )
        fun filter(category: AppCategory?) = AppListLogic.filterByCategory(
            apps, { it }, rules, category,
        )
        assertEquals(apps, filter(null))
        assertEquals(listOf("a.app"), filter(AppCategory.BLOCKED))
        assertEquals(listOf("b.app"), filter(AppCategory.NOTIF_MUTED))
        assertEquals(listOf("c.app"), filter(AppCategory.ALWAYS_ALLOWED))
        assertEquals(listOf("d.app"), filter(AppCategory.NONE))
    }

    @Test
    fun autoSuggestTop7BuangYangSudahDiatur() {
        val usage = (1..10).map { i ->
            AppListLogic.UsageTotal("app$i", "App $i", i * 60_000L)
        }
        val rules = mapOf(
            "app10" to AppRuleFlags(blockedInFocus = true),
            "app9" to AppRuleFlags(alwaysAllowed = true),
        )
        val suggestions = AppListLogic.autoSuggestBlock(
            topUsage = usage,
            rules = rules,
            absoluteWhitelist = setOf("app8"),
        )
        assertEquals(7, suggestions.size)
        assertEquals("app7", suggestions.first().packageName)
        assertTrue(suggestions.none { it.packageName in setOf("app8", "app9", "app10") })
    }

    @Test
    fun autoSuggestBuangLauncherDanSistem() {
        // Temuan perangkat 2026-12-18: POCO Launcher disarankan diblokir.
        val usage = listOf(
            AppListLogic.UsageTotal("com.miui.home", "POCO Launcher", 900_000L),
            AppListLogic.UsageTotal("com.android.systemui", "SystemUI", 800_000L),
            AppListLogic.UsageTotal("com.shuuchuu.app", "Shuuchuu", 700_000L),
            AppListLogic.UsageTotal("com.facebook.katana", "Facebook", 600_000L),
        )
        val suggestions = AppListLogic.autoSuggestBlock(
            topUsage = usage,
            rules = emptyMap(),
            absoluteWhitelist = emptySet(),
            excludedPackages = setOf(
                "com.miui.home", "com.android.systemui", "com.shuuchuu.app",
            ),
        )
        assertEquals(listOf("com.facebook.katana"), suggestions.map { it.packageName })
    }

    @Test
    fun saranImporFlagSuspended() {
        data class FakeApp(val pkg: String, val suspended: Boolean)
        val apps = listOf(
            FakeApp("a", suspended = true),
            FakeApp("b", suspended = false),
            FakeApp("c", suspended = true),
            FakeApp("dialer", suspended = true),
        )
        val rules = mapOf("c" to AppRuleFlags(blockedInFocus = true))
        val result = AppListLogic.suspendedSuggestions(
            apps = apps,
            packageOf = { it.pkg },
            isSuspended = { it.suspended },
            rules = rules,
            absoluteWhitelist = setOf("dialer"),
        )
        assertEquals(listOf("a"), result.map { it.pkg })
    }

    @Test
    fun validasiEditorPresetBr06DanNamaUnik() {
        val existing = Preset.BUILT_INS.mapIndexed { index, preset ->
            preset.copy(id = (index + 1).toLong())
        }
        val valid = Preset(
            name = "Fokus Pagi", focusMin = 45, restMin = 5,
            rewardMin = 10, cooldownMin = 3, cyclesPerBlock = 2,
        )
        assertTrue(
            PresetEditorLogic.validateDraft(valid, existing, editingId = 0).isEmpty(),
        )

        val duplicate = valid.copy(name = "harian")
        assertTrue(
            PresetEditorLogic.validateDraft(duplicate, existing, 0)
                .any { it.contains("sudah dipakai") },
        )

        // Mengubah preset itu sendiri dengan nama sama tetap sah.
        val editingSelf = existing[1].copy(focusMin = 40)
        assertTrue(
            PresetEditorLogic.validateDraft(editingSelf, existing, editingSelf.id)
                .isEmpty(),
        )

        val outOfRange = valid.copy(focusMin = 5, restMin = 20, rewardMin = 30)
        val errors = PresetEditorLogic.validateDraft(outOfRange, existing, 0)
        assertEquals(3, errors.size)
    }

    @Test
    fun sanitizeRollupGabungDuplikatBuangPaketSendiri() {
        val entries = listOf(
            UsageEntry("com.shuuchuu.app", "Shuuchuu", 999_000),
            UsageEntry("a.app", "A", 60_000),
            UsageEntry("a.app", "A", 30_000),
            UsageEntry("b.app", "", 120_000),
            UsageEntry("c.app", "C", 0),
        )
        val clean = RollupLogic.sanitize(entries, ownPackage = "com.shuuchuu.app")
        assertEquals(2, clean.size)
        assertEquals("b.app", clean[0].packageName)
        assertEquals("b.app", clean[0].appLabel)
        assertEquals(90_000L, clean[1].foregroundMs)
    }

    @Test
    fun durasiForegroundDariPasanganEvent() {
        val start = 0L
        val end = 3_600_000L // 1 jam
        val events = listOf(
            RollupLogic.ForegroundEvent(
                "a.app", RollupLogic.ForegroundEventType.RESUMED, 0,
            ),
            RollupLogic.ForegroundEvent(
                "a.app", RollupLogic.ForegroundEventType.PAUSED, 600_000,
            ),
            RollupLogic.ForegroundEvent(
                "b.app", RollupLogic.ForegroundEventType.RESUMED, 1_800_000,
            ),
            // b masih foreground di akhir jendela: dihitung s.d. end.
            RollupLogic.ForegroundEvent(
                "a.app", RollupLogic.ForegroundEventType.PAUSED, 700_000,
            ),
        )
        val durations = RollupLogic.foregroundDurations(events, start, end) { it }
        assertEquals(2, durations.size)
        assertEquals("b.app", durations[0].packageName)
        assertEquals(1_800_000L, durations[0].foregroundMs)
        assertEquals(600_000L, durations[1].foregroundMs)
    }

    @Test
    fun hariRollupTertinggalDibatasi14() {
        assertEquals(
            listOf(today.minusDays(1)),
            RollupLogic.pendingRollupDays(null, today),
        )
        assertTrue(
            RollupLogic.pendingRollupDays(today.minusDays(1), today).isEmpty(),
        )
        val catchUp = RollupLogic.pendingRollupDays(today.minusDays(30), today)
        assertEquals(14, catchUp.size)
        assertEquals(today.minusDays(1), catchUp.last())
        val normal = RollupLogic.pendingRollupDays(today.minusDays(3), today)
        assertEquals(
            listOf(today.minusDays(2), today.minusDays(1)),
            normal,
        )
    }

    @Test
    fun tcDt01_softCap240HanyaBannerTidakMengunci() {
        assertFalse(StatsLogic.isSoftCapReached(239))
        assertTrue(StatsLogic.isSoftCapReached(240))
        assertTrue(StatsLogic.isSoftCapReached(245))
        // Tidak ada jalur penguncian: fungsi murni boolean banner,
        // tombol Mulai Fokus tidak membaca nilai ini (audit UI M5).
    }
}
