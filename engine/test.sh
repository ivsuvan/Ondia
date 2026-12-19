#!/usr/bin/env bash
# Comprueba la ABI nativa con la JVM local y la variante WebAssembly con Node.
set -euo pipefail
cd "$(dirname "$0")"
export CARGO_TARGET_DIR="$PWD/target"
cargo test --locked --release
cargo build --locked --release --lib
bash build-mac.sh
node --test ../Mac/test/{rust-engine,beats,analyze}.test.cjs
temp=$(mktemp -d)
trap 'rm -rf -- "$temp"' EXIT
java -m jdk.compiler/com.sun.tools.javac.Main -encoding UTF-8 -proc:none -d "$temp" \
    ../Ondia/app/src/main/java/es/ivsu/ondia/OndiaEngine.java tests/NativeSmoke.java
export JAVA_TOOL_OPTIONS="${JAVA_TOOL_OPTIONS:-} -Djava.library.path=$CARGO_TARGET_DIR/release -Xcheck:jni"
java -ea -cp "$temp" es.ivsu.ondia.NativeSmoke
bash ../Ondia/extras/test-air-pcm/run.sh
bash ../Ondia/extras/test-air-player/run.sh
if [[ -n "${1:-}" ]];then
    python3 ../Ondia/extras/test-mix/run.py "$1"
    python3 ../Ondia/extras/test-vinyl/run.py "$1"
fi
