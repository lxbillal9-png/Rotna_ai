package com.ratna.app;

import java.util.Calendar;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;
import java.util.TimeZone;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * দৈনন্দিন feature-এর pure logic (Android-মুক্ত, JVM test-যোগ্য):
 * নামাজের সময়ের অফলাইন গণনা, বাংলা সংখ্যা/টাকার পরিমাণ, খরচ-আয় বোঝা, যত্নের ধরন।
 */
public final class DailyCore {
    private DailyCore() {}

    // ---------------- বাংলা সংখ্যা ----------------
    public static String fixDigits(String s) {
        if (s == null) return "";
        StringBuilder sb = new StringBuilder(s.length());
        for (int i = 0; i < s.length(); i++) {
            char ch = s.charAt(i);
            sb.append(ch >= '০' && ch <= '৯' ? (char) ('0' + (ch - '০')) : ch);
        }
        return sb.toString();
    }

    private static final Map<String, Double> WORDS = new LinkedHashMap<>();
    static {
        String[] bn = {"শূন্য","এক","দুই","তিন","চার","পাঁচ","ছয়","সাত","আট","নয়","দশ",
            "এগারো","বারো","তেরো","চৌদ্দ","পনেরো","ষোলো","সতেরো","আঠারো","ঊনিশ","বিশ",
            "একুশ","বাইশ","তেইশ","চব্বিশ","পঁচিশ","ছাব্বিশ","সাতাশ","আটাশ","ঊনত্রিশ","ত্রিশ",
            "চল্লিশ","পঞ্চাশ","ষাট","সত্তর","আশি","নব্বই"};
        double[] v = {0,1,2,3,4,5,6,7,8,9,10,11,12,13,14,15,16,17,18,19,20,
            21,22,23,24,25,26,27,28,29,30,40,50,60,70,80,90};
        for (int i = 0; i < bn.length; i++) WORDS.put(bn[i], v[i]);
        WORDS.put("আড়াই", 2.5); WORDS.put("দেড়", 1.5); WORDS.put("সোয়া", 1.25);
    }

    /** লেখা থেকে টাকার পরিমাণ: "২০০", "দুইশো", "পাঁচশ টাকা", "১ হাজার", "দুই হাজার পাঁচশ", "আড়াই হাজার"। না পেলে -1 */
    public static double parseAmount(String raw) {
        String s = fixDigits(raw == null ? "" : raw).toLowerCase(Locale.ROOT);
        // সংখ্যা + গুণক (হাজার/লাখ/শো)
        Matcher m = Pattern.compile("(\\d+(?:\\.\\d+)?)\\s*(হাজার|লাখ|শো|শত)?").matcher(s);
        double best = -1;
        while (m.find()) {
            double n = Double.parseDouble(m.group(1));
            String mult = m.group(2);
            if ("হাজার".equals(mult)) n *= 1000;
            else if ("লাখ".equals(mult)) n *= 100000;
            else if ("শো".equals(mult) || "শত".equals(mult)) n *= 100;
            if (n > best) best = n;
        }
        if (best > 0) {
            // "২ হাজার ৫০০" ধরনের যোগ
            Matcher m2 = Pattern.compile("(\\d+)\\s*হাজার\\s+(\\d+)").matcher(s);
            if (m2.find()) best = Double.parseDouble(m2.group(1)) * 1000 + Double.parseDouble(m2.group(2));
            return best;
        }
        // শব্দে সংখ্যা
        double total = 0, cur = 0; boolean any = false;
        for (String tok : s.split("[\\s,।]+")) {
            String t = tok.trim();
            if (t.isEmpty()) continue;
            // যুক্ত রূপ: দুইশো, পাঁচশ, তিনহাজার
            boolean handled = false;
            for (String suf : new String[]{"হাজার", "লাখ", "শো", "শ"}) {
                if (t.length() > suf.length() && t.endsWith(suf)) {
                    Double base = WORDS.get(t.substring(0, t.length() - suf.length()));
                    if (base != null) {
                        double mult = suf.equals("হাজার") ? 1000 : suf.equals("লাখ") ? 100000 : 100;
                        cur += base * mult; any = true; handled = true; break;
                    }
                }
            }
            if (handled) continue;
            if (t.equals("হাজার") || t.equals("লাখ") || t.equals("শো") || t.equals("শত")) {
                double mult = t.equals("হাজার") ? 1000 : t.equals("লাখ") ? 100000 : 100;
                cur = (cur == 0 ? 1 : cur) * mult; any = true;
                if (mult >= 1000) { total += cur; cur = 0; }
                continue;
            }
            Double w = WORDS.get(t);
            if (w != null) { cur += w; any = true; }
        }
        total += cur;
        return any && total > 0 ? total : -1;
    }

