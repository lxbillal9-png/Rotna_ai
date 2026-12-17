#!/bin/sh
# IslamicCore JVM টেস্ট (শুধু JDK লাগে) + dataset validator + DB migration test
set -e
cd "$(dirname "$0")/../.."
OUT=$(mktemp -d)
javac -encoding UTF-8 -d "$OUT" \
  app/src/main/java/com/ratna/app/IslamicCore.java \
  tools/islamic_test/IslamicTest.java \
  tools/islamic_test/OpenItiCheck.java
java -cp "$OUT" IslamicTest
python3 tools/validate_islamic.py
python3 tools/islamic_test/db_test.py
