package es.ivsu.ondia;

import android.content.Context;
import android.content.SharedPreferences;
import android.content.res.AssetFileDescriptor;
import android.media.MediaDataSource;
import android.media.MediaExtractor;
import android.media.MediaFormat;
import android.net.Uri;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import java.io.IOException;
import java.net.HttpURLConnection;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.function.Consumer;
import org.json.JSONObject;

/**
 * La mezcla mide por separado la cabecera y el final de las pistas en memoria.
 * A petición del usuario se mide también el cuerpo del tema en segundo plano.
 * Sólo persisten la cifra de BPM, la huella de versión y los ajustes manuales.
 */
final class BeatIndex {
    static final class Grid {
        final double bpm,phaseMs,confidence,detectedBpm,scale,halfPhaseMs;
        Grid(double bpm,double phaseMs){this(bpm,phaseMs,1);}
        Grid(double bpm,double phaseMs,double confidence){
            this(bpm,phaseMs,confidence,phaseMs);
        }
        Grid(double bpm,double phaseMs,double confidence,double halfPhaseMs){
            this.bpm=detectedBpm=bpm;this.phaseMs=phaseMs;this.confidence=confidence;
            this.halfPhaseMs=halfPhaseMs;scale=1;
        }
        private Grid(Grid initial,double factor){
            detectedBpm=initial.bpm;scale=factor;confidence=initial.confidence;
            bpm=detectedBpm*factor;
            halfPhaseMs=initial.halfPhaseMs;
            phaseMs=(factor<1?halfPhaseMs:initial.phaseMs)%periodMs();
        }
        // El principio y el final se miden por separado. Una entrada con el
        // pulso ya elegido no debe dividirse otra vez al pasar a primer plano.
        Grid prefer(double target,double choice){
            if((choice!=.5&&choice!=2)||!(target>=35&&target<=300))return this;
            for(double f:new double[]{1,.5,2}){
                if(Math.abs(bpm*f/target-1)<=.10 && bpm*f>=35 && bpm*f<=300)
                    return new Grid(this,f);
            }
            return this;
        }
        double periodMs(){return 60000.0/bpm;}
    }

    private static final long RETRY_MS=90000;
    private static final class Entry {
        final Grid grid;
        final long at=SystemClock.elapsedRealtime();
        final boolean rangeMiss;
        Entry(Grid grid,boolean rangeMiss){this.grid=grid;this.rangeMiss=rangeMiss;}
    }
    private final Map<String,Entry> cache=new LinkedHashMap<String,Entry>(64,.75f,true){
        @Override protected boolean removeEldestEntry(Map.Entry<String,BeatIndex.Entry> eldest){return size()>192;}
    };
    private final Context app;
    private final SharedPreferences choices,measurements;
    private final StreamCache streams;
    private final Runnable change;
    private final Handler ui=new Handler(Looper.getMainLooper());
    private final ExecutorService worker=Executors.newSingleThreadExecutor();
    private Work active;
    private Future<?> future;
    private final ExecutorService scanner=Executors.newSingleThreadExecutor();
    private Work request;
    private Future<?> scan;
    private boolean closed;

    BeatIndex(Context context,Runnable onChange,StreamCache streams){
        this.streams=streams;
        app=context.getApplicationContext();change=onChange;
        choices=app.getSharedPreferences("tempo-choices",Context.MODE_PRIVATE);
        measurements=app.getSharedPreferences("tempo-detector-v1",Context.MODE_PRIVATE);
    }

