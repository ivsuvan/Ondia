#!/bin/bash
# SPDX-License-Identifier: GPL-3.0-only
# Captura en un simulador nuevo y aislado, sin firma ni credenciales.
set -euo pipefail
umask 077
cd "$(dirname "$0")/iOS"
if [[ "$(uname -s)" != Darwin ]]; then echo "Abre este archivo en un Mac con Xcode 26.2 o posterior."; exit 1; fi
mode="${1:-Oscuro}"
case "$mode" in Claro|Oscuro) ;; *) echo "Usa Claro u Oscuro."; exit 2;; esac
mkdir -p .build
work="$(mktemp -d "$PWD/.build/Comparativa.XXXXXXXX")"
mkdir "$work/Temas" "$work/Capturas"
xcrun --sdk macosx swiftc -swift-version 5 Core/Models.swift Tests/SkinFixtures.swift -o "$work/fixtures"
"$work/fixtures" "$work/Temas" "$mode"
xcrun simctl list -j > "$work/Simuladores.json"
python3 - "$work/Simuladores.json" > "$work/Modelo.txt" <<'PY'
import json,sys
s=json.load(open(sys.argv[1]))
for runtime in reversed(sorted((r for r in s["runtimes"] if r.get("isAvailable") and ".iOS-" in r["identifier"]),
                               key=lambda r: tuple(map(int,r["version"].split("."))))):
    if tuple(map(int,runtime["version"].split("."))) < (26,1): continue
    choices=runtime.get("supportedDeviceTypes") or s["devicetypes"]
    phones=[d for d in choices if d.get("name","").startswith("iPhone")]
    if not phones: continue
    phone = next((p for p in phones if p["name"] in ("iPhone 17 Pro","iPhone 17")), phones[0])
    print(phone["identifier"],runtime["identifier"])
    break
else: sys.exit("Instala un simulador de iPhone con iOS 26.1 o posterior en Xcode.")
PY
read -r model runtime < "$work/Modelo.txt"
echo "Compilando Ondia para las capturas del simulador"
xcodebuild -quiet -project Ondia.xcodeproj -scheme Ondia -configuration Debug \
    -destination 'generic/platform=iOS Simulator' -derivedDataPath "$PWD/.build/Derived" CODE_SIGNING_ALLOWED=NO build
app="$PWD/.build/Derived/Build/Products/Debug-iphonesimulator/Ondia.app"
id="$(plutil -extract CFBundleIdentifier raw -o - "$app/Info.plist")"
[[ "$id" == es.ivsu.ondia ]] || { echo "Comprueba el identificador de esta versión."; exit 1; }
device="$(xcrun simctl create "Ondia-$RANDOM-$$" "$model" "$runtime")"
[[ "$device" =~ ^[0-9A-Fa-f-]{36}$ ]] || exit 1
cleanup() {
    xcrun simctl shutdown "$device" >/dev/null 2>&1 || true
    xcrun simctl delete "$device" || true
}
trap cleanup EXIT
xcrun simctl bootstatus "$device" -b
xcrun simctl install "$device" "$app"
sandbox="$(xcrun simctl get_app_container "$device" "$id" data)"
[[ -d "$sandbox" && "$sandbox" == *"/$device/"* ]] || exit 1
base="$sandbox/Library/Application Support/Ondia"
mkdir -p "$base"
for fixture in "$work"/Temas/*.json; do
    name="$(basename "$fixture" .json)"
    echo "Capturando $name"
    cp "$fixture" "$base/library.json"
    xcrun simctl launch "$device" "$id" -AppleLanguages '(es)' -AppleLocale es_ES
    sleep 3
    xcrun simctl io "$device" screenshot "$work/Capturas/$name.png"
    xcrun simctl terminate "$device" "$id"
done
echo "Las capturas están en $work/Capturas"
open "$work/Capturas"
