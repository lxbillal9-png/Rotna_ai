package com.ratna.app

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** মধুর আবেগি কণ্ঠ: prompt-এর সীমা, আবেগ ধরা, অফলাইন TTS সুর (JVM)। */
class SweetVoiceTest {

    @Test fun promptHasCareScoldSulkAndLimits() {
        val p = SweetVoice.PROMPT
        // যত্নের ধমক ও অল্প অভিমান
        assertTrue(p.contains("এটা কেন করলে"))
        assertTrue(p.contains("অভিমান"))
        assertTrue(p.contains("আদর"))
        // সত্য যাচাই
        assertTrue(p.contains("সত্য যাচাই"))
        // সীমা: অপমান/ভয়/দীর্ঘ নীরবতা নয়, জরুরিতে বন্ধ, মানুষ দাবি নয়
        assertTrue(p.contains("অপমান"))
        assertTrue(p.contains("দীর্ঘ নীরবতা"))
        assertTrue(p.contains("জরুরি"))
        assertTrue(p.contains("নিজেকে মানুষ"))
        // আঞ্চলিক নীতি অক্ষত
        assertTrue(p.contains("আঞ্চলিক"))
    }

    @Test fun defaultVoiceIsSweetAndListedFirst() {
        assertEquals("Sulafat", Prefs.DEFAULT_VOICE)
        assertEquals("Sulafat", Prefs.ALL_VOICES.first())
        assertEquals("Sulafat", Prefs.FEMALE_VOICES.first())
        // পুরোনো কণ্ঠগুলো তালিকায় আছেই (ফিরে যাওয়া যায়)
        assertTrue("Leda" in Prefs.ALL_VOICES)
        assertTrue("Puck" in Prefs.ALL_VOICES)
        assertEquals(30, Prefs.ALL_VOICES.size)
    }

    @Test fun emotionDetectorFindsScoldAndCare() {
        assertEquals(Emotion.SCOLD, EmotionDetector.detect("এটা কেন করলে? কতবার বলেছি!", 1))
        assertEquals(Emotion.LOVE, EmotionDetector.detect("আমি পাশে আছি, কোথাও যাচ্ছি না", 1))
        assertEquals(Emotion.SAD, EmotionDetector.detect("আহা, মন খারাপ হয়ে গেল", 1))
        // ব্যবহারকারীর ধমক-রাগে রত্না সহানুভূতির ভাব ধরে
        assertEquals(Emotion.WORRY, EmotionDetector.detect("এটা কেন করলে?", 0))
    }

    @Test fun prosodyByEmotionKeepsGenderBase() {
        val neutralF = SweetVoice.prosody(null, male = false, arabic = false)
        assertEquals(1.04f, neutralF.pitch, 0.001f)
        assertEquals(0.94f, neutralF.rate, 0.001f)

        val sad = SweetVoice.prosody(Emotion.SAD, male = false, arabic = false)
        assertTrue(sad.pitch < neutralF.pitch)
        assertTrue(sad.rate < neutralF.rate)

        val happy = SweetVoice.prosody(Emotion.HAPPY, male = false, arabic = false)
        assertTrue(happy.pitch > neutralF.pitch)
        assertTrue(happy.rate > neutralF.rate)

        val scold = SweetVoice.prosody(Emotion.SCOLD, male = false, arabic = false)
        assertTrue(scold.pitch > neutralF.pitch)   // দৃঢ়
        assertTrue(scold.rate < neutralF.rate)     // তাড়াহুড়ো নয়

        // ছেলের কণ্ঠের মূল pitch নিচুই থাকে
        val maleNeutral = SweetVoice.prosody(null, male = true, arabic = false)
        assertEquals(0.88f, maleNeutral.pitch, 0.001f)
        val maleSad = SweetVoice.prosody(Emotion.CRY, male = true, arabic = false)
        assertTrue(maleSad.pitch < maleNeutral.pitch)
    }

    @Test fun arabicReadingNotDistortedByEmotion() {
        for (e in Emotion.values()) {
            val p = SweetVoice.prosody(e, male = false, arabic = true)
            assertEquals(1.04f, p.pitch, 0.001f)
            assertEquals(0.85f, p.rate, 0.001f)
        }
    }

    @Test fun prosodyAlwaysWithinSafeRange() {
        for (e in Emotion.values().toList() + listOf<Emotion?>(null)) {
            for (male in listOf(true, false)) {
                for (arabic in listOf(true, false)) {
                    val p = SweetVoice.prosody(e, male, arabic)
                    assertTrue(p.pitch in 0.75f..1.15f)
                    assertTrue(p.rate in 0.78f..1.05f)
                }
            }
        }
    }
}
