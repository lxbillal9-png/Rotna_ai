package com.ratna.app;

import java.text.Normalizer;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * রত্না AI — Banglish / ধ্বনিভিত্তিক বাংলা বোঝার হালকা স্থানীয় ইঞ্জিন (ইন্টারনেট ছাড়াই চলে)।
 * কোনো Android নির্ভরতা নেই, তাই JVM-এ সরাসরি পরীক্ষা করা যায়।
 *
 * কাজ: (১) রোমান/মিশ্র লেখাকে একটি "স্বাভাবিক বাংলা রূপ"-এ আনা — কিন্তু নাম, অ্যাপের নাম, সংখ্যা,
 * ইমেইল/লিংক ও উদ্ধৃতি কখনো বদলায় না; (২) বাক্যের অর্থ ধরে উদ্দেশ্য (intent) ও স্লট বের করা;
 * (৩) নিশ্চিত না হলে আত্মবিশ্বাস কম দেখানো, যাতে ডাকার জায়গা AI-কে দিতে পারে।
 */
public final class BanglishCore {
    private BanglishCore() {}

    // ================= উদ্দেশ্য (intent) =================
    public static final String OPEN_APP = "OPEN_APP", CLOSE_APP = "CLOSE_APP", CALL_PHONE = "CALL_PHONE",
        CALL_WHATSAPP = "CALL_WHATSAPP", CALL_OTHER = "CALL_OTHER", OPEN_CHAT = "OPEN_CHAT", SEND_MESSAGE = "SEND_MESSAGE",
        PLAY = "PLAY", MEDIA = "MEDIA", TORCH = "TORCH", VOLUME = "VOLUME", BATTERY = "BATTERY", TIME = "TIME", DATE = "DATE",
        STATUS = "STATUS", REMINDER = "REMINDER", ALARM = "ALARM", TIMER = "TIMER", NOTE_ADD = "NOTE_ADD", TASK_ADD = "TASK_ADD",
        REMEMBER = "REMEMBER", NOTES_LIST = "NOTES_LIST", TASKS_LIST = "TASKS_LIST", SETTINGS_PAGE = "SETTINGS_PAGE",
        CONVERSATION = "CONVERSATION", UNKNOWN = "UNKNOWN";

    /** বিশ্লেষণের ফল */
    public static final class Analysis {
        public String original = "";
        /** স্বাভাবিক বাংলা রূপ (নাম/অ্যাপ/সংখ্যা অক্ষত) */
        public String bengali = "";
        public String intent = UNKNOWN;
        public double confidence = 0.0;
        public boolean question, hasBanglish, hasBengaliScript, hasLatin;
        public final Map<String, String> slots = new LinkedHashMap<String, String>();
        /** কন্টাক্ট খোঁজার বিকল্প বানান (প্রথমটি ব্যবহারকারীর লেখা হুবহু) */
        public final List<String> contactForms = new ArrayList<String>();
        /** কী কী তথ্য কম পড়েছে (contact, text, app, time ...) */
        public final List<String> missing = new ArrayList<String>();
        /** সুরক্ষিত (অপরিবর্তিত) সত্তা: নাম, অ্যাপ, নম্বর */
        public final List<String> protectedEntities = new ArrayList<String>();
        public String trace = "";
        public String slot(String k) { String v = slots.get(k); return v == null ? "" : v; }
        public boolean pureScript() { return !hasBanglish && !(hasBengaliScript && hasLatin); }
    }

    // ================= ধ্বনি-চাবি ও দূরত্ব =================
    /** রোমান বানানকে ধ্বনি-ভিত্তিক ছোট চাবিতে আনে (kemon/kemun, acho/asho একই চাবি/কাছাকাছি) */
    public static String key(String s) {
        String t = s.toLowerCase(Locale.ROOT);
        StringBuilder l = new StringBuilder();
        for (int i = 0; i < t.length(); i++) { char c = t.charAt(i); if (c >= 'a' && c <= 'z') l.append(c); }
        t = l.toString();
        t = t.replace("chh", "c").replace("ch", "c").replace("sh", "s").replace("kh", "k").replace("gh", "g")
             .replace("bh", "b").replace("dh", "d").replace("th", "t").replace("jh", "j").replace("ph", "f").replace("ck", "k");
        t = t.replace('q', 'k').replace('z', 'j').replace('v', 'b').replace('w', 'o').replace('y', 'i');
        t = t.replace("ee", "i").replace("oo", "u");
        StringBuilder b = new StringBuilder();
        for (int i = 0; i < t.length(); i++) {
            char c = t.charAt(i);
            if (b.length() > 0 && b.charAt(b.length() - 1) == c) continue;
            b.append(c);
        }
        return b.toString();
    }

    private static boolean isV(char c) { return c == 'a' || c == 'e' || c == 'i' || c == 'o' || c == 'u'; }

    private static double sub(char x, char y) {
        if (x == y) return 0;
        boolean vx = isV(x), vy = isV(y);
        if (vx && vy) {
            if ((x == 'a' && y == 'o') || (x == 'o' && y == 'a')) return 0.4;
            if ((x == 'o' && y == 'u') || (x == 'u' && y == 'o')) return 0.4;
            if ((x == 'e' && y == 'i') || (x == 'i' && y == 'e')) return 0.5;
            return 0.8;
        }
        if (!vx && !vy && ((x == 'c' && y == 's') || (x == 's' && y == 'c'))) return 0.5;
        return 1.0;
    }

    private static double indel(char c, boolean first) {
        if (c == 'h') return 0.4;
        if (isV(c)) return first ? 1.0 : 0.6;
        return 1.0;
    }

    /** ওজনযুক্ত সম্পাদনা-দূরত্ব: স্বরের অদলবদল সস্তা (a/o/u), ব্যঞ্জন ব্যয়বহুল */
    public static double wdist(String a, String b) {
        int n = a.length(), m = b.length();
        double[][] d = new double[n + 1][m + 1];
        for (int i = 1; i <= n; i++) d[i][0] = d[i - 1][0] + indel(a.charAt(i - 1), i == 1);
        for (int j = 1; j <= m; j++) d[0][j] = d[0][j - 1] + indel(b.charAt(j - 1), j == 1);
        for (int i = 1; i <= n; i++) {
            for (int j = 1; j <= m; j++) {
                double x = d[i - 1][j - 1] + sub(a.charAt(i - 1), b.charAt(j - 1));
                double y = d[i - 1][j] + indel(a.charAt(i - 1), i == 1);
                double z = d[i][j - 1] + indel(b.charAt(j - 1), j == 1);
                d[i][j] = Math.min(x, Math.min(y, z));
            }
        }
        return d[n][m];
    }

    private static double fuzzLimit(int len) { return len <= 3 ? 0.0 : (len == 4 ? 0.5 : (len == 5 ? 0.8 : 1.1)); }

    // ================= বাংলা হরফ → রোমান (কন্টাক্ট মেলানোর জন্য) =================
    private static final Map<Character, String> BN_CONS = new LinkedHashMap<Character, String>();
    private static final Map<Character, String> BN_VOW = new LinkedHashMap<Character, String>();
    private static final Map<Character, String> BN_SIGN = new LinkedHashMap<Character, String>();
    static {
        String[] cons = { "ক", "k", "খ", "k", "গ", "g", "ঘ", "g", "ঙ", "ng", "চ", "c", "ছ", "c", "জ", "j", "ঝ", "j", "ঞ", "n",
            "ট", "t", "ঠ", "t", "ড", "d", "ঢ", "d", "ণ", "n", "ত", "t", "থ", "t", "দ", "d", "ধ", "d", "ন", "n", "প", "p", "ফ", "f",
            "ব", "b", "ভ", "b", "ম", "m", "য", "j", "র", "r", "ল", "l", "শ", "s", "ষ", "s", "স", "s", "হ", "h", "\u09DC", "r", "\u09DD", "r",
            "\u09DF", "i", "ৎ", "t", "ং", "ng", "ঃ", "h" };
        for (int i = 0; i < cons.length; i += 2) BN_CONS.put(cons[i].charAt(0), cons[i + 1]);
        String[] vow = { "অ", "o", "আ", "a", "ই", "i", "ঈ", "i", "উ", "u", "ঊ", "u", "ঋ", "ri", "এ", "e", "ঐ", "oi", "ও", "o", "ঔ", "ou" };
        for (int i = 0; i < vow.length; i += 2) BN_VOW.put(vow[i].charAt(0), vow[i + 1]);
        String[] sign = { "া", "a", "ি", "i", "ী", "i", "ু", "u", "ূ", "u", "ৃ", "ri", "ে", "e", "ৈ", "oi", "ো", "o", "ৌ", "ou" };
        for (int i = 0; i < sign.length; i += 2) BN_SIGN.put(sign[i].charAt(0), sign[i + 1]);
    }

