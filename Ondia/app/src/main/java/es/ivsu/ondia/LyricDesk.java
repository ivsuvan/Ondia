package es.ivsu.ondia;

import android.content.Context;
import android.content.SharedPreferences;
import android.net.Uri;
import android.os.Handler;
import android.os.Looper;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.*;
import org.json.JSONObject;
import static es.ivsu.ondia.CollectionStore.put;

/** El panel, la descarga explícita y el recorrido automático no bloquean al reproductor. */
final class LyricDesk implements LyricSync.Observer {
    interface Result{void show(JSONObject data);}
    private final Lyrics files;
    private final LyricSync sync;
    private final SharedPreferences prefs;
    private final Result listener;
    private Result progress;
    private Map<String,JSONObject> library;
    private String address="",token="",visible="";
    private String[] first=new String[0];
    private final Handler ui=new Handler(Looper.getMainLooper());
    private final ExecutorService disk=Executors.newSingleThreadExecutor();
    private final ExecutorService web=Executors.newSingleThreadExecutor();
    // Los saltos del reproductor solo consultan enteros. Las etiquetas, la
    // caché SQLite y los desfases se leen fuera del hilo de reproducción.
    private final ExecutorService cueDisk=Executors.newSingleThreadExecutor();
    private final LinkedHashMap<String,Integer> cues=new LinkedHashMap<>();
    private Future<?> warming;
    private int cueVersion;
    private String viewedId="",viewedText="";
    private int viewedVersion;
    private Future<?> download,lastRead;
    private volatile int serial;
    private volatile boolean closed;
    private volatile boolean offline;

