package es.ivsu.ondia;

import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import java.io.IOException;
import java.net.HttpURLConnection;
import java.net.InetSocketAddress;
import java.net.URLDecoder;
import java.security.MessageDigest;
import java.util.HashMap;
import java.util.Map;
import java.util.Queue;
import java.util.concurrent.ConcurrentLinkedQueue;
import static java.nio.charset.StandardCharsets.UTF_8;
import org.json.JSONObject;

/** Ensayo en JVM con credenciales inventadas. Solo se abre un puerto efímero en loopback. */
public final class TestSubsonicClient {
    private static final String PATH = "/nextcloud/index.php/apps/music/subsonic";
    private static final String USER = "Música + 1", SECRET = "ensayo +/á&%=#";
    private static int checks;
    private static void check(boolean ok, String label) {
        if (!ok) throw new AssertionError(label);
        ++checks;
    }

    private interface Action { void run() throws Exception; }
    private static void invalid(Action action) throws Exception {
        try {
            action.run();
            throw new AssertionError("Configuración no válida aceptada");
        } catch (IllegalArgumentException ex) {
            check(!ex.toString().contains(SECRET), "Error de configuración sin secretos");
        }
    }

    private static void rejects(Action action) throws Exception {
        try {
            action.run();
            throw new AssertionError("Se esperaba un error de protocolo");
        } catch (IOException ex) {
            check(!ex.toString().contains("ensayo"), "Error sin información sensible");
        }
    }

    private static void settings() throws Exception {
        String base = "https://music.example" + PATH;
        for (String address : new String[]{"music.example" + PATH, base + "/", base + "/rest", base + "/rest/ping.view"}) {
            SubsonicClient c = new SubsonicClient(address, "", "key", "", SECRET);
            check(base.equals(c.base) && base.equals(c.url), "Conservar la ruta de Music");
        }
        SubsonicClient c = new SubsonicClient(base, "8443", "key", "", SECRET);
        check(base.equals(c.url) && "8443".equals(c.port), "Campos independientes");
        check(c.base.equals("https://music.example:8443" + PATH), "Puerto de conexión");
        check(new SubsonicClient(c.base, "", "key", "", SECRET).base.equals(c.base), "Puerto dentro de la URL");
        String music="https://music.example:8443/nextcloud/index.php/apps/music/";
        check(new SubsonicClient.Endpoint(c.base + "/rest/ping.view", "").musicPage().equals(music),
                "Abrir Music conserva ruta y puerto integrados");
        check(new SubsonicClient.Endpoint("music.example:9456"+PATH+"/","8443").musicPage().equals(music),
                "Abrir Music respeta la prioridad del puerto separado");
        check(new SubsonicClient.Endpoint("music.example/apps/music/subsonic","443").musicPage()
                .equals("https://music.example/apps/music/"),"Instalación en la raíz y puerto estándar");
        check(new SubsonicClient.Endpoint("music.example", "").musicPage().isEmpty(),"Sin enlace en otros servidores");
        check(new SubsonicClient.Endpoint("http://127.0.0.1"+PATH,"").musicPage().isEmpty(),"Abrir Music exige HTTPS");
        invalid(() -> new SubsonicClient.Endpoint("", ""));
        invalid(() -> new SubsonicClient.Endpoint(base+"?apiKey=ensayo", ""));
        invalid(() -> new SubsonicClient.Endpoint("https://user:pass@music.example"+PATH, ""));
        for (String port : new String[]{"0", "-1", "65536", "44a", "1.5"})
            invalid(() -> new SubsonicClient(base, port, "key", "", SECRET));
        for (String address : new String[]{"", "https:///ruta", "https://yo:contraseña@music.example",
                "https://music.example/../musica", "https://music.example/%2e%2e/musica",
                "https://music.example/%2f", "https://music.example/%0a", base + "?apiKey=ensayo", base + "#perfil",
                "ftp://music.example", "http://music.example", "http://192.168.1.40", "https://music.example:65536"})
            invalid(() -> new SubsonicClient(address, "", "key", "", SECRET));
        invalid(() -> new SubsonicClient(base, "", "key", "", ""));
        invalid(() -> new SubsonicClient(base, "", "music", "", SECRET));
        invalid(() -> new SubsonicClient(base, "", "token", "", SECRET));
        invalid(() -> new SubsonicClient(base, "", "otro", USER, SECRET));
        invalid(() -> new SubsonicClient("http://music.example", "", "token", USER, SECRET));
        check(new SubsonicClient("http://192.168.1.40", "4040", "token", USER, SECRET)
                .base.equals("http://192.168.1.40:4040"), "Subsonic clásico en la red local");
    }

