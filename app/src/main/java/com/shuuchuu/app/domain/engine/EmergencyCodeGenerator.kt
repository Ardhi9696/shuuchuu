package com.shuuchuu.app.domain.engine

import java.security.SecureRandom
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Sumber acak untuk kode darurat; bisa di-inject agar unit test
 * deterministik. Implementasi produksi wajib kriptografis aman.
 */
fun interface RandomSource {
    /** Nilai acak seragam dalam [0, bound). */
    fun nextInt(bound: Int): Int
}

/**
 * Generator kode Emergency Exit (BR-16): 36 karakter alfanumerik acak
 * yang harus diketik manual (paste dinonaktifkan di UI, milestone M2).
 * Friksi mengetiknya adalah rem daruratnya — cukup berat untuk menahan
 * refleks scroll, tetap bisa dilewati saat benar-benar darurat.
 */
@Singleton
class EmergencyCodeGenerator @Inject constructor(
    private val random: RandomSource,
) {
    /** Konstruktor produksi: SecureRandom. */
    constructor() : this(secureRandomSource())

    fun generate(): String = buildString(CODE_LENGTH) {
        repeat(CODE_LENGTH) {
            append(ALPHABET[random.nextInt(ALPHABET.length)])
        }
    }

    companion object {
        const val CODE_LENGTH = 36

        /** 36 karakter: A–Z dan 0–9. */
        const val ALPHABET = "ABCDEFGHIJKLMNOPQRSTUVWXYZ0123456789"

        fun isValidFormat(code: String): Boolean =
            code.length == CODE_LENGTH && code.all { it in ALPHABET }

        private fun secureRandomSource(): RandomSource {
            val secureRandom = SecureRandom()
            return RandomSource { bound -> secureRandom.nextInt(bound) }
        }
    }
}
