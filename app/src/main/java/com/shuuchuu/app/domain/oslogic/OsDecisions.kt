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
    ): OverlayDecision {
        if (callActive) return OverlayDecision.HIDE
        if (mode == ShuuchuuMode.STANDBY || mode == ShuuchuuMode.REWARD) {
            return OverlayDecision.HIDE
        }
        val pkg = foregroundPackage
            ?: return if (mode.isLockMode) {
                OverlayDecision.SHOW_LOCK
            } else {
                OverlayDecision.HIDE
            }
        if (pkg == ownPackage || pkg in absoluteWhitelist) {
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

enum class GateDecision {
    /** Timer boleh mulai (gate mati, terbuka, atau bypass manual). */
    ALLOW,

    /** Tampilkan sheet gate: aktifkan Focus Mode OS atau bypass. */
    REQUIRE_GATE_SHEET,
}

/** Focus Mode Gate (BR-14): FLAG_SUSPENDED minimal satu aplikasi. */
object FocusGatePolicy {
    /** FLAG_SUSPENDED tersedia mulai API 28 (Android 9). */
    const val MIN_SUPPORTED_API = 28

    fun decide(
        gateEnabled: Boolean,
        apiLevel: Int,
        anyAppSuspended: Boolean,
        bypassedManually: Boolean,
    ): GateDecision {
        if (!gateEnabled) return GateDecision.ALLOW
        if (bypassedManually) return GateDecision.ALLOW
        if (apiLevel >= MIN_SUPPORTED_API && anyAppSuspended) {
            return GateDecision.ALLOW
        }
        // Termasuk perangkat API 26–27: sheet bypass wajib tersedia
        // supaya user tidak buntu (BR-14).
        return GateDecision.REQUIRE_GATE_SHEET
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
        return when {
            mode.isLockMode && dndEnabled && savedFilter == NO_SAVED_FILTER ->
                DndAction.APPLY_LOCK_FILTER
            !mode.isLockMode && savedFilter != NO_SAVED_FILTER ->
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
