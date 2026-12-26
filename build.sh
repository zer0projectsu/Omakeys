#!/usr/bin/env bash
# Builds omakeys.apk (OmaKeys) without Gradle/AndroidX.
# Requires: JDK 17 + Android SDK platform 34 + build-tools 34.0.0.
#
# Set these environment variables if the defaults do not match your machine:
#   JAVA_HOME     path to your JDK 17
#   ANDROID_HOME  path to your Android SDK
#   KEYSTORE      path to your signing keystore (default: ./debug.keystore,
#                 generated on first run with the standard debug password)
#   KS_PASS       keystore password (default: android, debug only)
#   KEY_PASS      key password (default: android, debug only)
#
# Never commit your keystore. Release builds must be signed with your own
# key, and updates only install if signed with the same key.
set -euo pipefail
cd "$(dirname "$0")"

export JAVA_HOME="${JAVA_HOME:-}"
export ANDROID_HOME="${ANDROID_HOME:-${ANDROID_SDK_ROOT:-$HOME/Android/Sdk}}"
if [ -z "$JAVA_HOME" ] && command -v javac >/dev/null 2>&1; then
  JAVA_HOME="$(dirname "$(dirname "$(command -v javac)")")"
fi
if [ ! -x "$JAVA_HOME/bin/javac" ]; then
  echo "error: JDK 17 not found. Set JAVA_HOME to your JDK 17." >&2
  exit 1
fi
BT="$ANDROID_HOME/build-tools/34.0.0"
AJAR="$ANDROID_HOME/platforms/android-34/android.jar"
if [ ! -x "$BT/aapt2" ] || [ ! -f "$AJAR" ]; then
  echo "error: Android SDK platform 34 + build-tools 34.0.0 not found under" >&2
  echo "       ANDROID_HOME=$ANDROID_HOME" >&2
  echo "       Set ANDROID_HOME to your Android SDK." >&2
  exit 1
fi

OUT="build"
rm -rf "$OUT"
mkdir -p "$OUT/res" "$OUT/gen" "$OUT/classes" "$OUT/dex"
# /tmp can be full; keep Java temp inside the build dir.
export JAVA_TOOL_OPTIONS="-Xmx768m -Djava.io.tmpdir=$PWD/$OUT"
export PATH="$JAVA_HOME/bin:$PATH"

echo "== resources =="
"$BT/aapt2" compile --dir res -o "$OUT/res/res.zip"
"$BT/aapt2" link -o "$OUT/base.apk" -I "$AJAR" \
  --manifest AndroidManifest.xml --java "$OUT/gen" -A assets \
  --min-sdk-version 26 --target-sdk-version 34 "$OUT/res/res.zip"

echo "== javac =="
find src "$OUT/gen" -name '*.java' > "$OUT/sources.txt"
"$JAVA_HOME/bin/javac" -encoding UTF-8 --release 11 -cp "$AJAR" \
  -d "$OUT/classes" @"$OUT/sources.txt"

echo "== d8 =="
"$BT/d8" --lib "$AJAR" --min-api 26 --output "$OUT/dex" $(find "$OUT/classes" -name '*.class')

echo "== package =="
cp "$OUT/base.apk" "$OUT/unsigned.apk"
(cd "$OUT/dex" && zip -q ../unsigned.apk classes.dex)
"$BT/zipalign" -f 4 "$OUT/unsigned.apk" "$OUT/aligned.apk"

echo "== sign =="
KS="${KEYSTORE:-debug.keystore}"
KS_PASS="${KS_PASS:-android}"
KEY_PASS="${KEY_PASS:-android}"
if [ ! -f "$KS" ]; then
  echo "no keystore at $KS, generating a debug keystore"
  "$JAVA_HOME/bin/keytool" -genkeypair -keystore "$KS" -storepass "$KS_PASS" \
    -alias androiddebugkey -keypass "$KEY_PASS" -keyalg RSA -keysize 2048 \
    -validity 10000 -dname "CN=OmaKeys Debug,O=OmaKeys,C=NL" >/dev/null 2>&1
fi
"$BT/apksigner" sign --ks "$KS" --ks-pass "pass:$KS_PASS" --key-pass "pass:$KEY_PASS" \
  --out "omakeys.apk" "$OUT/aligned.apk"

echo "== verify =="
"$BT/apksigner" verify --verbose "omakeys.apk" | head -5
"$BT/aapt2" dump badging "omakeys.apk" | head -8
ls -la "omakeys.apk"
