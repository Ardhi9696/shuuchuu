package com.shuuchuu.app.ui.standby

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import com.shuuchuu.app.core.designsystem.ShuuchuuSpacing
import com.shuuchuu.app.domain.engine.ExpRankCalculator
import com.shuuchuu.app.domain.engine.StreakCalculator
import com.shuuchuu.app.domain.model.ThemeMode
import com.shuuchuu.app.ui.ShuuchuuUiState
import com.shuuchuu.app.ui.components.ChoiceChips
import com.shuuchuu.app.ui.components.ShuuchuuCard

/**
 * Tab Statistik/Rank/Aturan versi M2: ringkas dan jujur berbasis data
 * nyata yang sudah tercatat. Heatmap 365 hari, daftar aplikasi, dan
 * editor preset adalah M4 — ditandai jelas, bukan data karangan.
 */

@Composable
private fun TabScaffold(
    title: String,
    content: @Composable () -> Unit,
) {
    Surface(
        modifier = Modifier.fillMaxSize(),
        color = MaterialTheme.colorScheme.background,
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .safeDrawingPadding()
                .padding(horizontal = ShuuchuuSpacing.screenGutter)
                .padding(vertical = ShuuchuuSpacing.lg)
                .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(ShuuchuuSpacing.md),
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.displaySmall,
                color = MaterialTheme.colorScheme.onBackground,
            )
            content()
        }
    }
}

