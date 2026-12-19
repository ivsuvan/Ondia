#!/usr/bin/env bash
set -eu
: "$ANDROID_JAR"
src="$(cd "$(dirname "$0")" && pwd)"
classes="$(mktemp -d)"
trap 'rm -rf -- "$classes"' EXIT
java -m jdk.compiler/com.sun.tools.javac.Main -proc:none -cp "$ANDROID_JAR" \
  -d "$classes" "$src"/../../app/src/main/java/es/ivsu/ondia/Omni*.java "$src/TestOmni.java" "$src/TestSlice.java"
java -cp "$classes:$ANDROID_JAR" es.ivsu.ondia.TestOmni "$@"

java -cp "$classes" es.ivsu.ondia.TestSlice "$src"/../../app/src/main/assets/voces/*.wav