    /** বাংলা শব্দ → মোটামুটি রোমান (শুধু তুলনার জন্য, ব্যবহারকারীকে দেখানো হয় না) */
    static String bn2roman(String w) {
        w = Normalizer.normalize(w, Normalizer.Form.NFC)
            .replace("\u09A1\u09BC", "\u09DC").replace("\u09A2\u09BC", "\u09DD").replace("\u09AF\u09BC", "\u09DF");
        StringBuilder b = new StringBuilder();
        int n = w.length();
        for (int i = 0; i < n; i++) {
            char c = w.charAt(i);
            if (BN_CONS.containsKey(c)) {
                // য় = য + ় (nukta) — একত্রিত রূপ থাকলে আলাদা বসাই
                b.append(BN_CONS.get(c));
                char nx = i + 1 < n ? w.charAt(i + 1) : 0;
                boolean signNext = BN_SIGN.containsKey(nx) || nx == '\u09CD';
                boolean last = i + 1 >= n;
                if (!signNext && !last && BN_CONS.containsKey(nx)) b.append('o');
            } else if (BN_VOW.containsKey(c)) b.append(BN_VOW.get(c));
            else if (BN_SIGN.containsKey(c)) b.append(BN_SIGN.get(c));
            else if (Character.isLetterOrDigit(c) && c < 0x0980) b.append(Character.toLowerCase(c));
        }
        return b.toString();
    }

    // ================= কন্টাক্ট সূচি =================
    public static final class Match {
        /** EXACT | CLOSE | AMBIGUOUS | NONE */
        public final String kind;
        public final List<String> names;
        Match(String kind, List<String> names) { this.kind = kind; this.names = names; }
    }

    public static final class ContactIndex {
        private final List<String> names = new ArrayList<String>();
        private final List<String[]> rawToks = new ArrayList<String[]>();
        private final List<String[]> keys = new ArrayList<String[]>();
        private final Set<String> tokenSet = new HashSet<String>();
        private final Set<String> keySet = new HashSet<String>();

        public ContactIndex(Collection<String> input) {
            Set<String> seen = new HashSet<String>();
            if (input != null) for (String nm : input) {
                if (nm == null) continue;
                String t = Normalizer.normalize(nm.trim(), Normalizer.Form.NFC);
                if (t.isEmpty() || !seen.add(t.toLowerCase(Locale.ROOT))) continue;
                String[] parts = t.toLowerCase(Locale.ROOT).split("[^\\p{L}\\p{M}\\p{N}]+");
                List<String> raw = new ArrayList<String>(), ks = new ArrayList<String>();
                for (String p : parts) {
                    if (p.isEmpty()) continue;
                    raw.add(p);
                    String roman = BanglishLexicon.isLatin(p) ? p : bn2roman(p);
                    ks.add(key(roman));
                    tokenSet.add(p);
                    keySet.add(key(roman));
                }
                if (raw.isEmpty()) continue;
                names.add(t);
                rawToks.add(raw.toArray(new String[0]));
                keys.add(ks.toArray(new String[0]));
            }
        }

        public int size() { return names.size(); }
        public boolean hasToken(String low) { return tokenSet.contains(low) || (BanglishLexicon.isLatin(low) && keySet.contains(key(low)) && key(low).length() >= 3); }

        private static String[] keysOf(String form) {
            String[] parts = form.toLowerCase(Locale.ROOT).split("[^\\p{L}\\p{M}\\p{N}]+");
            List<String> ks = new ArrayList<String>();
            for (String p : parts) if (!p.isEmpty()) ks.add(key(BanglishLexicon.isLatin(p) ? p : bn2roman(p)));
            return ks.toArray(new String[0]);
        }

        private List<Integer> subsetMatches(String[] q) {
            List<Integer> out = new ArrayList<Integer>();
            if (q.length == 0) return out;
            for (int i = 0; i < names.size(); i++) {
                List<String> have = Arrays.asList(keys.get(i));
                boolean all = true;
                for (String k : q) if (!have.contains(k)) { all = false; break; }
                if (all) out.add(i);
            }
            return out;
        }

        private List<Integer> fullMatches(String[] q) {
            List<Integer> out = new ArrayList<Integer>();
            for (int i = 0; i < names.size(); i++) if (Arrays.equals(keys.get(i), q)) out.add(i);
            return out;
        }

        private Match result(String kind, List<Integer> idx) {
            List<String> nm = new ArrayList<String>();
            for (int i : idx) { if (nm.size() >= 6) break; nm.add(names.get(i)); }
            return new Match(kind, nm);
        }

        /** forms: ব্যবহারকারীর লেখা বানান (আগে হুবহু, পরে ছাঁটা)। relKey != null হলে আত্মীয়-সমার্থক ধরেও খোঁজে। */
        public Match find(List<String> forms, String relKey) {
            for (String f : forms) {
                String fl = Normalizer.normalize(f, Normalizer.Form.NFC).trim().toLowerCase(Locale.ROOT);
                for (int i = 0; i < names.size(); i++) if (names.get(i).toLowerCase(Locale.ROOT).equals(fl)) {
                    int dup = 0;
                    for (String nm : names) if (nm.toLowerCase(Locale.ROOT).equals(fl)) dup++;
                    List<Integer> one = new ArrayList<Integer>(); one.add(i);
                    return result(dup == 1 ? "EXACT" : "AMBIGUOUS", one);
                }
                String[] q = keysOf(f);
                if (q.length == 0) continue;
                List<Integer> all = new ArrayList<Integer>(fullMatches(q));
                for (int i : subsetMatches(q)) if (!all.contains(i)) all.add(i);
                if (all.size() == 1) return result("EXACT", all);
                if (all.size() > 1) return result("AMBIGUOUS", all);
            }
            if (relKey != null && BanglishLexicon.REL_SYNONYMS.containsKey(relKey)) {
                List<Integer> all = new ArrayList<Integer>();
                for (String syn : BanglishLexicon.REL_SYNONYMS.get(relKey)) {
                    for (int i : subsetMatches(keysOf(syn))) if (!all.contains(i)) all.add(i);
                }
                if (all.size() == 1) return result("EXACT", all);
                if (all.size() > 1) return result("AMBIGUOUS", all);
                return new Match("NONE", new ArrayList<String>());
            }
            // ফাজি: এক শব্দের নাম, শুধু একক সেরা মিল — আর সেটা "কাছাকাছি" বলে চিহ্নিত (নিজে নিজে বদলানো হয় না)
            if (!forms.isEmpty()) {
                String[] q = keysOf(forms.get(forms.size() > 1 ? 0 : 0));
                if (q.length == 1 && q[0].length() >= 4) {
                    double best = 9; List<Integer> bi = new ArrayList<Integer>();
                    for (int i = 0; i < names.size(); i++) {
                        double bd = 9;
                        for (String k : keys.get(i)) bd = Math.min(bd, wdist(q[0], k));
                        if (bd < best - 1e-9) { best = bd; bi.clear(); bi.add(i); }
                        else if (Math.abs(bd - best) < 1e-9) bi.add(i);
                    }
                    if (best <= fuzzLimit(q[0].length()) && !bi.isEmpty()) return result(bi.size() == 1 ? "CLOSE" : "AMBIGUOUS", bi);
                }
            }
            return new Match("NONE", new ArrayList<String>());
        }
    }

