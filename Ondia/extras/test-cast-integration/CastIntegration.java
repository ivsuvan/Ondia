package es.ivsu.ondia;

import android.os.Looper;
import com.sun.net.httpserver.HttpServer;
import java.io.*;
import java.net.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.security.KeyStore;
import java.util.*;
import java.util.concurrent.*;
import javax.net.ssl.*;
import org.json.JSONArray;
import org.json.JSONObject;
import static es.ivsu.ondia.TestCastServer.*;

/** Receptor Cast local. PLAYING sólo se anuncia si FFmpeg recibe el audio
 * anunciado por LOAD a través del servidor HTTP y decodifica música. */
public final class CastIntegration implements CastSession.Events {
    interface Program extends CastServer.Live, Closeable {
        void verify(byte[] encoded) throws Exception;
    }
    private static final String NS = "urn:x-cast:com.google.cast.";
    private static final String DEVICE = "receiver-0", APP = "transport-music";
    private final CastSession sender = new CastSession(this);
    private final BlockingQueue<String> events = new LinkedBlockingQueue<>();
    private final StreamCache cache = new StreamCache(new File("."), () -> {});
    private final JSONArray songs;
    private volatile CastServer proxy;
    private volatile CastServer.Track published;
    private DataInputStream input;
    private DataOutputStream output;
    private String client, url;
    private boolean launched;
    private int mediaId = 50;

    CastIntegration() throws IOException {
        songs = new JSONArray(Files.readString(Path.of("tracks.json")));
    }

    @Override public void connected(CastSession owner, InetAddress peer, InetAddress local) {
        try {
            assert owner == sender && IP.equals(peer) && IP.equals(local);
            proxy = new CastServer(app, peer, local);
            publish(0);
        } catch (Exception e) { throw new AssertionError(e); }
    }

    @Override public void status(CastSession owner, long revision, String state, long at, String reason) {
        assert owner == sender && revision == sender.revision();
        events.add(state + " " + at + (reason.isEmpty() ? "" : " " + reason));
    }
    @Override public void error(CastSession owner, String message) { events.add("ERROR " + message); }

    private void expect(String expected) throws Exception {
        for (;;) {
            String received = events.poll(3, TimeUnit.SECONDS);
            if (received != null && received.startsWith("BUFFERING ")) continue;
            assert expected.equals(received) : "Esperado " + expected + ", recibido " + received;
            return;
        }
    }

    private void publish(int index) throws Exception {
        JSONObject song = songs.getJSONObject(index);
        SubsonicClient sub = null;
        if (index == 1) {
            sub = new SubsonicClient(origin + "/music", "", "key", "", KEY);
            song.put("src", "subsonic").put("scope", sub.scope()).put("subId", "a");
        }
        published = proxy.publish(song, cache, sub, "", "");
        sender.load(published.url, detect(published), song.getString("title"), song.getString("artist"),
                1250, song.getLong("duration"), true);
    }

    private void send(String from, String ns, JSONObject data) throws IOException {
        CastWire.write(output, from, from.equals(DEVICE) ? "sender-0" : client, NS + ns, data);
    }
    private void media(int request, JSONObject row) throws IOException {
        send(APP, "media", new JSONObject().put("type", "MEDIA_STATUS").put("requestId", request)
                .put("status", row == null ? new JSONArray() : new JSONArray().put(row)));
    }
    private JSONObject row(String state, double seconds) {
        return new JSONObject().put("mediaSessionId", mediaId).put("playerState", state)
                .put("currentTime", seconds).put("media", new JSONObject().put("contentId", url));
    }

    /** La aplicación no se ha lanzado inicialmente. Los receptores pueden
     * publicar un IDLE sin motivo al abrir el canal, incluso antes de LOAD. */
    private CastWire command(String wanted) throws Exception {
        for (;;) {
            CastWire frame = CastWire.read(input);
            JSONObject msg = frame.body;
            String type = msg.getString("type");
            int id = msg.optInt("requestId");
            assert frame.namespace.startsWith(NS);
            String channel = frame.namespace.substring(NS.length());
            if (DEVICE.equals(frame.to)) assert frame.from.equals("sender-0");
            else {
                assert APP.equals(frame.to) && frame.from.startsWith("client-");
                if (client == null) client = frame.from;
                assert frame.from.equals(client);
            }
            if (channel.equals("tp.heartbeat") && type.equals("PING")) {
                send(DEVICE, channel, new JSONObject().put("type", "PONG"));
            } else if (channel.equals("tp.connection") && type.equals("CONNECT")) {
                if (APP.equals(frame.to)) media(0, row("IDLE", 0));
            } else if (channel.equals("receiver")) {
                JSONArray apps = new JSONArray();
                if ("LAUNCH".equals(type)) {
                    assert !launched;
                    assert msg.getString("appId").equals("CC1AD845");
                    launched = true;
                } else assert type.equals("GET_STATUS");
                if (launched) {
                    apps.put(new JSONObject().put("appId", "CC1AD845").put("transportId", APP)
                            .put("sessionId", "launch-24"));
                }
                send(DEVICE, channel, new JSONObject().put("type", "RECEIVER_STATUS")
                        .put("requestId", id).put("status", new JSONObject().put("applications", apps)));
            } else if (channel.equals("media") && type.equals("GET_STATUS")) {
                if (url == null) media(id, null);
            } else {
                assert type.equals(wanted) : "Esperado " + wanted + ", recibido " + type;
                assert channel.equals(type.equals("CLOSE") ? "tp.connection" : "media");
                if (channel.equals("media")) assert msg.getString("sessionId").equals("launch-24");
                if (!type.equals("LOAD") && !type.equals("CLOSE"))
                    assert msg.getInt("mediaSessionId") == mediaId;
                return frame;
            }
        }
    }

