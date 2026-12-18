package com.ratna.app;

import java.util.Locale;

/**
 * ইসলামিক লাইব্রেরির বিশুদ্ধ (pure Java) মূল অংশ — Android ছাড়াই JVM-এ পরীক্ষা করা যায়।
 * সূরার নাম/আয়াত-সংখ্যা/অবতরণ-স্থান: AlQuran Cloud (quran-uthmani edition) metadata থেকে যাচাই করা।
 * বাংলা সূরা-নাম প্রচলিত বাংলা রূপ। কোনো কুরআন/হাদিসের মূল পাঠ এখানে নেই — পাঠ থাকে asset/DB-তে।
 */
public final class IslamicCore {
    private IslamicCore() {}

    public static final String[] SURAH_BN = {"ফাতিহা", "বাকারা", "আলে ইমরান", "নিসা", "মায়িদা", "আনআম", "আরাফ", "আনফাল", "তাওবা", "ইউনুস", "হুদ", "ইউসুফ", "রাদ", "ইব্রাহিম", "হিজর", "নাহল", "ইসরা", "কাহফ", "মারইয়াম", "ত্বা-হা", "আম্বিয়া", "হাজ্জ", "মুমিনুন", "নূর", "ফুরকান", "শুআরা", "নামল", "কাসাস", "আনকাবুত", "রূম", "লুকমান", "সাজদা", "আহযাব", "সাবা", "ফাতির", "ইয়াসিন", "সাফফাত", "সোয়াদ", "যুমার", "গাফির", "ফুসসিলাত", "শূরা", "যুখরুফ", "দুখান", "জাসিয়া", "আহকাফ", "মুহাম্মাদ", "ফাতহ", "হুজুরাত", "ক্বাফ", "যারিয়াত", "তূর", "নাজম", "কামার", "রাহমান", "ওয়াকিয়া", "হাদীদ", "মুজাদালা", "হাশর", "মুমতাহিনা", "সাফ", "জুমুআ", "মুনাফিকুন", "তাগাবুন", "তালাক", "তাহরীম", "মুলক", "কালাম", "হাক্কা", "মাআরিজ", "নূহ", "জিন", "মুযযাম্মিল", "মুদ্দাসসির", "কিয়ামা", "ইনসান", "মুরসালাত", "নাবা", "নাযিয়াত", "আবাসা", "তাকভীর", "ইনফিতার", "মুতাফফিফীন", "ইনশিকাক", "বুরুজ", "তারিক", "আলা", "গাশিয়া", "ফাজর", "বালাদ", "শামস", "লাইল", "দুহা", "শারহ", "তীন", "আলাক", "কদর", "বাইয়্যিনা", "যিলযাল", "আদিয়াত", "কারিয়া", "তাকাসুর", "আসর", "হুমাযা", "ফীল", "কুরাইশ", "মাউন", "কাউসার", "কাফিরুন", "নাসর", "মাসাদ", "ইখলাস", "ফালাক", "নাস"};
    public static final String[] SURAH_AR = {"سُورَةُ ٱلْفَاتِحَةِ", "سُورَةُ البَقَرَةِ", "سُورَةُ آلِ عِمۡرَانَ", "سُورَةُ النِّسَاءِ", "سُورَةُ المَائـِدَةِ", "سُورَةُ الأَنۡعَامِ", "سُورَةُ الأَعۡرَافِ", "سُورَةُ الأَنفَالِ", "سُورَةُ التَّوۡبَةِ", "سُورَةُ يُونُسَ", "سُورَةُ هُودٍ", "سُورَةُ يُوسُفَ", "سُورَةُ الرَّعۡدِ", "سُورَةُ إِبۡرَاهِيمَ", "سُورَةُ الحِجۡرِ", "سُورَةُ النَّحۡلِ", "سُورَةُ الإِسۡرَاءِ", "سُورَةُ الكَهۡفِ", "سُورَةُ مَرۡيَمَ", "سُورَةُ طه", "سُورَةُ الأَنبِيَاءِ", "سُورَةُ الحَجِّ", "سُورَةُ المُؤۡمِنُونَ", "سُورَةُ النُّورِ", "سُورَةُ الفُرۡقَانِ", "سُورَةُ الشُّعَرَاءِ", "سُورَةُ النَّمۡلِ", "سُورَةُ القَصَصِ", "سُورَةُ العَنكَبُوتِ", "سُورَةُ الرُّومِ", "سُورَةُ لُقۡمَانَ", "سُورَةُ السَّجۡدَةِ", "سُورَةُ الأَحۡزَابِ", "سُورَةُ سَبَإٍ", "سُورَةُ فَاطِرٍ", "سُورَةُ يسٓ", "سُورَةُ الصَّافَّاتِ", "سُورَةُ صٓ", "سُورَةُ الزُّمَرِ", "سُورَةُ غَافِرٍ", "سُورَةُ فُصِّلَتۡ", "سُورَةُ الشُّورَىٰ", "سُورَةُ الزُّخۡرُفِ", "سُورَةُ الدُّخَانِ", "سُورَةُ الجَاثِيَةِ", "سُورَةُ الأَحۡقَافِ", "سُورَةُ مُحَمَّدٍ", "سُورَةُ الفَتۡحِ", "سُورَةُ الحُجُرَاتِ", "سُورَةُ قٓ", "سُورَةُ الذَّارِيَاتِ", "سُورَةُ الطُّورِ", "سُورَةُ النَّجۡمِ", "سُورَةُ القَمَرِ", "سُورَةُ الرَّحۡمَٰن", "سُورَةُ الوَاقِعَةِ", "سُورَةُ الحَدِيدِ", "سُورَةُ المُجَادلَةِ", "سُورَةُ الحَشۡرِ", "سُورَةُ المُمۡتَحنَةِ", "سُورَةُ الصَّفِّ", "سُورَةُ الجُمُعَةِ", "سُورَةُ المُنَافِقُونَ", "سُورَةُ التَّغَابُنِ", "سُورَةُ الطَّلَاقِ", "سُورَةُ التَّحۡرِيمِ", "سُورَةُ المُلۡكِ", "سُورَةُ القَلَمِ", "سُورَةُ الحَاقَّةِ", "سُورَةُ المَعَارِجِ", "سُورَةُ نُوحٍ", "سُورَةُ الجِنِّ", "سُورَةُ المُزَّمِّلِ", "سُورَةُ المُدَّثِّرِ", "سُورَةُ القِيَامَةِ", "سُورَةُ الإِنسَانِ", "سُورَةُ المُرۡسَلَاتِ", "سُورَةُ النَّبَإِ", "سُورَةُ النَّازِعَاتِ", "سُورَةُ عَبَسَ", "سُورَةُ التَّكۡوِيرِ", "سُورَةُ الانفِطَارِ", "سُورَةُ المُطَفِّفِينَ", "سُورَةُ الانشِقَاقِ", "سُورَةُ البُرُوجِ", "سُورَةُ الطَّارِقِ", "سُورَةُ الأَعۡلَىٰ", "سُورَةُ الغَاشِيَةِ", "سُورَةُ الفَجۡرِ", "سُورَةُ البَلَدِ", "سُورَةُ الشَّمۡسِ", "سُورَةُ اللَّيۡلِ", "سُورَةُ الضُّحَىٰ", "سُورَةُ الشَّرۡحِ", "سُورَةُ التِّينِ", "سُورَةُ العَلَقِ", "سُورَةُ القَدۡرِ", "سُورَةُ البَيِّنَةِ", "سُورَةُ الزَّلۡزَلَةِ", "سُورَةُ العَادِيَاتِ", "سُورَةُ القَارِعَةِ", "سُورَةُ التَّكَاثُرِ", "سُورَةُ العَصۡرِ", "سُورَةُ الهُمَزَةِ", "سُورَةُ الفِيلِ", "سُورَةُ قُرَيۡشٍ", "سُورَةُ المَاعُونِ", "سُورَةُ الكَوۡثَرِ", "سُورَةُ الكَافِرُونَ", "سُورَةُ النَّصۡرِ", "سُورَةُ المَسَدِ", "سُورَةُ الإِخۡلَاصِ", "سُورَةُ الفَلَقِ", "سُورَةُ النَّاسِ"};
    public static final String[] SURAH_EN = {"Al-Faatiha", "Al-Baqara", "Aal-i-Imraan", "An-Nisaa", "Al-Maaida", "Al-An'aam", "Al-A'raaf", "Al-Anfaal", "At-Tawba", "Yunus", "Hud", "Yusuf", "Ar-Ra'd", "Ibrahim", "Al-Hijr", "An-Nahl", "Al-Israa", "Al-Kahf", "Maryam", "Taa-Haa", "Al-Anbiyaa", "Al-Hajj", "Al-Muminoon", "An-Noor", "Al-Furqaan", "Ash-Shu'araa", "An-Naml", "Al-Qasas", "Al-Ankaboot", "Ar-Room", "Luqman", "As-Sajda", "Al-Ahzaab", "Saba", "Faatir", "Yaseen", "As-Saaffaat", "Saad", "Az-Zumar", "Ghafir", "Fussilat", "Ash-Shura", "Az-Zukhruf", "Ad-Dukhaan", "Al-Jaathiya", "Al-Ahqaf", "Muhammad", "Al-Fath", "Al-Hujuraat", "Qaaf", "Adh-Dhaariyat", "At-Tur", "An-Najm", "Al-Qamar", "Ar-Rahmaan", "Al-Waaqia", "Al-Hadid", "Al-Mujaadila", "Al-Hashr", "Al-Mumtahana", "As-Saff", "Al-Jumu'a", "Al-Munaafiqoon", "At-Taghaabun", "At-Talaaq", "At-Tahrim", "Al-Mulk", "Al-Qalam", "Al-Haaqqa", "Al-Ma'aarij", "Nooh", "Al-Jinn", "Al-Muzzammil", "Al-Muddaththir", "Al-Qiyaama", "Al-Insaan", "Al-Mursalaat", "An-Naba", "An-Naazi'aat", "Abasa", "At-Takwir", "Al-Infitaar", "Al-Mutaffifin", "Al-Inshiqaaq", "Al-Burooj", "At-Taariq", "Al-A'laa", "Al-Ghaashiya", "Al-Fajr", "Al-Balad", "Ash-Shams", "Al-Lail", "Ad-Dhuhaa", "Ash-Sharh", "At-Tin", "Al-Alaq", "Al-Qadr", "Al-Bayyina", "Az-Zalzala", "Al-Aadiyaat", "Al-Qaari'a", "At-Takaathur", "Al-Asr", "Al-Humaza", "Al-Fil", "Quraish", "Al-Maa'un", "Al-Kawthar", "Al-Kaafiroon", "An-Nasr", "Al-Masad", "Al-Ikhlaas", "Al-Falaq", "An-Naas"};
    public static final String[] SURAH_MEANING_EN = {"The Opening", "The Cow", "The Family of Imraan", "The Women", "The Table", "The Cattle", "The Heights", "The Spoils of War", "The Repentance", "Jonas", "Hud", "Joseph", "The Thunder", "Abraham", "The Rock", "The Bee", "The Night Journey", "The Cave", "Mary", "Taa-Haa", "The Prophets", "The Pilgrimage", "The Believers", "The Light", "The Criterion", "The Poets", "The Ant", "The Stories", "The Spider", "The Romans", "Luqman", "The Prostration", "The Clans", "Sheba", "The Originator", "Yaseen", "Those drawn up in Ranks", "The letter Saad", "The Groups", "The Forgiver", "Explained in detail", "Consultation", "Ornaments of gold", "The Smoke", "Crouching", "The Dunes", "Muhammad", "The Victory", "The Inner Apartments", "The letter Qaaf", "The Winnowing Winds", "The Mount", "The Star", "The Moon", "The Beneficent", "The Inevitable", "The Iron", "The Pleading Woman", "The Exile", "She that is to be examined", "The Ranks", "Friday", "The Hypocrites", "Mutual Disillusion", "Divorce", "The Prohibition", "The Sovereignty", "The Pen", "The Reality", "The Ascending Stairways", "Noah", "The Jinn", "The Enshrouded One", "The Cloaked One", "The Resurrection", "Man", "The Emissaries", "The Announcement", "Those who drag forth", "He frowned", "The Overthrowing", "The Cleaving", "Defrauding", "The Splitting Open", "The Constellations", "The Morning Star", "The Most High", "The Overwhelming", "The Dawn", "The City", "The Sun", "The Night", "The Morning Hours", "The Consolation", "The Fig", "The Clot", "The Power, Fate", "The Evidence", "The Earthquake", "The Chargers", "The Calamity", "Competition", "The Declining Day, Epoch", "The Traducer", "The Elephant", "Quraysh", "Almsgiving", "Abundance", "The Disbelievers", "Divine Support", "The Palm Fibre", "Sincerity", "The Dawn", "Mankind"};
    public static final String[] SURAH_REVELATION = {"Meccan", "Medinan", "Medinan", "Medinan", "Medinan", "Meccan", "Meccan", "Medinan", "Medinan", "Meccan", "Meccan", "Meccan", "Medinan", "Meccan", "Meccan", "Meccan", "Meccan", "Meccan", "Meccan", "Meccan", "Meccan", "Medinan", "Meccan", "Medinan", "Meccan", "Meccan", "Meccan", "Meccan", "Meccan", "Meccan", "Meccan", "Meccan", "Medinan", "Meccan", "Meccan", "Meccan", "Meccan", "Meccan", "Meccan", "Meccan", "Meccan", "Meccan", "Meccan", "Meccan", "Meccan", "Meccan", "Medinan", "Medinan", "Medinan", "Meccan", "Meccan", "Meccan", "Meccan", "Meccan", "Medinan", "Meccan", "Medinan", "Medinan", "Medinan", "Medinan", "Medinan", "Medinan", "Medinan", "Medinan", "Medinan", "Medinan", "Meccan", "Meccan", "Meccan", "Meccan", "Meccan", "Meccan", "Meccan", "Meccan", "Meccan", "Medinan", "Meccan", "Meccan", "Meccan", "Meccan", "Meccan", "Meccan", "Meccan", "Meccan", "Meccan", "Meccan", "Meccan", "Meccan", "Meccan", "Meccan", "Meccan", "Meccan", "Meccan", "Meccan", "Meccan", "Meccan", "Meccan", "Medinan", "Medinan", "Meccan", "Meccan", "Meccan", "Meccan", "Meccan", "Meccan", "Meccan", "Meccan", "Meccan", "Meccan", "Medinan", "Meccan", "Meccan", "Meccan", "Meccan"};
    public static final int[] AYAH_COUNT = {7, 286, 200, 176, 120, 165, 206, 75, 129, 109, 123, 111, 43, 52, 99, 128, 111, 110, 98, 135, 112, 78, 118, 64, 77, 227, 93, 88, 69, 60, 34, 30, 73, 54, 45, 83, 182, 88, 75, 85, 54, 53, 89, 59, 37, 35, 38, 29, 18, 45, 60, 49, 62, 55, 78, 96, 29, 22, 24, 13, 14, 11, 11, 18, 12, 12, 30, 52, 52, 44, 28, 28, 20, 56, 40, 31, 50, 40, 46, 42, 29, 19, 36, 25, 22, 17, 19, 26, 30, 20, 15, 21, 11, 8, 8, 19, 5, 8, 8, 11, 11, 8, 3, 9, 5, 4, 7, 3, 6, 3, 5, 4, 5, 6};

