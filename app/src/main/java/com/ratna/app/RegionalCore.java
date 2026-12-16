package com.ratna.app;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * আঞ্চলিক ভাষা (সিলেটি / বরিশাল / চট্টগ্রাম) ইঞ্জিনের বিশুদ্ধ Java কোর — Android ছাড়াই পরীক্ষিত।
 * ডেটা আসে assets/regional/*.json থেকে (Regional.kt লোড করে)। এখানে:
 *   • JSON পার্স (নিজস্ব ছোট পার্সার, বাইরের লাইব্রেরি নয়)
 *   • আঞ্চলিক শব্দ → প্রমিত অর্থে normalize (STT/চ্যাট/কমান্ড বোঝার জন্য)
 *   • প্রসঙ্গ অনুযায়ী অভিধান থেকে শব্দ তুলে AI প্রম্পটে দেওয়া (retrieval)
 *   • আঞ্চলিক ফোন-কমান্ড → প্রমিত কমান্ড বাক্যাংশে রূপান্তর (PhoneCmd বোঝে এমন রূপ)
 *   • TTS-এর জন্য উচ্চারণ-বান্ধব রূপ (entry.tts)
 */
public final class RegionalCore {

    public static final String STANDARD = "standard";
    public static final String[] IDS = {STANDARD, "sylheti", "barishal", "chattogram"};
    public static final String[] LABELS = {"প্রমিত বাংলা", "সিলেটি ভাষা", "বরিশালের ভাষা", "চট্টগ্রামের ভাষা"};

    public static boolean isDialect(String id) {
        return "sylheti".equals(id) || "barishal".equals(id) || "chattogram".equals(id);
    }
    public static String validId(String id) { return isDialect(id) ? id : STANDARD; }
    public static int indexOf(String id) {
        for (int i = 0; i < IDS.length; i++) if (IDS[i].equals(id)) return i;
        return 0;
    }

    // ---------------- ডেটা কাঠামো ----------------
    public static final class Entry {
        public String word = "", standard = "", english = "", pronunciation = "";
        public String usage = "", example = "", category = "", tts = "";
        public List<String> alternatives = new ArrayList<>();
        public boolean uncertain = false;
    }

    public static final class Line {
        public String speaker = "", text = "", standard = "";
    }

    public static final class Conversation {
        public String title = "";
        public List<Line> lines = new ArrayList<>();
    }

    public static final class Command {
        public String action = "";
        public List<String> phrases = new ArrayList<>();
    }

    public static final class Profile {
        public String id = "", nameBn = "", nameEn = "", region = "", description = "";
        public List<String> phonology = new ArrayList<>();
        public List<String> grammar = new ArrayList<>();
        public List<String> addressForms = new ArrayList<>();
        public List<String> tone = new ArrayList<>();
        public List<String> greetings = new ArrayList<>();
        public List<String> fillers = new ArrayList<>();
        public List<String> avoid = new ArrayList<>();
        public List<String> ttsNotes = new ArrayList<>();
        public List<String> sttHints = new ArrayList<>();
        public Map<String, String> phrases = new LinkedHashMap<>();
        public List<Command> commands = new ArrayList<>();
        public List<Conversation> conversations = new ArrayList<>();
        public List<Entry> entries = new ArrayList<>();
        // সূচি (parse-এর পর তৈরি)
        final Map<String, Entry> byWord = new HashMap<>();
        final List<Entry> byLenDesc = new ArrayList<>();

        public String phrase(String key, String fallback) {
            String v = phrases.get(key);
            return (v == null || v.trim().isEmpty()) ? fallback : v;
        }
        public Entry lookup(String word) { return byWord.get(word == null ? "" : word.trim()); }
    }

    // ---------------- JSON পার্সার (শুধু আমাদের নিয়ন্ত্রিত ফরম্যাটের জন্য) ----------------
    private static final class Json {
        private final String s; private int i;
        Json(String s) { this.s = s == null ? "" : s; }
        Object parse() { Object v = value(); ws(); return v; }
        private void ws() { while (i < s.length() && Character.isWhitespace(s.charAt(i))) i++; }
        private Object value() {
            ws();
            if (i >= s.length()) return null;
            char c = s.charAt(i);
            if (c == '{') return object();
            if (c == '[') return array();
            if (c == '"') return string();
            if (s.startsWith("true", i)) { i += 4; return Boolean.TRUE; }
            if (s.startsWith("false", i)) { i += 5; return Boolean.FALSE; }
            if (s.startsWith("null", i)) { i += 4; return null; }
            int st = i;
            while (i < s.length() && "-+0123456789.eE".indexOf(s.charAt(i)) >= 0) i++;
            try { return Double.parseDouble(s.substring(st, i)); } catch (Exception e) { return null; }
        }
        private Map<String, Object> object() {
            Map<String, Object> m = new LinkedHashMap<>();
            i++; ws();
            if (i < s.length() && s.charAt(i) == '}') { i++; return m; }
            while (i < s.length()) {
                ws(); String k = string(); ws();
                if (i < s.length() && s.charAt(i) == ':') i++;
                m.put(k, value()); ws();
                if (i < s.length() && s.charAt(i) == ',') { i++; continue; }
                if (i < s.length() && s.charAt(i) == '}') i++;
                break;
            }
            return m;
        }
        private List<Object> array() {
            List<Object> l = new ArrayList<>();
            i++; ws();
            if (i < s.length() && s.charAt(i) == ']') { i++; return l; }
            while (i < s.length()) {
                l.add(value()); ws();
                if (i < s.length() && s.charAt(i) == ',') { i++; continue; }
                if (i < s.length() && s.charAt(i) == ']') i++;
                break;
            }
            return l;
        }
        private String string() {
            StringBuilder sb = new StringBuilder();
            if (i < s.length() && s.charAt(i) == '"') i++;
            while (i < s.length()) {
                char c = s.charAt(i++);
                if (c == '"') break;
                if (c == '\\' && i < s.length()) {
                    char e = s.charAt(i++);
                    switch (e) {
                        case 'n': sb.append('\n'); break;
                        case 't': sb.append('\t'); break;
                        case 'r': sb.append('\r'); break;
                        case 'b': sb.append('\b'); break;
                        case 'f': sb.append('\f'); break;
                        case '/': sb.append('/'); break;
                        case '\\': sb.append('\\'); break;
                        case '"': sb.append('"'); break;
                        case 'u':
                            if (i + 4 <= s.length()) {
                                try { sb.append((char) Integer.parseInt(s.substring(i, i + 4), 16)); } catch (Exception ex) { }
                                i += 4;
                            }
                            break;
                        default: sb.append(e);
                    }
                } else sb.append(c);
            }
            return sb.toString();
        }
    }

