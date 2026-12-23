#!/usr/bin/env bash
set -euo pipefail

# Build & sign HyperMorph with the local release keystore.
ROOT="$(cd "$(dirname "$0")/.." && pwd)"
cd "$ROOT"

PROPS="${HM_RELEASE_PROPS:-$HOME/.android/hypermorph-release.properties}"
if [ ! -f "$PROPS" ]; then
  echo "Missing release keystore properties: $PROPS" >&2
  exit 1
fi

STORE_FILE=$(grep '^storeFile=' "$PROPS" | cut -d= -f2-)
STORE_PASS=$(grep '^storePassword=' "$PROPS" | cut -d= -f2-)
KEY_ALIAS=$(grep '^keyAlias=' "$PROPS" | cut -d= -f2-)
KEY_PASS=$(grep '^keyPassword=' "$PROPS" | cut -d= -f2-)

VERSION_CODE=$(grep -oE 'versionCode [0-9]+' app/build.gradle | awk '{print $2}')
VERSION_NAME=$(grep -oE "versionName '[^']+'" app/build.gradle | sed "s/versionName '//;s/'//")

SDK="${ANDROID_SDK:-$HOME/.local/share/hyperdex-sdk}"
ANDROID_JAR="$SDK/platforms/android-35/android.jar"
OUT="${TMPDIR:-/tmp}/hm-release"
rm -rf "$OUT"
mkdir -p "$OUT/classes" "$OUT/dex"

sed 's/<manifest /<manifest package="dev.spider.hypermorph" /' app/src/main/AndroidManifest.xml >"$OUT/AndroidManifest.xml"
aapt2 compile --dir app/src/main/res -o "$OUT/res.zip"
aapt2 link -I "$ANDROID_JAR" --manifest "$OUT/AndroidManifest.xml" -A app/src/main/assets \
  --java "$OUT" --min-sdk-version 33 --target-sdk-version 35 \
  --version-code "$VERSION_CODE" --version-name "$VERSION_NAME" \
  -o "$OUT/base.apk" "$OUT/res.zip"

javac -g:none --release 17 -cp "$ANDROID_JAR:$TMPDIR/xp82.jar" -d "$OUT/classes" \
  $(find app/src/main/java -name '*.java') "$OUT/dev/spider/hypermorph/R.java"
jar cf "$OUT/code.jar" -C "$OUT/classes" .
java -Xmx650m -cp "$TMPDIR/r8.jar" com.android.tools.r8.D8 \
  --lib "$ANDROID_JAR" --classpath "$TMPDIR/xp82.jar" --min-api 33 \
  --output "$OUT/dex" "$OUT/code.jar"
zip -jq "$OUT/base.apk" "$OUT/dex"/classes*.dex
zipalign -f 4 "$OUT/base.apk" "$OUT/align.apk"

APK="$ROOT/HyperMorph-${VERSION_NAME}.apk"
apksigner sign \
  --ks "$STORE_FILE" --ks-pass "pass:$STORE_PASS" \
  --ks-key-alias "$KEY_ALIAS" --key-pass "pass:$KEY_PASS" \
  --out "$APK" "$OUT/align.apk"

apksigner verify --print-certs "$APK" | head -n 2
ls -lh "$APK"