    public static final int TOTAL_AYAHS = 6236;

    public static int ayahCount(int surah) {
        return (surah >= 1 && surah <= 114) ? AYAH_COUNT[surah - 1] : 0;
    }

    /** সূরার প্রথম আয়াতের বৈশ্বিক নম্বর (1..6236) */
    public static int globalOf(int surah, int ayah) {
        if (surah < 1 || surah > 114 || ayah < 1 || ayah > AYAH_COUNT[surah - 1]) return -1;
        int g = ayah;
        for (int i = 0; i < surah - 1; i++) g += AYAH_COUNT[i];
        return g;
    }

    /** বাংলা/আরবি-ভারতীয় সংখ্যা → ইংরেজি সংখ্যা */
    public static String latinDigits(String s) {
        if (s == null) return "";
        StringBuilder b = new StringBuilder(s.length());
        for (char c : s.toCharArray()) {
            if (c >= '০' && c <= '৯') b.append((char) ('0' + c - '০'));
            else if (c >= '٠' && c <= '٩') b.append((char) ('0' + c - '٠'));
            else b.append(c);
        }
        return b.toString();
    }

    /** মিল খোঁজার জন্য স্বাভাবিক রূপ: ছোট হাতের, যতিচিহ্ন/ফাঁক বাদ, আরবি হরকত বাদ */
    public static String norm(String s) {
        if (s == null) return "";
        String t = latinDigits(s).toLowerCase(Locale.ROOT);
        StringBuilder b = new StringBuilder(t.length());
        for (char c : t.toCharArray()) {
            if ((c >= 'ً' && c <= 'ٟ') || c == 'ٰ' || c == 'ـ') continue; // আরবি হরকত/তাতওয়ীল
            if (Character.isLetterOrDigit(c)) b.append(c);
        }
        return b.toString();
    }

