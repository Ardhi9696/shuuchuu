package com.shuuchuu.app.platform.alarm

import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.util.Log
import androidx.core.app.NotificationCompat
import com.shuuchuu.app.R
import com.shuuchuu.app.data.prefs.SessionPreferencesDataStore
import com.shuuchuu.app.domain.model.ShuuchuuMode
import com.shuuchuu.app.domain.oslogic.SleepScheduleCalculator
import com.shuuchuu.app.domain.oslogic.SleepWindow
import com.shuuchuu.app.domain.session.SessionOrchestrator
import com.shuuchuu.app.platform.receiver.PrepareSleepReceiver
import com.shuuchuu.app.platform.service.SessionServiceController
import com.shuuchuu.app.platform.service.ShuuchuuNotifications
import dagger.hilt.android.qualifiers.ApplicationContext
import java.time.LocalDateTime
import java.time.ZoneId
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first

/**
 * Bus prompt intersep tidur untuk UI in-app: receiver alarm mengisi
 * deadline prompt 1 menit saat FOCUS aktif (BR-04); ViewModel
 * menampilkannya sebagai dialog. Notifikasi dengan aksi yang sama
 * tetap dipasang untuk keadaan aplikasi di latar belakang.
 */
object SleepPromptBus {
    private val _promptDeadlineEpochMs = MutableStateFlow<Long?>(null)
    val promptDeadlineEpochMs: StateFlow<Long?> =
        _promptDeadlineEpochMs.asStateFlow()

    fun show(deadlineEpochMs: Long) {
        _promptDeadlineEpochMs.value = deadlineEpochMs
    }

    fun clear() {
        _promptDeadlineEpochMs.value = null
    }
}

/**
 * Koordinator jadwal Prepare Sleep (BR-04): pengingat H-15, mulai
 * kunci dari STANDBY/REWARD, prompt 1 menit + snooze 1× 10 menit
 * saat FOCUS, dan jam bangun. Dipanggil receiver alarm dan UI.
 */
