package es.ivsu.ondia;

import java.io.IOException;
import java.net.InetAddress;
import java.util.*;
import android.os.*;
import android.content.Context;
import org.json.*;
import static es.ivsu.ondia.CollectionStore.put;

class CollectionStore {static void put(JSONObject item,String key,Object value){item.put(key,value);}}
class StreamCache{}
class SubsonicClient{}
class CastSender implements CastSession.Events {
    interface Listener{
        void onDevices(JSONArray devices);
        void onConnected(InetAddress receiver,InetAddress local);
        void onStatus(String state,long position,String reason);
        void onError(String message);
        void onError(String message,int code);
        default void onVolume(int percent){}
    }
    static CastSender sender;
    final Listener listener;
    String title;
    boolean playing,open;
    long position;
    int loads,pauses,plays;
    CastSender(Context app,Listener listener){sender=this;this.listener=listener;}
    void scan(){listener.onDevices(new JSONArray().put(new JSONObject().put("id","1").put("name","Salón")));}
    void stopScan(){}

    static int port;static String mode;static int nudges,seeks,dials;
    static Handler ui;
    CastSession transport;
    void connect(String id){
        open=true;dials++;
        transport=new CastSession(this);
        transport.start(raw->{raw.connect(new java.net.InetSocketAddress("127.0.0.1",port),2000);return new CastWire.ReceiverTrust().open(raw);});
    }
    public void connected(CastSession owner, InetAddress receiver, InetAddress local){ui.post(()->{if(owner==transport)listener.onConnected(receiver,local);});}
    public void error(CastSession owner, String message){ui.post(()->{if(owner==transport){transport=null;listener.onError(message,owner.loadError());}});}
    public void status(CastSession owner,long version,String state,long ms,String reason){
        ui.post(()->{
            if("PAUSED".equals(state)&&mode.equals("pause-error"))ui.advance(2501);
            if(owner==transport&&version==owner.revision()){
                playing="PLAYING".equals(state);
                System.out.println("   CastSession -> "+state+" "+reason);
                listener.onStatus(state,ms,reason);
            }
        });
    }
    void load(String url,String mime,String title,String artist,long ms,long duration,boolean autoplay){
        this.playing=autoplay;loads++;transport.load("http://127.0.0.1:42005/"+mode+"/"+loads,mime,title,artist,ms,duration,autoplay);
    }
    void loadVoice(String url,String mime,String title,String artist,long ms,long duration,boolean autoplay){
        assert url.equals("url/voz")&&"audio/mpeg".equals(mime);
        playing=autoplay;loads++;
        transport.loadVoice("http://127.0.0.1:42005/"+mode+"/"+loads,mime,title,artist,ms,duration,autoplay);
    }
    void loadLive(String url,String mime,String title,String artist,boolean autoplay){
        assert url.equals("url/emision")&&"audio/mpeg".equals(mime);
        playing=autoplay;loads++;
        transport.loadLive("http://127.0.0.1:42005/"+mode+"/"+loads,mime,title,artist,autoplay);
    }
    void play(){if(transport!=null){nudges++;transport.play(true);}}
    void pause(){if(transport!=null)transport.play(false);}
    void volume(int percent){}
    void seek(long ms){if(transport!=null){seeks++;transport.seek(ms);}}
    void disconnect(){open=false;playing=false;if(transport!=null)transport.disconnect();transport=null;}
    void release(){disconnect();}
}
class CastServer {
    interface Live {void write(java.io.OutputStream out)throws IOException;}
    Track publishLive(Live source,String mime)throws IOException{
        assert track==null&&source!=null&&"audio/mpeg".equals(mime);
        return track=new Track("emision");
    }
    static int open;
    static final Thread main=Thread.currentThread();
    Track track;
    CastServer(Context context,InetAddress receiver,InetAddress local)throws IOException{
        assert main!=Thread.currentThread();open++;
    }
    static class Track {
        String url;
        Track(String title){url="url/"+title;}
        boolean delivered(){return true;} boolean requested(){return true;} String detectMime()throws IOException{assert main!=Thread.currentThread();return url.equals("url/voz")?"audio/mpeg":"audio/mp4";}
    }
    Track publishVoice(byte[] audio)throws IOException{
        assert track==null&&Arrays.equals(audio,new byte[]{1,2,3});
        return track=new Track("voz");
    }
    Track publish(JSONObject song,StreamCache cache,SubsonicClient sub,String address,String token)throws IOException{
        assert track==null;
        return track=new Track(song.optString("title"));
    }
    void revoke(){track=null;}
    void close(){assert track==null;open--;}
}
class AudioManager {static final int AUDIOFOCUS_REQUEST_GRANTED=1,AUDIOFOCUS_LOSS=-1,AUDIOFOCUS_LOSS_TRANSIENT=-2,AUDIOFOCUS_LOSS_TRANSIENT_CAN_DUCK=-3,AUDIOFOCUS_GAIN=1;}
class Notification {}
class Intent {Intent(Context context,Class<?> cls){}}
class AirMixer implements CastServer.Live {
    final Runnable error;
    boolean running,closed;
    AirMixer(Runnable onFailure){error=onFailure;}
    void running(boolean value){assert !closed||!value;running=value;}
    boolean failed(){return closed;}
    void close(){running=false;closed=true;}
    public void write(java.io.OutputStream out){throw new AssertionError("El audio HTTP se prueba aparte");}
}
class AirPlayer extends MediaPlayer {
    final AirMixer mixer;
    boolean decoding;
    AirPlayer(AirMixer mixer){this.mixer=mixer;audible=false;assert !mixer.closed;}
    @Override boolean isPlaying(){return decoding;}
    @Override void start(){assert !audible;decoding=true;}
    @Override void pause(){decoding=false;}
    @Override void release(){decoding=false;}
}
class NextTrack {
    java.util.function.Supplier<MediaPlayer> players=MediaPlayer::new;
    void clear(){}
    void stop(){}
    void release(){}
    static void closeStream(Object data){}
}
class MediaPlayer {
    int ms=37000;
    boolean audible=true;
    void start(){audible=true;}
    void release(){audible=false;}
    boolean isPlaying(){return audible;}
    void pause(){audible=false;}
    int getCurrentPosition(){return ms;}
    void seekTo(int value){ms=value;}
}
public final class RadioService extends Context {
    final Handler ui=new Handler();
    final CastPlayback cast=new CastPlayback(this,ui,new CastHost());
    final PreparedDJ dj=new PreparedDJ(this);
    final RadioService store=this,session=this,manager=this,vinyl=this,cross=this,chip=this;
    final NextTrack music=new NextTrack(),bed=new NextTrack();
    java.util.function.Supplier<MediaPlayer> voice=MediaPlayer::new;
    final String address="",token="";
    final StreamCache cache=null;
    final SubsonicClient sub=null;
    void release(){}
    final List<String> queue=Arrays.asList("Uno","Dos","Tres");
    final JSONObject blocks=new JSONObject();
    boolean ready=true,prepared=true,foreground=true,wantsPlay=true,live=true,localFocus=true;
    boolean dead,repeating,shouldResume,previewFocus,duck,overlap,universalForeground;
    final RadioService universal=this;
    void localPlayback(){universalForeground=false;}
    int duration=90000,position=32000,index,planVersion,gate,repeat,stopAfter,PLAYBACK_ID,STOP_FOREGROUND_REMOVE;
    String speech="Entradilla",notice;
    Object trip,art,focus;
    JSONObject lastTrack;
    JSONObject station;
    void openStation(){throw new AssertionError("El traspaso de música no debe abrir una emisora");}
    void interruptStory(){}
    final Listening listening=new Listening();
    static final class Listening {
        void pause(){}
        void tail(int ms){}
        void end(){}
    }
    final DialAnalysis dialAnalysis=new DialAnalysis();
    static final class DialAnalysis { void cancel(){} }
    JSONObject event;
    MediaPlayer player=new MediaPlayer();
    final RadioService level=this,sound=this;
    int gainVersion,fadeVersion;
    float volume;
    Object stream;
    boolean started;
    void cancelIntro(){}
    float envelope(){return 1f;}


