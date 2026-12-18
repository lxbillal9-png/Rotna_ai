#!/bin/sh
# DailyCore JVM test (JDK only)
set -e
cd "$(dirname "$0")/../.."
OUT=$(mktemp -d)
javac -encoding UTF-8 -d "$OUT" app/src/main/java/com/ratna/app/DailyCore.java tools/daily_test/DailyTest.java
java -Dfile.encoding=UTF-8 -cp "$OUT" DailyTest