    // ---------------- খরচ / আয় ----------------
    public static final class Money {
        public final boolean income; public final double amount; public final String note;
        Money(boolean i, double a, String n) { income = i; amount = a; note = n; }
    }

    private static final Pattern INCOME = Pattern.compile(
        "(পেলাম|পেয়েছি|আয়|বেতন|ইনকাম|income|got|received|বিক্রি করে পেলাম|লাভ হলো)");
    private static final Pattern EXPENSE = Pattern.compile(
        "(খরচ|কিনলাম|কিনেছি|বাজার করলাম|বাজার|দিলাম|দিয়েছি|ভাড়া|বিল দিলাম|খেলাম|খেয়েছি.*টাকা|টাকা.*খরচ|spent|paid)");

    /** "আজ ২০০ টাকা বাজার করলাম" / "৫০০ টাকা পেলাম" — টাকা শব্দ বা খরচ/আয়ের ক্রিয়া থাকতে হবে */
    public static Money parseMoney(String raw) {
        if (raw == null) return null;
        String s = raw.trim();
        boolean hasTaka = s.contains("টাকা") || s.toLowerCase(Locale.ROOT).contains("taka") || s.contains("৳");
        boolean inc = INCOME.matcher(s).find();
        boolean exp = EXPENSE.matcher(s).find();
        if (!hasTaka && !inc && !exp) return null;
        if (!inc && !exp) return null;
        double amt = parseAmount(s);
        if (amt <= 0) return null;
        String note = fixDigits(s)
            .replaceAll("\\d+(\\.\\d+)?", " ")
            .replaceAll("(আজ|আজকে|টাকা|taka|৳|করলাম|করেছি|পেলাম|পেয়েছি|খরচ|হলো|হয়েছে|আমি|আমার)", " ")
            .replaceAll("[,।.!?]+", " ").replaceAll("\\s+", " ").trim();
        if (note.length() > 60) note = note.substring(0, 60);
        return new Money(inc && !exp, amt, note);
    }

    // ---------------- যত্নের ধরন ----------------
    /** ওষুধ/খাওয়া/পানি/ঘুম — কোন যত্নের কথা, না হলে null */
    public static String careKind(String raw) {
        if (raw == null) return null;
        String s = raw.toLowerCase(Locale.ROOT);
        if (s.contains("ওষুধ") || s.contains("medicine") || s.contains("ঔষধ")) return "ওষুধ";
        if (s.contains("পানি") || s.contains("water")) return "পানি";
        if (s.contains("ঘুম") || s.contains("sleep")) return "ঘুম";
        if (s.contains("খাওয়া") || s.contains("খাবার") || s.contains("নাস্তা") || s.contains("ভাত") || s.contains("খেতে")) return "খাওয়া";
        return null;
    }

