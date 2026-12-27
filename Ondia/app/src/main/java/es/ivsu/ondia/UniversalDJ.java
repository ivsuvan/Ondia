package es.ivsu.ondia;

import android.content.Context;
import android.content.pm.PackageManager;
import android.media.AudioAttributes;
import android.media.AudioFocusRequest;
import android.media.AudioManager;
import android.media.MediaMetadata;
import android.media.MediaPlayer;
import android.media.session.MediaController;
import android.media.session.MediaSession;
import android.media.session.MediaSessionManager;
import android.media.session.PlaybackState;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import org.json.JSONArray;
import org.json.JSONObject;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;
import static es.ivsu.ondia.CollectionStore.put;

/**
 * Un único controlador elegido expresamente. Todo, incluidos los resultados
 * del sintetizador, se serializa en el hilo principal. No se consulta el reloj
 * de reproducción periódicamente ni se usa el contenido de notificaciones.
 */
final class UniversalDJ {
    interface Host {
        boolean begin(String name);
        void end();
        void show(JSONObject status);
        JSONObject settings();
        default Map<String,JSONObject> library(){return null;}
    }

    private static final long STABLE=950, OPENING=15000, PAUSE_WAIT=1800, IDLE=10*60*1000;
    private static final long TOGGLE=PlaybackState.ACTION_PLAY_PAUSE;
    private static final long UNKNOWN=MediaSession.QueueItem.UNKNOWN_ID;
    private final Context context;
    private final Handler ui=new Handler(Looper.getMainLooper());
    private final Host host;
    private final Piper piper;
    private final MediaSessionManager sessions;
    private final AudioManager audio;
    private final AudioAttributes attributes=new AudioAttributes.Builder()
            .setUsage(AudioAttributes.USAGE_MEDIA).setContentType(AudioAttributes.CONTENT_TYPE_SPEECH).build();
    private final UniversalClock clock=new UniversalClock();
    private final UniversalCues cues;
    private boolean online=true,slowVoice;
    // Si la voz acaba antes del cambio, el turno ya pertenece al tema entrante.
    private boolean linked;
    private UniversalTrack announced;
    private static final long DECODE_LEAD=1500, GUARD=480;
    private final RadioDJ.Policy policy=new RadioDJ.Policy(new Random());
    private final Map<String,MediaController> choices=new LinkedHashMap<>();
    private boolean picking,visible,watching,access,closed;
    private int serial;
    private String name="",message="",lastReport="";
    private MediaController target;
    private MediaController.Callback callback;
    private RadioDJ studio;
    private int voiceDb;
    private PlaybackState playback;
    private UniversalTrack now,before,next;
    private long started,slot=UNKNOWN;
    private boolean accepted;
    private Turn turn;
    private final Runnable expire=()->stop("Sesión finalizada tras diez minutos de pausa.",false);
    private final Runnable settle=this::accept;
    private final Runnable ahead=this::anticipate;
    private final MediaSessionManager.OnActiveSessionsChangedListener changed=this::sessionsChanged;

