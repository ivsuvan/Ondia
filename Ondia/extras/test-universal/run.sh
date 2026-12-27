#!/usr/bin/env bash
# Desde Ondia: bash extras/test-universal/run.sh /ruta/a/json.jar
# JDK 17+ y org.json 20250517. Sin emulador, red ni claves de proveedores.
set -euo pipefail

TEST="$(cd "$(dirname "$0")" && pwd)"
APP="$TEST/../../app/src/main/java/es/ivsu/ondia"
PRELOAD="$TEST/../test-preload/src"
JSON_JAR="${1:-${JSON_JAR:-}}"
if ! [[ -r "$JSON_JAR" ]]; then
    echo "Indica el JAR de org.json como primer argumento o en JSON_JAR." >&2
    exit 2
fi
OUT="$(mktemp -d)"
trap 'rm -rf "$OUT"' EXIT

# Las pruebas de precarga ya simulan los motores de voz, el reproductor y el reloj.
# Aquí se añade el contexto con servicios del sistema y la sesión de la otra app.
sources=("$APP"/{UniversalDJ,UniversalClock,UniversalTrack,RadioDJ,Booth,Soul,SessionGain,RadioMix,OndiaEngine}.java)
while IFS= read -r -d '' path; do
    sources+=("$path")
done < <(find "$PRELOAD" -name '*.java' ! -name '*Probe.java' ! -name Context.java -print0
          find "$TEST/src" -name '*.java' -print0)

if command -v javac >/dev/null 2>&1; then
    compiler=(javac --release 8)
else
    compiler=(java -m jdk.compiler/com.sun.tools.javac.Main -source 8 -target 8 -Xlint:-options)
fi
"${compiler[@]}" -proc:none -encoding UTF-8 -cp "$JSON_JAR" -d "$OUT" "${sources[@]}"
java -ea -cp "$OUT:$JSON_JAR" es.ivsu.ondia.UniversalProbe
