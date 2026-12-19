package es.ivsu.ondia;

import android.content.ContentResolver;
import android.content.Context;
import android.database.Cursor;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.media.MediaMetadataRetriever;
import android.net.Uri;
import android.os.Build;
import android.provider.DocumentsContract;
import android.provider.DocumentsContract.Document;
import android.provider.MediaStore;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.text.Normalizer;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.Semaphore;
import java.util.regex.Pattern;

/** Importación SAF y miniaturas de la biblioteca. Ejecutar scan y art fuera del hilo principal. */
final class Catalog {
    interface Progress { void update(int count); }

    private static final String[] COLUMNS = { Document.COLUMN_DOCUMENT_ID,
        Document.COLUMN_DISPLAY_NAME, Document.COLUMN_MIME_TYPE,
        Document.COLUMN_LAST_MODIFIED, Document.COLUMN_SIZE };
    private static final String[] MUSIC = { "_id", "title", "artist", "album", "duration",
        "date_modified", "_size", "_display_name", "track", "genre" };
    private static final Pattern AUDIO = Pattern.compile(
        ".+\\.(mp3|flac|m4a|m4b|mp2|aac|ogg|oga|opus|wav|wave|aif|aiff|amr|mid|midi|mka|wma|alac)",
        Pattern.CASE_INSENSITIVE);
    private static final Pattern COVER = Pattern.compile(
        "(cover|folder|front|portada|albumart)\\.(jpe?g|png|webp)", Pattern.CASE_INSENSITIVE);
    private static final long CACHE_SIZE = 48L * 1024 * 1024;
    private static final int MAX_IMAGE = 8 * 1024 * 1024;
    private static final int MAX_SIDE = 768;

    private final Context app;
    private final ContentResolver resolver;
    private final File cache;
    private final Semaphore decoders = new Semaphore(2, true);
    private final LinkedHashMap<File,Long> lru = new LinkedHashMap<>(64, 0.75f, true);
    private boolean indexed;
    private long bytes;

    Catalog(Context context) {
        app = context.getApplicationContext();
        resolver = app.getContentResolver();
        cache = new File(app.getCacheDir(), "catalog-art-v1");
    }

    private static final class Doc {
        final Uri uri;
        final String name, mime, stamp;
        Doc(Uri uri, String name, String mime, String stamp) {
            this.uri = uri;
            this.name = name;
            this.mime = mime;
            this.stamp = stamp;
        }
        boolean audio() {
            return mime.startsWith("audio/") || "application/ogg".equals(mime) ||
                AUDIO.matcher(name).matches();
        }
    }

    private static String column(Cursor row, String name) {
        int i = row.getColumnIndex(name);
        return i < 0 || row.isNull(i) ? "" : row.getString(i);
    }

    private static Doc doc(Uri uri, Cursor row) {
        return new Doc(uri, column(row, COLUMNS[1]), column(row, COLUMNS[2]),
            column(row, COLUMNS[3]) + ":" + column(row, COLUMNS[4]));
    }

    static String filename(String name) {
        return Normalizer.normalize(name, Normalizer.Form.NFC).toLowerCase(Locale.ROOT);
    }

    static String stem(String name) {
        int dot = name.lastIndexOf('.');
        return dot > 0 ? name.substring(0, dot) : name;
    }

    static String hash(String key) {
        try {
            byte[] data = MessageDigest.getInstance("SHA-256").digest(key.getBytes(StandardCharsets.UTF_8));
            StringBuilder sb = new StringBuilder(32);
            String hex = "0123456789abcdef";
            for (int i = 0; i < 16; ++i) {
                sb.append(hex.charAt((data[i] >> 4) & 15)).append(hex.charAt(data[i] & 15));
            }
            return sb.toString();
        } catch (NoSuchAlgorithmException impossible) {
            throw new AssertionError(impossible);
        }
    }

    // El mismo documento puede seleccionarse solo o dentro de distintos árboles.
    private static String identity(Uri uri) {
        try {
            return uri.getAuthority() + "\n" + DocumentsContract.getDocumentId(uri);
        } catch (RuntimeException notDocument) {
            return uri.toString();
        }
    }

