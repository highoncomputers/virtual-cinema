#!/bin/bash
# Runs the Android-free tests (logic + relay integration). No Android SDK required.
set -euo pipefail
cd "$(dirname "$0")/.."
OUT=build/tests
rm -rf "$OUT"
mkdir -p "$OUT"

echo "== logic tests =="
javac -d "$OUT" \
  android/app/java/com/buddyapps/virtualcinema/Rooms.java \
  tests/LogicTest.java
java -cp "$OUT" com.buddyapps.virtualcinema.LogicTest

echo
echo "== relay integration tests =="
javac -d "$OUT" backend/relay/RelayServer.java tests/RelayTest.java
java -cp "$OUT" RelayTest
