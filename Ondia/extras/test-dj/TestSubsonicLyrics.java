package es.ivsu.ondia;

import java.io.IOException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import org.json.JSONArray;
import org.json.JSONObject;

/** Muestras sintéticas de Music, OpenSubsonic y la API clásica, sin abrir conexiones. */
public class TestSubsonicLyrics {
    private static int checks;
    private static void check(boolean ok) {
        if(!ok)throw new AssertionError("Letras de Subsonic, prueba "+(checks+1));
        checks++;
    }
    private static JSONObject obj(Object... fields) throws Exception {
        JSONObject out=new JSONObject();
        for(int i=0;i<fields.length;i+=2)out.put((String)fields[i],fields[i+1]);
        return out;
    }
    private static JSONArray list(Object... rows) {
        JSONArray array=new JSONArray();
        for(Object row:rows)array.put(row);
        return array;
    }
    public static void main(String[] args) throws Exception {
        JSONObject song=obj("id","s_9","src","subsonic","subId","track-9","scope","group-1",
            "title","Mañana","artist","El Alba","album","Pruebas","duration",93000,
            "token","private","uri","private","lyrics","private","url","private","cover","private");
        check(LyricSyncStore.eligible(song));
        String metadata=LyricSyncStore.meta(song);
        check(!metadata.contains("private") && new JSONObject(metadata).length()==8);
        JSONObject queued=new JSONObject(metadata);
        check(queued.optString("subId").equals("track-9") && queued.optString("scope").equals("group-1"));
        check(!LyricSyncStore.eligible(new JSONObject(metadata).put("scope","")));
        check(!LyricSyncStore.eligible(new JSONObject(metadata).put("subId","")));

        JSONObject plain=obj("synced",false,"line",list(obj("value","Un día"),obj("value","de lluvia")));
        JSONObject timed=obj("lang","xxx","synced",true,"offset",250,"line",list(
            obj("start",0,"value","Ya sale"),obj("start","65321","value","el sol")));
        JSONObject alt=obj("kind","translation","synced",true,"lang","es",
            "line",list(obj("start",1,"value","Otra versión")));
        JSONObject collection=obj("type","Nextcloud Music","lyricsList",obj("structuredLyrics",list(plain,alt,timed)));
        String expected="[offset:250]\n[00:00.000]Ya sale\n[01:05.321]el sol";
        SubsonicLyrics fetch=new SubsonicLyrics();
        String text=fetch.lookup(queued,(name,params)->{
            check(name.equals("getLyricsBySongId"));
            check(Arrays.equals(params,new String[]{"id","track-9","enhanced","true"}));
            return collection;
        });
        check(text.equals(expected) && Lyrics.timed(text));
        check(SubsonicLyrics.structured(list(plain)).equals("Un día\nde lluvia"));
        check(SubsonicLyrics.structured(list(timed,plain)).equals(expected));

        JSONObject enhanced=obj("synced",true,"line",list(obj("start",1300,"value","¡Aquí sí!")),
            "cueLine",list(obj("index",0,"value","¡Aquí sí!","cue",list(
                obj("value","Aquí","byteStart",2,"byteEnd",6,"start",1300),
                obj("value","sí","byteStart",8,"byteEnd",10,"start",1650)))));
        check(SubsonicLyrics.structured(list(enhanced)).equals("[00:01.300]¡<00:01.300>Aquí <00:01.650>sí!"));
        enhanced.getJSONArray("cueLine").getJSONObject(0).getJSONArray("cue").getJSONObject(0).put("byteEnd",5);
        check(SubsonicLyrics.structured(list(enhanced)).equals("[00:01.300]¡Aquí sí!"));
        check(SubsonicLyrics.structured(list(obj("synced",true,"line",list(
            obj("start",2000,"value","A"),obj("value","B"))))).equals("A\nB"));
        check(SubsonicLyrics.structured(list(obj("synced",true,"line",list(obj("start",100,"value",""))))).isEmpty());
        check(SubsonicLyrics.structured(list(obj("line",list(obj("value","x\u0000y"))))).isEmpty());
        check(SubsonicLyrics.structured(list(obj("line",list(obj("value","[00:02]Luz"))))).equals("[00:02]Luz"));
        check(SubsonicLyrics.structured(list(obj("line",list(obj("value","<html>Sin permiso</html>"))))).isEmpty());
        check(SubsonicLyrics.structured(list(obj("line",list(obj("value","[source:Unison|X|Y|Z]\nCrédito falso"))))).isEmpty());

        List<String> calls=new ArrayList<>();
        JSONObject empty=obj("type","Nextcloud Music","lyricsList",obj("structuredLyrics",list()));
        check(fetch.lookup(queued,(name,p)->{calls.add(name);return empty;}).isEmpty());
        check(calls.size()==1);
        calls.clear();
        JSONObject legacy=obj("lyrics",obj("title","Mañana","artist","El Alba","value","Texto\r\ncompleto"));
        SubsonicLyrics.Request classic=(name,p)->{
            calls.add(name);
            if(name.equals("getLyricsBySongId"))return new JSONObject();
            check(Arrays.equals(p,new String[]{"artist","El Alba","title","Mañana"}));
            return legacy;
        };
        check(fetch.lookup(queued,classic).equals("Texto\ncompleto"));
        check(fetch.lookup(queued,classic).equals("Texto\ncompleto"));
        check(calls.equals(Arrays.asList("getLyricsBySongId","getLyrics","getLyrics")));
        legacy.getJSONObject("lyrics").put("artist","Otro");
        check(fetch.lookup(queued,classic).isEmpty());
        check(fetch.lookup(new JSONObject(metadata).put("scope","new"),(name,p)->collection).equals(expected));
        check(fetch.lookup(new JSONObject(metadata).put("src","local"),(name,p)->{throw new AssertionError();}).isEmpty());
        legacy.getJSONObject("lyrics").put("artist","El Alba");
        check(fetch.lookup(queued,(name,p)->{
            if(name.equals("getLyricsBySongId"))throw new IOException();
            return legacy;
        }).equals("Texto\ncompleto"));
        // El error 70 se refiere a esta canción. Un método no implementado sí se recuerda.
        calls.clear();
        SubsonicLyrics older=new SubsonicLyrics();
        check(older.lookup(queued,(name,p)->{
            if(name.equals("getLyricsBySongId"))throw new SubsonicClient.Failure(70,"");
            return legacy;
        }).equals("Texto\ncompleto"));
        check(older.lookup(queued,(name,p)->collection).equals(expected));
        SubsonicLyrics.Request unsupported=(name,p)->{
            calls.add(name);
            throw new SubsonicClient.Failure(name.equals("getLyrics")?404:0,"");
        };
        check(older.lookup(queued,unsupported).isEmpty() && older.lookup(queued,unsupported).isEmpty());
        check(calls.equals(Arrays.asList("getLyricsBySongId","getLyrics")));
        try {
            fetch=new SubsonicLyrics();
            fetch.lookup(queued,(name,p)->{
                check(name.equals("getLyricsBySongId"));
                throw new SubsonicClient.Failure(429,"");
            });
            throw new AssertionError();
        }catch(SubsonicClient.Failure limited){check(limited.code==429);}
        check(fetch.lookup(queued,(name,p)->{throw new AssertionError();}).isEmpty());
        System.out.println("OK "+checks+" comprobaciones de letras Subsonic");
    }
}
