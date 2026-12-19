package com.shuuchuu.app.domain.oslogic

import com.shuuchuu.app.domain.model.ShuuchuuMode

/**
 * Keputusan murni integrasi OS (M3), dipisah dari framework Android
 * supaya bisa diuji JVM: overlay, notifikasi, Focus Mode Gate, DND,
 * dan pemulihan boot. Komponen platform hanya menerjemahkan sinyal OS
 * menjadi input dan mengeksekusi keputusan di sini.
 */

/** Aturan satu aplikasi dari `app_rules`. */
data class AppRuleFlags(
    val blockedInFocus: Boolean = false,
    val notifMuted: Boolean = false,
    val alwaysAllowed: Boolean = false,
)

enum class OverlayDecision {
    /** Tidak ada overlay; aplikasi depan bebas dipakai. */
    HIDE,

    /** Overlay peringatan intersep saat FOCUS membuka app terlarang. */
    SHOW_FOCUS_INTERCEPT,

    /** Layar kunci OLED penuh (OFFLINE_REST/COOLDOWN/PREPARE_SLEEP). */
    SHOW_LOCK,

    /** Dynamic Island pill kecil fase + sisa waktu di aplikasi lain. */
    SHOW_ISLAND_PILL,

    /** Dynamic Island membesar menunggu confirm transisi. */
    SHOW_ISLAND_EXPANDED,
}

/**
 * Penstabil keputusan overlay anti-flicker (1.0.6).
 *
 * Detektor UsageEvents bisa bolak-balik antar tick (paket depan
 * stale, SystemUI saat shade ditarik, launcher) sehingga keputusan
 * mentah berosilasi SHOW_ISLAND_PILL <-> HIDE dan pill dipasang/
 * dilepas berkala. Aturannya: menampilkan/membesarkan selalu
 * seketika, tetapi menyembunyikan island yang sedang tampil butuh
 * [hideThresholdTicks] keputusan HIDE berurutan. Pengecualian
 * [immediateHide] (panggilan aktif, standby, layar mati) langsung
 * menyembunyikan tanpa menunggu.
 */
class OverlayStabilizer(
    private val hideThresholdTicks: Int = DEFAULT_HIDE_THRESHOLD_TICKS,
) {
    var current: OverlayDecision = OverlayDecision.HIDE
        private set

    private var consecutiveHideTicks = 0

    fun next(
        raw: OverlayDecision,
        immediateHide: Boolean = false,
    ): OverlayDecision {
        if (raw != OverlayDecision.HIDE) {
            consecutiveHideTicks = 0
            current = raw
            return current
        }
        if (current == OverlayDecision.HIDE || immediateHide) {
            consecutiveHideTicks = 0
            current = OverlayDecision.HIDE
            return current
        }
        consecutiveHideTicks++
        if (consecutiveHideTicks >= hideThresholdTicks) {
            consecutiveHideTicks = 0
            current = OverlayDecision.HIDE
        }
        return current
    }

    fun reset() {
        current = OverlayDecision.HIDE
        consecutiveHideTicks = 0
    }

    companion object {
        /** 4 tick x 600 ms = HIDE stabil ~2,4 detik sebelum pill lepas. */
        const val DEFAULT_HIDE_THRESHOLD_TICKS = 4
    }
}

/**
 * Keputusan overlay per mode (BR-02, BR-13, BR-18).
 *
 * Pengecualian mutlak — paket sendiri, dialer/telepon, alarm sistem,
 * SystemUI — tidak pernah ditutup overlay. Panggilan aktif selalu
 * menyingkirkan overlay. Launcher hanya bebas di FOCUS (kecuali
 * aturannya memblokir); di mode kunci layar OLED tetap tampil di atas
 * home screen, kalau tidak kunci bisa dilewati tombol Home.
 *
 * [foregroundPackage] null berarti detektor tidak tahu aplikasi depan
 * (izin usage belum diberikan): mode kunci tetap menampilkan overlay
 * (degradasi aman), FOCUS tidak mengintersep apa pun.
 */
