package es.ivsu.ondia;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.SocketTimeoutException;
import java.net.URL;
import java.net.UnknownHostException;
import java.nio.charset.StandardCharsets;
import java.security.cert.Certificate;
import java.util.ArrayDeque;
import java.util.Arrays;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;
import java.util.zip.GZIPOutputStream;
import javax.net.ssl.HttpsURLConnection;
import javax.net.ssl.SSLHandshakeException;

/** Respuestas HTTPS simuladas. El test no utiliza cuentas, ficheros privados ni solicitudes de pago. */
public final class TestElevenVoice {
    private static final String KEY = "fake-api-key-for-tests";
    private static final String ID = "VozPrueba123";
    private static final String MODEL = "eleven_multilingual_v2";
    private static final String TEXT = "¿Te apuntas a dos canciones más?";
    private static final String HOST = "https://api.elevenlabs.io";
    private static final String SPEECH = "/v1/text-to-speech/" + ID + "?output_format=mp3_44100_128";
    private static final String CATALOG = "/v2/voices?page_size=100&include_total_count=false";
    private static int checks;
    private static void check(boolean test) {
        checks++;
        if (!test) throw new AssertionError("Fallo en comprobación " + checks);
    }

    private static class Fake extends HttpsURLConnection {
        final ByteArrayOutputStream upload = new ByteArrayOutputStream();
        final byte[] response;
        int status = 200;
        long declared;
        volatile boolean disconnected;
        IOException failure;
        Fake(String path, byte[] bytes) throws Exception {
            super(new URL(HOST + path));
            response = bytes;
            declared = bytes.length;
        }
        Fake(String path, JSONObject json) throws Exception {
            this(path, json.toString().getBytes(StandardCharsets.UTF_8));
        }
        @Override public int getResponseCode() throws IOException {
            check(!getInstanceFollowRedirects() && !getUseCaches());
            check(getReadTimeout() > 0 && getConnectTimeout() > 0);
            check(getRequestProperty("Accept-Encoding") == null);
            check(KEY.equals(getRequestProperty("xi-api-key")));
            check(getRequestProperty("Authorization") == null && getRequestProperty("x-magnific-api-key") == null);
            check(!url.toString().contains(KEY));
            if (failure != null) throw failure;
            return status;
        }
        @Override public String getHeaderField(String name) { return "https://elsewhere.invalid/" + KEY; }
        @Override public long getContentLengthLong() { return declared; }
        @Override public InputStream getInputStream() { return new ByteArrayInputStream(response); }
        @Override public InputStream getErrorStream() { return new ByteArrayInputStream(response); }
        @Override public OutputStream getOutputStream() { return upload; }
        @Override public void connect() {}
        @Override public void disconnect() { disconnected = true; }
        @Override public boolean usingProxy() { return false; }
        @Override public String getCipherSuite() { return null; }
        @Override public Certificate[] getLocalCertificates() { return null; }
        @Override public Certificate[] getServerCertificates() { return null; }
    }

    private static ElevenVoice.Request request(Fake... stubs) {
        ArrayDeque<Fake> queue = new ArrayDeque<>(Arrays.asList(stubs));
        return new ElevenVoice.Request(url -> {
            check(!queue.isEmpty());
            Fake stub = queue.removeFirst();
            check(url.toExternalForm().equals(stub.getURL().toExternalForm()));
            return stub;
        });
    }

    private interface Call { void run() throws Exception; }
    private static void fails(String reason, Call call) throws Exception {
        try {
            call.run();
            throw new AssertionError("Debió fallar");
        } catch (ElevenVoice.Failure e) {
            check(e.getMessage().contains(reason));
            check(!e.getMessage().contains(KEY) && !e.getMessage().contains("https://"));
        }
    }

    private static byte[] audio(boolean tags) {
        int start = tags ? 12 : 0;
        byte[] file = new byte[start + 834];
        if (tags) {
            file[0] = 'I'; file[1] = 'D'; file[2] = '3';
            file[3] = 4; file[9] = 2;
        }
        for (int i = start; i < file.length; i += 417) {
            file[i] = (byte) 0xff; file[i + 1] = (byte) 0xfb; file[i + 2] = (byte) 0x90;
        }
        return file;
    }

