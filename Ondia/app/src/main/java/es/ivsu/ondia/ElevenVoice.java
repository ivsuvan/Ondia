package es.ivsu.ondia;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.EOFException;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.ConnectException;
import java.net.NoRouteToHostException;
import java.net.SocketTimeoutException;
import java.net.UnknownHostException;
import java.net.URL;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.text.Normalizer;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Pattern;
import java.util.zip.GZIPInputStream;
import java.util.zip.ZipException;
import javax.net.ssl.HttpsURLConnection;
import javax.net.ssl.SSLException;

/** Conexión directa. La petición de voz no incluye metadatos de la canción, claves del guionista ni historial. */
final class ElevenVoice {
    private static final String API = "https://api.elevenlabs.io";
    private static final int CATALOG_LIMIT = 4 * 1024 * 1024;
    private static final int AUDIO_LIMIT = 5 * 1024 * 1024;
    private static final int VOICE_LIMIT = 2000;
    private static final String WAIT = "ElevenLabs ha tardado demasiado en responder. La música continúa.";
    private static final String CANCEL = "Solicitud de ElevenLabs cancelada.";
    private static final String CATALOG = "No se pudo leer el catálogo de ElevenLabs.";
    private static final String PARTIAL = "Catálogo parcial. ";
    private static final String PAGE = "ElevenLabs no ha enviado una página siguiente válida.";
    private static final String LARGE = "La respuesta de ElevenLabs es demasiado grande.";
    private static final String INVALID = "No se pudo leer el MP3 de ElevenLabs.";
    private static final Pattern ID = Pattern.compile("[a-zA-Z0-9_-]{1,128}");
    private static final Pattern SECRET = Pattern.compile(
            "(?iu)\\b(?:sk[-_]|fp_|mgf_|aiza[\\w-]{12}|xi-api-key|x-magnific-api-key|bearer\\s+)|://|www\\.|@|/(?:Users|storage|sdcard|private|home|var)/");
    private static final Pattern UNSAFE_LABEL = Pattern.compile("[^\\p{L}\\p{M}\\p{N}\\s,()'’·+\\-]");
    private static final Pattern SPACE = Pattern.compile("\\s+");
    private static final Pattern MARKS = Pattern.compile("\\p{M}");
    private static final Pattern SPAIN = Pattern.compile("\\b(es-es|espana|spain|castilian|castellano|peninsular|madrid)\\b");
    private static final Pattern SPANISH = Pattern.compile("\\b(es|spanish|espanol)\\b");

    static final class Failure extends Exception {
        final boolean oversized;
        Failure(String message) { this(message, false); }
        Failure(String message, boolean oversized) { super(message); this.oversized = oversized; }
    }

    interface Network {
        HttpsURLConnection open(URL url) throws IOException;
    }

    static boolean validId(String id) {
        return id != null && ID.matcher(id).matches() && !SECRET.matcher(id).find();
    }

    static boolean validModel(String model) {
        return "eleven_multilingual_v2".equals(model) || "eleven_v3".equals(model)
                || "eleven_v4".equals(model) || "eleven_flash_v2_5".equals(model);
    }

    static JSONArray catalog(String key) throws Failure { return new Request().voices(key); }

    private static void validateKey(String key) throws Failure {
        if (key == null || !key.matches("[!-~]{1,1024}"))
            throw new Failure("Introduce una clave de la API de ElevenLabs.");
    }

    private static String label(JSONObject source, String field, String key) {
        if (source == null || !(source.opt(field) instanceof String)) return "";
        String value = Normalizer.normalize(source.optString(field), Normalizer.Form.NFKC);
        if (value.length() > 180 || value.contains(key) || SECRET.matcher(value).find()) return "";
        return SPACE.matcher(UNSAFE_LABEL.matcher(value).replaceAll(" ")).replaceAll(" ").trim();
    }

    private static int rank(String lang, String accent) {
        String s = MARKS.matcher(Normalizer.normalize(lang + " " + accent, Normalizer.Form.NFD))
                .replaceAll("").toLowerCase(Locale.ROOT);
        if (SPAIN.matcher(s).find()) return 0;
        if (SPANISH.matcher(s).find()) return 1;
        return 2;
    }

