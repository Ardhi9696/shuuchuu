package com.shuuchuu.app.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.shuuchuu.app.core.designsystem.ShuuchuuSpacing
import com.shuuchuu.app.core.designsystem.shuuchuu
import com.shuuchuu.app.core.designsystem.TimerHeroTextStyle

/** Kartu flat hairline sesuai design token (padding 16dp, border 1dp). */
@Composable
fun ShuuchuuCard(
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit,
) {
    Card(
        modifier = modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.large,
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surface,
        ),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
    ) {
        Column(
            modifier = Modifier.padding(ShuuchuuSpacing.cardPadding),
            verticalArrangement = Arrangement.spacedBy(ShuuchuuSpacing.sm),
        ) {
            content()
        }
    }
}

/**
 * Pilihan chip satu baris (tema, target harian, durasi kunci tidur).
 * Semua chip berbobot sama dan label satu baris tanpa membungkus di
 * tengah kata, pada lebar HP umum maupun font scale besar.
 */
@Composable
fun <T> ChoiceChips(
    options: List<Pair<T, String>>,
    selected: T,
    onSelect: (T) -> Unit,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(ShuuchuuSpacing.sm),
    ) {
        options.forEach { (value, label) ->
            FilterChip(
                selected = value == selected,
                onClick = { onSelect(value) },
                label = {
                    Text(
                        text = label,
                        maxLines = 1,
                        softWrap = false,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.fillMaxWidth(),
                    )
                },
                colors = shuuchuuChipColors(),
                modifier = Modifier.weight(1f),
            )
        }
    }
}

/**
 * Cincin timer: busur progres fase dengan teks hero tabular di tengah.
 * [progress] 0..1 adalah porsi fase yang sudah berjalan.
 */
@Composable
fun TimerRing(
    progress: Float,
    ringColor: Color,
    trackColor: Color,
    timerText: String,
    timerTextColor: Color,
    label: String,
    labelColor: Color,
    modifier: Modifier = Modifier,
) {
    Box(
        modifier = modifier
            .size(280.dp)
            .semantics { contentDescription = "Timer $label, sisa $timerText" },
        contentAlignment = Alignment.Center,
    ) {
        Canvas(modifier = Modifier.size(280.dp)) {
            val stroke = 14.dp.toPx()
            val inset = stroke / 2
            val arcSize = Size(size.width - stroke, size.height - stroke)
            drawArc(
                color = trackColor,
                startAngle = -90f,
                sweepAngle = 360f,
                useCenter = false,
                topLeft = Offset(inset, inset),
                size = arcSize,
                style = Stroke(width = stroke, cap = StrokeCap.Round),
            )
            drawArc(
                color = ringColor,
                startAngle = -90f,
                sweepAngle = 360f * progress.coerceIn(0f, 1f),
                useCenter = false,
                topLeft = Offset(inset, inset),
                size = arcSize,
                style = Stroke(width = stroke, cap = StrokeCap.Round),
            )
        }
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text(
                text = timerText,
                style = TimerHeroTextStyle,
                color = timerTextColor,
                textAlign = TextAlign.Center,
            )
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                color = labelColor,
                textAlign = TextAlign.Center,
            )
        }
    }
}

/** Warna chip Shuuchuu: terpilih = vermilion lembut, bukan lavender Material. */
@Composable
fun shuuchuuChipColors() = FilterChipDefaults.filterChipColors(
    selectedContainerColor = MaterialTheme.colorScheme.primaryContainer,
    selectedLabelColor = MaterialTheme.colorScheme.onPrimaryContainer,
    containerColor = MaterialTheme.colorScheme.surface,
    labelColor = MaterialTheme.colorScheme.onSurfaceVariant,
)

/**
 * Bar progres Shuuchuu: track hairline washi/sumi + isi semantik, tanpa
 * stop-dot Material yang membuat 0% terlihat penuh.
 */
@Composable
fun ShuuchuuProgressBar(
    progress: Float,
    fillColor: Color,
    modifier: Modifier = Modifier,
    contentDescription: String? = null,
) {
    val track = MaterialTheme.shuuchuu.progressTrack
    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(6.dp)
            .background(track, MaterialTheme.shapes.extraSmall)
            .then(
                if (contentDescription != null) {
                    Modifier.semantics { this.contentDescription = contentDescription }
                } else {
                    Modifier
                },
            ),
    ) {
        val fraction = progress.coerceIn(0f, 1f)
        if (fraction > 0f) {
            Box(
                modifier = Modifier
                    .fillMaxWidth(fraction)
                    .height(6.dp)
                    .background(fillColor, MaterialTheme.shapes.extraSmall),
            )
        }
    }
}

/** Bar dua segmen belajar (bambu) vs screen time (indigo redup). */
@Composable
fun ShuuchuuRatioBar(
    learnFraction: Float,
    modifier: Modifier = Modifier,
    contentDescription: String? = null,
) {
    val learn = MaterialTheme.shuuchuu.success
    val screen = MaterialTheme.colorScheme.secondary.copy(alpha = 0.45f)
    Row(
        modifier = modifier
            .fillMaxWidth()
            .height(8.dp)
            .background(screen, MaterialTheme.shapes.extraSmall)
            .then(
                if (contentDescription != null) {
                    Modifier.semantics { this.contentDescription = contentDescription }
                } else {
                    Modifier
                },
            ),
    ) {
        val fraction = learnFraction.coerceIn(0f, 1f)
        if (fraction > 0f) {
            Box(
                modifier = Modifier
                    .fillMaxWidth(fraction)
                    .height(8.dp)
                    .background(learn, MaterialTheme.shapes.extraSmall),
            )
        }
    }
}

/** Switch Shuuchuu: ON = bambu (aktif/bersih), bukan merah bahaya. */
@Composable
fun ShuuchuuSwitch(
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    contentDescription: String,
    modifier: Modifier = Modifier,
) {
    Switch(
        checked = checked,
        onCheckedChange = onCheckedChange,
        modifier = modifier.semantics { this.contentDescription = contentDescription },
        colors = SwitchDefaults.colors(
            checkedTrackColor = MaterialTheme.shuuchuu.success,
            checkedThumbColor = MaterialTheme.shuuchuu.onSuccess,
            checkedBorderColor = MaterialTheme.shuuchuu.success,
            uncheckedTrackColor = MaterialTheme.colorScheme.surfaceVariant,
            uncheckedThumbColor = MaterialTheme.colorScheme.onSurfaceVariant,
            uncheckedBorderColor = MaterialTheme.colorScheme.outline,
        ),
    )
}
