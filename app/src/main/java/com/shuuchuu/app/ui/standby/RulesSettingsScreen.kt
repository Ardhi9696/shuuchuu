package com.shuuchuu.app.ui.standby

import android.util.Log
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.shuuchuu.app.core.designsystem.ShuuchuuSpacing
import com.shuuchuu.app.core.permission.PermissionIntents
import com.shuuchuu.app.domain.model.Preset
import com.shuuchuu.app.domain.model.ThemeMode
import com.shuuchuu.app.domain.oslogic.PermissionKind
import com.shuuchuu.app.domain.stats.AppCategory
import com.shuuchuu.app.domain.stats.AppListLogic
import com.shuuchuu.app.platform.detector.InstalledApp
import com.shuuchuu.app.ui.ShuuchuuUiState
import com.shuuchuu.app.core.designsystem.shuuchuu
import com.shuuchuu.app.domain.format.formatThousands
import com.shuuchuu.app.ui.components.ChoiceChips
import com.shuuchuu.app.ui.components.ShuuchuuSwitch
import com.shuuchuu.app.ui.components.shuuchuuChipColors
import com.shuuchuu.app.ui.components.ShuuchuuCard
import com.shuuchuu.app.ui.home.cycleSummary
import com.shuuchuu.app.ui.home.presetBaseExp
import com.shuuchuu.app.ui.permissions.PermissionStatusRow
import com.shuuchuu.app.ui.permissions.RestrictedSettingsHint

