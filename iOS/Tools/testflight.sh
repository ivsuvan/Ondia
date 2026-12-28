#!/bin/bash
# SPDX-License-Identifier: GPL-3.0-only
# Llamado por Subir-a-TestFlight.command. No usa API keys ni cambia cuentas.
set -euo pipefail
cd "$(dirname "$0")/.."
work="${1:?Falta el directorio de trabajo}"
shift
mode="${1:-guiado}"
case "$mode" in
    guiado|--subir|--organizador|--comprobar) ;;
    *) echo "Usa --comprobar, --organizador o --subir."; exit 2 ;;
esac
[[ $# -le 1 && -d "$work" ]] || exit 2
die() { echo "$*" >&2; exit 1; }
project="Ondia.xcodeproj"
args=(-project "$project" -scheme Ondia -configuration Release -destination "generic/platform=iOS" -derivedDataPath "$PWD/.build/TestFlightDerived")
echo "1/4  Comprobando Xcode y el motor de audio"
xcodebuild -version || die "Abre Xcode e instala los componentes de iOS."
sdk="$(xcrun --sdk iphoneos --show-sdk-version)" || die "Falta el SDK de iOS en Xcode."
[[ "$sdk" =~ ^([0-9]+)\.([0-9]+) ]] && (( BASH_REMATCH[1]*100 + BASH_REMATCH[2] >= 2602 )) || die "Se necesita Xcode 26.2 o posterior, con su SDK de iOS."
xcrun lipo Bridge/Libs/iphoneos/libondia_ios.a -verify_arch arm64
plutil -lint Apple/Info.plist Apple/PrivacyInfo.xcprivacy
settings() {
    xcodebuild "${args[@]}" -showBuildSettings >"$work/Configuracion.txt"
}
field() {
    awk -v key="$1" '$1 == key && $2 == "=" {print $3; exit}' "$work/Configuracion.txt"
}
check_app() {
    local app="$1" item
    [[ -z "$(find "$app" -name '*.storekit' -print -quit)" ]] || die "El catálogo de pruebas no debe incluirse en la app."
    for item in Ondia Assets.car Info.plist PrivacyInfo.xcprivacy vocal.bin 1.mp3 2.mp3 3.mp3 stories.json demo1.jpg demo2.jpg demo3.jpg Resources/*.ttf; do
        item="${item##*/}"
        [[ -s "$app/$item" ]] || die "Falta $item en la aplicación."
    done
    [[ "$(plutil -extract CFBundleIdentifier raw -o - "$app/Info.plist")" == "$bundle" ]] || die "Identificador inesperado."
    [[ "$(plutil -extract CFBundleShortVersionString raw -o - "$app/Info.plist")" == "$version" ]] || die "Versión inesperada."
    [[ "$(plutil -extract CFBundleVersion raw -o - "$app/Info.plist")" == "$build" ]] || die "Número de compilación inesperado."
}
settings
bundle="$(field PRODUCT_BUNDLE_IDENTIFIER)"
version="$(field MARKETING_VERSION)"
build="${BUILD_NUMBER:-$(field CURRENT_PROJECT_VERSION)}"
[[ "$bundle" == "es.ivsu.ondia" ]] || die "Por seguridad, este lanzador solo admite es.ivsu.ondia. Revisa el identificador de Release."
[[ -n "$version" && "$build" =~ ^[1-9][0-9]*$ ]] || die "Revisa la versión y el número de compilación en Release."
echo "2/4  Compilando Ondia $version ($build) para dispositivo · $bundle"
xcodebuild "${args[@]}" -quiet CODE_SIGNING_ALLOWED=NO CURRENT_PROJECT_VERSION="$build" build
check_app "$PWD/.build/TestFlightDerived/Build/Products/Release-iphoneos/Ondia.app"
if [[ "$mode" == --comprobar ]]; then
    echo "Compilación de dispositivo comprobada. No se ha solicitado firma ni envío."
    exit 0
fi
team="${TEAM_ID:-$(field DEVELOPMENT_TEAM)}"
if [[ -z "$team" ]]; then
    echo "Abre Xcode → Settings → Apple Accounts y añade tu cuenta si hace falta."
    echo "En el proyecto azul Ondia → TARGETS → Ondia → Signing & Capabilities, elige All y el equipo de pago en Team."
    echo "Deja la firma automática activada. Guarda el proyecto con ⌘S y vuelve aquí."
    open -a Xcode "$project"
    [[ -t 0 ]] || die "Tras seleccionar tu equipo en Xcode, vuelve a ejecutar el lanzador."
    echo "Pulsa Intro cuando hayas guardado el equipo."
    read -r unused || exit 1
    settings
    team="$(field DEVELOPMENT_TEAM)"
    [[ "$(field PRODUCT_BUNDLE_IDENTIFIER)" == "$bundle" ]] || die "Ha cambiado el identificador de la app."
fi
[[ "$team" =~ ^[A-Z0-9]{10}$ ]] || die "Revisa Team en Signing & Capabilities para la configuración Release."
echo "3/4  Archivando y verificando la firma del equipo $team"
archive="$work/Ondia.xcarchive"
xcodebuild "${args[@]}" -archivePath "$archive" -allowProvisioningUpdates \
    DEVELOPMENT_TEAM="$team" CURRENT_PROJECT_VERSION="$build" CODE_SIGN_STYLE=Automatic archive
app="$archive/Products/Applications/Ondia.app"
check_app "$app"
codesign --verify --deep --strict "$app"
codesign --display --verbose=4 "$app" >"$work/Firma.txt" 2>&1
grep -Fxq "TeamIdentifier=$team" "$work/Firma.txt" || die "El equipo de la firma no coincide con el seleccionado."
echo "Archivo verificado en $archive"
organizer() {
    echo "4/4  Continúa en Organizer con Distribute App → App Store Connect → Upload."
    echo "Si Xcode ofrece crear la ficha, usa Ondia, español de España, $bundle y SKU ONDIA-IOS-001 si está libre."
    echo "No envíes la app a revisión de la App Store. Comprueba el procesamiento en la pestaña TestFlight."
    open -a Xcode "$archive"
}
if [[ "$mode" == guiado ]]; then
    echo "¿Ya existe la ficha de $bundle en App Store Connect?"
    echo "Escribe S para enviar ahora. Si es la primera vez o tienes dudas, pulsa Intro para usar el asistente de Apple."
    [[ -t 0 ]] || die "Indica --organizador para la primera ficha o --subir si ya existe."
    read -r answer || exit 1
    case "$answer" in
        s|S|si|sí|Sí|SI|SÍ) mode=--subir ;;
        *) mode=--organizador ;;
    esac
