#!/bin/bash
# SPDX-License-Identifier: GPL-3.0-only
# Ejecutar desde Finder o con bash. Usa la cuenta de Xcode en este Mac.
set -euo pipefail
umask 077
cd "$(dirname "$0")/iOS"
if [[ "$(uname -s)" != Darwin ]]; then
    echo "La compilación de iOS se ejecuta en macOS con Xcode 26.2 o posterior."
    exit 1
fi
if [[ -z "${DEVELOPER_DIR:-}" && -d /Applications/Xcode.app/Contents/Developer &&
      ! -x "$(xcode-select -p 2>/dev/null || true)/usr/bin/xcodebuild" ]]; then
    export DEVELOPER_DIR=/Applications/Xcode.app/Contents/Developer
fi
mkdir -p .build
work="$(mktemp -d "$PWD/.build/TestFlight.XXXXXXXX")"
log="$work/Proceso.log"
echo "Ondia para iPhone y iPad · El registro local quedará en $log"
if bash Tools/testflight.sh "$work" "$@" 2>&1 | tee "$log"; then
    exit 0
else
    echo "El proceso no se ha completado. Revisa el primer error en $log."
    echo "Si el error se produjo durante el envío, comprueba TestFlight antes de repetirlo."
    exit 1
fi
