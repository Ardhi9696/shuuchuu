package com.shuuchuu.app.core.designsystem

import androidx.compose.material3.ColorScheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.ui.graphics.Color

/**
 * Design token warna Shuuchuu — tema Shu-iro (vermilion Jepang).
 *
 * Dua permukaan utama: Washi (kertas hangat, mode terang) dan Sumi (tinta
 * arang, mode gelap dan default yang direkomendasikan), plus permukaan kunci
 * OLED hitam pekat untuk fase bebas layar. Vermilion dipakai hemat: CTA
 * mulai, cincin fase FOCUS, penanda hari aktif — bukan memenuhi layar.
 *
 * Warna error sengaja crimson dingin agar tidak tertukar dengan vermilion
 * hangat milik tombol utama.
 */
object ShuuchuuPalette {
    // Shu-iro / vermilion
    val ToriiVermilion = Color(0xFFE34224)
    val ShuIroDeep = Color(0xFFC6331C)
    val ShuIroSoft = Color(0xFFFF7A5E)
    val ShuIroContainerLight = Color(0xFFFCE9E4)
    val ShuIroContainerDark = Color(0xFF4A140B)

    // Washi (terang)
    val WashiBg = Color(0xFFFAF7F2)
    val WashiCard = Color(0xFFFFFFFF)
    val WashiVariant = Color(0xFFF0EAE0)
    val WashiOutline = Color(0xFFD8CFC2)
    val WashiOutlineVariant = Color(0xFFE8E1D6)
    val WashiOnSurfaceVariant = Color(0xFF5C534A)
    val WashiOnPrimaryContainer = Color(0xFF6E1608)

    // Sumi (gelap)
    val SumiBg = Color(0xFF12100E)
    val SumiCard = Color(0xFF1A1714)
    val SumiVariant = Color(0xFF26211D)
    val SumiOutline = Color(0xFF3D352E)
    val SumiOutlineVariant = Color(0xFF2C2621)
    val SumiOnSurfaceVariant = Color(0xFFB3A89C)
    val SumiOnPrimaryContainer = Color(0xFFFFDAD2)
    val SumiOnPrimary = Color(0xFF240602)

    // Teks utama kedua mode
    val SumiText = Color(0xFF1C1917)
    val WashiText = Color(0xFFF2ECE4)

    // Aksen semantik
    val KinLight = Color(0xFF8C5C0E)
    val KinDark = Color(0xFFE8B24C)
    val BambooLight = Color(0xFF2D6A4F)
    val BambooDark = Color(0xFF6BC496)
    val IndigoLight = Color(0xFF2E4A62)
    val IndigoDark = Color(0xFF8EB0CC)
    val CrimsonLight = Color(0xFF9E1B32)
    val CrimsonDark = Color(0xFFFF8FA3)

    // Layar kunci OLED (OFFLINE_REST, COOLDOWN, PREPARE_SLEEP)
    val OledBlack = Color(0xFF000000)
    val LockTextPrimary = Color(0xFFA89F95)
    val LockTextMuted = Color(0xFF857B70) // M5: 5,06:1 di atas #000 (sebelumnya 3,30:1)
    val LockRingRest = Color(0xFF4D755A)
    val LockRingCooldown = Color(0xFF4E627A)
    val LockRingSleep = Color(0xFF8F2D1D)
}

/** Skema gelap Sumi — default yang direkomendasikan. */
val ShuuchuuDarkScheme: ColorScheme = darkColorScheme(
    primary = ShuuchuuPalette.ShuIroSoft,
    onPrimary = ShuuchuuPalette.SumiOnPrimary,
    primaryContainer = ShuuchuuPalette.ShuIroContainerDark,
    onPrimaryContainer = ShuuchuuPalette.SumiOnPrimaryContainer,
    secondary = ShuuchuuPalette.IndigoDark,
    onSecondary = Color(0xFF0F2130),
    secondaryContainer = Color(0xFF24384A),
    onSecondaryContainer = Color(0xFFD3E4F2),
    tertiary = ShuuchuuPalette.KinDark,
    onTertiary = Color(0xFF291B00),
    tertiaryContainer = Color(0xFF4A3608),
    onTertiaryContainer = Color(0xFFF6E0AE),
    background = ShuuchuuPalette.SumiBg,
    onBackground = ShuuchuuPalette.WashiText,
    surface = ShuuchuuPalette.SumiCard,
    onSurface = ShuuchuuPalette.WashiText,
    surfaceVariant = ShuuchuuPalette.SumiVariant,
    onSurfaceVariant = ShuuchuuPalette.SumiOnSurfaceVariant,
    outline = ShuuchuuPalette.SumiOutline,
    outlineVariant = ShuuchuuPalette.SumiOutlineVariant,
    error = ShuuchuuPalette.CrimsonDark,
    onError = Color(0xFF3D0011),
    errorContainer = Color(0xFF5C1A26),
    onErrorContainer = Color(0xFFFFD9DE),
    surfaceDim = ShuuchuuPalette.SumiBg,
    surfaceBright = Color(0xFF2E2924),
    surfaceContainerLowest = Color(0xFF0D0B0A),
    surfaceContainerLow = Color(0xFF171411),
    surfaceContainer = ShuuchuuPalette.SumiCard,
    surfaceContainerHigh = Color(0xFF221E1A),
    surfaceContainerHighest = ShuuchuuPalette.SumiVariant,
    surfaceTint = ShuuchuuPalette.ShuIroSoft,
    inverseSurface = ShuuchuuPalette.WashiText,
    inverseOnSurface = Color(0xFF2B2622),
    inversePrimary = ShuuchuuPalette.ShuIroDeep,
    scrim = Color(0xFF000000),
)

