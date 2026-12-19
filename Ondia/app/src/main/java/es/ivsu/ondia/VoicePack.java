package es.ivsu.ondia;

import org.apache.tools.bzip2.CBZip2InputStream;

import java.io.BufferedInputStream;
import java.io.DataInputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.InterruptedIOException;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.security.DigestInputStream;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import javax.net.ssl.HttpsURLConnection;

/**
 * Un único paquete de datos de voz, anclado por SHA-256. Las mutaciones
 * se ejecutan en el trabajador del servicio y se cancelan con interrupt().
 * El directorio raíz pertenece en exclusiva a la app, fuera de la biblioteca.
 */
public final class VoicePack {
    private static final String BASE = "vits-piper-es_ES-sharvard-medium-int8";
    public static final String URL = "https://github.com/k2-fsa/sherpa-onnx/releases/download/tts-models/" + BASE + ".tar.bz2";
    private static final long BYTES = 23477120L, TAR_BYTES = 40304640L;
    private static final String HASH = "bf5507cbdedea650365bd6175b3164a8ecca5847533ddf97afcba9d76ea599d1";
    private static final String TAR_HASH = "ae692c43a4a0593fa24e4196e2545e534fb88a65adcd806c22c518aeb6968636";
    private static final String MODEL = "es_ES-sharvard-medium.onnx";
    private static final String INVALID = "El archivo no coincide con el paquete SHARVARD de Ondia.";
    private static final int BUFFER = 65536;
    private final File root, active, archive, staged, previous;

    public interface Progress { void update(int percent); }

    public VoicePack(File root) {
        this.root = root;
        active = new File(root, BASE);
        archive = new File(root, "pack.part");
        staged = new File(root, "installing");
        previous = new File(root, "previous");
        // Recuperar una instalación anterior si Android interrumpió la sustitución.
        if (!active.exists() && ready(previous)) previous.renameTo(active);
    }

    public File model() { return new File(active, MODEL); }
    public File tokens() { return new File(active, "tokens.txt"); }
    public File dataDir() { return new File(active, "espeak-ng-data"); }
    public boolean installed() { return ready(active); }

    private static boolean ready(File dir) {
        return new File(dir,"ok-" + HASH).isFile()
                && new File(dir,MODEL).length() == 21992219L
                && new File(dir,"tokens.txt").length() == 921L
                && new File(dir,"espeak-ng-data/phondata").length() == 550424L
                && new File(dir,"espeak-ng-data/phonindex").length() == 39074L
                && new File(dir,"espeak-ng-data/phontab").length() == 55796L
                && new File(dir,"espeak-ng-data/es_dict").length() == 49252L
                && new File(dir,"espeak-ng-data/lang/roa/es").length() == 63L;
    }

    private static void check() throws InterruptedIOException {
        if (Thread.currentThread().isInterrupted()) throw new InterruptedIOException("Instalación cancelada.");
    }

    private static void report(Progress progress, int percent) throws InterruptedIOException {
        check();
        if (progress != null) progress.update(percent);
        check();
    }

    private static void validate(URL url) throws IOException {
        String host = url.getHost();
        if (!"https".equalsIgnoreCase(url.getProtocol()) || url.getUserInfo() != null
                || (url.getPort() != -1 && url.getPort() != 443)
                || !("github.com".equalsIgnoreCase(host)
                  || "release-assets.githubusercontent.com".equalsIgnoreCase(host)
                  || "objects.githubusercontent.com".equalsIgnoreCase(host)
                  || "github-releases.githubusercontent.com".equalsIgnoreCase(host))) {
            throw new IOException("Destino de descarga no válido.");
        }
    }

    /** Esta solicitud es independiente de las credenciales de voz y del servidor de música. */
    public synchronized void install(Progress p) throws IOException {
        URL url = new URL(URL);
        for (int hop = 0; hop <= 4; hop++) {
            check();
            validate(url);
            HttpsURLConnection http = (HttpsURLConnection) url.openConnection();
            try {
                http.setInstanceFollowRedirects(false);
                http.setUseCaches(false);
                http.setConnectTimeout(12000);
                http.setReadTimeout(18000);
                http.setRequestProperty("Accept-Encoding", "identity");
                http.setRequestProperty("User-Agent", "Ondia/1.2 Android");
                int code = http.getResponseCode();
                if (code == 301 || code == 302 || code == 303 || code == 307 || code == 308) {
                    String target = http.getHeaderField("Location");
                    if (target == null) throw new IOException("Enlace de descarga incompleto.");
                    url = new URL(url, target);
                    continue;
                }
                if (code != 200) throw new IOException("No se pudo descargar la voz. Código HTTP " + code + ".");
                long size = http.getContentLengthLong();
                if (size >= 0 && size != BYTES) throw new IOException(INVALID);
                importFile(http.getInputStream(), p);
                return;
            } finally {
                http.disconnect();
            }
        }
        throw new IOException("Demasiadas redirecciones al descargar la voz.");
    }

    /** Cierra siempre el stream. El archivo manual se verifica igual que la descarga. */
    public synchronized void importFile(InputStream input, Progress p) throws IOException {
        if (input == null) throw new IOException("No se ha podido abrir el paquete de voz.");
        try {
            try (InputStream source = input) {
                report(p, 0);
                if (!root.isDirectory() && !root.mkdirs()) throw new IOException("No se puede crear la carpeta de voces.");
                delete(archive);
                delete(staged);
                if (!active.exists() && ready(previous) && !previous.renameTo(active)) {
                    throw new IOException("No se pudo recuperar el paquete de voz anterior.");
                }
                delete(previous);
                long free = root.getUsableSpace();
                if (free > 0 && free < 70000000L) throw new IOException("Libera unos 70 MB para instalar la voz.");
                receive(source, p);
            }
            if (!staged.mkdir()) throw new IOException("No se pudo preparar la voz.");
            extract(p);
            if (!new File(staged, "ok-" + HASH).createNewFile() || !ready(staged)) throw new IOException(INVALID);
            check();
            if (active.exists() && !active.renameTo(previous)) throw new IOException("No se pudo actualizar la voz.");
            if (!staged.renameTo(active)) {
                if (previous.exists()) previous.renameTo(active);
                throw new IOException("No se pudo guardar la voz.");
            }
            delete(previous);
            if (p != null) p.update(100);
        } finally {
            delete(archive);
            delete(staged);
        }
    }

