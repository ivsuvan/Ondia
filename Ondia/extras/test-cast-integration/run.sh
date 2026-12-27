#!/usr/bin/env bash
# Uso: bash extras/test-cast-integration/run.sh [ruta/a/json.jar] [ruta/a/jump3r.jar]
# JDK 17+, ffmpeg y org.json. No consulta dispositivos ni servicios externos.
set -euo pipefail
if [[ $# -gt 0 ]]; then JAR="$(realpath "$1")"; fi
if [[ $# -gt 1 ]]; then JUMP="$(realpath "$2")"; fi
cd "$(dirname "$0")"
JAR="${JAR:-$PWD/../../../android-build/json.jar}"
test -f "$JAR" || { echo 'Indica la ruta a json.jar como primer argumento.' >&2; exit 2; }
command -v ffmpeg >/dev/null || { echo 'Se necesita FFmpeg en PATH.' >&2; exit 2; }
SRC="$PWD/../../app/src/main/java/es/ivsu/ondia"
TEMP="$(mktemp -d)"
trap 'rm -rf -- "$TEMP"' EXIT
cp ../../app/src/main/assets/demo/{1.mp3,2.mp3,tracks.json} "$TEMP"
mv "$TEMP/1.mp3" "$TEMP/demo.mp3"
# Voz local y voz MP3 en pistas finitas, independientes de la emisión.
cp ../../app/src/main/assets/voces/alex.wav "$TEMP/voice.wav"
ffmpeg -nostdin -v error -i "$TEMP/voice.wav" -ac 1 -ar 44100 -b:a 128k "$TEMP/voice.mp3"
# Generar una muestra finita de una emisión para comprobar el transporte.
# El mezclador de Android se prueba aparte.
ffmpeg -nostdin -v error -i "$TEMP/demo.mp3" -i "$TEMP/2.mp3" -i ../../app/src/main/assets/voces/alex.wav \
    -filter_complex '[0:a]atrim=duration=5[a];[1:a]atrim=duration=5[b];[a][b]acrossfade=d=2[c];[2:a]adelay=1500:all=1[voz];[c][voz]amix=inputs=2:duration=first' \
    -c:a aac -ac 2 -ar 44100 -b:a 160k -f adts "$TEMP/radio.aac"
ENTRY=CastIntegration
OPTIONAL=()
if [[ -n "${JUMP:-}" ]]; then
    # En el segundo ensayo FFmpeg solo sustituye al decodificador de Android.
    # La suma de audio y la codificación usan las clases de la app.
    for song in demo 2; do
        ffmpeg -nostdin -v error -ss 5 -t 9 -i "$TEMP/$song.mp3" -ac 2 -ar 44100 -f f32le "$TEMP/$song.pcm"
    done
    ffmpeg -nostdin -v error -i ../../app/src/main/assets/voces/alex.wav \
        -af 'adelay=1500:all=1,apad=whole_dur=9' -ac 2 -ar 44100 -f f32le "$TEMP/voice.pcm"
    ENTRY=TestRadio
    OPTIONAL=(TestRadio.java "$SRC"/{OndiaEngine,AirMixer,AirMp3,AirPcm}.java)
    JAR="$JAR:$JUMP"
fi

# Los mismos dobles de Context, Uri, AssetFileDescriptor y MediaDataSource
# que la prueba HTTP, sin ejecutar su compilación ni modificar sus ficheros.
sed -n '/^cat >.*MediaDataSource.java/,/^} > .*Helpers.java/p' ../test-cast-server/run.sh > "$TEMP/stubs.sh"
source "$TEMP/stubs.sh"
test -s "$TEMP/Helpers.java"

java -m jdk.compiler/com.sun.tools.javac.Main -encoding UTF-8 -proc:none -cp "$JAR" -d "$TEMP" \
    CastIntegration.java "${OPTIONAL[@]}" "$TEMP"/*.java ../test-preload/src/android/os/Looper.java \
    ../test-cast-server/TestCastServer.java \
    "$SRC"/{CastSession,CastWire,CastAudio,CastRequest,CastServer,Net,SubsonicLibrary,SubsonicClient,SubsonicStream,StreamCache,ReplayCache}.java
cd "$TEMP"
keytool -genkeypair -alias receptor -keyalg RSA -keysize 2048 -validity 1 \
    -dname 'CN=Ondia loopback' -keystore receiver.p12 -storetype PKCS12 -storepass prueba-local >/dev/null 2>&1
deadline=()
if command -v timeout >/dev/null; then deadline=(timeout 45s); fi
"${deadline[@]}" java -ea -cp "$TEMP:$JAR" es.ivsu.ondia."$ENTRY"
