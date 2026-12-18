package com.shuuchuu.app.domain.engine

import com.shuuchuu.app.core.clock.ClockProvider
import com.shuuchuu.app.domain.model.ActiveSessionState
import com.shuuchuu.app.domain.model.ShuuchuuMode
import javax.inject.Inject
import javax.inject.Singleton

/** Pasangan anchor waktu satu fase; ditulis atomik ke DataStore. */
data class PhaseAnchors(
    val phaseStartElapsedMs: Long,
    val phaseEndElapsedMs: Long,
    val phaseStartEpochMs: Long,
    val phaseEndEpochMs: Long,
)

/** Hasil perhitungan sisa waktu runtime. */
data class RemainingTime(
    val remainingMs: Long,
    /** True bila jam dinding menyimpang > 5 dtk dari monotonic (BR-11). */
    val wallClockManipulationDetected: Boolean,
)

/** Keputusan engine terhadap fase berjalan pada satu titik waktu. */
sealed interface TimerEvaluation {
    /** Fase masih berjalan normal. */
    data class Running(val remainingMs: Long) : TimerEvaluation

    /** Timer fase habis; lanjutkan ke mode berikutnya state machine. */
    data object PhaseFinished : TimerEvaluation

    /** FOCUS melewati 00:00 dan sedang overtime (BR-07). */
    data class OvertimeRunning(val overtimeSec: Long) : TimerEvaluation

    /** Overtime FOCUS mencapai +30 menit; paksa OFFLINE_REST (BR-07). */
    data object OvertimeLimitReached : TimerEvaluation

    /**
     * Hard-timeout failsafe tercapai (BR-09): lepas kunci paksa ke
     * STANDBY, pulihkan DND, catat log anomaly_timeout.
     */
    data class HardTimeoutFailsafe(val mode: ShuuchuuMode) : TimerEvaluation
}

/** Hasil akhir sesi FOCUS terkait ambang anti-farming BR-08. */
data class FocusOutcome(
    val actualSec: Long,
    /** False bila dibatalkan sebelum 10 menit (was_clean = 0). */
    val wasClean: Boolean,
    /** False bila 0 EXP karena belum mencapai ambang 10 menit. */
    val expEligible: Boolean,
)

/** Keputusan pemulihan sesi setelah reboot (BR-10). */
sealed interface RebootRecovery {
    /** Tidak ada sesi aktif yang perlu dipulihkan. */
    data object NoActiveSession : RebootRecovery

    /** Fase belum berakhir; lanjutkan dengan sisa waktu ini + anchor baru. */
    data class Resume(val mode: ShuuchuuMode, val remainingMs: Long) : RebootRecovery

    /** Fase sudah lewat selama perangkat mati; tutup sebagai selesai/pulih. */
    data class CloseAsRecovered(val mode: ShuuchuuMode) : RebootRecovery
}

/**
 * Timer engine anti-drift.
 *
 * Selama proses hidup sisa waktu SELALU dihitung dari anchor monotonic
 * (`elapsedRealtime`), sehingga memundurkan jam dinding tidak pernah
 * memanjangkan sesi kunci (BR-11). Anchor wall-clock hanya dipakai untuk
 * rekonsiliasi setelah reboot (BR-10), ketika monotonic tereset.
 */
