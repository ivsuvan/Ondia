package es.ivsu.ondia;

import org.json.JSONArray;
import org.json.JSONObject;

/** Matching without making network requests or using real lyrics. */
public final class TestLrcLookup {
    static final String TITLE="La estación", ARTIST="El andén", ALBUM="Viaje", TIMED="[00:01.00]Son las seis";
    static int checks;
    static JSONObject song() throws Exception {
        return new JSONObject().put("trackName","LA ESTACION").put("artistName","EL Andén")
                .put("albumName",ALBUM).put("duration",180).put("syncedLyrics",TIMED).put("plainLyrics","Texto");
    }
    static void same(String expected,String actual){
        if(!expected.equals(actual))throw new AssertionError("Expected "+expected+" got "+actual);
        checks++;
    }
    static String pick(int ms,JSONObject... rows) {
        JSONArray array=new JSONArray();
        for(JSONObject row:rows) array.put(row);
        return LrcLookup.pick(array,TITLE,ARTIST,ALBUM,ms);
    }
    public static void main(String[] args) throws Exception {
        same(TIMED,pick(180000,song()));
        same(TIMED,pick(182500,song()));
        same("",pick(182700,song()));
        same("",pick(180000,song().put("duration",JSONObject.NULL)));
        same("",pick(180000,song().put("artistName","Otra persona")));
        same("",pick(180000,song().put("trackName","La estación (en directo)")));
        same("",pick(180000,song().put("instrumental",true)));
        same("Texto",pick(180000,song().put("syncedLyrics",JSONObject.NULL)));
        same(TIMED,pick(180000,song().put("syncedLyrics","sin tiempo"),song().put("albumName","Recopilación")));
        same(TIMED,pick(180000,song().put("syncedLyrics","[00:02.03]Prueba").put("albumName","Otro"),song()));
        same(TIMED,pick(0,song()));
        same("",pick(0,song().put("albumName","Otro")));
        same("",pick(180000,song().put("syncedLyrics",JSONObject.NULL).put("plainLyrics",JSONObject.NULL)));
        same("track_name=A+%26+B&artist_name=C%3FD",LrcLookup.params(" A & B ","C?D"));
        for(String bad:new String[]{"", "  ", "<unknown>", "Artista desconocido", "content://media/1", "https://example.org/cancion", "/storage/emulated/0/Music/file", "C:\\Musica\\file.mp3"}){
            for(int i=0;i<2;i++){
                try{LrcLookup.params(i==0?bad:TITLE,i==1?bad:ARTIST);throw new AssertionError(bad);}
                catch(LrcLookup.Missing expected){checks++;}
            }
        }
        System.out.println("OK "+checks+" comprobaciones de selección y privacidad");
    }
}
