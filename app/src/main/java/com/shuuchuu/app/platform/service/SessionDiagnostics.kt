package com.shuuchuu.app.platform.service

import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Diagnostik runtime terakhir untuk Status Izin: bukti yang bisa
 * di-screenshot user saat notifikasi/island tidak muncul di perangkat
 * OEM, tanpa perlu Logcat. Hanya status komponen sendiri, bukan data
 * aplikasi lain selain paket foreground yang memang dideteksi izin
 * usage access untuk overlay.
 */
object SessionDiagnostics {
    @Volatile var activityForeground: Boolean = false
    @Volatile var serviceAlive: Boolean = false
    @Volatile var serviceStartResult: String = "belum dicoba"
    @Volatile var foregroundResult: String = "belum dicoba"
    @Volatile var notificationResult: String = "belum diposting"
    @Volatile var islandResult: String = "belum dipasang"
    @Volatile var lastDecision: String = "-"
    @Volatile var lastForegroundPackage: String = "-"
    @Volatile var lastUpdatedEpochMs: Long = 0L

    /** True selama tahan sudut/dialog kode Emergency Exit terbuka. */
    @Volatile var emergencyExitOpen: Boolean = false

    /** Indikator timer aktif: Live Updates OS atau pill overlay. */
    @Volatile var indicatorMode: String = "pill overlay"

    /** Hitungan stabilitas sesi terakhir (anti-flicker 1.0.6). */
    @Volatile var islandInstalls: Int = 0
    @Volatile var islandRemovals: Int = 0
    @Volatile var notificationPosts: Int = 0
    @Volatile var lastIslandRemovalReason: String = "-"

    fun resetStabilityCounters() {
        islandInstalls = 0
        islandRemovals = 0
        notificationPosts = 0
        lastIslandRemovalReason = "-"
    }

    fun touch() {
        lastUpdatedEpochMs = System.currentTimeMillis()
    }

    fun summary(): String {
        val updated = if (lastUpdatedEpochMs > 0L) {
            SimpleDateFormat("HH:mm:ss", Locale.forLanguageTag("id-ID"))
                .format(Date(lastUpdatedEpochMs))
        } else {
            "belum ada"
        }
        return "Diagnostik sesi terakhir ($updated): " +
            "activity di depan=$activityForeground; " +
            "service hidup=$serviceAlive; " +
            "start service=$serviceStartResult; " +
            "startForeground=$foregroundResult; " +
            "notifikasi timer=$notificationResult; " +
            "island=$islandResult; " +
            "keputusan overlay=$lastDecision; " +
            "aplikasi depan terdeteksi=$lastForegroundPackage; " +
            "island dipasang=${islandInstalls}x dilepas=${islandRemovals}x " +
            "(alasan lepas terakhir: $lastIslandRemovalReason); " +
            "notifikasi diposting=${notificationPosts}x; " +
            "indikator timer=$indicatorMode; " +
            "emergency exit terbuka=$emergencyExitOpen."
    }
}
