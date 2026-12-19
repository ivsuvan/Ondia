package es.ivsu.ondia;

import android.media.MediaDataSource;
import android.os.Looper;
import java.io.Closeable;
import java.io.EOFException;
import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.net.ProtocolException;
import java.io.RandomAccessFile;
import java.net.HttpURLConnection;
import java.util.Locale;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** MediaPlayer solo recibe bytes. Las direcciones autenticadas no salen del cliente. */
final class SubsonicStream extends MediaDataSource {
    private final SubsonicReader reader;

    SubsonicStream(SubsonicClient client, String songId, File cacheDir) {
        reader = new SubsonicReader(new SubsonicReader.Source() {
            @Override public HttpURLConnection open() throws IOException {
                return client.open("stream", "id", songId, "format", "raw");
            }
            @Override public void send(HttpURLConnection connection) throws IOException {
                client.send(connection);
            }
        }, cacheDir);
    }

    @Override public long getSize() throws IOException {
        // Algunos reproductores solicitan el tamaño antes de prepareAsync.
        return Looper.myLooper() == Looper.getMainLooper() ? reader.knownSize() : reader.size();
    }
    @Override public int readAt(long pos, byte[] dst, int offset, int count) throws IOException {
        return reader.readAt(pos, dst, offset, count);
    }
    @Override public void close() { reader.close(); }
}

/** Lector secuencial con saltos. Suprimiendo el último byte del rango, Music de
 * Nextcloud entrega todo el tramo restante en una sola petición. El trabajo de
 * red se hace al ritmo de las lecturas del decodificador y nunca desde close(). */
final class SubsonicReader implements Closeable {
    interface Source {
        HttpURLConnection open() throws IOException;
        default void send(HttpURLConnection c) throws IOException {}
    }

    private static final Pattern RANGE = Pattern.compile("bytes +([0-9]+)-([0-9]+)/([0-9]+|\\*)", Pattern.CASE_INSENSITIVE);
    private static final Pattern EMPTY = Pattern.compile("bytes +\\*/([0-9]+)", Pattern.CASE_INSENSITIVE);
    private static final int PAGE = 64 * 1024;
    private static final long FILE_LIMIT = 64L * 1024 * 1024;
    private final Source source;
    private final File cacheDir;
    private final AtomicBoolean closed = new AtomicBoolean();
    private final AtomicReference<HttpURLConnection> connection = new AtomicReference<>();
    private final byte[] head = new byte[PAGE], page = new byte[PAGE], recent = new byte[4 * PAGE];
    private int headerLength;
    private long oldest;
    private volatile long size = -1;
    private boolean inspected, sequential, diskUnavailable;
    private InputStream input;
    private long cursor, end = -1, saved;
    private long remaining;
    private RandomAccessFile local;

    SubsonicReader(Source source, File cacheDir) {
        this(source,cacheDir,Long.MAX_VALUE);
    }

    // Solo los análisis especulativos tienen un presupuesto de bytes. Cuenta
    // también los huecos consumidos por el lector y las solicitudes repetidas.
    SubsonicReader(Source source, File cacheDir,long budget) {
        this.source = source;
        this.cacheDir = cacheDir;
        this.remaining = budget;
    }

    long knownSize() { return size; }

    synchronized long size() throws IOException {
        if (closed.get()) return -1;
        if (!inspected) {
            try { open(0); }
            catch (IOException | RuntimeException e) { drop(); throw failure(); }
        }
        return size;
    }

