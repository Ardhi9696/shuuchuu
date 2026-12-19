package com.shuuchuu.app.domain.session

/**
 * Cara timer sesi ditampilkan notifikasi persisten / Live Update.
 *
 * Dokumentasi Android Live Updates: status chip memakai
 * setShortCriticalText ATAU setWhen; timer chip ditampilkan bila
 * when memakai chronometer (setUsesChronometer +
 * setChronometerCountDown). Short critical text statis ("10m")
 * menimpa chronometer, jadi selama timer berjalan short text
 * TIDAK dipasang — OS/HyperIsland menghitung mm:ss sendiri dari
 * anchor akhir fase tanpa notify tiap detik (anti-flicker).
 * Keadaan berhenti (pause flip / menunggu confirm / gerbang
 * Reward) memakai short text keadaan, bukan hitung mundur jalan.
 */
object NotificationTimerPolicy {

    data class Display(
        val useChronometer: Boolean,
        val countDown: Boolean,
        val shortCriticalText: String?,
    )

    fun decide(
        awaitingConfirm: Boolean,
        awaitingFocusDecision: Boolean,
        awaitingRewardGate: Boolean,
        pausedForFlip: Boolean,
        overtime: Boolean,
    ): Display = when {
        awaitingConfirm || awaitingFocusDecision ->
            Display(useChronometer = false, countDown = false, shortCriticalText = "Oke")
        awaitingRewardGate ->
            Display(useChronometer = false, countDown = false, shortCriticalText = "Focus")
        pausedForFlip ->
            Display(useChronometer = false, countDown = false, shortCriticalText = "Flip")
        else ->
            // Timer berjalan (termasuk overtime count-up): chronometer
            // OS yang menggerakkan mm:ss di chip/capsule dan shade.
            Display(
                useChronometer = true,
                countDown = !overtime,
                shortCriticalText = null,
            )
    }
}
