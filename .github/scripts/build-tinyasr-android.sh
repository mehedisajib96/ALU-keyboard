#!/usr/bin/env bash
set -euo pipefail

# Reproducible TinyASR source pin. Do not replace with an unpinned branch/tag.
TINYASR_REV="82df8aaa266baacd80f54f80459028dd24e55b31"
ANDROID_API="${ANDROID_API:-26}"
ANDROID_NDK_HOME="${ANDROID_NDK_HOME:-${ANDROID_HOME:?ANDROID_HOME is required}/ndk/27.2.12479018}"
HOST_TAG="${HOST_TAG:-linux-x86_64}"
OUT_DIR="${TINYASR_OUT_DIR:-$PWD/build/tinyasr}"
SRC_DIR="$OUT_DIR/source"
TOOLCHAIN="$ANDROID_NDK_HOME/toolchains/llvm/prebuilt/$HOST_TAG"

if [[ ! -x "$TOOLCHAIN/bin/aarch64-linux-android${ANDROID_API}-clang" ]]; then
  echo "Android NDK ARM64 linker not found under $TOOLCHAIN" >&2
  exit 2
fi
command -v cargo >/dev/null || { echo "Rust cargo is required" >&2; exit 2; }
command -v rustup >/dev/null || { echo "rustup is required" >&2; exit 2; }

mkdir -p "$OUT_DIR"
if [[ ! -f "$SRC_DIR/Cargo.toml" ]]; then
  rm -rf "$SRC_DIR"
  mkdir -p "$SRC_DIR"
  archive="$OUT_DIR/tinyasr-$TINYASR_REV.tar.gz"
  curl --fail --location --retry 3 \
    "https://codeload.github.com/dkaraush/tinyasr/tar.gz/$TINYASR_REV" \
    --output "$archive"
  tar -xzf "$archive" --strip-components=1 -C "$SRC_DIR"
fi

rustup target add aarch64-linux-android
export CARGO_TARGET_AARCH64_LINUX_ANDROID_LINKER="$TOOLCHAIN/bin/aarch64-linux-android${ANDROID_API}-clang"
export CARGO_TARGET_AARCH64_LINUX_ANDROID_AR="$TOOLCHAIN/bin/llvm-ar"

cargo build --manifest-path "$SRC_DIR/Cargo.toml" \
  --release --features c-api --target aarch64-linux-android

mkdir -p "$OUT_DIR/arm64-v8a"
cp "$SRC_DIR/target/aarch64-linux-android/release/libtinyasr.a" "$OUT_DIR/arm64-v8a/"
cp "$SRC_DIR/include/tinyasr.h" "$OUT_DIR/"
cp "$SRC_DIR/LICENSE" "$OUT_DIR/"
printf '%s\n' "$TINYASR_REV" > "$OUT_DIR/UPSTREAM_REVISION"

test -s "$OUT_DIR/arm64-v8a/libtinyasr.a"
"$TOOLCHAIN/bin/llvm-ar" t "$OUT_DIR/arm64-v8a/libtinyasr.a" >/dev/null

# Build a small JNI shared library around the pinned C API so Android can load it.
JNI_OUT="$OUT_DIR/jniLibs/arm64-v8a"
mkdir -p "$JNI_OUT"
"$TOOLCHAIN/bin/aarch64-linux-android${ANDROID_API}-clang++" \
  -std=c++17 -O3 -fPIC -shared -pthread \
  -I"$SRC_DIR/include" \
  "$PWD/voice-input/src/main/cpp/tinyasr_jni.cpp" \
  -Wl,--whole-archive "$OUT_DIR/arm64-v8a/libtinyasr.a" -Wl,--no-whole-archive \
  -Wl,--no-undefined -llog -landroid -ldl -lm -lc++_shared \
  -o "$JNI_OUT/libtinyasr_jni.so"
cp "$TOOLCHAIN/../../../../sysroot/usr/lib/aarch64-linux-android/libc++_shared.so" "$JNI_OUT/" 2>/dev/null || \
  cp "$ANDROID_NDK_HOME/toolchains/llvm/prebuilt/$HOST_TAG/sysroot/usr/lib/aarch64-linux-android/libc++_shared.so" "$JNI_OUT/"
test -s "$JNI_OUT/libtinyasr_jni.so"
# Put the generated JNI libraries in the Android module conventional source directory.
MODULE_JNI="$PWD/voice-input/src/main/jniLibs/arm64-v8a"
mkdir -p "$MODULE_JNI"
cp "$JNI_OUT/libtinyasr_jni.so" "$JNI_OUT/libc++_shared.so" "$MODULE_JNI/"
echo "TinyASR ARM64 static library and JNI shared library built from $TINYASR_REV"

