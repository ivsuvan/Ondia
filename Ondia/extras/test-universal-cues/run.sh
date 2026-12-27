#!/usr/bin/env bash
# Desde Ondia: bash extras/test-universal-cues/run.sh /ruta/json.jar
set -euo pipefail
TEST="$(cd "$(dirname "$0")" && pwd)"
APP="$TEST/../../app/src/main/java/es/ivsu/ondia"
MEDIA="$TEST/../test-universal/src/android/media"
OS="$TEST/../test-preload/src/android/os"
JSON_JAR="${1:-${JSON_JAR:-}}"
if ! [[ -r "$JSON_JAR" ]]; then
    echo "Indica el JAR de org.json como primer argumento o en JSON_JAR." >&2
    exit 2
fi
OUT="$(mktemp -d)"
trap 'rm -rf "$OUT"' EXIT
if command -v javac >/dev/null 2>&1; then
    compiler=(javac --release 8)
else
    compiler=(java -m jdk.compiler/com.sun.tools.javac.Main -source 8 -target 8 -Xlint:-options)
fi
"${compiler[@]}" -proc:none -encoding UTF-8 -cp "$JSON_JAR" -d "$OUT" \
    "$TEST/"*.java "$OS"/{Handler,Looper,SystemClock}.java \
    "$MEDIA"/{MediaMetadata,MediaDescription,session/MediaSession}.java \
    "$APP"/{UniversalCues,UniversalTrack,LyricCue,LrcLookup,LrcHttp,LrcTtml}.java
java -ea -cp "$OUT:$JSON_JAR" es.ivsu.ondia.CueProbe
