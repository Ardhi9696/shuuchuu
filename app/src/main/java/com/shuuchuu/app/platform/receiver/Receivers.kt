package com.shuuchuu.app.platform.receiver

import android.app.AlarmManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.util.Log
import com.shuuchuu.app.data.prefs.SessionPreferencesDataStore
import com.shuuchuu.app.domain.model.ShuuchuuMode
import com.shuuchuu.app.domain.oslogic.BootRecoveryDecision
import com.shuuchuu.app.domain.oslogic.BootRecoveryPolicy
import com.shuuchuu.app.domain.session.PhaseAlarmPolicy
import com.shuuchuu.app.domain.session.OrchestratorOutcome
import com.shuuchuu.app.domain.session.SessionOrchestrator
import com.shuuchuu.app.platform.alarm.PhaseAlarmScheduler
import com.shuuchuu.app.platform.alarm.PrepareSleepScheduler
import com.shuuchuu.app.platform.alarm.SleepAlarmKind
import com.shuuchuu.app.platform.alarm.SleepCoordinator
import com.shuuchuu.app.platform.service.DndController
import com.shuuchuu.app.platform.service.PhaseAlarmController
import com.shuuchuu.app.core.permission.PermissionIntents
import com.shuuchuu.app.platform.service.ShuuchuuNotifications
import com.shuuchuu.app.platform.service.SessionServiceController
import dagger.hilt.android.AndroidEntryPoint
import javax.inject.Inject
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

/**
 * Pemulihan pasca-reboot (BR-10): fase yang masih berjalan dilanjutkan
 * (service + overlay), fase yang sudah lewat ditutup sebagai pulih,
 * DND dipulihkan, dan alarm tidur dijadwalkan ulang.
 */
@AndroidEntryPoint
class BootCompletedReceiver : BroadcastReceiver() {

    @Inject
    lateinit var orchestrator: SessionOrchestrator

    @Inject
    lateinit var preferencesStore: SessionPreferencesDataStore

    @Inject
    lateinit var sleepCoordinator: SleepCoordinator

    @Inject
    lateinit var dndController: DndController

    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != Intent.ACTION_BOOT_COMPLETED &&
            intent.action != Intent.ACTION_LOCKED_BOOT_COMPLETED
        ) {
            return
        }
        val pendingResult = goAsync()
        CoroutineScope(Dispatchers.Default).launch {
            try {
                val prefs = preferencesStore.preferences.first()
                when (
                    BootRecoveryPolicy.decide(
                        mode = prefs.activeMode,
                        phaseEndEpochMs = prefs.phaseEndEpochMs,
                        nowEpochMs = System.currentTimeMillis(),
                    )
                ) {
                    BootRecoveryDecision.NO_SESSION -> {
                        runCatching { dndController.restoreIfNeeded(prefs) }
                            .onFailure { Log.e(TAG, "Restore DND pasca-boot gagal", it) }
                    }
                    BootRecoveryDecision.RESUME_SESSION -> {
                        runCatching { orchestrator.recover() }
                            .onFailure { Log.e(TAG, "Pemulihan sesi pasca-boot gagal", it) }
                        SessionServiceController.start(context)
                    }
                    BootRecoveryDecision.CLOSE_EXPIRED_SESSION -> {
                        runCatching { orchestrator.recover() }
                            .onFailure { Log.e(TAG, "Menutup sesi kedaluwarsa gagal", it) }
                        val after = preferencesStore.preferences.first()
                        if (after.activeMode != ShuuchuuMode.STANDBY) {
                            SessionServiceController.start(context)
                        } else {
                            runCatching { dndController.restoreIfNeeded(after) }
                                .onFailure { Log.e(TAG, "Restore DND pasca-boot gagal", it) }
                        }
                    }
                }
                runCatching { sleepCoordinator.evaluateScheduleNow() }
                    .onFailure { Log.e(TAG, "Evaluasi jadwal tidur pasca-boot gagal", it) }
            } finally {
                pendingResult.finish()
            }
        }
    }

    private companion object {
        const val TAG = "BootCompletedReceiver"
    }
}

/** Perubahan zona waktu / jam sistem: jadwalkan ulang tidur (BR-30). */
@AndroidEntryPoint
class TimeZoneChangeReceiver : BroadcastReceiver() {