    UniversalDJ(Context context,Piper piper,Host host){
        this.context=context;
        this.piper=piper;
        cues=new UniversalCues(context);
        this.host=host;
        sessions=context.getSystemService(MediaSessionManager.class);
        audio=context.getSystemService(AudioManager.class);
    }
    boolean active(){return target!=null;}
    void command(String op,String id){
        if(closed)return;
        switch(op){
            case "refresh":picking=true;message="";refresh();return;
            case "close":picking=false;listen();return;
            case "start":if(!active() && picking && visible)start(id);return;
            case "stop":stop("",true);return;
        }
        if(!active() || !allowed())return;
        try{
            switch(op){
                case "request":
                    if(!playing() || now==null || holding())return;
                    cancel(false);linked=false;announced=null;
                    if(!accepted)count();
                    prepare(before,now,true,false);
                    break;
                case "skipVoice":
                    if(turn!=null && (turn.speaking || !turn.future))finish(true,false,"");
                    break;
                case "previous":case "next":
                    boolean forward="next".equals(op);
                    if(!has(forward?PlaybackState.ACTION_SKIP_TO_NEXT:PlaybackState.ACTION_SKIP_TO_PREVIOUS))return;
                    // Los mandos de salto no envían PLAY a la canción anterior.
                    boolean preserve=forward && turn!=null && turn.future && !turn.speaking
                            && (turn.bridge || turn.song.matches(next));
                    if(preserve)ui.removeCallbacks(turn.launch);else cancel(false);
                    linked=false;announced=null;
                    if(forward)target.getTransportControls().skipToNext();
                    else target.getTransportControls().skipToPrevious();
                    break;
                case "toggle":
                    if(holding()){finish(true,false,"");return;}
                    if(playing() && pausable(playback)){
                        if(turn!=null && turn.future)disarm(turn);else cancel(false);
                        target.getTransportControls().pause();
                    }else if(!playing() && playable(playback))target.getTransportControls().play();
                    break;
            }
            report();
        }catch(RuntimeException gone){stop("El reproductor ya no responde.",false);}
    }
    // Al ocultar la pantalla se descarta la lista. Solo la sesión elegida
    // conserva sus callbacks mientras el usuario mantiene el modo activo.
    void hidden(){visible=false;listen();}
    void refresh(){
        if(closed)return;
        visible=true;lastReport="";
        listen();
    }
    void localPlayback(){if(active())stop("",false);}
    void unplug(){if(active())stop("Se desconectó la salida de audio.",false);}
    void release(){
        closed=true;picking=visible=false;
        stop("",false);cues.release();ui.removeCallbacksAndMessages(null);
    }
    private boolean allowed(){
        if((access=UniversalAccess.allowed(context)))return true;
        lost();return false;
    }
    private void lost(){
        access=false;choices.clear();unwatch();
        if(active())stop("Se perdió el acceso al reproductor.",false);
        else report();
    }
    private void unwatch(){
        if(watching)try{sessions.removeOnActiveSessionsChangedListener(changed);}catch(RuntimeException ignored){}
        watching=false;
    }
    private void listen(){
        boolean need=active() || (visible && picking);
        if(!visible || !picking || active())choices.clear();
        if(!need){
            UniversalAccess.observe(null);unwatch();
            if(visible){access=UniversalAccess.allowed(context);report();}
            return;
        }
        UniversalAccess.observe(this::listen);
        if(!allowed())return;
        try{
            if(!watching){sessions.addOnActiveSessionsChangedListener(changed,UniversalAccess.component(context),ui);watching=true;}
            sessionsChanged(sessions.getActiveSessions(UniversalAccess.component(context)));
        }catch(RuntimeException gone){lost();}
    }
    private void sessionsChanged(List<MediaController> list){
        if(closed || !watching || !allowed())return;
        if(list==null)list=Collections.emptyList();
        if(active()){
            for(MediaController c:list)if(same(c,target)){
                if(holding() && otherPlaying(list))finish(false,false,"Se ha activado otro reproductor.");
                report();return;
            }
            stop("El reproductor cerró la sesión.",false);return;
        }
        if(!picking || !visible)return;
        Map<String,MediaController> updated=new LinkedHashMap<>();
        for(MediaController c:list){
            if(c==null || context.getPackageName().equals(c.getPackageName()))continue;
            String id=null;
            for(Map.Entry<String,MediaController> entry:choices.entrySet())
                if(same(c,entry.getValue())){id=entry.getKey();break;}
            updated.put(id==null?"s"+(++serial):id,c);
        }
        choices.clear();choices.putAll(updated);report();
    }
    private static boolean same(MediaController a,MediaController b){
        return a!=null && b!=null && a.getSessionToken().equals(b.getSessionToken());
    }
    private String label(MediaController c){
        String pkg=c.getPackageName();
        try{
            PackageManager pm=context.getPackageManager();
            String text=pm.getApplicationLabel(pm.getApplicationInfo(pkg,0)).toString().trim();
            if(!text.isEmpty())return text.substring(0,Math.min(text.length(),80));
        }catch(Exception ignored){}
        return pkg;
    }
    private static boolean remote(MediaController.PlaybackInfo i){
        return i==null || i.getPlaybackType()!=MediaController.PlaybackInfo.PLAYBACK_TYPE_LOCAL;
    }
    private static boolean pausable(PlaybackState s){return s!=null && (s.getActions()&(PlaybackState.ACTION_PAUSE|TOGGLE))!=0;}
    private static boolean playable(PlaybackState s){return s!=null && (s.getActions()&(PlaybackState.ACTION_PLAY|TOGGLE))!=0;}
    private static boolean running(PlaybackState s){return s!=null && s.getState()==PlaybackState.STATE_PLAYING;}
    private static boolean paused(PlaybackState s){return s!=null && s.getState()==PlaybackState.STATE_PAUSED;}
    private static boolean supported(PlaybackState s){return running(s)?pausable(s):playable(s);}
    private boolean playing(){return running(playback);}
    private boolean has(long action){return playback!=null && (playback.getActions()&action)!=0;}
    private boolean holding(){return turn!=null && (turn.pausing || turn.speaking);}
    private boolean otherPlaying(List<MediaController> list){
        try{
            for(MediaController c:list)
                if(c!=null && !same(c,target) && running(c.getPlaybackState()) && !remote(c.getPlaybackInfo()))return true;
            return false;
        }catch(RuntimeException unavailable){return true;}
    }

