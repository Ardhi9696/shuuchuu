package com.shuuchuu.app.domain.engine

import com.shuuchuu.app.core.clock.ClockProvider

/** Jam palsu deterministik untuk unit test timer engine. */
class FakeClockProvider(
    var elapsedMs: Long = 0L,
    var epochMs: Long = 1_700_000_000_000L,
) : ClockProvider {
    override fun elapsedRealtimeMs(): Long = elapsedMs

    override fun currentTimeMillis(): Long = epochMs

    /** Majukan kedua jam bersamaan, seperti waktu nyata berjalan. */
    fun advanceBy(ms: Long) {
        elapsedMs += ms
        epochMs += ms
    }

    /** Geser hanya jam dinding, meniru manipulasi jam manual user. */
    fun shiftWallClockBy(ms: Long) {
        epochMs += ms
    }
}
