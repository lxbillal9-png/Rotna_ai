import com.ratna.app.IslamicCore;

/** IslamicCore-এর JVM টেস্ট (Android ছাড়া): কমান্ড পার্সার, সূরা খোঁজা, grading, সংখ্যা। */
public class IslamicTest {
    static int passed = 0, failed = 0;
    static void check(String name, boolean ok) {
        if (ok) passed++; else { failed++; System.out.println("FAIL: " + name); }
    }
    public static void main(String[] args) {
        // মোট আয়াত ও প্রতি সূরার সংখ্যা
        int sum = 0; for (int c : IslamicCore.AYAH_COUNT) sum += c;
        check("total ayahs 6236", sum == 6236 && IslamicCore.TOTAL_AYAHS == 6236);
        check("114 surahs", IslamicCore.SURAH_BN.length == 114);
        check("baqara 286", IslamicCore.ayahCount(2) == 286);
        check("yasin 83", IslamicCore.ayahCount(36) == 83);
        check("global 1:1", IslamicCore.globalOf(1, 1) == 1);
        check("global 2:255 (Ayat al-Kursi)", IslamicCore.globalOf(2, 255) == 262);
        check("global 114:6", IslamicCore.globalOf(114, 6) == 6236);
        check("global invalid", IslamicCore.globalOf(2, 999) == -1);

        // সূরা নামে খোঁজা
        check("surah yasin bn", IslamicCore.surahByName("সূরা ইয়াসিন") == 36);
        check("surah mulk bn", IslamicCore.surahByName("মুলক") == 67);
        check("surah kahf en", IslamicCore.surahByName("Al-Kahf") == 18);
        check("surah number", IslamicCore.surahByName("36") == 36);
        check("surah unknown", IslamicCore.surahByName("অজানা জিনিস") == 0);

        // বাংলা ভয়েস কমান্ড
        IslamicCore.Command c1 = IslamicCore.parse("রত্না সূরা ইয়াসিন পড়ো");
        check("cmd play yasin", c1.type == IslamicCore.Cmd.PLAY_SURAH && c1.surah == 36);
        IslamicCore.Command c2 = IslamicCore.parse("সূরা বাকারা ২৫৫ আয়াতের অর্থ শোনাও");
        check("cmd meaning 2:255", c2.type == IslamicCore.Cmd.AYAH_MEANING && c2.surah == 2 && c2.ayah == 255);
        IslamicCore.Command c3 = IslamicCore.parse("সহিহ বুখারির নামাজের হাদিস শোনাও");
        check("cmd bukhari hadith", c3.type == IslamicCore.Cmd.HADITH && "bukhari".equals(c3.collection));
        IslamicCore.Command c4 = IslamicCore.parse("তাফসির ইবনে কাসির খুলে দাও");
        check("cmd tafsir", c4.type == IslamicCore.Cmd.OPEN_TAFSIR);
        IslamicCore.Command c5 = IslamicCore.parse("পরের আয়াত শোনাও");
        check("cmd next", c5.type == IslamicCore.Cmd.NEXT_AYAH);
        IslamicCore.Command c6 = IslamicCore.parse("পড়া বন্ধ করো");
        check("cmd stop", c6.type == IslamicCore.Cmd.STOP_AUDIO);
        IslamicCore.Command c7 = IslamicCore.parse("ইসলামিক লাইব্রেরি খোলো");
        check("cmd library", c7.type == IslamicCore.Cmd.OPEN_LIBRARY);
        IslamicCore.Command c8 = IslamicCore.parse("আজ আবহাওয়া কেমন");
        check("cmd none for weather", c8.type == IslamicCore.Cmd.NONE);
        IslamicCore.Command c9 = IslamicCore.parse("2:255 আয়াতের অর্থ শোনাও");
        check("cmd ref meaning", c9.type == IslamicCore.Cmd.AYAH_MEANING && c9.surah == 2 && c9.ayah == 255);

        // grading
        check("grade sahih", "SAHIH".equals(IslamicCore.gradeClass("Al-Albani: Sahih")));
        check("grade hasan", "HASAN".equals(IslamicCore.gradeClass("Zubair Ali Zai: Hasan")));
        check("grade daif", "DAIF".equals(IslamicCore.gradeClass("Al-Albani: Daif")));
        check("grade mixed", "MIXED".equals(IslamicCore.gradeClass("A: Sahih; B: Daif")));
        check("grade unknown", "UNKNOWN".equals(IslamicCore.gradeClass("")));

        // ইসলামিক প্রশ্ন শনাক্ত + সার্চ শব্দ
        check("islamic q", IslamicCore.isIslamicQuestion("নামাজে ধৈর্য সম্পর্কে কুরআনে কী আছে"));
        check("non islamic q", !IslamicCore.isIslamicQuestion("আজ বৃষ্টি হবে কি"));
        check("search terms", IslamicCore.searchTerms("নামাজ সম্পর্কে হাদিস বলো").contains("নামাজ"));
        check("search synonym namaz", IslamicCore.searchTerms("নামাজ").contains("নামায"));
        check("search decomposed roja", IslamicCore.searchTerms("রোজা").stream().anyMatch(x -> x.contains("ো")));
        check("audio url", IslamicCore.ayahAudioUrl("ar.alafasy", 262)
                .equals("https://cdn.islamic.network/quran/audio/64/ar.alafasy/262.mp3"));
        check("coll by name", "tirmidhi".equals(IslamicCore.collByName("তিরমিজি শরিফ")));
        check("latin digits", IslamicCore.latinDigits("২৫৫").equals("255"));

        // ---- V41: নতুন সংকলন ----
        check("coll count 12", IslamicCore.COLL_ID.length == 12);
        check("mishkat count", IslamicCore.COLL_COUNT[IslamicCore.collIndex("mishkat")] == 6234);
        check("riyad count", IslamicCore.COLL_COUNT[IslamicCore.collIndex("riyad")] == 1895);
        check("adab count", IslamicCore.COLL_COUNT[IslamicCore.collIndex("adab")] == 1338);
        check("mishkat no bn", !IslamicCore.COLL_HAS_BN[IslamicCore.collIndex("mishkat")]);
        check("riyad by name bn", "riyad".equals(IslamicCore.collByName("রিয়াদুস সালিহিন")));
        check("mishkat by name en", "mishkat".equals(IslamicCore.collByName("Mishkat al-Masabih")));
        check("adab by name bn", "adab".equals(IslamicCore.collByName("আল-আদাবুল মুফরাদ")));
        check("grade arabic sahih", "SAHIH".equals(IslamicCore.gradeClass("الألباني: صحيح")));
        check("grade arabic daif", "DAIF".equals(IslamicCore.gradeClass("الألباني: ضعيف")));
        check("grade arabic hasan", "HASAN".equals(IslamicCore.gradeClass("الألباني: حسن")));
        check("grade muttafaq", "SAHIH".equals(IslamicCore.gradeClass("متفق عليه")));
        check("grade not studied unknown", "UNKNOWN".equals(IslamicCore.gradeClass("لم تتم دراسته")));

        // ---- V41: ভয়েস কমান্ড (prompt-এর ১০টি + Banglish/English) ----
        IslamicCore.Command v1 = IslamicCore.parse("রত্না সূরা ইয়াসিন পড়ো");
        check("v41 yasin", v1.type == IslamicCore.Cmd.PLAY_SURAH && v1.surah == 36);
        IslamicCore.Command v2 = IslamicCore.parse("সূরা বাকারা ২৫৫ নম্বর আয়াতের অর্থ বলো");
        check("v41 baqara 255 meaning", v2.type == IslamicCore.Cmd.AYAH_MEANING && v2.surah == 2 && v2.ayah == 255);
        IslamicCore.Command v3 = IslamicCore.parse("সহিহ বুখারির নামাজের হাদিস খুঁজে দাও");
        check("v41 bukhari namaz search", v3.type == IslamicCore.Cmd.HADITH && "bukhari".equals(v3.collection));
        IslamicCore.Command v4 = IslamicCore.parse("রিয়াদুস সালিহিন খুলে দাও");
        check("v41 open riyad", v4.type == IslamicCore.Cmd.OPEN_COLLECTION && "riyad".equals(v4.collection));
        IslamicCore.Command v5 = IslamicCore.parse("তাফসির পড়ে শোনাও");
        check("v41 tafsir speak", v5.type == IslamicCore.Cmd.OPEN_TAFSIR && v5.speak);
        check("v41 next hadith", IslamicCore.parse("পরের হাদিস পড়ো").type == IslamicCore.Cmd.NEXT_HADITH);
        check("v41 prev hadith", IslamicCore.parse("আগের হাদিস পড়ো").type == IslamicCore.Cmd.PREV_HADITH);
        check("v41 stop", IslamicCore.parse("পড়া বন্ধ করো").type == IslamicCore.Cmd.STOP_AUDIO);
        check("v41 repeat", IslamicCore.parse("আবার পড়ো").type == IslamicCore.Cmd.REPEAT);
        check("v41 library search", IslamicCore.parse("ইসলামিক লাইব্রেরিতে সার্চ করো নামাজ").type == IslamicCore.Cmd.SEARCH);
        // Banglish
        IslamicCore.Command b1 = IslamicCore.parse("surah yasin poro");
        check("banglish yasin", b1.type == IslamicCore.Cmd.PLAY_SURAH && b1.surah == 36);
        check("banglish next hadith", IslamicCore.parse("porer hadith poro").type == IslamicCore.Cmd.NEXT_HADITH);
        check("banglish stop", IslamicCore.parse("pora bondho koro").type == IslamicCore.Cmd.STOP_AUDIO);
        check("banglish repeat", IslamicCore.parse("abar poro").type == IslamicCore.Cmd.REPEAT);
        IslamicCore.Command b5 = IslamicCore.parse("riyadussalihin khule dao");
        check("banglish open riyad", b5.type == IslamicCore.Cmd.OPEN_COLLECTION && "riyad".equals(b5.collection));
        IslamicCore.Command b6 = IslamicCore.parse("surah baqara 255 ayat er ortho bolo");
        check("banglish baqara meaning", b6.type == IslamicCore.Cmd.AYAH_MEANING && b6.surah == 2 && b6.ayah == 255);
        // English
        check("english next hadith", IslamicCore.parse("next hadith").type == IslamicCore.Cmd.NEXT_HADITH);
        check("english previous hadith", IslamicCore.parse("previous hadith").type == IslamicCore.Cmd.PREV_HADITH);
        check("english repeat", IslamicCore.parse("read again").type == IslamicCore.Cmd.REPEAT);
        check("english stop", IslamicCore.parse("stop reading").type == IslamicCore.Cmd.STOP_AUDIO);
        IslamicCore.Command e5 = IslamicCore.parse("open mishkat al masabih");
        check("english open mishkat", e5.type == IslamicCore.Cmd.OPEN_COLLECTION && "mishkat".equals(e5.collection));
        check("english library search", IslamicCore.parse("search in islamic library patience").type == IslamicCore.Cmd.SEARCH);

        // ---- V41: OpenITI parser (কৃত্রিম পরীক্ষা-পাঠ, আসল হাদিস নয়) ----
        String mishkatSample = "######OpenITI#\n#META# x :: y\n#META#Header#End#\n"
            + "### | كتاب تجريبي\n### | الفصل الأول\n### | 101 - \n# (صحيح)\n# نص تجريبي أول ms0001\n~~تتمة\n"
            + "### | 102 - \n# [1] (ضعيف)\n# نص تجريبي ثان\n"
            + "### | باب تسمية\n### | 1 - \n# اسم في الفهرس\n";
        java.util.List<IslamicCore.OpenItiEntry> me = IslamicCore.parseOpenItiHadith(mishkatSample, "mishkat");
        check("parser mishkat entries (index excluded)", me.size() == 2);
        check("parser mishkat grade", me.size() == 2 && me.get(0).grades.contains("صحيح")
                && me.get(1).grades.contains("ضعيف"));
        check("parser mishkat chapter", me.size() == 2 && me.get(0).chapter.contains("كتاب"));
        check("parser ms marker removed", me.size() == 2 && !me.get(0).arabic.contains("ms0001"));
        String riyadSample = "### || 1- باب تجريبي\n### ||| 1/1- \n# نص أ\n### ||| 2/2- \n# نص ب\n"
            + "### ||| 3/4- \n# نص ج\n";
        java.util.List<IslamicCore.OpenItiEntry> re = IslamicCore.parseOpenItiHadith(riyadSample, "riyad");
        check("parser riyad entries", re.size() == 3 && re.get(2).label.equals("4"));
        String adabSample = "### | باب تجريبي\n### | 1 - \n# نص أ\n### | [قال الشيخ الألباني] : \n# صحيح\n"
            + "### | 1 - \n# نص ب\n### | [قال الشيخ الألباني] : \n# حسن\n";
        java.util.List<IslamicCore.OpenItiEntry> ae = IslamicCore.parseOpenItiHadith(adabSample, "adab");
        check("parser adab dup number unique", ae.size() == 2 && ae.get(0).number != ae.get(1).number
                && ae.get(1).label.equals("1"));
        check("parser adab grades", ae.size() == 2 && ae.get(0).grades.contains("صحيح")
                && ae.get(1).grades.contains("حسن"));
        java.util.List<IslamicCore.BookChapter> bc = IslamicCore.parseOpenItiBook(
            "### | فصل أول\n# نص الكتاب\n### | 1 - \n# تتمة\n### | فصل ثان\n# نص آخر\n");
        check("parser book chapters", bc.size() == 2 && bc.get(0).text.contains("تتمة"));

        // ---- V41: download হিসাব ----
        check("sha256 known", IslamicCore.sha256Hex("abc".getBytes(java.nio.charset.StandardCharsets.UTF_8))
                .equals("ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad"));
        check("storage ok", IslamicCore.storageOk(500L * 1024 * 1024, 10L * 1024 * 1024));
        check("storage low", !IslamicCore.storageOk(30L * 1024 * 1024, 87L * 1024 * 1024));
        check("pack incomplete", IslamicCore.packIncomplete(100, 6236) && !IslamicCore.packIncomplete(6236, 6236));
        check("resume 206", IslamicCore.resumeOffset(1000, 206) == 1000);
        check("resume 200 restart", IslamicCore.resumeOffset(1000, 200) == 0);
        check("tafsir editions", IslamicCore.TAFSIR_ID.length == 9
                && IslamicCore.tafsirIndex("bn-tafseer-ibn-e-kaseer") == 0);
        check("book catalog", IslamicCore.BOOK_TITLE.length == IslamicCore.BOOK_STATUS.length
                && IslamicCore.BOOK_PACK_ID.length == 3);

        // ---- Voice Reading: রত্নার নিজের কণ্ঠে পাঠ (৭টি scenario-র parsing/routing) ----
        IslamicCore.Command r1 = IslamicCore.parse("রত্না, সূরা ফাতিহা বলো।");
        check("voice fatiha arabic", r1.type == IslamicCore.Cmd.READ_SURAH && r1.surah == 1
                && r1.mode == IslamicCore.VoiceMode.ARABIC);
        IslamicCore.Command r2 = IslamicCore.parse("সূরা ফাতিহার বাংলা অর্থ বলো।");
        check("voice fatiha bengali", r2.type == IslamicCore.Cmd.READ_MEANING && r2.surah == 1
                && r2.mode == IslamicCore.VoiceMode.BENGALI);
        IslamicCore.Command r3 = IslamicCore.parse("সূরা ফাতিহা আর বাংলা অর্থ দুটোই বলো।");
        check("voice fatiha both", r3.type == IslamicCore.Cmd.READ_SURAH && r3.surah == 1
                && r3.mode == IslamicCore.VoiceMode.BOTH);
        IslamicCore.Command r4 = IslamicCore.parse("সূরা ইয়াসিন পড়ে শোনাও।");
        check("voice yasin read", r4.type == IslamicCore.Cmd.READ_SURAH && r4.surah == 36
                && r4.mode == IslamicCore.VoiceMode.ARABIC);
        IslamicCore.Command r5 = IslamicCore.parse("কুরআন আরবি ও বাংলা দুটোই পড়ো।");
        check("voice quran both no surah", r5.type == IslamicCore.Cmd.READ_SURAH
                && r5.mode == IslamicCore.VoiceMode.BOTH);
        IslamicCore.Command r6 = IslamicCore.parse("এই সূরার বাংলা অর্থ বলো।");
        check("voice this surah meaning", r6.type == IslamicCore.Cmd.READ_MEANING
                && r6.mode == IslamicCore.VoiceMode.BENGALI);
        check("voice stop thamo", IslamicCore.parse("থামো").type == IslamicCore.Cmd.STOP_AUDIO);
        check("voice repeat", IslamicCore.parse("আবার পড়ো").type == IslamicCore.Cmd.REPEAT);
        check("voice next ayah", IslamicCore.parse("পরের আয়াত").type == IslamicCore.Cmd.NEXT_AYAH);
        check("voice prev ayah", IslamicCore.parse("আগের আয়াত").type == IslamicCore.Cmd.PREV_AYAH);
        check("voice pause", IslamicCore.parse("পজ করো").type == IslamicCore.Cmd.PAUSE_AUDIO);
        check("voice resume", IslamicCore.parse("পড়া চালাও").type == IslamicCore.Cmd.RESUME_AUDIO);
        // Library player অপরিবর্তিত: "পড়ো"/তিলাওয়াত = ক্বারির রেকর্ডিং
        check("library play unchanged", IslamicCore.parse("রত্না সূরা ইয়াসিন পড়ো").type == IslamicCore.Cmd.PLAY_SURAH);
        check("library tilawat unchanged", IslamicCore.parse("সূরা ইয়াসিন তিলাওয়াত শোনাও").type == IslamicCore.Cmd.PLAY_SURAH);
        IslamicCore.Command r7 = IslamicCore.parse("সহিহ বুখারির হাদিস আরবিতে বলো");
        check("voice hadith arabic mode", r7.type == IslamicCore.Cmd.HADITH
                && r7.mode == IslamicCore.VoiceMode.ARABIC);

        // segment গঠন (কৃত্রিম পাঠ — আসল আয়াত নয়): Both = প্রতি আয়াতে আরবি তারপর বাংলা
        java.util.List<String[]> fakeAyahs = java.util.Arrays.asList(
            new String[]{"AR1", "BN1", "1:1"}, new String[]{"AR2", "BN2", "1:2"});
        java.util.List<IslamicCore.VoiceSegment> bothSegs =
            IslamicCore.surahSegments(fakeAyahs, IslamicCore.VoiceMode.BOTH, "ভূমিকা।");
        check("segments both order", bothSegs.size() == 5
                && bothSegs.get(1).lang.equals("ar") && bothSegs.get(2).lang.equals("bn")
                && bothSegs.get(3).lang.equals("ar") && bothSegs.get(4).lang.equals("bn")
                && bothSegs.get(1).ayahIndex == bothSegs.get(2).ayahIndex);
        check("segments arabic only", IslamicCore.surahSegments(fakeAyahs,
                IslamicCore.VoiceMode.ARABIC, "").size() == 2);
        check("segments bengali only", IslamicCore.surahSegments(fakeAyahs,
                IslamicCore.VoiceMode.BENGALI, "").stream().allMatch(s -> s.lang.equals("bn")));
        java.util.List<IslamicCore.VoiceSegment> hadithSegs =
            IslamicCore.hadithSegments("পরীক্ষা হাদিস", "সহিহ", "ARH", "", IslamicCore.VoiceMode.BENGALI);
        check("segments hadith no bn honest", hadithSegs.stream().anyMatch(s -> s.lang.equals("ar"))
                && hadithSegs.stream().anyMatch(s -> s.text.contains("Not Available")));

        // queue অবস্থা-যন্ত্র: next-ayah বাংলা অংশ এড়িয়ে পরের আয়াতে, repeat, pause/resume, stop
        IslamicCore.VoiceQueue q = new IslamicCore.VoiceQueue(bothSegs);
        q.start();
        check("queue start intro", q.current().ayahIndex == 0 && q.isActive());
        q.advance();
        check("queue at ayah1 arabic", q.current().text.equals("AR1"));
        check("queue next ayah skips bn", q.nextAyah() && q.current().text.equals("AR2"));
        check("queue prev ayah", q.prevAyah() && q.current().text.equals("AR1"));
        q.advance();
        check("queue at ayah1 bengali", q.current().text.equals("BN1"));
        q.repeatAyah();
        check("queue repeat ayah from arabic", q.current().text.equals("AR1"));
        q.pause();
        check("queue paused", q.state() == IslamicCore.VoiceQueue.State.PAUSED);
        q.resume();
        check("queue resumed", q.state() == IslamicCore.VoiceQueue.State.PLAYING);
        q.stop();
        check("queue stopped", q.state() == IslamicCore.VoiceQueue.State.STOPPED && !q.isActive());
        q.restart();
        check("queue restart", q.index() == 0 && q.isActive());
        while (q.advance()) { }
        check("queue finished", q.state() == IslamicCore.VoiceQueue.State.FINISHED);

        // Live verbatim নির্দেশ + echo guard
        String prompt = IslamicCore.liveReadPrompt(bothSegs.get(1));
        check("live prompt verbatim", prompt.contains("AR1") && prompt.contains("হুবহু"));
        check("echo detects own reading", IslamicCore.isEcho("AR1 AR1 AR1", "AR1 AR1 AR1 AR1"));
        check("echo ignores stop command", !IslamicCore.isEcho("থামো", "AR1 BN1 লম্বা পাঠ এখানে"));

        System.out.println("IslamicTest: " + passed + " passed, " + failed + " failed");
        if (failed > 0) System.exit(1);
    }
}
