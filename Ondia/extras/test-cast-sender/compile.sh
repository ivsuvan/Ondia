#!/bin/bash
set -euo pipefail
cd "$(dirname "$0")/../../.."
t=$(mktemp -d)
trap 'rm -rf "$t"' EXIT
java -m jdk.compiler/com.sun.tools.javac.Main -Xlint:-options -source 8 -target 8 -encoding UTF-8 -proc:none -bootclasspath "android-build/android-36/android.jar:android-build/android-16/core-lambda-stubs.jar" -d "$t" Ondia/app/src/main/java/es/ivsu/ondia/{CastSender,CastSession,CastWire}.java
echo 'OK javac 8 y Android 36'
