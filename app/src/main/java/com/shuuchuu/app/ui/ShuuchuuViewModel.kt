package com.shuuchuu.app.ui

import android.content.Context
import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.shuuchuu.app.core.designsystem.ShuuchuuHaptics
import com.shuuchuu.app.data.prefs.SessionPreferences
import com.shuuchuu.app.data.prefs.SessionPreferencesDataStore
import com.shuuchuu.app.domain.model.Preset
import com.shuuchuu.app.domain.model.ShuuchuuMode
import com.shuuchuu.app.domain.model.ThemeMode
import com.shuuchuu.app.domain.session.BlockResult
import com.shuuchuu.app.domain.session.OrchestratorOutcome
import com.shuuchuu.app.domain.session.SessionOrchestrator
import com.shuuchuu.app.domain.session.SessionSnapshot
import com.shuuchuu.app.core.permission.PermissionChecker
import com.shuuchuu.app.domain.oslogic.GateDecision
import com.shuuchuu.app.domain.oslogic.PermissionKind
import com.shuuchuu.app.domain.oslogic.PermissionStatus
import com.shuuchuu.app.platform.alarm.SleepCoordinator
import com.shuuchuu.app.platform.alarm.SleepPromptBus
import com.shuuchuu.app.platform.detector.FocusModeGateDetector
import com.shuuchuu.app.platform.service.SessionServiceController
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

enum class StandbyTab { BERANDA, STATISTIK, RANK, ATURAN }

/** State UI tunggal (UDF): semua layar membaca dari sini. */
data class ShuuchuuUiState(
    val loading: Boolean = true,
    val preferences: SessionPreferences = SessionPreferences(),
    val presets: List<Preset> = emptyList(),
    val selectedPresetId: Long = 0L,
    val tab: StandbyTab = StandbyTab.BERANDA,
    val active: SessionSnapshot? = null,
    val todayFocusMin: Int = 0,
    val todayEarnedExp: Long = 0L,
    val todayCompletedBlocks: Long = 0L,
    val showPreCommitment: Boolean = false,
    val blockResult: BlockResult? = null,
    val banner: String? = null,
    val basicModeBannerDismissed: Boolean = false,
    val seasonArchiveCount: Int = 0,
    val permissionStatus: PermissionStatus = PermissionStatus(),
    val pendingDisclosure: PermissionKind? = null,
    val gateDecision: GateDecision = GateDecision.ALLOW,
    val sleepPromptDeadlineEpochMs: Long? = null,
    val batteryOptimizationIgnored: Boolean = false,
) {
    val onboardingCompleted: Boolean get() = preferences.onboardingCompleted
    val selectedPreset: Preset?
        get() = presets.firstOrNull { it.id == selectedPresetId } ?: presets.firstOrNull()
}

