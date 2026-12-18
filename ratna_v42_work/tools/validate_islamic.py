#!/usr/bin/env python3
"""ইসলামিক bundle ডেটা যাচাই: কুরআন 114 সূরা/6236 আয়াত/30 জুয, bundle হাদিস সংখ্যা।
ব্যবহার: python3 tools/validate_islamic.py  (প্রজেক্ট রুট থেকে)"""
import gzip
import os
import sys

ROOT = os.path.join(os.path.dirname(os.path.abspath(__file__)), "..")
ASSETS = os.path.join(ROOT, "app/src/main/assets/islamic")

# প্রতি সূরার প্রমিত আয়াত-সংখ্যা
EXPECTED = [7,286,200,176,120,165,206,75,129,109,123,111,43,52,99,128,111,110,98,135,112,78,118,64,77,227,93,88,69,60,34,30,73,54,45,83,182,88,75,85,54,53,89,59,37,35,38,29,18,45,60,49,62,55,78,96,29,22,24,13,14,11,11,18,12,12,30,52,52,44,28,28,20,56,40,31,50,40,46,42,29,19,36,25,22,17,19,26,30,20,15,21,11,8,8,19,5,8,8,11,11,8,3,9,5,4,7,3,6,3,5,4,5,6]

def main():
    errors = []
    counts = {}
    juz = set()
    globals_seen = []
    empty_ar = empty_bn = 0
    with gzip.open(os.path.join(ASSETS, "quran.tsv.gzip"), "rt", encoding="utf-8") as f:
        for line in f:
            p = line.rstrip("\n").split("\t")
            if len(p) < 6:
                errors.append(f"bad quran line: {line[:60]}")
                continue
            surah, ayah, g, j = int(p[0]), int(p[1]), int(p[2]), int(p[3])
            counts[surah] = counts.get(surah, 0) + 1
            juz.add(j)
            globals_seen.append(g)
            if not p[4].strip():
                empty_ar += 1
            if not p[5].strip():
                empty_bn += 1
            if ayah != counts[surah]:
                errors.append(f"ayah order {surah}:{ayah}")
    if len(counts) != 114:
        errors.append(f"surahs={len(counts)} != 114")
    for s in range(1, 115):
        if counts.get(s) != EXPECTED[s - 1]:
            errors.append(f"surah {s} count {counts.get(s)} != {EXPECTED[s-1]}")
    if len(globals_seen) != 6236 or globals_seen != list(range(1, 6237)):
        errors.append(f"global ayahs {len(globals_seen)} / sequence broken")
    if juz != set(range(1, 31)):
        errors.append(f"juz set {sorted(juz)}")
    if empty_ar or empty_bn:
        errors.append(f"empty arabic={empty_ar} bengali={empty_bn}")

    hadith = {}
    with gzip.open(os.path.join(ASSETS, "hadith_bundled.tsv.gzip"), "rt", encoding="utf-8") as f:
        for line in f:
            p = line.rstrip("\n").split("\t")
            if len(p) < 7:
                errors.append(f"bad hadith line: {line[:60]}")
                continue
            hadith[p[0]] = hadith.get(p[0], 0) + 1
            if not p[4].strip():
                errors.append(f"empty arabic hadith {p[0]}:{p[1]}")
    if hadith.get("nawawi") != 42:
        errors.append(f"nawawi={hadith.get('nawawi')} != 42")
    if hadith.get("qudsi") != 40:
        errors.append(f"qudsi={hadith.get('qudsi')} != 40")

    if errors:
        print("validate_islamic: FAILED")
        for e in errors[:20]:
            print(" -", e)
        sys.exit(1)
    print("validate_islamic: OK — 114 surahs, 6236 ayahs, 30 juz, "
          f"bundled hadith nawawi=42 qudsi=40, no empty quran text")

if __name__ == "__main__":
    main()

def v41_checks():
    """V41 metadata যাচাই: version, collection/tafsir/book তালিকার দৈর্ঘ্য মিল, উৎস নথি।"""
    import re
    errors = []
    root = os.path.join(os.path.dirname(os.path.abspath(__file__)), "..")
    gradle = open(os.path.join(root, "app/build.gradle.kts"), encoding="utf-8").read()
    if "versionCode = 41" not in gradle or 'versionName = "5.5"' not in gradle:
        errors.append("version is not 41/5.5")
    core = open(os.path.join(root, "app/src/main/java/com/ratna/app/IslamicCore.java"),
                encoding="utf-8").read()
    def arr_len(name):
        m = re.search(rf"{name} = \{{(.*?)\}};", core, re.S)
        if not m:
            return -1
        body = m.group(1)
        return body.count('"') // 2 if '"' in body else len([x for x in body.split(",") if x.strip()])
    for group in [("COLL_ID", "COLL_BN", "COLL_EN", "COLL_SOURCE", "COLL_URL", "COLL_NOTE"),
                  ("TAFSIR_ID", "TAFSIR_BN", "TAFSIR_SOURCE"),
                  ("BOOK_CAT", "BOOK_TITLE", "BOOK_AUTHOR", "BOOK_STATUS", "BOOK_URL"),
                  ("BOOK_PACK_ID", "BOOK_PACK_BN", "BOOK_PACK_URL")]:
        lens = {arr_len(n) for n in group}
        if len(lens) != 1 or -1 in lens:
            errors.append(f"array length mismatch {group}: {lens}")
    for coll, count in [("mishkat", "6234"), ("riyad", "1895"), ("adab", "1338")]:
        if coll not in core or count not in core:
            errors.append(f"missing {coll}/{count} in IslamicCore")
    sources = open(os.path.join(root, "app/src/main/assets/islamic/SOURCES.txt"),
                   encoding="utf-8").read()
    for needle in ["CC BY-NC-SA", "Not Available", "6234", "1895", "1338", "6236"]:
        if needle not in sources:
            errors.append(f"SOURCES.txt missing {needle}")
    if errors:
        print("validate_islamic V41: FAILED")
        for e in errors:
            print(" -", e)
        sys.exit(1)
    print("validate_islamic V41: OK — version 41/5.5, metadata arrays consistent, sources documented")

v41_checks()