    // ================= টোকেন =================
    static final class Tok {
        String raw; int start, end; char kind; // L=লাতিন B=বাংলা N=সংখ্যা M=মিশ্র E=ইমেইল/লিংক Q=উদ্ধৃতি
    }

    private static boolean isTokChar(char c) {
        if (Character.isLetterOrDigit(c)) return true;
        int t = Character.getType(c);
        return t == Character.NON_SPACING_MARK || t == Character.COMBINING_SPACING_MARK || c == '_' || c == '@' || c == '\u200c' || c == '\u200d';
    }

    private static boolean isDigit(char c) { return (c >= '0' && c <= '9') || (c >= '\u09E6' && c <= '\u09EF'); }

    private static final Set<String> GLUE_SUFFIX = new HashSet<String>(Arrays.asList(
        "ta", "tay", "tae", "te", "min", "mins", "minute", "minutes", "minit", "ghonta", "hr", "hrs", "hour", "hours", "sec", "am", "pm", "টা", "টায়"));

    static List<Tok> tokenize(String s, boolean[] q, int[] colon) {
        List<Tok> out = new ArrayList<Tok>();
        colon[0] = -1;
        int n = s.length(), i = 0;
        while (i < n) {
            char c = s.charAt(i);
            if (c == '?' || c == '\uFF1F') { q[0] = true; i++; continue; }
            if (c == ':' || c == '\uFF1A') { if (colon[0] < 0) colon[0] = out.size(); i++; continue; }
            if (c == '"' || c == '\u201C') {
                int j = -1;
                for (int k = i + 1; k < n; k++) { char d = s.charAt(k); if (d == '"' || d == '\u201D') { j = k; break; } }
                if (j > i) {
                    Tok t = new Tok(); t.raw = s.substring(i + 1, j); t.start = i; t.end = j + 1; t.kind = 'Q';
                    if (t.raw.trim().length() > 0) out.add(t);
                    i = j + 1; continue;
                }
                i++; continue;
            }
            if (s.regionMatches(true, i, "http", 0, 4) || s.regionMatches(true, i, "www.", 0, 4)) {
                int j = i;
                while (j < n && !Character.isWhitespace(s.charAt(j))) j++;
                String raw = s.substring(i, j).replaceAll("[,;!?)\\]]+$", "");
                Tok t = new Tok(); t.raw = raw; t.start = i; t.end = i + raw.length(); t.kind = 'E'; out.add(t);
                i = t.end; continue;
            }
            int j = i;
            if (c == '+' && i + 1 < n && isDigit(s.charAt(i + 1))) j++;
            while (j < n) {
                char ch = s.charAt(j);
                if (isTokChar(ch)) { j++; continue; }
                boolean inner = j > i && j + 1 < n;
                if (inner && ch == '-' && isDigit(s.charAt(j - 1)) && isDigit(s.charAt(j + 1))) { j++; continue; }
                if (inner && ch == ':' && isDigit(s.charAt(j - 1)) && isDigit(s.charAt(j + 1))) { j++; continue; }
                if (inner && ch == '.' && Character.isLetterOrDigit(s.charAt(j - 1)) && Character.isLetterOrDigit(s.charAt(j + 1))
                    && (s.substring(i, j).indexOf('@') >= 0 || (isDigit(s.charAt(j - 1)) && isDigit(s.charAt(j + 1))))) { j++; continue; }
                if (inner && (ch == '\'' || ch == '\u2019') && Character.isLetter(s.charAt(j - 1)) && Character.isLetter(s.charAt(j + 1))) { j++; continue; }
                break;
            }
            if (j == i) { i++; continue; }
            Tok t = new Tok(); t.raw = s.substring(i, j); t.start = i; t.end = j;
            boolean bn = false, lat = false, dig = false;
            for (int k = 0; k < t.raw.length(); k++) {
                char ch = t.raw.charAt(k);
                if (ch >= 0x0980 && ch <= 0x09FF && !isDigit(ch)) bn = true;
                else if ((ch >= 'a' && ch <= 'z') || (ch >= 'A' && ch <= 'Z')) lat = true;
                else if (isDigit(ch)) dig = true;
            }
            if (t.raw.indexOf('@') > 0 && t.raw.indexOf('.') > 0) t.kind = 'E';
            else if (dig && !bn && !lat) t.kind = 'N';
            else if (bn && !lat) t.kind = 'B';
            else if (lat && !bn && !dig) t.kind = 'L';
            else t.kind = 'M';
            // 7tay, 10min — সংখ্যা + জানা প্রত্যয় আলাদা করি
            if (t.kind == 'M' && isDigit(t.raw.charAt(0))) {
                int k = 0;
                while (k < t.raw.length() && (isDigit(t.raw.charAt(k)) || t.raw.charAt(k) == ':' || t.raw.charAt(k) == '.')) k++;
                String suf = t.raw.substring(k).toLowerCase(Locale.ROOT);
                if (k > 0 && GLUE_SUFFIX.contains(suf)) {
                    Tok a = new Tok(); a.raw = t.raw.substring(0, k); a.start = t.start; a.end = t.start + k; a.kind = 'N';
                    Tok b = new Tok(); b.raw = t.raw.substring(k); b.start = t.start + k; b.end = t.end;
                    b.kind = BanglishLexicon.isLatin(b.raw) ? 'L' : 'B';
                    out.add(a); out.add(b); i = j; continue;
                }
            }
            out.add(t);
            i = j;
        }
        return out;
    }

    // ================= আইটেম (শ্রেণিবদ্ধ টোকেন) =================
    static final class Item {
        Tok t; String raw; String low;
        BanglishLexicon.Entry e;
        boolean fuzzy, entity, num, quoted, weak;
        String numStr;
        boolean suffixSplit;           // আগের শব্দের সঙ্গে জোড়া লাগানো প্রত্যয় (babar → baba + r)
        boolean glued;                 // এই শব্দে প্রত্যয় লেগে ছিল
        final List<String> alts = new ArrayList<String>();
        boolean has(String tag) { return e != null && e.has(tag); }
        String app() { return e == null ? null : e.param("APP"); }
        boolean isEntity() { return entity && !quoted; }
    }

    private static boolean capitalized(String raw) { return raw.length() > 0 && Character.isUpperCase(raw.charAt(0)); }

    private static final String[] SUFFIXES = { "yer", "der", "ke", "er", "te", "ye", "ay", "e", "r", "k" };

    private static BanglishLexicon.Entry sfx(String suf) {
        String k = "e";
        if (suf.equals("ke") || suf.equals("k")) k = "ke";
        else if (suf.equals("er") || suf.equals("r") || suf.equals("yer") || suf.equals("der")) k = "er";
        return BanglishLexicon.EXACT.get(k).get(0);
    }

    private static final String[] BN_SUFFIXES = { "কেই", "কে", "ের", "এর", "তে", "র", "য়", "ে" };

    // ================= বিশ্লেষণ-চালনা =================
    static final class Run {
        final String text; final ContactIndex ci; final String lastApp;
        final boolean[] q = new boolean[1]; final int[] colon = new int[1];
        List<Tok> toks; final List<Item> items = new ArrayList<Item>();
        boolean titleMode;

        Run(String text, ContactIndex ci, String lastApp) { this.text = text; this.ci = ci; this.lastApp = lastApp; }

        boolean hasContactToken(String low) { return ci != null && ci.hasToken(low); }

