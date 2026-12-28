#!/usr/bin/env bash
# Rebuilds app/src/main/jniLibs/*/libtinyasr_jni.so from Telegram's TinyASR (GPL-3.0-or-later).
# Needs: rustup with targets aarch64-linux-android and armv7-linux-androideabi, and the Android NDK (ANDROID_NDK_HOME).
# Usage: build.sh <checkout of https://github.com/dkaraush/tinyasr at the commit below>
set -euo pipefail
COMMIT=39021c5372df3d311c9968583c60331e03ab097b
SRC=${1:?path of the tinyasr checkout}
HERE=$(cd "$(dirname "$0")" && pwd)
APP="$HERE/../../app/src/main"
[ "$(git -C "$SRC" rev-parse HEAD)" = "$COMMIT" ] || { echo "tinyasr must be at $COMMIT"; exit 1; }
BIN=$(echo "${ANDROID_NDK_HOME:?}"/toolchains/llvm/prebuilt/*/bin)
EXT=""; [ -f "$BIN/clang.exe" ] && EXT=".exe"
CARGO=$(command -v cargo || echo "$HOME/.cargo/bin/cargo")
export CARGO_TARGET_DIR="${CARGO_TARGET_DIR:-$SRC/target}"
for pair in "aarch64-linux-android arm64-v8a aarch64-linux-android26" "armv7-linux-androideabi armeabi-v7a armv7a-linux-androideabi26"; do
    read -r rust abi triple <<<"$pair"
    flags=""; [ "$abi" = armeabi-v7a ] && flags="-C target-feature=+neon"
    (cd "$SRC" && RUSTFLAGS="$flags" "$CARGO" build --release --features c-api --lib --target "$rust")
    mkdir -p "$APP/jniLibs/$abi"
    "$BIN/clang$EXT" --target="$triple" -shared -fPIC -O2 -I"$SRC/include" "$HERE/jni.c" \
        "$CARGO_TARGET_DIR/$rust/release/libtinyasr.a" -llog -lm -ldl \
        -Wl,--gc-sections -Wl,--exclude-libs,ALL -Wl,-z,max-page-size=16384 -s -o "$APP/jniLibs/$abi/libtinyasr_jni.so"
done
