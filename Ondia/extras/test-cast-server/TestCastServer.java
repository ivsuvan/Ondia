package es.ivsu.ondia;

import android.content.Context;
import android.os.Looper;
import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;

import java.io.*;
import java.net.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicInteger;

import org.json.JSONObject;

/** Extremos reales de HTTP en loopback, credenciales y audio de prueba. */
public final class TestCastServer {
    static final InetAddress IP;
    static {
        try { IP = InetAddress.getByName("127.0.0.1"); }
        catch (UnknownHostException invalid) { throw new ExceptionInInitializerError(invalid); }
    }
    static final byte[] AUDIO = new byte[227911];
    static final String TOKEN = "secret-ondia", KEY = "secret-subsonic";
    static final String RECEIVER = "https://www.gstatic.com";
    static final AtomicInteger hits = new AtomicInteger();
    static final CountDownLatch waiting = new CountDownLatch(1), ready = new CountDownLatch(1);
    static final Context app = new Context();
    static String origin;

    static void respond(HttpExchange call) throws IOException {
        try (call) {
            String path = call.getRequestURI().getPath();
            boolean sub = path.equals("/music/rest/stream.view");
            if (sub) {
                String form = new String(call.getRequestBody().readAllBytes(), StandardCharsets.UTF_8);
                assert call.getRequestMethod().equals("POST") && form.contains("&id=a&") && form.contains("&apiKey="+KEY);
            } else {
                assert path.matches("/v1/audio/[a-z]+") && ("Bearer "+TOKEN).equals(call.getRequestHeaders().getFirst("Authorization"));
            }
            hits.incrementAndGet();
            call.getResponseHeaders().set("X-Secret", origin+"/"+TOKEN+"/"+KEY);
            call.getResponseHeaders().set("Content-Type", "audio/flac");
            if (sub) {
                // Music de Nextcloud puede no devolver Content-Length.
                call.sendResponseHeaders(200, 0);
                call.getResponseBody().write(AUDIO);
                return;
            }
            if (path.endsWith("/slow")) {
                waiting.countDown();
                try { ready.await(5, TimeUnit.SECONDS); } catch (InterruptedException ignored) {}
            }
            if (path.endsWith("/bad")) {
                call.sendResponseHeaders(401, -1);
                return;
            }
            String[] span = call.getRequestHeaders().getFirst("Range").substring(6).split("-");
            int first = Integer.parseInt(span[0]), last = Math.min(AUDIO.length-1,Integer.parseInt(span[1]));
            call.getResponseHeaders().set("Content-Range", "bytes "+first+"-"+last+"/"+AUDIO.length);
            call.sendResponseHeaders(206, last-first+1);
            call.getResponseBody().write(AUDIO, first, last-first+1);
        }
    }

    static final class Response {
        final String headers;
        final byte[] body;
        Response(byte[] message) {
            String data = new String(message, StandardCharsets.ISO_8859_1);
            int pos = data.indexOf("\r\n\r\n");
            assert pos >= 0;
            headers = data.substring(0, pos);
            body = Arrays.copyOfRange(message, pos+4, message.length);
            assert !headers.contains(origin) && !headers.contains(TOKEN) && !headers.contains(KEY)
                    && !headers.replace(RECEIVER,"").contains("://") && !headers.contains("Authorization") && !headers.contains("X-Secret");
            assert headers.contains("Connection: close") && headers.contains("Cache-Control: no-store");
        }

        Response status(int code) {
            assert headers.startsWith("HTTP/1.1 "+code+" ") : headers;
            return this;
        }

        void has(String expected) { assert headers.contains(expected) : headers; }
        void is(byte[] bytes) { assert Arrays.equals(body,bytes) : "Recibidos "+body.length+" de "+bytes.length; }
    }

    static Response request(String url,String method,String extra) throws IOException {
        URI uri = URI.create(url);
        try (Socket socket = new Socket(IP, uri.getPort())) {
            socket.setSoTimeout(3500);
            String text = method+" "+uri.getRawPath()+" HTTP/1.1\r\nHost: "+uri.getRawAuthority()+"\r\n"+extra+"\r\n";
            socket.getOutputStream().write(text.getBytes(StandardCharsets.US_ASCII));
            return new Response(socket.getInputStream().readAllBytes());
        }
    }

    static Response range(String url,String bytes) throws IOException {
        return request(url,"GET","Range: bytes="+bytes+"\r\n");
    }