        void classify() {
            toks = tokenize(text, q, colon);
            int latin = 0, caps = 0;
            for (Tok t : toks) if (t.kind == 'L') { latin++; if (capitalized(t.raw)) caps++; }
            titleMode = latin >= 3 && caps * 10 >= latin * 6;
            int idx = 0;
            for (Tok t : toks) {
                Item it = new Item(); it.t = t; it.raw = t.raw;
                it.low = t.raw.toLowerCase(Locale.ROOT).replace("'", "").replace("\u2019", "");
                if (t.kind == 'Q') { it.entity = true; it.quoted = true; items.add(it); idx++; continue; }
                if (t.kind == 'E' || t.kind == 'M') { it.entity = true; items.add(it); idx++; continue; }
                if (t.kind == 'N') {
                    it.num = true;
                    items.add(it); idx++; continue;
                }
                if (t.kind == 'B') classifyBengali(it);
                else classifyLatin(it, idx);
                if (it.suffixSplit) { /* classifyLatin ইতিমধ্যে দুটি আইটেম যোগ করেছে */ idx += 2; continue; }
                if (!items.contains(it)) items.add(it);
                idx++;
            }
            postProcess();
        }

        private void classifyBengali(Item it) {
            List<BanglishLexicon.Entry> ex = BanglishLexicon.EXACT.get(it.low);
            if (ex != null) { it.e = ex.get(0); items.add(it); return; }
            for (String sf : BN_SUFFIXES) {
                if (it.low.endsWith(sf) && it.low.length() > sf.length() + 1) {
                    String stem = it.low.substring(0, it.low.length() - sf.length());
                    List<BanglishLexicon.Entry> se = BanglishLexicon.EXACT.get(stem);
                    boolean ok = se != null && (se.get(0).param("APP") != null || se.get(0).param("REL") != null);
                    if (ok || hasContactToken(stem)) {
                        Item a = new Item(); a.t = it.t; a.low = stem; a.raw = it.raw.substring(0, stem.length());
                        if (ok) a.e = se.get(0); else a.entity = true;
                        a.glued = true;
                        Item b = new Item(); b.t = it.t; b.low = sf; b.raw = sf; b.suffixSplit = true;
                        b.e = (sf.equals("কে") || sf.equals("কেই")) ? BanglishLexicon.EXACT.get("ke").get(0)
                            : (sf.equals("এর") || sf.equals("ের") || sf.equals("র")) ? BanglishLexicon.EXACT.get("er").get(0) : BanglishLexicon.EXACT.get("e").get(0);
                        items.add(a); items.add(b); it.suffixSplit = true; return;
                    }
                }
            }
            it.entity = true;
            for (String sf : BN_SUFFIXES) if (it.low.endsWith(sf) && it.low.length() > sf.length() + 1) { it.alts.add(it.raw.substring(0, it.raw.length() - sf.length())); break; }
            items.add(it);
        }

        private void classifyLatin(Item it, int idx) {
            String raw = it.raw, low = it.low;
            boolean mid = !titleMode && idx > 0 && capitalized(raw);
            List<BanglishLexicon.Entry> ex = BanglishLexicon.EXACT.get(low);
            if (ex != null) {
                BanglishLexicon.Entry e0 = ex.get(0);
                if (mid && e0.param("APP") == null && hasContactToken(low)) { it.entity = true; items.add(it); return; }
                it.e = e0; items.add(it); return;
            }
            if (raw.length() >= 2 && raw.equals(raw.toUpperCase(Locale.ROOT)) && !titleMode) { it.entity = true; items.add(it); return; }
            // প্রত্যয়-লাগানো: babar, whatsappe, joyke
            for (String sf : SUFFIXES) {
                if (low.endsWith(sf) && low.length() - sf.length() >= 2) {
                    String stem = low.substring(0, low.length() - sf.length());
                    List<BanglishLexicon.Entry> se = BanglishLexicon.EXACT.get(stem);
                    boolean ok = se != null && (se.get(0).param("APP") != null || se.get(0).param("REL") != null);
                    if (ok || hasContactToken(stem)) {
                        Item a = new Item(); a.t = it.t; a.low = stem; a.raw = raw.substring(0, stem.length()); a.glued = true;
                        if (ok) a.e = se.get(0); else a.entity = true;
                        Item b = new Item(); b.t = it.t; b.low = sf; b.raw = sf; b.suffixSplit = true; b.e = sfx(sf);
                        items.add(a); items.add(b); it.suffixSplit = true; return;
                    }
                }
            }
            String k = key(low);
            boolean prot = mid || hasContactToken(low);
            if (!prot && k.length() >= 3) {
                List<BanglishLexicon.Entry> kl = BanglishLexicon.BY_KEY.get(k);
                if (kl != null && kl.size() == 1 && (!kl.get(0).has("NOFUZZY") || kl.get(0).param("APP") != null)) {
                    it.e = kl.get(0); it.fuzzy = true; items.add(it); return;
                }
                if (kl != null && kl.size() > 1) { /* দ্ব্যর্থক — অনুমান নয় */ }
            }
            if (!prot && k.length() >= 4) {
                double best = 9, second = 9; BanglishLexicon.Entry be = null;
                double lim = fuzzLimit(k.length());
                for (Object[] f : BanglishLexicon.FUZZ) {
                    String fk = (String) f[0];
                    if (Math.abs(fk.length() - k.length()) > 1) continue;
                    double d = wdist(k, fk);
                    BanglishLexicon.Entry fe = (BanglishLexicon.Entry) f[1];
                    if (be != null && fe == be) { if (d < best) best = d; continue; }
                    if (d < best) { second = best; best = d; be = fe; }
                    else if (d < second) second = d;
                }
                if (be != null && best <= lim && second - best >= 0.3) { it.e = be; it.fuzzy = true; items.add(it); return; }
            }
            it.entity = true;
            for (String sf : new String[] { "ke", "er", "r" }) {
                if (low.endsWith(sf) && low.length() - sf.length() >= 3) { it.alts.add(raw.substring(0, raw.length() - sf.length())); break; }
            }
            items.add(it);
        }

        private void postProcess() {
            // ফাজি-মেলানো শব্দের পরে ke/er থাকলে সেটা আসলে নাম — নাম অক্ষত রাখি
            for (int i = 0; i + 1 < items.size(); i++) {
                Item a = items.get(i), b = items.get(i + 1);
                if (a.fuzzy && a.e != null && (b.has("K") || b.has("R") || b.has("WITH"))) { a.e = null; a.fuzzy = false; a.entity = true; }
            }
            // সংখ্যা-শব্দ শুধু একক/ঘড়ির আগে সংখ্যা; নইলে সাধারণ শব্দ (নাম ভাবা হয় না)
            for (int i = 0; i < items.size(); i++) {
                Item a = items.get(i);
                String nv = a.e == null ? null : a.e.param("NUM");
                if (nv == null) continue;
                Item nx = i + 1 < items.size() ? items.get(i + 1) : null;
                boolean valid = nx != null && (nx.has("UNIT") || nx.has("TA") || nx.has("CLOCK"));
                if (!valid) { a.weak = true; continue; }
                if (!nv.contains(".")) { a.numStr = nv; a.num = true; }
            }
            // একই শব্দ পরপর দুবার (ভয়েসে তোতলামি) — একটি রাখি
            for (int i = items.size() - 1; i > 0; i--) {
                Item a = items.get(i), b = items.get(i - 1);
                if (a.e != null && b.e == a.e && !a.has("NUM") && !a.has("TA")) items.remove(i);
            }
        }

        // ---------- সাহায্যকারী ----------
        boolean has(String tag) { for (Item it : items) if (it.has(tag)) return true; return false; }
        Item first(String tag) { for (Item it : items) if (it.has(tag)) return it; return null; }
        int indexOf(Item x) { return items.indexOf(x); }
        Item appItem() { for (Item it : items) if (it.app() != null && !it.fuzzy) return it; return null; }
        Item at(int i) { return i >= 0 && i < items.size() ? items.get(i) : null; }

        boolean isEntityOnly(Item it) { return it.entity && !it.quoted; }

