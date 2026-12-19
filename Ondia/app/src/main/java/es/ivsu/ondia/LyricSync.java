package es.ivsu.ondia;

import android.app.job.JobInfo;
import android.app.job.JobScheduler;
import android.content.ComponentName;
import android.content.Context;
import android.content.SharedPreferences;
import android.net.ConnectivityManager;
import android.net.Network;
import android.net.NetworkCapabilities;
import android.net.NetworkRequest;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;

import org.json.JSONObject;
import java.io.IOException;
import java.util.List;
import java.util.Map;
import java.util.concurrent.*;
import static es.ivsu.ondia.CollectionStore.put;
import static es.ivsu.ondia.LyricSyncStore.*;

/**
 * Una cola por proceso. El servicio musical y JobScheduler pueden coincidir,
 * pero nunca crean dos recorridos de la misma biblioteca. El actor solo ordena
 * el trabajo y escribe la base. La red y las etiquetas tienen su propio hilo.
 */
final class LyricSync {
    interface Observer {
        void progress(JSONObject state);
        void updated(JSONObject data);
    }
    private static final int JOB=0x4c5243;
    private static LyricSync instance;
    static synchronized LyricSync shared(Context c){
        if(instance==null)instance=new LyricSync(c.getApplicationContext());
        return instance;
    }
    private final Context app;
    final Lyrics files;
    private final LyricSyncStore db;
    private final ConnectivityManager network;
    private final SharedPreferences preferences;
    private final Handler ui=new Handler(Looper.getMainLooper());
    private final ScheduledThreadPoolExecutor actor=new ScheduledThreadPoolExecutor(1,
        r->new Thread(r,"ondia-cola-letras"));
    private final ExecutorService worker=Executors.newSingleThreadExecutor(
        r->new Thread(r,"ondia-buscar-letra"));
    private final ConnectivityManager.NetworkCallback changes=new ConnectivityManager.NetworkCallback(){
        @Override public void onAvailable(Network n){networkChanged();}
        @Override public void onCapabilitiesChanged(Network n,NetworkCapabilities caps){networkChanged();}
        @Override public void onLost(Network n){networkChanged();}
    };
    private volatile Observer observer;
    // Pausa de reproducción sin red. No cambia las preferencias de descarga
    // ni sustituye el catálogo habitual en la base de datos.
    private volatile Observer suspended;
    private volatile String mode;
    private volatile JSONObject published;
    private volatile String[] first={};
    private String address="",token="";
    private boolean watching,attached;
    private Runnable job;
    private int jobSteps,consecutiveErrors;
    private long jobEnd,notBefore,lastReport;
    private ScheduledFuture<?> timer;
    private Work current;
    private String lastNetwork="";
    private long periodic=-1;
    private String periodicMode="";

    private LyricSync(Context c){
        app=c;
        files=new Lyrics(c);
        db=new LyricSyncStore(c);
        actor.setRemoveOnCancelPolicy(true);
        network=(ConnectivityManager)c.getSystemService(Context.CONNECTIVITY_SERVICE);
        preferences=c.getSharedPreferences("lyrics-sync",Context.MODE_PRIVATE);
        mode=mode(preferences.getString("mode","all"));
        published=snapshot("off".equals(mode)?"off":"idle",null);
    }

