package es.ivsu.ondia;

import android.content.Context;
import android.media.MediaDataSource;
import android.media.MediaExtractor;
import android.os.Handler;
import android.os.Process;
import android.os.SystemClock;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Future;
import org.json.JSONObject;

/** Ventana de salida independiente de la detección de BPM. Como máximo una
 * lectura en vuelo. Un stream incompleto puede reintentarse al recibir su cola. */
final class TailReader {
    private JSONObject track;
    private volatile int generation;
    private int duration,quiet,attempts;
    private Future<?> task;
    private long retryAt;
    private boolean done;

    void clear(){
        generation++;
        if(task!=null)task.cancel(true);
        task=null;track=null;done=false;attempts=quiet=0;retryAt=0;
    }
    int check(ExecutorService io,Handler ui,Context app,JSONObject song,int length,MediaDataSource stream,
              StreamCache cache,SubsonicClient server,String address,String token){
        if(track!=song || duration!=length){clear();track=song;duration=length;}
        if(task!=null||done||SystemClock.elapsedRealtime()<retryAt||io.isShutdown())return quiet;
        int request=++generation;
        attempts++;
        task=io.submit(()->{
            Process.setThreadPriority(Process.THREAD_PRIORITY_BACKGROUND);
            int measured=-1;
            try{
                VinylPcm pcm=read(app,song,length,stream,cache,server,address,token,request);
                if(generation!=request)return;
                long end=pcm.startMs+pcm.samples.length*1000L/pcm.sampleRate;
                if(Math.abs(end-length)<=180)
                    measured=OutroFade.silence(pcm.samples,pcm.sampleRate,pcm.startMs,length);
            }catch(Exception|LinkageError unavailable){/* Se mantiene el fundido junto al final conocido. */}
            final int result=measured;
            ui.post(()->{
                if(request!=generation)return;
                task=null;
                done=result>=0 || attempts>=8;
                quiet=Math.max(0,result);
                retryAt=SystemClock.elapsedRealtime()+2900;
            });
        });
        return quiet;
    }
    private VinylPcm read(Context app,JSONObject song,int length,MediaDataSource stream,StreamCache cache,
                          SubsonicClient server,String address,String token,int request)throws Exception{
        MediaExtractor extractor=new MediaExtractor();
        MediaDataSource source=null;
        try{
            source=LocalPcm.open(extractor,app,song,stream,cache,server,address,token);
            return VinylPcm.tail(extractor,length,()->generation!=request);
        }finally{
            try{extractor.release();}catch(RuntimeException ignored){}
            if(source!=null)try{source.close();}catch(Exception ignored){}
        }
    }
}
