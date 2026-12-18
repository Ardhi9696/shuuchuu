package com.shuuchuu.app.domain.engine

import com.shuuchuu.app.domain.model.ShuuchuuMode

/** Pemicu transisi; sebagian transisi hanya sah untuk pemicu tertentu. */
enum class TransitionTrigger {
    /** User menekan Mulai Fokus dari STANDBY. */
    USER_START,

    /** Timer fase habis secara alami. */
    PHASE_TIMER_FINISHED,

    /** User menyelesaikan fase lebih awal (mis. reward selesai lebih cepat). */
    USER_FINISH_EARLY,

    /** Batas overtime FOCUS +30 menit tercapai (BR-07). */
    OVERTIME_LIMIT_REACHED,

    /** Jadwal Prepare Sleep tiba / diaktifkan manual (BR-04). */
    PREPARE_SLEEP_DUE,

    /** Jam bangun tercapai setelah PREPARE_SLEEP (BR-05). */
    WAKE_TIME_REACHED,

    /** Emergency Exit valid: tahan 5 detik + kode 36 karakter (BR-16). */
    EMERGENCY_EXIT,

    /** Hard-timeout failsafe anti soft-brick (BR-09). */
    HARD_TIMEOUT_FAILSAFE,
}

/** Hasil evaluasi transisi: diterima, atau ditolak eksplisit beserta alasan. */
sealed interface TransitionResult {
    data class Allowed(val from: ShuuchuuMode, val to: ShuuchuuMode) : TransitionResult

    data class Rejected(
        val from: ShuuchuuMode,
        val to: ShuuchuuMode,
        val reason: String,
    ) : TransitionResult
}

class IllegalStateTransitionException(
    val from: ShuuchuuMode,
    val to: ShuuchuuMode,
    reason: String,
) : IllegalStateException("Transisi ilegal $from -> $to: $reason")

/**
 * State machine siklus Shuuchuu (BR-01 s.d. BR-05).
 *
 * Transisi sah:
 * - STANDBY → FOCUS (mulai), STANDBY → PREPARE_SLEEP (jadwal/manual)
 * - FOCUS → OFFLINE_REST (timer habis / selesai awal / overtime mentok),
 *   FOCUS → PREPARE_SLEEP (jadwal tidur tiba)
 * - OFFLINE_REST → FOCUS bila cycle < cyclesPerBlock,
 *   OFFLINE_REST → REWARD bila cycle == cyclesPerBlock,
 *   OFFLINE_REST → STANDBY hanya emergency exit / hard-timeout
 * - REWARD → COOLDOWN (habis / selesai lebih cepat; tanpa overtime/+5),
 *   REWARD → PREPARE_SLEEP (jadwal)
 * - COOLDOWN → STANDBY (habis / emergency / hard-timeout)
 * - PREPARE_SLEEP → STANDBY (jam bangun / emergency / hard-timeout)
 *
 * Semua transisi lain — termasuk melompati OFFLINE_REST langsung ke
 * REWARD — ditolak eksplisit, tidak pernah ditelan diam-diam.
 */
object ShuuchuuStateMachine {

