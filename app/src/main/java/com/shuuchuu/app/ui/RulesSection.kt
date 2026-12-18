package com.shuuchuu.app.ui

import com.shuuchuu.app.domain.model.ThemeMode

/**
 * Section tab Aturan (perbaikan UX 2026-12-18): hub menu membuka satu
 * sub-halaman per section, menggantikan satu LazyColumn raksasa tempat
 * daftar aplikasi memanjang dan preset terkubur di bawah. Urutan enum =
 * urutan hub; Preset paling atas karena paling sering diubah.
 */
enum class RulesSection(val title: String) {
    AKUN("Akun"),
    PRESET("Preset Siklus"),
    APLIKASI("Aplikasi & Notifikasi"),
    PENGUNCIAN("Penguncian & Sensor"),
    TIDUR("Jadwal Prepare Sleep"),
    IZIN("Status Izin Sistem"),
    TEMA("Tema"),
    DATA("Data & Privasi"),
}

/**
 * Tombol kembali sistem di tab Aturan hanya ditangani saat berada di
 * sub-halaman section (kembali ke hub); di hub biarkan perilaku bawaan
 * (keluar aplikasi). Fungsi murni agar bisa diuji.
 */
fun shouldHandleRulesBack(current: RulesSection?): Boolean = current != null

/** Ringkasan baris hub per section; semua dari data nyata, bukan karangan. */
object RulesHubSummary {

    fun akun(displayName: String?, email: String?): String =
        if (displayName.isNullOrBlank()) {
            "Buat profil lokal"
        } else {
            listOf(displayName, email.orEmpty())
                .filter { it.isNotBlank() }
                .joinToString(" · ")
        }

    fun tema(themeMode: ThemeMode): String = when (themeMode) {
        ThemeMode.DARK -> "Sumi (Gelap)"
        ThemeMode.LIGHT -> "Washi (Terang)"
        ThemeMode.SYSTEM -> "Sistem"
    }

    fun preset(builtInCount: Int, customCount: Int): String =
        if (customCount > 0) {
            "$builtInCount bawaan + $customCount kustom"
        } else {
            "$builtInCount preset bawaan"
        }

    fun aplikasi(
        loading: Boolean,
        installedCount: Int,
        blockedCount: Int,
        mutedCount: Int,
    ): String = when {
        loading && installedCount == 0 -> "Memuat daftar aplikasi…"
        installedCount == 0 -> "Daftar aplikasi belum terbaca"
        else -> "$installedCount aplikasi · $blockedCount diblokir · " +
            "$mutedCount notifikasi ditahan"
    }

    fun penguncian(focusGate: Boolean, flipPhone: Boolean, dnd: Boolean): String {
        val active = buildList {
            if (focusGate) add("Focus Gate")
            if (flipPhone) add("Flip Phone")
            if (dnd) add("DND")
        }
        return if (active.isEmpty()) {
            "Semua nonaktif"
        } else {
            active.joinToString(" · ") + " aktif"
        }
    }

    fun tidur(enabled: Boolean, bedtimeHour: Int, bedtimeMinute: Int): String =
        if (enabled) {
            "Aktif · tidur %02d:%02d".format(bedtimeHour, bedtimeMinute)
        } else {
            "Nonaktif"
        }

    fun izin(grantedCount: Int, totalCount: Int, coreComplete: Boolean): String =
        "$grantedCount/$totalCount aktif" +
            if (coreComplete) "" else " · mode terbatas"

    fun data(lastRollupDate: String): String =
        "Penyimpanan lokal · rollup terakhir: " +
            lastRollupDate.ifEmpty { "belum ada" }
}
