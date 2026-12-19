package com.shuuchuu.app.domain.oslogic

import com.shuuchuu.app.domain.model.ShuuchuuMode

/** Peristiwa dari pelacak grace period Flip Phone (BR-15). */
enum class FlipEvent {
    /** Tidak ada peristiwa baru. */
    NONE,

    /** Peringatan getar pada detik ke-2 dan ke-8 terangkat. */
    WARN,

    /** Grace 10 detik lewat: bonus jeda bersih hangus (was_clean=0). */
    GRACE_EXPIRED,
}

/**
 * State machine murni grace period Flip Phone (BR-15): HP terangkat
 * dari posisi telungkup memicu toleransi 10 detik; peringatan pada
 * detik ke-2 dan ke-8; lewat 10 detik fase ditandai tidak bersih
 * (timer tetap berjalan). Membalik kembali sebelum batas membatalkan
 * hitungan. Sekali hangus, tetap hangus sampai [reset] fase berikutnya.
 */
class FlipGraceTracker(
    private val graceMs: Long = GRACE_MS,
    private val warnAtMs: List<Long> = WARN_AT_MS,
) {
    private var liftedSinceMs: Long? = null
    private var warningsFired = 0
    var expired: Boolean = false
        private set

    /** True bila HP sedang terangkat dan grace sedang berjalan. */
    val isLifted: Boolean get() = liftedSinceMs != null && !expired

    fun reset() {
        liftedSinceMs = null
        warningsFired = 0
        expired = false
    }

    /**
     * Beri satu sampel orientasi. [faceDown] true berarti telungkup sah
     * (ambang gravitasi dievaluasi pemanggil). Kembalikan peristiwa
     * yang harus dieksekusi pemanggil (getar / tandai tidak bersih).
     */
    fun onSample(faceDown: Boolean, nowMs: Long): FlipEvent {
        if (expired) return FlipEvent.NONE
        if (faceDown) {
            liftedSinceMs = null
            warningsFired = 0
            return FlipEvent.NONE
        }
        val since = liftedSinceMs ?: nowMs.also { liftedSinceMs = it }
        val liftedForMs = nowMs - since
        if (liftedForMs >= graceMs) {
            expired = true
            return FlipEvent.GRACE_EXPIRED
        }
        val dueWarnings = warnAtMs.count { liftedForMs >= it }
        if (dueWarnings > warningsFired) {
            warningsFired = dueWarnings
            return FlipEvent.WARN
        }
        return FlipEvent.NONE
    }

    /** Sisa grace dalam ms; null bila tidak sedang terangkat. */
    fun remainingGraceMs(nowMs: Long): Long? {
        val since = liftedSinceMs ?: return null
        if (expired) return 0L
        return (graceMs - (nowMs - since)).coerceAtLeast(0L)
    }

    companion object {
        const val GRACE_MS = 10_000L
        val WARN_AT_MS = listOf(2_000L, 8_000L)

        /**
         * Ambang telungkup sah dari vektor gravitasi (Dok. 04 §4.4.4):
         * Z < -8,0 m/s² serta |X| < 4,0 dan |Y| < 4,0.
         */
        fun isFaceDown(x: Float, y: Float, z: Float): Boolean =
            z < -8.0f && kotlin.math.abs(x) < 4.0f && kotlin.math.abs(y) < 4.0f
    }
}

enum class RequiredFlipDecision { QUIET, GRACE, BUZZ, PAUSED_GRACE, PAUSED_BUZZ }

/**
 * Flip wajib istirahat (permintaan user 2026-12-19): di OFFLINE_REST/
 * COOLDOWN, grace 10 detik untuk membalik HP; lewat itu getar
 * berdenyut sampai telungkup. Diangkat lagi -> grace pendek lalu
 * getar lagi. Panggilan aktif selalu diam.
 */
object RequiredFlipPolicy {
    const val GRACE_MS = 10_000L
    const val REGRACE_MS = 5_000L

    fun decide(
        enabled: Boolean,
        mode: ShuuchuuMode,
        faceDown: Boolean?,
        liftedSinceMs: Long?,
        nowMs: Long,
        callActive: Boolean,
        hasFlippedThisPhase: Boolean,
        emergencyExitOpen: Boolean = false,
    ): RequiredFlipDecision {
        if (!enabled || callActive) return RequiredFlipDecision.QUIET
        if (mode != ShuuchuuMode.OFFLINE_REST &&
            mode != ShuuchuuMode.COOLDOWN
        ) {
            return RequiredFlipDecision.QUIET
        }
        if (faceDown == true) return RequiredFlipDecision.QUIET
        // Emergency Exit dibuka (tahan sudut/dialog kode/mengetik):
        // timer tetap pause selama belum telungkup, tetapi getar
        // peringatan mati total sampai dialog ditutup (bug POCO
        // 1.0.7: getar mengganggu pengetikan kode escape).
        if (emergencyExitOpen) return RequiredFlipDecision.PAUSED_GRACE
        val since = liftedSinceMs ?: return RequiredFlipDecision.GRACE
        val grace = if (hasFlippedThisPhase) REGRACE_MS else GRACE_MS
        // Flip-to-Tick: timer pause selama belum telungkup, termasuk grace.
        return if (nowMs - since >= grace) {
            RequiredFlipDecision.PAUSED_BUZZ
        } else {
            RequiredFlipDecision.PAUSED_GRACE
        }
    }
}
