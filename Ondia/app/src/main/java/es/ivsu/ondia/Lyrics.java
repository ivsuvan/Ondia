package es.ivsu.ondia;

import android.content.ContentResolver;
import android.content.ContentUris;
import android.content.Context;
import android.database.Cursor;
import android.net.Uri;
import android.os.Build;
import android.provider.MediaStore;
import android.util.AtomicFile;

import org.json.JSONObject;

import java.io.BufferedInputStream;
import java.io.File;
import java.io.FileNotFoundException;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.ByteBuffer;
import java.nio.charset.CharacterCodingException;
import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;
import java.util.regex.Pattern;

import static es.ivsu.ondia.CollectionStore.put;

/** Fuentes de letras. Llamar desde un hilo de trabajo, nunca desde el de reproducción. */
final class Lyrics {
    static final int LIMIT = 512 * 1024;
    private static final Pattern MARK = Pattern.compile("[\\[<]\\s*(?:\\d{1,2}:)?\\d{1,5}:[0-5]?\\d(?:[.:,]\\d{1,3})?\\s*[\\]>]");
    private final Context app;
    private final SubsonicLyrics subsonic = new SubsonicLyrics();
    private final ContentResolver resolver;
    private final File folder;

    Lyrics(Context context) {
        app = context.getApplicationContext();
        resolver = app.getContentResolver();
        folder = new File(app.getFilesDir(), "lyrics-v1");
    }

    private AtomicFile file(JSONObject track) {
        if(track.has("tripAudio"))return new AtomicFile(TripFiles.edited(track));
        String id = track.optString("id");
        if (id.isEmpty()) throw new IllegalArgumentException();
        return new AtomicFile(new File(folder, Catalog.hash(id) + ".lrc"));
    }

    static JSONObject answer(JSONObject track, String text, String source, boolean custom, String error) {
        JSONObject out = new JSONObject();
        put(out, "id", track.optString("id"));
        put(out, "text", text);
        put(out, "source", source);
        put(out, "custom", custom);
        if (!error.isEmpty()) put(out, "error", error);
        return out;
    }

    static boolean timed(String text) {
        return MARK.matcher(text).find();
    }

    // Los archivos importados se guardan en privado, sin modificar el original ni la canción.
    synchronized JSONObject save(JSONObject track, String lrc) {
        try {
            String text = clean(lrc);
            byte[] data = text.getBytes(StandardCharsets.UTF_8);
            AtomicFile f = file(track);
            FileOutputStream out = f.startWrite();
            try {
                out.write(data);
                f.finishWrite(out);
            } catch (IOException | RuntimeException e) {
                f.failWrite(out);
                throw e;
            }
            return answer(track, text, "Mi letra", true, "");
        } catch (IllegalArgumentException invalid) {
            return invalid(track);
        } catch (Exception denied) {
            return answer(track, "", "", false, "No se pudo guardar la letra en el móvil.");
        }
    }

    JSONObject importText(JSONObject track, Uri uri) {
        try {
            if (uri == null) return invalid(track);
            return save(track, readText(uri));
        } catch (IllegalArgumentException invalid) {
            return invalid(track);
        } catch (Exception denied) {
            return answer(track, "", "", false, "No se pudo leer el archivo. Elige un LRC o TXT de hasta 512 KiB.");
        }
    }

    private static JSONObject invalid(JSONObject track) {
        return answer(track, "", "", false, "Elige un LRC o TXT con letra de hasta 512 KiB.");
    }

    synchronized boolean hasCustom(JSONObject track){
        return file(track).getBaseFile().isFile();
    }

    synchronized void forget(JSONObject track) {
        file(track).delete();
    }

    synchronized JSONObject custom(JSONObject track) {
        try {
            byte[] data = Net.read(file(track).openRead(), LIMIT);
            return answer(track, decode(data), "Mi letra", true, "");
        } catch (FileNotFoundException none) {
            return null;
        } catch (Exception bad) {
            return answer(track, "", "Mi letra", true, "No se pudo abrir la letra guardada. Puedes sustituirla o quitarla.");
        }
    }

    JSONObject find(JSONObject track, String address, String token) {
        JSONObject out = custom(track);
        if (out != null) return out;
        return origin(track,address,token);
    }

    JSONObject fromSubsonic(JSONObject track, SubsonicClient server) {
        try {
            String text = subsonic.lookup(track,server::call);
            return answer(track,text,text.isEmpty()?"":"Subsonic",false,"");
        } catch (IOException unavailable) {
            return answer(track,"","",false,"No se pudo leer la letra de Subsonic.");
        }
    }