    synchronized int readAt(long pos, byte[] dst, int off, int count) throws IOException {
        if (count == 0) return 0;
        if (pos < 0 || closed.get() || (size >= 0 && pos >= size)) return -1;
        if (off < 0 || count < 0 || count > dst.length - off) throw new IndexOutOfBoundsException();
        int n = 0, target = Math.min(count, PAGE);
        boolean retried = false;
        while (n < target && !closed.get() && (size < 0 || pos < size)) {
            int read = cached(pos, dst, off + n, target - n);
            if (read > 0) {
                n += read;
                pos += read;
                continue;
            }
            try {
                // En una búsqueda corta es más barato consumir el hueco que
                // repetir la autenticación y establecer otra conexión TLS.
                if (input == null || pos < cursor || (end >= 0 && pos >= end)
                        || (!sequential && pos - cursor > recent.length)) open(pos);
                if (input == null || !pull()) break;
            } catch (IOException | RuntimeException ex) {
                drop();
                if (closed.get()) return -1;
                // Una conexión en pausa puede haber caducado. Recuperar una
                // vez desde el último byte solicitado, salvo errores de protocolo.
                if (!(ex instanceof IOException) || ex instanceof ProtocolException || retried) throw failure();
                retried = true;
            }
        }
        return n > 0 && !closed.get() ? n : -1;
    }

    private static IOException failure() {
        // No incluir causas: los mensajes del transporte pueden contener la URL firmada.
        return new IOException("No se pudo leer el audio de Subsonic.");
    }

    private static void require(boolean valid) throws ProtocolException {
        if (!valid) throw new ProtocolException();
    }

    private void total(long length) throws ProtocolException {
        if (length < 0) return;
        require(size == -1 || size == length);
        size = length;
    }

    private void open(long pos) throws IOException {
        drop();
        require(!closed.get() && remaining>0);
        HttpURLConnection c = source.open();
        connection.set(c);
        require(!closed.get());
        c.setInstanceFollowRedirects(false);
        c.setUseCaches(false);
        c.setRequestProperty("Accept-Encoding", "identity");
        if (!sequential) c.setRequestProperty("Range", "bytes=" + pos + "-");
        source.send(c);
        int status = c.getResponseCode();
        require(!closed.get());
        String range = c.getHeaderField("Content-Range");
        long length = c.getContentLengthLong();
        if (status == 416 && range != null) {
            Matcher m = EMPTY.matcher(range.trim());
            require(m.matches());
            total(Long.parseLong(m.group(1)));
            require(pos >= size);
            inspected = true;
            drop();
            return;
        }
        require(status == 200 || status == 206);
        String encoding = c.getContentEncoding();
        require(encoding == null || "identity".equalsIgnoreCase(encoding));
        String type = c.getContentType();
        if (type != null) {
            type = type.split(";", 2)[0].trim().toLowerCase(Locale.ROOT);
            require(!type.contains("json") && !type.contains("xml") && !type.equals("text/html")
                    && !type.startsWith("image/") && !type.startsWith("multipart/"));
        }
        if (status == 206) {
            Matcher m = RANGE.matcher(range == null ? "" : range.trim());
            require(m.matches());
            long start = Long.parseLong(m.group(1)), last = Long.parseLong(m.group(2));
            require(start == pos && last >= start && last < Long.MAX_VALUE);
            if (!"*".equals(m.group(3))) total(Long.parseLong(m.group(3)));
            end = last + 1;
            require((length == -1 || length == end - start) && (size < 0 || end <= size));
            cursor = start;
        } else {
            // Si el servidor ignora Range, los datos empiezan en cero.
            require(range == null);
            sequential = true;
            total(length);
            cursor = 0;
            end = size;
        }
        oldest = cursor;
        input = c.getInputStream();
        require(!closed.get());
        inspected = true;
    }

