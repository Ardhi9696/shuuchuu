package com.shuuchuu.app.platform.detector

import android.app.usage.UsageEvents
import android.app.usage.UsageStatsManager
import android.content.Context
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import android.os.Build
import android.provider.AlarmClock
import android.telecom.TelecomManager
import android.util.Log
import com.shuuchuu.app.core.permission.PermissionChecker
import com.shuuchuu.app.domain.oslogic.StartGatePolicy
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton

/** Satu aplikasi launcher yang terbaca lewat `<queries>`. */
data class InstalledApp(
    val packageName: String,
    val label: String,
    val isSuspended: Boolean,
    val isSystemApp: Boolean,
)

/**
 * Daftar aplikasi launcher via `<queries>` MAIN/LAUNCHER — pengganti
 * QUERY_ALL_PACKAGES yang dilarang di v1.0. Juga sumber paket
 * pengecualian mutlak: dialer default, aplikasi alarm/jam, launcher,
 * dan SystemUI.
 */
@Singleton
class InstalledAppsProvider @Inject constructor(
    @ApplicationContext private val context: Context,
) {
    private val packageManager: PackageManager get() = context.packageManager

    fun launcherApps(): List<InstalledApp> = runCatching {
        val intent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
        packageManager.queryIntentActivities(intent, 0)
            .mapNotNull { resolveInfo ->
                val appInfo = resolveInfo.activityInfo?.applicationInfo
                    ?: return@mapNotNull null
                InstalledApp(
                    packageName = appInfo.packageName,
                    label = resolveInfo.loadLabel(packageManager).toString(),
                    isSuspended = isSuspended(appInfo),
                    isSystemApp =
                        (appInfo.flags and ApplicationInfo.FLAG_SYSTEM) != 0,
                )
            }
            .distinctBy { it.packageName }
            .filter { it.packageName != context.packageName }
            .sortedBy { it.label.lowercase() }
    }.onFailure { Log.w(TAG, "Membaca daftar aplikasi launcher gagal", it) }
        .getOrDefault(emptyList())

    /** Paket launcher/home default perangkat. */
    fun launcherPackages(): Set<String> = runCatching {
        val intent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME)
        packageManager.queryIntentActivities(intent, 0)
            .mapNotNull { it.activityInfo?.packageName }
            .toSet()
    }.onFailure { Log.w(TAG, "Membaca paket launcher gagal", it) }
        .getOrDefault(emptySet())

    /** Paket dialer/telepon default (pengecualian mutlak BR-13). */
    fun dialerPackage(): String? = runCatching {
        context.getSystemService(TelecomManager::class.java)
            ?.defaultDialerPackage
    }.onFailure { Log.w(TAG, "Membaca dialer default gagal", it) }
        .getOrNull()

    /** Paket aplikasi alarm/jam sistem (pengecualian mutlak BR-13). */
    fun alarmPackages(): Set<String> = runCatching {
        val intent = Intent(AlarmClock.ACTION_SET_ALARM)
        packageManager.queryIntentActivities(intent, 0)
            .mapNotNull { it.activityInfo?.packageName }
            .toSet() + setOf(
            "com.android.deskclock",
            "com.google.android.deskclock",
            "com.sec.android.app.clockpackage",
        )
    }.onFailure { Log.w(TAG, "Membaca paket alarm gagal", it) }
        .getOrDefault(emptySet())

    /**
     * Paket yang tidak pernah ditutup overlay / notifikasinya tidak
     * pernah ditahan: dialer, alarm, SystemUI, dan antarmuka telepon.
     */
    fun absoluteWhitelist(): Set<String> = buildSet {
        dialerPackage()?.let { add(it) }
        addAll(alarmPackages())
        add("com.android.systemui")
        add("com.android.server.telecom")
        add("com.google.android.dialer")
        add("com.android.dialer")
    }

    private fun isSuspended(appInfo: ApplicationInfo): Boolean =
        Build.VERSION.SDK_INT >= StartGatePolicy.MIN_SUPPORTED_API &&
            (appInfo.flags and ApplicationInfo.FLAG_SUSPENDED) != 0

    private companion object {
        const val TAG = "InstalledAppsProvider"
    }
}

