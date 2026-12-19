package es.ivsu.ondia;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayDeque;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;
import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

/** Una lectura completa, sin publicar resultados parciales ni persistir URLs de acceso. */
final class SubsonicLibrary {
    // Solo se muestran al usuario mensajes propios, nunca errores del transporte.
    static final class CatalogError extends IOException {
        CatalogError(String message){super(message);}
        CatalogError(String message,Throwable cause){super(message,cause);}
    }
    interface Progress { void count(int songs); }
    interface Source {
        JSONObject call(String method, String... params) throws IOException;
        default void check() throws IOException {}
    }

    private static final String PAGE = "250";
    private static final int MAX_BYTES = 20 * 1024 * 1024;
    private static final int MAX_ENTRIES = 100000;
    private final Map<String, JSONObject> tracks = new LinkedHashMap<>();
    private final String scope;
    private final Source api;
    private final Progress progress;
    private int bytes = 2, reported;

    static Map<String, JSONObject> scan(SubsonicClient c, Progress progress) throws IOException {
        return scan(c.scope(), new Source() {
            public JSONObject call(String method, String... params) throws IOException {
                return c.call(method, params);
            }
            public void check() throws IOException { c.check(); }
        }, progress);
    }

    private SubsonicLibrary(String scope, Source api, Progress progress) {
        this.scope = scope;
        this.api = api;
        this.progress = progress;
    }

    static Map<String, JSONObject> scan(String scope, Source api, Progress progress) throws IOException {
        SubsonicLibrary library = new SubsonicLibrary(scope, api, progress);
        try {
            // Nextcloud Music y OpenSubsonic admiten query=. Otros necesitan el comodín.
            library.pages(true, "");
            if (library.tracks.isEmpty()) library.pages(true, "*");
            if (library.tracks.isEmpty()) library.pages(false, "alphabeticalByName");
            if (library.tracks.isEmpty()) library.folders();
        } catch (JSONException malformed) {
            throw new CatalogError("El catálogo Subsonic no tiene el formato esperado.", malformed);
        }
        api.check();
        if (library.tracks.isEmpty())
            throw new CatalogError("Subsonic no ha devuelto canciones. Comprueba la biblioteca y los permisos de tu cuenta.");
        if (progress != null && library.reported != library.tracks.size()) progress.count(library.tracks.size());
        return library.tracks;
    }

    private static IOException tooLarge() {
        return new CatalogError("La biblioteca Subsonic supera el tamaño que admite el reproductor.");
    }

    // Solo se cambia de estrategia al principio. Un error posterior invalida toda la lectura.
    private void pages(boolean search, String query) throws IOException, JSONException {
        Set<String> seen = new HashSet<>();
        int offset = 0;
        String group = search ? "searchResult3" : "albumList2";
        while (true) {
            api.check();
            JSONObject response;
            try {
                String start = Integer.toString(offset);
                response = search
                    ? api.call("search3", "query", query, "artistCount", "0", "albumCount", "0",
                               "songCount", PAGE, "songOffset", start)
                    : api.call("getAlbumList2", "type", query, "size", PAGE, "offset", start);
            } catch (SubsonicClient.Failure e) {
                if (offset == 0 && (e.code == 0 || e.code == 10 || e.code == 20 || e.code == 30 ||
                        e.code == 50 || e.code == 70 || e.code == 404 || e.code == 405 || e.code == 501)) return;
                throw e;
            }
            if (offset == 0 && !response.has(group)) return;
            JSONArray rows = items(node(response, group), search ? "song" : "album");
            if (rows.length() == 0) return;
            int before = seen.size();
            for (int i = 0; i < rows.length(); ++i) {
                if (i % 50 == 0) api.check();
                JSONObject row = rows.getJSONObject(i);
                String id = id(row);
                if (!seen.add(id)) continue;
                if (search) song(row, null);
                else album(id, row);
            }
            if (seen.size() == before)
                throw new CatalogError("Subsonic ha repetido una página. No se ha podido leer toda la biblioteca.");
            // Algunos servidores reducen songCount sin avisar. Solo una página vacía confirma el final.
            offset += rows.length();
            if (offset > MAX_ENTRIES) throw tooLarge();
            report(true);
        }
    }

    private void album(String id, JSONObject summary) throws IOException, JSONException {
        api.check();
        JSONObject album = api.call("getAlbum", "id", id).getJSONObject("album");
        JSONArray songs = items(album, "song");
        int expected = Math.max(album.optInt("songCount"), summary.optInt("songCount"));
        if (songs.length() < expected || (songs.length() == 0 && !album.has("songCount")))
            throw new CatalogError("Subsonic ha devuelto un álbum incompleto.");
        for (int i = 0; i < songs.length(); ++i) song(songs.getJSONObject(i), album);
    }

    private void folders() throws IOException, JSONException {
        api.check();
        JSONObject indexes = node(api.call("getIndexes"), "indexes");
        ArrayDeque<String> queue = new ArrayDeque<>();
        Set<String> seen = new HashSet<>();
        JSONArray groups = items(indexes, "index");
        for (int i = 0; i < groups.length(); ++i)
            enqueue(items(groups.getJSONObject(i), "artist"), true, queue, seen);
        enqueue(items(indexes, "shortcut"), true, queue, seen);
        enqueue(items(indexes, "child"), false, queue, seen);
        while (!queue.isEmpty()) {
            api.check();
            JSONObject dir = api.call("getMusicDirectory", "id", queue.remove()).getJSONObject("directory");
            enqueue(items(dir, "child"), false, queue, seen);
        }
    }

