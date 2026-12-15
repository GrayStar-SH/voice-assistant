#!/usr/bin/env bash
# 在手机上手工打包 APK：aapt2 -> javac -> d8 -> zipalign -> apksigner
set -euo pipefail

ROOT="$(cd "$(dirname "$0")" && pwd)"
SDK="${SDK:-/root/workspace/sdk-dl}"
AAPT2="$SDK/tools/build-tools/aapt2"
ZIPALIGN="$SDK/tools/build-tools/zipalign"
ANDROID_JAR="$SDK/android.jar"
APP="$ROOT/app"
BUILD="$ROOT/build"
OUT="$ROOT/out"
APK_NAME="语音助手.apk"
VER="1.27"
VO="$ROOT/vosk"

mkdir -p "$OUT"
rm -rf "$BUILD"
mkdir -p "$BUILD/gen" "$BUILD/classes" "$BUILD/dex"

echo "使用 SDK: $SDK"
echo "[1/6] 编译资源"
"$AAPT2" compile --dir "$APP/res" -o "$BUILD/res.zip"

echo "[2/6] 链接资源 + 清单"
"$AAPT2" link -o "$BUILD/unsigned.apk" \
  -I "$ANDROID_JAR" \
  --manifest "$APP/AndroidManifest.xml" \
  -A "$APP/assets" \
  --java "$BUILD/gen" \
  --min-sdk-version 24 \
  --target-sdk-version 34 \
  --version-code 28 \
  --version-name "$VER" \
  "$BUILD/res.zip"

VO="$ROOT/vosk"
if [ ! -f "$VO/jna-android.jar" ]; then
  python3 -c "import zipfile;open('$VO/jna-android.jar','wb').write(zipfile.ZipFile('$VO/jna.aar').read('classes.jar'))"
fi

echo "[3/6] 编译 Java"
find "$APP/src" "$BUILD/gen" -name '*.java' > "$BUILD/sources.txt"
if ! javac -encoding UTF-8 -source 8 -target 8 \
  -classpath "$ANDROID_JAR:$VO/classes.jar:$VO/jna-android.jar" \
  -d "$BUILD/classes" \
  @"$BUILD/sources.txt" > "$BUILD/javac.log" 2>&1; then
  echo "!! javac 失败："
  grep -E "error:|错误:" "$BUILD/javac.log" | head -20
  exit 1
fi
ls "$BUILD/classes/com/lia/assistant/" >/dev/null

echo "[4/6] 转 dex"
if [ ! -f "$VO/jna-android.jar" ]; then
  python3 -c "import zipfile;open('$VO/jna-android.jar','wb').write(zipfile.ZipFile('$VO/jna.aar').read('classes.jar'))"
fi
jar cf "$BUILD/classes.jar" -C "$BUILD/classes" .
java -Xmx3g -cp "$SDK/d8.jar" com.android.tools.r8.D8 \
  --min-api 24 --lib "$ANDROID_JAR" --release \
  --output "$BUILD/dex" \
  "$BUILD/classes.jar" "$VO/classes.jar" "$VO/jna-android.jar"

echo "[5/6] 打包 + 对齐"
python3 - "$BUILD/unsigned.apk" "$BUILD/dex/classes.dex" "$BUILD/aligned.apk" "$ROOT/vosk" <<'PY'
import sys, zipfile, shutil, os
src, dex, dst, vo = sys.argv[1:5]
shutil.copyfile(src, dst)
with zipfile.ZipFile(dst, "a", zipfile.ZIP_DEFLATED) as z:
    z.write(dex, "classes.dex")
    for so, name in [(os.path.join(vo, "libvosk-arm64.so"), "libvosk.so"),
                     (os.path.join(vo, "libjnidispatch-arm64.so"), "libjnidispatch.so")]:
        if os.path.exists(so):
            z.write(so, "lib/arm64-v8a/" + name, zipfile.ZIP_STORED)
            print("  已写入 lib/arm64-v8a/" + name)
print("  已写入 classes.dex")
PY
"$ZIPALIGN" -f 4 "$BUILD/aligned.apk" "$BUILD/zipaligned.apk"

echo "[6/6] 签名"
if [ ! -f "$ROOT/lia.keystore" ]; then
  keytool -genkeypair -keystore "$ROOT/lia.keystore" -alias lia \
    -storepass android -keypass android -keyalg RSA -keysize 2048 \
    -validity 10000 -dname "CN=Lia Assistant, OU=DSH, O=Lia, C=CN" 2>/dev/null
fi
java -jar "$SDK/apksigner.jar" sign \
  --ks "$ROOT/lia.keystore" --ks-pass pass:android --key-pass pass:android \
  --v1-signing-enabled true --v2-signing-enabled true \
  --out "$OUT/$APK_NAME" "$BUILD/zipaligned.apk"

java -jar "$SDK/apksigner.jar" verify --print-certs "$OUT/$APK_NAME" | head -4
echo "✅ $OUT/$APK_NAME  $(du -h "$OUT/$APK_NAME" | cut -f1)"

# 历史版本归档：只保留最近 3 个
keep3() {
  ls -1t "$1"/*.apk 2>/dev/null | tail -n +4 | while read -r f; do rm -f "$f"; done
}
mkdir -p "$OUT/versions"
cp -f "$OUT/$APK_NAME" "$OUT/versions/语音助手-$VER.apk" 2>/dev/null || true
keep3 "$OUT/versions"
if [ -d /sdcard/Download/DSH-Go ]; then
  mkdir -p "/sdcard/Download/DSH-Go/历史版本"
  cp -f "$OUT/$APK_NAME" "/sdcard/Download/DSH-Go/历史版本/语音助手-$VER.apk" 2>/dev/null || true
  cp -f "$OUT/$APK_NAME" "/sdcard/Download/DSH-Go/$APK_NAME"
  keep3 "/sdcard/Download/DSH-Go/历史版本"
  echo "   已归档 语音助手-$VER.apk（保留最近 3 个），并更新根目录最新包"
fi