    private static String hex(byte[] input) {
        StringBuilder out = new StringBuilder();
        for (byte b : input) out.append(String.format("%02x", b & 0xff));
        return out.toString();
    }

    private static final class Request {
        final String path, query, method, contentType, body;
        Request(HttpExchange x) throws IOException {
            path = x.getRequestURI().getPath();
            query = x.getRequestURI().getRawQuery();
            method = x.getRequestMethod();
            contentType = x.getRequestHeaders().getFirst("Content-Type");
            body = new String(Net.read(x.getRequestBody(), 16384), UTF_8);
        }
        Map<String,String> params(String name, boolean post) throws Exception {
            check(path.equals(PATH + "/rest/" + name + ".view"), "Ruta de " + name);
            if (post) {
                check(method.equals("POST") && query == null, "Clave únicamente en el cuerpo");
                check(contentType != null && contentType.startsWith("application/x-www-form-urlencoded"), "Formulario");
            } else {
                check(method.equals("GET") && body.isEmpty() && query != null, "Subsonic clásico");
            }
            Map<String,String> params = new HashMap<>();
            for (String pair : (post ? body : query).split("&")) {
                String[] parts = pair.split("=", 2);
                check(parts.length == 2 && params.put(URLDecoder.decode(parts[0], "UTF-8"),
                    URLDecoder.decode(parts[1], "UTF-8")) == null, "Campo único");
            }
            check("json".equals(params.get("f")) && "Ondia".equals(params.get("c")) && params.containsKey("v"),
                "Formato y protocolo");
            return params;
        }
    }

    private static final class Music implements AutoCloseable {
        final HttpServer server;
        final Queue<Request> requests = new ConcurrentLinkedQueue<>();
        final String base;
        volatile String reply = "ok";
        Music() throws IOException {
            server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
            base = "http://127.0.0.1:" + server.getAddress().getPort() + PATH;
            server.createContext("/", this::handle);
            server.start();
        }
        private void handle(HttpExchange exchange) throws IOException {
            try {
                Request request = new Request(exchange);
                requests.add(request);
                String data = "{\"subsonic-response\":{\"status\":\"ok\",\"version\":\"1.16.1\"";
                if (request.path.endsWith("/tokenInfo.view"))
                    data += ",\"tokenInfo\":{\"username\":\"" + USER + "\"}";
                data += "}}";
                int status = 200;
                if ("fail".equals(reply))
                    data = "{\"subsonic-response\":{\"status\":\"failed\",\"error\":{\"code\":44,\"message\":\"ensayo\"}}}";
                if ("html".equals(reply)) data = "<html>ensayo</html>";
                if ("throttle".equals(reply)) status = 429;
                if ("unsupported".equals(reply) && request.path.endsWith("/tokenInfo.view")) status = 404;
                if ("redirect".equals(reply)) {
                    status = 307;
                    exchange.getResponseHeaders().set("Location", base + "/otra");
                    reply = "ok";
                }
                byte[] bytes = data.getBytes(UTF_8);
                exchange.getResponseHeaders().set("Content-Type", "application/json");
                exchange.sendResponseHeaders(status, bytes.length);
                exchange.getResponseBody().write(bytes);
            } finally { exchange.close(); }
        }
        @Override public void close() { server.stop(0); }
    }

    private static void parallelRequests(Music music, SubsonicClient key) throws Exception {
        // El reproductor puede preparar audio y portada a la vez y enviarlos en orden inverso.
        HttpURLConnection stream = key.open("stream", "id", "track-9", "format", "raw");
        try {
            stream.setRequestProperty("Range", "bytes=0-63");
            key.cover("album-8", 4096);
            key.send(stream);
            check(stream.getResponseCode() == 200, "Petición de flujo");
            Net.read(stream.getInputStream(), 4096);
        } finally { stream.disconnect(); }
        Map<String,String> art = music.requests.remove().params("getCoverArt", true);
        Map<String,String> audio = music.requests.remove().params("stream", true);
        check("album-8".equals(art.get("id")) && SECRET.equals(art.get("apiKey")), "Clave de portada");
        check("track-9".equals(audio.get("id")) && SECRET.equals(audio.get("apiKey")), "Clave de audio");
    }

