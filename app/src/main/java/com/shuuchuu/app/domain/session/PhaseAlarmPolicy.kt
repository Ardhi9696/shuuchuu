package com.shuuchuu.app.domain.session

import com.shuuchuu.app.domain.engine.TransitionTrigger
import com.shuuchuu.app.domain.model.ShuuchuuMode

/**
 * Satu perpindahan fase yang benar-benar terjadi, dibawa outcome
 * orkestrator supaya lapisan alarm tahu fase apa yang baru selesai
 * tanpa menebak dari snapshot. [blockId] + [phaseStartEpochMs]
 * membentuk kunci dedupe: tick UI dan tick service yang melihat
 * transisi yang sama tidak boleh membunyikan alarm dua kali.
 */
data class PhaseTransition(
    val from: ShuuchuuMode,
    val to: ShuuchuuMode,
    val trigger: TransitionTrigger,
    val blockId: String,
    val phaseStartEpochMs: Long,
) {
    val dedupeKey: String get() = "$blockId:$phaseStartEpochMs:${from.name}->${to.name}"
}

/**
 * Kebijakan alarm transisi fase (permintaan user 2026-12-18): setiap
 * perpindahan fase otomatis berbunyi alarm + notifikasi ngambang;
 * FOCUS selesai memberi pilihan Oke (istirahat) vs Overtime.
 *
 * Keputusan overtime: saat FOCUS menyentuh 00:00 user memilih Oke
 * atau Overtime; tidak ada pindah otomatis. Selama menunggu overtime
 * terhitung sampai cap +30 menit BR-07, lalu keadaan menunggu confirm
 * istirahat. Transisi otomatis lain juga berhenti di keadaan menunggu
 * confirm persisten; ringtone hanya berhenti setelah confirm/pilihan.
 */
object PhaseAlarmPolicy {

    /** Routing murni aksi notifikasi agar dapat diuji tanpa Android. */
    enum class NotificationAction { CONFIRM, REST, OVERTIME, OPEN_FOCUS, UNKNOWN }

    fun routeNotificationAction(action: String?): NotificationAction = when (action) {
        "com.shuuchuu.app.action.ALARM_CONFIRM" -> NotificationAction.CONFIRM
        "com.shuuchuu.app.action.ALARM_REST" -> NotificationAction.REST
        "com.shuuchuu.app.action.ALARM_OVERTIME" -> NotificationAction.OVERTIME
        "com.shuuchuu.app.action.ALARM_OPEN_FOCUS" -> NotificationAction.OPEN_FOCUS
        else -> NotificationAction.UNKNOWN
    }

    /** Label tombol confirm untuk fase tujuan. */
    fun confirmLabel(to: ShuuchuuMode): String = when (to) {
        ShuuchuuMode.FOCUS -> "Oke, Lanjut Fokus"
        ShuuchuuMode.OFFLINE_REST -> "Oke, Istirahat"
        ShuuchuuMode.REWARD -> "Oke, Mulai Reward"
        ShuuchuuMode.COOLDOWN -> "Oke, Masuk Transisi"
        ShuuchuuMode.PREPARE_SLEEP -> "Oke, Mulai Prepare Sleep"
        ShuuchuuMode.STANDBY -> "Oke, Selesai"
    }

    /**
     * Alarm hanya untuk perpindahan otomatis. Aksi manual user
     * (selesai lebih cepat, emergency exit, mulai sesi, jadwal tidur)
     * tidak berbunyi karena user sedang memegang HP.
     */
    fun shouldRing(transition: PhaseTransition): Boolean = when (transition.trigger) {
        TransitionTrigger.PHASE_TIMER_FINISHED,
        TransitionTrigger.OVERTIME_LIMIT_REACHED,
        TransitionTrigger.HARD_TIMEOUT_FAILSAFE,
        TransitionTrigger.WAKE_TIME_REACHED,
        -> true
        else -> false
    }

    fun titleFor(transition: PhaseTransition): String = when (transition.from) {
        ShuuchuuMode.FOCUS -> "Fokus selesai"
        ShuuchuuMode.OFFLINE_REST -> "Istirahat No HP selesai"
        ShuuchuuMode.REWARD -> "Reward selesai"
        ShuuchuuMode.COOLDOWN -> "Blok selesai"
        ShuuchuuMode.PREPARE_SLEEP -> "Prepare Sleep selesai"
        ShuuchuuMode.STANDBY -> "Shuuchuu"
    }