    static JSONObject song(String id) {
        return new JSONObject().put("id","r"+Integer.toHexString(origin.hashCode())+"_"+id)
                .put("src","remote").put("stream","/v1/audio/"+id);
    }

    static JSONObject local(String uri) {
        return new JSONObject().put("src","local").put("uri",uri);
    }

    static String detect(CastServer.Track track) throws Exception {
        FutureTask<String> task = new FutureTask<>(track::detectMime);
        new Thread(task).start();
        return task.get(3, TimeUnit.SECONDS);
    }

    interface Check { void check() throws Exception; }

    static void reject(Check check) throws Exception {
        try { check.check(); throw new AssertionError("Se aceptó una operación no válida"); }
        catch (IOException expected) {}
    }

    static void http(CastServer proxy) throws Exception {
        JSONObject demo = new JSONObject().put("src","demo").put("id","d1");
        CastServer.Track track = proxy.publish(demo,null,null,"","");
        assert detect(track).equals("audio/mpeg");
        String url = track.url;
        assert URI.create(url).getPath().matches("/[0-9a-f]{48}") && !url.contains("mp3");
        byte[] expected = Files.readAllBytes(Path.of("demo.mp3"));
        String cors = "Origin: "+RECEIVER+"\r\n";
        Response options = request(url,"OPTIONS",cors+"Access-Control-Request-Headers: range,accept-encoding,content-type\r\n"
                +"Access-Control-Request-Private-Network: true\r\n").status(204);
        options.has("Access-Control-Allow-Origin: "+RECEIVER);
        options.has("Access-Control-Allow-Private-Network: true");
        options.has("Access-Control-Allow-Headers: Range");
        options.has("Accept-Encoding");
        options.has("Vary: Origin");
        assert options.body.length == 0;
        request(url,"OPTIONS",cors+cors).status(400);
        Response invalid = request(url,"OPTIONS","Origin: https://user@invalid.invalid/path\r\n").status(204);
        assert !invalid.headers.contains("Access-Control-Allow-Origin");
        Response head = request(url,"HEAD","").status(200);
        head.has("Content-Length: "+expected.length);
        assert head.body.length == 0;
        assert !track.requested() && !track.delivered();
        Response sample = request(url,"GET",cors+"Range: bytes=1-13\r\n").status(206);
        sample.has("Access-Control-Allow-Origin: "+RECEIVER);
        assert track.requested() && track.delivered();
        sample.is(Arrays.copyOfRange(expected,1,14));
        sample.has("Content-Range: bytes 1-13/"+expected.length);
        sample.has("Content-Length: 13");
        sample.has("Content-Type: audio/mpeg");
        sample.has("Access-Control-Expose-Headers:");
        range(url,"0-0").status(206).is(Arrays.copyOf(expected,1));
        range(url,"-7").status(206).is(Arrays.copyOfRange(expected,expected.length-7,expected.length));
        range(url,(expected.length-12)+"-").status(206).is(Arrays.copyOfRange(expected,expected.length-12,expected.length));
        range(url,(expected.length-20)+"-99999999").status(206).is(Arrays.copyOfRange(expected,expected.length-20,expected.length));
        request(url,"GET","").status(200).is(expected);
        for (String bad : List.of("-","-0","0-1,4-7","8-1","aaa-bbb","0999999999999999999999999-",expected.length+"-"))
            range(url,bad).status(416).has("Content-Range: bytes */"+expected.length);
        request(url,"GET","range: bytes=0-7\r\nRANGE: bytes=4-6\r\n").status(400);
        request(url,"GET","Host: otro\r\n").status(400);
        request(url,"GET","a: "+"a".repeat(12300)+"\r\n").status(431);
        request(url,"POST","").status(405);
        request(url+"/fake","GET","").status(404);
        request(url+"/../demo.mp3","GET","").status(404);
        String next = proxy.publish(demo,null,null,"","").url;
        assert !next.equals(url);
        request(url,"GET","").status(404);
        reject(track::detectMime);
        proxy.revoke();
        request(next,"HEAD","").status(404);
        reject(()->proxy.publish(demo.put("id","../1"),null,null,"",""));
        System.out.println("Demo, CORS, GET, HEAD, rangos, errores y rotación de ruta correctos");
    }

