package es.ivsu.ondia;

import android.content.Context;
import android.media.AudioAttributes;
import android.media.MediaDataSource;
import android.media.MediaPlayer;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.speech.tts.TextToSpeech;
import android.speech.tts.UtteranceProgressListener;
import android.speech.tts.Voice;
import android.util.Base64;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.nio.file.Files;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.BitSet;
import java.util.Calendar;
import java.util.Collections;
import java.util.Locale;
import java.util.Random;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

/**
 * Un único propietario del audio hablado, independiente del reproductor musical.
 * Al cambiar de canción solo puede salir al aire un clip que ya esté preparado.
 * El guion, la voz y la decodificación se adelantan sin parar la música.
 * Todas las decisiones sobre los reproductores se serializan en el hilo del servicio.
 */
public final class RadioDJ {
    java.util.function.Supplier<MediaPlayer> players=MediaPlayer::new;
    public interface Listener {
        void onAir(boolean active, String text);
        void onInfo(String message);
        void onHold(boolean value, String label);
        void onIdle();
        default void onWarm(String label){}
        default void onDiscard(){}
        default void onPlan(){}
        default void onTapeSkip(){onHold(false,"");}
        default void onCastVoice(byte[] audio,int duration,String text){}

    }

    interface ExternalResult {
        void ready(byte[] audio,int durationMs,String script);
        void failed(String reason);
    }

