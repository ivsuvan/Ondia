package es.ivsu.ondia;

import android.content.Context;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.Future;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import java.util.function.Consumer;

/**
 * Estima ventanas instrumentales sin abrir el audio de otra aplicación.
 * Los metadatos externos no entran en la biblioteca ni en la cola de letras.
 * Las marcas están en milisegundos de canción, antes de ajustar la velocidad.
 */
final class UniversalCues {
    private static final long TOLERANCE=1800, GUARD=1350;
    static final class Marks {
        static final Marks NONE=new Marks(-1,-1,-1);
        final long firstMs,lastMs,durationMs;
        Marks(long first,long last,long duration){
            firstMs=first;lastMs=last;durationMs=duration;
        }
        boolean matches(long duration){
            return durationMs>0 && duration>0 && Math.abs(durationMs-duration)<=TOLERANCE;
        }
    }

    private final Context app;
    private final LrcLookup.Fetch fetch;
    private final Handler ui=new Handler(Looper.getMainLooper());
    private final ThreadPoolExecutor workers=new ThreadPoolExecutor(2,2,20,TimeUnit.SECONDS,
            new LinkedBlockingQueue<>(),r->new Thread(r,"ondia-marcas-dj"));
    private final LinkedHashMap<String,Job> pending=new LinkedHashMap<>();
    private final LinkedHashMap<String,Hit> cache=new LinkedHashMap<>();
    private Map<String,JSONObject> songs;
    private boolean closed;
    private static final class Job {
        final ArrayList<Consumer<Marks>> listeners=new ArrayList<>();
        Future<?> task;
    }
    private static final class Hit {
        final Marks marks;
        final long expires;
        Hit(Marks marks){
            this.marks=marks;
            expires=SystemClock.elapsedRealtime()+(marks==Marks.NONE?45000:1800000);
        }
    }

    UniversalCues(Context context){this(context,LrcHttp::get);}
    UniversalCues(Context context,LrcLookup.Fetch fetch){
        app=context.getApplicationContext();
        this.fetch=fetch;
        workers.allowCoreThreadTimeOut(true);
    }
    void library(Map<String,JSONObject> tracks){
        if(closed || songs==tracks)return;
        clear();cache.clear();songs=tracks;
    }
    void clear(){
        for(Job job:pending.values())job.task.cancel(true);
        pending.clear();workers.purge();ui.removeCallbacksAndMessages(null);
    }
    void release(){
        closed=true;clear();workers.shutdownNow();cache.clear();songs=null;
    }

    // Todos los cambios de turno y las entregas se serializan en el hilo de la interfaz.
    void request(UniversalTrack track,boolean online,Consumer<Marks> result){
        if(closed)return;
        if(track==null || track.artist.isEmpty() || track.title.isEmpty() ||
                track.duration>0 && !plausible(track.duration)){
            ui.post(()->result.accept(Marks.NONE));return;
        }
        String id=(track.title+"\n"+track.artist).toLowerCase(Locale.ROOT);
        String key=id+"\n"+track.album+"\n"+track.duration+"\n"+online;
        Hit hit=cache.get(key);
        if(hit==null && track.duration>0){
            // Una cola de Android suele traer el título y el artista, sin duración.
            // La previsión solo vale si coincide la edición que empieza a sonar.
            Hit forecast=cache.get(id+"\n\n0\n"+online);
            if(forecast!=null && forecast.marks.matches(track.duration))hit=forecast;
        }
        if(hit!=null && hit.expires>SystemClock.elapsedRealtime()){
            Marks candidate=hit.marks;
            Marks ready=track.duration>candidate.durationMs && candidate.lastMs>=candidate.durationMs &&
                    candidate.durationMs>0 ? new Marks(candidate.firstMs,track.duration,candidate.durationMs):candidate;
            ui.post(()->result.accept(ready));return;
        }
        Job active=pending.get(key);
        if(active!=null){active.listeners.add(result);return;}
        if(pending.size()>=4){ui.post(()->result.accept(Marks.NONE));return;}
        Map<String,JSONObject> snapshot=songs;
        Job job=new Job();
        pending.put(key,job);
        job.listeners.add(result);
        job.task=workers.submit(()->{
            Marks found=Marks.NONE;
            try{found=lookup(track,online,snapshot);}catch(RuntimeException unavailable){}
            if(Thread.currentThread().isInterrupted())return;
            Marks answer=found;
            ui.post(()->{
                if(closed || pending.get(key)!=job)return;
                pending.remove(key);
                if(cache.size()>=24)cache.remove(cache.keySet().iterator().next());
                cache.put(key,new Hit(answer));
                for(Consumer<Marks> listener:job.listeners)listener.accept(answer);
            });
        });
    }

    private static boolean plausible(long ms){return ms>=15000 && ms<=1800000;}

