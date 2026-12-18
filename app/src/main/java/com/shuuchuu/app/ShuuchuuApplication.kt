package com.shuuchuu.app

import android.app.Application
import androidx.hilt.work.HiltWorkerFactory
import androidx.work.Configuration
import dagger.hilt.android.HiltAndroidApp
import javax.inject.Inject

/**
 * Entry point aplikasi. WorkManager diinisialisasi manual dengan
 * [HiltWorkerFactory] (initializer bawaan dimatikan di manifest) supaya
 * worker masa depan (rollup harian, M4) bisa menerima injeksi Hilt.
 */
@HiltAndroidApp
class ShuuchuuApplication : Application(), Configuration.Provider {

    @Inject
    lateinit var workerFactory: HiltWorkerFactory

    override val workManagerConfiguration: Configuration
        get() = Configuration.Builder()
            .setWorkerFactory(workerFactory)
            .build()
}
