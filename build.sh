#!/usr/bin/env bash
# 手动构建 Android APK（无需 Gradle）：aapt2 -> javac -> dx -> zipalign -> apksigner
# 全部使用本机 arm64 工具链
set -e

SDK_BT=/usr/lib/android-sdk/build-tools/29.0.3
ANDROID_JAR=/tmp/sdk/platforms/android-34/android.jar
APP=/workspace/btcsim/app
OUT=/workspace/btcsim/build
MIN_API=24

AAPT2=$SDK_BT/aapt2
[ -x "$AAPT2" ] || AAPT2=$(command -v aapt2)
ZIPALIGN=$SDK_BT/zipalign
[ -x "$ZIPALIGN" ] || ZIPALIGN=$(command -v zipalign)
APKSIGNER=$(command -v apksigner)
DEXER=$(command -v dalvik-exchange)

[ -f "$ANDROID_JAR" ] || { echo "缺少 android.jar: $ANDROID_JAR"; exit 1; }

rm -rf "$OUT"
mkdir -p "$OUT/classes"

echo "== 1/6 编译资源 =="
"$AAPT2" compile --dir "$APP/res" -o "$OUT/res.zip"

echo "== 2/6 链接资源与清单 =="
mkdir -p "$OUT/gen"
"$AAPT2" link \
    -o "$OUT/base.apk" \
    -I "$ANDROID_JAR" \
    --manifest "$APP/AndroidManifest.xml" \
    --auto-add-overlay \
    --java "$OUT/gen" \
    --min-sdk-version $MIN_API \
    --target-sdk-version 34 \
    "$OUT/res.zip"

echo "== 3/6 编译 Java =="
javac -nowarn -encoding UTF-8 -source 8 -target 8 \
    -bootclasspath "$ANDROID_JAR" \
    -d "$OUT/classes" \
    $(find "$APP/src" "$OUT/gen" -name '*.java')

echo "== 4/6 转 DEX =="
jar cf "$OUT/classes.jar" -C "$OUT/classes" .
"$DEXER" --dex --output="$OUT/classes.dex" "$OUT/classes.jar"

echo "== 5/6 打包并对齐 =="
(cd "$OUT" && zip -q -j base.apk classes.dex)
"$ZIPALIGN" -f -p 4 "$OUT/base.apk" "$OUT/aligned.apk"

echo "== 6/6 签名 =="
KS=/workspace/btcsim/debug.keystore
if [ ! -f "$KS" ]; then
    keytool -genkeypair -keystore "$KS" -alias androiddebugkey \
        -keyalg RSA -keysize 2048 -validity 10000 \
        -storepass android -keypass android \
        -dname "CN=Android Debug,O=Android,C=US" >/dev/null 2>&1
fi
"$APKSIGNER" sign --ks "$KS" \
    --ks-pass pass:android --key-pass pass:android \
    --out "$OUT/btcsim-debug.apk" "$OUT/aligned.apk"

"$APKSIGNER" verify --print-certs "$OUT/btcsim-debug.apk" | head -4
echo "OK -> $OUT/btcsim-debug.apk"
ls -la "$OUT/btcsim-debug.apk"