/**
 * Tab Aturan & Pengaturan M4: APP LIST 3 filter + auto-suggest +
 * impor Focus Mode, editor preset BR-06, penguncian/sensor, jadwal
 * Prepare Sleep, tema, status izin, dan Hapus Semua Data 2 langkah.
 */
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
    onSetAppCategory: (String, AppCategory) -> Unit,
    onImportSuspended: () -> Unit,
    onSavePreset: (Preset, (String?) -> Unit) -> Unit,
    onDeletePreset: (Preset) -> Unit,
    onWipeAllData: () -> Unit,
) {
    val prefs = state.preferences
    val context = LocalContext.current
    var appFilter by remember { mutableStateOf<AppCategory?>(null) }
    var appSearch by remember { mutableStateOf("") }
    var editingPreset by remember { mutableStateOf<Preset?>(null) }
    var creatingPreset by remember { mutableStateOf(false) }
    var wipeStep by remember { mutableStateOf(0) }

    val filteredApps = remember(
        state.installedApps, state.appRules, appFilter, appSearch,
    ) {
        AppListLogic.filterByCategory(
            items = state.installedApps,
            packageOf = { it.packageName },
            rules = state.appRules,
            filter = appFilter,
        ).filter { app ->
            appSearch.isBlank() ||
                app.label.contains(appSearch, ignoreCase = true) ||
                app.packageName.contains(appSearch, ignoreCase = true)
        }
    }

    Surface(
        modifier = Modifier.fillMaxSize(),
        color = MaterialTheme.colorScheme.background,
    ) {
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .safeDrawingPadding()
                .padding(horizontal = ShuuchuuSpacing.screenGutter),
            verticalArrangement = Arrangement.spacedBy(ShuuchuuSpacing.md),
        ) {
            item {
                Spacer(Modifier.height(ShuuchuuSpacing.sm))
                Text(
                    text = "Aturan & Pengaturan",
                    style = MaterialTheme.typography.displaySmall,
                    color = MaterialTheme.colorScheme.onBackground,
                )
            }

            item {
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
            }

            item {
                AppListHeaderCard(
                    state = state,
                    filter = appFilter,
                    onFilter = { appFilter = it },
                    search = appSearch,
                    onSearch = { appSearch = it },
                    onSetAppCategory = onSetAppCategory,
                    onImportSuspended = onImportSuspended,
                )
            }

            if (state.rulesLoading && state.installedApps.isEmpty()) {
                item {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement =
                            Arrangement.spacedBy(ShuuchuuSpacing.md),
                    ) {
                        CircularProgressIndicator(Modifier.size(20.dp))
                        Text(
                            "Memuat daftar aplikasi…",
                            style = MaterialTheme.typography.bodyMedium,
                        )
                    }
                }
            } else if (filteredApps.isEmpty()) {
                item {
                    ShuuchuuCard {
                        Text(
                            text = when {
                                state.installedApps.isEmpty() ->
                                    "Daftar aplikasi launcher belum terbaca " +
                                        "di perangkat ini."
                                appSearch.isNotBlank() ->
                                    "Tidak ada aplikasi cocok dengan " +
                                        "\"$appSearch\" pada filter ini."
                                else ->
                                    "Belum ada aplikasi pada kategori ini. " +
                                        "Pilih kategori lain atau ubah " +
                                        "kategori aplikasi dari daftar Semua."
                            },
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }

            items(filteredApps, key = { it.packageName }) { app ->
                AppRuleRow(
                    app = app,
                    category = AppListLogic.categoryOf(state.appRules[app.packageName]),
                    isAbsoluteWhitelist = app.packageName in state.absoluteWhitelist,
                    onSetCategory = { category ->
                        onSetAppCategory(app.packageName, category)
                    },
                )
            }

            item {
                ShuuchuuCard {
                    Text("Preset siklus", style = MaterialTheme.typography.titleMedium)
                    Text(
                        text = "Ubah durasi preset bawaan atau buat preset " +
                            "kustom. Batas aman: belajar 10–90, No HP 3–15, " +
                            "reward 5–20, transisi 2–5 menit.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    state.presets.forEach { preset ->
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = preset.name +
                                        if (preset.isBuiltIn) "" else " (kustom)",
                                    style = MaterialTheme.typography.bodyMedium,
                                )
                                Text(
                                    text = "${cycleSummary(preset)} · " +
                                        "+${formatThousands(presetBaseExp(preset))} EXP",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                            TextButton(
                                onClick = { editingPreset = preset },
                                colors = ButtonDefaults.textButtonColors(
                                    contentColor = MaterialTheme.colorScheme.secondary,
                                ),
                                modifier = Modifier.semantics {
                                    contentDescription = "Ubah preset ${preset.name}"
                                },
                            ) {
                                Text("Ubah")
                            }
                        }
                    }
                    OutlinedButton(
                        onClick = { creatingPreset = true },
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text("+ Buat Preset Kustom Baru")
                    }
                }
            }

            item {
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
                        text = "DND butuh akses Jangan Ganggu di bawah; " +
                            "filter gangguanmu disimpan dan dipulihkan " +
                            "persis setelah sesi. Flip Phone memberi " +
                            "toleransi 10 detik sebelum bonus jeda bersih hangus.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }

            item {
                ShuuchuuCard {
                    Text(
                        "Jadwal Prepare Sleep",
                        style = MaterialTheme.typography.titleMedium,
                    )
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
                        text = "Pengingat H-15, kunci otomatis, snooze " +
                            "1× 10 menit bila sedang fokus. Prepare Sleep " +
                            "manual juga bisa dimulai dari Beranda.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }

            item {
                ShuuchuuCard {
                    Text("Status izin sistem", style = MaterialTheme.typography.titleMedium)
                    Text(
                        text = if (state.permissionStatus.coreComplete) {
                            "Penguncian lintas aplikasi aktif penuh."
                        } else {
                            "Mode terbatas: timer dasar tetap berjalan, " +
                                "penguncian lintas aplikasi menunggu izin " +
                                "inti di bawah. Setiap izin dijelaskan " +
                                "dulu sebelum layar pengaturan dibuka."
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
                    if (!state.permissionStatus.isGranted(
                            PermissionKind.USAGE_ACCESS,
                        ) ||
                        !state.permissionStatus.isGranted(
                            PermissionKind.NOTIFICATION_ACCESS,
                        )
                    ) {
                        RestrictedSettingsHint()
                    }
                    if (!state.permissionStatus.isGranted(PermissionKind.EXACT_ALARM)) {
                        Text(
                            text = "Tanpa alarm tepat waktu, jadwal " +
                                "Prepare Sleep memakai alarm perkiraan " +
                                "dan bisa bergeser beberapa menit.",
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
                                        "belakang; pengecualian baterai " +
                                        "membantu timer tetap hidup."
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
                                    contentDescription =
                                        "Buka pengaturan optimasi baterai"
                                },
                            ) {
                                Text("Periksa")
                            }
                        }
                    }
                }
            }

            item {
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    shape = MaterialTheme.shapes.large,
                    colors = CardDefaults.cardColors(
                        containerColor = MaterialTheme.colorScheme.surface,
                    ),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.error),
                ) {
                    Column(
                        modifier = Modifier.padding(ShuuchuuSpacing.cardPadding),
                        verticalArrangement = Arrangement.spacedBy(ShuuchuuSpacing.sm),
                    ) {
                        Text(
                            text = "Data & privasi",
                            style = MaterialTheme.typography.titleMedium,
                        )
                        Text(
                            text = "100% penyimpanan lokal · tanpa server · " +
                                "tanpa izin INTERNET. Notifikasi hanya " +
                                "dihitung, isinya tidak pernah dibaca. " +
                                "Rollup screen time terakhir: " +
                                prefs.lastUsageRollupDate.ifEmpty { "belum ada" } +
                                ".",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        OutlinedButton(
                            onClick = { wipeStep = 1 },
                            colors = ButtonDefaults.outlinedButtonColors(
                                contentColor = MaterialTheme.colorScheme.error,
                            ),
                            border = BorderStroke(
                                1.dp, MaterialTheme.colorScheme.error,
                            ),
                            modifier = Modifier
                                .fillMaxWidth()
                                .semantics {
                                    contentDescription =
                                        "Peringatan: hapus semua data lokal"
                                },
                        ) {
                            Text("⚠ HAPUS SEMUA DATA")
                        }
                    }
                }
                Spacer(Modifier.height(ShuuchuuSpacing.lg))
            }
        }
    }

    val editorTarget = editingPreset ?: if (creatingPreset) {
        Preset(
            name = "",
            focusMin = 25,
            restMin = 5,
            rewardMin = 10,
            cooldownMin = 2,
            cyclesPerBlock = 1,
        )
    } else {
        null
    }
    if (editorTarget != null) {
        PresetEditorDialog(
            initial = editorTarget,
            isNew = creatingPreset,
            onDismiss = {
                editingPreset = null
                creatingPreset = false
            },
            onSave = onSavePreset,
            onDelete = { preset ->
                editingPreset = null
                onDeletePreset(preset)
            },
        )
    }

    if (wipeStep == 1) {
        AlertDialog(
            onDismissRequest = { wipeStep = 0 },
            title = { Text("⚠ Hapus semua data?") },
            text = {
                Text(
                    "Seluruh riwayat sesi, statistik, heatmap, EXP, " +
                        "streak, arsip season, aturan aplikasi, preset " +
                        "kustom, dan pengaturan lokal akan dihapus dari " +
                        "perangkat ini. Service, alarm tidur, dan rollup " +
                        "terjadwal juga dibatalkan. Izin sistem tidak berubah.",
                )
            },
            confirmButton = {
                Button(onClick = { wipeStep = 2 }) { Text("Lanjut") }
            },
            dismissButton = {
                TextButton(onClick = { wipeStep = 0 }) { Text("Batal") }
            },
        )
    }
    if (wipeStep == 2) {
        AlertDialog(
            onDismissRequest = { wipeStep = 0 },
            title = { Text("⚠ Benar-benar hapus permanen?") },
            text = {
                Text(
                    "Langkah terakhir: data yang terhapus tidak bisa " +
                        "dipulihkan karena Shuuchuu tidak menyimpan " +
                        "salinan di server mana pun. Aplikasi kembali " +
                        "ke onboarding seperti baru dipasang.",
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        wipeStep = 0
                        onWipeAllData()
                    },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.error,
                        contentColor = MaterialTheme.colorScheme.onError,
                    ),
                    modifier = Modifier.semantics {
                        contentDescription =
                            "Peringatan: konfirmasi hapus permanen semua data"
                    },
                ) {
                    Text("Hapus Permanen")
                }
            },
            dismissButton = {
                TextButton(onClick = { wipeStep = 0 }) { Text("Batal") }
            },
        )
    }
}

