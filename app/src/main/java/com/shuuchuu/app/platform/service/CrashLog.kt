package com.shuuchuu.app.platform.service

import android.content.Context
import android.util.Log
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Log crash lokal (1.0.7): stack trace terakhir disimpan ke file
 * internal agar user bisa mengirimnya dari Status Izin. Tidak ada
 * INTERNET, tidak dikirim otomatis ke mana pun; handler bawaan
 * sistem tetap dijalankan setelah pencatatan.
 */
object CrashLog {
    private const val FILE_NAME = "last-crash.txt"
    private const val MAX_FRAMES = 30

    @Volatile
    private var installed = false

    fun install(context: Context) {
        if (installed) return
        installed = true
        val appContext = context.applicationContext
        val previous = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { thread, error ->
            runCatching {
                val version = runCatching {
                    val info = appContext.packageManager
                        .getPackageInfo(appContext.packageName, 0)
                    "${info.versionName} (${info.longVersionCode})"
                }.getOrDefault("tidak diketahui")
                File(appContext.filesDir, FILE_NAME).writeText(
                    format(
                        timeEpochMs = System.currentTimeMillis(),
                        version = version,
                        threadName = thread.name,
                        error = error,
                    ),
                )
            }.onFailure { Log.e("CrashLog", "Menyimpan log crash gagal", it) }
            // Handler bawaan tetap jalan: dialog sistem + proses mati
            // seperti biasa, kami hanya mencatat buktinya.
            if (previous != null) {
                previous.uncaughtException(thread, error)
            } else {
                Log.e("CrashLog", "Crash tanpa handler bawaan", error)
            }
        }
    }

    fun read(context: Context): String? = runCatching {
        val file = File(context.applicationContext.filesDir, FILE_NAME)
        if (file.exists()) file.readText().takeIf { it.isNotBlank() } else null
    }.onFailure { Log.w("CrashLog", "Membaca log crash gagal", it) }
        .getOrNull()

    /** Format murni agar bisa diuji tanpa Android. */
    fun format(
        timeEpochMs: Long,
        version: String,
        threadName: String,
        error: Throwable,
    ): String {
        val time = SimpleDateFormat(
            "yyyy-MM-dd HH:mm:ss",
            Locale.forLanguageTag("id-ID"),
        ).format(Date(timeEpochMs))
        val builder = StringBuilder()
        builder.appendLine("Shuuchuu crash terakhir")
        builder.appendLine("Waktu: $time")
        builder.appendLine("Versi: $version")
        builder.appendLine("Thread: $threadName")
        var current: Throwable? = error
        var depth = 0
        while (current != null && depth < 5) {
            val label = if (depth == 0) "Exception" else "Caused by"
            builder.appendLine(
                "$label: ${current.javaClass.name}: ${current.message}",
            )
            current.stackTrace.take(MAX_FRAMES).forEach { frame ->
                builder.appendLine("  at $frame")
            }
            current = current.cause
            depth++
        }
        return builder.toString()
    }
}
