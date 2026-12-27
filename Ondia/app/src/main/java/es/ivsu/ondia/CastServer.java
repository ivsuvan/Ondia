package es.ivsu.ondia;

import android.content.Context;
import android.media.MediaDataSource;
import android.os.CancellationSignal;

import java.io.*;
import java.net.*;
import java.security.SecureRandom;
import java.util.HashSet;
import java.util.concurrent.*;
import org.json.JSONObject;

/** Puente efímero entre el receptor de Cast elegido y una canción o la emisión.
 * Se enlaza exclusivamente a la dirección usada por el canal de control.
 * El receptor nunca conoce credenciales, rutas de archivo ni URL de origen. */
final class CastServer implements Closeable {
    /** Un lector por GET. Al revocar la ruta se cierra su socket y se
     * interrumpen sus esperas. Cada lector debe atender la interrupción. */
    interface Live { void write(OutputStream out) throws IOException; }

    private static final int CLIENTS = 4;
    private static final int HEADER_MS = 6000, IDLE_MS = 45000;
    private static final SecureRandom RANDOM = new SecureRandom();
    private final Context app;
    private final InetAddress receiver;
    private final ServerSocket listener;
    private final String host;
    private final ThreadPoolExecutor workers = new ThreadPoolExecutor(0, CLIENTS, 15, TimeUnit.SECONDS,
            new SynchronousQueue<>(), r -> new Thread(r, "ondia-cast-audio"));
    private final HashSet<Job> jobs = new HashSet<>();
    private Track current;

    CastServer(Context app, InetAddress receiver, InetAddress local) throws IOException {
        if (!localAddress(local) || !localAddress(receiver) ||
                local.getAddress().length != receiver.getAddress().length ||
                local.isLoopbackAddress() != receiver.isLoopbackAddress())
            throw new IOException();
        this.app = app.getApplicationContext();
        this.receiver = receiver;
        listener = new ServerSocket();
        try {
            listener.bind(new InetSocketAddress(local, 0), CLIENTS);
            listener.setSoTimeout(1000);
            String ip = local.getHostAddress();
            host = (local instanceof Inet6Address ? "[" + ip.split("%")[0] + "]" : ip) + ":" + listener.getLocalPort();
            new Thread(this::accept, "ondia-cast-http").start();
        } catch (IOException | RuntimeException error) {
            release(listener);
            throw error;
        }
    }

    static boolean localAddress(InetAddress ip) {
        if (ip == null) return false;
        if (ip.isLoopbackAddress()) return true;
        if (ip instanceof Inet4Address) return ip.isSiteLocalAddress() || ip.isLinkLocalAddress();
        // Mismo ámbito que CastSender. isSiteLocalAddress() en IPv6 solo
        // reconoce el rango antiguo fec0::/10 y excluye las ULA fc00::/7.
        return ip instanceof Inet6Address && (ip.getAddress()[0] & 0xfe) == 0xfc;
    }

    private static String path() {
        byte[] bytes = new byte[24];
        RANDOM.nextBytes(bytes);
        StringBuilder id = new StringBuilder("/");
        for (byte b : bytes) id.append(Integer.toHexString(256 + (b & 255)), 1, 3);
        return id.toString();
    }

    final class Track {
        private final CastAudio audio;
        private final Live live;
        private final String path = path();
        final String url = "http://" + host + path;
        volatile String mime;
        // -1 es una respuesta válida de los servidores sin Content-Length.
        // Un HEAD posterior al sondeo no debe consumir la conexión del GET.
        private static final long UNCHECKED = Long.MIN_VALUE;
        private volatile long size = UNCHECKED;
        private volatile boolean detected;
        private volatile boolean requested, delivered;
        private MediaDataSource warm;
        private long warmed;

        private Track(CastAudio audio) {
            this.audio = audio;
            live = null;
            detected = audio.hint != null;
            mime = detected ? audio.hint : "audio/mpeg";
        }

        private Track(Live source, String type) {
            audio = null;
            live = source;
            mime = type;
            detected = true;
            size = -1;
        }

        boolean requested() { return requested; }
        boolean delivered() { return delivered; }

        /** Llamar fuera del hilo principal antes de LOAD. El primer GET usa
         * la misma conexión y los bytes que ya leyó el sondeo de formato. */
        String detectMime() throws IOException {
            try (Job probe = new Job(this, null)) {
                synchronized (CastServer.this) {
                    if (current != this) throw new InterruptedIOException();
                    if (detected) return mime;
                    jobs.add(probe);
                }
                MediaDataSource source = probe.open();
                String type = CastAudio.detect(source);
                long length = audio.probeSize(source, type);
                synchronized (CastServer.this) {
                    if (current != this || !jobs.contains(probe)) throw new InterruptedIOException();
                    if (audio.network && warm == null) {
                        warm = source;
                        probe.source = null;
                        warmed = System.nanoTime();
                    }
                    size = length;
                    mime = type;
                    detected = true;
                    return type;
                }
            } catch (IOException | RuntimeException error) {
                // Un proveedor puede responder con una excepción propia al cerrar
                // su transporte durante la lectura. No propagar las URL de origen.
                synchronized (CastServer.this) {
                    if (current != this) throw new InterruptedIOException();
                }
                throw new IOException("No se pudo leer el formato de la canción.");
            }
        }
    }

    synchronized Track publish(JSONObject song, StreamCache cache, SubsonicClient sub,
                               String address, String token) throws IOException {
        revoke();
        if (listener.isClosed() || song == null) throw new IOException();
        current = new Track(new CastAudio(app, song, cache, sub, address, token));
        return current;
    }

    synchronized Track publishVoice(byte[] audio) throws IOException {
        revoke();
        if (listener.isClosed()) throw new IOException();
        current = new Track(new CastAudio(audio));
        return current;
    }