    public synchronized void remove() {
        delete(archive);
        delete(staged);
        delete(previous);
        delete(active);
        root.delete();
    }

    private static void delete(File f) {
        if (!Files.isSymbolicLink(f.toPath()) && f.isDirectory()) {
            File[] files = f.listFiles();
            if (files != null) for (File child : files) delete(child);
        }
        f.delete();
    }

    private static MessageDigest sha256() {
        try { return MessageDigest.getInstance("SHA-256"); }
        catch (NoSuchAlgorithmException impossible) { throw new AssertionError(impossible); }
    }

    private static void validateHash(MessageDigest digest, String expected) throws IOException {
        StringBuilder actual = new StringBuilder(64);
        for (byte b : digest.digest()) {
            actual.append(Character.forDigit((b & 255) >>> 4, 16));
            actual.append(Character.forDigit(b & 15, 16));
        }
        if (!expected.equals(actual.toString())) throw new IOException(INVALID);
    }

    private void receive(InputStream in, Progress p) throws IOException {
        MessageDigest hash = sha256();
        long total = 0;
        int progress = 0;
        byte[] buffer = new byte[BUFFER];
        if (!archive.createNewFile()) throw new IOException("No se pudo crear el archivo temporal de voz.");
        try (FileOutputStream out = new FileOutputStream(archive)) {
            for (;;) {
                check();
                int n = in.read(buffer);
                if (n == -1) break;
                if (n <= 0 || (total += n) > BYTES) throw new IOException(INVALID);
                hash.update(buffer, 0, n);
                out.write(buffer, 0, n);
                int percent = (int) (59L * total / BYTES);
                if (percent > progress) report(p, progress = percent);
            }
        }
        report(p, 60);
        if (total != BYTES) throw new IOException(INVALID);
        validateHash(hash, HASH);
    }

    /** Solo se admiten entradas simples del TAR fijado, sin enlaces ni extensiones. */
    private static File entry(File directory, byte[] header) throws IOException {
        int n = 0;
        while (n < 100 && header[n] != 0) n++;
        String name = new String(header, 0, n, StandardCharsets.US_ASCII);
        if (!name.startsWith(BASE + "/")) throw new IOException(INVALID);
        name = name.substring(BASE.length() + 1);
        if (name.isEmpty() && header[156] == '5') return directory;
        if (name.endsWith("/")) name = name.substring(0, name.length() - 1);
        for (String part : name.split("/", -1)) {
            if (part.equals(".") || part.equals("..") || !part.matches("[a-zA-Z0-9_ !.\\-]+")) throw new IOException(INVALID);
        }
        File file = new File(directory, name);
        if (!file.getCanonicalPath().startsWith(directory.getCanonicalPath() + File.separator)) throw new IOException(INVALID);
        return file;
    }

    private void extract(Progress p) throws IOException {
        MessageDigest hash = sha256();
        byte[] header = new byte[512], buffer = new byte[BUFFER];
        long position = 0;
        int progress = 60, files = 0;
        try (InputStream raw = new BufferedInputStream(new FileInputStream(archive), BUFFER)) {
            if (raw.read() != 'B' || raw.read() != 'Z') throw new IOException(INVALID);
            try (DataInputStream tar = new DataInputStream(new DigestInputStream(
                    new BufferedInputStream(new CBZip2InputStream(raw), BUFFER), hash))) {
                while (position < TAR_BYTES) {
                    check();
                    tar.readFully(header);
                    position += 512;
                    if (header[0] == 0) break;
                    long size = 0;
                    for (int i = 124; i < 136; i++) {
                        int c = header[i] & 255;
                        if (c == 0 || c == ' ') break;
                        if (c < '0' || c > '7') throw new IOException(INVALID);
                        size = size * 8 + c - '0';
                    }
                    if (size > TAR_BYTES - position) throw new IOException(INVALID);
                    File file = entry(staged, header);
                    if (header[156] == '5' && size == 0) {
                        if (!file.isDirectory() && !file.mkdir()) throw new IOException(INVALID);
                    } else if (header[156] == '0') {
                        if (!file.createNewFile() || ++files > 359) throw new IOException(INVALID);
                        try (FileOutputStream out = new FileOutputStream(file)) {
                            for (long left = size; left > 0; ) {
                                check();
                                int n = (int) Math.min(buffer.length, left);
                                tar.readFully(buffer, 0, n);
                                out.write(buffer, 0, n);
                                left -= n;
                                position += n;
                                int percent = 61 + (int) (38 * position / TAR_BYTES);
                                if (percent > progress) report(p, progress = percent);
                            }
                        }
                        int padding = (int) ((512 - size % 512) % 512);
                        tar.readFully(buffer, 0, padding);
                        position += padding;
                    } else throw new IOException(INVALID);
                }
                long end = TAR_BYTES - position;
                if (files != 359 || end < 512 || end > buffer.length) throw new IOException(INVALID);
                tar.readFully(buffer, 0, (int) end);
                if (tar.read() != -1) throw new IOException(INVALID);
                validateHash(hash, TAR_HASH);
            }
        }
        report(p, 99);
    }
}