    LyricDesk(Context app,Result result){
        sync=LyricSync.shared(app);
        files=sync.files;
        prefs=app.getSharedPreferences("lyrics",Context.MODE_PRIVATE);
        listener=result;
    }
    void onSync(Result result){
        progress=result;
        sync.attach(this);
    }
    void offline(boolean value){
        if(closed || value==offline)return;
        offline=value;
        begin();
        if(warming!=null)warming.cancel(true);
        ++cueVersion;cues.clear();first=new String[0];viewedId="";viewedText="";
        library=null;address="";token="";
        sync.offline(this,value);
    }
    void library(Map<String,JSONObject> tracks,String server,String code){
        if(closed || offline || (library==tracks && address.equals(server) && token.equals(code)))return;
        if(warming!=null)warming.cancel(true);
        ++cueVersion;cues.clear();first=new String[0];viewedId="";viewedText="";
        library=tracks;address=server;token=code;
        sync.library(tracks,server,code);
    }
    void priority(List<String> queue,int index){
        if(closed || offline || index<0 || index>=queue.size())return;
        int n=Math.min(4,queue.size());
        boolean same=n==first.length;
        for(int i=0;same && i<n;i++)same=queue.get((index+i)%queue.size()).equals(first[i]);
        if(same)return;
        String[] ids=new String[n];
        for(int i=0;i<n;i++)ids[i]=queue.get((index+i)%queue.size());
        first=ids;sync.priority(ids);
        warmCues("","");
    }
    int firstLyricMs(String id){
        Integer time=cues.get(id);
        return time==null?-1:time;
    }
    private String offlineText(JSONObject track){
        JSONObject mine=files.custom(track);
        if(mine!=null)return mine.optString("text");
        LyricSyncStore.Entry row=sync.cached(track);
        // Nunca solicitar un archivo remoto al preparar al locutor.
        if("local".equals(track.optString("src"))){
            String text=files.origin(track,"","").optString("text");
            if(Lyrics.timed(text))return text;
        }
        return row==null?"":row.body;
    }
    private void refreshCue(String id,String text){
        if(closed)return;
        cues.remove(id);
        for(String key:first)if(key.equals(id)){warmCues(id,text);return;}
    }
    private void warmCues(String changed,String replacement){
        if(closed||library==null)return;
        final int request=++cueVersion;
        if(warming!=null)warming.cancel(true);
        List<JSONObject> todo=new ArrayList<>(first.length);
        for(String id:first){
            JSONObject item=library.get(id);
            if(item!=null&&!cues.containsKey(id))todo.add(item);
        }
        if(todo.isEmpty())return;
        warming=cueDisk.submit(()->{
            for(JSONObject item:todo){
                if(closed||Thread.currentThread().isInterrupted())return;
                String id=item.optString("id");
                try{
                    String text=changed.equals(id)&&replacement!=null?replacement:offlineText(item);
                    int time=LyricCue.firstMs(text,prefs.getInt("offset-"+id,0),item.optLong("duration"),
                            item.optString("artist").trim(),item.optString("title").trim());
                    ui.post(()->{
                        if(closed||request!=cueVersion)return;
                        if(cues.size()>=256)cues.remove(cues.keySet().iterator().next());
                        cues.put(id,time);
                    });
                }catch(RuntimeException ignored){ /* Sin tiempo fiable se conserva el criterio acústico. */ }
            }
        });
    }
    JSONObject syncState(){return sync.state();}
    void configure(JSONObject cmd){if(!closed)sync.configure(cmd);}
    @Override public void progress(JSONObject state){if(!closed && progress!=null)progress.show(state);}
    @Override public void updated(JSONObject data){
        if(closed||offline)return;
        if(visible.isEmpty() || !visible.equals(data.optString("id"))){
            if(!data.has("error"))refreshCue(data.optString("id"),data.optString("text"));
            return;
        }
        // Invalidar también una lectura de disco que empezó sin la copia nueva.
        if(lastRead!=null)lastRead.cancel(true);
        deliver(data,++serial,true);
    }
    void prefs(String id,int offset,int size){
        prefs.edit().putInt("offset-"+id,Math.min(30000,Math.max(-30000,offset)))
            .putInt("size",Math.min(40,Math.max(16,size))).apply();
        refreshCue(id,id.equals(viewedId)?viewedText:null);
    }
    private int begin(){
        if(download!=null)download.cancel(true);
        if(lastRead!=null)lastRead.cancel(true);
        download=null;lastRead=null;visible="";
        return ++serial;
    }
    void cancelRead(){begin();}
    // Solo se puede traducir la lectura vigente. Nunca se acepta el texto enviado por el WebView.
    String translationSource(String id){
        return !closed&&!offline&&serial==viewedVersion&&viewedId.equals(id)?viewedText:"";
    }
    int translationVersion(){return serial;}
    void close(){
        closed=true;sync.detach(this);begin();ui.removeCallbacksAndMessages(null);web.shutdownNow();disk.shutdown();cueDisk.shutdownNow();
    }
    private void deliver(JSONObject data,int version){deliver(data,version,false);}
    private void deliver(JSONObject data,int version,boolean changed){
        ui.post(()->{
            if(closed)return;
            String id=data.optString("id");
            if(version!=serial){
                if(changed&&!data.has("error"))refreshCue(id,data.optString("text"));
                return;
            }
            if(data.has("error"))visible=id;
            else{
                viewedId=id;viewedText=data.optString("text");viewedVersion=version;
                refreshCue(id,viewedText);
            }
            if(!offline && data.optBoolean("custom") && prefs.getBoolean("online-"+id,false)){
                put(data,"online",true);
                // Las copias manuales de la versión 1.5 solo guardaban este indicador.
                put(data,"source",prefs.getString("provider-"+id,"LRCLIB"));
            }
            put(data,"offset",prefs.getInt("offset-"+id,0));put(data,"size",prefs.getInt("size",26));
            listener.show(data);
        });
    }
    private void problem(JSONObject item,int v,String message){
        deliver(Lyrics.answer(item,"","",false,message),v);
    }
    private void saved(JSONObject item,JSONObject data,int v,String source){
        if(!data.has("error") && !item.has("tripAudio")){
            String id=item.optString("id");
            SharedPreferences.Editor edit=prefs.edit().putBoolean("online-"+id,!source.isEmpty()).remove("offset-"+id);
            if(source.isEmpty())edit.remove("provider-"+id);
            else edit.putString("provider-"+id,source);
            edit.apply();
            sync.explicit(item,data);
        }
        deliver(data,v,true);
    }
    void importText(JSONObject item,Uri uri){
        int v=begin();
        disk.execute(()->saved(item,files.importText(item,uri),v,""));
    }

