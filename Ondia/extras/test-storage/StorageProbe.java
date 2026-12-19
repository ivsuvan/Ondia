package es.ivsu.ondia;

import android.content.Context;
import android.content.pm.ApplicationInfo;
import android.os.Looper;
import java.io.File;
import java.io.IOException;
import java.io.RandomAccessFile;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import org.json.JSONObject;

public final class StorageProbe {
    private static final long GIB = 1L << 30;
    private static final Path DATA = Path.of("user").toAbsolutePath();
    private static final ApplicationInfo INFO = new ApplicationInfo();
    private static final Context APP = new Context() {
        private void background() {
            assert Looper.myLooper() != Looper.getMainLooper() : "E/S en la interfaz";
        }
        @Override public ApplicationInfo getApplicationInfo() { background(); return INFO; }
        @Override public File getDataDir() { background(); return DATA.toFile(); }
    };
    private static Path file(Path file, long size) throws IOException {
        Files.createDirectories(file.getParent());
        try (RandomAccessFile out = new RandomAccessFile(file.toFile(),"rw")) {
            out.setLength(size);
        }
        return file;
    }
    private static Path item(String relative, long size) throws IOException {
        return file(DATA.resolve(relative), size);
    }
    private static void eq(JSONObject report, String key, long expected) {
        if (report.getLong(key) != expected)
            throw new AssertionError(key + " = " + expected + " en " + report);
    }
    private static void unique(JSONObject report) {
        long total = 0;
        for (String key : "app models streams streamPending preload trips covers lyrics voices other".split(" "))
            total += report.getLong(key);
        eq(report,"total",total);
        eq(report,"models",report.getLong("modelPiper")+report.getLong("modelKokoro")+report.getLong("modelOmni"));
        eq(report,"app",report.getLong("apk")+report.getLong("nativeLibs"));
    }
    private static JSONObject local(String uri, String stamp) {
        return new JSONObject().put("src","local").put("uri","content://prueba/"+uri).put("stamp",stamp);
    }

    private static void check() throws Exception {
        Path install = Path.of("installed").toAbsolutePath();
        INFO.sourceDir = file(install.resolve("base.apk"),121).toString();
        INFO.nativeLibraryDir = install.resolve("lib").toString();
        Files.createDirectories(DATA);
        JSONObject empty = StorageMeter.measure(APP,null,-2);
        assert !empty.getBoolean("partial") : "Un APK puede no tener bibliotecas extraídas";
        eq(empty,"total",121); eq(empty,"preload",0);
        unique(empty);

        String split = file(install.resolve("split.apk"),39).toString();
        INFO.splitSourceDirs = new String[]{INFO.sourceDir,split,split};
        Path lib = file(install.resolve("lib/arm64/libapp.so"),51);
        Files.createLink(install.resolve("lib/link.so"),lib);
        Files.createSymbolicLink(DATA.resolve("lib"),install.resolve("lib"));
        Files.createSymbolicLink(DATA.resolve("loop"),DATA);
        Files.createSymbolicLink(DATA.resolve("user-file"),file(Path.of("elsewhere/user.mp3").toAbsolutePath(),20*GIB));

        Path replay = item("cache/replay-v1/test.audio",3*GIB+37);
        item("cache/replay-v1/empty.audio",0);
        item("cache/replay-v1/download.part",8500);
        item("cache/replay-v1/sparse.part",75*1024*1024);
        item("cache/ondia-cola-10.part",11);
        item("cache/ondia-audio-1.part",13);
        item("files/viajes/1/m0.audio",100);
        item("files/viajes/1/m0.jpg",75);
        item("files/viajes/1/m0.lrc",45);
        item("files/viajes/1/dj-1.audio",33);
        item("files/viajes/2.part/m1.audio",12);
        item("files/kokoro/pack/voices.bin",201);
        item("files/voz/pack.part",179);
        item("no_backup/omnivoice/LM.gguf",1080);
        item("no_backup/omnivoice/codec.gguf.part",500);
        item("no_backup/omnivoice/propia.pcm",20);
        item("no_backup/omnivoice/propia.part",13);
        item("cache/ondia-render-4.wav",21);
        item("cache/ondia-omni-3.tmp",19);
        item("cache/catalog-art-v1/demo.jpg",130);
        item("files/lyrics-v1/song.lrc",80);
        item("databases/lyrics-sync.db",44);
        item("databases/lyrics-sync.db-wal",50);
        item("shared_prefs/lyrics-sync.xml",15);
        item("shared_prefs/radio.xml",65);
        item("code_cache/art",25);
        item("files/tracks.json",22);
        item("app_webview/Cache/data",120);
        item("files/viajes-remotos/info.json",93);

        Map<String,JSONObject> items = new LinkedHashMap<>();
        items.put("a",local("a","1700000000:3456"));
        items.put("b",local("b",":512:179999999:32572"));
        items.put("again",local("b",":512"));
        items.put("c",local("c","bad"));
        items.put("d",local("d","0:0"));
        items.put("e",local("e","1:-4"));
        items.put("f",local("f","2::5:500"));
        items.put("trip",local("offline","1:8192").put("tripAudio","m0.audio"));
        for (String src : new String[]{"demo","remote","subsonic"})
            items.put(src,local(src,"1:300").put("src",src));

        JSONObject first = StorageMeter.measure(APP,items,42);
        unique(first);
        assert !first.getBoolean("partial") : first;
        assert first.getLong("available") > 0;
        assert !first.toString().contains("content://") : "Se filtró una ruta";
        eq(first,"apk",160); eq(first,"nativeLibs",51);
        eq(first,"streamCount",1); eq(first,"streams",3*GIB+37);
        eq(first,"streamPending",8500+8192);
        eq(first,"preload",11+13+42); eq(first,"trips",100+75+45+33+12);
        eq(first,"modelPiper",179); eq(first,"modelKokoro",201); eq(first,"modelOmni",1580);
        eq(first,"voices",20+13+21+19); eq(first,"lyrics",80+44+50+15);
        eq(first,"covers",130); eq(first,"other",65+25+22+120+93);
        eq(first,"localCount",6); eq(first,"localUnknown",4); eq(first,"localBytes",3456+512);
        JSONObject without = StorageMeter.measure(APP,Collections.emptyMap(),42);
        eq(without,"total",first.getLong("total"));
        eq(without,"localCount",0);
        Files.delete(replay);
        Files.move(DATA.resolve("cache/replay-v1/download.part"),replay);
        JSONObject next = StorageMeter.measure(APP,items,0);
        unique(next);
        eq(next,"streams",8500); eq(next,"streamPending",8192);
        eq(next,"total",first.getLong("total")-(3*GIB+37)-42);
        Files.delete(Path.of(split));
        JSONObject partial = StorageMeter.measure(APP,null,0);
        assert partial.getBoolean("partial");
        unique(partial); eq(partial,"apk",121); eq(partial,"trips",265);
        System.out.println("OK · categorías sin solapes, caché, álbumes externos, descargas y APK");
        Thread.currentThread().interrupt();
        assert StorageMeter.measure(APP,items,0).getBoolean("partial");
        assert Thread.interrupted();
    }

    public static void main(String[] args) throws Exception {
        Looper.getMainLooper();
        JSONObject denied = StorageMeter.measure(APP,null,0);
        assert denied.getBoolean("partial");
        ExecutorService worker = Executors.newSingleThreadExecutor();
        try {
            worker.submit(() -> { check(); return null; }).get(10,TimeUnit.SECONDS);
        } finally {
            worker.shutdownNow();
        }
        System.out.println("OK · sin E/S en la interfaz y cancelación en segundo plano");
    }
}
