#!/usr/bin/env bash
set -euo pipefail

ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
ANDROID_LIBS="$ROOT/android/app/libs"
WIN_EMBEDDED="$ROOT/windows/embedded"
mkdir -p "$ANDROID_LIBS" "$WIN_EMBEDDED"

TMP="$(mktemp -d)"
trap 'rm -rf "$TMP"' EXIT

echo "[1/3] Downloading AndroidLibXrayLite v26.12.2 (libv2ray.aar)..."
curl -fL "https://github.com/2dust/AndroidLibXrayLite/releases/download/v26.12.2/libv2ray.aar" -o "$ANDROID_LIBS/libv2ray.aar"

echo "[2/3] Downloading Xray-core v26.3.27 (windows/amd64)..."
curl -fL "https://github.com/XTLS/Xray-core/releases/download/v26.3.27/Xray-windows-64.zip" -o "$TMP/xray.zip"
unzip -q "$TMP/xray.zip" -d "$TMP/xray"
gzip -c9 "$TMP/xray/xray.exe" > "$WIN_EMBEDDED/xray.exe.gz"

echo "[3/3] Downloading Wintun v0.14.1 (amd64)..."
curl -fL "https://www.wintun.net/builds/wintun-0.14.1.zip" -o "$TMP/wintun.zip"
unzip -q "$TMP/wintun.zip" -d "$TMP/wt"
gzip -c9 "$TMP/wt/wintun/bin/amd64/wintun.dll" > "$WIN_EMBEDDED/wintun.dll.gz"

echo "Done! All dependencies are ready."