    private static void testSpeech() throws Exception {
        for (String model : new String[]{MODEL, "eleven_v3", "eleven_v4", "eleven_flash_v2_5"}) {
            byte[] file = audio(model.equals(MODEL));
            Fake c = new Fake(SPEECH, file);
            byte[] result = request(c).generate(KEY, " [excited] " + TEXT + "\n ", model, ID);
            check(c.disconnected && c.getRequestMethod().equals("POST"));
            check(Arrays.equals(result, file));
            check(c.getRequestProperty("Content-Type").startsWith("application/json"));
            String encoded = c.upload.toString("UTF-8");
            check(!encoded.contains(KEY));
            JSONObject body = new JSONObject(encoded);
            check(body.length() == 2 && TEXT.equals(body.getString("text")) && model.equals(body.getString("model_id")));
        }
        for (String id : new String[]{"", null, "../voice", "x/y", "voice?api-key", "voice#1", "sk_test", KEY, "voz\n"})
            fails("voz", () -> request().generate(KEY, TEXT, MODEL, id));
        fails("modelo", () -> request().generate(KEY, TEXT, "v4", ID));
        fails("guion", () -> request().generate(KEY, "[pause]", MODEL, ID));
        fails("guion", () -> request().generate(KEY, TEXT + KEY, MODEL, ID));
        fails("guion", () -> request().generate(KEY, "Texto sk-secret123", MODEL, ID));
        fails("guion", () -> request().generate(KEY, "https://ejemplo.invalid", MODEL, ID));
        fails("clave", () -> request().generate("", TEXT, MODEL, ID));
        fails("clave", () -> request().voices("secret\r\nInjected: xx"));
    }

    private static void testVoices() throws Exception {
        JSONObject one = new JSONObject().put("voice_id", ID).put("name", "Lola")
                .put("preview_url", "https://ejemplo.invalid/protegida")
                .put("labels", new JSONObject().put("language", "es").put("accent", "Colombia"));
        JSONObject two = new JSONObject().put("voice_id", "Voz_2").put("name", "Mi voz").put("category","cloned")
                .put("verified_languages", new JSONArray().put(new JSONObject().put("language", "en").put("locale", "en-US"))
                        .put(new JSONObject().put("language", "es").put("locale", "es-ES").put("accent", "Castilian")));
        JSONObject three = new JSONObject().put("voice_id", "Voz-3").put("name", KEY);
        JSONObject page = new JSONObject().put("has_more", true).put("total_count", 1)
                .put("next_page_token", "x/+?=1&z").put("voices", new JSONArray().put(one).put(three));
        JSONObject last = new JSONObject().put("has_more", false).put("voices",
                new JSONArray().put(two).put(one).put(new JSONObject().put("voice_id", "../wrong")).put("otro"));
        Fake a = new Fake(CATALOG, page);
        Fake b = new Fake(CATALOG + "&next_page_token=x%2F%2B%3F%3D1%26z", last);
        ElevenVoice.Request complete = request(a,b);
        JSONArray result = complete.voices(KEY);
        check(complete.catalogWarning().isEmpty());
        check(a.disconnected && b.disconnected && a.upload.size() == 0 && b.upload.size() == 0);
        check(a.getRequestMethod().equals("GET") && b.getRequestMethod().equals("GET"));
        check(result.length() == 3 && !result.toString().contains(KEY) && !result.toString().contains("preview_url"));
        JSONObject first = result.getJSONObject(0);
        check(first.length() == 5 && first.getString("name").equals("Mi voz") && first.getString("id").equals("Voz_2"));
        check(first.getString("language").equals("es-ES") && first.getString("category").equals("cloned"));
        check(result.getJSONObject(1).getString("accent").equals("Colombia"));
        check(result.getJSONObject(2).getString("name").equals("Voz-3"));
        ElevenVoice.Request repeated = request(new Fake(CATALOG, page), new Fake(b.getURL().getFile(), page));
        check(repeated.voices(KEY).length() == 2 && repeated.catalogWarning().contains("parcial"));
        Fake limit = new Fake(b.getURL().getFile(), new JSONObject().put("detail", KEY));
        limit.status = 429;
        ElevenVoice.Request throttled = request(new Fake(CATALOG, page), limit);
        check(throttled.voices(KEY).length() == 2 && throttled.catalogWarning().contains("HTTP 429"));
        check(!throttled.catalogWarning().contains(KEY));
        Fake offline = new Fake(b.getURL().getFile(), page);
        offline.failure = new SocketTimeoutException(KEY);
        ElevenVoice.Request late = request(new Fake(CATALOG, page), offline);
        check(late.voices(KEY).length() == 2 && late.catalogWarning().contains("tardado"));
        page.remove("next_page_token");
        ElevenVoice.Request missing = request(new Fake(CATALOG, page));
        check(missing.voices(KEY).length() == 2 && missing.catalogWarning().contains("parcial"));
        JSONObject noVoices = new JSONObject().put("has_more", true).put("voices", new JSONArray());
        fails("página", () -> request(new Fake(CATALOG, noVoices)).voices(KEY));
        fails("catálogo", () -> request(new Fake(CATALOG, new JSONObject())).voices(KEY));
        check(request(new Fake(CATALOG, new JSONObject().put("voices", new JSONArray()))).voices(KEY).length() == 0);
    }