@Composable
private fun AppListHeaderCard(
    state: ShuuchuuUiState,
    filter: AppCategory?,
    onFilter: (AppCategory?) -> Unit,
    search: String,
    onSearch: (String) -> Unit,
    onSetAppCategory: (String, AppCategory) -> Unit,
    onImportSuspended: () -> Unit,
) {
    ShuuchuuCard {
        Text("Aplikasi & notifikasi", style = MaterialTheme.typography.titleMedium)
        Text(
            text = "Diblokir: kena layar intersep saat Fokus dan kunci " +
                "saat jeda. Notifikasi ditahan: notifikasinya ditahan " +
                "selama sesi (hanya dihitung). Pengecualian: selalu bebas. " +
                "Telepon dan alarm sistem adalah pengecualian mutlak.",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )

        if (state.suggestedBlockApps.isNotEmpty()) {
            Text(
                text = "SARAN BLOKIR — PALING SERING DIAKSES 7 HARI",
                style = MaterialTheme.typography.labelSmall,
            )
            state.suggestedBlockApps.forEach { usage ->
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = usage.appLabel,
                            style = MaterialTheme.typography.bodyMedium,
                        )
                        Text(
                            text = "${formatDurationMs(usage.foregroundMs)} " +
                                "dalam 7 hari",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    TextButton(
                        onClick = {
                            onSetAppCategory(usage.packageName, AppCategory.BLOCKED)
                        },
                        modifier = Modifier.semantics {
                            contentDescription = "Blokir ${usage.appLabel}"
                        },
                    ) {
                        Text("Blokir")
                    }
                }
            }
        }

        if (state.suspendedSuggestions.isNotEmpty()) {
            Text(
                text = "${state.suspendedSuggestions.size} aplikasi sedang " +
                    "dijeda Focus Mode OS (FLAG_SUSPENDED).",
                style = MaterialTheme.typography.bodyMedium,
            )
            OutlinedButton(
                onClick = onImportSuspended,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text("Impor dari Focus Mode OS sebagai Diblokir")
            }
        }

        OutlinedTextField(
            value = search,
            onValueChange = onSearch,
            label = { Text("Cari aplikasi") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth(),
        )
        @OptIn(ExperimentalLayoutApi::class)
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(ShuuchuuSpacing.sm),
            verticalArrangement = Arrangement.spacedBy(ShuuchuuSpacing.xs),
        ) {
            FilterChip(
                selected = filter == null,
                onClick = { onFilter(null) },
                label = { Text("Semua") },
                colors = shuuchuuChipColors(),
            )
            listOf(
                AppCategory.BLOCKED,
                AppCategory.NOTIF_MUTED,
                AppCategory.ALWAYS_ALLOWED,
            ).forEach { category ->
                FilterChip(
                    selected = filter == category,
                    onClick = { onFilter(category) },
                    label = { Text(category.label) },
                    colors = shuuchuuChipColors(),
                    modifier = Modifier.semantics {
                        contentDescription = "Filter aplikasi ${category.label}"
                    },
                )
            }
        }
    }
}

