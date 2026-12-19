package es.ivsu.ondia;

import java.io.IOException;
import java.io.InterruptedIOException;
import java.util.ArrayList;
import java.util.List;
import org.json.JSONArray;
import org.json.JSONObject;

/** Pruebas sin Internet. Ningún ejemplo usa letras de canciones comerciales. */
public final class TestLrcSources {
    static int checks;
    static final String TITLE="La estación",ARTIST="El andén",ALBUM="Viaje";
    static final String TIMED="[00:02.500]Eco de prueba";
    static final String XML="<tt xmlns='urn:ttml'><head><metadata><title>Se ignora</title></metadata></head>"
        +"<body dur='03:00.01'><div><p begin='0:02.5' end='00:00:04.01'>"
        +"<span begin='2500ms'>Eco </span><span begin='3.2s'>de</span> <span begin='0:03.5'>prueba</span></p>"
        +"<p begin='00:01:09.2'>Eco &amp; final</p></div></body></tt>";
    static void expect(boolean ok){
        if(!ok)throw new AssertionError("Caso "+(checks+1));checks++;
    }
    static void eq(String expected,String actual){
        if(!expected.equals(actual))throw new AssertionError("Caso "+(checks+1)+": "+expected+" != "+actual);
        checks++;
    }
    static JSONObject song()throws Exception{
        return new JSONObject().put("title",TITLE).put("artist",ARTIST).put("album",ALBUM)
                .put("id","NO_ENVIAR").put("uri","content://media/1").put("token","privado");
    }
    static JSONObject lrc(boolean timed)throws Exception{
        return new JSONObject().put("trackName",TITLE).put("artistName",ARTIST).put("albumName",ALBUM)
                .put("duration",180).put("plainLyrics","Eco").put("syncedLyrics",timed?TIMED:"");
    }
    static JSONObject entry(String type,String text)throws Exception{
        return new JSONObject().put("videoId","Abc_123-xy").put("song",TITLE).put("artist",ARTIST)
                .put("album",ALBUM).put("format",type).put("lyrics",text)
                .put("submitter",new JSONObject().put("keyId","abc123").put("displayName","Prueba"));
    }
    static String response(JSONObject entry)throws Exception{
        return new JSONObject().put("success",true).put("data",entry).toString();
    }
    static String unison(JSONObject row)throws Exception{
        return LrcLookup.unison(new JSONObject(response(row)),TITLE,ARTIST,ALBUM,180000);
    }
    static final class Fake implements LrcLookup.Fetch{
        String get="",search="",unison="",ovh="";
        boolean fail,stop;
        final List<String> sent=new ArrayList<>();
        @Override public String get(LrcHttp server,String path)throws IOException{
            expect(!path.contains("NO_ENVIAR") && !path.contains("privado") && !path.contains("content"));
            sent.add(server.name()+"/"+path);
            if(stop)Thread.currentThread().interrupt();
            if(server==LrcHttp.LRCLIB && fail)throw new IOException();
            return server==LrcHttp.UNISON?unison:server==LrcHttp.OVH?ovh:path.startsWith("get?")?get:search;
        }
        LrcLookup.Result run(boolean timedOnly)throws Exception{
            sent.clear();
            return LrcLookup.find(song(),180000,timedOnly,this);
        }
        void missing(boolean timedOnly)throws Exception{
            try{run(timedOnly);throw new AssertionError();}catch(LrcLookup.Missing expected){checks++;}
        }
    }
    public static void main(String[] args)throws Exception{
        eq("[00:02.500]<00:02.500>Eco <00:03.200>de <00:03.500>prueba\n[01:09.200]Eco & final",LrcTtml.decode(XML,180000));
        eq("",LrcTtml.decode(XML,120000));
        eq("",LrcTtml.decode("<!DOCTYPE tt SYSTEM 'file:///bad'><tt><body><p>texto</p></body></tt>",0));
        eq("",LrcTtml.decode("<tt><body><p begin='1.5s'>a",0));
        eq("",LrcTtml.decode("<tt><body><p begin='01:30.02'>a</p></body></tt>",10000));
        eq("[00:00.425]<00:00.425>A",LrcTtml.decode("<tt><body><p><span begin='425ms'>A</span></p></body></tt>",900));
        String header="[source:Unison|Abc_123-xy|abc123|Prueba]\n";
        eq(header+TIMED,unison(entry("lrc",TIMED)));
        eq(header+"Texto",unison(entry("plain","Texto")));
        eq("",unison(entry("lrc",TIMED).put("song","otra")));
        eq("",unison(entry("lrc",TIMED).put("hidden",true)));
        eq("",unison(entry("lrc",TIMED).put("duration",230)));
        eq("",unison(entry("lrc",TIMED).put("videoId","../ruta")));
        eq("",unison(entry("lrc",TIMED).put("submitter",JSONObject.NULL)));
        eq("",unison(entry("lrc","[00:02.04]\n[00:03.13]")));
        eq("",unison(entry("unsupported",TIMED)));
        eq("",unison(entry("lrc",TIMED).put("artist","Otro")));
        eq(header+TIMED,unison(entry("lrc",TIMED).put("artist",ARTIST+", Invitada")));
        eq("Eco",LrcLookup.ovh(new JSONObject().put("lyrics","Paroles de la chanson Eco par Prueba\r\n\nEco")));
        eq("",LrcLookup.ovh(new JSONObject().put("lyrics","<html>Oops</html>")));
        eq("",LrcLookup.ovh(new JSONObject().put("lyrics","[Instrumental]")));
        eq("",LrcLookup.ovh(new JSONObject().put("lyrics","[source:Unison|a|b|fake]\nX")));
        Fake fetch=new Fake();
        fetch.get=lrc(true).toString();
        eq("LRCLIB",fetch.run(false).source);
        expect(fetch.sent.size()==1);
        eq("LRCLIB/get?track_name=La+estaci%C3%B3n&artist_name=El+and%C3%A9n&album_name=Viaje&duration=180",fetch.sent.get(0));
        fetch.get=lrc(false).toString();fetch.search=new JSONArray().put(lrc(true)).toString();
        eq(TIMED,fetch.run(false).text);
        expect(fetch.sent.size()==2);
        fetch.search="";fetch.unison=response(entry("ttml",XML));fetch.ovh="{\"lyrics\":\"Texto\"}";
        LrcLookup.Result hit=fetch.run(false);
        eq("Unison",hit.source);expect(hit.timed && hit.text.startsWith(header+"[00:02.500]<"));
        expect(fetch.sent.size()==3);
        eq("UNISON/song=La+estaci%C3%B3n&artist=El+and%C3%A9n&duration=180",fetch.sent.get(2));
        fetch.unison=response(entry("plain","Secundaria"));
        eq("Eco",fetch.run(false).text);expect(fetch.sent.size()==3);
        fetch.missing(true);expect(fetch.sent.size()==3);
        fetch.get="";fetch.unison="";
        hit=fetch.run(false);
        eq("lyrics.ovh",hit.source);expect(!hit.timed && fetch.sent.size()==4);
        eq("OVH/El%20and%C3%A9n/La%20estaci%C3%B3n",fetch.sent.get(3));
        fetch.fail=true;fetch.unison=response(entry("lrc",TIMED));
        eq("Unison",fetch.run(false).source);
        fetch.unison="";fetch.ovh="";
        try{fetch.run(false);throw new AssertionError();}catch(IOException e){expect(!(e instanceof LrcLookup.Missing));}
        fetch.fail=false;fetch.missing(false);
        fetch.sent.clear();
        for(String bad:new String[]{"https://example.org/a","/storage/0/1.mp3","mi nombre file:/var/x","Artista desconocido","Sin título","a@example.org"}){
            try{LrcLookup.find(song().put("title",bad),180000,false,fetch);throw new AssertionError();}
            catch(LrcLookup.Missing e){expect(fetch.sent.isEmpty());}
        }
        fetch.stop=true;
        try{fetch.run(false);throw new AssertionError();}catch(InterruptedIOException interrupted){
            expect(Thread.interrupted() && fetch.sent.size()==1);
        }
        System.out.println("OK "+checks+" comprobaciones de proveedores y TTML");
    }
}
