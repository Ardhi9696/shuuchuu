package com.shuuchuu.app.platform.worker

import android.app.usage.UsageEvents
import android.app.usage.UsageStatsManager
import android.content.Context
import android.os.Build
import android.util.Log
import androidx.hilt.work.HiltWorker
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.shuuchuu.app.core.permission.PermissionChecker
import com.shuuchuu.app.data.prefs.SessionPreferencesDataStore
import com.shuuchuu.app.data.repository.StatsRepository
import com.shuuchuu.app.domain.stats.RollupLogic
import com.shuuchuu.app.domain.stats.UsageEntry
import dagger.assisted.Assisted
import dagger.assisted.AssistedInject
import dagger.hilt.android.qualifiers.ApplicationContext
import java.time.LocalDate
import java.time.ZoneId
import java.util.concurrent.TimeUnit
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.flow.first

/**
 * Pembaca screen time per hari dari UsageEvents (BR-27): durasi
 * foreground dihitung dari pasangan event RESUMED/PAUSED dalam jendela
 * hari kalender lokal. Tanpa izin usage access hasilnya kosong —
 * degradasi jujur, tidak ada angka karangan.
 */
@Singleton
class UsageStatsReader @Inject constructor(
    @ApplicationContext private val context: Context,
    private val permissionChecker: PermissionChecker,
) {
    /** Entri pemakaian [date]; kosong bila izin usage belum diberikan. */
    fun usageForDay(date: LocalDate): List<UsageEntry> {
        if (!permissionChecker.hasUsageAccess()) return emptyList()
        return runCatching {
            val usageStats = context.getSystemService(UsageStatsManager::class.java)
                ?: return emptyList()
            val zone = ZoneId.systemDefault()
            val startMs = date.atStartOfDay(zone).toInstant().toEpochMilli()
            val endMs = minOf(
                date.plusDays(1).atStartOfDay(zone).toInstant().toEpochMilli(),
                System.currentTimeMillis(),
            )
            if (endMs <= startMs) return emptyList()
            val events = ArrayList<RollupLogic.ForegroundEvent>()
            val stream = usageStats.queryEvents(startMs, endMs)
            val event = UsageEvents.Event()
            while (stream.hasNextEvent()) {
                stream.getNextEvent(event)
                val pkg = event.packageName ?: continue
                val type = when {
                    isResumeEvent(event.eventType) ->
                        RollupLogic.ForegroundEventType.RESUMED
                    isPauseEvent(event.eventType) ->
                        RollupLogic.ForegroundEventType.PAUSED
                    else -> null
                } ?: continue
                events += RollupLogic.ForegroundEvent(pkg, type, event.timeStamp)
            }
            RollupLogic.foregroundDurations(
                events = events,
                windowStartMs = startMs,
                windowEndMs = endMs,
                labelOf = ::appLabel,
            ).filter { it.packageName != context.packageName }
        }.onFailure { Log.w(TAG, "Membaca UsageEvents untuk rollup gagal", it) }
            .getOrDefault(emptyList())
    }

    private fun isResumeEvent(eventType: Int): Boolean =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            eventType == UsageEvents.Event.ACTIVITY_RESUMED
        } else {
            @Suppress("DEPRECATION")
            eventType == UsageEvents.Event.MOVE_TO_FOREGROUND
        }

    private fun isPauseEvent(eventType: Int): Boolean =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            eventType == UsageEvents.Event.ACTIVITY_PAUSED
        } else {
            @Suppress("DEPRECATION")
            eventType == UsageEvents.Event.MOVE_TO_BACKGROUND
        }

    private fun appLabel(packageName: String): String = runCatching {
        val info = context.packageManager.getApplicationInfo(packageName, 0)
        context.packageManager.getApplicationLabel(info).toString()
    }.getOrDefault(packageName)

    private companion object {
        const val TAG = "UsageStatsReader"
    }
}

/**
 * Koordinator rollup (BR-27): mengejar hari-hari yang belum ter-rollup
 * (maks 14 hari, retensi UsageEvents OS) dan refresh on-demand hari
 * berjalan saat tab Statistik dibuka. Idempotent per hari.
 */
