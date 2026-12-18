package com.ratna.app

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.util.zip.GZIPInputStream

/** ইসলামিক লাইব্রেরির ইউনিট টেস্ট (JVM): কমান্ড পার্সার, সংখ্যা, bundle ডেটা। */
class IslamicCoreTest {

    @Test fun totalAyahs() {
        assertEquals(6236, IslamicCore.AYAH_COUNT.sum())
        assertEquals(114, IslamicCore.SURAH_BN.size)
        assertEquals(262, IslamicCore.globalOf(2, 255))
        assertEquals(6236, IslamicCore.globalOf(114, 6))
    }

    @Test fun commands() {
        val c1 = IslamicCore.parse("রত্না সূরা ইয়াসিন পড়ো")
        assertEquals(IslamicCore.Cmd.PLAY_SURAH, c1.type)
        assertEquals(36, c1.surah)
        val c2 = IslamicCore.parse("সূরা বাকারা ২৫৫ আয়াতের অর্থ শোনাও")
        assertEquals(IslamicCore.Cmd.AYAH_MEANING, c2.type)
        assertEquals(2, c2.surah); assertEquals(255, c2.ayah)
        val c3 = IslamicCore.parse("সহিহ বুখারির নামাজের হাদিস শোনাও")
        assertEquals(IslamicCore.Cmd.HADITH, c3.type)
        assertEquals("bukhari", c3.collection)
        assertEquals(IslamicCore.Cmd.STOP_AUDIO, IslamicCore.parse("পড়া বন্ধ করো").type)
        assertEquals(IslamicCore.Cmd.NEXT_AYAH, IslamicCore.parse("পরের আয়াত শোনাও").type)
        assertEquals(IslamicCore.Cmd.NONE, IslamicCore.parse("আজ আবহাওয়া কেমন").type)
    }

    @Test fun voiceReadingCommands() {
        // রত্নার নিজের কণ্ঠে পাঠ বনাম ক্বারির তিলাওয়াত (Library player)
        val ar = IslamicCore.parse("রত্না, সূরা ফাতিহা বলো।")
        assertEquals(IslamicCore.Cmd.READ_SURAH, ar.type)
        assertEquals(1, ar.surah)
        assertEquals(IslamicCore.VoiceMode.ARABIC, ar.mode)
        val bn = IslamicCore.parse("সূরা ফাতিহার বাংলা অর্থ বলো।")
        assertEquals(IslamicCore.Cmd.READ_MEANING, bn.type)
        assertEquals(IslamicCore.VoiceMode.BENGALI, bn.mode)
        val both = IslamicCore.parse("সূরা ফাতিহা আর বাংলা অর্থ দুটোই বলো।")
        assertEquals(IslamicCore.Cmd.READ_SURAH, both.type)
        assertEquals(IslamicCore.VoiceMode.BOTH, both.mode)
        assertEquals(IslamicCore.Cmd.STOP_AUDIO, IslamicCore.parse("থামো").type)
        assertEquals(IslamicCore.Cmd.REPEAT, IslamicCore.parse("আবার পড়ো").type)
        assertEquals(IslamicCore.Cmd.NEXT_AYAH, IslamicCore.parse("পরের আয়াত").type)
        assertEquals(IslamicCore.Cmd.PLAY_SURAH, IslamicCore.parse("সূরা ইয়াসিন পড়ো").type)
        // Both মোডে প্রতি আয়াতে আরবি তারপর বাংলা segment
        val segs = IslamicCore.surahSegments(
            listOf(arrayOf("AR1", "BN1", "1:1"), arrayOf("AR2", "BN2", "1:2")),
            IslamicCore.VoiceMode.BOTH, "")
        assertEquals(listOf("ar", "bn", "ar", "bn"), segs.map { it.lang })
        val q = IslamicCore.VoiceQueue(segs)
        q.start()
        assertTrue(q.nextAyah())
        assertEquals("AR2", q.current()!!.text)
    }

    @Test fun grades() {
        assertEquals("SAHIH", IslamicCore.gradeClass("Al-Albani: Sahih"))
        assertEquals("DAIF", IslamicCore.gradeClass("Al-Albani: Daif"))
        assertEquals("MIXED", IslamicCore.gradeClass("A: Sahih; B: Daif"))
        assertEquals("UNKNOWN", IslamicCore.gradeClass(""))
    }

    @Test fun bundledQuranData() {
        val f = File("src/main/assets/islamic/quran.tsv.gzip")
        assertTrue("quran asset নেই: ${f.absolutePath}", f.exists())
        var lines = 0
        val juz = HashSet<Int>()
        GZIPInputStream(f.inputStream()).bufferedReader(Charsets.UTF_8).useLines { seq ->
            seq.forEach { line ->
                val p = line.split('\t')
                assertTrue("bad line", p.size >= 6)
                assertTrue("empty arabic", p[4].isNotBlank())
                assertTrue("empty bengali", p[5].isNotBlank())
                juz.add(p[3].toInt())
                lines++
            }
        }
        assertEquals(6236, lines)
        assertEquals((1..30).toSet(), juz)
        assertFalse(IslamicCore.isIslamicQuestion("আজ বৃষ্টি হবে কি"))
        assertTrue(IslamicCore.isIslamicQuestion("কুরআনে ধৈর্য সম্পর্কে কী আছে"))
    }
}
