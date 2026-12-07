#!/bin/bash
# 拉取构建用的 Android platform jar 与 d8(r8)。
# 产物落在 tools/，不进仓库。
set -e

ROOT="$(cd "$(dirname "$0")/.." && pwd)"
TOOLS="$ROOT/tools"
mkdir -p "$TOOLS"

AJ="$TOOLS/android.jar"
if [ ! -f "$AJ" ]; then
  echo "== 下载 platform-29 =="
  curl -fL --retry 3 -o "$TOOLS/platform.zip" \
    "${PLATFORM_URL:-https://dl.google.com/android/repository/platform-29_r05.zip}"
  rm -rf "$TOOLS/platform"
  unzip -oq "$TOOLS/platform.zip" -d "$TOOLS/platform"
  JAR=$(find "$TOOLS/platform" -name android.jar | head -1)
  [ -n "$JAR" ] || { echo "没找到 android.jar"; exit 1; }
  mv "$JAR" "$AJ"
  rm -rf "$TOOLS/platform" "$TOOLS/platform.zip"
  echo "   -> $AJ"
fi

R8JAR="$TOOLS/r8.jar"
if [ ! -f "$R8JAR" ]; then
  echo "== 下载 r8 (d8) =="
  curl -fL --retry 3 -o "$R8JAR" \
    "${R8_URL:-https://maven.aliyun.com/repository/google/com/android/tools/r8/8.2.42/r8-8.2.42.jar}"
  echo "   -> $R8JAR"
fi

echo "SDK 依赖就绪。"
