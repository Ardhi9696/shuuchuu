package com.shuuchuu.app.platform.service

import android.app.Service
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import android.os.PowerManager
import android.util.Log
import com.shuuchuu.app.core.designsystem.ShuuchuuHaptics
import com.shuuchuu.app.core.permission.PermissionChecker
import com.shuuchuu.app.data.prefs.SessionPreferences
import com.shuuchuu.app.data.prefs.SessionPreferencesDataStore
import com.shuuchuu.app.domain.model.ShuuchuuMode
import com.shuuchuu.app.domain.oslogic.FlipEvent
import com.shuuchuu.app.domain.oslogic.OverlayDecision
import com.shuuchuu.app.MainActivity
import com.shuuchuu.app.domain.oslogic.OverlayPolicy
import com.shuuchuu.app.domain.oslogic.OverlayStabilizer
import com.shuuchuu.app.domain.oslogic.RequiredFlipDecision
import com.shuuchuu.app.domain.oslogic.RequiredFlipPolicy
import com.shuuchuu.app.domain.session.NotificationTimerPolicy
import com.shuuchuu.app.domain.session.OrchestratorOutcome
import com.shuuchuu.app.domain.session.SessionOrchestrator
import com.shuuchuu.app.domain.session.SessionSnapshot
import com.shuuchuu.app.platform.alarm.PhaseAlarmScheduler
import com.shuuchuu.app.platform.detector.CallStateMonitor
import com.shuuchuu.app.platform.detector.ForegroundAppDetector
import com.shuuchuu.app.platform.detector.InstalledAppsProvider
import com.shuuchuu.app.platform.overlay.OverlayWindowManager
import com.shuuchuu.app.platform.sensor.FlipPhoneMonitor
import dagger.hilt.android.AndroidEntryPoint
import javax.inject.Inject
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

/**
 * Foreground service specialUse (M3): hidup hanya selama sesi aktif.
 * Tugasnya men-tick orkestrator di latar belakang, polling aplikasi
 * foreground 600 ms saat layar menyala, menampilkan overlay, memantau
 * flip phone & panggilan, merekonsiliasi DND, dan menjaga notifikasi
 * persisten fase/sisa waktu. Saat STANDBY service berhenti total
 * (baterai nol).
 */
@AndroidEntryPoint
class ShuuchuuMonitorService : Service() {

    @Inject
    lateinit var orchestrator: SessionOrchestrator

    @Inject
    lateinit var preferencesStore: SessionPreferencesDataStore

    @Inject
    lateinit var permissionChecker: PermissionChecker

    @Inject
    lateinit var foregroundAppDetector: ForegroundAppDetector

    @Inject
    lateinit var installedAppsProvider: InstalledAppsProvider

    @Inject
    lateinit var callStateMonitor: CallStateMonitor

    @Inject
    lateinit var overlayWindowManager: OverlayWindowManager

    @Inject
    lateinit var flipPhoneMonitor: FlipPhoneMonitor

    @Inject
    lateinit var dndController: DndController

    @Inject
    lateinit var phaseAlarmScheduler: PhaseAlarmScheduler

    @Inject
    lateinit var phaseAlarmController: PhaseAlarmController

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private var loopJob: Job? = null
    private var screenOn = true
    private var lastSnapshot: SessionSnapshot? = null
    private var flipPausedForNotification = false
    private var lastNotificationStateKey: String? = null
    private var flipPhaseKey: String? = null
    private var flipLiftedSinceMs: Long? = null
    private var flipHasFlippedThisPhase = false
    private var flipLastBuzzMs = 0L
    private var flipWasFaceDown = false
    private var flipLastReconcileMs = 0L
    private var wakeLock: PowerManager.WakeLock? = null
    private val overlayStabilizer = OverlayStabilizer()
    private var foregroundStarted = false

