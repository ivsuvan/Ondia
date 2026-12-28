#!/usr/bin/env bash
# Ejecutar con JDK 17+ y org.json. Transporte de texto falso, sin red ni credenciales.
set -euo pipefail
case "${1:-}" in
  /*) JAR="$1" ;;
  "") echo 'Uso: bash extras/test-writer/run.sh /ruta/json.jar' >&2; exit 2 ;;
  *) JAR="$PWD/$1" ;;
esac
test -s "$JAR"
cd "$(dirname "$0")"
SRC="$PWD/../../app/src/main/java/es/ivsu/ondia"
TEMP="$(mktemp -d)"
trap 'rm -rf -- "$TEMP"' EXIT
java -m jdk.compiler/com.sun.tools.javac.Main -encoding UTF-8 -proc:none -source 8 -target 8 -Xlint:-options -cp "$JAR" -d "$TEMP" *.java "$SRC"/{WriterDesk,WriterLibrary,WriterLyrics,WriterModel,TripSuggestion,Blocks,Soul}.java
java -ea -cp "$TEMP:$JAR" es.ivsu.ondia.Probe