    /** নাম/নম্বর থেকে সূরা নম্বর; না মিললে 0 */
    public static int surahByName(String text) {
        String n = norm(text);
        if (n.isEmpty()) return 0;
        // সরাসরি নম্বর (শুধু সংখ্যা হলে)
        try {
            int v = Integer.parseInt(n);
            return (v >= 1 && v <= 114) ? v : 0;
        } catch (NumberFormatException ignored) { }
        java.util.Set<String> tokens = new java.util.HashSet<>();
        for (String w : latinDigits(text).split("[^\\p{L}\\p{M}\\p{N}]+")) tokens.add(norm(w));
        int best = 0, bestLen = 0;
        for (int i = 0; i < 114; i++) {
            String[] names = {SURAH_BN[i], SURAH_EN[i]};
            for (String name : names) {
                String nn = norm(name);
                // ছোট নাম (জিন, নাস, হুদ) শুধু আলাদা শব্দ হিসেবে মিললে — "জিনিস" যেন সূরা জিন না হয়;
                // তবে বিভক্তি-সহ রূপ (ফাতিহার, ইয়াসিনের) চলবে
                boolean hit;
                if (nn.length() <= 3) {
                    hit = tokens.contains(nn);
                    if (!hit) for (String tok : tokens) {
                        if (tok.startsWith(nn) && tok.length() > nn.length()) {
                            String suffix = tok.substring(nn.length());
                            if (suffix.equals("র") || suffix.equals("এর") || suffix.equals("ত")
                                    || suffix.equals("য") || suffix.equals("ক")) { hit = true; break; }
                        }
                    }
                } else {
                    hit = nn.length() >= 2 && n.contains(nn);
                }
                if (hit && nn.length() > bestLen) {
                    best = i + 1; bestLen = nn.length();
                }
            }
        }
        // প্রচলিত বিকল্প নাম
        String[][] alias = {
            {"বনি ইসরাইল", "17"}, {"ইনশিরাহ", "94"}, {"লাহাব", "111"}, {"দাহর", "76"},
            {"মুমিন", "40"}, {"ইয়াসীন", "36"}, {"আর রাহমান", "55"}, {"আল কাহফ", "18"},
            {"আল মুলক", "67"}, {"আল ইখলাস", "112"}, {"আয়াতুল কুরসি", "2"},
            {"baqara", "2"}, {"yasin", "36"}, {"yaseen", "36"}, {"kahf", "18"}, {"mulk", "67"},
            {"rahman", "55"}, {"ikhlas", "112"}, {"falaq", "113"}, {"fatiha", "1"}, {"imran", "3"},
            {"maidah", "5"}, {"anfal", "8"}, {"tawba", "9"}, {"yusuf", "12"}, {"ibrahim", "14"},
            {"maryam", "19"}, {"luqman", "31"}, {"sajda", "32"}, {"ahzab", "33"}, {"muhammad", "47"},
            {"hujurat", "49"}, {"waqia", "56"}, {"hadid", "57"}, {"hashr", "59"}, {"jumuah", "62"},
            {"talaq", "65"}, {"tahrim", "66"}, {"qalam", "68"}, {"muzzammil", "73"},
            {"muddaththir", "74"}, {"qiyamah", "75"}, {"mursalat", "77"}, {"naziat", "79"},
            {"takwir", "81"}, {"infitar", "82"}, {"mutaffifin", "83"}, {"inshiqaq", "84"},
            {"buruj", "85"}, {"tariq", "86"}, {"ghashiya", "88"}, {"balad", "90"}, {"shams", "91"},
            {"bayyina", "98"}, {"zalzala", "99"}, {"adiyat", "100"}, {"qaria", "101"},
            {"takathur", "102"}, {"humaza", "104"}, {"quraish", "106"}, {"kawthar", "108"},
            {"kafirun", "109"}, {"masad", "111"}, {"ayat al kursi", "2"}, {"ayatul kursi", "2"}
        };
        for (String[] a : alias) {
            String nn = norm(a[0]);
            boolean hit = nn.length() <= 4 ? tokens.contains(nn) : n.contains(nn);
            if (hit && nn.length() > bestLen) { best = Integer.parseInt(a[1]); bestLen = nn.length(); }
        }
        return best;
    }

    // ---------- হাদিস সংকলন (fawazahmed0/hadith-api, Unlicense; 2026-12-17 যাচাই করা সংখ্যা) ----------
    public static final String[] COLL_ID = {"bukhari","muslim","abudawud","tirmidhi","nasai","ibnmajah","malik","nawawi","qudsi","mishkat","riyad","adab"};
    public static final String[] COLL_BN = {"সহিহ বুখারি","সহিহ মুসলিম","সুনান আবু দাউদ","জামি আত-তিরমিজি","সুনান আন-নাসাই","সুনান ইবনে মাজাহ","মুয়াত্তা মালিক","আরবাইন নববী (৪০ হাদিস)","৪০ হাদিসে কুদসি","মিশকাতুল মাসাবিহ","রিয়াদুস সালিহিন","আল-আদাবুল মুফরাদ"};
    public static final String[] COLL_EN = {"Sahih al-Bukhari","Sahih Muslim","Sunan Abi Dawud","Jami at-Tirmidhi","Sunan an-Nasa'i","Sunan Ibn Majah","Muwatta Malik","Forty Hadith of an-Nawawi","Forty Hadith Qudsi","Mishkat al-Masabih","Riyad as-Salihin","Al-Adab al-Mufrad"};
    /** dataset-এ মোট entry (খালি-পাঠ entry সহ; যাচাই করা — V41-তে OpenITI পাঠ গুনে) */
    public static final int[] COLL_COUNT = {7589, 7563, 5274, 3998, 5765, 4343, 1858, 42, 40, 6234, 1895, 1338};
    /** বাংলা অনুবাদ edition আছে কিনা (qudsi/mishkat/riyad/adab-এর যাচাই করা মুক্ত বাংলা edition নেই) */
    public static final boolean[] COLL_HAS_BN = {true,true,true,true,true,true,true,true,false,false,false,false};
    /** dataset-এ grading আছে কিনা (বুখারি/মুসলিম/নববী/কুদসি/রিয়াদে নেই; মিশকাত ও আদাবুল মুফরাদে আলবানির grading আছে) */
    public static final boolean[] COLL_HAS_GRADES = {false,false,true,true,true,true,true,false,false,true,false,true};
    /** APK-তে bundle করা আছে কিনা (শুধু ছোট দুটি; বাকি download pack) */
    public static final boolean[] COLL_BUNDLED = {false,false,false,false,false,false,false,true,true,false,false,false};
    /** উৎস ধরন: "hadithapi" (fawazahmed0, Unlicense) বা "openiti" (OpenITI corpus, CC BY-NC-SA 4.0) */
    public static final String[] COLL_SOURCE = {"hadithapi","hadithapi","hadithapi","hadithapi","hadithapi","hadithapi","hadithapi","hadithapi","hadithapi","openiti","openiti","openiti"};
    /** OpenITI সংকলনের সরাসরি পাঠ-URL (hadithapi হলে খালি); 2026-12-17 যাচাই করা ফাইল */
    public static final String[] COLL_URL = {"","","","","","","","","",
        "https://raw.githubusercontent.com/OpenITI/0750AH/master/data/0741KhatibTabrizi/0741KhatibTabrizi.MishkatMasabih/0741KhatibTabrizi.MishkatMasabih.Shamela0008360-ara1",
        "https://raw.githubusercontent.com/OpenITI/0700AH/master/data/0676Nawawi/0676Nawawi.RiyadSalihin/0676Nawawi.RiyadSalihin.Shamela0012014-ara1.mARkdown",
        "https://raw.githubusercontent.com/OpenITI/0275AH/master/data/0256Bukhari/0256Bukhari.AdabMufrad/0256Bukhari.AdabMufrad.Shamela0012991-ara1"};
    /** OpenITI ফাইলের আনুমানিক আকার (byte; storage সতর্কতার জন্য, যাচাই করা) */
    public static final long[] COLL_BYTES = {0,0,0,0,0,0,0,0,0, 2980108L, 1198023L, 848008L};
    /** সংকলনভিত্তিক সতর্কবার্তা (খালি হলে নেই) */
    public static final String[] COLL_NOTE = {"","","","","","","","","বাংলা অনুবাদ: Not Available",
        "শুধু আরবি মূল পাঠ (বাংলা অনুবাদ: Not Available)। আলবানি সম্পাদিত edition, নম্বর 1–6265; 31টি নম্বর আলাদা entry হিসেবে নেই (edition-এর নম্বর-ব্যবস্থা)। Grading: আলবানি।",
        "শুধু আরবি মূল পাঠ (বাংলা অনুবাদ: Not Available)। 1895 entry; নম্বর 61/501/1892 আলাদা heading হিসেবে নেই, 10টি নম্বর-টাইপো ধারাবাহিকতা অনুযায়ী সংশোধিত, 2টি entry-তে নম্বর duplicate/নেই। Grading এই edition-এ নেই (অজানা)।",
        "শুধু আরবি মূল পাঠ (বাংলা অনুবাদ: Not Available)। 1338 entry, নম্বর 1–1322; 21টি নম্বর duplicate, 5টি নম্বর নেই (edition-এর নম্বর-ব্যবস্থা)। Grading: আলবানি।"};

    public static int collIndex(String id) {
        for (int i = 0; i < COLL_ID.length; i++) if (COLL_ID[i].equals(id)) return i;
        return -1;
    }

    public static String collByName(String text) {
        String n = norm(text);
        String[][] keys = {
            {"bukhari", "বুখারি", "বুখারী", "bukhari"},
            {"muslim", "মুসলিম", "muslim"},
            {"abudawud", "আবুদাউদ", "আবু দাউদ", "abudawud", "abu dawud"},
            {"tirmidhi", "তিরমিজি", "তিরমিযি", "তিরমিজী", "tirmidhi"},
            {"nasai", "নাসাই", "নাসাঈ", "nasai", "nasa'i"},
            {"ibnmajah", "ইবনেমাজাহ", "ইবনে মাজাহ", "ibnmajah", "ibn majah"},
            {"malik", "মুয়াত্তা", "মালিক", "malik", "muwatta"},
            {"nawawi", "নববী", "নববি", "nawawi", "arbain"},
            {"qudsi", "কুদসি", "কুদসী", "qudsi"},
            {"mishkat", "মিশকাত", "mishkat", "masabih"},
            {"riyad", "রিয়াদুস সালিহিন", "রিয়াদুসসালিহিন", "রিয়াদ", "riyad", "riyadussalihin", "salihin"},
            {"adab", "আদাবুল মুফরাদ", "আল আদাব", "adab al mufrad", "adabul mufrad", "mufrad"}
        };
        for (String[] k : keys)
            for (int i = 1; i < k.length; i++)
                if (n.contains(norm(k[i]))) return k[0];
        return null;
    }