    private void decode(String label, long duration, byte[] bytes) throws Exception {
        Path audio = Path.of("received.audio"), pcm = Path.of("received.pcm");
        Files.write(audio, bytes);
        Process process = new ProcessBuilder("ffmpeg", "-nostdin", "-v", "error", "-xerror", "-y",
                "-i", audio.toString(), "-ac", "1", "-ar", "8000", "-f", "s16le", pcm.toString())
                .redirectError(ProcessBuilder.Redirect.INHERIT).start();
        try {
            if (!process.waitFor(7, TimeUnit.SECONDS) || process.exitValue() != 0)
                throw new AssertionError("FFmpeg no pudo decodificar la pista");
        } finally { if (process.isAlive()) process.destroyForcibly(); }
        byte[] music = Files.readAllBytes(pcm);
        assert Math.abs(music.length / 16L - duration) < 250;
        int audible = 0;
        for (int i = 1; i < music.length; i += 2) if (Math.abs((int)music[i]) > 1) audible++;
        assert audible > 8000 : "Decodificación en silencio";
        System.out.println("OK · " + label + ", "
                + bytes.length + " bytes, " + music.length / 2 + " muestras PCM");
    }

    private void load(int index) throws Exception {
        JSONObject request = command("LOAD").body;
        int id = request.getInt("requestId");
        JSONObject track = request.getJSONObject("media"), metadata = track.getJSONObject("metadata");
        String previous = url;
        url = track.getString("contentId");
        assert url.equals(track.getString("contentUrl")) && url.equals(published.url);
        assert url.matches("http://127[.]0[.]0[.]1:[0-9]+/[a-f0-9]{48}");
        assert !request.toString().contains(KEY) && !request.toString().contains(origin);
        assert track.getString("contentType").equals("audio/mpeg");
        assert track.getString("streamType").equals("BUFFERED") && metadata.getInt("metadataType") == 3;
        assert track.getDouble("duration") == songs.getJSONObject(index).getLong("duration") / 1000.;
        assert request.getDouble("currentTime") == 1.25 && request.getBoolean("autoplay");
        assert metadata.getString("title").equals(songs.getJSONObject(index).getString("title"));
        assert metadata.getString("artist").equals(songs.getJSONObject(index).getString("artist"));
        if (previous != null) {
            assert !url.equals(previous);
            request(previous,"HEAD","").status(404);
            // Algunos equipos repiten el FINISHED anterior cuando llega la nueva pista.
            media(0, row("IDLE", 4.945).put("media", new JSONObject().put("contentId", previous))
                    .put("idleReason", "FINISHED"));
            media(0, row("IDLE", 0).put("media", new JSONObject().put("contentId", previous))
                    .put("idleReason", "INTERRUPTED"));
        }
        ++mediaId;
        media(id, row("IDLE", 0));
        media(id, row("BUFFERING", 1.25));
        String cors = "Origin: null\r\n";
        request(url, "OPTIONS", cors + "Access-Control-Request-Headers: range\r\n")
                .status(204).has("Access-Control-Allow-Origin: null");
        Response head = request(url, "HEAD", cors).status(200);
        head.has("Access-Control-Allow-Origin: null");
        head.has("Content-Type: audio/mpeg");
        assert head.body.length == 0;
        assert !published.requested() && !published.delivered();
        media(0, row("IDLE", 0));
        byte[] expected = Files.readAllBytes(Path.of(index == 0 ? "demo.mp3" : "2.mp3"));
        byte[] audio;
        if (index == 0) {
            head.has("Accept-Ranges: bytes");
            head.has("Content-Length: " + expected.length);
            // Un receptor suele sondear el final antes de leer el resto.
            Response first = range(url, "0-8191").status(206);
            Response last = range(url, "-1024").status(206);
            int end = expected.length - 1025;
            Response middle = range(url, "8192-" + end).status(206);
            middle.has("Content-Range: bytes 8192-" + end + "/" + expected.length);
            ByteArrayOutputStream joined = new ByteArrayOutputStream();
            joined.write(first.body); joined.write(middle.body); joined.write(last.body);
            audio = joined.toByteArray();
        } else {
            // El servidor de música no indica el tamaño. El proxy puede
            // calcularlo si termina de leer los bytes durante la precarga.
            boolean known = head.headers.contains("Accept-Ranges: bytes");
            if (known) head.has("Content-Length: " + expected.length);
            else head.has("Accept-Ranges: none");
            Response get = request(url, "GET", cors + "Range: bytes=0-\r\n");
            get.has("Access-Control-Allow-Origin: null");
            audio = get.status(known || get.headers.contains("Accept-Ranges: bytes") ? 206 : 200).body;
            assert hits.get() == 1 : "El detector y el GET duplicaron la descarga";
        }
        assert published.requested() && published.delivered();
        assert Arrays.equals(audio, expected) : "El receptor no recibió la pista anunciada";
        decode(metadata.getString("title"), songs.getJSONObject(index).getLong("duration"), audio);
        media(id, row("PLAYING", 1.25));
        expect("PLAYING 1250");
    }