    // Conservar solo los campos que muestra el selector. No se siguen enlaces externos de muestra.
    private static void add(JSONObject voice, String key, Set<String> seen,
                            List<List<JSONObject>> groups) throws Exception {
        if (voice == null || !(voice.opt("voice_id") instanceof String)) return;
        String id = voice.optString("voice_id");
        if (!validId(id) || id.contains(key) || !seen.add(id)) return;
        JSONObject labels = voice.optJSONObject("labels");
        String name = label(voice, "name", key);
        String language = label(labels, "language", key), accent = label(labels, "accent", key);
        if (language.isEmpty()) language = label(labels, "locale", key);
        int best = rank(language, accent);
        JSONArray verified = voice.optJSONArray("verified_languages");
        for (int i = 0; verified != null && i < verified.length() && (best > 0 || accent.isEmpty()); i++) {
            JSONObject item = verified.optJSONObject(i);
            String lang = label(item, "locale", key);
            if (lang.isEmpty()) lang = label(item, "language", key);
            String variant = label(item, "accent", key);
            int candidate = rank(lang, variant);
            if (candidate < best || language.isEmpty() && accent.isEmpty()
                    || candidate == best && accent.isEmpty() && !variant.isEmpty()
                    && lang.equalsIgnoreCase(language)) {
                language = lang;
                accent = variant;
                best = candidate;
            }
        }
        String category = label(voice, "category", key);
        boolean own = "cloned".equals(category) || "generated".equals(category) || "professional".equals(category);
        groups.get((own ? 0 : 3) + best).add(new JSONObject()
                .put("id", id).put("name", name.isEmpty() ? id : name)
                .put("language", language).put("accent", accent).put("category", category));
    }

    static final class Request {
        private final Network network;
        private volatile boolean cancelled;
        private volatile HttpsURLConnection pending;
        private long deadline;
        private String warning = "";

        Request() { this(url -> (HttpsURLConnection) url.openConnection()); }
        Request(Network network) { this.network = network; }

        String catalogWarning() { return warning; }

        void cancel() {
            cancelled = true;
            HttpsURLConnection connection = pending;
            // disconnect puede bloquear mientras el proveedor prepara la voz. Nunca esperar en la interfaz.
            if (connection != null) new Thread(connection::disconnect, "Cancelar-ElevenLabs").start();
        }

        private int remaining(int timeout) throws Failure {
            if (cancelled || Thread.currentThread().isInterrupted()) throw new Failure(CANCEL);
            long ms = (deadline - System.nanoTime()) / 1_000_000L;
            if (ms <= 0) throw new Failure(WAIT);
            return (int) Math.min(timeout, ms);
        }

        JSONArray voices(String key) throws Failure {
            warning = "";
            validateKey(key);
            deadline = System.nanoTime() + 30_000_000_000L;
            List<List<JSONObject>> groups = new ArrayList<>();
            for (int i = 0; i < 6; i++) groups.add(new ArrayList<>());
            Set<String> ids = new HashSet<>(), tokens = new HashSet<>();
            String next = "";
            int pageSize = 100;
            try {
                for (int page = 0; page < 20; page++) {
                    // Las voces con muchas muestras e idiomas pueden ocupar varios MB.
                    // Solo se permite reducir el tamaño del GET, nunca repetir la síntesis.
                    byte[] data;
                    while (true) {
                        try {
                            data = fetch(key, "/v2/voices?page_size=" + pageSize + "&include_total_count=false" + next, null);
                            break;
                        } catch (Failure e) {
                            if (!e.oversized || pageSize <= 1) throw e;
                            pageSize = Math.max(1, pageSize / 4);
                        }
                    }
                    JSONObject response = json(data);
                    JSONArray voices = response.optJSONArray("voices");
                    if (voices == null) throw new Failure(CATALOG);
                    for (int i = 0; i < voices.length() && ids.size() < VOICE_LIMIT; i++) {
                        if ((i & 15) == 0) remaining(1);
                        add(voices.optJSONObject(i), key, ids, groups);
                    }
                    remaining(1);
                    if (!response.optBoolean("has_more")) break;
                    if (ids.size() == VOICE_LIMIT || page == 19)
                        throw new Failure("Se alcanzó el límite de consulta. Puedes introducir un ID de voz.");
                    if (!(response.opt("next_page_token") instanceof String)) throw new Failure(PAGE);
                    String cursor = response.optString("next_page_token").trim();
                    if (cursor.isEmpty() || cursor.length() > 2048 || cursor.contains(key) || !tokens.add(cursor))
                        throw new Failure(PAGE);
                    next = "&next_page_token=" + URLEncoder.encode(cursor, "UTF-8");
                }
            } catch (Exception e) {
                if (cancelled || Thread.currentThread().isInterrupted()) throw new Failure(CANCEL);
                Failure problem = e instanceof Failure ? (Failure) e : new Failure(CATALOG);
                if (ids.isEmpty()) throw problem;
                warning = PARTIAL + problem.getMessage();
            }
            JSONArray result = new JSONArray();
            for (List<JSONObject> group : groups) for (JSONObject voice : group) result.put(voice);
            return result;
        }

