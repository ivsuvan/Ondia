package es.ivsu.ondia;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.InetAddress;
import java.net.SocketTimeoutException;
import java.net.URI;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.text.Normalizer;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Pattern;
import javax.net.ssl.HttpsURLConnection;

/**
 * Síntesis de ElevenLabs a través de Magnific. Un ID de ElevenLabs usa API v1.
 * Los ID numéricos de /v2/audio/voices necesitan indicar su origen y usar v2.
 * Las tareas se crean una sola vez. Los sondeos y la descarga se pueden cancelar.
 * No se comparten ni la clave ni el URL temporal del resultado con la interfaz.
 */
final class MagnificVoice {
    private static final String API = "https://api.magnific.com";
    private static final String VOICES = "/v2/audio/voices";
    private static final int CATALOG_MAX = 4 * 1024 * 1024, AUDIO_MAX = 5 * 1024 * 1024;
    private static final Pattern IDENT = Pattern.compile("[a-zA-Z0-9_-]{1,128}");
    private static final Pattern SCOPED_ID = Pattern.compile("(catalog|mine):[1-9][0-9]{0,17}");
    private static final Pattern PRIVATE = Pattern.compile("(?iu)://|www\\.|[\\p{L}\\d-]\\.[\\p{L}]{2,}|@|\\b(?:sk[-_]|fp_|mgf_|bearer\\b|x-magnific-api-key)|[a-z0-9_-]{24,}");
    private static final String RESPONSE = "Magnific ha devuelto una respuesta incompleta.";
    private static final String WAIT = "Magnific ha tardado demasiado. La música continúa.";
    private static final String CANCEL = "Prueba de voz cancelada.";
    private static final String FILE = "No se pudo leer el audio de Magnific.";
    private static final String ADDRESS = "El enlace de audio de Magnific no es válido.";

    static final class Failure extends Exception {
        Failure(String message) { super(message); }
    }

    /** Separación mínima para probar flujos HTTP completos sin llamadas de pago. */
    interface Network {
        HttpsURLConnection open(URL url, boolean signedFile) throws IOException, Failure;
        long millis();
        void pause(long ms) throws InterruptedException;
    }

    private static final Network HTTPS = new Network() {
        public HttpsURLConnection open(URL url, boolean signedFile) throws IOException, Failure {
            if (signedFile) {
                for (InetAddress ip : InetAddress.getAllByName(url.getHost())) {
                    if (!publicAddress(ip)) throw new Failure(ADDRESS);
                }
            }
            return (HttpsURLConnection) url.openConnection();
        }
        public long millis() { return System.nanoTime() / 1000000L; }
        public void pause(long ms) throws InterruptedException { Thread.sleep(ms); }
    };

    static boolean publicAddress(InetAddress ip) {
        if (ip.isLoopbackAddress() || ip.isAnyLocalAddress() || ip.isSiteLocalAddress()
                || ip.isLinkLocalAddress() || ip.isMulticastAddress()) return false;
        byte[] raw = ip.getAddress();
        int a = raw[0] & 255, b = raw[1] & 255, c = raw[2] & 255;
        if (raw.length == 16) {
            // Solo unicast global, salvo el prefijo de documentación y túneles 6to4.
            return (a & 0xe0) == 0x20 && !(a == 0x20 && b == 2)
                    && !(a == 0x20 && b == 1 && c == 0x0d && (raw[3] & 255) == 0xb8);
        }
        return a > 0 && a < 224 && !(a == 100 && b >= 64 && b < 128)
                && !(a == 192 && b == 0 && (c == 0 || c == 2))
                && !(a == 198 && (b == 18 || b == 19 || (b == 51 && c == 100)))
                && !(a == 203 && b == 0 && c == 113);
    }

    private final Network network;
    private final String key;
    private final long deadline;

    MagnificVoice(Network network, String apiKey, int timeoutMs) throws Failure {
        if (apiKey == null || !apiKey.matches("[!-~]{1,1024}"))
            throw new Failure("Introduce una clave de la API de Magnific.");
        this.network = network;
        key = apiKey;
        deadline = network.millis() + timeoutMs;
    }

    static byte[] generate(String apiKey, String text, String model, String voice, double stability, double speed)
            throws Failure {
        return new MagnificVoice(HTTPS, apiKey, 55000).speak(text, model, voice, stability, speed);
    }

    static JSONArray catalog(String apiKey) throws Failure {
        return new MagnificVoice(HTTPS, apiKey, 16000).voices();
    }

    private int remaining(int timeout) throws Failure {
        if (Thread.currentThread().isInterrupted()) throw new Failure(CANCEL);
        long left = deadline - network.millis();
        if (left <= 0) throw new Failure(WAIT);
        return (int) Math.min(timeout, left);
    }

