import com.ratna.app.PhoneCmdCore;

/** PhoneCmdCore JVM টেস্ট (শুধু JDK): বাংলা/Banglish/English ফোন-কমান্ড পার্সিং। */
public class PhoneCmdTest {
    static int pass = 0, fail = 0;

    static void eq(String input, String tool, String arg) {
        PhoneCmdCore.Result r = PhoneCmdCore.parse(input);
        boolean ok = r != null && r.tool.equals(tool) && r.arg.equals(arg);
        if (ok) pass++; else { fail++; System.out.println("FAIL: '" + input + "' -> " + r + " (want " + tool + "(" + arg + "))"); }
    }

    static void none(String input) {
        PhoneCmdCore.Result r = PhoneCmdCore.parse(input);
        if (r == null) pass++; else { fail++; System.out.println("FAIL(none): '" + input + "' -> " + r); }
    }

    public static void main(String[] a) {
        // নেভিগেশন
        eq("পেছনে যাও", "press", "back");
        eq("রত্না, ব্যাক করো", "press", "back");
        eq("go back please", "press", "back");
        eq("হোমে যাও", "press", "home");
        eq("home screen", "press", "home");
        eq("রিসেন্ট অ্যাপস", "press", "recents");
        // স্ক্রল
        eq("নিচে স্ক্রল করো", "scroll", "down");
        eq("আরো নিচে", "scroll", "down");
        eq("scroll up", "scroll", "up");
        eq("upore scroll koro", "scroll", "up");
        // স্ক্রিন পড়া
        eq("স্ক্রিনে কী আছে", "read_screen", "");
        eq("screen poro", "read_screen", "");
        // অ্যাপ খোলা (প্রত্যয়সহ)
        eq("ফেসবুক খোলো", "open_app", "ফেসবুক");
        eq("ফেসবুকটা খোলো", "open_app", "ফেসবুক");
        eq("হোয়াটসঅ্যাপ চালু করো", "open_app", "হোয়াটসঅ্যাপ");
        eq("open whatsapp please", "open_app", "whatsapp");
        eq("youtube kholo", "open_app", "youtube");
        eq("রত্না ইউটিউবটা খুলে দাও", "open_app", "ইউটিউব");
        // অ্যাপ বন্ধ — আগের ভুল: "করো" মুছে যাওয়ায় কখনো মিলত না
        eq("ফেসবুক বন্ধ করো", "force_stop_app", "ফেসবুক");
        eq("whatsapp bondho koro", "force_stop_app", "whatsapp");
        eq("close facebook", "force_stop_app", "facebook");
        // লিংক
        eq("youtube.com খোলো", "open_url", "youtube.com");
        eq("open https://example.com", "open_url", "https://example.com");
        // টাইপ
        eq("type hello world", "type_text", "hello world");
        eq("লেখো আসসালামু আলাইকুম", "type_text", "আসসালামু আলাইকুম");
        eq("টাইপ করো কেমন আছো", "type_text", "কেমন আছো");
        // ক্লিক/ট্যাপ
        eq("click Send", "tap_text", "send");
        eq("Send বাটনে ক্লিক করো", "tap_text", "send");
        eq("পাঠান বাটনে ট্যাপ করো", "tap_text", "পাঠান");
        // কল
        eq("আম্মুকে কল করো", "call", "আম্মু");
        eq("আম্মু কে কল দাও", "call", "আম্মু");
        eq("amma ke call koro", "call", "amma");
        eq("call amma", "call", "amma");
        // প্রত্যয় ছাড়ানো
        if (PhoneCmdCore.stripSuffix("ফেসবুকটা").equals("ফেসবুক")) pass++; else { fail++; System.out.println("FAIL suffix1"); }
        if (PhoneCmdCore.stripSuffix("হোয়াটসঅ্যাপকে").equals("হোয়াটসঅ্যাপ")) pass++; else { fail++; System.out.println("FAIL suffix2"); }
        // যা কমান্ড নয় — AI পথে যাবে, ভুল কাজ নয়
        none("আজ আবহাওয়া কেমন");
        none("তুমি কেমন আছো");
        none("আমাকে একটা গল্প বলো");
        none("ফেসবুকে কী খবর আছে বলো তো");
        none("");
        System.out.println("PhoneCmdTest: " + pass + " passed, " + fail + " failed");
        if (fail > 0) System.exit(1);
    }
}
