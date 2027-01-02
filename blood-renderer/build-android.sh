#!/usr/bin/env bash
# SPDX-License-Identifier: AGPL-3.0-or-later
set -euo pipefail
# Stage within upstream's pinned workspace, never change the user's checkout.
src="$(cd "$(dirname "$0")" && pwd)"
stage="${1:?provide staging directory}"
out="${2:?provide output directory}"
mkdir -p "$stage" "$out"
stage="$(cd "$stage" && pwd)"
out="$(cd "$out" && pwd)"
git clone --depth=1 --branch v0.0.30 https://github.com/anomalyco/blood.git "$stage/upstream"
test "$(git -C "$stage/upstream" rev-parse HEAD)" = c28f09053cb2fdabfd3bd6ee6aa8222ad3614309
up="$stage/upstream"
app="$up/apps/mpvrx_renderer"
mkdir -p "$app/android" "$app/mac" "$out/lib/arm64-v8a"
cp "$src/package.blood" "$src/main.blood" "$app/"
cp "$up/pkg/ui/android/AndroidApp.h" "$app/android/"
cp -R "$up/pkg/ui/android/host" "$app/android/"
for header in ui_host_abi.h ui_host_abi_gen.h ui_clips.h ui_icons.h ui_ime.h; do
  cp "$up/pkg/ui/$header" "$app/"
done
cp "$up/pkg/ui/mac/ui_types.h" "$app/mac/"
cp "$up/LICENSE" "$out/Blood-LICENSE.txt"
export ANDROID_NDK_HOME="${ANDROID_NDK_HOME:-$ANDROID_HOME/ndk/27.3.13750724}"
export BLOOD_TOOLCHAIN=local
export BLOOD_CPU=generic
(cd "$app" && blood check . && blood build . --release --target android-arm64 --emit cdylib -o "$out/lib/arm64-v8a/libmpvrx_renderer.so")
lib="$out/lib/arm64-v8a/libmpvrx_renderer.so"
readelf -h -lW "$lib" | tee "$out/renderer-elf.txt"
grep -q AArch64 "$out/renderer-elf.txt"
readelf -Ws "$lib" > "$out/renderer-symbols.txt"
grep -q ANativeActivity_onCreate "$out/renderer-symbols.txt"
python3 -c 'import sys; rows=[l.split() for l in open(sys.argv[1]) if l.strip().startswith("LOAD ")]; assert rows and all(int(r[-1],16)>=16384 for r in rows), rows' "$out/renderer-elf.txt"
# No dependency on the main APK or media surface. APK packing is independent of AGP.
tools="$(find "$ANDROID_HOME/build-tools" -mindepth 1 -maxdepth 1 -type d | sort -V | tail -1)"
platform="$(find "$ANDROID_HOME/platforms" -mindepth 1 -maxdepth 1 -type d | sort -V | tail -1)"
"$tools/aapt2" link -I "$platform/android.jar" --manifest "$src/AndroidManifest.xml" -o "$out/unsigned.apk"
(cd "$out" && zip -0 unsigned.apk lib/arm64-v8a/libmpvrx_renderer.so Blood-LICENSE.txt)
"$tools/zipalign" -P 16 -f 4 "$out/unsigned.apk" "$out/aligned.apk"
keytool -genkeypair -keystore "$stage/lab.jks" -storepass android -keypass android -alias lab -keyalg RSA -keysize 2048 -validity 365 -dname "CN=mpvRx Graphics Lab"
"$tools/apksigner" sign --ks "$stage/lab.jks" --ks-pass pass:android --key-pass pass:android --out "$out/mpvrx-blood-lab.apk" "$out/aligned.apk"
"$tools/apksigner" verify "$out/mpvrx-blood-lab.apk"