    @SuppressWarnings("unchecked")
    private static Map<String, Object> asMap(Object o) {
        return o instanceof Map ? (Map<String, Object>) o : Collections.emptyMap();
    }
    @SuppressWarnings("unchecked")
    private static List<Object> asList(Object o) {
        return o instanceof List ? (List<Object>) o : Collections.emptyList();
    }
    private static String asStr(Object o) { return o instanceof String ? (String) o : ""; }
    private static List<String> asStrList(Object o) {
        List<String> out = new ArrayList<>();
        for (Object x : asList(o)) if (x instanceof String && !((String) x).trim().isEmpty()) out.add((String) x);
        return out;
    }

    /** assets-এর JSON লেখা থেকে Profile; ব্যর্থ হলে null। */
    public static Profile parse(String json) {
        try {
            Map<String, Object> m = asMap(new Json(json).parse());
            if (m.isEmpty()) return null;
            Profile p = new Profile();
            p.id = asStr(m.get("id")); p.nameBn = asStr(m.get("nameBn")); p.nameEn = asStr(m.get("nameEn"));
            p.region = asStr(m.get("region")); p.description = asStr(m.get("description"));
            p.phonology = asStrList(m.get("phonology"));
            p.grammar = asStrList(m.get("grammar"));
            p.addressForms = asStrList(m.get("addressForms"));
            p.tone = asStrList(m.get("tone"));
            p.greetings = asStrList(m.get("greetings"));
            p.fillers = asStrList(m.get("fillers"));
            p.avoid = asStrList(m.get("avoid"));
            p.ttsNotes = asStrList(m.get("ttsNotes"));
            p.sttHints = asStrList(m.get("sttHints"));
            for (Map.Entry<String, Object> e : asMap(m.get("phrases")).entrySet())
                if (e.getValue() instanceof String) p.phrases.put(e.getKey(), (String) e.getValue());
            for (Object o : asList(m.get("commands"))) {
                Map<String, Object> cm = asMap(o);
                Command c = new Command();
                c.action = asStr(cm.get("action"));
                c.phrases = asStrList(cm.get("phrases"));
                if (!c.action.isEmpty() && !c.phrases.isEmpty()) p.commands.add(c);
            }
            for (Object o : asList(m.get("conversations"))) {
                Map<String, Object> cm = asMap(o);
                Conversation cv = new Conversation();
                cv.title = asStr(cm.get("title"));
                for (Object lo : asList(cm.get("lines"))) {
                    Map<String, Object> lm = asMap(lo);
                    Line ln = new Line();
                    ln.speaker = asStr(lm.get("speaker")); ln.text = asStr(lm.get("text")); ln.standard = asStr(lm.get("standard"));
                    if (!ln.text.isEmpty()) cv.lines.add(ln);
                }
                if (!cv.lines.isEmpty()) p.conversations.add(cv);
            }
            for (Object o : asList(m.get("entries"))) {
                Map<String, Object> em = asMap(o);
                Entry e = new Entry();
                e.word = asStr(em.get("word")).trim();
                e.standard = asStr(em.get("standard")).trim();
                e.english = asStr(em.get("english")); e.pronunciation = asStr(em.get("pronunciation"));
                e.usage = asStr(em.get("usage")); e.example = asStr(em.get("example"));
                e.category = asStr(em.get("category")); e.tts = asStr(em.get("tts"));
                e.alternatives = asStrList(em.get("alternatives"));
                e.uncertain = Boolean.TRUE.equals(em.get("uncertain"));
                if (!e.word.isEmpty() && !e.standard.isEmpty()) p.entries.add(e);
            }
            if (p.id.isEmpty() || p.entries.isEmpty()) return null;
            for (Entry e : p.entries) {
                if (!p.byWord.containsKey(e.word)) p.byWord.put(e.word, e);
                for (String alt : e.alternatives) {
                    String a = alt.trim();
                    // বিকল্প রূপ একক শব্দ হলেই সূচিতে (বাক্যাংশ normalize-এ বসালে অর্থ ভাঙতে পারে)
                    if (!a.isEmpty() && a.length() <= 24 && !a.contains(" ") && !p.byWord.containsKey(a)) p.byWord.put(a, e);
                }
            }
            p.byLenDesc.addAll(p.entries);
            Collections.sort(p.byLenDesc, new Comparator<Entry>() {
                @Override public int compare(Entry a, Entry b) { return b.word.length() - a.word.length(); }
            });
            return p;
        } catch (Throwable t) {
            return null;
        }
    }

