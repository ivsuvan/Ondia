package es.ivsu.ondia;

import android.app.*;
import android.content.*;
import android.content.res.AssetFileDescriptor;
import android.graphics.*;
import android.media.*;
import android.media.session.*;
import android.net.Uri;
import android.os.*;
import android.provider.MediaStore;
import java.util.*;
import java.util.concurrent.*;
import org.json.*;
import static es.ivsu.ondia.CollectionStore.put;

public final class RadioService extends Service implements RadioDJ.Listener {
    static final String CHANNEL="ondia.playback";
    static final int PLAYBACK_ID=51;
    private static final int UNIVERSAL_ID=7411;
    private final Handler ui=new Handler(Looper.getMainLooper());
    private final ExecutorService io=Executors.newSingleThreadExecutor();
    private final ExecutorService artwork=Executors.newSingleThreadExecutor();
    private Future<?> pendingCover,pendingPrint;
    private Bitmap originalArt;
    private PlayerLook artLook=PlayerLook.CLASSIC;
    private long coverGeneration,printGeneration;
    // Solo la pista actual. Las cuatro copias a 320 px juntas ocupan menos de 1,6 MiB.
    private final EnumMap<PlayerLook,Bitmap> prints=new EnumMap<>(PlayerLook.class);
    private final ArrayList<String> queue=new ArrayList<>(), original=new ArrayList<>();
    private final SessionOrder order=new SessionOrder();
    private String playlist="";
    private MainActivity view;
    private Catalog catalog;
    private CollectionStore store;
    private RadioDJ dj;
    private UniversalDJ universal;
    private boolean universalForeground;
    private RadioBed bed;
    private LivePlay chip;
    private PanelActivity playerPanel;
    private final Set<String> likes=new HashSet<>();

    private void readLikes(){
        invalidateCar();
        likes.clear();
        JSONArray fav=store.shelves.optJSONArray("fav");
        if(fav!=null)for(int i=0;i<fav.length();i++)likes.add(fav.optString(i));
    }
    private boolean liked(){return ready && !queue.isEmpty() && likes.contains(queue.get(index));}
    private void love(){
        if(!ready || queue.isEmpty())return;
        String id=queue.get(index);
        JSONArray result=new JSONArray(),fav=store.shelves.optJSONArray("fav");
        if(!likes.contains(id))result.put(id);
        if(fav!=null)for(int i=0;i<fav.length();i++){
            String k=fav.optString(i);if(!k.equals(id))result.put(k);
        }
        put(store.shelves,"fav",result);
        if(!store.shelves.has("lists"))put(store.shelves,"lists",new JSONArray());
        store.setShelves(store.shelves);readLikes();
        if(trip==null && "fav".equals(playlist))refreshList(fav,result);
        emit("shelves",store.shelves);status();
    }

    void control(String cmd,int value){
        if(!ready||dead)return;
        if(station!=null&&("like".equals(cmd)||"shuffle".equals(cmd)))return;
        if("like".equals(cmd)){love();return;}
        try{
            JSONObject o=new JSONObject().put("action",cmd);
            if("seek".equals(cmd))o.put("ms",Math.max(0,value));
            handle(o);
        }catch(Exception e){msg("No se pudo completar esa acción.");}
    }