    @Inject
    lateinit var sleepCoordinator: SleepCoordinator

    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != Intent.ACTION_TIMEZONE_CHANGED &&
            intent.action != Intent.ACTION_TIME_CHANGED
        ) {
            return
        }
        val pendingResult = goAsync()
        CoroutineScope(Dispatchers.Default).launch {
            try {
                runCatching { sleepCoordinator.evaluateScheduleNow() }
                    .onFailure { Log.e(TAG, "Jadwal ulang pasca zona waktu gagal", it) }
            } finally {
                pendingResult.finish()
            }
        }
    }

    private companion object {
        const val TAG = "TimeZoneChangeReceiver"
    }
}

/** Penerima alarm Prepare Sleep + aksi notifikasi prompt (BR-04). */
@AndroidEntryPoint
class PrepareSleepReceiver : BroadcastReceiver() {

    @Inject
    lateinit var sleepCoordinator: SleepCoordinator

    override fun onReceive(context: Context, intent: Intent) {
        val pendingResult = goAsync()
        CoroutineScope(Dispatchers.Default).launch {
            try {
                runCatching {
                    when (intent.action) {
                        SleepAlarmKind.REMINDER.action ->
                            sleepCoordinator.onReminder()
                        SleepAlarmKind.LOCK_START.action ->
                            sleepCoordinator.onLockStartDue()
                        SleepAlarmKind.WAKE.action ->
                            sleepCoordinator.onWakeDue()
                        SleepAlarmKind.PROMPT_TIMEOUT.action ->
                            sleepCoordinator.onLockStartDue(forceAfterPrompt = true)
                        SleepAlarmKind.SNOOZE_END.action ->
                            sleepCoordinator.onLockStartDue(forceAfterPrompt = true)
                        ACTION_SLEEP_NOW -> sleepCoordinator.onSleepNowChosen()
                        ACTION_SNOOZE -> sleepCoordinator.onSnoozeChosen()
                        else -> Log.w(TAG, "Aksi alarm tidur tak dikenal: ${intent.action}")
                    }
                }.onFailure { Log.e(TAG, "Menangani alarm tidur gagal", it) }
            } finally {
                pendingResult.finish()
            }
        }
    }

    companion object {
        const val ACTION_SLEEP_NOW = "com.shuuchuu.app.action.SLEEP_NOW"
        const val ACTION_SNOOZE = "com.shuuchuu.app.action.SLEEP_SNOOZE"
        private const val TAG = "PrepareSleepReceiver"
    }
}

/**
 * Alarm cadangan akhir fase: men-tick orkestrator dan menghidupkan
 * service lagi bila sesi masih aktif (mitigasi OEM membunuh service).
 */
@AndroidEntryPoint
class PhaseAlarmReceiver : BroadcastReceiver() {

    @Inject
    lateinit var orchestrator: SessionOrchestrator

    @Inject
    lateinit var preferencesStore: SessionPreferencesDataStore

    @Inject
    lateinit var phaseAlarmController: PhaseAlarmController

    @Inject
    lateinit var phaseAlarmScheduler: PhaseAlarmScheduler

    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != ACTION_PHASE_END) return
        val pendingResult = goAsync()
        CoroutineScope(Dispatchers.Default).launch {
            try {
                Log.i(TAG, "Alarm akhir fase diterima")
                runCatching { orchestrator.tick() }
                    .onSuccess { outcome ->
                        phaseAlarmController.onOutcome(outcome)
                        // Alarm bisa terbangun sebelum timer monotonic
                        // selesai (skew anchor/OEM): jadwalkan trigger
                        // berikutnya/retry, jangan hilang sampai app
                        // dibuka. Awaiting confirm = ringtone/notif
                        // sudah dipasang controller di atas.
                        when (outcome) {
                            is OrchestratorOutcome.Running ->
                                phaseAlarmScheduler.scheduleForSnapshot(
                                    outcome.snapshot,
                                    force = true,
                                )
                            else -> phaseAlarmScheduler.cancel()
                        }
                    }
                    .onFailure { Log.e(TAG, "Tick alarm fase gagal", it) }
                val prefs = runCatching { preferencesStore.preferences.first() }
                    .onFailure { Log.e(TAG, "Baca preferensi alarm gagal", it) }
                    .getOrNull()
                if (prefs != null && prefs.activeMode != ShuuchuuMode.STANDBY) {
                    SessionServiceController.start(context)
                }
            } finally {
                pendingResult.finish()
            }
        }
    }

    companion object {
        const val ACTION_PHASE_END = "com.shuuchuu.app.action.PHASE_END"
        private const val TAG = "PhaseAlarmReceiver"
    }
}

/** Izin exact alarm baru diberikan: jadwalkan ulang alarm tidur. */
@AndroidEntryPoint
class ExactAlarmPermissionReceiver : BroadcastReceiver() {

    @Inject
    lateinit var preferencesStore: SessionPreferencesDataStore

