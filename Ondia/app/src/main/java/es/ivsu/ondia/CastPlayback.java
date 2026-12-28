package es.ivsu.ondia;

import android.content.Context;
import android.os.Handler;
import android.os.PowerManager;
import android.os.SystemClock;
import java.io.IOException;
import java.net.InetAddress;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import org.json.JSONArray;
import org.json.JSONObject;
import static es.ivsu.ondia.CollectionStore.put;

/**
 * Una ruta Cast por servicio, incluso al recrear la pantalla. La cola, sus
 * índices y el temporizador siguen siendo exclusivamente de RadioService.
 * Solo el sondeo del formato se ejecuta fuera del hilo principal.
 */
final class CastPlayback implements CastSender.Listener {
    interface Host {
        void changed(JSONObject state);
        void connected();
        void progress(boolean playing,int position,boolean refresh);
        void finished();
        void voiceUnavailable();
        void suspended();
        void closed(boolean stopped,String error);
    }
    private final Context app;
    private final Handler ui;
    private final Host host;
    private final ExecutorService formats=Executors.newSingleThreadExecutor();
    private Future<?> probing;
    private CastSender sender;
    private CastServer server;
    private CastServer.Track media;
    private PowerManager.WakeLock wake;
    private JSONArray devices=new JSONArray();
    private String id="",name="",error="";
    private boolean scanning,connecting,released,sent,ready,playing;
    // La salida elegida sobrevive a una carga fallida o a la caída del canal.
    // Solo una desconexión explícita autoriza volver al reproductor local.
    private boolean routed,automatic,confirmed,nudged,waitingForPlay;
    private int resumeAfterLoad=-1,level=-1;
    private long attempt,at,seekUntil,intentUntil,renewAt;
    private int anchor,duration;
    private long rewindAt;
    private int rewindTo=-1,voiceMark=-1;
    private boolean rewindPlaying;

