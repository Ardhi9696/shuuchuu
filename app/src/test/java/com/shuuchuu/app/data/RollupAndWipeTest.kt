package com.shuuchuu.app.data

import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import app.cash.sqldelight.driver.jdbc.sqlite.JdbcSqliteDriver
import com.shuuchuu.app.data.db.ShuuchuuDatabase
import com.shuuchuu.app.data.prefs.SessionPreferencesDataStore
import com.shuuchuu.app.data.repository.DataWipeRepository
import com.shuuchuu.app.data.repository.StatsRepository
import com.shuuchuu.app.domain.model.Preset
import com.shuuchuu.app.domain.model.ThemeMode
import com.shuuchuu.app.domain.stats.AppCategory
import com.shuuchuu.app.domain.stats.UsageEntry
import java.io.File
import java.time.LocalDate
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/**
 * Test M4 di SQLite in-memory: rollup idempotent, CRUD preset editor,
 * kategori aplikasi, dan wipe membersihkan 6 tabel + DataStore.
 */
class RollupAndWipeTest {

    private lateinit var driver: JdbcSqliteDriver
    private lateinit var database: ShuuchuuDatabase
    private lateinit var statsRepository: StatsRepository
    private lateinit var preferencesStore: SessionPreferencesDataStore
    private lateinit var dataStoreFile: File
    private val queries get() = database.shuuchuuDatabaseQueries

    @Before
    fun setUp() {
        driver = JdbcSqliteDriver(JdbcSqliteDriver.IN_MEMORY)
        ShuuchuuDatabase.Schema.create(driver)
        database = ShuuchuuDatabase(driver)
        statsRepository = StatsRepository(database)
        dataStoreFile = File.createTempFile("shuuchuu-prefs", ".preferences_pb")
        val dataStore = PreferenceDataStoreFactory.create(
            scope = CoroutineScope(Dispatchers.IO + SupervisorJob()),
            produceFile = { dataStoreFile },
        )
        preferencesStore = SessionPreferencesDataStore(dataStore)
    }

    @After
    fun tearDown() {
        driver.close()
        dataStoreFile.delete()
    }

    @Test
    fun rollupIdempotentDanSelaraskanStandbyScreen() {
        val date = LocalDate.of(2026, 12, 17)
        // Ringkasan hari itu sudah punya fokus dari sesi nyata.
        queries.upsertDailySummary(
            localDate = date.toString(), focusMin = 60, cleanRestCount = 1,
            totalRestCount = 1, completedBlocks = 2, sleepLockClean = 0,
            emergencyUnlocks = 0, blockedNotifTotal = 3, earnedExp = 960,
            streakBonusPct = 0, standbyScreenMs = 0,
        )
        val entries = listOf(
            UsageEntry("a.app", "A", 1_800_000),
            UsageEntry("b.app", "B", 600_000),
            UsageEntry("com.shuuchuu.app", "Shuuchuu", 999_000),
        )
        statsRepository.applyDailyRollup(date, entries, nowMs = 1_000, ownPackage = "com.shuuchuu.app")
        // Jalankan ulang dengan data sama: keadaan harus identik.
        statsRepository.applyDailyRollup(date, entries, nowMs = 2_000, ownPackage = "com.shuuchuu.app")

        val usage = statsRepository.appUsageOn(date)
        assertEquals(2, usage.size)
        assertEquals(1_800_000L, usage[0].foregroundMs)

        val summary = statsRepository.summariesBetween(date, date).single()
        assertEquals(60, summary.focusMin)
        assertEquals(960L, summary.earnedExp)
        assertEquals(2_400_000L, summary.standbyScreenMs)

        // Rollup ulang dengan entri lebih sedikit mengganti utuh hari itu.
        statsRepository.applyDailyRollup(
            date,
            listOf(UsageEntry("a.app", "A", 300_000)),
            nowMs = 3_000,
            ownPackage = "com.shuuchuu.app",
        )
        assertEquals(1, statsRepository.appUsageOn(date).size)
        assertEquals(
            300_000L,
            statsRepository.summariesBetween(date, date).single().standbyScreenMs,
        )
    }

