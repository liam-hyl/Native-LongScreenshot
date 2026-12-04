#!/usr/bin/env bash
# Build, sign and verify the LongScreenshot LSPosed module (no Gradle needed).
#
#   .toolchain  : self-contained JDK 17 + Android build-tools + android.jar + Xposed API 82
#   tools/bootstrap.sh : creates the toolchain when it does not exist yet
#
# Usage:  bash tools/build.sh
set -euo pipefail

HERE="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
ROOT="$(cd "$HERE/.." && pwd)"
VERSION="1.0.10"

# shellcheck disable=SC1091
. "$ROOT/.toolchain/env.sh"

BUILD="$ROOT/build"
DIST="$ROOT/dist"
rm -rf "$BUILD"
mkdir -p "$BUILD/classes" "$BUILD/dex" "$BUILD/tests" "$DIST"

echo "==> JVM unit tests (row matcher)"
"$JAVA_HOME/bin/javac" -encoding UTF-8 -d "$BUILD/tests" \
  "$ROOT/src/main/java/com/longscreenshot/systemui/FrameSignature.java" \
  "$ROOT/src/main/java/com/longscreenshot/systemui/RowMatcher.java" \
  "$ROOT/tests/RowMatcherTest.java"
"$JAVA_HOME/bin/java" -cp "$BUILD/tests" com.longscreenshot.systemui.RowMatcherTest

echo "==> compile module sources"
mapfile -t SOURCES < <(find "$ROOT/src/main/java" -name '*.java' | sort)
"$JAVA_HOME/bin/javac" \
  -encoding UTF-8 \
  -source 8 -target 8 -Xlint:-options \
  -bootclasspath "$ANDROID_JAR" \
  -classpath "$XPOSED_API_JAR" \
  -d "$BUILD/classes" \
  "${SOURCES[@]}"

echo "==> dex (d8, min-api 30)"
"$JAVA_HOME/bin/jar" cf "$BUILD/classes.jar" -C "$BUILD/classes" .
"$BUILD_TOOLS/d8" --min-api 30 --lib "$ANDROID_JAR" \
  --output "$BUILD/dex" "$BUILD/classes.jar"
ls -l "$BUILD/dex/classes.dex"

echo "==> stage assets (module entry + license)"
ASSETS="$BUILD/assets"
mkdir -p "$ASSETS"
cp "$ROOT/assets/"* "$ASSETS/"
cp "$ROOT/LICENSE" "$ROOT/NOTICE" "$ASSETS/"

echo "==> aapt2 compile resources"
if [ -d "$ROOT/res" ]; then
  "$BUILD_TOOLS/aapt2" compile --dir "$ROOT/res" -o "$BUILD/res.zip"
fi

echo "==> aapt2 link (manifest + assets + resources)"
LINK_ARGS=("$BUILD_TOOLS/aapt2" link
  -o "$BUILD/base.apk"
  -I "$ANDROID_JAR"
  --manifest "$ROOT/AndroidManifest.xml"
  -A "$ASSETS")
if [ -f "$BUILD/res.zip" ]; then
  LINK_ARGS+=("$BUILD/res.zip")
fi
"${LINK_ARGS[@]}"

echo "==> add classes.dex"
python3 - "$BUILD/base.apk" "$BUILD/dex/classes.dex" "$BUILD/unsigned.apk" <<'PY'
import shutil
import sys
import zipfile

base, dex, out = sys.argv[1], sys.argv[2], sys.argv[3]
shutil.copyfile(base, out)
with zipfile.ZipFile(out, "a", zipfile.ZIP_DEFLATED) as apk:
    apk.write(dex, "classes.dex")
PY

echo "==> zipalign"
"$BUILD_TOOLS/zipalign" -f -p 4 "$BUILD/unsigned.apk" "$BUILD/aligned.apk"

echo "==> sign"
KEYSTORE="$ROOT/tools/longscreenshot.keystore"
if [ ! -f "$KEYSTORE" ]; then
  echo "    generating signing keystore $KEYSTORE"
  "$JAVA_HOME/bin/keytool" -genkeypair \
    -keystore "$KEYSTORE" \
    -alias longscreenshot \
    -keyalg RSA -keysize 2048 -validity 10000 \
    -storepass longscreenshot -keypass longscreenshot \
    -dname "CN=LongScreenshot, OU=Local, O=Local, L=Local, ST=Local, C=CN"
fi
OUT="$DIST/LongScreenshot-SystemUI-$VERSION.apk"
"$BUILD_TOOLS/apksigner" sign \
  --v1-signing-enabled true \
  --v2-signing-enabled true \
  --v3-signing-enabled true \
  --v4-signing-enabled false \
  --ks "$KEYSTORE" \
  --ks-key-alias longscreenshot \
  --ks-pass pass:longscreenshot \
  --key-pass pass:longscreenshot \
  --out "$OUT" \
  "$BUILD/aligned.apk"

echo "==> verify"
"$BUILD_TOOLS/apksigner" verify --verbose "$OUT"
"$BUILD_TOOLS/aapt2" dump badging "$OUT" | head -6
python3 - "$OUT" <<'PY'
import sys
import zipfile

with zipfile.ZipFile(sys.argv[1]) as apk:
    names = apk.namelist()
    for required in ("AndroidManifest.xml", "classes.dex", "assets/xposed_init"):
        assert required in names, "missing " + required
    print("zip entries:", len(names))
    print("xposed_init ->", apk.read("assets/xposed_init").decode().strip())
PY
echo "OK: $OUT"