    private static String key(JSONObject song,boolean tail){
        return (tail?"T":"H")+"|"+song.optString("src")+"|"+song.optString("id")+"|"+
                song.optString("stamp")+"|"+song.optLong("duration")+"|"+song.optString("uri");
    }
    private static String identity(JSONObject song){
        return song.optString("src")+"|"+song.optString("id")+"|"+song.optString("stamp")+"|"+song.optLong("duration");
    }
    private static String fingerprint(JSONObject song){
        return identity(song)+"|"+song.optLong("size")+"|"+song.optLong("audioBytes")+"|"+
                song.optLong("modified")+"|"+song.optLong("revision");
    }
    private Grid body(JSONObject song){
        if(song==null)return null;
        float bpm=measurements.getFloat(fingerprint(song),0);
        // Fase desconocida. Este dato sólo se usa para la cola y la consulta de BPM.
        return bpm>=55 && bpm<=196?new Grid(bpm,0):null;
    }
    double tempo(JSONObject song){
        Grid g=adjusted(song,body(song));
        if(g==null)g=grid(song,false);
        if(g==null)g=grid(song,true);
        return g==null?0:g.bpm;
    }
    boolean hasChoice(JSONObject song){return song!=null && choices.contains(identity(song));}
    boolean choose(JSONObject song,boolean tail,double scale){
        return setChoice(song,measured(song,tail),scale);
    }
    private boolean setChoice(JSONObject song,Grid g,double scale){
        if(song==null || (scale!=1 && scale!=.5 && scale!=2))return false;
        String id=identity(song);
        if(scale==1){choices.edit().remove(id).apply();return true;}
        if(g==null || g.bpm*scale<35 || g.bpm*scale>300)return false;
        // La referencia original y el botón se conservan fuera del catálogo.
        JSONObject value=new JSONObject();
        CollectionStore.put(value,"scale",scale);CollectionStore.put(value,"target",g.bpm*scale);
        choices.edit().putString(id,value.toString()).apply();
        return true;
    }
    Grid grid(JSONObject song,boolean tail){
        return adjusted(song,measured(song,tail));
    }
    private Grid adjusted(JSONObject song,Grid raw){
        if(raw==null)return null;
        String stored=choices.getString(identity(song),null);
        if(stored==null)return raw;
        JSONObject choice=CollectionStore.parse(stored);
        return raw.prefer(choice.optDouble("target"),choice.optDouble("scale"));
    }
    private Grid measured(JSONObject song,boolean tail){
        if(song==null)return null;
        Entry result=cache.get(key(song,tail));
        return result==null?null:result.grid;
    }

    private boolean needed(JSONObject song,boolean tail,SubsonicClient sub,String base,String token){
        if(song==null)return false;
        Entry item=cache.get(key(song,tail));
        // Un servidor sin peticiones por rango puede entregar el archivo entero.
        // Reintentar una sola vez al tener sus bytes, sin esperar los 90 segundos.
        return item==null || item.grid==null && (SystemClock.elapsedRealtime()-item.at>RETRY_MS ||
                item.rangeMiss && streams.contains(song,sub,base,token));
    }

    void prime(JSONObject current,JSONObject next,SubsonicClient sub,String address,String token){
        if(closed)return;
        if(active!=null && active.out==current && active.in==next && active.server==sub)return;
        clear();
        boolean needOut=needed(current,true,sub,address,token),needIn=needed(next,false,sub,address,token);
        if(!needOut && !needIn)return;
        active=new Work(current,next,sub,address,token,needOut,needIn);
        // No abrir descriptores ni conexiones por cada toque de «Siguiente».
        ui.postDelayed(active,750);
    }

    void clear(){
        Work old=active;
        if(old==null)return;
        active=null;
        ui.removeCallbacks(old);
        old.stopped=true;
        if(future!=null){future.cancel(true);future=null;}
        NextTrack.closeStream(old.source);
    }

