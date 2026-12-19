package es.ivsu.ondia;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.InetAddress;
import java.net.MalformedURLException;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.security.cert.Certificate;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import javax.net.ssl.HttpsURLConnection;

/** Dobles de HTTPS, archivos y reloj. Sin conexiones ni claves del dispositivo. */
public final class TestMagnificVoice {
    private static final String KEY = "TestOnly-Ondia-Magnific";
    private static final String HOST = "https://api.magnific.com";
    private static final String FILE = "https://ai-statics.freepik.com/file.mp3?sig=private-test";
    private static final String SAMPLE = "¿Qué tal? Llevo toda la mañana tarareándola.";
    private static final String ID = "21m00Tcm4TlvDq8ikWAM";
    private static final String MODEL = "v4";
    private static final String GEN = "/v1/ai/voiceover/elevenlabs-v4";
    private static int checks;

    private static void ok(boolean b) {
        checks++;
        if (!b) throw new AssertionError("Fallo en comprobación " + checks);
    }

    private static byte[] audio() {
        byte[] file = new byte[4096];
        file[0] = 'I'; file[1] = 'D'; file[2] = '3';
        file[10] = (byte) 0xff; file[11] = (byte) 0xfb; file[12] = (byte) 0x90;
        return file;
    }

    private static class Fake extends HttpsURLConnection {
        final ByteArrayOutputStream upload = new ByteArrayOutputStream();
        final byte[] response;
        final boolean file;
        final int code;
        String location;
        boolean closed;
        long declared;
        boolean poison;
        Fake(String address, boolean file, int code, byte[] response) throws MalformedURLException {
            super(new URL(address));
            this.file = file;
            this.code = code;
            this.response = response;
            declared = response.length;
        }
        @Override public int getResponseCode() throws IOException {
            ok(!getInstanceFollowRedirects() && !getUseCaches());
            ok(getConnectTimeout() > 0 && getConnectTimeout() <= 5000);
            ok(getReadTimeout() > 0 && getReadTimeout() <= 9000);
            ok(getRequestProperty("Authorization") == null);
            if (file) ok(getRequestProperty("x-magnific-api-key") == null);
            else ok(KEY.equals(getRequestProperty("x-magnific-api-key")) && url.getHost().equals("api.magnific.com"));
            if (poison) throw new IOException("Secret " + KEY + " " + FILE);
            return code;
        }
        @Override public String getHeaderField(String name) {
            return "Location".equalsIgnoreCase(name) ? location : null;
        }
        @Override public long getContentLengthLong() { return declared; }
        @Override public InputStream getInputStream() { return new ByteArrayInputStream(response); }
        @Override public OutputStream getOutputStream() { return upload; }
        @Override public void connect() {}
        @Override public void disconnect() { closed = true; }
        @Override public boolean usingProxy() { return false; }
        @Override public String getCipherSuite() { return null; }
        @Override public Certificate[] getLocalCertificates() { return null; }
        @Override public Certificate[] getServerCertificates() { return null; }
    }

    private static final class Queue implements MagnificVoice.Network {
        final ArrayDeque<Fake> queue = new ArrayDeque<>();
        final List<Fake> opened = new ArrayList<>();
        long clock;
        boolean abort;
        Fake reply(String path, int code, String json) throws Exception {
            Fake next = new Fake(HOST + path, false, code, json.getBytes(StandardCharsets.UTF_8));
            queue.add(next);
            return next;
        }
        Fake media(String address, int code, byte[] bytes) throws Exception {
            Fake next = new Fake(address, true, code, bytes);
            queue.add(next);
            return next;
        }
        @Override public HttpsURLConnection open(URL url, boolean signed) {
            ok(!queue.isEmpty());
            Fake f = queue.removeFirst();
            ok(f.file == signed);
            ok(url.toString().equals(f.getURL().toString()));
            opened.add(f);
            return f;
        }
        @Override public long millis() { return clock; }
        @Override public void pause(long ms) throws InterruptedException {
            ok(ms > 0 && ms <= 2500);
            if (abort) throw new InterruptedException();
            clock += ms;
        }
        void done() {
            ok(queue.isEmpty());
            for (Fake f : opened) ok(f.closed);
        }
        MagnificVoice client() throws Exception { return new MagnificVoice(this, KEY, 55000); }
        byte[] say() throws Exception { return client().speak(SAMPLE, MODEL, ID, .5, 1); }
    }

    private interface Checked { void run() throws Exception; }
    private static String fail(Checked action) throws Exception {
        try {
            action.run();
            throw new AssertionError("Debía fallar");
        } catch (MagnificVoice.Failure f) {
            String m = f.getMessage();
            ok(m != null && !m.isEmpty() && !m.contains(KEY) && !m.contains("private-test") && !m.contains("http"));
            ok(f.getCause() == null);
            return m;
        }
    }

