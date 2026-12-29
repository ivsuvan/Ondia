package es.ivsu.ondia;

import android.content.Context;
import android.media.MediaDataSource;
import android.media.MediaExtractor;
import android.os.Handler;
import android.os.Process;
import java.util.concurrent.*;
import java.util.function.Consumer;
import org.json.JSONArray;
import org.json.JSONObject;

/** Solo archivos locales o ya en caché, con un extractor independiente del reproductor. */
final class DialAnalysis {
    private final Handler ui;
    private final ScheduledExecutorService worker=Executors.newSingleThreadScheduledExecutor();
    private Future<?> job;
    private volatile int generation;
    private JSONObject pending;

    DialAnalysis(Handler ui){this.ui=ui;}

    void cancel(){
        generation++;
        pending=null;
        if(job!=null)job.cancel(true);
        job=null;
    }
    void close(){cancel();worker.shutdownNow();}

    void prepare(Context app,JSONObject song,int duration,StreamCache cache,
                 SubsonicClient server,String address,String token,Consumer<JSONObject> update){
        if(pending==song||worker.isShutdown())return;
        cancel();
        if(song==null || duration<1000 || duration>600000)return;
        final int request=generation;
        pending=song;
        // Deja que arranque el audio y evita abrir archivos al saltar varias pistas.
        job=worker.schedule(()->{
            if(request!=generation)return;
            JSONObject result=new JSONObject();
            try{
                Process.setThreadPriority(Process.THREAD_PRIORITY_BACKGROUND);
                MediaExtractor ex=new MediaExtractor();
                MediaDataSource source=null;
                try{
                    source=LocalPcm.open(ex,app,song,null,cache,server,address,token);
                    int[] bins=VinylPcm.measure(ex,duration,()->generation!=request);
                    if(bins!=null)result.put("id",song.getString("id")).put("bins",new JSONArray(bins));
                }finally{
                    try{ex.release();}catch(RuntimeException ignored){}
                    if(source!=null)source.close();
                }
            }catch(Exception|LinkageError unavailable){
                // Sin datos completos se mantiene la regla temporal interactiva.
            }
            if(request!=generation)return;
            ui.post(()->{
                if(request!=generation)return;
                pending=null;
                if(result.has("bins"))update.accept(result);
            });
        },750,TimeUnit.MILLISECONDS);
    }
}
