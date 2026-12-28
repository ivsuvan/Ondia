#!/usr/bin/env bash
# Compilación cruzada para Windows x64 sin Wine.
set -euo pipefail
cd "$(dirname "$0")"
output="${1:-$PWD/bin/portable}"
mkdir -p bin
rustc --edition 2021 --test Native/engine.rs -o bin/engine-tests
bin/engine-tests
rustc --edition 2021 --target x86_64-pc-windows-gnu --crate-type cdylib -O \
    -C panic=abort -C strip=symbols Native/engine.rs -o Native/ondia_engine.dll
dotnet restore Ondia.csproj --locked-mode
dotnet publish Ondia.csproj -c Release --no-restore -o "$output"
cp ../LICENSE "$output/LICENSE.txt"
cp README.md "$output"
cp -R Licenses "$output/"
sha256sum "$output/Ondia.exe"
