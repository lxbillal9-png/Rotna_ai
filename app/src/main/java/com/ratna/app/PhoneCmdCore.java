package com.ratna.app;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.regex.Pattern;

/**
 * সরল ফোন-কমান্ডের বিশুদ্ধ (Android-মুক্ত) পার্সার — JVM-এ সরাসরি পরীক্ষা করা যায়।
 * PhoneCmd এটিকে ডাকে, তারপর অ্যাপ সত্যিই আছে কিনা AppFinder দিয়ে যাচাই করে।
 * বুঝতে না পারলে null — তখন আগের AI পথে যায়, ভুল কাজ হয় না।
 *
 * ঠিক করা পুরোনো ভুল: norm() শেষের "করো" ফিলার হিসেবে মুছে দিত বলে
 * "X বন্ধ করো" কখনোই মিলত না; "ফেসবুকটা খোলো"-র "টা" প্রত্যয়ে অ্যাপ মিলত না।
 */
public final class PhoneCmdCore {

    public static final class Result {
        public final String tool;
        public final String arg;   // button / direction / url / text / name
        public Result(String tool, String arg) { this.tool = tool; this.arg = arg; }
        @Override public String toString() { return tool + "(" + arg + ")"; }
    }

    private static Set<String> set(String... v) { return new HashSet<>(Arrays.asList(v)); }

    private static final Set<String> FILLERS = set("koro", "করো", "kore", "করে", "dao", "দাও", "den", "দিন", "din",
            "please", "pls", "plz", "ektu", "একটু", "jao", "যাও", "tumi", "তুমি", "ratna", "রত্না", "ar", "আর");
    private static final Set<String> BACK = set("back", "go back", "press back", "peche", "pechone", "peche jao",
            "pechone jao", "পেছনে", "পেছনে যাও", "পিছনে যাও", "পিছনে", "ফিরে যাও", "ব্যাক", "back jao", "পিছে",
            "পেছনে ফিরো", "আগের পেজে", "আগের পেজ", "ager page", "previous page");
    private static final Set<String> HOME = set("home", "go home", "press home", "home screen", "হোম", "হোম স্ক্রিন",
            "হোমে যাও", "হোমে", "home e", "home screen e", "হোম এ", "হোম স্ক্রিনে", "হোমস্ক্রিন");
    private static final Set<String> RECENTS = set("recents", "recent apps", "recent", "রিসেন্ট", "রিসেন্ট অ্যাপ", "রিসেন্ট অ্যাপস");
    private static final Set<String> SCROLL_DOWN = set("scroll down", "scroll", "scroll niche", "niche scroll", "নিচে স্ক্রল",
            "নিচে নামো", "স্ক্রল", "নিচে", "niche", "scroll nich", "স্ক্রল ডাউন", "আরো নিচে", "আরেকটু নিচে", "aro niche",
            "নিচের দিকে", "নিচে নামাও");
    private static final Set<String> SCROLL_UP = set("scroll up", "upore scroll", "scroll upore", "উপরে স্ক্রল", "উপরে",
            "upore", "স্ক্রল আপ", "উপরে ওঠো", "আরো উপরে", "আরেকটু উপরে", "aro upore", "উপরের দিকে");
    private static final Set<String> READ = set("read screen", "read the screen", "screen read", "screen poro", "screen por",
            "স্ক্রিন পড়ো", "স্ক্রিন পড়", "স্ক্রিনে কী আছে", "স্ক্রিনে কি আছে", "screen e ki ache", "screen e ki",
            "screen dekho", "স্ক্রিন দেখো", "স্ক্রিনে কী দেখা যাচ্ছে", "স্ক্রিনে কি দেখা যাচ্ছে");
    private static final Set<String> OPEN_PRE = set("open", "launch", "ওপেন", "চালু");
    private static final Set<String> OPEN_POST = set("kholo", "khulo", "kholen", "kholun", "খোলো", "খুলো", "খুলুন",
            "খুলে", "ওপেন", "open", "opn", "খুল", "চালু");
    private static final Set<String> CLICK_W = set("click", "tap", "ক্লিক", "ট্যাপ", "চাপ", "chap", "tip", "টিপ");
    private static final Set<String> NAME_BLOCK = set("chat", "er", "ke", "theke", "এর", "কে", "চ্যাট", "call", "কল", "me", "e", "te");
    private static final Set<String> TRAIL_DROP = set("e", "এ", "te", "তে", "ta", "টা", "টি", "বাটনে", "বাটন", "button", "বোতামে", "বোতাম");

    private static final Pattern PUNCT = Pattern.compile("[\\p{Punct}।?!,]+");
    private static final Pattern URL_RE = Pattern.compile("^(https?://)?[a-z0-9-]+(\\.[a-z0-9-]+)+(/\\S*)?$", Pattern.CASE_INSENSITIVE);

    /** অ্যাপের নামের শেষের বাংলা প্রত্যয় (টা/টি/গুলো/কে/তে…) ছাড়ায় — "ফেসবুকটা" → "ফেসবুক" */
    public static String stripSuffix(String name) {
        String n = name.trim();
        String[] suffixes = {"গুলোকে", "গুলো", "গুলি", "খানা", "টাকে", "টার", "টা", "টি", "কে", "তে"};
        for (String s : suffixes) {
            if (n.length() > s.length() + 1 && n.endsWith(s)) return n.substring(0, n.length() - s.length());
        }
        return n;
    }