    private static byte[] gzip(byte[] bytes) throws Exception {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        try (GZIPOutputStream g = new GZIPOutputStream(out)) { g.write(bytes); }
        return out.toByteArray();
    }

    private static void testMobileCatalog() throws Exception {
        JSONArray voices = new JSONArray()
                .put(new JSONObject().put("voice_id", "es")
                        .put("labels", new JSONObject().put("language", "es")))
                .put(new JSONObject().put("voice_id", "espana")
                        .put("labels", new JSONObject().put("locale", "es-ES")))
                .put(new JSONObject().put("voice_id", "mia").put("category","generated"))
                .put(new JSONObject().put("voice_id", "ingles").put("labels", new JSONObject().put("language", "en")))
                .put(new JSONObject().put("voice_id", "mia_es").put("category","professional")
                        .put("labels", new JSONObject().put("language", "es").put("accent", "España")));
        byte[] body = ("\ufeff" + new JSONObject().put("voices", voices)).getBytes(StandardCharsets.UTF_8);
        String[] sequence = {"mia_es","mia","espana","es","ingles"};
        for (byte[] bytes : new byte[][]{body, gzip(body)}) {
            ElevenVoice.Request req = request(new Fake(CATALOG, bytes));
            JSONArray result = req.voices(KEY);
            check(req.catalogWarning().isEmpty() && result.length() == sequence.length);
            for (int i = 0; i < sequence.length; i++) check(result.getJSONObject(i).getString("id").equals(sequence[i]));
        }
        // La respuesta comprimida cabe en el límite, pero no la página expandida.
        Fake large = new Fake(CATALOG, gzip(new byte[4*1024*1024 + 1]));
        Fake reduced = new Fake(CATALOG.replace("size=100", "size=25"), body);
        ElevenVoice.Request adapted = request(large, reduced);
        check(adapted.voices(KEY).length() == 5 && adapted.catalogWarning().isEmpty());
        check(large.disconnected && reduced.disconnected && reduced.getRequestMethod().equals("GET"));
        byte[] mp3 = audio(true);
        Fake zipped = new Fake(SPEECH,gzip(mp3));
        check(Arrays.equals(mp3,request(zipped).generate(KEY,TEXT,MODEL,ID)));
        Fake bomb = new Fake(SPEECH, gzip(new byte[5*1024*1024 + 1]));
        fails("grande", () -> request(bomb).generate(KEY,TEXT,MODEL,ID));
        Fake broken = new Fake(CATALOG, Arrays.copyOf(gzip(body),9));
        fails("incompleta", () -> request(broken).voices(KEY));
    }

