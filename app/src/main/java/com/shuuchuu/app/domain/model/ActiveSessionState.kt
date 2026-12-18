package com.shuuchuu.app.domain.model

/**
 * Snapshot sesi aktif dengan dual anchor waktu (anti-drift):
 *
 * - Anchor monotonic ([phaseStartElapsedMs]/[phaseEndElapsedMs]) dari
 *   `SystemClock.elapsedRealtime()` — kebal manipulasi jam manual, dipakai
 *   selama proses hidup (BR-11).
 * - Anchor wall-clock ([phaseStartEpochMs]/[phaseEndEpochMs]) dari
 *   `System.currentTimeMillis()` — dipakai rekonsiliasi setelah reboot,
 *   ketika monotonic tereset (BR-10).
 */
data class ActiveSessionState(
    val mode: ShuuchuuMode = ShuuchuuMode.STANDBY,
    val blockId: String = "",
    val presetId: Long = 0L,
    val cycleIndex: Int = 1,
    val cyclesPerBlock: Int = 1,
    val phaseStartElapsedMs: Long = 0L,
    val phaseEndElapsedMs: Long = 0L,
    val phaseStartEpochMs: Long = 0L,
    val phaseEndEpochMs: Long = 0L,
    val isOvertime: Boolean = false,
    val currentPhaseClean: Boolean = true,
    val blockedNotifCounter: Int = 0,
    val sleepNightDate: String = "",
) {
    val isActive: Boolean
        get() = mode != ShuuchuuMode.STANDBY

    /** Durasi terencana fase berjalan, dari anchor monotonic. */
    val plannedPhaseMs: Long
        get() = (phaseEndElapsedMs - phaseStartElapsedMs).coerceAtLeast(0L)
}
