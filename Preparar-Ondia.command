#!/bin/bash
set -euo pipefail
cd "$(dirname "$0")/iOS"
mkdir -p .build
echo "Ondia • iPhone y iPad"
echo "Se comprobarán la app, las copias y el proyecto para CarPlay. No se subirá nada."
if bash Tools/check-mac.sh 2>&1 | tee .build/Comprobacion.log; then
    open -a Xcode Ondia.xcodeproj
else
    echo "No se ha podido completar la compilación. Consulta el primer error en el registro."
    open -a TextEdit .build/Comprobacion.log
    exit 1
fi
