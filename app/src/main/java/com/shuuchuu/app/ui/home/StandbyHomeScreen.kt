package com.shuuchuu.app.ui.home

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.shuuchuu.app.core.designsystem.ShuuchuuSpacing
import com.shuuchuu.app.domain.engine.ExpRankCalculator
import com.shuuchuu.app.domain.engine.StreakCalculator
import com.shuuchuu.app.domain.model.Preset
import com.shuuchuu.app.domain.stats.StatsLogic
import com.shuuchuu.app.ui.ShuuchuuUiState
import com.shuuchuu.app.ui.components.ShuuchuuCard

/** EXP dasar satu blok bersih (streak 0) untuk label kartu preset. */
fun presetBaseExp(preset: Preset): Int {
    val logs = buildList {
        repeat(preset.cyclesPerBlock) {
            add(
                ExpRankCalculator.PhaseRecord(
                    mode = com.shuuchuu.app.domain.model.ShuuchuuMode.FOCUS,
                    wasClean = true,
                    earnedExp = ExpRankCalculator.calcFocusExp(0, preset.focusMin),
                ),
            )
            add(
                ExpRankCalculator.PhaseRecord(
                    mode = com.shuuchuu.app.domain.model.ShuuchuuMode.OFFLINE_REST,
                    wasClean = true,
                    earnedExp = 0,
                ),
            )
        }
        add(
            ExpRankCalculator.PhaseRecord(
                mode = com.shuuchuu.app.domain.model.ShuuchuuMode.REWARD,
                wasClean = true,
                earnedExp = 0,
            ),
        )
        add(
            ExpRankCalculator.PhaseRecord(
                mode = com.shuuchuu.app.domain.model.ShuuchuuMode.COOLDOWN,
                wasClean = true,
                earnedExp = 0,
            ),
        )
    }
    return ExpRankCalculator.calcBlockCompletionExp(
        blockLogs = logs,
        isEmergencyExit = false,
        isRewardBypassed = false,
        streakBonusPct = 0,
    )
}