    private static void exercise(Music music) throws Exception {
        SubsonicClient key = new SubsonicClient(music.base, "", "key", "", SECRET);
        key.authenticate();
        JSONObject result = key.call("search3", "query", "", "artist", "Á & B + 1");
        check("ok".equals(result.getString("status")), "Respuesta interior");
        for (String name : new String[]{"ping","tokenInfo","search3"}) {
            Map<String,String> p = music.requests.remove().params(name, true);
            check(SECRET.equals(p.get("apiKey")) && !p.containsKey("u") && !p.containsKey("p")
                && !p.containsKey("t") && !p.containsKey("s"), "Una sola forma de autenticación");
            if ("search3".equals(name))
                check("".equals(p.get("query")) && "Á & B + 1".equals(p.get("artist")), "Formulario UTF-8 y consulta vacía");
        }
        SubsonicClient renewed = new SubsonicClient(music.base, "", "key", "", "otra-clave");
        renewed.authenticate();
        check(key.scope().equals(renewed.scope()) && !key.scope().contains("ensayo"), "Ámbito estable al renovar la clave");
        music.requests.clear();
        JSONObject track = new JSONObject().put("src", "subsonic").put("scope", key.scope()).put("subId", "track-9");
        check(renewed.matches(track) && key.copy().matches(track), "Acceso al mismo catálogo");
        check(!new SubsonicClient(music.base, "", "music", "otra-cuenta", SECRET).matches(track),
                "Aislamiento de usuarios");
        check(!new SubsonicClient(music.base + "/otra", "", "music", USER, SECRET).matches(track),
                "Aislamiento por ruta");
        check(!key.matches(track.put("src","local")), "Respetar el origen local");
        parallelRequests(music, key);

        SubsonicClient password = new SubsonicClient(music.base, "", "music", USER, SECRET);
        password.authenticate();
        Map<String,String> p = music.requests.remove().params("ping", true);
        check(USER.equals(p.get("u")) && ("enc:" + hex(SECRET.getBytes(UTF_8))).equals(p.get("p"))
                && !p.containsKey("apiKey") && !p.containsKey("t"), "Clave de Music con usuario");

        SubsonicClient classic = new SubsonicClient(music.base, "", "token", USER, SECRET);
        classic.authenticate();
        classic.call("ping");
        String previousSalt = "";
        for (int i = 0; i < 2; i++) {
            p = music.requests.remove().params("ping", false);
            String salt = p.get("s");
            check(salt != null && !salt.equals(previousSalt), "Sal distinta en cada petición");
            previousSalt = salt;
            String token = hex(MessageDigest.getInstance("MD5").digest((SECRET + salt).getBytes(UTF_8)));
            check(USER.equals(p.get("u")) && token.equals(p.get("t")) && !p.containsKey("p")
                && !p.containsKey("apiKey"), "Token Subsonic");
        }

        music.reply = "fail";
        try {
            key.call("ping");
            throw new AssertionError("El HTTP 200 no garantiza la autenticación");
        } catch (SubsonicClient.Failure e) {
            check(e.code == 44 && !e.toString().contains("ensayo"), "Error de API filtrado");
        }
        music.reply = "throttle";
        try {
            key.call("ping");
            throw new AssertionError("El servidor ha limitado las consultas");
        } catch (SubsonicClient.Failure e) {
            check(e.code == 429, "Propagar el código HTTP");
        }
        music.reply = "unsupported";
        SubsonicClient noInfo = new SubsonicClient(music.base, "", "key", "", SECRET);
        noInfo.authenticate();
        check(noInfo.scope().equals(noInfo.copy().scope()) && !noInfo.scope().contains("ensayo"),
            "Cuenta estable aunque no haya tokenInfo");
        music.reply = "html";
        rejects(() -> key.call("ping"));
        music.requests.clear();
        music.reply = "redirect";
        rejects(() -> key.call("ping"));
        check(music.requests.size() == 1, "No reenviar la clave al recibir una redirección");
        key.cancel();
        rejects(key::check);
        rejects(() -> key.call("ping"));
        check(music.requests.size() == 1, "Cancelar antes de abrir la conexión");
    }

    public static void main(String[] args) throws Exception {
        settings();
        try (Music server = new Music()) { exercise(server); }
        System.out.println("OK · " + checks + " comprobaciones de conexión Subsonic en loopback.");
    }
}
