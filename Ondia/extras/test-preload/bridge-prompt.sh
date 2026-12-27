#!/usr/bin/env bash
# bash extras/test-preload/bridge-prompt.sh /ruta/org.json.jar /ruta/nv-websocket-client.jar
set -euo pipefail
testdir="$(cd "$(dirname "$0")" && pwd)"
src="$testdir/../../app/src/main/java/es/ivsu/ondia"
tmp="$(mktemp -d)"
trap 'rm -rf "$tmp"' EXIT
cp="${1:?Indica el JAR de org.json}:${2:?Indica el JAR de nv-websocket-client}"
java -m jdk.compiler/com.sun.tools.javac.Main -encoding UTF-8 -proc:none -cp "$cp" -d "$tmp" \
    "$src/DirectVoice.java" "$src/Soul.java" "$testdir/BridgePrompt.java" "$testdir/../test-dj/TestDirectVoice.java"
for main in BridgePrompt TestDirectVoice; do java -ea -cp "$tmp:$cp" "es.ivsu.ondia.$main"; done
python3 -B "$testdir/bridge_prompt.py"