    /** grading লেখা থেকে সহজ মান: SAHIH / HASAN / DAIF / UNKNOWN (একাধিক আলেমের মত থাকলে সবই দেখানো হয়) */
    public static String gradeClass(String grades) {
        if (grades == null || grades.trim().isEmpty()) return "UNKNOWN";
        String g = grades.toLowerCase(Locale.ROOT);
        boolean daif = g.contains("daif") || g.contains("da'if") || g.contains("weak") || g.contains("munkar")
                || g.contains("mawdu") || g.contains("fabricated")
                || grades.contains("ضعيف") || grades.contains("موضوع") || grades.contains("منكر")
                || grades.contains("باطل") || grades.contains("واه");
        boolean hasan = g.contains("hasan") || grades.contains("حسن");
        boolean sahih = g.contains("sahih") || grades.contains("صحيح") || grades.contains("متفق عليه");
        if (daif && (hasan || sahih)) return "MIXED";
        if (daif) return "DAIF";
        if (sahih) return "SAHIH";
        if (hasan) return "HASAN";
        return "UNKNOWN";
    }

    public static String gradeLabelBn(String grades) {
        switch (gradeClass(grades)) {
            case "SAHIH": return "সহিহ";
            case "HASAN": return "হাসান";
            case "DAIF": return "দঈফ (দুর্বল)";
            case "MIXED": return "মতভেদ আছে (সহিহ/হাসান ও দঈফ — দুই মতই দেখুন)";
            default: return "মান dataset-এ দেওয়া নেই (অজানা)";
        }
    }

    // ---------- তিলাওয়াত অডিও (Islamic Network CDN; ব্যক্তিগত/শিক্ষামূলক ব্যবহার, ক্বারির নামসহ) ----------
    public static final String[] QARI_ID = {"ar.alafasy", "ar.husary", "ar.mahermuaiqly", "ar.saoodshuraym"};
    public static final String[] QARI_BN = {"মিশারি রাশিদ আল-আফাসি", "মাহমুদ খলিল আল-হুসারি", "মাহের আল-মুয়াইকলি", "সাউদ আশ-শুরাইম"};

    public static String ayahAudioUrl(String qariId, int globalAyah) {
        return "https://cdn.islamic.network/quran/audio/64/" + qariId + "/" + globalAyah + ".mp3";
    }

    // ---------- বাংলা ভয়েস কমান্ড ----------
    public enum Cmd { NONE, OPEN_LIBRARY, PLAY_SURAH, READ_MEANING, AYAH_MEANING, NEXT_AYAH, PREV_AYAH,
                      STOP_AUDIO, PAUSE_AUDIO, RESUME_AUDIO, HADITH, OPEN_TAFSIR, SEARCH,
                      NEXT_HADITH, PREV_HADITH, REPEAT, OPEN_COLLECTION,
                      // READ_SURAH: ক্বারির রেকর্ডিং নয়, রত্নার নিজের নির্বাচিত কণ্ঠে পাঠ
                      // (Live চালু থাকলে Gemini কণ্ঠ, নইলে নির্বাচিত ছেলে/মেয়ে পছন্দের ফোন-TTS)
                      READ_SURAH }

    /** রত্নার কণ্ঠে পাঠের ভাষা-মোড */
    public enum VoiceMode { ARABIC, BENGALI, BOTH }

    public static final class Command {
        public Cmd type = Cmd.NONE;
        public int surah = 0, ayah = 0;
        public String collection = null, query = "";
        public boolean speak = false;
        /** READ_SURAH / READ_MEANING / AYAH_MEANING / HADITH-এর পাঠ-মোড; null হলে ডিফল্ট */
        public VoiceMode mode = null;
    }

    /** কমান্ডের লেখা থেকে পাঠ-মোড; স্পষ্ট ইঙ্গিত না থাকলে null */
    public static VoiceMode voiceModeOf(String raw) {
        if (raw == null) return null;
        String n = norm(raw);
        if (has(n, "দুটোই", "দুইটাই", "দুটো", "আরবি ও বাংলা", "আরবি আর বাংলা", "আরবি এবং বাংলা",
                "arabic and bengali", "arabic ar bangla", "dutoi", "both"))
            return VoiceMode.BOTH;
        if (has(n, "আরবিতে", "আরবি পড়ো", "আরবি বলো", "আরবি শোনাও", "শুধু আরবি",
                "arabic", "arabi te", "arabite"))
            return VoiceMode.ARABIC;
        if (has(n, "বাংলা অর্থ", "বাংলায়", "বাংলা বলো", "বাংলা শোনাও", "শুধু বাংলা",
                "bengali", "bangla ortho", "banglay"))
            return VoiceMode.BENGALI;
        return null;
    }

    private static boolean has(String n, String... keys) {
        for (String k : keys) if (n.contains(norm(k))) return true;
        return false;
    }

    private static int firstNumber(String s) {
        String t = latinDigits(s);
        StringBuilder num = new StringBuilder();
        for (char c : t.toCharArray()) {
            if (Character.isDigit(c)) num.append(c);
            else if (num.length() > 0) break;
        }
        try { return num.length() == 0 ? 0 : Integer.parseInt(num.toString()); }
        catch (NumberFormatException e) { return 0; }
    }