    // ---------------- টোকেন/মিল ----------------
    private static boolean isWordChar(char c) {
        int t = Character.getType(c);
        return Character.isLetterOrDigit(c)
            || t == Character.NON_SPACING_MARK || t == Character.COMBINING_SPACING_MARK
            || c == '\u200c' || c == '\u200d';
    }

    /** text-এর [from,to) অংশের দুই পাশে শব্দ-সীমানা আছে কিনা (বাংলা হরফের মাঝখানে মিল রোধ) */
    private static boolean bounded(String text, int from, int to) {
        if (from > 0 && isWordChar(text.charAt(from - 1))) return false;
        if (to < text.length() && isWordChar(text.charAt(to))) return false;
        return true;
    }

    private static String replaceBounded(String text, String find, String repl) {
        if (find == null || find.isEmpty() || text == null || text.isEmpty()) return text;
        StringBuilder sb = null;
        int idx = 0;
        while (true) {
            int at = text.indexOf(find, idx);
            if (at < 0) break;
            int end = at + find.length();
            if (bounded(text, at, end)) {
                if (sb == null) sb = new StringBuilder();
                sb.append(text, idx, at).append(repl);
                idx = end;
            } else {
                if (sb == null) sb = new StringBuilder();
                sb.append(text, idx, at + 1);
                idx = at + 1;
            }
        }
        if (sb == null) return text;
        sb.append(text.substring(idx));
        return sb.toString();
    }

    /**
     * আঞ্চলিক বাক্যকে প্রমিত বাংলার কাছাকাছি রূপে আনে (শব্দ ধরে ধরে)।
     * নাম/অ্যাপ/সংখ্যা অক্ষত থাকে (অভিধানে নেই বলে বদলায় না)।
     */
    public static String normalize(Profile p, String text) {
        if (p == null || text == null || text.trim().isEmpty()) return text == null ? "" : text;
        // একবারে বাম থেকে ডানে স্ক্যান: প্রতিটি জায়গায় সবচেয়ে লম্বা মিল ধরা হয় এবং
        // বসানো প্রমিত শব্দ আবার প্রক্রিয়া করা হয় না (cascade ভুল রোধ: কিল্লাই→কেন→কেমন নয়)
        List<String> keys = new ArrayList<>(p.byWord.keySet());
        Collections.sort(keys, new Comparator<String>() {
            @Override public int compare(String a, String b) { return b.length() - a.length(); }
        });
        StringBuilder sb = new StringBuilder();
        int i = 0;
        while (i < text.length()) {
            String matched = null;
            if (i == 0 || !isWordChar(text.charAt(i - 1))) {
                for (String k : keys) {
                    if (k.isEmpty() || i + k.length() > text.length()) continue;
                    if (text.startsWith(k, i) && bounded(text, i, i + k.length())) { matched = k; break; }
                }
            }
            if (matched == null) {
                sb.append(text.charAt(i));
                i++;
            } else {
                Entry e = p.byWord.get(matched);
                // প্রমিত অর্থে স্ল্যাশ থাকলে প্রথমটাই (যেমন "কী/কেন" → "কী")
                String std = e == null ? matched : e.standard.split("/")[0].trim();
                sb.append(std.isEmpty() ? matched : std);
                i += matched.length();
            }
        }
        return sb.toString();
    }

    /** normalize-এ সত্যিই বদল হয়েছে কিনা */
    public static boolean changedByNormalize(Profile p, String text) {
        if (p == null || text == null) return false;
        return !normalize(p, text).equals(text);
    }

    // ---------------- প্রসঙ্গ অনুযায়ী শব্দ তোলা (retrieval) ----------------
    private static final String[][] CATEGORY_HINTS = {
        {"food", "খাবার", "খাই", "ভাত", "রান্না", "চা", "মাছ", "মাংস", "ক্ষুধা", "খিদা"},
        {"market", "বাজার", "দাম", "কিন", "টাকা", "দোকান", "সস্তা", "মহাজন"},
        {"family", "মা", "বাবা", "ভাই", "বোন", "ছেলে", "মেয়ে", "পরিবার", "বাড়ি", "ঘর"},
        {"love", "ভালোবাস", "প্রেম", "আদর", "মায়া", "পছন্দ"},
        {"anger", "রাগ", "অভিমান", "ঝগড়া", "বিরক্ত"},
        {"humor", "হাসি", "মজা", "জোক", "ঠাট্টা"},
        {"emotion", "মন খারাপ", "দুঃখ", "কান্না", "খুশি", "আনন্দ", "ভয়"},
        {"phone", "ফোন", "মোবাইল", "অ্যাপ", "কল", "মেসেজ", "ইন্টারনেট", "চার্জ", "ব্যাটারি"},
        {"work", "কাজ", "অফিস", "চাকরি", "পড়া", "স্কুল", "ব্যবসা"},
        {"nature", "বৃষ্টি", "নদী", "আবহাওয়া", "গরম", "ঠান্ডা", "হাওয়া"},
        {"time", "সময়", "আজ", "কাল", "সকাল", "রাত", "বেলা"},
        {"greeting", "সালাম", "হ্যালো", "কেমন আছ", "ভালো আছ"},
    };

