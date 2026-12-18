package com.shuuchuu.app.domain.engine

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class EmergencyCodeGeneratorTest {

    @Test
    fun kode36KarakterAlfanumerik() {
        val generator = EmergencyCodeGenerator()
        repeat(50) {
            val code = generator.generate()
            assertEquals(36, code.length)
            assertTrue(EmergencyCodeGenerator.isValidFormat(code))
            assertTrue(code.all { it in 'A'..'Z' || it in '0'..'9' })
        }
    }

    @Test
    fun sumberAcakBisaDiInjectUntukTestDeterministik() {
        var next = 0
        val generator = EmergencyCodeGenerator(
            RandomSource { bound -> (next++ % bound) },
        )
        val code = generator.generate()
        // Indeks 0..35 memetakan persis ke alfabet A-Z0-9.
        assertEquals(EmergencyCodeGenerator.ALPHABET, code)
    }

    @Test
    fun formatTidakSahDitolak() {
        assertFalse(EmergencyCodeGenerator.isValidFormat(""))
        assertFalse(EmergencyCodeGenerator.isValidFormat("ABC123"))
        assertFalse(EmergencyCodeGenerator.isValidFormat("a".repeat(36)))
        assertFalse(EmergencyCodeGenerator.isValidFormat("!".repeat(36)))
        assertTrue(EmergencyCodeGenerator.isValidFormat("A1".repeat(18)))
    }
}