    /** "সূরা ইয়াসিন পড়ো", "পরের আয়াত শোনাও", "পড়া বন্ধ করো" ইত্যাদি বোঝে। না মিললে NONE। */
    public static Command parse(String raw) {
        Command c = new Command();
        if (raw == null) return c;
        String t = raw.trim();
        String n = norm(t);
        if (n.isEmpty()) return c;

        // --- V41: পরের/আগের হাদিস, আবার পড়ো (বাংলা + Banglish + English) ---
        if (has(n, "পরের হাদিস", "পরবর্তী হাদিস", "porer hadith", "next hadith", "porer hadis")) {
            c.type = Cmd.NEXT_HADITH; c.collection = collByName(t); return c;
        }
        if (has(n, "আগের হাদিস", "পূর্বের হাদিস", "ager hadith", "previous hadith", "prev hadith", "ager hadis")) {
            c.type = Cmd.PREV_HADITH; c.collection = collByName(t); return c;
        }
        if (has(n, "আবার পড়ো", "আবার শোনাও", "আবার বলো", "abar poro", "abar shonao", "repeat", "read again", "play again")) {
            c.type = Cmd.REPEAT; return c;
        }
        if (has(n, "পড়া বন্ধ", "তিলাওয়াত বন্ধ", "অডিও বন্ধ", "শোনানো বন্ধ", "বন্ধ করো পড়া",
                "pora bondho", "bondho koro pora", "stop reading", "stop audio", "stop tilawat")
                || (has(n, "বন্ধ করো", "থামাও", "bondho koro", "thamaw") && has(n, "পড়া", "তিলাওয়াত", "আয়াত", "সূরা", "হাদিস", "অডিও", "pora", "surah", "hadith"))) {
            c.type = Cmd.STOP_AUDIO; return c;
        }
        if (has(n, "পরের আয়াত", "পরবর্তী আয়াত", "পরেরটা শোনাও", "নেক্সট আয়াত", "porer ayat", "next ayah", "next ayat")) { c.type = Cmd.NEXT_AYAH; return c; }
        if (has(n, "আগের আয়াত", "পূর্বের আয়াত", "আগেরটা শোনাও", "ager ayat", "previous ayah", "prev ayah")) { c.type = Cmd.PREV_AYAH; return c; }
        // শুধু "থামো" (পাঠ চলাকালে সবচেয়ে স্বাভাবিক নির্দেশ)
        if (n.equals(norm("থামো")) || n.equals(norm("রত্না থামো")) || n.equals(norm("থামাও"))
                || n.equals("thamo") || n.equals("stop")) { c.type = Cmd.STOP_AUDIO; return c; }
        if (has(n, "পজ করো", "পজ", "একটু থামো", "পড়া থামাও", "থামিয়ে রাখো", "বিরতি দাও",
                "pause koro", "pause reading", "pause")) { c.type = Cmd.PAUSE_AUDIO; return c; }
        if (has(n, "আবার চালাও", "পড়া চালাও", "চালিয়ে যাও", "রিজিউম", "resume", "pora chalao", "chaliye jao")) { c.type = Cmd.RESUME_AUDIO; return c; }

        // লাইব্রেরিতে সার্চ (আগে — "ইসলামিক লাইব্রেরিতে সার্চ করো" যেন শুধু খোলা না হয়)
        if (has(n, "লাইব্রেরিতে সার্চ", "লাইব্রেরিতে খুঁজো", "library te search", "search in islamic library",
                "search islamic library", "islamic library search", "লাইব্রেরি সার্চ")) {
            c.type = Cmd.SEARCH; c.query = t; return c;
        }
        if (has(n, "ইসলামিক লাইব্রেরি", "ইসলামি লাইব্রেরি", "কুরআন লাইব্রেরি", "হাদিসের বই খোলো", "লাইব্রেরি খোলো",
                "islamic library", "library kholo", "open library")) {
            c.type = Cmd.OPEN_LIBRARY; return c;
        }
        if (has(n, "তাফসির", "তাফসীর", "tafsir", "tafseer")) {
            c.type = Cmd.OPEN_TAFSIR;
            c.surah = surahByName(t);
            c.query = t;
            c.speak = has(n, "পড়ে শোনাও", "শোনাও", "পড়ো", "বলো", "pore shonao", "shonao", "read", "poro");
            return c;
        }
        // নির্দিষ্ট সংকলন খোলা: "রিয়াদুস সালিহিন খুলে দাও" / "open riyad as salihin"
        {
            String collOpen = collByName(t);
            if (collOpen != null && has(n, "খুলে দাও", "খোলো", "খুলো", "khule dao", "kholo", "open")) {
                c.type = Cmd.OPEN_COLLECTION; c.collection = collOpen; c.query = t; return c;
            }
        }

        String coll = collByName(t);
        if ((has(n, "হাদিস", "হাদীস", "hadith", "hadis") || coll != null)
                && (coll != null || has(n, "শোনাও", "পড়ো", "দেখাও", "খুঁজো", "খুঁজে দাও", "বলো",
                        "shonao", "poro", "khuje dao", "khujo", "find", "search", "read", "show"))) {
            c.type = Cmd.HADITH;
            c.collection = coll;
            c.query = t;
            c.mode = voiceModeOf(t);
            return c;
        }

        // সরাসরি reference "2:255" থাকলে সেটাই আগে
        java.util.regex.Matcher refM = java.util.regex.Pattern.compile("(\\d{1,3})\\s*[:：]\\s*(\\d{1,3})").matcher(latinDigits(t));
        if (refM.find() && has(n, "আয়াত", "অর্থ", "পড়ো", "শোনাও", "তিলাওয়াত")) {
            int rs = Integer.parseInt(refM.group(1)), ra = Integer.parseInt(refM.group(2));
            if (rs >= 1 && rs <= 114 && ra >= 1 && ra <= ayahCount(rs)) {
                c.surah = rs; c.ayah = ra;
                c.mode = voiceModeOf(t);
                if (c.mode == VoiceMode.BOTH) c.type = Cmd.READ_SURAH;
                else if (c.mode == VoiceMode.BENGALI || has(n, "অর্থ", "মানে", "ortho", "meaning")) {
                    c.type = Cmd.AYAH_MEANING;
                    if (c.mode == null) c.mode = VoiceMode.BENGALI;
                } else if (has(n, "বলো", "শোনাও", "পড়ে শোনাও", "bolo", "shonao") && !has(n, "তিলাওয়াত", "tilawat")) {
                    c.type = Cmd.READ_SURAH;
                    if (c.mode == null) c.mode = VoiceMode.ARABIC;
                } else c.type = Cmd.PLAY_SURAH;
                return c;
            }
        }
        int surah = surahByName(t);
        boolean surahWord = has(n, "সূরা", "সুরা", "surah", "sura");
        if (surah > 0 && (surahWord || has(n, "আয়াত", "অর্থ", "তিলাওয়াত", "ayat", "ayah", "ortho", "meaning", "tilawat", "poro", "play", "read"))) {
            c.surah = surah;
            // "সূরা বাকারা ২৫৫ আয়াত" / "২:২৫৫" ধরনের নম্বর
            java.util.regex.Matcher m = java.util.regex.Pattern.compile("(\\d+)\\s*[:：]\\s*(\\d+)").matcher(latinDigits(t));
            if (m.find()) {
                c.surah = Integer.parseInt(m.group(1));
                c.ayah = Integer.parseInt(m.group(2));
            } else if (has(n, "আয়াত", "ayat", "ayah")) {
                int v = firstNumber(t.replaceAll("সূরা|সুরা", " "));
                if (v > 0 && v <= ayahCount(c.surah) && v != c.surah) c.ayah = v;
            }
            c.mode = voiceModeOf(t);
            if (c.mode == VoiceMode.BOTH) {
                // "সূরা ফাতিহা আর বাংলা অর্থ দুটোই বলো" — আরবি তারপর বাংলা, আয়াত ধরে
                c.type = Cmd.READ_SURAH;
            } else if (c.mode == VoiceMode.BENGALI || has(n, "অর্থ", "মানে", "ortho", "meaning", "mane")) {
                c.type = c.ayah > 0 ? Cmd.AYAH_MEANING : Cmd.READ_MEANING;
                if (c.mode == null) c.mode = VoiceMode.BENGALI;
            } else if (has(n, "বলো", "পড়ে শোনাও", "শোনাও", "বলে শোনাও", "bolo", "pore shonao", "shonao", "recite")
                    && !has(n, "তিলাওয়াত", "tilawat")) {
                // "রত্না, সূরা ফাতিহা বলো" / "সূরা ইয়াসিন পড়ে শোনাও" — রত্নার নিজের কণ্ঠে আরবি পাঠ
                c.type = Cmd.READ_SURAH;
                if (c.mode == null) c.mode = VoiceMode.ARABIC;
            } else if (c.mode == VoiceMode.ARABIC) {
                c.type = Cmd.READ_SURAH;
            } else {
                // "সূরা ইয়াসিন পড়ো" / তিলাওয়াত — আগের মতো ক্বারির রেকর্ডিং (Library player)
                c.type = Cmd.PLAY_SURAH;
            }
            return c;
        }
        if (has(n, "এই আয়াতের অর্থ", "আয়াতের অর্থ শোনাও", "অর্থ শোনাও")) {
            c.type = Cmd.AYAH_MEANING; c.mode = VoiceMode.BENGALI; return c;
        }
        // "এই সূরার বাংলা অর্থ বলো" — নাম নেই; handler বর্তমান সূরা/আয়াত থেকে পড়বে
        if (has(n, "অর্থ", "মানে", "ortho", "meaning") && has(n, "বলো", "শোনাও", "পড়ো", "bolo", "shonao", "poro")) {
            c.type = Cmd.READ_MEANING; c.mode = VoiceMode.BENGALI; return c;
        }
        // "কুরআন আরবি ও বাংলা দুটোই পড়ো" — সূরার নাম নেই; handler বর্তমান/শেষ সূরা নেবে
        if (has(n, "কুরআন", "কোরআন", "quran") && voiceModeOf(t) != null
                && has(n, "পড়ো", "বলো", "শোনাও", "poro", "bolo", "shonao", "read")) {
            c.type = Cmd.READ_SURAH; c.mode = voiceModeOf(t); c.surah = surah; return c;
        }
        if (has(n, "কুরআনে খুঁজো", "কুরআনে সার্চ", "হাদিসে খুঁজো", "ইসলামিক সার্চ", "qurane khujo", "search quran", "search hadith")) {
            c.type = Cmd.SEARCH; c.query = t; return c;
        }
        return c;
    }

    /** ইসলাম-বিষয়ক প্রশ্ন কিনা (RAG চালু করার জন্য) */
    public static boolean isIslamicQuestion(String raw) {
        if (raw == null) return false;
        String n = norm(raw);
        return has(n, "কুরআন", "কোরআন", "হাদিস", "হাদীস", "সূরা", "আয়াত", "তাফসির", "তাফসীর",
                "নামাজ", "রোজা", "যাকাত", "হজ্জ", "হজ", "ইসলাম", "আল্লাহ", "নবী", "রাসূল", "রাসুল",
                "সুন্নত", "ফরজ", "ওয়াজিব", "দোয়া", "দুআ", "জান্নাত", "জাহান্নাম", "সাহাবি", "সাহাবী",
                "quran", "hadith", "surah", "ayah", "tafsir", "islam", "allah", "namaz", "salah",
                "mishkat", "riyad", "মিশকাত", "রিয়াদুস", "আদাবুল", "রোজা", "যাকাত", "সিরাত", "আকিদা", "ফিকহ");
    }

    /** সার্চের শব্দ বের করা (ছোট/সাধারণ শব্দ বাদ) */
    public static java.util.List<String> searchTerms(String raw) {
        java.util.LinkedHashSet<String> out = new java.util.LinkedHashSet<>();
        if (raw == null) return new java.util.ArrayList<>(out);
        String[] stop = {"কী","কি","কেন","কীভাবে","কিভাবে","আছে","হয়","করো","বলো","শোনাও","দাও","সম্পর্কে",
            "বিষয়ে","জানতে","চাই","রত্না","সূরা","সুরা","আয়াত","হাদিস","হাদীস","কুরআন","অর্থ","মানে","the","what","is","in","of",
            "লাইব্রেরিতে","সার্চ","খুঁজো","খুঁজে","লাইব্রেরি","khuje","dao","shonao","poro","khujo","search","find","hadith","quran","islamic","library","korো","koro","বই","সংকলন"};
        java.util.Set<String> stopSet = new java.util.HashSet<>(java.util.Arrays.asList(stop));
        String[][] synonyms = {
            {"নামাজ", "নামায"}, {"রোজা", "রোযা"}, {"হাদিস", "হাদীস"},
            {"কুরআন", "কোরআন"}, {"তাফসির", "তাফসীর"}, {"নবী", "নবি"}, {"রাসূল", "রাসুল"}
        };
        for (String w : latinDigits(raw).split("[^\\p{L}\\p{M}\\p{N}]+")) {
            String t = w.trim();
            if (t.length() >= 2 && !stopSet.contains(t.toLowerCase(Locale.ROOT))) {
                out.add(t);
                // বাংলা পাঠে ো/ৌ অনেক সময় ভাঙা রূপে (ে+া / ে+ৗ) থাকে — দুই রূপেই খুঁজি
                if (t.contains("ো") || t.contains("ৌ"))
                    out.add(t.replace("ো", "ো").replace("ৌ", "ৌ"));
                for (String[] syn : synonyms) {
                    if (t.equals(syn[0])) out.add(syn[1]);
                    if (t.equals(syn[1])) out.add(syn[0]);
                }
            }
            if (out.size() >= 10) break;
        }
        return new java.util.ArrayList<>(out);
    }

