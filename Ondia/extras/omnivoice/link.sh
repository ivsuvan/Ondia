#!/usr/bin/env bash
set -eu
SRC="$(cd "$(dirname "$0")" && pwd)"
BIN="$SRC/../../app/src/main/jniLibs/arm64-v8a"
TOOL="$NDK/toolchains/llvm/prebuilt/linux-x86_64/bin"
mkdir -p "$BIN"
"$TOOL/aarch64-linux-android26-clang++" -std=c++17 -O3 -fPIC -shared -static-libstdc++ \
  -Wl,--exclude-libs,ALL -Wl,-Bsymbolic -Wl,-z,max-page-size=16384 -Wl,-z,defs \
  -Wl,-soname,libondia_omni.so -Wl,-z,relro,-z,now -fvisibility=hidden \
  "$SRC/ondia.cpp" -Isource/src -Wl,--start-group arm/libomnivoice-core.a arm/ggml/src/*.a \
  -Wl,--end-group -llog -landroid -o "$BIN/libondia_omni.so"
"$TOOL/llvm-strip" --strip-unneeded "$BIN/libondia_omni.so"
