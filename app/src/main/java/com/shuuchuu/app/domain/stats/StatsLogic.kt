package com.shuuchuu.app.domain.stats

import com.shuuchuu.app.domain.model.Preset
import com.shuuchuu.app.domain.oslogic.AppRuleFlags
import java.time.LocalDate
import java.time.temporal.ChronoUnit
import kotlin.math.roundToInt

/**
 * Logic murni M4: agregasi statistik, heatmap, rasio belajar, countdown
 * season, kategori aplikasi, auto-suggest, validasi editor preset, dan
 * perhitungan durasi foreground untuk rollup. Tanpa Android supaya
 * seluruhnya teruji JVM (standing rule: logic wajib test).
 */

/** Satu baris `daily_summaries` yang sudah dipetakan ke tipe domain. */
data class DaySummary(
    val date: LocalDate,
    val focusMin: Int = 0,
    val cleanRestCount: Int = 0,
    val totalRestCount: Int = 0,
    val completedBlocks: Int = 0,
    val emergencyUnlocks: Int = 0,
    val blockedNotifTotal: Int = 0,
    val earnedExp: Long = 0L,
    val standbyScreenMs: Long = 0L,
)

/** Agregat satu rentang hari (mingguan/bulanan/tahunan). */
data class RangeAggregate(
    val days: List<DaySummary>,
    val totalFocusMin: Int,
    val totalBlocks: Int,
    val totalExp: Long,
    val activeDays: Int,
    val bestDay: DaySummary?,
) {
    /** Rata-rata fokus per hari kalender dalam rentang. */
    val averageFocusMinPerDay: Double
        get() = if (days.isEmpty()) 0.0 else totalFocusMin.toDouble() / days.size
}

object StatsLogic {

    /** Soft cap harian BR-25: banner santai di atas 240 menit fokus. */
    const val SOFT_CAP_FOCUS_MIN = 240

    /**
     * TC-DT-01: soft cap hanya memicu banner pengingat; tidak pernah
     * mengunci tombol Mulai Fokus.
     */
    fun isSoftCapReached(todayFocusMin: Int): Boolean =
        todayFocusMin >= SOFT_CAP_FOCUS_MIN

    /**
     * Level heatmap 365 hari persis Dok. 02: 0 = 0 mnt, 1 = 1–29,
     * 2 = 30–59, 3 = 60–119, 4 = ≥120.
     */
    fun heatmapLevel(focusMinutes: Int): Int = when {
        focusMinutes <= 0 -> 0
        focusMinutes < 30 -> 1
        focusMinutes < 60 -> 2
        focusMinutes < 120 -> 3
        else -> 4
    }

    /** Isi hari kosong dengan nol agar rentang selalu utuh per tanggal. */
    fun fillDays(
        summaries: List<DaySummary>,
        from: LocalDate,
        to: LocalDate,
    ): List<DaySummary> {
        require(!to.isBefore(from)) { "Rentang statistik tidak sah: $from..$to" }
        val byDate = summaries.associateBy { it.date }
        val result = ArrayList<DaySummary>()
        var cursor = from
        while (!cursor.isAfter(to)) {
            result += byDate[cursor] ?: DaySummary(date = cursor)
            cursor = cursor.plusDays(1)
        }
        return result
    }

    fun aggregate(days: List<DaySummary>): RangeAggregate = RangeAggregate(
        days = days,
        totalFocusMin = days.sumOf { it.focusMin },
        totalBlocks = days.sumOf { it.completedBlocks },
        totalExp = days.sumOf { it.earnedExp },
        activeDays = days.count { it.focusMin > 0 || it.completedBlocks > 0 },
        bestDay = days.maxByOrNull { it.focusMin }?.takeIf { it.focusMin > 0 },
    )

    /** 7 hari terakhir termasuk hari ini (tab Mingguan). */
    fun lastSevenDays(summaries: List<DaySummary>, today: LocalDate): RangeAggregate =
        aggregate(fillDays(summaries, today.minusDays(6), today))

    /** Bulan kalender berjalan dari tanggal 1 sampai hari ini (tab Bulanan). */
    fun currentMonth(summaries: List<DaySummary>, today: LocalDate): RangeAggregate =
        aggregate(fillDays(summaries, today.withDayOfMonth(1), today))

    /** 365 hari terakhir termasuk hari ini (heatmap Tahunan). */
    fun last365Days(summaries: List<DaySummary>, today: LocalDate): List<DaySummary> =
        fillDays(summaries, today.minusDays(364), today)