    // ---------- তাফসির edition (V41) ----------
    // উৎস: ar.muyassar/ar.jalalayn/ar.qurtubi = AlQuran Cloud; বাকিগুলো spa5k/tafsir_api
    // (MIT licence-এর repo; মূল উৎস QUL/quran.com, অনুবাদক/প্রকাশকের নামসহ কৃতিত্ব অ্যাপে থাকে,
    // ব্যক্তিগত/অবাণিজ্যিক ব্যবহারের শর্ত প্রযোজ্য)। 2026-12-17 গুনে যাচাই: spa5k edition-গুলোর
    // প্রতিটিতে 6236 entry (প্রতি আয়াত), খালি পাঠ 0। Fathul Majid (bn) মাত্র 204 entry বলে নেওয়া হয়নি।
    public static final String[] TAFSIR_ID = {
        "bn-tafseer-ibn-e-kaseer", "bn-tafsir-ahsanul-bayaan", "bengali-mokhtasar",
        "bn-tafsir-abu-bakr-zakaria", "ar-tafsir-ibn-kathir", "ar-tafsir-al-tabari",
        "ar.muyassar", "ar.jalalayn", "ar.qurtubi"};
    public static final String[] TAFSIR_BN = {
        "তাফসির ইবনে কাসির (বাংলা) — তাওহীদ পাবলিকেশন্স",
        "তাফসির আহসানুল বায়ান (বাংলা) — বায়ান ফাউন্ডেশন",
        "আল-মুখতাসার (বাংলা সংক্ষিপ্ত ব্যাখ্যা) — তাফসির সেন্টার",
        "তাফসির আবু বকর যাকারিয়া (বাংলা) — কিং ফাহদ কমপ্লেক্স",
        "তাফসির ইবনে কাসির (আরবি মূল)",
        "তাফসির আত-তাবারি (আরবি মূল)",
        "তাফসির আল-মুয়াসসার (আরবি) — কিং ফাহদ কমপ্লেক্স",
        "তাফসির আল-জালালাইন (আরবি)",
        "তাফসির আল-কুরতুবি (আরবি)"};
    /** "spa5k" (প্রতি সূরার JSON) বা "alquran" (এক ফাইলে পুরো কুরআন) */
    public static final String[] TAFSIR_SOURCE = {
        "spa5k","spa5k","spa5k","spa5k","spa5k","spa5k","alquran","alquran","alquran"};
    /** আনুমানিক download আকার MB (storage সতর্কতার জন্য; যাচাই করা মোট ফাইল-আকার) */
    public static final int[] TAFSIR_MB = {87, 10, 5, 14, 86, 59, 3, 3, 12};
    public static final int TAFSIR_EXPECTED = 6236;

    public static int tafsirIndex(String id) {
        for (int i = 0; i < TAFSIR_ID.length; i++) if (TAFSIR_ID[i].equals(id)) return i;
        return -1;
    }

    public static String tafsirSurahUrl(String edition, int surah) {
        return "https://raw.githubusercontent.com/spa5k/tafsir_api/main/tafsir/"
                + edition + "/" + surah + ".json";
    }

    // ---------- ইসলামিক বইয়ের catalog (V41, সম্প্রসারণযোগ্য) ----------
    // status: "hadith:<collection>" / "tafsir:<edition>" = অ্যাপের ভিতরে download pack;
    // "book:<id>" = OpenITI আরবি বই download pack (নিচে BOOK_PACK_*);
    // "online" = পূর্ণ পাঠ অ্যাপে নেই, শুধু অনলাইন সূত্র (Online Only স্পষ্ট লেখা থাকে)।
    public static final String[] BOOK_CAT = {
        "আকিদা", "আকিদা", "ফিকহ", "ফিকহ", "সিরাত", "সিরাত", "সাহাবিদের জীবনী",
        "ইসলামের ইতিহাস", "দোয়া ও যিকির", "দোয়া ও যিকির", "আখলাক", "আখলাক", "আখলাক"};
    public static final String[] BOOK_TITLE = {
        "আল-আকিদা আল-ওয়াসিতিয়্যা", "কিতাবুত তাওহিদ",
        "মিনহাজুত তালিবিন (শাফিয়ি ফিকহ)", "ফিকহুস সুন্নাহ",
        "সিরাতে ইবনে হিশাম", "আর-রাহিকুল মাখতুম",
        "আল-ইসাবা ফি তাময়িযিস সাহাবা", "আল-বিদায়া ওয়ান-নিহায়া",
        "আল-আযকার", "হিসনুল মুসলিম",
        "রিয়াদুস সালিহিন", "আল-আদাবুল মুফরাদ", "মিশকাতুল মাসাবিহ"};
    public static final String[] BOOK_AUTHOR = {
        "ইবনে তাইমিয়্যা", "মুহাম্মাদ ইবনে আবদুল ওয়াহহাব",
        "ইমাম নববী", "সাইয়্যিদ সাবিক",
        "ইবনে হিশাম", "সফিউর রহমান মুবারকপুরী",
        "ইবনে হাজার আল-আসকালানি", "ইবনে কাসির",
        "ইমাম নববী", "সাঈদ আল-কাহতানি",
        "ইমাম নববী", "ইমাম বুখারি", "খতিব আত-তিবরিজি"};
    public static final String[] BOOK_STATUS = {
        "book:wasitiyya", "online",
        "book:minhaj", "online",
        "online", "online",
        "online", "online",
        "book:adhkar", "online",
        "hadith:riyad", "hadith:adab", "hadith:mishkat"};
    public static final String[] BOOK_URL = {
        "", "https://shamela.ws/",
        "", "https://shamela.ws/",
        "https://shamela.ws/", "https://shamela.ws/",
        "https://shamela.ws/", "https://shamela.ws/",
        "", "https://sunnah.com/hisn",
        "", "", ""};

    // OpenITI আরবি বই download pack (CC BY-NC-SA 4.0; শুধু আরবি, বাংলা অনুবাদ Not Available)
    public static final String[] BOOK_PACK_ID = {"wasitiyya", "minhaj", "adhkar"};
    public static final String[] BOOK_PACK_BN = {
        "আল-আকিদা আল-ওয়াসিতিয়্যা (আরবি)", "মিনহাজুত তালিবিন (আরবি, শাফিয়ি ফিকহ)",
        "আল-আযকার (আরবি, দোয়া ও যিকির)"};
    public static final String[] BOOK_PACK_URL = {
        "https://raw.githubusercontent.com/OpenITI/0750AH/master/data/0728IbnTaymiyya/0728IbnTaymiyya.CaqidaWasitiyya/0728IbnTaymiyya.CaqidaWasitiyya.Shamela0022665-ara1",
        "https://raw.githubusercontent.com/OpenITI/0700AH/master/data/0676Nawawi/0676Nawawi.MinhajTalibin/0676Nawawi.MinhajTalibin.Shamela0012096-ara1",
        "https://raw.githubusercontent.com/OpenITI/0700AH/master/data/0676Nawawi/0676Nawawi.Adhkar/0676Nawawi.Adhkar.Shamela0001956-ara1"};
    public static final long[] BOOK_PACK_BYTES = {69483L, 728025L, 1122330L};

    public static int bookPackIndex(String id) {
        for (int i = 0; i < BOOK_PACK_ID.length; i++) if (BOOK_PACK_ID[i].equals(id)) return i;
        return -1;
    }

    // ---------- OpenITI পাঠ parser (মিশকাত/রিয়াদ/আদাবুল মুফরাদ + বই) ----------
    public static final class OpenItiEntry {
        public double number;          // DB-র unique নম্বর (duplicate হলে ভগ্নাংশ যোগ হয়)
        public String label = "";      // দেখানোর নম্বর (edition-এর আসল নম্বর)
        public String chapter = "";
        public String arabic = "";
        public String grades = "";
    }

    private static String cleanOpenIti(String t) {
        // পৃষ্ঠা-চিহ্ন (PageV01P448) ও পাণ্ডুলিপি-চিহ্ন (ms002) পাঠের অংশ নয়
        return t.replaceAll("PageV\\d+P\\d+", " ").replaceAll("\\bms\\d+\\b", " ")
                .replaceAll("\\s+", " ").trim();
    }