    // MediaStore publica genre desde Android 11. Algunos proveedores rechazan
    // columnas opcionales en la consulta en lugar de devolver un valor nulo.
    private Cursor musicRows(Uri source) throws IOException {
        int first = MUSIC.length - (Build.VERSION.SDK_INT >= 30 ? 0 : 1);
        for (int n = first; n >= MUSIC.length - 2; --n) {
            try {
                Cursor rows = resolver.query(source, Arrays.copyOf(MUSIC, n), "is_music != 0", null, "title ASC");
                if (rows != null) return rows;
            } catch (RuntimeException unsupported) {
                if (unsupported instanceof SecurityException || n == MUSIC.length - 2) throw unsupported;
            }
        }
        throw new IOException("MediaStore no ha devuelto la biblioteca.");
    }

    // ID3/Vorbis admiten 03/12. Solo MediaStore incluye el disco en los millares.
    static int trackNumber(String value, boolean mediaStore) {
        if (value == null) return 0;
        int slash = value.indexOf('/');
        String number = (slash < 0 ? value : value.substring(0, slash)).trim();
        if (number.isEmpty()) return 0;
        try {
            int n = Integer.parseInt(number);
            return n > 0 ? (mediaStore ? n % 1000 : n) : 0;
        } catch (NumberFormatException invalid) {
            return 0;
        }
    }

    static String genre(String value) {
        String text = clean(value);
        return "unknown".equalsIgnoreCase(text) || "<unknown>".equalsIgnoreCase(text) ? "" : text;
    }

    JSONArray device(Progress progress) throws Exception {
        return device(null, progress);
    }

    /** Ejecutar en IO. Solo se abre el audio si faltan etiquetas y no se leyó ya esta versión. */
    JSONArray device(Map<String, JSONObject> previous, Progress progress) throws Exception {
        Uri source = MediaStore.Audio.Media.EXTERNAL_CONTENT_URI;
        JSONArray out = new JSONArray();
        try (Cursor cur = musicRows(source)) {
            while (cur.moveToNext()) {
                checkInterrupted();
                long ms = cur.getLong(4);
                if (ms < 0) continue;
                Uri uri = android.content.ContentUris.withAppendedId(source, cur.getLong(0));
                String id = "lm" + hash(uri.toString());
                long modified = cur.getLong(5);
                String stamp = modified + ":" + cur.getLong(6);
                String title = clean(cur.getString(1)), artist = clean(cur.getString(2));
                if (title.isEmpty()) title = clean(cur.getString(7));
                String style = genre(column(cur, "genre"));
                int track = trackNumber(column(cur, "track"), true);
                boolean pending = false;
                JSONObject old = previous == null ? null : previous.get(id);
                if (old != null && modified > 0 && stamp.equals(old.optString("stamp")) && !old.optBoolean("tagsPending")
                        && old.has("genre") && old.has("trackNumber")) {
                    if (style.isEmpty()) style = old.optString("genre");
                    if (track == 0) track = old.optInt("trackNumber");
                } else if (style.isEmpty() || track == 0) {
                    MediaMetadataRetriever reader = null;
                    try {
                        reader = new MediaMetadataRetriever();
                        reader.setDataSource(app, uri);
                        if (style.isEmpty()) style = genre(reader.extractMetadata(MediaMetadataRetriever.METADATA_KEY_GENRE));
                        if (track == 0) track = trackNumber(tag(reader, MediaMetadataRetriever.METADATA_KEY_CD_TRACK_NUMBER), false);
                    } catch (RuntimeException ignored) {
                        // Mantener la canción y reintentar en la siguiente búsqueda.
                        pending = true;
                    } finally {
                        if (reader != null) try { reader.release(); } catch (Exception ignored) { }
                    }
                }
                JSONObject item = new JSONObject().put("id", id).put("src", "local")
                    .put("device", true).put("uri", uri.toString()).put("duration", ms)
                    .put("stamp", stamp).put("title", title.isEmpty() ? "Sin título" : title)
                    .put("artist", artist.isEmpty() ? "Artista desconocido" : artist).put("album", clean(cur.getString(3)))
                    .put("genre", style).put("trackNumber", track);
                // Conservar los archivos que el usuario añadió por SAF a una ficha de MediaStore.
                if (old != null && stamp.equals(old.optString("stamp")) && old.has("folderLyrics"))
                    item.put("folderLyrics", old.optString("folderLyrics"));
                if (pending) item.put("tagsPending", true);
                out.put(item);
                if (progress != null && (out.length() == 1 || out.length() % 100 == 0))
                    progress.update(out.length());
            }
        }
        return out;
    }

