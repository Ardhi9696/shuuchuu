package com.shuuchuu.app.data.repository

import com.shuuchuu.app.data.db.ShuuchuuDatabase
import com.shuuchuu.app.data.prefs.SessionPreferencesDataStore
import com.shuuchuu.app.domain.model.Preset
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Hapus Semua Data (BR-29): seluruh tabel SQLDelight dibersihkan dalam
 * satu transaksi — preset kustom terhapus dan durasi preset bawaan
 * dikembalikan ke seed pabrik — lalu DataStore direset ke default.
 * UI konfirmasi dua langkah ada di tab Aturan (M4); pembatalan
 * service/alarm/work terjadwal dilakukan pemanggil (ViewModel).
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
            queries.deleteUserProfile()
            queries.deleteCustomPresets()
            // Preset bawaan dipertahankan sebagai seed, tetapi suntingan
            // durasi user ikut dibersihkan agar benar-benar kembali awal.
            Preset.BUILT_INS.forEach { builtIn ->
                val row = queries.getPresetByName(builtIn.name).executeAsOneOrNull()
                if (row != null) {
                    queries.updatePreset(
                        name = builtIn.name,
                        focusMin = builtIn.focusMin.toLong(),
                        restMin = builtIn.restMin.toLong(),
                        rewardMin = builtIn.rewardMin.toLong(),
                        cooldownMin = builtIn.cooldownMin.toLong(),
                        cyclesPerBlock = builtIn.cyclesPerBlock.toLong(),
                        sortOrder = builtIn.sortOrder.toLong(),
                        id = row.id,
                    )
                }
            }
        }
        preferences.resetAll()
    }
}
