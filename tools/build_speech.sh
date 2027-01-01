#!/bin/bash
# Builds app/src/main/jniLibs/arm64-v8a/libtamada_speech.so: TinyASR by Telegram (Apache-2.0) plus native/speech_jni.c.
# The result is kept in git, so this is needed only to update TinyASR. Needs rustup, git and an Android NDK.
#   ANDROID_NDK=/path/to/ndk tools/build_speech.sh
set -euo pipefail
cd "$(dirname "$0")/.."
REV=82df8aaa266baacd80f54f80459028dd24e55b31
SRC=${TINYASR_SRC:-build/tinyasr}
CC=$(ls "${ANDROID_NDK:?set it to the NDK folder}"/toolchains/llvm/prebuilt/*/bin/aarch64-linux-android26-clang)
if [ ! -d "$SRC" ]; then
    git clone -q --filter=blob:none --no-checkout https://github.com/dkaraush/tinyasr "$SRC"
fi
[ "$(git -C "$SRC" rev-parse HEAD)" = "$REV" ] && [ -d "$SRC/src" ] || git -C "$SRC" checkout -q "$REV"
rustup target add aarch64-linux-android
(cd "$SRC" && cargo build --release --lib --features c-api --target aarch64-linux-android)
OUT=app/src/main/jniLibs/arm64-v8a
mkdir -p "$OUT"
"$CC" -O2 -fPIC -shared -Wall -Wextra -Werror -fvisibility=hidden -I"$SRC/include" native/speech_jni.c \
    "$SRC/target/aarch64-linux-android/release/libtinyasr.a" -o "$OUT/libtamada_speech.so" \
    -Wl,--gc-sections,--exclude-libs,ALL,-s,-z,max-page-size=16384,--no-undefined -lm -ldl
ls -l "$OUT/libtamada_speech.so"
