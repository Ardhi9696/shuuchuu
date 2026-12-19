package com.shuuchuu.app.platform

import java.io.File
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Penjaga manifest & privasi M3 (TC-PV-01, TC-PV-05 versi source):
 * izin terlarang v1.0 tidak boleh muncul, komponen OS wajib terdaftar,
 * dan notification listener tidak boleh menyentuh konten notifikasi.
 */
class ManifestGuardTest {

    private fun projectFile(relative: String): File {
        // Working directory unit test adalah modul :app; naik ke atas
        // bila dijalankan dari root repo.
        val candidates = listOf(
            File(relative),
            File("app/$relative"),
        )
        return candidates.firstOrNull { it.exists() }
            ?: error("File tidak ditemukan: $relative dari ${File(".").absolutePath}")
    }

    private val manifest: String by lazy {
        projectFile("src/main/AndroidManifest.xml").readText()
    }

    @Test
    fun `izin terlarang v1 tidak dideklarasikan`() {
        val forbidden = listOf(
            "android.permission.INTERNET",
            "android.permission.ACCESS_NETWORK_STATE",
            "android.permission.QUERY_ALL_PACKAGES",
            "android.permission.BIND_ACCESSIBILITY_SERVICE",
            "android.permission.BIND_DEVICE_ADMIN",
            "android.permission.READ_SMS",
            "android.permission.RECEIVE_SMS",
            "android.permission.READ_CALL_LOG",
            "android.permission.READ_CONTACTS",
        )
        // Tag tools:node="remove" hanya untuk ACCESS_NETWORK_STATE
        // (dibawa WorkManager, terbukti perlu); izin terlarang lain
        // tidak dibawa library dan tag remove-nya hanya memicu warning
        // manifest merger. Penjaga merged manifest adalah
        // scripts/verify-release-manifest.py di CI yang gagal bila
        // library menyelipkan izin terlarang. Di source, deklarasi
        // uses-permission izin terlarang dilarang mutlak.
        assertTrue(
            "Penjaga remove ACCESS_NETWORK_STATE hilang",
            manifest.lines().any {
                it.contains("android.permission.ACCESS_NETWORK_STATE") &&
                    it.contains("tools:node=\"remove\"")
            },
        )
        val declaredLines = manifest.lines()
            .filter { it.contains("<uses-permission") }
            .filterNot { it.contains("tools:node=\"remove\"") }
        forbidden.forEach { permission ->
            assertFalse(
                "Izin terlarang $permission dideklarasikan di manifest",
                declaredLines.any { it.contains(permission) },
            )
        }
    }

    @Test
    fun `komponen dan izin M3 terdaftar lengkap`() {
        val required = listOf(
            "android.permission.PACKAGE_USAGE_STATS",
            "android.permission.SYSTEM_ALERT_WINDOW",
            "android.permission.FOREGROUND_SERVICE",
            "android.permission.FOREGROUND_SERVICE_SPECIAL_USE",
            "android.permission.POST_NOTIFICATIONS",
            "android.permission.POST_PROMOTED_NOTIFICATIONS",
            "android.permission.SCHEDULE_EXACT_ALARM",
            "android.permission.RECEIVE_BOOT_COMPLETED",
            "android.permission.ACCESS_NOTIFICATION_POLICY",
            "android.permission.READ_PHONE_STATE",
            "android:foregroundServiceType=\"specialUse\"",
            "android.app.PROPERTY_SPECIAL_USE_FGS_SUBTYPE",
            "android.permission.BIND_NOTIFICATION_LISTENER_SERVICE",
            "android.service.notification.NotificationListenerService",
            "ShuuchuuMonitorService",
            "ShuuchuuNotificationListener",
            "BootCompletedReceiver",
            "TimeZoneChangeReceiver",
            "<queries>",
        )
        required.forEach { token ->
            assertTrue("Token wajib hilang dari manifest: $token", manifest.contains(token))
        }
    }

    @Test
    fun `TC-PV-01 listener tidak menyentuh konten notifikasi`() {
        val source = projectFile(
            "src/main/java/com/shuuchuu/app/platform/service/" +
                "ShuuchuuNotificationListener.kt",
        ).readText()
        val forbiddenAccess = listOf(
            ".extras",
            "EXTRA_TITLE",
            "EXTRA_TEXT",
            "EXTRA_MESSAGES",
            "contentIntent",
            "import android.app.PendingIntent",
            "tickerText",
        )
        forbiddenAccess.forEach { token ->
            assertFalse(
                "Listener mengakses konten notifikasi: $token",
                source.contains(token),
            )
        }
        // Yang boleh: counter integer saja.
        assertTrue(source.contains("incrementBlockedNotifCounter"))
        assertTrue(source.contains("cancelNotification"))
    }

    @Test
    fun `overlay tanpa FLAG_KEEP_SCREEN_ON`() {
        val source = projectFile(
            "src/main/java/com/shuuchuu/app/platform/overlay/" +
                "OverlayWindowManager.kt",
        ).readText()
        // Disebut di komentar sebagai larangan; tidak boleh dipakai
        // sebagai flag window sungguhan.
        assertFalse(
            source.contains("LayoutParams.FLAG_KEEP_SCREEN_ON"),
        )
        assertTrue(source.contains("TYPE_APPLICATION_OVERLAY"))
    }
}
