package com.shuuchuu.app.core.clock

import android.os.SystemClock
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Abstraksi dua jam yang dipakai timer engine, supaya logika waktu bisa
 * diuji deterministik di unit test JVM tanpa runtime Android.
 */
interface ClockProvider {
    /** Monotonic sejak boot (termasuk deep sleep); kebal manipulasi jam. */
    fun elapsedRealtimeMs(): Long

    /** Wall-clock epoch; bisa berubah karena user/NTP/zona waktu. */
    fun currentTimeMillis(): Long
}

@Singleton
class AndroidClockProvider @Inject constructor() : ClockProvider {
    override fun elapsedRealtimeMs(): Long = SystemClock.elapsedRealtime()

    override fun currentTimeMillis(): Long = System.currentTimeMillis()
}
