#!/usr/bin/env bash
# bash extras/test-storage/run.sh /ruta/a/json.jar
# Solo se sustituyen las API del SDK. Se recorren ficheros y enlaces reales.
set -euo pipefail
JAR="$(realpath "${1:?Falta la ruta al JAR de org.json}")"
cd "$(dirname "$0")"
SRC="$PWD/../../app/src/main/java/es/ivsu/ondia"
TEMP="$(mktemp -d)"
trap 'rm -rf -- "$TEMP"' EXIT
cat >"$TEMP/Context.java" <<'JAVA'
package android.content;
import android.content.pm.ApplicationInfo;
public abstract class Context {
    public abstract ApplicationInfo getApplicationInfo();
    public abstract java.io.File getDataDir();
}
JAVA
cat >"$TEMP/ApplicationInfo.java" <<'JAVA'
package android.content.pm;
public final class ApplicationInfo {
    public String sourceDir, nativeLibraryDir;
    public String[] splitSourceDirs;
}
JAVA
cat >"$TEMP/ErrnoException.java" <<'JAVA'
package android.system;
public class ErrnoException extends Exception {}
JAVA
cat >"$TEMP/Os.java" <<'JAVA'
package android.system;
public class Os {
    public final long st_blocks = 16;
    public static Os lstat(String file) throws ErrnoException {
        if (!file.endsWith("/sparse.part")) throw new ErrnoException();
        return new Os();
    }
}
JAVA
java -m jdk.compiler/com.sun.tools.javac.Main -encoding UTF-8 -proc:none -cp "$JAR" -d "$TEMP" \
    "$TEMP"/*.java ../test-preload/src/android/os/Looper.java StorageProbe.java "$SRC/StorageMeter.java"
cd "$TEMP"
java -ea -cp "$TEMP:$JAR" es.ivsu.ondia.StorageProbe
