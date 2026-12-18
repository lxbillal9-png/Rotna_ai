#!/bin/sh
# PhoneCmdCore JVM টেস্ট (শুধু JDK লাগে)
set -e
cd "$(dirname "$0")/../.."
OUT=$(mktemp -d)
javac -encoding UTF-8 -d "$OUT" \
  app/src/main/java/com/ratna/app/PhoneCmdCore.java \
  tools/phone_test/PhoneCmdTest.java
java -cp "$OUT" PhoneCmdTest