    /**
     * ব্যবহারকারীর কথার সঙ্গে মিলিয়ে অভিধান থেকে প্রাসঙ্গিক entry তোলে।
     * মিল না পেলে দৈনন্দিন মূল শব্দ (pronoun/question/verb/daily) ঘুরিয়ে দেয়,
     * যাতে দীর্ঘ কথোপকথনে প্রতিবার একই তালিকা না যায় (seed = কথার দৈর্ঘ্য/হ্যাশ)।
     */
    public static List<Entry> relevant(Profile p, String userText, int limit) {
        List<Entry> out = new ArrayList<>();
        if (p == null) return out;
        String t = userText == null ? "" : userText;
        String norm = normalize(p, t);
        // ১) সরাসরি মিল: আঞ্চলিক শব্দ বা প্রমিত অর্থ কথায় আছে
        for (Entry e : p.entries) {
            if (out.size() >= limit) break;
            if ((!e.word.isEmpty() && t.contains(e.word))
                || (!e.standard.isEmpty() && norm.contains(e.standard.split("/")[0].trim()))) {
                if (!out.contains(e)) out.add(e);
            }
        }
        // ২) বিষয়ভিত্তিক মিল
        if (out.size() < limit) {
            for (String[] hint : CATEGORY_HINTS) {
                boolean hit = false;
                for (int i = 1; i < hint.length; i++) if (norm.contains(hint[i]) || t.contains(hint[i])) { hit = true; break; }
                if (!hit) continue;
                for (Entry e : p.entries) {
                    if (out.size() >= limit) break;
                    if (hint[0].equals(e.category) && !out.contains(e)) out.add(e);
                }
            }
        }
        // ৩) মূল শব্দভাণ্ডার (ঘূর্ণায়মান)
        if (out.size() < limit) {
            List<Entry> core = new ArrayList<>();
            for (Entry e : p.entries)
                if ("pronoun".equals(e.category) || "question".equals(e.category)
                    || "verb".equals(e.category) || "daily".equals(e.category) || "greeting".equals(e.category))
                    core.add(e);
            if (!core.isEmpty()) {
                int seed = Math.abs((t + "|" + t.length()).hashCode());
                for (int i = 0; i < core.size() && out.size() < limit; i++) {
                    Entry e = core.get((seed + i * 7) % core.size());
                    if (!out.contains(e)) out.add(e);
                }
            }
        }
        return out;
    }

    // ---------------- AI প্রম্পট ব্লক ----------------
    private static void appendList(StringBuilder sb, String title, List<String> items, int max) {
        if (items == null || items.isEmpty()) return;
        sb.append(title).append(":\n");
        int n = Math.min(items.size(), max);
        for (int i = 0; i < n; i++) sb.append("- ").append(items.get(i)).append('\n');
    }

    /** কেন্দ্রীয় নীতির চিহ্ন — সব প্রম্পটে (Chat/Live/VoiceDemo/switch) একই উৎস থেকে যায় */
    public static final String POLICY_MARKER = "[কেন্দ্রীয় আঞ্চলিক ভাষা নীতি — সর্বোচ্চ অগ্রাধিকার]";

