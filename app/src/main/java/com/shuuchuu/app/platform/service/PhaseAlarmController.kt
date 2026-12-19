package com.shuuchuu.app.platform.service

import android.content.Context
import android.media.AudioAttributes
import android.media.Ringtone
import android.media.RingtoneManager
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.util.Log
import com.shuuchuu.app.core.designsystem.ShuuchuuHaptics
import com.shuuchuu.app.domain.model.ShuuchuuMode
import com.shuuchuu.app.domain.session.OrchestratorOutcome
import com.shuuchuu.app.domain.session.PhaseAlarmPolicy
import com.shuuchuu.app.domain.session.PhaseTransition
import com.shuuchuu.app.platform.detector.CallStateMonitor
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Alarm transisi fase (permintaan user 2026-12-18): bunyi alarm sistem
 * (stream ALARM, jadi filter DND "alarm saja" yang dipasang Shuuchuu
 * sendiri tidak membisukannya), getar pola fase, dan notifikasi
 * heads-up kanal HIGH dengan aksi Oke / Overtime.
 *
 * Satu pintu untuk semua outcome orkestrator dengan dedupe per
 * keadaan menunggu. Ringtone loop hanya berhenti setelah confirm/
 * pilihan user (tanpa timeout); panggilan aktif membisukan sementara
 * dan bunyi lanjut setelah panggilan selesai bila masih menunggu.
 */