    /** El llamante conserva los permisos de lectura concedidos por el selector de Android. */
    JSONArray scan(List<Uri> uris, boolean tree, Progress progress) throws Exception {
        JSONArray tracks = new JSONArray();
        Set<String> seen = new HashSet<>();
        Set<String> visited = new HashSet<>();
        boolean accessible = false;
        int failed = 0;
        for (Uri root : uris) {
            if (root == null || !ContentResolver.SCHEME_CONTENT.equals(root.getScheme())) continue;
            if (!tree) {
                checkInterrupted();
                Doc file = null;
                try (Cursor row = resolver.query(root, null, null, null, null)) {
                    if (row != null && row.moveToFirst()) file = doc(root, row);
                } catch (RuntimeException ignored) { }
                if (file == null) {
                    String name = root.getLastPathSegment();
                    file = new Doc(root, name == null ? "" : name, "audio/*", "");
                }
                if (!append(file, null, null, tracks, seen, progress)) failed++;
                continue;
            }

            ArrayDeque<String> pending = new ArrayDeque<>();
            pending.add(DocumentsContract.getTreeDocumentId(root));
            while (!pending.isEmpty()) {
                checkInterrupted();
                String folder = pending.removeFirst();
                if (!visited.add(root.toString() + "\n" + folder)) continue;
                Uri children = DocumentsContract.buildChildDocumentsUriUsingTree(root, folder);
                List<Doc> files = new ArrayList<>();
                Doc cover = null;
                Map<String, Doc> lyrics = new LinkedHashMap<>();
                try (Cursor rows = resolver.query(children, COLUMNS, null, null, null)) {
                    if (rows == null) continue;
                    accessible = true;
                    while (rows.moveToNext()) {
                        checkInterrupted();
                        String id = column(rows, COLUMNS[0]);
                        if (id.isEmpty()) continue;
                        if (Document.MIME_TYPE_DIR.equals(column(rows, COLUMNS[2]))) {
                            pending.addLast(id);
                            continue;
                        }
                        Doc file = doc(DocumentsContract.buildDocumentUriUsingTree(root, id), rows);
                        String key = filename(file.name);
                        if (key.endsWith(".lrc") || key.endsWith(".txt")) lyrics.put(key, file);
                        else if (file.audio()) files.add(file);
                        else if (COVER.matcher(file.name).matches() && (cover == null ||
                                file.name.toLowerCase(Locale.ROOT).startsWith("cover."))) cover = file;
                    }
                } catch (RuntimeException ignored) {
                    // Conservar los documentos que ya se pudieron enumerar.
                }
                files.sort((a,b) -> a.name.compareToIgnoreCase(b.name));
                for (Doc file : files) {
                    checkInterrupted();
                    String key = filename(stem(file.name));
                    Doc sidecar = lyrics.get(key + ".lrc");
                    if (sidecar == null) sidecar = lyrics.get(key + ".txt");
                    if (!append(file, cover, sidecar, tracks, seen, progress)) failed++;
                }
            }
        }
        if (tracks.length() == 0 && (failed > 0 || (tree && !accessible)))
            throw new IOException("No se pudo leer la selección. Comprueba los permisos y el formato de audio.");
        if (progress != null) progress.update(tracks.length());
        return tracks;
    }

    private static void checkInterrupted() throws InterruptedException {
        if (Thread.currentThread().isInterrupted()) throw new InterruptedException();
    }