    private Failure interruptedOrNetwork(Exception e) {
        if (e instanceof InterruptedException) Thread.currentThread().interrupt();
        if (Thread.currentThread().isInterrupted()) return new Failure(CANCEL);
        if (e instanceof Failure) return (Failure) e;
        if (e instanceof SocketTimeoutException) return new Failure(WAIT);
        // No propagar texto del servidor ni excepciones que puedan contener credenciales.
        return new Failure("No se pudo contactar con Magnific. Comprueba la conexión.");
    }

    private static Failure rejected(int status, boolean v2, boolean catalog) {
        if (status == 401) return new Failure("Magnific ha rechazado la clave. Comprueba que sea una clave de su API.");
        if (status == 402) return new Failure("Comprueba los créditos de la API de Magnific.");
        if (v2 && (status == 403 || status == 404))
            return new Failure("No hay acceso al catálogo de Magnific. Prueba con un ID de voz de ElevenLabs.");
        if (status == 403) return new Failure("Comprueba los permisos y créditos de la API de Magnific.");
        if (status == 429) return new Failure("Se ha alcanzado el límite de peticiones de Magnific. Espera un poco.");
        if (!catalog && (status == 400 || status == 422))
            return new Failure("Magnific no acepta esta voz o sus ajustes. Comprueba el ID y el modelo.");
        if (status >= 500) return new Failure("Magnific no está disponible en este momento.");
        return new Failure(catalog ? "No se pudo consultar el catálogo de Magnific." : RESPONSE);
    }

    private HttpsURLConnection connect(URL url, boolean file) throws Exception {
        remaining(1);
        HttpsURLConnection c = network.open(url, file);
        try {
            c.setInstanceFollowRedirects(false);
            c.setUseCaches(false);
            c.setAllowUserInteraction(false);
            c.setConnectTimeout(remaining(5000));
            c.setReadTimeout(remaining(file ? 7500 : 9000));
            c.setRequestProperty("Accept-Encoding", "identity");
            c.setRequestProperty("Accept", file ? "audio/*, application/octet-stream" : "application/json");
            if (!file) c.setRequestProperty("x-magnific-api-key", key);
            return c;
        } catch (Exception e) {
            c.disconnect();
            throw e;
        }
    }

    private byte[] read(HttpsURLConnection c, int limit) throws Exception {
        String tooLarge = "Magnific ha enviado una respuesta demasiado grande.";
        if (c.getContentLengthLong() > limit) throw new Failure(tooLarge);
        try (InputStream input = c.getInputStream(); ByteArrayOutputStream bytes = new ByteArrayOutputStream()) {
            byte[] buf = new byte[16384];
            int n;
            while (true) {
                remaining(1);
                n = input.read(buf);
                if (n < 0) break;
                if (n > limit - bytes.size()) throw new Failure(tooLarge);
                bytes.write(buf, 0, n);
            }
            remaining(1);
            return bytes.toByteArray();
        }
    }

    private JSONObject api(String path, JSONObject body) throws Exception {
        // El llamante elige rutas constantes. Solo se interpolan ID validados.
        boolean catalog = VOICES.equals(path);
        HttpsURLConnection c = connect(new URL(API + path), false);
        try {
            if (body != null) {
                // Sin reintentos de POST para evitar generar dos locuciones de pago.
                byte[] json = body.toString().getBytes(StandardCharsets.UTF_8);
                c.setRequestMethod("POST");
                c.setRequestProperty("Content-Type", "application/json; charset=utf-8");
                c.setDoOutput(true);
                c.setFixedLengthStreamingMode(json.length);
                remaining(1);
                try (OutputStream out = c.getOutputStream()) {
                    remaining(1);
                    out.write(json);
                }
            }
            remaining(1);
            int status = c.getResponseCode();
            if (status != 200 && status != 201 && status != 202)
                throw rejected(status, path.startsWith("/v2/"), catalog);
            byte[] bytes = read(c, catalog ? CATALOG_MAX : 128 * 1024);
            try {
                return new JSONObject(new String(bytes, StandardCharsets.UTF_8));
            } catch (Exception bad) {
                throw new Failure(RESPONSE);
            }
        } finally { c.disconnect(); }
    }

