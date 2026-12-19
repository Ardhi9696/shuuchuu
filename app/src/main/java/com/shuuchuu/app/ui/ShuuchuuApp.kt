package com.shuuchuu.app.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import com.shuuchuu.app.core.designsystem.ShuuchuuSpacing
import com.shuuchuu.app.domain.model.ShuuchuuMode
import com.shuuchuu.app.ui.active.ActiveSessionScreen
import com.shuuchuu.app.ui.home.StandbyHomeScreen
import com.shuuchuu.app.domain.format.formatThousands
import com.shuuchuu.app.ui.components.ShuuchuuSwitch
import com.shuuchuu.app.ui.home.cycleSummary
import com.shuuchuu.app.ui.home.presetBaseExp
import com.shuuchuu.app.ui.lock.LockOverlayScreen
import com.shuuchuu.app.ui.onboarding.OnboardingScreen
import com.shuuchuu.app.ui.standby.RankTab
import com.shuuchuu.app.ui.standby.RulesTab
import com.shuuchuu.app.ui.standby.StatsTab
import android.util.Log
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import com.shuuchuu.app.core.permission.PermissionIntents
import com.shuuchuu.app.core.designsystem.shuuchuu
import com.shuuchuu.app.domain.oslogic.StartGateBlocker
import com.shuuchuu.app.ui.permissions.PermissionDisclosureDialog

/**
 * Root UI M2 dengan navigasi state-based (tanpa library navigasi):
 * bottom nav 4 tab hanya hidup saat STANDBY dan di-unmount total saat
 * sesi aktif, persis kontrak UX. Layar aktif dipilih dari mode sesi.
 */