@Singleton
class PhaseAlarmController @Inject constructor(
    @ApplicationContext private val context: Context,
    private val callStateMonitor: CallStateMonitor,
) {
    private val mainHandler = Handler(Looper.getMainLooper())
    private var ringtone: Ringtone? = null
    private var lastAlarmKey: String? = null
    private var ringingKey: String? = null
    private val vibrateRunnable = object : Runnable {
        override fun run() {
            if (ringingKey == null) return
            if (!callStateMonitor.isCallActive()) {
                ShuuchuuHaptics(context).playForMode(ShuuchuuMode.REWARD)
            }
            mainHandler.postDelayed(this, VIBRATE_REPEAT_MS)
        }
    }

    /** Evaluasi outcome orkestrator; aman dipanggil tiap tick. */
    @Synchronized
    fun onOutcome(outcome: OrchestratorOutcome) {
        runCatching { onOutcomeUnsafe(outcome) }
            .onFailure { Log.e(TAG, "Alarm transisi gagal (degradasi)", it) }
    }

    private fun onOutcomeUnsafe(outcome: OrchestratorOutcome) {
        when (outcome) {
            OrchestratorOutcome.Idle -> stopAlarm()
            is OrchestratorOutcome.Running -> {
                val snapshot = outcome.snapshot
                when {
                    snapshot.awaitingRewardGate -> ringRewardGate(
                        key = "${snapshot.state.blockId}:" +
                            "${snapshot.state.phaseStartEpochMs}:REWARD_GATE",
                    )
                    snapshot.awaitingFocusDecision -> ringFocusDecision(
                        key = "${snapshot.state.blockId}:" +
                            "${snapshot.state.phaseStartEpochMs}:FOCUS_DECISION",
                    )
                    snapshot.awaitingConfirm -> ringConfirm(snapshot)
                    outcome.transition != null &&
                        PhaseAlarmPolicy.shouldRing(outcome.transition) ->
                        ringTransition(outcome.transition)
                    else -> stopAlarm()
                }
            }
            is OrchestratorOutcome.Finished -> {
                val transition = outcome.transition
                if (transition != null &&
                    PhaseAlarmPolicy.shouldRing(transition)
                ) {
                    ringTransition(transition)
                } else {
                    stopAlarm()
                }
            }
        }
    }

    /** Berhentikan bunyi + hapus notifikasi alarm (user sudah merespons). */
    @Synchronized
    fun stopAlarm() {
        runCatching { stopSound() }
            .onFailure { Log.w(TAG, "Stop alarm gagal", it) }
        ShuuchuuNotifications.cancel(context, ShuuchuuNotifications.ID_PHASE_ALARM)
    }

    private fun ringFocusDecision(key: String) {
        if (!beginRing(key)) return
        ShuuchuuNotifications.notify(
            context,
            ShuuchuuNotifications.ID_PHASE_ALARM,
            ShuuchuuNotifications.phaseAlarmNotification(
                context = context,
                title = "Fokus selesai",
                body = "Oke, masuk Istirahat No HP — atau lanjut " +
                    "Overtime? Ringtone berhenti setelah kamu memilih.",
                focusDecision = true,
            ),
        )
        playSoundAndHaptics()
    }

    private fun ringRewardGate(key: String) {
        if (!beginRing(key)) return
        ShuuchuuNotifications.notify(
            context,
            ShuuchuuNotifications.ID_PHASE_ALARM,
            ShuuchuuNotifications.phaseAlarmNotification(
                context = context,
                title = "Istirahat selesai — matikan Focus Mode dulu",
                body = "Reward belum mulai. Matikan Focus Mode OS, " +
                    "lalu tekan Oke, Mulai Reward.",
                focusDecision = false,
                rewardGate = true,
            ),
        )
        playSoundAndHaptics()
    }

    private fun ringConfirm(
        snapshot: com.shuuchuu.app.domain.session.SessionSnapshot,
    ) {
        val to = snapshot.pendingTransitionTo ?: return
        val key = "${snapshot.state.blockId}:" +
            "${snapshot.state.phaseStartEpochMs}:CONFIRM:${to.name}"
        if (!beginRing(key)) return
        val transition = PhaseTransition(
            from = snapshot.state.mode,
            to = to,
            trigger = com.shuuchuu.app.domain.engine.TransitionTrigger
                .PHASE_TIMER_FINISHED,
            blockId = snapshot.state.blockId,
            phaseStartEpochMs = snapshot.state.phaseStartEpochMs,
        )
        ShuuchuuNotifications.notify(
            context,
            ShuuchuuNotifications.ID_PHASE_ALARM,
            ShuuchuuNotifications.phaseAlarmNotification(
                context = context,
                title = PhaseAlarmPolicy.titleFor(transition),
                body = PhaseAlarmPolicy.bodyFor(transition) +
                    " Sudah menunggu ${snapshot.confirmWaitSec} detik.",
                focusDecision = false,
                confirmTo = to,
            ),
        )
        playSoundAndHaptics()
    }

    /** true bila keadaan menunggu baru; restart bunyi pasca-panggilan. */
    private fun beginRing(key: String): Boolean {
        if (key == lastAlarmKey) {
            if (ringtone == null && !callStateMonitor.isCallActive()) {
                ringingKey = key
                playSoundAndHaptics()
            }
            return false
        }
        lastAlarmKey = key
        ringingKey = key
        return true
    }

    private fun ringTransition(transition: PhaseTransition) {
        if (!PhaseAlarmPolicy.shouldRing(transition)) return
        if (!beginRing(transition.dedupeKey)) return
        ShuuchuuNotifications.notify(
            context,
            ShuuchuuNotifications.ID_PHASE_ALARM,
            ShuuchuuNotifications.phaseAlarmNotification(
                context = context,
                title = PhaseAlarmPolicy.titleFor(transition),
                body = PhaseAlarmPolicy.bodyFor(transition),
                focusDecision = false,
                confirmTo = transition.to,
            ),
        )
        playSoundAndHaptics()
    }

    private fun playSoundAndHaptics() {
        if (callStateMonitor.isCallActive()) {
            Log.i(TAG, "Panggilan aktif; alarm transisi tanpa bunyi/getar")
            return
        }
        ShuuchuuHaptics(context).playForMode(ShuuchuuMode.REWARD)
        mainHandler.removeCallbacks(vibrateRunnable)
        mainHandler.postDelayed(vibrateRunnable, VIBRATE_REPEAT_MS)
        stopSoundOnly()
        val uri = RingtoneManager.getDefaultUri(RingtoneManager.TYPE_RINGTONE)
            ?: RingtoneManager.getDefaultUri(RingtoneManager.TYPE_NOTIFICATION)
            ?: RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM)
        if (uri == null) {
            Log.w(TAG, "Tidak ada nada alarm/notifikasi default di perangkat")
            return
        }
        runCatching {
            val tone = RingtoneManager.getRingtone(context, uri)
                ?: throw IllegalStateException("Ringtone null untuk $uri")
            tone.audioAttributes = AudioAttributes.Builder()
                .setUsage(AudioAttributes.USAGE_ALARM)
                .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                .build()
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                tone.isLooping = true
            }
            ringtone = tone
            tone.play()
        }.onFailure { error ->
            Log.e(TAG, "Memutar alarm transisi gagal", error)
            ringtone = null
        }
    }

    private fun stopSound() {
        ringingKey = null
        lastAlarmKey = null
        mainHandler.removeCallbacks(vibrateRunnable)
        stopSoundOnly()
    }

    private fun stopSoundOnly() {
        runCatching { ringtone?.stop() }
            .onFailure { Log.w(TAG, "Menghentikan ringtone gagal", it) }
        ringtone = null
    }

    private companion object {
        const val TAG = "PhaseAlarmController"
        const val VIBRATE_REPEAT_MS = 5_000L
    }
}