    private static String v1(String state, String file) throws Exception {
        return new JSONObject().put("data", new JSONObject().put("task_id", "task-1")
                .put("status", state).put("generated", new JSONArray().put(file))).toString();
    }

    private static void success(String model, String source) throws Exception {
        boolean v2 = source != null, turbo = model.equals("turbo");
        String prefix = v2 ? "/v2/audio/voiceover/eleven_" + (turbo ? "turbo_v2_5" : model)
                : "/v1/ai/voiceover/elevenlabs-" + (turbo ? "turbo-v2-5" : model);
        String query = v2 ? "/v2/creations/ab12CdE" : prefix + "/task-1";
        Queue q = new Queue();
        Fake req = q.reply(prefix, v2 ? 202 : 200, v2
                ? "{\"data\":[{\"status\":\"queued\",\"creation_id\":\"ab12CdE\"}]}" : v1("CREATED", "ignored"));
        Fake poll = q.reply(query, 200, v2
                ? "{\"data\":{\"status\":\"processing\",\"creation_id\":\"ab12CdE\"}}" : v1("IN_PROGRESS", "ignored"));
        q.reply(query, 200, v2
                ? "{\"data\":{\"status\":\"completed\",\"creation_id\":\"ab12CdE\",\"url\":\"" + FILE + "\"}}"
                : v1("COMPLETED", FILE));
        String target = "https://media.magnific.com/voice.wav";
        q.media(FILE, 302, new byte[0]).location = target;
        Fake download = q.media(target, 200, audio());
        byte[] result = q.client().speak(SAMPLE, model, v2 ? source + ":123" : ID, .5, .85);
        ok(Arrays.equals(audio(), result));
        ok(q.clock > 0 && q.opened.size() == 5);
        ok(req.getRequestMethod().equals("POST") && poll.getRequestMethod().equals("GET") && download.getRequestMethod().equals("GET"));
        String sent = req.upload.toString("UTF-8");
        JSONObject body = new JSONObject(sent);
        ok(body.getString("text").equals(SAMPLE) && !sent.contains(KEY) && !sent.contains("webhook"));
        ok(body.getDouble("stability") == .5 && body.getDouble("similarity_boost") == .75);
        ok(body.has("speed") == turbo && body.has("use_speaker_boost") == turbo);
        if (turbo) ok(body.getDouble("speed") == .85);
        if (v2) {
            ok(body.get("voice_id") instanceof Number && body.getInt("voice_id") == 123);
            ok(body.getString("source").equals(source) && !body.getBoolean("visible"));
        } else ok(ID.equals(body.get("voice_id")) && !body.has("source"));
        q.done();
    }

    private static void unsafe() throws Exception {
        for (String invalid : new String[]{null, "", "../id", "nueva:123", "mine:0", "mine:123/", "catalog:-1", "x\r\n"}) {
            Queue q = new Queue();
            fail(() -> q.client().speak(SAMPLE, "v3", invalid, .5, 1));
            q.done();
        }
        Queue bad = new Queue();
        fail(() -> new MagnificVoice(bad, "abc\r\nBad", 1));
        fail(() -> new MagnificVoice(bad, "", 1));
        fail(() -> bad.client().speak("", "v3", ID, 0, 1));
        fail(() -> bad.client().speak(SAMPLE, "v3/other", ID, 0, 1));
        fail(() -> bad.client().speak(SAMPLE, "turbo", ID, 0, Double.NaN));
        fail(() -> bad.client().speak(SAMPLE, "turbo", ID, 0, 1.21));
        fail(() -> bad.client().speak(SAMPLE, "v4", ID, Double.NaN, 1));
        fail(() -> bad.client().speak(SAMPLE, "v4", ID, -1, 1));
        for (String link : new String[]{"", "http://cdn.freepik.com/voice.mp3", "https://localhost/",
                "https://127.0.0.1/", "https://[::1]/", "https://evil.magnific.com.example/",
                "https://127.0.0.1@cdn.freepik.com/", "https://cdn.freepik.com:9443/",
                "https://cdn.freepik.com/" + KEY, "https://unrelated.example/",
                "https://cdn.freepik.com\\@unrelated.example/", "file:///local", "content://local"}) {
            Queue q = new Queue();
            q.reply(GEN, 200, v1("COMPLETED", link));
            fail(q::say);
            q.done();
        }
        for (String address : new String[]{"127.0.0.1", "10.0.0.1", "192.168.1.1", "172.20.1.1",
                "100.64.1.1", "169.254.169.254", "::1", "fe80::a", "fc00::1", "2001:db8::1"})
            ok(!MagnificVoice.publicAddress(InetAddress.getByName(address)));
        ok(MagnificVoice.publicAddress(InetAddress.getByName("8.8.8.8")));
        ok(MagnificVoice.publicAddress(InetAddress.getByName("2001:4860:4860::8888")));
        Queue redirect = new Queue();
        redirect.reply(GEN, 200, v1("COMPLETED", FILE));
        redirect.media(FILE, 307, new byte[0]).location = "https://127.0.0.1/";
        fail(redirect::say);
        redirect.done();
    }