@Singleton
class SleepCoordinator @Inject constructor(
    @ApplicationContext private val context: Context,
    private val orchestrator: SessionOrchestrator,
    private val preferencesStore: SessionPreferencesDataStore,
    private val scheduler: PrepareSleepScheduler,
) {

    /** Alarm pengingat H-15 berbunyi. */
    suspend fun onReminder() {
        val prefs = preferencesStore.preferences.first()
        val window = scheduler.nextWindow(prefs) ?: return
        ShuuchuuNotifications.notify(
            context,
            ShuuchuuNotifications.ID_SLEEP_REMINDER,
            ShuuchuuNotifications.sleepReminderNotification(
                context,
                lockStartLabel = "%02d:%02d".format(
                    window.lockStartAt.hour,
                    window.lockStartAt.minute,
                ),
            ),
        )
        scheduler.reschedule(prefs)
    }

    /** Alarm mulai kunci berbunyi (atau snooze/prompt habis). */
    suspend fun onLockStartDue(forceAfterPrompt: Boolean = false) {
        val prefs = preferencesStore.preferences.first()
        if (!prefs.sleepScheduleEnabled) return
        val now = LocalDateTime.now()
        val window = scheduler.nextWindow(prefs, now) ?: return
        if (!window.contains(now) && now.isBefore(window.lockStartAt)) {
            // Alarm basi (jadwal berubah): jadwalkan ulang saja.
            scheduler.reschedule(prefs)
            return
        }
        when (prefs.activeMode) {
            ShuuchuuMode.STANDBY, ShuuchuuMode.REWARD ->
                enterSleep(window, now)
            ShuuchuuMode.FOCUS -> {
                if (forceAfterPrompt) {
                    enterSleep(window, now)
                } else {
                    showFocusPrompt(window, now)
                }
            }
            ShuuchuuMode.PREPARE_SLEEP -> Unit
            ShuuchuuMode.OFFLINE_REST, ShuuchuuMode.COOLDOWN -> {
                // Jangan potong jeda/transisi; evaluasi ulang 1 menit
                // lagi lewat alarm prompt-timeout.
                scheduler.schedulePromptTimeout(now.plusMinutes(1))
                Log.i(TAG, "Kunci tidur menunggu blok selesai (${prefs.activeMode})")
            }
        }
    }

    /** User memilih snooze 10 menit (maks 1× per malam, BR-04). */
    suspend fun onSnoozeChosen(): Boolean {
        val prefs = preferencesStore.preferences.first()
        val now = LocalDateTime.now()
        val window = scheduler.nextWindow(prefs, now) ?: return false
        if (!SleepScheduleCalculator.canSnooze(prefs.snoozeUsedDate, window.nightDate)) {
            Log.i(TAG, "Snooze sudah dipakai malam ini; masuk tidur")
            enterSleep(window, now)
            return false
        }
        preferencesStore.setSnoozeUsedDate(window.nightDate.toString())
        scheduler.cancelPromptTimeout()
        scheduler.scheduleSnoozeEnd(SleepScheduleCalculator.snoozeUntil(now))
        SleepPromptBus.clear()
        ShuuchuuNotifications.cancel(context, ShuuchuuNotifications.ID_SLEEP_PROMPT)
        return true
    }

    /** User memilih tutup sesi & masuk tidur dari prompt. */
    suspend fun onSleepNowChosen() {
        val prefs = preferencesStore.preferences.first()
        val now = LocalDateTime.now()
        val window = scheduler.nextWindow(prefs, now) ?: return
        scheduler.cancelPromptTimeout()
        SleepPromptBus.clear()
        ShuuchuuNotifications.cancel(context, ShuuchuuNotifications.ID_SLEEP_PROMPT)
        enterSleep(window, now)
    }

    /** Alarm jam bangun: tutup fase tidur dan jadwalkan malam berikut. */
    suspend fun onWakeDue() {
        runCatching { orchestrator.tick() }
            .onFailure { Log.e(TAG, "Tick saat jam bangun gagal", it) }
        val prefs = preferencesStore.preferences.first()
        scheduler.reschedule(prefs)
    }

    /**
     * Evaluasi jadwal saat boot / zona waktu berubah / jadwal diubah:
     * jadwalkan ulang, dan bila sekarang di dalam jendela kunci,
     * jalankan logika mulai kunci (BR-10, BR-30).
     */
    suspend fun evaluateScheduleNow() {
        val prefs = preferencesStore.preferences.first()
        val window = scheduler.reschedule(prefs) ?: return
        val now = LocalDateTime.now()
        if (window.contains(now) && prefs.activeMode != ShuuchuuMode.PREPARE_SLEEP) {
            onLockStartDue()
        }
    }

    private suspend fun enterSleep(window: SleepWindow, now: LocalDateTime) {
        val remainingSec = java.time.Duration.between(now, window.wakeAt).seconds
        runCatching {
            orchestrator.enterPrepareSleep(
                durationSec = remainingSec,
                nightDate = window.nightDate.toString(),
            )
        }.onFailure { error ->
            Log.e(TAG, "Masuk Prepare Sleep terjadwal gagal", error)
            return
        }
        SleepPromptBus.clear()
        ShuuchuuNotifications.cancel(context, ShuuchuuNotifications.ID_SLEEP_PROMPT)
        SessionServiceController.start(context)
        val prefs = preferencesStore.preferences.first()
        scheduler.reschedule(prefs)
    }

    private suspend fun showFocusPrompt(window: SleepWindow, now: LocalDateTime) {
        val prefs = preferencesStore.preferences.first()
        val canSnooze = SleepScheduleCalculator.canSnooze(
            prefs.snoozeUsedDate,
            window.nightDate,
        )
        val deadline = now.plusSeconds(SleepScheduleCalculator.PROMPT_TIMEOUT_SEC)
        scheduler.schedulePromptTimeout(deadline)
        SleepPromptBus.show(
            deadline.atZone(ZoneId.systemDefault()).toInstant().toEpochMilli(),
        )
        ShuuchuuNotifications.ensureChannels(context)
        val builder = NotificationCompat.Builder(
            context,
            ShuuchuuNotifications.CHANNEL_SLEEP,
        )
            .setSmallIcon(R.drawable.ic_stat_shuuchuu)
            .setContentTitle("Jam tidur sudah dekat")
            .setContentText(
                "Sesi fokus dapat segera diakhiri atau ditunda " +
                    "sejenak satu kali malam ini.",
            )
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setAutoCancel(true)
            .setContentIntent(ShuuchuuNotifications.mainActivityIntent(context))
            .addAction(
                0,
                "Tutup sesi & masuk jam tidur",
                actionIntent(PrepareSleepReceiver.ACTION_SLEEP_NOW, 1),
            )
        if (canSnooze) {
            builder.addAction(
                0,
                "Snooze 10 menit (1× malam ini)",
                actionIntent(PrepareSleepReceiver.ACTION_SNOOZE, 2),
            )
        }
        context.getSystemService(NotificationManager::class.java)
            ?.notify(ShuuchuuNotifications.ID_SLEEP_PROMPT, builder.build())
    }

    private fun actionIntent(action: String, requestCode: Int): PendingIntent {
        val intent = Intent(context, PrepareSleepReceiver::class.java).apply {
            this.action = action
        }
        return PendingIntent.getBroadcast(
            context,
            REQUEST_CODE_BASE + requestCode,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
    }

    private companion object {
        const val TAG = "SleepCoordinator"
        const val REQUEST_CODE_BASE = 2200
    }
}