    private static void testReasons() throws Exception {
        for (String[] row : new String[][]{
                {"401","code","invalid_api_key","clave de API"},
                {"401","status","quota_exceeded","créditos"},
                {"402","type","payment_required","créditos"},
                {"403","code","missing_permissions","lectura"},
                {"403","code","insufficient_permissions","lectura"},
                {"403","code","subscription_required","plan"},
                {"403","code","workspace_access_denied","espacio"},
                {"403","status","detected_unusual_activity","restringido"},
                {"429","code","concurrent_limit_exceeded","simultáneas"},
                {"401","status",KEY,"permisos"}
        }) {
            JSONObject detail = new JSONObject().put(row[1],row[2]).put("message",KEY).put("request_id",KEY);
            Fake error = new Fake(CATALOG, gzip(new JSONObject().put("detail",detail).toString().getBytes(StandardCharsets.UTF_8)));
            error.status = Integer.parseInt(row[0]);
            try {
                request(error).voices(KEY);
                throw new AssertionError("El error de API se tomó por un catálogo válido");
            } catch (ElevenVoice.Failure f) {
                check(f.getMessage().contains("HTTP " + row[0]));
                check(f.getMessage().contains(row[3]));
                check(!f.getMessage().contains(KEY));
            }
        }
        Fake missing = new Fake(SPEECH, new JSONObject().put("detail",new JSONObject().put("code","insufficient_permissions")));
        missing.status = 401;
        fails("convertir texto en voz", () -> request(missing).generate(KEY,TEXT,MODEL,ID));
        Fake unknown = new Fake(CATALOG, new byte[16385]); unknown.status = 403;
        fails("HTTP 403", () -> request(unknown).voices(KEY));
        Fake dns = new Fake(CATALOG, new byte[0]); dns.failure = new UnknownHostException(KEY);
        fails("DNS", () -> request(dns).voices(KEY));
        Fake tls = new Fake(CATALOG, new byte[0]); tls.failure = new SSLHandshakeException(KEY);
        fails("conexión segura", () -> request(tls).voices(KEY));
    }

    private static void testErrors() throws Exception {
        for (int status : new int[]{301,302,307,400,401,402,403,404,422,429,500}) {
            Fake c = new Fake(SPEECH, new JSONObject().put("detail", KEY));
            c.status = status;
            fails("ElevenLabs", () -> request(c).generate(KEY, TEXT, MODEL, ID));
            check(c.disconnected);
        }
        Fake c = new Fake(CATALOG, new JSONObject());
        c.status = 403;
        fails("lectura", () -> request(c).voices(KEY));
        for (byte[] bytes : new byte[][]{new byte[120], new byte[600], new byte[5*1024*1024+1]}) {
            Fake f = new Fake(SPEECH, bytes); f.declared = -1;
            fails(bytes.length > 1024 ? "grande" : "MP3", () -> request(f).generate(KEY, TEXT, MODEL, ID));
            check(f.disconnected);
        }
        Fake tooLarge = new Fake(SPEECH, audio(true)); tooLarge.declared = Long.MAX_VALUE;
        fails("grande", () -> request(tooLarge).generate(KEY, TEXT, MODEL, ID));
        Fake shortBody = new Fake(SPEECH, audio(false)); shortBody.declared++;
        fails("MP3", () -> request(shortBody).generate(KEY, TEXT, MODEL, ID));
        Fake timeout = new Fake(SPEECH, audio(false)); timeout.failure = new SocketTimeoutException(KEY);
        fails("tardado", () -> request(timeout).generate(KEY, TEXT, MODEL, ID));
        Fake disconnected = new Fake(SPEECH, audio(false)); disconnected.failure = new IOException(KEY);
        fails("conectar", () -> request(disconnected).generate(KEY, TEXT, MODEL, ID));
    }

    private static void testCancellation() throws Exception {
        ElevenVoice.Request cancelled = request();
        cancelled.cancel();
        fails("cancelada", () -> cancelled.generate(KEY, TEXT, MODEL, ID));
        fails("cancelada", () -> cancelled.voices(KEY));
        CountDownLatch started = new CountDownLatch(1), done = new CountDownLatch(1);
        Fake paused = new Fake(SPEECH, audio(false)) {
            @Override public int getResponseCode() throws IOException {
                started.countDown();
                try {
                    if (!done.await(3, TimeUnit.SECONDS)) throw new AssertionError("No se desconectó");
                } catch (InterruptedException e) { throw new IOException(e); }
                throw new IOException(KEY);
            }
            @Override public void disconnect() { super.disconnect(); done.countDown(); }
        };
        ElevenVoice.Request job = request(paused);
        AtomicReference<Throwable> error = new AtomicReference<>();
        Thread thread = new Thread(() -> {
            try { fails("cancelada", () -> job.generate(KEY, TEXT, MODEL, ID)); }
            catch (Throwable ex) { error.set(ex); }
        });
        thread.start();
        check(started.await(2, TimeUnit.SECONDS));
        job.cancel();
        thread.join(4000);
        check(!thread.isAlive() && paused.disconnected && error.get() == null);
    }

    public static void main(String[] args) throws Exception {
        testSpeech(); testVoices(); testMobileCatalog(); testErrors(); testReasons(); testCancellation();
        System.out.println("ElevenLabs directo · " + checks + " comprobaciones correctas.");
    }
}
