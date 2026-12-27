package es.ivsu.ondia;

import android.content.Context;
import android.content.res.AssetFileDescriptor;
import android.media.MediaDataSource;
import android.net.Uri;
import android.os.CancellationSignal;

import org.json.JSONObject;
import java.io.*;
import java.net.URI;
import java.util.Locale;

/** Resuelve exclusivamente la pista elegida por RadioService. Ningún valor de
 * la petición HTTP interviene en la selección de fichero, cuenta o servidor. */
final class CastAudio {
    private interface Source {
        MediaDataSource open(CancellationSignal cancel) throws IOException;
    }
    private final Source source;
    private final JSONObject subsonic;
    final String hint;
    final boolean network;

    /** La locución ya está validada y decodificada por RadioDJ. Se conserva
     * el archivo original, sin copiarlo en disco ni pasarlo por el mezclador.
     * Cada GET abre su propio cursor para aceptar rangos simultáneos. */
    CastAudio(byte[] voice) throws IOException {
        if (voice == null || voice.length == 0) throw new IOException();
        subsonic = null;
        network = false;
        hint = null;
        source = cancel -> new Sequential(new ByteArrayInputStream(voice), voice.length);
    }

    CastAudio(Context app, JSONObject song, StreamCache cache, SubsonicClient sub,
              String address, String token) throws IOException {
        String type = song.optString("src");
        subsonic = "subsonic".equals(type) ? song : null;
        network = "subsonic".equals(type) || "remote".equals(type);
        if (network) {
            if (cache == null) throw new IOException();
            TripFiles.source(song, address, token, sub); // valida cuenta, ámbito y ruta
            source = cancel -> cache.source(song, sub, address, token);
            hint = null;
        } else if ("demo".equals(type)) {
            String id = song.optString("id");
            if (!id.matches("d[123]")) throw new IOException();
            source = cancel -> stream(app.getAssets().openFd("demo/" + id.substring(1) + ".mp3"));
            hint = "audio/mpeg";
        } else if ("local".equals(type)) {
            Uri uri = Uri.parse(song.optString("uri"));
            if ("content".equals(uri.getScheme())) {
                source = cancel -> stream(app.getContentResolver().openAssetFileDescriptor(uri, "r", cancel));
                hint = extension(uri.getLastPathSegment());
            } else if ("file".equals(uri.getScheme())) {
                String name = song.optString("tripAudio");
                long size = song.optLong("audioBytes");
                if (!name.matches("m[0-9]{1,10}\\.audio") || size <= 0) throw new IOException();
                source = cancel -> offline(app, uri, name, size);
                hint = null;
            } else throw new IOException();
        } else throw new IOException();
    }

    MediaDataSource open(CancellationSignal cancel) throws IOException {
        return source.open(cancel);
    }

    /** Nextcloud puede enviar el fichero raw en bloques sin Content-Length.
     * Priorizar la medida del lector. Si falta, el catálogo solo es aplicable
     * al formato original, nunca a una conversión hecha por el servidor. */
    long probeSize(MediaDataSource input, String type) throws IOException {
        long size = input.getSize();
        if (size >= 0 || subsonic == null) return size;
        long raw = subsonic.optLong("size", -1);
        String original = extension("." + subsonic.optString("suffix"));
        if (original == null) original = subsonic.optString("contentType").split(";", 2)[0].trim();
        boolean sameFormat = type.equalsIgnoreCase(original)
                && subsonic.optString("transcodedContentType").isEmpty()
                && subsonic.optString("transcodedSuffix").isEmpty();

        // En catálogos anteriores faltan los datos de formato. Aprovechar la
        // lectura anticipada del mismo SubsonicReader sin otra conexión ni
        // esperar a que termine una descarga grande para arrancar el receptor.
        long until = System.nanoTime() + 350_000_000L;
        long pos = 0;
        byte[] block = new byte[64 * 1024];
        long limit = sameFormat && raw > 1024 * 1024 ? 256 * 1024 : 4 * 1024 * 1024;
        while (pos < limit && System.nanoTime() - until < 0) {
            if (Thread.currentThread().isInterrupted()) throw new InterruptedIOException();
            int n = input.readAt(pos, block, 0, block.length);
            if (n < 0) return input.getSize();
            if (n == 0) break;
            pos += n;
            size = input.getSize();
            if (size >= 0) return size;
        }
        return sameFormat && raw > pos ? raw : -1;
    }

