package com.shuuchuu.app.core.designsystem

import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.Easing

/**
 * Token gerak Shuuchuu. Perpindahan fase terasa tenang dan disengaja;
 * layar kunci memudar perlahan ke hitam OLED, bukan berkedip.
 */
object ShuuchuuMotion {
    /** Crossfade antar mode. */
    const val PHASE_TRANSITION_MS = 320

    /** Interpolasi busur progres cincin timer (update per detik). */
    const val RING_PROGRESS_MS = 250

    /** Fade masuk layar kunci OLED menuju #000000. */
    const val LOCK_FADE_IN_MS = 500

    /** FastOutSlowIn untuk transisi fase. */
    val phaseEasing: Easing = CubicBezierEasing(0.4f, 0.0f, 0.2f, 1.0f)
}
