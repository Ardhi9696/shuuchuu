package com.shuuchuu.app.domain.format

/**
 * Format angka ribuan Indonesia (titik) yang dipakai konsisten di semua
 * layar: 1500 -> "1.500", 650000 -> "650.000". Ditulis manual agar hasil
 * tidak bergantung locale perangkat.
 */
fun formatThousands(value: Long): String {
    val negative = value < 0
    val digits = kotlin.math.abs(value).toString()
    val grouped = digits.reversed().chunked(3).joinToString(".").reversed()
    return if (negative) "-$grouped" else grouped
}

fun formatThousands(value: Int): String = formatThousands(value.toLong())