    /**
     * কেন্দ্রীয় Regional Language Policy — ভাষার রূপের একমাত্র চূড়ান্ত নিয়ম।
     * Persona/ChatEngine/VoiceDemo-র অন্য ভাষা-নির্দেশ (প্রমিত বাংলা, সহজ কথ্য বাংলা,
     * ব্যবহারকারীর ভাষা আয়না করা, Friend Mode-এর স্ল্যাং/সম্বোধন) এর সঙ্গে সংঘর্ষে গেলে
     * এই নীতিই জেতে; Friend Mode-এর ব্যক্তিত্ব (খুনসুটি, আবেগ, ঘনিষ্ঠতা) অক্ষত থাকে।
     * ফোন-কন্ট্রোল, নিরাপত্তা ও গোপনীয়তার নিয়ম এর ওপরেও বহাল।
     */
    public static String languagePolicy(Profile p, boolean live) {
        if (p == null) return "";
        StringBuilder sb = new StringBuilder();
        sb.append("\n").append(POLICY_MARKER).append("\n");
        sb.append("ব্যবহারকারী সেটিংসে \"").append(p.nameBn).append("\" বেছে নিয়েছে। ")
          .append("ভাষার রূপের ব্যাপারে এই নীতি অন্য সব ভাষা/স্টাইল-নির্দেশের ওপরে: ")
          .append("\"প্রমিত/সহজ/মার্জিত বাংলায় উত্তর দাও\", \"ব্যবহারকারী যে ভাষায় বলে সেই ভাষায় উত্তর দাও\", ")
          .append("Friend Mode-এর ঢাকাইয়া স্ল্যাং বা নির্দিষ্ট সম্বোধন — এসবের কোনোটিই এই নীতিকে বাতিল করতে পারবে না। ")
          .append("Friend Mode চালু থাকলে তার ব্যক্তিত্ব, খুনসুটি ও আবেগ থাকবে, কিন্তু শব্দ, বাক্যগঠন, ক্রিয়ারূপ, ")
          .append("সম্বোধন ও কথার টান হবে ").append(p.nameBn).append("-এর। ")
          .append("ফোন-কন্ট্রোল, নিরাপত্তা ও গোপনীয়তার নিয়ম আগের মতোই সবার ওপরে।\n");
        sb.append("সম্পূর্ণ কথোপকথনে ").append(p.nameBn).append(" (").append(p.region)
          .append(")-এর প্রকৃত কথ্য রীতি অনুসরণ করবে। শুধু প্রমিত বাংলায় দু-একটা আঞ্চলিক শব্দ ছিটিয়ে দিলে হবে না — ")
          .append("শব্দ, বাক্যগঠন, ক্রিয়ারূপ, সম্বোধন, কথার টান ও আবেগ প্রকাশ সবই এই ভাষার মতো হবে। ")
          .append("দীর্ঘ কথোপকথনেও, ব্যবহারকারী প্রমিত বাংলায় বললেও, প্রমিত বাংলায় ফিরে যাবে না। ")
          .append("ব্যবহারকারী কোনো কথা না বুঝলে এই ভাষাতেই সহজ করে আবার বলবে, প্রমিতে পালিয়ে যাবে না। ")
          .append("মুখস্থ বাক্য নয়: আগের কথার প্রসঙ্গ ধরে নতুন প্রশ্নের উত্তর দেবে, মাঝে মাঝে নিজে প্রাসঙ্গিক পাল্টা প্রশ্ন করবে, ")
          .append("একই কথা বারবার বলবে না, অপ্রয়োজনীয় লম্বা উত্তর দেবে না (সাধারণত ১–৩ বাক্য)।\n");
        sb.append("বোঝার নিয়ম: ব্যবহারকারী ").append(p.nameBn)
          .append(", প্রমিত বাংলা, English ও Banglish (রোমান হরফে বাংলা) মিশিয়ে বললেও পুরো অর্থ বুঝে নেবে; ")
          .append("শব্দ চেনা না লাগলে প্রসঙ্গ, সুর ও ধ্বনির মিল থেকে ধরবে, একেবারে না বুঝলে এই ভাষাতেই এক লাইনে জিজ্ঞেস করবে ")
          .append("কোন কথাটা বোঝোনি। উত্তর সবসময় ").append(p.nameBn)
          .append("-এই হবে (ব্যবহারকারী Banglish-এ লিখলে এই ভাষার শব্দই রোমান হরফে লিখতে পারো)।\n");
        sb.append("ব্যতিক্রম (শুধু এগুলো হুবহু থাকবে): মানুষ/অ্যাপ/জায়গার নাম, নম্বর, ইমেইল, কোড, ")
          .append("ব্যবহারকারীর হুবহু উদ্ধৃতি, আর অন্যের কাছে পাঠানোর লেখা (মেসেজ/ইমেইল/নোট) — সেখানে ব্যবহারকারী যে ভাষা/রূপ চায় সেটাই; ")
          .append("ব্যবহারকারী নির্দিষ্ট কোনো লেখা প্রমিত বাংলা বা অন্য ভাষায় অনুবাদ/লিখতে বললে শুধু সেই লেখাটুকু সেভাবে দেবে, ")
          .append("তারপর আবার ").append(p.nameBn).append("-এ ফিরে আসবে।\n");
        if (live) {
            sb.append("লাইভ কণ্ঠে এই ভাষার উচ্চারণ ও টান বজায় রাখবে; নিচের উচ্চারণ-বৈশিষ্ট্য ও শব্দতালিকা ")
              .append("শোনা (ব্যবহারকারীর আঞ্চলিক উচ্চারণ বোঝা) ও বলা — দুটোর জন্যই।\n");
        }
        return sb.toString();
    }

    /** মূল শব্দভাণ্ডার: দৈনন্দিন কথার ভিত্তি (সর্বনাম/প্রশ্ন/ক্রিয়া/সম্ভাষণ/পরিবার/আবেগ) */
    public static List<Entry> coreVocabulary(Profile p, int limit) {
        List<Entry> out = new ArrayList<>();
        if (p == null) return out;
        String[] cats = {"pronoun", "question", "verb", "greeting", "daily", "family", "emotion", "adjective", "time"};
        // ক্যাটাগরি ধরে ঘুরিয়ে নেওয়া, যাতে এক ক্যাটাগরির সব শব্দে তালিকা ভরে না যায়
        boolean added = true;
        int round = 0;
        while (out.size() < limit && added) {
            added = false;
            for (String cat : cats) {
                int seen = 0;
                for (Entry e : p.entries) {
                    if (!cat.equals(e.category)) continue;
                    if (seen++ < round) continue;
                    if (!out.contains(e)) { out.add(e); added = true; }
                    break;
                }
                if (out.size() >= limit) break;
            }
            round++;
        }
        return out;
    }