    static String mode(String value){return "off".equals(value)||"wifi".equals(value)?value:"all";}
    JSONObject state(){return published;}
    boolean enabled(){return !"off".equals(mode);}
    private JSONObject snapshot(String active,Work work){
        JSONObject info=new JSONObject();
        put(info,"mode",mode);put(info,"active",active);put(info,"running",work!=null);
        put(info,"current",work==null?"":work.e.track.optString("title"));
        put(info,"id",work==null?"":work.e.id);
        for(String k:new String[]{"total","ready","timed","waiting","missing","retryable"})
            put(info,k,published==null?0:published.optInt(k));
        return info;
    }
    private boolean isPriority(String id){
        for(String candidate:first)if(id.equals(candidate))return true;
        return false;
    }
    private void publish(String active,Work work,boolean count){
        long now=SystemClock.elapsedRealtime();
        if(!count && work!=null && !work.online && now-lastReport<250 &&
                "working".equals(published.optString("active")) && !published.optString("id").isEmpty() &&
                !isPriority(work.e.id))return;
        JSONObject info=snapshot(active,work);
        if(count || now-lastReport>=500){
            try{db.report(info);}catch(RuntimeException ignored){}
            lastReport=now;
        }
        published=info;
        Observer target=observer;
        if(target!=null)ui.post(()->{if(observer==target)target.progress(info);});
    }
    private void enqueue(Runnable run){
        actor.execute(()->{
            try{run.run();}
            catch(RuntimeException storage){recover();}
        });
    }
    private void recover(){
        if(current!=null)current.cancel();
        current=null;
        completeJob();
        publish(enabled()?"waiting":"off",null,false);
        if(enabled()){
            schedule(30*MINUTE);
            if(attached)later(MINUTE);
        }
    }

    void attach(Observer who){
        suspended=null;
        observer=who;
        enqueue(()->{
            if(observer!=who)return;
            attached=true;
            watch();
            publish(enabled()?"idle":"off",null,true);
            // library() esperará a que RadioService termine de leer su catálogo.
        });
    }
    void detach(Observer who){
        if(observer!=who)return;
        suspended=null;
        observer=null;
        enqueue(()->{
            if(observer!=null)return;
            attached=false;
            watch();
            pump();
        });
    }
    void offline(Observer who,boolean pause){
        if(observer!=who)return;
        suspended=pause?who:null;
        enqueue(()->{
            if(observer!=who)return;
            if(suspended!=null && current!=null)current.cancel();
            watch();pump();
        });
    }
    void library(Map<String,JSONObject> tracks,String server,String code){
        enqueue(()->{
            address=server;token=code;
            db.reconcile(tracks);
            if(current!=null){
                JSONObject updated=tracks.get(current.e.id);
                if(updated==null || !meta(updated).equals(current.e.meta))current.cancel();
            }
            publish(enabled()?"idle":"off",current,true);
            pump();
        });
    }
    void priority(String[] ids){
        first=ids;
        enqueue(()->{if(current==null)pump();});
    }
    void configure(JSONObject command){
        final String next=command.has("mode")?mode(command.optString("mode")):mode;
        final boolean force=command.optBoolean("force");
        mode=next;
        preferences.edit().putString("mode",next).apply();
        enqueue(()->{
            if(!next.equals(mode))return;
            if(force && enabled()){
                consecutiveErrors=0;
                db.retry();
            }
            watch();
            if(current!=null && !canFetch())current.cancel();
            pump();
        });
    }
    void explicit(JSONObject track,JSONObject answer){
        enqueue(()->{
            if(current!=null && current.e.id.equals(track.optString("id")))current.cancel();
            db.explicit(track,answer);
            publish(enabled()?"idle":"off",current,true);
            pump();
        });
    }
    // El panel de letras llama desde su propio hilo. Un fallo de caché no impide
    // abrir archivos importados, letras de la carpeta o etiquetas de la canción.
    LyricSyncStore.Entry cached(JSONObject track){
        try{return db.read(track);}catch(RuntimeException unavailable){return null;}
    }
    void start(Runnable finish){
        enqueue(()->{
            if(job!=null)completeJob();
            job=finish;jobSteps=0;jobEnd=SystemClock.elapsedRealtime()+6*MINUTE;
            if(!attached){
                SharedPreferences pair=app.getSharedPreferences("radio",Context.MODE_PRIVATE);
                address=pair.getString("url","");token=pair.getString("pair","");
            }
            watch();pump();
        });
    }
    void stop(Runnable finish){
        enqueue(()->{
            if(finish!=job)return;
            job=null;watch();pump();
        });
    }
    private void completeJob(){
        if(job==null)return;
        Runnable finish=job;job=null;
        ui.post(finish);watch();
    }

