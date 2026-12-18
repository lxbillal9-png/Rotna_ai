#!/usr/bin/env python3
"""Islamic DB schema/migration পরীক্ষা (Python sqlite3 দিয়ে V40→V41 migration অনুকরণ)।
আসল Android SQLite নয় — schema SQL ও migration ধাপগুলো যাচাই করে:
পুরোনো ডেটা থাকে, নতুন column/table যোগ হয়, duplicate নম্বর labelসহ রাখা যায়,
chat clear-এর কোড Islamic DB ছোঁয় না।"""
import os
import sqlite3
import sys

ROOT = os.path.join(os.path.dirname(os.path.abspath(__file__)), "..", "..")
errors = []

def check(name, ok):
    if not ok:
        errors.append(name)
        print("FAIL:", name)

con = sqlite3.connect(":memory:")
cur = con.cursor()
# V40 schema (সংক্ষেপে মূল table-গুলো)
cur.executescript("""
CREATE TABLE ayahs(surah INTEGER NOT NULL, ayah INTEGER NOT NULL, global_no INTEGER NOT NULL,
  juz INTEGER NOT NULL, arabic TEXT NOT NULL, bengali TEXT NOT NULL, PRIMARY KEY(surah, ayah));
CREATE TABLE hadith(collection TEXT NOT NULL, number REAL NOT NULL,
  book_no INTEGER NOT NULL DEFAULT 0, book_name TEXT NOT NULL DEFAULT '',
  arabic TEXT NOT NULL DEFAULT '', bengali TEXT NOT NULL DEFAULT '',
  grades TEXT NOT NULL DEFAULT '', PRIMARY KEY(collection, number));
CREATE TABLE packs(pack TEXT PRIMARY KEY, status TEXT NOT NULL, count INTEGER NOT NULL DEFAULT 0,
  note TEXT NOT NULL DEFAULT '', ts INTEGER NOT NULL DEFAULT 0);
CREATE TABLE bookmarks(id INTEGER PRIMARY KEY AUTOINCREMENT, kind TEXT NOT NULL,
  ref TEXT NOT NULL, title TEXT NOT NULL, ts INTEGER NOT NULL, UNIQUE(kind, ref));
INSERT INTO ayahs VALUES(1,1,1,1,'arabic-test','bengali-test');
INSERT INTO hadith VALUES('nawawi',1,0,'','arabic-test','bengali-test','');
INSERT INTO packs VALUES('quran','bundled',6236,'note',1);
INSERT INTO bookmarks(kind,ref,title,ts) VALUES('ayah','1:1','title',1);
""")
# V41 migration (IslamicDb.ensureColumns + নতুন table)
cur.execute("ALTER TABLE hadith ADD COLUMN label TEXT NOT NULL DEFAULT ''")
cur.execute("ALTER TABLE packs ADD COLUMN checksum TEXT NOT NULL DEFAULT ''")
cur.execute("""CREATE TABLE IF NOT EXISTS book_chapters(
  book TEXT NOT NULL, idx INTEGER NOT NULL, title TEXT NOT NULL DEFAULT '',
  text TEXT NOT NULL DEFAULT '', PRIMARY KEY(book, idx))""")
check("quran data preserved", cur.execute("SELECT COUNT(*) FROM ayahs").fetchone()[0] == 1)
check("hadith data preserved", cur.execute("SELECT COUNT(*) FROM hadith").fetchone()[0] == 1)
check("bookmark preserved", cur.execute("SELECT COUNT(*) FROM bookmarks").fetchone()[0] == 1)
check("pack preserved", cur.execute("SELECT count FROM packs WHERE pack='quran'").fetchone()[0] == 6236)
# duplicate নম্বর (adab 270 দুইবার) labelসহ
cur.execute("INSERT INTO hadith(collection,number,arabic,label) VALUES('adab',270,'a','270')")
cur.execute("INSERT INTO hadith(collection,number,arabic,label) VALUES('adab',270.001,'b','270')")
check("duplicate number with label",
      cur.execute("SELECT COUNT(*) FROM hadith WHERE collection='adab' AND label='270'").fetchone()[0] == 2)
# পরের/আগের হাদিস query
cur.execute("INSERT INTO hadith(collection,number,arabic,label) VALUES('adab',271,'c','271')")
nxt = cur.execute("SELECT label FROM hadith WHERE collection='adab' AND number>? ORDER BY number LIMIT 1",
                  (270.001,)).fetchone()
check("next hadith query", nxt and nxt[0] == "271")
prv = cur.execute("SELECT label FROM hadith WHERE collection='adab' AND number<? ORDER BY number DESC LIMIT 1",
                  (271,)).fetchone()
check("prev hadith query", prv and prv[0] == "270")
# বইয়ের অধ্যায়
cur.execute("INSERT INTO book_chapters VALUES('adhkar',0,'title','text')")
check("book chapters table", cur.execute("SELECT COUNT(*) FROM book_chapters").fetchone()[0] == 1)

# Chat clear Islamic DB মোছে না (কোড যাচাই)
chat = open(os.path.join(ROOT, "app/src/main/java/com/ratna/app/ChatStore.kt"), encoding="utf-8").read()
check("chat clear does not touch islamic db", "IslamicDb" not in chat and "ratna_islamic" not in chat)
db_src = open(os.path.join(ROOT, "app/src/main/java/com/ratna/app/IslamicDb.kt"), encoding="utf-8").read()
check("islamic db separate file", '"ratna_islamic.db"' in db_src and "ratna_agent.db" not in db_src.replace(
    "পুরোনো ratna_agent.db একদম ছোঁয়া হয় না", ""))
check("no deleteDatabase islamic", "deleteDatabase" not in db_src)

if errors:
    print(f"db_test: FAILED ({len(errors)})")
    sys.exit(1)
print("db_test: OK — V40→V41 migration preserves data, duplicate labels, next/prev, chat-clear isolation")