/** Skema terang Washi. */
val ShuuchuuLightScheme: ColorScheme = lightColorScheme(
    primary = ShuuchuuPalette.ShuIroDeep,
    onPrimary = Color.White,
    primaryContainer = ShuuchuuPalette.ShuIroContainerLight,
    onPrimaryContainer = ShuuchuuPalette.WashiOnPrimaryContainer,
    secondary = ShuuchuuPalette.IndigoLight,
    onSecondary = Color.White,
    secondaryContainer = Color(0xFFE3EAF0),
    onSecondaryContainer = Color(0xFF22394D),
    tertiary = ShuuchuuPalette.KinLight,
    onTertiary = Color.White,
    tertiaryContainer = Color(0xFFF6E8C8),
    onTertiaryContainer = Color(0xFF5C3F06),
    background = ShuuchuuPalette.WashiBg,
    onBackground = ShuuchuuPalette.SumiText,
    surface = ShuuchuuPalette.WashiCard,
    onSurface = ShuuchuuPalette.SumiText,
    surfaceVariant = ShuuchuuPalette.WashiVariant,
    onSurfaceVariant = ShuuchuuPalette.WashiOnSurfaceVariant,
    outline = ShuuchuuPalette.WashiOutline,
    outlineVariant = ShuuchuuPalette.WashiOutlineVariant,
    error = ShuuchuuPalette.CrimsonLight,
    onError = Color.White,
    errorContainer = Color(0xFFF9DEE2),
    onErrorContainer = Color(0xFF5F0F1F),
    surfaceDim = Color(0xFFEFE9DF),
    surfaceBright = Color.White,
    surfaceContainerLowest = Color.White,
    surfaceContainerLow = Color(0xFFFCF9F4),
    surfaceContainer = Color(0xFFF7F2EA),
    surfaceContainerHigh = ShuuchuuPalette.WashiVariant,
    surfaceContainerHighest = Color(0xFFE8E0D2),
    surfaceTint = ShuuchuuPalette.ShuIroDeep,
    inverseSurface = Color(0xFF2B2622),
    inverseOnSurface = ShuuchuuPalette.WashiText,
    inversePrimary = Color(0xFFFFB4A2),
    scrim = ShuuchuuPalette.SumiText,
)

/**
 * Warna semantik di luar slot Material: Take/bambu untuk status aktif &
 * sesi bersih, track cincin/progres yang terbaca di kedua tema.
 */
data class ShuuchuuSemanticColors(
    val success: Color,
    val onSuccess: Color,
    val successContainer: Color,
    val onSuccessContainer: Color,
    val progressTrack: Color,
)

val ShuuchuuSemanticDark = ShuuchuuSemanticColors(
    success = ShuuchuuPalette.BambooDark,
    onSuccess = Color(0xFF062918),
    successContainer = Color(0xFF173D2B),
    onSuccessContainer = Color(0xFFB9E6CC),
    progressTrack = Color(0xFF3A332C),
)

val ShuuchuuSemanticLight = ShuuchuuSemanticColors(
    success = ShuuchuuPalette.BambooLight,
    onSuccess = Color.White,
    successContainer = Color(0xFFDDEEE3),
    onSuccessContainer = Color(0xFF17402E),
    progressTrack = Color(0xFFE3D9C8),
)

/**
 * Skala heatmap 365 hari, 5 tingkat (Sumi → Shu-iro).
 * Indeks = level: 0 (0 mnt), 1 (1–29), 2 (30–59), 3 (60–119), 4 (≥120).
 */
object ShuuchuuHeatmap {
    val dark: List<Color> = listOf(
        Color(0xFF1F1B18),
        Color(0xFF4D2017),
        Color(0xFF802B1B),
        Color(0xFFB8361E),
        Color(0xFFFF6B4A),
    )
    val light: List<Color> = listOf(
        Color(0xFFEAE4DA),
        Color(0xFFF7CFC6),
        Color(0xFFF09E8B),
        Color(0xFFE34224),
        Color(0xFF9E1F0C),
    )

    /** Level heatmap dari total menit fokus satu hari (Dok. 02). */
    fun levelForFocusMinutes(focusMinutes: Int): Int =
        com.shuuchuu.app.domain.stats.StatsLogic.heatmapLevel(focusMinutes)

    fun colorFor(focusMinutes: Int, darkTheme: Boolean): Color =
        (if (darkTheme) dark else light)[levelForFocusMinutes(focusMinutes)]
}
