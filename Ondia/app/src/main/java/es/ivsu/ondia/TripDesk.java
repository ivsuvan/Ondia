package es.ivsu.ondia;

import android.content.Context;
import android.os.Handler;
import java.io.*;
import java.util.*;
import java.util.concurrent.*;
import org.json.*;
import static es.ivsu.ondia.CollectionStore.put;

/** El controlador solo publica metadatos. La copia de credenciales de una
 * preparación vive en el trabajo de memoria y no se serializa con la sesión. */
final class TripDesk {
    interface Listener {
        void event(String event,JSONObject value);
        String activeId();
        boolean enter(TripVault.Data data,String library,boolean restart);
    }
    private final Context app;
    private final Handler ui;
    private final Listener listener;
    private final TripVault vault;
    private final Piper piper;
    private final ExecutorService io=Executors.newSingleThreadExecutor();
    private JSONArray items=new JSONArray();
    private JSONObject status;
    private String message="";
    private Job job;
    private TripPlan proposed;
    private TripSuggestion suggestion;
    private Future<?> thinking;
    private final ExecutorService advisor=Executors.newSingleThreadExecutor();
    private int anchor;
    private long seed;
    private volatile int generation;
    private boolean loading;
    private volatile boolean closed;
    private final Runnable timeout=()->{
        if(job!=null&&job.service==null){
            job=null;status=null;
            note("Android no pudo iniciar la preparación. Abre Ondia e inténtalo otra vez.");
        }
    };
    TripDesk(Context context,Handler ui,Piper piper,Listener listener){
        this.app=context.getApplicationContext();this.ui=ui;this.piper=piper;this.listener=listener;
        vault=new TripVault(new File(app.getFilesDir(),"viajes"));
        io.execute(()->{
            JSONArray list=vault.list(true);
            ui.post(()->{if(!closed){items=list;send();}});
        });
    }
    private long free(){return app.getFilesDir().getUsableSpace();}
    void send(){
        if(closed)return;
        JSONObject s=new JSONObject();
        put(s,"items",items);put(s,"active",listener.activeId());
        put(s,"job",status==null?JSONObject.NULL:status);put(s,"message",message);
        put(s,"free",free());put(s,"opening",loading);
        listener.event("trips",s);
    }
    void note(String text){message=text;send();}
    boolean preparing(){return loading || job!=null;}
    void invalidate(){generation++;cancelSuggestion();proposed=null;seed=0;}
    void cancelSuggestion(){
        if(suggestion!=null)suggestion.cancel();
        if(thinking!=null)thinking.cancel(true);
        suggestion=null;thinking=null;
    }
    void suggest(JSONObject cmd,JSONObject settings){
        TripPlan p=proposed;
        String token=cmd.optString("token");
        JSONObject response=new JSONObject();
        put(response,"token",token);put(response,"requestId",cmd.opt("requestId"));
        if(closed||job!=null||loading||!listener.activeId().isEmpty()||p==null||
           !p.token.equals(token)||p.planner.isEmpty()||!p.planner.equals(TripSuggestion.provider(settings))){
            put(response,"error","Vuelve a calcular la sesión para pedir una propuesta.");
            listener.event("tripSuggestion",response);return;
        }
        cancelSuggestion();
        final TripSuggestion pending=new TripSuggestion();
        suggestion=pending;
        thinking=advisor.submit(()->{
            try{put(response,"turns",pending.choose(p,settings));}
            catch(Exception failure){
                put(response,"error","No se pudo obtener una propuesta de "+p.planner+". Se mantienen las marcas actuales.");
            }
            ui.post(()->{
                if(closed||pending!=suggestion||p!=proposed)return;
                suggestion=null;thinking=null;listener.event("tripSuggestion",response);
            });
        });
    }
    void sourceChanged(String source){
        invalidate();
        Job pending=job;
        if(pending==null)return;
        // Al quitar una conexión no deben quedar llamadas pendientes con la clave anterior.
        // Las descargas de otras fuentes pueden continuar.
        if("subsonic".equals(source)||"remote".equals(source)){
            if("remote".equals(source)&&"openai".equals(pending.settings.optString("engine"))&&pending.settings.optBoolean("enabled")){
                cancel(pending.id);return;
            }
            if(pending.plan!=null)for(String track:pending.plan.order){
                if(source.equals(pending.plan.library.get(track).optString("src"))){
                    cancel(pending.id);return;
                }
            }
        }else if(pending.settings.optBoolean("enabled")&&pending.settings.has("openai".equals(source)?"_session":"_"+source)){
            cancel(pending.id);
        }
    }
    private JSONObject item(String id){
        for(int i=0;i<items.length();i++){
            JSONObject row=items.optJSONObject(i);
            if(row!=null&&row.optString("id").equals(id))return row;
        }
        return null;
    }
    void estimate(JSONObject cmd,Map<String,JSONObject> library,List<String> queue,int index,JSONObject blocks,
                  Set<String> fav,Map<String,String> styles,JSONObject options){
        cancelSuggestion();proposed=null;
        int request=++generation;
        String source=cmd.optString("source","library");
        int hours=cmd.optInt("hours",1);boolean dj=cmd.optBoolean("dj",true);
        // Cambiar de frecuencia no debe barajar la música ni adelantar la cola.
        if(seed==0||!source.equals(lastSource)){
            seed=new Random().nextLong();lastSource=source;anchor=index;
        }
        final long planSeed=seed;
        final int start=anchor;
        for(String field:new String[]{"mode","interval","min","max"})
            if(cmd.has(field))put(options,field,cmd.opt(field));
        put(options,"enabled",dj);
        ArrayList<String> order=new ArrayList<>(queue);
        HashSet<String> liked=new HashSet<>(fav);
        HashMap<String,String> tags=new HashMap<>(styles);
        JSONObject labels=CollectionStore.parse(blocks.toString());
        if(job!=null||loading||!listener.activeId().isEmpty()){
            failure(cmd,"Termina la sesión actual antes de preparar otra.");return;
        }
        io.execute(()->{
            if(closed||request!=generation)return;
            try{
                TripPlan p=new TripPlan(library,order,start,labels,liked,tags,options,source,hours,dj,planSeed);
                JSONObject a=p.estimate(options,free());
                put(a,"requestId",cmd.opt("requestId"));
                ui.post(()->{
                    if(!closed&&request==generation){
                        proposed=p;listener.event("tripEstimate",a);
                    }
                });
            }catch(Exception e){
                ui.post(()->{
                    if(!closed&&request==generation)failure(cmd,e instanceof IOException?e.getMessage():"No se pudo calcular esta sesión.");
                });
            }
        });
    }
    void failure(JSONObject cmd,String reason){
        JSONObject a=new JSONObject();
        for(String k:new String[]{"source","hours","dj","requestId","mode","interval","min","max"})put(a,k,cmd.opt(k));
        put(a,"error",reason);listener.event("tripEstimate",a);
    }
    private String lastSource="";
    void create(JSONObject cmd,JSONObject settings,SubsonicClient server){
        create(cmd,settings,server,settings.optString("url"),settings.optString("token"));
    }
    void create(JSONObject cmd,JSONObject settings,SubsonicClient server,String address,String code){
        boolean retry="tripRetry".equals(cmd.optString("action"));
        if(job!=null||loading||!listener.activeId().isEmpty()){note("Ya hay una sesión en curso.");return;}
        String id,name;
        TripPlan plan=null;
        if(retry){
            id=cmd.optString("id");JSONObject saved=item(id);
            if(saved==null||saved.optInt("clips")>=saved.optInt("expected")){note("No quedan locuciones pendientes.");return;}
            name=saved.optString("name");put(settings,"enabled",true);
        }else{
            plan=proposed;
            if(plan==null||!plan.token.equals(cmd.optString("token"))){
                note("Han cambiado las opciones. Vuelve a calcular la sesión.");return;
            }
            try{plan.confirm(cmd);}catch(IOException e){note(e.getMessage());return;}
            plan.frequency(settings);
            put(settings,"enabled",plan.expected>0);
            id=UUID.randomUUID().toString();
            name=cmd.optString("name").replaceAll("[\\p{C}\\s]+"," ").trim();
            if(name.isEmpty())name="Viaje de "+plan.hours+(plan.hours==1?" hora":" horas");
            if(name.length()>64)name=name.substring(0,64);
        }
        if(free()<=TripPlan.RESERVE){note("No queda espacio para preparar esta sesión.");return;}
        invalidate();
        job=new Job(id,name,plan,settings,server,address,code);
        status=job.progress("Iniciando la preparación",0,plan==null?1:plan.unique,0,"");
        message="";send();
        try{TripService.launch(app,job.id);ui.postDelayed(timeout,15000);}
        catch(RuntimeException e){job=null;status=null;note("Android no ha podido iniciar la descarga en segundo plano.");}
    }
    boolean start(String id,TripService service){
        if(closed||job==null||!id.equals(job.id)||job.service!=null)return false;
        ui.removeCallbacks(timeout);
        Job pending=job;
        pending.service=service;
        service.progress(status);
        io.execute(pending);
        return true;
    }
    void cancel(String id){
        if(job==null||id!=null&&!id.equals(job.id))return;
        if(job.service==null){
            ui.removeCallbacks(timeout);job=null;status=null;note("Preparación cancelada.");return;
        }
        job.stop();
        put(status,"stopping",true);put(status,"phase","Cancelando…");job.service.progress(status);send();
    }
    private void changed(Job sender,JSONObject data){
        if(closed||job!=sender||job.cancelled)return;
        status=data;job.service.progress(status);send();
    }
    private void finish(Job sender,JSONArray updated,String outcome){
        if(closed||job!=sender)return;
        TripService worker=job.service;
        job=null;status=null;items=updated;
        worker.finishJob();note(outcome);
    }
    void play(String id,boolean restart){
        if(job!=null||loading){note("Espera a que termine la preparación.");return;}
        if(!TripVault.valid(id)||item(id)==null){note("No se encontró la sesión.");return;}
        invalidate();loading=true;note("Abriendo la sesión…");
        io.execute(()->{
            try{
                TripVault.Data data=vault.open(id);
                String encoded=CollectionStore.encode(data.songs,true);
                ui.post(()->{
                    if(closed)return;
                    loading=false;message="";
                    boolean ok=listener.enter(data,encoded,restart);
                    if(ok)send();else note("Espera a que termine la actualización de la biblioteca.");
                });
            }catch(Exception e){ui.post(()->{loading=false;note(TripVault.BROKEN);});}
        });
    }
    void delete(String id){
        if(job!=null||loading||!TripVault.valid(id)||item(id)==null){note("Esta sesión no está disponible.");return;}
        if(id.equals(listener.activeId())){note("Sal de la sesión antes de eliminarla.");return;}
        loading=true;
        io.execute(()->{
            boolean ok=true;
            try{vault.delete(id);}catch(IOException e){ok=false;}
            JSONArray changed=vault.list(false);
            String outcome=ok?"Sesión eliminada del móvil.":"No se pudo eliminar la sesión por completo.";
            ui.post(()->{
                if(closed)return;
                items=changed;loading=false;
                if(item(id)==null)app.getSharedPreferences("viajes",0).edit().remove(id).apply();
                note(outcome);
            });
        });
    }
    void release(){
        closed=true;invalidate();ui.removeCallbacks(timeout);
        if(job!=null){job.stop();if(job.service!=null)job.service.finishJob();job=null;}
        io.shutdownNow();advisor.shutdownNow();
    }
    private final class Job implements Runnable{
        final String id=UUID.randomUUID().toString();
        final String sessionId,name,address,code;
        final TripPlan plan;
        final JSONObject settings;
        final SubsonicClient server;
        TripService service;
        volatile boolean cancelled;
        volatile TripFiles transfer;
        volatile RadioDJ.TapeRecorder recorder;
        volatile Thread runner;
        Job(String sessionId,String name,TripPlan plan,JSONObject settings,SubsonicClient server,String address,String code){
            this.address=address;this.code=code;
            this.sessionId=sessionId;this.name=name;this.plan=plan;this.settings=settings;this.server=server;
        }
        JSONObject progress(String phase,int done,int total,int percent,String title){
            JSONObject o=new JSONObject();
            put(o,"id",id);put(o,"sessionId",sessionId);put(o,"name",name);
            put(o,"phase",phase);put(o,"done",done);put(o,"total",total);
            put(o,"percent",percent);put(o,"title",title);put(o,"stopping",cancelled);return o;
        }
        void report(String phase,int done,int total,int percent,String title){
            JSONObject data=progress(phase,done,total,percent,title);
            ui.post(()->changed(this,data));
        }
        void stop(){
            cancelled=true;
            RadioDJ.TapeRecorder r=recorder;if(r!=null)r.close();
            TripFiles files=transfer;if(files!=null)files.cancel();
            Thread t=runner;if(t!=null)t.interrupt();
        }
        void check()throws IOException{
            if(cancelled||Thread.currentThread().isInterrupted())throw new InterruptedIOException("Preparación cancelada.");
        }
        private TripVault.Data music()throws IOException{
            File staging=vault.begin(sessionId);
            try{
                transfer=new TripFiles(app,address,code,server);
                int max=plan.expected>0?78:99;
                TripPlan.Result result=plan.download((track,n,ms)->{
                    check();
                    report("Música, niveles y letras",n,Math.max(n+1,plan.unique),(int)(max*ms/plan.target),track.optString("title"));
                    try{return transfer.prepare(track,staging,n);}
                    catch(TripFiles.NoSpace e){throw e;}
                    catch(IOException unavailable){check();return null;}
                });
                check();
                // El plan confirmado ya contiene las posiciones definitivas.
                return vault.publish(sessionId,name,plan.hours,result,result.turns);
            }finally{
                transfer=null;
                if(staging.exists())TripVault.remove(staging);
            }
        }
        private String record(TripVault.Data data)throws IOException{
            int total=data.turns.length(),offset=plan==null?0:78;
            if(total==0)return "Sesión guardada para escuchar sin conexión.";
            JSONArray tracks=data.program();
            String error="";
            int failures=0;
            try(RadioDJ.TapeRecorder r=new RadioDJ.TapeRecorder(app,piper,settings,tracks,data.turns)){
                recorder=r;
                for(int n=0;n<total;n++){
                    check();
                    int i=data.turns.optInt(n,-1);
                    if(data.clips.has(String.valueOf(i)))continue;
                    int done=data.clips.length();
                    report("Voz del DJ",done,total,offset+(99-offset)*done/total,tracks.optJSONObject(i).optString("title"));
                    TripFiles.space(data.dir,1024*1024L);
                    File damaged=new File(data.dir,"dj-"+i+".audio");
                    if(damaged.exists()&&!damaged.delete())throw new IOException("No se pudo sustituir la locución dañada.");
                    try{
                        JSONObject clip=r.record(i,data.dir);
                        data.storeVoice(i,clip);failures=0;
                    }catch(IOException e){
                        check();
                        error=e.getMessage();
                        if(error==null||error.isEmpty()||error.length()>300||Soul.isPrivate(error))error="Revisa el proveedor de voz.";
                        data.notice(error);
                        // No encadenar cientos de solicitudes rechazadas.
                        if(++failures>=2)break;
                    }
                }
            }finally{recorder=null;}
            return data.clips.length()==total?"Sesión guardada con todas las locuciones.":"Música guardada. Faltan locuciones. "+error;
        }
        @Override public void run(){
            runner=Thread.currentThread();
            String outcome;
            try{
                check();
                TripVault.Data data=plan==null?vault.open(sessionId):music();
                check();outcome=record(data);
            }catch(IOException e){
                outcome=e.getMessage()==null?"No se pudo terminar la sesión.":e.getMessage();
                if(e instanceof java.nio.file.FileSystemException||outcome.contains(app.getFilesDir().getPath()))outcome="No se pudo guardar la sesión. Comprueba el espacio disponible.";
            }catch(Exception e){outcome="No se pudo terminar la sesión. Revisa la música y el motor de voz.";}
            runner=null;
            Thread.interrupted();
            if(closed)return;
            JSONArray updated=vault.list(false);
            if(cancelled)outcome=new File(vault.root,sessionId).isDirectory()?
                    "Preparación detenida. Se conservan la música y las voces terminadas.":"Descarga cancelada.";
            final String result=outcome;
            ui.post(()->finish(this,updated,result));
        }
    }
}
