package com.shuuchuu.app.platform.alarm

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import android.util.Log
import com.shuuchuu.app.core.permission.PermissionChecker
import com.shuuchuu.app.data.prefs.SessionPreferences
import com.shuuchuu.app.domain.oslogic.SleepScheduleCalculator
import com.shuuchuu.app.domain.oslogic.SleepWindow
import com.shuuchuu.app.platform.receiver.PhaseAlarmReceiver
import com.shuuchuu.app.platform.receiver.PrepareSleepReceiver
import com.shuuchuu.app.domain.session.PhaseEndAlarmDecision
import com.shuuchuu.app.domain.session.PhaseEndAlarmPolicy
import com.shuuchuu.app.domain.session.SessionSnapshot
import dagger.hilt.android.qualifiers.ApplicationContext
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneId
import javax.inject.Inject
import javax.inject.Singleton

/** Jenis alarm Prepare Sleep yang dijadwalkan (BR-04). */
enum class SleepAlarmKind(val action: String) {
    REMINDER("com.shuuchuu.app.action.SLEEP_REMINDER"),
    LOCK_START("com.shuuchuu.app.action.SLEEP_LOCK_START"),
    WAKE("com.shuuchuu.app.action.SLEEP_WAKE"),
    PROMPT_TIMEOUT("com.shuuchuu.app.action.SLEEP_PROMPT_TIMEOUT"),
    SNOOZE_END("com.shuuchuu.app.action.SLEEP_SNOOZE_END"),
}

/**
 * Penjadwalan AlarmManager Prepare Sleep (BR-04, BR-30): pengingat
 * H-15, mulai kunci, dan jam bangun. Exact alarm dipakai bila izin
 * diberikan; bila tidak, fallback inexact `setAndAllowWhileIdle`
 * dan UI menampilkan statusnya dengan jujur.
 */