object OverlayPolicy {
    fun decide(
        mode: ShuuchuuMode,
        foregroundPackage: String?,
        ownPackage: String,
        absoluteWhitelist: Set<String>,
        launcherPackages: Set<String>,
        rules: Map<String, AppRuleFlags>,
        callActive: Boolean,
        rewardGateWaiting: Boolean = false,
        awaitingDecision: Boolean = false,
        dynamicIslandEnabled: Boolean = true,
        ownActivityForeground: Boolean = false,
        promotedLiveUpdateActive: Boolean = false,
    ): OverlayDecision {
        if (callActive) return OverlayDecision.HIDE
        // Gerbang Reward: user wajib bisa membuka Focus Mode OS /
        // Pengaturan untuk mematikannya; overlay kunci menyingkir
        // khusus untuk dua paket itu selama menunggu.
        if (rewardGateWaiting && foregroundPackage in REWARD_GATE_EXEMPT) {
            return OverlayDecision.HIDE
        }
        val pkg = foregroundPackage
        if (awaitingDecision) {
            // Confirm di layar kunci yang ada untuk mode kunci; banner
            // melayang hanya untuk fase non-kunci (FOCUS selesai,
            // REWARD selesai) di atas aplikasi lain. Aplikasi sendiri
            // sudah punya UI confirm, panggilan/alarm tidak ditutupi.
            if (ownActivityForeground || pkg in absoluteWhitelist) {
                return OverlayDecision.HIDE
            }
            // Paket depan tidak diketahui/stale menunjuk Shuuchuu,
            // tetapi activity sendiri sudah tidak di depan (minimize):
            // island confirm tetap wajib tampil.
            return if (mode.isLockMode) {
                OverlayDecision.SHOW_LOCK
            } else {
                OverlayDecision.SHOW_ISLAND_EXPANDED
            }
        }
        // Anti-dobel 1.0.8: capsule Live Updates/HyperIsland OS
        // sudah menjadi indikator timer; pill overlay persisten
        // disembunyikan. Kartu expanded confirm di atas tetap tampil.
        if (dynamicIslandEnabled && !promotedLiveUpdateActive &&
            !mode.isLockMode &&
            mode != ShuuchuuMode.STANDBY && !ownActivityForeground &&
            pkg !in absoluteWhitelist &&
            rules[pkg]?.alwaysAllowed != true &&
            !(mode == ShuuchuuMode.FOCUS && rules[pkg]?.blockedInFocus == true)
        ) {
            return OverlayDecision.SHOW_ISLAND_PILL
        }
        if (mode == ShuuchuuMode.STANDBY || mode == ShuuchuuMode.REWARD) {
            return OverlayDecision.HIDE
        }
        if (pkg == null) {
            return if (mode.isLockMode) {
                OverlayDecision.SHOW_LOCK
            } else {
                OverlayDecision.HIDE
            }
        }
        if ((pkg == ownPackage && ownActivityForeground) ||
            pkg in absoluteWhitelist
        ) {
            return OverlayDecision.HIDE
        }
        val rule = rules[pkg]
        if (rule?.alwaysAllowed == true) return OverlayDecision.HIDE
        return when {
            mode.isLockMode -> OverlayDecision.SHOW_LOCK
            mode == ShuuchuuMode.FOCUS ->
                if (rule?.blockedInFocus == true) {
                    OverlayDecision.SHOW_FOCUS_INTERCEPT
                } else {
                    // Termasuk launcher/home: bebas di FOCUS selama
                    // tidak ada aturan blokir eksplisit.
                    OverlayDecision.HIDE
                }
            else -> OverlayDecision.HIDE
        }
    }

    /** Paket yang boleh tampil saat gerbang Reward menunggu. */
    val REWARD_GATE_EXEMPT = setOf(
        "com.google.android.apps.wellbeing",
        "com.android.settings",
    )
}

enum class NotificationDecision {
    /** Biarkan notifikasi apa adanya. */
    IGNORE,

    /** Batalkan notifikasi dan naikkan counter tertahan (BR-28). */
    CANCEL_AND_COUNT,
}

/**
 * Kebijakan penahanan notifikasi (BR-28 zero content inspection):
 * keputusan hanya memakai mode, paket pengirim, flag ongoing, dan
 * kategori sistem — tidak pernah judul/isi/pengirim.
 */
