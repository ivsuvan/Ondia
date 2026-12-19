package es.ivsu.ondia;

import android.content.Context;
import android.content.SharedPreferences;
import android.os.*;
import java.util.*;
import java.util.concurrent.*;
import org.json.*;
import static es.ivsu.ondia.CollectionStore.put;

/** Índice privado por canción y versión del archivo. Cada cola se calcula sobre
 * una instantánea del índice y no se modifica mientras suena. */
final class PulseIndex {
    interface Listener {void changed(JSONObject state);}
    private final Context app;
    private final Listener listener;
    private final SharedPreferences cache;
    private final ExecutorService worker=Executors.newSingleThreadExecutor();
    private final Handler ui=new Handler(Looper.getMainLooper());
    private final Map<String,String> labels=new HashMap<>();
    private final Map<String,Pulse.Result> measurements=new HashMap<>();
    private int total,done,generation,intros;
    // El servicio publica dos IDs, sin bloquear el hilo de audio ni mover la cola de reproducción.
    private volatile String[] priority=new String[2];
    private Future<?> pending;
    private boolean running;
    PulseIndex(Context app,Listener listener){
        this.app=app;this.listener=listener;cache=app.getSharedPreferences("pulse2",Context.MODE_PRIVATE);
    }
    private static String stamp(JSONObject song){
        return song.optLong("duration")+"|"+song.optString("stamp")+"|";
    }
    void prioritize(String current,String next){priority=new String[]{current,next};}
    float gainDb(String id){Pulse.Result v=measurements.get(id);return v==null?0:v.gain;}
    int introMs(String id){Pulse.Result v=measurements.get(id);return v==null?-1:v.cue;}

