#!/usr/bin/env bash
# Cross-compile the mprx-core Rust crate for arm64-v8a and copy the resulting
# cdylib into app jniLibs. Canonical target per PLAN.md §3.2.
set -euo pipefail

# cargo lives in ~/.cargo/bin on dev machines (CI toolchain actions already
# put it on PATH).
export PATH="$HOME/.cargo/bin:$PATH"

ROOT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
CORE_DIR="$ROOT_DIR/core"
OUT_DIR="$ROOT_DIR/app/src/main/jniLibs/arm64-v8a"

cd "$CORE_DIR"
cargo ndk -t arm64-v8a build --release -p mprx-core

mkdir -p "$OUT_DIR"
cp "$CORE_DIR/target/aarch64-linux-android/release/libmprx_core.so" "$OUT_DIR/"
echo "libmprx_core.so -> $OUT_DIR"