fi
if [[ "$mode" == --organizador ]]; then
    echo "El archivo está firmado. Queda pendiente el envío."
    organizer
    exit 0
fi
echo "4/4  Enviando a App Store Connect para TestFlight"
opts="$work/ExportOptions.plist"
cat > "$opts" <<PLIST
<?xml version="1.0" encoding="UTF-8"?>
<plist version="1.0"><dict>
  <key>method</key><string>app-store-connect</string>
  <key>destination</key><string>upload</string>
  <key>teamID</key><string>$team</string>
  <key>signingStyle</key><string>automatic</string>
  <key>uploadSymbols</key><true/>
  <key>manageAppVersionAndBuildNumber</key><true/>
</dict></plist>
PLIST
plutil -lint "$opts"
if ! xcodebuild -exportArchive -archivePath "$archive" -exportPath "$work/Distribucion" \
        -exportOptionsPlist "$opts" -allowProvisioningUpdates; then
    echo "Xcode no ha confirmado la subida. Comprueba antes si la compilación ya aparece en App Store Connect."
    echo "Si no existe la ficha o falta completar un paso de Apple, abre el archivo anterior en Xcode."
    exit 1
fi
echo "Xcode ha completado el envío. Espera al procesamiento de Apple en Ondia → TestFlight."
echo "El número de compilación puede haber sido ajustado por Xcode."
