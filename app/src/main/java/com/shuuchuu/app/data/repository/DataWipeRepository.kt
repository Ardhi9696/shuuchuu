package com.shuuchuu.app.data.repository

import com.shuuchuu.app.data.db.ShuuchuuDatabase
import com.shuuchuu.app.data.prefs.SessionPreferencesDataStore
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Hapus Semua Data (BR-29): seluruh tabel SQLDelight dibersihkan dalam
 * satu transaksi (preset bawaan dipertahankan, preset kustom terhapus),
 * lalu DataStore direset ke default. UI konfirmasi dua langkah hadir di
 * milestone M4; repository ini adalah fondasi M1-nya.
 */
@Singleton
class DataWipeRepository @Inject constructor(
    private val database: ShuuchuuDatabase,
    private val preferences: SessionPreferencesDataStore,
) {
    suspend fun wipeAllData() {
        val queries = database.shuuchuuDatabaseQueries
        database.transaction {
            queries.deleteAllSessionLogs()
            queries.deleteAllDailySummaries()
            queries.deleteAllDailyAppUsage()
            queries.deleteAllAppRules()
            queries.deleteAllSeasonArchives()
            queries.deleteCustomPresets()
        }
        preferences.resetAll()
    }
}
