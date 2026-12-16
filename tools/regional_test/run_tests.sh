#!/bin/sh
# আঞ্চলিক ভাষা ইঞ্জিনের কোর (বিশুদ্ধ Java) পরীক্ষা — শুধু JDK লাগে, Android/ইন্টারনেট নয়।
# ব্যবহার: sh tools/regional_test/run_tests.sh   (প্রজেক্টের রুট থেকে)
set -e
HERE="$(cd "$(dirname "$0")" && pwd)"
ROOT="$HERE/../.."
SRC="$ROOT/app/src/main/java/com/ratna/app"
OUT="$(mktemp -d)"
if command -v javac >/dev/null 2>&1; then JAVAC="javac"; else JAVAC="java --module jdk.compiler/com.sun.tools.javac.Main"; fi
$JAVAC -encoding UTF-8 -d "$OUT" "$SRC/RegionalCore.java" "$HERE/RegionalTest.java"
java -Dfile.encoding=UTF-8 -Dstdout.encoding=UTF-8 -cp "$OUT" com.ratna.app.RegionalTest \
  "$ROOT/app/src/main/assets/regional" "$HERE/regional_tests.tsv" "$HERE/conversation_cases.tsv"
