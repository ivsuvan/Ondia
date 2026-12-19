package es.ivsu.ondia;

import android.content.Context;
import android.content.pm.ApplicationInfo;
import android.os.Looper;
import android.system.ErrnoException;
import android.system.Os;

import org.json.JSONException;
import org.json.JSONObject;

import java.io.IOException;
import java.nio.file.FileVisitResult;
import java.nio.file.Files;
import java.nio.file.NoSuchFileException;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.nio.file.SimpleFileVisitor;
import java.nio.file.attribute.BasicFileAttributes;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;

/**
 * Tamaños lógicos en bytes, calculados por el ejecutor de E/S de RadioService.
 * Cada archivo pertenece a un solo apartado. No se abren canciones ni se
 * consulta al proveedor SAF, que podría necesitar red o pedir permisos.
 *
 * Se miden APK, splits y bibliotecas extraídas. Android puede contabilizar
 * también bloques, código optimizado y otros datos privados del sistema.
 * Mezclar esos totales con el desglose de ficheros repetiría parte del uso.
 */
final class StorageMeter extends SimpleFileVisitor<Path> {
    private enum Bucket {
        APK("apk"), NATIVE("nativeLibs"),
        STREAMS("streams"), PENDING("streamPending"), PRELOAD("preload"),
        TRIPS("trips"), PIPER("modelPiper"), KOKORO("modelKokoro"), OMNI("modelOmni"),
        VOICES("voices"), LYRICS("lyrics"), COVERS("covers"), OTHER("other");

        final String key;
        Bucket(String key) { this.key = key; }
    }

    private final long[] sizes = new long[Bucket.values().length];
    private final Set<Object> seen = new HashSet<>();
    private Path data;
    private Bucket fixed;
    private boolean partial;
    private long available, localBytes;
    private int localCount, localUnknown, streamCount;

    private StorageMeter() {}

    /**
     * preloadBytes incluye exclusivamente archivos temporales desvinculados
     * que aún retienen los reproductores. Nunca se añade aquí el tamaño de
     * una entrada de replay-v1 que la cola esté usando por referencia.
     */
    static JSONObject measure(Context context, Map<String, JSONObject> tracks, long preloadBytes) {
        StorageMeter meter = new StorageMeter();
        if (Looper.myLooper() != null && Looper.myLooper() == Looper.getMainLooper()) {
            // Una llamada accidental desde la vista nunca recorre el disco.
            meter.partial = true;
            return meter.result();
        }
        meter.sizes[Bucket.PRELOAD.ordinal()] = Math.max(0, preloadBytes);
        try {
            ApplicationInfo info = context.getApplicationInfo();
            meter.scan(info.sourceDir, Bucket.APK);
            if (info.splitSourceDirs != null) {
                for (String path : info.splitSourceDirs) meter.scan(path, Bucket.APK);
            }
            if (info.nativeLibraryDir != null) meter.scan(info.nativeLibraryDir, Bucket.NATIVE);
        } catch (RuntimeException unavailable) {
            meter.partial = true;
        }
        try {
            meter.data = context.getDataDir().toPath();
            meter.scan(meter.data.toString(), null);
            meter.available = meter.data.toFile().getUsableSpace();
        } catch (RuntimeException unavailable) {
            meter.partial = true;
        }
        if (tracks != null) meter.localMusic(tracks);
        return meter.result();
    }

    private boolean interrupted() {
        if (!Thread.currentThread().isInterrupted()) return false;
        partial = true;
        return true;
    }

    private void scan(String root, Bucket category) {
        if (interrupted()) return;
        if (root == null || root.isEmpty()) {
            partial = true;
            return;
        }
        fixed = category;
        try {
            // Sin FOLLOW_LINKS, ni siquiera si un enlace apunta fuera del paquete.
            Files.walkFileTree(Paths.get(root), this);
        } catch (IOException | RuntimeException unavailable) {
            partial = true;
        }
    }

    @Override public FileVisitResult preVisitDirectory(Path dir, BasicFileAttributes attrs) {
        return interrupted() ? FileVisitResult.TERMINATE : FileVisitResult.CONTINUE;
    }

    @Override public FileVisitResult visitFile(Path file, BasicFileAttributes attrs) {
        if (interrupted()) return FileVisitResult.TERMINATE;
        if (!attrs.isRegularFile()) return FileVisitResult.CONTINUE;
        // La misma entrada puede llegar por la ruta base y por un split, o
        // cambiar de .part a .audio mientras Android enumera el directorio.
        Object id = attrs.fileKey();
        if (!seen.add(id != null ? id : file.toAbsolutePath().normalize()))
            return FileVisitResult.CONTINUE;
        Bucket group = fixed != null ? fixed : bucket(data.relativize(file).toString());
        long length = attrs.size();
        // Tras un salto, el reproductor escribe en una posición avanzada del
        // archivo .part. No cobrar los huecos aún sin descargar como música.
        if (group == Bucket.PENDING && length > 4096) {
            try {
                long blocks = Os.lstat(file.toString()).st_blocks;
                if (blocks > 0 && blocks < length / 512) length = blocks * 512;
            } catch (ErrnoException | SecurityException unavailable) {
                // Si el sistema no publica bloques, queda la longitud lógica.
            }
        }
        if (group == Bucket.STREAMS && length > 0) streamCount++;
        sizes[group.ordinal()] += length;
        return FileVisitResult.CONTINUE;
    }

