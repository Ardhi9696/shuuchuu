package com.shuuchuu.app.ui.standby

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.shuuchuu.app.core.designsystem.ShuuchuuHeatmap
import com.shuuchuu.app.core.designsystem.ShuuchuuSpacing
import com.shuuchuu.app.data.repository.SessionLogEntry
import com.shuuchuu.app.domain.model.ThemeSelectionPolicy
import com.shuuchuu.app.domain.stats.DaySummary
import com.shuuchuu.app.domain.stats.RangeAggregate
import com.shuuchuu.app.domain.stats.StatsLogic
import com.shuuchuu.app.ui.ShuuchuuUiState
import com.shuuchuu.app.domain.format.formatThousands
import com.shuuchuu.app.ui.components.ShuuchuuCard
import com.shuuchuu.app.ui.components.ShuuchuuProgressBar
import com.shuuchuu.app.ui.components.ShuuchuuRatioBar
import com.shuuchuu.app.ui.components.shuuchuuChipColors
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

/** Tab Statistik M4: Harian / Mingguan / Bulanan / Tahunan (heatmap). */
private enum class StatsPeriod(val label: String) {
    HARIAN("Harian"), MINGGUAN("Mingguan"), BULANAN("Bulanan"), TAHUNAN("Tahunan"),
}

@Composable
fun StatsTab(
    state: ShuuchuuUiState,
    onOpenPermissions: () -> Unit,
    onStartFirstSession: () -> Unit,
) {
    var period by remember { mutableStateOf(StatsPeriod.HARIAN) }
    val today = remember { LocalDate.now() }
    val prefs = state.preferences
    val darkTheme = ThemeSelectionPolicy.resolveDarkTheme(
        mode = prefs.themeMode,
        systemInDarkTheme = isSystemInDarkTheme(),
    )

    TabScaffold(title = "Statistik") {
        Row(
            modifier = Modifier.horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(ShuuchuuSpacing.sm),
        ) {
            StatsPeriod.entries.forEach { entry ->
                FilterChip(
                    selected = period == entry,
                    onClick = { period = entry },
                    label = { Text(entry.label) },
                    colors = shuuchuuChipColors(),
                    modifier = Modifier.semantics {
                        contentDescription = "Statistik ${entry.label}"
                    },
                )
            }
        }

        if (state.statsLoading && state.summaries365.isEmpty()) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(ShuuchuuSpacing.md),
            ) {
                CircularProgressIndicator(Modifier.size(20.dp))
                Text("Memuat statistik…", style = MaterialTheme.typography.bodyMedium)
            }
        }

        when (period) {
            StatsPeriod.HARIAN -> DailyStats(
                state = state,
                today = today,
                onOpenPermissions = onOpenPermissions,
                onStartFirstSession = onStartFirstSession,
            )
            StatsPeriod.MINGGUAN -> RangeStats(
                title = "7 hari terakhir",
                aggregate = StatsLogic.lastSevenDays(state.summaries365, today),
                targetMin = prefs.dailyFocusTargetMin,
            )
            StatsPeriod.BULANAN -> {
                RangeStats(
                    title = "Bulan ini (${monthName(today)})",
                    aggregate = StatsLogic.currentMonth(state.summaries365, today),
                    targetMin = prefs.dailyFocusTargetMin,
                )
                TopAppsCard(
                    title = "APLIKASI PALING SERING DIAKSES BULAN INI",
                    apps = state.topAppsMonth,
                    usageAccessGranted = state.usageAccessGranted,
                    onOpenPermissions = onOpenPermissions,
                )
            }
            StatsPeriod.TAHUNAN -> YearlyHeatmap(
                summaries = state.summaries365,
                today = today,
                darkTheme = darkTheme,
            )
        }
    }
}

