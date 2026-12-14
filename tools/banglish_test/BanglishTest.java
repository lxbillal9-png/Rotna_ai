package com.ratna.app;

import java.io.BufferedReader;
import java.io.FileInputStream;
import java.io.InputStreamReader;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/** java -cp out com.ratna.app.BanglishTest banglish_tests.tsv — টেবিল-ভিত্তিক পরীক্ষা */
public class BanglishTest {
    public static void main(String[] args) throws Exception {
        BufferedReader br = new BufferedReader(new InputStreamReader(new FileInputStream(args[0]), "UTF-8"));
        BanglishCore.ContactIndex ci = null;
        int pass = 0, fail = 0, ln = 0;
        String line;
        while ((line = br.readLine()) != null) {
            ln++;
            if (line.trim().isEmpty() || line.startsWith("//")) continue;
            if (line.startsWith("#contacts:")) {
                ci = new BanglishCore.ContactIndex(Arrays.asList(line.substring(10).trim().split("\\|")));
                continue;
            }
            String[] p = line.split("\t", -1);
            String err = null;
            if (p[0].equals("CONFIRM")) {
                String got = BanglishCore.confirmOf(p[1]);
                if (!got.equals(p[2])) err = "confirm got '" + got + "' want '" + p[2] + "'";
            } else if (p[0].equals("FIND")) {
                // FIND  forms(;)  rel  KIND:name
                List<String> forms = new ArrayList<String>(Arrays.asList(p[1].split(";")));
                String rel = p[2].isEmpty() ? null : p[2];
                BanglishCore.Match m = ci.find(forms, rel);
                String got = m.kind + ":" + (m.names.isEmpty() ? "" : m.names.get(0));
                if (!got.equals(p[3])) err = "find got " + got + " want " + p[3];
            } else if (p[0].equals("BN")) {
                String got = BanglishCore.toBengali(p[1]);
                if (!got.equals(p[2])) err = "bn got '" + got + "' want '" + p[2] + "'";
            } else {
                String lastApp = null;
                String text = p[0], intent = p[1], checks = p.length > 2 ? p[2] : "";
                if (p.length > 3 && !p[3].isEmpty()) lastApp = p[3];
                BanglishCore.Analysis a = BanglishCore.analyze(text, ci, lastApp);
                StringBuilder e = new StringBuilder();
                if (!a.intent.equals(intent)) e.append("intent=" + a.intent + " (want " + intent + ") ");
                for (String c : checks.split(";")) {
                    c = c.trim(); if (c.isEmpty()) continue;
                    if (c.startsWith("conf>=")) { if (a.confidence < Double.parseDouble(c.substring(6))) e.append("conf=" + a.confidence + " "); }
                    else if (c.startsWith("conf<")) { if (a.confidence >= Double.parseDouble(c.substring(5))) e.append("conf=" + a.confidence + " "); }
                    else if (c.startsWith("bn~")) { if (!a.bengali.contains(c.substring(3))) e.append("bn='" + a.bengali + "' "); }
                    else if (c.startsWith("missing=")) { if (!a.missing.contains(c.substring(8))) e.append("missing=" + a.missing + " "); }
                    else if (c.equals("nomissing")) { if (!a.missing.isEmpty()) e.append("missing=" + a.missing + " "); }
                    else if (c.startsWith("banglish=")) { if (a.hasBanglish != c.substring(9).equals("1")) e.append("banglish=" + a.hasBanglish + " "); }
                    else {
                        int eq = c.indexOf('=');
                        String k = c.substring(0, eq), v = c.substring(eq + 1);
                        if (!a.slot(k).equals(v)) e.append(k + "='" + a.slot(k) + "' (want '" + v + "') ");
                    }
                }
                if (e.length() > 0) err = e + "| bn=" + a.bengali + " | " + a.trace + " conf=" + a.confidence;
            }
            if (err == null) pass++; else { fail++; System.out.println("FAIL line " + ln + ": " + line.replace('\t', ' ') + "\n      -> " + err); }
        }
        System.out.println("\nপাস: " + pass + "  ফেল: " + fail);
        System.exit(fail == 0 ? 0 : 1);
    }
}
