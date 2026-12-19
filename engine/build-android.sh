#!/usr/bin/env bash
# Desde engine/, con ANDROID_NDK_HOME apuntando al NDK r28c o posterior.
# rustup target add aarch64-linux-android armv7-linux-androideabi i686-linux-android x86_64-linux-android
set -euo pipefail
cd "$(dirname "$0")"

ndk=${ANDROID_NDK_HOME:-${ANDROID_NDK_ROOT:-${ANDROID_NDK:-}}}
if [[ ! -f "$ndk/source.properties" ]]; then
    echo "Indica el directorio del NDK de Android en ANDROID_NDK_HOME." >&2
    exit 1
fi
case "$(uname -s)" in
    Linux)  host=linux-x86_64 ;;
    Darwin) host=darwin-x86_64 ;;
    *) echo "Ejecuta este script en Linux o macOS." >&2; exit 1 ;;
esac
bin=$(cd "$ndk/toolchains/llvm/prebuilt/$host/bin" && pwd)
out="$PWD/target"
jni="$PWD/../Ondia/app/src/main/jniLibs"
lib=libondia_engine.so
abis=(arm64-v8a armeabi-v7a x86 x86_64)
targets=(aarch64-linux-android armv7-linux-androideabi i686-linux-android x86_64-linux-android)

# El triple de ARM de 32 bits de Clang incluye una «a» adicional.
for i in "${!abis[@]}"; do
    target=${targets[i]}
    triple=${target/armv7-/armv7a-}
    cc="$bin/${triple}26-clang"
    if [[ ! -x "$cc" ]]; then
        echo "Falta el compilador $cc" >&2
        exit 1
    fi
    key=$(printf '%s' "$target" | tr 'a-z-' 'A-Z_')
    env "CARGO_TARGET_${key}_LINKER=$cc" \
        "CARGO_TARGET_${key}_RUSTFLAGS=-C link-arg=-Wl,-z,max-page-size=16384 -C link-arg=-Wl,-soname,$lib" \
        cargo build --locked --release --lib --target "$target" --target-dir "$out"
    # La alineación de las bibliotecas ELF es independiente de la del ZIP.
    if ! "$bin/llvm-readelf" -lW "$out/$target/release/$lib" | awk '
        $1=="LOAD" { seen=1; if ($NF!="0x4000") bad=1 }
        END { exit (!seen || bad) }
    '; then
        echo "Error en la alineación de 16 KiB de $lib para $target." >&2
        exit 1
    fi
done

# Solo sustituir el motor una vez validadas las cuatro arquitecturas.
for i in "${!abis[@]}"; do
    dest="$jni/${abis[i]}"
    mkdir -p "$dest"
    cp "$out/${targets[i]}/release/$lib" "$dest/$lib"
done
printf 'Motor de Ondia compilado para Android 8 o posterior (%s).\n' "${abis[*]}"