    private val screenReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            runCatching { handleScreenIntent(intent) }
                .onFailure { Log.e(TAG, "Receiver layar gagal", it) }
        }

        private fun handleScreenIntent(intent: Intent) {
            when (intent.action) {
                Intent.ACTION_SCREEN_OFF -> {
                    screenOn = false
                    // Polling berhenti saat layar mati; overlay disembunyikan
                    // supaya bangun layar tidak disambut window basi.
                    overlayStabilizer.reset()
                    overlayWindowManager.hide("layar mati")
                }
                Intent.ACTION_SCREEN_ON -> {
                    screenOn = true
                    // Bangun layar: capsule langsung sinkron detik ini,
                    // tidak menunggu bucket menit berikutnya.
                    lastNotificationStateKey = null
                    lastSnapshot?.let { updateNotification(it) }
                }
                Intent.ACTION_USER_PRESENT -> {
                    // Unlock di mode kunci: re-cek overlay+sensor tick berikut.
                    screenOn = true
                    flipPhaseKey = null
                }
            }
        }
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        SessionDiagnostics.resetStabilityCounters()
        SessionDiagnostics.serviceAlive = true
        SessionDiagnostics.touch()
        ShuuchuuNotifications.ensureChannels(this)
        screenOn = getSystemService(PowerManager::class.java)?.isInteractive != false
        registerReceiver(
            screenReceiver,
            IntentFilter().apply {
                addAction(Intent.ACTION_SCREEN_ON)
                addAction(Intent.ACTION_SCREEN_OFF)
                addAction(Intent.ACTION_USER_PRESENT)
            },
        )
        overlayWindowManager.onEmergencyExit = {
            scope.launch {
                runCatching { handleOutcome(orchestrator.emergencyExit()) }
                    .onFailure { Log.e(TAG, "Emergency exit dari overlay gagal", it) }
            }
        }
        overlayWindowManager.onConfirmTransition = {
            scope.launch {
                runCatching { handleOutcome(orchestrator.confirmTransition()) }
                    .onFailure { Log.e(TAG, "Confirm dari overlay gagal", it) }
            }
        }
        overlayWindowManager.onChooseOvertime = {
            scope.launch {
                runCatching { handleOutcome(orchestrator.chooseOvertime()) }
                    .onFailure { Log.e(TAG, "Overtime dari island gagal", it) }
            }
        }
        overlayWindowManager.onChooseRest = {
            scope.launch {
                runCatching { handleOutcome(orchestrator.chooseRest()) }
                    .onFailure { Log.e(TAG, "Istirahat dari island gagal", it) }
            }
        }
        flipPhoneMonitor.onFlipEvent = { event ->
            when (event) {
                FlipEvent.WARN -> if (!SessionDiagnostics.emergencyExitOpen) {
                    ShuuchuuHaptics(this).play(com.shuuchuu.app.core.designsystem.ShuuchuuHapticPattern.FLIP_REMINDER)
                }
                FlipEvent.GRACE_EXPIRED -> scope.launch {
                    runCatching { orchestrator.markCurrentPhaseUnclean() }
                        .onFailure { Log.e(TAG, "Menandai fase tidak bersih gagal", it) }
                }
                FlipEvent.NONE -> Unit
            }
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        // startForeground sekali per service hidup: memanggilnya tiap
        // start request membuat notifikasi status bar berkedip di
        // HyperOS (bug 1.0.5). Update isi lewat notify() ter-throttle.
        if (!foregroundStarted) {
            startForegroundWithNotification(lastSnapshot)
        }
        if (loopJob?.isActive != true) {
            loopJob = scope.launch { runLoop() }
        }
        return START_STICKY
    }

    override fun onTaskRemoved(rootIntent: Intent?) {
        // START_STICKY + anchor DataStore: status direkonstruksi saat
        // service dihidupkan ulang sistem (Dok. 04 §4.4.1).
        Log.i(TAG, "Task dihapus; service tetap menjaga sesi aktif")
        super.onTaskRemoved(rootIntent)
    }

    override fun onDestroy() {
        SessionDiagnostics.serviceAlive = false
        SessionDiagnostics.touch()
        loopJob?.cancel()
        foregroundStarted = false
        overlayStabilizer.reset()
        overlayWindowManager.hide("service berhenti")
        overlayWindowManager.onEmergencyExit = null
        overlayWindowManager.onConfirmTransition = null
        overlayWindowManager.onChooseOvertime = null
        overlayWindowManager.onChooseRest = null
        flipPhoneMonitor.stop()
        flipPhoneMonitor.onFlipEvent = null
        releaseWakeLock()
        runCatching { unregisterReceiver(screenReceiver) }
            .onFailure { Log.w(TAG, "Unregister receiver layar gagal", it) }
        scope.cancel()
        super.onDestroy()
    }

    private fun startForegroundWithNotification(snapshot: SessionSnapshot?) {
        // Builder notifikasi (termasuk promoted Live Updates API 36)
        // di dalam runCatching: kegagalannya tidak boleh membunuh
        // proses sebelum startForeground sempat dipanggil.
        runCatching {
            val notification =
                ShuuchuuNotifications.foregroundNotification(this, snapshot)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                startForeground(
                    ShuuchuuNotifications.ID_FOREGROUND,
                    notification,
                    ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE,
                )
            } else {
                startForeground(ShuuchuuNotifications.ID_FOREGROUND, notification)
            }
        }.onSuccess {
            foregroundStarted = true
            SessionDiagnostics.notificationPosts++
            SessionDiagnostics.foregroundResult = "berhasil"
            SessionDiagnostics.notificationResult =
                "terposting via startForeground"
            SessionDiagnostics.touch()
        }.onFailure { error ->
            SessionDiagnostics.foregroundResult =
                "gagal: ${error.javaClass.simpleName}"
            SessionDiagnostics.touch()
            Log.e(TAG, "startForeground gagal", error)
        }
    }

    private suspend fun runLoop() {
        // Seed whitelist sistem ke app_rules sekali per service hidup,
        // supaya aturan selalu-allowed tercatat jujur di database.
        runCatching { seedSystemWhitelist() }
            .onFailure { Log.e(TAG, "Seed whitelist gagal", it) }
        while (true) {
            val prefs = runCatching { preferencesStore.preferences.first() }
                .onFailure { Log.e(TAG, "Membaca preferensi di service gagal", it) }
                .getOrNull()
            if (prefs == null) {
                delay(TICK_MS)
                continue
            }
            if (prefs.activeMode == ShuuchuuMode.STANDBY) {
                shutdown(prefs)
                return
            }
            runCatching { handleOutcome(orchestrator.tick()) }
                .onFailure { Log.e(TAG, "Tick orkestrator di service gagal", it) }

            val currentPrefs = runCatching { preferencesStore.preferences.first() }
                .getOrDefault(prefs)
            if (currentPrefs.activeMode == ShuuchuuMode.STANDBY) {
                shutdown(currentPrefs)
                return
            }
            // Satu exception OS-feature (overlay/sensor/detektor)
            // tidak boleh membunuh loop/proses: degradasi + log.
            runCatching { reconcileOsFeatures(currentPrefs) }
                .onFailure {
                    SessionDiagnostics.islandResult =
                        "reconcile gagal: ${it.javaClass.simpleName}"
                    SessionDiagnostics.touch()
                    Log.e(TAG, "Rekonsiliasi fitur OS gagal (degradasi)", it)
                }
            // Polling 300 ms khusus mode kunci layar menyala (overlay
            // responsif); mode lain 600 ms demi baterai.
            delay(
                if (screenOn && currentPrefs.activeMode.isLockMode) {
                    LOCK_TICK_MS
                } else {
                    TICK_MS
                },
            )
        }
    }

    private suspend fun shutdown(prefs: SessionPreferences) {
        releaseWakeLock()
        foregroundStarted = false
        overlayStabilizer.reset()
        overlayWindowManager.hide("standby")
        flipPhoneMonitor.stop()
        phaseAlarmScheduler.cancel()
        runCatching { dndController.reconcile(prefs) }
            .onFailure { Log.e(TAG, "Rekonsiliasi DND saat berhenti gagal", it) }
        stopForeground(STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    private fun handleOutcome(outcome: OrchestratorOutcome) {
        // Alarm transisi + keputusan FOCUS (dedupe di controller).
        phaseAlarmController.onOutcome(outcome)
        when (outcome) {
            OrchestratorOutcome.Idle -> {
                lastSnapshot = null
                overlayWindowManager.snapshotFlow.value = null
            }
            is OrchestratorOutcome.Running -> {
                lastSnapshot = outcome.snapshot
                overlayWindowManager.snapshotFlow.value = outcome.snapshot
                if (outcome.phaseChanged) {
                    ShuuchuuHaptics(this).playForMode(outcome.snapshot.state.mode)
                    lastNotificationStateKey = null
                    if (outcome.snapshot.state.mode.isLockMode) {
                        autoLaunchLockScreen()
                    }
                }
                updateNotification(outcome.snapshot)
                phaseAlarmScheduler.scheduleForSnapshot(
                    outcome.snapshot,
                    force = outcome.phaseChanged,
                )
            }
            is OrchestratorOutcome.Finished -> {
                phaseAlarmScheduler.cancel()
                lastSnapshot = null
                overlayWindowManager.snapshotFlow.value = null
                overlayStabilizer.reset()
                overlayWindowManager.hide("blok selesai")
                val result = outcome.result
                ShuuchuuNotifications.notify(
                    this,
                    ShuuchuuNotifications.ID_SUMMARY,
                    ShuuchuuNotifications.summaryNotification(
                        this,
                        title = when {
                            result.emergencyExit -> "Kunci dibuka"
                            result.prepareSleep -> "Prepare Sleep selesai"
                            result.completed -> "Blok selesai"
                            else -> "Blok berakhir"
                        },
                        text = "${result.presetName} · +${result.expEarned} EXP",
                    ),
                )
            }
        }
    }

    /**
     * Auto-launch ke layar kunci saat masuk fase kunci (confirm
     * Istirahat/Transisi, Prepare Sleep mulai). Izin overlay yang
     * diberikan adalah pengecualian background-activity-launch
     * Android; showWhenLocked menampilkan di atas lockscreen tanpa
     * melewati keyguard aman. Bila OEM menahan, kegagalan di-log dan
     * island/notifikasi/overlay tetap menjadi fallback.
     */
    private fun autoLaunchLockScreen() {
        runCatching {
            startActivity(
                Intent(this, MainActivity::class.java).apply {
                    flags = Intent.FLAG_ACTIVITY_NEW_TASK or
                        Intent.FLAG_ACTIVITY_SINGLE_TOP or
                        Intent.FLAG_ACTIVITY_REORDER_TO_FRONT
                },
            )
        }.onFailure { error ->
            Log.w(TAG, "Auto-launch layar kunci ditahan OS/OEM", error)
        }
    }

    private fun updateNotification(snapshot: SessionSnapshot) {
        // Capsule HyperIsland hanya membaca short critical text
        // (chronometer tidak diteruskan, bukti 1.0.9), jadi posting
        // ulang tiap detik tampil berubah selama layar menyala;
        // layar mati bucket menit saja. Anti-flicker: ID sama,
        // onlyAlertOnce, kanal senyap, title/teks/ikon tetap, tanpa
        // startForeground ulang (jalur flicker 1.0.5/1.0.6 mati).
        val stateKey = NotificationTimerPolicy.updateKey(
            mode = snapshot.state.mode.name,
            awaitingConfirm = snapshot.awaitingConfirm,
            awaitingFocusDecision = snapshot.awaitingFocusDecision,
            awaitingRewardGate = snapshot.awaitingRewardGate,
            pausedForFlip = flipPausedForNotification,
            remainingMs = snapshot.remainingMs,
            overtimeSec = snapshot.overtimeSec,
            phaseEndEpochMs = snapshot.state.phaseEndEpochMs,
            screenOn = screenOn,
        )
        if (stateKey == lastNotificationStateKey) {
            return
        }
        lastNotificationStateKey = stateKey
        val manager = getSystemService(android.app.NotificationManager::class.java)
        runCatching {
            manager?.notify(
                ShuuchuuNotifications.ID_FOREGROUND,
                ShuuchuuNotifications.foregroundNotification(
                    this,
                    snapshot,
                    pausedForFlip = flipPausedForNotification,
                ),
            )
        }.onSuccess {
            SessionDiagnostics.notificationPosts++
            SessionDiagnostics.notificationResult = "terposting"
            SessionDiagnostics.touch()
        }.onFailure {
            SessionDiagnostics.notificationResult =
                "gagal: ${it.javaClass.simpleName}"
            SessionDiagnostics.touch()
            Log.w(TAG, "Update notifikasi service gagal", it)
        }
    }

    /** Overlay, flip, DND — dievaluasi tiap tick, semua degradasi aman. */
    private suspend fun reconcileOsFeatures(prefs: SessionPreferences) {
        overlayWindowManager.flipRequired = prefs.flipRequiredEnabled
        overlayWindowManager.wakeHour = prefs.wakeHour
        overlayWindowManager.wakeMinute = prefs.wakeMinute

        runCatching { dndController.reconcile(prefs) }
            .onFailure { Log.e(TAG, "Rekonsiliasi DND gagal", it) }

        reconcileFlip(prefs)

        if (!screenOn) {
            overlayStabilizer.reset()
            overlayWindowManager.hide("layar mati")
            return
        }
        val foregroundPackage = foregroundAppDetector.foregroundPackage()
        val rawDecision = OverlayPolicy.decide(
            mode = prefs.activeMode,
            foregroundPackage = foregroundPackage,
            ownPackage = packageName,
            absoluteWhitelist = installedAppsProvider.absoluteWhitelist(),
            launcherPackages = installedAppsProvider.launcherPackages(),
            rules = runCatching { orchestrator.appRules() }
                .onFailure { Log.e(TAG, "Membaca app_rules gagal", it) }
                .getOrDefault(emptyMap()),
            callActive = callStateMonitor.isCallActive(),
            rewardGateWaiting = lastSnapshot?.awaitingRewardGate == true,
            awaitingDecision = lastSnapshot?.let {
                it.awaitingFocusDecision || it.awaitingConfirm ||
                    it.awaitingRewardGate
            } == true,
            dynamicIslandEnabled = prefs.dynamicIslandEnabled,
            ownActivityForeground =
                SessionDiagnostics.activityForeground,
            promotedLiveUpdateActive =
                ShuuchuuNotifications.canPostLiveUpdates(this),
        )
        SessionDiagnostics.indicatorMode = when {
            ShuuchuuNotifications.canPostLiveUpdates(this) ->
                "Live Updates OS (pill overlay disembunyikan)"
            prefs.dynamicIslandEnabled -> "pill overlay"
            else -> "notifikasi saja (Dynamic Island mati)"
        }
        // Hysteresis anti-flicker: HIDE harus stabil beberapa tick
        // sebelum pill dilepas; panggilan aktif langsung hide.
        val decision = overlayStabilizer.next(
            rawDecision,
            immediateHide = callStateMonitor.isCallActive(),
        )
        SessionDiagnostics.lastDecision =
            "$decision (mentah $rawDecision)"
        SessionDiagnostics.lastForegroundPackage =
            foregroundPackage ?: "tidak diketahui"
        SessionDiagnostics.touch()
        if (decision != OverlayDecision.HIDE &&
            !permissionChecker.canDrawOverlays()
        ) {
            // Izin overlay belum ada/dicabut: penguncian in-app saja.
            overlayStabilizer.reset()
            overlayWindowManager.hide("izin overlay tidak ada")
            return
        }
        overlayWindowManager.apply(decision)
    }

    private suspend fun reconcileFlip(prefs: SessionPreferences) {
        val inRest = prefs.activeMode == ShuuchuuMode.OFFLINE_REST ||
            prefs.activeMode == ShuuchuuMode.COOLDOWN
        val shouldRun = inRest &&
            (prefs.flipPhoneEnabled || prefs.flipRequiredEnabled)
        if (!shouldRun) {
            if (flipPausedForNotification) {
                flipPausedForNotification = false
                lastNotificationStateKey = null
                lastSnapshot?.let { updateNotification(it) }
            }
            releaseWakeLock()
            if (flipPhoneMonitor.isRunning) flipPhoneMonitor.stop()
            flipPhaseKey = null
            flipLiftedSinceMs = null
            flipHasFlippedThisPhase = false
            return
        }
        val phaseKey = "${prefs.activeBlockId}:${prefs.activeMode}:${prefs.cycleIndex}"
        if (!flipPhoneMonitor.isRunning) {
            flipPhoneMonitor.start()
            flipPhaseKey = phaseKey
            flipLiftedSinceMs = android.os.SystemClock.elapsedRealtime()
            flipHasFlippedThisPhase = false
        } else if (flipPhaseKey != phaseKey) {
            flipPhoneMonitor.resetPhase()
            flipPhaseKey = phaseKey
            flipLiftedSinceMs = android.os.SystemClock.elapsedRealtime()
            flipHasFlippedThisPhase = false
        }
        // Flip wajib: getar berdenyut sampai telungkup.
        acquireWakeLockIfNeeded(prefs)
        val now = android.os.SystemClock.elapsedRealtime()
        // Proximity near menguatkan face-down bila tersedia; tanpa
        // sensor proximity, face-down gravitasi saja yang menentukan.
        val gravityFaceDown = flipPhoneMonitor.isFaceDown
        val proximityNear = flipPhoneMonitor.isProximityNear
        val faceDown = when {
            gravityFaceDown != true -> gravityFaceDown
            proximityNear == null -> true
            else -> proximityNear
        }
        if (faceDown == true && !flipWasFaceDown &&
            prefs.flipRequiredEnabled
        ) {
            ShuuchuuHaptics(this).play(
                com.shuuchuu.app.core.designsystem
                    .ShuuchuuHapticPattern.FLIP_CONFIRMED,
            )
        }
        flipWasFaceDown = faceDown == true
        if (faceDown == true) {
            flipHasFlippedThisPhase = true
            flipLiftedSinceMs = null
        } else if (flipLiftedSinceMs == null) {
            flipLiftedSinceMs = now
        }
        val decision = RequiredFlipPolicy.decide(
            enabled = prefs.flipRequiredEnabled,
            mode = prefs.activeMode,
            faceDown = faceDown,
            liftedSinceMs = flipLiftedSinceMs,
            nowMs = now,
            callActive = callStateMonitor.isCallActive(),
            hasFlippedThisPhase = flipHasFlippedThisPhase,
            emergencyExitOpen = SessionDiagnostics.emergencyExitOpen,
        )
        if (SessionDiagnostics.emergencyExitOpen) {
            ShuuchuuHaptics(this).cancel()
        }
        val pausedNow = decision == RequiredFlipDecision.PAUSED_GRACE ||
            decision == RequiredFlipDecision.PAUSED_BUZZ
        if (pausedNow != flipPausedForNotification) {
            flipPausedForNotification = pausedNow
            lastNotificationStateKey = null
            lastSnapshot?.let { updateNotification(it) }
            // Akhir fase bergeser selama pause; jadwalkan ulang alarm
            // latar ke anchor terbaru (dedupe scheduler menangani).
            lastSnapshot?.let { phaseAlarmScheduler.scheduleForSnapshot(it) }
        }
        // Flip-to-Tick: pause timer selama belum telungkup.
        if (decision == RequiredFlipDecision.PAUSED_GRACE ||
            decision == RequiredFlipDecision.PAUSED_BUZZ
        ) {
            val delta = if (flipLastReconcileMs > 0L) {
                (now - flipLastReconcileMs).coerceIn(0L, 2_000L)
            } else {
                LOCK_TICK_MS
            }
            runCatching { orchestrator.pausePhaseForFlip(delta) }
                .onFailure { Log.e(TAG, "Pause flip gagal", it) }
        }
        flipLastReconcileMs = now
        if (decision == RequiredFlipDecision.PAUSED_BUZZ && screenOn &&
            now - flipLastBuzzMs >= FLIP_BUZZ_INTERVAL_MS
        ) {
            flipLastBuzzMs = now
            ShuuchuuHaptics(this).play(
                com.shuuchuu.app.core.designsystem
                    .ShuuchuuHapticPattern.FLIP_REQUIRED,
            )
        }
    }

    /**
     * PARTIAL_WAKE_LOCK ter-timeout maks 30 menit, hanya mode kunci
     * disiplin ketat, agar sensor/timer tidak dibekukan OEM.
     */
    private fun acquireWakeLockIfNeeded(prefs: SessionPreferences) {
        if (!prefs.flipRequiredEnabled) {
            releaseWakeLock()
            return
        }
        if (wakeLock?.isHeld == true) return
        val power = getSystemService(PowerManager::class.java) ?: return
        runCatching {
            wakeLock = power.newWakeLock(
                PowerManager.PARTIAL_WAKE_LOCK,
                "shuuchuu:flip-strict",
            ).apply {
                setReferenceCounted(false)
                acquire(WAKE_LOCK_TIMEOUT_MS)
            }
        }.onFailure { Log.w(TAG, "Wake lock flip gagal", it) }
    }

    private fun releaseWakeLock() {
        runCatching {
            if (wakeLock?.isHeld == true) wakeLock?.release()
        }.onFailure { Log.w(TAG, "Release wake lock gagal", it) }
        wakeLock = null
    }

    private fun seedSystemWhitelist() {
        runCatching {
            val existing = orchestrator.appRules()
            installedAppsProvider.absoluteWhitelist().forEach { pkg ->
                if (existing[pkg]?.alwaysAllowed != true) {
                    orchestrator.upsertAppRule(
                        packageName = pkg,
                        blockedInFocus = false,
                        notifMuted = false,
                        alwaysAllowed = true,
                    )
                }
            }
        }.onFailure { Log.e(TAG, "Seeding whitelist sistem gagal", it) }
    }

    companion object {
        private const val TAG = "ShuuchuuMonitorService"

        /** Polling UsageEvents 600 ms hanya saat layar menyala. */
        const val TICK_MS = 600L
        const val LOCK_TICK_MS = 300L
        const val FLIP_BUZZ_INTERVAL_MS = 1_200L
        const val WAKE_LOCK_TIMEOUT_MS = 30L * 60L * 1_000L
    }
}

/** Helper memulai/menghentikan monitor service dari UI & receiver. */
object SessionServiceController {

    fun start(context: Context) {
        // UI men-tick 250 ms dan memanggil start tiap outcome;
        // startForegroundService berulang tidak perlu dan bisa
        // memicu pembatasan OEM. Service yang hidup cukup di-tick
        // loop-nya sendiri.
        // Service hidup tidak di-start ulang sama sekali: start
        // berkala (throttle 10 detik di 1.0.5) memicu onStartCommand
        // + startForeground berulang dan notifikasi berkedip.
        if (SessionDiagnostics.serviceAlive) {
            return
        }
        // Notifikasi timer diposting langsung juga dari UI, tidak
        // menunggu service tick pertama di latar.
        ShuuchuuNotifications.ensureChannels(context)
        runCatching {
            val intent = Intent(context, ShuuchuuMonitorService::class.java)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                context.startForegroundService(intent)
            } else {
                context.startService(intent)
            }
        }.onSuccess {
            SessionDiagnostics.serviceStartResult = "diminta"
            SessionDiagnostics.touch()
        }.onFailure { error ->
            SessionDiagnostics.serviceStartResult =
                "gagal: ${error.javaClass.simpleName}"
            SessionDiagnostics.touch()
            // Mis. ForegroundServiceStartNotAllowedException dari
            // konteks latar belakang: timer in-app tetap berjalan,
            // alarm cadangan fase tetap dipasang pemanggil.
            Log.w(TAG, "Memulai monitor service gagal (degradasi in-app)", error)
        }
    }

    fun stop(context: Context) {
        runCatching {
            context.stopService(Intent(context, ShuuchuuMonitorService::class.java))
        }.onFailure { Log.w(TAG, "Menghentikan monitor service gagal", it) }
    }

    private const val TAG = "SessionServiceController"
}
