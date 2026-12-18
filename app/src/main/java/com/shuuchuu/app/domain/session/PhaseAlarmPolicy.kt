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
 * Keputusan overtime: saat FOCUS menyentuh 00:00 masuk jendela
 * keputusan [DECISION_WINDOW_SEC] detik. Selama menunggu, overtime
 * tetap terhitung (user kemungkinan masih di tengah kalimat), jadi
 * memilih Overtime tidak kehilangan detik apa pun dan cap +30 menit
 * BR-07 tetap dihitung dari 00:00. Bila jendela habis tanpa respons,
 * default-nya Oke: otomatis masuk OFFLINE_REST (detik menunggu yang
 * < 1 menit tidak menambah menit EXP). Alarm berbunyi maksimal
 * [ALARM_RING_MS] atau sampai user memilih/menekan Oke.
 */
object PhaseAlarmPolicy {

    /** Jendela memilih Oke vs Overtime setelah FOCUS selesai. */
    const val DECISION_WINDOW_SEC = 60L

    /** Alarm transisi berhenti sendiri setelah sekian milidetik. */
    const val ALARM_RING_MS = 30_000L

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

    /** Jendela keputusan FOCUS habis tanpa pilihan -> otomatis istirahat. */
    fun focusDecisionExpired(overtimeSec: Long, overtimeChosen: Boolean): Boolean =
        !overtimeChosen && overtimeSec >= DECISION_WINDOW_SEC

    /** Sisa detik jendela keputusan untuk ditampilkan ke user. */
    fun focusDecisionRemainingSec(overtimeSec: Long): Long =
        (DECISION_WINDOW_SEC - overtimeSec).coerceAtLeast(0L)

    fun titleFor(transition: PhaseTransition): String = when (transition.from) {
        ShuuchuuMode.FOCUS -> "Fokus selesai"
        ShuuchuuMode.OFFLINE_REST -> "Istirahat No HP selesai"
        ShuuchuuMode.REWARD -> "Reward selesai"
        ShuuchuuMode.COOLDOWN -> "Blok selesai"
        ShuuchuuMode.PREPARE_SLEEP -> "Prepare Sleep selesai"
        ShuuchuuMode.STANDBY -> "Shuuchuu"
    }

    fun bodyFor(transition: PhaseTransition): String = when (transition.to) {
        ShuuchuuMode.FOCUS -> "Lanjut fokus siklus berikutnya."
        ShuuchuuMode.OFFLINE_REST -> "Masuk Istirahat No HP. Letakkan HP-mu."
        ShuuchuuMode.REWARD -> "Waktu Reward dimulai. Nikmati hadiahmu."
        ShuuchuuMode.COOLDOWN -> "Masuk Transisi, turunkan ritme pelan-pelan."
        ShuuchuuMode.PREPARE_SLEEP -> "Kunci Prepare Sleep dimulai."
        ShuuchuuMode.STANDBY -> when (transition.from) {
            ShuuchuuMode.COOLDOWN -> "Blok tuntas. Kamu kembali siaga."
            ShuuchuuMode.PREPARE_SLEEP -> "Selamat pagi. Kunci tidur dibuka."
            else -> "Sesi berakhir. Kamu kembali siaga."
        }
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