    static void files(CastServer proxy) throws Exception {
        byte[] tagged = new byte[]{'I','D','3',4,0,0,0,0,0,2,0,0,'f','L','a','C',0,0};
        Files.write(Path.of("music"),tagged);
        CastServer.Track withID3 = proxy.publish(local("content://media/audio/14"),null,null,"","");
        assert detect(withID3).equals("audio/flac");
        request(withID3.url,"GET","").status(200).is(tagged);
        Files.write(Path.of("music"),AUDIO);
        Files.write(Path.of("pipe"),AUDIO);
        CastServer.Track track = proxy.publish(local("content://media/audio/14"),null,null,"","");
        assert detect(track).equals("audio/flac");
        range(track.url,"92342-92348").status(206).is(Arrays.copyOfRange(AUDIO,92342,92349));
        CastServer.Track pipe = proxy.publish(local("content://media/audio/pipe"),null,null,"","");
        assert detect(pipe).equals("audio/flac");
        Response stream = range(pipe.url,"0-").status(200);
        stream.has("Accept-Ranges: none");
        stream.is(AUDIO);
        Path root = Path.of("viajes",UUID.randomUUID().toString());
        Files.createDirectories(root);
        Path file = root.resolve("m1.audio");
        byte[] bytes = "OggS pista de la sesión".getBytes(StandardCharsets.UTF_8);
        Files.write(file,bytes);
        JSONObject item = local(file.toUri().toString()).put("tripAudio","m1.audio").put("audioBytes",bytes.length);
        CastServer.Track offline = proxy.publish(item,null,null,"","");
        assert detect(offline).equals("audio/ogg");
        request(offline.url,"GET","").status(200).is(bytes);
        Files.delete(file);
        Files.createSymbolicLink(file, Path.of("music").toAbsolutePath());
        request(offline.url,"GET","").status(502);
        reject(()->proxy.publish(local("https://invalid.invalid"),null,null,"",""));
        reject(()->proxy.publish(local(file.toUri().toString()),null,null,"",""));
        System.out.println("MediaStore, flujo de tamaño desconocido y viaje privado correctos");
    }

    static void remote(CastServer proxy,StreamCache cache) throws Exception {
        CastServer.Track track = proxy.publish(song("a"),cache,null,origin,TOKEN);
        assert !track.url.contains(TOKEN) && !track.url.contains(origin);
        assert detect(track).equals("audio/flac") && hits.get()==1;
        request(track.url,"HEAD","").status(200).has("Content-Type: audio/flac");
        range(track.url,"0-222").status(206).is(Arrays.copyOf(AUDIO,223));
        assert hits.get()==1 : "El sondeo repitió una descarga";
        request(track.url,"GET","").status(200).is(AUDIO);
        reject(()->proxy.publish(song("a").put("stream","/v1/catalog"),cache,null,origin,TOKEN));
        SubsonicClient account = new SubsonicClient(origin+"/music","","key","",KEY);
        JSONObject music = new JSONObject().put("src","subsonic").put("scope",account.scope()).put("subId","a");
        int before = hits.get();
        CastServer.Track sub = proxy.publish(music,cache,account,origin,TOKEN);
        assert !sub.url.contains(KEY) && !sub.url.contains(origin);
        assert detect(sub).equals("audio/flac");
        Response head = request(sub.url,"HEAD","").status(200);
        head.has("Accept-Ranges: bytes");
        head.has("Content-Length: "+AUDIO.length);
        range(sub.url,"0-1").status(206).is(Arrays.copyOf(AUDIO,2));
        assert hits.get() == before+1;
        request(sub.url,"GET","").status(200).is(AUDIO);
        range(sub.url,"192165-").status(206).is(Arrays.copyOfRange(AUDIO,192165,AUDIO.length));

        JSONObject row = new JSONObject().put("id","a").put("size",2*AUDIO.length).put("suffix","mp3")
                .put("contentType","audio/mpeg").put("transcodedContentType","audio/flac").put("transcodedSuffix","flac");
        JSONObject converted = SubsonicLibrary.scan(account.scope(), (m,p) -> new JSONObject().put("searchResult3",
                p[p.length-1].equals("0") ? new JSONObject().put("song",row) : new JSONObject()), null).values().iterator().next();
        assert converted.optString("transcodedSuffix").equals("flac") && converted.optString("contentType").equals("audio/mpeg");
        CastServer.Track transformed = proxy.publish(converted,cache,account,origin,TOKEN);
        assert detect(transformed).equals("audio/flac");
        request(transformed.url,"HEAD","").status(200).has("Content-Length: "+AUDIO.length);
        range(transformed.url,"-2").status(206).is(Arrays.copyOfRange(AUDIO,AUDIO.length-2,AUDIO.length));
        reject(()->proxy.publish(music.put("scope","other"),cache,account,origin,TOKEN));
        CastServer.Track bad = proxy.publish(song("bad"),cache,null,origin,TOKEN);
        Response failure = request(bad.url,"GET","").status(502);
        assert failure.body.length==0;
        assert bad.requested() && !bad.delivered();
        CastServer.Track slow = proxy.publish(song("slow"),cache,null,origin,TOKEN);
        FutureTask<String> probe = new FutureTask<>(slow::detectMime);
        new Thread(probe).start();
        assert waiting.await(3,TimeUnit.SECONDS);
        proxy.revoke();
        ready.countDown();
        try { probe.get(3,TimeUnit.SECONDS); throw new AssertionError(); }
        catch (ExecutionException expected) { assert expected.getCause() instanceof IOException; }
        request(slow.url,"GET","").status(404);
        System.out.println("Ondia y Subsonic, reutilización de conexión, privacidad y cancelación correctas");
    }