@HiltViewModel
class ShuuchuuViewModel @Inject constructor(
    private val orchestrator: SessionOrchestrator,
    private val preferencesStore: SessionPreferencesDataStore,
    private val permissionChecker: PermissionChecker,
    private val focusModeGateDetector: FocusModeGateDetector,
    private val sleepCoordinator: SleepCoordinator,
    @ApplicationContext private val appContext: Context,
) : ViewModel() {

    private val haptics = ShuuchuuHaptics(appContext)
    private val _uiState = MutableStateFlow(ShuuchuuUiState())
    val uiState: StateFlow<ShuuchuuUiState> = _uiState.asStateFlow()

    init {
        viewModelScope.launch {
            runCatching {
                preferencesStore.initializeDefaults(orchestrator.today().toString())
                orchestrator.checkSeasonRollover()
                handleOutcome(orchestrator.recover())
            }.onFailure { error ->
                Log.e(TAG, "Pemulihan sesi awal gagal", error)
                _uiState.update { it.copy(banner = "Sesi sebelumnya tidak bisa dipulihkan: ${error.message}") }
            }
            refreshHomeData()
            refreshPermissions()
            if (_uiState.value.active != null) {
                SessionServiceController.start(appContext)
            }
            _uiState.update { it.copy(loading = false) }
        }
        viewModelScope.launch {
            SleepPromptBus.promptDeadlineEpochMs.collect { deadline ->
                _uiState.update { it.copy(sleepPromptDeadlineEpochMs = deadline) }
            }
        }
        viewModelScope.launch {
            preferencesStore.preferences.collect { prefs ->
                _uiState.update { it.copy(preferences = prefs) }
            }
        }
        viewModelScope.launch {
            while (true) {
                delay(TICK_MS)
                if (_uiState.value.active != null) {
                    runCatching { handleOutcome(orchestrator.tick()) }
                        .onFailure { error ->
                            Log.e(TAG, "Tick timer gagal", error)
                            _uiState.update {
                                it.copy(banner = "Timer bermasalah: ${error.message}")
                            }
                        }
                }
            }
        }
    }

    private fun refreshHomeData() {
        val presets = orchestrator.loadPresets()
        val today = orchestrator.today().toString()
        val summary = orchestrator.dailySummary(today)
        _uiState.update { state ->
            state.copy(
                presets = presets,
                selectedPresetId = state.selectedPresetId
                    .takeIf { id -> presets.any { it.id == id } }
                    ?: presets.firstOrNull()?.id ?: 0L,
                todayFocusMin = summary?.focus_min?.toInt() ?: 0,
                todayEarnedExp = summary?.earned_exp ?: 0L,
                todayCompletedBlocks = summary?.completed_blocks ?: 0L,
                seasonArchiveCount = orchestrator.seasonArchives().size,
            )
        }
    }

    private fun handleOutcome(outcome: OrchestratorOutcome) {
        when (outcome) {
            OrchestratorOutcome.Idle ->
                _uiState.update { it.copy(active = null) }
            is OrchestratorOutcome.Running -> {
                if (outcome.phaseChanged) {
                    haptics.playForMode(outcome.snapshot.state.mode)
                }
                SessionServiceController.start(appContext)
                _uiState.update { it.copy(active = outcome.snapshot) }
            }
            is OrchestratorOutcome.Finished -> {
                SessionServiceController.stop(appContext)
                val result = outcome.result
                _uiState.update {
                    it.copy(
                        active = null,
                        blockResult = result,
                        banner = when {
                            result.emergencyExit ->
                                "Kunci dibuka. 50% EXP blok berjalan disesuaikan " +
                                    "(tidak ada hukuman lain). Istirahat atau " +
                                    "selesaikan urusanmu dulu."
                            result.cancelledEarly ->
                                "Sesi dibatalkan sebelum 10 menit, tercatat " +
                                    "tanpa EXP. Tidak masalah—kamu bisa mulai " +
                                    "lagi kapan saja."
                            else -> it.banner
                        },
                    )
                }
                refreshHomeData()
            }
        }
    }

    private fun launchAction(action: suspend () -> OrchestratorOutcome) {
        viewModelScope.launch {
            runCatching { handleOutcome(action()) }
                .onFailure { error ->
                    Log.e(TAG, "Aksi sesi gagal", error)
                    _uiState.update {
                        it.copy(banner = error.message ?: "Terjadi kesalahan sesi")
                    }
                }
        }
    }

    // -- Onboarding & preferensi ----------------------------------------

    fun completeOnboarding(themeMode: ThemeMode, dailyTargetMin: Int) {
        viewModelScope.launch {
            runCatching {
                preferencesStore.setThemeMode(themeMode)
                preferencesStore.setDailyFocusTargetMin(dailyTargetMin)
                preferencesStore.setOnboardingCompleted(true)
            }.onFailure { error ->
                Log.e(TAG, "Menyimpan onboarding gagal", error)
                _uiState.update { it.copy(banner = "Gagal menyimpan pilihan: ${error.message}") }
            }
        }
    }

    fun setThemeMode(themeMode: ThemeMode) {
        viewModelScope.launch {
            runCatching { preferencesStore.setThemeMode(themeMode) }
                .onFailure { Log.e(TAG, "Mengganti tema gagal", it) }
        }
    }

    fun setFocusModeGate(enabled: Boolean) = updateToggle {
        preferencesStore.setFocusModeGateEnabled(enabled)
    }

    fun setFlipPhone(enabled: Boolean) = updateToggle {
        preferencesStore.setFlipPhoneEnabled(enabled)
    }

    fun setDnd(enabled: Boolean) = updateToggle {
        preferencesStore.setDndEnabled(enabled)
    }

    private fun updateToggle(action: suspend () -> Unit) {
        viewModelScope.launch {
            runCatching { action() }
                .onFailure { Log.e(TAG, "Menyimpan toggle gagal", it) }
        }
    }

    // -- Navigasi & sesi -------------------------------------------------

    fun selectTab(tab: StandbyTab) {
        _uiState.update { it.copy(tab = tab) }
        refreshHomeData()
    }

    fun selectPreset(presetId: Long) {
        _uiState.update { it.copy(selectedPresetId = presetId) }
    }

    fun requestStart() {
        val prefs = _uiState.value.preferences
        val gate = runCatching {
            focusModeGateDetector.decide(
                gateEnabled = prefs.focusModeGateEnabled,
                bypassedManually = prefs.focusGateBypassed,
            )
        }.onFailure { Log.e(TAG, "Cek Focus Mode Gate gagal", it) }
            .getOrDefault(GateDecision.ALLOW)
        _uiState.update {
            it.copy(showPreCommitment = true, gateDecision = gate)
        }
    }

    /** Bypass manual Focus Mode Gate (BR-14): pakai pengunci Shuuchuu. */
    fun bypassFocusGateAndStart() {
        viewModelScope.launch {
            runCatching { preferencesStore.setFocusGateBypassed(true) }
                .onFailure { Log.e(TAG, "Menyimpan bypass gate gagal", it) }
            _uiState.update { it.copy(gateDecision = GateDecision.ALLOW) }
            confirmStart()
        }
    }

    fun dismissPreCommitment() {
        _uiState.update { it.copy(showPreCommitment = false) }
    }

    fun confirmStart() {
        if (_uiState.value.gateDecision == GateDecision.REQUIRE_GATE_SHEET) {
            // Gate tertutup: sheet bypass/aktifkan Focus Mode dulu.
            return
        }
        val preset = _uiState.value.selectedPreset ?: return
        _uiState.update { it.copy(showPreCommitment = false, banner = null) }
        launchAction { orchestrator.startBlock(preset) }
    }

    fun startPrepareSleep() {
        val duration = _uiState.value.preferences.sleepPreDurationMin
        launchAction { orchestrator.startPrepareSleep(duration) }
    }

    fun chooseOvertime() = launchAction { orchestrator.chooseOvertime() }

    fun finishEarly() = launchAction { orchestrator.finishEarly() }

    fun emergencyExit() = launchAction { orchestrator.emergencyExit() }

    fun dismissBlockResult() {
        _uiState.update { it.copy(blockResult = null) }
    }

    fun dismissBanner() {
        _uiState.update { it.copy(banner = null) }
    }

    fun dismissBasicModeBanner() {
        _uiState.update { it.copy(basicModeBannerDismissed = true) }
    }

    // -- Izin OS (M3) ----------------------------------------------------

    /** Segarkan status izin; dipanggil saat Activity resume. */
    fun refreshPermissions() {
        val status = runCatching { permissionChecker.status() }
            .onFailure { Log.e(TAG, "Membaca status izin gagal", it) }
            .getOrDefault(PermissionStatus())
        val battery = runCatching {
            permissionChecker.isIgnoringBatteryOptimizations()
        }.getOrDefault(false)
        _uiState.update {
            it.copy(
                permissionStatus = status,
                batteryOptimizationIgnored = battery,
            )
        }
    }

    /** Minta izin: tampilkan prominent disclosure dulu (BR-12). */
    fun requestPermission(kind: PermissionKind) {
        _uiState.update { it.copy(pendingDisclosure = kind) }
    }

    fun dismissDisclosure() {
        _uiState.update { it.copy(pendingDisclosure = null) }
    }

    // -- Jadwal Prepare Sleep (M3) ----------------------------------------

    fun setSleepScheduleEnabled(enabled: Boolean) {
        val prefs = _uiState.value.preferences
        viewModelScope.launch {
            runCatching {
                preferencesStore.setSleepSchedule(
                    bedtimeHour = prefs.sleepBedtimeHour,
                    bedtimeMinute = prefs.sleepBedtimeMinute,
                    preDurationMin = prefs.sleepPreDurationMin,
                    wakeHour = prefs.wakeHour,
                    wakeMinute = prefs.wakeMinute,
                    enabled = enabled,
                )
                sleepCoordinator.evaluateScheduleNow()
            }.onFailure { error ->
                Log.e(TAG, "Mengubah jadwal tidur gagal", error)
                _uiState.update {
                    it.copy(banner = "Jadwal tidur gagal disimpan: ${error.message}")
                }
            }
        }
    }

    fun updateSleepSchedule(
        bedtimeHour: Int,
        bedtimeMinute: Int,
        preDurationMin: Int,
        wakeHour: Int,
        wakeMinute: Int,
    ) {
        val enabled = _uiState.value.preferences.sleepScheduleEnabled
        viewModelScope.launch {
            runCatching {
                preferencesStore.setSleepSchedule(
                    bedtimeHour = bedtimeHour,
                    bedtimeMinute = bedtimeMinute,
                    preDurationMin = preDurationMin,
                    wakeHour = wakeHour,
                    wakeMinute = wakeMinute,
                    enabled = enabled,
                )
                sleepCoordinator.evaluateScheduleNow()
            }.onFailure { error ->
                Log.e(TAG, "Mengubah jadwal tidur gagal", error)
                _uiState.update {
                    it.copy(banner = "Jadwal tidur gagal disimpan: ${error.message}")
                }
            }
        }
    }

    fun sleepNowFromPrompt() {
        viewModelScope.launch {
            runCatching { sleepCoordinator.onSleepNowChosen() }
                .onFailure { Log.e(TAG, "Masuk tidur dari prompt gagal", it) }
            runCatching { handleOutcome(orchestrator.tick()) }
                .onFailure { Log.e(TAG, "Tick setelah prompt tidur gagal", it) }
        }
    }

    fun snoozeFromPrompt() {
        viewModelScope.launch {
            runCatching { sleepCoordinator.onSnoozeChosen() }
                .onFailure { Log.e(TAG, "Snooze dari prompt gagal", it) }
        }
    }

    /** Activity kembali ke depan: segarkan izin + sinkronkan timer. */
    fun onResume() {
        refreshPermissions()
        viewModelScope.launch {
            runCatching {
                val prefs = preferencesStore.preferences.first()
                if (prefs.activeMode != ShuuchuuMode.STANDBY) {
                    handleOutcome(orchestrator.recover())
                    SessionServiceController.start(appContext)
                } else if (_uiState.value.active != null) {
                    // Sesi selesai di latar belakang oleh service.
                    _uiState.update { it.copy(active = null) }
                    refreshHomeData()
                }
            }.onFailure { Log.e(TAG, "Sinkronisasi saat resume gagal", it) }
        }
    }

    /** Mode aktif saat ini untuk keputusan layar di Activity. */
    val activeMode: ShuuchuuMode
        get() = _uiState.value.active?.state?.mode ?: ShuuchuuMode.STANDBY

    private companion object {
        const val TAG = "ShuuchuuViewModel"
        const val TICK_MS = 250L
    }
}
