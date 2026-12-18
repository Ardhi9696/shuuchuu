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
import android.util.Log
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.TextButton
import androidx.compose.ui.platform.LocalContext
import com.shuuchuu.app.core.permission.PermissionIntents
import com.shuuchuu.app.domain.oslogic.PermissionKind
import com.shuuchuu.app.ui.permissions.PermissionStatusRow

/**
 * Tab Statistik/Rank/Aturan: ringkas dan jujur berbasis data nyata.
 * Heatmap 365 hari, daftar aplikasi lengkap, dan editor preset adalah
 * M4 — ditandai jelas, bukan data karangan. Status izin dan jadwal
 * Prepare Sleep nyata sejak M3.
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
    onRequestPermission: (PermissionKind) -> Unit,
    onSleepScheduleEnabled: (Boolean) -> Unit,
    onUpdateSleepSchedule: (Int, Int, Int, Int, Int) -> Unit,
) {
    val prefs = state.preferences
    val context = LocalContext.current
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
            Text("Status izin sistem", style = MaterialTheme.typography.titleMedium)
            Text(
                text = if (state.permissionStatus.coreComplete) {
                    "Penguncian lintas aplikasi aktif penuh."
                } else {
                    "Mode terbatas: timer dasar tetap berjalan, " +
                        "penguncian lintas aplikasi menunggu izin inti " +
                        "di bawah. Setiap izin dijelaskan dulu sebelum " +
                        "layar pengaturan dibuka."
                },
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            PermissionKind.entries.forEach { kind ->
                PermissionStatusRow(
                    kind = kind,
                    status = state.permissionStatus,
                    onRequest = onRequestPermission,
                )
            }
            if (!state.permissionStatus.isGranted(PermissionKind.EXACT_ALARM)) {
                Text(
                    text = "Tanpa alarm tepat waktu, jadwal Prepare " +
                        "Sleep memakai alarm perkiraan dan bisa " +
                        "bergeser beberapa menit.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Optimasi baterai",
                        style = MaterialTheme.typography.bodyMedium,
                    )
                    Text(
                        text = if (state.batteryOptimizationIgnored) {
                            "Shuuchuu dikecualikan dari optimasi baterai."
                        } else {
                            "Sebagian OEM membunuh service latar " +
                                "belakang; pengecualian baterai membantu " +
                                "timer tetap hidup."
                        },
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                if (!state.batteryOptimizationIgnored) {
                    TextButton(
                        onClick = {
                            runCatching {
                                context.startActivity(
                                    PermissionIntents
                                        .batteryOptimizationSettingsIntent(),
                                )
                            }.onFailure { error ->
                                Log.e(
                                    "RulesTab",
                                    "Membuka pengaturan baterai gagal",
                                    error,
                                )
                            }
                        },
                        modifier = Modifier.semantics {
                            contentDescription = "Buka pengaturan optimasi baterai"
                        },
                    ) {
                        Text("Periksa")
                    }
                }
            }
        }
        ShuuchuuCard {
            Text("Penguncian & sensor", style = MaterialTheme.typography.titleMedium)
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
            Text(
                text = "DND butuh akses Jangan Ganggu di atas; filter " +
                    "gangguanmu disimpan dan dipulihkan persis setelah " +
                    "sesi. Flip Phone memberi toleransi 10 detik " +
                    "sebelum bonus jeda bersih hangus.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        ShuuchuuCard {
            Text("Jadwal Prepare Sleep", style = MaterialTheme.typography.titleMedium)
            ToggleRow(
                label = "Aktifkan pengingat & kunci tidur",
                checked = prefs.sleepScheduleEnabled,
                onCheckedChange = onSleepScheduleEnabled,
            )
            TimeStepperRow(
                label = "Jam tidur",
                hour = prefs.sleepBedtimeHour,
                minute = prefs.sleepBedtimeMinute,
                onChange = { hour, minute ->
                    onUpdateSleepSchedule(
                        hour, minute, prefs.sleepPreDurationMin,
                        prefs.wakeHour, prefs.wakeMinute,
                    )
                },
            )
            TimeStepperRow(
                label = "Jam bangun",
                hour = prefs.wakeHour,
                minute = prefs.wakeMinute,
                onChange = { hour, minute ->
                    onUpdateSleepSchedule(
                        prefs.sleepBedtimeHour, prefs.sleepBedtimeMinute,
                        prefs.sleepPreDurationMin, hour, minute,
                    )
                },
            )
            Text(
                text = "Kunci mulai sebelum jam tidur",
                style = MaterialTheme.typography.bodyMedium,
            )
            ChoiceChips(
                options = listOf(
                    30 to "30 mnt",
                    45 to "45 mnt",
                    60 to "60 mnt",
                    90 to "90 mnt",
                ),
                selected = prefs.sleepPreDurationMin,
                onSelect = { minutes ->
                    onUpdateSleepSchedule(
                        prefs.sleepBedtimeHour, prefs.sleepBedtimeMinute,
                        minutes, prefs.wakeHour, prefs.wakeMinute,
                    )
                },
            )
            Text(
                text = "Pengingat H-15, kunci otomatis, snooze 1× 10 " +
                    "menit bila sedang fokus. Prepare Sleep manual " +
                    "juga bisa dimulai dari Beranda.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        ShuuchuuCard {
            Text("Data & privasi", style = MaterialTheme.typography.titleMedium)
            Text(
                text = "100% penyimpanan lokal · tanpa server · tanpa " +
                    "izin INTERNET. Notifikasi hanya dihitung, isinya " +
                    "tidak pernah dibaca. Daftar aplikasi lengkap, " +
                    "editor preset, dan hapus semua data hadir di M4.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

/** Stepper jam ±30 menit untuk jadwal tidur. */
@Composable
private fun TimeStepperRow(
    label: String,
    hour: Int,
    minute: Int,
    onChange: (Int, Int) -> Unit,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = "$label · %02d:%02d".format(hour, minute),
            style = MaterialTheme.typography.bodyMedium,
            modifier = Modifier.weight(1f),
        )
        OutlinedButton(
            onClick = {
                val total = (hour * 60 + minute - 30 + 24 * 60) % (24 * 60)
                onChange(total / 60, total % 60)
            },
            modifier = Modifier.semantics {
                contentDescription = "Kurangi $label 30 menit"
            },
        ) {
            Text("-30")
        }
        OutlinedButton(
            onClick = {
                val total = (hour * 60 + minute + 30) % (24 * 60)
                onChange(total / 60, total % 60)
            },
            modifier = Modifier.semantics {
                contentDescription = "Tambah $label 30 menit"
            },
        ) {
            Text("+30")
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
