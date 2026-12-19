package com.ratna.app

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Calendar

class AiCallParserTest {
    private fun hourOf(ms: Long) = Calendar.getInstance().apply { timeInMillis = ms }.get(Calendar.HOUR_OF_DAY)

    @Test fun nightTenPm() {
        val now = Calendar.getInstance().apply { set(2026, Calendar.DECEMBER, 19, 9, 0, 0) }.timeInMillis
        val r = AiCallParser.parse("রত্না, রাত ১০টায় আমাকে কল করো।", now)
        assertNotNull(r)
        assertEquals(22, hourOf(r!!.at))
        assertEquals("NONE", r.repeat)
        assertTrue(r.at > now)
    }

    @Test fun dailyRepeat() {
        val r = AiCallParser.parse("প্রতিদিন সকাল ৭টায় আমাকে কল করো")
        assertNotNull(r)
        assertEquals("DAILY", r!!.repeat)
        assertEquals(7, hourOf(r.at))
    }

    @Test fun contactCallIsNotScheduled() {
        assertNull(AiCallParser.parse("আব্বুকে কল করো রাত ১০টায়"))
    }

    @Test fun noTimeNoSchedule() {
        assertNull(AiCallParser.parse("আমাকে কল করো"))
    }

    @Test fun relativeEnglish() {
        val now = System.currentTimeMillis()
        val r = AiCallParser.parse("call me in 10 minutes", now)
        assertNotNull(r)
        assertTrue(r!!.at - now in 9 * 60_000L..11 * 60_000L)
    }

    @Test fun nextAfterDailyAndWeekly() {
        val base = Calendar.getInstance().apply { set(2026, Calendar.JANUARY, 1, 22, 0, 0) }.timeInMillis
        val now = Calendar.getInstance().apply { set(2026, Calendar.JANUARY, 3, 12, 0, 0) }.timeInMillis
        val d = AiCalls.nextAfter(base, "DAILY", now)
        assertEquals(3, Calendar.getInstance().apply { timeInMillis = d }.get(Calendar.DAY_OF_MONTH))
        val w = AiCalls.nextAfter(base, "WEEKLY", now)
        assertEquals(8, Calendar.getInstance().apply { timeInMillis = w }.get(Calendar.DAY_OF_MONTH))
        assertEquals(-1L, AiCalls.nextAfter(base, "NONE", now))
    }
}