    private void start(String id){
        MediaController c=choices.get(id);
        if(c==null || !allowed()){listen();return;}
        try{
            List<MediaController> list=sessions.getActiveSessions(UniversalAccess.component(context));
            boolean present=false;
            for(MediaController item:list)if(same(item,c))present=true;
            if(!present || remote(c.getPlaybackInfo()) || !supported(c.getPlaybackState())){
                message="Esta sesión ya no admite los controles necesarios.";listen();return;
            }
            String app=label(c);
            if(!host.begin(app)){message="No se pudo iniciar el DJ. Cierra Cast o la sesión sin conexión y vuelve a intentarlo.";report();return;}
            target=c;name=app;message="";choices.clear();
            callback=new MediaController.Callback(){
                private boolean valid(){return this==callback && !closed;}
                @Override public void onSessionDestroyed(){if(valid())stop("El reproductor cerró la sesión.",false);}
                @Override public void onPlaybackStateChanged(PlaybackState state){if(valid())stateChanged(state);}
                @Override public void onMetadataChanged(MediaMetadata meta){if(valid())metadata(UniversalTrack.current(meta));}
                @Override public void onQueueChanged(List<MediaSession.QueueItem> items){
                    if(!valid())return;
                    upcoming(items);report();
                }
                @Override public void onAudioInfoChanged(MediaController.PlaybackInfo info){
                    if(valid() && remote(info))stop("La reproducción ha pasado a una salida remota.",false);
                }
            };
            target.registerCallback(callback,ui);
            studio=new RadioDJ(context,new RadioDJ.Listener(){
                public void onAir(boolean active,String text){}
                public void onInfo(String text){}
                public void onHold(boolean value,String label){}
                public void onIdle(){}
            },piper);
            cues.library(host.library());
            configure(true);
            stateChanged(target.getPlaybackState());
            metadata(UniversalTrack.current(target.getMetadata()));
        }catch(RuntimeException gone){stop("No se pudo controlar esa sesión.",false);}
    }
    void configurationChanged(){if(active())configure(false);}
    private void configure(boolean fresh){
        JSONObject cfg=host.settings();put(cfg,"enabled",true);
        voiceDb=RadioMix.voice(cfg.optInt("djGain",6));
        String mode=cfg.optString("mode","smart");
        int interval=cfg.optInt("interval",3),min=cfg.optInt("min",2),max=cfg.optInt("max",5);
        if(fresh || !mode.equals(policy.mode) || interval!=policy.interval || min!=policy.min || max!=policy.max)
            policy.configure(mode,interval,min,max,fresh);
        boolean previousOnline=online;
        online=cfg.optBoolean("universalCuesOnline",true);
        String engine=cfg.optString("engine","");
        slowVoice="omni".equals(engine)||"studio".equals(engine);
        boolean changed=!fresh && !studio.sameConfiguration(cfg);
        if(!fresh && previousOnline!=online){
            cues.clear();
            if(turn!=null && !holding()){
                loadCues(turn);
                if(turn.future && turn.ready)arm(turn);
            }
        }
        if(changed && !holding())cancel(false);
        studio.configure(cfg);
        if(!fresh){
            if(holding() && turn.speaking)turn.gain.set(turn.player,voiceDb,1f);
            if(changed){failedAhead=false;scheduleAhead();}
            report();
        }
    }
    private void stop(String note,boolean resume){
        ui.removeCallbacks(expire);ui.removeCallbacks(settle);ui.removeCallbacks(ahead);
        ui.removeCallbacks(syncClock);awaitingClock=false;
        if(active()){
            cancel(resume);
            try{target.unregisterCallback(callback);}catch(RuntimeException ignored){}
            target=null;callback=null;
            if(studio!=null)studio.release();
            studio=null;now=before=next=null;slot=UNKNOWN;playback=null;
            accepted=linked=false;announced=null;clock.update(null);cues.clear();cues.library(null);name="";
            host.end();
        }
        message=note;
        if(!access){if(!visible || !picking)UniversalAccess.observe(null);report();}
        else listen();
    }

    // El título y el estado viajan por callbacks separados. Durante el relevo
    // nunca usar la posición antigua para rechazar una locución ya preparada.
    private boolean awaitingClock,stalePosition;
    private final Runnable syncClock=()->{
        if(!active() || !awaitingClock)return;
        awaitingClock=false;
        try{
            PlaybackState current=target.getPlaybackState();
            if(current!=null)stateChanged(current);
            if(!playing())return;
            if(clock.position()>OPENING && current!=null && current.getLastPositionUpdateTime()<started){
                // Solo han cambiado los metadatos. Se permite una pausa tras
                // verificar el título, pero no se mezcla con un reloj antiguo.
                clock.update(null);stalePosition=true;
            }
            if(holding() && turn.mixing && !turn.pausing)protect(turn);
            else if(!accepted && now!=null){ui.removeCallbacks(settle);ui.post(settle);}
        }catch(RuntimeException gone){stop("El reproductor ya no responde.",false);}
    };

