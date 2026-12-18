package com.shuuchuu.app.domain.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

class PresetValidationTest {

    private fun preset(
        focus: Int = 30,
        rest: Int = 5,
        reward: Int = 10,
        cooldown: Int = 2,
        cycles: Int = 1,
    ) = Preset(
        name = "Kustom",
        focusMin = focus,
        restMin = rest,
        rewardMin = reward,
        cooldownMin = cooldown,
        cyclesPerBlock = cycles,
    )

    /** TC-TM-01: batas atas/bawah preset kustom ditolak dengan pesan jelas. */
    @Test
    fun tcTm01_validasiBatasPresetKustom() {
        // Di luar batas: FOCUS 5/95, REST 1/20, REWARD 2/30, COOLDOWN 1/10.
        for (invalid in listOf(
            preset(focus = 5), preset(focus = 95),
            preset(rest = 1), preset(rest = 20),
            preset(reward = 2), preset(reward = 30),
            preset(cooldown = 1), preset(cooldown = 10),
        )) {
            assertFalse("Harus tidak sah: $invalid", invalid.isValid)
            assertTrue(invalid.validationErrors().isNotEmpty())
        }

        // Tepat di batas: sah.
        for (valid in listOf(
            preset(focus = 10), preset(focus = 90),
            preset(rest = 3), preset(rest = 15),
            preset(reward = 5), preset(reward = 20),
            preset(cooldown = 2), preset(cooldown = 5),
        )) {
            assertTrue("Harus sah: $valid -> ${valid.validationErrors()}", valid.isValid)
        }

        // PREPARE_SLEEP 15/120 ditolak, 30/90 sah.
        assertNotNull(validatePrepareSleepMinutes(15))
        assertNotNull(validatePrepareSleepMinutes(120))
        assertNull(validatePrepareSleepMinutes(30))
        assertNull(validatePrepareSleepMinutes(90))
        assertNull(validatePrepareSleepMinutes(60))
    }

    @Test
    fun requireValidMelemparDenganSeluruhPelanggaran() {
        try {
            preset(focus = 5, rest = 1).requireValid()
            fail("Preset tidak sah harus melempar IllegalArgumentException")
        } catch (expected: IllegalArgumentException) {
            assertTrue(expected.message!!.contains("belajar"))
            assertTrue(expected.message!!.contains("istirahat"))
        }
    }

    @Test
    fun presetBawaanSahDanTotalnyaBenar() {
        val byName = Preset.BUILT_INS.associateBy { it.name }
        assertEquals(setOf("Anti-Mager", "Harian", "Blok"), byName.keys)
        assertTrue(Preset.BUILT_INS.all { it.isValid && it.isBuiltIn })

        assertEquals(20, byName.getValue("Anti-Mager").totalBlockMinutes)
        assertEquals(10, byName.getValue("Anti-Mager").totalFocusMinutes)
        assertEquals(47, byName.getValue("Harian").totalBlockMinutes)
        assertEquals(30, byName.getValue("Harian").totalFocusMinutes)
        assertEquals(92, byName.getValue("Blok").totalBlockMinutes)
        assertEquals(60, byName.getValue("Blok").totalFocusMinutes)
    }
}