    private static void appendVocab(StringBuilder sb, Profile p, String userText, int limit) {
        List<Entry> rel = relevant(p, userText, Math.min(30, limit));
        List<Entry> all = new ArrayList<>(rel);
        for (Entry e : coreVocabulary(p, limit)) {
            if (all.size() >= limit) break;
            if (!all.contains(e)) all.add(e);
        }
        if (all.isEmpty()) return;
        sb.append("শব্দভাণ্ডার (আঞ্চলিক শব্দ = প্রমিত অর্থ; এগুলো স্বাভাবিকভাবে ব্যবহার করবে, শুনলেও অর্থ ধরবে):\n");
        for (Entry e : all) {
            sb.append("- ").append(e.word).append(" = ").append(e.standard);
            if (!e.pronunciation.isEmpty()) sb.append(" (উচ্চারণ: ").append(e.pronunciation).append(")");
            if (rel.contains(e) && !e.example.isEmpty()) sb.append(" — উদাহরণ: ").append(e.example);
            sb.append('\n');
        }
    }

    private static void appendConversations(StringBuilder sb, Profile p, String userText, int count) {
        if (p.conversations.isEmpty()) return;
        int seed = Math.abs((userText == null ? "" : userText).hashCode());
        int n = Math.min(count, p.conversations.size());
        for (int k = 0; k < n; k++) {
            Conversation cv = p.conversations.get((seed + k) % p.conversations.size());
            sb.append("কথোপকথনের ধরনের নমুনা (").append(cv.title)
              .append(") — হুবহু মুখস্থ নয়, এই ঢঙে নিজে বানিয়ে বলবে:\n");
            int lines = Math.min(cv.lines.size(), 8);
            for (int i = 0; i < lines; i++) {
                Line ln = cv.lines.get(i);
                sb.append("ratna".equals(ln.speaker) ? "রত্না: " : "ব্যবহারকারী: ").append(ln.text).append('\n');
            }
        }
    }

    private static void appendCommands(StringBuilder sb, Profile p) {
        if (p.commands.isEmpty()) return;
        sb.append("আঞ্চলিক ফোন-নির্দেশের অর্থ (শুনলে সংশ্লিষ্ট টুল চালাবে; কাজ শেষ না করে সফল বলবে না):\n");
        for (Command c : p.commands) {
            sb.append("- ").append(join(c.phrases, " / ")).append(" → ").append(actionBn(c.action)).append('\n');
        }
    }

    /**
     * নির্বাচিত আঞ্চলিক ভাষার সম্পূর্ণ নির্দেশ-ব্লক — Live systemInstruction ও চ্যাট প্রম্পট দুটোতেই যায়।
     * কেন্দ্রীয় নীতি সবার আগে, তারপর প্রোফাইল, সমৃদ্ধ শব্দভাণ্ডার, উদাহরণ ও কমান্ড।
     * Live-এ শব্দভাণ্ডার বড় (systemInstruction একবারই যায়); চ্যাটে একটু ছোট (প্রতি অনুরোধে যায়)।
     */
    public static String promptBlock(Profile p, String userText, boolean live) {
        if (p == null) return "";
        StringBuilder sb = new StringBuilder();
        sb.append(languagePolicy(p, live));
        if (!p.description.isEmpty()) sb.append("ভাষাটির পরিচয়: ").append(p.description).append('\n');
        appendList(sb, "উচ্চারণের বৈশিষ্ট্য", p.phonology, 10);
        appendList(sb, "বাক্যগঠন ও ক্রিয়ারূপ", p.grammar, 12);
        appendList(sb, "সম্বোধন", p.addressForms, 8);
        appendList(sb, "কথার টান ও আবেগ", p.tone, 8);
        appendList(sb, "যা এড়াবে", p.avoid, 10);
        if (!p.greetings.isEmpty()) sb.append("সম্ভাষণের নমুনা: ").append(join(p.greetings, " | ")).append('\n');
        if (!p.fillers.isEmpty()) sb.append("কথার ফাঁকের স্বাভাবিক শব্দ: ").append(join(p.fillers, ", ")).append('\n');
        if (live) {
            appendList(sb, "কণ্ঠে বলার সময় উচ্চারণ নির্দেশনা (TTS)", p.ttsNotes, 8);
            appendList(sb, "শনাক্তকরণের সূত্র (শুনলে এই অর্থ ধরবে)", p.sttHints, 40);
        }
        appendVocab(sb, p, userText, live ? 72 : 52);
        appendConversations(sb, p, userText, live ? 2 : 1);
        appendCommands(sb, p);
        return sb.toString();
    }

