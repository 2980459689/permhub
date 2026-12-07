#!/bin/bash
# 权限总管 —— 手工构建脚本（无 Gradle：aapt2 + javac + d8 + apksigner）
#
# 环境变量：
#   ANDROID_JAR    platform android.jar（默认 tools/android.jar）
#   R8_JAR         d8/r8 jar（默认 tools/r8.jar）
#   BUILD_TOOLS    含 aapt2/apksigner/zipalign 的目录（默认自动探测）
#   DEST           产物额外复制到的目录（默认 /sdcard/Download/DSH-Go，不存在则跳过）
set -e

ROOT="$(cd "$(dirname "$0")" && pwd)"
AJ="${ANDROID_JAR:-$ROOT/tools/android.jar}"
R8JAR="${R8_JAR:-$ROOT/tools/r8.jar}"
DEST="${DEST-/sdcard/Download/DSH-Go}"
APK_NAME="PermHub-1.0.apk"
KS="$ROOT/keystore.jks"
KS_PASS="${KS_PASS:-permhub123}"
OUT="$ROOT/build"

# ---- 依赖自举 ----
[ -f "$AJ" ] || "$ROOT/scripts/fetch-sdk.sh"
[ -f "$R8JAR" ] || "$ROOT/scripts/fetch-sdk.sh"
if [ ! -f "$ROOT/libs/api.jar" ] || [ ! -f "$ROOT/libs/provider.jar" ] || [ ! -f "$ROOT/libs/aidl.jar" ]; then
  "$ROOT/scripts/fetch-deps.sh"
fi

# ---- 定位 build-tools ----
if [ -z "$BUILD_TOOLS" ]; then
  if command -v aapt2 >/dev/null 2>&1; then
    BUILD_TOOLS="$(dirname "$(command -v aapt2)")"
  else
    BUILD_TOOLS="$(ls -d /usr/lib/android-sdk/build-tools/* 2>/dev/null | tail -1)"
  fi
fi
BT="$BUILD_TOOLS"
for t in aapt2 apksigner zipalign; do
  [ -x "$BT/$t" ] || { echo "缺 $t（$BT）"; exit 1; }
done

echo "== 清理 =="
rm -rf "$OUT"
mkdir -p "$OUT/gen" "$OUT/classes" "$OUT/dex" "$OUT/libcls"

echo "== 资源 =="
"$BT/aapt2" compile --dir "$ROOT/res" -o "$OUT/res.zip"
"$BT/aapt2" link -o "$OUT/base.apk" \
  -I "$AJ" \
  --manifest "$ROOT/AndroidManifest.xml" \
  --java "$OUT/gen" \
  -R "$OUT/res.zip" \
  --min-sdk-version 26 \
  --target-sdk-version 34 \
  --version-code 1 \
  --version-name 1.0 \
  --auto-add-overlay

echo "== 编译 Java =="
SRC=$(find "$ROOT/src" "$OUT/gen" -name "*.java")
javac -encoding UTF-8 -source 8 -target 8 -nowarn -Xlint:-options \
  -cp "$AJ:$ROOT/libs/api.jar:$ROOT/libs/provider.jar:$ROOT/libs/aidl.jar" \
  -d "$OUT/classes" $SRC

echo "== 展开依赖 jar =="
for j in "$ROOT"/libs/*.jar; do
  ( cd "$OUT/libcls" && unzip -oq "$j" )
done

echo "== dex =="
java -Xmx2g -cp "$R8JAR" com.android.tools.r8.D8 \
  --min-api 26 --lib "$AJ" --release \
  --output "$OUT/dex" \
  $(find "$OUT/classes" "$OUT/libcls" -name "*.class" | grep -v 'META-INF')

echo "== 打包 =="
cp "$OUT/base.apk" "$OUT/app.apk"
python3 - "$OUT/app.apk" "$OUT/dex/classes.dex" <<'PY'
import sys, zipfile
apk, dex = sys.argv[1], sys.argv[2]
with zipfile.ZipFile(apk, "a", zipfile.ZIP_DEFLATED) as z:
    z.write(dex, "classes.dex")
PY
"$BT/zipalign" -f 4 "$OUT/app.apk" "$OUT/aligned.apk"

echo "== 签名 =="
if [ ! -f "$KS" ]; then
  keytool -genkeypair -keystore "$KS" -alias permhub -keyalg RSA -keysize 2048 \
    -validity 10000 -storepass "$KS_PASS" -keypass "$KS_PASS" \
    -dname "CN=PermHub, O=Fish, C=CN" >/dev/null 2>&1
  echo "   已生成 keystore.jks（升级安装要保留它）"
fi
"$BT/apksigner" sign --ks "$KS" --ks-pass "pass:$KS_PASS" --key-pass "pass:$KS_PASS" \
  --min-sdk-version 26 --out "$OUT/$APK_NAME" "$OUT/aligned.apk"
"$BT/apksigner" verify --print-certs "$OUT/$APK_NAME" | head -2

SIZE=$(stat -c %s "$OUT/$APK_NAME")
echo "== 完成：$OUT/$APK_NAME （$((SIZE/1024)) KB）=="

if [ -n "$DEST" ]; then
  mkdir -p "$DEST" 2>/dev/null && cp -f "$OUT/$APK_NAME" "$DEST/$APK_NAME" 2>/dev/null \
    && echo "== 已复制到 $DEST/$APK_NAME ==" || echo "（跳过复制到 $DEST）"
fi