@Composable
fun ShuuchuuApp(viewModel: ShuuchuuViewModel) {
    val state by viewModel.uiState.collectAsState()

    Box(modifier = Modifier.fillMaxSize()) {
        when {
            state.loading -> Surface(
                modifier = Modifier.fillMaxSize(),
                color = MaterialTheme.colorScheme.background,
            ) {
                Box(contentAlignment = Alignment.Center) {
                    CircularProgressIndicator(
                        modifier = Modifier.semantics {
                            contentDescription = "Memuat Shuuchuu"
                        },
                    )
                }
            }

            !state.onboardingCompleted && state.active == null ->
                OnboardingScreen(
                    theme = state.preferences.themeMode,
                    onThemeChange = viewModel::setThemeMode,
                    initialTargetMin = state.preferences.dailyFocusTargetMin,
                    permissionStatus = state.permissionStatus,
                    onRequestPermission = viewModel::requestPermission,
                    onFinish = viewModel::completeOnboarding,
                )

            state.active != null -> {
                val snapshot = state.active!!
                when (snapshot.state.mode) {
                    ShuuchuuMode.FOCUS, ShuuchuuMode.REWARD ->
                        ActiveSessionScreen(
                            snapshot = snapshot,
                            onFinishEarly = viewModel::finishEarly,
                            onChooseOvertime = viewModel::chooseOvertime,
                            onChooseRest = viewModel::chooseRest,
                            onConfirmTransition = viewModel::confirmTransition,
                        )
                    ShuuchuuMode.OFFLINE_REST, ShuuchuuMode.COOLDOWN,
                    ShuuchuuMode.PREPARE_SLEEP,
                    -> LockOverlayScreen(
                        snapshot = snapshot,
                        wakeHour = state.preferences.wakeHour,
                        wakeMinute = state.preferences.wakeMinute,
                        onEmergencyExit = viewModel::emergencyExit,
                        onConfirmTransition = viewModel::confirmTransition,
                        flipRequired = state.preferences.flipRequiredEnabled,
                    )
                    ShuuchuuMode.STANDBY -> StandbyScaffold(state, viewModel)
                }
            }

            else -> StandbyScaffold(state, viewModel)
        }

        // Banner anti-guilt / pesan kesalahan, selalu bisa ditutup.
        state.banner?.let { banner ->
            if (state.active == null) {
                Surface(
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .safeDrawingPadding()
                        .padding(ShuuchuuSpacing.lg),
                    shape = MaterialTheme.shapes.large,
                    color = MaterialTheme.colorScheme.surfaceVariant,
                    contentColor = MaterialTheme.colorScheme.onSurfaceVariant,
                    tonalElevation = 2.dp,
                ) {
                    Row(
                        modifier = Modifier.padding(ShuuchuuSpacing.lg),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement =
                            Arrangement.spacedBy(ShuuchuuSpacing.md),
                    ) {
                        Text(
                            text = banner,
                            style = MaterialTheme.typography.bodyMedium,
                            modifier = Modifier.weight(1f),
                        )
                        TextButton(onClick = viewModel::dismissBanner) {
                            Text("Mengerti")
                        }
                    }
                }
            }
        }
    }

    if (state.showPreCommitment) {
        PreCommitmentDialog(state = state, viewModel = viewModel)
    }

    // Prominent disclosure wajib sebelum layar OS / dialog runtime.
    state.pendingDisclosure?.let { kind ->
        val context = LocalContext.current
        val runtimeLauncher = rememberLauncherForActivityResult(
            ActivityResultContracts.RequestPermission(),
        ) { viewModel.refreshPermissions() }
        PermissionDisclosureDialog(
            kind = kind,
            onConfirm = {
                viewModel.dismissDisclosure()
                val runtime = PermissionIntents.runtimePermission(kind)
                val settings = PermissionIntents.settingsIntent(context, kind)
                runCatching {
                    when {
                        runtime != null -> runtimeLauncher.launch(runtime)
                        settings != null -> context.startActivity(settings)
                        else -> viewModel.refreshPermissions()
                    }
                }.onFailure { error ->
                    Log.e("ShuuchuuApp", "Membuka pengaturan izin gagal", error)
                }
            },
            onDismiss = viewModel::dismissDisclosure,
        )
    }

    // Prompt intersep Prepare Sleep saat FOCUS aktif (BR-04).
    if (state.sleepPromptDeadlineEpochMs != null &&
        state.active?.state?.mode == ShuuchuuMode.FOCUS
    ) {
        AlertDialog(
            onDismissRequest = { /* wajib memilih; timeout 1 menit */ },
            title = { Text("Jam tidur sudah dekat") },
            text = {
                Text(
                    "Sesi fokus dapat segera diakhiri atau ditunda " +
                        "sejenak satu kali malam ini. Tanpa pilihan, " +
                        "kunci tidur mulai dalam 1 menit.",
                )
            },
            confirmButton = {
                Button(onClick = viewModel::sleepNowFromPrompt) {
                    Text("Tutup sesi & masuk jam tidur")
                }
            },
            dismissButton = {
                TextButton(onClick = viewModel::snoozeFromPrompt) {
                    Text("Snooze 10 menit (1× malam ini)")
                }
            },
        )
    }

    state.blockResult?.let { result ->
        AlertDialog(
            onDismissRequest = viewModel::dismissBlockResult,
            title = {
                Text(
                    when {
                        result.prepareSleep && result.completed ->
                            "Malam bersih selesai"
                        result.completed -> "Blok selesai"
                        result.emergencyExit -> "Kunci dibuka"
                        result.cancelledEarly -> "Sesi dibatalkan"
                        else -> "Blok berakhir"
                    },
                )
            },
            text = {
                Column(
                    verticalArrangement =
                        Arrangement.spacedBy(ShuuchuuSpacing.sm),
                ) {
                    Text(
                        text = "${result.presetName} · +${formatThousands(result.expEarned)} EXP",
                        style = MaterialTheme.typography.titleMedium,
                    )
                    if (result.focusMinutes > 0) {
                        Text("Fokus bersih: ${result.focusMinutes} menit")
                    }
                    if (result.streakBonusPct > 0) {
                        Text("Bonus streak terkumpul: +${result.streakBonusPct}%")
                    }
                    if (result.streakDays > 0) {
                        Text("Streak: ${result.streakDays} hari beruntun")
                    }
                    Text(
                        text = "Target hari ini: ${state.todayFocusMin} / " +
                            "${state.preferences.dailyFocusTargetMin} menit",
                    )
                }
            },
            confirmButton = {
                Button(onClick = viewModel::dismissBlockResult) {
                    Text("Kembali ke Beranda")
                }
            },
        )
    }
}

