package com.shuuchuu.app.ui.standby

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import com.shuuchuu.app.domain.engine.ExpRankCalculator
import com.shuuchuu.app.domain.engine.StreakCalculator
import com.shuuchuu.app.domain.model.RankTier
import com.shuuchuu.app.domain.stats.StatsLogic
import com.shuuchuu.app.ui.ShuuchuuUiState
import com.shuuchuu.app.ui.components.ShuuchuuCard
import java.time.LocalDate

/**
 * Tab Rank & Musim M4: 10 tier permanen, progress EXP, countdown
 * season 90 hari, streak, dan arsip season. Anti-guilt: rank dan EXP
 * permanen tidak pernah turun (BR-22/BR-23).
 */
@Composable
fun RankTab(state: ShuuchuuUiState) {
    val prefs = state.preferences
    val rank = ExpRankCalculator.resolveRankTier(prefs.allTimeExp)
    val next = rank.next
    val streakBonus = StreakCalculator.bonusPctForStreak(prefs.currentStreak)
    val today = remember { LocalDate.now() }
    val seasonStart = remember(prefs.seasonStartDate) {
        prefs.seasonStartDate.takeIf { it.isNotEmpty() }
            ?.let { runCatching { LocalDate.parse(it) }.getOrNull() }
    }
    val countdown = seasonStart?.let { StatsLogic.seasonCountdown(it, today) }

    TabScaffold(title = "Rank & Musim") {
        ShuuchuuCard {
            Text("TINGKAT PERMANEN", style = MaterialTheme.typography.labelSmall)
            Text(
                text = rank.displayName,
                style = MaterialTheme.typography.displaySmall,
                color = MaterialTheme.colorScheme.tertiary,
            )
            Text(
                text = "Akumulasi EXP: ${formatExp(prefs.allTimeExp)} EXP",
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
                    text = "${formatExp(next.thresholdExp - prefs.allTimeExp)} EXP " +
                        "lagi menuju ${next.displayName}",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            } else {
                Text(
                    text = "Tingkat tertinggi tercapai. Luar biasa konsisten.",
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
            Text("TANGGA RANK", style = MaterialTheme.typography.labelSmall)
            RankTier.entries.forEach { tier ->
                RankTierRow(
                    tier = tier,
                    isCurrent = tier == rank,
                    isAchieved = prefs.allTimeExp >= tier.thresholdExp,
                )
            }
        }

        ShuuchuuCard {
            Text("MUSIM BERJALAN", style = MaterialTheme.typography.labelSmall)
            Text(
                text = "Season ${prefs.currentSeasonId} · EXP musim: " +
                    "${formatExp(prefs.seasonExp)} EXP",
                style = MaterialTheme.typography.bodyMedium,
            )
            if (countdown != null && seasonStart != null) {
                LinearProgressIndicator(
                    progress = {
                        (countdown.daysElapsed.toFloat() /
                            StatsLogic.SEASON_LENGTH_DAYS.toFloat()).coerceIn(0f, 1f)
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .semantics { contentDescription = "Progres musim berjalan" },
                )
                Text(
                    text = "Hari ke-${countdown.daysElapsed + 1} dari 90 · " +
                        "sisa ${countdown.daysRemaining} hari " +
                        "(berakhir ${formatDateShort(countdown.endDate)}). " +
                        "Mulai ${formatDateShort(seasonStart)}.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Text(
                text = "EXP musim diperbarui tiap 90 hari dan diarsipkan " +
                    "otomatis. Pangkat dan EXP permanen tidak akan pernah turun.",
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
                text = "Rekor terpanjang: ${prefs.bestStreak} hari. Bonus " +
                    "naik +5% per hari beruntun sampai +30%. Satu hari " +
                    "terlewat mengembalikan bonus ke 0%, rank dan EXP " +
                    "permanen tetap utuh.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }

        ShuuchuuCard {
            Text("ARSIP MUSIM LALU", style = MaterialTheme.typography.labelSmall)
            if (state.seasonArchives.isEmpty()) {
                Text(
                    text = "Musim pertamamu masih berjalan. Lencana puncak " +
                        "akan diarsipkan otomatis saat hari ke-90 selesai.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            } else {
                state.seasonArchives.forEach { archive ->
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = archive.title,
                                style = MaterialTheme.typography.bodyMedium,
                            )
                            Text(
                                text = "${archive.startDate} s.d. ${archive.endDate}",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        Text(
                            text = "Puncak ${peakRankName(archive.peakRank)} · " +
                                "${formatExp(archive.totalExp)} EXP",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.tertiary,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun RankTierRow(tier: RankTier, isCurrent: Boolean, isAchieved: Boolean) {
    val nameColor = when {
        isCurrent -> MaterialTheme.colorScheme.tertiary
        isAchieved -> MaterialTheme.colorScheme.onSurface
        else -> MaterialTheme.colorScheme.onSurfaceVariant
    }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .semantics {
                contentDescription = "Rank ${tier.displayName}, ambang " +
                    "${tier.thresholdExp} EXP" +
                    when {
                        isCurrent -> ", tingkat saat ini"
                        isAchieved -> ", sudah tercapai"
                        else -> ", belum tercapai"
                    }
            },
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = (if (isCurrent) "● " else if (isAchieved) "✓ " else "○ ") +
                tier.displayName,
            style = if (isCurrent) {
                MaterialTheme.typography.titleMedium
            } else {
                MaterialTheme.typography.bodyMedium
            },
            color = nameColor,
        )
        Text(
            text = "${formatExp(tier.thresholdExp)} EXP",
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

private fun peakRankName(stored: String): String =
    RankTier.entries.firstOrNull { it.name == stored }?.displayName ?: stored

/** Format EXP dengan pemisah ribuan titik (id-ID). */
internal fun formatExp(exp: Long): String =
    "%,d".format(java.util.Locale("id", "ID"), exp)
