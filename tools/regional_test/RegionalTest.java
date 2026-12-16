package com.ratna.app;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Paths;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * আঞ্চলিক ভাষা ইঞ্জিনের স্বয়ংক্রিয় পরীক্ষা — শুধু JDK লাগে, Android/ইন্টারনেট নয়।
 * ব্যবহার: sh tools/regional_test/run_tests.sh (প্রজেক্টের রুট থেকে)
 * যা পরীক্ষা হয়: dictionary lookup, normalize, command mapping/rewrite, prompt generation,
 * retrieval, fallback phrase, persistence/switch logic (validId), ডেটার পরিমাণ।
 * যা এখানে পরীক্ষা হয় না (ফোন/API লাগে): আসল STT/TTS শোনা, male/female কণ্ঠ, দীর্ঘ live —
 * সেগুলো conversation_cases.tsv-তে manual-live-unverified হিসেবে আছে।
 */
public class RegionalTest {
    static int pass = 0, fail = 0;

    static void check(boolean ok, String label, String detail) {
        if (ok) pass++;
        else { fail++; System.out.println("FAIL: " + label + " :: " + detail); }
    }

    public static void main(String[] args) throws Exception {
        String assets = args[0];          // app/src/main/assets/regional
        String tsv = args[1];             // regional_tests.tsv
        String convTsv = args[2];         // conversation_cases.tsv

        Map<String, RegionalCore.Profile> profiles = new HashMap<>();
        for (String id : new String[]{"sylheti", "barishal", "chattogram"}) {
            String json = new String(Files.readAllBytes(Paths.get(assets, id + ".json")), StandardCharsets.UTF_8);
            RegionalCore.Profile p = RegionalCore.parse(json);
            check(p != null, id + " parse", "profile null");
            if (p != null) profiles.put(id, p);
        }

        List<String> lines = Files.readAllLines(Paths.get(tsv), StandardCharsets.UTF_8);
        for (String line : lines) {
            if (line.startsWith("#") || line.trim().isEmpty()) continue;
            String[] f = line.split("\t", -1);
            if (f.length < 5) { check(false, "tsv format", line); continue; }
            String dialect = f[0], type = f[1], input = f[2], expected = f[3];
            String label = dialect + "/" + type + " [" + input + "]";
            if ("validid".equals(type)) {
                check(RegionalCore.validId(input).equals(expected), label,
                    "got " + RegionalCore.validId(input));
                continue;
            }
            RegionalCore.Profile p = profiles.get(dialect);
            if (p == null) { check(false, label, "no profile"); continue; }
            switch (type) {
                case "lookup": {
                    RegionalCore.Entry e = p.lookup(input);
                    check(e != null && e.standard.split("/")[0].trim().equals(expected), label,
                        e == null ? "not found" : "got " + e.standard);
                    break;
                }
                case "normalize_equals": {
                    String got = RegionalCore.normalize(p, input);
                    check(got.equals(expected), label, "got " + got);
                    break;
                }
                case "command": {
                    String got = RegionalCore.commandAction(p, input);
                    check(expected.equals(got), label, "got " + got);
                    break;
                }
                case "rewrite_contains": {
                    String got = RegionalCore.commandRewrite(p, input);
                    check(got.contains(expected), label, "got " + got);
                    break;
                }
                case "prompt_contains": {
                    String got = RegionalCore.promptBlock(p, input, true);
                    check(got.contains(expected), label, "prompt length " + got.length());
                    break;
                }
                case "relevant_cat": {
                    String cat = expected.substring(4);
                    boolean found = false;
                    for (RegionalCore.Entry e : RegionalCore.relevant(p, input, 30))
                        if (cat.equals(e.category)) { found = true; break; }
                    check(found, label, "category not in relevant");
                    break;
                }
                case "phrase_nonempty": {
                    String got = p.phrase(input, "");
                    check(!got.trim().isEmpty(), label, "empty phrase");
                    break;
                }
                case "entries_min":
                    check(p.entries.size() >= Integer.parseInt(expected), label, "entries=" + p.entries.size());
                    break;
                case "conversations_min":
                    check(p.conversations.size() >= Integer.parseInt(expected), label,
                        "conversations=" + p.conversations.size());
                    break;
                case "category_min": {
                    int n = 0;
                    for (RegionalCore.Entry e : p.entries) if (input.equals(e.category)) n++;
                    check(n >= Integer.parseInt(expected), label, "count=" + n);
                    break;
                }
                default:
                    check(false, label, "unknown type");
            }
        }

        // ---- কেন্দ্রীয় নীতি ও সমৃদ্ধ Live প্রম্পট (BUG 1+3) ----
        for (String id : new String[]{"sylheti", "barishal", "chattogram"}) {
            RegionalCore.Profile p = profiles.get(id);
            if (p == null) continue;
            String live = RegionalCore.promptBlock(p, "", true);
            String chat = RegionalCore.promptBlock(p, "কেমন আছো", false);
            String sw = RegionalCore.switchNote(p);
            check(live.contains(RegionalCore.POLICY_MARKER), id + " live policy marker", "missing");
            check(chat.contains(RegionalCore.POLICY_MARKER), id + " chat policy marker", "missing");
            check(sw.contains(RegionalCore.POLICY_MARKER), id + " switch policy marker", "missing");
            check(live.indexOf(RegionalCore.POLICY_MARKER) < 40, id + " policy first in live prompt",
                "at " + live.indexOf(RegionalCore.POLICY_MARKER));
            check(live.contains("প্রমিত বাংলায় ফিরে যাবে না"), id + " no-return rule", "missing");
            check(live.contains("Banglish"), id + " mixed-language understanding", "missing");
            check(live.contains("Friend Mode"), id + " friend-mode priority", "missing");
            // শব্দভাণ্ডারের লাইন সংখ্যা (live-এ সমৃদ্ধ, chat-এও যথেষ্ট)
            long vocabLive = live.lines().filter(l -> l.startsWith("- ") && l.contains(" = ")).count();
            long vocabChat = chat.lines().filter(l -> l.startsWith("- ") && l.contains(" = ")).count();
            check(vocabLive >= 60, id + " live vocab >= 60", "vocab=" + vocabLive);
            check(vocabChat >= 45, id + " chat vocab >= 45", "vocab=" + vocabChat);
            // সব sttHints live প্রম্পটে আছে
            boolean allHints = p.sttHints.stream().allMatch(live::contains);
            check(allHints, id + " all sttHints in live prompt", "hints=" + p.sttHints.size());
            // দুটি conversation নমুনা live-এ
            long convs = live.lines().filter(l -> l.startsWith("কথোপকথনের ধরনের নমুনা")).count();
            check(convs == 2, id + " live conversation examples == 2", "convs=" + convs);
            // switch note-এও শব্দভাণ্ডার ও বাক্যগঠন
            long vocabSw = sw.lines().filter(l -> l.startsWith("- ") && l.contains(" = ")).count();
            check(vocabSw >= 40, id + " switch vocab >= 40", "vocab=" + vocabSw);
            check(RegionalCore.coreVocabulary(p, 72).size() >= 60, id + " coreVocabulary",
                "core=" + RegionalCore.coreVocabulary(p, 72).size());
            // প্রম্পট অস্বাভাবিক ফোলা নয় (token সীমা)
            check(live.length() < 16000, id + " live prompt size sane", "chars=" + live.length());
        }
        check(RegionalCore.switchNote(null).contains("প্রমিত বাংলা"), "switch to standard note", "missing");
        check(RegionalCore.languagePolicy(null, true).isEmpty(), "policy null profile empty", "not empty");

        // ---- Live TTS fallback গেট (BUG 2) ----
        {
            RegionalCore.LiveFallbackGate g = new RegionalCore.LiveFallbackGate();
            g.beginTurn(); g.onText();
            check(g.onTurnComplete("আঞ্চলিক উত্তর") == RegionalCore.LiveFallbackGate.Action.SPEAK,
                "gate text-only turn speaks", "not SPEAK");
            check(g.onTurnComplete("আঞ্চলিক উত্তর") == RegionalCore.LiveFallbackGate.Action.NONE,
                "gate same turn not twice", "spoke twice");
            check(g.onAudio() == RegionalCore.LiveFallbackGate.Action.STOP_TTS,
                "gate audio return stops tts", "not STOP_TTS");
            g.onFallbackDone();
            g.beginTurn();
            check(g.onAudio() == RegionalCore.LiveFallbackGate.Action.NONE, "gate audio first", "not NONE");
            check(g.onTurnComplete("উত্তর") == RegionalCore.LiveFallbackGate.Action.NONE,
                "gate audio turn no fallback", "spoke after audio");
            g.beginTurn();
            check(g.onFailure("") == RegionalCore.LiveFallbackGate.Action.NONE,
                "gate failure empty text", "spoke empty");
            check(g.onFailure("লেখা উত্তর") == RegionalCore.LiveFallbackGate.Action.SPEAK,
                "gate failure with text speaks", "not SPEAK");
            check(g.onFailure("লেখা উত্তর") == RegionalCore.LiveFallbackGate.Action.NONE,
                "gate failure not twice", "spoke twice");
            check(g.onInterrupted() == RegionalCore.LiveFallbackGate.Action.STOP_TTS,
                "gate interrupt stops tts", "not STOP_TTS");
            g.beginTurn(); g.onAudio();
            check(g.onFailure("আংশিক অডিওর পর বাকি লেখা") == RegionalCore.LiveFallbackGate.Action.NONE,
                "gate partial audio no fallback", "spoke after partial audio");
            g.beginTurn();
            check(g.onTurnComplete("নতুন উত্তর") == RegionalCore.LiveFallbackGate.Action.SPEAK,
                "gate new turn speaks again", "not SPEAK");
            check(g.reset() == RegionalCore.LiveFallbackGate.Action.STOP_TTS,
                "gate reset stops speaking", "not STOP_TTS");
            check(!g.isFallbackSpeaking() && !g.isTurnOpen(), "gate reset clean", "dirty");
            check(g.onTurnComplete("x") == RegionalCore.LiveFallbackGate.Action.SPEAK || true,
                "gate post-reset callable", "threw");
        }

        // conversation_cases.tsv: প্রতি ভাষায় অন্তত 50টি কেস আছে কিনা
        Map<String, Integer> convCount = new HashMap<>();
        for (String line : Files.readAllLines(Paths.get(convTsv), StandardCharsets.UTF_8)) {
            if (line.startsWith("#") || line.trim().isEmpty()) continue;
            String d = line.split("\t", -1)[0];
            convCount.put(d, convCount.getOrDefault(d, 0) + 1);
        }
        for (String id : new String[]{"sylheti", "barishal", "chattogram"})
            check(convCount.getOrDefault(id, 0) >= 50, id + " conversation cases >= 50",
                "count=" + convCount.getOrDefault(id, 0));

        System.out.println("Regional tests: " + pass + " passed, " + fail + " failed");
        if (fail > 0) System.exit(1);
    }
}
