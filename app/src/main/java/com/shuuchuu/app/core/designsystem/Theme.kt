package com.shuuchuu.app.core.designsystem

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.staticCompositionLocalOf

/** Warna semantik Shuuchuu di luar slot Material (Take/bambu, track). */
val LocalShuuchuuSemantic = staticCompositionLocalOf { ShuuchuuSemanticDark }

/** Akses ringkas: `MaterialTheme.shuuchuu.success`. */
val MaterialTheme.shuuchuu: ShuuchuuSemanticColors
    @Composable get() = LocalShuuchuuSemantic.current

/**
 * Tema Shuuchuu. Sumi (gelap) adalah default yang direkomendasikan;
 * Washi (terang) tersedia lewat preferensi tema user.
 */
@Composable
fun ShuuchuuTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    content: @Composable () -> Unit,
) {
    CompositionLocalProvider(
        LocalShuuchuuSemantic provides
            if (darkTheme) ShuuchuuSemanticDark else ShuuchuuSemanticLight,
    ) {
        MaterialTheme(
            colorScheme = if (darkTheme) ShuuchuuDarkScheme else ShuuchuuLightScheme,
            typography = ShuuchuuTypography,
            shapes = ShuuchuuShapes,
            content = content,
        )
    }
}
