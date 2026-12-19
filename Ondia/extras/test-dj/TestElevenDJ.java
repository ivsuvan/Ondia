package es.ivsu.ondia;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.URL;
import java.net.URLConnection;
import java.net.URLStreamHandler;
import java.nio.charset.StandardCharsets;
import java.security.cert.Certificate;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.FutureTask;
import java.util.concurrent.TimeUnit;
import javax.net.ssl.HttpsURLConnection;
import org.json.JSONArray;
import org.json.JSONObject;

/** Ejecutar en una JVM independiente. Todas las peticiones HTTPS se resuelven en memoria. */
public class TestElevenDJ {
    private static final String GOOGLE = "AIzaSoloParaPruebas0123456789";
    private static final String OPEN = "sk-TextoDePrueba0123456789";
    private static final String VOICE = "sk_AudioDePrueba0123456789";
    private static final String LINE = "Del mar al cielo, suena Aire.";
    private static final String NOTE = "Humor seco, de tú a tú.\nCon alguna pausa entre ideas.";
    private static int checks, calls, status = 200;
    private static Mock last;
    private static String response;
    private static CountDownLatch reading;

    private static class Mock extends HttpsURLConnection {
        final ByteArrayOutputStream out = new ByteArrayOutputStream();
        final CountDownLatch closed = new CountDownLatch(1);
        Mock(URL url) { super(url); }
        @Override public String getCipherSuite() { return ""; }
        @Override public Certificate[] getLocalCertificates() { return null; }
        @Override public Certificate[] getServerCertificates() { return null; }
        @Override public void connect() {}
        @Override public boolean usingProxy() { return false; }
        @Override public void disconnect() { closed.countDown(); }
        @Override public OutputStream getOutputStream() { return out; }
        @Override public int getResponseCode() { return status; }
        @Override public InputStream getInputStream() {
            if (reading != null) {
                reading.countDown();
                try {
                    if (!closed.await(2, TimeUnit.SECONDS)) throw new AssertionError("El guion sigue bloqueado");
                } catch (InterruptedException error) { throw new AssertionError(error); }
            }
            return new ByteArrayInputStream(response.getBytes(StandardCharsets.UTF_8));
        }
    }

