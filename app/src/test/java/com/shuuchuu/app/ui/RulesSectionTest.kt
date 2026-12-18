package com.shuuchuu.app.ui

import com.shuuchuu.app.domain.model.ThemeMode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class RulesSectionTest {

    @Test
    fun urutanHubAkunPresetDiAtas() {
        // Keluhan user: preset terkubur di bawah daftar aplikasi.
        // Akun paling atas, preset kedua — keduanya 1 tap dari hub.
        assertEquals(RulesSection.AKUN, RulesSection.entries[0])
        assertEquals(RulesSection.PRESET, RulesSection.entries[1])
        assertEquals(8, RulesSection.entries.size)
    }

    @Test
    fun backHanyaDitanganiDiSubHalaman() {
        assertFalse(shouldHandleRulesBack(null))
        RulesSection.entries.forEach { section ->
            assertTrue(shouldHandleRulesBack(section))
        }
    }

    @Test
    fun ringkasanHubDariDataNyata() {
        assertEquals("Buat profil lokal", RulesHubSummary.akun(null, null))
        assertEquals(
            "Ardhi · ardhi@contoh.com",
            RulesHubSummary.akun("Ardhi", "ardhi@contoh.com"),
        )
        assertEquals("3 preset bawaan", RulesHubSummary.preset(3, 0))
        assertEquals("3 bawaan + 2 kustom", RulesHubSummary.preset(3, 2))
        assertEquals(
            "120 aplikasi · 5 diblokir · 2 notifikasi ditahan",
            RulesHubSummary.aplikasi(
                loading = false,
                installedCount = 120,
                blockedCount = 5,
                mutedCount = 2,
            ),
        )
        assertEquals(
            "Semua nonaktif",
            RulesHubSummary.penguncian(
                focusGate = false, flipPhone = false, dnd = false,
            ),
        )
        assertEquals(
            "Focus Gate · DND aktif",
            RulesHubSummary.penguncian(
                focusGate = true, flipPhone = false, dnd = true,
            ),
        )
        assertEquals("Nonaktif", RulesHubSummary.tidur(false, 23, 0))
        assertEquals("Aktif · tidur 23:00", RulesHubSummary.tidur(true, 23, 0))
        assertEquals(
            "3/7 aktif · mode terbatas",
            RulesHubSummary.izin(
                grantedCount = 3, totalCount = 7, coreComplete = false,
            ),
        )
        assertEquals(
            "7/7 aktif",
            RulesHubSummary.izin(
                grantedCount = 7, totalCount = 7, coreComplete = true,
            ),
        )
        assertEquals("Sumi (Gelap)", RulesHubSummary.tema(ThemeMode.DARK))
        assertEquals("Sistem", RulesHubSummary.tema(ThemeMode.SYSTEM))
    }
}