    /**
     * Rasio belajar vs screen time STANDBY dalam persen belajar (0–100).
     * Null bila belum ada data sama sekali — UI menampilkan empty state
     * jujur, bukan 0% karangan.
     */
    fun learningRatioPct(focusMin: Int, standbyScreenMs: Long): Int? {
        val focusMs = focusMin.coerceAtLeast(0) * 60_000L
        val screenMs = standbyScreenMs.coerceAtLeast(0L)
        val total = focusMs + screenMs
        if (total <= 0L) return null
        return (focusMs * 100.0 / total).roundToInt().coerceIn(0, 100)
    }

    data class SeasonCountdown(
        val daysElapsed: Long,
        val daysRemaining: Long,
        val endDate: LocalDate,
    )

    /** Countdown season 90 hari (BR-23); sisa tidak pernah negatif. */
    fun seasonCountdown(seasonStart: LocalDate, today: LocalDate): SeasonCountdown {
        val elapsed = ChronoUnit.DAYS.between(seasonStart, today).coerceAtLeast(0L)
        return SeasonCountdown(
            daysElapsed = elapsed,
            daysRemaining = (SEASON_LENGTH_DAYS - elapsed).coerceAtLeast(0L),
            endDate = seasonStart.plusDays(SEASON_LENGTH_DAYS),
        )
    }

    const val SEASON_LENGTH_DAYS = 90L
}

/** Kategori satu aplikasi di APP LIST (3 filter Dok. 05 + netral). */
enum class AppCategory(val label: String) {
    BLOCKED("Diblokir"),
    NOTIF_MUTED("Notifikasi ditahan"),
    ALWAYS_ALLOWED("Pengecualian"),
    NONE("Netral"),
}

object AppListLogic {

    /**
     * Kategori efektif dari flag tersimpan. Pengecualian menang atas
     * blokir/mute agar whitelist sistem tidak pernah ikut tertahan.
     */
    fun categoryOf(flags: AppRuleFlags?): AppCategory = when {
        flags == null -> AppCategory.NONE
        flags.alwaysAllowed -> AppCategory.ALWAYS_ALLOWED
        flags.blockedInFocus -> AppCategory.BLOCKED
        flags.notifMuted -> AppCategory.NOTIF_MUTED
        else -> AppCategory.NONE
    }

    /** Flag eksklusif untuk satu kategori pilihan user. */
    fun flagsFor(category: AppCategory): AppRuleFlags = AppRuleFlags(
        blockedInFocus = category == AppCategory.BLOCKED,
        notifMuted = category == AppCategory.NOTIF_MUTED,
        alwaysAllowed = category == AppCategory.ALWAYS_ALLOWED,
    )

    /** Filter daftar paket berdasarkan kategori; null = semua. */
    fun <T> filterByCategory(
        items: List<T>,
        packageOf: (T) -> String,
        rules: Map<String, AppRuleFlags>,
        filter: AppCategory?,
    ): List<T> = if (filter == null) {
        items
    } else {
        items.filter { categoryOf(rules[packageOf(it)]) == filter }
    }

    data class UsageTotal(
        val packageName: String,
        val appLabel: String,
        val foregroundMs: Long,
    )

    /**
     * Auto-suggest blokir dari pemakaian 7 hari teratas: buang yang
     * sudah diblokir / pengecualian mutlak, urut terlama, maks [limit].
     */
    fun autoSuggestBlock(
        topUsage: List<UsageTotal>,
        rules: Map<String, AppRuleFlags>,
        absoluteWhitelist: Set<String>,
        limit: Int = 7,
        excludedPackages: Set<String> = emptySet(),
    ): List<UsageTotal> = topUsage
        .filter { it.foregroundMs > 0 }
        .filter { it.packageName !in absoluteWhitelist }
        // Launcher/home, SystemUI, dan Shuuchuu sendiri tidak masuk akal
        // disarankan untuk diblokir.
        .filter { it.packageName !in excludedPackages }
        .filter {
            val category = categoryOf(rules[it.packageName])
            category != AppCategory.BLOCKED && category != AppCategory.ALWAYS_ALLOWED
        }
        .sortedByDescending { it.foregroundMs }
        .take(limit)

    /**
     * Saran impor Focus Mode OS: aplikasi ber-FLAG_SUSPENDED yang belum
     * diblokir dan bukan pengecualian mutlak.
     */
    fun <T> suspendedSuggestions(
        apps: List<T>,
        packageOf: (T) -> String,
        isSuspended: (T) -> Boolean,
        rules: Map<String, AppRuleFlags>,
        absoluteWhitelist: Set<String>,
    ): List<T> = apps.filter { app ->
        val pkg = packageOf(app)
        isSuspended(app) && pkg !in absoluteWhitelist &&
            categoryOf(rules[pkg]) != AppCategory.BLOCKED &&
            categoryOf(rules[pkg]) != AppCategory.ALWAYS_ALLOWED
    }
}