    JSONObject origin(JSONObject track,String address,String token) {
        if(track.has("tripAudio"))return TripFiles.lyrics(track);
        String src = track.optString("src");
        if ("subsonic".equals(src)) {
            try { return fromSubsonic(track,SubsonicClient.forTrack(app,track)); }
            catch (IOException expired) {
                return answer(track,"","",false,"Revisa la conexión a tu cuenta de Subsonic.");
            }
        } else if ("remote".equals(src)) {
            String path = track.optString("lyrics");
            if (path.matches("/v1/lyrics/[a-zA-Z0-9_-]{1,128}")) {
                try {
                    byte[] data = Net.getBytes(address, token, path, LIMIT);
                    return answer(track, decode(data), "Servidor de Ondia", false, "");
                } catch (Exception unavailable) {
                    return answer(track, "", "", false, "No se pudo leer la letra del servidor.");
                }
            }
        } else if ("local".equals(src)) {
            String text = "";
            Uri uri = Uri.parse(track.optString("uri"));
            String sibling = track.optString("folderLyrics");
            if (!sibling.isEmpty()) {
                try { text = readText(Uri.parse(sibling)); }
                catch (Exception ignored) { /* La carpeta puede haber perdido el permiso. */ }
            }
            if (text.isEmpty() && track.optBoolean("device")) text = mediaSidecar(uri);
            if (!text.isEmpty() && timed(text)) return answer(track, text, "Carpeta de música", false, "");
            // Una etiqueta sincronizada sí tiene preferencia sobre un TXT sin tiempos.
            if (ContentResolver.SCHEME_CONTENT.equals(uri.getScheme())) {
                try (InputStream input = resolver.openInputStream(uri)) {
                    String embedded = input == null ? "" : LyricTags.read(new BufferedInputStream(input, 16384));
                    if (!embedded.isEmpty() && (text.isEmpty() || timed(embedded)))
                        return answer(track, clean(embedded), "Incluida en la canción", false, "");
                } catch (Exception ignored) { /* Etiquetas inexistentes o dañadas. */ }
            }
            if (!text.isEmpty()) return answer(track, text, "Carpeta de música", false, "");
        }
        return answer(track, "", "", false, "");
    }

    private String readText(Uri uri) throws IOException {
        if (!ContentResolver.SCHEME_CONTENT.equals(uri.getScheme())) throw new IOException();
        InputStream input = resolver.openInputStream(uri);
        if (input == null) throw new IOException();
        return decode(Net.read(input, LIMIT));
    }

    // MediaStore puede ocultar los documentos que no sean audio. Únicamente se consulta
    // el mismo nombre en el mismo directorio y volumen, con los permisos ya concedidos.
    private String mediaSidecar(Uri song) {
        if (!MediaStore.AUTHORITY.equals(song.getAuthority())) return "";
        boolean modern = Build.VERSION.SDK_INT >= 29;
        String[] fields = modern ? new String[]{"_display_name","relative_path","volume_name"} :
                new String[]{"_display_name","_data"};
        String prefix, volume, name;
        try (Cursor row = resolver.query(song, fields, null, null, null)) {
            if (row == null || !row.moveToFirst() || row.isNull(0) || row.isNull(1)) return "";
            name = Catalog.stem(row.getString(0));
            prefix = row.getString(1);
            if (modern) {
                volume = row.getString(2);
                if (volume == null || volume.isEmpty()) return "";
            } else {
                volume = "external";
                if (prefix.lastIndexOf('/') < 0) return "";
                prefix = prefix.substring(0, prefix.lastIndexOf('/') + 1);
            }
        } catch (RuntimeException unavailable) { return ""; }
        try {
            Uri files = MediaStore.Files.getContentUri(volume);
            String selection = modern ? "relative_path = ? AND _display_name IN (?,?,?,?)" : "_data IN (?,?,?,?)";
            String base = modern ? name : prefix + name;
            String[] args = modern ?
                    new String[]{prefix,base+".lrc",base+".LRC",base+".txt",base+".TXT"} :
                    new String[]{base+".lrc",base+".LRC",base+".txt",base+".TXT"};
            String alternative = "";
            try (Cursor rows = resolver.query(files, new String[]{"_id","_display_name"}, selection, args, null)) {
                if (rows == null) return "";
                while (rows.moveToNext()) {
                    try {
                        String match = Catalog.filename(rows.getString(1));
                        if (!match.equals(Catalog.filename(name)+".lrc") && !match.equals(Catalog.filename(name)+".txt")) continue;
                        String value = readText(ContentUris.withAppendedId(files, rows.getLong(0)));
                        if (match.endsWith(".lrc")) return value;
                        alternative = value;
                    } catch (Exception ignored) {}
                }
            }
            return alternative;
        } catch (RuntimeException unavailable) { return ""; }
    }

    static String decode(byte[] data) {
        if (data == null || data.length == 0 || data.length > LIMIT) throw new IllegalArgumentException();
        Charset charset = StandardCharsets.UTF_8;
        boolean bom = data.length >= 2 && ((data[0] == -1 && data[1] == -2) || (data[0] == -2 && data[1] == -1));
        if (bom) charset = StandardCharsets.UTF_16;
        else if (data.length >= 4 && (data.length & 1) == 0) {
            int even = 0, odd = 0, n = Math.min(256, data.length);
            for (int i = 0; i < n; i += 2) {
                if (data[i] == 0) even++;
                if (data[i+1] == 0) odd++;
            }
            if (odd > n/4 && even == 0) charset = StandardCharsets.UTF_16LE;
            if (even > n/4 && odd == 0) charset = StandardCharsets.UTF_16BE;
        }
        try {
            return clean(charset.newDecoder().decode(ByteBuffer.wrap(data)).toString());
        } catch (CharacterCodingException bad) {
            if (!StandardCharsets.UTF_8.equals(charset)) throw new IllegalArgumentException();
            return clean(new String(data, Charset.forName("windows-1252")));
        }
    }

    static String clean(String text) {
        if (text == null || text.isEmpty() || text.length() > LIMIT) throw new IllegalArgumentException();
        if (text.charAt(0) == '\ufeff') text = text.substring(1);
        for (int i = 0; i < text.length(); i++) {
            char c = text.charAt(i);
            if (c == '\ufffd' || (Character.isISOControl(c) && c != '\n' && c != '\r' && c != '\t'))
                throw new IllegalArgumentException();
        }
        text = text.replace("\r\n","\n").replace('\r','\n').trim();
        if (text.isEmpty() || text.getBytes(StandardCharsets.UTF_8).length > LIMIT)
            throw new IllegalArgumentException();
        return text;
    }
}