        /** এন্টিটি-রান: পরপর নাম-জাতীয় আইটেম */
        List<int[]> entityRuns(int limit) {
            List<int[]> runs = new ArrayList<int[]>();
            int s = -1;
            int end = Math.min(limit, items.size());
            for (int i = 0; i < end; i++) {
                Item it = items.get(i);
                if (isEntityOnly(it) && it.t.kind != 'E') { if (s < 0) s = i; }
                else { if (s >= 0) { runs.add(new int[] { s, i - 1 }); s = -1; } }
            }
            if (s >= 0) runs.add(new int[] { s, end - 1 });
            return runs;
        }

        String runText(int[] r) {
            // মূল লেখা থেকে হুবহু অংশ (বানান ও বড়-হাতের অক্ষর অক্ষত)
            Item lastIt = items.get(r[1]);
            int end = lastIt.glued ? lastIt.t.start + lastIt.raw.length() : lastIt.t.end;
            return text.substring(items.get(r[0]).t.start, end).trim();
        }

        List<String> runForms(int[] r) {
            List<String> f = new ArrayList<String>();
            f.add(runText(r));
            Item last = items.get(r[1]);
            if (!last.alts.isEmpty() && r[0] == r[1]) f.addAll(last.alts);
            return f;
        }

        // ---------- payload ----------
        int payloadStart() {
            if (colon[0] >= 0 && colon[0] < items.size()) return colon[0];
            int last = -1;
            for (int i = 0; i < items.size(); i++) {
                Item it = items.get(i);
                if (it.has("V_SEND") || it.has("V_WRITE") || it.has("V_KEEP") || it.has("JE") || it.has("V_TELL")
                    || ((it.has("LV_DO") || it.has("LV_GIVE")) && (it.has("IMP") || it.has("CONV")))) last = i;
            }
            if (last >= 0 && last + 1 < items.size()) return last + 1;
            return -1;
        }

        String payloadText(int ps) {
            if (ps < 0 || ps >= items.size()) return "";
            String p = text.substring(items.get(ps).t.start).trim();
            if (p.length() >= 2 && p.charAt(0) == '"' && p.charAt(p.length() - 1) == '"') p = p.substring(1, p.length() - 1).trim();
            return p;
        }

        // ---------- বাংলা রূপ তৈরি ----------
        String bn(boolean forReminder) {
            List<String> out = new ArrayList<String>();
            List<Item> prevItem = new ArrayList<Item>();
            for (int i = 0; i < items.size(); i++) {
                Item it = items.get(i);
                if (it.has("TA") && !prevItem.isEmpty() && !out.isEmpty() && prevItem.get(prevItem.size() - 1).num) {
                    out.set(out.size() - 1, out.get(out.size() - 1) + "টা"); continue;
                }
                if (it.has("E") && !it.suffixSplit && !prevItem.isEmpty() && !out.isEmpty() && prevItem.get(prevItem.size() - 1).num
                    && prevItem.get(prevItem.size() - 1).raw.matches("\\d{1,2}(:\\d{2})?")) {
                    out.set(out.size() - 1, out.get(out.size() - 1) + "টায়"); continue;
                }
                if (it.has("IGN") || it.has("VOC") || it.has("TA") || it.has("ONE") && forReminder) continue;
                if (forReminder && (it.has("N_REMINDER") || it.has("V_CAUSE") || it.has("PLEASE") || it.has("GREET")
                    || ((it.has("LV_DO") || it.has("LV_GIVE")) && !it.has("PROG") && !it.has("PAST") && !it.has("FUT")) || it.has("P1K")
                    || (it.has("N_MIND") && i + 1 < items.size() && items.get(i + 1).has("V_CAUSE")))) continue;
                if (it.has("CLOCK") && !out.isEmpty()) { out.set(out.size() - 1, out.get(out.size() - 1) + "টায়"); continue; }
                String piece;
                if (it.has("TA") ) continue;
                if (it.numStr != null) piece = it.numStr;
                else if (it.e != null && !it.entity) piece = it.e.bn;
                else piece = it.raw;
                if (it.e != null && (it.has("K") || it.has("R") || it.has("E")) && !out.isEmpty() && !prevItem.isEmpty()) {
                    Item pv = prevItem.get(prevItem.size() - 1);
                    boolean pron = pv.has("P1") || pv.has("P2") || pv.has("P3") || pv.has("P1O") || pv.has("P2O") || pv.has("P3O") || pv.has("P1K") || pv.has("P2K");
                    if (!pron && !pv.has("K") && !pv.has("R") && !pv.has("E")) {
                        String last = out.get(out.size() - 1);
                        boolean latinHead = pv.entity || pv.app() != null || pv.num || last.matches(".*[A-Za-z0-9]$");
                        String joined;
                        if (latinHead) joined = last + "-" + piece;
                        else {
                            char lc = last.charAt(last.length() - 1);
                            boolean vowelEnd = "ািীুূেৈোৌ".indexOf(lc) >= 0 || lc == 'আ' || lc == 'ই' || lc == 'উ' || lc == 'এ' || lc == 'ও';
                            if (it.has("R")) joined = last + (vowelEnd ? "র" : "ের");
                            else if (it.has("E")) joined = last + (vowelEnd ? "তে" : "ে");
                            else joined = last + "কে";
                        }
                        out.set(out.size() - 1, joined);
                        prevItem.add(it);
                        continue;
                    }
                }
                if (piece.isEmpty()) continue;
                out.add(piece); prevItem.add(it);
            }
            StringBuilder sb = new StringBuilder();
            for (String p : out) { if (sb.length() > 0) sb.append(' '); sb.append(p); }
            if (forReminder) { if (sb.length() > 0) sb.append(' '); sb.append("মনে করিয়ে দাও"); }
            else if (q[0]) sb.append('?');
            return sb.toString();
        }
    }

    // ================= সহায়ক ধারণা =================
    private static final Set<String> ENGLISH = new HashSet<String>(Arrays.asList(
        "open", "launch", "close", "exit", "quit", "kill", "call", "ring", "dial", "message", "text", "send", "play", "show", "tell", "say", "speak",
        "battery", "charge", "charging", "time", "date", "day", "volume", "sound", "torch", "flashlight", "flash", "alarm", "reminder", "remind", "timer",
        "note", "notes", "task", "tasks", "todo", "settings", "setting", "chat", "inbox", "video", "song", "songs", "music", "photo", "pic", "picture",
        "phone", "mobile", "please", "you", "my", "me", "your", "our", "what", "whats", "how", "much", "when", "where", "why", "which", "the", "on", "off",
        "up", "down", "stop", "pause", "start", "now", "today", "tomorrow", "morning", "night", "noon", "afternoon", "evening", "minute", "minutes", "hour",
        "hours", "second", "seconds", "after", "later", "before", "with", "for", "from", "and", "or", "yes", "no", "ok", "okay", "hi", "hello", "do", "make",
        "can", "could", "able", "want", "need", "write", "add", "find", "search", "increase", "decrease", "raise", "lower", "reduce", "mute", "silent",
        "full", "max", "min", "more", "less", "i", "it", "this", "that", "these", "those", "she", "he", "his", "her", "thanks", "thank", "good", "fine",
        "great", "news", "status", "weather", "name", "number", "contact", "contacts", "app", "apps", "application", "know", "understand", "follow",
        "sure", "confirm", "proceed", "cancel", "mother", "father", "dad", "mom", "mum", "papa", "brother", "sister", "daddy", "mummy", "mommy", "slow",
        "slowly", "louder", "loudly", "quick", "quickly", "fast", "sec", "secs", "min", "mins", "hr", "hrs", "one", "two", "three", "four", "five", "six",
        "seven", "eight", "nine", "ten", "little", "bit", "in", "at", "is", "are", "am", "to", "of", "a", "an", "was", "so", "then", "just", "some", "any",
        "dont", "don", "not", "nope", "wifi", "bluetooth", "whatsapp", "facebook", "youtube", "messenger", "imo", "instagram", "telegram", "gmail", "chrome",
        "camera", "gallery", "maps", "map", "spotify", "netflix", "zoom", "snapchat", "tiktok", "if", "that", "dail", "umm", "uh", "ah", "mine", "up"));

