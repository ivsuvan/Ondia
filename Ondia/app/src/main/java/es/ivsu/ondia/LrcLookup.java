package es.ivsu.ondia;

import java.io.IOException;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.text.Normalizer;
import java.util.Locale;
import java.util.regex.Pattern;
import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

/** Búsqueda en cascada. Solo salen título, artista y los datos de edición necesarios. */
final class LrcLookup {
    static final class Missing extends IOException {
        private static final long serialVersionUID=1L;
        Missing(String message){super(message);}
    }
    static final class Result {
        final String text,source;
        final boolean timed;
        Result(String text,String source){
            this.text=text;this.source=source;this.timed=Lyrics.timed(text);
        }
    }
    interface Fetch { String get(LrcHttp server,String path)throws IOException; }

    private static final Pattern UNKNOWN=Pattern.compile("(?iu)^(<unknown>|unknown|unknown artist|unknown album|artista desconocido|álbum desconocido|sin título|desconocido|null)$");
    private static final Pattern FEAT=Pattern.compile("(?iu)\\s+(?:feat(?:uring)?|ft)\\.?\\s+");
    private static final Pattern MASTER=Pattern.compile("(?iu)\\s*(?:[-–—]|\\(|\\[)\\s*(?:\\d{4}\\s+)?(?:digital(?:ly)?\\s+)?remaster(?:ed)?(?:\\s+\\d{4})?\\s*[)\\]]?$");
    private static final Pattern CREDIT_ID=Pattern.compile("[a-zA-Z0-9_-]{1,128}");
    private static final Pattern HAS_CONTENT=Pattern.compile("[\\p{L}\\p{N}]");
    private static final Pattern LRC_TAG=Pattern.compile("\\[(?:[a-zA-Z]{1,20}:|[0-9])[^\\]\\n]{0,255}\\]|<\\d[0-9.,:]{3,18}>");
    private static final Pattern INSTRUMENTAL=Pattern.compile("(?iu)\\b(?:instrumental|karaoke)\\b");

    private static String safe(String value){
        if(value==null || value.length()>240)return "";
        String s=value.trim().replaceAll("\\s+"," ");
        if(s.contains("://") || s.startsWith("/") || s.contains("\\") || s.contains("../") ||
            s.matches("(?iu).*(?:^|\\s)(?:https?:|file:|content:|www\\.|/storage/|/mnt/|/sdcard/).*") ||
            s.matches("(?iu).*\\S+@\\S+\\.\\S+.*") || UNKNOWN.matcher(s).matches())return "";
        return s;
    }
    static String key(String value){
        return Normalizer.normalize(value.toLowerCase(Locale.ROOT),Normalizer.Form.NFD)
                .replaceAll("\\p{M}+","").replaceAll("[^\\p{L}\\p{N}]","");
    }
    private static String enc(String field)throws IOException{return URLEncoder.encode(field,"UTF-8");}
    private static String segment(String field)throws IOException{
        return enc(field).replace("+","%20");
    }
    static String params(String title,String artist)throws IOException{
        title=safe(title);artist=safe(artist);
        if(key(title).isEmpty() || key(artist).isEmpty())throw new Missing("Falta el título o el artista. Puedes importar la letra desde el móvil.");
        return "track_name="+enc(title)+"&artist_name="+enc(artist);
    }
    private static String field(JSONObject row,String key){
        Object o=row.opt(key);
        return o instanceof String?((String)o).trim():"";
    }
    private static String usable(String raw){
        try{
            String text=Lyrics.clean(raw);
            if(!HAS_CONTENT.matcher(LRC_TAG.matcher(text).replaceAll("")).find() || text.startsWith("[source:Unison|") ||
                text.matches("(?is)^<(?:!doctype|html|head|body|script)\\b.*") ||
                text.matches("(?iu)^\\[?(?:instrumental|music|no lyrics(?: found)?|lyrics not found|not available)\\]?\\.?$"))return "";
            return text;
        }catch(IllegalArgumentException invalid){return "";}
    }

