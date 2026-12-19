package es.ivsu.ondia;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.nio.ByteBuffer;
import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Random;
import org.json.JSONObject;

/** Muestras sintéticas originales. No requiere almacenamiento, permisos ni llamadas a Internet. */
public class TestLyrics {
    private static int checks;
    private static final String TWO = "[00:02.30]Sobre las olas\n[00:08.51]Suena la radio";
    private static void check(boolean ok) {
        if (!ok) throw new AssertionError("Letras, prueba " + (checks + 1));
        checks++;
    }
    private static byte[] join(Object... values) throws Exception {
        ByteArrayOutputStream data = new ByteArrayOutputStream();
        for (Object item : values) {
            if (item instanceof String) data.write(((String)item).getBytes(StandardCharsets.UTF_8));
            else if (item instanceof Integer) data.write((int)item);
            else data.write((byte[])item);
        }
        return data.toByteArray();
    }
    private static byte[] be(int n) { return ByteBuffer.allocate(4).putInt(n).array(); }
    private static byte[] le(int n) { return be(Integer.reverseBytes(n)); }
    private static byte[] sync(int n) {
        return new byte[]{(byte)(n>>21 & 127),(byte)(n>>14 & 127),(byte)(n>>7 & 127),(byte)(n & 127)};
    }
    private static byte[] id3(byte[]... frames) throws Exception {
        byte[] payload = join((Object[])frames);
        return join("ID3",4,0,0,sync(payload.length),payload);
    }
    private static byte[] frame(String key, byte[] payload) throws Exception {
        return join(key,sync(payload.length),0,0,payload);
    }
    private static byte[] atom(String id, byte[] payload) throws Exception {
        return join(be(8 + payload.length),id.getBytes(StandardCharsets.ISO_8859_1),payload);
    }
    private static String tag(byte[] raw) { return LyricTags.read(new ByteArrayInputStream(raw)); }

    private static void encodings() throws Exception {
        for (String id : new String[]{"UTF-8","UTF-16","UTF-16BE","UTF-16LE","windows-1252"}) {
            byte[] data = "Canción\r\nÁrbol".getBytes(Charset.forName(id));
            check(Lyrics.decode(data).equals("Canción\nÁrbol"));
        }
        check(Lyrics.decode(join(239,187,191,TWO)).equals(TWO));
        for (byte[] bad : new byte[][]{new byte[0],new byte[]{0,0,0,0},new byte[Lyrics.LIMIT+1],join(" \t\r\n")}) {
            boolean rejected = false;
            try { Lyrics.decode(bad); } catch (IllegalArgumentException ignored) { rejected=true; }
            check(rejected);
        }
        check(!Lyrics.timed("[ti:Canción sin marcas]"));
        check(!Lyrics.timed("[02:66] Tiempo inválido"));
        check(Lyrics.timed(TWO));
        check(Lyrics.timed("<00:01.100>Suena <00:01.40>la radio"));
        check(Lyrics.timed("[01:02:54.99]Empieza"));
        check(Catalog.filename(Catalog.stem("CAFE\u0301.Del.Mar.MP3")).equals("café.del.mar"));
    }

    private static void embedded() throws Exception {
        byte[] cover = frame("APIC",new byte[3000]);
        byte[] plain = frame("USLT",join(3,"spa",0,"Un texto",0));
        check(tag(id3(cover,plain)).equals("Un texto"));
        check(tag(id3(plain,frame("TXXX",join(3,"SYNCEDLYRICS",0,TWO)))).equals(TWO));
        check(tag(id3(frame("TXXX",join(3,"OTHER",0,TWO)))).isEmpty());
        byte[] words = join("Sobre ",0,be(2300),"las olas",0,be(2700),"\nSuena la radio",0,be(8510));
        byte[] music = id3(plain,frame("SYLT",join(3,"spa",2,1,0,words)));
        check(tag(music).equals("[00:02.300]<00:02.300>Sobre <00:02.700>las olas\n[00:08.510]Suena la radio"));
        check(tag(id3(frame("SYLT",join(3,"spa",1,1,0,words)))).isEmpty());
        check(tag(id3(frame("SYLT",join(3,"spa",2,1,0,"Dos",0,be(3000),"Uno",0,be(1000))))).isEmpty());
        byte[] field = join("LYRICS=", TWO);
        byte[] info = join(le(0),le(1),le(field.length),field);
        check(tag(join("fLaC",0,0,0,5,new byte[5],132,0,0,info.length,info)).equals(TWO));
        check(tag(join("OggS",new byte[22],2,8,info.length+8,"OpusHeadOpusTags",info)).equals(TWO));
        byte[] fieldMp4 = atom("©lyr",atom("data",join(be(1),be(0),TWO)));
        byte[] metadata = atom("meta",join(be(0),atom("ilst",fieldMp4)));
        byte[] mp4 = join(atom("ftyp",join("M4A ",be(0))),atom("mdat",new byte[62]),atom("moov",atom("udta",metadata)));
        check(tag(mp4).equals(TWO));
        check(tag(Arrays.copyOf(mp4,mp4.length-2)).isEmpty());
        for (int i = 0; i < music.length; i++) check(tag(Arrays.copyOf(music,i)) != null);
        Random generator = new Random(15);
        for (String magic : new String[]{"ID3\4","fLaC","OggS"}) for (int i = 0; i < 80; i++) {
            byte[] damaged = new byte[i*5];
            generator.nextBytes(damaged);
            check(tag(join(magic,damaged)).isEmpty());
        }
    }

    private static void merging() throws Exception {
        JSONObject base = new JSONObject().put("src","local").put("id","lm01").put("device",true)
                .put("artist","La Banda").put("title","Mañana").put("duration",180000);
        JSONObject fresh = new JSONObject(base.toString()).put("id","l02").put("device",false)
                .put("folderLyrics","content://test/folder/tune.lrc");
        Map<String,JSONObject> old = new LinkedHashMap<>(), incoming = new LinkedHashMap<>();
        old.put("lm01",base);incoming.put("l02",fresh);
        CollectionStore.mergeLocal(old,incoming,false);
        check(incoming.isEmpty() && old.size() == 1 && old.containsKey("lm01"));
        check(old.get("lm01").optString("folderLyrics").equals("content://test/folder/tune.lrc"));
        check(CollectionStore.encode(old,false).contains("folderLyrics"));
        check(!CollectionStore.encode(old,true).contains("folderLyrics"));
        check(!CollectionStore.encode(old,true).contains("content://"));
    }

    public static void main(String[] args) throws Exception {
        encodings();embedded();merging();
        System.out.println("OK · "+checks+" comprobaciones de letras, etiquetas y biblioteca.");
    }
}