    /** যত্নের উত্তর: 1 = করেছে, -1 = করেনি, 0 = বোঝা যায়নি */
    public static int careAnswer(String raw) {
        if (raw == null) return 0;
        String s = raw.trim();
        if (Pattern.compile("(খাইনি|খায়নি|করিনি|হয়নি|ভুলে গেছি|মনে ছিল না|না,|না )").matcher(s).find()
                && careKind(s) != null) return -1;
        if (Pattern.compile("(খেয়েছি|খেলাম|করেছি|হয়েছে|খাওয়া হয়েছে|ঘুমিয়েছি|পান করেছি)").matcher(s).find()
                && careKind(s) != null) return 1;
        return 0;
    }

    // ---------------- নামাজের সময় (অফলাইন গণনা) ----------------
    public static final class City {
        public final String name; public final double lat, lng;
        City(String n, double la, double ln) { name = n; lat = la; lng = ln; }
    }

    public static final Map<String, City> CITIES = new LinkedHashMap<>();
    static {
        CITIES.put("ঢাকা", new City("ঢাকা", 23.8103, 90.4125));
        CITIES.put("চট্টগ্রাম", new City("চট্টগ্রাম", 22.3569, 91.7832));
        CITIES.put("খুলনা", new City("খুলনা", 22.8456, 89.5403));
        CITIES.put("রাজশাহী", new City("রাজশাহী", 24.3745, 88.6042));
        CITIES.put("সিলেট", new City("সিলেট", 24.9045, 91.8611));
        CITIES.put("বরিশাল", new City("বরিশাল", 22.7010, 90.3535));
        CITIES.put("রংপুর", new City("রংপুর", 25.7439, 89.2752));
        CITIES.put("ময়মনসিংহ", new City("ময়মনসিংহ", 24.7471, 90.4203));
        CITIES.put("কুমিল্লা", new City("কুমিল্লা", 23.4607, 91.1809));
        CITIES.put("নারায়ণগঞ্জ", new City("নারায়ণগঞ্জ", 23.6238, 90.5000));
        CITIES.put("গাজীপুর", new City("গাজীপুর", 23.9999, 90.4203));
        CITIES.put("কক্সবাজার", new City("কক্সবাজার", 21.4272, 92.0058));
    }

    public static City cityOf(String raw) {
        if (raw == null) return null;
        for (Map.Entry<String, City> e : CITIES.entrySet())
            if (raw.contains(e.getKey())) return e.getValue();
        String s = raw.toLowerCase(Locale.ROOT);
        if (s.contains("dhaka")) return CITIES.get("ঢাকা");
        if (s.contains("chattogram") || s.contains("chittagong")) return CITIES.get("চট্টগ্রাম");
        if (s.contains("sylhet")) return CITIES.get("সিলেট");
        if (s.contains("khulna")) return CITIES.get("খুলনা");
        if (s.contains("rajshahi")) return CITIES.get("রাজশাহী");
        if (s.contains("barishal") || s.contains("barisal")) return CITIES.get("বরিশাল");
        if (s.contains("rangpur")) return CITIES.get("রংপুর");
        return null;
    }

    /** সূর্যের অবস্থান (NOAA সরলীকৃত): declination ও equation of time */
    private static double[] sunPos(double jd) {
        double d = jd - 2451545.0;
        double g = Math.toRadians(fixAngle(357.529 + 0.98560028 * d));
        double q = fixAngle(280.459 + 0.98564736 * d);
        double l = Math.toRadians(fixAngle(q + 1.915 * Math.sin(g) + 0.020 * Math.sin(2 * g)));
        double e = Math.toRadians(23.439 - 0.00000036 * d);
        double ra = fixHour(Math.toDegrees(Math.atan2(Math.cos(e) * Math.sin(l), Math.cos(l))) / 15.0);
        double decl = Math.asin(Math.sin(e) * Math.sin(l));
        double eqt = q / 15.0 - ra;
        if (eqt > 12) eqt -= 24; else if (eqt < -12) eqt += 24;
        return new double[]{decl, eqt};
    }

    private static double fixAngle(double a) { a = a % 360; return a < 0 ? a + 360 : a; }
    private static double fixHour(double h) { h = h % 24; return h < 0 ? h + 24 : h; }