    private static boolean sameTitle(String title,String candidate,int duration){
        if(key(title).equals(key(candidate)))return true;
        return duration>0 && key(MASTER.matcher(title).replaceFirst("")).equals(key(MASTER.matcher(candidate).replaceFirst("")));
    }
    private static boolean sameArtist(String artist,String candidate){
        String original=key(artist);
        if(original.equals(key(candidate)))return true;
        String primary=key(FEAT.split(artist,2)[0]);
        if(!primary.equals(original))return primary.equals(key(candidate));
        return !primary.isEmpty() && primary.equals(key(candidate.split("(?iu)\\s*[,;]\\s*|\\s+(?:feat(?:uring)?|ft)\\.?\\s+",2)[0]));
    }

    static String pick(JSONArray rows,String title,String artist,String album,int duration){
        String best="";int score=-1;
        String t=key(title),a=key(artist),b=key(album);
        if(t.isEmpty() || a.isEmpty())return "";
        for(int i=0;i<rows.length() && i<40;i++){
            JSONObject row=rows.optJSONObject(i);
            if(row==null || row.optBoolean("instrumental") ||
                    !sameTitle(title,field(row,"trackName"),duration) || !sameArtist(artist,field(row,"artistName")))continue;
            double seconds=row.optDouble("duration",-1);
            boolean sameAlbum=!b.isEmpty() && b.equals(key(field(row,"albumName")));
            if(duration>0 && (!Double.isFinite(seconds) || seconds<=0 || Math.abs(duration/1000.0-seconds)>2.6))continue;
            if(duration<=0 && !sameAlbum)continue;
            String text=usable(field(row,"syncedLyrics"));
            boolean timed=Lyrics.timed(text);
            if(!timed)text=usable(field(row,"plainLyrics"));
            if(text.isEmpty())continue;
            int rank=(timed?32:0)+(sameAlbum?8:0)+(Math.abs(seconds-duration/1000.0)<1.0?4:0)
                    +(t.equals(key(field(row,"trackName")))?2:0)+(a.equals(key(field(row,"artistName")))?1:0);
            if(rank>score){best=text;score=rank;}
        }
        return best;
    }

    /** El crédito viaja con la copia local. El visor convierte estos identificadores
     * en enlaces de dominio fijo y conserva la etiqueta al marcar los versos. */
    static String unison(JSONObject json,String title,String artist,String album,int ms){
        JSONObject row=json.optJSONObject("data");
        if(!json.optBoolean("success") || row==null || row.optBoolean("hidden") ||
                !sameTitle(title,field(row,"song"),ms) || !sameArtist(artist,field(row,"artist")))return "";
        if(ms<=0 && (key(album).isEmpty() || !key(album).equals(key(field(row,"album")))))return "";
        double sec=row.optDouble("duration",-1);
        if(ms>0 && sec>0 && Math.abs(sec-ms/1000.0)>2.6)return "";
        JSONObject by=row.optJSONObject("submitter");
        if(by==null)return "";
        String video=field(row,"videoId"),id=field(by,"keyId");
        String name=field(by,"displayName").replaceAll("[\\p{Cc}\\p{Cf}\\[\\]|<>]"," ").replaceAll("\\s+"," ").trim();
        if(!CREDIT_ID.matcher(video).matches() || !CREDIT_ID.matcher(id).matches() || name.isEmpty() || name.length()>100)return "";
        String raw=field(row,"lyrics");
        switch(field(row,"format").toLowerCase(Locale.ROOT)){
            case "ttml":raw=LrcTtml.decode(raw,ms);break;
            case "lrc":case "plain":break;
            default:return "";
        }
        String text=usable(raw);
        if(text.isEmpty())return "";
        String credited="[source:Unison|"+video+"|"+id+"|"+name+"]\n"+text;
        return credited.getBytes(StandardCharsets.UTF_8).length>Lyrics.LIMIT?"":credited;
    }

