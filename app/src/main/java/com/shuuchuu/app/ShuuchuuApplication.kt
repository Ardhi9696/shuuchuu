package com.shuuchuu.app

import android.app.Application
import android.util.Log
import androidx.hilt.work.HiltWorkerFactory
import androidx.work.Configuration
import com.shuuchuu.app.data.prefs.SessionPreferencesDataStore
import com.shuuchuu.app.platform.alarm.PrepareSleepScheduler
import com.shuuchuu.app.platform.service.CrashLog
import com.shuuchuu.app.platform.service.ShuuchuuNotifications
import com.shuuchuu.app.platform.worker.DailyUsageRollupWorker
import dagger.hilt.android.HiltAndroidApp
import javax.inject.Inject
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

/**
 * Entry point aplikasi. WorkManager diinisialisasi manual dengan
 * [HiltWorkerFactory] (initializer bawaan dimatikan di manifest) supaya
 * worker masa depan (rollup harian, M4) bisa menerima injeksi Hilt.
 * Saat proses hidup, kanal notifikasi dipastikan ada dan alarm
 * Prepare Sleep dijadwalkan ulang dari preferensi (BR-30).
 */
@HiltAndroidApp
class ShuuchuuApplication : Application(), Configuration.Provider {

    @Inject
    lateinit var workerFactory: HiltWorkerFactory

    @Inject
    lateinit var preferencesStore: SessionPreferencesDataStore

    @Inject
    lateinit var prepareSleepScheduler: PrepareSleepScheduler

    override val workManagerConfiguration: Configuration
        get() = Configuration.Builder()
            .setWorkerFactory(workerFactory)
            .build()

    override fun onCreate() {
        super.onCreate()
        // Catat stack trace crash terakhir ke file lokal (tidak
        // dikirim otomatis) agar bisa dibaca di Status Izin.
        CrashLog.install(this)
        // Cold start (M5): onCreate hanya kanal notifikasi (murah).
        // Enqueue WorkManager + baca DataStore + jadwal ulang alarm
        // berjalan di latar belakang agar tidak menahan frame pertama.
        ShuuchuuNotifications.ensureChannels(this)
        CoroutineScope(Dispatchers.Default).launch {
            // Rollup screen time harian (BR-27); KEEP = idempotent.
            runCatching { DailyUsageRollupWorker.schedule(this@ShuuchuuApplication) }
                .onFailure { error ->
                    Log.e(TAG, "Menjadwalkan rollup harian saat start gagal", error)
                }
            runCatching {
                val prefs = preferencesStore.preferences.first()
                prepareSleepScheduler.reschedule(prefs)
            }.onFailure { error ->
                Log.e(TAG, "Menjadwalkan ulang alarm tidur saat start gagal", error)
            }
        }
    }

    private companion object {
        const val TAG = "ShuuchuuApplication"
    }
}