    static void changing(CastServer proxy) throws Exception {
        long total = 32L << 20;
        try (RandomAccessFile large = new RandomAccessFile("music","rw")) {
            large.setLength(total);
        }
        CastServer.Track old = proxy.publish(local("content://media/audio/14"),null,null,"","");
        URI url = URI.create(old.url);
        try (Socket reading = new Socket()) {
            reading.setReceiveBufferSize(8192);
            reading.connect(new InetSocketAddress(IP,url.getPort()));
            reading.setSoTimeout(3000);
            String request = "GET "+url.getPath()+" HTTP/1.1\r\nHost: "+url.getAuthority()+"\r\n\r\n";
            reading.getOutputStream().write(request.getBytes(StandardCharsets.US_ASCII));
            InputStream input = reading.getInputStream();
            byte[] block = new byte[8192];
            int n = input.read(block);
            assert n > 0;
            CastServer.Track next = proxy.publish(local("content://media/audio/pipe"),null,null,"","");
            long received = n;
            try {
                while ((n = input.read(block)) >= 0) received += n;
            } catch (SocketException reset) {}
            assert received < total;
            request(old.url,"GET","").status(404);
            request(next.url,"GET","").status(200).is(AUDIO);
        }
        System.out.println("La nueva pista interrumpe una transferencia en curso");
    }

    static void radio(CastServer proxy) throws Exception {
        byte[] mp3 = Files.readAllBytes(Path.of("demo.mp3"));
        reject(() -> proxy.publishLive(null,"audio/mpeg"));
        reject(() -> proxy.publishLive(out -> {}, "audio/aac\r\nX-Header: yes"));
        AtomicInteger listeners = new AtomicInteger();
        CastServer.Track live = proxy.publishLive(out -> {
            listeners.incrementAndGet();
            out.write(mp3[0]);
            out.write(mp3,1,mp3.length-1);
        }, "audio/mpeg");
        assert detect(live).equals("audio/mpeg");
        String cors = "Origin: "+RECEIVER+"\r\n";
        request(live.url,"OPTIONS",cors).status(204).has("Access-Control-Allow-Origin: "+RECEIVER);
        Response head = request(live.url,"HEAD",cors).status(200);
        head.has("Content-Type: audio/mpeg");
        head.has("Accept-Ranges: none");
        assert !head.headers.contains("\r\nContent-Length:") && head.body.length == 0;
        assert !live.requested() && !live.delivered() && listeners.get()==0;
        request(live.url+"/otro","GET","").status(404);
        request(live.url,"GET","Host: otro\r\n").status(400);
        assert listeners.get()==0;
        Response radio = request(live.url,"GET",cors+"Range: bytes=100-199\r\n").status(200);
        radio.has("Access-Control-Allow-Origin: "+RECEIVER);
        radio.has("Accept-Ranges: none");
        assert !radio.headers.contains("\r\nContent-Length:") && !radio.headers.contains("\r\nContent-Range:");
        radio.is(mp3);
        assert live.requested() && live.delivered();
        request(live.url,"GET","").status(200).is(mp3);
        assert listeners.get()==2;

        // El codificador aún no tiene un bloque. Sustituir la ruta debe
        // despertar a todos los lectores sin esperar a la siguiente muestra.
        CountDownLatch entered = new CountDownLatch(2), exited = new CountDownLatch(2);
        CastServer.Track pending = proxy.publishLive(out -> {
            entered.countDown();
            try { Thread.sleep(10000); }
            catch (InterruptedException stopped) { exited.countDown(); }
        }, "audio/aac");
        request(live.url,"GET","").status(404);
        reject(live::detectMime);
        FutureTask<Response> first = new FutureTask<>(() -> request(pending.url,"GET",""));
        FutureTask<Response> second = new FutureTask<>(() -> request(pending.url,"GET",""));
        new Thread(first).start();
        new Thread(second).start();
        assert entered.await(2,TimeUnit.SECONDS);
        assert pending.requested() && !pending.delivered();
        CastServer.Track next = proxy.publish(new JSONObject().put("src","demo").put("id","d1"),null,null,"","");
        assert exited.await(1,TimeUnit.SECONDS) : "Lectores retenidos al retirar la emisión";
        for (FutureTask<Response> client : List.of(first,second)) {
            Response stopped = client.get(1,TimeUnit.SECONDS).status(200);
            assert stopped.body.length == 0;
        }
        request(pending.url,"HEAD","").status(404);
        range(next.url,"0-3").status(206).is(Arrays.copyOf(mp3,4));
        System.out.println("Directo sin tamaño ni rangos, sondeo sin consumo, reconexión y cierre de lectores correctos");
    }

