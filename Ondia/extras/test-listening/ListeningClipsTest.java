package es.ivsu.ondia;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;
import org.json.*;

/** Ejecutar con history_upgrade.py. El historial y todas las consultas usan SQLite en disco. */
public class ListeningClipsTest {
    private static long serial;
    private static void plays(ListeningLog log, String id, String artist, String genre, int count,
                              int ms) throws Exception {
        JSONArray rows = new JSONArray();
        for (int i = 0; i < count; i++) {
            rows.put(new JSONObject().put("visit", "visit" + (++serial)).put("id", id)
                .put("title", "Tema " + id).put("artist", artist).put("genre", genre)
                .put("at", 1766900000000L + serial).put("ms", ms));
        }
        log.merge(rows);
    }

    private static JSONObject query(ListeningLog log, String mode, int page, boolean clear) throws Exception {
        CompletableFuture<JSONObject> reply = new CompletableFuture<>();
        log.query(new JSONObject().put("request", "clips").put("mode", mode)
            .put("page", page).put("clear", clear), reply::complete);
        JSONObject result = reply.get(5, TimeUnit.SECONDS);
        assert !result.has("error") : result;
        assert result.has("clips") == (page == 0) : result;
        return result;
    }

    private static List<String> ids(JSONArray clips, int i) throws Exception {
        JSONArray values = clips.getJSONArray(i);
        List<String> ids = new ArrayList<>();
        for (int j = 0; j < values.length(); j++) {
            assert values.get(j) instanceof String;
            String id = values.getString(j);
            assert !id.isEmpty() && !ids.contains(id) : values;
            ids.add(id);
        }
        assert ids.size() <= 8 : ids;
        return ids;
    }

    private static List<String> selected(JSONArray clips) throws Exception {
        assert clips.length() == 5 : clips;
        List<String> result = new ArrayList<>();
        for (int i = 0; i < 5; i++) result.add(ids(clips, i).get(0));
        return result;
    }

    public static void main(String[] args) throws Exception {
        ListeningLog log = new ListeningLog(new Context());
        try {
            assert query(log, "recent", 0, false).getJSONArray("clips").toString().equals("[[],[],[],[],[]]");
            plays(log, "a", "Mar", "Soul", 5, 4000);
            JSONArray clips = query(log, "recent", 0, false).getJSONArray("clips");
            assert selected(clips).equals(List.of("a", "a", "a", "a", "a")) : clips;
            plays(log, "b", "Mar", "Soul", 1, 2000);
            clips = query(log, "id", 0, false).getJSONArray("clips");
            assert selected(clips).equals(List.of("b", "a", "b", "a", "b")) : clips;
            assert ids(clips, 1).equals(List.of("a"));
            plays(log, "c", "Mar", "Soul", 1, 2000);
            plays(log, "d", "Mar", "Soul", 1, 2000);
            clips = query(log, "id", 0, false).getJSONArray("clips");
            assert new HashSet<>(selected(clips)).size() == 4 : clips;
            assert java.util.Collections.frequency(selected(clips), "a") == 1 : clips;

            // La canción con más tiempo es la única alternativa del artista. Reservarla
            // para esa historia permite usar cinco temas distintos.
            query(log, "recent", 0, true);
            String artist = "M.' 旅行 ? 🎸", genre = "R'n'B %_";
            plays(log, "a", artist, genre, 17, 1000);
            plays(log, "b", artist, "Indie", 4, 60000);
            plays(log, "c", "Jara", genre, 3, 30000);
            plays(log, "d", "Rosa", "Rock", 2, 22000);
            plays(log, "e", "Mar", "Pop", 1, 10000);
            clips = query(log, "artist", 0, false).getJSONArray("clips");
            assert selected(clips).equals(List.of("e", "a", "b", "c", "d")) : clips;
            assert ids(clips, 2).equals(List.of("b", "a")) : clips;
            assert ids(clips, 3).equals(List.of("c", "a")) : clips;
            // Se usa la etiqueta elegida al escuchar aunque el archivo indique otra.
            JSONObject song = new JSONObject().put("id", "x").put("artist", "Luz")
                .put("title", "Otro").put("genre", "Folk");
            log.sample(song, 0, genre);
            SystemClock.now += 1300;
            log.sample(song, 1300, genre);
            log.end();
            clips = query(log, "genre", 0, false).getJSONArray("clips");
            assert ids(clips, 3).equals(List.of("c", "x", "a")) : clips;
            assert !ids(clips, 4).contains("x") : clips;

            // Ningún tema del artista o género ganador aparece en el top 5 ni
            // en la primera página del historial. Los suplentes proceden del grupo real.
            query(log, "recent", 0, true);
            for (int i = 0; i < 11; i++) plays(log, "g" + i, artist, genre, 6, 25000);
            for (int i = 0; i < 5; i++) plays(log, "t" + i, "Luz", "Folk", 10 + i, 2000);
            String snapshot = log.snapshot().toString();
            JSONObject first = query(log, "recent", 0, false);
            clips = first.getJSONArray("clips");
            assert new HashSet<>(selected(clips)).size() == 5 : clips;
            assert ids(clips, 1).equals(List.of("t4"));
            for (int i : new int[]{0, 2, 3}) {
                assert ids(clips, i).size() == 8 : clips;
                assert ids(clips, i).stream().allMatch(id -> id.startsWith("g")) : clips;
                assert !selected(clips).contains(ids(clips, i).get(1)) : clips;
            }
            assert new HashSet<>(ids(clips, 4)).equals(java.util.Set.of("t0", "t1", "t2", "t3", "t4"));
            assert ids(clips, 4).get(4).equals("t4") : clips;
            for (String mode : List.of("artist", "genre", "id", "recent")) {
                assert clips.toString().equals(query(log, mode, 0, false).getJSONArray("clips").toString());
                query(log, mode, 1, false);
            }
            assert log.snapshot().toString().equals(snapshot);
            assert query(log, "recent", 0, true).getJSONArray("clips").toString().equals("[[],[],[],[],[]]");
            System.out.println("OK · Wrapped en SQLite, variedad, suplentes, top 5, géneros corregidos y paginación");
        } finally {
            log.finish();
        }
    }
}