    private void stateChanged(PlaybackState state){
        boolean wasPlaying=playing();
        PlaybackState old=playback;
        long previous=clock.position();
        boolean shifted=clock.update(state);
        if(state!=null && state.getLastPositionUpdateTime()>=started)stalePosition=false;
        playback=state;
        long id=state==null?UNKNOWN:state.getActiveQueueItemId();
        boolean moved=slot!=id;
        slot=id;
        boolean aligned=awaitingClock && running(state) && clock.position()<=OPENING;
        if(aligned){
            awaitingClock=false;ui.removeCallbacks(syncClock);
            if(!accepted && now!=null){ui.removeCallbacks(settle);ui.postDelayed(settle,turn!=null?80:STABLE);}
        }
        if(holding()){
            Turn t=turn;
            if(paused(state)){
                if(!paused(old)){ui.removeCallbacks(expire);ui.postDelayed(expire,IDLE);}
                if(t.pausing){
                    if(!t.samePause(state)){finish(false,false,"Se ha cambiado de pista o de posición.");return;}
                    t.pauseConfirmed=true;t.pausedAt=state.getPosition();
                    ui.removeCallbacks(t.ack);
                    if(t.ended){finish(true,true,"");return;}
                    if(!t.speaking)speak(t,false);
                }else if(t.mixing && (t.selfPaused || SystemClock.elapsedRealtime()-t.airedAt<900)){
                    // Algunas apps eligen pausar ante MAY_DUCK. Al abandonar
                    // el foco les corresponde reanudar, sin mandar otro PLAY.
                    t.selfPaused=true;ui.removeCallbacks(t.guard);
                }else{finish(false,false,"");return;}
                report();return;
            }
            if(t.speaking && t.mixing && !t.pausing && !t.selfPaused){
                if(playing()){
                    ui.removeCallbacks(expire);
                    boolean crossing=t.future && (moved || previous>10000 && clock.position()>=0 && clock.position()<4000);
                    if(crossing){
                        // La sesión puede renovar su índice antes del título.
                        t.crossing=true;ui.removeCallbacks(t.guard);
                        ui.removeCallbacks(t.gap);ui.postDelayed(t.gap,1200);
                    }else if(!t.crossing && (shifted || !wasPlaying || aligned)){
                        ui.removeCallbacks(t.gap);
                        if(previous>=0 && clock.position()>=0 && Math.abs(clock.position()-previous)>3500
                                && !(SystemClock.elapsedRealtime()-started<1800 && !t.future)){
                            finish(false,false,"");return;
                        }
                        protect(t);
                    }
                }else if(state!=null && (state.getState()==PlaybackState.STATE_BUFFERING ||
                        state.getState()==PlaybackState.STATE_CONNECTING)){
                    ui.removeCallbacks(t.guard);ui.removeCallbacks(t.gap);ui.postDelayed(t.gap,2500);
                }else{finish(false,false,"");return;}
                return;
            }
            if(playing() && t.pausing && !paused(old) && !t.pauseConfirmed)return;
            cancel(false);
        }
        if(!playing()){
            ui.removeCallbacks(settle);ui.removeCallbacks(ahead);
            if(turn!=null){
                disarm(turn);
                if(!turn.future && accepted)cancel(false);
            }
            if(old==null || wasPlaying){ui.removeCallbacks(expire);ui.postDelayed(expire,IDLE);}
        }else{
            ui.removeCallbacks(expire);
            if(!wasPlaying){
                if(!accepted && now!=null){
                    started=SystemClock.elapsedRealtime();
                    ui.removeCallbacks(settle);ui.postDelayed(settle,turn!=null?100:STABLE);
                }else scheduleAhead();
            }
            if((shifted || !wasPlaying) && accepted){
                if(turn!=null && turn.future && turn.ready)arm(turn);
                else if(turn==null && next==null && !linked && !failedAhead)scheduleAhead();
            }
        }
        if(moved && now!=null)upcoming();
        if(old!=null && state!=null && !moved && old.getState()==state.getState() && old.getActions()==state.getActions())return;
        report();
    }