    @Test
    fun crudPresetKustomDanUbahBawaan() {
        val created = statsRepository.savePreset(
            Preset(
                name = "Fokus Pagi", focusMin = 45, restMin = 5,
                rewardMin = 10, cooldownMin = 3, cyclesPerBlock = 2,
            ),
        )
        assertTrue(created.id > 0)
        assertFalse(created.isBuiltIn)
        assertEquals(4, statsRepository.allPresets().size)

        val edited = statsRepository.savePreset(created.copy(focusMin = 50))
        assertEquals(50, edited.focusMin)

        val builtIn = statsRepository.allPresets().first { it.name == "Harian" }
        val editedBuiltIn = statsRepository.savePreset(builtIn.copy(focusMin = 40))
        assertTrue(editedBuiltIn.isBuiltIn)
        assertEquals(40, editedBuiltIn.focusMin)

        statsRepository.deleteCustomPreset(created.id)
        assertEquals(3, statsRepository.allPresets().size)
        // Preset bawaan tidak bisa dihapus lewat jalur kustom.
        statsRepository.deleteCustomPreset(builtIn.id)
        assertEquals(3, statsRepository.allPresets().size)
    }

    @Test
    fun kategoriAplikasiTersimpanEksklusif() {
        statsRepository.setAppCategory("a.app", AppCategory.BLOCKED, nowMs = 1)
        var rules = statsRepository.appRules()
        assertTrue(rules.getValue("a.app").blockedInFocus)

        statsRepository.setAppCategory("a.app", AppCategory.ALWAYS_ALLOWED, nowMs = 2)
        rules = statsRepository.appRules()
        assertFalse(rules.getValue("a.app").blockedInFocus)
        assertTrue(rules.getValue("a.app").alwaysAllowed)
    }

    @Test
    fun wipeMembersihkanEnamTabelDanDataStore() = runBlocking {
        // Isi semua tabel + DataStore.
        queries.insertSessionLog(
            blockId = "b1", presetId = 1, cycleIndex = 1,
            localDate = "2026-12-18", sleepNightDate = null, mode = "FOCUS",
            plannedSec = 600, actualSec = 600, overtimeSec = 0, wasClean = 1,
            isEmergencyExit = 0, isRewardBypassed = 0, blockedNotifCount = 0,
            earnedExp = 100, startedAtMs = 0, endedAtMs = 600_000,
        )
        queries.upsertDailySummary(
            localDate = "2026-12-18", focusMin = 10, cleanRestCount = 1,
            totalRestCount = 1, completedBlocks = 1, sleepLockClean = 0,
            emergencyUnlocks = 0, blockedNotifTotal = 0, earnedExp = 280,
            streakBonusPct = 0, standbyScreenMs = 60_000,
        )
        queries.upsertDailyAppUsage("2026-12-18", "a.app", "A", 60_000, 1)
        queries.upsertAppRule("a.app", 1, 0, 0, 1)
        queries.insertSeasonArchive(1, "Season 1", "2026-09-01", "2026-11-30", 1_000, "WARRIOR", 1)
        val custom = statsRepository.savePreset(
            Preset(
                name = "Kustom", focusMin = 20, restMin = 5,
                rewardMin = 5, cooldownMin = 2,
            ),
        )
        val harian = statsRepository.allPresets().first { it.name == "Harian" }
        statsRepository.savePreset(harian.copy(focusMin = 90))
        queries.upsertUserProfile(
            accountId = "uuid-wipe",
            displayName = "Ardhi",
            email = "ardhi@contoh.com",
            photoFileName = "avatar.jpg",
            createdAtMs = 1,
            updatedAtMs = 1,
            syncStatus = "LOCAL_ONLY",
        )
        preferencesStore.setOnboardingCompleted(true)
        preferencesStore.setThemeMode(ThemeMode.LIGHT)
        preferencesStore.updateGamification(5_000, 1_000, 3, 5, "2026-12-18")

        DataWipeRepository(database, preferencesStore).wipeAllData()

        assertTrue(queries.getSessionLogsByDate("2026-12-18").executeAsList().isEmpty())
        assertTrue(
            queries.getDailySummariesBetween("2026-01-01", "2026-12-31")
                .executeAsList().isEmpty(),
        )
        assertTrue(queries.getDailyAppUsageByDate("2026-12-18").executeAsList().isEmpty())
        assertTrue(queries.getAppRules().executeAsList().isEmpty())
        assertTrue(queries.getSeasonArchives().executeAsList().isEmpty())
        // Profil akun lokal ikut terhapus saat Hapus Semua Data.
        assertEquals(null, queries.getUserProfile().executeAsOneOrNull())

        val presets = statsRepository.allPresets()
        assertEquals(3, presets.size)
        assertTrue(presets.none { it.id == custom.id })
        // Durasi bawaan kembali ke seed pabrik.
        assertEquals(30, presets.first { it.name == "Harian" }.focusMin)

        val prefs = preferencesStore.preferences.first()
        assertFalse(prefs.onboardingCompleted)
        assertEquals(ThemeMode.SYSTEM, prefs.themeMode)
        assertEquals(0L, prefs.allTimeExp)
        assertEquals(0, prefs.currentStreak)
    }
}