@Composable
private fun AppRuleRow(
    app: InstalledApp,
    category: AppCategory,
    isAbsoluteWhitelist: Boolean,
    onSetCategory: (AppCategory) -> Unit,
) {
    ShuuchuuCard {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(text = app.label, style = MaterialTheme.typography.bodyMedium)
                Text(
                    text = app.packageName +
                        if (app.isSuspended) " · dijeda Focus Mode" else "",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Text(
                text = if (isAbsoluteWhitelist) {
                    "Pengecualian mutlak"
                } else {
                    category.label
                },
                style = MaterialTheme.typography.labelSmall,
                color = when {
                    isAbsoluteWhitelist -> MaterialTheme.shuuchuu.success
                    category == AppCategory.BLOCKED ->
                        MaterialTheme.colorScheme.primary
                    category == AppCategory.NOTIF_MUTED ->
                        MaterialTheme.colorScheme.secondary
                    category == AppCategory.ALWAYS_ALLOWED ->
                        MaterialTheme.shuuchuu.success
                    else -> MaterialTheme.colorScheme.onSurfaceVariant
                },
            )
        }
        if (!isAbsoluteWhitelist) {
            @OptIn(ExperimentalLayoutApi::class)
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(ShuuchuuSpacing.sm),
                verticalArrangement = Arrangement.spacedBy(ShuuchuuSpacing.xs),
            ) {
                AppCategory.entries.forEach { entry ->
                    FilterChip(
                        selected = category == entry,
                        onClick = { onSetCategory(entry) },
                        label = { Text(entry.label) },
                        colors = shuuchuuChipColors(),
                        modifier = Modifier.semantics {
                            contentDescription =
                                "Setel ${app.label} sebagai ${entry.label}"
                        },
                    )
                }
            }
        }
    }
}

