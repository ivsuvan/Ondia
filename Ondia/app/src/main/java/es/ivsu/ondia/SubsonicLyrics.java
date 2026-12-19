package es.ivsu.ondia;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.Locale;
import org.json.JSONArray;
import org.json.JSONObject;

/** Convierte las letras de la cuenta activa al mismo LRC que se guarda para los archivos locales. */
final class SubsonicLyrics {
    interface Request { JSONObject call(String method,String... params) throws IOException; }

    // Los servidores clásicos pueden rechazar una o ambas operaciones. Se recuerda por cuenta,
    // sin conservar el cliente, credenciales ni datos de la canción entre trabajos.
    private static final long RETRY=30*60_000L;
    private static final class Methods {
        final String scope;
        volatile long byId=Long.MIN_VALUE,byName=Long.MIN_VALUE;
        Methods(String scope){this.scope=scope;}
        void pause(long now,int code){
            long until=now+(code==429?180_000:60_000);
            byId=Math.max(byId,until);
            byName=Math.max(byName,until);
        }
    }
    private Methods methods;
    private synchronized Methods methods(String scope){
        if(methods==null || !scope.equals(methods.scope))methods=new Methods(scope);
        return methods;
    }

    private static void interrupted() throws IOException {
        if(Thread.currentThread().isInterrupted())throw new IOException();
    }
    private static boolean unsupported(int code){
        return code==-1 || code==0 || code==10 || code==20 || code==30 || code==50 || code==60 ||
                code==404 || code==405 || code==501;
    }

    String lookup(JSONObject track,Request request) throws IOException {
        if(!"subsonic".equals(track.optString("src")) || !LyricSyncStore.eligible(track))return "";
        Methods m=methods(track.optString("scope"));
        long now=System.nanoTime()/1_000_000;
        IOException error=null;
        interrupted();
        if(now>=m.byId){
            try{
                JSONObject response=request.call("getLyricsBySongId","id",track.optString("subId"),"enhanced","true");
                JSONObject list=response.optJSONObject("lyricsList");
                if(list!=null){
                    String text=structured(list.optJSONArray("structuredLyrics"));
                    // Nextcloud Music consulta la misma etiqueta por ambos métodos. Buscar
                    // por nombre podría devolver otra edición si no hay letra en esta.
                    if(!text.isEmpty() || response.optString("type").toLowerCase(Locale.ROOT).contains("nextcloud"))
                        return text;
                }else m.byId=now+RETRY;
            }catch(SubsonicClient.Failure e){
                if(unsupported(e.code))m.byId=now+RETRY;
                else if(e.code!=70){m.pause(now,e.code);throw e;}
            }catch(IOException e){
                interrupted();
                m.byId=now+60_000;
                error=e;
            }
        }
        interrupted();
        String artist=track.optString("artist").trim(),title=track.optString("title").trim();
        if(now>=m.byName && !artist.isEmpty() && !title.isEmpty()){
            try{
                JSONObject response=request.call("getLyrics","artist",artist,"title",title);
                JSONObject lyrics=response.optJSONObject("lyrics");
                if(lyrics==null)m.byName=now+RETRY;
                else if(matches(lyrics,"artist",artist) && matches(lyrics,"title",title)){
                    String text=clean(value(lyrics));
                    if(!text.isEmpty())return text;
                }
            }catch(SubsonicClient.Failure e){
                if(unsupported(e.code))m.byName=now+RETRY;
                else if(e.code!=70){m.pause(now,e.code);throw e;}
            }catch(IOException e){
                interrupted();
                m.byName=now+60_000;
                throw e;
            }
        }
        if(error!=null)throw error;
        return "";
    }

    private static boolean matches(JSONObject lyrics,String key,String expected){
        String actual=lyrics.isNull(key)?"":lyrics.optString(key).trim();
        return actual.isEmpty() || LrcLookup.key(actual).equals(LrcLookup.key(expected));
    }
    private static String value(JSONObject row){
        return row!=null && row.opt("value") instanceof String?row.optString("value"):"";
    }
    private static String clean(String text){
        try{
            text=Lyrics.clean(text);
            if(text.startsWith("[source:Unison|") || text.matches("(?is)^<(?:!doctype|html|head|body|script)\\b.*") ||
                text.matches("(?iu)^\\[?(?:no lyrics(?: found)?|lyrics not found|not available)\\]?\\.?$"))return "";
            return text;
        }
        catch(IllegalArgumentException invalid){return "";}
    }

