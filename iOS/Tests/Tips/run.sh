#!/usr/bin/env bash
set -euo pipefail
here="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
# Solo para Linux. Las simulaciones de StoreKit y Combine nunca forman parte de la app.
ios="$(cd "$here/../.." && pwd)"
swiftc="${SWIFTC:-swiftc}"
out="$(mktemp -d)"
trap 'rm -rf "$out"' EXIT
flags=(-swift-version "${SWIFT_MODE:-5}" -warnings-as-errors -module-cache-path "$out/cache" -I "$out")
for mod in Combine StoreKit; do
    if [[ ! -s "$out/lib$mod.so" || ! -s "$out/$mod.swiftmodule" || "$here/$mod.swift" -nt "$out/lib$mod.so" ]]; then
        "$swiftc" "${flags[@]}" -emit-module -emit-library -module-name "$mod" -emit-module-path "$out/$mod.swiftmodule" "$here/$mod.swift" -o "$out/lib$mod.so"
    fi
done
files=("$ios/App/TipStore.swift")
"$swiftc" "${flags[@]}" -L "$out" -lCombine -lStoreKit -Xlinker -rpath -Xlinker "$out" "${files[@]}" "$here/AdapterTests.swift" -o "$out/adapter-tests"
mkdir -p "$out/preferences"
HOME="$out" XDG_CONFIG_HOME="$out/preferences" timeout 15 "$out/adapter-tests" "$ios/Tests/Propinas.storekit"