    private boolean failedAhead;
    private void metadata(UniversalTrack track){
        if(now==null && track==null)return;
        if(now!=null && now.matches(track)){
            long duration=now.duration;
            now=track;
            if(duration!=now.duration && accepted && playing() && !holding()){
                if(turn!=null && turn.future && turn.ready)arm(turn);
                else if(turn==null)scheduleAhead();
            }
            report();return;
        }
        ui.removeCallbacks(settle);ui.removeCallbacks(ahead);
        ui.removeCallbacks(syncClock);awaitingClock=false;
        if(accepted)before=now;
        if(turn!=null){
            Turn t=turn;
            if(t.future && track==null){
                ui.removeCallbacks(t.launch);ui.removeCallbacks(t.guard);
                if(t.speaking){ui.removeCallbacks(t.gap);ui.postDelayed(t.gap,1600);}
            }else if(t.future && (t.bridge || t.song.matches(track))){
                t.future=false;t.crossing=false;t.song=track;
                ui.removeCallbacks(t.launch);ui.removeCallbacks(t.guard);ui.removeCallbacks(t.gap);
                if(t.pausing || t.selfPaused)cancel(false);
            }else cancel(false);
        }
        now=track;next=null;accepted=false;failedAhead=false;message="";stalePosition=false;
        started=SystemClock.elapsedRealtime();
        if(now!=null){
            if(before!=null && playing() && clock.position()>OPENING){
                awaitingClock=true;ui.postDelayed(syncClock,850);
            }
            upcoming();
            if(linked && (announced==null || announced.matches(now))){
                // Contar una sola vez, incluso si la voz ha cruzado el cambio.
                count();policy.heard(now.duration);
                if(turn!=null && turn.speaking){
                    if(playing())protect(turn);
                    else ui.postDelayed(turn.gap,2200);
                }else scheduleAhead();
            }else if(playing() && !awaitingClock)ui.postDelayed(settle,turn!=null?100:STABLE);
            linked=false;announced=null;
        }
        report();
    }
    private static RadioDJ.Song song(UniversalTrack track){return track==null?null:RadioDJ.Song.from(track.json());}
    private void upcoming(){
        List<MediaSession.QueueItem> items=null;
        try{items=target.getQueue();}catch(RuntimeException unavailable){}
        upcoming(items);
    }
    private void upcoming(List<MediaSession.QueueItem> items){
        UniversalTrack candidate=now==null?null:UniversalTrack.next(items,slot,now);
        if(next==null && candidate==null || next!=null && next.matches(candidate))return;
        next=candidate;failedAhead=false;
        if(holding() && turn.future && !turn.bridge && next!=null && !turn.song.matches(next)){
            try{
                if(now.matches(UniversalTrack.current(target.getMetadata())))finish(false,false,"");
            }catch(RuntimeException unavailable){finish(false,false,"");}
        }
        scheduleAhead();
    }
    // Las colas privadas no permiten conocer artista ni duración del siguiente.
    // La cadencia automática usa una pista neutra, sin enviarla al guionista.
    private boolean dueAhead(){
        return policy.due(song(now),next==null?new RadioDJ.Song(new JSONObject()):song(next));
    }
    private void scheduleAhead(){
        ui.removeCallbacks(ahead);
        if(!playing() || !accepted || holding() || linked || now==null || failedAhead)return;
        if(turn!=null && (!turn.future || (turn.bridge?next==null:turn.song.matches(next))))return;
        if(turn==null && !dueAhead())return;
        long wait=1800;
        if(turn==null && next==null && now.duration>0){
            long left=clock.until(now.duration);
            long lead=slowVoice?190000:90000;
            if(left>lead){
                // Con una canción ya asentada, no esperar hasta el último minuto:
                // el oyente puede saltar al siguiente tema en cualquier momento.
                // En programas largos se conserva el plazo próximo al final.
                wait=now.duration>600000?left-lead:Math.min(20000,left-lead);
            }else if(left>=0 && left<12000)wait=80;
        }
        ui.postDelayed(ahead,wait);
    }
    private void anticipate(){
        if(!active() || !playing() || !accepted || holding() || now==null || linked)return;
        if(turn!=null){
            if(!turn.future || (turn.bridge?next==null:turn.song.matches(next)))return;
            cancel(false);
        }
        if(dueAhead())prepare(now,next,false,next==null);
        else report();
    }
    private void count(){
        ui.removeCallbacks(settle);accepted=true;
        policy.add(now.duration);
    }
    private void accept(){
        if(!active() || !playing() || accepted || now==null)return;
        boolean due=policy.due(song(before),song(now));
        count();
        if(turn!=null && !turn.future){
            Turn t=turn;
            if((due || t.bridge) && early(playback)){
                if(t.ready)deliver(t);
                else ui.postDelayed(t.timeout,OPENING);
            }else{cancel(false);scheduleAhead();}
        }else if(due && early(playback) && pausable(playback)){
            prepare(before,now,false,false);
        }else{
            if(due && policy.played==1 && !early(playback))
                message="Puedes pedir una intervención con «Habla ahora».";
            scheduleAhead();
        }
        report();
    }
    // Una entrega reactiva nunca corta la música a mitad de una estrofa
    // por haber llegado tarde. El enlace anticipado no usa este límite.
    private boolean early(PlaybackState state){
        long time=SystemClock.elapsedRealtime();
        if(time-started>OPENING)return false;
        if(stalePosition && state!=null && state.getLastPositionUpdateTime()<started)return true;
        long position=state==null?-1:state.getPosition();
        if(position<0)return true;
        long stamp=state.getLastPositionUpdateTime();
        if(running(state) && stamp>0)position+=(long)(Math.max(0,time-stamp)*Math.max(0,state.getPlaybackSpeed()));
        return position<=OPENING;
    }

    private final class Turn {
        final UniversalTrack outgoing;
        UniversalTrack song;
        final boolean manual,bridge;
        boolean future,ready,pausing,speaking,mixing,decoded,selfPaused,crossing,ended,pauseConfirmed;
        long pauseSlot=UNKNOWN,pausedAt=-1,airedAt,entry=-1;
        UniversalCues.Marks from=UniversalCues.Marks.NONE,to=UniversalCues.Marks.NONE;
        byte[] bytes;
        int duration;
        String text="";
        MediaPlayer player;
        final SessionGain gain=new SessionGain();
        AudioFocusRequest focus;
        final Runnable timeout=()->{
            if(this==turn)finish(speaking,false,"Se ha omitido la intervención.");
        };
        final Runnable launch=()->{if(this==turn)launch(this);};
        final Runnable guard=()->{if(this==turn)protect(this);};
        final Runnable gap=()->{if(this==turn)finish(false,false,"");};
        final Runnable ack=()->{
            if(this!=turn)return;
            // Solo una comprobación al expirar el plazo por si la fuente
            // actualizó el estado sin enviar el callback.
            try{
                PlaybackState s=target.getPlaybackState();
                if(paused(s) && samePause(s)){stateChanged(s);return;}
            }catch(RuntimeException ignored){}
            finish(false,false,"El reproductor no confirmó la pausa.");
        };
        Turn(UniversalTrack song,boolean manual,boolean bridge){
            this.song=song;this.manual=manual;this.bridge=bridge;
            future=bridge || song!=now;outgoing=future?now:null;
        }
        boolean samePause(PlaybackState state){
            if(state==null)return false;
            long actual=state.getActiveQueueItemId();
            if(pauseSlot!=UNKNOWN && actual!=UNKNOWN && pauseSlot!=actual)return false;
            return pausedAt<0 || state.getPosition()<0 || Math.abs(pausedAt-state.getPosition())<2000;
        }
        long last(){return from.matches(outgoing==null?0:outgoing.duration)?from.lastMs:-1;}
        long first(){return song!=null && (future || to.matches(song.duration))?to.firstMs:-1;}
        long left(){
            if(!speaking)return duration;
            try{return Math.max(0,duration-player.getCurrentPosition());}
            catch(RuntimeException ignored){return Math.max(0,duration-(SystemClock.elapsedRealtime()-airedAt));}
        }
    }