@Composable
private fun DailyStats(
    state: ShuuchuuUiState,
    today: LocalDate,
    onOpenPermissions: () -> Unit,
    onStartFirstSession: () -> Unit,
) {
    val prefs = state.preferences
    val todaySummary = state.summaries365.firstOrNull { it.date == today }
    val standbyMs = todaySummary?.standbyScreenMs ?: 0L
    val ratio = StatsLogic.learningRatioPct(state.todayFocusMin, standbyMs)

    if (StatsLogic.isSoftCapReached(state.todayFocusMin)) {
        ShuuchuuCard {
            Text(
                text = "Hari ini kamu sudah fokus lebih dari 4 jam. " +
                    "Kerja bagus—pertimbangkan menutup hari agar energi " +
                    "besok tetap segar.",
                style = MaterialTheme.typography.bodyMedium,
            )
        }
    }

    ShuuchuuCard {
        Text("Fokus hari ini", style = MaterialTheme.typography.titleMedium)
        Text(
            text = "${state.todayFocusMin} menit dari target " +
                "${prefs.dailyFocusTargetMin} menit",
            style = MaterialTheme.typography.bodyMedium,
        )
        ShuuchuuProgressBar(
            progress = if (prefs.dailyFocusTargetMin <= 0) {
                0f
            } else {
                (state.todayFocusMin.toFloat() /
                    prefs.dailyFocusTargetMin.toFloat()).coerceIn(0f, 1f)
            },
            fillColor = MaterialTheme.colorScheme.primary,
            contentDescription = "Progres target fokus hari ini",
        )
        Text(
            text = "Blok selesai: ${state.todayCompletedBlocks} · " +
                "EXP hari ini: +${formatThousands(state.todayEarnedExp)} · " +
                "Notifikasi tertahan: ${todaySummary?.blockedNotifTotal ?: 0}",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }

    ShuuchuuCard {
        Text("Rasio belajar vs screen time", style = MaterialTheme.typography.titleMedium)
        when {
            !state.usageAccessGranted -> {
                Text(
                    text = "Screen time belum bisa dihitung: izin Akses " +
                        "Penggunaan belum aktif. Shuuchuu hanya membaca " +
                        "durasi aplikasi di depan, diproses 100% di perangkat.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                TextButton(onClick = onOpenPermissions) { Text("Periksa Izin") }
            }
            ratio == null -> Text(
                text = "Belum ada fokus maupun screen time tercatat hari ini.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            else -> {
                Text(
                    text = "Belajar $ratio% · Screen time ${100 - ratio}% " +
                        "(${formatDurationMs(standbyMs)})",
                    style = MaterialTheme.typography.bodyMedium,
                )
                ShuuchuuRatioBar(
                    learnFraction = ratio / 100f,
                    contentDescription = "Rasio belajar $ratio persen",
                )
            }
        }
    }

    ShuuchuuCard {
        Text("LINIMASA SESI HARI INI", style = MaterialTheme.typography.labelSmall)
        if (state.todayLogs.isEmpty()) {
            Text(
                text = "Belum ada sesi tercatat. Satu siklus Anti-Mager " +
                    "(10 menit fokus) sudah cukup untuk mulai mengisi " +
                    "peta tahunanmu.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            TextButton(onClick = onStartFirstSession) { Text("Mulai Sesi Pertama") }
        } else {
            val presetNames = state.presets.associate { it.id to it.name }
            groupLogsByBlock(state.todayLogs).forEach { block ->
                TimelineRow(block = block, presetNames = presetNames)
            }
        }
    }

    TopAppsCard(
        title = "APLIKASI PALING SERING DIAKSES HARI INI",
        apps = state.topAppsToday,
        usageAccessGranted = state.usageAccessGranted,
        onOpenPermissions = onOpenPermissions,
    )
}

private data class BlockTimeline(
    val presetId: Long?,
    val startedAtMs: Long,
    val endedAtMs: Long,
    val totalActualSec: Long,
    val status: String,
    val earnedExp: Long,
)

private fun groupLogsByBlock(logs: List<SessionLogEntry>): List<BlockTimeline> =
    logs.groupBy { it.blockId }.values.map { blockLogs ->
        val status = when {
            blockLogs.any { it.isEmergencyExit } -> "Dibuka darurat"
            blockLogs.any { it.mode == "PREPARE_SLEEP" } ->
                if (blockLogs.all { it.wasClean }) "Malam bersih" else "Tidur"
            blockLogs.any { it.mode == "COOLDOWN" } -> "Bersih"
            blockLogs.all { it.mode == "FOCUS" && !it.wasClean } ->
                "Berhenti lebih awal"
            else -> "Berlangsung/parsial"
        }
        BlockTimeline(
            presetId = blockLogs.firstNotNullOfOrNull { it.presetId },
            startedAtMs = blockLogs.minOf { it.startedAtMs },
            endedAtMs = blockLogs.maxOf { it.endedAtMs },
            totalActualSec = blockLogs.sumOf { it.actualSec + it.overtimeSec },
            status = status,
            earnedExp = blockLogs.sumOf { it.earnedExp },
        )
    }.sortedBy { it.startedAtMs }

@Composable
private fun TimelineRow(block: BlockTimeline, presetNames: Map<Long, String>) {
    val name = block.presetId?.let { presetNames[it] } ?: "Prepare Sleep"
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = "${formatClock(block.startedAtMs)}–${formatClock(block.endedAtMs)} · $name",
                style = MaterialTheme.typography.bodyMedium,
            )
            Text(
                text = "${block.totalActualSec / 60} menit · +${formatThousands(block.earnedExp)} EXP",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Text(
            text = block.status,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun RangeStats(
    title: String,
    aggregate: RangeAggregate,
    targetMin: Int,
) {
    ShuuchuuCard {
        Text(title, style = MaterialTheme.typography.titleMedium)
        Text(
            text = "Total fokus ${aggregate.totalFocusMin} menit · " +
                "rata-rata ${"%.0f".format(aggregate.averageFocusMinPerDay)} " +
                "menit/hari (target $targetMin)",
            style = MaterialTheme.typography.bodyMedium,
        )
        Text(
            text = "Blok selesai ${aggregate.totalBlocks} · " +
                "EXP +${formatThousands(aggregate.totalExp)} · hari aktif ${aggregate.activeDays}" +
                (aggregate.bestDay?.let { best ->
                    " · terbaik ${formatDateShort(best.date)} (${best.focusMin} mnt)"
                } ?: ""),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        if (aggregate.totalFocusMin == 0) {
            Text(
                text = "Belum ada sesi tercatat pada rentang ini. Satu " +
                    "siklus Anti-Mager sudah cukup untuk memulai.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        } else {
            DayBars(days = aggregate.days, targetMin = targetMin)
        }
    }
}

/** Grafik batang harian sederhana dari data nyata. */
@Composable
private fun DayBars(days: List<DaySummary>, targetMin: Int) {
    val maxMin = maxOf(days.maxOfOrNull { it.focusMin } ?: 0, targetMin, 1)
    val barColor = MaterialTheme.colorScheme.primary
    val trackColor = MaterialTheme.colorScheme.surfaceVariant
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(96.dp)
            .horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(4.dp),
        verticalAlignment = Alignment.Bottom,
    ) {
        days.forEach { day ->
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Bottom,
            ) {
                Box(
                    modifier = Modifier
                        .size(width = 14.dp, height = 72.dp)
                        .background(trackColor, RoundedCornerShape(4.dp))
                        .semantics {
                            contentDescription =
                                "${formatDateShort(day.date)}: ${day.focusMin} menit fokus"
                        },
                    contentAlignment = Alignment.BottomCenter,
                ) {
                    val fraction = day.focusMin.toFloat() / maxMin
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height((72 * fraction).dp)
                            .background(barColor, RoundedCornerShape(4.dp)),
                    )
                }
                Text(
                    text = day.date.dayOfMonth.toString(),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

@Composable
private fun TopAppsCard(
    title: String,
    apps: List<com.shuuchuu.app.domain.stats.AppListLogic.UsageTotal>,
    usageAccessGranted: Boolean,
    onOpenPermissions: () -> Unit,
) {
    ShuuchuuCard {
        Text(title, style = MaterialTheme.typography.labelSmall)
        when {
            !usageAccessGranted -> {
                Text(
                    text = "Aktifkan Akses Penggunaan untuk melihat " +
                        "aplikasi yang paling sering diakses. Data hanya " +
                        "durasi, diproses dan disimpan di perangkat ini.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                TextButton(onClick = onOpenPermissions) { Text("Periksa Izin") }
            }
            apps.isEmpty() -> Text(
                text = "Belum ada pemakaian aplikasi tercatat pada rentang ini.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            else -> apps.forEachIndexed { index, app ->
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Text(
                        text = "${index + 1}. ${app.appLabel}",
                        style = MaterialTheme.typography.bodyMedium,
                        modifier = Modifier.weight(1f),
                    )
                    Text(
                        text = formatDurationMs(app.foregroundMs),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
    }
}

/**
 * Heatmap 365 hari (Dok. 02): Canvas 53 kolom × 7 baris, sel bisa
 * diketuk untuk melihat tanggal + menit fokus. Query tahunan dari DB;
 * render satu Canvas agar mulus.
 */
@Composable
private fun YearlyHeatmap(
    summaries: List<DaySummary>,
    today: LocalDate,
    darkTheme: Boolean,
) {
    val days = remember(summaries, today) {
        StatsLogic.last365Days(summaries, today)
    }
    var selected by remember { mutableStateOf<DaySummary?>(null) }
    val aggregate = remember(days) { StatsLogic.aggregate(days) }
    val palette = if (darkTheme) ShuuchuuHeatmap.dark else ShuuchuuHeatmap.light
    // Kolom pertama dimulai Senin pada/ sebelum hari pertama rentang.
    val firstMonday = remember(days) {
        days.first().date.minusDays((days.first().date.dayOfWeek.value - 1).toLong())
    }
    val columns = remember(days, firstMonday) {
        val last = days.last().date
        ((last.toEpochDay() - firstMonday.toEpochDay()) / 7 + 1).toInt()
    }
    val byDate = remember(days) { days.associateBy { it.date } }

    ShuuchuuCard {
        Text("HEATMAP 365 HARI", style = MaterialTheme.typography.labelSmall)
        Text(
            text = "Total ${aggregate.totalFocusMin} menit fokus · " +
                "${aggregate.activeDays} hari aktif · +${formatThousands(aggregate.totalExp)} EXP " +
                "dalam 365 hari terakhir.",
            style = MaterialTheme.typography.bodyMedium,
        )
        Canvas(
            modifier = Modifier
                .fillMaxWidth()
                .height(132.dp)
                .semantics {
                    contentDescription = "Heatmap fokus 365 hari, " +
                        "${aggregate.activeDays} hari aktif"
                }
                .pointerInput(days, firstMonday, columns) {
                    detectTapGestures { offset ->
                        val cellW = size.width.toFloat() / columns
                        val cellH = size.height.toFloat() / 7f
                        val col = (offset.x / cellW).toInt()
                        val row = (offset.y / cellH).toInt()
                        if (col in 0 until columns && row in 0..6) {
                            val date = firstMonday.plusDays(col * 7L + row)
                            selected = byDate[date]
                        }
                    }
                },
        ) {
            val cellW = size.width / columns
            val cellH = size.height / 7f
            val gap = 2.dp.toPx()
            val corner = CornerRadius(2.dp.toPx(), 2.dp.toPx())
            for (col in 0 until columns) {
                for (row in 0..6) {
                    val date = firstMonday.plusDays(col * 7L + row)
                    val day = byDate[date] ?: continue
                    drawRoundRect(
                        color = palette[StatsLogic.heatmapLevel(day.focusMin)],
                        topLeft = Offset(col * cellW + gap / 2, row * cellH + gap / 2),
                        size = Size(cellW - gap, cellH - gap),
                        cornerRadius = corner,
                    )
                }
            }
        }
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(ShuuchuuSpacing.xs),
        ) {
            Text(
                "0 mnt",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            palette.forEach { color ->
                Box(
                    modifier = Modifier
                        .size(12.dp)
                        .background(color, RoundedCornerShape(3.dp)),
                )
            }
            Text(
                "≥120 mnt",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Text(
            text = selected?.let { day ->
                "${formatDateLong(day.date)} · ${day.focusMin} menit fokus · " +
                    "${day.completedBlocks} blok · +${formatThousands(day.earnedExp)} EXP"
            } ?: "Ketuk satu sel untuk melihat tanggal dan menit fokusnya.",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        if (aggregate.totalFocusMin == 0) {
            Text(
                text = "Belum ada sesi tercatat. Satu siklus Anti-Mager " +
                    "(10 menit fokus) sudah cukup untuk mulai mengisi " +
                    "peta tahunanmu.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

internal fun formatDurationMs(ms: Long): String {
    val totalMin = ms / 60_000L
    return when {
        totalMin < 1 -> "<1 mnt"
        totalMin < 60 -> "$totalMin mnt"
        else -> "${totalMin / 60}j ${totalMin % 60}m"
    }
}

internal fun formatClock(epochMs: Long): String =
    Instant.ofEpochMilli(epochMs).atZone(ZoneId.systemDefault())
        .format(DateTimeFormatter.ofPattern("HH:mm"))

internal fun formatDateShort(date: LocalDate): String =
    date.format(DateTimeFormatter.ofPattern("d MMM", Locale.forLanguageTag("id-ID")))

internal fun formatDateLong(date: LocalDate): String =
    date.format(DateTimeFormatter.ofPattern("EEEE, d MMMM yyyy", Locale.forLanguageTag("id-ID")))

private fun monthName(date: LocalDate): String =
    date.format(DateTimeFormatter.ofPattern("MMMM yyyy", Locale.forLanguageTag("id-ID")))

@Composable
internal fun TabScaffold(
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
            Spacer(Modifier.height(ShuuchuuSpacing.sm))
        }
    }
}
