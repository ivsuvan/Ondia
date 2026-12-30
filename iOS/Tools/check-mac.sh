#!/bin/bash
# Verificación local. No sube el archivo ni registra dispositivos.
set -euo pipefail
cd "$(dirname "$0")/.."
if [[ "$(uname -s)" != Darwin ]]; then echo "Abre este proyecto en un Mac con Xcode 26.2 o posterior."; exit 1; fi
if [[ -z "$(xcrun --find xcodebuild 2>/dev/null || true)" ]]; then echo "Selecciona la instalación de Xcode en Ajustes → Locations."; exit 1; fi
xcodebuild -version
sdk="$(xcrun --sdk iphoneos --show-sdk-version)"
if ! [[ "$sdk" =~ ^([0-9]+)\.([0-9]+) ]] || (( BASH_REMATCH[1]*100 + BASH_REMATCH[2] < 2602 )); then
    echo "Instala Xcode 26.2 o posterior, con su SDK de iOS."; exit 1
fi
mkdir -p .build
xcrun lipo Bridge/Libs/iphoneos/libondia_ios.a -verify_arch arm64
xcrun lipo Bridge/Libs/iphonesimulator/libondia_ios.a -verify_arch arm64
xcrun lipo Bridge/Libs/iphonesimulator/libondia_ios.a -verify_arch x86_64
plutil -lint Apple/*.plist Apple/CarPlay.entitlements Apple/PrivacyInfo.xcprivacy
for test in Programming LyricTranslation Source LibraryCatalog ArtworkPrint Transition PlayerLayout DialScale StationTuning WrappedSound HistoryExchange Backup Collection DJ AIAccounts; do
    case "$test" in
      Programming) files=(Core/Models.swift Core/Programming.swift);;
      LyricTranslation) files=(Core/Models.swift Core/Programming.swift Core/LyricTranslation.swift);;
      Source) files=(Core/Models.swift Core/Source*.swift);;
      LibraryCatalog) files=(Core/Models.swift UI/LibraryCatalog.swift);;
      ArtworkPrint) files=(-O UI/ArtworkPrint.swift);;
      Transition) files=(Core/Models.swift UI/TransitionPlan.swift);;
      PlayerLayout) files=(UI/PlayerLayout.swift);;
      DialScale) files=(UI/DialScale.swift);;
      StationTuning) files=(Core/Models.swift UI/StationTuning.swift);;
      WrappedSound) files=(Core/Models.swift Core/WrappedSound.swift);;
      HistoryExchange) files=(Core/Models.swift Core/HistoryExchange.swift);;
      Collection|DJ|AIAccounts) files=(Core/Models.swift Core/Host.swift Core/AIProviders.swift Core/IAAccess.swift Core/OAuthLogin.swift Core/HistoryExchange.swift Core/BackupPayload.swift UI/LibraryCatalog.swift UI/TransitionPlan.swift);;
      Backup) files=(-import-objc-header Apple/Ondia.h Core/Models.swift Core/Host.swift Core/AIProviders.swift Core/IAAccess.swift Core/OAuthLogin.swift Core/HistoryExchange.swift Core/BackupPayload.swift App/Backup.swift);;
    esac
    xcrun --sdk macosx swiftc -swift-version 5 "${files[@]}" "Tests/$test"Tests.swift -o ".build/test-$test"
    ".build/test-$test"
done
for scheme in "Ondia" "Ondia Propinas" "Ondia CarPlay"; do
    echo "Comprobando $scheme para el simulador"
    xcodebuild -quiet -project Ondia.xcodeproj -scheme "$scheme" -destination 'generic/platform=iOS Simulator' \
        -derivedDataPath "$PWD/.build/Derived" CODE_SIGNING_ALLOWED=NO build
done
echo "Comprobando Release en dispositivo sin firmar"
xcodebuild -quiet -project Ondia.xcodeproj -scheme Ondia -configuration Release -destination 'generic/platform=iOS' \
    -derivedDataPath "$PWD/.build/Derived" CODE_SIGNING_ALLOWED=NO build
app=".build/Derived/Build/Products/Release-iphoneos/Ondia.app"
for name in Ondia vocal.bin 1.mp3 2.mp3 3.mp3 PrivacyInfo.xcprivacy Assets.car; do
    test -s "$app/$name" || { echo "Falta un recurso de la aplicación: $name"; exit 1; }
done
if [[ -n "$(find "$app" -name '*.storekit' -print -quit)" ]]; then
    echo "La tienda local no debe incluirse en la app de distribución."; exit 1
fi
fonts="$(plutil -extract UIAppFonts xml1 -o - "$app/Info.plist")"
for name in Billb.ttf Chip.ttf Cinemab.ttf Cloud.ttf Elder.ttf Foliob.ttf Folioi.ttf Panelr.ttf Stationb.ttf Volt.ttf; do
    test -s "$app/$name" || { echo "Falta la fuente $name en Ondia.app"; exit 1; }
    grep -Fq "<string>$name</string>" <<< "$fonts" || { echo "Falta registrar $name en UIAppFonts"; exit 1; }
done
echo "Comprobaciones completadas. Falta firmar y archivar en Xcode."
