package com.shuuchuu.app.data.repository

import com.shuuchuu.app.data.db.ShuuchuuDatabase
import com.shuuchuu.app.domain.model.Preset
import com.shuuchuu.app.domain.oslogic.AppRuleFlags
import com.shuuchuu.app.domain.stats.AppCategory
import com.shuuchuu.app.domain.stats.AppListLogic
import com.shuuchuu.app.domain.stats.DaySummary
import com.shuuchuu.app.domain.stats.PresetEditorLogic
import com.shuuchuu.app.domain.stats.RollupLogic
import com.shuuchuu.app.domain.stats.UsageEntry
import java.time.LocalDate
import javax.inject.Inject
import javax.inject.Singleton

/** Satu baris linimasa sesi untuk tab Statistik Harian. */
data class SessionLogEntry(
    val blockId: String,
    val presetId: Long?,
    val cycleIndex: Int,
    val mode: String,
    val plannedSec: Long,
    val actualSec: Long,
    val overtimeSec: Long,
    val wasClean: Boolean,
    val isEmergencyExit: Boolean,
    val blockedNotifCount: Long,
    val earnedExp: Long,
    val startedAtMs: Long,
    val endedAtMs: Long,
)

/** Satu arsip season untuk tab Rank. */
data class SeasonArchiveEntry(
    val seasonId: Long,
    val title: String,
    val startDate: String,
    val endDate: String,
    val totalExp: Long,
    val peakRank: String,
)

/**
 * Akses data M4: statistik harian/tahunan, top aplikasi, aturan
 * aplikasi, CRUD preset editor, arsip season, dan penerapan rollup
 * screen time. Semua angka berasal dari DB nyata; tidak ada data
 * karangan. Metode blocking — panggil dari dispatcher IO.
 */