    /**
     * OpenITI mARkdown/Shamela পাঠ থেকে হাদিস entry বের করে।
     * riyad: "### |||" heading, নম্বর "অধ্যায়ক্রম/বৈশ্বিক"; edition-এর নম্বর-টাইপো
     *        ধারাবাহিকতা দিয়ে সংশোধন হয়, duplicate/অসংখ্যায়িত entry আলাদা রাখা হয়।
     * mishkat/adab: "### | N -" heading; নম্বর 1-এ ফিরে গেলে (শেষের সূচি) থামে।
     * adab-এ "[قال الشيخ الألباني]" লাইনের পরের পাঠ grading; mishkat-এ entry-র
     * প্রথম বন্ধনীর লেখা (صحيح/ضعيف…) grading হিসেবে নেওয়া হয় (পাঠেও থাকে)।
     */
    public static java.util.List<OpenItiEntry> parseOpenItiHadith(String text, String collection) {
        java.util.List<OpenItiEntry> out = new java.util.ArrayList<>();
        if (text == null) return out;
        String book = "", chapter = "";
        OpenItiEntry cur = null;
        StringBuilder body = new StringBuilder();
        boolean gradeNext = false;
        int expected = 1; // riyad ধারাবাহিক নম্বর
        double lastNumber = 0;
        java.util.Map<Integer, Integer> seenCount = new java.util.HashMap<>();
        for (String rawLine : text.split("\n")) {
            String line = rawLine.trim();
            if (line.startsWith("#META#") || line.equals("######OpenITI#")) continue;
            if ("riyad".equals(collection) && line.startsWith("### |||")) {
                if (cur != null) { cur.arabic = cleanOpenIti(body.toString()); out.add(cur); }
                body = new StringBuilder(); gradeNext = false;
                cur = new OpenItiEntry();
                cur.chapter = chapter;
                java.util.List<Integer> nums = new java.util.ArrayList<>();
                java.util.regex.Matcher m = java.util.regex.Pattern.compile("\\d+").matcher(line);
                while (m.find()) nums.add(Integer.parseInt(m.group()));
                int g = 0;
                for (int v : nums) g = Math.max(g, v);
                if (g == expected) {
                    cur.number = g; cur.label = String.valueOf(g); expected++;
                } else if (nums.size() == 1 && g < expected) {
                    // অসংখ্যায়িত অতিরিক্ত entry (যেমন 1253-এর পরেরটি)
                    cur.number = expected - 0.5; cur.label = "—";
                } else if (g > expected && g - expected <= 3) {
                    // edition-এ মাঝের নম্বর আলাদা heading হিসেবে নেই (61, 501, 1892)
                    cur.number = g; cur.label = String.valueOf(g); expected = g + 1;
                } else if (g < expected && expected - g < 90
                        && !String.valueOf(expected).endsWith(String.valueOf(g))) {
                    // duplicate নম্বর (যেমন দ্বিতীয় 63)
                    int dup = seenCount.getOrDefault(g, 0);
                    cur.number = expected - 0.5 + dup * 0.01; cur.label = String.valueOf(g);
                } else {
                    // নম্বর-টাইপো (989→289, 139→135, 1967→1697 ইত্যাদি): ধারাবাহিক নম্বরই সঠিক
                    cur.number = expected; cur.label = String.valueOf(expected); expected++;
                }
                seenCount.put((int) Math.round(cur.number), seenCount.getOrDefault((int) Math.round(cur.number), 0) + 1);
                continue;
            }
            if ("riyad".equals(collection) && line.startsWith("### || ")) {
                chapter = cleanOpenIti(line.substring(7));
                if (cur != null) { cur.arabic = cleanOpenIti(body.toString()); out.add(cur); cur = null; body = new StringBuilder(); }
                continue;
            }
            if (line.startsWith("### |")) {
                String head = line.substring(5).trim();
                java.util.regex.Matcher nm = java.util.regex.Pattern.compile("^(\\d+)\\s*-").matcher(head);
                if (!"riyad".equals(collection) && nm.find()) {
                    int no = Integer.parseInt(nm.group(1));
                    if (no == 1 && lastNumber > 100) break; // শেষের সূচি (নম্বর আবার 1 থেকে)
                    if (cur != null) { cur.arabic = cleanOpenIti(body.toString()); out.add(cur); }
                    body = new StringBuilder(); gradeNext = false;
                    cur = new OpenItiEntry();
                    int dup = seenCount.getOrDefault(no, 0);
                    seenCount.put(no, dup + 1);
                    cur.number = no + dup * 0.001;
                    lastNumber = no;
                    cur.label = String.valueOf(no);
                    cur.chapter = chapter.isEmpty() ? book
                            : (book.isEmpty() ? chapter : book + " • " + chapter);
                    continue;
                }
                if (head.contains("قال الشيخ الألباني")) { gradeNext = true; continue; }
                if (head.startsWith("[ص")) continue;
                if (cur != null) { cur.arabic = cleanOpenIti(body.toString()); out.add(cur); cur = null; body = new StringBuilder(); }
                if (head.startsWith("كتاب")) { book = cleanOpenIti(head); chapter = ""; }
                else if (!head.isEmpty()) chapter = cleanOpenIti(head);
                continue;
            }
            if (line.startsWith("# ") || line.startsWith("~~")) {
                String t = line.substring(2).trim();
                if (gradeNext && cur != null) {
                    cur.grades = "الألباني: " + cleanOpenIti(t);
                    gradeNext = false;
                    continue;
                }
                if (cur != null && !t.isEmpty()) body.append(' ').append(t);
            }
        }
        if (cur != null) { cur.arabic = cleanOpenIti(body.toString()); out.add(cur); }
        // mishkat: entry-র শুরুতে [n] (grading) থাকলে grades-এ তোলা
        if ("mishkat".equals(collection)) {
            java.util.regex.Pattern gp = java.util.regex.Pattern.compile(
                    "^(?:\\[\\d+\\]\\s*)?\\((صحيح|حسن|ضعيف|متفق عليه|لم تتم دراسته|موضوع|منكر|جيد)[^)]*\\)");
            for (OpenItiEntry e : out) {
                java.util.regex.Matcher m = gp.matcher(e.arabic);
                if (m.find()) e.grades = "الألباني: " + m.group(1);
            }
        }
        return out;
    }

    public static final class BookChapter {
        public String title = "";
        public String text = "";
    }

    /** OpenITI বইকে অধ্যায়ে ভাগ করে (### heading = অধ্যায়; নম্বর-heading আগের অধ্যায়েই থাকে) */
    public static java.util.List<BookChapter> parseOpenItiBook(String text) {
        java.util.List<BookChapter> out = new java.util.ArrayList<>();
        if (text == null) return out;
        BookChapter cur = null;
        StringBuilder body = new StringBuilder();
        for (String rawLine : text.split("\n")) {
            String line = rawLine.trim();
            if (line.startsWith("#META#") || line.equals("######OpenITI#")) continue;
            if (line.startsWith("###")) {
                String head = line.replaceFirst("^#+\\s*\\|+\\s*", "").trim();
                boolean numbered = head.matches("^\\d+\\s*-.*");
                if (!numbered && !head.startsWith("[ص") && !head.isEmpty()) {
                    if (cur != null) { cur.text = cleanOpenIti(body.toString()); out.add(cur); }
                    cur = new BookChapter();
                    cur.title = cleanOpenIti(head);
                    body = new StringBuilder();
                    continue;
                }
                if (cur == null) { cur = new BookChapter(); cur.title = "ভূমিকা"; }
                continue;
            }
            if (line.startsWith("# ") || line.startsWith("~~")) {
                if (cur == null) { cur = new BookChapter(); cur.title = "ভূমিকা"; }
                String t = line.substring(2).trim();
                if (!t.isEmpty()) body.append(' ').append(t);
            }
        }
        if (cur != null) { cur.text = cleanOpenIti(body.toString()); out.add(cur); }
        out.removeIf(ch -> ch.text.isEmpty() && ch.title.isEmpty());
        return out;
    }

    // ---------- download pack-এর বিশুদ্ধ হিসাব (JVM testযোগ্য) ----------
    /** SHA-256 hex (integrity verification) */
    public static String sha256Hex(byte[] data) {
        try {
            byte[] h = java.security.MessageDigest.getInstance("SHA-256").digest(data);
            StringBuilder sb = new StringBuilder();
            for (byte b : h) sb.append(String.format("%02x", b));
            return sb.toString();
        } catch (Exception e) { return ""; }
    }

    /** storage যথেষ্ট কিনা: দরকারি জায়গার ২ গুণ + ২০MB ফাঁকা থাকলে ঠিক; কম হলে সতর্কবার্তা */
    public static boolean storageOk(long freeBytes, long neededBytes) {
        if (neededBytes <= 0) return freeBytes > 20L * 1024 * 1024;
        return freeBytes > neededBytes * 2 + 20L * 1024 * 1024;
    }

    /** pack অসম্পূর্ণ কিনা (প্রত্যাশিত entry-র চেয়ে কম এলে সতর্কবার্তা) */
    public static boolean packIncomplete(int got, int expected) {
        return expected > 0 && got < expected;
    }

    /** Range resume: সার্ভার 206 দিলে আগের অংশ থেকে, 200 দিলে শুরু থেকে */
    public static long resumeOffset(long existingBytes, int httpCode) {
        return (httpCode == 206 && existingBytes > 0) ? existingBytes : 0;
    }