    private String connection(){
        if(!enabled())return "off";
        if(suspended!=null)return "offline";
        try{
            Network n=network.getActiveNetwork();
            NetworkCapabilities c=n==null?null:network.getNetworkCapabilities(n);
            if(c==null || !c.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET))return "offline";
            if("wifi".equals(mode) && !c.hasTransport(NetworkCapabilities.TRANSPORT_WIFI))return "wifi";
            return "online";
        }catch(RuntimeException unavailable){return "offline";}
    }
    boolean canFetch(){return "online".equals(connection());}
    private void networkChanged(){
        enqueue(()->{
            String now=connection();
            if(now.equals(lastNetwork))return;
            lastNetwork=now;
            if("online".equals(now)){
                consecutiveErrors=0;
                notBefore=0;
            }else if(current!=null)current.cancel();
            pump();
        });
    }
    private void watch(){
        boolean needed=enabled()&&suspended==null&&(attached||job!=null);
        if(needed==watching || network==null)return;
        try{
            if(needed)network.registerDefaultNetworkCallback(changes);
            else network.unregisterNetworkCallback(changes);
            watching=needed;
        }catch(RuntimeException unavailable){/* JobScheduler sigue comprobando la red. */}
    }

    /** Recorrido de respaldo mientras el reproductor no esté en ejecución.
     * Se desprograma al acabar si ya no quedan letras por buscar. */
    private void schedule(long interval){
        if(job!=null || (periodic==interval && mode.equals(periodicMode)))return;
        try{
            JobScheduler scheduler=(JobScheduler)app.getSystemService(Context.JOB_SCHEDULER_SERVICE);
            if(scheduler==null)return;
            if(interval==0)scheduler.cancel(JOB);
            else{
                JobInfo.Builder b=new JobInfo.Builder(JOB,new ComponentName(app,LyricSyncJob.class))
                    .setPeriodic(interval).setPersisted(true);
                if(Build.VERSION.SDK_INT>=28 && "wifi".equals(mode))
                    b.setRequiredNetwork(new NetworkRequest.Builder()
                        .addTransportType(NetworkCapabilities.TRANSPORT_WIFI)
                        .addCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET).build());
                else b.setRequiredNetworkType(JobInfo.NETWORK_TYPE_ANY);
                if(scheduler.schedule(b.build())!=JobScheduler.RESULT_SUCCESS)return;
            }
            periodic=interval;periodicMode=mode;
        }catch(RuntimeException unavailable){/* La reproducción mantiene su propio hilo. */}
    }
    private void later(long milliseconds){
        if(timer!=null)timer.cancel(false);
        timer=actor.schedule(()->{try{pump();}catch(RuntimeException e){recover();}},
            Math.max(50,milliseconds),TimeUnit.MILLISECONDS);
    }
    private void pump(){
        if(timer!=null){timer.cancel(false);timer=null;}
        long now=System.currentTimeMillis(),elapsed=SystemClock.elapsedRealtime();
        if(job!=null && (jobSteps>=100 || elapsed>=jobEnd))completeJob();
        long due=enabled()?db.deadline():NEVER;
        boolean pending=due!=NEVER;
        String link=lastNetwork=connection();
        if(!pending || !"online".equals(link) || (!attached && job==null)){
            if(current!=null)current.cancel();
            completeJob();
            schedule(!pending?0:due-now>DAY/2?DAY:30*MINUTE);
            publish(!enabled()?"off":!pending?"idle":"online".equals(link)?"waiting":link,null,true);
            return;
        }
        if(current!=null){
            publish("working",current,false);
            return;
        }
        if(due>now){
            completeJob();
            schedule(due-now>DAY/2?DAY:30*MINUTE);
            publish("waiting",null,true);
            if(attached)later(Math.min(DAY,due-now));
            return;
        }
        schedule(30*MINUTE);
        if(notBefore>elapsed){
            later(notBefore-elapsed);
            publish("working",null,false);
            return;
        }
        Entry e=db.next(first,now);
        if(e==null){later(1_000);return;}
        current=new Work(e,address,token);
        publish("working",current,false);
        worker.execute(current);
    }

    private void done(Work w){
        if(current!=w)return;
        current=null;
        if(w.online)notBefore=SystemClock.elapsedRealtime()+1400;
        if(!w.cancelled && enabled() && w.completed){
            jobSteps++;
            if(w.failed && w.online){
                if(++consecutiveErrors>=3)notBefore=SystemClock.elapsedRealtime()+2*MINUTE;
            }else if(w.online)consecutiveErrors=0;
            db.record(w.e,w.quality,w.fixed,w.failed,w.body,w.provider,System.currentTimeMillis());
            Observer target=observer;
            if(target!=null && w.answer!=null){
                put(w.answer,"syncStatus",label(w.quality));
                put(w.answer,"autoUpdate",true);
                ui.post(()->{if(observer==target)target.updated(w.answer);});
            }
        }
        pump();
    }

    private final class Work implements Runnable {
        final Entry e;
        final String url,code;
        volatile boolean cancelled,online;
        private Thread thread;
        private volatile SubsonicClient subRequest;
        boolean fixed,failed,completed;
        JSONObject answer;
        String body="",provider="";
        int quality=WAITING;
        Work(Entry row,String address,String token){
            e=row;url=address;code=token;
        }
        synchronized void cancel(){
            cancelled=true;
            if(thread!=null)thread.interrupt();
            SubsonicClient server=subRequest;
            if(server!=null)server.cancel();
        }
        @Override public void run(){
            synchronized(this){thread=Thread.currentThread();}
            try{
                if(cancelled)return;
                lookup();
                completed=true;
            }catch(RuntimeException error){
                failed=true;
                quality=e.quality;body=e.body;provider=e.provider;
                completed=true;
            }finally{
                synchronized(this){thread=null;}
                enqueue(()->done(this));
            }
        }
        private void lookup(){
            JSONObject t=e.track;
            boolean subsonic="subsonic".equals(t.optString("src"));
            boolean remote=subsonic || ("remote".equals(t.optString("src")) && !t.optString("lyrics").isEmpty());
            JSONObject home=files.custom(t);
            if(home==null && remote){
                if((!subsonic && !e.id.startsWith("r"+Integer.toHexString(url.hashCode())+"_")) || !canFetch()){
                    cancelled=!canFetch();
                    failed=true;return;
                }
                online=true;
                if(subsonic){
                    // Si la cuenta cambió, descartar también la consulta pública de esta pista.
                    try{
                        subRequest=SubsonicClient.forTrack(app,t);
                        if(cancelled)return;
                        home=files.fromSubsonic(t,subRequest);
                    }catch(IOException expired){failed=true;return;}
                    finally{subRequest=null;}
                }
            }
            if(home==null)home=files.origin(t,url,code);
            if(cancelled)return;
            String value=home.optString("text");
            if(home.optBoolean("custom") || (!remote && Lyrics.timed(value))){
                fixed=true;
                quality=quality(value,MISSING);
                // Las copias del usuario ya están en el archivo privado o en la canción.
                return;
            }
            if(!value.isEmpty()){
                answer=home;
                if(remote){
                    body=value;provider=home.optString("source");
                    put(answer,"online",true);
                }
            }else if(!e.body.isEmpty()){
                answer=e.cached();body=e.body;provider=e.provider;value=body;
            }
            quality=quality(value,WAITING);
            if(quality==TIMED)return;
            if(!canFetch() || cancelled){cancelled=true;return;}
            online=true;
            try{
                LrcLookup.Result hit=LrcLookup.find(t,t.optInt("duration"),!value.isEmpty());
                if(cancelled)return;
                String text=Lyrics.clean(hit.text);
                if(!value.isEmpty() && !Lyrics.timed(text))return;
                quality=quality(text,WAITING);
                body=text;provider=hit.source;
                answer=Lyrics.answer(t,text,provider,false,"");
                put(answer,"online",true);
            }catch(LrcLookup.Missing miss){
                if(home.has("error"))failed=true;
                else if(value.isEmpty()){
                    quality=MISSING;
                    answer=Lyrics.answer(t,"","",false,"");
                }
            }catch(Exception e){
                failed=true;
            }
        }
    }
}