    static String ovh(JSONObject json){
        String text=field(json,"lyrics");
        text=text.replaceFirst("(?iu)^Paroles de la chanson [^\\r\\n]+ par [^\\r\\n]+[\\r\\n]+","");
        return usable(text);
    }

    static String lookup(JSONObject item,int ms)throws IOException{return find(item,ms,false).text;}
    static Result find(JSONObject item,int ms,boolean timedOnly)throws IOException {
        return find(item,ms,timedOnly,LrcHttp::get);
    }
    static Result find(JSONObject item,int ms,boolean timedOnly,Fetch web)throws IOException {
        LrcHttp.check();
        String title=safe(field(item,"title")),artist=safe(field(item,"artist")),album=safe(field(item,"album"));
        String query=params(title,artist);
        int seconds=Math.round(ms/1000f);
        boolean duration=seconds>=1 && seconds<=3600;
        String main=FEAT.split(artist,2)[0],simple=ms>0?MASTER.matcher(title).replaceFirst("").trim():title;
        if(key(simple).isEmpty())simple=title;
        Result plain=null;
        boolean failed=false,hasEdition=duration || !album.isEmpty();
        if(hasEdition){
            // /get permite álbum y duración opcionales. Se usa /search para otras ediciones.
            try{
                String json=web.get(LrcHttp.LRCLIB,"get?"+query+
                        (album.isEmpty()?"":"&album_name="+enc(album))+(duration?"&duration="+seconds:""));
                LrcHttp.check();
                if(!json.isEmpty()){
                    String match=pick(new JSONArray().put(new JSONObject(json)),title,artist,album,ms);
                    if(Lyrics.timed(match))return new Result(match,"LRCLIB");
                    if(!timedOnly && !match.isEmpty())plain=new Result(match,"LRCLIB");
                }
                json=web.get(LrcHttp.LRCLIB,"search?"+params(simple,main));
                LrcHttp.check();
                if(!json.isEmpty()){
                    String match=pick(new JSONArray(json),title,artist,album,ms);
                    if(Lyrics.timed(match))return new Result(match,"LRCLIB");
                    if(!timedOnly && !match.isEmpty() && plain==null)plain=new Result(match,"LRCLIB");
                }
            }catch(IOException|JSONException problem){LrcHttp.check();failed=true;}
            try{
                String path="song="+enc(simple)+"&artist="+enc(main)+(duration?"&duration="+seconds:"&album="+enc(album));
                String json=web.get(LrcHttp.UNISON,path);
                LrcHttp.check();
                if(!json.isEmpty()){
                    String match=unison(new JSONObject(json),title,artist,album,ms);
                    LrcHttp.check();
                    if(Lyrics.timed(match))return new Result(match,"Unison");
                    if(!timedOnly && !match.isEmpty() && plain==null)plain=new Result(match,"Unison");
                }
            }catch(IOException|JSONException problem){LrcHttp.check();failed=true;}
        }
        if(plain!=null)return plain;
        // lyrics.ovh busca por nombre. No sustituir con texto una letra que ya esté en el teléfono.
        if(!timedOnly && !INSTRUMENTAL.matcher(title).find()){
            try{
                String json=web.get(LrcHttp.OVH,segment(artist)+"/"+segment(title));
                LrcHttp.check();
                if(!json.isEmpty()){
                    String match=ovh(new JSONObject(json));
                    if(!match.isEmpty())return new Result(match,"lyrics.ovh");
                }
            }catch(IOException|JSONException problem){LrcHttp.check();failed=true;}
        }
        if(failed)throw new IOException("Alguna fuente de letras no está disponible. Inténtalo más tarde.");
        throw new Missing("No hay una coincidencia fiable para esta versión. Puedes importar un archivo LRC.");
    }
}