    byte[] speak(String text, String model, String voice, double stability, double speed) throws Failure {
        boolean v2 = voice != null && SCOPED_ID.matcher(voice).matches();
        if (voice == null || (!v2 && !IDENT.matcher(voice).matches()))
            throw new Failure("Elige una voz de Magnific o escribe un ID de ElevenLabs.");
        boolean turbo = "turbo".equals(model);
        if (!turbo && !"v4".equals(model) && !"v3".equals(model))
            throw new Failure("Elige un modelo de voz de ElevenLabs.");
        if (!(stability >= 0.0 && stability <= 1.0) || (turbo && !(speed >= .7 && speed <= 1.2)))
            throw new Failure("Comprueba la velocidad y la estabilidad de la voz.");
        if (text == null || text.trim().isEmpty() || text.length() > 900)
            throw new Failure("El guion del DJ está vacío o es demasiado largo.");
        String route = v2 ? "/v2/audio/voiceover/eleven_" + (turbo ? "turbo_v2_5" : model)
                : "/v1/ai/voiceover/elevenlabs-" + (turbo ? "turbo-v2-5" : model);
        try {
            JSONObject body = new JSONObject().put("text", text).put("stability", stability)
                    .put("similarity_boost", .75);
            if (turbo) body.put("speed", speed).put("use_speaker_boost", true);
            if (v2) {
                int sep = voice.indexOf(':');
                body.put("voice_id", Long.parseLong(voice.substring(sep + 1)))
                        .put("source", voice.substring(0, sep)).put("visible", false);
            } else body.put("voice_id", voice);
            JSONObject response = api(route, body);
            JSONArray rows = response.optJSONArray("data");
            JSONObject task = v2 ? (rows == null ? null : rows.optJSONObject(0)) : response.optJSONObject("data");
            String idField = v2 ? "creation_id" : "task_id";
            String id = string(task, idField);
            if (!IDENT.matcher(id).matches()) throw new Failure(RESPONSE);
            String polling = (v2 ? "/v2/creations/" : route + "/") + id;
            for (int i = 0; i < 32; i++) {
                if (!id.equals(string(task, idField))) throw new Failure(RESPONSE);
                String state = string(task, "status").toLowerCase(Locale.ROOT);
                if ("completed".equals(state)) {
                    String target;
                    if (v2) {
                        target = string(task, "url");
                    } else {
                        JSONArray generated = task.optJSONArray("generated");
                        Object result = generated == null ? null : generated.opt(0);
                        target = result instanceof String ? (String) result : "";
                    }
                    return download(target);
                }
                if ("failed".equals(state) || "cancelled".equals(state))
                    throw new Failure("Magnific no pudo generar la locución. Prueba otra voz.");
                if (!"created".equals(state) && !"in_progress".equals(state)
                        && !"queued".equals(state) && !"processing".equals(state)) throw new Failure(RESPONSE);
                network.pause(remaining(Math.min(2500, 850 + 350 * i)));
                task = api(polling, null).optJSONObject("data");
            }
            throw new Failure(WAIT);
        } catch (Exception e) {
            throw interruptedOrNetwork(e);
        }
    }

    private static String string(JSONObject object, String field) {
        Object value = object == null ? null : object.opt(field);
        return value instanceof String ? ((String) value).trim() : "";
    }

    private URL media(String link) throws Failure {
        if (link == null || link.length() > 8192 || link.isEmpty() || link.indexOf('\\') >= 0
                || link.contains(key)) throw new Failure(ADDRESS);
        try {
            URI uri = new URI(link);
            if (!"https".equalsIgnoreCase(uri.getScheme()) || uri.getHost() == null
                    || uri.getRawUserInfo() != null || uri.getRawFragment() != null
                    || (uri.getPort() != -1 && uri.getPort() != 443))
                throw new Failure(ADDRESS);
            String host = uri.getHost().toLowerCase(Locale.ROOT);
            if (!(host.endsWith(".magnific.com") || host.endsWith(".freepik.com")
                    || host.endsWith(".freepikcdn.com") || host.endsWith(".elevenlabs.io")
                    || host.endsWith(".googleapis.com") || host.endsWith(".cloudfront.net")
                    || host.endsWith(".amazonaws.com"))) throw new Failure(ADDRESS);
            return uri.toURL();
        } catch (Exception invalid) { throw new Failure(ADDRESS); }
    }

    private byte[] download(String link) throws Exception {
        URL url = media(link);
        for (int i = 0; i < 4; i++) {
            // Descargar el enlace firmado siempre en otra conexión sin credenciales.
            HttpsURLConnection c = connect(url, true);
            try {
                int status = c.getResponseCode();
                if (status == 301 || status == 302 || status == 303 || status == 307 || status == 308) {
                    String location = c.getHeaderField("Location");
                    if (location == null || location.indexOf('\\') >= 0) throw new Failure(ADDRESS);
                    url = media(url.toURI().resolve(location).toString());
                    continue;
                }
                if (status != 200) throw new Failure(FILE);
                byte[] audio = read(c, AUDIO_MAX);
                if (!isAudio(audio)) throw new Failure(FILE);
                return audio;
            } finally { c.disconnect(); }
        }
        throw new Failure(ADDRESS);
    }

