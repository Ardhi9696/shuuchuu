package com.shuuchuu.app.core.designsystem

import androidx.compose.material3.Typography
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import com.shuuchuu.app.R

/**
 * Plus Jakarta Sans (SIL OFL 1.1, lihat docs/licenses) dibundel sebagai
 * static weight di res/font. Aksara Jepang (集中) jatuh ke fallback sistem
 * (Noto Sans JP) karena font ini tidak memuat glyph kanji.
 */
val PlusJakartaSans = FontFamily(
    Font(R.font.plus_jakarta_sans_regular, FontWeight.Normal),
    Font(R.font.plus_jakarta_sans_medium, FontWeight.Medium),
    Font(R.font.plus_jakarta_sans_semibold, FontWeight.SemiBold),
    Font(R.font.plus_jakarta_sans_bold, FontWeight.Bold),
)

/**
 * Angka timer hero 64sp. `tnum` (tabular numerals) wajib agar digit tidak
 * bergeser tiap detik saat hitung mundur berjalan.
 */
val TimerHeroTextStyle = TextStyle(
    fontFamily = PlusJakartaSans,
    fontWeight = FontWeight.Medium,
    fontSize = 64.sp,
    lineHeight = 72.sp,
    fontFeatureSettings = "tnum",
)

private fun jakarta(
    size: Int,
    weight: FontWeight,
    lineHeight: Int,
    letterSpacing: Double = 0.0,
) = TextStyle(
    fontFamily = PlusJakartaSans,
    fontWeight = weight,
    fontSize = size.sp,
    lineHeight = lineHeight.sp,
    letterSpacing = letterSpacing.sp,
)

/**
 * Skala tipografi lengkap — semua gaya Plus Jakarta Sans agar tidak ada
 * gaya Material (Roboto) yang bocor ke layar. displaySmall 28sp untuk
 * judul layar sesuai Dok. 02.
 */
val ShuuchuuTypography = Typography(
    displayLarge = jakarta(40, FontWeight.SemiBold, 46, -0.5),
    displayMedium = jakarta(34, FontWeight.SemiBold, 40, -0.5),
    displaySmall = jakarta(28, FontWeight.SemiBold, 34, -0.5),
    headlineLarge = jakarta(26, FontWeight.SemiBold, 32, -0.25),
    headlineMedium = jakarta(24, FontWeight.SemiBold, 30),
    headlineSmall = jakarta(20, FontWeight.SemiBold, 26),
    titleLarge = jakarta(20, FontWeight.SemiBold, 26),
    titleMedium = jakarta(16, FontWeight.SemiBold, 24),
    titleSmall = jakarta(14, FontWeight.SemiBold, 20),
    bodyLarge = jakarta(16, FontWeight.Normal, 24),
    bodyMedium = jakarta(14, FontWeight.Normal, 20),
    bodySmall = jakarta(12, FontWeight.Normal, 16),
    labelLarge = jakarta(14, FontWeight.Medium, 20),
    labelMedium = jakarta(12, FontWeight.Medium, 16, 0.4),
    labelSmall = TextStyle(
        fontFamily = PlusJakartaSans,
        fontWeight = FontWeight.Medium,
        fontSize = 11.sp,
        lineHeight = 14.sp,
        letterSpacing = 0.4.sp,
        fontFeatureSettings = "tnum",
    ),
)