@Singleton
class TimerEngine @Inject constructor(
    private val clock: ClockProvider,
) {

    /** Buat dual anchor untuk fase baru berdurasi [plannedSec] detik. */
    fun createAnchors(plannedSec: Long): PhaseAnchors {
        require(plannedSec > 0) { "plannedSec harus > 0, diterima $plannedSec" }
        val startElapsed = clock.elapsedRealtimeMs()
        val startEpoch = clock.currentTimeMillis()
        val plannedMs = plannedSec * 1_000L
        return PhaseAnchors(
            phaseStartElapsedMs = startElapsed,
            phaseEndElapsedMs = startElapsed + plannedMs,
            phaseStartEpochMs = startEpoch,
            phaseEndEpochMs = startEpoch + plannedMs,
        )
    }

    /**
     * Sisa waktu fase berjalan. Monotonic adalah sumber kebenaran; jam
     * dinding hanya diperiksa untuk mendeteksi manipulasi: bila sisa versi
     * wall-clock melebihi sisa monotonic + 5 detik, jam dinding diabaikan
     * dan manipulasi ditandai (BR-11).
     */
    fun remainingTime(state: ActiveSessionState): RemainingTime {
        val monoRemaining = (state.phaseEndElapsedMs - clock.elapsedRealtimeMs())
            .coerceAtLeast(0L)
        val wallRemaining = state.phaseEndEpochMs - clock.currentTimeMillis()
        return RemainingTime(
            remainingMs = monoRemaining,
            wallClockManipulationDetected =
                wallRemaining > monoRemaining + WALL_CLOCK_TOLERANCE_MS,
        )
    }

    fun remainingMs(state: ActiveSessionState): Long = remainingTime(state).remainingMs

    /**
     * Detik overtime FOCUS, dibatasi +30 menit (BR-07). Mode lain tidak
     * punya overtime — khususnya REWARD tidak bisa diperpanjang (BR-03).
     */
    fun overtimeSec(state: ActiveSessionState): Long {
        if (state.mode != ShuuchuuMode.FOCUS) return 0L
        val pastEndMs = clock.elapsedRealtimeMs() - state.phaseEndElapsedMs
        if (pastEndMs <= 0L) return 0L
        return (pastEndMs / 1_000L).coerceAtMost(MAX_OVERTIME_SEC)
    }

    /** Batas keras penguncian per mode (BR-09); null = tanpa hard-timeout. */
    fun hardTimeoutMs(mode: ShuuchuuMode): Long? = when (mode) {
        ShuuchuuMode.OFFLINE_REST, ShuuchuuMode.COOLDOWN -> LOCK_HARD_TIMEOUT_MS
        ShuuchuuMode.PREPARE_SLEEP -> SLEEP_HARD_TIMEOUT_MS
        ShuuchuuMode.STANDBY, ShuuchuuMode.FOCUS, ShuuchuuMode.REWARD -> null
    }

    /**
     * Evaluasi fase berjalan. Urutan prioritas: hard-timeout failsafe
     * (keselamatan) → overtime mentok → timer habis → berjalan.
     */
    fun evaluate(state: ActiveSessionState): TimerEvaluation {
        if (state.mode == ShuuchuuMode.STANDBY) return TimerEvaluation.PhaseFinished

        val nowElapsed = clock.elapsedRealtimeMs()
        val hardTimeout = hardTimeoutMs(state.mode)
        if (hardTimeout != null && nowElapsed - state.phaseStartElapsedMs >= hardTimeout) {
            return TimerEvaluation.HardTimeoutFailsafe(state.mode)
        }

        val remaining = remainingMs(state)
        if (remaining > 0L) return TimerEvaluation.Running(remaining)

        // Timer menyentuh 00:00.
        if (state.mode == ShuuchuuMode.FOCUS) {
            val overtime = overtimeSec(state)
            return if (overtime >= MAX_OVERTIME_SEC) {
                TimerEvaluation.OvertimeLimitReached
            } else {
                TimerEvaluation.OvertimeRunning(overtime)
            }
        }
        return TimerEvaluation.PhaseFinished
    }

    /**
     * Ambang anti-farming (BR-08): FOCUS yang berakhir sebelum 10 menit
     * tercatat batal (was_clean = 0) dan memberi 0 EXP. Tepat 10 menit
     * adalah sesi sah.
     */
    fun focusOutcome(actualSec: Long): FocusOutcome {
        val eligible = actualSec >= MIN_FOCUS_SEC_FOR_EXP
        return FocusOutcome(
            actualSec = actualSec,
            wasClean = eligible,
            expEligible = eligible,
        )
    }

    /**
     * Rekonsiliasi setelah reboot (BR-10). Anchor monotonic tidak valid
     * lagi, jadi keputusan berbasis [ActiveSessionState.phaseEndEpochMs]
     * terhadap wall-clock sekarang, dibatasi hard-timeout mode tersebut
     * terhitung dari awal fase.
     */
    fun recoverAfterReboot(state: ActiveSessionState): RebootRecovery {
        if (!state.isActive) return RebootRecovery.NoActiveSession

        val nowEpoch = clock.currentTimeMillis()
        val hardTimeout = hardTimeoutMs(state.mode)
        val hardEndEpoch = hardTimeout?.let { state.phaseStartEpochMs + it }
        val effectiveEndEpoch = if (hardEndEpoch != null) {
            minOf(state.phaseEndEpochMs, hardEndEpoch)
        } else {
            state.phaseEndEpochMs
        }

        return if (nowEpoch < effectiveEndEpoch) {
            RebootRecovery.Resume(
                mode = state.mode,
                remainingMs = effectiveEndEpoch - nowEpoch,
            )
        } else {
            RebootRecovery.CloseAsRecovered(state.mode)
        }
    }

    companion object {
        /** Toleransi desinkronisasi jam dinding sebelum dianggap manipulasi. */
        const val WALL_CLOCK_TOLERANCE_MS = 5_000L

        /** Batas overtime FOCUS: +30 menit (BR-07). */
        const val MAX_OVERTIME_SEC = 1_800L

        /** Hard-timeout OFFLINE_REST/COOLDOWN: 30 menit nonstop (BR-09). */
        const val LOCK_HARD_TIMEOUT_MS = 1_800_000L

        /** Hard-timeout PREPARE_SLEEP: 10 jam nonstop (BR-09). */
        const val SLEEP_HARD_TIMEOUT_MS = 36_000_000L

        /** Ambang minimum FOCUS agar sah dan memberi EXP: 10 menit (BR-08). */
        const val MIN_FOCUS_SEC_FOR_EXP = 600L
    }
}
