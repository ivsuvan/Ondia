#!/usr/bin/env bash
# SPDX-License-Identifier: GPL-3.0-only
# Regenerar las bibliotecas locales cuando cambie el motor o la ABI.
# rustup target add aarch64-apple-ios aarch64-apple-ios-sim x86_64-apple-ios
set -euo pipefail

root="$(cd "$(dirname "$0")/../.." && pwd)"
crate="$root/engine/ios"
dest="$root/iOS/Bridge/Libs"
export CARGO_TARGET_DIR="${CARGO_TARGET_DIR:-"$crate/target"}"
export IPHONEOS_DEPLOYMENT_TARGET=17.0
# Evitar heredar el SDK de dispositivo durante la compilación del simulador.
unset SDKROOT

if [[ -n "${LIPO:-}" ]]; then
    lipo="$LIPO"
elif command -v xcrun >/dev/null; then
    lipo="$(xcrun --find lipo)"
else
    lipo="$(command -v llvm-lipo || command -v llvm-lipo-19 || true)"
fi
if [[ ! -x "$lipo" ]]; then
    echo "Falta lipo. En macOS instala Xcode. En Linux indica LIPO=/ruta/a/llvm-lipo." >&2
    exit 1
fi

cargo build --manifest-path "$crate/Cargo.toml" --locked --offline --release \
    --target aarch64-apple-ios --target aarch64-apple-ios-sim --target x86_64-apple-ios

lib=libondia_ios.a
tmp="$(mktemp -d)"
trap 'rm -rf "$tmp"' EXIT
"$lipo" -create "$CARGO_TARGET_DIR/aarch64-apple-ios-sim/release/$lib" \
    "$CARGO_TARGET_DIR/x86_64-apple-ios/release/$lib" -output "$tmp/$lib"
"$lipo" "$tmp/$lib" -verify_arch arm64 x86_64
if [[ "$(uname -s)" == Darwin ]]; then
    "$lipo" "$CARGO_TARGET_DIR/aarch64-apple-ios/release/$lib" -verify_arch arm64
fi

mkdir -p "$dest/iphoneos" "$dest/iphonesimulator"
cp "$CARGO_TARGET_DIR/aarch64-apple-ios/release/$lib" "$dest/iphoneos/$lib"
cp "$tmp/$lib" "$dest/iphonesimulator/$lib"
echo "iPhone y iPad (arm64): $dest/iphoneos/$lib"
"$lipo" -info "$dest/iphonesimulator/$lib"
