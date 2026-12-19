package com.shuuchuu.app.domain.session

/**
 * Pemformatan angka timer dan logika input kode darurat — murni JVM,
 * tanpa Android, supaya bisa diuji unit test.
 *
 * Timer memakai tabular numerals di UI; di sini yang dijaga adalah
 * bentuk teksnya: `mm:ss` untuk hitung mundur dan `+mm:ss` untuk
 * overtime. Menit boleh melebihi 59 (PREPARE_SLEEP 60–90 menit tampil
 * sebagai 60:00–90:00, bukan 1:00:00, agar konsisten satu format).
 */
object TimerFormat {

    /** Detik → "mm:ss". Nilai negatif dijepit ke 00:00. */
    fun formatMmSs(totalSec: Long): String {
        val sec = totalSec.coerceAtLeast(0L)
        val minutes = sec / 60
        val seconds = sec % 60
        return "%02d:%02d".format(minutes, seconds)
    }

    /**
     * Sisa milidetik → "mm:ss" dengan pembulatan ke atas, supaya 00:00
     * hanya tampil tepat saat fase benar-benar habis (sisa 59,2 detik
     * tampil 01:00, bukan 00:59).
     */
    fun formatRemainingMs(remainingMs: Long): String {
        if (remainingMs <= 0L) return "00:00"
        val ceilSec = (remainingMs + 999L) / 1_000L
        return formatMmSs(ceilSec)
    }

    /** Detik overtime → "+mm:ss" (BR-07, maksimal +30:00). */
    fun formatOvertimeSec(overtimeSec: Long): String =
        "+" + formatMmSs(overtimeSec)

    /**
     * Sisa menit ceil untuk teks notifikasi persisten. Notifikasi
     * hanya di-posting ulang saat menit berubah (anti-flicker), jadi
     * teks mm:ss presisi akan basi sampai semenit (bug POCO 1.0.7:
     * "Sisa 10:00" saat pill 09:22). Teks menit ceil selalu benar
     * sepanjang menit tampilnya: 09:22 -> 10 mnt, 09:00 -> 9 mnt.
     */
    fun ceilRemainingMinutes(remainingMs: Long): Long =
        if (remainingMs <= 0L) 0L else (remainingMs + 59_999L) / 60_000L

    fun formatRemainingMinutes(remainingMs: Long): String =
        "${ceilRemainingMinutes(remainingMs)} mnt"

    /** Short critical text capsule Live Updates, sinkron menit ceil. */
    fun formatShortRemainingMinutes(remainingMs: Long): String =
        "${ceilRemainingMinutes(remainingMs)}m"
}

/**
 * Logika input kode Emergency Exit (BR-16): 36 karakter alfanumerik
 * diketik manual. Paste dilawan secara praktis dengan menolak perubahan
 * yang menambah lebih dari satu karakter sekaligus — pengetikan manual
 * selalu satu karakter per perubahan, paste selalu melompat banyak.
 * Keterbatasan jujur: ini bukan pemblokiran clipboard di level OS;
 * toolbar paste keyboard masih bisa muncul, tapi hasilnya ditolak.
 */
object EmergencyCodeInput {

    const val CODE_LENGTH = 36
    const val GROUP_SIZE = 6

    /** Kode ditampilkan sebagai grup 6 karakter: "ABC123 - DEF456 - ...". */
    fun grouped(code: String): List<String> = code.chunked(GROUP_SIZE)

    fun groupedText(code: String): String = grouped(code).joinToString(" - ")

    /** Jumlah karakter yang cocok posisinya dengan kode (status x/36). */
    fun correctCount(input: String, code: String): Int =
        input.zip(code).count { (typed, expected) -> typed == expected }

    /** Cocok persis, case-sensitive (TC-EE-04). */
    fun isMatch(input: String, code: String): Boolean = input == code

    /**
     * Terima perubahan input hanya bila masuk akal sebagai ketikan manual:
     * - menambah maksimal 1 karakter sekaligus (anti-paste),
     * - hanya alfanumerik,
     * - maksimal 36 karakter.
     * Penghapusan selalu boleh. Perubahan yang ditolak mengembalikan
     * [oldValue] apa adanya.
     */
    fun acceptChange(oldValue: String, newValue: String): String {
        if (newValue.length > CODE_LENGTH) return oldValue
        if (newValue.length - oldValue.length > 1) return oldValue
        if (!newValue.all { it.isLetterOrDigit() }) return oldValue
        return newValue
    }
}
