package es.ivsu.ondia;

import android.content.Context;
import android.media.MediaDataSource;
import android.media.MediaExtractor;
import android.media.MediaFormat;
import android.os.Handler;
import android.os.Process;
import android.os.SystemClock;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;
import org.json.JSONArray;
import org.json.JSONObject;

/** Lee archivos locales o bytes que la sesión ya tiene. Nunca abre el origen
 * de red ni captura audio del dispositivo. El WebView recibe solo niveles. */
final class AmpSpectrum {
    private final ExecutorService worker=Executors.newSingleThreadExecutor();
    private final Handler ui;
    private volatile int generation;
    private JSONObject track;
    private int from,until,requestMs,kbps,hz,channels;
    private long retryAt;
    private boolean pending;

    AmpSpectrum(Handler handler){ui=handler;}

    void clear(){
        if(track==null)return;
        generation++;
        pending=false;track=null;from=until=kbps=hz=channels=0;retryAt=0;
    }
    void close(){clear();worker.shutdownNow();}
    void describe(JSONObject current,JSONObject state){
        if(track!=current || track==null)return;
        CollectionStore.put(state,"ampKbps",kbps);
        CollectionStore.put(state,"ampHz",hz);
        CollectionStore.put(state,"ampChannels",channels);
    }

    void prepare(Context app,JSONObject song,int ms,int duration,MediaDataSource stream,StreamCache cache,
                 SubsonicClient server,String address,String token,Consumer<JSONObject> update){
        if(track!=song)clear();
        if(song==null || worker.isShutdown())return;
        if(ms>=from && ms<until && (ms+1400<until || duration>0 && until>=duration-300))return;
        if(pending && ms>=requestMs-500 && ms<requestMs+10000)return;
        if(SystemClock.elapsedRealtime()<retryAt && Math.abs(requestMs-ms)<6000)return;
        final int request=++generation;
        pending=true;track=song;requestMs=ms;
        worker.execute(()->{
            if(request!=generation)return;
            BooleanSupplier cancel=()->generation!=request || Thread.currentThread().isInterrupted();
            JSONObject data=new JSONObject();
            try{
                Process.setThreadPriority(Process.THREAD_PRIORITY_BACKGROUND);
                read(app,song,ms,stream,cache,server,address,token,cancel,data);
            }catch(Exception|LinkageError unavailable){
                // Conservar la ficha del contenedor si aún no hay suficientes bytes para una FFT.
            }
            if(cancel.getAsBoolean())return;
            ui.post(()->{
                if(request!=generation)return;
                pending=false;
                int count=data.has("bars")?data.optJSONArray("bars").length():0;
                if(count>0){from=data.optInt("startMs");until=from+count*AmpFft.STEP;}
                retryAt=count==0||until<ms+2000?SystemClock.elapsedRealtime()+4200:0;
                if(!data.has("ampHz"))return;
                kbps=data.optInt("ampKbps");hz=data.optInt("ampHz");channels=data.optInt("ampChannels");
                update.accept(data);
            });
        });
    }

    private static void read(Context app,JSONObject song,int ms,MediaDataSource stream,StreamCache cache,
                             SubsonicClient server,String address,String token,BooleanSupplier cancel,
                             JSONObject data)throws Exception{
        MediaExtractor extractor=new MediaExtractor();
        MediaDataSource source=null;
        VinylPcm pcm;
        String id=song.getString("id");
        try{
            source=LocalPcm.open(extractor,app,song,stream,cache,server,address,token);
            if(cancel.getAsBoolean())return;
            for(int i=0;i<extractor.getTrackCount();i++){
                MediaFormat format=extractor.getTrackFormat(i);
                String mime=format.getString(MediaFormat.KEY_MIME);
                if(mime==null || !mime.startsWith("audio/"))continue;
                data.put("id",id).put("stepMs",AmpFft.STEP).put("startMs",ms).put("bars",new JSONArray());
                data.put("ampKbps",Math.round(number(format,MediaFormat.KEY_BIT_RATE)/1000f));
                data.put("ampHz",number(format,MediaFormat.KEY_SAMPLE_RATE));
                data.put("ampChannels",number(format,MediaFormat.KEY_CHANNEL_COUNT));
                break;
            }
            pcm=VinylPcm.ahead(extractor,ms,cancel);
        }finally{
            try{extractor.release();}catch(RuntimeException ignored){}
            if(source!=null)try{source.close();}catch(Exception ignored){}
        }
        if(cancel.getAsBoolean())return;
        data.put("startMs",pcm.startMs).put("bars",AmpFft.frames(pcm.samples,pcm.sampleRate,cancel));
    }

    private static int number(MediaFormat format,String key){
        try{return format.containsKey(key)?Math.max(0,format.getInteger(key)):0;}
        catch(RuntimeException missing){return 0;}
    }
}