    fun bodyFor(transition: PhaseTransition): String = when (transition.to) {
        ShuuchuuMode.FOCUS -> "Tekan Oke untuk lanjut fokus siklus berikutnya."
        ShuuchuuMode.OFFLINE_REST -> "Tekan Oke untuk masuk Istirahat No HP."
        ShuuchuuMode.REWARD -> "Tekan Oke untuk memulai Reward."
        ShuuchuuMode.COOLDOWN -> "Tekan Oke untuk masuk Transisi dan turunkan ritme."
        ShuuchuuMode.PREPARE_SLEEP -> "Kunci Prepare Sleep dimulai."
        ShuuchuuMode.STANDBY -> when (transition.from) {
            ShuuchuuMode.COOLDOWN -> "Tekan Oke untuk menuntaskan blok dan kembali siaga."
            ShuuchuuMode.PREPARE_SLEEP -> "Tekan Oke untuk membuka kunci tidur. Selamat pagi."
            else -> "Sesi berakhir. Kamu kembali siaga."
        }
    }
}

/**
 * Keputusan penjadwalan alarm cadangan akhir fase. Alarm ini adalah
 * jalur latar yang tidak bergantung tick UI/service: setiap snapshot
 * sesi aktif menghasilkan satu trigger berikutnya, termasuk REWARD.
 * Bila alarm terbangun sedikit sebelum timer monotonic menyatakan
 * fase selesai, trigger berikutnya adalah retry dekat — bukan alarm
 * yang hilang sampai aplikasi dibuka lagi.
 */
sealed interface PhaseEndAlarmDecision {
    data class Schedule(val triggerEpochMs: Long) : PhaseEndAlarmDecision
    data object Cancel : PhaseEndAlarmDecision
}

object PhaseEndAlarmPolicy {
    const val RETRY_DELAY_MS = 750L
    const val MAX_OVERTIME_MS = 30L * 60L * 1_000L
    const val LOCK_HARD_TIMEOUT_MS = 30L * 60L * 1_000L

    fun decide(
        mode: ShuuchuuMode,
        phaseStartEpochMs: Long,
        phaseEndEpochMs: Long,
        remainingMs: Long,
        overtimeSec: Long,
        awaitingFocusDecision: Boolean,
        awaitingConfirm: Boolean,
        nowEpochMs: Long,
    ): PhaseEndAlarmDecision {
        if (mode == ShuuchuuMode.STANDBY || phaseEndEpochMs <= 0L) {
            return PhaseEndAlarmDecision.Cancel
        }
        val trigger = when {
            // FOCUS 00:00 menunggu pilihan: overtime tetap terhitung,
            // jadi bangunkan lagi tepat di cap +30 menit.
            awaitingFocusDecision || overtimeSec > 0L ->
                phaseEndEpochMs + MAX_OVERTIME_MS
            // Confirm sudah berbunyi; mode kunci tetap punya failsafe
            // BR-09 agar menunggu selamanya tidak mengunci perangkat.
            awaitingConfirm && mode.isLockMode && phaseStartEpochMs > 0L ->
                phaseStartEpochMs + LOCK_HARD_TIMEOUT_MS
            awaitingConfirm -> return PhaseEndAlarmDecision.Cancel
            mode.isLockMode && phaseStartEpochMs > 0L -> minOf(
                phaseEndEpochMs,
                phaseStartEpochMs + LOCK_HARD_TIMEOUT_MS,
            )
            else -> phaseEndEpochMs
        }
        return PhaseEndAlarmDecision.Schedule(
            if (trigger <= nowEpochMs || remainingMs <= 0L &&
                !awaitingFocusDecision && overtimeSec == 0L &&
                !awaitingConfirm
            ) {
                nowEpochMs + RETRY_DELAY_MS
            } else {
                trigger
            },
        )
    }
}

/** Keputusan gerbang Reward terhadap Focus Mode OS. */
enum class RewardGateDecision {
    /** REWARD mulai sekarang. */
    START_REWARD,

    /** Tunggu Focus Mode OS dimatikan dulu. */
    WAIT_FOCUS_OFF,

    /** Focus tidak terdeteksi di perangkat ini; lanjut jujur, jangan buntu. */
    START_UNDETECTABLE,
}

/**
 * Gerbang Reward (permintaan user 2026-12-18): cerminan gerbang keras
 * mulai sesi. Bila gerbang Focus aktif dan Focus Mode OS masih ON saat
 * OFFLINE_REST selesai, REWARD tidak mulai sebelum Focus dimatikan —
 * kalau tidak aplikasi reward masih tersuspend (reward bohong).
 * Menunggu dibatasi hard-timeout kunci BR-09 (30 menit dari awal
 * OFFLINE_REST) lalu failsafe seperti biasa; Emergency Exit tetap
 * tersedia selama menunggu. DND Shuuchuu dipulihkan saat REWARD
 * benar-benar mulai (mode masih OFFLINE_REST selama menunggu).
 */
object RewardGatePolicy {

    fun decide(
        gateEnabled: Boolean,
        focusModeActive: Boolean,
        focusModeAvailable: Boolean,
    ): RewardGateDecision = when {
        !gateEnabled -> RewardGateDecision.START_REWARD
        focusModeActive -> RewardGateDecision.WAIT_FOCUS_OFF
        !focusModeAvailable -> RewardGateDecision.START_UNDETECTABLE
        else -> RewardGateDecision.START_REWARD
    }
}