    static void peers(CastServer proxy) throws Exception {
        assert CastServer.localAddress(InetAddress.getByName("fd01:1234::1"));
        assert !CastServer.localAddress(InetAddress.getByName("2001:db8::2"));
        assert !CastServer.localAddress(InetAddress.getByName("fe80::1"));
        String host = "[fd01:1234:0:0:0:0:0:1]:47001";
        for (String candidate : List.of("[fd01:1234::1]:47001", "[fd01:1234::1]:47002", "[fd01:1234::2]:47001","other:47001")) {
            String query = "GET /token HTTP/1.1\r\nHost: "+candidate+"\r\n\r\n";
            CastRequest data = CastRequest.read(new ByteArrayInputStream(query.getBytes(StandardCharsets.US_ASCII)),
                    new ByteArrayOutputStream(),host,"/token");
            assert (data!=null) == candidate.equals("[fd01:1234::1]:47001");
        }
        CastServer.Track track = proxy.publish(local("content://media/audio/14"),null,null,"","");
        URI url = URI.create(track.url);
        try (Socket fromOther = new Socket()) {
            fromOther.bind(new InetSocketAddress(InetAddress.getByName("127.0.0.2"),0));
            fromOther.connect(new InetSocketAddress(IP,url.getPort()));
            fromOther.setSoTimeout(2000);
            try { assert fromOther.getInputStream().read()==-1; }
            catch (SocketException reset) {}
        }
        try (Socket idle = new Socket(IP,url.getPort())) {
            idle.setSoTimeout(8500);
            idle.getOutputStream().write('G');
            assert idle.getInputStream().read()==-1;
        }
        try (Socket pending = new Socket(IP,url.getPort())) {
            pending.setSoTimeout(2500);
            pending.getOutputStream().write("GET /".getBytes(StandardCharsets.US_ASCII));
            Thread.sleep(50);
            proxy.close();
            try { assert pending.getInputStream().read()==-1; }
            catch (SocketException reset) {}
        }
        reject(()->request(track.url,"GET",""));
        reject(()->proxy.publish(local("content://media/audio/14"),null,null,"",""));
        System.out.println("Receptor único, caducidad de cabeceras y cierre del puerto correctos");
    }

    public static void main(String[] args) throws Exception {
        Looper.getMainLooper();
        new Random(42).nextBytes(AUDIO);
        System.arraycopy("fLaC".getBytes(StandardCharsets.US_ASCII),0,AUDIO,0,4);
        HttpServer server = HttpServer.create(new InetSocketAddress(IP,0),0);
        origin = "http://127.0.0.1:"+server.getAddress().getPort();
        server.createContext("/",TestCastServer::respond);
        server.start();
        try (CastServer proxy = new CastServer(app,IP,IP);
             StreamCache cache = new StreamCache(app.getFilesDir(),()->{})) {
            reject(()->new CastServer(app,IP,InetAddress.getByName("0.0.0.0")));
            reject(()->new CastServer(app,InetAddress.getByName("192.0.2.10"),IP));
            http(proxy);
            files(proxy);
            remote(proxy,cache);
            changing(proxy);
            radio(proxy);
            peers(proxy);
        } finally {
            ready.countDown();
            server.stop(0);
        }
    }
}
