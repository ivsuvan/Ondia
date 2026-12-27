#!/usr/bin/env bash
# JDK 17 y org.json. Todo el estado del dispositivo simulado vive en un directorio temporal.
set -euo pipefail
umask 077
jar=$(realpath "${1:?Indica la ruta de json.jar}")
if [[ -n "${ONDIA_INTEROP:-}" ]]; then ONDIA_INTEROP=$(realpath "$ONDIA_INTEROP"); fi
if [[ -n "${3:-}" ]]; then iosFixture=$(realpath "$3"); fi
if [[ -n "${4:-}" ]]; then macFixture=$(realpath "$4"); fi
cd "$(dirname "$0")"
src="$PWD/../../app/src/main/java/es/ivsu/ondia"
work=$(mktemp -d)
trap 'rm -rf -- "$work"' EXIT
# Probar el almacén real sustituyendo AndroidKeyStore por claves de prueba.
sed -e '/^import android.security/d' -e '/^    private static final class AndroidKeys /,/^    }/d' \
    -e 's/new AndroidKeys()/((RadioService)c).fakeKeys/' "$src/KeyVault.java" > "$work/KeyVault.java"
sed -e '/^import android/d' -e '/^    static HttpURLConnection connect(/,/^    }/d' \
    -e '/^    static byte\[\] getBytes(/,$d' "$src/Net.java" > "$work/Net.java"
cat >> "$work/Net.java" <<'JAVA'
    static byte[] getBytes(String url,String code,String path,int limit){throw new AssertionError();}
}
JAVA
{
    echo 'package es.ivsu.ondia; import java.security.*; import java.nio.charset.StandardCharsets;'
    echo 'class Catalog {'
    sed -n '/^    static String hash(/,/^    }/p' "$src/Catalog.java"
    echo 'static String genre(String s){return s;} static int trackNumber(String s,boolean b){return 0;}}'
    echo 'class TripVault {'
    sed -n '/^    static boolean valid(/,/^    }/p' "$src/TripVault.java"
    echo '}'
} > "$work/Extract.java"
exchange=()
if [[ -n "${ONDIA_INTEROP:-}" ]]; then exchange+=(../../../tools/interop/Exchange.java); fi
java -m jdk.compiler/com.sun.tools.javac.Main -encoding UTF-8 -proc:none -cp "$jar" -d "$work" \
    "$work"/*.java *.java "${exchange[@]}" "$src"/{BackupPlan,BackupCodec,SubsonicClient,StudioVoice,CollectionStore,DJKeys,Soul}.java
java -ea -cp "$work:$jar" es.ivsu.ondia.Probe "$work" "${2:-}"
java -ea -cp "$work:$jar" es.ivsu.ondia.PortableProbe "$work" "${iosFixture:-fixture-ios.json}" "${macFixture:-fixture-mac.json}"
if [[ -n "${ONDIA_INTEROP:-}" ]]; then
    java -ea -cp "$work:$jar" es.ivsu.ondia.Exchange "$work" "$ONDIA_INTEROP"
fi
