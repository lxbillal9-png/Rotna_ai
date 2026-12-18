package com.ratna.app

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** ফোন-কমান্ড পার্সিং (বাংলা/Banglish/English) — JVM ইউনিট টেস্ট। */
class PhoneCmdCoreTest {

    private fun eq(input: String, tool: String, arg: String) {
        val r = PhoneCmdCore.parse(input)
        assertEquals("$input tool", tool, r?.tool)
        assertEquals("$input arg", arg, r?.arg)
    }

    @Test fun navigationAndScroll() {
        eq("পেছনে যাও", "press", "back")
        eq("হোমে যাও", "press", "home")
        eq("আরো নিচে", "scroll", "down")
        eq("scroll up", "scroll", "up")
        eq("স্ক্রিনে কী আছে", "read_screen", "")
    }

    @Test fun openAndCloseApp() {
        eq("ফেসবুকটা খোলো", "open_app", "ফেসবুক")
        eq("হোয়াটসঅ্যাপ চালু করো", "open_app", "হোয়াটসঅ্যাপ")
        eq("open whatsapp please", "open_app", "whatsapp")
        // আগের ভুল: norm শেষের "করো" মুছে দিত বলে বন্ধ-কমান্ড কখনো মিলত না
        eq("ফেসবুক বন্ধ করো", "force_stop_app", "ফেসবুক")
        eq("whatsapp bondho koro", "force_stop_app", "whatsapp")
    }

    @Test fun typeTapCall() {
        eq("লেখো আসসালামু আলাইকুম", "type_text", "আসসালামু আলাইকুম")
        eq("Send বাটনে ক্লিক করো", "tap_text", "send")
        eq("আম্মুকে কল করো", "call", "আম্মু")
        eq("amma ke call koro", "call", "amma")
    }

    @Test fun notCommandsGoToAi() {
        assertNull(PhoneCmdCore.parse("আজ আবহাওয়া কেমন"))
        assertNull(PhoneCmdCore.parse("তুমি কেমন আছো"))
        assertNull(PhoneCmdCore.parse(""))
    }
}
