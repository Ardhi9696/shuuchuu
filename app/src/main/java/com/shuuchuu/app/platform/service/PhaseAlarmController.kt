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
 * Satu pintu untuk semua outcome orkestrator (tick UI, tick service,
 * alarm cadangan) dengan dedupe per transisi, supaya alarm tidak
 * berbunyi dua kali. Bunyi berhenti saat user memilih/menekan Oke
 * atau otomatis setelah [PhaseAlarmPolicy.ALARM_RING_MS]. Telepon
 * aktif menang: bunyi & getar dilewati, notifikasi tetap dipasang.
 */
@Singleton
class PhaseAlarmController @Inject constructor(
    @ApplicationContext private val context: Context,
    private val callStateMonitor: CallStateMonitor,
) {
    private val mainHandler = Handler(Looper.getMainLooper())
    private var ringtone: Ringtone? = null
    private var lastAlarmKey: String? = null
    private val stopRunnable = Runnable { stopSound() }

    /** Evaluasi outcome orkestrator; aman dipanggil tiap tick. */
    @Synchronized
    fun onOutcome(outcome: OrchestratorOutcome) {
        when (outcome) {
            OrchestratorOutcome.Idle -> Unit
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
                    outcome.transition != null -> ringTransition(outcome.transition)
                    // Overtime dipilih / fase berjalan biasa: alarm
                    // keputusan yang masih bunyi harus berhenti.
                    snapshot.state.mode == ShuuchuuMode.FOCUS &&
                        snapshot.state.isOvertime -> stopAlarm()
                    else -> Unit
                }
            }
            is OrchestratorOutcome.Finished ->
                outcome.transition?.let(::ringTransition)
        }
    }

    /** Berhentikan bunyi + hapus notifikasi alarm (user sudah merespons). */
    @Synchronized
    fun stopAlarm() {
        stopSound()
        ShuuchuuNotifications.cancel(context, ShuuchuuNotifications.ID_PHASE_ALARM)
    }

    private fun ringFocusDecision(key: String) {
        if (key == lastAlarmKey) return
        lastAlarmKey = key
        ShuuchuuNotifications.notify(
            context,
            ShuuchuuNotifications.ID_PHASE_ALARM,
            ShuuchuuNotifications.phaseAlarmNotification(
                context = context,
                title = "Fokus selesai",
                body = "Oke, masuk Istirahat No HP — atau lanjut Overtime? " +
                    "Tanpa pilihan, otomatis istirahat dalam " +
                    "${PhaseAlarmPolicy.DECISION_WINDOW_SEC} detik.",
                focusDecision = true,
            ),
        )
        playSoundAndHaptics(ShuuchuuMode.OFFLINE_REST)
    }

    private fun ringRewardGate(key: String) {
        if (key == lastAlarmKey) return
        lastAlarmKey = key
        ShuuchuuNotifications.notify(
            context,
            ShuuchuuNotifications.ID_PHASE_ALARM,
            ShuuchuuNotifications.phaseAlarmNotification(
                context = context,
                title = "Istirahat selesai — matikan Focus Mode dulu",
                body = "Reward belum mulai. Matikan Focus Mode OS supaya " +
                    "aplikasi reward tidak tersuspend, lalu Reward " +
                    "mulai otomatis.",
                focusDecision = false,
                rewardGate = true,
            ),
        )
        playSoundAndHaptics(ShuuchuuMode.REWARD)
    }

    private fun ringTransition(transition: PhaseTransition) {
        if (!PhaseAlarmPolicy.shouldRing(transition)) return
        if (transition.dedupeKey == lastAlarmKey) return
        lastAlarmKey = transition.dedupeKey
        ShuuchuuNotifications.notify(
            context,
            ShuuchuuNotifications.ID_PHASE_ALARM,
            ShuuchuuNotifications.phaseAlarmNotification(
                context = context,
                title = PhaseAlarmPolicy.titleFor(transition),
                body = PhaseAlarmPolicy.bodyFor(transition),
                focusDecision = false,
            ),
        )
        playSoundAndHaptics(transition.to)
    }

    private fun playSoundAndHaptics(nextMode: ShuuchuuMode) {
        if (callStateMonitor.isCallActive()) {
            Log.i(TAG, "Panggilan aktif; alarm transisi tanpa bunyi/getar")
            return
        }
        ShuuchuuHaptics(context).playForMode(
            if (nextMode == ShuuchuuMode.STANDBY) ShuuchuuMode.REWARD else nextMode,
        )
        stopSound()
        val uri = RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM)
            ?: RingtoneManager.getDefaultUri(RingtoneManager.TYPE_NOTIFICATION)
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
            mainHandler.postDelayed(stopRunnable, PhaseAlarmPolicy.ALARM_RING_MS)
        }.onFailure { error ->
            Log.e(TAG, "Memutar alarm transisi gagal", error)
            ringtone = null
        }
    }

    private fun stopSound() {
        mainHandler.removeCallbacks(stopRunnable)
        runCatching { ringtone?.stop() }
            .onFailure { Log.w(TAG, "Menghentikan alarm gagal", it) }
        ringtone = null
    }

    private companion object {
        const val TAG = "PhaseAlarmController"
    }
}