        byte[] generate(String key, String text, String model, String voice) throws Failure {
            validateKey(key);
            if (!validId(voice) || voice.contains(key))
                throw new Failure("Elige una voz de ElevenLabs o introduce su ID.");
            if (!validModel(model)) throw new Failure("Elige un modelo de voz de ElevenLabs.");
            if (text == null || text.length() > 900 || text.contains(key) || SECRET.matcher(text).find())
                throw new Failure("Revisa el guion antes de enviarlo a ElevenLabs.");
            String line = text.replaceAll("\\[[^\\]]*\\]|<[^>]*>", " ")
                    .replaceAll("[\\p{C}\\s\\[\\]<>]+", " ").trim();
            if (line.isEmpty()) throw new Failure("El guion está vacío.");
            JSONObject request;
            try { request = new JSONObject().put("text", line).put("model_id", model); }
            catch (Exception e) { throw new Failure("No se pudo preparar el guion."); }
            deadline = System.nanoTime() + 50_000_000_000L;
            byte[] data = fetch(key, "/v1/text-to-speech/" + voice + "?output_format=mp3_44100_128", request);
            if (!isMp3(data)) throw new Failure(INVALID);
            return data;
        }

        private byte[] fetch(String key, String path, JSONObject body) throws Failure {
            boolean speech = body != null;
            HttpsURLConnection c = null;
            try {
                remaining(1);
                c = network.open(new URL(API + path));
                pending = c;
                c.setInstanceFollowRedirects(false);
                c.setUseCaches(false);
                c.setAllowUserInteraction(false);
                c.setConnectTimeout(remaining(10000));
                c.setReadTimeout(remaining(speech ? 42000 : 17000));
                // Android negocia y descomprime gzip al omitir Accept-Encoding.
                c.setRequestProperty("Accept", speech ? "audio/*, application/octet-stream" : "application/json");
                c.setRequestProperty("xi-api-key", key);
                if (speech) {
                    // Envío único. Reintentar una conversión automáticamente puede duplicar el coste.
                    byte[] json = body.toString().getBytes(StandardCharsets.UTF_8);
                    c.setRequestMethod("POST");
                    c.setRequestProperty("Content-Type", "application/json");
                    c.setDoOutput(true);
                    c.setFixedLengthStreamingMode(json.length);
                    remaining(1);
                    try (OutputStream out = c.getOutputStream()) { remaining(1); out.write(json); }
                }
                remaining(1);
                int status = c.getResponseCode();
                remaining(1);
                if (status != 200) throw rejected(status, speech, detailCode(c, status));
                int limit = speech ? AUDIO_LIMIT : CATALOG_LIMIT;
                long length = c.getContentLengthLong();
                if (length > limit) throw new Failure(LARGE, true);
                try (InputStream input = c.getInputStream()) {
                    return bodyBytes(input, limit, length, speech);
                }
            } catch (Failure e) { throw e; }
            catch (IOException | RuntimeException e) {
                remaining(1);
                if (e instanceof SocketTimeoutException) throw new Failure(WAIT);
                if (e instanceof UnknownHostException)
                    throw new Failure("No se encuentra el servidor de ElevenLabs. Comprueba la red y el DNS del móvil.");
                if (e instanceof SSLException)
                    throw new Failure("No se pudo verificar la conexión segura con ElevenLabs. Comprueba la fecha y la red del móvil.");
                if (e instanceof NoRouteToHostException || e instanceof ConnectException)
                    throw new Failure("No se pudo conectar con ElevenLabs. Prueba otra red en el móvil.");
                if (e instanceof ZipException || e instanceof EOFException)
                    throw new Failure("La respuesta de ElevenLabs llegó incompleta o dañada.");
                throw new Failure("No se pudo conectar con ElevenLabs. Comprueba la red.");
            } finally {
                pending = null;
                if (c != null) c.disconnect();
            }
        }

        private byte[] read(InputStream input, int limit) throws IOException, Failure {
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            byte[] buf = new byte[16384];
            while (true) {
                remaining(1);
                int n = input.read(buf);
                if (n < 0) break;
                if (n > limit - out.size()) throw new Failure(LARGE, true);
                out.write(buf, 0, n);
            }
            remaining(1);
            return out.toByteArray();
        }

        private byte[] bodyBytes(InputStream input, int limit, long length, boolean speech) throws IOException, Failure {
            byte[] data = read(input, limit);
            if (length >= 0 && data.length != length) throw new Failure(speech ? INVALID : CATALOG);
            // Algunos clientes entregan gzip sin abrir. Comprobar la firma evita una
            // segunda descompresión. Limitar también el resultado ya expandido.
            if (data.length >= 2 && data[0] == 31 && (data[1] & 255) == 139) {
                try (GZIPInputStream gzip = new GZIPInputStream(new ByteArrayInputStream(data))) {
                    return read(gzip, limit);
                }
            }
            return data;
        }

