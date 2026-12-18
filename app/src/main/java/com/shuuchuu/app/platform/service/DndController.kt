package com.shuuchuu.app.platform.service

import android.app.NotificationManager
import android.content.Context
import android.util.Log
import com.shuuchuu.app.core.permission.PermissionChecker
import com.shuuchuu.app.data.prefs.SessionPreferences
import com.shuuchuu.app.data.prefs.SessionPreferencesDataStore
import com.shuuchuu.app.domain.oslogic.DndAction
import com.shuuchuu.app.domain.oslogic.DndPolicy
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Integrasi DND opsional (BR-05): saat masuk mode kunci, filter
 * gangguan sistem disimpan ke `pre_lock_dnd_filter` lalu disetel ke
 * INTERRUPTION_FILTER_ALARMS (alarm & prioritas darurat tetap bunyi);
 * saat keluar mode restriktif filter dipulihkan persis. Tanpa akses
 * kebijakan notifikasi, tidak ada yang diubah (degradasi jujur).
 */
@Singleton
class DndController @Inject constructor(
    @ApplicationContext private val context: Context,
    private val permissionChecker: PermissionChecker,
    private val preferencesStore: SessionPreferencesDataStore,
) {
    private val notificationManager: NotificationManager?
        get() = context.getSystemService(NotificationManager::class.java)

    /** Evaluasi & eksekusi aksi DND untuk mode saat ini. */
    suspend fun reconcile(prefs: SessionPreferences) {
        val action = DndPolicy.decide(
            dndEnabled = prefs.dndEnabled,
            policyAccessGranted = permissionChecker.hasDndAccess(),
            mode = prefs.activeMode,
            savedFilter = prefs.preLockDndFilter,
        )
        when (action) {
            DndAction.NONE -> Unit
            DndAction.APPLY_LOCK_FILTER -> applyLockFilter()
            DndAction.RESTORE_SAVED_FILTER -> restoreSavedFilter(prefs.preLockDndFilter)
        }
    }

    private suspend fun applyLockFilter() {
        val manager = notificationManager ?: return
        runCatching {
            val current = manager.currentInterruptionFilter
            preferencesStore.setPreLockDndFilter(current)
            manager.setInterruptionFilter(
                NotificationManager.INTERRUPTION_FILTER_ALARMS,
            )
        }.onFailure { error ->
            Log.w(TAG, "Menerapkan filter DND kunci gagal", error)
        }
    }

    private suspend fun restoreSavedFilter(savedFilter: Int) {
        val manager = notificationManager ?: return
        runCatching {
            manager.setInterruptionFilter(savedFilter)
            preferencesStore.setPreLockDndFilter(DndPolicy.NO_SAVED_FILTER)
        }.onFailure { error ->
            // Nilai tersimpan dipertahankan agar pemulihan bisa dicoba
            // lagi; tidak ditelan diam-diam.
            Log.w(TAG, "Memulihkan filter DND gagal", error)
        }
    }

    /** Pemulihan paksa saat service berhenti / boot (BR-05, BR-10). */
    suspend fun restoreIfNeeded(prefs: SessionPreferences) {
        if (prefs.preLockDndFilter == DndPolicy.NO_SAVED_FILTER) return
        if (!permissionChecker.hasDndAccess()) {
            Log.w(TAG, "Filter DND tersimpan ada tapi akses kebijakan dicabut")
            return
        }
        restoreSavedFilter(prefs.preLockDndFilter)
    }

    private companion object {
        const val TAG = "DndController"
    }
}