object PresetEditorLogic {

    /**
     * Validasi draft editor preset: batas BR-06 dari [Preset] plus nama
     * unik (case-insensitive) terhadap preset lain. [editingId] 0 berarti
     * preset baru.
     */
    fun validateDraft(
        draft: Preset,
        existing: List<Preset>,
        editingId: Long,
    ): List<String> = buildList {
        addAll(draft.validationErrors())
        val nameTaken = existing.any { preset ->
            preset.id != editingId &&
                preset.name.equals(draft.name.trim(), ignoreCase = true)
        }
        if (draft.name.isNotBlank() && nameTaken) {
            add("Nama preset \"${draft.name.trim()}\" sudah dipakai")
        }
    }
}

/** Satu entri pemakaian aplikasi satu hari untuk rollup. */
data class UsageEntry(
    val packageName: String,
    val appLabel: String,
    val foregroundMs: Long,
)

object RollupLogic {

    /**
     * Bersihkan entri rollup sebelum disimpan: buang paket sendiri dan
     * durasi nol/negatif, gabungkan duplikat per paket, urut terlama.
     * Hasil deterministik membuat rollup idempotent per hari.
     */
    fun sanitize(entries: List<UsageEntry>, ownPackage: String): List<UsageEntry> =
        entries
            .filter { it.packageName.isNotBlank() && it.packageName != ownPackage }
            .filter { it.foregroundMs > 0 }
            .groupBy { it.packageName }
            .map { (pkg, group) ->
                UsageEntry(
                    packageName = pkg,
                    appLabel = group.first().appLabel.ifBlank { pkg },
                    foregroundMs = group.sumOf { it.foregroundMs },
                )
            }
            .sortedByDescending { it.foregroundMs }

    enum class ForegroundEventType { RESUMED, PAUSED }

    data class ForegroundEvent(
        val packageName: String,
        val type: ForegroundEventType,
        val timestampMs: Long,
    )

    /**
     * Hitung durasi foreground per paket dari pasangan event
     * RESUMED/PAUSED dalam jendela [windowStartMs, windowEndMs].
     * Event di luar jendela dijepit; aplikasi yang masih foreground di
     * akhir jendela dihitung sampai akhir jendela. Label diambil dari
     * [labelOf] (fallback nama paket).
     */
    fun foregroundDurations(
        events: List<ForegroundEvent>,
        windowStartMs: Long,
        windowEndMs: Long,
        labelOf: (String) -> String,
    ): List<UsageEntry> {
        require(windowEndMs > windowStartMs) { "Jendela rollup tidak sah" }
        val openSince = HashMap<String, Long>()
        val totals = HashMap<String, Long>()
        for (event in events.sortedBy { it.timestampMs }) {
            val at = event.timestampMs.coerceIn(windowStartMs, windowEndMs)
            when (event.type) {
                ForegroundEventType.RESUMED ->
                    if (!openSince.containsKey(event.packageName)) {
                        openSince[event.packageName] = at
                    }
                ForegroundEventType.PAUSED -> {
                    val since = openSince.remove(event.packageName)
                    if (since != null && at > since) {
                        totals[event.packageName] =
                            (totals[event.packageName] ?: 0L) + (at - since)
                    }
                }
            }
        }
        for ((pkg, since) in openSince) {
            if (windowEndMs > since) {
                totals[pkg] = (totals[pkg] ?: 0L) + (windowEndMs - since)
            }
        }
        return totals
            .filterValues { it > 0 }
            .map { (pkg, ms) -> UsageEntry(pkg, labelOf(pkg), ms) }
            .sortedByDescending { it.foregroundMs }
    }

    /**
     * Hari yang perlu di-rollup: dari sehari setelah [lastRollupDate]
     * sampai kemarin, dibatasi [maxDays] hari terakhir (retensi
     * UsageEvents OS ±7–14 hari). Kosong bila sudah mutakhir.
     */
    fun pendingRollupDays(
        lastRollupDate: LocalDate?,
        today: LocalDate,
        maxDays: Int = 14,
    ): List<LocalDate> {
        val yesterday = today.minusDays(1)
        val start = if (lastRollupDate == null) {
            yesterday
        } else {
            lastRollupDate.plusDays(1)
        }
        if (start.isAfter(yesterday)) return emptyList()
        val earliest = yesterday.minusDays((maxDays - 1).toLong())
        val effectiveStart = if (start.isBefore(earliest)) earliest else start
        val result = ArrayList<LocalDate>()
        var cursor = effectiveStart
        while (!cursor.isAfter(yesterday)) {
            result += cursor
            cursor = cursor.plusDays(1)
        }
        return result
    }
}
