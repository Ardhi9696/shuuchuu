package com.shuuchuu.app.data

import app.cash.sqldelight.driver.jdbc.sqlite.JdbcSqliteDriver
import com.shuuchuu.app.data.db.ShuuchuuDatabase
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/**
 * Test skema SQLDelight di SQLite in-memory (JVM): seed preset, query
 * operasional kritis, dan wipe semua data.
 */
class ShuuchuuDatabaseTest {

    private lateinit var driver: JdbcSqliteDriver
    private lateinit var database: ShuuchuuDatabase
    private val queries get() = database.shuuchuuDatabaseQueries

    @Before
    fun setUp() {
        driver = JdbcSqliteDriver(JdbcSqliteDriver.IN_MEMORY)
        ShuuchuuDatabase.Schema.create(driver)
        database = ShuuchuuDatabase(driver)
    }

    @After
    fun tearDown() {
        driver.close()
    }

    @Test
    fun seedTigaPresetBawaan() {
        val presets = queries.getAllPresets().executeAsList()
        assertEquals(3, presets.size)

        val antiMager = presets[0]
        assertEquals("Anti-Mager", antiMager.name)
        assertEquals(10L, antiMager.focus_min)
        assertEquals(3L, antiMager.rest_min)
        assertEquals(5L, antiMager.reward_min)
        assertEquals(2L, antiMager.cooldown_min)
        assertEquals(1L, antiMager.cycles_per_block)
        assertEquals(1L, antiMager.is_built_in)

        val harian = presets[1]
        assertEquals("Harian", harian.name)
        assertEquals(30L, harian.focus_min)
        assertEquals(5L, harian.rest_min)
        assertEquals(10L, harian.reward_min)
        assertEquals(2L, harian.cooldown_min)
        assertEquals(1L, harian.cycles_per_block)

        val blok = presets[2]
        assertEquals("Blok", blok.name)
        assertEquals(30L, blok.focus_min)
        assertEquals(7L, blok.rest_min)
        assertEquals(15L, blok.reward_min)
        assertEquals(3L, blok.cooldown_min)
        assertEquals(2L, blok.cycles_per_block)
    }

    @Test
    fun insertDanQuerySessionLog() {
        queries.insertSessionLog(
            blockId = "block-1",
            presetId = 2L,
            cycleIndex = 1L,
            localDate = "2026-12-18",
            sleepNightDate = null,
            mode = "FOCUS",
            plannedSec = 1_800L,
            actualSec = 1_800L,
            overtimeSec = 0L,
            wasClean = 1L,
            isEmergencyExit = 0L,
            isRewardBypassed = 0L,
            blockedNotifCount = 3L,
            earnedExp = 300L,
            startedAtMs = 1_000L,
            endedAtMs = 1_801_000L,
        )
        val logs = queries.getSessionLogsByBlock("block-1").executeAsList()
        assertEquals(1, logs.size)
        assertEquals("FOCUS", logs[0].mode)
        assertEquals(300L, logs[0].earned_exp)
        assertEquals(1, queries.getSessionLogsByDate("2026-12-18").executeAsList().size)
        assertTrue(queries.getSessionLogsByDate("2026-12-19").executeAsList().isEmpty())
    }

    @Test
    fun queryOperasionalKritis() {
        // Heatmap + fokus hari ini dari daily_summaries.
        queries.upsertDailySummary(
            localDate = "2026-12-18",
            focusMin = 90L,
            cleanRestCount = 2L,
            totalRestCount = 2L,
            completedBlocks = 1L,
            sleepLockClean = 0L,
            emergencyUnlocks = 0L,
            blockedNotifTotal = 5L,
            earnedExp = 830L,
            streakBonusPct = 0L,
            standbyScreenMs = 3_600_000L,
        )
        // Upsert kedua menimpa, bukan menduplikat.
        queries.upsertDailySummary(
            localDate = "2026-12-18",
            focusMin = 120L,
            cleanRestCount = 3L,
            totalRestCount = 3L,
            completedBlocks = 2L,
            sleepLockClean = 1L,
            emergencyUnlocks = 0L,
            blockedNotifTotal = 5L,
            earnedExp = 1_200L,
            streakBonusPct = 5L,
            standbyScreenMs = 3_600_000L,
        )
        val heatmap = queries.getYearHeatmap("2026-01-01", "2026-12-31").executeAsList()
        assertEquals(1, heatmap.size)
        assertEquals(120L, heatmap[0].focus_min)
        assertEquals(
            120L,
            queries.getTodayFocusMinutes("2026-12-18").executeAsOneOrNull(),
        )
        assertNull(queries.getTodayFocusMinutes("2026-12-19").executeAsOneOrNull())

        // Top aplikasi 7 hari.
        queries.upsertDailyAppUsage(
            localDate = "2026-12-18",
            packageName = "com.example.video",
            appLabel = "Video",
            foregroundMs = 3_600_000L,
            updatedAtMs = 1_000L,
        )
        queries.upsertDailyAppUsage(
            localDate = "2026-12-17",
            packageName = "com.example.video",
            appLabel = "Video",
            foregroundMs = 1_800_000L,
            updatedAtMs = 1_000L,
        )
        val top = queries.getTopUsedAppsLast7Days("2026-12-12").executeAsList()
        assertEquals(1, top.size)
        assertEquals("com.example.video", top[0].package_name)
        assertEquals(5_400_000L, top[0].total_foreground_ms)

        // Malam tidur bersih.
        assertEquals(0L, queries.hasCleanSleepNight("2026-12-18").executeAsOne())
        queries.insertSessionLog(
            blockId = "sleep-1",
            presetId = null,
            cycleIndex = 1L,
            localDate = "2026-12-19",
            sleepNightDate = "2026-12-18",
            mode = "PREPARE_SLEEP",
            plannedSec = 25_200L,
            actualSec = 25_200L,
            overtimeSec = 0L,
            wasClean = 1L,
            isEmergencyExit = 0L,
            isRewardBypassed = 0L,
            blockedNotifCount = 0L,
            earnedExp = 200L,
            startedAtMs = 1_000L,
            endedAtMs = 25_201_000L,
        )
        assertEquals(1L, queries.hasCleanSleepNight("2026-12-18").executeAsOne())
    }