    static JSONObject tempoError(String id,String error){
        return result(id,null,false,false,error);
    }
    private static JSONObject result(String id,Grid g,boolean manual,boolean cached,String error){
        JSONObject data=new JSONObject();
        CollectionStore.put(data,"id",id);
        CollectionStore.put(data,"bpm",g==null?0:Math.round(g.bpm*10)/10.0);
        CollectionStore.put(data,"detectedBpm",g==null?0:Math.round(g.detectedBpm*10)/10.0);
        CollectionStore.put(data,"manual",manual);
        CollectionStore.put(data,"beatManual",manual);
        CollectionStore.put(data,"beatScale",g==null?1:g.scale);
        CollectionStore.put(data,"cached",cached);
        if(error!=null)CollectionStore.put(data,"error",error);
        return data;
    }
    private JSONObject response(JSONObject song,Grid g,boolean cached){
        return result(song.optString("id"),adjusted(song,g),hasChoice(song),cached,null);
    }
    JSONObject tempoChoice(JSONObject song,double scale){
        Grid raw=body(song);
        if(raw==null || !setChoice(song,raw,scale))
            return tempoError(song.optString("id"),"No se pudo ajustar el pulso. Vuelve a medir la canción.");
        return response(song,raw,true);
    }
    // El análisis a petición tiene su propio lector y ciclo de vida. Un salto
    // de pista reinicia las mediciones de mezcla sin cancelar esta consulta.
    void measure(JSONObject song,SubsonicClient server,String base,String token,boolean force,
                 Consumer<JSONObject> reply){
        if(closed)return;
        cancelScan();
        Grid saved=force?null:body(song);
        if(saved!=null){reply.accept(response(song,saved,true));return;}
        String id=song.optString("id"),key=fingerprint(song);
        Work job=request=new Work(song,null,server,base,token,false,false);
        ui.postAtTime(()->{
            if(request!=job)return;
            cancelScan();
            reply.accept(tempoError(id,"Se agotó el tiempo de análisis. Vuelve a intentarlo."));
        },job,SystemClock.uptimeMillis()+21000);
        scan=scanner.submit(()->{
            android.os.Process.setThreadPriority(android.os.Process.THREAD_PRIORITY_BACKGROUND);
            Grid found=null;
            boolean failed=false;
            try{found=job.read(song,false,true);}
            catch(Exception|LinkageError unavailable){failed=true;}
            if(job.stopped)return;
            final Grid measurement=found;
            final boolean unavailable=failed;
            ui.post(()->{
                if(request!=job||closed)return;
                request=null;scan=null;
                ui.removeCallbacksAndMessages(job);
                if(measurement==null){
                    String error=job.range?"No se pudo medir el ritmo en streaming. Prueba con la canción en caché.":
                            unavailable?"No se pudo leer el audio de la canción.":"No se detectó un pulso estable.";
                    reply.accept(tempoError(id,error));
                }else{
                    measurements.edit().putFloat(key,(float)measurement.bpm).apply();
                    reply.accept(response(song,measurement,false));
                }
            });
        });
    }
    private void cancelScan(){
        Work old=request;
        if(old==null)return;
        request=null;
        ui.removeCallbacksAndMessages(old);
        old.stopped=true;
        if(scan!=null){scan.cancel(true);scan=null;}
        NextTrack.closeStream(old.source);
    }
    void close(){
        closed=true;clear();cancelScan();scanner.shutdownNow();worker.shutdownNow();cache.clear();
    }

    private final class Work implements Runnable {
        final JSONObject out,in;
        final String base,token;
        final SubsonicClient server;
        final boolean needOut,needIn;
        volatile MediaDataSource source;
        boolean range;
        volatile boolean stopped;
        Work(JSONObject out,JSONObject in,SubsonicClient server,String base,String token,
             boolean needOut,boolean needIn){
            this.out=out;this.in=in;this.server=server;this.base=base;this.token=token;
            this.needOut=needOut;this.needIn=needIn;
        }
        @Override public void run(){
            if(stopped||closed||active!=this)return;
            future=worker.submit(()->{
                android.os.Process.setThreadPriority(android.os.Process.THREAD_PRIORITY_BACKGROUND);
                if(needOut)analyse(out,true);
                if(needIn&&!stopped)analyse(in,false);
                ui.post(()->{
                    if(active!=this||closed)return;
                    active=null;future=null;
                    // Una descarga puede haber terminado mientras medíamos.
                    prime(out,in,server,base,token);
                });
            });
        }
        void analyse(JSONObject song,boolean tail){
            if(stopped)return;
            Grid result=null;range=false;
            try{result=read(song,tail,false);}
            catch(Exception|LinkageError unavailable){/* El fundido ordinario sigue disponible. */}
            if(stopped)return;
            final Grid measurement=result;
            final boolean rangeMiss=range&&result==null;
            ui.post(()->{
                if(active!=this||closed)return;
                cache.put(key(song,tail),new Entry(measurement,rangeMiss));
                change.run();
            });
        }

