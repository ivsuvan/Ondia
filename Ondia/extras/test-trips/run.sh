#!/usr/bin/env bash
# Ejecutar con JDK 17+ y org.json. Todo el estado se crea en una carpeta temporal.
set -euo pipefail
case "${1:-}" in
  /*) JAR="$1" ;;
  "") echo 'Uso: bash extras/test-trips/run.sh /ruta/json.jar' >&2; exit 2 ;;
  *) JAR="$PWD/$1" ;;
esac
test -s "$JAR"
cd "$(dirname "$0")"
SRC="$PWD/../../app/src/main/java/es/ivsu/ondia"
TEMP="$(mktemp -d)"
trap 'rm -rf -- "$TEMP"' EXIT
# Sustituimos el transporte y usamos la validación real de las pistas restauradas.
cat doubles.txt > "$TEMP/Doubles.java"
sed -n '/^    private static File checked(/,/^    }/p; /^    static JSONObject restore(/,/^    }/p' "$SRC/TripFiles.java" >> "$TEMP/Doubles.java"
echo '}' >> "$TEMP/Doubles.java"
java -m jdk.compiler/com.sun.tools.javac.Main -encoding UTF-8 -proc:none -cp "$JAR" -d "$TEMP" *.java "$TEMP/Doubles.java" "$SRC"/{TripPlan,TripVault,TripDesk,TripSuggestion,Blocks}.java
cd "$TEMP"
java -ea -cp "$TEMP:$JAR" es.ivsu.ondia.Probe
