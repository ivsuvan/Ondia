#!/usr/bin/env bash
# Ejecutar en Mac o Linux con Swift y Rust. No usa dispositivos ni cuentas.
set -euo pipefail
cd "$(dirname "$0")/../.."
manifest=engine/ios/Cargo.toml
temp="$(mktemp -d)"
trap 'rm -rf "$temp"' EXIT
export CARGO_TARGET_DIR="${CARGO_TARGET_DIR:-"$PWD/engine/ios/target"}"
cargo test --locked --offline --release --manifest-path "$manifest"
cargo build --locked --offline --release --manifest-path "$manifest"
lib="$CARGO_TARGET_DIR/release/libondia_ios.a"
cc -std=c11 -Wall -Wextra -Werror iOS/Tests/EngineABI.c "$lib" -lpthread -ldl -lm -o "$temp/check-c"
"$temp/check-c"
cp iOS/Resources/vocal.bin "$temp/vocal.bin"
swiftc -warnings-as-errors -import-objc-header iOS/Bridge/Ondia.h \
    iOS/Core/RustEngine.swift iOS/Core/VocalDetector.swift iOS/Tests/EngineSwift.swift "$lib" -o "$temp/check-swift"
"$temp/check-swift"
swiftc -swift-version 5 -import-objc-header iOS/Bridge/Ondia.h iOS/Core/Vinyl*.swift iOS/App/AudioScratch.swift iOS/Tests/VinylTests.swift "$lib" -o "$temp/check-vinyl"
"$temp/check-vinyl"
