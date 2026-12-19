#!/usr/bin/env bash
# Linux x86_64. Se ejecuta desde cualquier directorio, con NDK ya instalado.
set -euo pipefail
: "$NDK" # ruta absoluta al NDK r29
src="$(cd "$(dirname "$0")" && pwd)"
work="$(mktemp -d)"
trap 'rm -rf -- "$work"' EXIT
cd "$work"
download() {
   local repo=$1 commit=$2 expected=$3 target=$4
   curl -fsSL --retry 2 --proto '=https' --proto-redir '=https' "https://codeload.github.com/ServeurpersoCom/$repo/tar.gz/$commit" -o source.tar.gz
   printf '%s  source.tar.gz\n' "$expected" | sha256sum --check
   mkdir -p "$target"
   tar -xzf source.tar.gz --strip-components=1 -C "$target"
}
download omnivoice.cpp 040c8b344d8c670ce1475194751d119b5ef82c78 \
  8384a94c1530a4b2befc07c253ea9af084cbbfd06b6ecb9aa728894c82fcd038 source
download ggml d5152bf4348453068aa8de0d479caef40a613b9d \
  227b00e62a113dff4e1c22ed00208f7e0df41b7b404a82dfc5ef8876a3fef408 source/ggml
python3 "$src/tune.py"
cmake -S source -B arm -G Ninja -DCMAKE_TOOLCHAIN_FILE="$NDK/build/cmake/android.toolchain.cmake" \
  -DANDROID_ABI=arm64-v8a -DANDROID_PLATFORM=android-26 -DANDROID_STL=c++_static \
  -DCMAKE_BUILD_TYPE=Release -DCMAKE_POSITION_INDEPENDENT_CODE=ON -DBUILD_SHARED_LIBS=OFF \
  -DGGML_NATIVE=OFF -DGGML_OPENMP=OFF -DGGML_LLAMAFILE=OFF -DGGML_CPU_KLEIDIAI=OFF \
  -DGGML_CPU_ARM_ARCH=armv8-a -DGGML_VULKAN=OFF -DGGML_BLAS=OFF -DGGML_BUILD_TESTS=OFF \
  -DGGML_BUILD_EXAMPLES=OFF -DGGML_BACKEND_DL=OFF -DGGML_CPU_ALL_VARIANTS=OFF \
  -DGGML_METAL=OFF -DCMAKE_POLICY_VERSION_MINIMUM=3.5
cmake --build arm --target omnivoice-core -j2
bash "$src/link.sh"

