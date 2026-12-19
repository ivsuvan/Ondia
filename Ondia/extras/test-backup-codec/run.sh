#!/usr/bin/env bash
# JDK 17+ y Node.js 20+. Todo el contenido de prueba es sintético.
set -euo pipefail
umask 077
cd "$(dirname "$0")"
work="$(mktemp -d)"
trap 'rm -rf -- "$work"' EXIT
java -m jdk.compiler/com.sun.tools.javac.Main -encoding UTF-8 -proc:none -d "$work" \
    ../../app/src/main/java/es/ivsu/ondia/BackupCodec.java BackupProbe.java
node backup-test.cjs "$work" init
java -ea -cp "$work" es.ivsu.ondia.BackupProbe "$work"
node backup-test.cjs "$work" verify