    void panel(PanelActivity panel,boolean attach){
        if(attach){
            playerPanel=panel;
            if(ready && station==null && art==null && player==null && current()!=null)getArt(current());
        }
        else if(playerPanel==panel)playerPanel=null;
        refreshPanel();
    }
    private void refreshPanel(){
        if(!ready || dead)return;
        if(playerPanel==null)return;
        JSONObject s=displayTrack();
        if(s==null)return;
        NowCard.Frame frame=new NowCard.Frame(s.optString("id"),s.optString("title","Ondia"),
            s.optString("artist",""),art,wantsPlay,dj.holding(),liked(),shuffle,displayPosition(),displayDuration());
        playerPanel.display(frame);
    }
    private PendingIntent playerIntent(){
        if(chip.panelEnabled(store.options.optBoolean("chip")))
            return PanelActivity.button(this);
        return PendingIntent.getActivity(this,0,new Intent(this,MainActivity.class),
                PendingIntent.FLAG_IMMUTABLE|PendingIntent.FLAG_UPDATE_CURRENT);
    }
    private String previousChip="";
    private boolean warnedPlaybackPermission;
    private Piper piper;
    private LyricDesk lyrics;
    private ListeningLog listening;
    private StoryAudio stories;
    private JSONObject storyReturn;
    private String storyRequest;
    private AudioFocusRequest storyFocus;
    private void storyResult(String key,String status,String id){
        JSONObject reply=new JSONObject();
        put(reply,"request",key);put(reply,"status",status);put(reply,"id",id);
        emit("storyAudio",reply);
    }
    private void setupStories(){
        stories=new StoryAudio(this,attrs,new StoryAudio.Host(){
            public MediaDataSource stream(JSONObject t)throws java.io.IOException{
                if(trip!=null)throw new java.io.IOException();
                return cache.preview(t,sub,store.address,store.token);
            }
            public float volume(JSONObject t){
                float db=trip!=null?(float)t.optDouble("gainDb",0):energy.gainDb(t.optString("id"));
                return Math.min(.95f,.72f*RadioMix.linear(RadioMix.music(db)));
            }
            public boolean audible(){
                return !dead&&view!=null&&view.active()&&storyFocus!=null&&!wantsPlay&&!casting()&&!universalForeground;
            }
            public void result(String key,String status,String id){
                if(!key.equals(storyRequest))return;
                if("interrupted".equals(status)){interruptStory();return;}
                storyResult(key,status,id);
            }
        });
    }
    private void pauseStory(){
        storyRequest=null;
        if(stories!=null)stories.stop();
        if(storyFocus!=null){
            AudioFocusRequest old=storyFocus;storyFocus=null;
            manager.abandonAudioFocusRequest(old);
        }
    }
    // Una orden de los auriculares, un temporizador o una llamada anulan la
    // reanudación. Solo el cierre normal puede devolver el control a la cola.
    private void interruptStory(){
        if(storyRequest==null&&storyFocus==null&&storyReturn==null)return;
        if(storyRequest!=null)storyResult(storyRequest,"interrupted","");
        storyReturn=null;pauseStory();
    }
    private boolean requestStoryFocus(){
        if(storyFocus!=null)return true;
        class Request implements AudioManager.OnAudioFocusChangeListener {
            final AudioFocusRequest focus=new AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT)
                .setAudioAttributes(attrs).setWillPauseWhenDucked(true).setOnAudioFocusChangeListener(this,ui).build();
            public void onAudioFocusChange(int change){
                if(change<0&&focus==storyFocus)interruptStory();
            }
        }
        AudioFocusRequest focus=new Request().focus;
        if(manager.requestAudioFocus(focus)!=AudioManager.AUDIOFOCUS_REQUEST_GRANTED)return false;
        storyFocus=focus;
        return true;
    }
    void storyCommand(MainActivity owner,JSONObject cmd){
        if(dead||!ready||view!=owner)return;
        String op=cmd.optString("op");
        if("close".equals(op)){
            pauseStory();
            JSONObject previous=storyReturn;storyReturn=null;
            if(previous!=null&&previous==current()&&!wantsPlay&&!casting()&&!universalForeground&&owner.active())play();
            return;
        }
        if("pause".equals(op)){pauseStory();return;}
        if(!"play".equals(op))return;
        String key=cmd.optString("request");
        if(!owner.active()){interruptStory();storyResult(key,"interrupted","");return;}
        if(casting()||universalForeground||shouldResume||previewFocus||dj.previewPending()){
            interruptStory();storyResult(key,"busy","");return;
        }
        if(wantsPlay){
            pause(false);
            storyReturn=current();
        }
        storyRequest=key;
        if(!requestStoryFocus()){interruptStory();return;}
        ArrayList<JSONObject> picks=new ArrayList<>();
        JSONArray ids=cmd.optJSONArray("ids");
        Map<String,JSONObject> tracks=playbackTracks();
        for(int i=0;ids!=null&&i<Math.min(8,ids.length());i++){
            JSONObject row=tracks.get(ids.optString(i));
            if(row!=null&&!picks.contains(row))picks.add(row);
        }
        stories.play(key,picks,cmd.optInt("part"),cmd.optInt("elapsed"),cmd.optInt("duration",8000));
    }
    private JSONObject station;
    private JSONArray recentStations=new JSONArray();
    // Los enlaces recientes pertenecen a este dispositivo y no entran en la copia exportada.
    private void updateRecent(String url,JSONObject playing){
        JSONArray next=new JSONArray();
        if(playing!=null){
            JSONObject fresh=new JSONObject();
            put(fresh,"url",url);
            put(fresh,"name",playing.optString("title"));
            put(fresh,"info",playing.optString("info"));
            next.put(fresh);
        }
        for(int i=0;i<recentStations.length() && next.length()<24;i++){
            JSONObject row=recentStations.optJSONObject(i);
            if(row!=null && !url.equals(row.optString("url")))next.put(row);
        }
        recentStations=next;
        presets.edit().putString("recentStations",next.toString()).apply();
        emit("stationHistory",recentStations);
    }
    private final ExecutorService stationIO=new ThreadPoolExecutor(0,1,30L,TimeUnit.SECONDS,new LinkedBlockingQueue<Runnable>());
    private Future<?> stationSearch;
    private void startStation(JSONObject cmd){
        if(trip!=null||universalForeground||casting()){msg("Sal de la sesión o de Cast para escuchar una emisora.");return;}
        String link=cmd.optString("url"),name=cmd.optString("name").trim();
        if(!WebStations.valid(link)){msg("Usa el enlace HTTPS de la emisión.");return;}
        pause(false);releasePlayer();dj.discardAhead();music.clear();gate++;planVersion++;art=null;coverGeneration++;
        station=new JSONObject();put(station,"title",name.isEmpty()?"Radio en directo":name);
        put(station,"info",cmd.optString("info"));
        put(station,"artist","En directo");put(station,"src","station");put(station,"id","station");put(station,"url",link);
        meta();play();status();
    }
    private void stopStation(){
        if(station==null)return;
        pause(false);releasePlayer();getArt(current());meta();status();
    }
    private void failedStation(MediaPlayer mp){
        if(mp!=player||station==null)return;
        stopStation();msg("Se interrumpió la emisión. Comprueba el enlace o el formato de la emisora.");
    }
    private void openStation(){
        if(player!=null)return;
        MediaPlayer mp=player=new MediaPlayer();
        mp.setOnErrorListener((m,what,extra)->{failedStation(m);return true;});
        mp.setOnCompletionListener(this::failedStation);
        mp.setOnPreparedListener(m->{
            if(player!=m||station==null||!wantsPlay)return;
            try{
                m.start();prepared=started=true;
                updateRecent(station.optString("url"),station);
                meta();status();
            }catch(RuntimeException e){failedStation(m);}
        });
        try{
            mp.setWakeMode(this,PowerManager.PARTIAL_WAKE_LOCK);
            mp.setAudioAttributes(attrs);
            mp.setDataSource(station.getString("url"));mp.prepareAsync();status();
            ui.postDelayed(()->{if(player==mp&&!prepared)failedStation(mp);},25000);
        }catch(Exception e){failedStation(mp);}
    }
    private void meter(){
        boolean audible=ready&&!dead&&wantsPlay&&station==null&&outputReady()&&!waitingForVoice()&&castVoice==null&&!vinyl.held();
        if(audible&&!directCast())try{audible=player!=null&&player.isPlaying();}catch(RuntimeException e){audible=false;}
        if(!audible){listening.pause();return;}
        JSONObject song=current();
        if(song!=null)listening.sample(song,position,overrides.get(song.optString("id")));
    }
    private final WriterDesk writerDesk=new WriterDesk(this::privateNote);
    private boolean readingLyrics;
    private PulseIndex energy;
    private Sound sound=new Sound();
    private AmpSettings amp=AmpSettings.BYPASS;
    private final AmpSpectrum spectrum=new AmpSpectrum(ui);
    private final DialAnalysis dialAnalysis=new DialAnalysis(ui);
    private boolean ampVisible;
    private boolean ampDirty;
    private final Runnable saveAmp=()->{
        if(ampDirty){ampDirty=false;store.setOptions(store.options);}
    };
    private BeatIndex beats;
    private StreamCache cache;
    private final ExecutorService storageIO=Executors.newSingleThreadExecutor();
    private void retention(JSONObject options){
        int gb=options.optInt("cacheGb",5);
        if(gb!=0&&gb!=1&&gb!=5&&gb!=10&&gb!=25)gb=5;
        cache.configure(options.optBoolean("keepStreams",false),gb);
    }
    private void measureStorage(boolean clear){
        Map<String,JSONObject> tracks=store.tracks;
        storageIO.execute(()->{
            android.os.Process.setThreadPriority(android.os.Process.THREAD_PRIORITY_BACKGROUND);
            boolean ok=true;
            if(clear)try{ok=cache.clearStreams();}catch(RuntimeException failure){ok=false;}
            JSONObject data=StorageMeter.measure(getApplicationContext(),tracks,cache.preloadBytes());
            if(clear)put(data,ok?"cleared":"failed",true);
            ui.post(()->{if(!dead)emit("storage",data);});
        });
    }
    private CastPlayback cast;
    private boolean casting(){return cast!=null&&cast.selected();}
    private boolean directCast(){return casting()&&!cast.radio();}
    private boolean outputReady(){return !casting()?prepared:cast.ready()&&(directCast()||prepared);}
    private AirMixer air;
    // Cambiar las cuatro fuentes como un conjunto. Un plato precargado para
    // otra salida nunca debe sonar localmente al adoptar la siguiente pista.
    private void routeRadio(boolean value){
        bed.release();
        if(air!=null)air.close();
        air=null;
        if(value){
            AirMixer next=new AirMixer(()->ui.post(()->{
                if(!dead && cast.radio() && air!=null && air.failed())
                    cast.onError("No se ha podido codificar la radio. Prueba Solo canción.");
            }));
            air=next;
        }
        final AirMixer output=air;
        java.util.function.Supplier<MediaPlayer> factory=output==null?MediaPlayer::new:()->new AirPlayer(output);
        music.players=bed.players=factory;
        dj.output(factory);
    }
    private void leaveRadio(){
        if(air==null)return;
        if(prepared && player!=null)try{position=player.getCurrentPosition();}catch(RuntimeException ignored){}
        dj.stop();gate++;live=false;speech="";
        boolean resumeDeck=started;
        releasePlayer();music.clear();routeRadio(false);
        started=resumeDeck;
    }
    private void startRadioStream(){
        if(air==null || air.failed()){
            if(air!=null){boolean resumeDeck=started;dj.stop();gate++;releasePlayer();music.clear();started=resumeDeck;}
            routeRadio(true);
        }
        if(!cast.loadRadio(air,wantsPlay)){status();return;}
        air.running(wantsPlay);
        if(player==null)prepare();else if(prepared)startAudio();else status();
    }
    private final MixDeck cross=new MixDeck();
    private final Outro outro=new Outro();
    private final Plate vinyl=new Plate();
    private int stopAfter, familiesToken;
    private boolean toneWarning,speedWarning;
    private boolean autoEnergy(){return store.options.optBoolean("autoEnergy",true);}
    private static boolean needScan(JSONObject o){
        return o.optBoolean("autoEnergy",true) || o.optBoolean("levelMusic",true) || o.optBoolean("talkIntro",true);
    }
    private void priority(){
        if(trip!=null||queue.isEmpty())return;
        JSONObject upcoming=next();
        energy.prioritize(queue.get(index),upcoming==null?null:upcoming.optString("id"));
        lyrics.priority(queue,index);
    }
    private void scanLevels(boolean force){
        if(trip!=null)return;
        energy.scan(store.tracks,needScan(store.options),force);
        priority();
    }
    private int introMs(){
        if(queue.isEmpty())return -1;
        if(trip!=null)return current().optInt("introMs",-1);
        String id=queue.get(index);
        return RadioMix.earliest(energy.introMs(id),lyrics.firstLyricMs(id));
    }
    private float measuredGain(){
        if(trip!=null)return RadioMix.music((float)current().optDouble("gainDb",0));
        return queue.isEmpty()?0f:RadioMix.music(energy.gainDb(queue.get(index)));
    }
    private float desiredGain(){return (trip!=null?tripLevel:store.options.optBoolean("levelMusic",true))?measuredGain():0f;}
    private SessionGain level=new SessionGain();
    private float gainDb,targetDb;
    private boolean levelWarning;
    private int gainVersion,shownIntro=-1;
    private float shownDb;
    private void refreshAmp(){
        AmpSettings previous=amp;
        amp=AmpSettings.read(store.options);
        if(amp==AmpSettings.BYPASS && previous==amp)return;
        if(amp==AmpSettings.BYPASS)spectrum.clear();
        if(prepared && player!=null){
            equalize(player,sound);
            if(cross.deck!=null && cross.fx!=null)equalize(cross.deck.player,cross.fx);
            updateVolume();
        }
    }
    private void updateVolume(){
        if(player==null || !prepared)return;
        if(station!=null){
            try{float v=duck?.24f:1f;player.setVolume(v,v);}catch(IllegalStateException ignored){}
            return;
        }
        if(!level.set(player,gainDb+amp.gain(),volume*cross.outgoing,amp.left,amp.right) && !levelWarning){
            levelWarning=true;
            msg("Esta salida solo permite bajar el volumen de las canciones más fuertes.");
        }
    }
    /** Cuando el análisis termina durante una canción, acercarse poco a poco
     * al nivel elegido. El fundido de entrada y la envolvente del DJ siguen
     * teniendo su propio reloj. */
    private void adjustGain(){
        if(station!=null)return;
        if(!prepared || player==null)return;
        float target=desiredGain();
        if(target==targetDb)return;
        final int request=++gainVersion;
        targetDb=target;
        if(!started || !wantsPlay){gainDb=target;updateVolume();return;}
        final float from=gainDb;
        ui.post(new Runnable(){
            int step;
            public void run(){
                if(dead || request!=gainVersion || !prepared)return;
                gainDb=from+(target-from)*(++step)/24f;
                updateVolume();
                if(step<24)ui.postDelayed(this,25);
            }
        });
    }
    private void meterChanged(){
        if(dead || !ready || queue.isEmpty())return;
        adjustGain();
        if(shownIntro!=introMs() || shownDb!=measuredGain())state();
    }
    private boolean overlap;
    private boolean waitingForVoice(){return dj.holding() && !overlap && castVoice==null;}
    private JSONObject block(){
        for(int i=index;i>=0 && i>=index-5;i--){
            JSONObject b=blocks.optJSONObject(Integer.toString(i));
            if(b!=null && b.optInt("count")>index-i){
                JSONObject copy=new JSONObject();
                for(String f:new String[]{"label","reason","count"})put(copy,f,b.opt(f));
                put(copy,"number",index-i+1);return copy;
            }
        }
        return null;
    }
    // Reutiliza las notificaciones activas, incluso si la canción no ha cambiado.
    private void refreshLook(){
        if(dead || chip==null || store==null)return;
        if(!chip.appearance(store.options,getResources().getConfiguration().uiMode))return;
        PlayerLook next=PlayerLook.find(store.options.optString("skinId"));
        boolean repaint=artLook!=next&&(AlbumPrint.enabled(next)||AlbumPrint.enabled(artLook));
        artLook=next;
        if(ready&&repaint&&art!=null&&originalArt!=null){
            printArt(current(),false);
            return;
        }
        refreshArtworkNotice();
    }
    private void refreshArtworkNotice(){
        if(ready && foreground){
            publishNotification();
            if(!chip.standalone())updateChip(true);
        }
    }
    @Override public void onConfigurationChanged(android.content.res.Configuration next){
        super.onConfigurationChanged(next);
        refreshLook();
    }
    private void updateChip(boolean force){
        if(!ready || dead)return;
        boolean enabled=chip.unified()?chip.legacy():store.options.optBoolean("chip",false);
        if(force || enabled || chip.unified()){
            if(chip.standalone()){
                if(!force && foreground && chip.due(dj.holding(),!outputReady(),displayTrack(),block(),displayPosition(),displayDuration(),directCast()?1f:sound.speed(),art))
                    publishNotification();
            }else if(!chip.unified() || chip.legacy()){
                chip.sync(enabled,foreground&&wantsPlay,dj.holding(),!outputReady(),displayTrack(),block(),displayPosition(),displayDuration(),directCast()?1f:sound.speed(),art);
            }
            JSONObject value=chipState(force);String snap=value.toString();
            if(chip.standalone() && wantsPlay && view!=null && view.active()){
                boolean blocked=!value.optBoolean("permission")||!value.optBoolean("notifications");
                if(blocked && !warnedPlaybackPermission)
                    msg("Para ver el reproductor, permite las notificaciones en Ajustes → Controles multimedia.");
                warnedPlaybackPermission=blocked;
            }
            if(force || !snap.equals(previousChip)){previousChip=snap;emit("chip",value);}
        }
    }
    private JSONObject chipState(boolean force){
        JSONObject data=chip.state(force);
        put(data,"foreground",foreground);
        return data;
    }
    boolean unifiedPlayer(){return chip.unified();}
    String playerChannel(){
        return chip.unified() && ("card".equals(chip.mode())||"system".equals(chip.mode()))?CHANNEL:LivePlay.CHANNEL;
    }
    void playerMode(String mode){
        if(!chip.unified())return;
        chip.mode(mode);
        session.setSessionActivity(playerIntent());
        refreshPlayer();
    }
    void refreshPlayer(){
        if(!ready||dead||!chip.unified())return;
        if(foreground)status();else updateChip(true);
    }
    void chipPermission(boolean enabled){
        if(chip.origin()){
            chip.setOriginPanel(enabled);
            session.setSessionActivity(playerIntent());
            refreshPlayer();
            return;
        }
        if(enabled&&!chip.unified())chip.retry();
        put(store.options,"chip",enabled);store.setOptions(store.options);
        session.setSessionActivity(playerIntent());
        emit("options",visibleOptions());if(foreground)status();else updateChip(true);
    }
    void importPack(Uri uri,boolean hd){if(uri!=null && "content".equals(uri.getScheme()))piper.install(uri,false,hd);}
    void importLyrics(String id,Uri uri){
        if(!ready || id==null || uri==null || !"content".equals(uri.getScheme()))return;
        JSONObject item=playbackTracks().get(id);
        if(item==null || item!=current()){msg("Ha cambiado la canción. Abre de nuevo su letra.");return;}
        lyrics.importText(item,uri);
    }
    private void selectVoice(String engine,String voice){
        put(store.options,"engine",engine);put(store.options,"voice",voice);
        store.setOptions(store.options);configureDJ();emit("options",visibleOptions());
    }
    private void equalize(MediaPlayer p,Sound fx){
        if(!fx.tone(p,store.options.optString("eq","flat"),amp) && !toneWarning){
            toneWarning=true;msg("El ecualizador no está disponible en esta salida de audio.");
        }
    }
    private void applySound(){
        if(station!=null)return;
        if(!prepared || player==null)return;
        equalize(player,sound);
        if(!wantsPlay || !started || waitingForVoice() || cross.returning || !player.isPlaying())return;
        if(!sound.setSpeed(player,store.options.optInt("speed",100)) && !speedWarning){
            speedWarning=true;msg("La salida de audio no admite esta velocidad.");
        }
    }
    private int gate,planVersion;
    private boolean previewFocus;
    private JSONObject blocks=new JSONObject();
    private final Map<String,String> overrides=new LinkedHashMap<>();
    private SharedPreferences presets;
    private void readPresets(){
        presets=getSharedPreferences("programming",MODE_PRIVATE);
        try{recentStations=new JSONArray(presets.getString("recentStations","[]"));}
        catch(JSONException invalid){recentStations=new JSONArray();}
        JSONObject data=CollectionStore.parse(presets.getString("styles","{}"));
        Iterator<String> keys=data.keys();
        while(keys.hasNext()){
            String id=keys.next();overrides.put(id,data.optString(id,""));
        }
    }
    private MediaSession session;
    private PlaybackSource sourceBrowser;
    void attachSource(PlaybackSource source){
        sourceBrowser=source;
        if(source!=null && ready && !dead)publishSource();
    }
    private void publishSource(){
        if(sourceBrowser==null)return;
        sourceBrowser.publish(session);
        if(current()!=null){meta();status();}
    }
    List<android.media.browse.MediaBrowser.MediaItem> sourceTracks(PlaybackSource browser,boolean recent){
        return ready&&!dead?browser.list(queue,index,playbackTracks(),recent):Collections.emptyList();
    }
    // El coche usa exactamente el motor de reproducción de la app. El
    // catálogo no modifica la cola hasta que se escoge una opción reproducible.
    private CarCatalog car;
    private JSONArray carTrips;
    private final ExecutorService voiceSearch=Executors.newSingleThreadExecutor();
    private Future<?> locating;
    private int searchRevision;
    private void invalidateCar(){
        car=null;
        if(sourceBrowser!=null)sourceBrowser.libraryChanged();
    }
    CarCatalog carLibrary(){
        if(car==null)car=new CarCatalog(playbackTracks(),store.shelves,carTrips,trip==null?null:new ArrayList<>(queue));
        return car;
    }
    void carConnected(){if(ready&&!dead)status();}
    private boolean carCanSpeak(){
        return ready&&!dead&&station==null&&sourceBrowser!=null&&sourceBrowser.inCar()&&wantsPlay&&started&&prepared
            &&!directCast()&&store.options.optBoolean("enabled",true)&&!live&&!dj.holding()&&!dj.previewPending()
            &&(trip==null||trip.clips.optJSONObject(Integer.toString(index))!=null);
    }
    private void carSpeak(){
        // Un botón visible antes de cambiar a Solo canción puede llegar tarde.
        if(carCanSpeak()&&sourceBrowser.trustedController(session))control("request",0);
    }
    private void selectQueueItem(int at){
        if(at<0||at>=queue.size())return;
        if(at==index){if(!wantsPlay)play();}
        else jump(at,queue.get(at));
    }
    private void selectFromCar(CarCatalog.Pick pick){
        if(dead||!ready||pick==null)return;
        if(pick.trip!=null){
            if(trip==null&&!pick.trip.isEmpty())trips.play(pick.trip,false);
            else if(trip!=null&&pick.trip.isEmpty()){leaveTrip();play();}
            return;
        }
        if(pick.ids.isEmpty()){if(!wantsPlay)play();return;}
        if(trip!=null){
            if(pick.index<queue.size()&&queue.get(pick.index).equals(pick.ids.get(pick.index)))
                selectQueueItem(pick.index);
            return;
        }
        JSONObject cmd=new JSONObject();
        put(cmd,"action","play");put(cmd,"playlist",pick.playlist);put(cmd,"mix",pick.mixed);
        put(cmd,"ids",new JSONArray(pick.ids));put(cmd,"id",pick.mixed?"":pick.ids.get(pick.index));
        try{handle(cmd);}catch(Exception failed){msg("No se pudo reproducir la selección del coche.");}
    }
    private String extra(Bundle extras,String key){
        return extras==null?"":extras.getString(key,"");
    }
    private void searchFromCar(String query,Bundle extras){
        if(dead||!ready)return;
        String title=extra(extras,MediaStore.EXTRA_MEDIA_TITLE),artist=extra(extras,MediaStore.EXTRA_MEDIA_ARTIST),
            album=extra(extras,MediaStore.EXTRA_MEDIA_ALBUM),genre=extra(extras,MediaStore.EXTRA_MEDIA_GENRE),
            list=extra(extras,MediaStore.EXTRA_MEDIA_PLAYLIST);
        CarCatalog library=carLibrary();
        int request=++searchRevision,version=planVersion;
        Map<String,JSONObject> songs=playbackTracks();
        if(locating!=null)locating.cancel(true);
        locating=voiceSearch.submit(()->{
            CarCatalog.Pick match=library.search(query,title,artist,album,genre,list);
            ui.post(()->{
                if(dead||!ready||request!=searchRevision||songs!=playbackTracks()||version!=planVersion)return;
                locating=null;
                if(match!=null)selectFromCar(match);
                else if(!wantsPlay){
                    session.setPlaybackState(new PlaybackState.Builder()
                        .setActions(PlaybackState.ACTION_PLAY|PlaybackState.ACTION_PLAY_FROM_MEDIA_ID|PlaybackState.ACTION_PLAY_FROM_SEARCH)
                        .setState(PlaybackState.STATE_ERROR,position,0f)
                        .setErrorMessage("No hay coincidencias en la biblioteca de Ondia.").build());
                }
            });
        });
    }
    private MediaPlayer player;
    private NextTrack music;
    private MediaDataSource stream;
    private AudioManager manager;
    private AudioFocusRequest focus;
    private Bitmap art;
    private JSONObject lastTrack;
    private boolean ready,started,prepared,wantsPlay,foreground,duck,shouldResume,shuffle,live,dead,busy;
    private int index,position,duration,repeat=1,fadeVersion,errors;
    private long sleepAt,lastSave;
    private float volume=1;
    private String speech="",busyLabel="";
    private final ExecutorService keysIO=Executors.newSingleThreadExecutor();
    private final ExecutorService voicesIO=Executors.newSingleThreadExecutor();
    // El catálogo de la cuenta directa no espera al servidor local ni a Magnific.
    private final ExecutorService elevenIO=Executors.newSingleThreadExecutor();
    private DJKeys apiKeys=new DJKeys();
    private boolean keyBusy,accountBusy;
    private CloudAccounts accounts;
    private final ExecutorService loginIO=Executors.newSingleThreadExecutor();
    private ElevenVoice.Request elevenCatalog;
    private Future<?> elevenLookup;
    private Runnable elevenTimeout;
    private int catalogVersion;
    private Future<?> catalogRequest;

    private StudioVoice studio;
    private JSONArray studioRows=new JSONArray();
    private String studioNote="";
    private boolean studioBusy,studioFailed;
    private int omniRevision;
    String studioAddress(){return studio==null?"":studio.base;}

    // Solo datos públicos del estudio, sin la URL completa, ni el PIN, ni la clave.
    private JSONObject studioState(){
        JSONObject o=new JSONObject();
        put(o,"saved",studio!=null);put(o,"busy",studioBusy);put(o,"failed",studioFailed);
        put(o,"note",studioNote);put(o,"rows",studioRows);
        if(studio!=null){
            java.net.URI uri=java.net.URI.create(studio.base);
            put(o,"host",uri.getRawAuthority());put(o,"http","http".equals(uri.getScheme()));
            put(o,"ondia",studio.ondia);put(o,"phone",studio.phone);
        }
        return o;
    }
    private void studioStatus(String text){
        studioNote=text;emit("studioState",studioState());
        if(!text.isEmpty())msg(text);
    }
    private void studioDone(StudioVoice.Catalog entry,boolean activate,String problem){
        if(dead)return;
        studioBusy=false;
        if(!problem.isEmpty()){
            studioStatus(problem);return;
        }
        boolean reset=entry==null || studio==null || !entry.server.base.equals(studio.base) || entry.server.ondia!=studio.ondia || entry.server.phone!=studio.phone;
        if(reset)trips.sourceChanged("studio");
        studio=entry==null?null:entry.server;
        studioRows=entry==null?new JSONArray():entry.rows;
        studioFailed=false;
        JSONObject o=store.options;
        if(reset){
            o.remove("studioVoice");o.remove("studioName");o.remove("studioModel");o.remove("studioWriter");
        }
        if(activate || studio==null && "studio".equals(o.optString("engine"))){
            put(o,"engine",studio==null?"android":"studio");put(o,"voice","");
        }
        store.setOptions(o);configureDJ();
        studioStatus(studio==null?"Estudio desconectado. Se ha eliminado el acceso.":
                studio.phone?"Conexión comprobada. Se usará la voz seleccionada en el otro móvil.":
                studioRows.length()==0?"Conexión comprobada. Puedes elegir la voz por defecto o indicar su ID.":
                        "Conexión comprobada. Voces disponibles · "+studioRows.length());
        emit("options",o);
    }
    void connectStudio(StudioVoice candidate,boolean activate){
        if(trip!=null)return;
        if(!ready || dead)return;
        if(studioBusy){msg("Espera a que termine la conexión.");return;}
        if(candidate==null){msg("Configura antes el estudio.");return;}
        studioBusy=true;studioStatus("Comprobando el catálogo de voces…");
        voicesIO.execute(()->{
            try{
                StudioVoice.Catalog voices=candidate.catalog();
                ui.post(()->{
                    if(dead)return;
                    if(!activate && studio==voices.server){
                        studioDone(voices,false,"");return;
                    }
                    keysIO.execute(()->{
                        try{
                            new KeyVault(getApplicationContext()).write("studio",voices.server.pack());
                            ui.post(()->studioDone(voices,activate,""));
                        }catch(Exception e){ui.post(()->studioDone(null,false,"No se pudo guardar la conexión cifrada."));}
                    });
                });
            }catch(StudioVoice.Failure f){ui.post(()->studioDone(null,false,f.getMessage()));}
        });
    }
    private void disconnectStudio(){
        if(studioBusy){msg("Espera a que termine la conexión.");return;}
        studioBusy=true;studioStatus("");
        keysIO.execute(()->{
            boolean failed=false;
            try{new KeyVault(getApplicationContext()).write("studio","");}
            catch(Exception e){failed=true;}
            final boolean issue=failed;
            ui.post(()->{
                studioDone(null,false,"");
                if(!dead && issue){
                    studioFailed=true;studioStatus("Acceso desactivado. No se pudo confirmar el borrado, vuelve a intentarlo.");
                }
            });
        });
    }

    private JSONObject omniState(){
        JSONObject o=new JSONObject();
        boolean supported=OmniVoice.supported(this);
        put(o,"supported",supported);
        put(o,"installed",supported && OmniVoice.installed(this));
        put(o,"reference",supported && OmniVoice.hasReference(this));return o;
    }
    private boolean omniReady(){return OmniVoice.supported(this) && OmniVoice.installed(this);}
    private void validateOmni(JSONObject o){
        if(!"omni".equals(o.optString("engine")))return;
        if(!omniReady()){put(o,"engine","android");put(o,"voice","");return;}
        String voice=o.optString("voice","");
        if(!voice.matches("lara|sofia|marcos|dario|luna") && !("propia".equals(voice) && OmniVoice.hasReference(this)))
            put(o,"voice","lara");
    }
    void omniChanged(){
        if(!ready || dead)return;
        omniRevision++;
        if("omni".equals(store.options.optString("engine"))){
            validateOmni(store.options);store.setOptions(store.options);configureDJ();
            emit("options",visibleOptions());
        }
        emit("omni",omniState());
    }

    // Solo esta copia efímera llega al DJ. Nunca se persiste ni se entrega al WebView.
    private JSONObject djSettings(){
        JSONObject o=store.settings();
        String soul=Soul.clean(o.optString("soul",""));
        put(o,"soul",privateNote(soul)?"":soul);
        if(trip!=null){
            CollectionStore.stripSecrets(o);
            put(o,"enabled",trip.turns.length()>0);
            return o;
        }
        String engine=o.optString("engine");
        apiKeys.attach(o);
        put(o,"_accounts",accounts);
        if("studio".equals(engine) && studio!=null)put(o,"_studio",studio);
        if("omni".equals(engine))put(o,"_omniRevision",omniRevision);
        return o;
    }
    private void configureDJ(){
        dj.configure(djSettings());
        if(universal!=null)universal.configurationChanged();
    }
    private JSONObject credentials(){
        JSONObject state=apiKeys.status(keyBusy);
        put(state,"accounts",accounts.status());put(state,"accountBusy",accountBusy);
        return state;
    }
    private void updateWriters(JSONObject o){
        apiKeys.availableWriters(o);
        String chosen=o.optString("djWriter","auto");
        if(!"auto".equals(chosen)&&!"local".equals(chosen)&&
                (!Arrays.asList(CloudAccounts.IDS).contains(chosen)||!accounts.available(chosen,apiKeys)))
            put(o,"djWriter","local");
    }
    private static String accountLink(String id,boolean usage){
        switch(id){
            case "chatgpt":return "https://chatgpt.com/settings/usage";
            case "gemini":return usage?"https://aistudio.google.com/usage":"https://aistudio.google.com/apikey";
            case "grok":return "https://console.x.ai/";
            case "openai":return usage?"https://platform.openai.com/usage":"https://platform.openai.com/api-keys";
            default:throw new IllegalArgumentException();
        }
    }
    private void browse(String url){
        try{
            view.startActivity(new Intent(Intent.ACTION_VIEW,Uri.parse(url)).addCategory(Intent.CATEGORY_BROWSABLE));
        }catch(Exception e){accounts.chat.cancel();msg("No se pudo abrir el navegador.");}
    }
    void googleLogin(String name,String project,String token){
        accountJob("gemini",true,()->{
            accounts.google(name,project,token);
            accounts.changed("gemini");
            return "Gemini conectado con Google.";
        });
    }
    private void accountJob(String id,boolean changes,Callable<String> operation){
        boolean googleBefore=accounts.google();
        if(accountBusy||keyBusy||dead||!ready)return;
        accountBusy=true;emit("credentials",credentials());
        loginIO.execute(()->{
            String message;
            try{message=operation.call();}
            catch(AIHTTP.Problem problem){message=problem.getMessage();}
            catch(Exception failure){message="No se pudo completar la conexión. Comprueba los permisos e inténtalo de nuevo.";}
            final String result=message;
            ui.post(()->{
                if(dead)return;
                accountBusy=false;
                if(changes){
                    trips.invalidate();
                    if("gemini".equals(id)&&!accounts.google()&&googleBefore){
                        // No pasar de OAuth a una clave facturable anterior sin elegirla.
                        if("gemini".equals(store.options.optString("djWriter")))put(store.options,"djWriter","local");
                        if("gemini".equals(store.options.optString("elevenWriter")))put(store.options,"elevenWriter","local");
                        if("gemini".equals(store.options.optString("engine"))){
                            put(store.options,"engine","android");put(store.options,"voice","");
                        }
                    }
                    JSONObject o=store.options;
                    updateWriters(o);
                    if(!canUse(o)){put(o,"engine","android");put(o,"voice","");}
                    store.setOptions(o);configureDJ();emit("options",visibleOptions());
                }
                emit("credentials",credentials());msg(result);
            });
        });
    }
    private void accountCommand(JSONObject cmd,String id){
        if(view==null||!view.active()||dead)return;
        String op=cmd.optString("op","");
        if("status".equals(op)){emit("credentials",credentials());return;}
        if(!Arrays.asList(CloudAccounts.IDS).contains(id))return;
        switch(op){
            case "cancel":accounts.chat.cancel();return;
            case "usage":case "manage":browse(accountLink(id,"usage".equals(op)));return;
            case "limit":
                accounts.cap(id,cmd.optLong("value",0));emit("credentials",credentials());return;
            case "check":
                if(!accounts.available(id,apiKeys)){msg("Conecta primero el proveedor.");return;}
                String key=apiKeys.key(id);
                accountJob(id,false,()->{
                    accounts.check(id,key,true);
                    return "Acceso al catálogo verificado. La generación depende de la cuota y los permisos.";
                });
                return;
        }
        if("gemini".equals(id)){
            if("login".equals(op))view.connectGoogle();
            if("logout".equals(op))accountJob(id,true,()->{
                accounts.forgetGoogle();accounts.changed(id);return "Cuenta de Google desvinculada de Ondia.";
            });
        }
        if(!"chatgpt".equals(id))return;
        if("logout".equals(op))accountJob(id,true,()->{
            boolean revoked=accounts.chat.logout();accounts.changed(id);
            return revoked?"Sesión cerrada.":"Sesión eliminada del móvil. Revisa el acceso en ChatGPT.";
        });
        if("login".equals(op)||"switch".equals(op))accountJob(id,true,()->{
            accounts.chat.login(url->ui.post(()->browse(url)),"switch".equals(op));
            accounts.changed(id);
            if(!accounts.chat.available())return "Sesión iniciada. Falta autorizar el uso del plan para generar guiones.";
            accounts.check(id,"",false);
            return "ChatGPT conectado. Puedes elegirlo como guionista.";
        });
    }
    private boolean canUse(JSONObject o){
        String engine=o.optString("engine");
        if("gemini".equals(engine)||"grok".equals(engine))return accounts.available(engine,apiKeys);
        if("eleven".equals(engine))return apiKeys.has("eleven") && validEleven(o);
        return !("studio".equals(engine) && studio==null || "direct".equals(engine) && !apiKeys.has("openai") ||
                "magnific".equals(engine) && !apiKeys.has("magnific"));
    }
    private boolean validEleven(JSONObject o){
        String id=o.optString("elevenVoice","");
        return ElevenVoice.validId(id) && !apiKeys.privateValue(id) &&
                !apiKeys.privateValue(o.optString("elevenName","")) &&
                ElevenVoice.validModel(o.optString("elevenModel","eleven_multilingual_v2"));
    }
    private void activateSaved(String id){
        boolean mag="magnific".equals(id);
        if(!mag && !"openai".equals(id))return;
        if(!apiKeys.has(id)){msg("Guarda primero la clave en Ajustes.");return;}
        JSONObject o=store.options;
        String engine=mag?"magnific":"direct";
        if(!engine.equals(o.optString("engine"))){
            put(o,"engine",engine);
            put(o,"voice",mag?"":o.optString("lastOpenVoice","marin"));
        }
        store.setOptions(o);
        configureDJ();emit("options",o);
    }
    void saveKey(String provider,String value,boolean activate){
        if(!ready || dead || DJKeys.name(provider)==null||trip!=null)return;
        if(keyBusy){msg("Espera a que termine el guardado.");return;}
        keyBusy=true;
        emit("credentials",credentials());
        keysIO.execute(()->{
            boolean written=false;
            try{new KeyVault(getApplicationContext()).write(provider,value);written=true;}
            catch(Exception ignored){}
            final boolean ok=written;
            ui.post(()->{
                if(dead)return;
                keyBusy=false;
                if(!ok && !value.isEmpty()){
                    emit("credentials",credentials());
                    msg("Android no pudo guardar la clave cifrada. Vuelve a intentarlo.");return;
                }
                applyKey(provider,value,activate,ok);
            });
        });
    }
    private void applyKey(String provider,String value,boolean activate,boolean ok){
        boolean mag="magnific".equals(provider),eleven="eleven".equals(provider);
        boolean changed=!apiKeys.key(provider).equals(value);
        if(changed){trips.sourceChanged(provider);accounts.changed(provider);}
        apiKeys.update(provider,value,!ok);
        JSONObject o=store.options;
        boolean reselect=changed && "eleven".equals(o.optString("engine")) &&
                (eleven || provider.equals(o.optString("elevenWriter")) && !value.isEmpty());
        if(mag){
            catalogVersion++;
            if(catalogRequest!=null)catalogRequest.cancel(true);
            emit("clearCatalog",new JSONObject());
            if(value.isEmpty() && o.optString("magVoice").contains(":")){
                o.remove("magVoice");o.remove("magName");
            }
        }
        if(eleven){
            cancelElevenCatalog();emit("clearElevenCatalog",new JSONObject());
            if(changed || value.isEmpty()){o.remove("elevenVoice");o.remove("elevenName");}
        }
        updateWriters(o);
        if(!canUse(o)||reselect){put(o,"engine","android");put(o,"voice","");}
        emit("credentials",credentials());
        if(activate && !value.isEmpty() && (mag || "openai".equals(provider)))activateSaved(provider);
        else{store.setOptions(o);configureDJ();emit("options",o);}
        // Evento específico posterior a credentials y options. También lo recibe
        // la ruta Ajustes, que cierra su panel al abrir el diálogo nativo.
        if(eleven && ok && !value.isEmpty())emit("elevenSaved",new JSONObject());
        else if(!ok)msg("Se ha desactivado la clave. Vuelve a intentar el borrado.");
        else if(reselect && !value.isEmpty())msg("Clave guardada. Confirma la voz de ElevenLabs para volver a usarla.");
        else msg(DJKeys.name(provider)+(value.isEmpty()?" · Clave eliminada":" · Clave guardada en el móvil"));
    }
    private void cancelElevenCatalog(){
        if(elevenTimeout!=null)ui.removeCallbacks(elevenTimeout);
        elevenTimeout=null;
        if(elevenCatalog!=null)elevenCatalog.cancel();
        if(elevenLookup!=null)elevenLookup.cancel(true);
        elevenCatalog=null;elevenLookup=null;
    }
    private void requestElevenCatalog(int requestId){
        cancelElevenCatalog();
        final String key=apiKeys.key("eleven");
        if(key.isEmpty() || keyBusy){
            JSONObject error=new JSONObject();
            put(error,"requestId",requestId);
            put(error,"error",keyBusy?"Espera a que se guarde la clave.":"Añade tu clave de ElevenLabs en Ajustes.");
            emit("elevenCatalog",error);return;
        }
        final ElevenVoice.Request req=elevenCatalog=new ElevenVoice.Request();
        elevenTimeout=()->{
            if(dead || req!=elevenCatalog)return;
            cancelElevenCatalog();
            JSONObject result=new JSONObject();
            put(result,"requestId",requestId);
            put(result,"error","La consulta de voces ha tardado demasiado. Vuelve a intentarlo o usa un ID de voz.");
            emit("elevenCatalog",result);
        };
        ui.postDelayed(elevenTimeout,33000);
        elevenLookup=elevenIO.submit(()->{
            JSONObject result=new JSONObject();
            put(result,"requestId",requestId);
            try{
                put(result,"voices",req.voices(key));
                String warning=req.catalogWarning();
                if(warning!=null && !warning.isEmpty())put(result,"warning",warning);
            }
            catch(ElevenVoice.Failure f){put(result,"error",f.getMessage());}
            catch(Exception e){put(result,"error","No se pudieron consultar las voces de ElevenLabs.");}
            ui.post(()->{
                if(dead || req!=elevenCatalog)return;
                if(elevenTimeout!=null)ui.removeCallbacks(elevenTimeout);
                elevenTimeout=null;elevenCatalog=null;elevenLookup=null;
                if(apiKeys.privateValue(result.toString())){
                    result.remove("voices");result.remove("warning");put(result,"error","El catálogo contiene datos privados.");
                }
                emit("elevenCatalog",result);
            });
        });
    }
    private void requestCatalog(){
        if(!apiKeys.has("magnific")){msg("Añade tu clave de Magnific en Ajustes.");return;}
        if(catalogRequest!=null)catalogRequest.cancel(true);
        final String key=apiKeys.key("magnific");
        final int request=++catalogVersion;
        catalogRequest=voicesIO.submit(()->{
            JSONObject result=new JSONObject();
            try{put(result,"voices",MagnificVoice.catalog(key));}
            catch(MagnificVoice.Failure f){put(result,"error",f.getMessage());}
            catch(Exception e){put(result,"error","No se pudo consultar el catálogo.");}
            ui.post(()->{if(!dead && request==catalogVersion)emit("catalog",result);});
        });
    }
    private final AudioAttributes attrs=new AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA).setContentType(AudioAttributes.CONTENT_TYPE_MUSIC).build();
    private final BroadcastReceiver unplug=new BroadcastReceiver(){
        @Override public void onReceive(Context c,Intent i){if(!casting()&&AudioManager.ACTION_AUDIO_BECOMING_NOISY.equals(i.getAction())){
            if(universalForeground)universal.unplug();else pause(false);
        }}
    };
    public final class Local extends Binder {RadioService service(){return RadioService.this;}}
    @Override public IBinder onBind(Intent intent){return new Local();}
    @Override public void onCreate(){
        super.onCreate();accounts=new CloudAccounts(getApplicationContext());listening=new ListeningLog(this);
        store=new CollectionStore(this);readLikes();
        amp=AmpSettings.read(store.options);
        // La opción retirada solo se migra si ya se concedieron las notificaciones.
        if(LivePlay.migrate(store.options,Build.VERSION.SDK_INT,
                checkSelfPermission("android.permission.POST_NOTIFICATIONS")==android.content.pm.PackageManager.PERMISSION_GRANTED)){
            store.setOptions(store.options);
        }
        music=new NextTrack(this,ui,attrs);
        // Su cola termina de cerrar conexiones pendientes también si el
        // servicio elimina sus propias tareas de interfaz al destruirse.
        cast=new CastPlayback(this,new Handler(Looper.getMainLooper()),new CastHost());
        cache=new StreamCache(getCacheDir(),()->ui.post(()->{
            if(!ready||dead)return;
            if(wantsPlay&&cross.target!=null&&cross.target==followingTrack())
                beats.prime(current(),cross.target,sub,store.address,store.token);
            state();
        }));
        retention(store.options);
        beats=new BeatIndex(this,this::state,cache);
        bed=new RadioBed(this,ui);readPresets();
        if(!store.options.has("enabled"))put(store.options,"enabled",true);
        lyrics=new LyricDesk(this,data->{
            if(!dead && current()!=null && current().optString("id").equals(data.optString("id"))){emit("lyrics",data);meterChanged();}
        });
        lyrics.onSync(data->{if(!dead){emit("lyricSync",data);meterChanged();}});
        piper=new Piper(this,new Piper.Listener(){
            public void progress(JSONObject state){if(!dead)emit("pack",state);}
            public void finished(boolean activate,boolean hd,String note){
                if(dead)return;
                if(activate && !"gemini".equals(store.options.optString("engine")) && !"grok".equals(store.options.optString("engine")) && !"eleven".equals(store.options.optString("engine")) && !"studio".equals(store.options.optString("engine")) && !"omni".equals(store.options.optString("engine")) && !"magnific".equals(store.options.optString("engine")) && !"direct".equals(store.options.optString("engine")) && !"openai".equals(store.options.optString("engine")))
                    selectVoice(hd?"kokoro":"piper",hd?"alex":"1");
                msg(note);
            }
        });
        if(!piper.ready() && "piper".equals(store.options.optString("engine")) || !piper.readyHD() && "kokoro".equals(store.options.optString("engine"))){
            put(store.options,"engine","android");put(store.options,"voice","");store.setOptions(store.options);
        }
        energy=new PulseIndex(getApplicationContext(),s->{if(!dead && ready){emit("energy",s);meterChanged();}});
        setupTrips();
        chip=new LivePlay(this);refreshLook();
        catalog=new Catalog(this);dj=new RadioDJ(this,this,piper);configureDJ();
        manager=getSystemService(AudioManager.class);setupStories();
        universal=new UniversalDJ(this,piper,new UniversalDJ.Host(){
            public boolean begin(String name){return beginUniversal(name);}
            public void end(){
                if(!universalForeground)return;
                universalForeground=false;
                stopForeground(STOP_FOREGROUND_REMOVE);stopSelf();
                if(!dead && ready){ui.removeCallbacks(tick);ui.post(tick);}
            }
            public JSONObject settings(){return djSettings();}
            public Map<String,JSONObject> library(){return store.tracks;}
            public void show(JSONObject value){emit("universal",value);}
        });
        focus=new AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN).setAudioAttributes(attrs)
            .setOnAudioFocusChangeListener(change->{
                if(casting()||dead||universalForeground)return;
                if(change==AudioManager.AUDIOFOCUS_LOSS)pause(false);
                else if(change==AudioManager.AUDIOFOCUS_LOSS_TRANSIENT){if(wantsPlay)pause(true);else dj.stop();}
                else if(change==AudioManager.AUDIOFOCUS_LOSS_TRANSIENT_CAN_DUCK){duck=true;vinyl.finish(0,0);vinyl.reset();dj.duck(true);fade();}
                else if(change==AudioManager.AUDIOFOCUS_GAIN){duck=false;dj.duck(false);fade();if(shouldResume)play();}
            },ui).build();
        session=new MediaSession(this,"Ondia");
        session.setPlaybackToLocal(attrs);
        session.setSessionActivity(playerIntent());
        session.setCallback(new MediaSession.Callback(){
            @Override public void onPlay(){searchRevision++;play();}
            @Override public void onPrepare(){if(ready&&!dead){meta();status();}}
            @Override public void onPlayFromSearch(String query,Bundle extras){searchFromCar(query,extras);}
            @Override public void onSkipToQueueItem(long id){
                if(ready&&!dead&&sourceBrowser!=null){searchRevision++;selectQueueItem(sourceBrowser.find(id,queue));}
            }
            @Override public void onPlayFromMediaId(String id,Bundle extras){
                if(!ready||dead||id==null)return;
                searchRevision++;
                int at=sourceBrowser==null?-1:sourceBrowser.find(id,queue);
                if(at>=0)selectQueueItem(at);
                else if(car!=null){
                    CarCatalog.Item item=car.lookup(id);
                    if(item!=null)selectFromCar(item.play);
                }
            }
            @Override public void onCustomAction(String action,Bundle extra){
                if("ondia.speak".equals(action))carSpeak();
                else if("like".equals(action)||"shuffle".equals(action))control(action,0);
            }
            @Override public void onPause(){pause(false);}
            @Override public void onSkipToPrevious(){previous();}
            @Override public void onSkipToNext(){advance(false);}
            @Override public void onStop(){stopRadio();}
            @Override public void onSeekTo(long ms){seek((int)ms);}
        });
        if(Build.VERSION.SDK_INT>=33)registerReceiver(unplug,new IntentFilter(AudioManager.ACTION_AUDIO_BECOMING_NOISY),Context.RECEIVER_NOT_EXPORTED);
        else registerReceiver(unplug,new IntentFilter(AudioManager.ACTION_AUDIO_BECOMING_NOISY));
        getSystemService(NotificationManager.class).createNotificationChannel(new NotificationChannel(CHANNEL,"Reproducción",NotificationManager.IMPORTANCE_LOW));
        io.execute(()->{
            accounts.load();
            DJKeys loaded=DJKeys.read(new KeyVault(getApplicationContext()));
            StudioVoice savedStudio=null;
            boolean failedStudio=false;
            try{savedStudio=StudioVoice.unpack(new KeyVault(getApplicationContext()).read("studio"));}
            catch(Exception e){failedStudio=true;}
            final StudioVoice saved=savedStudio;
            final boolean failed=failedStudio;
            Map<String,JSONObject> m=store.read();loadSub(m);
            String library=CollectionStore.encode(m,true);
            ui.post(()->{
                if(dead)return;store.tracks=m;cached=library;
                apiKeys=loaded;
                studio=saved;studioFailed=failed;
                if(failed)studioNote="Android no pudo abrir el acceso del estudio. Vuelve a conectarlo.";
                validateOmni(store.options);
                updateWriters(store.options);
                String savedNote=Soul.clean(store.options.optString("soul",""));
                put(store.options,"soul",privateNote(savedNote)?"":savedNote);
                if(!canUse(store.options)){put(store.options,"engine","android");put(store.options,"voice","");}
                configureDJ();
                lyrics.library(m,store.address,store.token);
                loadQueue(m);
                scanLevels(false);
                ready=true;publishSource();hello();refreshPanel();if(playerPanel!=null && current()!=null)getArt(current());ui.post(tick);
            });
        });
    }
    // La colección de origen nunca se sustituye en disco. La sesión solo cambia
    // el catálogo que ven la interfaz, el reproductor y sus controles multimedia.
    private TripDesk trips;
    private volatile TripVault.Data trip;
    private String tripLibrary;
    private ArrayList<String> beforeQueue,beforeOriginal;
    private int beforeIndex,beforePosition,beforeRepeat,beforeStop;
    private boolean beforeShuffle,tripLevel;
    private JSONObject beforeBlocks;
    private Map<String,JSONObject> playbackTracks(){
        TripVault.Data data=trip;
        return data==null?store.tracks:data.songs;
    }
    private JSONObject visibleOptions(){
        if(trip==null)return store.options;
        JSONObject o=CollectionStore.parse(store.options.toString());
        put(o,"levelMusic",tripLevel);
        return o;
    }
    private void savePosition(int pos){
        if(trip==null){store.savePosition(pos);return;}
        long point=((long)index<<32)|(Math.max(0,pos)&0xffffffffL);
        getSharedPreferences("viajes",MODE_PRIVATE).edit().putLong(trip.id,point).apply();
    }
    boolean startTripJob(String id,TripService service){
        return ready&&!dead&&trips!=null&&trips.start(id,service);
    }
    void cancelTripJob(String id){if(trips!=null)trips.cancel(id);}
    private void setupTrips(){
        trips=new TripDesk(this,ui,piper,new TripDesk.Listener(){
            public void event(String event,JSONObject value){
                if("trips".equals(event)&&value.optJSONArray("items")!=carTrips){
                    carTrips=value.optJSONArray("items");invalidateCar();
                }
                if(ready&&!dead)emit(event,value);
            }
            public String activeId(){return trip==null?"":trip.id;}
            public boolean enter(TripVault.Data data,String library,boolean restart){
                if(!ready||dead||busy||testing!=null||subSaving||trip!=null)return false;
                pause(false);releasePlayer();music.clear();dj.discardAhead();bed.stop();
                beforeQueue=new ArrayList<>(queue);beforeOriginal=new ArrayList<>(original);
                beforeIndex=index;beforePosition=position;beforeRepeat=repeat;beforeShuffle=shuffle;
                beforeBlocks=blocks;beforeStop=stopAfter;
                stopAfter=0;lastTrack=null;repeating=false;art=null;live=false;speech="";
                gate++;planVersion++;familiesToken++;
                cancelElevenCatalog();catalogVersion++;if(catalogRequest!=null)catalogRequest.cancel(true);
                readingLyrics=false;lyrics.offline(true);
                trip=data;tripLibrary=library;tripLevel=true;
                queue.clear();queue.addAll(data.ids);original.clear();original.addAll(queue);
                repeat=0;shuffle=false;blocks=data.blocks;
                long point=restart?0:getSharedPreferences("viajes",MODE_PRIVATE).getLong(data.id,0L);
                index=Math.max(0,Math.min(queue.size()-1,(int)(point>>>32)));
                duration=current().optInt("duration");position=(int)point;
                if(position<0||position>=duration)position=0;
                dj.tape(data.dir,data.clips);configureDJ();
                invalidateCar();sendQueue();hello();play();return true;
            }
        });
    }
    private void leaveTrip(){
        if(trip==null)return;
        pause(false);releasePlayer();music.clear();bed.stop();dj.tape(null,null);
        trip=null;tripLibrary=null;
        queue.clear();queue.addAll(beforeQueue);original.clear();original.addAll(beforeOriginal);
        index=beforeIndex;position=beforePosition;repeat=beforeRepeat;shuffle=beforeShuffle;blocks=beforeBlocks;
        beforeQueue=null;beforeOriginal=null;beforeBlocks=null;stopAfter=beforeStop;
        duration=current().optInt("duration");lastTrack=null;repeating=false;
        gate++;planVersion++;readingLyrics=false;art=null;live=false;speech="";
        lyrics.offline(false);lyrics.library(store.tracks,store.address,store.token);
        configureDJ();invalidateCar();sendQueue();hello();getArt(current());status();
    }
    private boolean privateNote(String note){
        return !note.isEmpty()&&(apiKeys.privateValue(note)||studio!=null&&studio.privateValue(note)
                ||sub!=null&&sub.privateValue(note)||store.token.length()>=6&&note.contains(store.token));
    }
    private boolean handleTrip(String action,JSONObject cmd){
        switch(action){
            case "tripState":trips.send();return true;
            case "tripEstimate":
                trips.estimate(cmd,store.tracks,queue,index,blocks,likes,overrides,djSettings());return true;
            case "tripSuggest":trips.suggest(cmd,djSettings());return true;
            case "tripCancelSuggest":trips.cancelSuggestion();return true;
            case "tripCreate":case "tripRetry":
                if(cmd.has("name")&&privateNote(cmd.optString("name"))){trips.note("Quita los datos privados del nombre de la sesión.");return true;}
                if(busy||testing!=null||subSaving||keyBusy){trips.note("Espera a que terminen los cambios en la biblioteca y las claves.");return true;}
                trips.create(cmd,djSettings(),sub,store.address,store.token);return true;
            case "tripCancel":trips.cancel(null);return true;
            case "tripPlay":trips.play(cmd.optString("id"),cmd.optBoolean("restart"));return true;
            case "tripStop":leaveTrip();return true;
            case "tripDelete":trips.delete(cmd.optString("id"));return true;
        }
        if(trip==null)return false;
        // Toda la sesión se escucha en el orden que utilizó el guionista.
        switch(action){
            case "toggle":case "next":case "prev":case "jump":case "seek":case "skipTime":
            case "lyrics":case "lookupLyrics":case "saveLyrics":case "forgetLyrics":case "lyricsPrefs":case "lyricsOpen":
            case "chipOff":case "appearance":case "config":case "shelves":case "timer":
            case "request":case "silence":case "cancelLara":case "syncNotice":return false;
            case "play":int i=queue.indexOf(cmd.optString("id"));if(i>=0)switchTo(i);return true;
            default:msg("Sal de la sesión sin conexión para usar esa opción.");return true;
        }
    }


    private String cached="[]";
    void attach(MainActivity a){
        view=a;
        // Al regresar de Ajustes, reflejar los permisos sin reiniciar la canción.
        if(ready&&!dead&&foreground&&chip.standalone())publishNotification();
        hello();
    }
    void universalCommand(MainActivity a,String op,String id){
        if(!ready || dead || view!=a || universal==null)return;
        universal.command(op,id);
    }
    void hidden(MainActivity a){
        if(view!=a)return;
        dialAnalysis.cancel();
        interruptStory();
        if(listening!=null)listening.checkpoint();
        if(universal!=null)universal.hidden();
    }
    @Override public void onTaskRemoved(Intent rootIntent){
        interruptStory();
        if(listening!=null)listening.checkpoint();
        super.onTaskRemoved(rootIntent);
    }
    void detach(MainActivity a){if(view==a){writerDesk.cancelAll();hidden(a);universal.command("close","");view=null;ampVisible=false;spectrum.clear();vinyl.finish(0,0);vinyl.clear();readingLyrics=false;lyrics.cancelRead();}}
    private void emit(String event,Object val){if(view!=null)view.emit(event,val);}
    private void msg(String text){emit("msg",text);}
    private void hello(){
        if(view==null || !ready || dead)return;
        if(trip==null)lyrics.library(store.tracks,store.address,store.token);
        view.library(trip==null?cached:tripLibrary);
        JSONObject data=new JSONObject();put(data,"options",visibleOptions());put(data,"shelves",store.shelves);
        put(data,"url",store.address);put(data,"ai",store.ai);put(data,"voices",dj.voices());put(data,"busy",busyLabel);
        put(data,"styles",new JSONObject(overrides));
        put(data,"pack",piper.state());put(data,"energy",energy.state());put(data,"chip",chipState(true));
        put(data,"subsonic",subState());put(data,"credentials",credentials());put(data,"lyricSync",lyrics.syncState());
        put(data,"studioState",studioState());put(data,"omni",omniState());
        put(data,"syncNotice",!presets.getBoolean("syncNotice16",false));
        put(data,"stationHistory",recentStations);put(data,"dialAnalysis",true);
        emit("boot",data);sendQueue();state();updateChip(true);trips.send();
        cast.report();
        if(view.active())universal.refresh();
    }
    private void sendQueue(){
        if(sourceBrowser!=null)sourceBrowser.changed();
        JSONObject q=new JSONObject();put(q,"ids",new JSONArray(queue));put(q,"index",index);
        put(q,"sessionMood",sessionMood());
        put(q,"blocks",blocks);put(q,"shuffle",shuffle);put(q,"repeat",repeat);emit("queue",q);
    }
    private void saveQueue(){
        if(trip!=null){savePosition(position);sendQueue();return;}
        store.saveQueue(queueSnapshot());sendQueue();
    }
    private JSONObject queueSnapshot(){
        JSONObject q=new JSONObject();put(q,"ids",new JSONArray(queue));put(q,"original",new JSONArray(original));
        put(q,"index",index);put(q,"repeat",repeat);put(q,"shuffle",shuffle);
        put(q,"pins",order.save());put(q,"playlist",playlist);
        put(q,"planner",2);put(q,"blocks",blocks);return q;
    }
    private void loadQueue(Map<String,JSONObject> m){
        JSONObject old=store.queue();shuffle=old.optBoolean("shuffle");repeat=old.optInt("repeat",1);
        addValid(queue,old.optJSONArray("ids"));addValid(original,old.optJSONArray("original"));
        if(old.optInt("planner")==2 && old.optJSONObject("blocks")!=null && old.optJSONArray("ids")!=null && old.optJSONArray("ids").length()==queue.size())
            blocks=old.optJSONObject("blocks");
        if(queue.isEmpty())queue.addAll(m.keySet());
        if(original.isEmpty())original.addAll(queue);
        if(old.optJSONArray("ids")!=null&&old.optJSONArray("ids").length()==queue.size()){
            order.load(old.optJSONArray("pins"),queue.size());
            playlist=old.optString("playlist","");
            if(listTracks(store.shelves)==null)playlist="";
        }
        int savedIndex=old.optInt("index",0);
        index=Math.max(0,Math.min(queue.size()-1,savedIndex));
        JSONArray savedIds=old.optJSONArray("ids");
        boolean restorePosition=store.options.optBoolean("resumePosition",true);
        if(savedIds!=null&&savedIds.length()!=queue.size()){
            int mapped=queue.indexOf(savedIds.optString(savedIndex));
            if(mapped<0)restorePosition=false;else index=mapped;
        }
        position=restorePosition?store.position():0;duration=current().optInt("duration");
        if(position>=duration)position=0;
    }
    private void addValid(List<String> dest,JSONArray ids){
        if(ids==null)return;
        for(int i=0;i<ids.length();i++){String id=ids.optString(i);if(store.tracks.containsKey(id))dest.add(id);}
    }
    private JSONObject current(){return queue.isEmpty()?null:playbackTracks().get(queue.get(index));}
    private JSONObject djItem(int i, boolean repeatOne){
        JSONObject t=playbackTracks().get(queue.get(i));
        if(blocks.length()==0&&trip==null)return t;
        JSONObject tagged=new JSONObject();
        for(String key:new String[]{"id","title","artist","album","duration","src"})put(tagged,key,t.opt(key));
        if(trip!=null)put(tagged,"_tapeIndex",i);
        if(blocks.length()!=0)put(tagged,"inBlocks",true);
        if(!repeatOne)put(tagged,"block",blocks.optJSONObject(Integer.toString(i)));
        return tagged;
    }
    private JSONObject next(){
        if(queue.isEmpty())return null;
        if(repeat==2)return djItem(index,true);
        if(index+1<queue.size())return djItem(index+1,false);
        return repeat==1?djItem(0,false):null;
    }
    /** Solo metadatos de la cola efectiva. El planificador produce una única voz. */
    private void planDJ(){
        if(station!=null)return;
        if(directCast()&&!cast.dj()){priority();warmCache();return;}
        JSONArray path=new JSONArray();
        if(!queue.isEmpty() && stopAfter!=1){
            for(int step=1;step<=RadioDJ.LOOKAHEAD;step++){
                int i=repeat==2?index:index+step;
                if(i>=queue.size() && repeat!=1)break;
                if(stopAfter==2 && (blocks.length()==0 || i>=queue.size() || blocks.has(Integer.toString(i))))break;
                path.put(djItem(i%queue.size(),repeat==2));
            }
        }
        dj.horizon(path);
        priority();
        warmMusic();
    }
    private void warmCache(){
        if(station!=null)return;
        cache.plan(trip!=null?0:store.options.optInt("streamCache",4),wantsPlay,queue,index,
            repeat,stopAfter,blocks,store.tracks,sub,store.address,store.token);
    }
    private int following(){
        boolean stop=stopAfter==1 || stopAfter==2 &&
                (blocks.length()==0 || index+1>=queue.size() || blocks.has(Integer.toString(index+1)));
        int i=repeat==2?index:index+1;
        if(i>=queue.size() && repeat==1)i=0;
        return stop || i>=queue.size()?-1:i;
    }
    private JSONObject followingTrack(){
        int i=following();
        return i<0?null:playbackTracks().get(queue.get(i));
    }
    private void warmMusic(){
        if(station!=null)return;
        warmCache();
        if(directCast())return;
        cross.arm(wantsPlay?followingTrack():null);
    }
    private void state(){
        if(!ready || dead)return;
        lyrics.priority(queue,index);
        JSONObject s=new JSONObject();put(s,"index",index);put(s,"id",queue.get(index));put(s,"playing",wantsPlay);
        if(station!=null){
            put(s,"stationUrl",station.optString("url"));
            put(s,"stationInfo",station.optString("info"));
        }
        put(s,"station",station==null?"":station.optString("title"));put(s,"djTrack",castVoice!=null);
        put(s,"djTitle",castVoice==null?"":castVoice.title);
        put(s,"djArtist",castVoice==null?"":castVoice.artist);
        put(s,"loading",wantsPlay && !outputReady());put(s,"position",displayPosition());put(s,"duration",displayDuration());put(s,"speech",speech);put(s,"studio",dj.studio());put(s,"preview",dj.previewPending());put(s,"lara",dj.laraSample());
        put(s,"holding",dj.holding());put(s,"source",dj.sourceUrl().isEmpty()?"":dj.sourceTitle().isEmpty()?"Consultar fuente":dj.sourceTitle());
        put(s,"gainDb",shownDb=measuredGain());put(s,"introMs",shownIntro=introMs());put(s,"overlap",overlap);
        put(s,"sessionMood",sessionMood());
        if(amp!=AmpSettings.BYPASS)spectrum.describe(current(),s);
        put(s,"streamReady",cache.ready());put(s,"streamTarget",cache.target());put(s,"streamFailed",cache.failed());
        cross.describe(s);
        refreshPanel();put(s,"stopAfter",stopAfter);put(s,"live",live);put(s,"sleep",sleepAt==0?0:Math.max(0,sleepAt-SystemClock.elapsedRealtime()));emit("state",s);
    }
    private boolean showingSpectrum(){
        return station==null && ampVisible && amp!=AmpSettings.BYPASS && !dead && ready && view!=null && view.active()
                && wantsPlay && prepared && started && !waitingForVoice() && !casting();
    }
    private void refreshSpectrum(){
        if(!showingSpectrum()){spectrum.clear();return;}
        JSONObject track=current();
        spectrum.prepare(getApplicationContext(),track,position,duration,stream,cache,sub,store.address,store.token,
            data->{if(showingSpectrum() && track==current())emit("ampFrames",data);});
    }
    final Runnable tick=new Runnable(){
        public void run(){
            if(dead || universalForeground)return;
            if(station==null && wantsPlay && (cast.radio()?prepared:outputReady()) && !waitingForVoice() && !vinyl.held()){
                if(directCast())castPosition(cast.position());
                else{
                    try{position=player.getCurrentPosition();}catch(Exception ignored){}
                    if(retryDurationAt>0 && SystemClock.elapsedRealtime()>=retryDurationAt){
                        int updated=readDuration(player);
                        if(updated>0 && duration!=updated){duration=updated;meta();status();}
                    }
                    if(!vinyl.boosting){cross.check();outro.check();}
                }
                long now=SystemClock.elapsedRealtime();
                if(now-lastSave>10000){lastSave=now;savePosition(position);}
                if(view!=null && view.active())emit("tick",displayPosition());
            }
            meter();
            if(station==null && !casting() && (vinyl.held() || wantsPlay && prepared && vinyl.enabled()))vinyl.refresh();
            if(ampVisible)refreshSpectrum();
            if(sleepAt>0 && SystemClock.elapsedRealtime()>=sleepAt){sleepAt=0;pause(false);msg("Temporizador finalizado.");}
            if(wantsPlay && (chip.unified() || store.options.optBoolean("chip")))updateChip(false);
            refreshPanel();
            boolean visible=view!=null && view.active();
            // Una letra precargada puede aportar la primera marca mientras el
            // reproductor está en pausa y no hay más eventos de transporte.
            if(visible && shownIntro!=introMs())state();
            ui.postDelayed(this,readingLyrics && visible && outputReady() && wantsPlay && !waitingForVoice()?150:playerPanel!=null || visible?450:1800);
        }
    };
    /** La cola no cambia hasta comprobar que se puede abrir el micro y que
     * el siguiente tema está decodificado. La salida conserva su sesión,
     * ecualizador y nivelador hasta que el último fotograma queda a cero. */
    private final class Outro {
        private final TailReader reader=new TailReader();
        private final Runnable alarm=this::check,ramp=this::fadeOut;
        private NextTrack.Deck ending;
        private SessionGain endingLevel;
        private Sound endingSound;
        private int length;
        private long start;
        private float db,gain;

        void check(){
            ui.removeCallbacks(alarm);
            if(ending!=null || dead || !ready || !wantsPlay || !started || !prepared || directCast()
                    || player==null || duration<4000 || retryDurationAt!=0 || duck || live || overlap
                    || vinyl.held() || vinyl.boosting || cross.deck!=null || cross.returning
                    || repeat==2 || lastTrack==null || !dj.readyForOutro())return;
            int i=following();
            if(i<0 || i==index)return;
            JSONObject song=followingTrack();
            if(song==null || current()==null)return;
            int at;
            try{if(!player.isPlaying())return;at=player.getCurrentPosition();}
            catch(RuntimeException invalid){return;}
            if(at<0 || at>=duration || duration-at>26000 || Math.abs(at-position)>4000)return;
            if(cross.remote(song) && cross.requested!=song){
                cross.requested=song;
                music.queue(song,()->source(song));
            }
            int quiet=reader.check(storageIO,ui,getApplicationContext(),current(),duration,stream,cache,sub,store.address,store.token);
            int left=OutroFade.remaining(duration,at,quiet,sound.speed());
            if(left>OutroFade.FADE_MS || !music.ready(song)){
                int delay=left>OutroFade.FADE_MS?Math.min(700,Math.max(20,left-OutroFade.FADE_MS)):100;
                ui.postDelayed(alarm,delay);
                return;
            }
            NextTrack.Deck incoming=music.take(song);
            if(incoming==null)return;
            try{
                watch(incoming.player);
                if(!dj.openOutro(lastTrack,djItem(i,false))){incoming.release();warmMusic();return;}
            }catch(RuntimeException refused){incoming.release();return;}

            NextTrack.Deck old=new NextTrack.Deck(player,stream);
            SessionGain oldLevel=level;
            Sound oldSound=sound;
            float oldGain=volume,oldDb=gainDb;
            player=null;stream=null;level=new SessionGain();sound=new Sound();
            releasePlayer();
            listening.end();player=incoming.player;stream=incoming.stream;
            index=i;position=0;duration=readDuration(player);
            prepared=true;started=false;errors=0;art=null;repeating=false;planVersion++;
            gainDb=targetDb=desiredGain();updateVolume();
            // onTrack consume una sola vez el clip iniciado. Su onHold puede
            // cancelar el mezclador normal antes de que arranque esta rampa.
            startAudio();
            ending=old;endingLevel=oldLevel;endingSound=oldSound;
            db=oldDb;gain=oldGain;length=Math.max(160,Math.min(OutroFade.FADE_MS,left));
            start=SystemClock.elapsedRealtime();
            fadeOut();
            extendSession();savePosition(0);saveQueue();getArt(current());status();
        }
        int remaining(){
            return ending==null?0:Math.max(0,length-(int)(SystemClock.elapsedRealtime()-start));
        }
        private void fadeOut(){
            if(ending==null)return;
            long elapsed=SystemClock.elapsedRealtime()-start;
            if(dead || !wantsPlay || directCast() || elapsed>=length){finish();return;}
            float scale=gain*OutroFade.level(elapsed,length)*(duck?.25f:1f);
            endingLevel.set(ending.player,db+amp.gain(),scale,amp.left,amp.right);
            ui.postDelayed(ramp,20);
        }
        private void finish(){
            ui.removeCallbacks(ramp);
            if(ending==null)return;
            try{ending.player.setVolume(0,0);}catch(RuntimeException ignored){}
            endingLevel.reset();endingSound.reset();ending.release();
            ending=null;endingLevel=null;endingSound=null;
        }
        void cancel(){
            ui.removeCallbacks(alarm);reader.clear();finish();
        }
    }

    @Override public void onInfo(String message){if(dead)return;if(message.isEmpty())emit("voices",dj.voices());else msg(message);}
    @Override public void onAir(boolean active,String text){
        live=active;if(active){speech=text;vinyl.finish(0,0);vinyl.reset();}state();
    }
    private float bedLevel(){return (duck?0.25f:1f)*Math.max(0,Math.min(0.6f,store.options.optInt("bed",18)/100f));}
    @Override public void onIdle(){
        if(!dead && !wantsPlay && previewFocus && !dj.previewPending()){
            previewFocus=false;manager.abandonAudioFocusRequest(focus);
        }
    }
    @Override public void onPlan(){if(!dead && view!=null && !queue.isEmpty())state();}
    @Override public void onWarm(String label){
        if(!dead&&!directCast())bed.warm(label,store.options.optString("style"),attrs,bedLevel());
    }
    @Override public void onDiscard(){bed.discard();}
    private Runnable introJob;
    private void cancelIntro(){
        if(introJob!=null)ui.removeCallbacks(introJob);
        introJob=null;overlap=false;
    }
    private float envelope(){return (duck?.25f:1f)*(overlap?RadioMix.OVERLAY:1f);}
    private float introSpeed(){
        // Hasta arrancar no se sabe si esta salida admite la velocidad lenta.
        return Math.max(100,Math.min(125,store.options.optInt("speed",100)))/100f;
    }
    /** Se decide una sola vez, al abrir el micro, con música y voz preparadas.
     * La comprobación de tiempos posterior puede acortar esa ventana, nunca
     * abrir una mezcla que no se hubiese autorizado al cambiar de canción. */
    private boolean intro(final int request){
        if(!store.options.optBoolean("talkIntro",true) || !wantsPlay || !started || !prepared ||
                player==null || position!=0)return false;
        int remaining=dj.autoRemainingMs();
        if(remaining<=0)return false;
        int first=introMs();
        int wait=RadioMix.delay(first,duration,remaining,introSpeed());
        if(wait<0)return false;
        final MediaPlayer captured=player;
        introJob=new Runnable(){
            int limit=Math.min(first,duration);
            public void run(){
                if(this!=introJob || request!=gate || dead || !wantsPlay || captured!=player ||
                        !prepared || !dj.holding())return;
                limit=RadioMix.earliest(limit,introMs());
                if(!overlap){
                    if(!store.options.optBoolean("talkIntro",true))return;
                    int delay=RadioMix.delay(limit,duration,dj.autoRemainingMs(),introSpeed());
                    if(delay<0)return;
                    delay=Math.max(delay,outro.remaining());
                    if(delay>20){ui.postDelayed(this,Math.min(400,delay));return;}
                    // Nunca lanzar un tema avanzado por una búsqueda pendiente.
                    try{if(position!=0 || captured.getCurrentPosition()>100)return;}
                    catch(RuntimeException invalid){return;}
                    overlap=true;
                    ++fadeVersion;volume=envelope();updateVolume();
                    try{captured.start();}
                    catch(RuntimeException invalid){
                        overlap=false;volume=envelope();updateVolume();return;
                    }
                    errors=0;
                    bed.discard();bed.fade(0f,9);
                    ui.postDelayed(()->{if(this==introJob && request==gate && overlap)bed.stop();},180);
                    applySound();warmMusic();status();
                }
                // El reloj real de la canción protege frente a cambios de
                // velocidad, retrasos del sintetizador y marcas adelantadas.
                try{position=captured.getCurrentPosition();}
                catch(RuntimeException invalid){dj.endOverlap();return;}
                if(RadioMix.atLimit(limit,position,sound.speed())){dj.endOverlap();return;}
                ui.postDelayed(this,90);
            }
        };
        ui.postDelayed(introJob,Math.min(400,wait));
        return wait<200;
    }
    @Override public void onHold(boolean value,String label){
        if(station!=null)return;
        final int request=++gate;
        final boolean mixed=overlap;
        cancelIntro();
        if(dead||directCast()){
            bed.stop();
            // Cancelar una preparación de viaje, desactivar la voz o cambiar
            // de configuración también debe soltar la canción pendiente.
            if(!dead && !value && cast.dj() && started)ui.post(()->{
                if(!dead && request==gate && started && cast.dj() && !dj.holding()
                        && (castVoice!=null || !cast.hasTrack()))resumeCastSong();
            });
            return;
        }
        if(value){
            vinyl.reset();cross.cancel();
            if(player!=null && prepared && started && player.isPlaying()){
                player.pause();
                try{position=player.getCurrentPosition();}catch(Exception ignored){}
            }
            if(!intro(request))bed.start(label,store.options.optString("style"),attrs,bedLevel());
            else bed.discard();
            ui.post(()->{if(!dead && request==gate && dj.holding())status();});
            return;
        }
        bed.fade(0f,9);
        if(mixed && prepared && wantsPlay)fade(RadioMix.RELEASE);
        final MediaPlayer captured=player;
        ui.post(()->{
            if(dead || request!=gate || dj.holding())return;
            if(player==captured && prepared && wantsPlay){
                if(mixed){
                    // El tema ya suena. No repetir start(), el fundido inicial ni
                    // el primer compás cuando el DJ deja libre el canal.
                    dj.musicStarted(position);warmMusic();status();
                }else if(started)beginMusic();else startAudio();
            }else status();
            onIdle();
        });
        // El fundido se hace ya sobre la entrada de la canción, sin silencio intermedio.
        ui.postDelayed(()->{if(!dead && request==gate && !dj.holding())bed.stop();},180);
    }
    private void fade(){fade(0);}
    private void fade(int ms){
        final int version=++fadeVersion;
        final float to=envelope();
        if(waitingForVoice())bed.fade(bedLevel(),6);
        final float from=volume;final int steps=ms>0?Math.max(1,ms/24):live?6:20;
        ui.post(new Runnable(){int i;
            public void run(){
                if(dead || version!=fadeVersion)return;
                volume=from+(to-from)*(++i)/steps;
                updateVolume();
                if(i<steps)ui.postDelayed(this,24);
            }
        });
    }
    private void status(){
        if(!ready || dead)return;
        int state=wantsPlay?(outputReady()?PlaybackState.STATE_PLAYING:PlaybackState.STATE_BUFFERING):PlaybackState.STATE_PAUSED;
        PlaybackState.Builder controls=new PlaybackState.Builder().setActions(PlaybackState.ACTION_PLAY|PlaybackState.ACTION_PAUSE|
            PlaybackState.ACTION_PREPARE|PlaybackState.ACTION_PLAY_FROM_SEARCH|PlaybackState.ACTION_SKIP_TO_QUEUE_ITEM|
            PlaybackState.ACTION_PLAY_PAUSE|PlaybackState.ACTION_PLAY_FROM_MEDIA_ID|PlaybackState.ACTION_SKIP_TO_NEXT|PlaybackState.ACTION_SKIP_TO_PREVIOUS|PlaybackState.ACTION_STOP|PlaybackState.ACTION_SEEK_TO)
            .setActiveQueueItemId(sourceBrowser==null?-1:sourceBrowser.active())
            .addCustomAction("like",liked()?"Quitar de favoritas":"Añadir a favoritas",liked()?R.drawable.panel_liked:R.drawable.panel_like)
            .addCustomAction("shuffle",shuffle?"Desactivar mezcla":"Mezclar",R.drawable.panel_shuffle);
        if(station!=null)controls=new PlaybackState.Builder().setActions(PlaybackState.ACTION_PLAY|PlaybackState.ACTION_PAUSE|PlaybackState.ACTION_PLAY_PAUSE|PlaybackState.ACTION_STOP);
        if(carCanSpeak())controls.addCustomAction("ondia.speak","Habla ahora",R.drawable.wave);
        session.setPlaybackState(controls.setState(state,displayPosition(),wantsPlay && outputReady() && !waitingForVoice()?(directCast()?1f:sound.speed()):0f).build());
        if(foreground)publishNotification();
        state();updateChip(true);
    }
    private PendingIntent action(String s){
        return PendingIntent.getService(this,0,new Intent(this,RadioService.class).setAction(s),PendingIntent.FLAG_IMMUTABLE|PendingIntent.FLAG_UPDATE_CURRENT);
    }
    private Notification notification(){
        if(station==null&&chip.standalone())try{
            Notification card=chip.player(wantsPlay,dj.holding(),!outputReady(),displayTrack(),block(),
                    displayPosition(),displayDuration(),directCast()?1f:sound.speed(),art,playerIntent());
            if(card!=null)return card;
        }catch(RuntimeException|LinkageError unavailable){chip.playerFailed();}
        return mediaNotification();
    }
    private void publishNotification(){
        NotificationManager nm=getSystemService(NotificationManager.class);
        try{nm.notify(PLAYBACK_ID,notification());}
        catch(RuntimeException|LinkageError unavailable){
            // Una restricción de la interfaz no debe interrumpir el motor de audio.
            if(chip.standalone()){
                chip.playerFailed();
                try{nm.notify(PLAYBACK_ID,mediaNotification());}
                catch(RuntimeException|LinkageError ignored){}
            }
        }
    }
    private Notification mediaNotification(){
        JSONObject t=displayTrack();
        PendingIntent open=playerIntent();
        Notification.Builder b=new Notification.Builder(this,CHANNEL).setSmallIcon(chip.symbol()).setColor(chip.tint()).setLargeIcon(art).setContentTitle(t==null?"Ondia":t.optString("title"))
            .setContentText(castVoice!=null?castVoice.artist:dj.holding()?"Ondia  ·  DJ":t==null?"":t.optString("artist")).setContentIntent(open).setCategory(Notification.CATEGORY_TRANSPORT)
            .setOngoing(wantsPlay).setOnlyAlertOnce(true).setShowWhen(false);
        if(station!=null)b.addAction(wantsPlay?android.R.drawable.ic_media_pause:android.R.drawable.ic_media_play,wantsPlay?"Pausa":"Sintonizar",action("toggle"))
            .setStyle(new Notification.MediaStyle().setMediaSession(session.getSessionToken()).setShowActionsInCompactView(0));
        else b.addAction(liked()?R.drawable.panel_liked:R.drawable.panel_like,liked()?"Quitar de favoritas":"Añadir a favoritas",action("like"))
            .addAction(android.R.drawable.ic_media_previous,"Anterior",action("prev"))
            .addAction(wantsPlay?android.R.drawable.ic_media_pause:android.R.drawable.ic_media_play,wantsPlay?"Pausa":"Reproducir",action("toggle"))
            .addAction(android.R.drawable.ic_media_next,"Siguiente",action("next"))
            .addAction(R.drawable.panel_shuffle,shuffle?"Desactivar mezcla":"Mezclar",action("shuffle"))
            .setStyle(new Notification.MediaStyle().setMediaSession(session.getSessionToken()).setShowActionsInCompactView(1,2,3));
        if(chip.origin()&&Build.VERSION.SDK_INT>=31)b.setForegroundServiceBehavior(Notification.FOREGROUND_SERVICE_IMMEDIATE);
        if(!wantsPlay)b.setDeleteIntent(action("close"));
        return b.build();
    }
    private void meta(){
        JSONObject t=displayTrack();if(t==null)return;
        MediaMetadata.Builder b=new MediaMetadata.Builder().putString(MediaMetadata.METADATA_KEY_MEDIA_ID,
            station!=null||sourceBrowser==null?t.optString("id"):sourceBrowser.currentKey())
            .putString(MediaMetadata.METADATA_KEY_TITLE,t.optString("title"))
            .putString(MediaMetadata.METADATA_KEY_ARTIST,t.optString("artist")).putString(MediaMetadata.METADATA_KEY_ALBUM,t.optString("album"))
            .putString(MediaMetadata.METADATA_KEY_DISPLAY_TITLE,t.optString("title"))
            .putString(MediaMetadata.METADATA_KEY_DISPLAY_SUBTITLE,t.optString("artist"))
            .putString(MediaMetadata.METADATA_KEY_DISPLAY_DESCRIPTION,t.optString("album"))
            .putLong(MediaMetadata.METADATA_KEY_DURATION,displayDuration());
        if(art!=null){
            b.putBitmap(MediaMetadata.METADATA_KEY_ALBUM_ART,art);
            b.putBitmap(MediaMetadata.METADATA_KEY_DISPLAY_ICON,Bitmap.createScaledBitmap(art,128,128,true));
        }
        session.setMetadata(b.build());
    }
    byte[] cover(String id){
        TripVault.Data session=trip;
        if(session!=null){JSONObject t=session.songs.get(id);return t==null?null:TripFiles.cover(t);}
        JSONObject t=store.tracks.get(id);if(t==null)return null;
        return catalog.art(t,store.address,store.token,sub);
    }
    private void getArt(JSONObject track){
        long request=++coverGeneration;
        if(pendingPrint!=null)pendingPrint.cancel(true);
        printGeneration++;
        originalArt=null;prints.clear();
        art=null;meta();
        // Solo interesa la petición más reciente, también tras muchos saltos.
        if(pendingCover!=null)pendingCover.cancel(true);
        pendingCover=artwork.submit(()->{
            try{
                Bitmap bmp;
                if("demo".equals(track.optString("src"))){
                    BitmapFactory.Options opts=new BitmapFactory.Options();opts.inSampleSize=2;
                    try(java.io.InputStream input=getAssets().open("demo/covers.png")){
                        Bitmap sheet=BitmapFactory.decodeStream(input,null,opts);
                        int side=sheet.getHeight();
                        bmp=Bitmap.createBitmap(sheet,(track.getString("id").charAt(1)-'1')*side,0,side,side);
                    }
                } else {
                    byte[] data=cover(track.getString("id"));if(data==null)return;
                    bmp=BitmapFactory.decodeByteArray(data,0,data.length);
                }
                if(bmp==null)return;
                Bitmap cover=Bitmap.createScaledBitmap(bmp,320,320,true);
                ui.post(()->{
                    if(dead||request!=coverGeneration||current()!=track)return;
                    originalArt=cover;
                    printArt(track,true);
                });
            }catch(Exception ignored){}
        });
    }
    // La sesión, el panel y ambos caminos de notificación reciben el mismo bitmap.
    // Cambiar de apariencia nunca solicita otra descarga ni reinicia la reproducción.
    private void printArt(JSONObject track,boolean first){
        final Bitmap source=originalArt;
        final PlayerLook look=artLook;
        final long request=++printGeneration;
        if(pendingPrint!=null)pendingPrint.cancel(true);
        Bitmap cached=AlbumPrint.enabled(look)?prints.get(look):source;
        if(cached!=null){displayArt(cached,first);return;}
        pendingPrint=artwork.submit(()->{
            Bitmap result=source;
            try{
                int side=source.getWidth();
                int[] pixels=new int[side*side];
                source.getPixels(pixels,0,side,0,0,side,side);
                int[] painted=AlbumPrint.paint(pixels,side,look);
                if(Thread.currentThread().isInterrupted())return;
                result=Bitmap.createBitmap(painted,side,side,Bitmap.Config.ARGB_8888);
            }catch(RuntimeException unavailable){/* Conservar la portada original. */}
            final Bitmap output=result;
            ui.post(()->{
                if(dead||request!=printGeneration||current()!=track||originalArt!=source)return;
                prints.put(look,output);
                if(look!=artLook){printArt(track,first);return;}
                displayArt(output,first);
            });
        });
    }
    private void displayArt(Bitmap image,boolean first){
        art=image;
        meta();
        if(first)status();
        else{refreshPanel();refreshArtworkNotice();}
    }
    private void releasePlayer(){
        dialAnalysis.cancel();
        interruptStory();
        listening.pause();station=null;
        if(directCast()){
            if(cast.dj()){
                if(dj.holding())dj.stop();
                castVoice=null;castMusicRunning=false;
            }
            cast.unload();
        }
        vinyl.clear();
        cross.cancel();
        cancelIntro();gainVersion++;level.reset();
        fadeVersion++;volume=envelope();sound.reset();
        prepared=false;started=false;
        NextTrack.closeStream(stream);stream=null;
        MediaPlayer old=player;player=null;
        if(old!=null)try{old.release();}catch(Exception ignored){}
    }
    private MediaDataSource source(JSONObject t) throws java.io.IOException {
        if(trip!=null)throw new java.io.IOException();
        MediaDataSource input=cache.source(t,sub,store.address,store.token);
        if(input instanceof SubsonicStream || input instanceof Net.Stream || cache.retaining())
            return new VinylTap(input);
        return input;
    }
    /** El gesto no cambia el estado lógico de reproducción ni vuelve a abrir
     * la pista. Se pausa el plato una vez y se hace como máximo una búsqueda
     * al soltarlo. Las órdenes tardías nunca arrancan la siguiente canción. */
    private final class Plate {
        final VinylAudio audio=new VinylAudio();
        MediaPlayer captured;
        int origin;
        boolean boosting;
        float base,peak;
        long launch;
        final Runnable timeout=()->finish(0,0);
        final Runnable easing=this::ease;
        boolean enabled(){return station==null && "surco".equals(store.options.optString("skinId"));}
        boolean showing(){return enabled()&&view!=null&&view.active();}
        boolean held(){return captured!=null;}
        void warm(boolean direct){
            if(!dead && prepared && wantsPlay && started && showing() && !live && !cross.returning && cross.deck==null)
                audio.prepare(getApplicationContext(),current(),position,stream,cache,sub,store.address,store.token,direct);
        }
        void reset(){
            ui.removeCallbacks(timeout);
            ui.removeCallbacks(easing);
            if(held())audio.stop();
            captured=null;
            if(boosting && !dead && player!=null && prepared){
                try{if(player.isPlaying())sound.tempo(player,base);}catch(RuntimeException ignored){}
            }
            boosting=false;
        }
        void clear(){reset();audio.clear();}
        void refresh(){
            if(!showing()){
                if(held())finish(0,0);
                clear();return;
            }
            if(!held())warm(false);
        }
        void command(JSONObject cmd){
            if(dead || !ready || player==null || !prepared || !wantsPlay ||
                    !started || duration<=0 || queue.isEmpty() || !queue.get(index).equals(cmd.optString("id")))return;
            String phase=cmd.optString("phase");
            if("cancel".equals(phase)){finish(0,0);return;}
            if(!showing()||live||overlap||duck||dj.holding()||cross.deck!=null){
                if(held())finish(0,0);
                return;
            }
            int delta=(int)Math.round(Math.max(-8000,Math.min(8000,cmd.optDouble("delta",0))));
            if("hold".equals(phase)){
                if(held())return;
                reset();
                try{
                    if(!player.isPlaying())return;
                    cross.stopBlend();
                    if(cross.returning){
                        ui.removeCallbacks(cross.restore);
                        cross.returning=false;
                        sound.tempo(player,cross.normal);
                    }
                    origin=position=player.getCurrentPosition();
                    base=sound.speed();
                    player.pause();
                    captured=player;
                    warm(true);
                    audio.hold(origin,Math.min(1.5f,volume*RadioMix.linear(gainDb)),attrs);
                }catch(RuntimeException problem){finish(0,0);return;}
            }else if(!held())return;
            else if("release".equals(phase)){
                finish(delta,cmd.optDouble("rate",0));return;
            }else if("move".equals(phase)){
                audio.move(point(delta));
            }else return;
            // Si el WebView pierde el puntero no dejar la canción frenada.
            ui.removeCallbacks(timeout);ui.postDelayed(timeout,1600);
        }
        int point(int delta){
            return (int)Math.max(0,Math.min((long)duration-1,(long)origin+delta));
        }
        void finish(int delta,double rate){
            if(!held())return;
            MediaPlayer old=captured;
            reset();
            if(dead || old!=player || !prepared || !started || !wantsPlay || dj.holding())return;
            position=point(delta);
            try{
                if(position!=origin)old.seekTo(position,MediaPlayer.SEEK_CLOSEST);
            }catch(RuntimeException unsupported){position=origin;}
            try{
                old.start();
                dj.syncPosition(position);
                if(rate>base && !duck && !live){
                    peak=(float)Math.min(1.40,rate);
                    if(peak>base+.025f && sound.tempo(old,peak)){
                        launch=SystemClock.elapsedRealtime();boosting=true;ui.postDelayed(easing,45);
                    }
                }
                savePosition(position);status();
            }catch(RuntimeException problem){if(old==player)failed();}
        }
        void ease(){
            if(!boosting || dead || player==null || !wantsPlay || !prepared)return;
            float t=(SystemClock.elapsedRealtime()-launch)/740f;
            try{
                if(player.isPlaying() && t<1 && sound.tempo(player,base+(peak-base)*(1-t)*(1-t))){
                    ui.postDelayed(easing,45);return;
                }
            }catch(RuntimeException ignored){}
            reset();status();
        }
    }

    private void watch(MediaPlayer mp){
        mp.setWakeMode(this,PowerManager.PARTIAL_WAKE_LOCK);
        mp.setOnCompletionListener(p->{if(player==p && wantsPlay){listening.tail(duration);advance(true);}});
        mp.setOnErrorListener((p,what,extra)->{if(p==player)failed();return true;});
        mp.setOnPreparedListener(this::trackReady);
    }
    private void prepare(){
        JSONObject t=current();
        warmCache();
        priority();
        try{
            NextTrack.Deck cached=music.take(t);
            MediaPlayer mp=player=cached!=null?cached.player:music.players.get();
            stream=cached==null?null:cached.stream;
            if(cached==null)mp.setAudioAttributes(attrs);
            watch(mp);
            getArt(t);
            if(cached!=null){trackReady(mp);return;}
            if("demo".equals(t.optString("src"))){
                try(AssetFileDescriptor fd=getAssets().openFd("demo/"+t.getString("id").substring(1)+".mp3")){
                    mp.setDataSource(fd.getFileDescriptor(),fd.getStartOffset(),fd.getLength());
                }
            }else if("local".equals(t.optString("src")))mp.setDataSource(this,Uri.parse(t.getString("uri")));
            else{stream=source(t);mp.setDataSource(stream);}
            mp.prepareAsync();status();
        }catch(Exception e){failed();}
    }
    /** Segundo plato durante el cruce. No duplica ni la sesión multimedia ni el
     * índice de la cola. Las letras, el DJ y la tarjeta cambian juntos al relevo. */
    private final class MixDeck {
        private JSONObject target,requested;
        private NextTrack.Deck deck;
        private BeatMix plan;
        private Sound fx;
        private SessionGain gain;
        private boolean scheduled,returning,locked,checkedPhase,correcting;
        private float outgoing=1f,normal,initial;
        private int restoreAt,lastMovement,priorPosition,lastOutgoing,lastIn;
        private String fromId;
        private long nextFrame,lastAdvance;
        private static final int FRAME_MS=180;
        private final Runnable trigger=this::launch;
        private final Runnable fader=this::blend;
        private final Runnable restore=this::relax;

        boolean enabled(){return station==null&&!directCast()&&store.options.optBoolean("beatMix",false);}
        private int seconds(){return BeatMix.seconds(store.options.optInt("mixSeconds",8));}
        private boolean wide(){return store.options.optBoolean("wideMix",true);}
        private int limit(){return BeatMix.percent(store.options.optInt("mixLimit",8));}
        private boolean distinct(JSONObject t){
            return t!=null && current()!=null && !current().optString("id").equals(t.optString("id"));
        }
        private boolean remote(JSONObject t){
            return t!=null&&("subsonic".equals(t.optString("src"))||"remote".equals(t.optString("src")));
        }
        /** El rodillo parte del mismo instante que el fundido. Si cambia la cola,
         * nunca presentar como entrante una pista que no está en el segundo plato. */
        private boolean clock(JSONObject s,long now){
            boolean mixing=deck!=null && plan!=null && target!=null && target==followingTrack()
                    && queue.get(index).equals(fromId) && wantsPlay && prepared && started;
            put(s,"mixing",mixing);
            if(!mixing)return false;
            put(s,"mixFrom",fromId);
            put(s,"mixTo",target.optString("id"));
            put(s,"mixIndex",following());
            put(s,"mixProgress",plan.progress(lastOutgoing));
            put(s,"mixPivot",plan.correctionEnd());
            put(s,"mixRemainingMs",Math.max(0,Math.round((plan.end-lastOutgoing)/normal)));
            put(s,"mixRunning",lastOutgoing<plan.end && now-lastAdvance<FRAME_MS);
            return true;
        }
        void describe(JSONObject s){
            JSONObject t=enabled()?followingTrack():null;
            BeatIndex.Grid a=enabled()?beats.grid(current(),true):null,b=beats.grid(t,false);
            put(s,"bpm",a==null?0:Math.round(a.bpm*10)/10.0);
            put(s,"nextBpm",b==null?0:Math.round(b.bpm*10)/10.0);
            put(s,"detectedBpm",a==null?0:Math.round(a.detectedBpm*10)/10.0);
            put(s,"nextDetectedBpm",b==null?0:Math.round(b.detectedBpm*10)/10.0);
            put(s,"beatManual",beats.hasChoice(current()));
            put(s,"nextBeatManual",beats.hasChoice(t));
            put(s,"nextBeatId",t==null?"":t.optString("id"));
            put(s,"beatScale",a==null?1:a.scale);
            put(s,"nextBeatScale",b==null?1:b.scale);
            boolean mixing=clock(s,SystemClock.elapsedRealtime());
            int pattern=mixing?plan.pattern:BeatMix.pattern(a,b,limit(),wide());
            String text=directCast()?(cast.dj()?"DJ por pistas":"Solo canción"):!enabled()?"Desactivada":!wantsPlay?"En espera":
                    mixing?(locked?(pattern>1?"Mezcla "+BeatMix.relation(pattern):"Mezclando al ritmo"):
                            pattern<0?"Relevo al pulso":"Fundiendo canciones"):
                    returning?"Recuperando el tempo original":
                    !distinct(t)?"Sin cambio de canción":
                    dj.reserveIntro()?"Entrada reservada al DJ":
                    a==null||b==null?"Fundido si falta el pulso":
                    pattern<0?"Relevo al pulso":pattern>1?"Pulsos "+BeatMix.relation(pattern):
                    pattern==0?"Fundido · Tempos alejados":"Pulsos compatibles";
            put(s,"mixStatus",text);
        }

        void arm(JSONObject song){
            JSONObject next=enabled() && distinct(song)?song:null;
            if(target!=next || (next!=null && dj.reserveIntro() && (deck!=null || scheduled))){
                stopBlend();
                if(requested!=null)music.clear();
                requested=null;
            }
            target=next;
            if(target!=null)beats.prime(current(),target,sub,store.address,store.token);
            else beats.clear();
            // La caché guarda los archivos. Este segundo reproductor solo
            // abre la pista de red cuando se acerca el cruce.
            if(deck==null && (song==null||!remote(song)||requested!=song))
                music.queue(remote(song)?null:song,null);
        }
        private boolean available(){
            return !dead && wantsPlay && prepared && started && player!=null && !returning &&
                    target!=null && enabled() && !live && !overlap && !dj.reserveIntro() &&
                    target==followingTrack() && duration>0;
        }
        void check(){
            if(deck!=null||scheduled||!available())return;
            int left=Math.round((duration-position)/sound.speed());
            if(left<BeatMix.MIN_MS || left>seconds()*1000+18000)return;
            if(remote(target)&&requested!=target){
                final JSONObject item=requested=target;
                music.queue(item,()->source(item));
            }
            if(left>seconds()*1000+2500 || !music.ready(target))return;
            scheduled=true;ui.post(trigger);
        }
        private void launch(){
            scheduled=false;
            if(!available() || !music.ready(target))return;
            try{
                if(!player.isPlaying())return;
                int at=player.getCurrentPosition();
                float speed=sound.speed();
                int nextMs=music.duration(target);
                if(nextMs<=0)nextMs=target.optInt("duration");
                BeatMix timing=BeatMix.plan(duration,nextMs,at,speed,seconds(),limit(),
                        beats.grid(current(),true),beats.grid(target,false),wide());
                if(timing==null)return;
                int until=Math.round((timing.start-at)/speed);
                if(until>9){
                    scheduled=true;ui.postDelayed(trigger,Math.min(450,Math.max(1,until-7)));return;
                }
                deck=music.take(target);
                if(deck==null)return;
                MediaPlayer mp=deck.player;
                if(nextMs<3*(timing.end-at)*timing.ratio-100){stopBlend();return;}
                plan=timing;normal=speed;
                fx=new Sound();gain=new SessionGain();
                mp.setOnCompletionListener(this::broken);
                mp.setOnErrorListener((p,what,extra)->{broken(p);return true;});
                mp.setOnPreparedListener(null);
                mp.setWakeMode(RadioService.this,PowerManager.PARTIAL_WAKE_LOCK);
                mp.setVolume(0f,0f);
                mp.start();
                locked=timing.matched && fx.tempo(mp,(float)(speed*timing.ratio));
                if(!locked)fx.tempo(mp,speed);
                fx.tone(mp,store.options.optString("eq","flat"),amp);
                priorPosition=lastIn=0;lastMovement=lastOutgoing=at;checkedPhase=correcting=false;
                fromId=queue.get(index);
                lastAdvance=SystemClock.elapsedRealtime();nextFrame=lastAdvance+FRAME_MS;
                state();blend();
            }catch(RuntimeException refused){stopBlend();}
        }
        private void broken(MediaPlayer mp){
            if(deck!=null&&mp==deck.player){stopBlend();state();}
        }
        private float targetGain(){
            if(trip!=null)return tripLevel?RadioMix.music((float)target.optDouble("gainDb",0)):0;
            return store.options.optBoolean("levelMusic",true)?RadioMix.music(energy.gainDb(target.optString("id"))):0;
        }
        private void blend(){
            if(deck==null)return;
            if(!available()){stopBlend();state();return;}
            long now=SystemClock.elapsedRealtime();
            try{
                int at=player.getCurrentPosition(),inside=deck.player.getCurrentPosition();
                if(inside!=priorPosition){lastMovement=at;priorPosition=inside;}
                if(at!=lastOutgoing){lastIn=inside;lastOutgoing=at;lastAdvance=now;}
                // Un fallo de precarga o una red parada nunca debe silenciar
                // el tema que seguía sonando. Reintentar por la ruta normal.
                if(at-lastMovement>650*normal || inside-lastIn>650*fx.speed()){
                    stopBlend();state();return;
                }
                float p=plan.progress(at);
                if(locked && !checkedPhase && p>=.12f && inside>0){
                    checkedPhase=true;
                    double ratio=plan.compensate(at,inside,limit(),beats.grid(target,false));
                    if(ratio!=plan.ratio && deck.player.isPlaying())
                        correcting=fx.tempo(deck.player,(float)(normal*ratio));
                }
                if(correcting && p>=plan.correctionEnd() && deck.player.isPlaying()){
                    correcting=false;
                    locked=fx.tempo(deck.player,(float)(normal*plan.ratio));
                }
                p=plan.envelope(at);
                outgoing=BeatMix.outgoing(p);
                updateVolume();
                gain.set(deck.player,targetGain()+amp.gain(),volume*BeatMix.incoming(p),amp.left,amp.right);
                ui.postDelayed(fader,24);
            }catch(RuntimeException gone){stopBlend();state();return;}
            // El WebView interpola. Reajustar su reloj sin reenviar todo el
            // estado, sin más lecturas de MediaPlayer ni otro temporizador.
            if(now>=nextFrame && view!=null && view.active()){
                nextFrame=now+FRAME_MS;
                JSONObject frame=new JSONObject();
                if(clock(frame,now))emit("mixFrame",frame);
            }
        }
        /** Pasar al reproductor que ya suena. No llamar otra vez a start, no
         * buscar al segundo cero y no volver a aplicar el fundido inicial. */
        boolean adopt(){
            if(deck==null || !available())return false;
            final int i=following();
            MediaPlayer incoming=deck.player;
            int pos,ms;
            try{
                pos=incoming.getCurrentPosition();ms=incoming.getDuration();
                if(ms<=0)ms=target.optInt("duration");
                if(pos<=0||pos>=ms||!incoming.isPlaying())return false;
                watch(incoming);
            }catch(RuntimeException gone){return false;}
            NextTrack.Deck next=deck;deck=null;
            Sound nextFx=fx;SessionGain nextGain=gain;
            fx=null;gain=null;
            float base=normal;
            releasePlayer();
            listening.end();player=incoming;stream=next.stream;sound=nextFx;level=nextGain;
            index=i;position=pos;duration=ms;prepared=started=true;
            errors=0;art=null;repeating=false;planVersion++;
            gainDb=targetDb=desiredGain();volume=envelope();updateVolume();
            extendSession();
            savePosition(pos);saveQueue();getArt(current());
            JSONObject t=djItem(index,false);
            dj.onTrack(lastTrack,t,next(),false,pos);lastTrack=t;
            dj.musicStarted(pos);
            if(Math.abs(sound.speed()-base)>.0005f){
                normal=base;initial=sound.speed();restoreAt=pos;returning=true;
                ui.postDelayed(restore,110);
            }
            planDJ();status();
            return true;
        }
        /** Recuperación con la posición real de la entrante, no con el reloj
         * de pared. No cambiar parámetros de un reproductor ya pausado. */
        private void relax(){
            if(!returning || dead || !wantsPlay || !prepared || player==null)return;
            try{
                if(!player.isPlaying()){ui.postDelayed(restore,400);return;}
                position=player.getCurrentPosition();
                float t=(position-restoreAt)/4000f;
                if(t<1 && sound.tempo(player,BeatMix.ease(initial,normal,t))){
                    ui.postDelayed(restore,110);return;
                }
                sound.tempo(player,normal);
            }catch(RuntimeException ignored){}
            returning=false;status();
        }
        private void stopBlend(){
            ui.removeCallbacks(trigger);ui.removeCallbacks(fader);
            scheduled=false;
            boolean restoreVolume=deck!=null && outgoing<1f && !dead && wantsPlay && prepared;
            if(deck!=null){
                NextTrack.Deck old=deck;deck=null;
                if(fx!=null)fx.reset();
                if(gain!=null)gain.reset();
                old.release();
            }
            if(restoreVolume)volume*=outgoing;
            plan=null;fromId=null;fx=null;gain=null;outgoing=1f;
            if(restoreVolume)fade(120);
        }
        void cancel(){
            outro.cancel();
            stopBlend();ui.removeCallbacks(restore);returning=false;
            beats.clear();
            requested=target=null;
        }
    }

    private void trackReady(MediaPlayer p){
        if(p!=player || prepared || dead)return;
        try{
            prepared=true;duration=readDuration(p);meta();
            gainDb=targetDb=desiredGain();updateVolume();
            if(position>0 && position<duration)p.seekTo(position);else position=0;
            if(wantsPlay)startAudio();else status();
        }catch(RuntimeException error){if(p==player)failed();}
    }
    // Un stream puede empezar a sonar antes de que el decodificador conozca
    // la duración. Conserva la de la biblioteca y revisa el dato en el reloj
    // de reproducción, sin crear callbacks que sobrevivan a un cambio de pista.
    private long retryDurationAt;
    private int readDuration(MediaPlayer p){
        int measured=0;
        try{measured=p.getDuration();}catch(IllegalStateException unavailable){}
        retryDurationAt=measured>0?0:SystemClock.elapsedRealtime()+2000;
        return measured>0?measured:Math.max(0,current().optInt("duration"));
    }
    private void failed(){
        // Un fallo al preparar la salida de radio puede afectar a toda la
        // cola. Conservar tema y destino, y reintentar solo al pulsar Play.
        if(cast!=null && cast.radio()){
            String stage=player instanceof AirPlayer?((AirPlayer)player).failureStage():"iniciar la radio";
            boolean resumeDeck=started;
            pause(false);
            releasePlayer();
            started=resumeDeck;
            errors=0;
            msg("Cast no pudo "+stage+" para «"+current().optString("title")+"». Pulsa reproducir para reintentar.");
            status();
            return;
        }
        releasePlayer();dj.stop();
        msg("No se pudo reproducir «"+current().optString("title")+"». Comprueba la fuente o el formato.");
        if(wantsPlay && ++errors<Math.min(4,queue.size()) && (index+1<queue.size() || repeat==1)){
            ui.postDelayed(()->{if(wantsPlay && player==null && !dead && !directCast())advance(false);},800);
        }else {errors=0;pause(false);}
    }
    // El sistema envía las teclas de volumen al destino activo. No escribir
    // el nivel del móvil al conectar ni modificar receptores silenciados.
    private VolumeProvider receiverVolume;
    private void syncCastControls(JSONObject data){
        if(session==null)return;
        if(!data.optBoolean("selected",false)){
            if(receiverVolume!=null){
                receiverVolume=null;
                session.setPlaybackToLocal(attrs);
            }
            return;
        }
        int value=data.optInt("volume",-1);
        int control=value<0?VolumeProvider.VOLUME_CONTROL_FIXED:VolumeProvider.VOLUME_CONTROL_ABSOLUTE;
        if(receiverVolume!=null&&receiverVolume.getVolumeControl()==control){
            if(value>=0&&value!=receiverVolume.getCurrentVolume())receiverVolume.setCurrentVolume(value);
            return;
        }
        receiverVolume=new VolumeProvider(control,100,Math.max(0,value)){
            @Override public void onAdjustVolume(int direction){
                if(direction!=AudioManager.ADJUST_RAISE&&direction!=AudioManager.ADJUST_LOWER)return;
                onSetVolumeTo(getCurrentVolume()+direction*4);
            }
            @Override public void onSetVolumeTo(int volume){
                ui.post(()->{
                    if(!dead&&receiverVolume==this&&casting()&&getVolumeControl()==VOLUME_CONTROL_ABSOLUTE)
                        cast.volume(Math.min(100,Math.max(0,volume)));
                });
            }
        };
        session.setPlaybackToRemote(receiverVolume);
    }
    private final class CastHost implements CastPlayback.Host {
        public void changed(JSONObject data){if(!dead){syncCastControls(data);emit("cast",data);}}
        public void connected(){
            interruptStory();
            if(dead||!ready||current()==null){cast.stop();return;}
            if(cast.radio() && air!=null){startRadioStream();return;}
            // Al restablecer la red seguimos en el mismo segmento. Conservar
            // el clip y su reloj evita pedir otra voz o volver al principio.
            if(cast.dj() && directDJ){prepareCast();return;}
            if(prepared&&player!=null){
                try{
                    if(player.isPlaying())player.pause();
                    position=player.getCurrentPosition();
                }catch(RuntimeException ignored){}
            }
            boolean resumeAfterFocus=shouldResume&&!wantsPlay;
            planVersion++;gate++;shouldResume=previewFocus=duck=false;
            dj.stop();gate++;dj.duck(false);bed.stop();
            live=false;speech="";
            directDJ=cast.dj();
            dj.castOutput(directDJ);
            if(!cast.radio()&&!directDJ){dj.discardAhead();lastTrack=null;}
            // Cambiar la ruta no cuenta como una nueva canción para el DJ.
            boolean resumeDeck=(cast.radio()||directDJ)&&started;
            releasePlayer();music.clear();
            started=resumeDeck;
            manager.abandonAudioFocusRequest(focus);
            savePosition(position);
            if(resumeAfterFocus)play();
            else if(cast.radio())startRadioStream();
            else prepareCast();
        }
        public void progress(boolean playing,int ms,boolean refresh){
            if(dead||!casting())return;
            if(!cast.radio())castPosition(ms);
            // Las órdenes recibidas desde el mando siguen el mismo recorrido
            // que la notificación, sin volver a enviarlas al receptor.
            if(refresh&&playing!=wantsPlay){
                if(playing)play();else pause(false);
            }else if(refresh){
                savePosition(position);status();
            }
            if(cast.dj()){
                boolean running=playing && cast.ready();
                if(castVoice!=null){
                    if(running && !castVoice.confirmed){
                        castVoice.confirmed=true;
                        dj.castVoiceStarted();
                    }
                }else{
                    if(running && !castMusicRunning)dj.musicStarted(position);
                    castMusicRunning=running;
                }
            }
        }
        public void voiceUnavailable(){
            if(dead||!cast.dj()||castVoice==null)return;
            msg("Cast no ha podido reproducir la voz. Se omite esta intervención.");
            endCastVoice(false);
        }
        public void finished(){
            if(dead||!directCast())return;
            if(castVoice!=null)endCastVoice(castVoice.confirmed);
            else advance(true);
        }
        public void suspended(){
            if(dead||!ready)return;
            if(wantsPlay)pause(false);
            else {savePosition(position);status();}
        }
        public void closed(boolean stopped,String error){
            if(dead||!ready)return;
            if(directDJ){
                directDJ=false;
                dj.stop();dj.castOutput(false);
                gate++;castVoice=null;castMusicRunning=false;
                live=false;speech="";meta();
            }
            leaveRadio();
            savePosition(position);
            if(!error.isEmpty())msg(error);
            if(stopped&&wantsPlay)pause(false);
            else if(wantsPlay)play();
            else status();
        }
    }
    // El índice de la cola, los favoritos y la posición persistida siempre
    // se refieren a la canción. Solo la interfaz y el receptor ven el segundo
    // reloj mientras suena la presentación, incluso si se pidió a mitad.
    private static final class CastVoice {
        final byte[] audio;
        final int length;
        final String title,artist;
        final JSONObject display=new JSONObject();
        int cursor;
        boolean confirmed;
        CastVoice(JSONObject song,byte[] bytes,int ms){
            audio=bytes;length=ms;
            title="DJ · "+song.optString("title","Ondia");
            String by=song.optString("artist","");
            artist=by.isEmpty()?"DJ de Ondia":"Ondia · "+by;
            put(display,"id",song.optString("id"));put(display,"title",title);
            put(display,"artist",artist);put(display,"album","DJ por pistas");
            put(display,"duration",ms);
        }
    }
    private CastVoice castVoice;
    private boolean directDJ,castMusicRunning;
    private JSONObject displayTrack(){if(station!=null)return station;return castVoice==null?current():castVoice.display;}
    private int displayPosition(){if(station!=null)return 0;return castVoice==null?position:castVoice.cursor;}
    private int displayDuration(){if(station!=null)return 0;return castVoice==null?duration:castVoice.length;}
    private void castPosition(int ms){
        if(castVoice==null)position=ms;
        else castVoice.cursor=ms;
    }
    public void onCastVoice(byte[] audio,int length,String text){
        if(dead||!cast.dj()||!started||!dj.holding()||castVoice!=null||current()==null)return;
        // «Habla ahora» deja sonar el tema durante la síntesis. Guardamos el
        // punto exacto solo cuando la locución validada va a reemplazarlo.
        if(cast.hasTrack())position=cast.position();
        savePosition(position);
        castVoice=new CastVoice(current(),audio,length);
        sendCastVoice();
    }
    private void sendCastVoice(){
        CastVoice clip=castVoice;
        castMusicRunning=false;
        cast.loadVoice(clip.audio,clip.title,clip.artist,clip.cursor,clip.length,wantsPlay);
        meta();status();
    }
    private void endCastVoice(boolean complete){
        if(!cast.dj() || (castVoice==null && !dj.holding()))return;
        dj.finishCastVoice(complete);
        resumeCastSong();
    }
    private void resumeCastSong(){
        gate++;
        castVoice=null;live=false;speech="";
        meta();
        prepareCast();
    }
    private void prepareCast(){
        JSONObject t=current();
        if(t==null){cast.stop();return;}
        warmCache();priority();getArt(t);
        if(cast.dj()){
            if(castVoice!=null){sendCastVoice();return;}
            if(!started){
                started=true;
                JSONObject item=djItem(index,repeating);repeating=false;
                dj.onTrack(lastTrack,item,next(),lastTrack==null,position);
                lastTrack=item;planDJ();
                if(cast.hasTrack()){status();return;}
            }else if(wantsPlay&&!dj.holding())dj.resume();
            // onTrack puede haber entregado una voz de inmediato o iniciado
            // la lectura breve de un clip almacenado en el viaje.
            if(castVoice!=null||dj.holding()){status();return;}
        }
        castMusicRunning=false;
        cast.load(t,position,duration,wantsPlay,cache,sub,store.address,store.token);
        status();
    }
    private boolean repeating;
    private void startAudio(){
        if(directCast()||dj.holding())return;
        if(!started){
            started=true;
            JSONObject t=djItem(index,repeating);repeating=false;
            dj.onTrack(lastTrack,t,next(),lastTrack==null,position);
            lastTrack=t;planDJ();
        }else dj.resume();
        if(!dj.holding())beginMusic();
    }
    private void beginMusic(){
        vinyl.reset();
        if(!prepared || !wantsPlay || player==null || dj.holding())return;
        try{
            int fadeMs=position==0?Math.min(5,Math.max(0,store.options.optInt("fadeIn",0)))*1000:0;
            ++fadeVersion;volume=fadeMs>0?0:envelope();
            updateVolume();player.start();errors=0;meter();
            applySound();
            if(fadeMs>0)fade(fadeMs);
            dj.musicStarted(position);warmMusic();status();
        }catch(Exception e){failed();}
    }
    // El DJ externo utiliza el servicio ya autorizado de reproducción. La
    // única sesión multimedia activa es la de la app que pone la música.
    private boolean beginUniversal(String name){
        if(!ready || dead || casting() || trip!=null || view==null || !view.active())return false;
        Notification notice=new Notification.Builder(this,CHANNEL)
            .setSmallIcon(R.drawable.wave).setContentTitle("DJ universal · "+name)
            .setContentText("Ondia presenta las canciones de esta sesión.")
            .setOngoing(true).setShowWhen(false).setOnlyAlertOnce(true)
            .setContentIntent(PendingIntent.getActivity(this,0,new Intent(this,MainActivity.class),
                PendingIntent.FLAG_IMMUTABLE|PendingIntent.FLAG_UPDATE_CURRENT))
            .addAction(android.R.drawable.ic_menu_close_clear_cancel,"Terminar",action("universal.stop"))
            .build();
        pause(false);dj.discardAhead();releasePlayer();session.setActive(false);
        ui.removeCallbacks(demote);chip.endPlayer();
        if(foreground){foreground=false;stopForeground(STOP_FOREGROUND_REMOVE);}
        try{
            startForegroundService(new Intent(this,RadioService.class));
            startForeground(UNIVERSAL_ID,notice);
            universalForeground=true;
            ui.removeCallbacks(tick);updateChip(true);
            return true;
        }catch(RuntimeException refused){
            universalForeground=false;
            stopForeground(STOP_FOREGROUND_REMOVE);stopSelf();return false;
        }
    }
    private final Runnable demote=()->{
        if(wantsPlay||!foreground)return;
        stopRadio();
    };
    private void play(){
        if(!ready || dead)return;
        interruptStory();
        if(universalForeground)universal.localPlayback();
        vinyl.reset();
        ui.removeCallbacks(demote);shouldResume=false;
        if(!wantsPlay && !(cast.dj() && dj.holding()))dj.stop();
        wantsPlay=true;previewFocus=false;
        if(!foreground){
            try{
                Notification first=notification();
                startForegroundService(new Intent(this,RadioService.class));
                try{startForeground(PLAYBACK_ID,first);}
                catch(RuntimeException|LinkageError unavailable){
                    if(!chip.standalone())throw unavailable;
                    chip.playerFailed();
                    startForeground(PLAYBACK_ID,mediaNotification());
                }
                foreground=true;session.setActive(true);
            }catch(Exception|LinkageError e){
                wantsPlay=false;chip.endPlayer();
                if(foreground){foreground=false;stopForeground(STOP_FOREGROUND_REMOVE);}
                if(casting())cast.stop();
                stopSelf();msg("Abre Ondia para iniciar la reproducción.");state();updateChip(true);return;
            }
        }
        if(cast.radio()){startRadioStream();return;}
        if(casting()){
            if(!cast.hasTrack())prepareCast();
            else{
                if(cast.dj() && !dj.holding())dj.resume();
                cast.play(true);warmCache();status();
            }
            return;
        }
        if(manager.requestAudioFocus(focus)!=AudioManager.AUDIOFOCUS_REQUEST_GRANTED){pause(false);msg("Otra aplicación está usando el audio.");return;}
        if(station!=null){openStation();return;}
        if(player==null)prepare();else if(prepared)startAudio();else status();
    }
    private void pause(boolean transientLoss){
        interruptStory();
        if(station!=null&&player!=null){MediaPlayer old=player;player=null;prepared=started=false;old.release();}
        vinyl.clear();
        if(!ready)return;
        if(air!=null)air.running(false);
        if(casting()&&cast.hasTrack()){cast.play(false);if(directCast())castPosition(cast.position());}
        castMusicRunning=false;
        wantsPlay=false;warmCache();shouldResume=transientLoss;duck=false;previewFocus=false;planVersion++;
        if(player!=null && prepared)try{if(player.isPlaying())player.pause();position=player.getCurrentPosition();}catch(Exception ignored){}
        listening.tail(position);listening.pause();
        cross.cancel();
        if(!(cast.dj() && dj.holding()))dj.stop();
        dj.duck(false);music.clear();bed.stop();fade();savePosition(position);
        if(!transientLoss)manager.abandonAudioFocusRequest(focus);
        ui.removeCallbacks(demote);ui.postDelayed(demote,180000);
        status();
    }
    private void stopRadio(){
        if(universalForeground)return;
        foreground=false;chip.endPlayer();
        // Detener desde los mandos libera la sesión sin cambiar de salida.
        // Si Android mantiene vivo el servicio, Play reconecta con el receptor.
        if(casting())cast.suspend();else cast.stop();
        pause(false);dj.discardAhead();bed.release();releasePlayer();session.setActive(false);
        ui.removeCallbacks(demote);
        stopForeground(STOP_FOREGROUND_REMOVE);stopSelf();lastTrack=null;
    }
    private void switchTo(int i){switchTo(i,false);}
    private void switchTo(int i,boolean loop){
        if(i<0 || i>=queue.size())return;
        listening.end();planVersion++;repeating=loop;dj.stop();gate++;bed.stop();releasePlayer();index=i;position=0;duration=current().optInt("duration");art=null;
        if(!loop)extendSession();
        savePosition(0);saveQueue();play();
    }
    private void previous(){if(displayPosition()>4000)seek(0);else switchTo((index+queue.size()-1)%queue.size());}
    private void advance(boolean automatic){
        if(!ready)return;
        if(cast.dj() && (castVoice!=null || dj.holding())){endCastVoice(false);return;}
        if(automatic && stopAfter>0 && (stopAfter==1 || blocks.length()==0 || index+1>=queue.size() || blocks.has(Integer.toString(index+1)))){
            stopAfter=0;pause(false);releasePlayer();index=(index+1)%queue.size();position=0;art=null;
            duration=current().optInt("duration");savePosition(0);saveQueue();getArt(current());status();return;
        }
        if(automatic && repeat==2){switchTo(index,true);return;}
        if(automatic && repeat==0 && index+1>=queue.size()){
            pause(false);releasePlayer();position=0;
            if(trip!=null){index=0;duration=current().optInt("duration");sendQueue();getArt(current());}
            savePosition(0);lastTrack=null;status();return;
        }
        if(!cross.adopt())switchTo((index+1)%queue.size());
    }
    private void seek(int ms){
        interruptStory();
        if(station!=null)return;
        listening.pause();
        if(!ready)return;
        if(vinyl.held())vinyl.finish(0,0);
        vinyl.reset();
        cross.cancel();
        if(castVoice!=null){
            castVoice.cursor=Math.max(0,Math.min(castVoice.length,ms));
            cast.seek(castVoice.cursor);status();return;
        }
        position=Math.max(0,Math.min(duration,ms));savePosition(position);
        if(cast.dj() && dj.holding()){endCastVoice(false);return;}
        if(directCast()){cast.seek(position);status();return;}
        if(player!=null && prepared){player.seekTo(position);if(wantsPlay){dj.stop();dj.resume();dj.syncPosition(position);}}
        if(wantsPlay){applySound();warmMusic();}
        status();
    }
    @Override public int onStartCommand(Intent intent,int flags,int id){
        if(intent!=null && "universal.stop".equals(intent.getAction())){
            if(universalForeground)universal.command("stop","");
            else if(!foreground)stopSelf(id);
            return START_NOT_STICKY;
        }
        if(intent!=null && "unpin".equals(intent.getAction())){
            // Una acción tardía del aviso de progreso anterior no debe cambiar
            // la preferencia del panel en teléfonos con una única tarjeta.
            if(!unifiedPlayer())chipPermission(false);
            else if(chip.legacy())playerMode("card");
            if(!foreground && !universalForeground)stopSelf(id);
            return START_NOT_STICKY;
        }
        if(universalForeground)return START_NOT_STICKY;
        if(ready && intent!=null && intent.getAction()!=null){
            switch(intent.getAction()){
                case "prev":previous();break;
                case "next":advance(false);break;
                case "toggle":if(wantsPlay)pause(false);else play();break;
                case "pause":if(wantsPlay)pause(false);else interruptStory();break;
                case "play":if(!wantsPlay)play();break;
                case "like":case "shuffle":control(intent.getAction(),0);break;
                case "close":if(!wantsPlay)stopRadio();break;
            }
        }
        return START_NOT_STICKY;
    }
    @Override public void onDestroy(){
        pauseStory();if(stories!=null)stories.release();storyReturn=null;
        writerDesk.close();listening.finish();
        if(universal!=null)universal.release();
        if(directCast()&&cast.hasTrack())castPosition(cast.position());
        if(air!=null)air.close();
        if(cast!=null)cast.release();
        saveAmp.run();
        dead=true;dialAnalysis.close();spectrum.close();vinyl.audio.close();if(trips!=null)trips.release();if(testing!=null && !subSaving)testing.cancel();if(sub!=null)sub.cancel();
        accounts.chat.close();loginIO.shutdownNow();
        studio=null;OmniVoice.close();cancelElevenCatalog();apiKeys.clear();keysIO.shutdown();voicesIO.shutdownNow();elevenIO.shutdownNow();ui.removeCallbacksAndMessages(null);if(!restoring)savePosition(position);
        unregisterReceiver(unplug);dj.release();piper.close();lyrics.close();energy.close();beats.close();cache.close();chip.close();playerPanel=null;bed.release();music.close();releasePlayer();manager.abandonAudioFocusRequest(focus);
        voiceSearch.shutdownNow();stationIO.shutdownNow();session.release();storageIO.shutdownNow();io.shutdownNow();artwork.shutdownNow();view=null;super.onDestroy();
    }
    void cancelLara(){if(dj!=null && !dead)dj.cancelLara();}
    void refreshVoices(){if(dj!=null)dj.refreshVoices();}
    private void updateQueue(){saveQueue();planDJ();state();}
    private boolean adaptive(){
        return trip==null && shuffle && store.options.optBoolean("djShuffle",true);
    }
    private String sessionMood(){
        return adaptive()?SessionOrder.mood(index,queue.size()):"";
    }
    private void arrange(int start,int count){
        if(!adaptive() || queue.size()<2)return;
        order.arrange(queue,start,count,store.tracks,overrides,energy::label,beats::tempo);
    }
    private void extendSession(){
        // Durante la reproducción normal se conserva el horizonte anunciado,
        // incluidos los archivos de red y el guion que ya se están preparando.
        if(index>0&&index%8==0)arrange(index+RadioDJ.LOOKAHEAD+1,20);
    }
    private void edited(int from){
        arrange(Math.max(index+1,from),20);
        updateQueue();
    }
    private JSONArray listTracks(JSONObject shelves){
        if("fav".equals(playlist))return shelves.optJSONArray("fav");
        if(!playlist.matches("list-[0-9]{1,8}"))return null;
        JSONArray lists=shelves.optJSONArray("lists");
        JSONObject list=lists==null?null:lists.optJSONObject(Integer.parseInt(playlist.substring(5)));
        return list==null?null:list.optJSONArray("ids");
    }
    private void refreshList(JSONArray old,JSONArray changed){
        if(order.refresh(queue,original,index,old,changed,store.tracks.keySet())){
            clearBlocks();edited(index+1);
        }
    }
    private void shelves(JSONObject value,int deleted){
        JSONArray old=listTracks(store.shelves);
        store.setShelves(value);readLikes();
        if(old==null||trip!=null)return;
        if(deleted>=0&&playlist.startsWith("list-")){
            int row=Integer.parseInt(playlist.substring(5));
            if(row>=deleted){
                playlist=row==deleted?"":"list-"+(row-1);
                saveQueue();
            }
            return;
        }
        refreshList(old,listTracks(value));
    }
    /** Si la cola cambió durante el gesto, respetar la carátula que vio
     * el oyente. Una petición eliminada nunca abre otro tema por su índice. */
    private void jump(int target,String id){
        if(!id.isEmpty()&&(target<0||target>=queue.size()||!id.equals(queue.get(target)))){
            int nearest=-1;
            for(int i=0;i<queue.size();i++){
                if(id.equals(queue.get(i)) && (nearest<0||Math.abs(i-target)<Math.abs(nearest-target)))nearest=i;
            }
            target=nearest;
        }
        if(target<0||target>=queue.size())return;
        if(target!=following() && Math.abs(target-index)>1){
            if(trip==null)dj.discardAhead();
            arrange(target+1,20);
        }
        if(target==following()&&cross.adopt())return;
        switchTo(target);
    }
    // Separar artistas consecutivos en el modo aleatorio convencional.
    private void mix(int start){
        ArrayList<String> pool=new ArrayList<>();
        for(int i=start;i<queue.size();i++)if(!order.pinned(i))pool.add(queue.get(i));
        Collections.shuffle(pool);
        for(int i=start,k=0;i<queue.size();i++)if(!order.pinned(i))queue.set(i,pool.get(k++));
        if(adaptive()){arrange(start,40);return;}
        for(int i=Math.max(start,1);i<queue.size();i++){
            if(order.pinned(i))continue;
            String last=store.tracks.get(queue.get(i-1)).optString("artist","");
            if(last.isEmpty() || !last.equalsIgnoreCase(store.tracks.get(queue.get(i)).optString("artist")))continue;
            for(int j=i+1;j<Math.min(queue.size(),i+32);j++){
                if(!order.pinned(j)&&!last.equalsIgnoreCase(store.tracks.get(queue.get(j)).optString("artist"))){
                    Collections.swap(queue,i,j);break;
                }
            }
        }
    }
    private void clearBlocks(){
        planVersion++;
        if(blocks.length()>0){
            blocks=new JSONObject();if(stopAfter==2)stopAfter=0;
            if(dj.holding()){dj.stop();if(wantsPlay && started)dj.resume();}
        }
    }
    private void editStyle(String id,String input,boolean forArtist){
        JSONObject song=store.tracks.get(id);if(song==null)return;
        String artist=song.optString("artist","");
        String genre=Blocks.family(input);
        if(!input.trim().isEmpty() && (genre.isEmpty() || genre.length()>75)){msg("Escribe un estilo más concreto.");return;}
        if(new RadioDJ.Song(song).artist.isEmpty())forArtist=false;
        for(Map.Entry<String,JSONObject> entry:store.tracks.entrySet()){
            if(!entry.getKey().equals(id) && !(forArtist && artist.equalsIgnoreCase(entry.getValue().optString("artist",""))))continue;
            if(genre.isEmpty())overrides.remove(entry.getKey());else overrides.put(entry.getKey(),genre);
        }
        planVersion++;
        JSONObject labels=new JSONObject(overrides);
        presets.edit().putString("styles",labels.toString()).apply();emit("styles",labels);
        if(adaptive())edited(index+1);
        msg(genre.isEmpty()?"Se recupera el género original.":"Estilo guardado para las próximas tandas.");
    }
    private void program(JSONObject cmd,boolean run){
        ArrayList<String> ids=new ArrayList<>();addValid(ids,cmd.optJSONArray("ids"));
        if(ids.size()<2){msg("Selecciona al menos dos canciones.");return;}
        int size=cmd.optInt("size",0);
        String wanted=cmd.optString("wanted","");
        String mode=cmd.optString("mode","blend");
        Map<String,String> pulses=energy.snapshot();
        int familyRequest=++familiesToken;
        Map<String,JSONObject> songs=store.tracks;
        Map<String,String> styles=new HashMap<>(overrides);
        int request=run?++planVersion:planVersion;
        io.execute(()->{
            Map<String,JSONObject> tagged=PulseIndex.enrich(songs,pulses);
            if(!run){
                JSONObject result=new JSONObject(Blocks.choices(ids,tagged,styles,mode));
                ui.post(()->{if(!dead && songs==store.tracks && familyRequest==familiesToken)emit("families",result);});
                return;
            }
            ArrayList<String> order=new ArrayList<>();
            JSONObject starts=new JSONObject();
            for(Blocks.Run r:Blocks.build(ids,tagged,styles,size,wanted,new Random(),mode)){
                JSONObject details=new JSONObject();put(details,"label",r.label);put(details,"count",r.ids.size());put(details,"reason",r.reason);
                put(starts,Integer.toString(order.size()),details);
                order.addAll(r.ids);
            }
            ui.post(()->{
                if(dead || request!=planVersion || songs!=store.tracks || order.isEmpty())return;
                blocks=starts;queue.clear();queue.addAll(order);original.clear();original.addAll(order);
                order.clear();playlist="";
                shuffle=false;repeat=repeat==2?1:repeat;
                stopAfter=0;index=0;switchTo(0);emit("programmed",starts.length());
            });
        });
    }
    private void source(){
        try{
            Uri u=Uri.parse(dj.sourceUrl());
            if(!"https".equals(u.getScheme()) || u.getHost()==null || u.getUserInfo()!=null || view==null)return;
            view.startActivity(new Intent(Intent.ACTION_VIEW,u).addCategory(Intent.CATEGORY_BROWSABLE));
        }catch(Exception noBrowser){msg("No se pudo abrir la fuente.");}
    }
    void handle(JSONObject cmd) throws Exception {
        if(!ready)return;
        String action=cmd.getString("action"),id=cmd.optString("id");
        if("listeningStats".equals(action)){meter();listening.query(cmd,data->emit("listeningStats",data));return;}
        if("account".equals(action)){accountCommand(cmd,id);return;}
        if("dialRequest".equals(action)){
            JSONObject track=current();
            if(dead || station!=null || castVoice!=null || view==null || !view.active() ||
                    track==null || !id.equals(track.optString("id")))return;
            int length=displayDuration()>0?displayDuration():track.optInt("duration");
            dialAnalysis.prepare(getApplicationContext(),track,length,cache,sub,store.address,store.token,
                data->{if(!dead && station==null && current()==track)emit("dialWave",data);});
            return;
        }
        if("stationForget".equals(action)){
            String link=cmd.optString("url");
            if(WebStations.valid(link))updateRecent(link,null);
            return;
        }
        if("stationCountries".equals(action)){
            stationIO.submit(()->{
                JSONObject names=WebStations.countries();
                ui.post(()->{if(!dead)emit("stationCountries",names);});
            });return;
        }
        if("stationSearch".equals(action)){
            if(stationSearch!=null)stationSearch.cancel(true);
            stationSearch=stationIO.submit(()->{
                JSONObject data=WebStations.search(cmd);
                if(Thread.currentThread().isInterrupted())return;
                ui.post(()->{if(!dead)emit("stationResult",data);});
            });return;
        }
        if("stationPlay".equals(action)){if(cast.waiting()){msg("Espera a que termine la conexión a Cast.");return;}startStation(cmd);return;}
        if("stationStop".equals(action)){stopStation();return;}
        if(station!=null){
            if(action.matches("castConnect|play|jump|next|prev|tripStart|startBlocks"))stopStation();
            else if(action.matches("seek|skipTime|request|preview|sampleHD|vinyl|measureTempo|shuffle|repeat")){msg("Vuelve a tu música para usar esta opción.");return;}
        }
        if("djList".equals(action)||"translateLyrics".equals(action)||"writerCancel".equals(action)){
            writerDesk.request(cmd,djSettings(),store.tracks,overrides,store.shelves.optJSONObject("tags"),current(),lyrics,data->emit("writerResult",data));return;
        }
        if("storage".equals(action)||"clearStreams".equals(action)){
            measureStorage("clearStreams".equals(action));return;
        }
        if("castRetry".equals(action)){if(cast.waiting())play();return;}
        if(universalForeground){
            if("castConnect".equals(action))universal.localPlayback();
            else if("request".equals(action) || "silence".equals(action)){
                universal.command("request".equals(action)?"request":"skipVoice","");return;
            }else if("preview".equals(action) || "sampleHD".equals(action)){
                msg("Termina el DJ universal antes de probar otra voz.");return;
            }
        }
        if("castConnect".equals(action)){
            String mode=store.options.optString("castMode","");
            if(mode.matches("radio|song|dj"))cast.setMode(mode);
            else cast.setRadio(store.options.optBoolean("castRadio",true));
        }
        if(cast.handle(action,id))return;
        if(cast.dj() && "request".equals(action)){
            if(!wantsPlay||!cast.ready())msg("Espera a que suene una canción en el receptor.");
            else if(dj.holding())msg("El DJ ya tiene el micrófono.");
            else dj.request();
            return;
        }
        if(cast.dj() && "silence".equals(action) && (castVoice!=null || dj.holding())){
            endCastVoice(false);return;
        }
        if(casting()&&(directCast()||!wantsPlay)&&("request".equals(action)||"sampleHD".equals(action)||"preview".equals(action))){
            if(cast.radio()){msg("Reanuda la radio para escuchar al DJ.");return;}
            msg("Desconecta Cast para escuchar al DJ en el móvil.");return;
        }
        if("vinyl".equals(action)){if(!casting())vinyl.command(cmd);return;}
        if("ampVisible".equals(action)){
            ampVisible=cmd.optBoolean("value");
            refreshSpectrum();
            return;
        }
        if("amp".equals(action)){
            if(amp==AmpSettings.BYPASS)return;
            JSONObject value=cmd.optJSONObject("value");
            if(value==null)return;
            JSONObject result=new JSONObject();
            amp.save(result);
            for(String key:new String[]{"ampBands","ampPre","ampOn","ampVolume","ampBalance"})
                if(value.has(key))put(result,key,value.opt(key));
            new AmpSettings(result).save(store.options);
            // Aplicar cada cambio a las dos pistas, pero guardar una sola vez al soltar.
            refreshAmp();
            ampDirty=true;ui.removeCallbacks(saveAmp);ui.postDelayed(saveAmp,220);
            return;
        }
        if("measureTempo".equals(action)||"tempoChoice".equals(action)){
            JSONObject song=playbackTracks().get(id);
            if(song==null){emit("tempoResult",BeatIndex.tempoError(id,"La canción ya no está disponible."));return;}
            if("measureTempo".equals(action)){
                beats.measure(song,sub,store.address,store.token,cmd.optBoolean("force"),data->{
                    if(!dead)emit("tempoResult",data);
                });
            }else{
                JSONObject result=cross.deck!=null?BeatIndex.tempoError(id,"Espera a que termine la mezcla."):
                        beats.tempoChoice(song,cmd.optDouble("value"));
                emit("tempoResult",result);
                if(!result.has("error"))state();
            }
            return;
        }
        if("beatScale".equals(action)){
            if(!cross.enabled()||cross.deck!=null){msg("Espera a que termine la mezcla.");return;}
            JSONObject a=current(),b=followingTrack();
            boolean tail=a!=null&&id.equals(a.optString("id"));
            JSONObject song=tail?a:b;
            if(song==null||!id.equals(song.optString("id"))||!beats.choose(song,tail,cmd.optDouble("value"))){
                msg("No se pudo ajustar el pulso de esa pista.");return;
            }
            // launch() calcula el plan con las rejillas actuales al abrir el segundo plato.
            state();return;
        }
        if(handleTrip(action,cmd))return;
        int i=cmd.optInt("index",-1);
        switch(action){
            case "toggle":if(wantsPlay)pause(false);else play();break;
            case "next":advance(false);break;
            case "prev":previous();break;
            case "seek":seek(cmd.optInt("ms"));break;
            case "repeat":repeat=(repeat+1)%3;updateQueue();break;
            case "chipOff":chipPermission(false);break;
            case "lyricsOpen":
                readingLyrics=cmd.optBoolean("value");
                if(!readingLyrics)lyrics.cancelRead();
                else {ui.removeCallbacks(tick);ui.post(tick);}
                break;
            case "lyrics":case "lookupLyrics":case "saveLyrics":case "forgetLyrics":case "lyricsPrefs":{
                JSONObject item=playbackTracks().get(id);
                if(item!=null && item==current())lyrics.command(cmd,item,store.address,store.token,duration>0?duration:item.optInt("duration"));
                break;
            }
            case "downloadHD":piper.install(null,false,true);break;
            case "deleteHD":
                if("kokoro".equals(store.options.optString("engine")))selectVoice("android","");
                piper.install(null,true,true);break;
            case "download":piper.install(null,false);break;
            case "cancelPack":piper.cancel();break;
            case "deletePack":
                if("piper".equals(store.options.optString("engine")))selectVoice("android","");
                piper.install(null,true);break;
            case "analyze":
                if(!autoEnergy()){put(store.options,"autoEnergy",true);store.setOptions(store.options);emit("options",visibleOptions());}
                scanLevels(cmd.optBoolean("force"));break;
            case "repeatMode":repeat=Math.min(2,Math.max(0,cmd.optInt("value")));updateQueue();break;
            case "skipTime":seek(displayPosition()+Math.max(-60,Math.min(60,cmd.optInt("seconds")))*1000);break;
            case "sourceLink":source();break;
            case "styles":editStyle(id,cmd.optString("value",""),cmd.optBoolean("artist"));break;
            case "families":program(cmd,false);break;
            case "blocks":program(cmd,true);break;
            case "unblock":clearBlocks();updateQueue();break;
            case "shuffle":{
                clearBlocks();
                String active=queue.get(index);shuffle=!shuffle;
                if(shuffle){
                    original.clear();original.addAll(queue);
                    // Conservar lo que ya sonó. Si se activa justo al terminar
                    // la lista, iniciar una vuelta nueva desde el tema actual.
                    if(index==queue.size()-1&&index>0){
                        queue.remove(index);queue.add(0,active);index=0;order.clear();
                    }
                    mix(index+1);
                }else{
                    int occurrence=0;
                    for(int j=0;j<index;j++)if(active.equals(queue.get(j)))occurrence++;
                    queue.clear();queue.addAll(original);order.clear();
                    index=Math.max(0,queue.indexOf(active));
                    for(int j=index;j<queue.size();j++){
                        if(active.equals(queue.get(j))&&occurrence--==0){index=j;break;}
                    }
                }
                updateQueue();status();break;
            }
            case "play":{
                ArrayList<String> items=new ArrayList<>();addValid(items,cmd.optJSONArray("ids"));if(items.isEmpty())return;
                clearBlocks();dj.discardAhead();
                original.clear();original.addAll(items);queue.clear();queue.addAll(items);
                order.clear();playlist=cmd.optString("playlist","");
                if(listTracks(store.shelves)==null)playlist="";
                int target=queue.indexOf(id);
                shuffle=cmd.optBoolean("mix");
                if(shuffle){
                    if(target>=0)queue.add(0,queue.remove(target));
                    mix(target>=0?1:0);target=0;
                }
                index=Math.max(0,target);switchTo(index);break;
            }
            case "jump":jump(i,id);break;
            case "enqueue":
                if(store.tracks.containsKey(id)){
                    clearBlocks();
                    int at=cmd.optBoolean("soon")?index+1:queue.size();
                    order.insert(at,true);queue.add(at,id);
                    if(shuffle)original.add(id);else original.add(at,id);
                    edited(index+1);msg("Añadida a la cola.");
                }break;
            case "remove":if(i>=0 && i<queue.size() && i!=index){
                clearBlocks();order.remove(i);
                String gone=queue.remove(i);
                if(shuffle)original.remove(gone);else {original.clear();original.addAll(queue);}
                if(i<index)index--;
                edited(i);
            }break;
            case "move":{
                int j=cmd.optInt("to",-1);
                if(i<0 || i>=queue.size() || j<0 || j>=queue.size())return;
                if(!id.isEmpty()&&!id.equals(queue.get(i))){sendQueue();return;}
                clearBlocks();
                index=order.move(queue,index,i,j);
                if(!shuffle){original.clear();original.addAll(queue);}
                edited(Math.max(i,j)+1);break;
            }
            case "forgetKey":saveKey(cmd.optString("provider","openai"),"",false);break;
            case "useSaved":activateSaved(cmd.optString("provider"));break;
            case "catalog":requestCatalog();break;
            case "elevenCatalog":requestElevenCatalog(cmd.optInt("requestId",0));break;
            case "studioRefresh":connectStudio(studio,false);break;
            case "studioForget":disconnectStudio();break;
            case "lyricSync":lyrics.configure(cmd);break;
            case "syncNotice":presets.edit().putBoolean("syncNotice16",true).apply();break;
            case "appearance":{
                // El tema tiene su propia persistencia. Aplicarlo nunca cambia la voz ni la cola.
                JSONObject o=store.options;
                put(o,"theme",cmd.optString("theme","system"));put(o,"accent",cmd.optString("accent","coral"));
                String skin=cmd.optString("skinId","classic");
                put(o,"skinId",PlayerLook.find(skin).id);
                put(o,"platterSpeed","45".equals(cmd.optString("platterSpeed"))?"45":"33");
                vinyl.refresh();
                put(o,"artShape",cmd.optString("artShape","soft"));store.setOptions(o);refreshLook();refreshAmp();
                if(view!=null)view.applyTheme(o);
                break;
            }
            case "config":{
                JSONObject o=cmd.getJSONObject("value");
                CollectionStore.stripSecrets(o);
                String note=o.optString("soul",""),clean=Soul.clean(note);
                if(!note.trim().isEmpty()&&(clean.isEmpty()||privateNote(clean))){
                    emit("options",visibleOptions());msg("Quita los datos privados, direcciones y rutas de la personalidad del DJ.");return;
                }
                put(o,"soul",clean);
                if(trip!=null){
                    tripLevel=o.optBoolean("levelMusic",true);
                    put(o,"levelMusic",store.options.optBoolean("levelMusic",true));
                }
                if("eleven".equals(o.optString("engine"))){
                    String writer=o.optString("elevenWriter","local");
                    if(!apiKeys.has("eleven")||!validEleven(o)){
                        emit("options",visibleOptions());msg("Revisa la clave, la voz y el modelo de ElevenLabs.");return;
                    }
                    if(!"local".equals(writer) && !("openai".equals(writer)||"gemini".equals(writer))){
                        emit("options",visibleOptions());msg("Selecciona quién escribe el guion.");return;
                    }
                    if(!"local".equals(writer) && !apiKeys.has(writer)){
                        emit("options",visibleOptions());msg("Añade la clave de "+DJKeys.name(writer)+" para los guiones.");return;
                    }
                }
                updateWriters(o);
                validateOmni(o);
                if(studio==null){
                    o.remove("studioVoice");o.remove("studioName");o.remove("studioModel");o.remove("studioWriter");
                }else if(!StudioVoice.validId(o.optString("studioVoice","default")) || studio.privateValue(o.optString("studioVoice","default"))
                        || !StudioVoice.validModel(o.optString("studioModel","tts-1")) || studio.ondia && !"tts-1".equals(o.optString("studioModel","tts-1"))){
                    emit("options",visibleOptions());msg("Revisa el modelo y el ID de voz.");return;
                }
                if("direct".equals(o.optString("engine"))||"openai".equals(o.optString("engine")))
                    put(o,"lastOpenVoice",o.optString("voice","marin"));
                if(!canUse(o)){put(o,"engine","android");put(o,"voice","");emit("options",o);}
                if("piper".equals(o.optString("engine")) && !piper.ready() || "kokoro".equals(o.optString("engine")) && !piper.readyHD()){
                    put(o,"engine","android");put(o,"voice","");emit("options",o);
                }
                trips.invalidate();
                boolean reorder=shuffle&&trip==null&&store.options.optBoolean("djShuffle",true)!=o.optBoolean("djShuffle",true);
                boolean changeScan=needScan(store.options)!=needScan(o);
                boolean blendChanged=store.options.optBoolean("beatMix")!=o.optBoolean("beatMix")
                        || store.options.optBoolean("wideMix",true)!=o.optBoolean("wideMix",true)
                        || store.options.optInt("mixSeconds",8)!=o.optInt("mixSeconds",8)
                        || store.options.optInt("mixLimit",8)!=o.optInt("mixLimit",8);
                boolean mixChanged=store.options.optBoolean("levelMusic",true)!=o.optBoolean("levelMusic",true)
                        || store.options.optBoolean("talkIntro",true)!=o.optBoolean("talkIntro",true);
                boolean soundChanged=store.options.optInt("speed",100)!=o.optInt("speed",100)
                        || !store.options.optString("eq","flat").equals(o.optString("eq","flat"));
                boolean bedChanged=store.options.optInt("bed",18)!=o.optInt("bed",18);
                put(o,"chip",store.options.optBoolean("chip",false));
                o.remove("floating");
                put(o,"skinId",PlayerLook.find(o.optString("skinId",store.options.optString("skinId"))).id);
                if(!o.has("keepStreams"))put(o,"keepStreams",store.options.optBoolean("keepStreams",false));
                if(!o.has("cacheGb"))put(o,"cacheGb",store.options.optInt("cacheGb",5));
                store.setOptions(o);retention(o);refreshLook();refreshAmp();configureDJ();
                if(reorder){
                    if(adaptive())arrange(index+1,40);else mix(index+1);
                    updateQueue();
                }else warmCache();
                if(soundChanged){vinyl.finish(0,0);vinyl.reset();}
                if(!vinyl.enabled())vinyl.refresh();
                if(blendChanged || soundChanged){
                    cross.cancel();
                    if(!soundChanged)applySound();
                    warmMusic();
                }
                else if(cross.enabled())warmMusic();
                if(blendChanged || cross.enabled())state();
                if(changeScan)scanLevels(false);
                if(mixChanged||trip!=null){adjustGain();state();}
                if(soundChanged){
                    speedWarning=toneWarning=false;applySound();
                    if(station==null && prepared && wantsPlay && !waitingForVoice()){try{position=player.getCurrentPosition();}catch(Exception ignored){}dj.syncPosition(position);}
                    status();
                }
                if(bedChanged)fade();break;
            }
            case "shelves":shelves(cmd.getJSONObject("value"),cmd.optInt("deletedPlaylist",-1));status();break;
            case "request":dj.request();break;
            case "cancelLara":cancelLara();break;
            case "sampleHD":
            case "preview":{
                boolean sample=action.equals("sampleHD");
                if(sample && !"lara".equals(id) && !"alex".equals(id) && !"dora".equals(id) && !"santa".equals(id))break;
                boolean acquire=!wantsPlay && !previewFocus;
                if(acquire && manager.requestAudioFocus(focus)!=AudioManager.AUDIOFOCUS_REQUEST_GRANTED){
                    msg("Otra aplicación está usando el audio.");break;
                }
                if(sample)dj.preview(()->Net.read(getAssets().open("voces/"+id+".wav"),512*1024),"lara".equals(id));
                else dj.preview();
                if(acquire){previewFocus=true;onIdle();}
                break;
            }
            case "silence":dj.silenceNow();break;
            case "timer":int mins=cmd.optInt("minutes");stopAfter=cmd.optInt("after",0);sleepAt=mins>0?SystemClock.elapsedRealtime()+mins*60000L:0;planDJ();state();break;
            case "subCancel":subAbort();break;
            case "subRefresh":if(sub!=null)connectSub(sub.copy());break;
            case "subDisconnect":if(sub!=null)saveSub(null,Collections.emptyMap());break;
            case "pair":pair(cmd.optString("url"),cmd.optString("token"));break;
            case "refresh":pair(store.address,store.token);break;
            case "disconnect":if(!busy){trips.sourceChanged("remote");store.setServer("","",false);configureDJ();install("remote",Collections.emptyMap(),"Servidor desenlazado.");}break;
            case "forget":if(!busy && store.tracks.containsKey(id) && id.startsWith("l"))install(id,Collections.emptyMap(),"Se ha quitado de la biblioteca.");break;
        }
    }
    // La lectura del catálogo usa una sesión de prueba independiente. El audio sigue
    // con la anterior hasta completar la nueva biblioteca y guardar la cuenta.
    private volatile SubsonicClient sub;
    private SubsonicClient testing;
    private boolean subSaving,subError;
    private String subMessage="";
    private int subCount;
    SubsonicClient subConfig(){return sub;}
    private void loadSub(Map<String,JSONObject> tracks){
        try{sub=SubsonicClient.load(this);}
        catch(Exception e){subError=true;subMessage="Vuelve a configurar la clave de Subsonic.";}
        Iterator<JSONObject> it=tracks.values().iterator();
        while(it.hasNext()){
            JSONObject t=it.next();
            if(!"subsonic".equals(t.optString("src")))continue;
            if(sub!=null && sub.matches(t))subCount++;
            else it.remove();
        }
        if(sub!=null && subCount==0)subMessage="Has guardado la conexión. Pulsa Actualizar para leer tu música.";
    }
    private JSONObject subState(){
        JSONObject o=new JSONObject();
        SubsonicClient c=testing!=null?testing:sub;
        put(o,"host",c==null?"":c.host);put(o,"port",c==null?"":c.effectivePort);
        put(o,"url",c==null?"":c.url);
        put(o,"connected",sub!=null);put(o,"running",testing!=null || subSaving);
        put(o,"saving",subSaving);put(o,"count",subCount);
        put(o,"message",subMessage);put(o,"error",subError);
        return o;
    }
    private void subStatus(String text,boolean error){
        subMessage=text;subError=error;emit("subsonic",subState());
    }
    private void subAbort(){
        if(testing==null || subSaving)return;
        testing.cancel();testing=null;busy=false;
        subStatus("Sincronización cancelada.",false);
    }
    private static String subReason(Exception e){
        if(e instanceof SubsonicClient.Failure)return e.getMessage();
        if(e instanceof javax.net.ssl.SSLException)return "No se pudo verificar el certificado HTTPS de Subsonic.";
        if(e instanceof java.net.SocketTimeoutException)return "Subsonic ha tardado demasiado en responder. Prueba de nuevo.";
        if(e instanceof SubsonicLibrary.CatalogError)return e.getMessage();
        return "No se pudo leer Subsonic. Revisa la dirección, el puerto y la conexión a Internet.";
    }
    void connectSub(SubsonicClient candidate){
        if(trip!=null)return;
        if(dead || !ready || busy){msg("Espera a que termine la importación.");return;}
        busy=true;testing=candidate;subStatus("Comprobando el acceso…",false);
        io.execute(()->{
            try{
                candidate.authenticate();
                ui.post(()->{if(!dead && candidate==testing)subStatus("Leyendo la biblioteca…",false);});
                Map<String,JSONObject> items=SubsonicLibrary.scan(candidate,n->ui.post(()->{
                    if(!dead && candidate==testing)subStatus("Leyendo la biblioteca · "+n+(n==1?" canción":" canciones"),false);
                }));
                ui.post(()->{if(!dead && candidate==testing)saveSub(candidate,items);});
            }catch(Exception e){
                ui.post(()->{
                    if(dead || candidate!=testing)return;
                    busy=false;testing=null;subStatus(subReason(e),true);
                    msg(subMessage);
                });
            }
        });
    }
    private void saveSub(SubsonicClient candidate,Map<String,JSONObject> items){
        if(candidate==null && (busy || !ready || dead))return;
        busy=true;subSaving=true;
        subStatus(candidate==null?"Desconectando…":"Guardando la biblioteca…",false);
        Map<String,JSONObject> previous=store.tracks;
        io.execute(()->{
            try{
                Map<String,JSONObject> merged=new LinkedHashMap<>();
                for(Map.Entry<String,JSONObject> entry:previous.entrySet()){
                    if(!"subsonic".equals(entry.getValue().optString("src")))merged.put(entry.getKey(),entry.getValue());
                }
                merged.putAll(items);
                String encoded=CollectionStore.encode(merged,true);
                store.write(merged);
                try{
                    if(candidate==null)SubsonicClient.clear(this);
                    else candidate.save(this);
                }catch(Exception fail){
                    store.write(previous);throw fail;
                }
                ui.post(()->{
                    if(dead)return;
                    SubsonicClient old=sub;
                    if(old!=null && (candidate==null || !old.scope().equals(candidate.scope())))trips.sourceChanged("subsonic");
                    sub=candidate;subCount=items.size();testing=null;subSaving=false;busy=false;
                    subMessage="";subError=false;
                    useLibrary(merged);cached=encoded;
                    if(old!=null && (sub==null || !old.scope().equals(sub.scope())))old.cancel();
                    hello();emit("installed","subsonic");
                    msg(candidate==null?"Subsonic desconectado.":"Subsonic · "+subCount+(subCount==1?" canción":" canciones"));
                });
            }catch(Exception e){
                ui.post(()->{
                    if(dead)return;
                    busy=false;testing=null;subSaving=false;
                    subStatus("No se pudieron guardar los cambios. Revisa el espacio disponible y vuelve a intentarlo.",true);
                    msg(subMessage);
                });
            }
        });
    }

    private void busy(String text){busyLabel=text;busy=!text.isEmpty();emit("busy",text);}
    private void useLibrary(Map<String,JSONObject> all){
        if(trip!=null)leaveTrip();
        trips.invalidate();
        String active=queue.get(index);
        if(!all.containsKey(active)){
            pause(false);releasePlayer();position=0;art=null;lastTrack=null;savePosition(0);
        }
        writerDesk.cancelAll();store.tracks=all;invalidateCar();
        int previous=queue.size();
        index=order.retain(queue,index,all.keySet());
        if(queue.size()!=previous)clearBlocks();
        original.removeIf(id->!all.containsKey(id));
        if(queue.isEmpty()){
            playlist="";queue.addAll(all.keySet());original.clear();original.addAll(queue);
        }
        if(!all.containsKey(active)){duration=current().optInt("duration");meta();status();}
        scanLevels(false);
        edited(index+1);
    }
    private void install(String replace,Map<String,JSONObject> items,String label){
        if(dead)return;
        Map<String,JSONObject> all=new LinkedHashMap<>();
        for(JSONObject t:store.tracks.values()){
            if("device".equals(replace) && t.optBoolean("device"))continue;
            if(!replace.equals(t.optString("src")) && !replace.equals(t.optString("id")))all.put(t.optString("id"),t);
        }
        if("device".equals(replace) || "append".equals(replace))CollectionStore.mergeLocal(all,items,"device".equals(replace));
        all.putAll(items);
        if("device".equals(replace)||"append".equals(replace)){
            try{
                if(!BackupPlan.relink(this,store,all).isEmpty()){
                    writerDesk.cancelAll();readLikes();overrides.clear();readPresets();
                    if(!wantsPlay&&player==null){
                        writerDesk.cancelAll();store.tracks=all;queue.clear();original.clear();order.clear();
                        blocks=new JSONObject();playlist="";loadQueue(all);
                        art=null;lastTrack=null;meta();status();
                    }
                }
            }catch(Exception e){msg("No se pudieron enlazar las canciones pendientes.");}
        }
        useLibrary(all);
        busy("Actualizando biblioteca…");
        io.execute(()->{
            String encoded=CollectionStore.encode(all,true);
            boolean ok=true;try{store.write(all);}catch(Exception e){ok=false;}
            final boolean saved=ok;
            ui.post(()->{if(dead)return;cached=encoded;lyrics.library(store.tracks,store.address,store.token);busy("");hello();msg(saved?label:"Sin espacio para guardar la biblioteca.");emit("installed",replace);});
        });
    }
    void device(){
        if(trip!=null)return;
        if(busy||!ready){msg("Espera a que termine la importación.");return;}
        busy("Buscando música en el móvil…");
        io.execute(()->{
            try{
                JSONArray found=catalog.device(store.tracks,n->ui.post(()->busy("Leyendo canciones · "+n)));
                Map<String,JSONObject> m=CollectionStore.map(found);
                ui.post(()->{
                    if(m.isEmpty()){busy("");msg("Android no ha encontrado música. Prueba a añadir una carpeta.");}
                    else install("device",m,m.size()==1?"Se ha encontrado una canción.":"Se han encontrado "+m.size()+" canciones.");
                });
            }catch(Exception e){ui.post(()->{busy("");msg("No se pudo consultar la música. Prueba a elegir una carpeta.");});}
        });
    }
    void scan(List<Uri> uris,boolean tree){
        if(trip!=null)return;
        if(busy || !ready){msg("Espera a que termine la importación.");return;}
        busy("Buscando canciones…");
        io.execute(()->{
            try{
                JSONArray found=catalog.scan(uris,tree,n->{if(n%10==0)ui.post(()->busy("Leyendo canciones · "+n));});
                Map<String,JSONObject> m=CollectionStore.map(found);
                ui.post(()->{if(m.isEmpty()){busy("");msg("No se ha encontrado música compatible.");}
                    else install("append",m,m.size()==1?"Se ha leído una canción.":"Se han leído "+m.size()+" canciones.");});
            }catch(Exception e){ui.post(()->{busy("");msg("No se ha podido leer la selección. Prueba otra carpeta.");});}
        });
    }
    void pair(String address,String token){
        if(trip!=null)return;
        if(!ready || busy){msg("Espera y vuelve a intentar el enlace.");return;}
        final String url;
        try{url=Net.base(address);}catch(Exception e){msg(e.getMessage());return;}
        if(token.trim().isEmpty() || token.trim().startsWith("sk-")){msg("Usa el código de Ondia que muestra tu ordenador.");return;}
        busy("Conectando al servidor…");
        io.execute(()->{
            try{
                boolean[] ai=new boolean[1];Map<String,JSONObject> m=CollectionStore.remote(url,token.trim(),ai);
                ui.post(()->{
                    if(dead)return;
                    boolean changed=!store.address.equals(url) || !store.token.equals(token.trim());
                    if(changed)trips.sourceChanged("remote");
                    if(changed && "remote".equals(current().optString("src"))){pause(false);releasePlayer();lastTrack=null;}
                    store.setServer(url,token.trim(),ai[0]);configureDJ();
                    install("remote",m,"Servidor enlazado · "+m.size()+(m.size()==1?" canción":" canciones"));
                });
            }catch(Exception e){
                ui.post(()->{busy("");msg(e.getMessage()!=null && e.getMessage().contains("rechazado")?e.getMessage():"No se pudo conectar. Comprueba el servidor, la dirección y la red.");});
            }
        });
    }

    // La validación y el cifrado corren en el trabajador del selector de archivos.
    // El servicio serializa con el reproductor solo la captura y el cambio en vivo.
    private boolean restoring;
    private <T> T backupMain(Callable<T> code) throws Exception {
        if(Looper.myLooper()==Looper.getMainLooper())throw new IllegalStateException();
        FutureTask<T> task=new FutureTask<>(code);
        if(!new Handler(Looper.getMainLooper()).post(task))throw new BackupPlan.Failure("Abre Ondia e inténtalo otra vez.");
        boolean interrupted=false;
        try{
            for(;;)try{return task.get();}
            catch(InterruptedException e){interrupted=true;}
            catch(ExecutionException e){
                if(e.getCause() instanceof BackupPlan.Failure)throw (BackupPlan.Failure)e.getCause();
                throw e;
            }
        }finally{if(interrupted)Thread.currentThread().interrupt();}
    }
    private void checkBackup(boolean restore) throws BackupPlan.Failure {
        if(!ready||dead||busy||restoring||testing!=null||subSaving||keyBusy||studioBusy)
            throw new BackupPlan.Failure("Espera a que Ondia termine de actualizar los datos e inténtalo otra vez.");
        if(restore && (trip!=null || trips.preparing()))
            throw new BackupPlan.Failure("Termina la sesión sin conexión o su preparación antes de restaurar.");
        if(restore && piper.state().optInt("percent",-1)>=0)
            throw new BackupPlan.Failure("Espera a que termine la instalación del modelo de voz.");
        if(restore && casting())throw new BackupPlan.Failure("Desconecta Cast antes de restaurar la copia.");
    }
    byte[] exportBackup(char[] password,boolean includeHistory) throws Exception {
        BackupPlan.Snapshot snapshot=backupMain(()->{
            checkBackup(false);saveAmp.run();
            if(includeHistory)listening.checkpoint();
            if(trip==null){store.saveQueue(queueSnapshot());store.savePosition(position);}
            else savePosition(position);
            return new BackupPlan.Snapshot(store);
        });
        if(includeHistory){
            try{snapshot.listening=listening.snapshot();}
            catch(Exception unavailable){
                throw new BackupPlan.Failure("No se pudo copiar todo el historial. Reintenta o desmarca Incluir historial de escucha.");
            }
        }
        return BackupPlan.export(getApplicationContext(),snapshot,password);
    }
    BackupPlan inspectBackup(byte[] encrypted,char[] password) throws Exception {
        Map<String,JSONObject> current=backupMain(()->{checkBackup(true);return store.tracks;});
        return BackupPlan.inspect(this,current,encrypted,password);
    }
    void applyBackup(BackupPlan plan) throws Exception {
        CollectionStore old=backupMain(()->{
            checkBackup(true);
            if(universalForeground)universal.command("stop","");
            if(plan.before!=store.tracks)throw new BackupPlan.Failure("La biblioteca ha cambiado. Abre otra vez la copia.");
            saveAmp.run();pause(false);gate++;planVersion++;familiesToken++;
            releasePlayer();dj.discardAhead();trips.invalidate();cancelElevenCatalog();catalogVersion++;
            if(catalogRequest!=null)catalogRequest.cancel(true);
            ui.removeCallbacks(tick);busy("Restaurando copia…");restoring=true;ready=false;
            return store;
        });
        BackupPlan.Result result;
        try{result=plan.commit(getApplicationContext(),old);}
        catch(Exception e){
            backupMain(()->{
                restoring=false;
                if(!dead){ready=true;busy("");hello();status();ui.post(tick);}
                return null;
            });
            throw e;
        }
        // El historial se combina únicamente tras confirmar la copia y guardar el catálogo.
        boolean historyFailed=false;
        if(plan.listening.length()>0){
            try{listening.merge(plan.listening);}
            catch(Exception e){historyFailed=true;}
        }
        backupMain(()->{
            if(dead)return null;
            if(sub!=null)sub.cancel();
            apiKeys.clear();apiKeys=result.keys;store=result.store;cached=result.library;
            studio=result.studio;studioFailed=false;studioNote="";studioRows=new JSONArray();
            sub=result.sub;subError=false;subMessage="";subCount=0;
            if(sub!=null)for(JSONObject t:store.tracks.values())if(sub.matches(t))subCount++;
            writerDesk.cancelAll();readLikes();overrides.clear();readPresets();retention(store.options);
            if(!result.mode.isEmpty())chip.mode(result.mode);
            JSONObject sync=new JSONObject();put(sync,"mode",result.sync);
            lyrics.configure(sync);lyrics.library(store.tracks,store.address,store.token);
            validateOmni(store.options);updateWriters(store.options);
            if(!store.options.has("enabled"))put(store.options,"enabled",true);
            if(privateNote(store.options.optString("soul")))put(store.options,"soul","");
            String engine=store.options.optString("engine","");
            if(!canUse(store.options)||"openai".equals(engine)&&!store.ai||
                    "piper".equals(engine)&&!piper.ready()||"kokoro".equals(engine)&&!piper.readyHD()){
                put(store.options,"engine","android");put(store.options,"voice","");
            }
            configureDJ();queue.clear();original.clear();order.clear();
            blocks=new JSONObject();playlist="";stopAfter=0;sleepAt=0;lastTrack=null;repeating=false;
            art=null;originalArt=null;live=false;speech="";readingLyrics=false;
            loadQueue(store.tracks);refreshLook();refreshAmp();vinyl.refresh();
            if(view!=null)view.applyTheme(store.options);
            restoring=false;ready=true;busy("");publishSource();scanLevels(false);
            hello();meta();status();refreshPanel();
            if(playerPanel!=null&&current()!=null)getArt(current());ui.post(tick);
            return null;
        });
        if(historyFailed)throw new BackupPlan.Failure("Se restauraron los ajustes y la biblioteca, pero no se pudo añadir el historial de la copia. El historial local se conserva. Puedes repetir la importación.");
    }
}