    // Mantener la etiqueta antigua disponible hasta terminar el nuevo análisis.
    // Una revisión de la fórmula de nivel o del detector invalida ambas medidas.
    private static final String VERSION="a1|";
    static String encode(Pulse.Result r){
        return VERSION+Math.round(r.gain*10)+"|"+r.cue+"|"+r.label;
    }
    static Pulse.Result decode(String raw){
        if(!raw.startsWith(VERSION))return null;
        int split=raw.indexOf('|',VERSION.length());
        if(split<0)return null;
        int end=raw.indexOf('|',split+1);
        if(end<0)return null;
        try{
            int tenths=Integer.parseInt(raw.substring(VERSION.length(),split));
            int cue=Integer.parseInt(raw.substring(split+1,end));
            String label=raw.substring(end+1);
            if(tenths < -120 || tenths>90 || cue < -1 || cue>TrackLevels.INTRO_SECONDS*1000
                    || !label.isEmpty() && !knownLabel(label))return null;
            return new Pulse.Result(label,tenths/10f,cue);
        }catch(NumberFormatException e){return null;}
    }
    private static boolean knownLabel(String label){
        return "ritmo tranquilo".equals(label) || "medio tiempo".equals(label) || "ritmo intenso".equals(label);
    }
    private void record(String id,Pulse.Result result){
        Pulse.Result old=measurements.put(id,result);
        if(old!=null && old.cue>3500)intros--;
        if(result.cue>3500)intros++;
        if(!result.label.isEmpty())labels.put(id,result.label);
    }
    private void stop(){
        running=false;generation++;
        if(pending!=null)pending.cancel(true);
        pending=null;
    }
    void close(){stop();worker.shutdownNow();ui.removeCallbacksAndMessages(null);}
    static boolean retrySlow(String label,long elapsed,boolean first){
        return first && label.isEmpty() && elapsed>=4000L;
    }
    JSONObject state(){
        JSONObject s=new JSONObject();put(s,"total",total);put(s,"done",done);
        put(s,"running",running);put(s,"ready",labels.size());
        put(s,"leveled",measurements.size());put(s,"intros",intros);return s;
    }
    void scan(Map<String,JSONObject> tracks,boolean enable,boolean force){
        stop();
        total=done=intros=0;labels.clear();measurements.clear();
        final int request=generation;
        LinkedHashMap<String,JSONObject> todo=new LinkedHashMap<>();
        SharedPreferences.Editor cleanup=cache.edit();
        Map<String,?> savedValues=cache.getAll();
        for(String key:savedValues.keySet())if(!tracks.containsKey(key))cleanup.remove(key);
        for(JSONObject track:tracks.values()){
            if(!"local".equals(track.optString("src")))continue;
            String id=track.optString("id"),version=stamp(track);
            Object value=savedValues.get(id);
            total++;
            if(value instanceof String && ((String)value).startsWith(version)){
                String stored=((String)value).substring(version.length());
                Pulse.Result r=decode(stored);
                if(r!=null){
                    record(id,r);
                    if(!force){done++;continue;}
                }else if(knownLabel(stored))labels.put(id,stored);
            }else if(value!=null)cleanup.remove(id);
            todo.put(id,track);
        }
        cleanup.apply();
        running=enable&&!todo.isEmpty();
        listener.changed(state());
        if(!running)return;
        pending=worker.submit(()->{
            android.os.Process.setThreadPriority(android.os.Process.THREAD_PRIORITY_BACKGROUND);
            LinkedHashMap<String,Pulse.Result> batch=new LinkedHashMap<>();
            LinkedHashMap<String,JSONObject> slow=new LinkedHashMap<>();
            long last=0L;
            final int count=todo.size();
            int n=0;
            while(!todo.isEmpty() || !slow.isEmpty()){
                if(Thread.currentThread().isInterrupted())return;
                boolean first=!todo.isEmpty();
                LinkedHashMap<String,JSONObject> waiting=first?todo:slow;
                String[] urgent=priority;
                String id=nextId(waiting,urgent[0],urgent[1]);
                JSONObject track=waiting.remove(id);
                long started=SystemClock.elapsedRealtime();
                Pulse.Result measured=Pulse.measure(app,track);
                if(Thread.currentThread().isInterrupted())return;
                if(measured==null && retrySlow("",SystemClock.elapsedRealtime()-started,first)){
                    slow.put(id,track);
                    continue;
                }
                batch.put(id,measured);
                n++;
                long time=SystemClock.elapsedRealtime();
                if(time-last<1400 && batch.size()<32 && n<count
                        && !id.equals(urgent[0]) && !id.equals(urgent[1]))continue;
                Map<String,Pulse.Result> chunk=new LinkedHashMap<>(batch);
                batch.clear();last=time;
                boolean end=n==count;
                ui.post(()->{
                    if(request!=generation)return;
                    SharedPreferences.Editor edit=cache.edit();
                    for(Map.Entry<String,Pulse.Result> pair:chunk.entrySet()){
                        String key=pair.getKey();
                        Pulse.Result result=pair.getValue();
                        if(result!=null && tracks.get(key)!=null){
                            record(key,result);
                            edit.putString(key,stamp(tracks.get(key))+encode(result));
                        }
                    }
                    edit.apply();done+=chunk.size();
                    if(end)running=false;
                    listener.changed(state());
                });
            }
        });
    }
    static String nextId(LinkedHashMap<String,?> waiting,String current,String next){
        if(current!=null && waiting.containsKey(current))return current;
        if(next!=null && waiting.containsKey(next))return next;
        return waiting.keySet().iterator().next();
    }
    String label(String id){
        if("d1".equals(id))return "ritmo tranquilo";
        if("d2".equals(id))return "medio tiempo";
        if("d3".equals(id))return "ritmo intenso";
        return labels.get(id);
    }
    Map<String,String> snapshot(){
        Map<String,String> m=new HashMap<>(labels);
        m.put("d1","ritmo tranquilo");m.put("d2","medio tiempo");m.put("d3","ritmo intenso");return m;
    }
    static Map<String,JSONObject> enrich(Map<String,JSONObject> songs,Map<String,String> pulses){
        Map<String,JSONObject> data=new LinkedHashMap<>(songs);
        for(Map.Entry<String,String> tag:pulses.entrySet()){
            JSONObject song=songs.get(tag.getKey());if(song==null)continue;
            JSONObject copy=new JSONObject();
            for(String key:new String[]{"id","artist","title","album","genre","trackNumber","duration","src"})
                put(copy,key,song.opt(key));
            put(copy,"pulse",tag.getValue());data.put(tag.getKey(),copy);
        }
        return data;
    }
}
