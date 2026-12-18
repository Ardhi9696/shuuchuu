package com.shuuchuu.app.core.designsystem

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable

/**
 * Tema Shuuchuu. Sumi (gelap) adalah default yang direkomendasikan;
 * Washi (terang) tersedia lewat preferensi tema user.
 */
@Composable
fun ShuuchuuTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    content: @Composable () -> Unit,
) {
    MaterialTheme(
        colorScheme = if (darkTheme) ShuuchuuDarkScheme else ShuuchuuLightScheme,
        typography = ShuuchuuTypography,
        shapes = ShuuchuuShapes,
        content = content,
    )
}
