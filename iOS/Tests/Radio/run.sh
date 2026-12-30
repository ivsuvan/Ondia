#!/usr/bin/env bash
# Swift en Linux. Ejecuta el modelo real de Radio en un perfil temporal.
set -euo pipefail
cd "$(dirname "$0")/../.."
work="$(mktemp -d)"
work="$(cd "$work" && pwd -P)"
trap 'rm -rf "$work"' EXIT
# Sustituir solo las API de Apple. El almacenamiento JSON y sus escrituras asíncronas son reales.
sed '/^import Combine$/d' App/Radio.swift > "$work/Radio.swift"
{ echo 'import Foundation'; sed -n '/^enum Store/,$p' App/Storage.swift; } > "$work/Store.swift"
swiftc -swift-version 5 Core/{Programming,Host,AIProviders,IAAccess,OAuthLogin,Models,HistoryExchange}.swift Core/Source*.swift App/Sources.swift \
    Tests/Radio/{Mocks,Behavior}.swift "$work/Radio.swift" "$work/Store.swift" -o "$work/check"
cd "$work"
export HOME="$work" XDG_DATA_HOME="$work/data" XDG_CACHE_HOME="$work/cache" TMPDIR="$work/tmp"
mkdir data cache tmp
touch 1.mp3 2.mp3 3.mp3
./check
