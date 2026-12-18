package com.shuuchuu.app.domain.model

/**
 * Enam mode state machine Shuuchuu.
 *
 * Urutan wajib satu blok (BR-01):
 * STANDBY → FOCUS → OFFLINE_REST → (FOCUS lagi bila cycle < cyclesPerBlock)
 * → REWARD → COOLDOWN → STANDBY.
 * PREPARE_SLEEP adalah kunci malam terjadwal yang bisa masuk dari STANDBY,
 * FOCUS (dengan prompt), atau REWARD (BR-04).
 */
enum class ShuuchuuMode {
    STANDBY,
    FOCUS,
    OFFLINE_REST,
    REWARD,
    COOLDOWN,
    PREPARE_SLEEP,
    ;

    /**
     * Mode kunci penuh layar OLED #000000 dengan tingkat penguncian identik
     * (BR-02): blokir seluruh app kecuali telepon/alarm + DND opsional.
     */
    val isLockMode: Boolean
        get() = this == OFFLINE_REST || this == COOLDOWN || this == PREPARE_SLEEP

    /** Overtime hitung maju hanya sah di FOCUS (BR-07); REWARD dilarang (BR-03). */
    val allowsOvertime: Boolean
        get() = this == FOCUS

    companion object {
        /** Parse aman dari nilai tersimpan; nilai tak dikenal jatuh ke STANDBY. */
        fun fromStoredName(name: String?): ShuuchuuMode =
            entries.firstOrNull { it.name == name } ?: STANDBY
    }
}

/** Preferensi tema antarmuka user. */
enum class ThemeMode {
    DARK,
    LIGHT,
    SYSTEM,
    ;

    companion object {
        fun fromStoredName(name: String?): ThemeMode =
            entries.firstOrNull { it.name == name } ?: SYSTEM
    }
}

/**
 * Kebijakan tema murni (satu sumber kebenaran untuk onboarding, root
 * Activity, dan tab Aturan): nilai tersimpan menang; pengguna baru /
 * setelah Hapus Semua Data (kunci tema kosong) selalu mulai Sistem
 * (mengikuti perangkat; keputusan user 2026-12-18, menggantikan
 * default Sumi). Chip terpilih, tema yang tampil, dan nilai tersimpan membaca
 * nilai yang sama sehingga tidak bisa saling menyimpang.
 */
object ThemeSelectionPolicy {

    /** Tema awal onboarding dari nama tersimpan; kosong/aneh = Sistem. */
    fun initialTheme(storedName: String?): ThemeMode =
        ThemeMode.fromStoredName(storedName)

    /** Apakah tema gelap yang ditampilkan untuk [mode] saat ini. */
    fun resolveDarkTheme(mode: ThemeMode, systemInDarkTheme: Boolean): Boolean =
        when (mode) {
            ThemeMode.DARK -> true
            ThemeMode.LIGHT -> false
            ThemeMode.SYSTEM -> systemInDarkTheme
        }
}
