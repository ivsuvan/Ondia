package es.ivsu.ondia;

import java.util.Random;
import org.json.JSONObject;
import es.ivsu.ondia.RadioDJ.Policy;
import es.ivsu.ondia.RadioDJ.Song;

/** Pruebas JVM de la política real de la app. Sin síntesis, sin llamadas a la API. */
public class TestDJ {
    private static int checks;
    private static void verify(boolean ok, String label) {
        if (!ok) throw new AssertionError(label);
        checks++;
    }

    private static Song song(int n, String artist, String album, long duration) throws Exception {
        return new Song(new JSONObject().put("id", "idprivado-" + n).put("title", "Pista " + n)
                .put("artist", artist).put("album", album).put("duration", duration)
                .put("file", "/documentos/música").put("url", "http://privado"));
    }

    public static void main(String[] args) throws Exception {
        Policy p = new Policy(new Random(5));
        Song a = song(1, "Norte", "Mapa", 200000), b = song(2, "Sur", "Luz", 180000);
        Song c = song(3, "Norte", "Mapa", 60000), d = song(4, "Artista desconocido", "<unknown>", 0);
        verify(d.artist.isEmpty() && d.album.isEmpty(), "Sin leer marcadores vacíos");
        JSONObject publicTrack = (JSONObject) Song.json(a);
        verify(publicTrack.length() == 3 && publicTrack.has("title") && publicTrack.has("artist")
                && publicTrack.has("album"), "Solo tres datos musicales");
        verify(Song.json(null) == JSONObject.NULL, "Nulos");
        verify(Song.sameArtist(a, c) && !Song.sameArtist(a, b) && !Song.sameArtist(d, d), "Continuidad");
        verify(!p.due(a, null), "Sin pista de destino");
        for (int n = 1; n <= 30; n++) {
            p.configure("fixed", n, 2, 5, true);
            for (int i = 0; i < 400; i++) {
                boolean due = p.due(a, b);
                verify(due == (i % n == 0), "Intervalo fijo " + n + " en " + i);
                p.add(a.duration);
                if (due) p.heard(a.duration);
            }
        }
        p.configure("random", 3, 2, 5, true);
        boolean[] seen = new boolean[6];
        int previous = 0;
        for (int i = 0; i < 1000; i++) {
            boolean due = p.due(a, b);
            verify(due == p.due(a, b), "Predecir sin volver a tirar los dados");
            p.add(b.duration);
            if (due) {
                if (i > 0) {
                    int gap = i - previous;
                    verify(gap >= 2 && gap <= 5, "Límite aleatorio");
                    seen[gap] = true;
                }
                previous = i;
                p.heard(b.duration);
            }
        }
        verify(seen[2] && seen[3] && seen[4] && seen[5], "Todo el intervalo aleatorio");
        p.configure("random", 1, 0, -4, true);
        verify(p.goal == 1, "Rango degenerado");
        p.configure("smart", 2, 1, 2, true);
        verify(p.due(null, a), "Saludo inicial");
        p.add(a.duration);
        verify(p.due(a, b), "Entrada pospuesta si no se oyó el saludo");
        p.heard(a.duration);
        verify(!p.due(a, b), "Sin interrupciones consecutivas en automático");
        p.add(b.duration);
        verify(p.due(a, b), "Cambio de artista");
        verify(!p.due(a, c), "Se conserva la continuidad del álbum");
        p.add(a.duration);
        p.heard(a.duration);
        p.add(b.duration);
        verify(!p.due(a, b), "Tras una pausa corta se deja más aire");
        p.add(b.duration);
        verify(p.due(a, b), "Se recupera tras una pista adicional");
        p.reset(); p.add(50000); p.heard(50000); p.add(50000);
        verify(!p.due(a, b), "Pistas breves");
        for (int i = 0; i < 4; i++) p.add(c.duration);
        verify(p.due(a, c), "Límite en automático");
        verify(!p.due(a, a), "Sin repeticiones de tema en modo automático");
        p.reset(); p.add(450000); p.heard(450000); p.add(420000);
        verify(p.due(a, song(5, "Norte", "Otro", 120000)), "Adaptación a pistas largas");
        System.out.println("OK · " + checks + " comprobaciones de programación y metadatos.");
    }
}