        Grid read(JSONObject song,boolean tail,boolean whole)throws Exception{
            String src=song.optString("src"),id=song.optString("id");
            long deadline=System.nanoTime()+(whole?20000000000L:12000000000L);
            MediaExtractor extractor=new MediaExtractor();
            try{
                if("demo".equals(src)||"local".equals(src)){
                    boolean demo="demo".equals(src);
                    Uri uri=Uri.parse(song.optString("uri"));
                    boolean saved="file".equals(uri.getScheme())&&song.has("tripAudio");
                    if(demo?!id.matches("d[123]"):!saved&&!"content".equals(uri.getScheme()))return null;
                    try(AssetFileDescriptor fd=demo?app.getAssets().openFd("demo/"+id.substring(1)+".mp3"):
                            app.getContentResolver().openAssetFileDescriptor(uri,"r")){
                        if(fd==null || stopped)return null;
                        if(fd.getDeclaredLength()>=0)
                            extractor.setDataSource(fd.getFileDescriptor(),fd.getStartOffset(),fd.getDeclaredLength());
                        else if(fd.getStartOffset()==0)extractor.setDataSource(fd.getFileDescriptor());
                        else return null;
                    }
                }else{
                    MediaDataSource remote=streams.cached(song,server,base,token);
                    if(remote==null){
                        range=true;
                        remote=new Source(TripFiles.source(song,base,token,server),deadline,whole);
                    }
                    source=remote;
                    if(stopped)return null;
                    extractor.setDataSource(remote);
                }
                for(int i=0;i<extractor.getTrackCount()&&!stopped;i++){
                    MediaFormat format=extractor.getTrackFormat(i);
                    String type=format.getString(MediaFormat.KEY_MIME);
                    if(type==null||!type.startsWith("audio/"))continue;
                    extractor.selectTrack(i);
                    long length=format.containsKey(MediaFormat.KEY_DURATION)?format.getLong(MediaFormat.KEY_DURATION):0;
                    if(length<=0)length=song.optLong("duration")*1000L;
                    if(tail && length<6000000L)return null;
                    if(stopped)return null;
                    if(whole){
                        long[] starts=BeatDetector.windows(length);
                        Grid[] windows=new Grid[starts.length];
                        for(int j=0;j<starts.length;j++){
                            if(stopped || Thread.currentThread().isInterrupted() || System.nanoTime()-deadline>=0)break;
                            windows[j]=Pulse.beats(extractor,format,type,starts[j],deadline);
                        }
                        double tempo=BeatDetector.consensus(windows);
                        return tempo>0?new Grid(tempo,0):null;
                    }
                    return Pulse.beats(extractor,format,type,tail?Math.max(0,length-18000000L):0,deadline);
                }
                return null;
            }finally{
                try{extractor.release();}
                finally{NextTrack.closeStream(source);source=null;}
            }
        }
    }

    /** El lector no comparte el flujo que escucha el usuario. Pide solo los tramos
     * que toca analizar y abandona si el servidor no permite saltos por rango. */
    private static final class Source extends MediaDataSource {
        private final SubsonicReader reader;
        private final long until;
        Source(SubsonicReader.Source origin,long deadline,boolean whole){
            until=deadline;
            reader=new SubsonicReader(new SubsonicReader.Source(){
                @Override public HttpURLConnection open()throws IOException{
                    if(expired())throw new IOException();
                    HttpURLConnection c=origin.open();
                    c.setConnectTimeout(4000);c.setReadTimeout(4500);
                    return c;
                }
                @Override public void send(HttpURLConnection connection)throws IOException{
                    origin.send(connection);
                    if(connection.getResponseCode()!=206)throw new java.net.ProtocolException();
                }
            },null,(whole?4608:1536)*1024L);
        }
        private boolean expired(){return System.nanoTime()-until>=0 || Thread.currentThread().isInterrupted();}
        @Override public long getSize()throws IOException{return expired()?-1:reader.size();}
        @Override public int readAt(long pos,byte[] buffer,int offset,int size)throws IOException{
            return expired()?-1:reader.readAt(pos,buffer,offset,size);
        }
        @Override public void close(){reader.close();}
    }
}
