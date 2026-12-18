#!/usr/bin/env python3
"""APK-র ভিতরের Islamic bundle asset যাচাই (GitHub Actions Verify ধাপ + local)।

ব্যবহার: python3 tools/verify_apk_assets.py <app-debug.apk>

যাচাই:
- assets/islamic/quran.tsv.gzip ও hadith_bundled.tsv.gzip APK-তে আছে কিনা
  (".gz" নাম থাকলে ব্যর্থ — AAPT সেটা decompress করে নাম বদলে দেয়)
- দুটোই বৈধ gzip কিনা (সম্পূর্ণ decompress করে CRC যাচাই)
- Quran: 114 সূরা, 6236 আয়াত, 30 জুয, আরবি/বাংলা খালি নয়
- Hadith bundled: nawawi=42, qudsi=40
- regional JSON asset আছে কিনা
ব্যর্থ হলে exit 1, কারণ ছাপা হয়।
"""
import gzip
import io
import sys
import zipfile

EXPECTED = [7,286,200,176,120,165,206,75,129,109,123,111,43,52,99,128,111,110,98,135,112,78,118,64,77,227,93,88,69,60,34,30,73,54,45,83,182,88,75,85,54,53,89,59,37,35,38,29,18,45,60,49,62,55,78,96,29,22,24,13,14,11,11,18,12,12,30,52,52,44,28,28,20,56,40,31,50,40,46,42,29,19,36,25,22,17,19,26,30,20,15,21,11,8,8,19,5,8,8,11,11,8,3,9,5,4,7,3,6,3,5,4,5,6]


def main():
    if len(sys.argv) != 2:
        print("usage: verify_apk_assets.py <apk>")
        return 2
    errors = []
    with zipfile.ZipFile(sys.argv[1]) as apk:
        names = apk.namelist()
        print(f"APK entries: {len(names)}")
        for n in sorted(x for x in names if x.startswith("assets/")):
            info = apk.getinfo(n)
            print(f"  {n}  ({info.file_size} bytes, method={info.compress_type})")

        for bad in ("assets/islamic/quran.tsv.gz",
                    "assets/islamic/hadith_bundled.tsv.gz",
                    "assets/islamic/quran.tsv",
                    "assets/islamic/hadith_bundled.tsv"):
            if bad in names:
                errors.append(f"unexpected entry {bad} (AAPT .gz decompression?)")

        for region in ("sylheti", "barishal", "chattogram"):
            if f"assets/regional/{region}.json" not in names:
                errors.append(f"missing assets/regional/{region}.json")

        def read_gzip(entry):
            if entry not in names:
                errors.append(f"missing {entry}")
                return None
            raw = apk.read(entry)
            try:
                # সম্পূর্ণ decompress = gzip header + CRC + length যাচাই
                return gzip.GzipFile(fileobj=io.BytesIO(raw)).read().decode("utf-8")
            except Exception as e:  # noqa: BLE001
                errors.append(f"{entry} gzip integrity failed: {e}")
                return None

        quran = read_gzip("assets/islamic/quran.tsv.gzip")
        if quran is not None:
            counts, juz, total, empty = {}, set(), 0, 0
            for line in quran.splitlines():
                p = line.split("\t")
                if len(p) < 6:
                    errors.append(f"bad quran line: {line[:60]}")
                    continue
                counts[int(p[0])] = counts.get(int(p[0]), 0) + 1
                juz.add(int(p[3]))
                total += 1
                if not p[4].strip() or not p[5].strip():
                    empty += 1
            if len(counts) != 114:
                errors.append(f"quran surahs={len(counts)} != 114")
            for s in range(1, 115):
                if counts.get(s) != EXPECTED[s - 1]:
                    errors.append(f"surah {s} ayahs {counts.get(s)} != {EXPECTED[s-1]}")
            if total != 6236:
                errors.append(f"quran ayahs={total} != 6236")
            if juz != set(range(1, 31)):
                errors.append(f"quran juz set incomplete: {sorted(juz)}")
            if empty:
                errors.append(f"quran empty arabic/bengali lines={empty}")
            if not errors:
                print("Quran in APK: OK — 114 surahs, 6236 ayahs, 30 juz, gzip valid")

        hadith = read_gzip("assets/islamic/hadith_bundled.tsv.gzip")
        if hadith is not None:
            coll = {}
            for line in hadith.splitlines():
                p = line.split("\t")
                if len(p) < 7:
                    errors.append(f"bad hadith line: {line[:60]}")
                    continue
                coll[p[0]] = coll.get(p[0], 0) + 1
                if not p[4].strip():
                    errors.append(f"empty arabic hadith {p[0]}:{p[1]}")
            if coll.get("nawawi") != 42:
                errors.append(f"nawawi={coll.get('nawawi')} != 42")
            if coll.get("qudsi") != 40:
                errors.append(f"qudsi={coll.get('qudsi')} != 40")
            if coll.get("nawawi") == 42 and coll.get("qudsi") == 40:
                print("Hadith bundled in APK: OK — nawawi=42, qudsi=40, gzip valid")

    if errors:
        print("verify_apk_assets: FAILED")
        for e in errors[:20]:
            print(" -", e)
        return 1
    print("verify_apk_assets: OK")
    return 0


if __name__ == "__main__":
    sys.exit(main())
