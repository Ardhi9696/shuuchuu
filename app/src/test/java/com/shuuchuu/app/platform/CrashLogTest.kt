package com.shuuchuu.app.platform

import com.shuuchuu.app.platform.service.CrashLog
import org.junit.Assert.assertTrue
import org.junit.Test

class CrashLogTest {

    @Test
    fun formatMemuatVersiThreadExceptionDanCause() {
        val error = IllegalStateException(
            "lifecycle salah thread",
            RuntimeException("akar"),
        )
        val text = CrashLog.format(
            timeEpochMs = 0L,
            version = "1.0.7 (8)",
            threadName = "DefaultDispatcher-worker-1",
            error = error,
        )
        assertTrue(text.contains("Versi: 1.0.7 (8)"))
        assertTrue(text.contains("Thread: DefaultDispatcher-worker-1"))
        assertTrue(text.contains("IllegalStateException"))
        assertTrue(text.contains("Caused by"))
        assertTrue(text.contains("akar"))
    }

    @Test
    fun formatMembatasiFrame() {
        fun deep(n: Int): Throwable =
            if (n == 0) RuntimeException("dalam") else try {
                throw deep(n - 1)
            } catch (e: RuntimeException) {
                RuntimeException("lapis $n", e)
            }
        val text = CrashLog.format(0L, "1.0.7 (8)", "main", deep(3))
        val frames = text.lines().count { it.trimStart().startsWith("at ") }
        assertTrue("frame=$frames", frames <= 30 * 5)
    }
}
