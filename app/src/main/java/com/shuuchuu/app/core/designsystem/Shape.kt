package com.shuuchuu.app.core.designsystem

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Shapes
import androidx.compose.ui.unit.dp

/**
 * Geometri tenang ala hanko: sudut tegas terukur, bukan pill membulat
 * berlebihan. xs sel heatmap, sm chip, md tombol/input, lg kartu,
 * xl dialog/sheet.
 */
val ShuuchuuShapes = Shapes(
    extraSmall = RoundedCornerShape(4.dp),
    small = RoundedCornerShape(8.dp),
    medium = RoundedCornerShape(12.dp),
    large = RoundedCornerShape(16.dp),
    extraLarge = RoundedCornerShape(24.dp),
)

/** Grid spacing dasar 4dp. */
object ShuuchuuSpacing {
    val xs = 4.dp
    val sm = 8.dp
    val md = 12.dp
    val lg = 16.dp
    val xl = 24.dp
    val xxl = 32.dp
    val xxxl = 48.dp

    /** Padding dalam kartu. */
    val cardPadding = 16.dp

    /** Gutter tepi layar. */
    val screenGutter = 20.dp
}