/**
 * Detektor aplikasi foreground via polling UsageEvents (Dok. 04
 * §4.4.2): event ACTIVITY_RESUMED terakhir dalam jendela 3 detik;
 * paket terakhir dipertahankan antar-poll karena event jarang.
 * Tanpa izin usage access hasilnya null (degradasi jujur).
 */
@Singleton
class ForegroundAppDetector @Inject constructor(
    @ApplicationContext private val context: Context,
    private val permissionChecker: PermissionChecker,
) {
    @Volatile
    private var lastKnownPackage: String? = null

    fun foregroundPackage(): String? {
        if (!permissionChecker.hasUsageAccess()) return null
        return runCatching {
            val usageStats = context.getSystemService(UsageStatsManager::class.java)
                ?: return null
            val end = System.currentTimeMillis()
            val events = usageStats.queryEvents(end - WINDOW_MS, end)
            val event = UsageEvents.Event()
            var latest: String? = null
            var latestTime = 0L
            while (events.hasNextEvent()) {
                events.getNextEvent(event)
                val isResume = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    event.eventType == UsageEvents.Event.ACTIVITY_RESUMED
                } else {
                    @Suppress("DEPRECATION")
                    event.eventType == UsageEvents.Event.MOVE_TO_FOREGROUND
                }
                if (isResume && event.timeStamp >= latestTime) {
                    latestTime = event.timeStamp
                    latest = event.packageName
                }
            }
            if (latest != null) lastKnownPackage = latest
            lastKnownPackage
        }.onFailure { Log.w(TAG, "Polling UsageEvents gagal", it) }
            .getOrNull()
    }

    fun reset() {
        lastKnownPackage = null
    }

    private companion object {
        const val TAG = "ForegroundAppDetector"
        const val WINDOW_MS = 3_000L
    }
}

/** Detektor Focus Mode Gate OS via FLAG_SUSPENDED (BR-14). */
@Singleton
class FocusModeGateDetector @Inject constructor(
    @ApplicationContext private val context: Context,
    private val installedAppsProvider: InstalledAppsProvider,
) {
    /** True bila minimal satu aplikasi launcher berstatus suspended. */
    fun isFocusModeActive(): Boolean =
        Build.VERSION.SDK_INT >= StartGatePolicy.MIN_SUPPORTED_API &&
            installedAppsProvider.launcherApps().any { it.isSuspended }

    /**
     * True bila Focus Mode OS plausibel ada: API >= 28 dan paket Digital
     * Wellbeing terpasang (di POCO/MIUI paket yang sama yang men-suspend
     * aplikasi). Tanpa ini gerbang melaporkan tidak didukung, bukan
     * menyuruh user mencari menu yang tidak ada.
     */
    fun isFocusModeAvailable(): Boolean {
        if (Build.VERSION.SDK_INT < StartGatePolicy.MIN_SUPPORTED_API) {
            return false
        }
        return runCatching {
            context.packageManager.getPackageInfo(WELLBEING_PACKAGE, 0)
            true
        }.onFailure { error ->
            Log.w(TAG, "Paket Digital Wellbeing tidak ditemukan", error)
        }.getOrDefault(false)
    }

    private companion object {
        const val TAG = "FocusModeGateDetector"
        const val WELLBEING_PACKAGE = "com.google.android.apps.wellbeing"
    }
}

/**
 * Monitor panggilan aktif (BR-13/BR-18): overlay wajib menyingkir
 * selama telepon berlangsung. Memakai TelecomManager.isInCall()
 * yang membutuhkan READ_PHONE_STATE; tanpa izin hasilnya false dan
 * pengecualian dialer di whitelist tetap melindungi layar panggilan.
 */
@Singleton
class CallStateMonitor @Inject constructor(
    @ApplicationContext private val context: Context,
    private val permissionChecker: PermissionChecker,
) {
    fun isCallActive(): Boolean {
        if (!permissionChecker.hasPhoneState()) return false
        return runCatching {
            context.getSystemService(TelecomManager::class.java)
                ?.isInCall == true
        }.onFailure { Log.w(TAG, "Cek panggilan aktif gagal", it) }
            .getOrDefault(false)
    }

    private companion object {
        const val TAG = "CallStateMonitor"
    }
}