    @Override public FileVisitResult visitFileFailed(Path file, IOException failure) {
        // Las bibliotecas pueden permanecer empaquetadas en el APK. Un
        // temporal también puede desaparecer entre la enumeración y stat().
        if (!(failure instanceof NoSuchFileException) || fixed == Bucket.APK || file.equals(data))
            partial = true;
        return FileVisitResult.CONTINUE;
    }

    @Override public FileVisitResult postVisitDirectory(Path dir, IOException failure) {
        if (failure != null) partial = true;
        return FileVisitResult.CONTINUE;
    }

    private static Bucket bucket(String path) {
        // Los viajes se conservan o borran como unidad, incluidas locuciones,
        // letras, imágenes, metadatos y sesiones todavía en preparación.
        if (path.startsWith("files/viajes/")) return Bucket.TRIPS;
        if (path.startsWith("cache/replay-v1/")) {
            if (path.endsWith(".audio")) return Bucket.STREAMS;
            if (path.endsWith(".part")) return Bucket.PENDING;
        }
        if ((path.startsWith("cache/ondia-cola-") || path.startsWith("cache/ondia-audio-"))
                && path.endsWith(".part")) return Bucket.PRELOAD;
        if (path.startsWith("cache/catalog-art-v1/")) return Bucket.COVERS;
        if (path.startsWith("files/lyrics-v1/") || path.equals("databases/lyrics-sync.db")
                || path.startsWith("databases/lyrics-sync.db-")
                || path.startsWith("shared_prefs/lyrics.xml")
                || path.startsWith("shared_prefs/lyrics-sync.xml")) return Bucket.LYRICS;
        if (path.startsWith("files/voz/")) return Bucket.PIPER;
        if (path.startsWith("files/kokoro/")) return Bucket.KOKORO;
        if (path.startsWith("no_backup/omnivoice/")) {
            if (path.endsWith("/propia.pcm") || path.endsWith("/propia.part")) return Bucket.VOICES;
            return Bucket.OMNI;
        }
        if (path.startsWith("cache/ondia-render-") || path.startsWith("cache/ondia-omni-"))
            return Bucket.VOICES;
        return Bucket.OTHER;
    }

    // Catalog.stamp tiene la forma fecha:tamaño[:fechaPortada:tamañoPortada].
    // Tanto SAF como MediaStore pueden omitir el tamaño o devolver cero.
    private static long localSize(JSONObject track) {
        String stamp = track.optString("stamp", "");
        int split = stamp.indexOf(':');
        if (split < 0) return 0;
        int end = stamp.indexOf(':', split + 1);
        try {
            long size = Long.parseLong(stamp.substring(split + 1, end < 0 ? stamp.length() : end));
            return Math.max(0, size);
        } catch (NumberFormatException unknown) {
            return 0;
        }
    }

    private void localMusic(Map<String, JSONObject> tracks) {
        Map<String, Long> byUri = new HashMap<>();
        for (Map.Entry<String, JSONObject> entry : tracks.entrySet()) {
            if (interrupted()) break;
            JSONObject track = entry.getValue();
            if (track == null || !"local".equals(track.optString("src")) || track.has("tripAudio"))
                continue;
            String uri = track.optString("uri", "");
            String key = uri.isEmpty() ? entry.getKey() : uri;
            long size = localSize(track);
            Long previous = byUri.get(key);
            if (previous == null || previous < size) byUri.put(key, size);
        }
        localCount = byUri.size();
        for (long size : byUri.values()) {
            if (size == 0 || size > Long.MAX_VALUE - localBytes) localUnknown++;
            else localBytes += size;
        }
    }

    private JSONObject result() {
        JSONObject result = new JSONObject();
        long total = 0;
        try {
            for (Bucket category : Bucket.values()) {
                long bytes = sizes[category.ordinal()];
                result.put(category.key, bytes);
                total += bytes;
            }
            result.put("app", sizes[Bucket.APK.ordinal()] + sizes[Bucket.NATIVE.ordinal()]);
            result.put("models", sizes[Bucket.PIPER.ordinal()] + sizes[Bucket.KOKORO.ordinal()]
                    + sizes[Bucket.OMNI.ordinal()]);
            result.put("total", total);
            result.put("available", available);
            result.put("streamCount", streamCount);
            result.put("localCount", localCount);
            result.put("localBytes", localBytes);
            result.put("localUnknown", localUnknown);
            result.put("partial", partial);
        } catch (JSONException impossible) {
            throw new AssertionError(impossible);
        }
        return result;
    }
}
