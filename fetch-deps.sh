#!/usr/bin/env bash
# 下载构建需要的第三方依赖：Vosk AAR、JNA AAR、中文小模型
set -euo pipefail
ROOT="$(cd "$(dirname "$0")" && pwd)"
VO="$ROOT/vosk"
mkdir -p "$VO" "$ROOT/app/assets"

python3 - "$ROOT" <<'PY'
import sys, os, urllib.request, zipfile
root = sys.argv[1]
vo = os.path.join(root, "vosk")
os.makedirs(vo, exist_ok=True)
UA = {"User-Agent": "Mozilla/5.0"}

def dl(url, path):
    if os.path.exists(path) and os.path.getsize(path) > 100000:
        print("已有", os.path.basename(path)); return
    print("下载", url)
    data = urllib.request.urlopen(urllib.request.Request(url, headers=UA), timeout=900).read()
    open(path, "wb").write(data)
    print("  ->", len(data), "bytes")

dl("https://repo1.maven.org/maven2/com/alphacephei/vosk-android/0.3.47/vosk-android-0.3.47.aar", os.path.join(vo, "vosk.aar"))
dl("https://repo1.maven.org/maven2/net/java/dev/jna/jna/5.13.0/jna-5.13.0.aar", os.path.join(vo, "jna.aar"))

z = zipfile.ZipFile(os.path.join(vo, "vosk.aar"))
open(os.path.join(vo, "classes.jar"), "wb").write(z.read("classes.jar"))
open(os.path.join(vo, "libvosk-arm64.so"), "wb").write(z.read("jni/arm64-v8a/libvosk.so"))

j = zipfile.ZipFile(os.path.join(vo, "jna.aar"))
open(os.path.join(vo, "jna-android.jar"), "wb").write(j.read("classes.jar"))
open(os.path.join(vo, "libjnidispatch-arm64.so"), "wb").write(j.read("jni/arm64-v8a/libjnidispatch.so"))

model = os.path.join(root, "app", "assets", "model.zip")
dl("https://alphacephei.com/vosk/models/vosk-model-small-cn-0.22.zip", model)
print("完成")
PY
