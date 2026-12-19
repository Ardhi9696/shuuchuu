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
import com.shuuchuu.app.domain.oslogic.StartGatePolicy
import com.shuuchuu.app.domain.oslogic.StartGateStatus
import com.shuuchuu.app.domain.oslogic.PermissionKind
import com.shuuchuu.app.domain.oslogic.PermissionStatus
import com.shuuchuu.app.platform.alarm.SleepCoordinator
import com.shuuchuu.app.platform.alarm.SleepPromptBus
import com.shuuchuu.app.data.repository.DataWipeRepository
import com.shuuchuu.app.data.repository.ProfileRepository
import com.shuuchuu.app.domain.profile.UserProfile
import java.io.File
import com.shuuchuu.app.data.repository.SeasonArchiveEntry
import com.shuuchuu.app.data.repository.SessionLogEntry
import com.shuuchuu.app.data.repository.StatsRepository
import com.shuuchuu.app.domain.oslogic.AppRuleFlags
import com.shuuchuu.app.domain.stats.AppCategory
import com.shuuchuu.app.domain.stats.AppListLogic
import com.shuuchuu.app.domain.stats.DaySummary
import com.shuuchuu.app.platform.alarm.PrepareSleepScheduler
import com.shuuchuu.app.platform.detector.FocusModeGateDetector
import com.shuuchuu.app.platform.detector.InstalledApp
import com.shuuchuu.app.platform.detector.InstalledAppsProvider
import com.shuuchuu.app.platform.service.PhaseAlarmController
import com.shuuchuu.app.platform.alarm.PhaseAlarmScheduler
import com.shuuchuu.app.platform.service.SessionServiceController
import com.shuuchuu.app.platform.worker.DailyUsageRollupWorker
import com.shuuchuu.app.platform.worker.UsageRollupCoordinator
import java.time.LocalDate
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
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
    /** Section Aturan terbuka; null = hub menu section. */
    val rulesSection: RulesSection? = null,
    /** Profil akun lokal; null = belum dibuat. */
    val profile: UserProfile? = null,
    val profilePhotoFile: File? = null,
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
    val startGate: StartGateStatus = StartGateStatus(),
    val sleepPromptDeadlineEpochMs: Long? = null,
    val batteryOptimizationIgnored: Boolean = false,
    // M4: statistik nyata dari DB (365 hari untuk heatmap + agregat).
    val statsLoading: Boolean = false,
    val summaries365: List<DaySummary> = emptyList(),
    val todayLogs: List<SessionLogEntry> = emptyList(),
    val topAppsToday: List<AppListLogic.UsageTotal> = emptyList(),
    val topAppsMonth: List<AppListLogic.UsageTotal> = emptyList(),
    val usageAccessGranted: Boolean = false,
    // M4: rank & arsip season.
    val seasonArchives: List<SeasonArchiveEntry> = emptyList(),
    // M4: APP LIST + saran.
    val rulesLoading: Boolean = false,
    val installedApps: List<InstalledApp> = emptyList(),
    val appRules: Map<String, AppRuleFlags> = emptyMap(),
    val absoluteWhitelist: Set<String> = emptySet(),
    val suggestedBlockApps: List<AppListLogic.UsageTotal> = emptyList(),
    val suspendedSuggestions: List<InstalledApp> = emptyList(),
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
    private val statsRepository: StatsRepository,
    private val dataWipeRepository: DataWipeRepository,
    private val profileRepository: ProfileRepository,
    private val installedAppsProvider: InstalledAppsProvider,
    private val usageRollupCoordinator: UsageRollupCoordinator,
    private val prepareSleepScheduler: PrepareSleepScheduler,
    private val phaseAlarmController: PhaseAlarmController,
    private val phaseAlarmScheduler: PhaseAlarmScheduler,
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
            refreshProfile()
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
                // Toggle gerbang berubah saat dialog terbuka: hitung ulang.
                refreshStartGate()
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
        phaseAlarmController.onOutcome(outcome)
        when (outcome) {
            OrchestratorOutcome.Idle -> {
                phaseAlarmScheduler.cancel()
                _uiState.update { it.copy(active = null) }
            }
            is OrchestratorOutcome.Running -> {
                if (outcome.phaseChanged) {
                    haptics.playForMode(outcome.snapshot.state.mode)
                }
                // Alarm akhir fase dipasang juga dari UI: akhir
                // REWARD tidak boleh bergantung service sempat tick.
                phaseAlarmScheduler.scheduleForSnapshot(
                    outcome.snapshot,
                    force = outcome.phaseChanged,
                )
                SessionServiceController.start(appContext)
                _uiState.update { it.copy(active = outcome.snapshot) }
            }
            is OrchestratorOutcome.Finished -> {
                phaseAlarmScheduler.cancel()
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

    /**
     * Selesaikan onboarding. Tema TIDAK diteruskan di sini: pilihan chip
     * tema sudah diterapkan + tersimpan live lewat [setThemeMode] saat
     * diketuk, jadi jalur Lanjut/Lewati tidak bisa menyimpan nilai lain
     * dari yang sedang tampil.
     */
    fun completeOnboarding(dailyTargetMin: Int) {
        // Optimistis agar UI langsung pindah tanpa kedip onboarding.
        _uiState.update {
            it.copy(
                preferences = it.preferences.copy(
                    dailyFocusTargetMin = dailyTargetMin,
                    onboardingCompleted = true,
                ),
            )
        }
        viewModelScope.launch {
            runCatching {
                preferencesStore.setDailyFocusTargetMin(dailyTargetMin)
                preferencesStore.setOnboardingCompleted(true)
            }.onFailure { error ->
                Log.e(TAG, "Menyimpan onboarding gagal", error)
                _uiState.update { it.copy(banner = "Gagal menyimpan pilihan: ${error.message}") }
            }
        }
    }

    /**
     * Ganti tema dengan live-apply: state UI (yang dibaca root Activity
     * untuk tema tampil dan chip untuk status terpilih) diperbarui saat
     * itu juga, lalu nilai yang sama disimpan ke DataStore. Berlaku di
     * onboarding maupun section Tema tab Aturan.
     */
    fun setThemeMode(themeMode: ThemeMode) {
        _uiState.update {
            it.copy(preferences = it.preferences.copy(themeMode = themeMode))
        }
        viewModelScope.launch {
            runCatching { preferencesStore.setThemeMode(themeMode) }
                .onFailure { error ->
                    Log.e(TAG, "Mengganti tema gagal", error)
                    _uiState.update {
                        it.copy(banner = "Tema gagal disimpan: ${error.message}")
                    }
                }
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

    fun setDynamicIsland(enabled: Boolean) = updateToggle {
        preferencesStore.setDynamicIslandEnabled(enabled)
    }

    fun setFlipRequired(enabled: Boolean) = updateToggle {
        preferencesStore.setFlipRequiredEnabled(enabled)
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
        when (tab) {
            StandbyTab.STATISTIK -> refreshStats()
            StandbyTab.RANK -> refreshRank()
            StandbyTab.ATURAN -> refreshRules()
            StandbyTab.BERANDA -> Unit
        }
    }

    /** Buka/tutup section Aturan; null kembali ke hub. */
    fun setRulesSection(section: RulesSection?) {
        _uiState.update { it.copy(rulesSection = section) }
        if (section == RulesSection.APLIKASI) refreshRules()
    }

    /** Lompat ke tab Aturan section tertentu (dari Beranda/banner). */
    fun openRulesSection(section: RulesSection) {
        _uiState.update {
            it.copy(tab = StandbyTab.ATURAN, rulesSection = section)
        }
        if (section == RulesSection.APLIKASI) refreshRules()
    }

    // -- Profil akun lokal ------------------------------------------------

    fun refreshProfile() {
        viewModelScope.launch {
            runCatching {
                withContext(Dispatchers.IO) {
                    val profile = profileRepository.loadProfile()
                    profile to profileRepository.profilePhotoFile(profile)
                }
            }.onSuccess { (profile, photoFile) ->
                _uiState.update {
                    it.copy(profile = profile, profilePhotoFile = photoFile)
                }
            }.onFailure { error ->
                Log.e(TAG, "Memuat profil lokal gagal", error)
            }
        }
    }

    /** Simpan nama/email profil; [onResult] null = sukses. */
    fun saveProfile(
        displayName: String,
        email: String,
        onResult: (String?) -> Unit,
    ) {
        viewModelScope.launch {
            runCatching {
                withContext(Dispatchers.IO) {
                    profileRepository.saveProfile(displayName, email)
                }
            }.onSuccess { profile ->
                _uiState.update {
                    it.copy(
                        profile = profile,
                        profilePhotoFile =
                            profileRepository.profilePhotoFile(profile),
                    )
                }
                onResult(null)
            }.onFailure { error ->
                Log.e(TAG, "Menyimpan profil lokal gagal", error)
                onResult(error.message ?: "Profil gagal disimpan")
            }
        }
    }

    /** Salin foto pilihan Photo Picker ke penyimpanan internal. */
    fun setProfilePhoto(uri: android.net.Uri, onResult: (String?) -> Unit) {
        viewModelScope.launch {
            runCatching {
                withContext(Dispatchers.IO) {
                    profileRepository.setProfilePhoto(uri)
                }
            }.onSuccess { profile ->
                _uiState.update {
                    it.copy(
                        profile = profile,
                        profilePhotoFile =
                            profileRepository.profilePhotoFile(profile),
                    )
                }
                onResult(null)
            }.onFailure { error ->
                Log.e(TAG, "Menyimpan foto profil gagal", error)
                onResult(error.message ?: "Foto gagal disimpan")
            }
        }
    }

    fun removeProfilePhoto(onResult: (String?) -> Unit) {
        viewModelScope.launch {
            runCatching {
                withContext(Dispatchers.IO) {
                    profileRepository.removeProfilePhoto()
                }
            }.onSuccess { profile ->
                _uiState.update {
                    it.copy(profile = profile, profilePhotoFile = null)
                }
                onResult(null)
            }.onFailure { error ->
                Log.e(TAG, "Menghapus foto profil gagal", error)
                onResult(error.message ?: "Foto gagal dihapus")
            }
        }
    }

    // -- M4: statistik, rank, aturan -------------------------------------

    /**
     * Muat statistik nyata + refresh rollup on-demand (BR-27): hari ini
     * dan hari tertinggal ditarik dari UsageEvents bila izin aktif;
     * tanpa izin data DB apa adanya (degradasi jujur).
     */
    fun refreshStats() {
        viewModelScope.launch {
            _uiState.update { it.copy(statsLoading = true) }
            runCatching {
                withContext(Dispatchers.IO) {
                    usageRollupCoordinator.rollupPendingDays()
                    usageRollupCoordinator.refreshDay(LocalDate.now())
                    loadStatsState()
                }
            }.onSuccess { loaded ->
                _uiState.update { loaded(it) }
            }.onFailure { error ->
                Log.e(TAG, "Memuat statistik gagal", error)
                _uiState.update {
                    it.copy(
                        statsLoading = false,
                        banner = "Statistik gagal dimuat: ${error.message}",
                    )
                }
            }
        }
    }

    private fun loadStatsState(): (ShuuchuuUiState) -> ShuuchuuUiState {
        val today = LocalDate.now()
        val summaries = statsRepository.summariesBetween(
            today.minusDays(364), today,
        )
        val logs = statsRepository.sessionLogsOn(today)
        // Launcher/home bukan "aplikasi yang diakses" — keluarkan dari
        // daftar teratas agar statistiknya bermakna.
        val launcherPkgs = installedAppsProvider.launcherPackages() +
            "com.android.systemui"
        val topToday = statsRepository.topUsedApps(today, today, limit = 10)
            .filter { it.packageName !in launcherPkgs }.take(5)
        val topMonth = statsRepository.topUsedApps(
            today.withDayOfMonth(1), today, limit = 10,
        ).filter { it.packageName !in launcherPkgs }.take(5)
        val usageGranted = usageRollupCoordinator.hasUsageAccess()
        return { state ->
            state.copy(
                statsLoading = false,
                summaries365 = summaries,
                todayLogs = logs,
                topAppsToday = topToday,
                topAppsMonth = topMonth,
                usageAccessGranted = usageGranted,
            )
        }
    }

    fun refreshRank() {
        viewModelScope.launch {
            runCatching {
                withContext(Dispatchers.IO) { statsRepository.seasonArchives() }
            }.onSuccess { archives ->
                _uiState.update {
                    it.copy(
                        seasonArchives = archives,
                        seasonArchiveCount = archives.size,
                    )
                }
            }.onFailure { error ->
                Log.e(TAG, "Memuat arsip season gagal", error)
            }
        }
    }

    /** Muat APP LIST + aturan + saran blokir/impor Focus Mode. */
    fun refreshRules() {
        viewModelScope.launch {
            _uiState.update { it.copy(rulesLoading = true) }
            runCatching {
                withContext(Dispatchers.IO) {
                    // Saran top 7 hari butuh rollup mutakhir lebih dulu.
                    usageRollupCoordinator.rollupPendingDays()
                    usageRollupCoordinator.refreshDay(LocalDate.now())
                    val apps = installedAppsProvider.launcherApps()
                    val rules = statsRepository.appRules()
                    val whitelist = installedAppsProvider.absoluteWhitelist()
                    val today = LocalDate.now()
                    val top7 = statsRepository.topUsedApps(
                        today.minusDays(6), today, limit = 20,
                    )
                    val labels = apps.associate { it.packageName to it.label }
                    val suggestions = AppListLogic.autoSuggestBlock(
                        topUsage = top7.map { usage ->
                            usage.copy(
                                appLabel = labels[usage.packageName]
                                    ?: usage.appLabel,
                            )
                        },
                        rules = rules,
                        absoluteWhitelist = whitelist,
                        excludedPackages =
                            installedAppsProvider.launcherPackages() +
                                setOf(
                                    "com.android.systemui",
                                    "com.shuuchuu.app",
                                ),
                    )
                    val suspended = AppListLogic.suspendedSuggestions(
                        apps = apps,
                        packageOf = { it.packageName },
                        isSuspended = { it.isSuspended },
                        rules = rules,
                        absoluteWhitelist = whitelist,
                    )
                    RulesLoaded(apps, rules, whitelist, suggestions, suspended)
                }
            }.onSuccess { loaded ->
                _uiState.update {
                    it.copy(
                        rulesLoading = false,
                        installedApps = loaded.apps,
                        appRules = loaded.rules,
                        absoluteWhitelist = loaded.whitelist,
                        suggestedBlockApps = loaded.suggestions,
                        suspendedSuggestions = loaded.suspended,
                    )
                }
            }.onFailure { error ->
                Log.e(TAG, "Memuat daftar aplikasi gagal", error)
                _uiState.update {
                    it.copy(
                        rulesLoading = false,
                        banner = "Daftar aplikasi gagal dimuat: ${error.message}",
                    )
                }
            }
        }
    }

    private data class RulesLoaded(
        val apps: List<InstalledApp>,
        val rules: Map<String, AppRuleFlags>,
        val whitelist: Set<String>,
        val suggestions: List<AppListLogic.UsageTotal>,
        val suspended: List<InstalledApp>,
    )

    /** Ubah kategori satu aplikasi; whitelist mutlak tidak bisa diubah. */
    fun setAppCategory(packageName: String, category: AppCategory) {
        if (packageName in _uiState.value.absoluteWhitelist) {
            _uiState.update {
                it.copy(
                    banner = "Aplikasi telepon/alarm sistem adalah " +
                        "pengecualian mutlak dan tidak bisa diubah.",
                )
            }
            return
        }
        viewModelScope.launch {
            runCatching {
                withContext(Dispatchers.IO) {
                    statsRepository.setAppCategory(
                        packageName, category, System.currentTimeMillis(),
                    )
                }
            }.onSuccess { refreshRules() }
                .onFailure { error ->
                    Log.e(TAG, "Menyimpan kategori aplikasi gagal", error)
                    _uiState.update {
                        it.copy(banner = "Kategori gagal disimpan: ${error.message}")
                    }
                }
        }
    }

    /** Impor semua aplikasi FLAG_SUSPENDED sebagai saran blokir. */
    fun importSuspendedAsBlocked() {
        val targets = _uiState.value.suspendedSuggestions
        if (targets.isEmpty()) return
        viewModelScope.launch {
            runCatching {
                withContext(Dispatchers.IO) {
                    val now = System.currentTimeMillis()
                    targets.forEach { app ->
                        statsRepository.setAppCategory(
                            app.packageName, AppCategory.BLOCKED, now,
                        )
                    }
                }
            }.onSuccess {
                _uiState.update {
                    it.copy(
                        banner = "${targets.size} aplikasi Focus Mode OS " +
                            "diimpor ke daftar Diblokir.",
                    )
                }
                refreshRules()
            }.onFailure { error ->
                Log.e(TAG, "Impor Focus Mode gagal", error)
                _uiState.update {
                    it.copy(banner = "Impor gagal: ${error.message}")
                }
            }
        }
    }

    /**
     * Simpan preset editor (baru/ubah). [onResult] menerima pesan error
     * validasi BR-06 atau null bila tersimpan, untuk ditampilkan inline.
     */
    fun savePreset(draft: Preset, onResult: (String?) -> Unit) {
        viewModelScope.launch {
            runCatching {
                withContext(Dispatchers.IO) { statsRepository.savePreset(draft) }
            }.onSuccess { saved ->
                refreshHomeData()
                _uiState.update { it.copy(selectedPresetId = saved.id) }
                onResult(null)
            }.onFailure { error ->
                Log.w(TAG, "Menyimpan preset ditolak", error)
                onResult(error.message ?: "Preset tidak sah")
            }
        }
    }

    fun deletePreset(preset: Preset) {
        if (preset.isBuiltIn) return
        viewModelScope.launch {
            runCatching {
                withContext(Dispatchers.IO) {
                    statsRepository.deleteCustomPreset(preset.id)
                }
            }.onSuccess {
                refreshHomeData()
                _uiState.update {
                    it.copy(banner = "Preset kustom \"${preset.name}\" dihapus.")
                }
            }.onFailure { error ->
                Log.e(TAG, "Menghapus preset gagal", error)
                _uiState.update {
                    it.copy(banner = "Preset gagal dihapus: ${error.message}")
                }
            }
        }
    }

    /**
     * Hapus Semua Data (BR-29): batalkan service/alarm/work terjadwal,
     * bersihkan 6 tabel + DataStore, lalu kembali ke onboarding bersih.
     */
    fun wipeAllData() {
        viewModelScope.launch {
            runCatching {
                SessionServiceController.stop(appContext)
                prepareSleepScheduler.cancelAll()
                DailyUsageRollupWorker.cancel(appContext)
                withContext(Dispatchers.IO) {
                    dataWipeRepository.wipeAllData()
                    profileRepository.deleteProfileAndPhoto()
                }
                preferencesStore.initializeDefaults(orchestrator.today().toString())
            }.onSuccess {
                _uiState.update {
                    // Preferensi kembali default penuh (tema Sumi,
                    // onboarding belum selesai) — jangan bawa tema lama
                    // pengguna ke onboarding berikutnya.
                    ShuuchuuUiState(
                        loading = false,
                        preferences = SessionPreferences(),
                        banner = "Semua data lokal sudah dihapus. " +
                            "Kamu bisa mulai lagi dari awal kapan saja.",
                    )
                }
                refreshHomeData()
                refreshPermissions()
            }.onFailure { error ->
                Log.e(TAG, "Hapus semua data gagal", error)
                _uiState.update {
                    it.copy(banner = "Hapus data gagal: ${error.message}")
                }
            }
        }
    }

    fun selectPreset(presetId: Long) {
        _uiState.update { it.copy(selectedPresetId = presetId) }
    }

    fun requestStart() {
        _uiState.update {
            it.copy(showPreCommitment = true, startGate = computeStartGate())
        }
    }

    /**
     * Hitung gerbang keras mulai dari keadaan OS saat ini. Dipanggil saat
     * dialog dibuka, toggle berubah, dan Activity resume (kembali dari
     * pengaturan Focus/DND) agar status selalu segar.
     */
    fun refreshStartGate() {
        if (!_uiState.value.showPreCommitment) return
        _uiState.update { it.copy(startGate = computeStartGate()) }
    }

    private fun computeStartGate(): StartGateStatus {
        val prefs = _uiState.value.preferences
        return runCatching {
            StartGatePolicy.decide(
                focusGateEnabled = prefs.focusModeGateEnabled,
                apiLevel = android.os.Build.VERSION.SDK_INT,
                focusModeAvailable = focusModeGateDetector.isFocusModeAvailable(),
                anyAppSuspended = focusModeGateDetector.isFocusModeActive(),
                dndEnabled = prefs.dndEnabled,
                dndAccessGranted = permissionChecker.hasDndAccess(),
            )
        }.onFailure { Log.e(TAG, "Cek gerbang mulai gagal", it) }
            // Gagal cek = gerbang tertutup bila ada toggle aktif; jangan
            // diam-diam mengizinkan sesi tanpa gerbang yang diminta user.
            .getOrDefault(
                StartGatePolicy.decide(
                    focusGateEnabled = prefs.focusModeGateEnabled,
                    apiLevel = 0,
                    focusModeAvailable = false,
                    anyAppSuspended = false,
                    dndEnabled = prefs.dndEnabled,
                    dndAccessGranted = false,
                ),
            )
    }

    fun dismissPreCommitment() {
        _uiState.update { it.copy(showPreCommitment = false) }
    }

    fun confirmStart() {
        // Gerbang keras: cek ulang segar, bukan status basi dialog.
        val gate = computeStartGate()
        _uiState.update { it.copy(startGate = gate) }
        if (!gate.canStart) return
        val preset = _uiState.value.selectedPreset ?: return
        _uiState.update { it.copy(showPreCommitment = false, banner = null) }
        launchAction { orchestrator.startBlock(preset) }
    }

    fun startPrepareSleep() {
        val duration = _uiState.value.preferences.sleepPreDurationMin
        launchAction { orchestrator.startPrepareSleep(duration) }
    }

    fun chooseOvertime() = launchAction { orchestrator.chooseOvertime() }

    fun chooseRest() = launchAction { orchestrator.chooseRest() }

    fun confirmTransition() =
        launchAction { orchestrator.confirmTransition() }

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
        // Kembali dari pengaturan Focus/DND: status gerbang dicek ulang.
        refreshStartGate()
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