@Composable
private fun StandbyScaffold(state: ShuuchuuUiState, viewModel: ShuuchuuViewModel) {
    Scaffold(
        bottomBar = {
            NavigationBar {
                StandbyTab.entries.forEach { tab ->
                    val (glyph, label) = when (tab) {
                        StandbyTab.BERANDA -> "⌂" to "Beranda"
                        StandbyTab.STATISTIK -> "▦" to "Statistik"
                        StandbyTab.RANK -> "★" to "Rank"
                        StandbyTab.ATURAN -> "⚙" to "Aturan"
                    }
                    NavigationBarItem(
                        selected = state.tab == tab,
                        onClick = { viewModel.selectTab(tab) },
                        icon = {
                            Text(
                                text = glyph,
                                fontSize = 20.sp,
                                modifier = Modifier.semantics {
                                    contentDescription = "Tab $label"
                                },
                            )
                        },
                        label = { Text(label) },
                        colors = NavigationBarItemDefaults.colors(
                            selectedIconColor =
                                MaterialTheme.colorScheme.onPrimaryContainer,
                            selectedTextColor =
                                MaterialTheme.colorScheme.onBackground,
                            indicatorColor =
                                MaterialTheme.colorScheme.primaryContainer,
                            unselectedIconColor =
                                MaterialTheme.colorScheme.onSurfaceVariant,
                            unselectedTextColor =
                                MaterialTheme.colorScheme.onSurfaceVariant,
                        ),
                    )
                }
            }
        },
    ) { padding ->
        Box(modifier = Modifier.padding(padding)) {
            when (state.tab) {
                StandbyTab.BERANDA -> StandbyHomeScreen(
                    state = state,
                    onSelectPreset = viewModel::selectPreset,
                    onStart = viewModel::requestStart,
                    onStartPrepareSleep = viewModel::startPrepareSleep,
                    onDismissBasicModeBanner =
                        viewModel::dismissBasicModeBanner,
                    onOpenPermissions = {
                        viewModel.openRulesSection(RulesSection.IZIN)
                    },
                    onOpenAccount = {
                        viewModel.openRulesSection(RulesSection.AKUN)
                    },
                )
                StandbyTab.STATISTIK -> StatsTab(
                    state = state,
                    onOpenPermissions = {
                        viewModel.openRulesSection(RulesSection.IZIN)
                    },
                    onStartFirstSession = {
                        viewModel.selectTab(StandbyTab.BERANDA)
                    },
                )
                StandbyTab.RANK -> RankTab(state)
                StandbyTab.ATURAN -> RulesTab(
                    state = state,
                    onSectionChange = viewModel::setRulesSection,
                    onThemeMode = viewModel::setThemeMode,
                    onFocusModeGate = viewModel::setFocusModeGate,
                    onFlipPhone = viewModel::setFlipPhone,
                    onDnd = viewModel::setDnd,
                    onDynamicIsland = viewModel::setDynamicIsland,
                    onFlipRequired = viewModel::setFlipRequired,
                    onRequestPermission = viewModel::requestPermission,
                    onSleepScheduleEnabled = viewModel::setSleepScheduleEnabled,
                    onUpdateSleepSchedule = viewModel::updateSleepSchedule,
                    onSetAppCategory = viewModel::setAppCategory,
                    onImportSuspended = viewModel::importSuspendedAsBlocked,
                    onSavePreset = viewModel::savePreset,
                    onDeletePreset = viewModel::deletePreset,
                    onSaveProfile = viewModel::saveProfile,
                    onSetProfilePhoto = viewModel::setProfilePhoto,
                    onRemoveProfilePhoto = viewModel::removeProfilePhoto,
                    onWipeAllData = viewModel::wipeAllData,
                )
            }
        }
    }
}

