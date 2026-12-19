package es.ivsu.ondia;

import java.io.ByteArrayInputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FilterInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.InterruptedIOException;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;

/** Prueba sin red por defecto. Un argumento de archivo prueba la instalación
 * con el paquete SHARVARD completo. --download ejercita la descarga real. */
public final class TestVoicePack {
    private static void require(boolean ok) {
        if (!ok) throw new AssertionError();
    }
    private static final class Progress implements VoicePack.Progress {
        int last = -1;
        public void update(int value) {
            require(value >= 0 && value <= 100 && value >= last);
            last = value;
        }
    }

    private static void testFilters(File root) throws Exception {
        Method url = VoicePack.class.getDeclaredMethod("validate", URL.class);
        url.setAccessible(true);
        url.invoke(null, new URL(VoicePack.URL));
        for (String invalid : new String[]{"http://github.com/x", "https://github.com.example.com/x",
                "https://attacker@github.com/x", "https://github.com:8001/x"}) {
            try {
                url.invoke(null, new URL(invalid));
                throw new AssertionError();
            } catch (InvocationTargetException e) { require(e.getCause() instanceof IOException); }
        }
        Method entry = VoicePack.class.getDeclaredMethod("entry", File.class, byte[].class);
        entry.setAccessible(true);
        for (String invalid : new String[]{"../model", "/root", "data/../../model", "file\\secret", "."}) {
            byte[] header = new byte[512];
            byte[] name = ("vits-piper-es_ES-sharvard-medium-int8/" + invalid).getBytes(StandardCharsets.US_ASCII);
            System.arraycopy(name,0,header,0,name.length);
            header[156] = '0';
            try {
                entry.invoke(null, root, header);
                throw new AssertionError();
            } catch (InvocationTargetException e) { require(e.getCause() instanceof IOException); }
        }
    }

    public static void main(String[] args) throws Exception {
        File root = Files.createTempDirectory("ondia-voice").toFile();
        VoicePack pack = new VoicePack(root);
        try {
            testFilters(root);
            require(!pack.installed());
            try {
                pack.importFile(new ByteArrayInputStream(new byte[64]), null);
                throw new AssertionError();
            } catch (IOException expected) { require(!pack.installed()); }
            try {
                pack.importFile(new ByteArrayInputStream(new byte[32]), n -> Thread.currentThread().interrupt());
                throw new AssertionError();
            } catch (InterruptedIOException expected) { require(Thread.interrupted()); }
            require(root.list().length == 0);

            if (args.length > 0) {
                Progress tracker = new Progress();
                boolean download = "--download".equals(args[0]);
                if (download) pack.install(tracker);
                else pack.importFile(new FileInputStream(args[0]), tracker);
                require(tracker.last == 100 && pack.installed());
                require(new VoicePack(root).installed() && root.list().length == 1);
                require(pack.model().length() == 21992219 && pack.tokens().length() == 921 && pack.dataDir().isDirectory());
                if (!download) {
                    InputStream corrupt = new FilterInputStream(new FileInputStream(args[0])) {
                        boolean modified;
                        public int read(byte[] b, int pos, int count) throws IOException {
                            int n = super.read(b, pos, count);
                            if (n > 0 && !modified) { b[pos] ^= 1; modified = true; }
                            return n;
                        }
                    };
                    Progress damaged = new Progress();
                    try {
                        pack.importFile(corrupt, damaged);
                        throw new AssertionError();
                    } catch(IOException expected) { require(damaged.last == 60); }
                    require(pack.installed() && root.list().length == 1);
                    try {
                        pack.importFile(new FileInputStream(args[0]), n -> {
                            if (n >= 67) Thread.currentThread().interrupt();
                        });
                        throw new AssertionError();
                    } catch (InterruptedIOException expected) { require(Thread.interrupted()); }
                    require(pack.installed() && root.list().length == 1);
                }
            }
        } finally {
            pack.remove();
        }
        require(!pack.installed() && !root.exists());
        System.out.println("OK · Paquete de voz, filtros, rechazo y cancelación" +
                (args.length > 0 ? ", instalación completa " + ("--download".equals(args[0]) ? "por HTTPS" : "desde archivo") : "") + ".");
    }
}