@Composable
private fun PresetEditorDialog(
    initial: Preset,
    isNew: Boolean,
    onDismiss: () -> Unit,
    onSave: (Preset, (String?) -> Unit) -> Unit,
    onDelete: (Preset) -> Unit,
) {
    var name by remember(initial.id, isNew) { mutableStateOf(initial.name) }
    var focusMin by remember(initial.id, isNew) { mutableStateOf(initial.focusMin) }
    var restMin by remember(initial.id, isNew) { mutableStateOf(initial.restMin) }
    var rewardMin by remember(initial.id, isNew) { mutableStateOf(initial.rewardMin) }
    var cooldownMin by remember(initial.id, isNew) {
        mutableStateOf(initial.cooldownMin)
    }
    var cycles by remember(initial.id, isNew) {
        mutableStateOf(initial.cyclesPerBlock)
    }
    var error by remember { mutableStateOf<String?>(null) }
    var saving by remember { mutableStateOf(false) }

    val draft = initial.copy(
        name = name,
        focusMin = focusMin,
        restMin = restMin,
        rewardMin = rewardMin,
        cooldownMin = cooldownMin,
        cyclesPerBlock = cycles,
    )

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(if (isNew) "Buat preset kustom" else "Ubah preset ${initial.name}")
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(ShuuchuuSpacing.sm)) {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text("Nama preset") },
                    singleLine = true,
                    enabled = !initial.isBuiltIn,
                    modifier = Modifier.fillMaxWidth(),
                )
                if (initial.isBuiltIn) {
                    Text(
                        text = "Nama preset bawaan tetap; durasinya bebas diubah.",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                DurationStepper(
                    label = "Belajar",
                    value = focusMin,
                    range = Preset.FOCUS_RANGE,
                    step = 5,
                    onChange = { focusMin = it },
                )
                DurationStepper(
                    label = "Istirahat No HP",
                    value = restMin,
                    range = Preset.REST_RANGE,
                    step = 1,
                    onChange = { restMin = it },
                )
                DurationStepper(
                    label = "Reward",
                    value = rewardMin,
                    range = Preset.REWARD_RANGE,
                    step = 1,
                    onChange = { rewardMin = it },
                )
                DurationStepper(
                    label = "Transisi",
                    value = cooldownMin,
                    range = Preset.COOLDOWN_RANGE,
                    step = 1,
                    onChange = { cooldownMin = it },
                )
                DurationStepper(
                    label = "Siklus per blok",
                    value = cycles,
                    range = 1..4,
                    step = 1,
                    unit = "×",
                    onChange = { cycles = it },
                )
                Text(
                    text = "${cycleSummary(draft)} · total " +
                        "${draft.totalBlockMinutes} menit · " +
                        "+${formatThousands(presetBaseExp(draft))} EXP dasar",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                error?.let { message ->
                    Text(
                        text = "⚠ $message",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.error,
                    )
                }
                if (!isNew && !initial.isBuiltIn) {
                    TextButton(
                        onClick = { onDelete(initial) },
                        colors = ButtonDefaults.textButtonColors(
                            contentColor = MaterialTheme.colorScheme.error,
                        ),
                    ) {
                        Text("Hapus preset kustom ini")
                    }
                }
            }
        },
        confirmButton = {
            Button(
                enabled = !saving,
                onClick = {
                    saving = true
                    error = null
                    onSave(draft) { result ->
                        saving = false
                        if (result == null) {
                            onDismiss()
                        } else {
                            error = result
                        }
                    }
                },
            ) {
                Text("Simpan")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Batal") }
        },
    )
}

@Composable
private fun DurationStepper(
    label: String,
    value: Int,
    range: IntRange,
    step: Int,
    unit: String = "mnt",
    onChange: (Int) -> Unit,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = "$label · $value $unit",
            style = MaterialTheme.typography.bodyMedium,
            modifier = Modifier.weight(1f),
        )
        OutlinedButton(
            onClick = { onChange((value - step).coerceIn(range)) },
            enabled = value > range.first,
            modifier = Modifier.semantics {
                contentDescription = "Kurangi $label"
            },
        ) {
            Text("−")
        }
        OutlinedButton(
            onClick = { onChange((value + step).coerceIn(range)) },
            enabled = value < range.last,
            modifier = Modifier.semantics {
                contentDescription = "Tambah $label"
            },
        ) {
            Text("+")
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
        ShuuchuuSwitch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            contentDescription = label,
        )
    }
}
