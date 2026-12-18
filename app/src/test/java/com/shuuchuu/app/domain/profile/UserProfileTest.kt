package com.shuuchuu.app.domain.profile

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class UserProfileTest {

    @Test
    fun normalisasiNamaDanEmail() {
        assertEquals("Ardhi Imron", normalizeDisplayName("  Ardhi   Imron  "))
        assertEquals("ardhi@contoh.com", normalizeEmail("  ARDHI@Contoh.COM "))
    }

    @Test
    fun validasiFormProfil() {
        val valid = validateProfileForm("Ardhi", "ardhi@contoh.com")
        assertTrue(valid.isValid)
        assertNull(valid.nameError)
        assertNull(valid.emailError)

        val kosong = validateProfileForm("   ", "")
        assertFalse(kosong.isValid)
        assertNotNull(kosong.nameError)
        assertNotNull(kosong.emailError)

        assertNotNull(validateProfileForm("Ardhi", "bukan-email").emailError)
        assertNotNull(validateProfileForm("Ardhi", "a@b").emailError)
        assertNotNull(validateProfileForm("Ardhi", "a b@contoh.com").emailError)
        assertTrue(isValidEmail("nama.pertama+tag@sub.contoh.co.id"))
        assertFalse(isValidEmail("@contoh.com"))
    }

    @Test
    fun inisialAvatarFallback() {
        // Inisial = huruf pertama kata pertama + kata terakhir.
        assertEquals("AS", initialsOf("Ardhi Imron Sholihin"))
        assertEquals("A", initialsOf("Ardhi"))
        assertEquals("集", initialsOf("   "))
    }

    @Test
    fun syncStatusTidakDikenalJatuhKeLocalOnly() {
        assertEquals(SyncStatus.LOCAL_ONLY, SyncStatus.fromStoredName(null))
        assertEquals(SyncStatus.LOCAL_ONLY, SyncStatus.fromStoredName("CLOUD"))
        assertEquals(
            SyncStatus.LOCAL_ONLY,
            SyncStatus.fromStoredName("LOCAL_ONLY"),
        )
    }
}
