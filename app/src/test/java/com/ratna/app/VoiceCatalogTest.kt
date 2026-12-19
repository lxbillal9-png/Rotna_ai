package com.ratna.app

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class VoiceCatalogTest {
    @Test fun allThirtyRealVoicesNoDuplicates() {
        val names = VoiceCatalog.entries.map { it.name }
        assertEquals(30, names.size)
        assertEquals(30, names.toSet().size)
        assertEquals(Prefs.ALL_VOICES.toSet(), names.toSet())   // নতুন কোনো ID নেই
    }
    @Test fun friendlyAndProfessionalAreTen() {
        assertEquals(10, VoiceCatalog.entries.count { it.friendly })
        assertEquals(10, VoiceCatalog.entries.count { it.professional })
        assertEquals(0, VoiceCatalog.entries.count { it.friendly && it.professional })
    }
    @Test fun demoNamesAreExclusive() {
        assertTrue(VoiceCatalog.FEMALE_DEMO.contains("রত্না"))
        assertFalse(VoiceCatalog.FEMALE_DEMO.contains("বিল্লাল"))
        assertTrue(VoiceCatalog.MALE_DEMO.contains("বিল্লাল"))
        assertFalse(VoiceCatalog.MALE_DEMO.contains("রত্না"))
        VoiceCatalog.entries.forEach {
            val t = VoiceCatalog.demoText(it)
            if (it.gender == VoiceCatalog.Gender.FEMALE) assertFalse(t.contains("বিল্লাল")) else assertFalse(t.contains("রত্না"))
        }
    }
    @Test fun oldMaleVoicesStayMale() {
        Prefs.MALE_VOICES.forEach { assertTrue(Prefs.isMaleVoice(it)) }
    }
}
