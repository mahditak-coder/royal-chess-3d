#!/usr/bin/env bash
# Royal Chess 3D — offline build script (no Gradle, no network).
# Signing: supply KEYSTORE_PATH and KEYSTORE_PASS, or let the script create a
# temporary local keystore with a random password. No password is stored here.
set -euo pipefail

ROOT="$(cd "$(dirname "$0")" && pwd)"
SDK="${ANDROID_SDK:-$HOME/android-sdk-termux}"
AJAR="$SDK/platforms/android-35/android.jar"
SRC="$ROOT/app/src/main"
BUILD="$ROOT/app/build"
OUT="$ROOT/output"
mkdir -p "$BUILD/gen" "$BUILD/classes" "$BUILD/dex" "$BUILD/res" "$OUT"

echo "[1/6] compile resources"
aapt2 compile --dir "$SRC/res" -o "$BUILD/res/compiled.zip"

echo "[2/6] link resources + manifest"
aapt2 link -o "$BUILD/base.apk" -I "$AJAR" \
  --manifest "$SRC/AndroidManifest.xml" \
  --java "$BUILD/gen" "$BUILD/res/compiled.zip" \
  --min-sdk-version 21 --target-sdk-version 35 \
  --version-code 3 --version-name 1.1.1

echo "[3/6] javac"
find "$SRC/java" "$BUILD/gen" -name '*.java' > "$BUILD/sources.txt"
javac --release 8 -encoding UTF-8 -classpath "$AJAR" -d "$BUILD/classes" @"$BUILD/sources.txt"

echo "[4/6] d8 (dex)"
find "$BUILD/classes" -name '*.class' > "$BUILD/classes.txt"
d8 --lib "$AJAR" --min-api 21 --output "$BUILD/dex" @"$BUILD/classes.txt"

echo "[5/6] package dex into APK"
cp "$BUILD/base.apk" "$BUILD/unsigned.apk"
( cd "$BUILD/dex" && zip -q -X "$BUILD/unsigned.apk" classes.dex )

echo "[6/6] sign"
KS="${KEYSTORE_PATH:-}"
KSPASS="${KEYSTORE_PASS:-}"
if [ -z "$KS" ] || [ -z "$KSPASS" ]; then
  KS="$BUILD/local-debug.jks"
  KSPASS="$(head -c 24 /dev/urandom | base64 | tr -dc 'A-Za-z0-9')"
  rm -f "$KS"
  keytool -genkeypair -keystore "$KS" -storepass "$KSPASS" -keypass "$KSPASS" \
    -alias royalchess -keyalg RSA -keysize 2048 -validity 10000 \
    -dname "CN=RoyalChess3D, OU=Offline, O=RoyalChess, C=IR" >/dev/null 2>&1
fi
apksigner sign --ks "$KS" --ks-pass pass:"$KSPASS" --key-pass pass:"$KSPASS" \
  --out "$OUT/RoyalChess3D.apk" "$BUILD/unsigned.apk"
apksigner verify --verbose "$OUT/RoyalChess3D.apk" | head -12
ls -lh "$OUT/RoyalChess3D.apk"
sha256sum "$OUT/RoyalChess3D.apk"
