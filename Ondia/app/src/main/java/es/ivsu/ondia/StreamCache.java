package es.ivsu.ondia;

import android.media.MediaDataSource;

import java.io.Closeable;
import java.io.File;
import java.io.IOException;
import java.io.InterruptedIOException;
import java.io.RandomAccessFile;
import java.net.HttpURLConnection;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.ScheduledThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import org.json.JSONObject;

/**
 * Reserva de la cola en reproducción. Solo se publican pistas completas.
 * Las lecturas del reproductor y del analizador nunca esperan a la descarga.
 * Las fuentes se identifican por la ficha original del catálogo y la sesión
 * activa. Al volver a sincronizar, una ficha sustituida invalida sus bytes.
 */
final class StreamCache implements Closeable {
    private static final long MIB = 1024L * 1024;
    private static final long LIMIT = 64 * MIB;
    private static final int DEBOUNCE_MS = 700;
    private final File dir;
    private final Runnable changed;
    // Solo hay un trabajo vigente. Si una conexión cancelada tarda en salir
    // de DNS o TLS, el siguiente salto no espera a que venza su temporizador.
    private final ScheduledThreadPoolExecutor worker = new ScheduledThreadPoolExecutor(2);
    private final List<Slot> future = new ArrayList<>(4);
    private Slot current;
    private final ReplayCache retained;
    synchronized void configure(boolean keep,int cacheGb){
        retained.configure(keep,cacheGb);
        if(!keep)forgetSaved();
    }
    private void forgetSaved(){
        if(current!=null&&current.data!=null&&current.data.offset!=0)current.clear();
        for(Slot slot:future)if(slot.data!=null&&slot.data.offset!=0)slot.clear();
    }
    boolean retaining(){return retained.enabled();}
    boolean clearStreams(){
        boolean ok=retained.clear();
        synchronized(this){forgetSaved();}
        return ok;
    }
    synchronized long preloadBytes(){
        long bytes=current==null||current.data==null||current.data.offset!=0?0:current.data.size;
        for(Slot slot:future)if(slot.data!=null&&slot.data.offset==0)bytes+=slot.data.size;
        return bytes;
    }
    private Job active;
    private boolean playing, closed;

    StreamCache(File dir, Runnable changed) {
        this.dir = dir;
        this.changed = changed;
        retained=new ReplayCache(dir,changed);
        worker.setRemoveOnCancelPolicy(true);
    }

    private static final class Slot {
        final JSONObject song;
        final SubsonicClient server;
        final String address, token;
        Audio data;
        int failures;
        long retryAt;

        Slot(JSONObject song, SubsonicClient server, String address, String token) {
            this.song = song;
            boolean sub = "subsonic".equals(song.optString("src"));
            this.server = sub ? server : null;
            this.address = sub ? "" : address;
            this.token = sub ? "" : token;
        }

        boolean matches(JSONObject song, SubsonicClient server, String address, String token) {
            if (song != this.song) return false;
            if (this.server != null) return this.server == server && server.matches(song);
            return this.address.equals(address) && this.token.equals(token);
        }

        void clear() {
            if (data != null) data.release();
            data = null;
        }
    }

    private Slot find(JSONObject song, SubsonicClient server, String address, String token) {
        if (current != null && current.matches(song, server, address, token)) return current;
        for (Slot slot : future) if (slot.matches(song, server, address, token)) return slot;
        return null;
    }

    synchronized int target() { return future.size(); }
    synchronized int ready() {
        int count = 0;
        for (Slot slot : future) if (slot.data != null) count++;
        return count;
    }
    synchronized int failed() {
        int count = 0;
        for (Slot slot : future) if (slot.data == null && slot.failures > 0) count++;
        return count;
    }

