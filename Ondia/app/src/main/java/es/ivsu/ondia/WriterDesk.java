package es.ivsu.ondia;

import android.os.Handler;
import android.os.Looper;
import java.util.*;
import java.util.concurrent.*;
import java.util.function.Consumer;
import java.util.function.Predicate;
import org.json.JSONException;
import org.json.JSONObject;
import static es.ivsu.ondia.CollectionStore.put;

/** Consultas independientes de la cola de voz. Todas las operaciones de estado entran por el hilo principal. */
final class WriterDesk {
    private final Handler ui=new Handler(Looper.getMainLooper());
    private final ExecutorService work=Executors.newFixedThreadPool(2);
    private final Map<String,Job> active=new HashMap<>();
    private final Predicate<String> privateValue;
    private static final class Job {
        final String request;
        final WriterModel model;
        Future<?> future;
        Job(String request,WriterModel model){this.request=request;this.model=model;}
        void cancel(){model.cancel();future.cancel(true);}
    }

    WriterDesk(){this(value->false);}
    WriterDesk(Predicate<String> privateValue){this.privateValue=privateValue;}

    void request(JSONObject cmd,JSONObject settings,Map<String,JSONObject> tracks,
            Map<String,String> overrides,JSONObject tags,JSONObject current,LyricDesk lyrics,Consumer<JSONObject> publish){
        if(work.isShutdown())return;
        String action=cmd.optString("action"),request=cmd.optString("request");
        if(!request.matches("[A-Za-z0-9._:-]{1,96}"))return;
        if("writerCancel".equals(action)){
            Iterator<Job> jobs=active.values().iterator();
            while(jobs.hasNext()){
                Job job=jobs.next();
                if(job.request.equals(request)){jobs.remove();job.cancel();}
            }
            return;
        }
        boolean translate="translateLyrics".equals(action);
        if(!translate&&!"djList".equals(action))return;
        Job previous=active.remove(action);
        if(previous!=null)previous.cancel();
        WriterModel model=new WriterModel(settings,privateValue);
        String offered=cmd.optString("provider");
        Job job=new Job(request,model);
        String id=cmd.optString("id"),language=cmd.optString("language","es");
        int version=translate&&lyrics!=null?lyrics.translationVersion():-1;
        String source=translate&&lyrics!=null&&current!=null&&!id.isEmpty()&&id.equals(current.optString("id"))
                ?lyrics.translationSource(id):"";
        String prompt=cmd.opt("prompt") instanceof String?cmd.optString("prompt"):"";
        Object amount=cmd.opt("count");
        int count=amount==null?15:amount instanceof Integer?(int)amount:-1;
        Map<String,String> styles=translate||overrides==null?Collections.emptyMap():new HashMap<>(overrides);
        active.put(action,job);
        job.future=work.submit(()->{
            JSONObject result;
            try{
                model.ready();
                if(!offered.isEmpty()&&!offered.equals(model.provider))
                    throw new WriterModel.Problem("Ha cambiado el guionista. Vuelve a abrir la petición.");
                if(translate){
                    if(source.isEmpty())throw new WriterModel.Problem("Vuelve a abrir la letra actual para traducirla.");
                    result=new JSONObject().put("text",WriterLyrics.translate(model,language,source));
                }else result=WriterLibrary.suggest(model,prompt,count,tracks,styles,tags);
            }catch(Exception e){
                result=new JSONObject();
                String message=e instanceof WriterModel.Problem?e.getMessage():e instanceof JSONException?
                        WriterModel.invalid().getMessage():"No se pudo consultar al guionista. Comprueba la conexión e inténtalo de nuevo.";
                put(result,"error",message);
            }
            JSONObject response=result;
            put(response,"request",request);put(response,"kind",action);put(response,"provider",model.provider);
            if(translate){put(response,"id",id);put(response,"language",language);}
            ui.post(()->{
                if(active.get(action)!=job)return;
                active.remove(action);
                if(translate&&!source.isEmpty()&&(lyrics.translationVersion()!=version||!source.equals(lyrics.translationSource(id))))return;
                publish.accept(response);
            });
        });
    }

    void cancelAll(){
        for(Job job:active.values())job.cancel();
        active.clear();
    }
    void close(){cancelAll();work.shutdownNow();}
}
