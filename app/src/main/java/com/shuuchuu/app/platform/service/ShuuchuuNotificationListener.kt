package com.shuuchuu.app.platform.service

import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import android.util.Log
import com.shuuchuu.app.data.prefs.SessionPreferencesDataStore
import com.shuuchuu.app.domain.oslogic.NotificationDecision
import com.shuuchuu.app.domain.oslogic.NotificationPolicy
import com.shuuchuu.app.domain.session.SessionOrchestrator
import com.shuuchuu.app.platform.detector.InstalledAppsProvider
import dagger.hilt.android.AndroidEntryPoint
import javax.inject.Inject
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

/**
 * Penahan notifikasi selama sesi aktif dengan ZERO CONTENT INSPECTION
 * (BR-28): yang dibaca hanya paket pengirim, flag ongoing, kategori
 * sistem, dan kunci notifikasi untuk membatalkannya. Judul, isi,
 * pengirim, dan PendingIntent tidak pernah dibaca atau disimpan;
 * satu-satunya data yang disimpan adalah counter integer
 * `blocked_notif_counter`.
 */
@AndroidEntryPoint
class ShuuchuuNotificationListener : NotificationListenerService() {

    @Inject
    lateinit var preferencesStore: SessionPreferencesDataStore

    @Inject
    lateinit var orchestrator: SessionOrchestrator

    @Inject
    lateinit var installedAppsProvider: InstalledAppsProvider

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    override fun onNotificationPosted(sbn: StatusBarNotification?) {
        val notification = sbn ?: return
        // Hanya metadata routing, bukan konten: paket, ongoing,
        // kategori, dan key untuk cancel.
        val packageName = notification.packageName ?: return
        val isOngoing = notification.isOngoing
        val category = notification.notification?.category
        val key = notification.key
        scope.launch {
            runCatching {
                val prefs = preferencesStore.preferences.first()
                val decision = NotificationPolicy.decide(
                    mode = prefs.activeMode,
                    packageName = packageName,
                    ownPackage = this@ShuuchuuNotificationListener.packageName,
                    absoluteWhitelist = installedAppsProvider.absoluteWhitelist(),
                    isOngoing = isOngoing,
                    category = category,
                    rules = orchestrator.appRules(),
                )
                if (decision == NotificationDecision.CANCEL_AND_COUNT) {
                    cancelNotification(key)
                    preferencesStore.incrementBlockedNotifCounter()
                }
            }.onFailure { error ->
                Log.e(TAG, "Memproses notifikasi tertahan gagal", error)
            }
        }
    }

    override fun onListenerConnected() {
        Log.i(TAG, "Notification listener terhubung")
    }

    override fun onListenerDisconnected() {
        Log.w(TAG, "Notification listener terputus (izin dicabut?)")
    }

    override fun onDestroy() {
        scope.cancel()
        super.onDestroy()
    }

    private companion object {
        const val TAG = "ShuuchuuNotifListener"
    }
}
