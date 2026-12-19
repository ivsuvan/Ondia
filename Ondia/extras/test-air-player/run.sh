#!/usr/bin/env bash
# Desde la raíz de Android: bash extras/test-air-player/run.sh (JDK 17+).
set -euo pipefail
if [[ $# -gt 0 ]]; then set -- "$(realpath "$1")"; fi
cd "$(dirname "$0")"
work="$(mktemp -d)"
trap 'rm -rf -- "$work"' EXIT
src=../../app/src/main/java/es/ivsu/ondia
stubs=../test-preload/src/android

# Dobles pequeños de APIs de distintos paquetes, solo en el directorio temporal.
cat > "$work/Uri.java" <<'JAVA'
package android.net;
public record Uri(String value) {
    public static Uri parse(String value){return new Uri(value);}
    @Override public String toString(){return value;}
}
JAVA
cat > "$work/ParcelFileDescriptor.java" <<'JAVA'
package android.os;
import java.io.FileDescriptor;
import java.io.IOException;
import java.util.concurrent.ConcurrentHashMap;

public final class ParcelFileDescriptor {
    private final FileDescriptor copy=new FileDescriptor();
    public static final ConcurrentHashMap<FileDescriptor,FileDescriptor> copies=new ConcurrentHashMap<>();
    public static ParcelFileDescriptor dup(FileDescriptor fd) throws IOException {
        ParcelFileDescriptor p=new ParcelFileDescriptor();
        copies.put(p.copy,fd);
        return p;
    }
    public FileDescriptor getFileDescriptor(){return copy;}
    public void close() throws IOException {copies.remove(copy);}
}
JAVA
cat > "$work/AudioFormat.java" <<'JAVA'
package android.media;
public class AudioFormat {
    public static final int ENCODING_DEFAULT=1, ENCODING_PCM_8BIT=3, ENCODING_PCM_16BIT=2, ENCODING_PCM_FLOAT=4,
        ENCODING_PCM_24BIT_PACKED=21, ENCODING_PCM_32BIT=22;
}
JAVA
cat > "$work/PlaybackParams.java" <<'JAVA'
package android.media;
public class PlaybackParams {
    private float speed=1;
    public PlaybackParams setSpeed(float value){speed=value;return this;}
    public float getSpeed(){return speed;}
}
JAVA
cat > "$work/MediaFormat.java" <<'JAVA'
package android.media;
import java.util.HashMap;

public class MediaFormat {
    public static final String KEY_MIME="mime", KEY_DURATION="durationUs",
            KEY_CHANNEL_COUNT="channel-count", KEY_SAMPLE_RATE="sample-rate", KEY_PCM_ENCODING="pcm-encoding";
    private final HashMap<String,Object> fields=new HashMap<>();
    public static MediaFormat createAudioFormat(String mime,int sr,int channels){
        MediaFormat f=new MediaFormat();
        f.fields.put(KEY_MIME,mime);
        f.setInteger(KEY_SAMPLE_RATE,sr);
        f.setInteger(KEY_CHANNEL_COUNT,channels);
        return f;
    }
    public void setInteger(String key,int v){fields.put(key,v);}
    public void setLong(String key,long v){fields.put(key,v);}
    public boolean containsKey(String key){return fields.containsKey(key);}
    public String getString(String key){return (String)fields.get(key);}
    public int getInteger(String key){return (Integer)fields.get(key);}
    public int getInteger(String key,int def){return containsKey(key)?getInteger(key):def;}
    public long getLong(String key){return (Long)fields.get(key);}
}
JAVA

# Para comparar una versión anterior se puede pasar su AirPlayer.java.
player="${1:-$src/AirPlayer.java}"
java -m jdk.compiler/com.sun.tools.javac.Main -encoding UTF-8 -proc:none -d "$work" \
    "$player" "$src"/{OndiaEngine,AirPcm,AirMixer,SessionGain,RadioMix}.java \
    "$stubs"/{os/Looper,os/Handler,content/Context,media/AudioAttributes,media/MediaDataSource,media/audiofx/LoudnessEnhancer}.java \
    "$work"/*.java *.java
java -ea -cp "$work" es.ivsu.ondia.TestAirPlayer