    CastPlayback(Context context,Handler ui,Host host){
        this.app=context.getApplicationContext();this.ui=ui;this.host=host;
    }
    private String mode="song",djTitle="",djArtist="";
    private boolean djTrack,radioPausePending;
    void setMode(String value){
        if(!connecting&&!routed&&("radio".equals(value)||"song".equals(value)||"dj".equals(value)))mode=value;
    }
    void setRadio(boolean value){setMode(value?"radio":"song");}
    boolean radio(){return routed&&"radio".equals(mode);}
    boolean dj(){return routed&&"dj".equals(mode);}
    boolean selected(){return routed;}
    boolean waiting(){return routed&&!connecting&&server==null;}
    private String phase(){
        if(connecting)return automatic?"retrying":"connecting";
        if(waiting())return "waiting";
        if(!routed)return scanning?"scanning":"idle";
        if(ready)return playing?"playing":"paused";
        if(!hasTrack())return "paused";
        if(!sent)return "preparing";
        if(media.delivered())return "buffering";
        return media.requested()?"reading":"loading";
    }
    boolean hasTrack(){return media!=null;}
    @Override public void onVolume(int percent){
        if(released||!connecting&&!routed)return;
        level=percent>=0&&percent<=100?percent:-1;
        if(server!=null)report();
    }
    void volume(int percent){
        if(!released&&server!=null&&level>=0&&percent>=0&&percent<=100)sender.volume(percent);
    }
    boolean ready(){return ready;}
    void report(){
        if(released)return;
        JSONObject state=new JSONObject();
        put(state,"devices",devices);
        put(state,"status",waiting()?"waiting":connecting||routed&&!ready&&hasTrack()?"connecting":
                routed?"connected":scanning?"scanning":"idle");
        put(state,"phase",phase());
        put(state,"mode",mode);put(state,"radio","radio".equals(mode));
        put(state,"djTrack",djTrack);put(state,"djTitle",djTitle);put(state,"djArtist",djArtist);
        put(state,"selected",routed);
        put(state,"volume",server==null?-1:level);
        put(state,"id",id);put(state,"name",name);put(state,"error",error);
        host.changed(state);
    }
    boolean handle(String action,String choice){
        switch(action){
            case "castStatus":report();break;
            case "castScan":
                if(routed||connecting){report();break;}
                stopScan();error="";devices=new JSONArray();scanning=true;report();
                try{
                    if(sender==null)sender=new CastSender(app,this);
                    ui.postDelayed(scanLimit,15000);
                    sender.scan();
                }catch(RuntimeException e){fail("No se ha podido iniciar la búsqueda de dispositivos Cast.");}
                break;
            case "castStopScan":stopScan();report();break;
            case "castConnect":connect(choice);break;
            case "castDisconnect":disconnect(false,"");break;
            default:return false;
        }
        return true;
    }
    private final Runnable scanLimit=()->{stopScan();report();};
    private final Runnable limit=()->failed("El receptor Cast no ha respondido a tiempo.",true);
    private final Runnable reconnect=()->{if(!released&&connecting&&routed)dial();};
    private final Runnable loading=new Runnable(){
        public void run(){
            if(!released&&sent&&!ready&&media!=null){report();ui.postDelayed(this,1500);}
        }
    };
    private void dial(){
        connecting=true;error="";report();
        ui.postDelayed(limit,20000);
        sender.connect(id);
    }
    private final Runnable nudge=new Runnable(){
        public void run(){
            waitingForPlay=false;
            if(released||!sent||confirmed||!playing||nudged)return;
            nudged=true;
            intentUntil=SystemClock.elapsedRealtime()+2400;
            sender.play();
        }
    };
    private void cancelNudge(){
        ui.removeCallbacks(nudge);
        waitingForPlay=false;
    }
    // Acotar las esperas del clip, sin contar las pausas de usuario.
    private final Runnable stalledVoice=()->{
        if(!released&&djTrack&&playing&&(!ready||!confirmed))skipVoice();
    };
    private final Runnable voiceEnd=this::finishTimedVoice;
    private void finishTimedVoice(){
        if(!released&&djTrack&&playing&&ready){unload();host.finished();}
    }
    private void clearVoiceTimers(){
        ui.removeCallbacks(stalledVoice);
        ui.removeCallbacks(voiceEnd);
        voiceMark=-1;
    }
    private void watchVoice(int pos){
        if(!djTrack||!playing||!confirmed||duration<=0||voiceMark==pos)return;
        voiceMark=pos;
        ui.removeCallbacks(voiceEnd);
        ui.postDelayed(voiceEnd,Math.max(0,duration-pos)+2200L);
    }
    private void stopScan(){
        ui.removeCallbacks(scanLimit);
        if(scanning){scanning=false;if(sender!=null)sender.stopScan();}
    }
    private void connect(String choice){
        if(routed||connecting){report();return;}
        stopScan();
        for(int i=0;i<devices.length();i++){
            JSONObject row=devices.optJSONObject(i);
            if(row!=null&&!choice.isEmpty()&&choice.equals(row.optString("id"))){
                id=choice;name=row.optString("name","Cast");automatic=false;
                dial();return;
            }
        }
        error="Vuelve a buscar el dispositivo en tu red Wi-Fi.";report();
    }
    @Override public void onDevices(JSONArray rows){
        if(scanning&&!released){devices=rows;report();}
    }
    @Override public void onConnected(InetAddress receiver,InetAddress local){
        if(released||!connecting)return;
        final long request=++attempt;
        formats.execute(()->{
            try{
                CastServer opened=new CastServer(app,receiver,local);
                if(!ui.post(()->{
                    if(released||!connecting||request!=attempt){opened.close();return;}
                    ui.removeCallbacks(limit);
                    server=opened;connecting=false;routed=true;
                    // Hasta que existen ambos canales, el móvil sigue sonando.
                    // Se toma la posición efectiva al transferir la salida.
                    host.connected();report();
                }))opened.close();
            }catch(IOException|RuntimeException e){
                ui.post(()->{if(request==attempt)fail("No se pudo compartir la pista en la red local.");});
            }
        });
    }
    // Un único LOAD para la sesión. El reloj remoto solo refleja el tiempo
    // de emisión, nunca el segundo de la pista que suena en el mezclador.
    boolean loadRadio(CastServer.Live source,boolean autoplay){
        if(!radio()||released)return false;
        if(server==null){
            if(!connecting){automatic=false;dial();}
            return false;
        }
        if(hasTrack()){play(autoplay);return true;}
        if(!autoplay){report();return false;}
        try{
            media=server.publishLive(source,"audio/mpeg");
            anchor=duration=0;
            at=SystemClock.elapsedRealtime();
            intentUntil=at+2000;
            playing=sent=true;
            power(true);
            ui.postDelayed(limit,30000);
            ui.postDelayed(loading,1500);
            sender.loadLive(media.url,"audio/mpeg","Ondia","Radio en directo",true);
            report();
            return true;
        }catch(IOException|RuntimeException failure){
            fail("No se pudo iniciar la emisión de radio.");
            return false;
        }
    }
    void load(JSONObject track,int ms,int length,boolean autoplay,StreamCache cache,
              SubsonicClient sub,String address,String token){
        if(track==null)return;
        loadItem(s->s.publish(track,cache,sub,address,token),false,
                track.optString("title","Ondia"),track.optString("artist",""),ms,length,autoplay);
    }
    void loadVoice(byte[] audio,String title,String artist,int ms,int length,boolean autoplay){
        if(!dj()||released)return;
        if(audio==null||audio.length==0){host.voiceUnavailable();return;}
        loadItem(s->s.publishVoice(audio),true,title,artist,ms,length,autoplay);
    }
    private interface Publication {CastServer.Track publish(CastServer server) throws IOException;}
    // Los dos tipos de pista tienen duración y comparten la misma pausa,
    // búsqueda, reanudación, reconexión y protección frente a sondeos tardíos.
    private void loadItem(Publication source,boolean voice,String title,String artist,
                          int ms,int length,boolean autoplay){
        if(!routed||released)return;
        if(server==null){
            if(!connecting){automatic=false;dial();}
            return;
        }
        unload();
        duration=Math.max(0,length);anchor=bound(ms);playing=autoplay;
        at=SystemClock.elapsedRealtime();power(playing);
        // Algunas salidas rechazan el desplazamiento inicial antes de leer
        // la cabecera. En el único reintento, situar el cursor tras la carga.
        if(automatic&&anchor>0)resumeAfterLoad=anchor;
        ui.postDelayed(limit,30000);
        try{
            CastServer.Track item=source.publish(server);
            if(voice){djTrack=true;djTitle=title;djArtist=artist;}
            media=item;report();
            probing=formats.submit(()->{
                try{
                    String mime=item.detectMime();
                    ui.post(()->{
                        if(released||media!=item)return;
                        // Puede haber habido un seek o una pausa durante el sondeo.
                        sent=true;
                        intentUntil=SystemClock.elapsedRealtime()+2000;
                        int start=resumeAfterLoad>=0?0:anchor;
                        if(voice)sender.loadVoice(item.url,mime,title,artist,start,duration,playing);
                        else sender.load(item.url,mime,title,artist,start,duration,playing);
                        if(media==item){report();ui.postDelayed(loading,1500);}
                    });
                }catch(IOException|RuntimeException e){
                    ui.post(()->{
                        if(released||media!=item)return;
                        if(voice)skipVoice();
                        else fail("No se pudo leer la pista para Cast.");
                    });
                }
            });
        }catch(IOException|RuntimeException e){if(voice)skipVoice();else fail("No se pudo compartir esta pista con Cast.");}
    }
    private void skipVoice(){
        unload();automatic=false;
        host.voiceUnavailable();
    }
    private int bound(long ms){
        return (int)Math.max(0,Math.min(duration>0?duration:Integer.MAX_VALUE,ms));
    }
    // Solo interpolamos entre dos informes del receptor. Durante una carga,
    // pausa o interrupción de red el reloj no debe avanzar indefinidamente.
    int position(){
        if(radio())return 0;
        long delta=ready&&playing?Math.min(2200,Math.max(0,SystemClock.elapsedRealtime()-at)):0;
        return bound(anchor+delta);
    }
    void play(boolean value){
        if(!hasTrack()||playing==value)return;
        anchor=position();at=SystemClock.elapsedRealtime();
        // Un receptor LIVE que no entiende PAUSE puede seguir anunciando
        // PLAYING indefinidamente. El móvil conserva su pausa hasta una
        // confirmación efectiva del altavoz o un Play explícito.
        radioPausePending=radio()&&!value;
        playing=value;intentUntil=at+2200;power(value);
        rewindTo=-1;
        clearVoiceTimers();
        if(djTrack&&playing){
            if(ready&&confirmed)watchVoice(anchor);
            else ui.postDelayed(stalledVoice,8000);
        }
        cancelNudge();
        if(sent){if(value){nudged=true;sender.play();}else sender.pause();}
        report();
    }
    void seek(int ms){
        if(!hasTrack()||radio())return;
        anchor=bound(ms);at=SystemClock.elapsedRealtime();seekUntil=at+2200;
        rewindTo=-1;
        if(ready){voiceMark=-1;watchVoice(anchor);}
        if(resumeAfterLoad>=0)resumeAfterLoad=anchor;
        else if(sent)sender.seek(anchor);
    }
    // Exigir una segunda lectura coherente si llega un cursor atrasado.
    private boolean doubtfulRewind(boolean running,long ms,long now){
        if(dj()&&confirmed&&ms>=0&&ms<anchor-1800&&now>=seekUntil){
            long delta=now-rewindAt;
            if(rewindTo<0||running!=rewindPlaying||delta>5000
                    ||Math.abs(ms-rewindTo-(running?delta:0))>1800){
                rewindAt=now;rewindTo=(int)ms;rewindPlaying=running;
                return true;
            }
            if(delta<250)return true;
        }
        rewindTo=-1;
        return false;
    }
    @Override public void onStatus(String state,long ms,String reason){
        if(released||!sent||!hasTrack())return;
        if("IDLE".equals(state)){
            if(djTrack&&("UNSUPPORTED".equals(reason)||"ERROR".equals(reason))){sent=false;skipVoice();}
            else if("FINISHED".equals(reason)){
                if(radio())failed("El receptor ha cerrado la emisión de radio.",true);
                else{sent=false;unload();host.finished();}
            }else if("CANCELLED".equals(reason)||"INTERRUPTED".equals(reason)){
                // Otro mando puede haber detenido la reproducción. Evitar
                // relanzarla o tomar el control de otro emisor por iniciativa propia.
                sent=false;
                failed("El receptor ha detenido la reproducción.",false);
            }else if("ERROR".equals(reason))failed("El receptor no pudo reproducir el archivo.",true);
            return;
        }
        if(radio())ms=0;
        long now=SystemClock.elapsedRealtime();
        int expected=position();
        if("BUFFERING".equals(state)||"LOADING".equals(state)){
            cancelNudge();
            if(ready){
                ready=false;anchor=expected;at=now;
                clearVoiceTimers();
                if(djTrack&&playing)ui.postDelayed(stalledVoice,8000);
                ui.removeCallbacks(limit);ui.postDelayed(limit,30000);
                host.progress(playing,anchor,true);report();
                ui.removeCallbacks(loading);ui.postDelayed(loading,1500);
            }
            return;
        }
        boolean running="PLAYING".equals(state);
        if(!running&&!"PAUSED".equals(state))return;
        // Algunos receptores responden PAUSED al LOAD con autoplay. Esperar
        // un instante y enviar un solo PLAY, cancelable por una pausa real.
        if(!running&&playing&&!confirmed){
            if(!nudged&&!waitingForPlay){
                waitingForPlay=true;ui.postDelayed(nudge,500);
                if(djTrack){
                    ui.removeCallbacks(stalledVoice);
                    ui.postDelayed(stalledVoice,6000);
                }
            }
            if(!nudged||djTrack)return;
        }
        if(radioPausePending){
            if(running)return;
            radioPausePending=false;
        }
        // Una consulta en vuelo puede responder después de pulsar pausa o
        // arrastrar el cursor. No debe deshacer el último gesto del usuario.
        if(now<intentUntil&&running!=playing)return;
        if(djTrack&&ms>duration+1800L)return;
        if(resumeAfterLoad>=0){
            int target=resumeAfterLoad;
            resumeAfterLoad=-1;
            if(ms<0||Math.abs(ms-target)>1500){
                sender.seek(target);
                seekUntil=now+3000;
                return;
            }
        }
        if(now<seekUntil&&(ms<0||Math.abs(ms-expected)>1800))return;
        if(ms<0)ms=expected;
        if(doubtfulRewind(running,ms,now))return;
        if(running)cancelNudge();
        if(djTrack&&confirmed&&playing&&ready&&!running&&ms>=duration-180&&expected>=duration-2000){
            watchVoice(duration);return;
        }
        ui.removeCallbacks(stalledVoice);
        ui.removeCallbacks(limit);ui.removeCallbacks(loading);
        if(running)confirmed=true;
        automatic=false;
        boolean refresh=!ready||playing!=running||Math.abs(ms-expected)>1200;
        intentUntil=seekUntil=0;
        playing=running;ready=true;anchor=bound(ms);at=now;
        if(!playing)clearVoiceTimers();else watchVoice(anchor);
        power(playing);host.progress(playing,anchor,refresh);
        if(refresh)report();
    }
    // El MediaPlayer local ya no sostiene su wakelock mientras Cast lee el
    // archivo. Se renueva solo con informes de reproducción del receptor.
    private void power(boolean hold){
        long now=SystemClock.elapsedRealtime();
        if(hold&&now<renewAt)return;
        try{
            if(hold){
                if(wake==null){
                    wake=app.getSystemService(PowerManager.class).newWakeLock(PowerManager.PARTIAL_WAKE_LOCK,"Ondia:Cast");
                    wake.setReferenceCounted(false);
                }
                wake.acquire(120000);renewAt=now+60000;
            }else{
                renewAt=0;
                if(wake!=null&&wake.isHeld())wake.release();
            }
        }catch(RuntimeException ignored){}
    }
    void unload(){
        clearVoiceTimers();rewindTo=-1;
        cancelNudge();
        ui.removeCallbacks(loading);
        if(!connecting)ui.removeCallbacks(limit);
        if(probing!=null){probing.cancel(true);probing=null;}
        // Al saltar, el receptor puede conservar segundos de la pista antigua
        // en memoria mientras se reconoce el formato de la siguiente.
        if(sent&&playing)sender.pause();
        radioPausePending=false;
        djTrack=false;djTitle=djArtist="";
        sent=ready=playing=confirmed=nudged=false;intentUntil=seekUntil=0;
        resumeAfterLoad=-1;
        if(media!=null){media=null;server.revoke();}
        power(false);
    }
    @Override public void onError(String message){onError(message,0);}
    @Override public void onError(String message,int code){
        if(!released&&(connecting||routed||scanning))failed(message,code!=102&&code!=104,code);
    }
    private void fail(String message){failed(message,false);}
    private void failed(String note,boolean transientLoad){failed(note,transientLoad,0);}
    private void failed(String note,boolean transientLoad,int code){
        if(!routed){disconnect(false,note);return;}
        boolean retry=transientLoad&&sent&&playing&&!confirmed&&!automatic;
        boolean dropVoice=retry&&djTrack;
        // Guardar el cursor antes de revocar la ruta HTTP. Mantener el
        // destino seleccionado tanto al reintentar como si falla la red.
        if(hasTrack())host.progress(playing,position(),false);
        if(transientLoad&&sent&&!confirmed&&media!=null&&code==0){
            if(!media.requested())note="El receptor no ha pedido el audio al móvil. Comprueba que ambos estén en la misma red wifi y puedan comunicarse.";
            else if(radio())note=media.delivered()?
                    "El receptor no inició la radio. Puedes probar Solo canción desde el selector Cast.":
                    "El receptor pidió la emisión, pero el móvil no consiguió enviar la mezcla.";
            else if(!media.delivered())note="El receptor pidió la canción, pero Ondia no pudo enviar el audio. Comprueba la fuente de música.";
            else note="El receptor ha recibido audio, pero no ha empezado a reproducirlo. Prueba otra canción o revisa el formato.";
        }
        closeChannels();
        if(retry){
            automatic=true;connecting=true;
            if(dropVoice)host.voiceUnavailable();
            ui.postDelayed(reconnect,750);
        }else{
            automatic=false;error=note;
            host.suspended();
        }
        report();
    }
    // Al retirar la notificación por inactividad liberar la red. Si sigue
    // abierta la app, el siguiente Play conserva el receptor seleccionado.
    void suspend(){
        if(!routed||waiting())return;
        if(hasTrack())host.progress(false,position(),false);
        closeChannels();automatic=false;error="";report();
    }
    void stop(){disconnect(true,"");}
    private void closeChannels(){
        attempt++;
        stopScan();
        ui.removeCallbacks(reconnect);ui.removeCallbacks(limit);
        unload();
        if(sender!=null&&(routed||connecting))sender.disconnect();
        if(server!=null){server.close();server=null;}
        connecting=false;level=-1;
    }
    private void disconnect(boolean stopped,String note){
        boolean active=routed;
        if(active&&!released&&hasTrack())host.progress(playing,position(),false);
        closeChannels();
        routed=automatic=false;id=name="";error=note;
        report();
        if(active&&!released)host.closed(stopped,note);
    }
    void release(){
        released=true;stop();
        if(sender!=null)sender.release();
        formats.shutdownNow();
    }
}