@Composable
fun StatsTab(state: ShuuchuuUiState) {
    val prefs = state.preferences
    TabScaffold(title = "Statistik") {
        ShuuchuuCard {
            Text("Fokus hari ini", style = MaterialTheme.typography.titleMedium)
            Text(
                text = "${state.todayFocusMin} menit dari target " +
                    "${prefs.dailyFocusTargetMin} menit",
                style = MaterialTheme.typography.bodyMedium,
            )
            LinearProgressIndicator(
                progress = {
                    if (prefs.dailyFocusTargetMin <= 0) {
                        0f
                    } else {
                        (state.todayFocusMin.toFloat() /
                            prefs.dailyFocusTargetMin.toFloat()).coerceIn(0f, 1f)
                    }
                },
                modifier = Modifier
                    .fillMaxWidth()
                    .semantics { contentDescription = "Progres target fokus hari ini" },
            )
            Text(
                text = "Blok selesai hari ini: ${state.todayCompletedBlocks} · " +
                    "EXP hari ini: +${state.todayEarnedExp}",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        if (state.todayFocusMin == 0 && state.todayCompletedBlocks == 0L) {
            ShuuchuuCard {
                Text(
                    text = "Belum ada sesi tercatat hari ini. Satu siklus " +
                        "Anti-Mager (10 menit fokus) sudah cukup untuk " +
                        "mulai mengisi peta tahunanmu.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        ShuuchuuCard {
            Text("Segera di M4", style = MaterialTheme.typography.titleMedium)
            Text(
                text = "Statistik mingguan/bulanan, heatmap 365 hari, " +
                    "rasio belajar vs screen time, dan aplikasi paling " +
                    "sering diakses hadir di milestone M4.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
fun RankTab(state: ShuuchuuUiState) {
    val prefs = state.preferences
    val rank = ExpRankCalculator.resolveRankTier(prefs.allTimeExp)
    val next = rank.next
    val streakBonus = StreakCalculator.bonusPctForStreak(prefs.currentStreak)
    TabScaffold(title = "Rank & Musim") {
        ShuuchuuCard {
            Text("TINGKAT PERMANEN", style = MaterialTheme.typography.labelSmall)
            Text(
                text = rank.displayName,
                style = MaterialTheme.typography.displaySmall,
                color = MaterialTheme.colorScheme.tertiary,
            )
            Text(
                text = "Akumulasi EXP: ${prefs.allTimeExp} EXP",
                style = MaterialTheme.typography.bodyMedium,
            )
            if (next != null) {
                val span = (next.thresholdExp - rank.thresholdExp).toFloat()
                LinearProgressIndicator(
                    progress = {
                        if (span <= 0f) {
                            1f
                        } else {
                            ((prefs.allTimeExp - rank.thresholdExp).toFloat() / span)
                                .coerceIn(0f, 1f)
                        }
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .semantics { contentDescription = "Progres menuju rank berikutnya" },
                )
                Text(
                    text = "${next.thresholdExp - prefs.allTimeExp} EXP lagi " +
                        "menuju ${next.displayName}",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            } else {
                Text(
                    text = "Tingkat tertinggi tercapai.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Text(
                text = "Pangkat dan EXP permanen tidak akan pernah turun.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        ShuuchuuCard {
            Text("MUSIM BERJALAN", style = MaterialTheme.typography.labelSmall)
            Text(
                text = "Season ${prefs.currentSeasonId} · EXP musim: " +
                    "${prefs.seasonExp} EXP",
                style = MaterialTheme.typography.bodyMedium,
            )
            Text(
                text = if (prefs.seasonStartDate.isEmpty()) {
                    "Musim dimulai saat aplikasi pertama dibuka; EXP musim " +
                        "diperbarui tiap 90 hari."
                } else {
                    "Mulai ${prefs.seasonStartDate}; EXP musim diperbarui " +
                        "tiap 90 hari dan diarsipkan otomatis."
                },
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Text(
                text = if (state.seasonArchiveCount == 0) {
                    "Musim pertamamu masih berjalan. Lencana puncak akan " +
                        "diarsipkan otomatis saat hari ke-90 selesai."
                } else {
                    "Arsip musim lalu: ${state.seasonArchiveCount} season."
                },
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        ShuuchuuCard {
            Text("STREAK AKTIF", style = MaterialTheme.typography.labelSmall)
            Text(
                text = if (prefs.currentStreak > 0) {
                    "${prefs.currentStreak} hari beruntun · bonus EXP " +
                        "terkumpul +$streakBonus%"
                } else {
                    "Belum ada streak. Selesaikan 1 blok atau 20 menit " +
                        "fokus hari ini untuk memulainya."
                },
                style = MaterialTheme.typography.bodyMedium,
            )
            Text(
                text = "Rekor terpanjang: ${prefs.bestStreak} hari. " +
                    "Satu hari terlewat mengembalikan bonus ke 0%, rank " +
                    "dan EXP permanen tetap utuh.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
fun RulesTab(
    state: ShuuchuuUiState,
    onThemeMode: (ThemeMode) -> Unit,
    onFocusModeGate: (Boolean) -> Unit,
    onFlipPhone: (Boolean) -> Unit,
    onDnd: (Boolean) -> Unit,
) {
    val prefs = state.preferences
    TabScaffold(title = "Aturan & Pengaturan") {
        ShuuchuuCard {
            Text("Tema", style = MaterialTheme.typography.titleMedium)
            ChoiceChips(
                options = listOf(
                    ThemeMode.DARK to "Sumi",
                    ThemeMode.LIGHT to "Washi",
                    ThemeMode.SYSTEM to "Sistem",
                ),
                selected = prefs.themeMode,
                onSelect = onThemeMode,
            )
        }
        ShuuchuuCard {
            Text("Penguncian & sensor", style = MaterialTheme.typography.titleMedium)
            Text(
                text = "Toggle berikut tersimpan sekarang; penegakan " +
                    "sistemnya (Focus Mode Gate, sensor flip, DND) aktif " +
                    "di milestone M3. Di M2 penguncian berjalan in-app.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            ToggleRow(
                label = "Gerbang Focus Mode OS",
                checked = prefs.focusModeGateEnabled,
                onCheckedChange = onFocusModeGate,
            )
            ToggleRow(
                label = "Sensor Balik Layar (Flip Phone)",
                checked = prefs.flipPhoneEnabled,
                onCheckedChange = onFlipPhone,
            )
            ToggleRow(
                label = "Jangan Ganggu Otomatis (DND)",
                checked = prefs.dndEnabled,
                onCheckedChange = onDnd,
            )
        }
        ShuuchuuCard {
            Text("Jadwal Prepare Sleep", style = MaterialTheme.typography.titleMedium)
            Text(
                text = "Tidur %02d:%02d · Bangun %02d:%02d · Kunci %d menit " +
                    "sebelum tidur.".format(
                        prefs.sleepBedtimeHour, prefs.sleepBedtimeMinute,
                        prefs.wakeHour, prefs.wakeMinute,
                        prefs.sleepPreDurationMin,
                    ),
                style = MaterialTheme.typography.bodyMedium,
            )
            Text(
                text = "Di M2 Prepare Sleep dimulai manual dari Beranda; " +
                    "penjadwalan otomatis AlarmManager hadir di M3.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        ShuuchuuCard {
            Text("Status izin sistem", style = MaterialTheme.typography.titleMedium)
            Text(
                text = "Mode timer dasar: izin special access belum " +
                    "diminta. Akses penggunaan, overlay, dan akses " +
                    "notifikasi diaktifkan bertahap di M3 dengan dialog " +
                    "penjelasan terlebih dahulu.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        ShuuchuuCard {
            Text("Data & privasi", style = MaterialTheme.typography.titleMedium)
            Text(
                text = "100% penyimpanan lokal · tanpa server · tanpa " +
                    "izin INTERNET. Daftar aplikasi, editor preset, dan " +
                    "hapus semua data hadir di M4.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun ToggleRow(
    label: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodyMedium,
            modifier = Modifier.weight(1f),
        )
        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            modifier = Modifier.semantics { contentDescription = label },
        )
    }
}