    private static final Set<String> DEVICE_NOUN = new HashSet<String>(Arrays.asList(
        "N_TORCH", "N_VOLUME", "N_BRIGHT", "N_WIFI", "N_BT", "N_BATTERY", "N_CHARGE", "N_ALARM", "N_TIMER", "N_REMINDER", "N_NOTE", "N_TASK"));

    private static boolean lvImperative(Run r) {
        for (Item it : r.items)
            if ((it.has("LV_DO") || it.has("LV_GIVE")) && (it.has("IMP") || it.has("CONV") || it.has("POLITE"))) return true;
        return false;
    }

    private static boolean isRequest(Run r) {
        boolean imp = false, inf = false;
        for (Item it : r.items) {
            if (it.e == null) continue;
            boolean verb = false;
            for (String t : it.e.tags) if (t.startsWith("V_")) { verb = true; break; }
            if (it.has("IMP") && verb && !it.has("LV_DO") && !it.has("LV_GIVE")) imp = true;
            if (it.has("INF")) inf = true;
        }
        boolean canWant = r.has("V_CAN") || r.has("V_WANT");
        return imp || lvImperative(r) || (inf && canWant) || r.has("ON_EN") || r.has("OFF_EN");
    }

    private static boolean whoQuestion(Run r) {
        for (int i = 0; i < r.items.size(); i++) {
            Item it = r.items.get(i);
            if (!it.has("WHO") || it.suffixSplit) continue;
            Item pv = r.at(i - 1);
            if (pv == null || pv.has("P2") || pv.has("P1") || pv.has("P3")) return true;
        }
        return false;
    }

    static final class Spec {
        final List<String> forms = new ArrayList<String>();
        String rel, number, label; int from = -1, to = -1;
    }

    private static int digitCount(String s) { int c = 0; for (int i = 0; i < s.length(); i++) if (isDigit(s.charAt(i))) c++; return c; }

    private static Spec contactSpec(Run r, int limit) {
        int lim = Math.min(limit, r.items.size());
        for (int i = 0; i < lim; i++) {
            Item it = r.items.get(i);
            if (it.num && it.numStr == null && digitCount(it.raw) >= 7) {
                Spec s = new Spec(); s.number = it.raw; s.label = it.raw; s.from = s.to = i; return s;
            }
        }
        for (int i = 0; i < lim; i++) {
            Item it = r.items.get(i);
            String rel = it.e == null ? null : it.e.param("REL");
            if (rel != null && !it.fuzzy) {
                Spec s = new Spec(); s.rel = rel; s.to = i; s.from = i;
                if (i > 0 && r.items.get(i - 1).has("ADJ_REL")) s.from = i - 1;
                s.label = r.text.substring(r.items.get(s.from).t.start, it.t.start + it.raw.length()).trim();
                s.forms.add(s.label);
                if (s.from != s.to) s.forms.add(it.raw);
                return s;
            }
        }
        List<int[]> runs = r.entityRuns(lim);
        if (runs.isEmpty()) {
            for (int i = 0; i + 1 < lim; i++) {
                Item p0 = r.items.get(i), p1 = r.items.get(i + 1);
                if ((p0.has("P1") || p0.has("P2")) && p1.has("K") && !p1.suffixSplit && capitalized(p0.raw) && r.has("V_CALL")) {
                    Spec s = new Spec(); s.from = s.to = i; s.label = p0.raw; s.forms.add(p0.raw); return s;
                }
            }
            return null;
        }
        int[] pick = null;
        for (int[] run : runs) {
            Item nx = r.at(run[1] + 1);
            if (nx != null && (nx.has("K") || nx.has("R") || nx.has("WITH")) && !(nx.has("WHO") && false)) { pick = run; break; }
        }
        if (pick == null) {
            List<int[]> rest = new ArrayList<int[]>();
            for (int[] run : runs) { Item nx = r.at(run[1] + 1); if (nx == null || !nx.has("E")) rest.add(run); }
            if (rest.size() >= 1) pick = rest.get(0);
            else if (runs.size() == 1 && r.items.get(runs.get(0)[0]).glued) pick = runs.get(0);
        }
        if (pick == null) return null;
        Spec s = new Spec(); s.from = pick[0]; s.to = pick[1]; s.label = r.runText(pick); s.forms.addAll(r.runForms(pick));
        return s;
    }

    private static int[] appRun(Run r, Spec contact) {
        for (int[] run : r.entityRuns(r.items.size())) {
            if (contact != null && run[0] == contact.from) continue;
            Item nx = r.at(run[1] + 1);
            if (nx != null && (nx.has("E") || nx.has("TA"))) return run;
        }
        return null;
    }

    private static final Set<String> QUERY_SKIP_PREFIX = new HashSet<String>(Arrays.asList(
        "V_", "LV_", "APP", "P1", "P2", "P3", "DEM_"));
    private static final Set<String> QUERY_SKIP = new HashSet<String>(Arrays.asList(
        "N_SONG", "N_VIDEO", "K", "R", "E", "TA", "CLOCK", "FOR", "WITH", "FROM", "PLEASE", "VOC", "IGN", "ONE", "LITTLE", "NOW", "CONJ", "YES", "OKAY", "ON_EN", "OFF_EN"));

    private static boolean queryWord(Item it) {
        if (it.e == null || it.entity) return true;
        for (String t : it.e.tags) {
            if (QUERY_SKIP.contains(t)) return false;
            for (String p : QUERY_SKIP_PREFIX) if (t.startsWith(p)) return false;
        }
        return true;
    }

    private static String queryText(Run r) {
        StringBuilder sb = new StringBuilder();
        for (Item it : r.items) {
            if (it.num && it.numStr != null) continue;
            if (queryWord(it)) { if (sb.length() > 0) sb.append(' '); sb.append(it.raw); }
        }
        return sb.toString().trim();
    }

    private static boolean hasFuzzyDecisive(Run r) {
        for (Item it : r.items) if (it.fuzzy && it.e != null) for (String t : it.e.tags) if (t.startsWith("V_") || t.startsWith("N_")) return true;
        return false;
    }

    private static void done(Analysis a, String intent, double conf, String why) {
        a.intent = intent; a.confidence = conf; a.trace = why;
    }