    private void enqueue(JSONArray entries, boolean directories, ArrayDeque<String> queue, Set<String> seen)
            throws IOException, JSONException {
        for (int i = 0; i < entries.length(); ++i) {
            if (i % 50 == 0) api.check();
            JSONObject entry = entries.getJSONObject(i);
            if (directories || entry.optBoolean("isDir")) {
                String id = id(entry);
                if (seen.add(id)) queue.add(id);
                if (seen.size() > MAX_ENTRIES) throw tooLarge();
            } else song(entry, null);
        }
    }

    // En JSON, una respuesta vacía puede serializarse como {}, [] o null.
    private static JSONObject node(JSONObject response, String key) throws JSONException {
        Object value = response.get(key);
        if (value == JSONObject.NULL || value instanceof JSONArray && ((JSONArray) value).length() == 0)
            return new JSONObject();
        return response.getJSONObject(key);
    }

    private static JSONArray items(JSONObject node, String key) throws JSONException {
        if (node.isNull(key)) return new JSONArray();
        Object value = node.get(key);
        if (value instanceof JSONObject) return new JSONArray().put(value);
        return node.getJSONArray(key);
    }

    private static String identifier(JSONObject node, String field) throws IOException {
        Object value = node == null ? null : node.opt(field);
        if (!(value instanceof String || value instanceof Number)) return "";
        String id = value.toString();
        if (id.length() > 1024 || id.indexOf('\n') >= 0 || id.indexOf('\r') >= 0 || id.indexOf('\0') >= 0)
            throw new CatalogError("Subsonic ha devuelto un identificador no válido.");
        return id;
    }

    private static String id(JSONObject node) throws IOException {
        String id = identifier(node, "id");
        if (id.trim().isEmpty()) throw new CatalogError("Falta un identificador en el catálogo Subsonic.");
        return id;
    }

    private static String text(JSONObject node, String key) {
        if (node == null || node.isNull(key)) return "";
        String value = node.optString(key).replace('\n', ' ').replace('\r', ' ').replace('\0', ' ').trim();
        if (value.length() <= 400) return value;
        return value.substring(0, Character.isHighSurrogate(value.charAt(399)) ? 399 : 400);
    }

    private static String label(JSONObject node, String key) {
        String name = text(node, key);
        JSONArray array = node.optJSONArray(key + "s");
        return name.isEmpty() && array != null ? text(array.optJSONObject(0), "name") : name;
    }

    private void song(JSONObject row, JSONObject album) throws IOException, JSONException {
        if (row.optBoolean("isDir") || row.optBoolean("isVideo") || "video".equals(row.optString("type"))
                || "podcast".equals(row.optString("type"))) return;
        String subId = id(row);
        String key = "s" + Catalog.hash(scope + "\n" + subId);
        if (tracks.containsKey(key)) return;
        String title = text(row, "title"), artist = label(row, "artist"), name = text(row, "album");
        String genre = Catalog.genre(label(row, "genre")), cover = identifier(row, "coverArt");
        int year = row.optInt("year"), bpm = row.optInt("bpm");
        if (album != null) {
            if (artist.isEmpty()) artist = label(album, "artist");
            if (name.isEmpty()) name = text(album, "name");
            if (genre.isEmpty()) genre = Catalog.genre(label(album, "genre"));
            if (cover.isEmpty()) cover = identifier(album, "coverArt");
            if (year == 0) year = album.optInt("year");
        }
        long ms = Math.round(1000 * row.optDouble("duration", 0));
        JSONObject track = new JSONObject().put("id", key).put("src", "subsonic").put("scope", scope)
                .put("subId", subId).put("cover", cover).put("title", title.isEmpty() ? "Sin título" : title)
                .put("artist", artist).put("album", name).put("genre", genre)
                .put("trackNumber", Catalog.trackNumber(text(row, "track"), false))
                .put("duration", Math.max(0, Math.min(ms, Integer.MAX_VALUE)));
        if (year > 0 && year < 10000) track.put("year", year);
        if(row.optLong("size")>0)track.put("size",row.optLong("size"));
        // La longitud del original no se puede usar en Cast con una
        // transcodificación. No almacenar URLs o rutas de los archivos.
        for (String field : new String[]{"contentType", "suffix", "transcodedContentType", "transcodedSuffix"}) {
            String value = text(row, field);
            if (!value.isEmpty() && value.length() <= 96) track.put(field, value);
        }
        String updated=text(row,"changed");
        if(!updated.isEmpty())track.put("modified",updated);
        if (bpm > 0 && bpm < 1000) track.put("bpm", bpm);
        bytes += 1 + track.toString().getBytes(StandardCharsets.UTF_8).length;
        if (bytes > MAX_BYTES) throw tooLarge();
        tracks.put(key, track);
        report(false);
    }

    private void report(boolean page) {
        int count = tracks.size();
        if (count > reported && (page || count - reported >= 100)) {
            reported = count;
            if (progress != null) progress.count(count);
        }
    }
}
