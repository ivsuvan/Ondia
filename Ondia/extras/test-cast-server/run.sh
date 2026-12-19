#!/usr/bin/env bash
# JDK 17+ y org.json. Solo conexiones entre direcciones de loopback.
set -euo pipefail
JAR="$(realpath "${1:?Falta la ruta al JAR de org.json}")"
cd "$(dirname "$0")"
SRC="$PWD/../../app/src/main/java/es/ivsu/ondia"
TEMP="$(mktemp -d)"
trap 'rm -rf -- "$TEMP"' EXIT
cp ../../app/src/main/assets/demo/1.mp3 "$TEMP/demo.mp3"
cat >"$TEMP/MediaDataSource.java" <<'JAVA'
package android.media;
import java.io.*;
public abstract class MediaDataSource implements Closeable {
    public abstract long getSize() throws IOException;
    public abstract int readAt(long pos,byte[] b,int off,int len) throws IOException;
}
JAVA
cat >"$TEMP/Uri.java" <<'JAVA'
package android.net;
import java.net.URI;
public final class Uri {
    URI uri;
    public static Uri parse(String text){Uri result=new Uri();result.uri=URI.create(text);return result;}
    public String getScheme(){return uri.getScheme();}
    public String getLastPathSegment(){return uri.getPath().substring(uri.getPath().lastIndexOf('/')+1);}
    public String toString(){return uri.toString();}
}
JAVA
cat >"$TEMP/Context.java" <<'JAVA'
package android.content;
import android.net.Uri;
import android.content.res.AssetFileDescriptor;
import android.os.CancellationSignal;
import java.io.*;
public class Context {
    public Context getApplicationContext(){return this;}
    public Context getAssets(){return this;}
    public Context getContentResolver(){return this;}
    public File getFilesDir(){return new File(System.getProperty("user.dir"));}
    public AssetFileDescriptor openFd(String path){
        assert path.equals("demo/1.mp3");
        return new AssetFileDescriptor("demo.mp3");
    }
    public AssetFileDescriptor openAssetFileDescriptor(Uri uri,String mode,CancellationSignal signal){
        assert mode.equals("r") && uri.getScheme().equals("content");
        return new AssetFileDescriptor(uri.getLastPathSegment().equals("pipe")?"pipe":"music");
    }
}
JAVA
cat >"$TEMP/AssetFileDescriptor.java" <<'JAVA'
package android.content.res;
import java.io.*;
public class AssetFileDescriptor {
    File file;
    public AssetFileDescriptor(String name){file=new File(name);}
    public long getLength(){return file.getName().equals("pipe")?-1:file.length();}
    public InputStream createInputStream() throws IOException {return new FileInputStream(file);}
    public void close(){}
}
JAVA
echo 'package android.os; public class CancellationSignal {public void cancel(){}}' >"$TEMP/CancellationSignal.java"
echo 'package android.os; public class Process {public static final int THREAD_PRIORITY_BACKGROUND=10;public static void setThreadPriority(int n){}}' >"$TEMP/Process.java"
# Usar la validación real de las fuentes y del directorio de sesiones.
{
cat <<'JAVA'
package es.ivsu.ondia;
import android.content.Context;
import java.io.*;
import java.net.HttpURLConnection;
import java.nio.file.Files;
import java.security.*;
import java.nio.charset.StandardCharsets;
import org.json.JSONObject;
class KeyVault {
    KeyVault(Context c) {}
    void write(String name,String value){throw new AssertionError();}
    String read(String name){throw new AssertionError();}
}
class Catalog {
JAVA
sed -n '/^    static String hash(/,/^    }/p; /^    private static String clean(/,/^    }/p; /^    static int trackNumber(/,/^    }/p; /^    static String genre(/,/^    }/p' "$SRC/Catalog.java"
echo '}'
echo 'class TripFiles {'
sed -n '/^    private static final long FREE=/p; /^    static final class NoSpace /,/^    }/p; /^    static void space(/,/^    }/p; /^    static SubsonicReader.Source source(/,/^    }/p' "$SRC/TripFiles.java"
echo '}'
sed -n '/^final class TripVault {/,/^    File begin(/{ /^    File begin(/!p; }' "$SRC/TripVault.java"
echo '}'
} > "$TEMP/Helpers.java"
java -m jdk.compiler/com.sun.tools.javac.Main -encoding UTF-8 -proc:none -cp "$JAR" -d "$TEMP" \
    *.java "$TEMP"/*.java ../test-preload/src/android/os/Looper.java ../test-dj/TestSubsonicLibrary.java \
    "$SRC"/{CastAudio,CastRequest,CastServer,Net,SubsonicClient,SubsonicLibrary,SubsonicStream,StreamCache,ReplayCache}.java
cd "$TEMP"
java -ea -cp "$TEMP:$JAR" es.ivsu.ondia.TestSubsonicLibrary
java -ea -cp "$TEMP:$JAR" es.ivsu.ondia.TestCastServer