    private static MediaDataSource offline(Context app, Uri uri, String name, long size) throws IOException {
        File file;
        try { file = new File(URI.create(uri.toString())); }
        catch (IllegalArgumentException invalid) { throw new IOException(); }
        File parent = file.getParentFile();
        if (parent == null || !TripVault.valid(parent.getName())) throw new IOException();
        File root = new File(app.getFilesDir(), "viajes");
        File folder = new TripVault(root).folder(parent.getName(), false);
        File checked = new File(folder, name);
        if (!file.equals(checked) || !checked.getCanonicalFile().equals(new File(folder.getCanonicalFile(), name))
                || !checked.isFile() || checked.length() != size) throw new IOException();
        return new Sequential(new FileInputStream(checked), size);
    }

    private static MediaDataSource stream(AssetFileDescriptor fd) throws IOException {
        if (fd == null) throw new IOException();
        try {
            long size = fd.getLength();
            // Respeta el desplazamiento de los recursos dentro del APK y los
            // límites de los documentos compartidos. El flujo es dueño del fd.
            return new Sequential(fd.createInputStream(), size);
        } catch (IOException | RuntimeException error) {
            fd.close();
            throw error;
        }
    }

    /** Cada petición tiene su propio flujo y consume un único rango. Admite
     * también documentos SAF entregados por tubería, sin acceso aleatorio. */
    private static final class Sequential extends MediaDataSource {
        private final InputStream input;
        private final long size;
        private long cursor;
        Sequential(InputStream input, long size) { this.input = input; this.size = size; }
        @Override public long getSize() { return size; }
        @Override public int readAt(long pos, byte[] data, int offset, int length) throws IOException {
            if (pos < cursor) throw new IOException();
            if (size >= 0 && pos >= size) return -1;
            while (cursor < pos) {
                long n = input.skip(pos - cursor);
                if (n <= 0) {
                    int read = input.read(data, offset, (int)Math.min(pos - cursor, length));
                    if (read <= 0) throw new EOFException();
                    n = read;
                }
                cursor += n;
            }
            int n = input.read(data, offset, size < 0 ? length : (int)Math.min(length, size - pos));
            if (n > 0) cursor += n;
            return n;
        }
        @Override public void close() throws IOException { input.close(); }
    }

    private static String extension(String name) {
        if (name == null || !name.contains(".")) return null;
        switch (name.substring(name.lastIndexOf('.') + 1).toLowerCase(Locale.ROOT)) {
            case "mp3": return "audio/mpeg";
            case "m4a": case "mp4": return "audio/mp4";
            case "aac": return "audio/aac";
            case "flac": return "audio/flac";
            case "wav": return "audio/wav";
            case "opus": case "ogg": case "oga": return "audio/ogg";
            case "webm": return "audio/webm";
            default: return null;
        }
    }

    /** Los identificadores de MediaStore y las sesiones .audio carecen de
     * extensión. Comprueba el contenedor sin copiar ni transcodificar. */
    static String detect(MediaDataSource stream) throws IOException {
        byte[] b = new byte[10];
        int used = prefix(stream, 0, b);
        if (used == 0) throw new EOFException();
        // ID3 no identifica al códec. Algunos ficheros FLAC y AAC llevan
        // también una etiqueta previa. Acotar el salto en orígenes de red.
        if (used >= 10 && b[0]=='I' && b[1]=='D' && b[2]=='3' && b[3]>=2 && b[3]<=4
                && (b[6]|b[7]|b[8]|b[9]) >= 0) {
            int next = 10 + (b[6]<<21) + (b[7]<<14) + (b[8]<<7) + b[9];
            if (b[3]==4 && (b[5]&16)!=0) next += 10;
            if (next <= 256 * 1024) {
                b = new byte[10];
                prefix(stream, next, b);
            }
        }
        if (b[0]=='f' && b[1]=='L' && b[2]=='a' && b[3]=='C') return "audio/flac";
        if (b[0]=='O' && b[1]=='g' && b[2]=='g' && b[3]=='S') return "audio/ogg";
        if (b[0]=='R' && b[1]=='I' && b[2]=='F' && b[3]=='F') return "audio/wav";
        if (b[4]=='f' && b[5]=='t' && b[6]=='y' && b[7]=='p') return "audio/mp4";
        if (b[0]==0x1a && b[1]==0x45 && (b[2]&255)==0xdf && (b[3]&255)==0xa3) return "audio/webm";
        if ((b[0]&255)==255 && (b[1]&0xf6)==0xf0) return "audio/aac";
        return "audio/mpeg";
    }

    private static int prefix(MediaDataSource stream, int start, byte[] b) throws IOException {
        int used = 0;
        while (used < b.length) {
            int n = stream.readAt(start + used, b, used, b.length - used);
            if (n <= 0) break;
            used += n;
        }
        return used;
    }
}
