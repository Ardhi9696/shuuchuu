package com.shuuchuu.app.domain.session

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class TimerFormatTest {

    @Test
    fun formatMmSsDanOvertime() {
        assertEquals("00:00", TimerFormat.formatMmSs(0))
        assertEquals("00:59", TimerFormat.formatMmSs(59))
        assertEquals("01:00", TimerFormat.formatMmSs(60))
        assertEquals("24:58", TimerFormat.formatMmSs(24 * 60 + 58))
        assertEquals("60:00", TimerFormat.formatMmSs(3_600))
        assertEquals("90:00", TimerFormat.formatMmSs(5_400))
        assertEquals("00:00", TimerFormat.formatMmSs(-5))
        assertEquals("+00:01", TimerFormat.formatOvertimeSec(1))
        assertEquals("+30:00", TimerFormat.formatOvertimeSec(1_800))
    }

    @Test
    fun formatRemainingMembulatkanKeAtas() {
        assertEquals("00:00", TimerFormat.formatRemainingMs(0))
        assertEquals("00:01", TimerFormat.formatRemainingMs(1))
        assertEquals("01:00", TimerFormat.formatRemainingMs(59_200))
        assertEquals("01:00", TimerFormat.formatRemainingMs(60_000))
        assertEquals("00:59", TimerFormat.formatRemainingMs(59_000))
    }

    @Test
    fun teksNotifikasiMenitCeilTidakBasi() {
        // Bug POCO 1.0.7: pill 09:22, notifikasi "Sisa 10:00".
        assertEquals(10L, TimerFormat.ceilRemainingMinutes(562_000L))
        assertEquals("10 mnt", TimerFormat.formatRemainingMinutes(562_000L))
        assertEquals("10m", TimerFormat.formatShortRemainingMinutes(562_000L))
        assertEquals("9 mnt", TimerFormat.formatRemainingMinutes(540_000L))
        assertEquals("9m", TimerFormat.formatShortRemainingMinutes(539_000L))
        assertEquals("0 mnt", TimerFormat.formatRemainingMinutes(0L))
    }

    @Test
    fun kodeDaruratGrupDanStatusBenar() {
        val code = "8K9P2XM4V7WQL2N9ZBTR5E3CY8U1IOP4M6AS"
        assertEquals(36, code.length)
        assertEquals(
            listOf("8K9P2X", "M4V7WQ", "L2N9ZB", "TR5E3C", "Y8U1IO", "P4M6AS"),
            EmergencyCodeInput.grouped(code),
        )
        assertEquals(12, EmergencyCodeInput.correctCount(code.take(12), code))
        assertEquals(35, EmergencyCodeInput.correctCount(code.dropLast(1) + "Z", code))
        assertTrue(EmergencyCodeInput.isMatch(code, code))
        // Case-sensitive (TC-EE-04).
        assertFalse(EmergencyCodeInput.isMatch(code.lowercase(), code))
    }

    @Test
    fun inputKodeDaruratAntiPaste() {
        // Ketik manual satu karakter: diterima.
        assertEquals("A", EmergencyCodeInput.acceptChange("", "A"))
        assertEquals("AB", EmergencyCodeInput.acceptChange("A", "AB"))
        // Paste banyak karakter sekaligus: ditolak, nilai lama bertahan.
        assertEquals("", EmergencyCodeInput.acceptChange("", "ABC123"))
        assertEquals("A", EmergencyCodeInput.acceptChange("A", "ABC123XYZ"))
        // Penghapusan selalu boleh.
        assertEquals("A", EmergencyCodeInput.acceptChange("AB", "A"))
        assertEquals("", EmergencyCodeInput.acceptChange("AB", ""))
        // Karakter non-alfanumerik dan kelebihan panjang ditolak.
        assertEquals("A", EmergencyCodeInput.acceptChange("A", "A-"))
        assertEquals(
            "A".repeat(36),
            EmergencyCodeInput.acceptChange("A".repeat(36), "A".repeat(37)),
        )
    }
}
