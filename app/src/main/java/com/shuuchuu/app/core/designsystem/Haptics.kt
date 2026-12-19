package com.shuuchuu.app.core.designsystem

import android.content.Context
import android.os.Build
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import android.util.Log
import com.shuuchuu.app.domain.model.ShuuchuuMode

/**
 * Pola getar unik per fase, supaya perpindahan fase bisa dibedakan tanpa
 * menatap layar. Timings dalam milidetik: [jeda, getar, jeda, getar, ...].
 */
enum class ShuuchuuHapticPattern(val timingsMs: LongArray, val amplitudes: IntArray) {
    /** FOCUS mulai: 1x pendek tegas. */
    FOCUS_START(longArrayOf(0, 120), intArrayOf(0, 255)),

    /** OFFLINE_REST: 2x pelan. */
    OFFLINE_REST_START(longArrayOf(0, 200, 160, 200), intArrayOf(0, 140, 0, 140)),

    /** REWARD: 2x ringan cepat. */
    REWARD_START(longArrayOf(0, 70, 90, 70), intArrayOf(0, 180, 0, 180)),

    /** COOLDOWN: 1x pelan menurun (transisi tenang). */
    COOLDOWN_START(longArrayOf(0, 160), intArrayOf(0, 120)),

    /** PREPARE_SLEEP: 1x panjang lembut. */
    PREPARE_SLEEP_START(longArrayOf(0, 450), intArrayOf(0, 90)),

    /** Pengingat Flip Phone (grace period): 1x singkat. */
    FLIP_REMINDER(longArrayOf(0, 60), intArrayOf(0, 160)),

    /** Flip wajib belum telungkup: waveform berdenyut 280/140/280/450. */
    FLIP_REQUIRED(longArrayOf(0, 280, 140, 280, 450), intArrayOf(0, 200, 0, 200, 0)),

    /** Konfirmasi telungkup terdeteksi: 60 ms. */
    FLIP_CONFIRMED(longArrayOf(0, 60), intArrayOf(0, 180)),
    ;

    companion object {
        fun forMode(mode: ShuuchuuMode): ShuuchuuHapticPattern? = when (mode) {
            ShuuchuuMode.STANDBY -> null
            ShuuchuuMode.FOCUS -> FOCUS_START
            ShuuchuuMode.OFFLINE_REST -> OFFLINE_REST_START
            ShuuchuuMode.REWARD -> REWARD_START
            ShuuchuuMode.COOLDOWN -> COOLDOWN_START
            ShuuchuuMode.PREPARE_SLEEP -> PREPARE_SLEEP_START
        }
    }
}

/**
 * Pemutar pola getar. Membutuhkan izin VIBRATE (satu-satunya izin M0/M1).
 * Kegagalan getar tidak boleh menjatuhkan alur timer: dicatat ke log,
 * bukan ditelan diam-diam.
 */
class ShuuchuuHaptics(context: Context) {

    private val vibrator: Vibrator? = resolveVibrator(context.applicationContext)

    fun play(pattern: ShuuchuuHapticPattern) {
        val device = vibrator
        if (device == null || !device.hasVibrator()) {
            Log.w(TAG, "Perangkat tanpa vibrator; pola ${pattern.name} dilewati")
            return
        }
        try {
            device.vibrate(
                VibrationEffect.createWaveform(pattern.timingsMs, pattern.amplitudes, -1),
            )
        } catch (e: Exception) {
            Log.w(TAG, "Getar pola ${pattern.name} gagal (degradasi)", e)
        }
    }

    /** Matikan getar yang sedang berjalan (Emergency Exit dibuka). */
    fun cancel() {
        runCatching { vibrator?.cancel() }
            .onFailure { Log.w(TAG, "Cancel getar gagal", it) }
    }

    fun playForMode(mode: ShuuchuuMode) {
        ShuuchuuHapticPattern.forMode(mode)?.let(::play)
    }

    private fun resolveVibrator(context: Context): Vibrator? = runCatching {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            val manager = context.getSystemService(VibratorManager::class.java)
            manager?.defaultVibrator
        } else {
            @Suppress("DEPRECATION")
            context.getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator
        }
    }.onFailure { Log.w(TAG, "Resolve vibrator gagal", it) }.getOrNull()

    private companion object {
        const val TAG = "ShuuchuuHaptics"
    }
}