object NotificationPolicy {
    /** Kategori yang tidak pernah ditahan: panggilan & alarm. */
    val EXEMPT_CATEGORIES = setOf("call", "alarm")

    fun decide(
        mode: ShuuchuuMode,
        packageName: String,
        ownPackage: String,
        absoluteWhitelist: Set<String>,
        isOngoing: Boolean,
        category: String?,
        rules: Map<String, AppRuleFlags>,
    ): NotificationDecision {
        if (mode == ShuuchuuMode.STANDBY || mode == ShuuchuuMode.REWARD) {
            return NotificationDecision.IGNORE
        }
        if (packageName == ownPackage || packageName in absoluteWhitelist) {
            return NotificationDecision.IGNORE
        }
        if (category != null && category in EXEMPT_CATEGORIES) {
            return NotificationDecision.IGNORE
        }
        // Notifikasi ongoing (panggilan, alarm, media sistem) dibiarkan.
        if (isOngoing) return NotificationDecision.IGNORE
        val rule = rules[packageName]
        if (rule?.alwaysAllowed == true) return NotificationDecision.IGNORE
        return when {
            mode.isLockMode -> NotificationDecision.CANCEL_AND_COUNT
            mode == ShuuchuuMode.FOCUS ->
                if (rule?.notifMuted == true) {
                    NotificationDecision.CANCEL_AND_COUNT
                } else {
                    NotificationDecision.IGNORE
                }
            else -> NotificationDecision.IGNORE
        }
    }
}

/** Penghalang gerbang mulai, urut Focus dulu lalu DND. */
enum class StartGateBlocker {
    /** Toggle Focus aktif tapi Focus Mode OS belum ON. */
    FOCUS_NOT_ACTIVE,

    /** Perangkat tidak punya Focus Mode OS yang terdeteksi. */
    FOCUS_UNSUPPORTED,

    /** Toggle DND aktif tapi akses kebijakan DND belum diberikan. */
    DND_ACCESS_MISSING,
}

/** Status gerbang mulai untuk dialog pre-commitment. */
data class StartGateStatus(
    val focusRequired: Boolean = false,
    val focusActive: Boolean = false,
    val focusSupported: Boolean = true,
    val dndRequired: Boolean = false,
    val dndAccessGranted: Boolean = false,
    val blockers: List<StartGateBlocker> = emptyList(),
) {
    val canStart: Boolean get() = blockers.isEmpty()
}

/**
 * Gerbang keras mulai sesi (permintaan user 2026-12-18, menggantikan
 * bypass BR-14 versi spec): toggle gerbang yang aktif wajib benar-benar
 * ON di OS sebelum sesi boleh mulai. Jalan keluar sadar user adalah
 * mematikan toggle-nya.
 *
 * DND: bila akses kebijakan sudah diberikan, Shuuchuu menyalakan DND
 * sendiri sejak FOCUS (lihat DndPolicy), jadi gerbang DND cukup akses;
 * tanpa akses user dialihkan ke pengaturan DND OS.
 */
object StartGatePolicy {
    /** FLAG_SUSPENDED tersedia mulai API 28 (Android 9). */
    const val MIN_SUPPORTED_API = 28

    fun decide(
        focusGateEnabled: Boolean,
        apiLevel: Int,
        focusModeAvailable: Boolean,
        anyAppSuspended: Boolean,
        dndEnabled: Boolean,
        dndAccessGranted: Boolean,
    ): StartGateStatus {
        val focusSupported = apiLevel >= MIN_SUPPORTED_API && focusModeAvailable
        val focusActive = focusSupported && anyAppSuspended
        val blockers = buildList {
            if (focusGateEnabled) {
                when {
                    !focusSupported -> add(StartGateBlocker.FOCUS_UNSUPPORTED)
                    !focusActive -> add(StartGateBlocker.FOCUS_NOT_ACTIVE)
                }
            }
            if (dndEnabled && !dndAccessGranted) {
                add(StartGateBlocker.DND_ACCESS_MISSING)
            }
        }
        return StartGateStatus(
            focusRequired = focusGateEnabled,
            focusActive = focusActive,
            focusSupported = focusSupported,
            dndRequired = dndEnabled,
            dndAccessGranted = dndAccessGranted,
            blockers = blockers,
        )
    }
}