    void syncCastControls(JSONObject data){}
    void emit(String key,JSONObject e){assert key.equals("cast");event=e;System.out.println("  "+e.optString("status")+" / "+e.optString("phase")+" "+e.optString("error"));}
    JSONObject current(){return new JSONObject().put("title",queue.get(index)).put("duration",90000);}
    int tracksPlanned;
    JSONObject djItem(int i,boolean loop){return current();}
    JSONObject next(){return null;}
    void planDJ(){}
    void meta(){}
    void prepare(){
        player=music.players.get();
        player.ms=position;prepared=true;
        if(wantsPlay)startAudio();
    }
    void beginMusic(){
        if(casting()){
            assert cast.radio()&&!localFocus&&air!=null&&air.running;
            assert player instanceof AirPlayer&&((AirPlayer)player).mixer==air;
            assert music.players==bed.players&&music.players==voice;
        }else{
            localRestarts++;assert localFocus&&!(player instanceof AirPlayer);
        }
        player.start();
    }
    void abandonAudioFocusRequest(Object f){localFocus=false;}
    int requestAudioFocus(Object f){assert !casting();localFocus=true;return 1;}
    void status(){
        if(directCast())assert player==null&&(!live||cast.dj()&&dj.holding())&&!localFocus;
        if(cast.radio())assert (player==null||player instanceof AirPlayer&&!player.audible)&&!localFocus;
    }
    void msg(String s){notice=s;}
    void stop(){live=false;}
    void stopSelf(){} void state(){} void updateChip(boolean v){} void stopForeground(int flags){}
    void startForegroundService(Intent i){} void startForeground(int id,Notification n){}
    Notification notification(){return null;} Notification mediaNotification(){return null;}
    boolean standalone(){return false;} void playerFailed(){} void setActive(boolean value){} void endPlayer(){}
    void clear(){} void reset(){} void discardAhead(){} void duck(boolean v){} void savePosition(int ms){}
    void warmCache(){} void priority(){} void getArt(JSONObject track){} void saveQueue(){} void sendQueue(){}
    void cancel(){} void fade(){} void extendSession(){} boolean adopt(){return false;}
    boolean held(){return false;} void finish(int a,int b){} void resume(){} void syncPosition(int p){}
    void applySound(){} void warmMusic(){}
    // @METHODS

