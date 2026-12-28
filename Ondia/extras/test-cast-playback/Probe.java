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
class CastSender {
    interface Listener{
        void onDevices(JSONArray devices);
        void onConnected(InetAddress receiver,InetAddress local);
        void onStatus(String state,long position,String reason);
        void onError(String message);
        void onError(String message,int code);
        void onVolume(int level);
    }
    static CastSender sender;
    final Listener listener;
    String title,artist;
    final List<String> history=new ArrayList<>();
    boolean playing,open;
    long position;
    int loads,pauses,plays,vol=-1,connections;
    void volume(int value){vol=value;}
    CastSender(Context app,Listener listener){sender=this;this.listener=listener;}
    void scan(){listener.onDevices(new JSONArray().put(new JSONObject().put("id","1").put("name","Salón")));}
    void stopScan(){}
    void connect(String id){assert id.equals("1");open=true;connections++;}
    void load(String url,String mime,String title,String artist,long position,long duration,boolean autoplay){
        assert open&&url.equals("url/"+title)&&"audio/mp4".equals(mime);
        assert duration==90000;
        this.title=title;this.artist=artist;this.position=position;playing=autoplay;loads++;
        history.add(title);
    }
    void loadVoice(String url,String mime,String title,String artist,long position,long duration,boolean autoplay){
        assert open&&url.equals("url/voz")&&"audio/mpeg".equals(mime);
        assert !title.isEmpty()&&!artist.isEmpty()&&duration==PreparedDJ.LENGTH;
        this.title=title;this.artist=artist;this.position=position;playing=autoplay;loads++;
        history.add("DJ");
    }
    int broadcasts,seeks;
    void loadLive(String url,String mime,String title,String artist,boolean autoplay){
        assert open&&url.equals("url/emision")&&"audio/mpeg".equals(mime);
        assert !title.isEmpty();
        this.title=title;playing=autoplay;broadcasts++;loads++;
    }
    void play(){playing=true;plays++;}
    void pause(){playing=false;pauses++;}
    void seek(long ms){seeks++;position=ms;}
    void disconnect(){open=false;playing=false;}
    void release(){disconnect();}
}
class CastServer {
    interface Live {void write(java.io.OutputStream out)throws IOException;}
    Track publishLive(Live source,String mime)throws IOException{
        assert track==null&&source!=null&&"audio/mpeg".equals(mime);
        return track=new Track("emision");
    }
    static int open;
    static boolean got,delivered;
    static final Thread main=Thread.currentThread();
    Track track;
    CastServer(Context context,InetAddress receiver,InetAddress local)throws IOException{
        assert main!=Thread.currentThread();open++;
    }
    static class Track {
        String url;
        boolean requested(){return got;} boolean delivered(){return delivered;}
        Track(String title){url="url/"+title;}
        String detectMime()throws IOException{assert main!=Thread.currentThread();return url.equals("url/voz")?"audio/mpeg":"audio/mp4";}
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
class AudioManager {static final int AUDIOFOCUS_REQUEST_GRANTED=1,ADJUST_RAISE=1,ADJUST_LOWER=-1;}
class VolumeProvider{
    static final int VOLUME_CONTROL_FIXED=0,VOLUME_CONTROL_ABSOLUTE=2;
    final int type;
    int level;
    VolumeProvider(int type,int maximum,int level){this.type=type;assert maximum==100;this.level=level;}
    void onAdjustVolume(int direction){}
    void onSetVolumeTo(int value){}
    int getCurrentVolume(){return level;}
    void setCurrentVolume(int value){level=value;}
    int getVolumeControl(){return type;}
}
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
    String failureStage(){return "abrir el audio";}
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
    boolean universalForeground;
    JSONObject station;
    final RadioService universal=this,listening=this;
    void localPlayback(){throw new AssertionError();}
    void openStation(){throw new AssertionError();}
    void pause(){}
    void end(){}
    void tail(int ms){}
    final Handler ui=new Handler();
    final CastPlayback cast=new CastPlayback(this,ui,new CastHost());
    final PreparedDJ dj=new PreparedDJ(this);
    final RadioService store=this,session=this,manager=this,vinyl=this,cross=this,chip=this;
    final NextTrack music=new NextTrack(),bed=new NextTrack();
    java.util.function.Supplier<MediaPlayer> voice=MediaPlayer::new;
    final String address="",token="";
    final StreamCache cache=null;
    final SubsonicClient sub=null;
    final Runnable demote=()->{};
    final List<String> queue=Arrays.asList("Uno","Dos","Tres");
    final JSONObject blocks=new JSONObject();
    boolean ready=true,prepared=true,foreground=true,wantsPlay=true,live=true,localFocus=true;
    boolean dead,repeating,shouldResume,previewFocus,duck,overlap;
    int errors;
    int duration=90000,position=32000,index,planVersion,gate,repeat,stopAfter,PLAYBACK_ID,STOP_FOREGROUND_REMOVE;
    String speech="Entradilla",notice;
    Object trip,art,focus;
    JSONObject lastTrack;
    JSONObject event;
    MediaPlayer player=new MediaPlayer();
    final RadioService level=this,sound=this;
    int gainVersion,fadeVersion;
    float volume;
    Object stream;
    boolean started;
    void cancelIntro(){}
    float envelope(){return 1f;}