    private static void check(boolean ok) {
        if (!ok) throw new AssertionError("Comprobación " + (checks + 1));
        checks++;
    }
    private static JSONObject data() {
        return new JSONObject().put("current", new JSONObject().put("title", "Aire").put("artist", "La Banda")
                .put("album", "Verano").put("url", "https://privado.test/" + OPEN))
                .put("voice", "marin").put("listener", "Ana").put("station", "Ondia")
                .put("kind", "story").put("research", true).put("moment", "before")
                .put("_session", OPEN).put("_eleven", VOICE).put("_gemini", GOOGLE)
                .put("intent", VOICE).put("soul", NOTE).put("recent", new JSONArray().put(GOOGLE).put(OPEN).put("Otra intervención"));
    }
    private static JSONObject gemini(String line) {
        JSONObject message = new JSONObject().put("role", "assistant").put("content", line);
        JSONObject choice = new JSONObject().put("message", message).put("finish_reason", "stop");
        return new JSONObject().put("choices", new JSONArray().put(choice));
    }
    private static JSONObject openAI() {
        JSONObject cite = new JSONObject().put("type", "url_citation").put("url", "https://revista.test/fuente");
        JSONObject part = new JSONObject().put("type", "output_text").put("text", LINE)
                .put("annotations", new JSONArray().put(cite));
        JSONObject message = new JSONObject().put("type", "message").put("content", new JSONArray().put(part));
        return new JSONObject().put("status", "completed").put("output", new JSONArray().put(message));
    }
    private static JSONObject request(boolean gemini) throws Exception {
        int before = calls;
        response = (gemini ? gemini(LINE) : openAI()).toString();
        JSONObject script = new DirectVoice.Writer().compose(gemini ? GOOGLE : OPEN, data(), gemini);
        check(calls == before + 1 && last.closed.getCount() == 0);
        check(LINE.equals(script.getString("text")));
        check(gemini ? !script.has("sourceUrl") : "https://revista.test/fuente".equals(script.getString("sourceUrl")));
        check(last.getURL().toString().equals(gemini
                ? "https://generativelanguage.googleapis.com/v1beta/openai/chat/completions"
                : "https://api.openai.com/v1/responses"));
        check(("Bearer " + (gemini ? GOOGLE : OPEN)).equals(last.getRequestProperty("Authorization")));
        check(last.getRequestProperty("xi-api-key") == null);
        check(!last.getInstanceFollowRedirects() && !last.getUseCaches() && "POST".equals(last.getRequestMethod()));
        check(last.getReadTimeout() > 0 && last.getConnectTimeout() > 0);
        String raw = new String(last.out.toByteArray(), StandardCharsets.UTF_8);
        for (String secret : new String[]{GOOGLE, OPEN, VOICE, "privado.test"}) check(!raw.contains(secret));
        return new JSONObject(raw);
    }
    private static void reject(String body, JSONObject data) throws Exception {
        int before = calls;
        response = body;
        try {
            new DirectVoice.Writer().compose(GOOGLE, data, true);
            throw new AssertionError("Se esperaba un aviso seguro");
        } catch (DirectVoice.Failure failure) {
            check(failure.getCause() == null && !failure.getMessage().contains(GOOGLE));
            check(calls == before + 1 && last.closed.getCount() == 0);
        }
    }
    private static void cancellation() throws Exception {
        DirectVoice.Writer writer = new DirectVoice.Writer();
        reading = new CountDownLatch(1);
        response = gemini(LINE).toString();
        FutureTask<Boolean> task = new FutureTask<>(() -> {
            try { writer.compose(GOOGLE, data(), true); return false; }
            catch (InterruptedException expected) { return true; }
        });
        new Thread(task).start();
        check(reading.await(2, TimeUnit.SECONDS));
        writer.cancel();
        check(task.get(3, TimeUnit.SECONDS));
        check(last.closed.getCount() == 0);
        int before = calls;
        try { writer.compose(GOOGLE, data(), true); throw new AssertionError("Se ignoró la cancelación"); }
        catch (InterruptedException expected) { check(calls == before); }
    }
    public static void main(String[] args) throws Exception {
        URL.setURLStreamHandlerFactory(protocol -> "https".equals(protocol) ? new URLStreamHandler() {
            @Override protected URLConnection openConnection(URL url) {
                calls++;
                return last = new Mock(url);
            }
        } : null);
        for (boolean gemini : new boolean[]{true, false})
            check(!new DirectVoice.Writer().compose("", data().put("preview", true), gemini).getString("text").isEmpty());
        check(calls == 0);

        JSONObject g = request(true);
        check("gemini-3.8-flash".equals(g.getString("model")) && g.length() == 2);
        JSONArray messages = g.getJSONArray("messages");
        check(messages.length() == 2 && "system".equals(messages.getJSONObject(0).getString("role")));
        check("user".equals(messages.getJSONObject(1).getString("role")));
        JSONObject context = new JSONObject(messages.getJSONObject(1).getString("content"));
        check(context.getString("soul").equals(NOTE) && !messages.getJSONObject(0).getString("content").contains("alguna pausa entre ideas"));
        check(!context.getBoolean("research") && context.getJSONArray("recent").length() == 1);
        check("Ana".equals(context.getString("listener")) && "Aire".equals(context.getJSONObject("current").getString("title")));
        JSONObject o = request(false);
        check("web_search".equals(o.getJSONArray("tools").getJSONObject(0).getString("type")));
        check(new JSONObject(o.getString("input")).length() == 3 && !o.getString("input").contains("Ana"));
        check(!o.toString().contains("alguna pausa entre ideas"));
        // Se filtra el resultado en el dispositivo, sin enviar la nota al buscador.
        String veto="Evita «del mar al cielo». Tono tranquilo.";
        int before=calls;
        response=openAI().toString();
        try{
            new DirectVoice.Writer().compose(OPEN,data().put("soul",veto),false);
            throw new AssertionError("Se aceptó una frase vetada procedente de una búsqueda");
        }catch(DirectVoice.Failure safe){
            check(calls==before+1 && !safe.getMessage().contains(veto));
            String sent=new String(last.out.toByteArray(),StandardCharsets.UTF_8);
            check(!sent.contains("del mar al cielo")&&!sent.contains("Tono tranquilo")&&!sent.contains("soul"));
        }
        reject(gemini(LINE).toString(),data().put("soul",veto));
        reject(gemini("Desde la barra, junto a Aire.").toString(),data());
        reject(gemini("Del mar al cielo, suena otro tema.").toString(),data().put("recent",new JSONArray().put("Del mar al cielo nos vamos lejos.")));

        for (int code : new int[]{302, 401, 403, 429, 500}) {
            status = code;
            reject(GOOGLE, data());
        }
        status = 200;
        reject(gemini(NOTE).toString(), data());
        reject("respuesta incompleta " + GOOGLE, data());
        for (String text : new String[]{"", "Prueba " + GOOGLE, "Lee https://privado.test", "[laughs] Ja", "Otra intervención"})
            reject(gemini(text).toString(), data());
        reject(gemini("uno dos tres cuatro cinco seis siete ocho nueve diez").toString(), data().put("length","short"));
        JSONObject partial = gemini(LINE);
        partial.getJSONArray("choices").getJSONObject(0).put("finish_reason", "length");
        reject(partial.toString(), data());
        JSONObject duplicate = gemini(LINE);
        duplicate.getJSONArray("choices").put(duplicate.getJSONArray("choices").get(0));
        reject(duplicate.toString(), data());
        reject(new String(new char[524289]).replace((char)0,'x'), data());
        cancellation();
        System.out.println("OK · " + checks + " comprobaciones de guion separado y privacidad.");
    }
}