        // Nunca reenviar al WebView el cuerpo de error, cabeceras, URL ni texto del servidor.
        private String detailCode(HttpsURLConnection c, int status) {
            if (status < 400 || status >= 500) return "";
            try (InputStream error = c.getErrorStream()) {
                if (error == null) return "";
                JSONObject detail = json(bodyBytes(error, 16384, -1, false)).optJSONObject("detail");
                if (detail != null) {
                    for (String field : new String[]{"code", "status", "type"}) {
                        Object value = detail.opt(field);
                        if (value instanceof String && !((String) value).isEmpty()) return (String) value;
                    }
                }
            } catch (Exception ignored) { /* Conservar el estado HTTP si el cuerpo está vacío o truncado. */ }
            return "";
        }
    }

    private static JSONObject json(byte[] data) throws Exception {
        String text = new String(data, StandardCharsets.UTF_8);
        return new JSONObject(text.startsWith("\ufeff") ? text.substring(1) : text);
    }

    private static Failure rejected(int status, boolean speech, String code) {
        if (status < 100 || status > 599) return new Failure("No se recibió una respuesta de ElevenLabs.");
        String prefix = "ElevenLabs (HTTP " + status + ") · ";
        String permission = speech ? "Falta permiso para convertir texto en voz."
                : "Revisa el permiso de lectura de voces. También puedes usar un ID.";
        switch (code) {
            case "invalid_api_key": case "missing_api_key": case "authentication_error":
                return new Failure(prefix + "La clave de API no se ha aceptado. Revisa la clave guardada en el móvil.");
            case "missing_permissions": case "insufficient_permissions": case "authorization_error":
                return new Failure(prefix + permission);
            case "insufficient_credits": case "quota_exceeded": case "payment_required":
                return new Failure(prefix + "Revisa el saldo de créditos y el límite de gasto de la clave.");
            case "workspace_access_denied":
                return new Failure(prefix + "Esta clave no tiene acceso al espacio de trabajo.");
            case "voice_access_denied": case "voice_not_found":
                return new Failure(prefix + "Esta voz no está disponible para tu cuenta. Elige otra o revisa el ID.");
            case "model_access_denied": case "model_not_found": case "unsupported_model":
                return new Failure(prefix + "Elige otro modelo de voz disponible para tu cuenta.");
            case "feature_not_available": case "subscription_required":
                return new Failure(prefix + "Tu plan no incluye esta función.");
            case "concurrent_limit_exceeded":
                return new Failure(prefix + "Hay demasiadas peticiones simultáneas. Prueba cuando termine la anterior.");
            case "detected_unusual_activity":
                return new Failure(prefix + "El proveedor ha restringido la actividad de esta red o cuenta.");
        }
        if (status == 401) return new Failure(prefix + "Comprueba la clave de API y sus permisos.");
        if (status == 403) return new Failure(prefix + permission);
        if (status == 402) return new Failure(prefix + "Comprueba los créditos disponibles.");
        if (status == 429) return new Failure(prefix + "Se ha limitado el ritmo de peticiones. Espera un poco.");
        if (status >= 500) return new Failure(prefix + "El servicio no está disponible en este momento.");
        if (status >= 300 && status < 400)
            return new Failure(prefix + "Se ha detenido una redirección para proteger la clave.");
        if (speech && (status == 400 || status == 422 || status == 404))
            return new Failure(prefix + "Comprueba que tu cuenta admite esta voz y este modelo.");
        return new Failure(prefix + (speech ? "Petición de voz rechazada." : "Consulta del catálogo rechazada."));
    }

    private static boolean isMp3(byte[] bytes) {
        if (bytes.length < 512) return false;
        int offset = 0;
        if (bytes[0] == 'I' && bytes[1] == 'D' && bytes[2] == '3') {
            int length = 0;
            for (int i = 6; i < 10; i++) {
                if (bytes[i] < 0) return false;
                length = length * 128 + bytes[i];
            }
            offset = 10 + length;
        }
        // Formato solicitado: MP3 de 44,1 kHz (MPEG-1, capa III), con o sin CRC.
        for (int i = offset; i < Math.min(offset + 512, bytes.length - 4); i++)
            if ((bytes[i] & 255) == 255 && (bytes[i + 1] & 254) == 250
                    && (bytes[i + 2] & 12) == 0 && (bytes[i + 2] & 240) != 0
                    && (bytes[i + 2] & 240) != 240 && bytes.length - i >= 104) return true;
        return false;
    }
}
