package com.ratna.app

/**
 * Voice Studio-র কণ্ঠ-তালিকা। এখানে নতুন কোনো Voice ID বানানো হয়নি: ৩০টি নামই
 * Prefs.VOICE_STYLE-এ আগে থেকে থাকা Gemini Live prebuilt voice-এর নাম।
 *
 * ছেলে/মেয়ে চিহ্ন: Google-এর একই নামের কণ্ঠগুলোর প্রকাশিত তালিকা অনুযায়ী (অনানুষ্ঠানিক;
 * Gemini Live API নিজে লিঙ্গ জানায় না)। বাস্তব কণ্ঠ শুনে যাচাই এখনো হয়নি।
 * Friendly/Professional = Google-এর দেওয়া স্টাইল-বর্ণনা (Prefs.VOICE_STYLE) থেকে বাছাই।
 * এই ফাইলে Android API নেই, তাই JVM টেস্টে সরাসরি চলে।
 */
object VoiceCatalog {

    enum class Gender { FEMALE, MALE }

    class Entry(val name: String, val gender: Gender, val friendly: Boolean, val professional: Boolean)

    const val FEMALE_WHO = "রত্না"
    const val MALE_WHO = "বিল্লাল"

    const val FEMALE_DEMO =
        "আসসালামু আলাইকুম! আমি রত্না। আমি তোমার AI Assistant। আমি তোমার সঙ্গে বাংলায় কথা বলতে পারি, " +
        "প্রশ্নের উত্তর দিতে পারি, ফোনের বিভিন্ন কাজ করতে সাহায্য করতে পারি এবং তোমার ডিজিটাল বন্ধু হতে পারি। " +
        "আমার কণ্ঠ কেমন লাগছে?"

    const val MALE_DEMO =
        "আসসালামু আলাইকুম! আমার নাম বিল্লাল। আমি একজন AI Voice Assistant। আমি তোমার সঙ্গে কথা বলতে পারি, " +
        "বিভিন্ন প্রশ্নের উত্তর দিতে পারি, সফটওয়্যার তৈরি করতে পারি, কোডিং করতে পারি এবং প্রযুক্তিগত কাজে সাহায্য করতে পারি। " +
        "আমি আরও অনেক কাজ করতে পারি। আমার কণ্ঠ কেমন লাগছে?"

    private fun f(n: String, friendly: Boolean = false, pro: Boolean = false) = Entry(n, Gender.FEMALE, friendly, pro)
    private fun m(n: String, friendly: Boolean = false, pro: Boolean = false) = Entry(n, Gender.MALE, friendly, pro)

    val entries: List<Entry> = listOf(
        // মেয়ে (১৪)
        f("Sulafat", friendly = true), f("Leda", friendly = true), f("Zephyr", friendly = true),
        f("Laomedeia", friendly = true), f("Aoede"), f("Callirrhoe"), f("Autonoe"), f("Vindemiatrix"),
        f("Achernar"), f("Pulcherrima"), f("Kore", pro = true), f("Gacrux", pro = true),
        f("Erinome", pro = true), f("Despina", pro = true),
        // ছেলে (১৬)
        m("Achird", friendly = true), m("Zubenelgenubi", friendly = true), m("Sadachbia", friendly = true),
        m("Puck", friendly = true), m("Fenrir", friendly = true), m("Umbriel", friendly = true),
        m("Charon", pro = true), m("Rasalgethi", pro = true), m("Orus", pro = true), m("Alnilam", pro = true),
        m("Schedar", pro = true), m("Sadaltager", pro = true), m("Algenib"), m("Algieba"),
        m("Enceladus"), m("Iapetus")
    )

    fun find(name: String): Entry? = entries.firstOrNull { it.name == name }
    fun isMale(name: String): Boolean = find(name)?.gender == Gender.MALE
    fun demoText(e: Entry): String = if (e.gender == Gender.FEMALE) FEMALE_DEMO else MALE_DEMO
    fun demoWho(e: Entry): String = if (e.gender == Gender.FEMALE) FEMALE_WHO else MALE_WHO

    /** ভবিষ্যৎ আঞ্চলিক কণ্ঠের জায়গা — এখনো কোনো আলাদা কণ্ঠ নেই */
    val REGIONAL_SLOTS: List<Pair<String, String>> = listOf(
        "sylheti" to "সিলেটি", "barishal" to "বরিশালী", "chattogram" to "চাটগাঁইয়া"
    )
}
