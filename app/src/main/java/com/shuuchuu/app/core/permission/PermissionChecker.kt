package com.shuuchuu.app.core.permission

import android.Manifest
import android.app.AlarmManager
import android.app.AppOpsManager
import android.app.NotificationManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.PowerManager
import android.provider.Settings
import android.util.Log
import androidx.core.content.ContextCompat
import com.shuuchuu.app.domain.oslogic.PermissionKind
import com.shuuchuu.app.domain.oslogic.PermissionStatus
import com.shuuchuu.app.platform.service.ShuuchuuNotificationListener
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Pemeriksa status izin OS (BR-12, BR-29). Semua pemeriksaan aman
 * dipanggil kapan pun; kegagalan API diperlakukan sebagai "belum
 * diberikan" dan dicatat, tidak pernah crash.
 */
@Singleton
class PermissionChecker @Inject constructor(
    @ApplicationContext private val context: Context,
) {
    fun status(): PermissionStatus = PermissionStatus(
        granted = mapOf(
            PermissionKind.USAGE_ACCESS to hasUsageAccess(),
            PermissionKind.OVERLAY to canDrawOverlays(),
            PermissionKind.NOTIFICATION_ACCESS to hasNotificationAccess(),
            PermissionKind.POST_NOTIFICATIONS to hasPostNotifications(),
            PermissionKind.EXACT_ALARM to canScheduleExactAlarms(),
            PermissionKind.DND_ACCESS to hasDndAccess(),
            PermissionKind.PHONE_STATE to hasPhoneState(),
        ),
    )

    fun hasUsageAccess(): Boolean = runCatching {
        val appOps = context.getSystemService(AppOpsManager::class.java)
            ?: return false
        val mode = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            appOps.unsafeCheckOpNoThrow(
                AppOpsManager.OPSTR_GET_USAGE_STATS,
                android.os.Process.myUid(),
                context.packageName,
            )
        } else {
            @Suppress("DEPRECATION")
            appOps.checkOpNoThrow(
                AppOpsManager.OPSTR_GET_USAGE_STATS,
                android.os.Process.myUid(),
                context.packageName,
            )
        }
        mode == AppOpsManager.MODE_ALLOWED
    }.onFailure { Log.w(TAG, "Cek usage access gagal", it) }
        .getOrDefault(false)

    fun canDrawOverlays(): Boolean =
        runCatching { Settings.canDrawOverlays(context) }
            .onFailure { Log.w(TAG, "Cek overlay gagal", it) }
            .getOrDefault(false)

    fun hasNotificationAccess(): Boolean = runCatching {
        val enabled = Settings.Secure.getString(
            context.contentResolver,
            "enabled_notification_listeners",
        ) ?: return false
        val component = ComponentName(
            context,
            ShuuchuuNotificationListener::class.java,
        )
        enabled.split(':').any { entry ->
            ComponentName.unflattenFromString(entry) == component
        }
    }.onFailure { Log.w(TAG, "Cek notification access gagal", it) }
        .getOrDefault(false)

    fun hasPostNotifications(): Boolean =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.POST_NOTIFICATIONS,
            ) == PackageManager.PERMISSION_GRANTED
        } else {
            true
        }

    fun canScheduleExactAlarms(): Boolean =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            runCatching {
                context.getSystemService(AlarmManager::class.java)
                    ?.canScheduleExactAlarms() == true
            }.onFailure { Log.w(TAG, "Cek exact alarm gagal", it) }
                .getOrDefault(false)
        } else {
            true
        }

    fun hasDndAccess(): Boolean = runCatching {
        context.getSystemService(NotificationManager::class.java)
            ?.isNotificationPolicyAccessGranted == true
    }.onFailure { Log.w(TAG, "Cek DND access gagal", it) }
        .getOrDefault(false)

    fun hasPhoneState(): Boolean =
        ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.READ_PHONE_STATE,
        ) == PackageManager.PERMISSION_GRANTED

    /** True bila optimasi baterai sudah diabaikan untuk aplikasi ini. */
    fun isIgnoringBatteryOptimizations(): Boolean = runCatching {
        context.getSystemService(PowerManager::class.java)
            ?.isIgnoringBatteryOptimizations(context.packageName) == true
    }.onFailure { Log.w(TAG, "Cek battery optimization gagal", it) }
        .getOrDefault(false)

    private companion object {
        const val TAG = "PermissionChecker"
    }
}