@Composable
private fun PreCommitmentDialog(
    state: ShuuchuuUiState,
    viewModel: ShuuchuuViewModel,
) {
    val preset = state.selectedPreset ?: return
    val prefs = state.preferences
    AlertDialog(
        onDismissRequest = viewModel::dismissPreCommitment,
        title = { Text("Siap mulai Preset ${preset.name}?") },
        text = {
            Column(
                verticalArrangement = Arrangement.spacedBy(ShuuchuuSpacing.sm),
            ) {
                Text(
                    text = "Total durasi: ${preset.totalBlockMinutes} menit " +
                        "(${preset.cyclesPerBlock} siklus) · " +
                        "+${formatThousands(presetBaseExp(preset))} EXP dasar",
                    style = MaterialTheme.typography.bodyMedium,
                )
                Text(
                    text = cycleSummary(preset),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Text(
                    text = "Urutan wajib: jeda No HP tidak bisa dilompati, " +
                        "reward tidak bisa diperpanjang. Telepon masuk dan " +
                        "alarm tetap selalu bisa diakses.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                PreCommitmentToggle(
                    label = "Kunci via Focus Mode Gate OS",
                    checked = prefs.focusModeGateEnabled,
                    onCheckedChange = viewModel::setFocusModeGate,
                )
                PreCommitmentToggle(
                    label = "Wajib Flip Phone saat istirahat",
                    checked = prefs.flipPhoneEnabled,
                    onCheckedChange = viewModel::setFlipPhone,
                )
                PreCommitmentToggle(
                    label = "Senyapkan DND otomatis",
                    checked = prefs.dndEnabled,
                    onCheckedChange = viewModel::setDnd,
                )
                StartGateSection(state = state)
            }
        },
        confirmButton = {
            Button(
                onClick = viewModel::confirmStart,
                enabled = state.startGate.canStart,
            ) {
                Text(
                    if (state.startGate.canStart) {
                        "Mulai Sekarang"
                    } else {
                        "Aktifkan gerbang dulu"
                    },
                )
            }
        },
        dismissButton = {
            TextButton(onClick = viewModel::dismissPreCommitment) {
                Text("Batal")
            }
        },
    )
}

@Composable
private fun PreCommitmentToggle(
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

/**
 * Status gerbang keras di dialog pre-commitment: tiap toggle aktif
 * menunjukkan Aktif ✓ atau tombol membuka pengaturan OS-nya. Sesi hanya
 * bisa mulai setelah semua gerbang terpenuhi; mematikan toggle adalah
 * jalan keluar sadar user.
 */
@Composable
private fun StartGateSection(state: ShuuchuuUiState) {
    val gate = state.startGate
    val context = LocalContext.current
    if (gate.focusRequired) {
        when {
            gate.focusActive -> GateStatusRow(
                text = "✓ Focus Mode OS aktif",
                ok = true,
            )
            !gate.focusSupported -> GateStatusRow(
                text = "Focus Mode OS tidak terdeteksi di perangkat ini. " +
                    "Matikan toggle gerbang di atas untuk mulai tanpa " +
                    "Focus Mode.",
                ok = false,
            )
            else -> {
                GateStatusRow(
                    text = "Focus Mode OS belum aktif. Nyalakan dulu, " +
                        "lalu kembali ke Shuuchuu.",
                    ok = false,
                )
                Button(
                    onClick = {
                        openFirstResolvable(
                            context,
                            PermissionIntents.focusModeSettingsIntents(context),
                            "Focus Mode",
                        )
                    },
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text("Buka Focus Mode OS")
                }
            }
        }
    }
    if (gate.dndRequired) {
        if (gate.dndAccessGranted) {
            GateStatusRow(
                text = "✓ DND siap — Shuuchuu menyalakannya saat sesi mulai",
                ok = true,
            )
        } else {
            GateStatusRow(
                text = "Akses Jangan Ganggu belum diberikan. Beri akses " +
                    "agar DND bisa menyala saat sesi mulai.",
                ok = false,
            )
            Button(
                onClick = {
                    openFirstResolvable(
                        context,
                        PermissionIntents.dndSettingsIntents(),
                        "DND",
                    )
                },
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text("Buka Pengaturan DND")
            }
        }
    }
    if (gate.blockers.isNotEmpty() &&
        StartGateBlocker.FOCUS_UNSUPPORTED !in gate.blockers
    ) {
        Text(
            text = "Sesi belum bisa mulai sampai gerbang di atas aktif. " +
                "Atau matikan toggle-nya bila memang tidak ingin memakai " +
                "gerbang OS.",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun GateStatusRow(text: String, ok: Boolean) {
    Text(
        text = text,
        style = MaterialTheme.typography.bodyMedium,
        color = if (ok) {
            MaterialTheme.shuuchuu.success
        } else {
            MaterialTheme.colorScheme.error
        },
    )
}

/** Coba intent berurutan; yang resolve pertama dibuka, sisanya fallback. */
private fun openFirstResolvable(
    context: android.content.Context,
    intents: List<android.content.Intent>,
    label: String,
) {
    for (intent in intents) {
        val resolvable = runCatching {
            context.packageManager.resolveActivity(intent, 0) != null
        }.onFailure { error ->
            Log.w("ShuuchuuApp", "Resolve intent $label gagal", error)
        }.getOrDefault(false)
        if (!resolvable) continue
        val opened = runCatching { context.startActivity(intent) }
            .onFailure { error ->
                Log.w("ShuuchuuApp", "Membuka pengaturan $label gagal", error)
            }
            .isSuccess
        if (opened) return
    }
    Log.w("ShuuchuuApp", "Tidak ada intent pengaturan $label yang resolve")
}
