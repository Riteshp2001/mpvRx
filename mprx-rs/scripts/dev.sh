#!/usr/bin/env bash
# mprx-rs dev workflow (PLAN.md §3.2 / P0-05): cross-compile -> fetch prebuilt
# libmpv -> assemble -> (optionally) install and launch on a connected device.
#
# Usage:
#   ./scripts/dev.sh            # build + install + launch on the connected device
#   ./scripts/dev.sh --build    # build only (no adb)
set -euo pipefail

ROOT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
BUILD_ONLY=0
[[ "${1:-}" == "--build" ]] && BUILD_ONLY=1

"$ROOT_DIR/scripts/fetch_mpv_libs.sh"
"$ROOT_DIR/scripts/build_core.sh"

cd "$ROOT_DIR"
if (( BUILD_ONLY )); then
  ./gradlew :app:assembleDebug
  echo "APK: $ROOT_DIR/app/build/outputs/apk/debug/app-debug.apk"
else
  ./gradlew :app:assembleDebug
  adb install -r "$ROOT_DIR/app/build/outputs/apk/debug/app-debug.apk"
  adb shell am start -n com.mprx.rs/.MainActivity
  adb logcat -s mprx_core mprx_ui
fi