    private void loadCues(Turn t){
        if(t.manual)return;
        t.from=t.to=UniversalCues.Marks.NONE;
        if(t.future)cues.request(t.outgoing,online,marks->{
            if(t!=turn || !t.future || t.speaking)return;
            t.from=marks;if(t.ready)arm(t);
        });
        if(t.song!=null)cues.request(t.song,online,marks->{
            if(t!=turn || t.speaking)return;
            t.to=marks;if(t.future && t.ready)arm(t);
        });
    }
    private void prepare(UniversalTrack previous,UniversalTrack track,boolean manual,boolean bridge){
        if(!allowed())return;
        Turn t=turn=new Turn(track,manual,bridge);
        message="";loadCues(t);report();
        if(!t.future && !manual)ui.postDelayed(t.timeout,Math.max(1,OPENING-(SystemClock.elapsedRealtime()-started)));
        RadioDJ.ExternalResult result=new RadioDJ.ExternalResult(){
            public void failed(String reason){if(t==turn)finish(false,false,reason);}
            public void ready(byte[] bytes,int durationMs,String script){
                if(t!=turn)return;
                t.bytes=bytes;t.duration=durationMs;t.text=script;t.ready=true;
                if(t.future)arm(t);
                else if(accepted)deliver(t);
                report();
            }
        };
        if(bridge)studio.externalBridge(previous.json(),Math.max(0,policy.played-1),result);
        else studio.externalPrepare(previous==null?null:previous.json(),track.json(),
                Math.max(0,policy.played-(t.future?0:1)),result);
    }

    // Un único aviso para abrir el decodificador y otro para el instante de
    // entrada. Un salto, cambio de ritmo o pausa invalida ambos.
    private void arm(Turn t){
        ui.removeCallbacks(t.launch);
        if(t!=turn || !t.future || !t.ready || !playing() || holding() || now==null || !now.matches(t.outgoing))return;
        t.entry=clock.entry(now.duration,t.last(),t.first(),t.duration);
        long when=clock.until(t.entry>=0?t.entry:now.duration);
        if(when<0 || now.duration<=0 || clock.position()>=now.duration){disarm(t);report();return;}
        if(when>DECODE_LEAD+500 && t.player!=null)disarm(t);
        if(t.player==null)ui.postDelayed(t.launch,Math.max(0,when-DECODE_LEAD));
        else if(t.decoded && t.entry>=0)ui.postDelayed(t.launch,when);
        report();
    }
    private void disarm(Turn t){
        ui.removeCallbacks(t.launch);
        if(t.speaking || t.pausing || t.player==null)return;
        ui.removeCallbacks(t.timeout);
        t.gain.reset();
        try{t.player.release();}catch(RuntimeException ignored){}
        t.player=null;t.decoded=false;
    }
    private void launch(Turn t){
        if(!t.future){deliver(t);return;}
        if(!playing() || holding() || now==null || !t.outgoing.matches(now))return;
        if(t.player==null){decode(t);return;}
        if(!t.decoded || t.entry<0 || !clock.reliable())return;
        try{
            PlaybackState state=target.getPlaybackState();
            if(!running(state) || !pausable(state) || !safe(t))return;
            // Verificar la cola en el último momento evita anunciar un tema
            // que acaba de desaparecer por aleatorio o por un salto.
            if(!t.bridge){
                UniversalTrack confirmed=UniversalTrack.next(target.getQueue(),state.getActiveQueueItemId(),now);
                if(!t.song.matches(confirmed)){disarm(t);return;}
            }
            if(state.getLastPositionUpdateTime()>0 && state.getLastPositionUpdateTime()>=started)
                clock.update(state);
            if(!clock.reliable())return;
            if(clock.until(t.entry)>0){arm(t);return;}
            if(clock.until(now.duration)<500)return;
            speak(t,true);
        }catch(RuntimeException unavailable){disarm(t);}
    }
    private void decode(Turn t){
        if(t.player!=null || t.bytes==null)return;
        try{
            MediaPlayer player=t.player=new MediaPlayer();
            player.setAudioAttributes(attributes);
            player.setDataSource(new RadioDJ.MemoryAudio(t.bytes));
            player.setOnPreparedListener(mp->{
                if(t!=turn || mp!=t.player)return;
                ui.removeCallbacks(t.timeout);
                t.decoded=true;t.gain.set(mp,voiceDb,1f);
                if(t.future)arm(t);
                else if(accepted)deliver(t);
            });
            player.setOnCompletionListener(mp->{
                if(t!=turn || mp!=t.player)return;
                if(t.pausing && !t.pauseConfirmed){t.ended=true;return;}
                finish(true,true,"");
            });
            player.setOnErrorListener((mp,what,extra)->{
                if(t==turn && mp==t.player)finish(true,false,"No se pudo reproducir la voz.");return true;
            });
            ui.removeCallbacks(t.timeout);ui.postDelayed(t.timeout,5000);
            player.prepareAsync();
        }catch(Exception invalid){if(t==turn)finish(false,false,"No se pudo abrir la voz.");}
    }