    synchronized Track publishLive(Live source, String mime) throws IOException {
        revoke();
        if (listener.isClosed() || source == null ||
                !("audio/mpeg".equals(mime) || "audio/aac".equals(mime))) throw new IOException();
        current = new Track(source, mime);
        return current;
    }

    synchronized void revoke() {
        Track old = current;
        current = null;
        if (old != null) {
            release(old.warm);
            old.warm = null;
        }
        for (Job job : jobs.toArray(new Job[0])) job.close();
    }

    @Override public synchronized void close() {
        release(listener);
        revoke();
        workers.shutdownNow();
    }

    private static void release(Closeable item) {
        if (item != null) try { item.close(); } catch (IOException | RuntimeException ignored) {}
    }

    private void accept() {
        try {
            while (!listener.isClosed()) {
                expire();
                Socket socket;
                try { socket = listener.accept(); }
                catch (SocketTimeoutException tick) { continue; }
                if (!receiver.equals(socket.getInetAddress())) {
                    release(socket);
                    continue;
                }
                synchronized (this) {
                    Job job = new Job(current, socket);
                    jobs.add(job);
                    try { workers.execute(job); }
                    catch (RejectedExecutionException full) { job.close(); }
                }
            }
        } catch (IOException ignored) {
            // Cerrar el socket de escucha interrumpe accept().
        } finally { close(); }
    }

    /** SO_TIMEOUT no limita escrituras ni clientes que gotean cabeceras. */
    private synchronized void expire() {
        long now = System.nanoTime();
        for (Job job : jobs.toArray(new Job[0])) if (now - job.deadline >= 0) job.close();
        if (current != null && current.warm != null && now - current.warmed > TimeUnit.SECONDS.toNanos(15)) {
            release(current.warm);
            current.warm = null;
        }
    }

    private final class Job implements Runnable, Closeable {
        final Track track;
        final Socket socket;
        private final CancellationSignal cancel = new CancellationSignal();
        private MediaDataSource source;
        private Thread writer; // Protegido por CastServer.this
        private volatile long deadline;

        Job(Track track, Socket socket) {
            this.track = track;
            this.socket = socket;
            timeout(socket == null ? IDLE_MS : HEADER_MS);
        }

        private void timeout(int ms) { deadline = System.nanoTime() + TimeUnit.MILLISECONDS.toNanos(ms); }

        MediaDataSource open() throws IOException {
            synchronized (CastServer.this) {
                if (!jobs.contains(this)) throw new InterruptedIOException();
                if (track.warm != null) {
                    source = track.warm;
                    track.warm = null;
                    return source;
                }
            }
            MediaDataSource opened = track.audio.open(cancel);
            synchronized (CastServer.this) {
                if (!jobs.contains(this)) {
                    release(opened);
                    throw new InterruptedIOException();
                }
                return source = opened;
            }
        }

        private void broadcast(OutputStream out) throws IOException {
            synchronized (CastServer.this) {
                if (!jobs.contains(this)) return;
                writer = Thread.currentThread();
            }
            socket.setTcpNoDelay(true);
            track.live.write(new OutputStream() {
                @Override public void write(int b) throws IOException {
                    out.write(b);
                    sent();
                }
                @Override public void write(byte[] data, int offset, int length) throws IOException {
                    out.write(data, offset, length);
                    if (length > 0) sent();
                }
                @Override public void flush() throws IOException { out.flush(); }
                private void sent() {
                    track.delivered = true;
                    timeout(IDLE_MS);
                }
            });
        }

        @Override public void run() {
            try {
                socket.setSoTimeout(HEADER_MS);
                OutputStream out = socket.getOutputStream();
                CastRequest request = CastRequest.read(socket.getInputStream(), out, host,
                        track == null ? null : track.path);
                if (request == null || track == null) return;
                if (!request.head) track.requested = true;
                timeout(IDLE_MS);
                if (track.live != null) {
                    // HEAD no conecta al mezclador. Un sondeo Range recibe
                    // la emisión actual, sin prometer una duración ni saltos.
                    if (request.begin(out, track.mime, -1)) broadcast(out);
                    return;
                }
                long size = track.size;
                MediaDataSource input = null;
                if (!request.head || size == Track.UNCHECKED) {
                    try {
                        input = open();
                        long actual = input.getSize();
                        if (actual >= 0 || size == Track.UNCHECKED) track.size = size = actual;
                    } catch (IOException | RuntimeException unavailable) {
                        CastRequest.error(out, "502 Bad Gateway");
                        return;
                    }
                }
                if (!request.begin(out, track.mime, size)) return;
                byte[] block = new byte[65536];
                long pos = request.start, left = request.length;
                while (!socket.isClosed() && left != 0) {
                    int ask = left < 0 ? block.length : (int)Math.min(left, block.length);
                    int n = input.readAt(pos, block, 0, ask);
                    if (n <= 0 || n > ask) {
                        if (left < 0 && n < 0 && pos > 0 && !socket.isClosed()) track.size = pos;
                        break;
                    }
                    out.write(block, 0, n);
                    track.delivered = true;
                    pos += n;
                    if (left > 0) left -= n;
                    timeout(IDLE_MS);
                }
            } catch (IOException | RuntimeException ignored) {
                // No registrar direcciones, cabeceras ni excepciones del origen.
            } finally { close(); }
        }

        @Override public void close() {
            synchronized (CastServer.this) {
                if (!jobs.remove(this)) return;
                release(socket);
                if (writer != null && writer != Thread.currentThread()) writer.interrupt();
                writer = null;
                release(source);
                cancel.cancel();
            }
        }
    }
}