    // ================= উদ্দেশ্য-নির্ণয় =================
    private static void decide(Run r, Analysis a) {
        boolean request = isRequest(r);
        boolean neg = r.has("NEG");
        boolean canWant = r.has("V_CAN") || r.has("V_WANT");
        boolean howto = r.has("Q_HOWTO") || r.has("Q_WHY") || r.has("Q_WHERE") || r.has("Q_WHICH") || r.has("Q_WHOSE");
        boolean who = whoQuestion(r);
        boolean question = r.q[0] || howto || r.has("Q_WHAT") || r.has("Q_HOW") || r.has("Q_HOWMUCH") || r.has("Q_COUNT") || r.has("Q_WHEN") || who;
        a.question = question;
        boolean statement = false;
        for (Item it : r.items) if (it.has("PROG") || it.has("PAST") || it.has("FUT")) statement = true;
        boolean blocked = (howto && !canWant) || (statement && !request);   // "কীভাবে খুলব?", "করছি" — নির্দেশ নয়
        Item app = r.appItem();
        String appName = app == null ? null : app.app();

        // ---- ১. মনে রাখা / নোট / টাস্ক ----
        if (r.has("N_NOTE") || r.has("N_TASK")) {
            boolean note = r.has("N_NOTE");
            int ps = r.payloadStart();
            String payload = r.payloadText(ps);
            if (r.has("V_SHOW") && payload.isEmpty()) { done(a, note ? NOTES_LIST : TASKS_LIST, 0.9, "list"); return; }
            if (request && !blocked) {
                a.slots.put("text", payload);
                if (payload.isEmpty()) a.missing.add("text");
                done(a, note ? NOTE_ADD : TASK_ADD, payload.isEmpty() ? 0.6 : 0.9, "note/task");
                return;
            }
        }
        if (r.has("V_KEEP") && r.has("N_MIND") && !blocked) {
            int ps = r.payloadStart();
            String payload = r.payloadText(ps);
            a.slots.put("text", payload);
            if (payload.isEmpty()) a.missing.add("text");
            done(a, REMEMBER, payload.isEmpty() ? 0.6 : 0.88, "remember");
            return;
        }

        // ---- ২. রিমাইন্ডার / অ্যালার্ম / টাইমার ----
        boolean remind = r.has("N_REMINDER") || (r.has("N_MIND") && r.has("V_CAUSE"));
        if (remind && (request || canWant) && !blocked) {
            a.slots.put("reminder", r.bn(true));
            done(a, REMINDER, neg ? 0.5 : 0.9, "reminder");
            return;
        }
        if (r.has("N_ALARM") && request && !blocked) { a.slots.put("reminder", r.bn(true)); done(a, ALARM, 0.88, "alarm"); return; }
        if (r.has("N_TIMER") && request && !blocked) { a.slots.put("reminder", r.bn(true)); done(a, TIMER, 0.88, "timer"); return; }

        // ---- ৩. ফোনের জিনিস ----
        if (r.has("N_TORCH") && (request || question) && !blocked) {
            boolean off = r.has("V_OFF") || r.has("V_CLOSE") || r.has("V_STOP") || r.has("OFF_EN");
            a.slots.put("on", off ? "0" : "1");
            done(a, TORCH, neg ? 0.5 : 0.93, "torch");
            return;
        }
        if (r.has("N_VOLUME") && (request || r.has("MUTE")) && !blocked) {
            String pct = "";
            for (Item it : r.items) if (it.num && it.numStr == null && digitCount(it.raw) <= 3) { try { int v = Integer.parseInt(it.raw.replaceAll("[^0-9]", "")); if (v >= 0 && v <= 100) pct = String.valueOf(v); } catch (NumberFormatException ex) { } }
            if (!pct.isEmpty()) a.slots.put("percent", pct);
            else if (r.has("MUTE") || r.has("V_CLOSE") || r.has("V_OFF")) a.slots.put("percent", "0");
            else if (r.has("MORE") && !r.has("LESS") && r.items.size() > 0 && (r.first("MORE").t.raw.equalsIgnoreCase("full") || r.first("MORE").t.raw.equalsIgnoreCase("max") || r.first("MORE").t.raw.equalsIgnoreCase("maximum") || r.first("MORE").t.raw.equals("পুরো") || r.first("MORE").t.raw.equalsIgnoreCase("puro"))) a.slots.put("percent", "100");
            else if (r.has("V_DEC") || r.has("LESS") || r.has("ADV_SLOW")) a.slots.put("dir", "down");
            else if (r.has("V_INC") || r.has("MORE") || r.has("ADV_LOUD")) a.slots.put("dir", "up");
            else a.missing.add("level");
            done(a, VOLUME, a.missing.isEmpty() ? 0.9 : 0.6, "volume");
            return;
        }
        if ((r.has("N_BATTERY") || r.has("N_CHARGE")) && (question || request || r.has("V_SHOW")) && !r.has("V_CALL") && !howto) {
            done(a, BATTERY, 0.93, "battery"); return;
        }
        if ((r.has("N_TIME") || r.has("V_RINGTIME")) && (question || r.has("V_SHOW") || request) && !r.has("N_REMINDER") && !howto) {
            done(a, TIME, 0.9, "time"); return;
        }
        if ((r.has("N_DATE") || (r.has("N_DAY") && r.has("TODAY"))) && (question || r.has("V_SHOW") || request) && !howto) {
            done(a, DATE, 0.9, "date"); return;
        }
        if (r.has("N_STATUS") && r.has("N_PHONE") && !howto) { done(a, STATUS, 0.85, "status"); return; }
        if ((r.has("N_WIFI") || r.has("N_BT")) && (request || r.has("V_ON") || r.has("V_START")) && !blocked) {
            a.slots.put("page", r.has("N_WIFI") ? "wifi" : "bluetooth");
            done(a, SETTINGS_PAGE, 0.85, "settings-page");
            return;
        }

        // ---- ৪. চ্যাট / কল / মেসেজ ----
        Spec spec = contactSpec(r, r.items.size());
        boolean callWord = r.has("V_CALL");
        Item phone = r.first("N_PHONE");
        boolean phoneCall = false;
        if (phone != null && !callWord && spec != null) {
            int pi = r.indexOf(phone);
            Item nx = r.at(pi + 1);
            boolean gen = nx != null && nx.has("R");
            boolean lvNear = false;
            for (int k = pi + 1; k < Math.min(r.items.size(), pi + 4); k++) { Item x = r.items.get(k); if ((x.has("LV_DO") || x.has("LV_GIVE")) && (x.has("IMP") || x.has("CONV") || x.has("POLITE") || x.has("INF"))) lvNear = true; }
            phoneCall = !gen && lvNear;
        }
        boolean talkTo = r.has("N_TALK") && spec != null && (r.has("V_TELL") || r.has("V_WANT") || lvImperative(r));

        if (r.has("N_CHAT") && (r.has("V_OPEN") || r.has("V_SHOW") || r.has("V_START")) && !blocked) {
            String an = appName == null ? "WhatsApp" : appName;
            a.slots.put("app", an);
            if (spec != null) putSpec(a, spec); else if (appName != null) { /* শুধু অ্যাপ খোলা */ }
            if (spec == null) { done(a, OPEN_APP, appName != null ? 0.8 : 0.5, "chat-no-contact"); a.slots.put("appKnown", appName != null ? "1" : ""); return; }
            done(a, OPEN_CHAT, appName != null ? 0.93 : 0.65, "open-chat");
            return;
        }
        if ((callWord || phoneCall || talkTo) && !blocked) {
            boolean video = r.has("N_VIDEO");
            int[] other = appName == null ? appRun(r, spec) : null;
            if (spec == null) {
                if (question && canWant) { a.slots.put("talk", "capability"); done(a, CONVERSATION, 0.8, "capability-question"); return; }
                a.missing.add("contact");
            } else putSpec(a, spec);
            String intent = CALL_PHONE;
            if (appName != null) {
                a.slots.put("app", appName);
                intent = appName.equals("WhatsApp") ? CALL_WHATSAPP : (appName.equals("Camera") || appName.equals("Gallery") || appName.equals("Maps") || appName.equals("Chrome") || appName.equals("Gmail") ? CALL_PHONE : CALL_OTHER);
            } else if (other != null) { a.slots.put("app", r.runText(other)); intent = CALL_OTHER; }
            if (video) a.slots.put("video", "1");
            double conf = request ? 0.92 : (talkTo ? 0.7 : 0.68);
            if (!a.missing.isEmpty()) conf = 0.6;
            if (neg) conf = Math.min(conf, 0.5);
            done(a, intent, conf, "call");
            return;
        }
        if ((r.has("N_MSG") || (r.has("V_SEND") && spec != null) || (r.has("JE") && r.has("V_TELL") && spec != null)) && (request || canWant) && !blocked) {
            int ps = r.payloadStart();
            Spec ms = contactSpec(r, ps < 0 ? r.items.size() : ps);
            String payload = r.payloadText(ps);
            // "message" শব্দটিই payload-এর প্রথমে পড়ে গেলে বাদ
            if (ms == null) a.missing.add("contact"); else putSpec(a, ms);
            if (payload.isEmpty()) a.missing.add("text"); else a.slots.put("text", payload);
            a.slots.put("app", appName != null ? appName : "SMS");
            double conf = a.missing.isEmpty() ? (r.has("N_MSG") ? 0.9 : 0.72) : 0.6;
            if (neg) conf = Math.min(conf, 0.5);
            done(a, SEND_MESSAGE, conf, "message");
            return;
        }

        // ---- ৫. গান / ভিডিও চালানো ----
        boolean playVerb = r.has("V_PLAY") && (r.has("N_SONG") || r.has("N_VIDEO") || queryText(r).length() > 0 || appName != null)
            || (r.has("V_START") && (r.has("N_SONG") || r.has("N_VIDEO")));
        if (playVerb && request && !blocked && !(appName != null && queryText(r).isEmpty() && !r.has("N_SONG") && !r.has("N_VIDEO"))) {
            String qy = queryText(r);
            a.slots.put("query", qy);
            if (appName != null) a.slots.put("app", appName);
            done(a, qy.isEmpty() ? MEDIA : PLAY, qy.isEmpty() ? 0.8 : 0.88, "play");
            if (qy.isEmpty()) a.slots.put("action", "play_pause");
            return;
        }
        if ((r.has("V_STOP") || r.has("V_CLOSE") || r.has("V_OFF")) && (r.has("N_SONG") || r.has("N_VIDEO")) && request && !blocked) {
            a.slots.put("action", r.has("V_STOP") ? "play_pause" : "stop");
            done(a, MEDIA, 0.85, "media-stop");
            return;
        }

        // ---- ৬. অ্যাপ বন্ধ / খোলা ----
        boolean demApp = (r.has("DEM_FAR") || r.has("DEM_NEAR")) && r.has("N_APP");
        if (r.has("V_CLOSE") && request && !blocked && !r.has("N_PHONE") && !r.has("N_CALL")) {
            String target = appName;
            if (target == null && demApp && r.lastApp != null) target = r.lastApp;
            String raw = null;
            if (target == null) { List<int[]> runs = r.entityRuns(r.items.size()); if (!runs.isEmpty()) raw = r.runText(runs.get(0)); }
            if (target != null) { a.slots.put("app", target); a.slots.put("appKnown", "1"); }
            else if (raw != null) { a.slots.put("app", raw); }
            else a.missing.add("app");
            done(a, CLOSE_APP, !a.missing.isEmpty() ? 0.6 : (neg ? 0.5 : 0.9), "close-app");
            return;
        }
        if ((r.has("V_OPEN") || r.has("V_START")) && request && !blocked && !r.has("N_SONG") && !r.has("N_VIDEO")) {
            String target = appName;
            if (target == null && r.has("N_SETTINGS")) target = "Settings";
            if (target == null && demApp && r.lastApp != null) target = r.lastApp;
            String raw = null;
            if (target == null) {
                int[] pick = null;
                for (int[] run : r.entityRuns(r.items.size())) { Item nx = r.at(run[1] + 1); if (nx != null && (nx.has("TA") || nx.has("E"))) { pick = run; break; } }
                if (pick == null) { List<int[]> runs = r.entityRuns(r.items.size()); if (!runs.isEmpty()) pick = runs.get(0); }
                if (pick != null) raw = r.runText(pick);
            }
            if (target == null && raw == null) {
                for (Item it : r.items) if (it.low.equals("pathao") && it.t.kind == 'L') { raw = "Pathao"; break; }
            }
            if (target != null) { a.slots.put("app", target); a.slots.put("appKnown", "1"); }
            else if (raw != null) a.slots.put("app", raw);
            else a.missing.add("app");
            double conf = !a.missing.isEmpty() ? 0.55 : (target != null ? 0.95 : 0.85);
            if (neg) conf = Math.min(conf, 0.5);
            done(a, OPEN_APP, conf, "open-app");
            return;
        }

        // ---- ৭. কথোপকথন ----
        String talk = null;
        if (r.has("SALAM") || r.has("GREET")) talk = "greeting";
        else if (r.has("THANKS")) talk = "thanks";
        else if (r.has("V_UNDERSTAND")) talk = "understand";
        else if ((r.has("ADV_SLOW") || r.has("ADV_LOUD") || r.has("ADV_FAST")) && (r.has("V_TELL") || r.has("N_TALK"))) talk = "style";
        else if (r.has("P2") && (r.has("Q_HOW") || (r.has("Q_WHAT") && r.has("NEWS")))) talk = "howareyou";
        else if (r.has("Q_WHAT") && r.has("NEWS")) talk = "howareyou";
        else if (who || (r.has("P2O") && r.has("N_NAME")) || (r.has("P2") && r.has("N_NAME"))) talk = "identity";
        else if (r.has("P2") && r.has("LV_DO") && r.has("PROG")) talk = "doing";
        else if (r.has("N_TALK") && (r.has("V_TELL") || r.has("V_WANT") || r.has("V_CAN"))) talk = "talk";
        else if (r.has("V_KNOW") && r.has("P2")) talk = "understand";
        if (talk != null) { a.slots.put("talk", talk); done(a, CONVERSATION, 0.9, "conversation:" + talk); return; }

        done(a, UNKNOWN, question ? 0.25 : 0.2, "no-frame");
    }

