package com.shuuchuu.app.ui.home

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.shuuchuu.app.core.designsystem.ShuuchuuSpacing
import com.shuuchuu.app.core.designsystem.ShuuchuuTheme
import com.shuuchuu.app.domain.model.Preset

/**
 * Layar standby placeholder M0: membuktikan tema Sumi/Washi, tipografi,
 * dan kartu preset tampil. Ini BUKAN StandbyHomeScreen final — pemilih
 * preset interaktif, rank/streak, dan tombol Mulai Fokus yang berfungsi
 * adalah milestone M2, jadi tombol di sini sengaja nonaktif dan diberi
 * keterangan jujur, bukan tombol mati tanpa penjelasan.
 */
@Composable
fun StandbyPlaceholderScreen(
    presets: List<Preset> = Preset.BUILT_INS,
    modifier: Modifier = Modifier,
) {
    Surface(
        modifier = modifier.fillMaxSize(),
        color = MaterialTheme.colorScheme.background,
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .safeDrawingPadding()
                .padding(horizontal = ShuuchuuSpacing.screenGutter)
                .padding(vertical = ShuuchuuSpacing.xl),
            verticalArrangement = Arrangement.spacedBy(ShuuchuuSpacing.md),
        ) {
            Text(
                text = "集中",
                fontSize = 56.sp,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.primary,
            )
            Text(
                text = "Shuuchuu",
                style = MaterialTheme.typography.displaySmall,
                color = MaterialTheme.colorScheme.onBackground,
            )
            Text(
                text = "Belajar → Istirahat No HP → Reward → Transisi No HP → Ulang",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )

            Spacer(Modifier.height(ShuuchuuSpacing.md))

            presets.forEach { preset ->
                PresetCard(preset)
            }

            Spacer(Modifier.height(ShuuchuuSpacing.md))

            Button(
                onClick = {},
                enabled = false,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(52.dp),
                shape = MaterialTheme.shapes.medium,
            ) {
                Text("Mulai Fokus")
            }
            Text(
                text = "Fondasi M0/M1: design system, database, dan engine timer " +
                    "sudah siap. Sesi fokus interaktif hadir di milestone M2.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun PresetCard(preset: Preset) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.large,
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surface,
        ),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
    ) {
        Column(
            modifier = Modifier.padding(ShuuchuuSpacing.cardPadding),
            verticalArrangement = Arrangement.spacedBy(ShuuchuuSpacing.xs),
        ) {
            Text(
                text = preset.name,
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurface,
            )
            Text(
                text = cycleSummary(preset),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Text(
                text = "Total ${preset.totalBlockMinutes} mnt · " +
                    "belajar bersih ${preset.totalFocusMinutes} mnt",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

private fun cycleSummary(preset: Preset): String {
    val cycle = "${preset.focusMin}m Belajar → ${preset.restMin}m No HP"
    val repeated = if (preset.cyclesPerBlock > 1) {
        "${preset.cyclesPerBlock}× ($cycle)"
    } else {
        cycle
    }
    return "$repeated → ${preset.rewardMin}m Reward → ${preset.cooldownMin}m Transisi"
}

@Preview(name = "Standby Sumi (gelap)", showBackground = true)
@Composable
private fun StandbyPlaceholderDarkPreview() {
    ShuuchuuTheme(darkTheme = true) {
        StandbyPlaceholderScreen()
    }
}

@Preview(name = "Standby Washi (terang)", showBackground = true)
@Composable
private fun StandbyPlaceholderLightPreview() {
    ShuuchuuTheme(darkTheme = false) {
        StandbyPlaceholderScreen()
    }
}