    // Antes de Android 10 se usa release(), protegido por finally en todas las versiones.
    @SuppressWarnings("resource")
    private boolean append(Doc file, Doc cover, Doc lyrics, JSONArray tracks, Set<String> seen, Progress progress) {
        String id = "l" + hash(identity(file.uri));
        if (seen.contains(id)) return true;
        MediaMetadataRetriever reader = new MediaMetadataRetriever();
        try {
            reader.setDataSource(app, file.uri);
            if ("yes".equals(reader.extractMetadata(MediaMetadataRetriever.METADATA_KEY_HAS_VIDEO)) &&
                    !file.audio()) return false;
            String title = tag(reader, MediaMetadataRetriever.METADATA_KEY_TITLE);
            String artist = tag(reader, MediaMetadataRetriever.METADATA_KEY_ARTIST);
            if (artist.isEmpty()) artist = tag(reader, MediaMetadataRetriever.METADATA_KEY_ALBUMARTIST);
            String album = tag(reader, MediaMetadataRetriever.METADATA_KEY_ALBUM);
            String style = "";
            int track = 0;
            try {
                style = genre(reader.extractMetadata(MediaMetadataRetriever.METADATA_KEY_GENRE));
                track = trackNumber(tag(reader, MediaMetadataRetriever.METADATA_KEY_CD_TRACK_NUMBER), false);
            } catch (RuntimeException ignored) { }
            String stem = file.name.substring(file.name.lastIndexOf('/') + 1);
            if (stem.lastIndexOf('.') > 0) stem = stem.substring(0, stem.lastIndexOf('.'));
            if (title.isEmpty()) {
                int sep = stem.indexOf(" - ");
                if (sep > 0 && sep + 3 < stem.length() && !stem.substring(0, sep).matches("\\d+")) {
                    if (artist.isEmpty()) artist = stem.substring(0, sep).trim();
                    stem = stem.substring(sep + 3);
                }
                title = clean(stem);
            }
            long duration = 0;
            try {
                duration = Long.parseLong(tag(reader, MediaMetadataRetriever.METADATA_KEY_DURATION));
            } catch (NumberFormatException ignored) { }
            JSONObject item = new JSONObject()
                .put("id", id).put("src", "local").put("uri", file.uri.toString())
                .put("title", title.isEmpty() ? "Sin título" : title)
                .put("artist", artist.isEmpty() ? "Artista desconocido" : artist)
                .put("album", album).put("duration", Math.max(0, duration))
                .put("genre", style).put("trackNumber", track)
                .put("stamp", file.stamp + (cover == null ? "" : ":" + cover.stamp));
            if (cover != null) item.put("folderArt", cover.uri.toString());
            if (lyrics != null) item.put("folderLyrics", lyrics.uri.toString());
            tracks.put(item);
            seen.add(id);
        } catch (Exception unreadable) {
            return false;
        } finally {
            try { reader.release(); } catch (Exception ignored) { }
        }
        if (progress != null && (tracks.length() == 1 || tracks.length() % 20 == 0))
            progress.update(tracks.length());
        return true;
    }

    private static String tag(MediaMetadataRetriever reader, int key) {
        return clean(reader.extractMetadata(key));
    }

    private static String clean(String value) {
        if (value == null || "<unknown>".equalsIgnoreCase(value)) return "";
        String text = value.replace('\n', ' ').replace('\r', ' ').replace('\u0000', ' ').trim();
        if (text.length() <= 240) return text;
        return text.substring(0, Character.isHighSurrogate(text.charAt(239)) ? 239 : 240);
    }

    /** Devuelve JPEG o null para que el reproductor dibuje su carátula alternativa. */
    byte[] art(JSONObject track, String url, String token, SubsonicClient client) {
        boolean acquired = false;
        try {
            boolean remote = "remote".equals(track.optString("src"));
            String path = track.optString("cover");
            boolean sub = "subsonic".equals(track.optString("src"));
            if (sub) {
                if (client == null || !client.matches(track) || path.isEmpty()) return null;
            } else if (remote) {
                if (!path.matches("/v1/cover/[a-zA-Z0-9_-]+")) return null;
            } else if (!"local".equals(track.optString("src"))) return null;
            String version = sub ? "subsonic\n" + client.scope() + "\n" + path :
                remote ? url + "\n" + token + "\n" + path :
                track.optString("uri") + "\n" + track.optString("stamp") + "\n" + track.optString("folderArt");
            File key = new File(cache, hash(version) + ".jpg");
            byte[] hit = cached(key);
            if (hit != null) return hit;
            decoders.acquire();
            acquired = true;
            hit = cached(key);
            if (hit != null) return hit;
            byte[] image = sub ? jpeg(client.cover(path, MAX_IMAGE)) :
                remote ? jpeg(Net.getBytes(url, token, path, MAX_IMAGE)) : localArt(track);
            if (image != null) {
                try { save(key, image); } catch (IOException ignored) { }
            }
            return image;
        } catch (InterruptedException stopped) {
            Thread.currentThread().interrupt();
        } catch (Exception | OutOfMemoryError ignored) {
            // Una carátula dañada, inaccesible o enorme no debe impedir la reproducción.
        } finally {
            if (acquired) decoders.release();
        }
        return null;
    }