    private static double julian(int y, int m, int day) {
        if (m <= 2) { y -= 1; m += 12; }
        double a = Math.floor(y / 100.0);
        double b = 2 - a + Math.floor(a / 4.0);
        return Math.floor(365.25 * (y + 4716)) + Math.floor(30.6001 * (m + 1)) + day + b - 1524.5;
    }

    private static double hourAngle(double lat, double decl, double angleDeg) {
        double cosH = (Math.sin(Math.toRadians(-angleDeg)) - Math.sin(Math.toRadians(lat)) * Math.sin(decl))
                / (Math.cos(Math.toRadians(lat)) * Math.cos(decl));
        if (cosH < -1 || cosH > 1) return Double.NaN;
        return Math.toDegrees(Math.acos(cosH)) / 15.0;
    }

    /**
     * ৫ ওয়াক্ত + সূর্যোদয়, স্থানীয় ঘণ্টায় (দশমিক)। ক্রম: ফজর, সূর্যোদয়, যোহর, আসর, মাগরিব, এশা।
     * পদ্ধতি: করাচি (ফজর/এশা ১৮°), আসর হানাফি (ছায়া ২ গুণ) — বাংলাদেশে প্রচলিত।
     */
    public static double[] prayerTimes(int year, int month, int day, double lat, double lng, double tzHours) {
        double jd = julian(year, month, day) - lng / (15.0 * 24.0);
        double[] sp = sunPos(jd + 0.5);
        double decl = sp[0], eqt = sp[1];
        double noon = fixHour(12 - eqt);
        double fajr = noon - hourAngle(lat, decl, 18);
        double sunrise = noon - hourAngle(lat, decl, 0.833);
        double sunset = noon + hourAngle(lat, decl, 0.833);
        double isha = noon + hourAngle(lat, decl, 18);
        // আসর (হানাফি): ছায়া = ২ + tan(|lat - decl|)
        double asrAngle = Math.toDegrees(Math.atan(1.0 / (2.0 + Math.tan(Math.abs(Math.toRadians(lat) - decl)))));
        double asr = noon + hourAngle(lat, decl, -asrAngle);
        double shift = tzHours - lng / 15.0;
        return new double[]{fajr + shift, sunrise + shift, noon + shift, asr + shift, sunset + shift, isha + shift};
    }

    /** আজকের (বা দেওয়া তারিখের) সময়, ফোনের timezone অনুযায়ী */
    public static double[] prayerToday(Calendar cal, double lat, double lng) {
        double tz = cal.getTimeZone().getOffset(cal.getTimeInMillis()) / 3600000.0;
        return prayerTimes(cal.get(Calendar.YEAR), cal.get(Calendar.MONTH) + 1,
                cal.get(Calendar.DAY_OF_MONTH), lat, lng, tz);
    }

    public static String fmtTime(double hours) {
        if (Double.isNaN(hours)) return "—";
        int total = (int) Math.round(fixHour(hours) * 60);
        int h24 = (total / 60) % 24, m = total % 60;
        String ap = h24 < 12 ? "সকাল" : h24 < 16 ? "দুপুর" : h24 < 19 ? "বিকাল" : "রাত";
        int h = h24 % 12; if (h == 0) h = 12;
        return ap + " " + bnNum(h) + ":" + bnNum2(m);
    }

    public static String bnNum(long n) {
        String s = Long.toString(n); StringBuilder sb = new StringBuilder();
        for (int i = 0; i < s.length(); i++) {
            char ch = s.charAt(i);
            sb.append(ch >= '0' && ch <= '9' ? (char) ('০' + (ch - '0')) : ch);
        }
        return sb.toString();
    }

    private static String bnNum2(int n) { return bnNum(n / 10) + bnNum(n % 10); }

    public static final String[] WAQT = {"ফজর", "সূর্যোদয়", "যোহর", "আসর", "মাগরিব", "এশা"};
}
