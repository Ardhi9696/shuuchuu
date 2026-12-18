package com.shuuchuu.app.platform.service

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import androidx.core.app.NotificationCompat
import com.shuuchuu.app.MainActivity
import com.shuuchuu.app.R
import com.shuuchuu.app.domain.model.ShuuchuuMode
import com.shuuchuu.app.domain.session.SessionSnapshot
import com.shuuchuu.app.domain.session.TimerFormat

/** Kanal & pembangun notifikasi Shuuchuu (service, tidur, ringkasan). */
object ShuuchuuNotifications {
    const val CHANNEL_SESSION = "shuuchuu_session"
    const val CHANNEL_SLEEP = "shuuchuu_sleep"
    const val CHANNEL_SUMMARY = "shuuchuu_summary"

    const val ID_FOREGROUND = 1001
    const val ID_SLEEP_REMINDER = 1002
    const val ID_SLEEP_PROMPT = 1003
    const val ID_SUMMARY = 1004
    const val ID_FOCUS_DONE = 1005

    fun ensureChannels(context: Context) {
        val manager = context.getSystemService(NotificationManager::class.java)
            ?: return
        manager.createNotificationChannel(
            NotificationChannel(
                CHANNEL_SESSION,
                "Sesi fokus berjalan",
                NotificationManager.IMPORTANCE_LOW,
            ).apply {
                description = "Status fase dan sisa waktu sesi Shuuchuu"
                setShowBadge(false)
            },
        )
        manager.createNotificationChannel(
            NotificationChannel(
                CHANNEL_SLEEP,
                "Prepare Sleep",
                NotificationManager.IMPORTANCE_DEFAULT,
            ).apply {
                description = "Pengingat dan prompt jadwal Prepare Sleep"
            },
        )
        manager.createNotificationChannel(
            NotificationChannel(
                CHANNEL_SUMMARY,
                "Ringkasan sesi",
                NotificationManager.IMPORTANCE_LOW,
            ).apply {
                description = "Hasil blok fokus yang selesai"
            },
        )
    }

    fun modeLabel(mode: ShuuchuuMode): String = when (mode) {
        ShuuchuuMode.STANDBY -> "Siaga"
        ShuuchuuMode.FOCUS -> "Fokus"
        ShuuchuuMode.OFFLINE_REST -> "Istirahat No HP"
        ShuuchuuMode.REWARD -> "Reward"
        ShuuchuuMode.COOLDOWN -> "Transisi"
        ShuuchuuMode.PREPARE_SLEEP -> "Prepare Sleep"
    }

    /** Notifikasi persisten foreground service: fase + sisa waktu. */
    fun foregroundNotification(
        context: Context,
        snapshot: SessionSnapshot?,
    ): Notification {
        val title = snapshot?.let {
            "Shuuchuu · ${modeLabel(it.state.mode)}"
        } ?: "Shuuchuu · Sesi berjalan"
        val text = snapshot?.let {
            when {
                it.awaitingFocusDecision ->
                    "Fokus selesai. Pilih overtime atau mulai istirahat."
                it.overtimeSec > 0 ->
                    "Overtime ${TimerFormat.formatOvertimeSec(it.overtimeSec)}" +
                        " · ${it.presetName}"
                else ->
                    "Sisa ${TimerFormat.formatRemainingMs(it.remainingMs)}" +
                        " · ${it.presetName}"
            }
        } ?: "Timer fokus berjalan"
        return NotificationCompat.Builder(context, CHANNEL_SESSION)
            .setSmallIcon(R.drawable.ic_stat_shuuchuu)
            .setContentTitle(title)
            .setContentText(text)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setSilent(true)
            .setContentIntent(mainActivityIntent(context))
            .setCategory(NotificationCompat.CATEGORY_SERVICE)
            .build()
    }

    fun sleepReminderNotification(context: Context, lockStartLabel: String): Notification =
        NotificationCompat.Builder(context, CHANNEL_SLEEP)
            .setSmallIcon(R.drawable.ic_stat_shuuchuu)
            .setContentTitle("Prepare Sleep sebentar lagi")
            .setContentText(
                "Kunci tidur mulai pukul $lockStartLabel. " +
                    "Selesaikan urusanmu pelan-pelan.",
            )
            .setAutoCancel(true)
            .setContentIntent(mainActivityIntent(context))
            .build()

    fun summaryNotification(context: Context, title: String, text: String): Notification =
        NotificationCompat.Builder(context, CHANNEL_SUMMARY)
            .setSmallIcon(R.drawable.ic_stat_shuuchuu)
            .setContentTitle(title)
            .setContentText(text)
            .setAutoCancel(true)
            .setContentIntent(mainActivityIntent(context))
            .build()

    fun mainActivityIntent(context: Context): PendingIntent {
        val intent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        return PendingIntent.getActivity(
            context,
            0,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
    }

    fun notify(context: Context, id: Int, notification: Notification) {
        ensureChannels(context)
        context.getSystemService(NotificationManager::class.java)
            ?.notify(id, notification)
    }

    fun cancel(context: Context, id: Int) {
        context.getSystemService(NotificationManager::class.java)?.cancel(id)
    }
}