    /**
     * লাইভ চলাকালীন ভাষা বদলালে সেশনে পাঠানোর পূর্ণ নির্দেশ — শুধু নাম নয়,
     * কেন্দ্রীয় নীতি + বাক্যগঠন + উচ্চারণ + শনাক্তকরণ-সূত্র + মূল শব্দভাণ্ডার + নমুনা,
     * যাতে চলমান সেশনেও dialect profile হারিয়ে না যায়।
     * (নতুন/পুনঃসংযোগ সেশনে systemInstruction-এ promptBlock এমনিতেই নতুন ভাষায় তৈরি হয়।)
     */
    public static String switchNote(Profile p) {
        if (p == null)
            return "[গোপন সিস্টেম-নির্দেশ] ব্যবহারকারী আঞ্চলিক ভাষা বন্ধ করে প্রমিত বাংলা বেছে নিয়েছে। "
                + "কেন্দ্রীয় আঞ্চলিক ভাষা নীতি এখন আর প্রযোজ্য নয়; এখন থেকে স্বাভাবিক প্রমিত বাংলায় কথা বলো। "
                + "এ নিয়ে আলাদা করে কিছু বলো না।";
        StringBuilder sb = new StringBuilder();
        sb.append("[গোপন সিস্টেম-নির্দেশ] ব্যবহারকারী এখন \"").append(p.nameBn)
          .append("\" বেছে নিয়েছে। এ নিয়ে আলাদা করে কিছু বলো না; পরের উত্তর থেকেই নিচের নীতি ও প্রোফাইল মেনে চলো।");
        sb.append(languagePolicy(p, true));
        appendList(sb, "উচ্চারণের বৈশিষ্ট্য", p.phonology, 10);
        appendList(sb, "বাক্যগঠন ও ক্রিয়ারূপ", p.grammar, 12);
        appendList(sb, "সম্বোধন", p.addressForms, 8);
        appendList(sb, "কথার টান ও আবেগ", p.tone, 8);
        appendList(sb, "যা এড়াবে", p.avoid, 10);
        appendList(sb, "শনাক্তকরণের সূত্র (শুনলে এই অর্থ ধরবে)", p.sttHints, 40);
        appendVocab(sb, p, "", 48);
        appendConversations(sb, p, "", 1);
        appendCommands(sb, p);
        return sb.toString();
    }

    public static String actionBn(String action) {
        switch (action == null ? "" : action) {
            case "open": return "অ্যাপ খোলা (open_app)";
            case "close": return "অ্যাপ বন্ধ করা (force_stop_app/close)";
            case "back": return "পেছনে যাওয়া (press back)";
            case "home": return "হোম স্ক্রিনে যাওয়া (press home)";
            case "recents": return "রিসেন্ট অ্যাপ (press recents)";
            case "scroll_down": return "নিচে স্ক্রল (scroll down)";
            case "scroll_up": return "উপরে স্ক্রল (scroll up)";
            case "read_screen": return "স্ক্রিন পড়া (read_screen)";
            case "click": return "ক্লিক/ট্যাপ (tap_text)";
            case "type": return "লেখা টাইপ করা (type_text)";
            case "stop": return "লাইভ বন্ধ করা (stop_assistant)";
            default: return action;
        }
    }

    // ---------------- ফোন-কমান্ড রূপান্তর ----------------
    /** আঞ্চলিক কমান্ড বাক্যাংশ → PhoneCmd বোঝে এমন প্রমিত রূপ */
    private static String standardCommand(String action) {
        switch (action == null ? "" : action) {
            case "open": return "খোলো";
            case "close": return "বন্ধ করো";
            case "back": return "পেছনে যাও";
            case "home": return "হোমে যাও";
            case "recents": return "রিসেন্ট";
            case "scroll_down": return "নিচে স্ক্রল";
            case "scroll_up": return "উপরে স্ক্রল";
            case "read_screen": return "স্ক্রিন পড়ো";
            case "click": return "ক্লিক";
            case "type": return "type";
            case "stop": return "বন্ধ হও";
            default: return "";
        }
    }

    /**
     * ব্যবহারকারীর আঞ্চলিক নির্দেশকে প্রমিত কমান্ড-বাক্যে রূপান্তর করে, যাতে বিদ্যমান PhoneCmd
     * অপরিবর্তিতভাবে কাজ করে। কোনো কমান্ড-বাক্যাংশ না মিললে মূল লেখাই ফেরত দেয়।
     * অ্যাপের নাম/টাইপের লেখা ছোঁয়া হয় না (শুধু নির্দেশের শব্দ বদলায়)।
     */
    public static String commandRewrite(Profile p, String text) {
        if (p == null || text == null || text.trim().isEmpty()) return text == null ? "" : text;
        String out = text;
        // লম্বা বাক্যাংশ আগে
        List<String[]> pairs = new ArrayList<>();
        for (Command c : p.commands) {
            String std = standardCommand(c.action);
            if (std.isEmpty()) continue;
            for (String ph : c.phrases) {
                String t = ph == null ? "" : ph.trim();
                if (!t.isEmpty() && !t.equals(std)) pairs.add(new String[]{t, std});
            }
        }
        Collections.sort(pairs, new Comparator<String[]>() {
            @Override public int compare(String[] a, String[] b) { return b[0].length() - a[0].length(); }
        });
        for (String[] pr : pairs) out = replaceBounded(out, pr[0], pr[1]);
        return out;
    }

    /** লেখায় কোনো আঞ্চলিক কমান্ড আছে কিনা → action, নইলে null */
    public static String commandAction(Profile p, String text) {
        if (p == null || text == null) return null;
        String best = null; int bestLen = -1;
        for (Command c : p.commands) {
            for (String ph : c.phrases) {
                String t = ph == null ? "" : ph.trim();
                if (t.isEmpty()) continue;
                int at = text.indexOf(t);
                if (at >= 0 && bounded(text, at, at + t.length()) && t.length() > bestLen) {
                    best = c.action; bestLen = t.length();
                }
            }
        }
        return best;
    }