    @Inject
    lateinit var scheduler: PrepareSleepScheduler

    @Inject
    lateinit var orchestrator: SessionOrchestrator

    @Inject
    lateinit var phaseAlarmScheduler: PhaseAlarmScheduler

    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action !=
            AlarmManager.ACTION_SCHEDULE_EXACT_ALARM_PERMISSION_STATE_CHANGED
        ) {
            return
        }
        val pendingResult = goAsync()
        CoroutineScope(Dispatchers.Default).launch {
            try {
                val prefs = preferencesStore.preferences.first()
                runCatching { scheduler.reschedule(prefs) }
                    .onFailure { Log.e(TAG, "Jadwal ulang exact alarm gagal", it) }
                runCatching { orchestrator.tick() }
                    .onSuccess { outcome ->
                        if (outcome is OrchestratorOutcome.Running) {
                            phaseAlarmScheduler.scheduleForSnapshot(
                                outcome.snapshot,
                                force = true,
                            )
                        }
                    }
                    .onFailure {
                        Log.e(TAG, "Jadwal ulang alarm fase exact gagal", it)
                    }
            } finally {
                pendingResult.finish()
            }
        }
    }

    private companion object {
        const val TAG = "ExactAlarmReceiver"
    }
}

/**
 * Aksi notifikasi alarm transisi: Oke (bisukan), Oke Istirahat, dan
 * Overtime dari notifikasi ngambang saat aplikasi di latar.
 */
@AndroidEntryPoint
class PhaseTransitionReceiver : BroadcastReceiver() {

    @Inject
    lateinit var orchestrator: SessionOrchestrator

    @Inject
    lateinit var phaseAlarmController: PhaseAlarmController

    @Inject
    lateinit var phaseAlarmScheduler: PhaseAlarmScheduler

    override fun onReceive(context: Context, intent: Intent) {
        val pendingResult = goAsync()
        CoroutineScope(Dispatchers.Default).launch {
            try {
                val route = PhaseAlarmPolicy.routeNotificationAction(intent.action)
                Log.i(TAG, "Aksi notifikasi diterima: $route")
                val outcome = runCatching {
                    when (route) {
                        PhaseAlarmPolicy.NotificationAction.CONFIRM ->
                            orchestrator.confirmTransition()
                        PhaseAlarmPolicy.NotificationAction.OVERTIME ->
                            orchestrator.chooseOvertime()
                        PhaseAlarmPolicy.NotificationAction.REST ->
                            orchestrator.chooseRest()
                        PhaseAlarmPolicy.NotificationAction.OPEN_FOCUS -> {
                            openFocusModeSettings(context)
                            orchestrator.tick()
                        }
                        PhaseAlarmPolicy.NotificationAction.UNKNOWN -> {
                            Log.w(TAG, "Aksi tak dikenal: ${intent.action}")
                            orchestrator.tick()
                        }
                    }
                }.onFailure {
                    Log.e(TAG, "Menangani aksi notifikasi gagal: $route", it)
                }.getOrNull()
                // Controller membisukan hanya bila keadaan menunggu
                // benar-benar selesai; gerbang Reward yang masih
                // tertutup tetap berbunyi/menunggu.
                outcome?.let {
                    runCatching {
                        phaseAlarmController.onOutcome(it)
                        when (it) {
                            is OrchestratorOutcome.Running ->
                                phaseAlarmScheduler.scheduleForSnapshot(
                                    it.snapshot,
                                    force = true,
                                )
                            else -> phaseAlarmScheduler.cancel()
                        }
                    }.onFailure { e ->
                        Log.e(TAG, "Alarm/jadwal pasca-aksi gagal", e)
                    }
                }
                val prefs = runCatching { orchestrator.currentPreferences() }
                    .onFailure { Log.e(TAG, "Membaca preferensi pasca-aksi gagal", it) }
                    .getOrNull()
                if (prefs != null && prefs.activeMode != ShuuchuuMode.STANDBY) {
                    SessionServiceController.start(context)
                }
            } finally {
                pendingResult.finish()
            }
        }
    }

    private fun openFocusModeSettings(context: Context) {
        for (intent in PermissionIntents.focusModeSettingsIntents(context)) {
            val launched = runCatching {
                context.startActivity(
                    Intent(intent).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
                )
            }.onFailure { error ->
                Log.w(TAG, "Intent Focus Mode gagal, coba fallback", error)
            }.isSuccess
            if (launched) return
        }
        Log.e(TAG, "Semua intent Focus Mode OS gagal dibuka")
    }

    private companion object {
        const val TAG = "PhaseTransitionReceiver"
    }
}
