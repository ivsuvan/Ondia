#!/usr/bin/env bash
# Ejecutar únicamente en la JVM, nunca incluir las clases simuladas en la app.
# JDK 17 y org.json 20250517 (mismo JAR que en extras/test-dj).
# bash extras/test-preload/run.sh /ruta/a/json.jar
# Prueba parcial de los fallos de arranque y decodificación con voz de Android.
# bash extras/test-preload/run.sh /ruta/a/json.jar local startError,decodeError
# Motores simulados: local, piper, kokoro, openai, direct, magnific, omni, studio y eleven.
set -euo pipefail
if [[ "${1:-}" == *.jar ]]; then
    JSON_JAR="$1"
    shift
fi

TEST="$(cd "$(dirname "$0")" && pwd)"
ROOT="$(cd "$TEST/../.." && pwd)"
SRC="$ROOT/app/src/main/java/es/ivsu/ondia"
JSON_JAR="${JSON_JAR:-}"
ECJ_JAR="${ECJ_JAR:-}"
if ! [[ -f "$SRC/RadioDJ.java" && -f "$SRC/Booth.java" ]]; then
    echo "Coloca la carpeta de pruebas dentro de extras del proyecto." >&2
    exit 2
fi
if ! [[ -r "$JSON_JAR" ]]; then
    echo "Indica la ruta al JAR de org.json como primer argumento o en JSON_JAR." >&2
    exit 2
fi

OUT="$(mktemp -d)"
trap 'rm -rf "$OUT"' EXIT
sources=("$SRC/OndiaEngine.java" "$SRC/RadioDJ.java" "$SRC/Booth.java" "$SRC/Soul.java" "$SRC/SessionGain.java" "$SRC/RadioMix.java")
while IFS= read -r -d '' path; do
    sources+=("$path")
done < <(find "$TEST/src" -name '*.java' -print0)
if command -v javac >/dev/null 2>&1; then
    compiler=(javac --release 8)
elif [[ -r "$ECJ_JAR" ]]; then
    compiler=(java -jar "$ECJ_JAR" -8 -warn:none)
elif java -m jdk.compiler/com.sun.tools.javac.Main -version >/dev/null 2>&1; then
    compiler=(java -m jdk.compiler/com.sun.tools.javac.Main -source 8 -target 8 -Xlint:-options)
else
    echo "Se necesita javac de JDK 17 o la ruta del compilador en ECJ_JAR." >&2
    exit 2
fi
"${compiler[@]}" -proc:none -encoding UTF-8 -cp "$JSON_JAR" -d "$OUT" "${sources[@]}"
if [[ "${1:-}" != --tape && "${1:-}" != --external ]]; then java -ea -cp "$OUT:$JSON_JAR" es.ivsu.ondia.Probe "$@"; fi
if [[ "$#" == 0 || "${1:-}" == --tape ]]; then java -ea -cp "$OUT:$JSON_JAR" es.ivsu.ondia.TapeProbe; fi
if [[ "$#" == 0 || "${1:-}" == --external ]]; then java -ea -cp "$OUT:$JSON_JAR" es.ivsu.ondia.ExternalProbe; fi