    @SuppressWarnings("resource")
    private byte[] localArt(JSONObject track) throws IOException {
        Uri source = Uri.parse(track.optString("uri"));
        if (!ContentResolver.SCHEME_CONTENT.equals(source.getScheme())) return null;
        MediaMetadataRetriever reader = new MediaMetadataRetriever();
        try {
            reader.setDataSource(app, source);
            byte[] embedded = jpeg(reader.getEmbeddedPicture());
            if (embedded != null) return embedded;
        } catch (RuntimeException ignored) {
        } finally {
            try { reader.release(); } catch (Exception ignored) { }
        }
        Uri poster = Uri.parse(track.optString("folderArt"));
        if (!ContentResolver.SCHEME_CONTENT.equals(poster.getScheme()) ||
                !source.getAuthority().equals(poster.getAuthority())) return null;
        try (InputStream input = resolver.openInputStream(poster)) {
            return input == null ? null : jpeg(read(input, MAX_IMAGE));
        }
    }

    private static byte[] read(InputStream input, int limit) throws IOException {
        ByteArrayOutputStream data = new ByteArrayOutputStream(16384);
        byte[] buffer = new byte[16384];
        for (int n; (n = input.read(buffer)) != -1;) {
            if (data.size() + n > limit) return null;
            data.write(buffer, 0, n);
        }
        return data.toByteArray();
    }

    static byte[] jpeg(byte[] source) {
        if (source == null || source.length == 0 || source.length > MAX_IMAGE) return null;
        BitmapFactory.Options opts = new BitmapFactory.Options();
        opts.inJustDecodeBounds = true;
        BitmapFactory.decodeByteArray(source, 0, source.length, opts);
        int side = Math.max(opts.outWidth, opts.outHeight);
        if (opts.outWidth <= 0 || opts.outHeight <= 0 || side > 24576) return null;
        opts.inJustDecodeBounds = false;
        opts.inSampleSize = 1;
        while (side / opts.inSampleSize > MAX_SIDE * 2) opts.inSampleSize *= 2;
        Bitmap bitmap = BitmapFactory.decodeByteArray(source, 0, source.length, opts);
        if (bitmap == null) return null;
        try {
            float ratio = MAX_SIDE / (float) Math.max(bitmap.getWidth(), bitmap.getHeight());
            if (ratio < 1f) {
                Bitmap scaled = Bitmap.createScaledBitmap(bitmap, Math.max(1, Math.round(bitmap.getWidth() * ratio)),
                    Math.max(1, Math.round(bitmap.getHeight() * ratio)), true);
                if (scaled != bitmap) bitmap.recycle();
                bitmap = scaled;
            }
            ByteArrayOutputStream out = new ByteArrayOutputStream(65536);
            return bitmap.compress(Bitmap.CompressFormat.JPEG, 89, out) ? out.toByteArray() : null;
        } finally {
            bitmap.recycle();
        }
    }

    private synchronized byte[] cached(File key) {
        if (!key.isFile()) return null;
        try (InputStream input = new FileInputStream(key)) {
            byte[] data = read(input, MAX_IMAGE);
            if (data == null || data.length < 2) return null;
            if (indexed) lru.get(key);
            key.setLastModified(System.currentTimeMillis());
            return data;
        } catch (IOException missing) {
            return null;
        }
    }

    private synchronized void save(File key, byte[] image) throws IOException {
        if (!cache.isDirectory() && !cache.mkdirs()) return;
        if (!indexed) {
            File[] files = cache.listFiles();
            if (files == null) return;
            Arrays.sort(files, Comparator.comparingLong(File::lastModified));
            for (File file : files) {
                if (!file.getName().endsWith(".jpg")) { file.delete(); continue; }
                long size = file.length();
                bytes += size;
                lru.put(file, size);
            }
            indexed = true;
        }
        File tmp = File.createTempFile("img", ".tmp", cache);
        try {
            try (FileOutputStream stream = new FileOutputStream(tmp)) { stream.write(image); }
            if (!tmp.renameTo(key)) return;
        } finally {
            tmp.delete();
        }
        Long old = lru.put(key, (long) image.length);
        bytes += image.length - (old == null ? 0 : old);
        while ((bytes > CACHE_SIZE || lru.size() > 1024) && !lru.isEmpty()) {
            Map.Entry<File,Long> first = lru.entrySet().iterator().next();
            first.getKey().delete();
            bytes -= first.getValue();
            lru.remove(first.getKey());
        }
    }
}