@Singleton
class StatsRepository @Inject constructor(
    private val database: ShuuchuuDatabase,
) {
    private val queries get() = database.shuuchuuDatabaseQueries

    fun summariesBetween(from: LocalDate, to: LocalDate): List<DaySummary> =
        queries.getDailySummariesBetween(from.toString(), to.toString())
            .executeAsList()
            .map { row ->
                DaySummary(
                    date = LocalDate.parse(row.local_date),
                    focusMin = row.focus_min.toInt(),
                    cleanRestCount = row.clean_rest_count.toInt(),
                    totalRestCount = row.total_rest_count.toInt(),
                    completedBlocks = row.completed_blocks.toInt(),
                    emergencyUnlocks = row.emergency_unlocks.toInt(),
                    blockedNotifTotal = row.blocked_notif_total.toInt(),
                    earnedExp = row.earned_exp,
                    standbyScreenMs = row.standby_screen_ms,
                )
            }

    fun sessionLogsOn(date: LocalDate): List<SessionLogEntry> =
        queries.getSessionLogsByDate(date.toString()).executeAsList().map { row ->
            SessionLogEntry(
                blockId = row.block_id,
                presetId = row.preset_id,
                cycleIndex = row.cycle_index.toInt(),
                mode = row.mode,
                plannedSec = row.planned_sec,
                actualSec = row.actual_sec,
                overtimeSec = row.overtime_sec,
                wasClean = row.was_clean == 1L,
                isEmergencyExit = row.is_emergency_exit == 1L,
                blockedNotifCount = row.blocked_notif_count,
                earnedExp = row.earned_exp,
                startedAtMs = row.started_at_ms,
                endedAtMs = row.ended_at_ms,
            )
        }

    fun topUsedApps(
        from: LocalDate,
        to: LocalDate,
        limit: Int = 10,
    ): List<AppListLogic.UsageTotal> =
        queries.getTopUsedAppsBetween(from.toString(), to.toString(), limit.toLong())
            .executeAsList()
            .map { row ->
                AppListLogic.UsageTotal(
                    packageName = row.package_name,
                    appLabel = row.app_label,
                    foregroundMs = row.total_foreground_ms ?: 0L,
                )
            }

    fun appUsageOn(date: LocalDate): List<UsageEntry> =
        queries.getDailyAppUsageByDate(date.toString()).executeAsList().map { row ->
            UsageEntry(row.package_name, row.app_label, row.foreground_ms)
        }

    fun appRules(): Map<String, AppRuleFlags> =
        queries.getAppRules().executeAsList().associate { row ->
            row.package_name to AppRuleFlags(
                blockedInFocus = row.is_blocked_in_focus == 1L,
                notifMuted = row.is_notif_muted == 1L,
                alwaysAllowed = row.is_always_allowed == 1L,
            )
        }

    /** Simpan kategori eksklusif satu aplikasi dari APP LIST. */
    fun setAppCategory(packageName: String, category: AppCategory, nowMs: Long) {
        val flags = AppListLogic.flagsFor(category)
        queries.upsertAppRule(
            packageName = packageName,
            isBlockedInFocus = if (flags.blockedInFocus) 1L else 0L,
            isNotifMuted = if (flags.notifMuted) 1L else 0L,
            isAlwaysAllowed = if (flags.alwaysAllowed) 1L else 0L,
            updatedAtMs = nowMs,
        )
    }

    fun seasonArchives(): List<SeasonArchiveEntry> =
        queries.getSeasonArchives().executeAsList().map { row ->
            SeasonArchiveEntry(
                seasonId = row.season_id,
                title = row.title,
                startDate = row.start_date,
                endDate = row.end_date,
                totalExp = row.total_exp,
                peakRank = row.peak_rank,
            )
        }

    // -- Editor preset ---------------------------------------------------

    fun allPresets(): List<Preset> =
        queries.getAllPresets().executeAsList().map { row ->
            Preset(
                id = row.id,
                name = row.name,
                focusMin = row.focus_min.toInt(),
                restMin = row.rest_min.toInt(),
                rewardMin = row.reward_min.toInt(),
                cooldownMin = row.cooldown_min.toInt(),
                cyclesPerBlock = row.cycles_per_block.toInt(),
                isBuiltIn = row.is_built_in == 1L,
                sortOrder = row.sort_order.toInt(),
            )
        }

    /**
     * Simpan draft preset (baru bila [Preset.id] 0, ubah bila ada).
     * Mengembalikan preset tersimpan. Melempar [IllegalArgumentException]
     * berisi seluruh pelanggaran BR-06/nama unik.
     */
    fun savePreset(draft: Preset): Preset {
        val existing = allPresets()
        val errors = PresetEditorLogic.validateDraft(draft, existing, draft.id)
        require(errors.isEmpty()) { errors.joinToString(separator = "; ") }
        val trimmed = draft.copy(name = draft.name.trim())
        return if (trimmed.id == 0L) {
            val sortOrder = (existing.maxOfOrNull { it.sortOrder } ?: 0) + 1
            queries.insertPreset(
                name = trimmed.name,
                focusMin = trimmed.focusMin.toLong(),
                restMin = trimmed.restMin.toLong(),
                rewardMin = trimmed.rewardMin.toLong(),
                cooldownMin = trimmed.cooldownMin.toLong(),
                cyclesPerBlock = trimmed.cyclesPerBlock.toLong(),
                isBuiltIn = 0L,
                sortOrder = sortOrder.toLong(),
            )
            val row = queries.getPresetByName(trimmed.name).executeAsOne()
            trimmed.copy(id = row.id, sortOrder = sortOrder, isBuiltIn = false)
        } else {
            val current = existing.firstOrNull { it.id == trimmed.id }
                ?: throw IllegalArgumentException("Preset tidak ditemukan")
            queries.updatePreset(
                name = trimmed.name,
                focusMin = trimmed.focusMin.toLong(),
                restMin = trimmed.restMin.toLong(),
                rewardMin = trimmed.rewardMin.toLong(),
                cooldownMin = trimmed.cooldownMin.toLong(),
                cyclesPerBlock = trimmed.cyclesPerBlock.toLong(),
                sortOrder = current.sortOrder.toLong(),
                id = trimmed.id,
            )
            trimmed.copy(sortOrder = current.sortOrder, isBuiltIn = current.isBuiltIn)
        }
    }

    /** Hapus preset kustom; preset bawaan tidak pernah terhapus. */
    fun deleteCustomPreset(presetId: Long) {
        queries.deleteCustomPreset(presetId)
    }

    // -- Rollup screen time (BR-27) ---------------------------------------

    /**
     * Terapkan rollup satu hari secara idempotent: baris hari itu
     * diganti utuh dalam satu transaksi dan `standby_screen_ms` ringkasan
     * harian diselaraskan ke total entri, tanpa mengubah kolom lain.
     * Menjalankan ulang hari yang sama menghasilkan keadaan identik.
     */
    fun applyDailyRollup(
        date: LocalDate,
        entries: List<UsageEntry>,
        nowMs: Long,
        ownPackage: String = "",
    ) {
        val clean = RollupLogic.sanitize(entries, ownPackage = ownPackage)
        database.transaction {
            queries.deleteDailyAppUsageByDate(date.toString())
            clean.forEach { entry ->
                queries.upsertDailyAppUsage(
                    localDate = date.toString(),
                    packageName = entry.packageName,
                    appLabel = entry.appLabel,
                    foregroundMs = entry.foregroundMs,
                    updatedAtMs = nowMs,
                )
            }
            val existing = queries.getDailySummary(date.toString()).executeAsOneOrNull()
            queries.upsertDailySummary(
                localDate = date.toString(),
                focusMin = existing?.focus_min ?: 0L,
                cleanRestCount = existing?.clean_rest_count ?: 0L,
                totalRestCount = existing?.total_rest_count ?: 0L,
                completedBlocks = existing?.completed_blocks ?: 0L,
                sleepLockClean = existing?.sleep_lock_clean ?: 0L,
                emergencyUnlocks = existing?.emergency_unlocks ?: 0L,
                blockedNotifTotal = existing?.blocked_notif_total ?: 0L,
                earnedExp = existing?.earned_exp ?: 0L,
                streakBonusPct = existing?.streak_bonus_pct ?: 0L,
                standbyScreenMs = clean.sumOf { it.foregroundMs },
            )
        }
    }
}