@Singleton
class PrepareSleepScheduler @Inject constructor(
    @ApplicationContext private val context: Context,
    private val permissionChecker: PermissionChecker,
) {
    private val alarmManager: AlarmManager?
        get() = context.getSystemService(AlarmManager::class.java)

    /** Jendela tidur berikutnya dari preferensi; null bila nonaktif. */
    fun nextWindow(prefs: SessionPreferences, now: LocalDateTime = LocalDateTime.now()): SleepWindow? {
        if (!prefs.sleepScheduleEnabled) return null
        return SleepScheduleCalculator.nextWindow(
            now = now,
            bedtime = LocalTime.of(prefs.sleepBedtimeHour, prefs.sleepBedtimeMinute),
            preDurationMin = prefs.sleepPreDurationMin,
            wakeTime = LocalTime.of(prefs.wakeHour, prefs.wakeMinute),
        )
    }

    /**
     * Jadwalkan ulang tiga alarm dari preferensi. Dipanggil saat
     * jadwal diubah, boot, zona waktu berubah, dan izin exact alarm
     * baru diberikan. Mengembalikan jendela yang dijadwalkan.
     */
    fun reschedule(prefs: SessionPreferences): SleepWindow? {
        cancelAll()
        val window = nextWindow(prefs) ?: return null
        val now = LocalDateTime.now()
        if (window.reminderAt.isAfter(now)) {
            schedule(SleepAlarmKind.REMINDER, window.reminderAt)
        }
        if (window.lockStartAt.isAfter(now)) {
            schedule(SleepAlarmKind.LOCK_START, window.lockStartAt)
        }
        if (window.wakeAt.isAfter(now)) {
            schedule(SleepAlarmKind.WAKE, window.wakeAt)
        }
        Log.i(
            TAG,
            "Jadwal Prepare Sleep: kunci ${window.lockStartAt} " +
                "bangun ${window.wakeAt} exact=${permissionChecker.canScheduleExactAlarms()}",
        )
        return window
    }

    fun schedulePromptTimeout(at: LocalDateTime) =
        schedule(SleepAlarmKind.PROMPT_TIMEOUT, at)

    fun scheduleSnoozeEnd(at: LocalDateTime) =
        schedule(SleepAlarmKind.SNOOZE_END, at)

    fun cancelPromptTimeout() = cancel(SleepAlarmKind.PROMPT_TIMEOUT)

    fun cancelAll() {
        SleepAlarmKind.entries.forEach { cancel(it) }
    }

    private fun schedule(kind: SleepAlarmKind, at: LocalDateTime) {
        val manager = alarmManager ?: return
        val triggerMs = at.atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()
        val pendingIntent = pendingIntent(kind)
        runCatching {
            if (permissionChecker.canScheduleExactAlarms()) {
                manager.setExactAndAllowWhileIdle(
                    AlarmManager.RTC_WAKEUP,
                    triggerMs,
                    pendingIntent,
                )
            } else {
                // Fallback inexact: tetap dibangunkan, bisa bergeser
                // beberapa menit oleh sistem. UI jujur soal ini.
                manager.setAndAllowWhileIdle(
                    AlarmManager.RTC_WAKEUP,
                    triggerMs,
                    pendingIntent,
                )
            }
        }.onFailure { error ->
            Log.w(TAG, "Menjadwalkan alarm $kind gagal, coba inexact", error)
            runCatching {
                manager.setAndAllowWhileIdle(
                    AlarmManager.RTC_WAKEUP,
                    triggerMs,
                    pendingIntent,
                )
            }.onFailure { Log.e(TAG, "Alarm inexact $kind juga gagal", it) }
        }
    }

    private fun cancel(kind: SleepAlarmKind) {
        runCatching { alarmManager?.cancel(pendingIntent(kind)) }
            .onFailure { Log.w(TAG, "Membatalkan alarm $kind gagal", it) }
    }

    private fun pendingIntent(kind: SleepAlarmKind): PendingIntent {
        val intent = Intent(context, PrepareSleepReceiver::class.java).apply {
            action = kind.action
        }
        return PendingIntent.getBroadcast(
            context,
            kind.ordinal + REQUEST_CODE_BASE,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
    }

    private companion object {
        const val TAG = "PrepareSleepScheduler"
        const val REQUEST_CODE_BASE = 2000
    }
}

/**
 * Alarm cadangan akhir fase: memastikan transisi tetap terjadi walau
 * proses/service dibunuh OEM. Receiver men-tick orkestrator dan
 * menghidupkan kembali service bila sesi masih aktif.
 *
 * Penjadwalan dipanggil dari UI, service, dan receiver aksi/alarm —
 * bukan hanya service — supaya akhir REWARD tetap punya pemicu latar
 * walau service belum sempat tick setelah confirm Reward. Dedupe di
 * sini memakai identitas fase + trigger; [force] dipakai saat fase
 * berubah/confirm agar alarm lama yang mungkin dibatalkan OEM tidak
 * dianggap masih ada.
 */
@Singleton
class PhaseAlarmScheduler @Inject constructor(
    @ApplicationContext private val context: Context,
    private val permissionChecker: PermissionChecker,
) {
    private val alarmManager: AlarmManager?
        get() = context.getSystemService(AlarmManager::class.java)

    private var lastScheduleKey: String? = null

    @Synchronized
    fun scheduleForSnapshot(
        snapshot: SessionSnapshot,
        force: Boolean = false,
        nowEpochMs: Long = System.currentTimeMillis(),
    ) {
        when (
            val decision = PhaseEndAlarmPolicy.decide(
                mode = snapshot.state.mode,
                phaseStartEpochMs = snapshot.state.phaseStartEpochMs,
                phaseEndEpochMs = snapshot.state.phaseEndEpochMs,
                remainingMs = snapshot.remainingMs,
                overtimeSec = snapshot.overtimeSec,
                awaitingFocusDecision = snapshot.awaitingFocusDecision,
                awaitingConfirm = snapshot.awaitingConfirm,
                nowEpochMs = nowEpochMs,
            )
        ) {
            PhaseEndAlarmDecision.Cancel -> cancel()
            is PhaseEndAlarmDecision.Schedule -> {
                val key = "${snapshot.state.blockId}:" +
                    "${snapshot.state.mode}:${snapshot.state.phaseStartEpochMs}:" +
                    decision.triggerEpochMs
                if (!force && key == lastScheduleKey) return
                lastScheduleKey = key
                schedulePhaseEnd(decision.triggerEpochMs, snapshot.state.mode.name)
            }
        }
    }

    @Synchronized
    fun schedulePhaseEnd(triggerEpochMs: Long, modeName: String = "?") {
        val manager = alarmManager ?: run {
            Log.e(TAG, "AlarmManager tidak tersedia; alarm fase $modeName gagal")
            return
        }
        val trigger = if (triggerEpochMs <= System.currentTimeMillis()) {
            System.currentTimeMillis() + PhaseEndAlarmPolicy.RETRY_DELAY_MS
        } else {
            triggerEpochMs
        }
        val exact = permissionChecker.canScheduleExactAlarms()
        runCatching {
            if (exact) {
                manager.setExactAndAllowWhileIdle(
                    AlarmManager.RTC_WAKEUP,
                    trigger,
                    pendingIntent(),
                )
            } else {
                manager.setAndAllowWhileIdle(
                    AlarmManager.RTC_WAKEUP,
                    trigger,
                    pendingIntent(),
                )
            }
        }.onSuccess {
            Log.i(
                TAG,
                "Alarm akhir fase $modeName dijadwalkan trigger=$trigger exact=$exact",
            )
        }.onFailure { error ->
            Log.w(TAG, "Alarm cadangan fase $modeName gagal, coba inexact", error)
            runCatching {
                manager.setAndAllowWhileIdle(
                    AlarmManager.RTC_WAKEUP,
                    trigger,
                    pendingIntent(),
                )
            }.onFailure {
                Log.e(TAG, "Alarm inexact fase $modeName juga gagal", it)
                lastScheduleKey = null
            }
        }
    }

    @Synchronized
    fun cancel() {
        lastScheduleKey = null
        runCatching { alarmManager?.cancel(pendingIntent()) }
            .onFailure { Log.w(TAG, "Membatalkan alarm fase gagal", it) }
    }

    private fun pendingIntent(): PendingIntent {
        val intent = Intent(context, PhaseAlarmReceiver::class.java).apply {
            action = PhaseAlarmReceiver.ACTION_PHASE_END
        }
        return PendingIntent.getBroadcast(
            context,
            REQUEST_CODE,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
    }

    private companion object {
        const val TAG = "PhaseAlarmScheduler"
        const val REQUEST_CODE = 2100
    }
}

/** True bila perangkat API 31+ (exact alarm butuh izin khusus). */
val exactAlarmNeedsPermission: Boolean
    get() = Build.VERSION.SDK_INT >= Build.VERSION_CODES.S
