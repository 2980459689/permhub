#!/bin/bash
# 拉取 Shizuku 客户端依赖（api / provider / aidl），解成 jar 放 libs/。
# 这些是 MIT 许可的第三方二进制，不进仓库。
set -e

ROOT="$(cd "$(dirname "$0")/.." && pwd)"
LIBS="$ROOT/libs"
mkdir -p "$LIBS"

VERSION="${SHIZUKU_VERSION:-13.1.0}"
REPO="${MAVEN_REPO:-https://maven.aliyun.com/repository/public}"

fetch() {
  name="$1"
  echo "== $name-$VERSION =="
  curl -fL --retry 3 -o "$LIBS/$name.aar" \
    "$REPO/dev/rikka/shizuku/$name/$VERSION/$name-$VERSION.aar"
  rm -rf "$LIBS/tmp" && mkdir -p "$LIBS/tmp"
  ( cd "$LIBS/tmp" && unzip -oq "$LIBS/$name.aar" classes.jar && unzip -oq classes.jar && rm -f classes.jar )
  rm -f "$LIBS/$name.jar"
  jar cf "$LIBS/$name.jar" -C "$LIBS/tmp" .
  rm -rf "$LIBS/tmp"
  echo "   -> libs/$name.jar"
}

fetch api
fetch provider
fetch aidl

echo "依赖就绪。"