    private static boolean starts(byte[] bytes, int start, String prefix) {
        if (bytes.length < start + prefix.length()) return false;
        for (int i = 0; i < prefix.length(); i++) if (bytes[start + i] != prefix.charAt(i)) return false;
        return true;
    }

    private static boolean isAudio(byte[] bytes) {
        if (bytes.length < 512) return false;
        if (starts(bytes, 0, "RIFF") && starts(bytes, 8, "WAVE")) return true;
        if (starts(bytes, 0, "OggS") || starts(bytes, 0, "fLaC") || starts(bytes, 4, "ftyp")) return true;
        int offset = 0;
        if (starts(bytes, 0, "ID3")) {
            int size = 0;
            for (int n = 6; n < 10; n++) {
                if (bytes[n] < 0) return false;
                size = (size << 7) | bytes[n];
            }
            offset = 10 + size;
        }
        // MP3 con o sin etiqueta ID3v2. Una página de error nunca se reproduce.
        for (int i = offset; i < Math.min(offset + 2048, bytes.length - 3); i++) {
            if ((bytes[i] & 255) == 255 && (bytes[i + 1] & 224) == 224
                    && (bytes[i + 1] & 24) != 8 && (bytes[i + 1] & 6) != 0
                    && (bytes[i + 2] & 240) != 240 && (bytes[i + 2] & 12) != 12) return true;
        }
        return false;
    }

    private String label(String value) {
        String text = Normalizer.normalize(value, Normalizer.Form.NFKC);
        if (text.length() > 180 || text.contains(key) || PRIVATE.matcher(text).find()) return "";
        return text.replaceAll("[^\\p{L}\\p{M}\\p{N}\\s,()'’·+\\-]", " ")
                .replaceAll("\\s+", " ").trim();
    }

    private static int rank(String accent, String langs) {
        String a = Normalizer.normalize(accent + " " + langs, Normalizer.Form.NFD)
                .replaceAll("\\p{M}", "").toLowerCase(Locale.ROOT);
        if (a.matches(".*\\b(espana|spain|castilian|castellano|peninsular|madrid|es-es)\\b.*")) return 0;
        if (a.matches(".*\\b(es|spanish|espanol)\\b.*")) return 1;
        return 2;
    }

    JSONArray voices() throws Failure {
        try {
            JSONArray data = api(VOICES, null).optJSONArray("data");
            if (data == null) throw new Failure(RESPONSE);
            List<List<JSONObject>> groups = new ArrayList<>();
            for (int i = 0; i < 3; i++) groups.add(new ArrayList<>());
            Set<String> seen = new HashSet<>();
            String today = LocalDate.now(ZoneOffset.UTC).toString();
            for (int i = 0; i < data.length() && seen.size() < 5000; i++) {
                remaining(1);
                JSONObject voice = data.optJSONObject(i);
                if (!"elevenlabs".equalsIgnoreCase(string(voice, "provider"))) continue;
                String end = string(voice, "deactivation_date");
                if (end.matches("\\d{4}-\\d{2}-\\d{2}") && end.compareTo(today) <= 0) continue;
                String source = string(voice, "source");
                if (source.isEmpty()) source = "catalog";
                String id = source + ":" + voice.optString("id", "");
                String name = label(string(voice, "name"));
                if (name.isEmpty() || !SCOPED_ID.matcher(id).matches() || id.contains(key) || !seen.add(id)) continue;
                String accent = label(string(voice, "accent"));
                String gender = label(string(voice, "gender"));
                JSONArray languages = voice.optJSONArray("languages");
                StringBuilder list = new StringBuilder();
                if (languages != null) for (int j = 0; j < languages.length() && list.length() < 80; j++) {
                    if (!(languages.opt(j) instanceof String)) continue;
                    String language = label(languages.optString(j));
                    if (language.isEmpty() || language.length() > 45) continue;
                    if (list.length() != 0) list.append(", ");
                    list.append(language);
                }
                String langs = list.toString();
                if (langs.isEmpty() && voice.optBoolean("supports_all_languages")) langs = "Multilingüe";
                groups.get(rank(accent, langs)).add(new JSONObject().put("id", id).put("name", name)
                        .put("accent", accent).put("gender", gender).put("langs", langs));
            }
            JSONArray result = new JSONArray();
            for (List<JSONObject> group : groups) for (JSONObject voice : group) result.put(voice);
            return result;
        } catch (Exception e) {
            throw interruptedOrNetwork(e);
        }
    }
}