    private static final long STABLE_MS = 1800;
    static final int LOOKAHEAD=12;
    private static final long PREP_LIMIT_MS=70000L;
    private static final Locale ES = Locale.forLanguageTag("es-ES");
    private final AudioAttributes speech = new AudioAttributes.Builder()
            .setUsage(AudioAttributes.USAGE_MEDIA)
            .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH).build();

    private final Listener listener;
    private final Context appContext;
    private final Piper piper;
    private final LocalRender local;
    private final Handler ui = new Handler(Looper.getMainLooper());
    private final ExecutorService worker = Executors.newFixedThreadPool(2);
    private final ArrayList<Voice> localVoices = new ArrayList<>();
    private final Random random = new Random();
    private final Policy policy = new Policy(random);
    private final ArrayDeque<Long> directCalls=new ArrayDeque<>();
    private final ArrayDeque<String> recent = new ArrayDeque<>();
    private final Booth booth = new Booth(random);
    private final Stories stories;
    private boolean held,castOutput;

    // En Cast por pistas el reproductor de voz se prepara para validar la
    // duración y el formato. Solo el receptor tiene permiso para arrancarlo.
    void castOutput(boolean remote){castOutput=remote;}
    // No consumir el turno ni anotar un guion que el receptor rechaza.
    void castVoiceStarted(){
        if(castOutput && held && active!=null && !onAir)live(active);
    }
    void finishCastVoice(boolean complete){
        if(castOutput && (held || pendingTape()))silence(complete);
    }
    private int voiceDb=6;
    private boolean ducked,voiceBoostWarning;
    private void voiceLevel(Spot spot){
        if(spot==null || !spot.ready || spot.player==null)return;
        boolean ok=spot.level.set(spot.player,voiceDb,spot.attack*(ducked?.25f:1f));
        if(!ok && spot==active && !voiceBoostWarning){
            voiceBoostWarning=true;
            listener.onInfo("Esta salida no admite el refuerzo de voz. El DJ conserva su volumen original.");
        }
    }
    void duck(boolean value){
        ducked=value;
        voiceLevel(active);
    }
    /** Solo una presentación automática que ya ha arrancado puede usar una
     * intro. Nunca se calcula el tiempo a partir de la longitud del guion. */
    int autoRemainingMs(){
        if(!held || active==null || active.manual || active.preview || active.player==null)return -1;
        try{
            int duration=active.player.getDuration(),at=active.player.getCurrentPosition();
            return at>=0 && duration>at?duration-at:-1;
        }catch(RuntimeException ignored){return -1;}
    }
    void endOverlap(){if(held && active!=null && !active.manual)silence();}
    private final Feedback feedback=new Feedback();
    private String sourceUrl = "", sourceTitle = "";
    boolean holding() {return held || pendingTape();}
    /** Consulta sin consumir turnos ni pedir audio. Reservar la entrada incluso
     * si el sintetizador está terminando de preparar la próxima presentación. */
    boolean reserveIntro(){
        if(active!=null || holding())return true;
        if(!settings.enabled || next==null || released)return false;
        if(tapeDir!=null)return storedClip(next)!=null;
        return !accepted || policy.due(now,next);
    }
    boolean readyForOutro(){
        return !castOutput && !released && playing && accepted && settings.enabled && active==null && !held
                && ahead!=null && ahead.ready && ahead.player!=null && !ahead.rolling
                && ahead.matches(now,next) && (ahead.stored?storedClip(next)!=null:policy.due(now,next));
    }

    // Arrancar antes de soltar la canción. Si falla start(), no hay que
    // reconstruir la cola ni recuperar la posición de la pista saliente.
    boolean openOutro(JSONObject previous,JSONObject incoming){
        if(!readyForOutro() || !Song.sameSlot(now,Song.from(previous)) ||
                !Song.sameSlot(next,Song.from(incoming)))return false;
        try{
            ahead.attack=.38f;
            voiceLevel(ahead);
            ahead.player.start();
            ahead.rolling=true;
            return true;
        }catch(RuntimeException refused){discardAhead();return false;}
    }
    private boolean pendingTape(){return active!=null && active.waitingForFile && !held;}
    String studio(){
        if(!settings.enabled || released)return "";
        if(onAir)return "air";
        if(active!=null)return "manual";
        if(ahead!=null)return ahead.ready?"ready":"planning";
        return "";
    }
    boolean previewPending(){return active!=null && active.preview;}
    String sourceUrl() {return sourceUrl;}
    String sourceTitle() {return sourceTitle;}
    private void hold(Spot spot) {
        if(held)return;
        held=true;
        listener.onHold(true,spot.label());
    }

    private Settings settings = new Settings(new JSONObject());
    private TextToSpeech tts;
    private Song[] path=new Song[0];
    private Song last, now, next;
    private boolean released, ttsLoaded, playing, accepted, onAir;
    private long started, lastWarning;
    private String warning = "";
    private Spot ahead, active, external;
    private final Runnable accept = this::acceptTrack;
    private final Runnable prepare = this::prepareNext;
    private final Runnable timeout = this::timedOut;

    RadioDJ(Context context, Listener listener, Piper piper) {
        this(context,listener,piper,true);
    }
    private RadioDJ(Context context, Listener listener, Piper piper,boolean withTts) {
        this.appContext=context.getApplicationContext();
        this.piper=piper;
        this.local=new LocalRender(context);
        this.listener = listener;
        stories = new Stories(context);
        if(!withTts){ttsLoaded=true;return;}
        try {
            tts = new TextToSpeech(context.getApplicationContext(),
                    result -> ui.post(() -> loaded(result)));
        } catch (RuntimeException e) {
            ttsLoaded = true;
        }
    }

    private void loaded(int result) {
        if (released) return;
        ttsLoaded = true;
        try {
            if (result == TextToSpeech.SUCCESS && tts != null) {
                tts.setAudioAttributes(speech);
                tts.setOnUtteranceProgressListener(new UtteranceProgressListener() {
                    @Override public void onStart(String id) {}
                    @Override public void onDone(String id){finished(id,true);}
                    @Override public void onError(String id){finished(id,false);}
                    @Override public void onStop(String id,boolean interrupted){finished(id,false);}
                    private void finished(String id,boolean success){
                        ui.post(()->{if(!released)local.event(id,success);});
                    }
                });
                Set<Voice> available = tts.getVoices();
                if (available != null) for (Voice v : available) {
                    if (v == null || v.isNetworkConnectionRequired() || v.getLocale() == null ||
                            !"es".equals(v.getLocale().getLanguage())) continue;
                    Set<String> features = v.getFeatures();
                    if (features != null && features.contains(TextToSpeech.Engine.KEY_FEATURE_NOT_INSTALLED)) continue;
                    localVoices.add(v);
                }
                Collections.sort(localVoices, (a, b) -> {
                    int c = rank(a) - rank(b);
                    if (c == 0) c = a.getLocale().getCountry().compareTo(b.getLocale().getCountry());
                    if (c == 0) c = b.getQuality() - a.getQuality();
                    return c == 0 ? a.getName().compareTo(b.getName()) : c;
                });
            }
        } catch (RuntimeException badEngine) { localVoices.clear(); }
        listener.onInfo("");
        if(active!=null && active.waitingForTts)renderLocal(active);
        else if(ahead!=null && ahead.waitingForTts)renderLocal(ahead);
        else if(external!=null && external.waitingForTts)renderLocal(external);
    }

    public void refreshVoices(){
        if(!released && tapeDir==null && ttsLoaded && tts!=null){
            localVoices.clear();
            loaded(TextToSpeech.SUCCESS);
        }
    }
    private static int rank(Voice v) { return "ES".equals(v.getLocale().getCountry()) ? 0 : 1; }

    /** Un identificador vacío selecciona automáticamente la primera voz de la lista. */
    public JSONArray voices() {
        JSONArray list = new JSONArray();
        String previous = null;
        int n = 0;
        for (Voice voice : localVoices) {
            String country = voice.getLocale().getDisplayCountry(ES);
            if (country.isEmpty()) country = "Español";
            if (!country.equals(previous)) n = 0;
            previous = country;
            try {
                list.put(new JSONObject().put("id", voice.getName())
                        .put("label", country + " · Voz " + (++n)));
            } catch (JSONException ignored) {}
        }
        return list;
    }

    boolean sameConfiguration(JSONObject config){return new Settings(config).same(settings);}

    public void configure(JSONObject config) {
        if (released || config == null) return;
        int nextGain=RadioMix.voice(config.optInt("djGain",6));
        if(nextGain!=voiceDb){
            voiceDb=nextGain;
            voiceLevel(active);
            voiceLevel(ahead);
        }
        Settings s = new Settings(config);
        if (s.same(settings)) return;
        boolean newSession = s.enabled != settings.enabled;
        boolean newCadence = !s.sameCadence(settings);
        // En modo viaje solo importan el volumen y el interruptor de voz.
        // Cambiar el guionista o el motor no interrumpe un archivo ya grabado.
        boolean keepTape=tapeDir!=null && !newSession;
        if(!keepTape){externalCancel();silence();discardAhead();}
        if(settings.neural && !settings.omni && (!s.neural || s.omni || settings.kokoro!=s.kokoro))piper.idle();
        settings = s;
        boothSettings();
        if (newSession || newCadence) policy.configure(s.mode, s.interval, s.min, s.max, newSession);
        if (newSession) {
            recent.clear();
            feedback.reset();
            booth.reset();
        }
        if(keepTape)return;
        ui.removeCallbacks(accept);
        if (s.enabled && playing && now != null) {
            if (!accepted && elapsed() < STABLE_MS) ui.postDelayed(accept, STABLE_MS - elapsed());
            else {
                // Activar el DJ a mitad de canción no interrumpe al cantante.
                if (!accepted || newSession) countTrack();
                scheduleNext();
            }
        }
    }

    private void boothSettings(){
        booth.setPersona(settings.persona);
        booth.setLength(settings.length);
        booth.setSoul(settings.soul);
    }

    /** Solo para comienzos de pista. Para levantar una pausa se usa resume(). */
    public void onTrack(JSONObject previous, JSONObject current, JSONObject upcoming, boolean first, long initialPosition) {
        if (released) return;
        stop();
        last = first ? null : Song.from(previous);
        now = Song.from(current);
        next=Song.from(upcoming);
        path=next==null?new Song[0]:new Song[]{next};
        started=SystemClock.elapsedRealtime();
        accepted=false;
        playing=now!=null;
        if(first){
            discardAhead();
            policy.reset();feedback.reset();recent.clear();booth.reset();
        }
        if(tapeDir!=null){
            // Los tiempos y turnos del viaje ya se decidieron al prepararlo.
            accepted=true;
            if(playing && settings.enabled && initialPosition==0)playStored(false);
            return;
        }

        // Una única decisión en el límite entre temas. Una entrega posterior nunca
        // abre el micrófono por su cuenta, ni siquiera si solo falta decodificar.
        if(ahead!=null && Song.sameSlot(ahead.song,now)){
            Spot spot=ahead;
            ahead=null;
            if(playing && settings.enabled && initialPosition==0 && spot.ready &&
                    spot.matches(last,now) && policy.due(last,now)){
                active=spot;
                startReady(spot);
            }else spot.cancel();
        }
        // El receptor confirma el arranque en musicStarted. El tiempo de
        // abrir la conexión y cargar la pista no equivale a una escucha.
        if(!castOutput && playing && settings.enabled && !held)ui.postDelayed(accept, STABLE_MS);
    }

    public void setUpcoming(JSONObject upcoming) {
        Song changed=Song.from(upcoming);
        if(Song.sameSlot(next,changed))return;
        next=changed;
        path=next==null?new Song[0]:new Song[]{next};
        if(ahead!=null && !ahead.matches(now,next))discardAhead();
        scheduleNext();
    }

    /** Copia acotada de la cola efectiva, desde la siguiente pista. */
    void horizon(JSONArray upcoming){
        if(released)return;
        Song[] items=new Song[Math.min(LOOKAHEAD,upcoming.length())];
        for(int i=0;i<items.length;i++)items[i]=Song.from(upcoming.optJSONObject(i));
        path=items;
        next=items.length==0?null:items[0];
        if(ahead!=null){
            boolean valid=false;
            Song previous=now;
            for(Song item:items){
                if(ahead.matches(previous,item)){valid=true;break;}
                previous=item;
            }
            if(!valid)discardAhead();
        }
        scheduleNext();
    }

    /** Prueba explícita de voz sin enviar datos de la canción ni afectar al intervalo. */
    static final String CASTING = "Llevo desde las once con esta canción en la cabeza. A ver cuánto te dura a ti.";
    static final String LARA = "Llevo toda la mañana tarareando este estribillo. A ver cuánto te dura a ti.";
    public void preview() { preview(null); }
    boolean laraSample(){return active!=null && active.laraSample;}
    void cancelLara(){if(laraSample())silence();}

    // Muestras incluidas en la app. Comparten la preparación y el foco de audio
    // de las locuciones, sin activar un proveedor ni cambiar la voz elegida.
    void preview(java.util.concurrent.Callable<byte[]> sample) {preview(sample,false);}
    void preview(java.util.concurrent.Callable<byte[]> sample,boolean lara) {
        if (released) return;
        if(tapeDir!=null){
            listener.onInfo("Sal de la sesión sin conexión para probar otra voz.");
            return;
        }
        if (active != null && active.preview) {
            listener.onInfo(onAir ? "La prueba está sonando." : "Preparando la prueba de voz.");
            return;
        }
        if (sample==null && settings.cloud && settings.studio==null && !settings.eleven && !settings.enabled) {
            listener.onInfo("Activa el DJ para probar esta voz.");
            return;
        }
        if (sample==null && settings.cloud && !settings.connected()) {
            listener.onInfo(settings.eleven?"Elige una voz de ElevenLabs y guarda su clave en Ajustes.":
                    settings.mag?"Añade tu clave de Magnific en Ajustes.":"Configura OpenAI en el móvil o en el servidor.");
            return;
        }
        silence();
        discardAhead();
        Spot spot=active=new Spot(null,null,null,true,true,0);
        if(sample==null){plan(spot);return;}
        spot.laraSample=lara;
        spot.error="No se pudo reproducir la muestra de "+(lara?"OmniVoice.":"Kokoro.");
        listener.onPlan();
        ui.postDelayed(spot.deadline,PREP_LIMIT_MS);
        spot.future=worker.submit(()->{
            try{
                byte[] audio=sample.call();
                if(!spot.cancelled)ui.post(()->received(spot,lara?LARA:CASTING,audio));
            }catch(Exception e){
                if(!spot.cancelled)ui.post(()->fail(spot,spot.error));
            }
        });
    }

    public void request() {
        if (released) return;
        if (!settings.enabled) { listener.onInfo("Activa el DJ para pedir una intervención."); return; }
        if (now == null || !playing) { listener.onInfo("Pon una canción para que el DJ pueda presentarla."); return; }
        if(tapeDir!=null){
            if(active!=null)listener.onInfo("El DJ ya está preparando o leyendo esta intervención.");
            else playStored(true);
            return;
        }
        if (active != null && active.manual && !active.preview) {
            listener.onInfo(onAir ? "El DJ ya está hablando." : "El DJ está preparando su intervención.");
            return;
        }
        ui.removeCallbacks(accept);
        if (!accepted) countTrack();
        silence();
        discardAhead();
        active=new Spot(last,now,next,false,true,policy.played);
        plan(active);
    }

    /** Cierra el micrófono manteniendo el transporte. También libera la música
     * cuando el usuario decide saltarse un archivo que aún está cargando. */
    void silenceNow(){if(!released)silence();}

    /** Interrumpe el audio y cancela las tareas diferidas, sin repetir el anuncio al reanudar. */
    public void stop() {
        playing = false;
        externalCancel();
        ui.removeCallbacks(accept);
        ui.removeCallbacks(prepare);
        silence();
        // La precarga ya solicitada queda disponible, pero no puede sonar por sí sola.
    }

    public void resume() {
        if (released || now == null || playing) return;
        playing = true;
        if (!settings.enabled) return;
        if (!accepted) {
            started = SystemClock.elapsedRealtime();
            if(!castOutput)ui.postDelayed(accept, STABLE_MS);
        } else scheduleNext();
    }

    /** Ajusta la ventana tras un seek o al restaurar la posición desde disco. */
    public void syncPosition(long ms) {
        if (released || !playing || now == null) return;
        started=SystemClock.elapsedRealtime()-Math.max(0L,ms);
        if (accepted) scheduleNext();
    }

    public void release() {
        if (released) return;
        released = true;settings=new Settings(new JSONObject());
        stop();
        discardAhead();
        worker.shutdownNow();
        local.close();
        if (tts != null) {
            try { tts.shutdown(); } catch (RuntimeException ignored) {}
            tts = null;
        }
        ui.removeCallbacksAndMessages(null);
    }

    private long elapsed() { return Math.max(0, SystemClock.elapsedRealtime() - started); }

    private void countTrack() {
        policy.add(now.duration);
        accepted = true;
    }

    private void acceptTrack() {
        if (released || !playing || !settings.enabled || accepted || now == null) return;
        countTrack();
        scheduleNext();
    }

    /** Se activa únicamente al volver al audio de la canción, incluso tras una
     * presentación. La duración hablada no adelanta el reloj de la música. */
    void musicStarted(long position){
        if(!playing || released)return;
        ui.removeCallbacks(accept);
        syncPosition(position);
        if(!accepted && settings.enabled)ui.postDelayed(accept,STABLE_MS);
    }

    private void scheduleNext(){
        ui.removeCallbacks(prepare);
        if(released || held || active!=null || !playing || !accepted || !settings.enabled || now==null)return;
        if(tapeDir!=null){warmStored();return;}
        int idx=policy.nextIndex(now,path);
        if(ahead!=null){
            if(idx>=0 && ahead.matches(idx==0?now:path[idx-1],path[idx]))return;
            discardAhead();
        }
        // Un breve margen para encadenar saltos o terminar de reordenar una lista.
        if(idx>=0)ui.postDelayed(prepare,settings.cloud?600:180);
    }

    private void prepareNext(){
        if(released || tapeDir!=null || held || active!=null || ahead!=null || !playing || !accepted ||
                !settings.enabled || now==null)return;
        int i=policy.nextIndex(now,path);
        if(i<0)return;
        // No adelantar información del tema posterior a una entrada automática.
        // Así solo depende de las dos canciones que unen el corte.
        ahead=new Spot(i==0?now:path[i-1],path[i],null,false,false,policy.played+i);
        plan(ahead);
    }

    void discardAhead(){
        ui.removeCallbacks(prepare);
        Spot old=ahead;
        ahead=null;
        if(old!=null){old.cancel();listener.onPlan();}
    }

    /** Instancia dedicada al DJ universal. La aplicación que pone la música
     * conserva el transporte. Solo el servicio decide si emite la voz preparada.
     * Peticiones, cancelaciones y entregas se serializan en el hilo principal. */
    void externalPrepare(JSONObject previous,JSONObject track,int played,ExternalResult result){
        externalPrepare(previous,track,played,result,false);
    }

    // Con la cola privada se conoce la canción saliente. Su despedida se
    // puede escribir y locutar mientras suena, sin adivinar quién vendrá.
    void externalBridge(JSONObject current,int played,ExternalResult result){
        externalPrepare(null,current,played,result,true);
    }

    private void externalPrepare(JSONObject previous,JSONObject track,int played,ExternalResult result,boolean bridge){
        externalCancel();
        if(released || result==null)return;
        Spot spot=external=new Spot(Song.from(previous),Song.from(track),null,false,false,Math.max(0,played));
        spot.delivery=result;
        spot.bridge=bridge;
        ui.post(()->{
            if(external!=spot)return;
            if(!settings.enabled){fail(spot,"El DJ está desactivado.");return;}
            if(spot.song==null){fail(spot,"Faltan los datos de la canción.");return;}
            if(playing || ahead!=null || active!=null || tapeDir!=null){
                fail(spot,"La cabina ya está en uso.");return;
            }
            if(settings.missingStudio || settings.synthesized() && !settings.connected()){
                fail(spot,"Revisa la configuración de la voz en Mi DJ.");return;
            }
            try{plan(spot);}
            catch(RuntimeException e){fail(spot,"No se pudo preparar la presentación.");}
        });
    }

    void externalCancel(){
        Spot old=external;
        external=null;
        if(old!=null){old.delivery=null;old.cancel();}
    }

    /** Confirmar solo después de oír la voz, también si se cortó a mitad. */
    void externalHeard(boolean completed){
        Spot spot=external;
        if(spot==null || spot.delivery!=null)return;
        policy.hasSpoken=true;
        stories.heard(spot.fact);
        rememberSpot(spot,completed);
        externalCancel();
    }

    private boolean valid(Spot spot){
        if(released || spot.cancelled)return false;
        if(spot==external)return spot.delivery!=null;
        return (tapeDir!=null)==spot.stored && (spot.export==null || !spot.export.cancelled) && (spot==ahead || spot==active);
    }

    // El historial de la cabina se copia antes de salir del hilo principal.
    // Solo se confirma una escucha al reproducirla, nunca durante la previsión.
    private void plan(Spot spot){
        if(tapeDir!=null || !valid(spot))return;
        listener.onPlan();
        ui.postDelayed(spot.deadline,(settings.omni || settings.studio!=null)?180000L:PREP_LIMIT_MS);
        if(spot.preview){synthesize(spot);return;}
        spot.variety=settings.variety();
        final Booth copy=booth.snapshot(ScriptVariety.memory(spot.variety));
        final String previous=recent.peekLast();
        copy.setLength(feedback.forSpot(settings.length,spot.manual));
        final Settings prefs=settings;
        final boolean first=!policy.hasSpoken;
        final JSONObject available=spot.bridge?null:stories.find(spot.song,random);
        spot.future=worker.submit(()->{
            if(spot.cancelled)return;
            try{
                spot.write(copy,prefs,available,first);
                for(int retry=0;retry<3&&previous!=null&&previous.equalsIgnoreCase(spot.plan.local);retry++)
                    spot.write(copy,prefs,available,first);
                if(!spot.cancelled)ui.post(()->{if(valid(spot))synthesize(spot);});
            }catch(RuntimeException failure){
                if(!spot.cancelled)ui.post(()->fail(spot,"No se pudo preparar el guion."));
            }
        });
    }

    private void synthesize(Spot spot){
        if(tapeDir!=null || !valid(spot))return;
        if(spot.export!=null && settings.synthesized() && !settings.connected()){
            fail(spot,"Comprueba la conexión y la configuración de la voz del DJ.");return;
        }
        if(settings.synthesized() && settings.connected() || !settings.synthesized() && settings.writer && !spot.preview)fetch(spot);
        else renderLocal(spot);
    }

    // Los títulos y guiones pueden contener corchetes. Solo la app añade indicaciones interpretativas.
    static String forMagnific(String text,String model,String style,String kind){
        String line=text.replace('[','(').replace(']',')').trim();
        if("turbo".equals(model))return line;
        if("Enérgico".equals(style) && ("block".equals(kind)||"short".equals(kind)))return "[excited] "+line;
        if("Nocturno".equals(style) && "story".equals(kind))return line.replaceFirst("\\. +(?=\\p{Lu})",". [pause 0.5s] ");
        return line;
    }
    private void externalVoice(Spot spot,Settings s,JSONObject body){
        if(s.studio!=null)spot.studioRequest=new StudioVoice.Request();
        if(s.eleven)spot.elevenRequest=new ElevenVoice.Request();
        if(s.writer && !spot.preview)spot.writerRequest=new DirectVoice.Writer();
        spot.future=worker.submit(()->{
            if(spot.cancelled || Thread.currentThread().isInterrupted())return;
            try{
                JSONObject script=null;
                if(spot.writerRequest!=null){
                    String cacheKey=ScriptVariety.key(body);
                    String reused=s.scripts.reuse(spot.variety,cacheKey,body.getJSONArray("recent"));
                    if(reused!=null)script=new JSONObject().put("text",reused);
                    else try{
                        if("openai".equals(s.selectedWriter)){
                            spot.writerRequest.limits=s.accounts.observer("openai")::observe;
                            script=s.accounts.measure("openai","scripts",()->spot.writerRequest.compose(s.personal,body,false));
                        }else script=s.accounts.compose(s.selectedWriter,s.key(s.selectedWriter),body);
                        if(!spot.cancelled&&!s.privateText(script.getString("text")))s.scripts.save(spot.variety,cacheKey,script.getString("text"));
                    }catch(Exception failure){
                        if(spot.cancelled || Thread.currentThread().isInterrupted())return;
                        // No se lee un intento de noticia o anécdota que carece de fuente.
                        if(spot.research)throw failure;
                        String hint=failure instanceof DirectVoice.Failure||failure instanceof AIHTTP.Problem?
                                failure.getMessage():"No se pudo consultar al guionista.";
                        ui.post(()->{if(valid(spot))info(hint+" Se usará el guion local.");});
                    }
                }
                if(spot.cancelled || Thread.currentThread().isInterrupted())return;
                if(spot.bridge && script!=null && Soul.badBridge(script.optString("text"),body))script=null;
                final String spoken=spot.preview?CASTING:script!=null?clean(script.optString("text"),415):spot.plan.local;
                final String link=script==null?"":script.optString("sourceUrl","");
                final String reference=script==null?"":clean(script.optString("sourceTitle"),130);
                if(spoken.trim().isEmpty() || spot.research && !link.startsWith("https://"))throw new IllegalArgumentException();
                final String kind=spot.preview?"short":spot.plan.kind;
                byte[] audio;
                if(s.privateText(spoken))throw new AIHTTP.Problem(0,"El guion contiene datos privados.");
                if(!s.cloud){
                    ui.post(()->{
                        if(!valid(spot))return;
                        spot.scriptOverride=spoken;
                        if(spot.research){spot.webUrl=link;spot.webTitle=reference;}
                        if(s.neural)fetch(spot);else renderLocal(spot);
                    });
                    return;
                }else if(s.cloudVoice){
                    audio=s.accounts.speak(s.engine,s.key(s.engine),s.voice,spoken,
                            StudioVoice.delivery(s.dialect,s.expression,s.style,s.persona,kind),s.voicePace);
                }else if(s.direct){
                    audio=s.accounts.measure("openai","voices",()->Base64.decode(
                            DirectVoice.generate(s.personal,body,spoken).getString("audio"),Base64.DEFAULT));
                }else if(s.eleven){
                    audio=spot.elevenRequest.generate(s.elevenKey,spoken,s.elevenModel,s.elevenVoice);
                }else if(s.studio!=null){
                    String direction=s.studioDirect?StudioVoice.delivery(s.dialect,s.expression,s.style,s.persona,kind):"";
                    audio=spot.studioRequest.generate(s.studio,spoken,s.studioVoice,s.studioModel,s.voicePace,direction);
                }else{
                    String line=forMagnific(spoken,s.magModel,s.style,kind);
                    audio=MagnificVoice.generate(s.magKey,line,s.magModel,s.magVoice,s.stability/100.0,s.magSpeed/100.0);
                }
                if(!spot.cancelled)ui.post(()->{
                    if(!valid(spot))return;
                    if(spot.research){spot.webUrl=link;spot.webTitle=reference;}
                    spot.error=s.cloudVoice||s.direct?"No se pudo reproducir el audio del proveedor.":s.eleven?"No se pudo reproducir la voz de ElevenLabs.":
                            s.studio!=null?"No se pudo reproducir la voz del estudio.":"No se pudo reproducir la voz que ha enviado Magnific.";
                    received(spot,spoken,audio);
                });
            }catch(Exception e){
                if(spot.cancelled || Thread.currentThread().isInterrupted())return;
                String reason=(e instanceof AIHTTP.Problem || e instanceof ElevenVoice.Failure || e instanceof MagnificVoice.Failure || e instanceof StudioVoice.Failure || e instanceof DirectVoice.Failure)?
                      e.getMessage():s.cloudVoice||s.direct?"No se pudo preparar la voz. Revisa Cuentas y consumo.":s.eleven?"No se pudo preparar la voz de ElevenLabs.":
                      s.studio!=null?"No se pudo preparar la voz del estudio.":"No se pudo preparar la voz de ElevenLabs. Revisa Magnific en Mi DJ.";
                ui.post(()->{if(valid(spot)){spot.error=reason;received(spot,"",null);}});
            }
        });
    }

    private void fetch(Spot spot) {
        final JSONObject body;
        final Settings s = settings;
        if(s.neural&&(!s.writer||spot.preview||spot.scriptOverride!=null)){
            final String spoken=spot.preview?(s.omni?"Son las once y sigo con esta canción en la cabeza.":CASTING):spot.scriptOverride!=null?spot.scriptOverride:spot.plan.local;
            final float pace=pace(spot)*s.neuralSpeed/100f;
            spot.future=worker.submit(()->{
                if(spot.cancelled || Thread.currentThread().isInterrupted())return;
                try{
                    byte[] audio=s.omni?OmniVoice.render(appContext,spoken,s.voice,Math.max(.8f,Math.min(1.2f,pace))):
                            s.kokoro?piper.renderKokoro(spoken,s.voice,pace):piper.render(spoken,"0".equals(s.voice)?0:1,pace);
                    if(!spot.cancelled)ui.post(()->received(spot,spoken,audio));
                }catch(Exception|LinkageError|OutOfMemoryError problem){
                    if(!spot.cancelled)ui.post(()->{
                        spot.error=s.omni?"No se pudo preparar OmniVoice. Revisa el modelo y la memoria disponible.":
                                "No se pudo sintetizar la voz descargada. Prueba de nuevo o selecciona Android.";
                        received(spot,"",null);
                    });
                }
            });
            return;
        }
        // En viajes se aprueba el número de intervenciones antes de descargar.
        // TapeRecorder no admite más de una petición por cada turno de ese plan.
        if(spot.export==null && (s.direct || s.cloudVoice || s.mag || s.eleven || s.writer && !spot.preview)){
            long nowMs=SystemClock.elapsedRealtime();
            while(!directCalls.isEmpty() && nowMs-directCalls.peekFirst()>=3600000L)directCalls.removeFirst();
            if(directCalls.size()>=40){spot.error="Has alcanzado el límite de 40 locuciones por hora.";fallback(spot);return;}
            directCalls.addLast(nowMs);
        }
        try {
            body = new JSONObject()
                    .put("previous", Song.json(spot.before))
                    .put("current", Song.json(spot.song))
                    .put("upcoming", Song.json(spot.after))
                    .put("voice", s.voice.isEmpty() ? "marin" : s.voice)
                    .put("dialect",s.dialect).put("expression",s.expression)
                    .put("voicePace",s.voicePace).put("voiceModel",s.voiceModel)
                    .put("style",s.style).put("persona",s.persona).put("station", spot.preview ? "" : s.station)
                    .put("listener", spot.preview ? "" : s.listener)
                    .put("slot", spot.preview || spot.export!=null ? "" : slot()).put("intent", spot.preview?"Prueba breve de voz.":spot.plan.intent)
                    .put("kind", spot.preview?"short":spot.plan.kind)
                    .put("length",spot.preview?"short":spot.plan.length)
                    .put("moment",spot.manual || spot.bridge?"now":"before").put("research",spot.research)
                    .put("fact",spot.fact==null?"":spot.fact.optString("fact"))
                    .put("recent", spot.preview ? new JSONArray() : recentScripts(s,spot.variety))
                    .put("played", spot.preview ? 0 : Math.max(0, spot.played - (spot.manual ? 1 : 0)))
                    .put("preview", spot.preview);
            // El servidor anterior entiende «now» y evita presentar el tema
            // como nuevo. El actualizado y los guionistas directos usan «outro».
            if(spot.bridge)body.put("outro",true);
            // En un guionista directo las reglas se aplican también a la vuelta de
            // una búsqueda, sin incluir la nota en el JSON que viaja al buscador.
            if(!spot.preview && !s.soul.isEmpty() && (s.direct || s.writer || !spot.research && !s.url.isEmpty()))
                body.put("soul",s.soul);
            if(spot.block!=null) body.put("blockLabel",spot.block.optString("label"))
                    .put("blockCount",spot.block.optInt("count"))
                    .put("blockReason",spot.block.optString("reason"));
        } catch (JSONException invalid) { fallback(spot);return; }
        if(s.direct || s.cloudVoice || s.writer || s.mag || s.eleven || s.studio!=null){externalVoice(spot,s,body);return;}
        spot.future = worker.submit(() -> {
            if (spot.cancelled || Thread.currentThread().isInterrupted()) return;
            try {
                JSONObject response = Net.post(s.url, s.token, "/v1/dj", body);
                if (spot.cancelled) return;
                String spoken = clean(response.optString("text", ""), 415);
                String encoded = response.optString("audio", "");
                if (spoken.isEmpty() || encoded.length() < 150 || encoded.length() > 3000000) {
                    throw new IllegalArgumentException();
                }
                if(!spot.preview){
                    // Compatibilidad con instalaciones antiguas del servidor.
                    String line=Soul.editorial(spoken,body);
                    boolean reject=Soul.from(s.soul).veto(line)||Soul.echo(s.soul,spoken)
                            || spot.bridge && Soul.badBridge(spoken,body);
                    JSONArray history=body.optJSONArray("recent");
                    for(int i=0;!reject&&history!=null&&i<history.length();i++)
                        reject=Soul.refrain(line,Soul.editorial(history.optString(i),body));
                    if(reject){
                        ui.post(()->{spot.error="El guion del servidor repetía una fórmula descartada.";received(spot,"",null);});
                        return;
                    }
                }
                final byte[] bytes = Base64.decode(encoded, Base64.DEFAULT);
                ui.post(() -> {
                    if(spot.research && !spot.cancelled) {
                        spot.webUrl=response.optString("sourceUrl","");
                        spot.webTitle=clean(response.optString("sourceTitle",""),130);
                        if(!spot.webUrl.startsWith("https://")) {received(spot,"",null);return;}
                    }
                    received(spot, spoken, bytes);
                });
            } catch (Exception error) {
                ui.post(() -> received(spot, "", null));
            }
        });
    }

    private JSONArray recentScripts(Settings s,String variety){
        // Los seis anteriores adicionales se comparan solo en el dispositivo.
        JSONArray scripts=new JSONArray();
        int start=Math.max(0,recent.size()-(s.url.isEmpty()?("fresh".equals(variety)?24:12):6));
        for(String line:recent)if(start--<=0)scripts.put(line);
        return scripts;
    }

    // Reutilizar la voz reservada al cambiar de altavoz, sin pedir otra
    // locución a la API. Una síntesis en curso usará la nueva fábrica.
    void output(java.util.function.Supplier<MediaPlayer> factory){
        players=factory;
        Spot slot=ahead;
        if(slot==null || slot.audio==null || slot.rolling)return;
        byte[] bytes=slot.audio;
        slot.unload();
        if(valid(slot))received(slot,slot.text,bytes);
    }

    private void received(Spot spot,String script,byte[] audio){
        if(!valid(spot))return;
        if(audio==null || audio.length==0){fallback(spot);return;}
        if(spot==external && (audio.length>TAPE_MAX || script.trim().isEmpty() || settings.privateText(script))){
            fail(spot,"La presentación del DJ no es válida.");return;
        }
        spot.text=script;
        try{
            spot.audio=audio;
            MediaPlayer mp=spot.player=players.get();
            mp.setAudioAttributes(speech);
            mp.setOnPreparedListener(p->{
                if(!valid(spot) || spot.player!=p || spot.ready)return;
                if(spot.export!=null || spot==external){
                    int duration=0;
                    try{duration=p.getDuration();}catch(RuntimeException ignored){}
                    if(duration<=0)fail(spot,"No se pudo comprobar la duración de la voz.");
                    else if(spot.export!=null)recorded(spot,audio,duration);
                    else{
                        // Soltar el decodificador antes de entregar los bytes.
                        // Solo conservamos el contexto para externalHeard().
                        ExternalResult delivery=spot.delivery;
                        spot.delivery=null;
                        ui.removeCallbacks(spot.deadline);
                        spot.unload();
                        delivery.ready(audio,duration,spot.text);
                    }
                    return;
                }
                spot.ready=true;
                voiceLevel(spot);
                ui.removeCallbacks(spot.deadline);
                spot.warmed=true;
                listener.onWarm(spot.label());
                if(!spot.manual)listener.onPlan();
                // En los saltos de viaje la canción espera brevemente al archivo local.
                if((spot.manual || spot.stored) && spot==active)startReady(spot);
            });
            mp.setOnCompletionListener(p->{if(spot==active && spot.player==p && onAir)silence(true);});
            mp.setOnErrorListener((p,what,extra)->{
                if(valid(spot) && spot.player==p){
                    if(held && spot==active){
                        if(spot.stored)info(spot.error);
                        silence();
                    }
                    else fallback(spot);
                }
                return true;
            });
            mp.setDataSource(new MemoryAudio(audio));
            mp.prepareAsync();
        }catch(Exception error){fallback(spot);}
    }

    private void startReady(Spot spot){
        if(active!=spot || !spot.ready || spot.player==null || spot.cancelled || onAir)return;
        try{
            if(castOutput){
                int duration=spot.player.getDuration();
                byte[] audio=spot.audio;
                if(audio==null || audio.length==0 || duration<=0){
                    fail(spot,"No se pudo preparar la voz para Cast.");
                    return;
                }
                // Ni start() local ni fundido. La locución permanece en
                // memoria hasta el FINISHED del receptor, incluso en pausa.
                spot.warmed=false;
                spot.unload();
                hold(spot);
                if(active==spot)listener.onCastVoice(audio,duration,spot.text);
                return;
            }
            // En una petición manual la pista ya suena. En un cambio automático
            // nadie debe esperar si el sistema rechaza arrancar el clip listo.
            if(spot.manual){spot.warmed=false;hold(spot);}
            voiceLevel(spot);
            if(!spot.rolling)spot.player.start();
            if(!spot.manual){spot.warmed=false;hold(spot);}
            live(spot);
            if(spot.rolling)ui.postDelayed(new Runnable(){
                int step;
                public void run(){
                    if(active!=spot || !onAir || spot.cancelled)return;
                    spot.attack=.38f+.62f*(++step/8f);
                    voiceLevel(spot);
                    if(step<8)ui.postDelayed(this,20);
                }
            },20);
        }catch(RuntimeException problem){if(spot.stored)info(spot.error);silence();}
    }

    private void fail(Spot spot,String message){
        if(!valid(spot))return;
        if(spot==external){
            ExternalResult delivery=spot.delivery;
            externalCancel();
            delivery.failed(message);
            return;
        }
        if(spot.export!=null){spot.export.fail(message);discardAhead();return;}
        info(message);
        if(spot==active)silence();
        else discardAhead();
    }

    private void fallback(Spot spot){
        if(!valid(spot))return;
        if(spot==external){
            fail(spot,spot.error.isEmpty()?"No se pudo preparar la voz elegida.":spot.error);
            return;
        }
        if(spot.stored || spot.export!=null){
            fail(spot,!spot.error.isEmpty()?spot.error:"No se pudo guardar la intervención del DJ.");
            return;
        }
        spot.unload();
        if(spot.local){
            fail(spot,"No se pudo preparar la voz de Android. Prueba otra voz.");
            return;
        }
        if(spot.preview){
            fail(spot,!spot.error.isEmpty()?spot.error:settings.neural?"Comprueba las voces descargadas en Ajustes.":
                "No se pudo probar la voz de OpenAI. Revisa la conexión y la configuración.");
            return;
        }
        info(spot.error.isEmpty()?"La voz elegida no está disponible. Se probará la voz local.":spot.error);
        // La alternativa también se sintetiza antes de tomar el micro.
        spot.webUrl=spot.webTitle="";
        renderLocal(spot);
    }

    private String previewText(){
        switch(settings.persona){
            case "canalla":return "¿Otra canción y nos vamos? Eso dijimos hace media hora. Venga, la última.";
            case "melomano":return "A veces, la mejor canción del disco está en la cara B. Hoy vamos a darle la vuelta.";
            case "sereno":return "Qué bien sienta bajar un poquito la luz. Yo me quedo por aquí, al otro lado.";
            default:return "Te iba a preguntar qué te apetece escuchar. Pero voy a arriesgarme. A ver si acierto.";
        }
    }
    private float pace(Spot spot){
        float rate="Nocturno".equals(settings.style)?.93f:"Enérgico".equals(settings.style)?1.055f:1f;
        if("sereno".equals(settings.persona))rate*=.95f;
        else if("canalla".equals(settings.persona))rate*=1.03f;
        if(spot.plan!=null){
            String kind=spot.plan.kind;
            if(spot.fact!=null || "story".equals(kind))rate-=.035f;
            else if("short".equals(kind) || "link".equals(kind))rate+=.025f;
            else if("joke".equals(kind))rate-=.015f;
            if("long".equals(spot.plan.length))rate-=.012f;
            if(spot.plan.local.endsWith("?"))rate-=.018f;
        }
        return rate;
    }

    private void renderLocal(Spot spot){
        if(tapeDir!=null || !valid(spot))return;
        spot.local=true;
        if(!ttsLoaded){spot.waitingForTts=true;return;}
        spot.waitingForTts=false;
        if(tts==null || localVoices.isEmpty()){
            fail(spot,"Instala una voz de español sin conexión en los ajustes de síntesis de voz de Android.");
            return;
        }
        Voice chosen=localVoices.get(0);
        if(!settings.synthesized())for(Voice v:localVoices){
            if(v.getName().equals(settings.voice)){chosen=v;break;}
        }
        String text=spot.preview?previewText():spot.scriptOverride!=null?spot.scriptOverride:spot.plan.local;
        local.render(tts,chosen,text,pace(spot),"Nocturno".equals(settings.style)?.95f:1f,
                audio->received(spot,text,audio));
    }

    private void watchdog(long delay) {
        ui.removeCallbacks(timeout);
        ui.postDelayed(timeout, delay);
    }

    private void timedOut(){
        if(active!=null && onAir)silence();
    }

    private void live(Spot spot) {
        if (active != spot || onAir) return;
        if(!held) {silence();return;}
        sourceUrl=spot.fact!=null?spot.fact.optString("sourceUrl",""):spot.cancelled?"":spot.webUrl;
        sourceTitle=spot.fact!=null?spot.fact.optString("sourceTitle",""):spot.cancelled?"":spot.webTitle;
        if(!sourceUrl.startsWith("https://")){sourceUrl="";sourceTitle="";}
        onAir = true;
        if (!spot.preview && !spot.stored) {
            if(!accepted)countTrack();
            policy.heard(now.duration);
            stories.heard(spot.fact);
            if (!policy.due(now, next)) discardAhead();
            scheduleNext();
        }
        if(!castOutput){
            long guard=43000L;
            try{guard=Math.max(guard,spot.player.getDuration()+5000L);}catch(RuntimeException ignored){}
            watchdog(guard);
        }
        listener.onAir(true, spot.text);
    }

    private static void remember(ArrayDeque<String> queue, String item, int limit) {
        if (item == null || item.isEmpty()) return;
        queue.addLast(item);
        while (queue.size() > limit) queue.removeFirst();
    }

    // Si interrumpes al DJ, acorta la próxima entrada automática en modo Natural.
    // Las pruebas y las preparaciones canceladas no influyen en la sesión.
    static final class Feedback {
        private boolean cut;
        void reset(){cut=false;}
        void end(boolean complete){cut=!complete;}
        String forSpot(String length,boolean manual){
            return cut && !manual && "auto".equals(length)?"short":length;
        }
    }
    private void rememberSpot(Spot spot,boolean complete){
        feedback.end(complete);
        remember(recent,clean(spot.text,415),24);
        booth.heard(spot.plan,spot.text);
    }
    private void silence(){silence(false);}
    private void silence(boolean complete) {
        ui.removeCallbacks(timeout);
        boolean skip=pendingTape() && playing && !released;
        if(onAir && active!=null && !active.preview && !active.stored){
            // Si se salta una coletilla también se ha oído el inicio. No se
            // memorizan las precargas que no llegaron a sonar.
            rememberSpot(active,complete);
        }
        boolean pending=active!=null && !onAir;
        if (active != null) active.cancel();
        active = null;
        if(pending)listener.onPlan();
        if (onAir) {
            onAir = false;
            listener.onAir(false, "");
        }
        if(held){
            held=false;
            listener.onHold(false,"");
        }else if(skip){
            listener.onTapeSkip();
        }else {
            if(playing && accepted)scheduleNext();
            if(!playing)listener.onIdle();
        }
    }

    private void info(String text) {
        long time = SystemClock.elapsedRealtime();
        if (!warning.equals(text) || time - lastWarning > 90000 || (active != null && active.manual)) {
            lastWarning = time;
            warning = text;
            listener.onInfo(text);
        }
    }

    private final class Spot {
        final Song before, song, after;
        final boolean preview, manual;
        final JSONObject block;
        final int played;
        Booth.Plan plan;
        TapeJob export;
        ExternalResult delivery;
        boolean bridge;
        boolean stored,waitingForFile;
        String storedLabel="";
        JSONObject fact;
        boolean research,ready,waitingForTts,local,warmed,laraSample;
        boolean rolling;
        float attack=1;
        String webUrl="",webTitle="",text="",error="";
        MediaPlayer player;
        byte[] audio;
        final SessionGain level=new SessionGain();
        Future<?> future;
        StudioVoice.Request studioRequest;
        ElevenVoice.Request elevenRequest;
        DirectVoice.Writer writerRequest;
        String scriptOverride,variety="balanced";
        volatile boolean cancelled;
        final Runnable deadline=()->fail(this,"El DJ no ha llegado a tiempo. La música continúa.");

        Spot(Song before,Song song,Song after,boolean preview,boolean manual,int played){
            this.before=before;this.song=song;this.after=after;
            this.preview=preview;this.manual=manual;this.played=played;
            block=song==null || manual || song.block==null || song.block.optInt("count")<2 ? null:song.block;
        }
        String label(){return stored?storedLabel:block==null?"":block.optString("label");}

        void write(Booth booth,Settings settings,JSONObject available,boolean first){
            booth.context(before);
            boolean online=settings.research && song!=null && !song.demo && !song.artist.isEmpty();
            if(preview)plan=null;
            else if(bridge)plan=booth.bridge(song,settings.style,settings.listener);
            else if(block!=null && available!=null && !"Minimalista".equals(settings.style)
                    && random.nextInt("stories".equals(settings.bias)?2:3)==0)
                plan=booth.blockStory(block.optString("label"),block.optString("reason"),block.optInt("count"),song,available.optString("fact"));
            else if(block!=null)plan=booth.block(block.optString("label"),block.optString("reason"),block.optInt("count"),
                    song,settings.style,manual,settings.listener);
            else plan=booth.plan(before,song,first,manual,settings.style,settings.station,settings.listener,
                    available==null?"":available.optString("fact"),online,settings.bias,played,export!=null?"":slot());
            fact=plan!=null && available!=null && ("story".equals(plan.kind) ||
                    block!=null && plan.local.contains(available.optString("fact")))?available:null;
            research=online && fact==null && plan!=null && "story".equals(plan.kind);
        }

        boolean matches(Song a, Song b) { return (stored || Song.same(a, before)) && Song.sameSlot(b, song); }
        void unload(){
            audio=null;
            ready=false;
            level.reset();
            MediaPlayer old=player;
            player=null;
            if(old!=null)try{old.release();}catch(RuntimeException ignored){}
            if(warmed){warmed=false;listener.onDiscard();}
        }
        void cancel(){
            if(cancelled)return;
            cancelled=true;
            ui.removeCallbacks(deadline);
            if(future!=null)future.cancel(true);
            if(writerRequest!=null)writerRequest.cancel();
            if(elevenRequest!=null)elevenRequest.cancel();
            if(studioRequest!=null)studioRequest.cancel();
            if(local)RadioDJ.this.local.cancel();
            unload();
        }
    }

    // El manifiesto de un viaje solo contiene clips por índice. Nunca guarda
    // ajustes de proveedores, referencias al servidor ni objetos de la biblioteca.
    private File tapeDir;
    private JSONObject tapeClips;
    private static final int TAPE_MAX=12*1024*1024;
    private static String tapeName(int i){return "dj-"+i+".audio";}

    /** Se activa también con clips vacíos. Así una sesión de solo música
     * nunca intenta reconstruir una voz por la red. */
    void tape(File dir,JSONObject clips){
        if(released)return;
        stop();discardAhead();
        tapeDir=dir;tapeClips=dir==null?null:clips;
        last=now=next=null;path=new Song[0];accepted=false;
        policy.reset();feedback.reset();recent.clear();booth.reset();
        sourceTitle=sourceUrl="";
    }

    private JSONObject storedClip(Song song){
        if(tapeClips==null || song==null || song.tapeIndex<0)return null;
        JSONObject clip=tapeClips.optJSONObject(Integer.toString(song.tapeIndex));
        if(clip==null || !tapeName(song.tapeIndex).equals(clip.optString("file")))return null;
        return clip;
    }

    private void playStored(boolean manual){
        JSONObject clip=storedClip(now);
        if(clip==null){
            if(manual)listener.onInfo("Esta canción no tiene una intervención guardada.");
            return;
        }
        if(!manual && ahead!=null && ahead.matches(last,now)){
            active=ahead;ahead=null;
            if(active.ready)startReady(active);
            else active.waitingForFile=true;
            return;
        }
        discardAhead();
        active=new Spot(last,now,null,false,manual,0);
        active.waitingForFile=!manual;
        loadStored(active,clip);
    }

    private void warmStored(){
        for(Song item:path){
            JSONObject clip=storedClip(item);
            if(clip==null)continue;
            if(ahead!=null && ahead.matches(null,item))return;
            discardAhead();
            ahead=new Spot(null,item,null,false,false,0);
            loadStored(ahead,clip);
            return;
        }
        discardAhead();
    }

    private void loadStored(Spot spot,JSONObject clip){
        spot.stored=true;
        spot.storedLabel=clean(clip.optString("label",""),128);
        spot.error="No se ha podido reproducir una intervención guardada.";
        String text=clean(clip.optString("text",""),900);
        File file=new File(tapeDir,tapeName(spot.song.tapeIndex));
        ui.postDelayed(spot.deadline,3000);
        spot.future=worker.submit(()->{
            if(spot.cancelled)return;
            try{
                long size=file.length();
                if(size<=0 || size>TAPE_MAX || Files.isSymbolicLink(file.toPath()))throw new IOException();
                byte[] audio=Files.readAllBytes(file.toPath());
                if(audio.length!=size)throw new IOException();
                if(!spot.cancelled)ui.post(()->received(spot,text,audio));
            }catch(IOException|RuntimeException e){
                if(!spot.cancelled)ui.post(()->fail(spot,spot.error));
            }
        });
    }

    /** Proyección exacta para la pantalla de confirmación y para la descarga.
     * El azar de la frecuencia tiene su propia semilla, independiente del guion. */
    private static BitSet tapeTurns(Settings prefs,JSONArray tracks,long seed){
        BitSet turns=new BitSet(tracks.length());
        if(!prefs.enabled)return turns;
        Policy clock=new Policy(new Random(seed));
        clock.configure(prefs.mode,prefs.interval,prefs.min,prefs.max,true);
        Song prev=null;
        for(int i=0;i<tracks.length();i++){
            Song song=Song.from(tracks.optJSONObject(i));
            if(song==null)continue;
            boolean speak=clock.due(prev,song);
            clock.add(song.duration);
            if(speak){turns.set(i);clock.heard(song.duration);}
            prev=song;
        }
        return turns;
    }
    static BitSet tripTurns(JSONObject options,JSONArray tracks,long seed){
        return tapeTurns(new Settings(options),tracks,seed);
    }
    static int tapeCount(JSONObject options,JSONArray tracks,long seed){
        return tripTurns(options,tracks,seed).cardinality();
    }

    /** Una petición en curso. El decodificador confirma el audio antes de
     * escribirlo. Se ejecuta la misma cadena de guion y voz que en directo. */
    private static final class TapeJob {
        final CountDownLatch finished=new CountDownLatch(1);
        final int index;
        volatile boolean cancelled;
        String text,label,error;
        int ms;
        byte[] bytes;
        TapeJob(int index){this.index=index;}
        void fail(String reason){
            error=reason;finished.countDown();
        }
    }

    /** Se usa en el trabajador de descarga, nunca en el hilo del reproductor.
     * El servicio puede cancelar con close() incluso con una petición en curso. */
    static final class TapeRecorder implements AutoCloseable {
        private final Handler ui=new Handler(Looper.getMainLooper());
        private final Context app;
        private final Piper piper;
        private final Settings prefs;
        private final JSONArray tracks;
        private final BitSet turns;
        private int lastIndex=-1;
        private volatile boolean closed;
        private TapeJob pending;
        private RadioDJ deck; // Solo desde el hilo principal.
        TapeRecorder(Context context,Piper piper,JSONObject options,JSONArray tracks,long seed){
            this.app=context.getApplicationContext();this.piper=piper;
            prefs=new Settings(options);this.tracks=tracks;
            turns=tapeTurns(prefs,tracks,seed);
        }
        // El reintento conserva el guion horario original aunque haya cambiado
        // la duración medida de un tema o el modo de frecuencia del DJ.
        TapeRecorder(Context context,Piper piper,JSONObject options,JSONArray tracks,JSONArray indices){
            this.app=context.getApplicationContext();this.piper=piper;
            prefs=new Settings(options);this.tracks=tracks;
            turns=new BitSet(tracks.length());
            if(prefs.enabled && indices!=null)for(int n=0;n<indices.length();n++){
                int i=indices.optInt(n,-1);
                if(i>=0 && i<tracks.length() && tracks.optJSONObject(i)!=null)turns.set(i);
            }
        }
        JSONArray indices(){
            JSONArray result=new JSONArray();
            for(int i=turns.nextSetBit(0);i>=0;i=turns.nextSetBit(i+1))result.put(i);
            return result;
        }
        int count(){return turns.cardinality();}
        boolean due(int i){return i>=0 && turns.get(i);}

        private void begin(TapeJob job){
            if(closed || job.cancelled)return;
            try{
                if(deck==null){
                    deck=new RadioDJ(app,new Listener(){
                        public void onAir(boolean value,String text){}
                        public void onInfo(String text){}
                        public void onHold(boolean value,String label){}
                        public void onIdle(){}
                    },piper,!prefs.synthesized());
                    deck.settings=prefs;
                    deck.boothSettings();
                }
                int i=job.index;
                Song prev=i>0?Song.from(tracks.optJSONObject(i-1)):null;
                Song song=Song.from(tracks.optJSONObject(i));
                if(song==null){job.fail("No se encontró la pista para el DJ.");return;}
                Spot s=deck.ahead=deck.new Spot(prev,song,null,false,false,i);
                s.export=job;
                deck.plan(s);
            }catch(RuntimeException e){
                if(deck!=null)deck.discardAhead();
                job.fail("No se pudo iniciar la grabación del DJ.");
            }
        }
        JSONObject record(int i,File dir)throws IOException{
            if(Looper.myLooper()==Looper.getMainLooper())throw new IOException("La grabación requiere un hilo de descarga.");
            if(Thread.currentThread().isInterrupted())throw new IOException("Grabación del DJ cancelada.");
            if(dir==null || !dir.isDirectory())throw new IOException("Falta la carpeta de la sesión.");
            TapeJob job=new TapeJob(i);
            File target=new File(dir,tapeName(i));
            synchronized(this){
                if(closed || !due(i) || i<=lastIndex || pending!=null || target.exists())
                    throw new IOException("Turno de DJ no disponible.");
                pending=job;lastIndex=i;
            }
            File part=null;
            try{
                ui.post(()->begin(job));
                if(!job.finished.await(190,TimeUnit.SECONDS)){
                    close();throw new IOException("La grabación del DJ ha tardado demasiado.");
                }
                if(closed || job.cancelled)throw new IOException("Grabación del DJ cancelada.");
                if(job.error!=null)throw new IOException(job.error);
                if(job.bytes==null)throw new IOException("La grabación del DJ está vacía.");
                JSONObject result=new JSONObject().put("file",target.getName()).put("ms",job.ms)
                        .put("text",job.text).put("label",job.label);
                part=File.createTempFile("dj-", ".part",dir);
                try(FileOutputStream out=new FileOutputStream(part)){out.write(job.bytes);out.getFD().sync();}
                synchronized(this){
                    if(closed || job.cancelled || Thread.currentThread().isInterrupted())
                        throw new IOException("Grabación del DJ cancelada.");
                    if(!part.renameTo(target))throw new IOException("No se pudo guardar la voz del DJ.");
                }
                return result;
            }catch(InterruptedException e){
                close();Thread.currentThread().interrupt();throw new IOException("Grabación del DJ cancelada.");
            }catch(JSONException e){
                throw new IOException("No se pudo guardar la información del DJ.");
            }finally{
                if(part!=null)part.delete();
                synchronized(this){pending=null;}
            }
        }
        @Override public synchronized void close(){
            if(closed)return;
            closed=true;
            if(pending!=null){pending.cancelled=true;pending.finished.countDown();}
            ui.post(()->{if(deck!=null){deck.release();deck=null;}});
        }
    }
    private void recorded(Spot spot,byte[] audio,int duration){
        TapeJob job=spot.export;
        String text=clean(spot.text,900),label=clean(spot.label(),128);
        String combined=text+" "+label;
        if(job.cancelled){discardAhead();return;}
        if(text.isEmpty() || audio.length>TAPE_MAX || settings.privateText(combined)){
            fail(spot,"No se pudo guardar esta intervención del DJ.");return;
        }
        remember(recent,clean(text,415),24);
        booth.heard(spot.plan,text);
        stories.heard(spot.fact);
        policy.hasSpoken=true;
        job.text=text;job.label=label;job.bytes=audio;job.ms=duration;
        discardAhead();job.finished.countDown();
    }

    private static String slot() {
        int hour = Calendar.getInstance().get(Calendar.HOUR_OF_DAY);
        return hour < 6 ? "madrugada" : hour < 12 ? "mañana" : hour < 15 ? "mediodía" :
                hour < 21 ? "tarde" : "noche";
    }

    private static String clean(String value, int limit) {
        String s = value == null ? "" : value.replaceAll("[\\p{Cntrl}\\s]+", " ").trim();
        if (s.length() <= limit) return s;
        return s.substring(0, Character.isHighSurrogate(s.charAt(limit - 1)) ? limit - 1 : limit).trim();
    }

    /** Estado independiente de Android, para poder simular sesiones enteras en la JVM. */
    static final class Policy {
        final Random random;
        String mode = "smart";
        int interval = 3, min = 2, max = 5, goal = 3;
        boolean hasSpoken;
        int played, since, previousGap, drift;
        long duration;

        Policy(Random r) { random = r; }

        void configure(String mode, int interval, int min, int max, boolean fresh) {
            this.mode = mode;
            this.interval = clamp(interval);
            this.min = clamp(min);
            this.max = Math.max(this.min, clamp(max));
            if (fresh) reset();
            else roll();
        }

        private int clamp(int n) { return Math.min(100, Math.max(1, n)); }
        private void roll() {
            goal = min + random.nextInt(max - min + 1);
            // Decidir una sola vez. Preparación y salida a antena deben coincidir.
            drift="smart".equals(mode) && previousGap>=3 ? random.nextInt(3) : 0;
        }
        void reset() {
            played = since = previousGap = 0;
            duration = 0;
            hasSpoken = false;
            roll();
        }

        void add(long ms) {
            played++;
            since++;
            duration += estimate(ms);
        }

        private long estimate(long ms) { return ms > 0 ? Math.min(ms, 3600000L) : 180000L; }

        void heard(long ms) {
            previousGap = hasSpoken ? Math.max(0, since - 1) : 0;
            since = 1;
            duration = estimate(ms);
            hasSpoken = true;
            roll();
        }

        /** Consulta pura para que precarga y cambio real de pista lleguen a la misma decisión. */
        boolean due(Song a,Song b){return due(a,b,since,duration);}

        // Proyecta la primera entrada posible sin consumir el turno ni volver a
        // elegir el intervalo aleatorio. Al llegar se comprueban las escuchas reales.
        int nextIndex(Song current,Song[] upcoming){
            Song before=current;
            int n=since;long ms=duration;
            for(int i=0;i<Math.min(LOOKAHEAD,upcoming.length);i++){
                Song target=upcoming[i];
                if(target==null)break;
                if(due(before,target,n,ms))return i;
                before=target;n++;ms+=estimate(target.duration);
            }
            return -1;
        }

        private boolean due(Song a,Song b,int since,long duration){
            if (b == null) return false;
            if (b.inBlocks) return b.block!=null;
            if (!hasSpoken) return true;
            if ("fixed".equals(mode)) return since >= interval;
            if ("random".equals(mode)) return since >= goal;
            if (since < 2 || Song.same(a, b)) return false;
            if (since >= 6) return true;
            boolean familiar = Song.sameArtist(a, b);
            boolean sameAlbum = familiar && !a.album.isEmpty() && a.album.equalsIgnoreCase(b.album);
            int threshold = sameAlbum ? 4 : familiar ? 3 : 2;
            if (previousGap > 0 && previousGap <= 2) threshold++;
            if (b.duration > 0 && b.duration < 45000L) threshold++;
            if (duration < 150000L) threshold++;
            if (duration >= 720000L) threshold--; else threshold+=drift;
            return since >= Math.max(2, threshold);
        }
    }

    static final class Song {
        final String id, title, artist, album;
        final int tapeIndex;
        final long duration;
        final boolean inBlocks, demo;
        final JSONObject block;

        Song(JSONObject o) {
            id = o.optString("id", "");
            tapeIndex=o.optInt("_tapeIndex",-1);
            inBlocks=o.optBoolean("inBlocks"); block=o.optJSONObject("block");
            demo="demo".equals(o.optString("src"));
            String t = clean(o.optString("title", ""), 160);
            title = t.isEmpty() ? "este tema" : t;
            artist = label(o.optString("artist", ""));
            album = label(o.optString("album", ""));
            duration = Math.max(0, o.optLong("duration", 0));
        }

        static Song from(JSONObject o) { return o == null ? null : new Song(o); }

        private static String label(String s) {
            s = clean(s, 160);
            return s.matches("(?iu)^(<unknown>|unknown( artist| album)?|desconocido|(artista|álbum|album) desconocido|null)$") ? "" : s;
        }

        static boolean same(Song a, Song b) {
            if (a == b) return true;
            if (a == null || b == null) return false;
            return a.id.equals(b.id) && a.title.equals(b.title) && a.artist.equals(b.artist) && a.album.equals(b.album);
        }

        static boolean sameSlot(Song a,Song b){
            return a==b || same(a,b) && a.tapeIndex==b.tapeIndex && a.inBlocks==b.inBlocks && String.valueOf(a.block).equals(String.valueOf(b.block));
        }
        static boolean sameArtist(Song a, Song b) {
            return a != null && b != null && !a.artist.isEmpty() && a.artist.equalsIgnoreCase(b.artist);
        }

        static Object json(Song song) throws JSONException {
            if (song == null) return JSONObject.NULL;
            return new JSONObject().put("title", song.title).put("artist", song.artist).put("album", song.album);
        }
    }

    private static final class Settings {
        final boolean enabled, cloud, direct, research,neural,kokoro,omni;
        final int omniRevision;
        final StudioVoice studio;
        final boolean studioDirect,missingStudio;
        final String studioVoice,studioModel;
        final String dialect,expression,voiceModel;
        final int voicePace;
        final String persona,length,soul;
        final int neuralSpeed;
        final String bias;
        final String personal,magKey,magModel,magVoice;
        final boolean mag,writer;
        final boolean eleven,cloudVoice;
        final CloudAccounts accounts;
        final int authRevision;
        final String engine,selectedWriter,grokKey,scriptVariety;
        final ScriptVariety scripts=new ScriptVariety();
        final String elevenKey,elevenVoice,elevenModel,elevenWriter,geminiKey;
        final int stability,magSpeed;
        final String station, listener, style, voice, mode, url, token;
        final int min, max, interval;

        Settings(JSONObject config) {
            soul=Soul.clean(config.optString("soul",""));
            Soul rules=Soul.from(soul);
            persona=rules.character(config.optString("persona","complice"));
            length=config.optString("length","auto");
            kokoro="kokoro".equals(config.optString("engine"));
            omni="omni".equals(config.optString("engine"));
            omniRevision=omni?config.optInt("_omniRevision",0):0;
            neural=kokoro || omni || "piper".equals(config.optString("engine"));
            dialect=config.optString("dialect","es-ES");expression=config.optString("expression","natural");
            voiceModel="full".equals(config.optString("voiceModel"))?"full":"mini";
            voicePace=Math.min(115,Math.max(85,config.optInt("voicePace",100)));
            neuralSpeed=Math.min(120,Math.max(80,config.optInt("neuralSpeed",100)));
            bias=rules.preference(config.optString("bias","mix"));
            enabled = config.optBoolean("enabled", false);
            direct="direct".equals(config.optString("engine"));
            eleven="eleven".equals(config.optString("engine"));
            elevenKey=eleven?config.optString("_eleven",""):"";
            elevenVoice=eleven?config.optString("elevenVoice","").trim():"";
            elevenModel=eleven?config.optString("elevenModel","eleven_multilingual_v2"):"";
            elevenWriter=eleven?config.optString("elevenWriter","local"):"";
            engine=config.optString("engine","android");
            scriptVariety=config.optString("scriptVariety","auto");
            cloudVoice="gemini".equals(engine)||"grok".equals(engine);
            accounts=config.opt("_accounts") instanceof CloudAccounts?(CloudAccounts)config.opt("_accounts"):null;
            authRevision=accounts==null?0:accounts.revision;
            geminiKey=config.optString("_gemini","");
            grokKey=config.optString("_grok","");
            mag="magnific".equals(config.optString("engine"));
            magKey=mag?config.optString("_magnific",""):"";
            magModel=config.optString("magModel","v4");
            magVoice=config.optString("magVoice","KHCvMklQZZo0O30ERnVn");
            stability=config.optInt("magStability",50);
            magSpeed=config.optInt("magSpeed",100);
            studio="studio".equals(config.optString("engine")) && config.opt("_studio") instanceof StudioVoice?
                    (StudioVoice)config.opt("_studio"):null;
            missingStudio="studio".equals(config.optString("engine")) && studio==null;
            studioDirect=studio!=null && config.optBoolean("studioDirect",true);
            studioVoice=studio!=null?config.optString("studioVoice","default"):"";
            studioModel=studio!=null?config.optString("studioModel","tts-1"):"";
            boolean openWriter="openai".equals(elevenWriter) || mag && config.optBoolean("magWriter")
                    || studio!=null && config.optBoolean("studioWriter");
            boolean server="openai".equals(engine);
            String selection=config.optString("djWriter","auto");
            selectedWriter=server?"local":!"auto".equals(selection)?selection:
                    direct||openWriter?"openai":"gemini".equals(elevenWriter)?"gemini":"local";
            personal=direct||"openai".equals(selectedWriter)?config.optString("_session",""):"";
            writer=accounts!=null && !"local".equals(selectedWriter) && available(selectedWriter);
            cloud = direct || cloudVoice || mag || eleven || studio!=null || server;
            research=config.optBoolean("research") && (server || writer && "openai".equals(selectedWriter));
            String name = clean(config.optString("station", ""), 60);
            station = name.isEmpty() ? "Ondia" : name;
            listener = clean(config.optString("listener", ""), 60);
            style = rules.tone(config.optString("style", "Cercano"));
            voice = config.optString("voice", "");
            mode = config.optString("mode", "smart");
            interval = config.optInt("interval", 3);
            min = config.optInt("min", 2);
            max = config.optInt("max", 5);
            url = server ? config.optString("url", "").trim() : "";
            token = server ? config.optString("token", "").trim() : "";
        }

        String variety(){
            return writer?accounts.variety(selectedWriter,scriptVariety):ScriptVariety.mode(scriptVariety,-1,-1);
        }
        boolean synthesized(){return cloud||neural;}
        String key(String id){
            return "grok".equals(id)?grokKey:"gemini".equals(id)?geminiKey:"openai".equals(id)?personal:"";
        }
        boolean available(String id){
            if(accounts==null)return false;
            if("chatgpt".equals(id))return accounts.chat.available();
            if("gemini".equals(id)&&accounts.google())return true;
            return !key(id).isEmpty();
        }
        boolean privateText(String s){
            if(studio!=null && studio.privateValue(s))return true;
            for(String secret:new String[]{personal,magKey,geminiKey,grokKey,elevenKey,token})
                if(secret.length()>=6 && s.contains(secret))return true;
            return false;
        }
        boolean connected() {
            if(cloudVoice)return available(engine);
            if(neural || studio!=null)return true;
            if(eleven)return !elevenKey.isEmpty() && ElevenVoice.validId(elevenVoice) && ElevenVoice.validModel(elevenModel);
            if(mag)return !magKey.isEmpty();
            return direct?!personal.isEmpty():!url.isEmpty() && !token.isEmpty();
        }

        boolean sameCadence(Settings s) {
            return mode.equals(s.mode) && interval == s.interval && min == s.min && max == s.max;
        }

        boolean same(Settings s) {
            return scriptVariety.equals(s.scriptVariety) && authRevision==s.authRevision && engine.equals(s.engine) && selectedWriter.equals(s.selectedWriter)
                    && grokKey.equals(s.grokKey) && soul.equals(s.soul) && studio==s.studio && missingStudio==s.missingStudio && studioVoice.equals(s.studioVoice) && studioModel.equals(s.studioModel)
                    && studioDirect==s.studioDirect && omni==s.omni && omniRevision==s.omniRevision &&
                    eleven==s.eleven && elevenKey.equals(s.elevenKey) && elevenModel.equals(s.elevenModel)
                    && elevenVoice.equals(s.elevenVoice) && elevenWriter.equals(s.elevenWriter) && geminiKey.equals(s.geminiKey) &&
                    mag==s.mag && writer==s.writer && magKey.equals(s.magKey) && magModel.equals(s.magModel)
                    && magVoice.equals(s.magVoice) && stability==s.stability && magSpeed==s.magSpeed &&
                    kokoro==s.kokoro && voicePace==s.voicePace && dialect.equals(s.dialect) &&
                    expression.equals(s.expression) && voiceModel.equals(s.voiceModel) &&
                    neural==s.neural && neuralSpeed==s.neuralSpeed && persona.equals(s.persona) && length.equals(s.length) && bias.equals(s.bias) && research==s.research && direct==s.direct && personal.equals(s.personal) && enabled == s.enabled && cloud == s.cloud && sameCadence(s) && station.equals(s.station)
                    && listener.equals(s.listener) && style.equals(s.style) && voice.equals(s.voice)
                    && url.equals(s.url) && token.equals(s.token);
        }
    }

    /** No deja locuciones ni datos de escucha en el almacenamiento compartido. */
    static final class MemoryAudio extends MediaDataSource {
        private final byte[] data;
        MemoryAudio(byte[] data) { this.data = data; }
        @Override public long getSize() { return data.length; }
        @Override public int readAt(long pos, byte[] out, int offset, int size) {
            if (size == 0) return 0;
            if (pos < 0 || pos >= data.length) return -1;
            int len = Math.min(size, data.length - (int) pos);
            System.arraycopy(data, (int) pos, out, offset, len);
            return len;
        }
        @Override public void close() {}
    }
}