    private static List<String> norm(String raw) {
        String t = PUNCT.matcher(raw.toLowerCase()).replaceAll(" ").trim();
        List<String> toks = new ArrayList<>();
        for (String s : t.split("\\s+")) if (!s.isEmpty()) toks.add(s);
        while (!toks.isEmpty() && FILLERS.contains(toks.get(toks.size() - 1))) toks.remove(toks.size() - 1);
        Set<String> lead = set("ratna", "রত্না", "please", "pls", "plz", "hey", "ei", "এই", "he", "হে");
        while (!toks.isEmpty() && lead.contains(toks.get(0))) toks.remove(0);
        return toks;
    }

    private static String join(List<String> l) { return String.join(" ", l); }

    public static Result parse(String rawIn) {
        if (rawIn == null || rawIn.trim().isEmpty() || rawIn.length() > 120) return null;
        String raw = rawIn.trim();
        List<String> toks = norm(raw);
        if (toks.isEmpty()) return null;
        String joined = join(toks);

        if (BACK.contains(joined)) return new Result("press", "back");
        if (HOME.contains(joined)) return new Result("press", "home");
        if (RECENTS.contains(joined)) return new Result("press", "recents");
        if (SCROLL_DOWN.contains(joined)) return new Result("scroll", "down");
        if (SCROLL_UP.contains(joined)) return new Result("scroll", "up");
        if (READ.contains(joined)) return new Result("read_screen", "");

        // লিংক: "youtube.com kholo", "open https://..."
        String[] rawToks = raw.split("\\s+");
        for (String rt : rawToks) {
            String cand = rt.replaceAll("^[.,!?।]+|[.,!?।]+$", "");
            if (URL_RE.matcher(cand).matches()
                    && (OPEN_PRE.contains(toks.get(0)) || OPEN_POST.contains(toks.get(toks.size() - 1)) || rawToks.length == 1)) {
                return new Result("open_url", cand);
            }
        }

        // টাইপ: "type hello" / "লেখো হ্যালো" / "টাইপ করো হ্যালো"
        String low = raw.toLowerCase();
        for (String pre : new String[]{"type ", "লেখো ", "লিখো ", "লিখুন ", "টাইপ করো ", "টাইপ করুন "}) {
            int idx = low.indexOf(pre);
            if (idx >= 0 && idx <= 12) {
                String text = raw.substring(idx + pre.length()).trim();
                if (!text.isEmpty()) return new Result("type_text", text);
            }
        }

        // কল: "X-কে কল করো/দাও", "X ke call koro/dao", "call X"
        // (আসল কল Tools-এর ActionConfirm অনুমতি-গেট পেরিয়েই যাবে)
        if (toks.size() >= 2 && toks.get(0).equals("call")) {
            List<String> nm = toks.subList(1, toks.size());
            if (nm.size() <= 3 && nm.stream().noneMatch(NAME_BLOCK::contains))
                return new Result("call", join(nm));
        }
        if (toks.size() >= 2) {
            String last = toks.get(toks.size() - 1);
            // "আম্মু কে কল" / "আম্মুকে কল" / "amma ke call" — norm শেষের করো/দাও মুছে দেয়
            if (last.equals("কল") || last.equals("call")) {
                List<String> nm = new ArrayList<>(toks.subList(0, toks.size() - 1));
                while (!nm.isEmpty() && (nm.get(nm.size() - 1).equals("কে") || nm.get(nm.size() - 1).equals("রে")
                        || nm.get(nm.size() - 1).equals("ke"))) nm.remove(nm.size() - 1);
                if (!nm.isEmpty() && nm.size() <= 3)
                    return new Result("call", stripSuffix(join(nm)));
            }
        }

        // ক্লিক: "click Send" / "Send e click" / "Send বাটনে ক্লিক"
        if (toks.size() >= 2 && toks.size() <= 4 && CLICK_W.contains(toks.get(0))) {
            String target = join(toks.subList(1, toks.size()));
            if (!target.equals("back") && !target.equals("home")) return new Result("tap_text", target);
        }
        if (toks.size() >= 2 && toks.size() <= 5 && CLICK_W.contains(toks.get(toks.size() - 1))) {
            List<String> rest = new ArrayList<>(toks.subList(0, toks.size() - 1));
            while (!rest.isEmpty() && TRAIL_DROP.contains(rest.get(rest.size() - 1))) rest.remove(rest.size() - 1);
            if (!rest.isEmpty()) return new Result("tap_text", stripSuffix(join(rest)));
        }

        // অ্যাপ বন্ধ: "X বন্ধ করো" (norm "করো" মুছে দেয়, তাই শেষে শুধু "বন্ধ" থাকে),
        // "X bondho koro", "close X"
        if (toks.size() >= 2 && toks.get(0).equals("close")) {
            List<String> nm = toks.subList(1, toks.size());
            if (nm.size() <= 3 && nm.stream().noneMatch(NAME_BLOCK::contains))
                return new Result("force_stop_app", stripSuffix(join(nm)));
        }
        if (toks.size() >= 2 && (toks.get(toks.size() - 1).equals("বন্ধ") || toks.get(toks.size() - 1).equals("bondho"))) {
            List<String> nm = toks.subList(0, toks.size() - 1);
            if (!nm.isEmpty() && nm.size() <= 3 && nm.stream().noneMatch(NAME_BLOCK::contains))
                return new Result("force_stop_app", stripSuffix(join(nm)));
        }

        // অ্যাপ খোলা: "open X" / "X খোলো" / "X চালু করো"
        List<String> name = null;
        if (toks.size() >= 2 && OPEN_PRE.contains(toks.get(0))) name = toks.subList(1, toks.size());
        else if (toks.size() >= 2 && OPEN_POST.contains(toks.get(toks.size() - 1))) name = toks.subList(0, toks.size() - 1);
        if (name != null && !name.isEmpty() && name.size() <= 3 && name.stream().noneMatch(NAME_BLOCK::contains)) {
            return new Result("open_app", stripSuffix(join(name)));
        }
        return null;
    }
}
