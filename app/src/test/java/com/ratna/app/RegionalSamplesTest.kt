package com.ratna.app

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * আঞ্চলিক নমুনা-ডেটাবেসের ইউনিট টেস্ট (JVM; Android ছাড়াই)।
 * চালাতে: gradle testDebugUnitTest
 * গুরুত্বপূর্ণ: এগুলো ডেটার কাঠামো, সততা ও যুক্তি পরীক্ষা করে — ভাষার ভুদ্ধতা নয়। ভুদ্ধতা যাচাই নেটিভ বক্তার কাজ।
 */
class RegionalSamplesTest {

    private fun load(id: String): RegionalSampleSet {
        val f = File("src/main/assets/regional/samples_$id.json")
        assertTrue("ফাইল নেই: ${f.absolutePath}", f.exists())
        return RegionalSampleCore.parse(f.readText(Charsets.UTF_8))
    }

    private fun commonChecks(id: String, minSamples: Int) {
        val set = load(id)
        assertTrue("$id: নমুনা কম", set.samples.size >= minSamples)
        assertTrue("$id: variants নেই", set.variants.isNotEmpty())
        assertTrue("$id: stt_hints নেই", set.sttHints.isNotEmpty())
        for (s in set.samples) {
            assertTrue("${s.id}: regional ফাঁকা", s.regional.isNotBlank())
            assertTrue("${s.id}: standard ফাঁকা", s.standard.isNotBlank())
            assertTrue("${s.id}: english ফাঁকা", s.english.isNotBlank())
            assertTrue("${s.id}: intent ফাঁকা", s.intent.isNotBlank())
            assertTrue("${s.id}: confidence", s.confidence in setOf("high", "medium", "low"))
            // সততা: নেটিভ-পর্যালোচনা ছাড়া কিছুই verified নয়
            if (s.verified) assertEquals("${s.id}: যাচাই ছাড়া verified", "native_reviewed", s.source)
            assertEquals(s.id, s.verified, s.verificationStatus == "verified")
            assertFalse("${s.id}: alt_spelling মূলের সমান", s.altSpellings.any { RegionalSampleCore.normalize(it, emptyMap()) == RegionalSampleCore.normalize(s.regional, emptyMap()) })
        }
        assertTrue("$id: ডুপ্লিকেট নমুনা ${RegionalSampleCore.duplicates(set)}", RegionalSampleCore.duplicates(set).isEmpty())
        for ((v, c) in set.variants) assertTrue("variant $v → $c", v.isNotBlank() && c.isNotBlank() && v != c)
        val cats = set.samples.map { it.category }.toSet()
        for (need in listOf("greeting", "sentence", "qa", "convo", "emotion", "phone")) assertTrue("$id: $need বিভাগ নেই", need in cats)
        for (s in set.samples.filter { it.category == "phone" }) assertNotNull("${s.id}: command নেই", s.cmdTool)
    }

    @Test fun sylheti_database_is_valid() {
        commonChecks("sylheti", 60)
        val set = load("sylheti")
        // বানান-ভেদ স্বাভাবিকীকরণ
        assertEquals("বালা আছি", RegionalSampleCore.normalize("ভালা আছি", set.variants))
        // হুবহু আঞ্চলিক ফোন-কমান্ড
        val c = RegionalSampleCore.commandSample(set, "হোয়াটসঅ্যাপ খুলি দেও")
        assertNotNull(c); assertEquals("open_app", c!!.cmdTool)
        assertEquals("press", RegionalSampleCore.commandSample(set, "পিছে যাও!")!!.cmdTool)
        // সংশ্লিষ্ট নমুনা খোঁজা
        assertTrue(RegionalSampleCore.retrieve(set, "কিতা অইছে আজ", 3).isNotEmpty())
    }

    @Test fun barishal_database_is_valid() {
        commonChecks("barishal", 60)
        val set = load("barishal")
        assertEquals("ক্যামনে অইলো", RegionalSampleCore.normalize("কেমনে অইলো", set.variants))
        assertNotNull(RegionalSampleCore.commandSample(set, "ইউটিউব ইট্টু খোলো"))
        assertNotNull(RegionalSampleCore.commandSample(set, "ইউটিউব এট্টু খোলো")) // বানান-ভেদ
        assertTrue(RegionalSampleCore.retrieve(set, "ক্যান যাও নাই", 3).isNotEmpty())
    }

    @Test fun chattogram_database_is_valid() {
        commonChecks("chattogram", 15)
        val set = load("chattogram")
        assertNotNull(RegionalSampleCore.commandSample(set, "আঁর লাগি স্ক্রিন পড়ো"))
        // দুর্বল ভাষা: সব নমুনা 'low' — মিথ্যা আত্মবিশ্বাস দেখানো যাবে না
        assertTrue(set.samples.all { it.confidence == "low" })
    }

    @Test fun no_duplicate_sample_across_languages() {
        val seen = HashMap<String, String>()
        for (id in listOf("sylheti", "barishal", "chattogram")) for (s in load(id).samples) {
            val n = RegionalSampleCore.normalize(s.regional, emptyMap())
            assertNull("ভাষাভেদে ডুপ্লিকেট: ${s.id} = ${seen[n]}", seen[n])
            seen[n] = s.id
        }
    }

    @Test fun unknown_text_has_safe_fallback() {
        val set = load("sylheti")
        assertTrue(RegionalSampleCore.retrieve(set, "xyz কিছুই অজানা শব্দ", 3).isEmpty())
        assertNull(RegionalSampleCore.commandSample(set, "এটা কোনো নমুনা নয়"))
        assertNull(RegionalSampleCore.commandSample(set, ""))
    }

    // সংগতি: নমুনা-ফাইলের ভাষা-আইডি RegionalCore.IDS-এর সঙ্গে মেলে (V38 আইডি-ব্যবস্থা অক্ষত)
    @Test fun sample_language_ids_match_regional_core() {
        for (id in listOf("sylheti", "barishal", "chattogram")) {
            assertTrue("$id: RegionalCore.IDS-এ নেই", RegionalCore.IDS.contains(id))
            assertTrue(RegionalCore.isDialect(id))
            assertEquals(id, load(id).language)
        }
        assertEquals("standard", RegionalCore.validId("syl")) // পুরোনো V39 আইডি এখন বৈধ নয়
    }
}