@Singleton
class UsageRollupCoordinator @Inject constructor(
    @ApplicationContext private val context: Context,
    private val reader: UsageStatsReader,
    private val statsRepository: StatsRepository,
    private val preferencesStore: SessionPreferencesDataStore,
    private val permissionChecker: PermissionChecker,
) {
    /** True bila izin usage access aktif (data screen time tersedia). */
    fun hasUsageAccess(): Boolean = permissionChecker.hasUsageAccess()

    /**
     * Rollup semua hari tertinggal sampai kemarin lalu perbarui
     * `last_usage_rollup_date`. Tanpa izin: tidak menulis apa pun dan
     * mengembalikan false agar pemanggil menampilkan degradasi jujur.
     */
    suspend fun rollupPendingDays(today: LocalDate = LocalDate.now()): Boolean {
        if (!hasUsageAccess()) return false
        val prefs = preferencesStore.preferences.first()
        val last = prefs.lastUsageRollupDate
            .takeIf { it.isNotEmpty() }
            ?.let { runCatching { LocalDate.parse(it) }.getOrNull() }
        val pending = RollupLogic.pendingRollupDays(last, today)
        pending.forEach { day -> rollupDay(day) }
        if (pending.isNotEmpty()) {
            preferencesStore.setLastUsageRollupDate(pending.last().toString())
        }
        return true
    }

    /** Refresh on-demand satu hari (biasanya hari ini) dari UsageEvents. */
    fun refreshDay(date: LocalDate): Boolean {
        if (!hasUsageAccess()) return false
        rollupDay(date)
        return true
    }

    private fun rollupDay(date: LocalDate) {
        val entries = reader.usageForDay(date)
        statsRepository.applyDailyRollup(
            date = date,
            entries = entries,
            nowMs = System.currentTimeMillis(),
            ownPackage = context.packageName,
        )
        Log.i(TAG, "Rollup $date: ${entries.size} aplikasi")
    }

    private companion object {
        const val TAG = "UsageRollup"
    }
}

/**
 * Worker rollup harian (Dok. 04 §4.6): PeriodicWorkRequest 24 jam
 * dengan flex window, menyimpan agregat hari sebelumnya ke
 * `daily_app_usage` agar riwayat aman saat OS menghapus log lama.
 * Tanpa izin usage worker selesai sukses tanpa menulis (tidak retry
 * membabi buta); refresh on-demand tetap tersedia di Statistik.
 */
@HiltWorker
class DailyUsageRollupWorker @AssistedInject constructor(
    @Assisted appContext: Context,
    @Assisted params: WorkerParameters,
    private val coordinator: UsageRollupCoordinator,
) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result = runCatching {
        val rolled = coordinator.rollupPendingDays()
        Log.i(TAG, "Rollup harian selesai (izin usage aktif: $rolled)")
        Result.success()
    }.onFailure { error ->
        Log.e(TAG, "Rollup harian gagal", error)
    }.getOrElse { Result.retry() }

    companion object {
        const val UNIQUE_NAME = "daily-usage-rollup"
        private const val TAG = "DailyUsageRollupWorker"

        /** Jadwalkan rollup periodik 24 jam (flex 6 jam), idempotent. */
        fun schedule(context: Context) {
            val request = PeriodicWorkRequestBuilder<DailyUsageRollupWorker>(
                24, TimeUnit.HOURS,
                6, TimeUnit.HOURS,
            ).build()
            runCatching {
                WorkManager.getInstance(context).enqueueUniquePeriodicWork(
                    UNIQUE_NAME,
                    ExistingPeriodicWorkPolicy.KEEP,
                    request,
                )
            }.onFailure { error ->
                Log.e(TAG, "Menjadwalkan rollup harian gagal", error)
            }
        }

        /** Batalkan rollup terjadwal (Hapus Semua Data, BR-29). */
        fun cancel(context: Context) {
            runCatching {
                WorkManager.getInstance(context).cancelUniqueWork(UNIQUE_NAME)
            }.onFailure { error ->
                Log.e(TAG, "Membatalkan rollup harian gagal", error)
            }
        }
    }
}
