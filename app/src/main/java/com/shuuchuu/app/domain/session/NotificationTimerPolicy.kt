package com.shuuchuu.app.domain.session

/**
 * Cara timer sesi ditampilkan notifikasi persisten / Live Update.
 *
 * Bukti POCO/HyperOS 1.0.9: capsule HyperIsland hanya menampilkan
 * "Shuuchuu \u00b7 Fokus" tanpa timer \u2014 chronometer countdown resmi
 * Android Live Updates tidak diteruskan HyperOS ke capsule,
 * sedangkan short critical text terbukti tampil ("10m" di 1.0.8).
 * Fallback 1.0.10: short critical text = mm:ss sisa, di-update
 * tiap detik tampil berubah selama layar menyala. Chronometer
 * tetap dipasang untuk expanded/shade. Keadaan berhenti (pause
 * flip / menunggu confirm / gerbang Reward) memakai short text
 * keadaan, bukan hitung mundur jalan.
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
        remainingMs: Long = 0L,
        overtimeSec: Long = 0L,
    ): Display = when {
        awaitingConfirm || awaitingFocusDecision ->
            Display(useChronometer = false, countDown = false, shortCriticalText = "Oke")
        awaitingRewardGate ->
            Display(useChronometer = false, countDown = false, shortCriticalText = "Focus")
        pausedForFlip ->
            Display(useChronometer = false, countDown = false, shortCriticalText = "Flip")
        overtime ->
            Display(
                useChronometer = true,
                countDown = false,
                shortCriticalText = TimerFormat.formatOvertimeSec(overtimeSec),
            )
        else ->
            Display(
                useChronometer = true,
                countDown = true,
                shortCriticalText = TimerFormat.formatRemainingMs(remainingMs),
            )
    }

    /**
     * Kunci posting ulang notifikasi sesi. Layar menyala: bucket
     * detik tampil (ceil sisa / detik overtime) agar capsule mm:ss
     * berdetik; layar mati: bucket menit saja (hemat baterai,
     * capsule tidak terlihat). Bangun layar me-reset kunci di
     * service sehingga posting pertama langsung sinkron.
     * Perubahan mode/keadaan/anchor selalu memicu posting.
     */
    fun updateKey(
        mode: String,
        awaitingConfirm: Boolean,
        awaitingFocusDecision: Boolean,
        awaitingRewardGate: Boolean,
        pausedForFlip: Boolean,
        remainingMs: Long,
        overtimeSec: Long,
        phaseEndEpochMs: Long,
        screenOn: Boolean,
    ): String {
        val bucket = when {
            overtimeSec > 0L ->
                if (screenOn) overtimeSec else overtimeSec / 60L
            screenOn ->
                if (remainingMs <= 0L) 0L else (remainingMs + 999L) / 1_000L
            else -> TimerFormat.ceilRemainingMinutes(remainingMs)
        }
        return "$mode:$awaitingConfirm:$awaitingFocusDecision:" +
            "$awaitingRewardGate:$pausedForFlip:$bucket:$phaseEndEpochMs"
    }
}
