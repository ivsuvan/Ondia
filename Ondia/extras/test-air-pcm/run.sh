#!/usr/bin/env bash
# Desde la raíz de Android, ejecuta bash extras/test-air-pcm/run.sh con JDK 17.
set -euo pipefail
cd "$(dirname "$0")"
temp="$(mktemp -d)"
trap 'rm -rf -- "$temp"' EXIT
java -m jdk.compiler/com.sun.tools.javac.Main -encoding UTF-8 -proc:none -d "$temp" \
    ../../app/src/main/java/es/ivsu/ondia/{OndiaEngine,AirPcm}.java TestAirPcm.java
java -ea -cp "$temp" es.ivsu.ondia.TestAirPcm