    private Marks lookup(UniversalTrack track,boolean online,Map<String,JSONObject> snapshot){
        LyricSync sync=LyricSync.shared(app);
        JSONObject item=local(track,snapshot);
        Marks local=Marks.NONE;
        if(item!=null && !Thread.currentThread().isInterrupted()){
            String id=item.optString("id");
            long ms=item.optLong("duration");
            if("local".equals(item.optString("src"))){
                // Solo usar una medida acústica ya calculada para ese archivo.
                String raw=app.getSharedPreferences("pulse2",Context.MODE_PRIVATE).getString(id,"");
                String stamp=ms+"|"+item.optString("stamp")+"|";
                Pulse.Result pulse=raw.startsWith(stamp)?PulseIndex.decode(raw.substring(stamp.length())):null;
                if(pulse!=null && pulse.cue>=0 && pulse.cue<ms){
                    local=new Marks(guard(pulse.cue,ms,track.duration),-1,ms);
                }
            }
            JSONObject custom=sync.files.custom(item);
            LyricSyncStore.Entry saved=custom==null?sync.cached(item):null;
            if(saved!=null && saved.quality==LyricSyncStore.REMOVED)return local;
            String text=custom!=null?custom.optString("text"):saved!=null?saved.body:"";
            int offset=app.getSharedPreferences("lyrics",Context.MODE_PRIVATE).getInt("offset-"+id,0);
            Marks cues=timings(track,text,offset,ms);
            if(cues!=Marks.NONE)return earliest(cues,local);
        }
        // Una sola búsqueda, con el control de red, los límites y la pausa
        // entre peticiones del proveedor que usa el resto de Ondia.
        if(online && !Thread.currentThread().isInterrupted() && sync.canFetch()){
            try{
                String params=LrcLookup.params(track.title,track.artist);
                String raw=fetch.get(LrcHttp.LRCLIB,"search?"+params);
                if(!raw.isEmpty() && !Thread.currentThread().isInterrupted()){
                    Marks cues=pick(track,new JSONArray(raw));
                    if(cues!=Marks.NONE)return earliest(cues,local);
                }
            }catch(Exception unavailable){}
        }
        return local;
    }

    private static Marks earliest(Marks lyrics,Marks sound){
        if(sound.firstMs<0 || lyrics.firstMs>=0 && sound.firstMs>=lyrics.firstMs)return lyrics;
        // Si hay voz detectada, una etiqueta «instrumental» ya no basta.
        return new Marks(sound.firstMs,lyrics.lastMs==0?-1:lyrics.lastMs,lyrics.durationMs);
    }
    private static JSONObject local(UniversalTrack track,Map<String,JSONObject> snapshot){
        if(snapshot==null)return null;
        JSONObject best=null;
        int rank=-1;
        long min=Long.MAX_VALUE,max=0;
        for(JSONObject item:snapshot.values()){
            if(Thread.currentThread().isInterrupted())return null;
            if(item==null || !track.title.equalsIgnoreCase(item.optString("title").trim()) ||
                    !track.artist.equalsIgnoreCase(item.optString("artist").trim()) ||
                    !LyricSyncStore.eligible(item))continue;
            long ms=item.optLong("duration");
            if(!plausible(ms) || track.duration>0 && Math.abs(track.duration-ms)>TOLERANCE)continue;
            int score=!track.album.isEmpty() && track.album.equalsIgnoreCase(item.optString("album"))?1:0;
            if(score<rank)continue;
            if(score>rank){rank=score;best=item;min=Long.MAX_VALUE;max=0;}
            min=Math.min(min,ms);max=Math.max(max,ms);
        }
        return max-min<=TOLERANCE?best:null;
    }

    static Marks pick(UniversalTrack track,JSONArray rows){
        if(rows.length()>40)return Marks.NONE;
        String title=LrcLookup.key(track.title),artist=LrcLookup.key(track.artist);
        if(title.isEmpty() || artist.isEmpty())return Marks.NONE;
        Marks best=Marks.NONE;
        long min=Long.MAX_VALUE,max=0;
        int matches=0;
        for(int i=0;i<rows.length();i++){
            JSONObject row=rows.optJSONObject(i);
            if(row==null || row.isNull("trackName") || row.isNull("artistName"))continue;
            String name=row.optString("trackName"),by=row.optString("artistName");
            if(name.length()>240 || by.length()>240 || !title.equals(LrcLookup.key(name)) ||
                    !artist.equals(LrcLookup.key(by)))continue;
            long ms=Math.round(row.optDouble("duration",-1)*1000);
            if(!plausible(ms) || track.duration>0 && Math.abs(ms-track.duration)>TOLERANCE)continue;
            min=Math.min(min,ms);max=Math.max(max,ms);
            if(max-min>TOLERANCE || ++matches>12)return Marks.NONE;
            String text=row.isNull("syncedLyrics")?"":row.optString("syncedLyrics").trim();
            Marks cues;
            if(row.optBoolean("instrumental") && text.isEmpty() &&
                    (row.isNull("plainLyrics") || row.optString("plainLyrics").trim().isEmpty()))
                cues=new Marks(ms,0,ms);
            else cues=timings(track,text,0,ms);
            if(cues==Marks.NONE)continue;
            if(best==Marks.NONE)best=cues;
            else{
                // Dos ediciones con voces distintas invalidan la previsión.
                if(Math.abs(best.firstMs-cues.firstMs)>2500 || (best.lastMs==0)!=(cues.lastMs==0))
                    return Marks.NONE;
                best=new Marks(Math.min(best.firstMs,cues.firstMs),Math.max(best.lastMs,cues.lastMs),best.durationMs);
            }
        }
        return best;
    }

    private static long guard(long first,long measured,long actual){
        long drift=actual>0?Math.abs(measured-actual):TOLERANCE;
        return Math.max(0,first-GUARD-drift);
    }
    static Marks timings(UniversalTrack track,String text,int offset,long ms){
        if(!plausible(ms) || text==null || text.isEmpty() || text.length()>128*1024)return Marks.NONE;
        LyricCue.Ending ending=new LyricCue.Ending();
        int first=LyricCue.firstMs(text,offset,ms,track.artist,track.title,ending);
        if(first<0 || !ending.reliable(ms))return Marks.NONE;
        long last=ending.lastMs(ms);
        if(last>0){
            last+=track.duration>0?Math.abs(ms-track.duration):TOLERANCE;
            if(last>=ms)last=Math.max(ms,track.duration);
        }
        // Una entrada demasiado lejana puede significar letra incompleta.
        return new Marks(first>Math.min(60000,ms/2)?-1:guard(first,ms,track.duration),last,ms);
    }
}