    Object attrs=new Object();
    VolumeProvider remote;
    void setPlaybackToRemote(VolumeProvider v){remote=v;}
    void setPlaybackToLocal(Object a){assert a==attrs;remote=null;}
    void emit(String key,JSONObject e){assert key.equals("cast");event=e;}
    JSONObject current(){return new JSONObject().put("title",queue.get(index)).put("duration",90000);}
    int localRestarts=0,tracksPlanned;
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
    void connect()throws Exception{
        cast.handle("castScan","");assert route().equals("scanning");
        ui.advance(15000);assert route().equals("idle");
        cast.handle("castConnect","1");assert route().equals("connecting");
        cast.onConnected(null,null);ui.next();
        assert route().equals("connecting")&&event.getString("name").equals("Salón");
        assert event.getString("phase").equals("preparing");
        assert remote!=null;
    }
    void run()throws Exception{
        assert CastServer.open==0;
        assert !cast.handle("next","");
        cast.handle("castConnect","invalid");
        assert !event.optString("error").isEmpty()&&player.audible;
        cast.handle("castScan","");cast.handle("castConnect","1");ui.advance(20000);
        assert route().equals("idle")&&player.audible;
        MediaPlayer local=player;
        started=true;tracksPlanned=1;
        connect();
        assert !local.audible&&position==local.ms&&!live&&speech.isEmpty();
        // Las órdenes recibidas durante la detección de formato se aplican al LOAD.
        seek(46000);pause(false);ui.next();
        CastSender receiver=CastSender.sender;
        assert receiver.loads==1&&receiver.position==46000&&!receiver.playing;
        assert "song".equals(event.getString("mode"))&&!cast.dj()&&!event.getBoolean("djTrack");
        cast.onStatus("PLAYING",36000,"");assert !wantsPlay;
        cast.onStatus("PAUSED",46000,"");assert cast.ready()&&!PowerManager.lock.isHeld();
        assert route().equals("connected")&&event.getString("phase").equals("paused");
        assert receiver.vol<0;cast.onVolume(45);assert remote.getCurrentVolume()==45;
        remote.onAdjustVolume(1);ui.next();assert receiver.vol==49;
        cast.onVolume(-1);remote.onSetVolumeTo(80);ui.next();assert receiver.vol==49;
        cast.onVolume(60);assert remote.getCurrentVolume()==60;
        play();assert receiver.playing&&PowerManager.lock.isHeld();
        cast.onStatus("PLAYING",46000,"");ui.advance(600);assert cast.position()==46600;
        seek(62000);cast.onStatus("PLAYING",47000,"");assert cast.position()==62000;
        cast.onStatus("PLAYING",62100,"");assert position==62100;
        cast.onStatus("BUFFERING",62100,"");ui.advance(4000);assert cast.position()==62100;
        cast.onStatus("PLAYING",62300,"");
        int pauses=receiver.pauses,plays=receiver.plays;
        cast.onStatus("PAUSED",65300,"");assert !wantsPlay&&receiver.pauses==pauses;
        cast.onStatus("PLAYING",65400,"");assert wantsPlay&&receiver.plays==plays;
        advance(false);assert !receiver.playing;ui.next();
        assert index==1&&receiver.title.equals("Dos")&&receiver.position==0;
        cast.onStatus("IDLE",90000,"FINISHED");ui.next();
        assert index==2&&receiver.title.equals("Tres");
        repeat=2;cast.onStatus("IDLE",90000,"FINISHED");ui.next();
        assert index==2&&repeating;
        stopAfter=1;cast.onStatus("IDLE",90000,"FINISHED");
        assert !wantsPlay&&index==0&&!cast.hasTrack()&&!PowerManager.lock.isHeld();
        play();ui.next();cast.onStatus("PLAYING",12000,"");ui.advance(325);
        cast.handle("castDisconnect","");
        assert !casting()&&!receiver.open&&player.audible&&player.ms==12325&&CastServer.open==0;
        connect();ui.next();cast.onStatus("PLAYING",42000,"");cast.onError("Sin red");
        assert !wantsPlay&&cast.waiting()&&player==null&&position==42000;
        assert route().equals("waiting")&&event.getString("error").equals("Sin red");
        assert !PowerManager.lock.isHeld()&&CastServer.open==0;
        play();assert casting()&&player==null&&wantsPlay&&route().equals("connecting");
        cast.onConnected(null,null);ui.next();ui.next();
        assert receiver.position==42000;
        cast.onStatus("PLAYING",42000,"");cast.handle("castDisconnect","");
        assert player.audible&&player.ms==42000&&remote==null;
        connect();ui.next();cast.onStatus("IDLE",0,"CANCELLED");
        assert !wantsPlay&&casting()&&cast.waiting()&&player==null;
        play();assert player==null&&route().equals("connecting");
        cast.onConnected(null,null);ui.next();ui.next();
        cast.onStatus("IDLE",0,"");assert casting()&&wantsPlay&&player==null;
        cast.onStatus("BUFFERING",0,"");ui.advance(2500);assert player==null;
        // Receptor que no procesa autoplay en el primer LOAD.
        plays=receiver.plays;cast.onStatus("PAUSED",0,"");ui.advance(600);
        assert receiver.plays==plays+1&&player==null;
        cast.onStatus("PAUSED",0,"");ui.advance(600);assert receiver.plays==plays+1&&wantsPlay;
        cast.onStatus("PLAYING",43000,"");assert cast.ready()&&wantsPlay;
        cast.onStatus("PAUSED",44000,"");ui.advance(1000);assert receiver.plays==plays+1&&!wantsPlay;
        play();cast.onStatus("PLAYING",44000,"");
        cast.handle("castDisconnect","");assert player.audible;
        // Pausa del usuario durante el primer PAUSED. No se debe reactivar por error.
        connect();ui.next();plays=receiver.plays;
        cast.onStatus("PAUSED",0,"");pause(false);ui.advance(1500);
        assert !wantsPlay&&receiver.plays==plays&&player==null;
        cast.onStatus("PAUSED",39000,"");cast.suspend();
        assert cast.waiting()&&!wantsPlay&&CastServer.open==0;
        play();cast.onConnected(null,null);ui.next();ui.next();
        assert player==null&&receiver.position==39000&&receiver.playing;
        // Primer intento sin respuesta y reintento sin desplazamiento inicial.
        int calls=receiver.connections;
        ui.advance(30001);assert casting()&&wantsPlay&&player==null&&CastServer.open==0;
        assert event.getString("phase").equals("retrying");
        ui.advance(750);assert receiver.connections==calls+1;
        cast.onConnected(null,null);ui.next();ui.next();
        assert receiver.position==0&&receiver.playing;
        cast.onStatus("PLAYING",0,"");assert !cast.ready()&&receiver.position==39000;
        cast.onStatus("PLAYING",39000,"");assert cast.ready()&&position==39000;
        // El límite automático no debe entrar en bucle si la carga falla dos veces.
        advance(false);ui.next();calls=receiver.connections;
        cast.onError("Archivo");ui.advance(750);
        cast.onConnected(null,null);ui.next();ui.next();cast.onError("Archivo");
        assert event.getString("error").contains("no ha pedido");
        ui.advance(10000);assert receiver.connections==calls+1&&cast.waiting()&&!wantsPlay;
        assert player==null&&CastServer.open==0&&!PowerManager.lock.isHeld();
        play();cast.onConnected(null,null);ui.next();ui.next();
        cast.onStatus("PLAYING",25000,"");
        cast.handle("castDisconnect","");assert !casting()&&player.audible;
        // Un foco perdido solo transitoriamente al elegir Cast conserva la intención.
        cast.handle("castConnect","1");pause(true);cast.onConnected(null,null);ui.next();ui.next();
        assert wantsPlay&&receiver.playing&&player==null;
        cast.onStatus("PLAYING",23000,"");cast.handle("castDisconnect","");
        // Una pausa explícita durante la conexión se conserva.
        cast.handle("castConnect","1");pause(false);cast.onConnected(null,null);ui.next();ui.next();
        assert !wantsPlay&&!receiver.playing&&player==null;
        cast.onStatus("PAUSED",23000,"");play();cast.onStatus("PLAYING",23000,"");
        cast.handle("castDisconnect","");assert player.audible;
        // Un formato rechazado de forma explícita no se recarga ni se envía al móvil.
        connect();ui.next();calls=receiver.connections;
        cast.onError("Formato no compatible",104);ui.advance(800);
        assert receiver.connections==calls&&cast.waiting()&&!wantsPlay&&player==null;
        assert event.getString("error").equals("Formato no compatible");
        cast.handle("castDisconnect","");assert player==null&&!casting()&&!wantsPlay;
        play();assert player.audible;
        // Cancelar antes de que vuelva el socket no detiene la pista local.
        cast.handle("castConnect","1");cast.onConnected(null,null);
        cast.handle("castDisconnect","");ui.next();
        assert !casting()&&player.audible&&CastServer.open==0;
        System.out.println("OK · transferencia, intentos, mandos, PAUSED inicial, foco, volumen, fin, reanudación, errores y retorno solicitado.");
    }
    void assertVoice(int presented){
        CastSender receiver=CastSender.sender;
        assert index==presented&&event.getBoolean("djTrack")&&live&&dj.holding();
        assert event.getString("djTitle").equals(receiver.title);
        assert event.getString("djArtist").equals(receiver.artist);
        assert speech.equals("Ahora viene "+queue.get(index));
        assert displayDuration()==PreparedDJ.LENGTH&&duration==90000;
        assert player==null&&air==null&&!localFocus;
    }
    void awaitSong(int expectedLoads)throws Exception{
        // La devolución del turno también publica onHold(false) en la cola UI.
        CastSender receiver=CastSender.sender;
        while(receiver.loads<expectedLoads)ui.next();
        assert receiver.loads==expectedLoads&&!event.getBoolean("djTrack");
    }
    void byTrack()throws Exception{
        started=true;tracksPlanned=1;
        cast.setMode("dj");
        MediaPlayer local=player;
        connect();ui.next();
        CastSender receiver=CastSender.sender;
        assert cast.dj()&&!cast.radio()&&"dj".equals(event.getString("mode"));
        cast.setMode("radio");assert cast.dj();
        assert !local.audible&&player==null&&receiver.position==37000;
        assert receiver.history.equals(List.of("Uno"))&&!event.getBoolean("djTrack");
        cast.onStatus("PLAYING",37000,"");
        seek(62000);assert receiver.position==62000;
        cast.onStatus("PLAYING",62100,"");assert position==62100;
        // Fin de Uno. Un segundo FINISHED mientras se prepara la voz es obsoleto.
        cast.onStatus("IDLE",90000,"FINISHED");
        cast.onStatus("IDLE",90000,"FINISHED");ui.next();
        assert receiver.playing&&receiver.position==0&&position==0;
        assert !live&&dj.holding()&&dj.voices==0;
        cast.onStatus("PLAYING",1000,"");assertVoice(1);
        pause(false);cast.onStatus("PAUSED",1000,"");
        assert !receiver.playing&&!wantsPlay&&!PowerManager.lock.isHeld();
        assertVoice(1);
        seek(2750);assert receiver.position==2750&&position==0;
        cast.onStatus("PAUSED",2750,"");
        assert displayPosition()==2750&&position==0;
        play();cast.onStatus("PLAYING",2750,"");
        assert receiver.loads==2&&receiver.playing&&PowerManager.lock.isHeld();
        // La confirmación del mando remoto tampoco debe duplicar la locución.
        cast.onStatus("PAUSED",3300,"");assert !wantsPlay;
        cast.onStatus("PLAYING",3300,"");assert wantsPlay;
        assertVoice(1);
        cast.onStatus("IDLE",PreparedDJ.LENGTH,"FINISHED");
        cast.onStatus("IDLE",PreparedDJ.LENGTH,"FINISHED");awaitSong(3);
        assert index==1&&receiver.position==0&&receiver.playing;
        assert !dj.holding()&&!live&&!event.getBoolean("djTrack")&&dj.completed==1;
        assert event.getString("djTitle").isEmpty()&&event.getString("djArtist").isEmpty();
        assert displayDuration()==90000&&receiver.history.equals(List.of("Uno","DJ","Dos"));
        cast.onStatus("PLAYING",5000,"");seek(43000);cast.onStatus("PLAYING",43000,"");
        assert receiver.position==43000&&position==43000;
        // «Habla ahora» conserva el punto exacto del tema al volver.
        dj.request();ui.next();
        cast.onStatus("PLAYING",2100,"");assertVoice(1);
        assert position==43000&&displayPosition()==2100;
        advance(false);awaitSong(5);
        assert index==1&&receiver.position==43000&&!dj.holding()&&dj.skipped==1;
        cast.onStatus("PLAYING",43000,"");
        // Siguiente durante música cambia de tema. Durante voz omite sólo la voz.
        advance(false);ui.next();
        cast.onStatus("PLAYING",500,"");assertVoice(2);
        advance(false);awaitSong(7);
        assert index==2&&receiver.position==0&&receiver.playing&&dj.skipped==2;
        assert receiver.history.equals(List.of("Uno","DJ","Dos","DJ","Dos","DJ","Tres")):receiver.history;
        cast.onStatus("PLAYING",8000,"");
        assert receiver.connections==1&&receiver.broadcasts==0&&localRestarts==0&&dj.voices==3;
        // La configuración de voz también puede cancelar el turno fuera del mando.
        dj.request();ui.next();cast.onStatus("PLAYING",1200,"");
        dj.silenceNow();awaitSong(9);
        assert receiver.position==8000&&receiver.title.equals("Tres")&&!dj.holding();
        cast.onStatus("IDLE",90000,"FINISHED");
        assert !wantsPlay&&!cast.hasTrack()&&!PowerManager.lock.isHeld();
        cast.handle("castDisconnect","");
        assert !casting()&&CastServer.open==0&&localRestarts==0;
        System.out.println("OK · DJ por pistas, pausa, avance, fin duplicado, voz a demanda y saltos sin perder la canción.");
    }
    void voiceReconnect()throws Exception{
        started=true;tracksPlanned=1;
        cast.setMode("dj");
        connect();ui.next();
        CastSender receiver=CastSender.sender;
        cast.onStatus("PLAYING",37000,"");
        dj.request();ui.next();cast.onStatus("PLAYING",1800,"");assertVoice(0);
        cast.onError("Sin red");
        assert cast.waiting()&&!wantsPlay&&!PowerManager.lock.isHeld();
        assert dj.holding()&&displayPosition()==1800&&position==37000;
        play();cast.onConnected(null,null);ui.next();ui.next();
        assert receiver.playing&&receiver.position==1800&&receiver.connections==2;
        cast.onStatus("PLAYING",1800,"");assertVoice(0);
        assert dj.voices==1&&tracksPlanned==1;
        pause(false);cast.onStatus("PAUSED",1800,"");
        advance(false);awaitSong(4);
        assert !wantsPlay&&!receiver.playing&&receiver.position==37000;
        assert receiver.history.equals(List.of("Uno","DJ","DJ","Uno"));
        assert !live&&!dj.holding()&&dj.skipped==1&&!event.getBoolean("djTrack");
        cast.handle("castDisconnect","");
        assert !casting()&&CastServer.open==0&&localRestarts==0;
        System.out.println("OK · reconexión en plena locución y salto en pausa sin reiniciar voz ni tema.");
    }
    void broadcast()throws Exception{
        MediaPlayer local=player;
        started=true;tracksPlanned=1;
        cast.handle("castScan","");
        cast.setRadio(true);
        cast.handle("castConnect","1");cast.onConnected(null,null);ui.next();
        CastSender receiver=CastSender.sender;
        assert casting()&&event.getBoolean("radio")&&!local.audible&&!localFocus;
        assert receiver.broadcasts==1&&receiver.loads==1&&receiver.playing;
        assert "radio".equals(event.getString("mode"))&&!cast.dj()&&!event.getBoolean("djTrack");
        // La cabina avanza por canción. La sesión remota puede llevar horas viva.
        cast.onStatus("PLAYING",2113000,"");
        assert cast.ready()&&position==37000&&player instanceof AirPlayer;
        AirMixer mixer=air;
        assert tracksPlanned==1&&mixer.running;
        cast.setRadio(false);
        assert cast.radio():"El modo queda fijado al conectar";
        seek(63000);
        assert player.getCurrentPosition()==63000&&receiver.seeks==0;
        cast.onStatus("BUFFERING",2113200,"");
        cast.onStatus("PLAYING",2113300,"");
        assert position==63000;
        MediaPlayer first=player;
        advance(true);
        assert index==1&&position==0&&player!=first&&player instanceof AirPlayer;
        assert receiver.loads==1&&receiver.playing&&receiver.seeks==0;
        assert tracksPlanned==2&&air==mixer&&!first.isPlaying();
        seek(34000);
        cast.onStatus("PAUSED",2113400,"");
        assert !wantsPlay&&position==34000&&!PowerManager.lock.isHeld();
        assert !mixer.running&&!player.isPlaying();
        cast.onStatus("PLAYING",2113500,"");
        assert wantsPlay&&position==34000&&receiver.loads==1&&!localFocus;
        assert tracksPlanned==2&&mixer.running&&player.isPlaying();
        advance(false);
        assert index==2&&position==0&&receiver.loads==1&&receiver.seeks==0;
        assert tracksPlanned==3&&mixer==air&&localRestarts==0;
        seek(23000);
        pause(false);
        ui.advance(3600);
        cast.onStatus("PLAYING",2200000,"");
        assert !wantsPlay&&!mixer.running&&!player.isPlaying();
        play();
        assert wantsPlay&&mixer.running&&player.isPlaying()&&tracksPlanned==3;
        cast.handle("castDisconnect","");
        assert air==null&&mixer.closed&&localRestarts==1&&tracksPlanned==3;
        assert !casting()&&localFocus&&player.audible&&!(player instanceof AirPlayer);
        assert player.ms==23000&&CastServer.open==0&&!PowerManager.lock.isHeld();
        System.out.println("OK · una emisión continua, pausa remota, salto y fin de pista, reloj del móvil y regreso explícito.");
    }
    void broadcastFailure()throws Exception{
        cast.handle("castScan","");
        cast.setRadio(true);
        cast.handle("castConnect","1");pause(false);
        cast.onConnected(null,null);ui.next();
        CastSender receiver=CastSender.sender;
        assert cast.radio()&&!wantsPlay&&!cast.hasTrack()&&receiver.loads==0;
        assert player==null&&position==37000&&!localFocus;
        play();cast.onStatus("PLAYING",992000,"");
        assert cast.ready()&&receiver.broadcasts==1&&position==37000;
        // Un error del plato no debe saltar varias pistas ni activar el móvil.
        failed();
        ui.advance(4000);
        assert index==0&&position==37000&&!wantsPlay&&cast.radio()&&!air.running&&player==null;
        assert notice.contains("abrir el audio")&&localRestarts==0&&!PowerManager.lock.isHeld();
        play();
        assert player instanceof AirPlayer&&player.isPlaying()&&position==37000&&wantsPlay;
        assert receiver.loads==1&&receiver.seeks==0&&tracksPlanned==1;
        System.out.println("OK · mismo tema y posición tras un error local de radio y reintento sin otro LOAD.");
        // La caída del codificador tras conectar mantiene seleccionado Cast.
        AirMixer broken=air;
        broken.close();broken.error.run();ui.next();
        assert cast.waiting()&&!wantsPlay&&!PowerManager.lock.isHeld();
        assert index==0&&position==37000&&localRestarts==0;
        play();cast.onConnected(null,null);ui.next();
        cast.onStatus("PLAYING",13000,"");
        assert air!=broken&&cast.ready()&&air.running&&receiver.broadcasts==2;
        assert position==37000&&receiver.seeks==0;
        // FINISHED de una emisión es el cierre del canal, no el fin del tema.
        cast.onStatus("IDLE",13000,"FINISHED");
        assert cast.waiting()&&index==0&&!wantsPlay&&localRestarts==0;
        cast.handle("castDisconnect","");
        assert !casting()&&air==null&&!wantsPlay&&localRestarts==0;
        System.out.println("OK · radio en pausa, fallo de codificador, reintento y cierre sin salto ni vuelta al altavoz.");
    }
    public static void main(String[] args)throws Exception{
        RadioService radio=new RadioService();
        try{radio.run();}finally{radio.cast.release();}
        radio=new RadioService();
        try{radio.byTrack();}finally{radio.cast.release();}
        radio=new RadioService();
        try{radio.voiceReconnect();}finally{radio.cast.release();}
        radio=new RadioService();
        try{radio.broadcast();}finally{radio.cast.release();}
        radio=new RadioService();
        try{radio.broadcastFailure();}finally{radio.cast.release();}
        assert !PowerManager.lock.isHeld()&&CastServer.open==0;
    }
}
