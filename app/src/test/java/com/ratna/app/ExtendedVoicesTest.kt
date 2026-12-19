package com.ratna.app

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ExtendedVoicesTest {
    private val body = """{"voices":[
      {"type":"prebuilt","id":"Puck","displayName":"Puck"},
      {"type":"prebuilt","id":"bn-bd-voice-1","displayName":"X","languageCode":"bn-BD","accent":"Bangladeshi"},
      {"type":"prompted","id":"voice_abc123"},
      {"type":"prebuilt","display_name":"Alt","language_code":"bn-BD"},
      {"type":"prebuilt","id":"bn-bd-voice-1"}
    ]}"""

    @Test fun parseSkipsCoreCustomAndDuplicates() {
        val skip = VoiceCatalog.entries.map { it.name }.toSet()
        val l = ExtendedVoices.parse(body, VoiceCatalog.Gender.FEMALE, skip)
        assertEquals(listOf("bn-bd-voice-1", "Alt"), l.map { it.id })
        assertEquals("bn-BD", l[0].lang)
    }
    @Test fun jsonRoundTrip() {
        val l = ExtendedVoices.parse(body, VoiceCatalog.Gender.MALE, emptySet())
        val back = ExtendedVoices.fromJson(ExtendedVoices.toJson(l))
        assertEquals(l.map { it.id }, back.map { it.id })
        assertTrue(back.all { it.gender == VoiceCatalog.Gender.MALE })
    }
    @Test fun urlUsesPrebuiltAndGenderFilter() {
        val u = ExtendedVoices.listUrl("female", "bn-BD", 25)
        assertTrue(u.contains("type=prebuilt") && u.contains("gender=female") && u.contains("language_code=bn-BD"))
    }
    @Test fun extendedVoicesGetFourLiveModelFirst() {
        assertEquals("gemini-4-live", Prefs.liveModelsFor("some-ext-voice", listOf("a", "b")).first())
        assertEquals(listOf("a", "b"), Prefs.liveModelsFor("Puck", listOf("a", "b")))
    }
}
