#!/bin/bash
# Archivo firmado para el organizador. El envío se hace manualmente desde Xcode.
set -euo pipefail
cd "$(dirname "$0")/.."
: "${TEAM_ID:?Indica el identificador de tu equipo de Apple en TEAM_ID}"
build="${BUILD_NUMBER:-3}"
app="${BUNDLE_ID:-es.ivsu.ondia}"
scheme="Ondia"
if [[ "${CARPLAY:-0}" = 1 ]]; then scheme="Ondia CarPlay"; fi
[[ "$build" =~ ^[1-9][0-9]*$ ]] || { echo "Número de compilación inválido"; exit 1; }
mkdir -p .build
out="$PWD/.build/Ondia-$build-$(date +%Y%m%d-%H%M%S).xcarchive"
xcodebuild -project Ondia.xcodeproj -scheme "$scheme" -destination 'generic/platform=iOS' -archivePath "$out" \
   -allowProvisioningUpdates DEVELOPMENT_TEAM="$TEAM_ID" PRODUCT_BUNDLE_IDENTIFIER="$app" CURRENT_PROJECT_VERSION="$build" archive
codesign --verify --deep --strict "$out/Products/Applications/Ondia.app"
echo "Archivo listo en $out"
open "$out"