    static String structured(JSONArray versions){
        String best="";
        int score=-1;
        if(versions==null)return best;
        for(int i=0;i<versions.length() && i<64;i++){
            JSONObject version=versions.optJSONObject(i);
            if(version==null)continue;
            String candidate=render(version);
            if(candidate.isEmpty())continue;
            String lang=version.optString("lang");
            int rank=(Lyrics.timed(candidate)?8:0)+("main".equals(version.optString("kind","main"))?4:0)
                +("es".equalsIgnoreCase(lang) || "spa".equalsIgnoreCase(lang)?1:0);
            if(rank>score){best=candidate;score=rank;}
        }
        return best;
    }

    private static String stamp(long ms){
        return String.format(Locale.ROOT,"%02d:%02d.%03d",ms/60000,ms/1000%60,ms%1000);
    }
    private static String render(JSONObject version){
        JSONArray lines=version.optJSONArray("line");
        if(lines==null || lines.length()==0 || lines.length()>5000)return "";
        boolean synced=version.optBoolean("synced");
        // La vista de LRC oculta las líneas sin marca en una letra con tiempos.
        // Si faltan tiempos, conservar el texto completo y buscar otra versión sincronizada.
        boolean content=false;
        for(int i=0;i<lines.length();i++){
            JSONObject line=lines.optJSONObject(i);
            if(value(line).trim().isEmpty())continue;
            content=true;
            long ms=line.optLong("start",-1);
            if(ms<0 || ms>86400000)synced=false;
        }
        if(!content)return "";
        JSONObject[] words=new JSONObject[lines.length()];
        JSONArray cues=version.optJSONArray("cueLine");
        if(synced && cues!=null)for(int i=0;i<cues.length() && i<lines.length();i++){
            JSONObject cue=cues.optJSONObject(i);
            int index=cue==null?-1:cue.optInt("index",-1);
            if(index>=0 && index<words.length)words[index]=cue;
        }
        StringBuilder text=new StringBuilder();
        long offset=version.optLong("offset",0);
        if(synced && offset!=0 && offset>=-3600000 && offset<=3600000)
            text.append("[offset:").append(offset).append("]\n");
        for(int i=0;i<lines.length();i++){
            JSONObject line=lines.optJSONObject(i);
            String raw=value(line);
            if(synced && line!=null){
                long ms=line.optLong("start",-1);
                if(ms>=0 && ms<=86400000){
                    text.append('[').append(stamp(ms)).append(']');
                    raw=enhanced(raw,words[i],ms).replace('\r',' ').replace('\n',' ');
                }
            }
            text.append(raw).append('\n');
            if(text.length()>Lyrics.LIMIT)return "";
        }
        return clean(text.toString());
    }

    // Los índices de palabra de OpenSubsonic v2 son bytes UTF-8 inclusivos, no índices Java.
    // Una marca dañada nunca debe estropear la línea ni hacer desaparecer su texto.
    private static String enhanced(String raw,JSONObject row,long start){
        if(row==null || raw.isEmpty() || !raw.equals(value(row)))return raw;
        JSONArray cues=row.optJSONArray("cue");
        if(cues==null || cues.length()==0 || cues.length()>512)return raw;
        byte[] bytes=raw.getBytes(StandardCharsets.UTF_8);
        int next=0;
        StringBuilder text=new StringBuilder();
        for(int i=0;i<cues.length();i++){
            JSONObject cue=cues.optJSONObject(i);
            if(cue==null)return raw;
            int first=cue.optInt("byteStart",-1),last=cue.optInt("byteEnd",-1);
            long ms=cue.optLong("start",-1);
            if(first<next || last<first || last>=bytes.length || ms<start || ms>86400000)return raw;
            String part=new String(bytes,first,last-first+1,StandardCharsets.UTF_8);
            if(!part.equals(value(cue)) || part.indexOf('\ufffd')>=0)return raw;
            text.append(new String(bytes,next,first-next,StandardCharsets.UTF_8));
            text.append('<').append(stamp(ms)).append('>').append(part);
            next=last+1;
            start=ms;
        }
        return text.append(new String(bytes,next,bytes.length-next,StandardCharsets.UTF_8)).toString();
    }
}
