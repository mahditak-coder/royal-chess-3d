#!/usr/bin/env bash
# Royal Chess 3D — offline build script (no Gradle, no network).
# Signing: KEYSTORE_PASS is required and KEYSTORE_PATH defaults to ./debug.jks.
# No password is stored here and no temporary key is ever generated.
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
  --version-code 4 --version-name 1.1.2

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
# Release signing is strict: no random/temporary keys are ever generated here.
# Supply the existing release keystore and its password via the environment.
KS="${KEYSTORE_PATH:-$ROOT/debug.jks}"
KSPASS="${KEYSTORE_PASS:-}"
if [ -z "$KSPASS" ]; then
  echo "ERROR: KEYSTORE_PASS is not set. Refusing to build an unsigned/temporary-key APK." >&2
  exit 2
fi
if [ ! -f "$KS" ]; then
  echo "ERROR: keystore not found at $KS. Provide KEYSTORE_PATH for the existing release key." >&2
  exit 2
fi
if ! keytool -list -keystore "$KS" -storepass:env KEYSTORE_PASS -alias royalchess >/dev/null 2>&1; then
  echo "ERROR: alias 'royalchess' is missing in $KS. Refusing to sign with a different key." >&2
  exit 2
fi
apksigner sign --ks "$KS" --ks-pass pass:"$KSPASS" --key-pass pass:"$KSPASS" \
  --out "$OUT/RoyalChess3D.apk" "$BUILD/unsigned.apk"
apksigner verify --verbose "$OUT/RoyalChess3D.apk" | head -12
ls -lh "$OUT/RoyalChess3D.apk"
sha256sum "$OUT/RoyalChess3D.apk"
