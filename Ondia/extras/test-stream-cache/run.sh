#!/usr/bin/env bash
# JDK 17+ y org.json. Todo el audio y ambas cuentas son de prueba.
# bash extras/test-stream-cache/run.sh /ruta/json.jar
set -euo pipefail
JSON_JAR="$(realpath "${1:?Falta la ruta al JAR de org.json}")"
cd "$(dirname "$0")"
SRC="$PWD/../../app/src/main/java/es/ivsu/ondia"
TEMP="$(mktemp -d)"
trap 'rm -rf -- "$TEMP"' EXIT
cat >"$TEMP/MediaDataSource.java" <<'JAVA'
package android.media;
import java.io.*;
public abstract class MediaDataSource implements Closeable {
    public abstract long getSize() throws IOException;
    public abstract int readAt(long pos,byte[] b,int off,int len) throws IOException;
}
JAVA
cat >"$TEMP/Process.java" <<'JAVA'
package android.os;
public class Process {
    public static final int THREAD_PRIORITY_BACKGROUND = 10;
    public static void setThreadPriority(int unused) {}
}
JAVA
echo 'package android.content; public class Context {}' > "$TEMP/Context.java"
# Compilar los métodos reales de validación sin cargar las API multimedia de Android.
{
cat <<'JAVA'
package es.ivsu.ondia;
import android.content.Context;
import org.json.JSONObject;
import java.io.*;
import java.net.HttpURLConnection;
import java.security.*;
import java.nio.charset.StandardCharsets;
class KeyVault {
    KeyVault(Context c) {}
    void write(String name, String value) { throw new AssertionError(); }
    String read(String name) { throw new AssertionError(); }
}
class Catalog {
JAVA
sed -n '/^    static String hash(/,/^    }/p' "$SRC/Catalog.java"
echo '}'
echo 'class TripFiles {'
sed -n '/^    private static final long FREE=/p; /^    static final class NoSpace /,/^    }/p; /^    static void space(/,/^    }/p; /^    static SubsonicReader.Source source(/,/^    }/p' "$SRC/TripFiles.java"
echo '}'
} > "$TEMP/Helpers.java"
java -m jdk.compiler/com.sun.tools.javac.Main -encoding UTF-8 -proc:none -cp "$JSON_JAR" -d "$TEMP" \
    *.java "$TEMP"/*.java ../test-preload/src/android/os/Looper.java \
    ../test-dj/TestSubsonic{Client,Stream}.java \
    "$SRC"/{Net,SubsonicClient,SubsonicStream,StreamCache,ReplayCache}.java
cd "$TEMP"
java -ea -cp "$TEMP:$JSON_JAR" es.ivsu.ondia.TestSubsonicClient
java -ea -cp "$TEMP:$JSON_JAR" es.ivsu.ondia.TestSubsonicStream
java -ea -cp "$TEMP:$JSON_JAR" es.ivsu.ondia.CacheProbe