enum class DndAction {
    NONE,

    /** Simpan filter sekarang lalu setel ke alarm-saja. */
    APPLY_LOCK_FILTER,

    /** Kembalikan filter persis seperti sebelum kunci (BR-05). */
    RESTORE_SAVED_FILTER,
}

/**
 * Logika DND opsional (BR-05): filter sistem disimpan sebelum kunci
 * dan dipulihkan persis saat keluar mode restriktif. Nilai
 * [savedFilter] -1 berarti belum ada yang disimpan.
 */
object DndPolicy {
    const val NO_SAVED_FILTER = -1

    fun decide(
        dndEnabled: Boolean,
        policyAccessGranted: Boolean,
        mode: ShuuchuuMode,
        savedFilter: Int,
    ): DndAction {
        if (!policyAccessGranted) return DndAction.NONE
        // DND menyala sejak FOCUS (gerbang keras user 2026-12-18) dan
        // sepanjang fase kunci; REWARD/STANDBY memulihkan filter asal.
        val restrictive = mode == ShuuchuuMode.FOCUS || mode.isLockMode
        return when {
            restrictive && dndEnabled && savedFilter == NO_SAVED_FILTER ->
                DndAction.APPLY_LOCK_FILTER
            !restrictive && savedFilter != NO_SAVED_FILTER ->
                DndAction.RESTORE_SAVED_FILTER
            else -> DndAction.NONE
        }
    }
}

enum class BootRecoveryDecision {
    /** Tidak ada sesi aktif; cukup jadwalkan ulang alarm tidur. */
    NO_SESSION,

    /** Fase masih berjalan; lanjutkan service + overlay. */
    RESUME_SESSION,

    /** Fase sudah lewat saat reboot; tutup sebagai pulih (BR-10). */
    CLOSE_EXPIRED_SESSION,
}

/** Keputusan pemulihan pasca-reboot dari anchor wall-clock (BR-10). */
object BootRecoveryPolicy {
    fun decide(
        mode: ShuuchuuMode,
        phaseEndEpochMs: Long,
        nowEpochMs: Long,
    ): BootRecoveryDecision = when {
        mode == ShuuchuuMode.STANDBY -> BootRecoveryDecision.NO_SESSION
        nowEpochMs < phaseEndEpochMs -> BootRecoveryDecision.RESUME_SESSION
        else -> BootRecoveryDecision.CLOSE_EXPIRED_SESSION
    }
}

/** Izin yang dikenal Shuuchuu; tiga pertama adalah izin inti BR-12. */
enum class PermissionKind(val isCore: Boolean) {
    USAGE_ACCESS(isCore = true),
    OVERLAY(isCore = true),
    NOTIFICATION_ACCESS(isCore = true),
    POST_NOTIFICATIONS(isCore = false),
    EXACT_ALARM(isCore = false),
    DND_ACCESS(isCore = false),
    PHONE_STATE(isCore = false),
}

/**
 * True bila toggle izin ini bisa abu-abu karena Android "Restricted
 * Setting" pada aplikasi sideload (temuan uji perangkat 2026-12-18):
 * Usage Access dan Notification Access. Pengguna harus membuka
 * App info > menu ⋮ > "Izinkan pengaturan terbatas" terlebih dahulu.
 * Izin lain (overlay, alarm, DND, runtime) tidak kena gerbang ini.
 */
val PermissionKind.needsRestrictedSettingsHint: Boolean
    get() = this == PermissionKind.USAGE_ACCESS ||
        this == PermissionKind.NOTIFICATION_ACCESS

/** Snapshot status izin; degradasi dihitung murni dari sini. */
data class PermissionStatus(
    val granted: Map<PermissionKind, Boolean> = emptyMap(),
) {
    fun isGranted(kind: PermissionKind): Boolean = granted[kind] == true

    /** Izin inti yang belum diberikan (mode terbatas, BR-12/BR-29). */
    val missingCore: List<PermissionKind>
        get() = PermissionKind.entries.filter { it.isCore && !isGranted(it) }

    val coreComplete: Boolean get() = missingCore.isEmpty()
}