    fun evaluate(
        from: ShuuchuuMode,
        to: ShuuchuuMode,
        trigger: TransitionTrigger,
        cycleIndex: Int = 1,
        cyclesPerBlock: Int = 1,
    ): TransitionResult {
        fun allowed() = TransitionResult.Allowed(from, to)
        fun rejected(reason: String) = TransitionResult.Rejected(from, to, reason)

        if (cyclesPerBlock < 1) {
            return rejected("cyclesPerBlock harus >= 1, diterima $cyclesPerBlock")
        }
        if (cycleIndex !in 1..cyclesPerBlock) {
            return rejected("cycleIndex $cycleIndex di luar rentang 1..$cyclesPerBlock")
        }
        if (from == to) {
            return rejected("sudah berada di mode $from")
        }

        return when (from) {
            ShuuchuuMode.STANDBY -> when (to) {
                ShuuchuuMode.FOCUS ->
                    if (trigger == TransitionTrigger.USER_START) {
                        allowed()
                    } else {
                        rejected("FOCUS hanya dimulai oleh user dari STANDBY")
                    }
                ShuuchuuMode.PREPARE_SLEEP ->
                    if (trigger == TransitionTrigger.PREPARE_SLEEP_DUE) {
                        allowed()
                    } else {
                        rejected("PREPARE_SLEEP dari STANDBY hanya via jadwal/manual tidur")
                    }
                else -> rejected("dari STANDBY hanya boleh ke FOCUS atau PREPARE_SLEEP")
            }

            ShuuchuuMode.FOCUS -> when (to) {
                ShuuchuuMode.OFFLINE_REST -> when (trigger) {
                    TransitionTrigger.PHASE_TIMER_FINISHED,
                    TransitionTrigger.USER_FINISH_EARLY,
                    TransitionTrigger.OVERTIME_LIMIT_REACHED,
                    -> allowed()
                    else -> rejected("FOCUS ke OFFLINE_REST butuh timer habis/selesai/overtime mentok")
                }
                ShuuchuuMode.PREPARE_SLEEP ->
                    if (trigger == TransitionTrigger.PREPARE_SLEEP_DUE) {
                        allowed()
                    } else {
                        rejected("FOCUS ke PREPARE_SLEEP hanya saat jadwal tidur tiba")
                    }
                ShuuchuuMode.REWARD ->
                    rejected("dilarang melompati OFFLINE_REST langsung ke REWARD (BR-01)")
                else -> rejected("dari FOCUS hanya boleh ke OFFLINE_REST atau PREPARE_SLEEP")
            }

            ShuuchuuMode.OFFLINE_REST -> when (to) {
                ShuuchuuMode.FOCUS -> when {
                    trigger != TransitionTrigger.PHASE_TIMER_FINISHED ->
                        rejected("siklus berikutnya hanya setelah timer istirahat selesai")
                    cycleIndex < cyclesPerBlock -> allowed()
                    else -> rejected(
                        "seluruh siklus blok selesai (cycle $cycleIndex/$cyclesPerBlock); " +
                            "berikutnya REWARD, bukan FOCUS",
                    )
                }
                ShuuchuuMode.REWARD -> when {
                    trigger != TransitionTrigger.PHASE_TIMER_FINISHED ->
                        rejected("REWARD hanya setelah timer istirahat selesai")
                    cycleIndex == cyclesPerBlock -> allowed()
                    else -> rejected(
                        "masih ada siklus tersisa (cycle $cycleIndex/$cyclesPerBlock); " +
                            "REWARD belum boleh dimulai",
                    )
                }
                ShuuchuuMode.STANDBY -> when (trigger) {
                    TransitionTrigger.EMERGENCY_EXIT,
                    TransitionTrigger.HARD_TIMEOUT_FAILSAFE,
                    -> allowed()
                    else -> rejected(
                        "OFFLINE_REST ke STANDBY hanya via Emergency Exit atau hard-timeout",
                    )
                }
                else -> rejected("dari OFFLINE_REST hanya boleh ke FOCUS, REWARD, atau STANDBY darurat")
            }

            ShuuchuuMode.REWARD -> when (to) {
                ShuuchuuMode.COOLDOWN -> when (trigger) {
                    TransitionTrigger.PHASE_TIMER_FINISHED,
                    TransitionTrigger.USER_FINISH_EARLY,
                    -> allowed()
                    else -> rejected("REWARD ke COOLDOWN butuh timer habis atau selesai lebih cepat")
                }
                ShuuchuuMode.PREPARE_SLEEP ->
                    if (trigger == TransitionTrigger.PREPARE_SLEEP_DUE) {
                        allowed()
                    } else {
                        rejected("REWARD ke PREPARE_SLEEP hanya saat jadwal tidur tiba")
                    }
                else -> rejected(
                    "dari REWARD hanya boleh ke COOLDOWN atau PREPARE_SLEEP; " +
                        "reward tidak bisa diperpanjang (BR-03)",
                )
            }

            ShuuchuuMode.COOLDOWN -> when (to) {
                ShuuchuuMode.STANDBY -> when (trigger) {
                    TransitionTrigger.PHASE_TIMER_FINISHED,
                    TransitionTrigger.EMERGENCY_EXIT,
                    TransitionTrigger.HARD_TIMEOUT_FAILSAFE,
                    -> allowed()
                    else -> rejected("COOLDOWN ke STANDBY butuh timer habis/emergency/hard-timeout")
                }
                else -> rejected("COOLDOWN adalah fase penutup blok; berikutnya STANDBY")
            }

            ShuuchuuMode.PREPARE_SLEEP -> when (to) {
                ShuuchuuMode.STANDBY -> when (trigger) {
                    TransitionTrigger.WAKE_TIME_REACHED,
                    TransitionTrigger.EMERGENCY_EXIT,
                    TransitionTrigger.HARD_TIMEOUT_FAILSAFE,
                    -> allowed()
                    else -> rejected("PREPARE_SLEEP ke STANDBY butuh jam bangun/emergency/hard-timeout")
                }
                else -> rejected("dari PREPARE_SLEEP hanya boleh kembali ke STANDBY")
            }
        }
    }

    /**
     * Versi tegas [evaluate]: mengembalikan mode tujuan bila sah, melempar
     * [IllegalStateTransitionException] bila ditolak.
     */
    fun requireTransition(
        from: ShuuchuuMode,
        to: ShuuchuuMode,
        trigger: TransitionTrigger,
        cycleIndex: Int = 1,
        cyclesPerBlock: Int = 1,
    ): ShuuchuuMode = when (val result = evaluate(from, to, trigger, cycleIndex, cyclesPerBlock)) {
        is TransitionResult.Allowed -> result.to
        is TransitionResult.Rejected ->
            throw IllegalStateTransitionException(result.from, result.to, result.reason)
    }

    /**
     * Mode berikutnya saat timer fase habis alami, atau null bila fase
     * tidak punya kelanjutan otomatis (STANDBY). PREPARE_SLEEP habis
     * berarti jam bangun tercapai.
     */
    fun nextModeAfterTimerFinished(
        current: ShuuchuuMode,
        cycleIndex: Int = 1,
        cyclesPerBlock: Int = 1,
    ): ShuuchuuMode? = when (current) {
        ShuuchuuMode.STANDBY -> null
        ShuuchuuMode.FOCUS -> ShuuchuuMode.OFFLINE_REST
        ShuuchuuMode.OFFLINE_REST ->
            if (cycleIndex < cyclesPerBlock) ShuuchuuMode.FOCUS else ShuuchuuMode.REWARD
        ShuuchuuMode.REWARD -> ShuuchuuMode.COOLDOWN
        ShuuchuuMode.COOLDOWN -> ShuuchuuMode.STANDBY
        ShuuchuuMode.PREPARE_SLEEP -> ShuuchuuMode.STANDBY
    }
}