    /** La locución se carga como un archivo con duración, rangos y fin propios. */
    private void voice(String file, String mime) throws Exception {
        byte[] source = Files.readAllBytes(Path.of(file));
        published = proxy.publishVoice(source);
        sender.loadVoice(published.url, detect(published), "Presentación", "DJ de Ondia", 0, 4945, true);
        JSONObject load = command("LOAD").body;
        JSONObject track = load.getJSONObject("media"), metadata = track.getJSONObject("metadata");
        assert track.getString("streamType").equals("BUFFERED") && track.getString("contentType").equals(mime);
        assert track.getDouble("duration") == 4.945 && load.getDouble("currentTime") == 0;
        assert load.getBoolean("autoplay") && metadata.getString("title").equals("Presentación");
        assert metadata.getString("artist").equals("DJ de Ondia");
        request(url, "HEAD", "").status(404);
        url = track.getString("contentId");
        assert url.equals(published.url) && url.equals(track.getString("contentUrl"));
        assert url.matches("http://127[.]0[.]0[.]1:[0-9]+/[a-f0-9]{48}");
        ++mediaId;
        int id = load.getInt("requestId");
        media(id, row("BUFFERING", 0));
        Response head = request(url, "HEAD", "").status(200);
        head.has("Content-Type: " + mime);
        head.has("Content-Length: " + source.length);
        head.has("Accept-Ranges: bytes");
        assert !published.requested() && !published.delivered();
        range(url, "0-127").status(206).is(Arrays.copyOfRange(source, 0, 128));
        range(url, "-512").status(206).is(Arrays.copyOfRange(source, source.length - 512, source.length));
        Response all = request(url, "GET", "").status(200);
        all.is(source);
        assert published.requested() && published.delivered();
        decode("Locución " + mime, 4945, all.body);
        media(id, row("PLAYING", 0));
        expect("PLAYING 0");
        control("PAUSE", "PAUSED", 1230L);
        control("SEEK", "PAUSED", 2500L);
        control("PLAY", "PLAYING", 2500L);
        media(0, row("IDLE", 4.945).put("idleReason", "FINISHED"));
        expect("IDLE 4945 FINISHED");
    }

    private void broadcast(Program radio) throws Exception {
        String mime = radio == null ? "audio/aac" : "audio/mpeg";
        byte[] source = Files.readAllBytes(Path.of("radio.aac"));
        CastServer.Live sample = out -> {
            for (int i=0; i<source.length; i+=1024) {
                out.write(source,i,Math.min(1024,source.length-i));
                out.flush();
            }
        };
        published = proxy.publishLive(radio == null ? sample : radio, mime);
        sender.loadLive(published.url, published.mime, "Ondia", "Radio en directo", true);
        sender.seek(12345); // Ningún SEEK de la carga anterior debe alcanzar al receptor.
        JSONObject load = command("LOAD").body;
        JSONObject track = load.getJSONObject("media"), metadata = track.getJSONObject("metadata");
        assert track.getString("streamType").equals("LIVE") && track.getString("contentType").equals(mime);
        assert !track.has("duration") && !load.has("currentTime") && load.getBoolean("autoplay");
        assert metadata.getString("title").equals("Ondia") && metadata.getString("artist").equals("Radio en directo");
        request(url, "HEAD", "").status(404);
        url = track.getString("contentId");
        assert url.equals(published.url) && url.equals(track.getString("contentUrl"));
        ++mediaId;
        int id = load.getInt("requestId");
        media(id,row("BUFFERING",0));
        request(url,"HEAD","").status(200).has("Content-Type: " + mime);
        assert !published.requested() && !published.delivered();
        Response stream = range(url,"0-").status(200);
        stream.has("Accept-Ranges: none");
        assert !stream.headers.contains("\r\nContent-Length:") && !stream.headers.contains("\r\nContent-Range:");
        if (radio == null) stream.is(source);
        else radio.verify(stream.body);
        assert published.requested() && published.delivered();
        decode("Emisión " + mime + " de prueba con dos temas y voz", 8000, stream.body);
        media(id,row("PLAYING",0));
        expect("PLAYING 0");
        sender.seek(5000); // Tampoco después de recibir el primer estado.
        control("PAUSE","PAUSED",0L);
        control("PLAY","PLAYING",0L);
    }