    /** La ventana se mide en posiciones de la cola. Evita descargar de más
     * cuando hay música local, repeticiones o un temporizador de fin de tanda. */
    synchronized void plan(int depth, boolean play, List<String> queue, int index, int repeat,
                           int stopAfter, JSONObject blocks, Map<String, JSONObject> tracks,
                           SubsonicClient server, String address, String token) {
        if (closed) return;
        int before = ready(), previous = target(), errors = failed();
        playing = play;
        int size = queue.size();
        if(retained.enabled()&&play){
            JSONObject track=index>=0&&index<size?tracks.get(queue.get(index)):null;
            retained.playing(ReplayCache.key(track,server,address,token));
        }
        if (index < 0 || index >= size || (depth != 3 && depth != 4)) depth = 0;
        JSONObject song = depth == 0 ? null : tracks.get(queue.get(index));
        Slot now = find(song, server, address, token);
        if (now != null && now.data == null) now = null;
        List<Slot> next = new ArrayList<>(4);
        if (stopAfter != 1 && repeat != 2) {
            for (int step = 1; step <= depth && step < size; step++) {
                int i = index + step;
                if (i >= size && repeat != 1) break;
                if (stopAfter == 2 && (blocks.length() == 0 || i >= size || blocks.has(Integer.toString(i)))) break;
                JSONObject item = tracks.get(queue.get(i % size));
                if (item == null || item == song) continue;
                String src = item.optString("src");
                if ("subsonic".equals(src)) {
                    if (server == null || !server.matches(item)) continue;
                } else if (!"remote".equals(src) || address == null || address.isEmpty()
                        || token == null || token.isEmpty()) continue;
                boolean duplicate = false;
                for (Slot slot : next) if (slot.song == item) duplicate = true;
                if (duplicate) continue;
                Slot slot = find(item, server, address, token);
                next.add(slot != null ? slot : new Slot(item, server, address, token));
            }
        }
        if (current != null && current != now && !next.contains(current)) current.clear();
        for (Slot old : future) if (old != now && !next.contains(old)) old.clear();
        current = now;
        future.clear();
        future.addAll(next);
        schedule(DEBOUNCE_MS);
        if (before != ready() || previous != target() || errors != failed()) changed.run();
    }

    /** Una única transferencia, por prioridad. Al reordenar, conservar el trabajo
     * útil y cancelar lo obsoleto, incluso si ya hay una lectura de red en curso. */
    private void schedule(long debounce) {
        Slot first = null;
        long now = System.nanoTime(), wait = Long.MAX_VALUE;
        if (playing && !closed) for (Slot slot : future) {
            if (slot.data != null || slot.failures >= 3) continue;
            long delay = slot.failures == 0 ? 0 : Math.max(0, slot.retryAt - now);
            if (delay < wait) {
                first = slot;
                wait = delay;
                if (wait == 0) break;
            }
        }
        if (active != null && active.slot == first) return;
        if (active != null) active.cancel();
        active = null;
        if (first != null) {
            active = new Job(first);
            active.task = worker.schedule(active, Math.max(wait, TimeUnit.MILLISECONDS.toNanos(debounce)), TimeUnit.NANOSECONDS);
        }
    }

    private final class Job implements Runnable {
        final Slot slot;
        ScheduledFuture<?> task;
        volatile boolean stopped;
        volatile SubsonicReader reader;

        Job(Slot slot) { this.slot = slot; }
        void cancel() {
            stopped = true;
            task.cancel(false);
            SubsonicReader old = reader;
            if (old != null) old.close(); // Cierra la conexión fuera del hilo de interfaz.
        }

        private SubsonicReader.Source origin() throws IOException {
            SubsonicReader.Source source = TripFiles.source(slot.song, slot.address, slot.token, slot.server);
            return new SubsonicReader.Source() {
                @Override public HttpURLConnection open() throws IOException {
                    if (stopped) throw new InterruptedIOException();
                    HttpURLConnection c = source.open();
                    c.setConnectTimeout(5000);
                    c.setReadTimeout(8000);
                    return c;
                }
                @Override public void send(HttpURLConnection c) throws IOException {
                    if (stopped) throw new InterruptedIOException();
                    source.send(c);
                }
            };
        }

        @Override public void run() {
            if (stopped) return;
            android.os.Process.setThreadPriority(android.os.Process.THREAD_PRIORITY_BACKGROUND);
            Audio data = null;
            boolean skip = false;
            try (SubsonicReader input = new SubsonicReader(origin(), null, LIMIT + 1)) {
                reader = input;
                if(retained.enabled())data=retained.saved(ReplayCache.key(slot.song,slot.server,slot.address,slot.token),false);
                if (!stopped&&data==null) data = download(input);
            } catch (TooLarge | TripFiles.NoSpace unavailable) {
                skip = true;
            } catch (IOException | RuntimeException unavailable) {
                // Una red intermitente no debe parar la cola ni mostrar la URL.
            } finally {
                reader = null;
            }
            synchronized (StreamCache.this) {
                if (active != this || stopped || closed) {
                    if (data != null) data.release();
                    return;
                }
                active = null;
                if(data!=null&&data.offset!=0&&!retained.contains(
                        ReplayCache.key(slot.song,slot.server,slot.address,slot.token))){
                    data.release();
                } else if (data != null) {
                    slot.data = data;
                } else {
                    slot.failures = skip ? 3 : slot.failures + 1;
                    slot.retryAt = System.nanoTime() + TimeUnit.SECONDS.toNanos(20L * slot.failures);
                }
                changed.run();
                schedule(0);
            }
        }