    // ---------------- TTS রূপান্তর ----------------
    /**
     * ফোনের নিজস্ব TTS (bn-BD)-এর জন্য উচ্চারণ-বান্ধব রূপ: অভিধানে tts রূপ থাকলে সেটি বসায়।
     * Gemini Live-এর ক্ষেত্রে এটি লেখা বদলায় না — সেখানে প্রম্পটের উচ্চারণ নির্দেশনা কাজ করে।
     */
    public static String ttsText(Profile p, String text) {
        if (p == null || text == null || text.isEmpty()) return text == null ? "" : text;
        String out = text;
        for (Entry e : p.byLenDesc) {
            if (e.tts != null && !e.tts.trim().isEmpty() && !e.tts.equals(e.word))
                out = replaceBounded(out, e.word, e.tts.trim());
        }
        return out;
    }

    /** STT biasing-এর জন্য শব্দতালিকা (Android EXTRA_BIASING_STRINGS, API 33+) */
    public static List<String> sttBiasWords(Profile p, int limit) {
        List<String> out = new ArrayList<>();
        if (p == null) return out;
        for (Command c : p.commands) for (String ph : c.phrases) if (!out.contains(ph)) out.add(ph);
        for (Entry e : p.entries) {
            if (out.size() >= limit) break;
            if (("pronoun".equals(e.category) || "question".equals(e.category) || "daily".equals(e.category))
                && !out.contains(e.word)) out.add(e.word);
        }
        return out.size() > limit ? new ArrayList<>(out.subList(0, limit)) : out;
    }

    // ---------------- Live অডিও ব্যর্থ হলে TTS fallback-এর সিদ্ধান্ত ----------------
    /**
     * এক turn-এ লাইভ অডিও ও ফোনের TTS যেন একই উত্তর দুইবার/একসঙ্গে না বাজায়,
     * তার বিশুদ্ধ-যুক্তির গেট (Android ছাড়াই পরীক্ষিত)।
     * নিয়ম: অডিও এলে fallback নয় (চললে থামাও); অডিও ছাড়া লেখা উত্তর শেষ হলে
     * বা সংযোগ/অডিও-জেনারেশন ব্যর্থ হলে লেখাটা একবারই TTS-এ পড়া হবে;
     * আংশিক অডিও বেজে থাকলে বাকিটা অনুমান করে পড়া হবে না (দ্বৈত শোনা রোধ)।
     */
    public static final class LiveFallbackGate {
        public enum Action { NONE, SPEAK, STOP_TTS }

        private boolean turnOpen = false;
        private boolean audioSeen = false;
        private boolean fallbackSpoken = false;
        private boolean fallbackSpeaking = false;

        /** নতুন turn (ব্যবহারকারীর নতুন কথা / নতুন মডেল-উত্তর শুরু) */
        public synchronized void beginTurn() {
            turnOpen = true;
            audioSeen = false;
            fallbackSpoken = false;
            // fallbackSpeaking আগের turn-এর হলে সেটা থামানো ডাকার জায়গার দায়িত্ব (interrupt/stop)
        }

        public synchronized boolean isTurnOpen() { return turnOpen; }
        public synchronized boolean isFallbackSpeaking() { return fallbackSpeaking; }

        /** লাইভ অডিও এল — চলমান fallback থাকলে থামাতে হবে */
        public synchronized Action onAudio() {
            turnOpen = true;
            audioSeen = true;
            if (fallbackSpeaking) { fallbackSpeaking = false; return Action.STOP_TTS; }
            return Action.NONE;
        }

        /** মডেলের লেখা (output transcription / text part) আসছে */
        public synchronized void onText() { turnOpen = true; }

        private Action decide(String text) {
            if (audioSeen || fallbackSpoken || fallbackSpeaking) return Action.NONE;
            if (text == null || text.trim().isEmpty()) return Action.NONE;
            fallbackSpoken = true;
            fallbackSpeaking = true;
            return Action.SPEAK;
        }

        /** turn শেষ, কিন্তু অডিও আসেনি অথচ লেখা উত্তর আছে → TTS fallback */
        public synchronized Action onTurnComplete(String text) {
            Action a = decide(text);
            turnOpen = false;
            return a;
        }

        /** সংযোগ ছিঁড়ল / অডিও জেনারেশন ব্যর্থ — লেখা থাকলে একবার পড়ে শোনাও */
        public synchronized Action onFailure(String text) {
            return decide(text);
        }

        /** fallback TTS শেষ/ব্যর্থ — পরের turn-এর জন্য মুক্ত */
        public synchronized void onFallbackDone() { fallbackSpeaking = false; }

        /** ব্যবহারকারী থামালেন (barge-in/interrupt) — চলমান fallback থামাও, turn বন্ধ */
        public synchronized Action onInterrupted() {
            turnOpen = false;
            audioSeen = false;
            fallbackSpoken = false;
            if (fallbackSpeaking) { fallbackSpeaking = false; return Action.STOP_TTS; }
            return Action.NONE;
        }

        /** সেশন বন্ধ/নতুন সেশন — সব পরিষ্কার */
        public synchronized Action reset() {
            Action a = fallbackSpeaking ? Action.STOP_TTS : Action.NONE;
            turnOpen = false;
            audioSeen = false;
            fallbackSpoken = false;
            fallbackSpeaking = false;
            return a;
        }
    }

    private static List<String> head(List<String> l, int n) {
        return l.size() <= n ? l : new ArrayList<>(l.subList(0, n));
    }
    private static String join(List<String> l, String sep) {
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < l.size(); i++) { if (i > 0) sb.append(sep); sb.append(l.get(i)); }
        return sb.toString();
    }
}