@Composable
fun StandbyHomeScreen(
    state: ShuuchuuUiState,
    onSelectPreset: (Long) -> Unit,
    onStart: () -> Unit,
    onStartPrepareSleep: () -> Unit,
    onDismissBasicModeBanner: () -> Unit,
    onOpenPermissions: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val prefs = state.preferences
    val rank = ExpRankCalculator.resolveRankTier(prefs.allTimeExp)
    val nextRank = rank.next
    val rankProgress = if (nextRank == null) {
        1f
    } else {
        val span = (nextRank.thresholdExp - rank.thresholdExp).toFloat()
        if (span <= 0f) 1f else {
            ((prefs.allTimeExp - rank.thresholdExp).toFloat() / span).coerceIn(0f, 1f)
        }
    }
    val streakBonus = StreakCalculator.bonusPctForStreak(prefs.currentStreak)

    Surface(
        modifier = modifier.fillMaxSize(),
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
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = "SHUUCHUU 集中",
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onBackground,
                )
                Text(
                    text = "Tidur %02d:%02d".format(
                        prefs.sleepBedtimeHour, prefs.sleepBedtimeMinute,
                    ),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }

            if (StatsLogic.isSoftCapReached(state.todayFocusMin)) {
                ShuuchuuCard {
                    Text(
                        text = "Hari ini kamu sudah fokus lebih dari 4 jam. " +
                            "Kerja bagus—pertimbangkan menutup hari agar " +
                            "energi besok tetap segar.",
                        style = MaterialTheme.typography.bodyMedium,
                    )
                }
            } else if (!state.permissionStatus.coreComplete &&
                !state.basicModeBannerDismissed
            ) {
                ShuuchuuCard {
                    Text(
                        text = "Salah satu izin sistem belum aktif. " +
                            "Shuuchuu tetap menghitung waktu, namun " +
                            "penguncian lintas aplikasi berjalan " +
                            "terbatas.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Row {
                        TextButton(onClick = onOpenPermissions) {
                            Text("Periksa Izin")
                        }
                        TextButton(onClick = onDismissBasicModeBanner) {
                            Text("Mengerti")
                        }
                    }
                }
            }

            ShuuchuuCard {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Text(
                        text = rank.displayName.uppercase(),
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.tertiary,
                    )
                    Text(
                        text = if (prefs.currentStreak > 0) {
                            "${prefs.currentStreak} hari beruntun · +$streakBonus% EXP"
                        } else {
                            "Streak belum mulai"
                        },
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                LinearProgressIndicator(
                    progress = { rankProgress },
                    modifier = Modifier
                        .fillMaxWidth()
                        .semantics {
                            contentDescription = "Progres rank ${rank.displayName}"
                        },
                )
                Text(
                    text = if (nextRank == null) {
                        "${prefs.allTimeExp} EXP · tingkat tertinggi"
                    } else {
                        "${prefs.allTimeExp} EXP · " +
                            "${nextRank.thresholdExp - prefs.allTimeExp} EXP lagi " +
                            "menuju ${nextRank.displayName}"
                    },
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Text(
                    text = "Target hari ini: ${state.todayFocusMin} / " +
                        "${prefs.dailyFocusTargetMin} menit · " +
                        "${state.todayCompletedBlocks} blok selesai · " +
                        "+${state.todayEarnedExp} EXP hari ini",
                    style = MaterialTheme.typography.bodyMedium,
                )
            }

            Text(
                text = "PILIH PRESET",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            state.presets.forEach { preset ->
                PresetSelectableCard(
                    preset = preset,
                    selected = preset.id == state.selectedPreset?.id,
                    onClick = { onSelectPreset(preset.id) },
                )
            }

            Spacer(Modifier.height(ShuuchuuSpacing.sm))
            Button(
                onClick = onStart,
                enabled = state.selectedPreset != null,
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 56.dp),
                shape = MaterialTheme.shapes.medium,
            ) {
                Text("Mulai Fokus")
            }
            OutlinedButton(
                onClick = onStartPrepareSleep,
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 52.dp),
                shape = MaterialTheme.shapes.medium,
            ) {
                Text(
                    "Prepare Sleep sekarang (${prefs.sleepPreDurationMin} mnt kunci)",
                )
            }
            Text(
                text = "Belajar → Istirahat No HP → Reward → Transisi. " +
                    "Reward tidak bisa diperpanjang; jeda tidak bisa dilompati.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun PresetSelectableCard(
    preset: Preset,
    selected: Boolean,
    onClick: () -> Unit,
) {
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .semantics {
                contentDescription = "Preset ${preset.name}, total " +
                    "${preset.totalBlockMinutes} menit" +
                    if (selected) ", terpilih" else ""
            },
        shape = MaterialTheme.shapes.large,
        colors = CardDefaults.cardColors(
            containerColor = if (selected) {
                MaterialTheme.colorScheme.primaryContainer
            } else {
                MaterialTheme.colorScheme.surface
            },
        ),
        border = BorderStroke(
            width = if (selected) 2.dp else 1.dp,
            color = if (selected) {
                MaterialTheme.colorScheme.primary
            } else {
                MaterialTheme.colorScheme.outline
            },
        ),
    ) {
        Row(
            modifier = Modifier.padding(ShuuchuuSpacing.cardPadding),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(ShuuchuuSpacing.md),
        ) {
            RadioButton(selected = selected, onClick = onClick)
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(ShuuchuuSpacing.xs),
            ) {
                Text(
                    text = preset.name,
                    style = MaterialTheme.typography.titleMedium,
                )
                Text(
                    text = cycleSummary(preset),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Text(
                    text = "Total ${preset.totalBlockMinutes} mnt · belajar " +
                        "bersih ${preset.totalFocusMinutes} mnt",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Text(
                text = "+${presetBaseExp(preset)} EXP",
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.tertiary,
            )
        }
    }
}

fun cycleSummary(preset: Preset): String {
    val cycle = "${preset.focusMin}m Belajar → ${preset.restMin}m No HP"
    val repeated = if (preset.cyclesPerBlock > 1) {
        "${preset.cyclesPerBlock}× ($cycle)"
    } else {
        cycle
    }
    return "$repeated → ${preset.rewardMin}m Reward → ${preset.cooldownMin}m Transisi"
}