        private Audio download(SubsonicReader input) throws IOException {
            long expected = input.size();
            if (expected > LIMIT) throw new TooLarge();
            TripFiles.space(dir, expected);
            File tmp = File.createTempFile("ondia-cola-", ".part", dir);
            RandomAccessFile file = null;
            boolean done = false;
            try {
                file = new RandomAccessFile(tmp, "rw");
                // El descriptor sigue abierto. Ni la clave ni el nombre del tema
                // se escriben en disco y un cierre forzoso libera el espacio.
                if (!tmp.delete()) throw new IOException();
                long count = 0, checkAt = 0;
                byte[] buffer = new byte[65536];
                while (!stopped) {
                    int n = input.readAt(count, buffer, 0, buffer.length);
                    if (n < 0) break;
                    if (n == 0) throw new IOException();
                    if (count + n > LIMIT) throw new TooLarge();
                    if (count + n > checkAt) {
                        TripFiles.space(dir, MIB);
                        checkAt = count + MIB;
                    }
                    file.write(buffer, 0, n);
                    count += n;
                }
                if (stopped) throw new InterruptedIOException();
                if (count == 0 || count != input.knownSize() || count != file.length()) throw new IOException();
                done = true;
                return new Audio(file, count);
            } finally {
                if (!done) {
                    if (file != null) try { file.close(); } catch (IOException ignored) {}
                    tmp.delete();
                }
            }
        }
    }

    private static final class TooLarge extends IOException {}

    /** El plato saliente puede seguir sonando mientras se sustituye la cola.
     * Mantener el descriptor hasta que lo suelte el último consumidor. */
    static final class Audio {
        final RandomAccessFile file;
        final long size;
        final AtomicInteger references = new AtomicInteger(1);

        final long offset;
        Audio(RandomAccessFile file,long size){this(file,size,0);}
        Audio(RandomAccessFile file,long size,long offset){this.file=file;this.size=size;this.offset=offset;}
        MediaDataSource take(){MediaDataSource reader=open();release();return reader;}
        void release() {
            if (references.decrementAndGet() == 0) try { file.close(); } catch (IOException ignored) {}
        }
        MediaDataSource open() {
            references.incrementAndGet();
            return new MediaDataSource() {
                private boolean released;
                @Override public synchronized long getSize() { return released ? -1 : size; }
                @Override public synchronized int readAt(long pos, byte[] b, int off, int n) throws IOException {
                    if (n == 0) return 0;
                    if (released || pos < 0 || pos >= size) return -1;
                    synchronized (file) {
                        file.seek(pos+offset);
                        return file.read(b, off, (int)Math.min(n, size - pos));
                    }
                }
                @Override public synchronized void close() {
                    if (!released) { released = true; release(); }
                }
            };
        }
    }

    synchronized boolean contains(JSONObject song, SubsonicClient server, String address, String token) {
        Slot slot = find(song, server, address, token);
        return slot != null && slot.data != null ||
            retained.enabled()&&retained.contains(ReplayCache.key(song,server,address,token));
    }

    synchronized MediaDataSource cached(JSONObject song, SubsonicClient server, String address, String token) {
        Slot slot = find(song, server, address, token);
        if(slot!=null&&slot.data!=null)return slot.data.open();
        if(!retained.enabled())return null;
        Audio saved=retained.saved(ReplayCache.key(song,server,address,token),false);
        return saved==null?null:saved.take();
    }

    MediaDataSource source(JSONObject song, SubsonicClient server, String address, String token) throws IOException {
        String key=retained.enabled()?ReplayCache.key(song,server,address,token):null;
        if(key!=null){
            TripFiles.source(song,address,token,server);
            Audio saved=retained.saved(key,true);
            if(saved!=null)return saved.take();
        }
        MediaDataSource hit;
        synchronized(this){
            Slot slot=find(song,server,address,token);
            hit=slot!=null&&slot.data!=null?slot.data.open():null;
        }
        if(hit!=null)return retained.wrap(key,hit);
        return retained.wrap(key,remote(song,server,address,token));
    }

    // Un fragmento puede leer la caché, pero no inicia la descarga del resto del tema.
    MediaDataSource preview(JSONObject song,SubsonicClient server,String address,String token)throws IOException {
        MediaDataSource hit=cached(song,server,address,token);
        return hit!=null?hit:remote(song,server,address,token);
    }

    private MediaDataSource remote(JSONObject song,SubsonicClient server,String address,String token)throws IOException {
        if ("subsonic".equals(song.optString("src")) && server != null && server.matches(song))
            return new SubsonicStream(server, song.optString("subId"), dir);
        if (!"remote".equals(song.optString("src"))) throw new IOException();
        TripFiles.source(song, address, token, null);
        return new Net.Stream(address,token,song.optString("stream"));
    }

    @Override public synchronized void close() {
        if (closed) return;
        closed = true;
        if (active != null) active.cancel();
        active = null;
        worker.shutdownNow();
        retained.close();
        if (current != null) current.clear();
        current = null;
        for (Slot slot : future) slot.clear();
        future.clear();
    }
}
