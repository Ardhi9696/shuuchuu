package com.shuuchuu.app.domain.profile

/** Status sinkronisasi profil. v1.0 hanya lokal; cloud menyusul. */
enum class SyncStatus {
    LOCAL_ONLY,
    ;

    companion object {
        fun fromStoredName(name: String?): SyncStatus =
            entries.firstOrNull { it.name == name } ?: LOCAL_ONLY
    }
}

/**
 * Profil akun lokal (persiapan sinkronisasi cloud nanti).
 *
 * [accountId] UUID stabil yang dibuat sekali saat profil pertama kali
 * disimpan dan tidak berubah saat nama/email/foto diubah, agar kelak
 * bisa menjadi kunci identitas saat sync diaktifkan. [photoFileName]
 * hanya nama file di penyimpanan internal aplikasi, bukan path/URI
 * galeri. Tidak ada password dan tidak ada data yang dikirim keluar
 * perangkat pada versi ini.
 */
data class UserProfile(
    val accountId: String,
    val displayName: String,
    val email: String,
    val photoFileName: String? = null,
    val createdAtMs: Long,
    val updatedAtMs: Long,
    val syncStatus: SyncStatus = SyncStatus.LOCAL_ONLY,
) {
    /** Inisial untuk avatar fallback: maks 2 huruf dari nama. */
    val initials: String get() = initialsOf(displayName)
}

/** Hasil validasi form profil; error per field dalam Bahasa Indonesia. */
data class ProfileFormErrors(
    val nameError: String? = null,
    val emailError: String? = null,
) {
    val isValid: Boolean get() = nameError == null && emailError == null
}

/** Normalisasi nama: trim + spasi berurutan jadi satu. */
fun normalizeDisplayName(raw: String): String =
    raw.trim().replace(Regex("\\s+"), " ")

/** Normalisasi email: trim + huruf kecil semua. */
fun normalizeEmail(raw: String): String = raw.trim().lowercase()

private val EMAIL_PATTERN = Regex(
    "^[A-Za-z0-9._%+-]+@[A-Za-z0-9.-]+\\.[A-Za-z]{2,}$",
)

/** Validasi format email dasar (bukan verifikasi kepemilikan). */
fun isValidEmail(raw: String): Boolean {
    val email = normalizeEmail(raw)
    return email.length in 3..254 && EMAIL_PATTERN.matches(email)
}

fun validateProfileForm(rawName: String, rawEmail: String): ProfileFormErrors {
    val name = normalizeDisplayName(rawName)
    val email = normalizeEmail(rawEmail)
    return ProfileFormErrors(
        nameError = when {
            name.isEmpty() -> "Nama tidak boleh kosong."
            name.length > 60 -> "Nama maksimal 60 karakter."
            else -> null
        },
        emailError = when {
            email.isEmpty() -> "Email tidak boleh kosong."
            !isValidEmail(email) -> "Format email belum benar, " +
                "contoh: nama@contoh.com."
            else -> null
        },
    )
}

/** Inisial maks 2 huruf kapital dari kata pertama dan terakhir nama. */
fun initialsOf(displayName: String): String {
    val words = normalizeDisplayName(displayName)
        .split(" ")
        .filter { it.isNotEmpty() }
    if (words.isEmpty()) return "集"
    val first = words.first().first().uppercaseChar()
    val last = if (words.size > 1) words.last().first().uppercaseChar() else null
    return if (last != null && last != first) "$first$last" else "$first"
}