    String route(){return event.getString("status");}

    int localRestarts=0;
    void run(String scenario)throws Exception{
        CastSender.ui=ui;CastSender.mode=scenario;
        CastSender.nudges=CastSender.seeks=CastSender.dials=0;
        System.out.println("\n"+scenario);
        boolean broadcast=scenario.startsWith("radio");
        cast.handle("castScan","");
        boolean narration=scenario.startsWith("dj-");
        cast.setMode(narration?"dj":broadcast?"radio":"song");
        cast.handle("castConnect","1");
        if(scenario.equals("focus"))focusChange(AudioManager.AUDIOFOCUS_LOSS_TRANSIENT);
        if(scenario.equals("explicit-pause"))pause(false);
        int manual=0;
        boolean eventSent=false,resumed=false;
        int target=37000;
        long start=System.nanoTime();
        while((System.nanoTime()-start)/1000000<12500){
            ui.step();
            assert localRestarts==0:"ha arrancado el altavoz";
            if(route().equals("idle"))throw new AssertionError("se pierde Cast");
            if(route().equals("waiting")){
                assert casting()&&!wantsPlay&&(player==null||broadcast&&!player.isPlaying());
                if(++manual>1)throw new AssertionError("no se pudo reconectar");
                if(scenario.equals("seek-waiting")){target=56000;seek(target);}
                System.out.println("  Pulsa Play tras espera");play();continue;
            }
            if(scenario.equals("manual-pause")&&!eventSent&&CastSender.sender.loads>0&&!CastSender.sender.playing){
                pause(false);eventSent=true;ui.advance(650);assert CastSender.nudges==0;
            }
            if(route().equals("connected")&&cast.ready()&&!wantsPlay&&!resumed&&
                (scenario.equals("explicit-pause")||scenario.equals("manual-pause"))){
                assert CastSender.nudges==0;
                manual++;play();resumed=true;continue;
            }
            if(route().equals("connected")&&cast.ready()&&wantsPlay&&CastSender.sender.playing){
                if(scenario.equals("manual-pause")||scenario.equals("explicit-pause"))assert resumed;
                if(scenario.endsWith("loss")&&manual==0)continue;
                if(scenario.equals("stop")&&!eventSent){
                    eventSent=true;stopRadio();continue;
                }
                if(scenario.equals("demote")&&!eventSent){
                    eventSent=true;pause(false);ui.advance(180001);continue;
                }
                assert casting()&&event.getString("name").equals("Salón");
                assert broadcast==event.getBoolean("radio");
                if(narration){
                    assert cast.dj()&&"dj".equals(event.getString("mode"));
                    assert !localFocus&&player==null&&manual==0&&CastSender.dials==1;
                    if(CastSender.sender.loads<3)continue;
                    assert CastSender.sender.loads==3&&index==1;
                    assert !event.getBoolean("djTrack")&&!dj.holding()&&!live&&position==0;
                    if(scenario.equals("dj-finish"))assert dj.completed==1&&dj.voices==1;
                    else assert notice!=null&&notice.contains("voz")&&dj.voices==0&&dj.skipped==1;
                }else if(broadcast){
                    assert player instanceof AirPlayer&&!localFocus&&position==target;
                    assert CastSender.seeks==0&&CastSender.sender.loads==manual+1;
                    assert tracksPlanned==1&&air.running;
                }else{
                    assert player==null;
                    assert Math.abs(position-target)<=1500:position;
                }
                System.out.printf("PASS %s: %d LOAD, %d Play de usuario, %d PLAY, %d SEEK, cursor=%d, altavoz=%d%n",
                    scenario,CastSender.sender.loads,manual,CastSender.nudges,CastSender.seeks,position,localRestarts);
                return;
            }
        }
        throw new AssertionError("timeout "+scenario+" "+event);
    }
    public static void main(String[] args)throws Exception{
        CastSender.port=Integer.parseInt(args[0]);
        assert CastServer.open==0;
        RadioService external=new RadioService();
        try{
            external.universalForeground=true;
            external.focusChange(AudioManager.AUDIOFOCUS_LOSS);
            assert external.wantsPlay : "Ignorar un aviso del antiguo foco local";
            external.stopRadio();
            assert external.universalForeground : "No detener el DJ desde la tarjeta anterior";
            external.play();
            assert !external.universalForeground : "Volver al reproductor local desvincula el DJ";
        }finally{external.cast.release();}
        int errors=0;
        for(String scenario:List.of("late-channel","start-idle","buffer-empty","pause-error","normal","initial-pause","failed","double-failure","focus","loss","demote","cancelled","manual-pause","explicit-pause","seek-waiting","invalid-start","stop","radio","radio-loss","dj-finish","dj-unsupported")){
            RadioService radio=new RadioService();
            try{radio.run(scenario);}catch(Throwable e){errors++;System.out.println("FAIL "+scenario);e.printStackTrace();}
            finally{radio.cast.release();}
            Thread.sleep(100);
        }
        assert errors==0:errors;
    }
}
