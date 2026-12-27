#!/bin/bash
# Manual APK build (no Gradle): aapt2 -> javac -> d8 -> zipalign -> apksigner
# Target: Galaxy S21, Android 15 / One UI 7 (API 35), minSdk 31
set -euo pipefail
cd "$(dirname "$0")"

export JAVA_HOME="${JAVA_HOME:-$HOME/workspace/tools/jdk17}"
export ANDROID_HOME="${ANDROID_HOME:-$HOME/workspace/tools/android-sdk}"
KEYSTORE_PASS="${KEYSTORE_PASS:-change-me}"
export PATH="$JAVA_HOME/bin:$PATH"
BT="$ANDROID_HOME/build-tools/35.0.0"
ANDROID_JAR="$ANDROID_HOME/platforms/android-35/android.jar"
OUT=build
rm -rf "$OUT"
mkdir -p "$OUT/gen" "$OUT/classes" "$OUT/dex"

echo "== aapt2 compile =="
"$BT/aapt2" compile --dir res -o "$OUT/res.zip"

echo "== aapt2 link =="
"$BT/aapt2" link -o "$OUT/app-unsigned.apk" \
  -I "$ANDROID_JAR" \
  --manifest AndroidManifest.xml \
  --java "$OUT/gen" \
  --min-sdk-version 31 --target-sdk-version 35 \
  --version-code 6 --version-name 1.5 \
  "$OUT/res.zip"

echo "== javac =="
find src "$OUT/gen" -name '*.java' > "$OUT/sources.txt"
"$JAVA_HOME/bin/javac" -encoding UTF-8 -source 8 -target 8 -nowarn \
  -bootclasspath "$ANDROID_JAR" \
  -d "$OUT/classes" @"$OUT/sources.txt"

echo "== d8 =="
find "$OUT/classes" -name '*.class' > "$OUT/classes.txt"
"$BT/d8" --lib "$ANDROID_JAR" --min-api 31 \
  --output "$OUT/dex" @"$OUT/classes.txt"

echo "== package dex into apk =="
cd "$OUT/dex" && zip -q ../app-unsigned.apk classes.dex && cd ../..

echo "== zipalign =="
"$BT/zipalign" -f -p 4 "$OUT/app-unsigned.apk" "$OUT/app-aligned.apk"

echo "== sign =="
if [ ! -f release.keystore ]; then
  "$JAVA_HOME/bin/keytool" -genkeypair -v \
    -keystore release.keystore -alias freebuds \
    -keyalg RSA -keysize 2048 -validity 10000 \
    -storepass "$KEYSTORE_PASS" -keypass "$KEYSTORE_PASS" \
    -dname "CN=Muhammad FreeBuds Widget, O=Personal, C=KW" >/dev/null 2>&1
fi
"$BT/apksigner" sign \
  --ks release.keystore --ks-pass "pass:$KEYSTORE_PASS" --key-pass "pass:$KEYSTORE_PASS" \
  --out FreeBuds-SE2-Widget-S21.apk "$OUT/app-aligned.apk"

echo "== verify =="
"$BT/apksigner" verify --verbose FreeBuds-SE2-Widget-S21.apk
"$BT/aapt2" dump badging FreeBuds-SE2-Widget-S21.apk | head -12 || true
ls -lh FreeBuds-SE2-Widget-S21.apk
echo BUILD_OK