    // ---------- রত্নার নিজের কণ্ঠে পাঠ: segment queue (বিশুদ্ধ Java, JVM testযোগ্য) ----------
    /**
     * একবারে একটি আয়াত/অংশ — পুরো সূরা একসঙ্গে কখনো পাঠানো হয় না।
     * lang: "ar" (আরবি মূল পাঠ) বা "bn" (বাংলা অর্থ/পরিচিতি)।
     * ayahIndex: কোন আয়াতের অংশ (Both মোডে আরবি+বাংলা একই ayahIndex);
     * হাদিস/পরিচিতিতে 0।
     */
    public static final class VoiceSegment {
        public final String lang, text, ref;
        public final int ayahIndex;
        public VoiceSegment(String lang, String text, String ref, int ayahIndex) {
            this.lang = lang; this.text = text == null ? "" : text;
            this.ref = ref == null ? "" : ref; this.ayahIndex = ayahIndex;
        }
    }

    /** আয়াত তালিকা [arabic, bengali, ref] থেকে মোড অনুযায়ী segment; Both = প্রতি আয়াতে আরবি তারপর বাংলা */
    public static java.util.List<VoiceSegment> surahSegments(
            java.util.List<String[]> ayahs, VoiceMode mode, String introBn) {
        java.util.List<VoiceSegment> out = new java.util.ArrayList<>();
        if (introBn != null && !introBn.trim().isEmpty())
            out.add(new VoiceSegment("bn", introBn.trim(), "", 0));
        if (ayahs == null) return out;
        VoiceMode m = mode == null ? VoiceMode.ARABIC : mode;
        int idx = 0;
        for (String[] a : ayahs) {
            idx++;
            String arabic = a.length > 0 ? a[0] : "";
            String bengali = a.length > 1 ? a[1] : "";
            String ref = a.length > 2 ? a[2] : "";
            if ((m == VoiceMode.ARABIC || m == VoiceMode.BOTH) && arabic != null && !arabic.trim().isEmpty())
                out.add(new VoiceSegment("ar", arabic.trim(), ref, idx));
            if ((m == VoiceMode.BENGALI || m == VoiceMode.BOTH) && bengali != null && !bengali.trim().isEmpty())
                out.add(new VoiceSegment("bn", bengali.trim(), ref, idx));
        }
        return out;
    }

    /** হাদিসের segment: বাংলা পরিচিতি (নাম+মান), তারপর মোড অনুযায়ী পাঠ।
     *  বাংলা অনুবাদ না থাকলে আরবি মূল পাঠই পড়া হয় (বানানো অনুবাদ নয়)। */
    public static java.util.List<VoiceSegment> hadithSegments(
            String titleBn, String gradeLabelBn, String arabic, String bengali, VoiceMode mode) {
        java.util.List<VoiceSegment> out = new java.util.ArrayList<>();
        String intro = (titleBn == null ? "" : titleBn)
                + (gradeLabelBn == null || gradeLabelBn.isEmpty() ? "" : "। মান: " + gradeLabelBn) + "।";
        out.add(new VoiceSegment("bn", intro, "", 0));
        boolean hasBn = bengali != null && !bengali.trim().isEmpty();
        boolean hasAr = arabic != null && !arabic.trim().isEmpty();
        VoiceMode m = mode;
        if (m == null) m = hasBn ? VoiceMode.BENGALI : VoiceMode.ARABIC;
        if ((m == VoiceMode.ARABIC || m == VoiceMode.BOTH) && hasAr)
            out.add(new VoiceSegment("ar", arabic.trim(), "", 1));
        if ((m == VoiceMode.BENGALI || m == VoiceMode.BOTH) && hasBn)
            out.add(new VoiceSegment("bn", bengali.trim(), "", 1));
        if (out.size() == 1 && hasAr) // বাংলা চাওয়া হলেও অনুবাদ নেই — আরবি মূল পাঠ
            out.add(new VoiceSegment("ar", arabic.trim(), "", 1));
        if (!hasBn && (m == VoiceMode.BENGALI || m == VoiceMode.BOTH))
            out.add(new VoiceSegment("bn", "এই হাদিসের বাংলা অনুবাদ Not Available।", "", 1));
        return out;
    }

    /** পাঠের অবস্থা-যন্ত্র: play/pause/resume/stop/next-ayah/prev-ayah/repeat/restart */
    public static final class VoiceQueue {
        public enum State { IDLE, PLAYING, PAUSED, STOPPED, FINISHED }
        private final java.util.List<VoiceSegment> segments;
        private int index = 0;
        private State state = State.IDLE;
        public VoiceQueue(java.util.List<VoiceSegment> segments) {
            this.segments = segments == null ? new java.util.ArrayList<>() : segments;
        }
        public int size() { return segments.size(); }
        public int index() { return index; }
        public State state() { return state; }
        public boolean isActive() { return state == State.PLAYING || state == State.PAUSED; }
        public VoiceSegment current() {
            return (index >= 0 && index < segments.size()) ? segments.get(index) : null;
        }
        public void start() { index = 0; state = segments.isEmpty() ? State.FINISHED : State.PLAYING; }
        public void pause() { if (state == State.PLAYING) state = State.PAUSED; }
        public void resume() { if (state == State.PAUSED) state = State.PLAYING; }
        public void stop() { state = State.STOPPED; }
        public void restart() { start(); }
        /** বর্তমান segment শেষ: পরেরটায় যাও; আর না থাকলে FINISHED। ফেরত: আরো আছে কিনা */
        public boolean advance() {
            if (index + 1 < segments.size()) { index++; state = State.PLAYING; return true; }
            state = State.FINISHED; return false;
        }
        /** পরের আয়াতের প্রথম segment-এ যাও (Both মোডে বাংলা অংশ এড়িয়ে) */
        public boolean nextAyah() {
            VoiceSegment cur = current();
            if (cur == null) return false;
            for (int i = index + 1; i < segments.size(); i++) {
                if (segments.get(i).ayahIndex > cur.ayahIndex) {
                    index = i; state = State.PLAYING; return true;
                }
            }
            state = State.FINISHED; return false;
        }
        /** আগের আয়াতের প্রথম segment-এ ফেরো */
        public boolean prevAyah() {
            VoiceSegment cur = current();
            if (cur == null) return false;
            int target = -1;
            for (int i = index - 1; i >= 0; i--) {
                if (segments.get(i).ayahIndex < cur.ayahIndex) {
                    int ai = segments.get(i).ayahIndex;
                    target = i;
                    while (target > 0 && segments.get(target - 1).ayahIndex == ai) target--;
                    break;
                }
            }
            if (target < 0) return false;
            index = target; state = State.PLAYING; return true;
        }
        /** বর্তমান আয়াত আবার শুরু থেকে (Both মোডে আরবি অংশ থেকে) */
        public void repeatAyah() {
            VoiceSegment cur = current();
            if (cur == null) { restart(); return; }
            while (index > 0 && segments.get(index - 1).ayahIndex == cur.ayahIndex) index--;
            state = State.PLAYING;
        }
    }

    /**
     * Live (Gemini) কণ্ঠে হুবহু পাঠ পড়ার নির্দেশ। মডেল যেন paraphrase/বাদ/যোগ না করে
     * সেজন্য প্রতি segment আলাদা করে কড়া নির্দেশসহ পাঠানো হয়; তবু মডেল-ভিত্তিক
     * পাঠে হুবহু হওয়ার নিশ্চয়তা নেই — সেটি report-এ সত্যভাবে বলা আছে।
     */
    public static String liveReadPrompt(VoiceSegment seg) {
        String langNote = "ar".equals(seg.lang)
                ? "নিচের আরবি পাঠটি সঠিক আরবি উচ্চারণে, ধীরে ও স্পষ্টভাবে, হুবহু পড়ো। অনুবাদ করবে না, বাংলা বলবে না।"
                : "নিচের বাংলা পাঠটি হুবহু পড়ো।";
        return "[পাঠ-নির্দেশ: তুমি এখন রত্না হিসেবে পাঠ পড়ে শোনাচ্ছ। " + langNote
                + " শুধু চিহ্নের ভিতরের পাঠটুকুই বলবে — আগে-পরে কোনো কথা, ব্যাখ্যা, ভূমিকা বা মন্তব্য নয়;"
                + " কোনো শব্দ বাদ দেবে না, বদলাবে না, যোগ করবে না। পাঠ শেষ হলেই থেমে যাবে।]\n<<<"
                + seg.text + ">>>";
    }

    /**
     * Echo guard: মাইকে ধরা transcript যদি চলমান পাঠেরই প্রতিধ্বনি হয় তবে true।
     * (আসল প্রতিরোধ mic gate + AEC; এটি বাড়তি সুরক্ষা যাতে নিজের পাঠ নিজে
     * নতুন কমান্ড হিসেবে ধরা না পড়ে।)
     */
    public static boolean isEcho(String transcript, String playingText) {
        if (transcript == null || playingText == null) return false;
        String a = norm(transcript), b = norm(playingText);
        if (a.length() < 6 || b.isEmpty()) return false;
        if (b.contains(a) || a.contains(b)) return true;
        java.util.Set<String> aw = new java.util.HashSet<>();
        for (String w : transcript.split("[^\\p{L}\\p{M}\\p{N}]+")) {
            String nw = norm(w);
            if (nw.length() >= 2) aw.add(nw);
        }
        if (aw.size() < 3) return false;
        int hit = 0;
        for (String w : aw) if (b.contains(w)) hit++;
        return hit * 10 >= aw.size() * 7;
    }
}