    @Test
    fun wipeMengosongkanDataTapiMempertahankanPresetBawaan() {
        queries.insertPreset(
            name = "Kustom",
            focusMin = 45L,
            restMin = 10L,
            rewardMin = 20L,
            cooldownMin = 5L,
            cyclesPerBlock = 1L,
            isBuiltIn = 0L,
            sortOrder = 10L,
        )
        queries.upsertAppRule(
            packageName = "com.example.video",
            isBlockedInFocus = 1L,
            isNotifMuted = 1L,
            isAlwaysAllowed = 0L,
            updatedAtMs = 1_000L,
        )
        queries.insertSeasonArchive(
            seasonId = 1L,
            title = "Season 1",
            startDate = "2026-09-19",
            endDate = "2026-12-18",
            totalExp = 7_500L,
            peakRank = "MASTER",
            archivedAtMs = 1_000L,
        )
        assertEquals(4, queries.getAllPresets().executeAsList().size)

        // Jalur yang sama dengan DataWipeRepository: satu transaksi.
        database.transaction {
            queries.deleteAllSessionLogs()
            queries.deleteAllDailySummaries()
            queries.deleteAllDailyAppUsage()
            queries.deleteAllAppRules()
            queries.deleteAllSeasonArchives()
            queries.deleteCustomPresets()
        }

        val presets = queries.getAllPresets().executeAsList()
        assertEquals(3, presets.size)
        assertTrue(presets.all { it.is_built_in == 1L })
        assertTrue(queries.getAppRules().executeAsList().isEmpty())
        assertTrue(queries.getSeasonArchives().executeAsList().isEmpty())
        assertTrue(
            queries.getYearHeatmap("2026-01-01", "2026-12-31").executeAsList().isEmpty(),
        )
    }

    @Test
    fun heatmap365BarisQueryBenarDanCepat() {
        // Non-fungsional Dok. 06 §6.8: query heatmap 365 hari < 50 ms
        // di perangkat fisik. Di JVM in-memory kita assert kebenaran
        // penuh + batas longgar anti-flaky (bukan klaim 50 ms).
        val start = java.time.LocalDate.of(2026, 1, 1)
        database.transaction {
            repeat(365) { offset ->
                queries.upsertDailySummary(
                    localDate = start.plusDays(offset.toLong()).toString(),
                    focusMin = (offset % 150).toLong(),
                    cleanRestCount = 1,
                    totalRestCount = 1,
                    completedBlocks = 1,
                    sleepLockClean = 0,
                    emergencyUnlocks = 0,
                    blockedNotifTotal = 0,
                    earnedExp = 280,
                    streakBonusPct = 0,
                    standbyScreenMs = 0,
                )
            }
        }
        val t0 = System.nanoTime()
        val rows = queries.getYearHeatmap("2026-01-01", "2026-12-31")
            .executeAsList()
        val elapsedMs = (System.nanoTime() - t0) / 1_000_000
        assertEquals(365, rows.size)
        assertEquals("2026-01-01", rows.first().local_date)
        assertEquals("2026-12-31", rows.last().local_date)
        assertEquals(364L % 150, rows.last().focus_min)
        assertTrue("Query heatmap 365 terlalu lambat: ${elapsedMs}ms", elapsedMs < 1_000)
    }

    @Test
    fun profilAkunLokalSatuBarisDanTerhapus() {
        assertNull(queries.getUserProfile().executeAsOneOrNull())

        queries.upsertUserProfile(
            accountId = "uuid-1",
            displayName = "Ardhi",
            email = "ardhi@contoh.com",
            photoFileName = null,
            createdAtMs = 100,
            updatedAtMs = 100,
            syncStatus = "LOCAL_ONLY",
        )
        var row = queries.getUserProfile().executeAsOne()
        assertEquals("uuid-1", row.account_id)
        assertEquals("LOCAL_ONLY", row.sync_status)

        // Upsert kedua mengganti baris yang sama (id selalu 1).
        queries.upsertUserProfile(
            accountId = "uuid-1",
            displayName = "Ardhi Imron",
            email = "ardhi@contoh.com",
            photoFileName = "avatar.jpg",
            createdAtMs = 100,
            updatedAtMs = 200,
            syncStatus = "LOCAL_ONLY",
        )
        row = queries.getUserProfile().executeAsOne()
        assertEquals("Ardhi Imron", row.display_name)
        assertEquals("avatar.jpg", row.photo_file_name)
        assertEquals(100L, row.created_at_ms)
        assertEquals(200L, row.updated_at_ms)

        queries.deleteUserProfile()
        assertNull(queries.getUserProfile().executeAsOneOrNull())
    }
}