    private JSONObject read(JSONObject item,String address,String token){
        if(item.has("tripAudio"))return files.find(item,"","");
        JSONObject mine=files.custom(item);
        if(mine!=null)return mine;
        LyricSyncStore.Entry row=sync.cached(item);
        JSONObject cached=row==null?null:row.cached();
        boolean remote="remote".equals(item.optString("src")) || "subsonic".equals(item.optString("src"));
        if(remote && cached!=null)return cached;
        // Para una pista del servidor dejamos la petición a la cola automática.
        // Si está apagada, abrir la letra sigue leyendo el servidor del usuario.
        boolean managed=remote && sync.enabled() && LyricSyncStore.eligible(item) &&
                (row==null || row.due!=LyricSyncStore.NEVER || !sync.canFetch());
        JSONObject local=managed?Lyrics.answer(item,"","",false,""):files.origin(item,address,token);
        String text=local.optString("text");
        if(cached!=null && (text.isEmpty() || (!Lyrics.timed(text)&&Lyrics.timed(cached.optString("text")))))return cached;
        if(text.isEmpty() && LyricSyncStore.eligible(item)){
            String status=row==null?"pending":LyricSyncStore.label(row.quality);
            put(local,"syncStatus",status);
        }
        return local;
    }

    void command(JSONObject cmd,JSONObject item,String address,String token,int duration){
        if(closed || item==null)return;
        String id=item.optString("id"),action=cmd.optString("action");
        if("lyricsPrefs".equals(action)){prefs(id,cmd.optInt("offset"),cmd.optInt("size",26));return;}
        int v=begin();
        if("lookupLyrics".equals(action)){
            if(offline||item.has("tripAudio")){
                problem(item,v,"Para buscar letras en internet, sal de la sesión sin conexión.");return;
            }
            boolean replace=cmd.optBoolean("replace");
            download=web.submit(()->{
                try{
                    LrcLookup.Result hit=LrcLookup.find(item,duration,false);
                    if(closed || v!=serial)return;
                    disk.execute(()->{
                        if(closed || v!=serial)return;
                        if(!replace && files.hasCustom(item)){
                            problem(item,v,"Confirma que quieres sustituir la letra que ya hay en el móvil.");return;
                        }
                        saved(item,files.save(item,hit.text),v,hit.source);
                    });
                }catch(LrcLookup.Missing missing){problem(item,v,missing.getMessage());}
                catch(Exception e){problem(item,v,"No se pudieron consultar las fuentes de letras. Comprueba la conexión o importa una letra.");}
            });
        }else if("saveLyrics".equals(action)){
            String text=cmd.optString("text");
            disk.execute(()->saved(item,files.save(item,text),v,""));
        }else if("forgetLyrics".equals(action)){
            disk.execute(()->{
                files.forget(item);
                if(item.has("tripAudio")){
                    deliver(TripFiles.lyrics(item),v,true);
                    return;
                }
                prefs.edit().remove("offset-"+id).remove("online-"+id).remove("provider-"+id).apply();
                JSONObject original="subsonic".equals(item.optString("src")) && !sync.canFetch()
                    ?Lyrics.answer(item,"","",false,""):files.find(item,address,token);
                sync.explicit(item,original);
                if(original.optString("text").isEmpty())put(original,"syncStatus","removed");
                deliver(original,v,true);
            });
        }else{
            visible=id;
            lastRead=disk.submit(()->{
                if(v!=serial)return;
                try{deliver(read(item,address,token),v);}
                catch(RuntimeException e){problem(item,v,"No se ha podido leer esta letra.");}
            });
        }
    }
}