    private void deliver(Turn t){
        if(t!=turn || t.future || !t.ready || !accepted || !playing() || holding() || !t.song.matches(now))return;
        if(!t.decoded){decode(t);return;}
        try{
            PlaybackState s=target.getPlaybackState();
            if(!running(s) || !pausable(s) || !safe(t) || !t.manual && !early(s)){
                finish(false,false,"Se ha pasado la entrada. Sigue la música.");return;
            }
            ui.removeCallbacks(t.timeout);
            if(!t.manual && t.first()>0 && clock.until(t.first())>1100)speak(t,true);
            else pauseForVoice(t,s);
        }catch(RuntimeException refused){if(t==turn)finish(false,false,"No se pudo pausar la música.");}
    }

    private void pauseForVoice(Turn t,PlaybackState s){
        if(t!=turn || t.pausing || t.selfPaused)return;
        if(!running(s) || !pausable(s) || !safe(t)){finish(false,false,"");return;}
        t.pauseSlot=awaitingClock || stalePosition?UNKNOWN:s.getActiveQueueItemId();t.pausing=true;
        ui.removeCallbacks(t.guard);
        ui.removeCallbacks(t.ack);ui.postDelayed(t.ack,PAUSE_WAIT);
        target.getTransportControls().pause();
        report();
    }