    private void control(String action, String state, Long milliseconds) throws Exception {
        if (action.equals("SEEK")) sender.seek(milliseconds);
        else sender.play(action.equals("PLAY"));
        JSONObject msg = command(action).body;
        if (action.equals("SEEK")) assert msg.getDouble("currentTime") == milliseconds / 1000.;
        media(msg.getInt("requestId"), row(state, milliseconds / 1000.));
        expect(state + " " + milliseconds);
    }

    private void test(Program radio) throws Exception {
        KeyStore store = KeyStore.getInstance("PKCS12");
        char[] password = "prueba-local".toCharArray();
        try (InputStream in = Files.newInputStream(Path.of("receiver.p12"))) { store.load(in, password); }
        KeyManagerFactory keys = KeyManagerFactory.getInstance(KeyManagerFactory.getDefaultAlgorithm());
        keys.init(store, password);
        SSLContext ssl = SSLContext.getInstance("TLS");
        ssl.init(keys.getKeyManagers(), null, null);
        try (ServerSocket listener = ssl.getServerSocketFactory().createServerSocket(0, 1, IP)) {
            listener.setSoTimeout(6000);
            sender.start(raw -> {
                raw.connect(new InetSocketAddress(IP, listener.getLocalPort()), 3000);
                SSLSocket peer = new CastWire.ReceiverTrust().open(raw);
                assert peer.getSession().getPeerCertificates()[0].equals(store.getCertificate("receptor"));
                return peer;
            });
            try (Socket receiver = listener.accept()) {
                receiver.setSoTimeout(6500);
                input = new DataInputStream(receiver.getInputStream());
                output = new DataOutputStream(receiver.getOutputStream());
                load(0);
                control("PAUSE", "PAUSED", 1250L);
                control("SEEK", "PAUSED", 16500L);
                control("PLAY", "PLAYING", 16500L);
                voice("voice.mp3", "audio/mpeg");
                publish(1); load(1);
                broadcast(null);
                if (radio != null) broadcast(radio);
                voice("voice.wav", "audio/wav");
                publish(0); load(0);
                control("SEEK", "PLAYING", 5200L);
                sender.disconnect();
                command("STOP");
                CastWire appClose = command("CLOSE"), deviceClose = command("CLOSE");
                assert appClose.to.equals(APP) && deviceClose.to.equals(DEVICE);
                assert input.read() == -1;
                assert events.isEmpty() : events;
                proxy.revoke();
                request(url,"HEAD","").status(404);
                System.out.println("OK · TLS, LOAD, IDLE transitorio, rangos, pausa, posición, reanudación, cambio, STOP y cierre");
            }
        } finally {
            sender.disconnect();
            if (proxy != null) proxy.close();
            cache.close();
        }
    }

    public static void main(String[] args) throws Exception {
        run(null);
    }

    static void run(Program radio) throws Exception {
        Looper.getMainLooper();
        HttpServer source = HttpServer.create(new InetSocketAddress(IP, 0), 0);
        origin = "http://127.0.0.1:" + source.getAddress().getPort();
        source.createContext("/music/rest/stream.view", call -> {
            try (call) {
                String form = new String(call.getRequestBody().readAllBytes(), StandardCharsets.UTF_8);
                assert call.getRequestMethod().equals("POST") && form.contains("&id=a&") && form.contains("&apiKey=" + KEY);
                hits.incrementAndGet();
                call.getResponseHeaders().set("X-Secret", KEY);
                call.sendResponseHeaders(200, 0);
                Files.copy(Path.of("2.mp3"), call.getResponseBody());
            }
        });
        source.start();
        try { new CastIntegration().test(radio); } finally { source.stop(0); }
    }
}
