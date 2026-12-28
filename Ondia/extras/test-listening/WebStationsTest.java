package es.ivsu.ondia;

import java.net.URL;
import java.net.URLConnection;
import java.net.URLStreamHandler;
import java.net.URLDecoder;
import java.util.HashMap;
import java.util.Map;
import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

// Aísla la persistencia de Android. Se compila el WebStations.java de la aplicación.
final class CollectionStore {
    static void put(JSONObject obj, String key, Object value) {
        try { obj.put(key, value); } catch (JSONException ignored) {}
    }
}

public final class WebStationsTest {
    private static Map<String, String> parameters(JSONObject cmd) throws Exception {
        Map<String, String> params = new HashMap<>();
        for (String pair : WebStations.parameters(cmd).split("&")) {
            String[] parts = pair.split("=", 2);
            assert parts.length == 2 : pair;
            String value = URLDecoder.decode(parts[1], "UTF-8");
            assert params.put(parts[0], value) == null : "Parámetro duplicado: " + parts[0];
        }
        return params;
    }

    private static void rejected(String key, Object value) throws Exception {
        JSONObject bad = new JSONObject().put("request", "prueba").put(key, value);
        try {
            WebStations.parameters(bad);
            throw new AssertionError("Filtro inválido aceptado: " + key);
        } catch (IllegalArgumentException expected) {
            JSONObject response = WebStations.search(bad);
            assert response.getString("request").equals("prueba");
            assert !response.getString("error").isEmpty();
        }
    }

    private static void filters() throws Exception {
        JSONObject cmd = new JSONObject().put("country", "").put("query", "  ").put("genre", "");
        Map<String, String> all = parameters(cmd);
        assert !all.containsKey("countrycode") && !all.containsKey("tag") && !all.containsKey("name");
        assert all.get("hidebroken").equals("true") && all.get("is_https").equals("true");
        assert all.get("offset").equals("0");
        assert Integer.parseInt(all.get("limit")) == WebStations.PAGE_SIZE;

        cmd.put("country", " es ").put("genre", "r&b").put("query", "  Música + Tú #1  ").put("offset", 50);
        Map<String, String> es = parameters(cmd);
        assert es.get("countrycode").equals("ES");
        assert es.get("tag").equals("r&b");
        assert es.get("name").equals("Música + Tú #1");
        assert es.get("offset").equals("50");
        assert es.size() == all.size() + 3;
        rejected("country", "ES&name=x");
        rejected("genre", "a".repeat(65));
        rejected("query", "a".repeat(121));
        rejected("offset", -1);
        rejected("offset", 100001);
    }

    private static void stations() throws Exception {
        String audio = "https://radio.example.invalid/aac?a=1&b=2";
        String plain = "http://radio.example.invalid/audio.mp3";
        assert WebStations.valid(audio);
        assert WebStations.valid("HTTPS://radio.example.invalid:8400/live");
        for (String url : new String[]{null, "", plain, "https:///sin-host", "file:///audio",
                "https://user:pass@example.invalid/live", "https://example.invalid/" + "a".repeat(2048)})
            assert !WebStations.valid(url);

        JSONArray page = new JSONArray()
            .put(new JSONObject().put("name", "  Éxitos  ").put("url_resolved", audio)
                .put("url", plain).put("countrycode", " es ").put("codec", " AAC ")
                .put("tags", "r&b,soul").put("bitrate", 128))
            .put(new JSONObject().put("name", "Jazz").put("url_resolved", plain)
                .put("url", "https://radio.example.invalid/jazz").put("tags", "a".repeat(300)))
            .put(new JSONObject().put("name", "  ").put("url", audio))
            .put(new JSONObject().put("name", JSONObject.NULL).put("url", audio))
            .put(new JSONObject().put("name", "HTTP").put("url", plain))
            .put(JSONObject.NULL);
        JSONObject result = new JSONObject().put("request", "abc");
        WebStations.parse(page, result);
        JSONArray rows = result.getJSONArray("rows");
        assert result.getString("request").equals("abc");
        assert rows.length() == 2 && result.getInt("next") == 0;
        JSONObject row = rows.getJSONObject(0);
        assert row.getString("name").equals("Éxitos") && row.getString("url").equals(audio);
        assert row.getString("country").equals("ES") && row.getString("codec").equals("AAC");
        assert row.getInt("bitrate") == 128 && row.getString("tags").equals("r&b,soul");
        assert rows.getJSONObject(1).getString("url").endsWith("/jazz");
        assert rows.getJSONObject(1).getString("tags").length() == 256;

        // El directorio pagina por filas recibidas, incluso si varias se descartan.
        while (page.length() < WebStations.PAGE_SIZE) page.put(new JSONObject());
        WebStations.parse(page, result);
        assert result.getInt("next") == WebStations.PAGE_SIZE && result.getJSONArray("rows").length() == 2;
        WebStations.parse(new JSONArray(), result);
        assert result.getInt("next") == 0 && result.getJSONArray("rows").length() == 0;
    }

    public static void main(String[] args) throws Exception {
        // Si un filtro mal formado llegara a disparar una petición, fallar antes de acceder a la red.
        URL.setURLStreamHandlerFactory(protocol -> protocol.equals("https") ? new URLStreamHandler() {
            protected URLConnection openConnection(URL u) { throw new AssertionError("Petición imprevista"); }
        } : null);
        filters();
        stations();
        JSONObject countries = WebStations.countries();
        assert countries.getString("ES").equals("España") && countries.getString("DE").equals("Alemania");
        System.out.println("OK · países, géneros, acentos, filtros inválidos, HTTPS y paginación");
    }
}
