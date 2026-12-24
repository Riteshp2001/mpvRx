#!/usr/bin/env bash
# Fetch the pinned official mpv-android release APK and extract the prebuilt
# libmpv.so + its FFmpeg dependencies into app/src/main/jniLibs/arm64-v8a.
#
# Rationale (PLAN.md §2 stack defaults + §3.1): shipping libmpv.so in jniLibs
# is the sanctioned option; consuming the official mpv-android build avoids a
# fragile from-source libmpv build while keeping libmpv unchanged (NFR-COMP-03).
set -euo pipefail

ROOT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
OUT_DIR="$ROOT_DIR/app/src/main/jniLibs/arm64-v8a"
ASSET_DIR="$ROOT_DIR/app/src/main/assets"

MPV_ANDROID_TAG="2026-09-17"
MPV_ANDROID_APK="app-default-arm64-v8a-release.apk"
MPV_ANDROID_SHA256="0b0e0a534dd6b8d2b117f06952e0600064ad97702e48bff02543e3e32107803d"
MPV_ANDROID_URL="https://github.com/mpv-android/mpv-android/releases/download/${MPV_ANDROID_TAG}/${MPV_ANDROID_APK}"

LIBS=(
  libmpv.so
  libavcodec.so
  libavdevice.so
  libavfilter.so
  libavformat.so
  libavutil.so
  libc++_shared.so
  libswresample.so
  libswscale.so
)

mkdir -p "$OUT_DIR" "$ASSET_DIR"

if [[ -f "$OUT_DIR/libmpv.so" ]]; then
  echo "libmpv libs already present, skipping download."
else
  TMP_DIR="$(mktemp -d)"
  trap 'rm -rf "$TMP_DIR"' EXIT
  echo "Downloading mpv-android ${MPV_ANDROID_TAG} (pinned, sha256-verified)..."
  curl -sL --retry 3 -o "$TMP_DIR/mpv.apk" "$MPV_ANDROID_URL"
  echo "${MPV_ANDROID_SHA256}  $TMP_DIR/mpv.apk" | sha256sum -c -

  for lib in "${LIBS[@]}"; do
    unzip -o -q "$TMP_DIR/mpv.apk" "lib/arm64-v8a/${lib}" -d "$TMP_DIR/x"
    cp "$TMP_DIR/x/lib/arm64-v8a/${lib}" "$OUT_DIR/"
  done

  # TLS CA bundle used by libmpv (https streams).
  unzip -o -q "$TMP_DIR/mpv.apk" "assets/cacert.pem" -d "$TMP_DIR/x" || true
  [[ -f "$TMP_DIR/x/assets/cacert.pem" ]] && cp "$TMP_DIR/x/assets/cacert.pem" "$ASSET_DIR/"

  rm -f "$OUT_DIR/libplayer.so"
  echo "Extracted libmpv + deps into $OUT_DIR"
fi

ls -la "$OUT_DIR"