/**
 * Intent layar pengaturan OS untuk tiap izin. Dipanggil HANYA setelah
 * dialog prominent disclosure disetujui user (BR-12).
 */
object PermissionIntents {

    /** Intent pengaturan untuk izin special access; null bila runtime. */
    fun settingsIntent(context: Context, kind: PermissionKind): Intent? =
        when (kind) {
            PermissionKind.USAGE_ACCESS ->
                Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS)
            PermissionKind.OVERLAY -> Intent(
                Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                Uri.parse("package:${context.packageName}"),
            )
            PermissionKind.NOTIFICATION_ACCESS ->
                Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS)
            PermissionKind.EXACT_ALARM ->
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                    Intent(
                        Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM,
                        Uri.parse("package:${context.packageName}"),
                    )
                } else {
                    null
                }
            PermissionKind.DND_ACCESS ->
                Intent(Settings.ACTION_NOTIFICATION_POLICY_ACCESS_SETTINGS)
            // Runtime permission: diminta lewat launcher, bukan Settings.
            PermissionKind.POST_NOTIFICATIONS,
            PermissionKind.PHONE_STATE,
            -> null
        }

    /** Izin runtime yang diminta lewat dialog sistem. */
    fun runtimePermission(kind: PermissionKind): String? = when (kind) {
        PermissionKind.POST_NOTIFICATIONS ->
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                Manifest.permission.POST_NOTIFICATIONS
            } else {
                null
            }
        PermissionKind.PHONE_STATE -> Manifest.permission.READ_PHONE_STATE
        else -> null
    }

    /**
     * Layar App info Shuuchuu: tempat menu ⋮ > "Izinkan pengaturan
     * terbatas" untuk membuka gerbang Restricted Setting sideload
     * pada Usage Access & Notification Access.
     */
    fun appDetailsSettingsIntent(context: Context): Intent = Intent(
        Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
        Uri.parse("package:${context.packageName}"),
    )

    /**
     * Rantai intent membuka Focus Mode OS, dicoba berurutan dengan
     * resolve-check di UI: layar Focus Mode Digital Wellbeing langsung,
     * dashboard Wellbeing, launcher Wellbeing, lalu Pengaturan umum.
     * Di POCO/MIUI Focus Mode tinggal di paket Wellbeing yang sama.
     */
    fun focusModeSettingsIntents(context: Context): List<Intent> = listOf(
        Intent().setClassName(
            WELLBEING_PACKAGE,
            "com.google.android.apps.wellbeing.focusmode.FocusModeSettingsActivity",
        ),
        Intent().setClassName(
            WELLBEING_PACKAGE,
            "com.google.android.apps.wellbeing.settings.TopLevelSettingsActivity",
        ),
        context.packageManager.getLaunchIntentForPackage(WELLBEING_PACKAGE),
        Intent(Settings.ACTION_SETTINGS),
    ).filterNotNull()

    /**
     * Rantai intent pengaturan DND: akses kebijakan (resmi SDK), layar
     * Zen/DND, suara, lalu Pengaturan umum sebagai fallback OEM.
     */
    fun dndSettingsIntents(): List<Intent> = listOf(
        Intent(Settings.ACTION_NOTIFICATION_POLICY_ACCESS_SETTINGS),
        Intent("android.settings.ZEN_MODE_SETTINGS"),
        Intent(Settings.ACTION_SOUND_SETTINGS),
        Intent(Settings.ACTION_SETTINGS),
    )

    private const val WELLBEING_PACKAGE = "com.google.android.apps.wellbeing"

    /** Panduan baterai OEM: daftar pengecualian optimasi baterai. */
    fun batteryOptimizationSettingsIntent(): Intent =
        Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS)
}
