package com.shuuchuu.app.domain.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Kontrak tema onboarding/root: pengguna baru dan setelah Hapus Semua
 * Data (kunci tema kosong) mulai dari Sistem (keputusan user
 * 2026-12-18); preferensi tersimpan
 * pengguna lama menang; tema tampil mengikuti mode terpilih persis.
 */
class ThemeSelectionPolicyTest {

    @Test
    fun penggunaBaruMulaiDariSistem() {
        assertEquals(ThemeMode.SYSTEM, ThemeSelectionPolicy.initialTheme(null))
    }

    @Test
    fun setelahWipeKunciKosongKembaliSistem() {
        // Wipe mengosongkan DataStore: nama tersimpan null/kosong/aneh
        // tidak boleh mewarisi tema lama (mis. Sumi) ke onboarding.
        assertEquals(ThemeMode.SYSTEM, ThemeSelectionPolicy.initialTheme(null))
        assertEquals(ThemeMode.SYSTEM, ThemeSelectionPolicy.initialTheme(""))
        assertEquals(ThemeMode.SYSTEM, ThemeSelectionPolicy.initialTheme("TEMA_ANEH"))
    }

    @Test
    fun preferensiTersimpanMenang() {
        assertEquals(ThemeMode.DARK, ThemeSelectionPolicy.initialTheme("DARK"))
        assertEquals(ThemeMode.LIGHT, ThemeSelectionPolicy.initialTheme("LIGHT"))
        assertEquals(ThemeMode.SYSTEM, ThemeSelectionPolicy.initialTheme("SYSTEM"))
    }

    @Test
    fun temaTampilMengikutiModeTerpilih() {
        assertTrue(ThemeSelectionPolicy.resolveDarkTheme(ThemeMode.DARK, systemInDarkTheme = false))
        assertTrue(ThemeSelectionPolicy.resolveDarkTheme(ThemeMode.DARK, systemInDarkTheme = true))
        assertFalse(ThemeSelectionPolicy.resolveDarkTheme(ThemeMode.LIGHT, systemInDarkTheme = true))
        assertFalse(ThemeSelectionPolicy.resolveDarkTheme(ThemeMode.LIGHT, systemInDarkTheme = false))
        assertTrue(ThemeSelectionPolicy.resolveDarkTheme(ThemeMode.SYSTEM, systemInDarkTheme = true))
        assertFalse(ThemeSelectionPolicy.resolveDarkTheme(ThemeMode.SYSTEM, systemInDarkTheme = false))
    }
}