    // Si la voz no cabe, se retiene el último instante instrumental antes
    // del cambio (o la intro si está identificada). Solo se devuelve PLAY a
    // la misma sesión, pista y posición en la que Ondia solicitó la pausa.
    private void protect(Turn t){
        ui.removeCallbacks(t.guard);
        if(t!=turn || !t.speaking || !t.mixing || t.pausing || t.selfPaused || t.crossing || now==null || !playing())return;
        if(awaitingClock && !t.future && t.first()>1200)return;
        long available=t.future?clock.until(now.duration):clock.until(t.first());
        if(t.future && t.first()>900 && available>=0){
            // Si el próximo corte tiene intro, volver a calcular al recibir
            // sus metadatos y comprobar la duración de la versión real.
            if(available>0){
                ui.postDelayed(t.guard,available+160);
                return;
            }
        }
        if(available>=0 && t.left()+120<=available)return;
        if(available>GUARD+50){
            ui.postDelayed(t.guard,available-GUARD);return;
        }
        try{
            PlaybackState s=target.getPlaybackState();
            if(!running(s))return;
            if(!safe(t)){
                // Ya puede estar sonando la nueva canción sin callback aún.
                UniversalTrack current=UniversalTrack.current(target.getMetadata());
                if(t.future && current!=null && !current.matches(now))metadata(current);
                else finish(false,false,"");
                return;
            }
            pauseForVoice(t,s);
        }catch(RuntimeException gone){if(t==turn)finish(false,false,"");}
    }
    private boolean safe(Turn t){
        UniversalTrack expected=t.future?t.outgoing:t.song;
        if(expected==null || !active() || !UniversalAccess.allowed(context) || audio.getMode()!=AudioManager.MODE_NORMAL
                || remote(target.getPlaybackInfo()) || !expected.matches(UniversalTrack.current(target.getMetadata())))return false;
        List<MediaController> list=sessions.getActiveSessions(UniversalAccess.component(context));
        if(list==null || otherPlaying(list))return false;
        for(MediaController c:list)if(same(c,target))return true;
        return false;
    }
    private void speak(Turn t,boolean mix){
        try{
            PlaybackState state=target.getPlaybackState();
            if(!(mix?running(state):paused(state) && playable(state) && t.samePause(state)) || !safe(t)){
                finish(true,false,"El reproductor cambió antes de la locución.");return;
            }
            if(!mix){t.pauseConfirmed=true;t.pausedAt=state.getPosition();}
            int focus=mix?AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_MAY_DUCK:AudioManager.AUDIOFOCUS_GAIN_TRANSIENT;
            t.focus=new AudioFocusRequest.Builder(focus)
                .setAudioAttributes(attributes)
                .setWillPauseWhenDucked(true)
                .setOnAudioFocusChangeListener(change->{
                    if(t==turn && change<0)finish(false,false,"Otra aplicación ha tomado el audio.");
                },ui).build();
            if(audio.requestAudioFocus(t.focus)!=AudioManager.AUDIOFOCUS_REQUEST_GRANTED){
                t.focus=null;finish(true,false,"El audio está ocupado.");return;
            }
            if(t!=turn)return;
            t.player.start();t.speaking=true;t.mixing=mix;t.airedAt=SystemClock.elapsedRealtime();
            if(t.future){linked=true;announced=t.song;}
            else policy.heard(now.duration);
            ui.removeCallbacks(t.timeout);ui.postDelayed(t.timeout,Math.min(180000L,Math.max(5000L,t.duration+3500L)));
            if(mix)protect(t);
            report();
        }catch(RuntimeException failed){if(t==turn)finish(true,false,"No se pudo reproducir la voz.");}
    }
    private void cancel(boolean resume){dispose(resume,false);}
    private void dispose(boolean resume,boolean complete){
        Turn t=turn;
        if(t==null)return;
        turn=null;
        cues.clear();
        ui.removeCallbacks(t.timeout);ui.removeCallbacks(t.launch);ui.removeCallbacks(t.guard);
        ui.removeCallbacks(t.ack);ui.removeCallbacks(t.gap);
        if(t.player!=null){
            t.gain.reset();
            try{t.player.release();}catch(RuntimeException ignored){}
        }
        if(t.focus!=null)try{audio.abandonAudioFocusRequest(t.focus);}catch(RuntimeException ignored){}
        if(t.speaking)studio.externalHeard(complete);else studio.externalCancel();
        if(resume && t.pausing)try{
            PlaybackState state=target.getPlaybackState();
            if(paused(state) && playable(state) && t.samePause(state) && safe(t))target.getTransportControls().play();
        }catch(RuntimeException ignored){}
    }
    private void finish(boolean resume,boolean complete,String note){
        boolean forecast=turn!=null && turn.future;
        if(forecast && !turn.speaking)failedAhead=true;
        dispose(resume,complete);
        message=note;
        if(!playing()){ui.removeCallbacks(expire);ui.postDelayed(expire,IDLE);}
        else if(!forecast)scheduleAhead();
        report();
    }
    private String timing(){
        if(!active() || now==null)return "";
        if(turn!=null){
            if(turn.speaking)return turn.pausing || turn.selfPaused?"La música espera a que termine el DJ.":"Voz sobre la música";
            if(turn.future){
                String kind=turn.bridge?"Despedida":"Presentación";
                if(!turn.ready)return "Preparando la "+kind.toLowerCase(java.util.Locale.ROOT)+" con antelación.";
                if(turn.entry<0)return kind+" lista para el cambio de canción.";
                long s=(turn.entry+999)/1000;
                return kind+" prevista en "+(s/60)+":"+(s%60<10?"0":"")+(s%60)+" · final instrumental estimado";
            }
        }
        if(linked)return "Enlace emitido";
        if(!failedAhead && accepted && dueAhead())return next==null?"El DJ preparará una despedida para el cambio de tema.":"El DJ preparará el próximo tema.";
        return "";
    }
    private String phase(){
        if(turn!=null && turn.speaking && turn.mixing && !turn.pausing && !turn.selfPaused)return "mixing";
        if(!active())return "off";
        if(holding())return turn.speaking?"speaking":"pausing";
        if(!playing())return "paused";
        if(now==null)return "waiting";
        if(turn!=null)return turn.future && turn.ready?"ready":"preparing";
        return "listening";
    }
    private void report(){
        if(!visible || closed)return;
        JSONObject status=new JSONObject();
        JSONArray devices=new JSONArray();
        for(Map.Entry<String,MediaController> entry:choices.entrySet())try{
            MediaController c=entry.getValue();
            PlaybackState state=c.getPlaybackState();
            UniversalTrack song=UniversalTrack.current(c.getMetadata());
            JSONObject device=new JSONObject();
            boolean remote=remote(c.getPlaybackInfo());
            put(device,"id",entry.getKey());put(device,"name",label(c));
            put(device,"remote",remote);put(device,"available",!remote && supported(state));
            put(device,"playing",running(state));put(device,"title",song==null?"":song.title);
            put(device,"artist",song==null?"":song.artist);
            devices.put(device);
        }catch(RuntimeException invalid){}
        put(status,"access",access);put(status,"active",active());put(status,"devices",devices);
        put(status,"name",name);put(status,"title",now==null?"":now.title);put(status,"artist",now==null?"":now.artist);
        put(status,"nextTitle",next==null?"":next.title);put(status,"nextArtist",next==null?"":next.artist);
        put(status,"phase",phase());put(status,"message",message);put(status,"playing",playing());
        put(status,"timing",timing());
        put(status,"canPrev",has(PlaybackState.ACTION_SKIP_TO_PREVIOUS));
        put(status,"canNext",has(PlaybackState.ACTION_SKIP_TO_NEXT));
        put(status,"canToggle",!holding() && supported(playback));
        put(status,"canRequest",now!=null && playing() && pausable(playback) && (turn==null || turn.future));
        put(status,"canSkip",turn!=null && (!turn.future || turn.speaking) && (!turn.pausing || turn.speaking));
        put(status,"voiceText",holding() && turn.speaking?turn.text:"");
        String text=status.toString();
        if(!text.equals(lastReport)){lastReport=text;host.show(status);}
    }
}
