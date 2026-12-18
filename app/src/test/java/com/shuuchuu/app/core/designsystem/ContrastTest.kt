package com.shuuchuu.app.core.designsystem

import androidx.compose.ui.graphics.Color
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Audit kontras WCAG 2.1 (M5, Dok. 06 §6.8): pasangan teks utama
 * Sumi/Washi/OLED wajib >= 4,5:1 untuk teks normal. Cincin timer
 * adalah grafik besar (ambang non-teks 3:1) dan dicatat terpisah di
 * docs/QA-MATRIX.md.
 */
class ContrastTest {

    private fun luminance(color: Color): Double {
        fun channel(value: Float): Double {
            val c = value.toDouble()
            return if (c <= 0.03928) c / 12.92
            else ((c + 0.055) / 1.055).pow(2.4)
        }
        return 0.2126 * channel(color.red) +
            0.7152 * channel(color.green) +
            0.0722 * channel(color.blue)
    }

    private fun ratio(foreground: Color, background: Color): Double {
        val a = luminance(foreground)
        val b = luminance(background)
        return (max(a, b) + 0.05) / (min(a, b) + 0.05)
    }

    @Test
    fun pasanganTeksUtamaSumiWashiOledMemenuhiWcagAa() {
        val pairs: List<Triple<String, Color, Color>> = listOf(
            // Sumi (gelap)
            Triple("Sumi onBackground", ShuuchuuDarkScheme.onBackground, ShuuchuuDarkScheme.background),
            Triple("Sumi onSurface", ShuuchuuDarkScheme.onSurface, ShuuchuuDarkScheme.surface),
            Triple("Sumi onSurfaceVariant/surface", ShuuchuuDarkScheme.onSurfaceVariant, ShuuchuuDarkScheme.surface),
            Triple("Sumi onSurfaceVariant/variant", ShuuchuuDarkScheme.onSurfaceVariant, ShuuchuuDarkScheme.surfaceVariant),
            Triple("Sumi primary/background", ShuuchuuDarkScheme.primary, ShuuchuuDarkScheme.background),
            Triple("Sumi onPrimary/primary", ShuuchuuDarkScheme.onPrimary, ShuuchuuDarkScheme.primary),
            Triple("Sumi onPrimaryContainer", ShuuchuuDarkScheme.onPrimaryContainer, ShuuchuuDarkScheme.primaryContainer),
            Triple("Sumi secondary/background", ShuuchuuDarkScheme.secondary, ShuuchuuDarkScheme.background),
            Triple("Sumi tertiary/background", ShuuchuuDarkScheme.tertiary, ShuuchuuDarkScheme.background),
            Triple("Sumi error/background", ShuuchuuDarkScheme.error, ShuuchuuDarkScheme.background),
            // Washi (terang)
            Triple("Washi onBackground", ShuuchuuLightScheme.onBackground, ShuuchuuLightScheme.background),
            Triple("Washi onSurface", ShuuchuuLightScheme.onSurface, ShuuchuuLightScheme.surface),
            Triple("Washi onSurfaceVariant/surface", ShuuchuuLightScheme.onSurfaceVariant, ShuuchuuLightScheme.surface),
            Triple("Washi onSurfaceVariant/variant", ShuuchuuLightScheme.onSurfaceVariant, ShuuchuuLightScheme.surfaceVariant),
            Triple("Washi primary/background", ShuuchuuLightScheme.primary, ShuuchuuLightScheme.background),
            Triple("Washi onPrimary/primary", ShuuchuuLightScheme.onPrimary, ShuuchuuLightScheme.primary),
            Triple("Washi onPrimaryContainer", ShuuchuuLightScheme.onPrimaryContainer, ShuuchuuLightScheme.primaryContainer),
            Triple("Washi secondary/background", ShuuchuuLightScheme.secondary, ShuuchuuLightScheme.background),
            Triple("Washi tertiary/background", ShuuchuuLightScheme.tertiary, ShuuchuuLightScheme.background),
            Triple("Washi error/background", ShuuchuuLightScheme.error, ShuuchuuLightScheme.background),
            // Layar kunci OLED
            Triple("Lock primary/#000", ShuuchuuPalette.LockTextPrimary, ShuuchuuPalette.OledBlack),
            Triple("Lock muted/#000", ShuuchuuPalette.LockTextMuted, ShuuchuuPalette.OledBlack),
        )
        val failures = pairs
            .map { (name, fg, bg) -> name to ratio(fg, bg) }
            .filter { (_, value) -> value < 4.5 }
        assertTrue(
            "Kontras di bawah WCAG AA 4,5:1: " +
                failures.joinToString { (name, value) -> "$name=%.2f".format(value) },
            failures.isEmpty(),
        )
    }
}