    private boolean pull() throws IOException {
        require(!closed.get() && input != null);
        int desired = end < 0 ? PAGE : (int)Math.min(PAGE, end - cursor);
        require(remaining>0);
        desired = (int)Math.min(remaining,desired);
        if (desired <= 0) { drop(); return false; }
        int n = input.read(page, 0, desired);
        if (n < 0) {
            if (end >= 0 && cursor < end) throw new EOFException();
            total(cursor);
            drop();
            return false;
        }
        require(n > 0 && n <= desired && !closed.get() && cursor <= Long.MAX_VALUE - n);
        remaining -= n;
        if (cursor == 0) {
            // Algunos servidores envían el error de la API con código 200 y
            // application/octet-stream. Detectarlo antes de entregar el primer byte.
            while (n < Math.min(64, desired)) {
                int more = input.read(page, n, Math.min(64, desired) - n);
                if (more < 0) break;
                require(more > 0 && !closed.get());
                remaining -= more;
                n += more;
            }
            int i = n >= 3 && page[0] == (byte)0xef && page[1] == (byte)0xbb && page[2] == (byte)0xbf ? 3 : 0;
            while (i < n && (page[i] == ' ' || page[i] == '\t' || page[i] == '\r' || page[i] == '\n')) i++;
            if (i < n) require(page[i] != '<' && page[i] != '{' && page[i] != '[');
        }
        if (cursor <= headerLength && cursor < head.length) {
            int copy = Math.min(head.length - (int)cursor, n);
            System.arraycopy(page, 0, head, (int)cursor, copy);
            headerLength = Math.max(headerLength, (int)cursor + copy);
        }
        int at = (int)(cursor % recent.length);
        int left = Math.min(n, recent.length - at);
        System.arraycopy(page, 0, recent, at, left);
        if (left < n) System.arraycopy(page, left, recent, 0, n - left);
        if (sequential && !diskUnavailable && saved < FILE_LIMIT && cursor <= saved && cursor + n > saved) store(n);
        cursor += n;
        oldest = Math.max(oldest, cursor - recent.length);
        if (cursor == end) drop();
        return true;
    }

    private int cached(long pos, byte[] dst, int off, int count) {
        if (pos < headerLength) {
            int n = Math.min(headerLength - (int)pos, count);
            System.arraycopy(head, (int)pos, dst, off, n);
            return n;
        }
        if (pos >= oldest && pos < cursor) {
            int at = (int)(pos % recent.length);
            int n = (int)Math.min(Math.min(count, recent.length - at), cursor - pos);
            System.arraycopy(recent, at, dst, off, n);
            return n;
        }
        if (local != null && pos < saved) {
            int n = (int)Math.min(count, saved - pos);
            try {
                local.seek(pos);
                local.readFully(dst, off, n);
                return n;
            } catch (IOException unavailable) { disableDisk(); }
        }
        return 0;
    }

    // Solo para respuestas 200. Al desvincular el archivo en cuanto se abre,
    // Android libera los datos incluso si termina el proceso sin llamar a close().
    private void store(int n) {
        try {
            if (cacheDir == null) { diskUnavailable = true; return; }
            if (local == null) {
                File temp = File.createTempFile("ondia-audio-", ".part", cacheDir);
                try { local = new RandomAccessFile(temp, "rw"); }
                finally { if (!temp.delete()) disableDisk(); }
                if (local == null) return;
            }
            int count = (int)Math.min(FILE_LIMIT - saved, cursor + n - saved);
            local.seek(saved);
            local.write(page, (int)(saved - cursor), count);
            saved += count;
        } catch (IOException | SecurityException unavailable) { disableDisk(); }
    }

    private void disableDisk() {
        diskUnavailable = true;
        if (local != null) try { local.close(); } catch (IOException ignored) {}
        local = null;
        saved = 0;
    }

    private static void disconnect(HttpURLConnection c) {
        if (c != null) try { c.disconnect(); } catch (RuntimeException ignored) {}
    }
    private void drop() {
        disconnect(connection.getAndSet(null));
        if (input != null) try { input.close(); } catch (IOException | RuntimeException ignored) {}
        input = null;
    }
    @Override public void close() {
        if (!closed.compareAndSet(false, true)) return;
        // No esperar al cerrojo de readAt() desde el hilo de la interfaz.
        new Thread(() -> {
            disconnect(connection.getAndSet(null));
            synchronized (this) { drop(); disableDisk(); }
        }, "ondia-cierre-subsonic").start();
    }
}