    private static void putSpec(Analysis a, Spec s) {
        if (s.number != null) { a.slots.put("number", s.number); return; }
        a.slots.put("contact", s.label);
        if (s.rel != null) a.slots.put("rel", s.rel);
        a.contactForms.addAll(s.forms);
    }

    // ================= পাবলিক API =================
    public static Analysis analyze(String text, ContactIndex contacts, String lastApp) {
        Analysis a = new Analysis();
        a.original = text == null ? "" : text;
        if (text == null || text.trim().isEmpty()) return a;
        Run r = new Run(Normalizer.normalize(text, Normalizer.Form.NFC), contacts, lastApp);
        r.classify();
        for (Tok t : r.toks) { if (t.kind == 'B') a.hasBengaliScript = true; if (t.kind == 'L') a.hasLatin = true; }
        for (Item it : r.items) {
            if (it.e != null && it.t.kind == 'L' && it.app() == null && !it.has("IGN") && !ENGLISH.contains(it.low) && !it.suffixSplit) a.hasBanglish = true;
            if (it.entity && !it.quoted) a.protectedEntities.add(it.raw);
            else if (it.app() != null) a.protectedEntities.add(it.app());
            else if (it.num && it.numStr == null) a.protectedEntities.add(it.raw);
        }
        a.bengali = r.bn(false);
        decide(r, a);
        if (hasFuzzyDecisive(r) && a.confidence > 0.7) a.confidence = Math.max(0.7, a.confidence - 0.15);
        return a;
    }

    /** শুধু স্বাভাবিক বাংলা রূপ (নাম/অ্যাপ/সংখ্যা অক্ষত) */
    public static String toBengali(String text) {
        if (text == null || text.trim().isEmpty()) return "";
        Run r = new Run(Normalizer.normalize(text, Normalizer.Form.NFC), null, null);
        r.classify();
        return r.bn(false);
    }

    /** "YES" / "NO" / "" — অপেক্ষমাণ নিশ্চিতকরণের উত্তর (হ্যাঁ, ha, hya, ji, na, thamo ...) */
    public static String confirmOf(String text) {
        if (text == null || text.trim().isEmpty()) return "";
        Run r = new Run(text, null, null);
        r.classify();
        if (r.items.isEmpty() || r.items.size() > 6) return "";
        boolean yes = false, no = false, other = false;
        for (Item it : r.items) {
            if (it.e == null) { other = true; continue; }
            if (it.has("NO") || it.has("CANCEL")) no = true;
            else if (it.has("YES") || it.has("OKAY")) yes = true;
            else if (it.has("V_BE") || it.has("PLEASE") || it.has("LV_DO") || it.has("P1") || it.has("P2") || it.has("VOC") || it.has("IGN") || it.has("PART") || it.has("TA")) { }
            else other = true;
        }
        if (no) return other ? "" : "NO";
        if (yes && !other) return "YES";
        return "";
    }
}
