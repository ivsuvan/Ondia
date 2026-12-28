package es.ivsu.ondia;

import android.media.MediaDataSource;
import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import java.io.*;
import java.net.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicInteger;
import org.json.JSONObject;

/** El lector y las peticiones HTTP son reales. Solo se simulan las piezas del SDK. */
public final class CacheProbe {
    private static final String CODE = "ondia-test";
    private static final Map<String, JSONObject> library = new LinkedHashMap<>();
    private static final List<String> requests = new CopyOnWriteArrayList<>();
    private static final CountDownLatch slow = new CountDownLatch(1), finish = new CountDownLatch(1);
    private static final AtomicInteger changes = new AtomicInteger();
    private static final class Block {
        final String id;
        final CountDownLatch waiting = new CountDownLatch(1), release = new CountDownLatch(1);
        Block(String id){this.id=id;}
    }
    private static volatile Block blocked;
    private static String base;
    private static SubsonicClient sub;
    private static File dir;
    private static byte[] body(String id) {
        byte[] audio = new byte[212347];
        new Random(id.hashCode()).nextBytes(audio);
        audio[0] = 'I'; audio[1] = 'D'; audio[2] = '3';
        return audio;
    }
    private static void serve(HttpExchange ex) throws IOException {
        try (HttpExchange r = ex) {
            String path = r.getRequestURI().getPath();
            boolean music = path.equals("/music/rest/stream.view");
            if (music) {
                String form = new String(r.getRequestBody().readAllBytes(), StandardCharsets.UTF_8);
                if (!r.getRequestMethod().equals("POST") || !form.contains("&id=c&") ||
                        !form.contains("&format=raw") || !form.contains("&apiKey=test-account")) {
                    r.sendResponseHeaders(401,-1); return;
                }
            } else if (!path.startsWith("/v1/audio/") ||
                    !("Bearer "+ CODE).equals(r.getRequestHeaders().getFirst("Authorization"))) {
                r.sendResponseHeaders(401,-1); return;
            }
            String id = music ? "c" : path.substring(path.lastIndexOf('/') + 1);
            requests.add(id);
            byte[] bytes = body(id);
            String range = r.getRequestHeaders().getFirst("Range");
            if ("html".equals(id)) {
                r.getResponseHeaders().add("Content-Type", "text/html");
                r.sendResponseHeaders(200, -1); return;
            }
            if ("big".equals(id)) {
                r.sendResponseHeaders(200, 75L * 1024 * 1024); return;
            }
            r.getResponseHeaders().set("Content-Type","audio/mpeg");
            if (music) {
                // Servidor que ignora Range y responde sin longitud conocida.
                r.sendResponseHeaders(200, 0);
                r.getResponseBody().write(bytes);
                return;
            }
            if (range == null || !range.startsWith("bytes=")) {
                r.sendResponseHeaders(416, -1); return;
            }
            String[] span = range.substring(6).split("-", -1);
            int first = Integer.parseInt(span[0]);
            int last = span[1].isEmpty() ? bytes.length - 1 : Math.min(bytes.length - 1,Integer.parseInt(span[1]));
            r.getResponseHeaders().set("Content-Range", "bytes "+first+"-"+last+"/"+bytes.length);
            r.getResponseHeaders().set("Connection", "close");
            r.sendResponseHeaders(206, last - first + 1);
            Block b = blocked;
            if (b != null && id.equals(b.id) && first >= 131072) {
                b.waiting.countDown();
                try { b.release.await(5,TimeUnit.SECONDS); } catch(InterruptedException ignore) {}
            }
            if ("slow".equals(id)) {
                r.getResponseBody().write(bytes, first, 256);
                r.getResponseBody().flush();
                slow.countDown();
                try { finish.await(5, TimeUnit.SECONDS); } catch(InterruptedException ignore) {}
                first += 256;
            }
            if ("short".equals(id)) last -= 512;
            if (last >= first) r.getResponseBody().write(bytes, first, last - first + 1);
        }
    }
    private static String item(String id) {
        if (id.equals("a") || id.equals("c")) return id;
        return "r"+Integer.toHexString(base.hashCode())+"_"+id;
    }
    private static JSONObject song(String id) { return library.get(item(id)); }
    private static List<String> queue(String names) {
        List<String> result = new ArrayList<>();
        for (String name : names.split(" ")) result.add(item(name));
        return result;
    }
    private static void play(StreamCache cache, String names, int depth) {
        cache.plan(depth,true,queue(names),0,0,0,new JSONObject(),library,sub,base,CODE);
    }
    private static void waitFor(StreamCache cache, int count) throws Exception {
        long end = System.nanoTime() + TimeUnit.SECONDS.toNanos(8);
        while (cache.ready() != count && System.nanoTime() < end) Thread.sleep(20);
        assert cache.ready() == count : "Preparadas "+cache.ready()+"/"+count+" · "+requests;
    }
    private static void verify(MediaDataSource data, String id) throws Exception {
        byte[] bytes = body(id);
        assert data != null && data.getSize() == bytes.length;
        byte[] read = new byte[9007];
        for (int at : new int[]{201123, 42, 0, 211000, 100000, 63001, 2}) {
            int n = data.readAt(at, read, 7, 9000);
            assert n == Math.min(9000,bytes.length-at);
            for (int j=0; j<n; j++) assert read[j+7] == bytes[at+j];
        }
        assert data.readAt(bytes.length,read,0,1) == -1;
    }
    private static void first() throws Exception {
        try (StreamCache cache = new StreamCache(dir, changes::incrementAndGet)) {
            play(cache,"a slow e b",3);
            play(cache,"a b c d e f",4);
            assert cache.target()==4;
            waitFor(cache,4);
            assert requests.equals(List.of("b","c","d","e")) : requests;
            assert cache.cached(song("b"),sub,base,"wrong")==null;
            assert cache.cached(song("b"),sub,base+"/other",CODE)==null;
            assert cache.cached(new JSONObject(song("b").toString()),sub,base,CODE)==null;
            assert cache.cached(song("c"),sub.copy(),base,CODE)==null;
            assert dir.list().length == 0;
            try (MediaDataSource active = cache.source(song("c"),sub,base,CODE);
                 MediaDataSource analysis = cache.cached(song("c"),sub,base,CODE)) {
                play(cache,"c e b d",3);
                assert cache.ready()==3 && cache.target()==3;
                try (MediaDataSource current = cache.source(song("c"),sub,base,CODE)) {
                    verify(current,"c");
                }
                play(cache,"c e b d",0);
                assert cache.ready()==0 && cache.target()==0;
                assert cache.cached(song("c"),sub,base,CODE)==null;
                cache.close();
                verify(active,"c");
                verify(analysis,"c");
                analysis.close();
                verify(active,"c");
            }
            assert requests.size()==4 && changes.get()>4;
        }
        System.out.println("OK · 4 posiciones, ambos servidores, aislamiento y lectores independientes");
    }
    private static void boundaries() throws Exception {
        try (StreamCache cache = new StreamCache(dir, () -> {})) {
            requests.clear();
            List<String> q = queue("a b c d e");
            JSONObject blocks = new JSONObject().put("0",true).put("3",true);
            cache.plan(4,false,q,0,0,2,blocks,library,sub,base,CODE);
            assert cache.target()==2;
            cache.plan(4,false,q,3,1,0,blocks,library,sub,base,CODE);
            assert cache.target()==3;
            cache.plan(4,true,q,3,2,0,blocks,library,sub,base,CODE);
            assert cache.target()==0;
            cache.plan(4,true,q,2,1,1,blocks,library,sub,base,CODE);
            assert cache.target()==0;
            cache.plan(4,false,q,0,0,0,blocks,library,sub,base,CODE);
            Thread.sleep(800);
            assert requests.isEmpty();
            play(cache,"a b b a c d",4);
            waitFor(cache,2);
            assert cache.target()==2 && requests.equals(List.of("b","c"));
            cache.plan(4,false,q,0,0,0,blocks,library,sub,base,"changed");
            assert cache.ready()==1;
            cache.plan(4,false,q,0,0,0,blocks,library,sub.copy(),base,"changed");
            assert cache.ready()==0;
        }
        System.out.println("OK · pausa, repetición, temporizador, duplicados, rotación de credenciales");
    }
    private static void failures() throws Exception {
        try (StreamCache cache = new StreamCache(dir, () -> {})) {
            requests.clear();
            play(cache,"a html big short b",4);
            waitFor(cache,1);
            assert cache.failed()==3;
            assert requests.containsAll(List.of("html","big","short","b")) : requests;
            for (String id : List.of("html","big","short"))
                assert cache.cached(song(id),sub,base,CODE)==null;
            assert dir.list().length == 0;
            try (MediaDataSource fallback = cache.source(song("d"),sub,base,CODE)) {
                assert fallback instanceof Net.Stream;
                assert fallback.getSize()==-1 && !requests.contains("d");
                FutureTask<Long> probe = new FutureTask<>(fallback::getSize);
                new Thread(probe).start();
                assert probe.get(3,TimeUnit.SECONDS)==body("d").length;
                assert fallback.getSize()==body("d").length;
            }
            play(cache,"a slow b",3);
            assert slow.await(3,TimeUnit.SECONDS);
            long started = System.nanoTime();
            play(cache,"a f b",3);
            assert System.nanoTime()-started < TimeUnit.MILLISECONDS.toNanos(400);
            waitFor(cache,2);
            assert System.nanoTime()-started < TimeUnit.SECONDS.toNanos(3) : "La conexión obsoleta ha bloqueado la cola nueva";
            finish.countDown();
            assert cache.failed()==0;
            assert cache.cached(song("slow"),sub,base,CODE)==null;
            assert Collections.frequency(requests,"b")==1;
            try (MediaDataSource data = cache.cached(song("f"),sub,base,CODE)) { verify(data,"f"); }
        }
        System.out.println("OK · errores HTTP, truncado, límite de tamaño, cancelación y recuperación");
    }
    // Leer como el decodificador. Una lectura puede devolver solo el resto de
    // su página, especialmente al atravesar los límites de los rangos HTTP.
    private static void span(MediaDataSource data, String id, int first, int end) throws Exception {
        byte[] expected = body(id), chunk = new byte[32778];
        while (first < end) {
            int length = Math.min(32768, end - first);
            int n = data.readAt(first,chunk,5,length);
            assert n > 0 && n <= length : "Lectura " + id + " a " + first + ": " + n;
            assert Arrays.equals(chunk,5,5+n,expected,first,first+n) : "Bytes distintos en " + id;
            first += n;
        }
    }
    private static void whole(MediaDataSource data, String id) throws Exception {
        int size = body(id).length;
        span(data,id,0,size);
        assert data.readAt(size,new byte[1],0,1)==-1;
    }
    private static File[] retained(File dir) {
        File[] audio = new File(dir,"replay-v1").listFiles(f -> f.getName().endsWith(".audio"));
        return audio==null ? new File[0] : audio;
    }
    private static void published(File dir, int count) throws Exception {
        long end = System.nanoTime() + TimeUnit.SECONDS.toNanos(5);
        while (retained(dir).length < count && System.nanoTime() < end) Thread.sleep(15);
        File[] files = retained(dir);
        assert files.length == count : "Guardados " + files.length + "/" + count;
        for (File f : files) {
            try (DataInputStream in = new DataInputStream(new FileInputStream(f))) {
                long declared = in.readLong();
                assert declared == body("b").length && f.length() == declared + 8 : "Archivo incompleto " + f;
            }
            assert !f.getName().contains(CODE) && !f.getName().contains("test-account");
        }
    }
    private static void denied(StreamCache cache, JSONObject song, SubsonicClient account, String token) throws Exception {
        cache.plan(0,true,List.of(song.optString("id")),0,0,0,new JSONObject(),
                Map.of(song.optString("id"),song),account,base,token);
        assert cache.cached(song,account,base,token)==null;
        try (MediaDataSource data = cache.source(song,account,base,token)) {
            assert data.readAt(0,new byte[1],0,1)<0 : "Se ha reutilizado audio de otra cuenta";
        } catch (IOException expected) {
            // La cuenta simulada tampoco tiene autorización en el servidor.
        }
    }
    private static void replay(File root) throws Exception {
        int size = body("b").length;
        // La opción viene apagada. Activarla no debe retener ni los temas
        // vecinos ni las lecturas del analizador en una posición futura.
        try (StreamCache cache = new StreamCache(root,()->{})) {
            play(cache,"b",0);
            try (MediaDataSource data=cache.source(song("b"),sub,base,CODE)) { whole(data,"b"); }
            published(root,0);
            cache.configure(true,5);
            // Una preescucha no convierte el fragmento en una reproducción completa.
            for(String id:List.of("b","c")){
                try(MediaDataSource preview=cache.preview(song(id),sub,base,CODE)){
                    assert id.equals("c")?preview instanceof SubsonicStream:preview instanceof Net.Stream;
                    span(preview,id,0,5000);
                    span(preview,id,151000,155000);
                }
                assert cache.cached(song(id),sub,base,CODE)==null;
            }
            published(root,0);
            requests.clear();
            play(cache,"a b c d",3);
            waitFor(cache,3);
            try(MediaDataSource hit=cache.preview(song("c"),sub,base,CODE)){verify(hit,"c");}
            assert requests.equals(List.of("b","c","d"));
            System.out.println("OK · fragmentos de Wrapped en ambos servidores y reutilización de la precarga");
            assert cache.preloadBytes()==3L*size;
            try (MediaDataSource data=cache.cached(song("c"),sub,base,CODE)) { whole(data,"c"); }
            published(root,0);
            cache.plan(3,true,queue("a b c d"),1,0,0,new JSONObject(),library,sub,base,CODE);
            try (MediaDataSource data=cache.source(song("b"),sub,base,CODE)) { whole(data,"b"); }
            published(root,1);
            assert requests.equals(List.of("b","c","d")) : "Se descargó de nuevo la precarga " + requests;
            play(cache,"a",0);
            assert cache.preloadBytes()==0;
            // Leer el final antes del principio, repetir una zona y cerrar.
            // Aunque se entregan más bytes que el tamaño, faltan 40 000.
            try (MediaDataSource data=cache.source(song("e"),sub,base,CODE)) {
                span(data,"e",100000,size);
                span(data,"e",0,60000);
                span(data,"e",0,60000);
            }
            published(root,1);
            // El segundo plato abre y lee el final antes del relevo. Solo
            // al pasar a primer plano se rellena el tramo intermedio.
            try (MediaDataSource data=cache.source(song("e"),sub,base,CODE)) {
                span(data,"e",100000,size);
                span(data,"e",0,60000);
                span(data,"e",40000,80000);
                published(root,1);
                play(cache,"e",0);
                published(root,2);
                whole(data,"e");
            }
            play(cache,"c",0);
            try (MediaDataSource data=cache.source(song("c"),sub,base,CODE)) { whole(data,"c"); }
            published(root,3);
        }
        System.out.println("OK · precarga y retención independientes, saltos, huecos, solapes y Subsonic");
        // Se reconstruyen las fichas y el cliente, como tras reiniciar la app.
        try (StreamCache cache = new StreamCache(root,()->{})) {
            cache.configure(true,5);
            requests.clear();
            SubsonicClient restored = sub.copy();
            for (String id : List.of("b","e","c")) {
                JSONObject copy = new JSONObject(song(id).toString());
                cache.plan(0,true,List.of(item(id)),0,0,0,new JSONObject(),
                        Map.of(item(id),copy),restored,base,CODE);
                try (MediaDataSource saved=cache.cached(copy,restored,base,CODE)) { verify(saved,id); }
                try (MediaDataSource data=cache.source(copy,restored,base,CODE)) { whole(data,id); }
            }
            assert requests.isEmpty() : "Red al restaurar " + requests;
            JSONObject revision = new JSONObject(song("b").toString()).put("revision","otra-toma");
            assert cache.cached(revision,sub,base,CODE)==null;
            play(cache,"a b e c",3);
            waitFor(cache,3);
            assert requests.isEmpty() && cache.preloadBytes()==0 : "Se ha contado dos veces la misma pista";
            play(cache,"a",0);
            denied(cache,song("b"),sub,"token-distinto");
            SubsonicClient other = new SubsonicClient(base+"/music","","key","","otra-cuenta");
            JSONObject foreign = new JSONObject(song("c").toString()).put("scope",other.scope());
            denied(cache,foreign,other,CODE);
            published(root,3);
            play(cache,"d",0);
            Block pause = blocked = new Block("d");
            try (MediaDataSource data=cache.source(song("d"),sub,base,CODE)) {
                assert pause.waiting.await(4,TimeUnit.SECONDS);
                cache.configure(false,5);
                assert cache.cached(song("b"),sub,base,CODE)==null;
                pause.release.countDown();
                whole(data,"d");
            } finally { blocked=null; pause.release.countDown(); }
            cache.configure(true,5);
            published(root,3);
            play(cache,"b",0);
            File otherFile = new File(root,"otro-archivo.audio");
            Files.writeString(otherFile.toPath(),"independiente");
            try (MediaDataSource reading=cache.source(song("b"),sub,base,CODE)) {
                play(cache,"f",0);
                Block erase = blocked = new Block("f");
                try (MediaDataSource writing=cache.source(song("f"),sub,base,CODE)) {
                    assert erase.waiting.await(4,TimeUnit.SECONDS);
                    assert cache.clearStreams();
                    erase.release.countDown();
                    published(root,0);
                    verify(reading,"b");
                    whole(writing,"f");
                } finally { blocked=null; erase.release.countDown(); }
                assert Files.readString(otherFile.toPath()).equals("independiente");
            }
            published(root,0);
        }
        try (StreamCache cache = new StreamCache(root,()->{})) {
            cache.configure(true,5);
            requests.clear();
            for (String id : List.of("b","f","d")) {
                play(cache,id,0);
                try (MediaDataSource data=cache.source(song(id),sub,base,CODE)) { whole(data,id); }
                assert requests.contains(id) : "Reapareció el tema borrado o descartado " + id;
            }
            published(root,3);
            play(cache,"a b e c",3);
            waitFor(cache,3);
            assert cache.preloadBytes()==2L*size;
            assert cache.clearStreams();
            published(root,0);
            assert cache.preloadBytes()==2L*size;
            try (MediaDataSource preload=cache.cached(song("c"),sub,base,CODE)) { verify(preload,"c"); }
        }
        System.out.println("OK · reinicio, privacidad por cuenta, desactivar y borrar con lectores y escrituras activos");
        // Una actualización interrumpida puede dejar un temporal, y Android
        // puede purgar copias. Un archivo truncado nunca debe salir al lector.
        File folder = new File(root,"replay-v1");
        File orphan = new File(folder,"sin-completar.part");
        Files.writeString(orphan.toPath(),"pendiente");
        try (StreamCache cache = new StreamCache(root,()->{})) {
            cache.configure(true,5);
            play(cache,"e",0);
            try (MediaDataSource data=cache.source(song("e"),sub,base,CODE)) { whole(data,"e"); }
            published(root,1);
        }
        File stored = retained(root)[0];
        try (RandomAccessFile file=new RandomAccessFile(stored,"rw")) { file.setLength(size-512); }
        try (StreamCache cache = new StreamCache(root,()->{})) {
            cache.configure(true,5);
            requests.clear();
            play(cache,"e",0);
            assert cache.cached(song("e"),sub,base,CODE)==null;
            try (MediaDataSource data=cache.source(song("e"),sub,base,CODE)) { whole(data,"e"); }
            assert requests.contains("e");
            published(root,1);
            try (MediaDataSource data=cache.cached(song("e"),sub,base,CODE)) { verify(data,"e"); }
        }
        // El fichero más antiguo es disperso. El ensayo fuerza el límite
        // mínimo de 1 GiB sin transferir ni escribir un gigabyte de audio.
        File oldest = new File(folder,"antiguo.audio");
        try (RandomAccessFile sparse = new RandomAccessFile(oldest,"rw")) {
            sparse.setLength(1024L*1024*1024);
        }
        assert oldest.setLastModified(1000000);
        try (StreamCache cache = new StreamCache(root,()->{})) {
            cache.configure(true,1);
            long end=System.nanoTime()+TimeUnit.SECONDS.toNanos(3);
            while ((oldest.exists()||orphan.exists()) && System.nanoTime()<end) Thread.sleep(15);
            assert !orphan.exists() && !oldest.exists() && stored.exists();
            play(cache,"c",0);
            try (MediaDataSource data=cache.source(song("c"),sub,base,CODE)) { whole(data,"c"); }
            published(root,2);
        }
        System.out.println("OK · caché recuperable, copia truncada, restos temporales y límite por antigüedad");
    }
    public static void main(String[] args) throws Exception {
        dir = Files.createTempDirectory("ondia-stream").toFile();
        File durable = Files.createTempDirectory("ondia-replay").toFile();
        ExecutorService pool = Executors.newCachedThreadPool();
        HttpServer http = HttpServer.create(new InetSocketAddress("127.0.0.1",0),0);
        http.createContext("/",CacheProbe::serve);
        http.setExecutor(pool);
        http.start();
        try {
            base = "http://127.0.0.1:"+http.getAddress().getPort();
            sub = new SubsonicClient(base+"/music","","key","","test-account");
            library.put("a",new JSONObject().put("src","local").put("id","a"));
            library.put("c",new JSONObject().put("src","subsonic").put("id","c")
                    .put("scope",sub.scope()).put("subId","c"));
            for (String id : List.of("b","d","e","f","short","slow","html","big"))
                library.put(item(id),new JSONObject().put("src","remote").put("id",item(id)).put("stream","/v1/audio/"+id));
            first();
            boundaries();
            failures();
            replay(durable);
            try (StreamCache cache = new StreamCache(dir, () -> {})) {
                play(cache,"a b c d e",4);
                waitFor(cache,4);
                http.stop(0);
                for (String id : List.of("b","c","d","e"))
                    try (MediaDataSource data = cache.source(song(id),sub,base,CODE)) { verify(data,id); }
            }
            assert dir.list().length == 0;
            System.out.println("OK · lectura y saltos en las cuatro pistas tras apagar el servidor");
            try (StreamCache cache = new StreamCache(durable, () -> {})) {
                cache.configure(true,5);
                for (String id : List.of("e","c")) {
                    play(cache,id,0);
                    try (MediaDataSource data = cache.source(song(id),sub,base,CODE)) { verify(data,id); }
                }
            }
            System.out.println("OK · reapertura de Ondia y Subsonic sin servidor ni precarga");
        } finally {
            http.stop(0);
            pool.shutdownNow();
            dir.delete();
            try (var files=Files.walk(durable.toPath())) {
                files.sorted(Comparator.reverseOrder()).forEach(p -> p.toFile().delete());
            }
        }
    }
}