    private static void failures() throws Exception {
        for (int code : new int[]{302, 307, 400, 401, 402, 403, 404, 422, 429, 500, 503}) {
            Queue q = new Queue();
            q.reply(GEN, code, KEY).location = FILE;
            fail(q::say);
            q.done();
        }
        for (String response : new String[]{"", KEY, "{}", v1("FAILED", FILE),
                v1("UNKNOWN", FILE), v1("CREATED", FILE).replace("task-1", "../oops")}) {
            Queue q = new Queue();
            q.reply(GEN, 200, response);
            fail(q::say);
            q.done();
        }
        Queue single = new Queue();
        single.reply(GEN, 200, v1("CREATED", FILE));
        single.reply(GEN + "/task-1", 200, v1("COMPLETED", FILE).replace("task-1", "other-task"));
        fail(single::say);
        single.done();
        Queue timeout = new Queue();
        timeout.reply(GEN, 200, v1("CREATED", FILE));
        fail(() -> new MagnificVoice(timeout, KEY, 100).speak(SAMPLE, MODEL, ID, .5, 1.0));
        timeout.done();
        Queue cancel = new Queue();
        cancel.abort = true;
        cancel.reply(GEN, 200, v1("IN_PROGRESS", FILE));
        fail(cancel::say);
        ok(Thread.interrupted());
        cancel.done();
        Thread.currentThread().interrupt();
        fail(cancel::say);
        ok(Thread.interrupted());
        Queue poisoned = new Queue();
        poisoned.reply(GEN, 200, "{}").poison = true;
        fail(poisoned::say);
        poisoned.done();
        for (int i = 0; i < 3; i++) {
            Queue q = new Queue();
            q.reply(GEN, 200, v1("COMPLETED", FILE));
            Fake media = q.media(FILE, 200, i == 0 ? new byte[2000] : i == 1 ? audio() : new byte[5 * 1024 * 1024 + 1]);
            if (i == 1) media.declared = Long.MAX_VALUE;
            if (i == 2) media.declared = -1;
            fail(q::say);
            q.done();
        }
    }

    private static JSONObject voice(long id, String name, String accent) throws Exception {
        return new JSONObject().put("id", id).put("name", name).put("provider", "elevenlabs")
                .put("accent", accent).put("description", "no copiar " + KEY);
    }

    private static void catalog() throws Exception {
        Queue q = new Queue();
        JSONArray voices = new JSONArray()
                .put(voice(1, "Nora", "English").put("supports_all_languages", true))
                .put(voice(1, "Repetida", "Spanish"))
                .put(voice(2, "Alba", "Latino").put("languages", new JSONArray().put("es").put("en")))
                .put(voice(3, "Alicia", "Spain").put("gender", "female"))
                .put(voice(3, "Roberto", "Castellano").put("source", "mine"))
                .put(voice(4, "Ignorar", "").put("provider", "other"))
                .put(voice(5, "Retirada", "").put("deactivation_date", "2000-01-02"))
                .put(voice(6, FILE, ""))
                .put(voice(7, KEY, ""))
                .put(voice(8, "Adriana", KEY).put("gender", FILE).put("languages", new JSONArray().put("www.example.com")))
                .put(voice(9, "Ignorar", "").put("source", "unknown"));
        q.reply("/v2/audio/voices", 200, new JSONObject().put("data", voices).toString());
        JSONArray result = q.client().voices();
        ok(result.length() == 5);
        ok(!result.toString().contains(KEY) && !result.toString().contains("http") && !result.toString().contains("example.com"));
        ok(result.getJSONObject(0).getString("id").equals("catalog:3"));
        ok(result.getJSONObject(1).getString("id").equals("mine:3"));
        ok(result.getJSONObject(2).getString("langs").equals("es, en"));
        ok(result.getJSONObject(3).getString("langs").equals("Multilingüe"));
        ok(result.getJSONObject(4).getString("accent").isEmpty());
        q.done();
        Queue noAccess = new Queue();
        noAccess.reply("/v2/audio/voices", 403, "");
        ok(fail(() -> noAccess.client().voices()).contains("ID de voz"));
        noAccess.done();
    }

    public static void main(String[] args) throws Exception {
        for (String model : new String[]{"v4", "v3", "turbo"})
            for (String source : new String[]{null, "catalog", "mine"}) success(model, source);
        unsafe();
        failures();
        catalog();
        System.out.println("OK · " + checks + " comprobaciones de Magnific, catálogo, voz, privacidad y cancelación.");
    }
}
