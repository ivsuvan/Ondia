package es.ivsu.ondia;

import android.content.Context;
import android.media.*;
import android.media.audiofx.DynamicsProcessing;
import android.os.*;
import java.util.*;
import org.json.JSONObject;

/** Simula la cola, el paso del tiempo y la salida de sonido.
 * run.py inserta la clase de cruce y los métodos de RadioService sin modificarlos. */
final class BeatIndex {
    // @GRID
    Grid out=new Grid(120,180),in=new Grid(116,40);
    int reads;
    boolean hasChoice(JSONObject item){return false;}
    Grid grid(JSONObject item,boolean tail){return item==null?null:tail?out:in;}
    void clear(){}
    void prime(JSONObject a,JSONObject b,Object server,String url,String token){reads++;}
}

public class RadioService extends Context implements AutoCloseable {
    private static int checks,scenarios;
    private static void check(boolean ok,String message){checks++;if(!ok)throw new AssertionError(message);}
    private static void near(double a,double b,String message){check(Math.abs(a-b)<.00001,message+" "+a+" ≠ "+b);}
    private static void put(JSONObject item,String key,Object value){item.put(key,value);}
    private final MixDeck cross=new MixDeck();
    private final Outro outro=new Outro();
    private Object storageIO,cache;
    private long retryDurationAt;
    private boolean planned,voiceError,routed;
    private int silence,voices;
    private final class TailReader {
        int check(Object... ignored){return silence;}
        void clear(){}
    }
    private int readDuration(MediaPlayer p){return p.getDuration();}
    private boolean readyForOutro(){return planned;}
    private boolean openOutro(JSONObject last,JSONObject incoming){
        if(!planned||voiceError)return false;
        planned=false;voices++;return true;
    }
    private void startAudio(){started=true;cross.cancel();}
    private boolean casting(){return routed;} private boolean directCast(){return routed;}
    private final RadioService air=null; void running(boolean value){}
    private final Cast cast=new Cast();
    private static final class CastVoice {int cursor,length;}
    private CastVoice castVoice;
    private boolean castMusicRunning;
    private void castPosition(int ms){throw new AssertionError("cursor Cast no solicitado");}
    private void endCastVoice(boolean complete){throw new AssertionError("fin de voz Cast no solicitado");}
    private static final class Cast {
        boolean dj(){return false;}
        boolean hasTrack(){return false;}
        int position(){throw new AssertionError("lectura en salida Cast inactiva");}
        void play(boolean value){throw new AssertionError("reproducción Cast no solicitada");}
        void seek(int ms){throw new AssertionError("salto Cast no solicitado");}
        void unload(){throw new AssertionError("cierre Cast no solicitado");}
    }
    private final Plate vinyl=new Plate();
    private static final class Plate {boolean boosting;void clear(){}void reset(){}boolean held(){return false;}void finish(int delta,double rate){}}
    private final BeatIndex beats=new BeatIndex();
    private final Handler ui=new Handler(Looper.getMainLooper());
    private final NextTrack music=new NextTrack(this,ui,new AudioAttributes());
    private final List<String> queue=Arrays.asList("a","b","c");
    private Map<String,JSONObject> playbackTracks(){return tracks;}
    private final Map<String,JSONObject> tracks=new HashMap<>();
    private final JSONObject blocks=new JSONObject();
    private final RadioService store=this, dj=this, energy=this, bed=this, manager=this;
    private RadioService view=this;
    private boolean visible=true,ready=true,shouldResume,duck,previewFocus;
    private final Object focus=this;
    private final Runnable demote=()->{};
    private int gate,frames,states;
    private JSONObject lastState,lastFrame;
    private final JSONObject options=new JSONObject().put("beatMix",true);
    private final String token="",address="";
    private Object sub,trip,art;
    private float volume=1,targetDb,gainDb;
    private boolean tripLevel,levelWarning,dead,live,overlap,repeating,reserved;
    private int repeat,stopAfter,index,restore,errors,gainVersion,fadeVersion,planVersion,requests,changes;
    private MediaDataSource stream;
    private final ArrayList<MediaDataSource> streams=new ArrayList<>();
    private MediaDataSource source(JSONObject song){
        if(trip!=null)throw new AssertionError("red durante el viaje");
        requests++;MediaDataSource data=new MediaDataSource();streams.add(data);return data;
    }
    private MediaPlayer player=new MediaPlayer();
    private final MediaPlayer original=player;
    private boolean started=true,wantsPlay=true,prepared=true;
    private SessionGain level=new SessionGain();
    private Sound sound=new Sound();
    private AmpSettings amp=AmpSettings.BYPASS;
    private boolean toneWarning;
    private final List<?> spectrum=new ArrayList<>();
    private int duration=120000,position=109900;
    private JSONObject lastTrack;
    RadioService(String type){
        scenarios++;
        Handler.reset();MediaPlayer.all.clear();MediaPlayer.all.add(player);
        for(String id:queue)tracks.put(id,new JSONObject().put("id",id).put("src",type)
                .put("duration",120000).put("uri","content://audio/"+id));
        if("trip".equals(type)){
            trip=this;tripLevel=true;
            for(JSONObject item:tracks.values())item.put("src","local").put("uri","file:///viaje/audio").put("gainDb",-6);
        }
        player.seekTo(position);player.start();
    }
    private JSONObject current(){return tracks.get(queue.get(index));}
    private JSONObject djItem(int i,boolean repeat){return tracks.get(queue.get(i));}
    private JSONObject next(){return followingTrack();}
    private void savePosition(int n){restore=n;}
    private void saveQueue(){}
    private void planDJ(){warmMusic();}
    private void warmCache(){}
    private void extendSession(){}
    private void getArt(JSONObject item){}
    private boolean active(){return visible;}
    private void status(){state();}
    private void state(){lastState=details();states++;}
    private void emit(String event,Object value){
        check("mixFrame".equals(event) && view!=null && active(),"aviso fuera de pantalla");
        frames++;lastFrame=(JSONObject)value;
        check(!lastFrame.has("mixStatus")&&!lastFrame.has("bpm"),"reenvío de estado completo");
        verifyClock(lastFrame,player.getCurrentPosition());
    }
    private void verifyClock(JSONObject row,int at){
        check(row.getBoolean("mixing"),"falta el reloj de la mezcla");
        check(row.getString("mixFrom").equals(queue.get(index)),"pista de salida");
        check(row.getString("mixTo").equals(cross.target.getString("id")),"pista de entrada");
        check(row.getInt("mixIndex")==following() && queue.get(following()).equals(row.getString("mixTo")),"posición entrante");
        near(row.getDouble("mixProgress"),cross.plan.progress(at),"progreso de la pista saliente");
        near(row.getDouble("mixPivot"),cross.plan.correctionEnd(),"centro del fundido");
        near(row.getInt("mixRemainingMs"),Math.max(0,Math.round((duration-at)/sound.speed())),"milisegundos a velocidad real");
        if(!player.stuck && at<duration)check(row.getBoolean("mixRunning"),"reloj detenido durante el cruce");
    }
    private void play(){status();}
    private void stop(){}
    private void resume(){}
    private void duck(boolean value){}
    private void syncPosition(int ms){}
    private void discardAhead(){}
    private void arrange(int start,int count){}
    private void abandonAudioFocusRequest(Object focus){}
    private boolean holding(){return false;}
    private void applySound(){}
    private void fade(){fade(0);}
    private void cancelIntro(){}
    private float envelope(){return 1f;}
    private void fade(int ms){volume=1;updateVolume();}
    private float desiredGain(){return trip!=null?-6:0;}
    private float gainDb(String id){return 0;}
    private void failed(){throw new AssertionError("Fallo de reproducción");}
    private void advance(boolean automatic){check(cross.adopt(),"relevo");}
    private void msg(String text){}
    private void trackReady(MediaPlayer mp){}
    private boolean reserveIntro(){return reserved;}
    private void onTrack(JSONObject old,JSONObject t,JSONObject next,boolean first,int pos){
        check(pos>0 && !first,"intro repetida");changes++;
    }
    private void musicStarted(int pos){}
    // @MIX

    private JSONObject details(){JSONObject row=new JSONObject();cross.describe(row);return row;}
    private MediaPlayer prepareNext(){
        warmMusic();cross.check();
        Handler.advance(600);
        Handler.until(()->music.ready(followingTrack()),"precarga de la siguiente");
        position=player.getCurrentPosition();
        cross.check();
        Handler.advance(3000);
        check(details().getBoolean("mixing"),"no se inicia el cruce");
        MediaPlayer entering=cross.deck.player;
        check(entering.playing&&player.playing&&index==0,"dos pistas en paralelo");
        check(entering.gain>0&&player.gain<1,"fundido");
        return entering;
    }
    private void finish(boolean manual){
        MediaPlayer incoming=prepareNext();
        near(incoming.speed,120d/116,"ajuste de BPM");
        near(incoming.pitch,1,"tono inalterado");
        if(trip==null)near(player.gain*player.gain+incoming.gain*incoming.gain,1,"potencia constante");
        if(!manual)Handler.advance(6400);
        int point=incoming.getCurrentPosition();
        check(cross.adopt(),"adopción del segundo reproductor");
        check(original.released&&player==incoming&&incoming.starts==1&&incoming.playing,"sin reinicio");
        check(index==1 && changes==1 && restore==point,"posición y cola");
        check(!details().getBoolean("mixing"),"fin del cruce");
        check(!lastState.getBoolean("mixing")&&!lastState.has("mixTo"),"estado tras el relevo");
        int before=frames;
        near(incoming.gain,trip!=null?Math.pow(10,-6d/20):1,"nivel de entrada");
        Handler.advance(4500);near(incoming.speed,1,"recuperación del tempo");
        check(frames==before,"aviso tardío tras el relevo");
        check(requests==("remote".equals(current().optString("src"))||"subsonic".equals(current().optString("src"))?1:0),"red");
    }
    public void close(){
        dead=true;music.close();releasePlayer();Handler.advance(35000);
        for(MediaPlayer mp:MediaPlayer.all)check(mp.released,"reproductor sin liberar");
        for(MediaDataSource src:streams)check(src.closed,"conexión sin cerrar");
    }
    private void prevent(int mode){
        switch(mode){
            case 0: options.put("beatMix",false);break;
            case 1: reserved=true;break;
            case 2: repeat=2;break;
            case 3: stopAfter=1;break;
            case 4: index=2;break;
            case 5: stopAfter=2;break;
            case 6: live=true;break;
        }
        warmMusic();cross.check();Handler.advance(3000);
        check(requests==0&&cross.deck==null&&frames==0&&!details().has("mixTo"),"precarga indebida "+mode);
        if(mode==0)check(beats.reads==0,"análisis sin consentimiento");
    }
    private void interrupt(int mode){
        MediaPlayer incoming=prepareNext();
        switch(mode){
            case 0: cross.cancel();break;
            case 1: reserved=true;warmMusic();break;
            case 2: stopAfter=1;warmMusic();break;
            case 3: repeat=2;warmMusic();break;
            case 4:
                Collections.swap(queue,1,2);
                check(!details().getBoolean("mixing"),"entrada obsoleta mientras se reordena la cola");
                warmMusic();break;
            case 5: incoming.error.fail(incoming,0,0);break;
            case 6: incoming.stuck=true;Handler.advance(1500);break;
            case 7: options.put("beatMix",false);warmMusic();break;
            case 8:
                player.seekTo(player.getCurrentPosition());player.stuck=true;Handler.advance(440);
                check(!lastFrame.getBoolean("mixRunning"),"el reloj sigue si se atasca la salida");
                Handler.advance(1060);break;
        }
        int before=frames;
        Handler.advance(3000);
        check(before==frames&&!details().getBoolean("mixing"),"reloj tardío en cancelación "+mode);
        check(incoming.released&&player.playing&&index==0&&changes==0,"cancelación "+mode);
        near(player.gain,1,"restauración");
    }
    private void visibility(){
        prepareNext();
        int count=frames;
        check(count>0&&count<=9&&states==1,"cadencia del reloj sin estados extra");
        double start=lastFrame.getDouble("mixProgress");
        visible=false;Handler.advance(780);view=null;Handler.advance(600);
        check(frames==count,"eventos con la aplicación oculta");
        view=this;visible=true;state();
        verifyClock(lastState,cross.lastOutgoing);
        check(lastState.getDouble("mixProgress")>start,"regreso a la mezcla en curso");
        Handler.advance(200);
        check(frames>count && states==2,"reanudar solo el reloj");
    }
    private void transport(){
        MediaPlayer first=prepareNext();
        int count=frames;
        pause(false);Handler.advance(1100);
        check(first.released && frames==count && !lastState.getBoolean("mixing"),"pausar durante el cruce");
        wantsPlay=true;beginMusic();
        Collections.swap(queue,1,2);
        warmMusic();cross.check();Handler.advance(600);
        Handler.until(()->music.ready(followingTrack()),"precarga al reanudar");
        position=player.getCurrentPosition();
        cross.check();Handler.advance(1200);
        check(frames>count&&lastFrame.getString("mixTo").equals("c"),"recalcular el cruce al reanudar");
        seek(1200);count=frames;Handler.advance(1100);
        check(!lastState.getBoolean("mixing") && frames==count && !details().has("mixFrom"),"buscar al inicio");
    }
    private void jumping(boolean queued){
        MediaPlayer second=prepareNext();
        int count=frames;
        jump(queued?1:2,queued?"b":"c");
        Handler.advance(750);
        check(frames==count && !lastState.getBoolean("mixing"),"reloj tras salto");
        check(queued?index==1 && player==second && second.starts==1:index==2 && second.released,"salto directo");
    }
    private void wrap(){
        index=2;repeat=1;
        warmMusic();cross.check();Handler.advance(600);
        Handler.until(()->music.ready(followingTrack()),"precarga de la primera");
        cross.check();Handler.advance(3000);
        check(lastFrame.getInt("mixIndex")==0 && lastFrame.getString("mixTo").equals("a"),"volver al principio de la cola");
    }
    private void skip(){
        for(int i=0;i<80;i++){
            Collections.swap(queue,1,2);
            warmMusic();cross.check();Handler.advance(35);
        }
        check(requests==0,"no iniciar red en saltos rápidos");
        finish(false);
    }
    private void plain(boolean fail){
        if(!fail)beats.in=null;
        warmMusic();cross.check();Handler.advance(560);
        Handler.until(()->music.ready(followingTrack()),"precarga");
        MediaPlayer mp=MediaPlayer.all.get(1);mp.refuse=fail;
        cross.check();Handler.advance(3600);
        check(cross.deck!=null&&!cross.locked,"fundido de respaldo");
        near(mp.speed,1,"sin forzar tempo");
    }
    private void latency(){
        beats.in=beats.out=new BeatIndex.Grid(120,0);
        warmMusic();cross.check();Handler.advance(550);
        Handler.until(()->music.ready(followingTrack()),"precarga");
        cross.check();Handler.advance(1850);
        MediaPlayer entering=cross.deck.player;
        entering.seekTo(entering.getCurrentPosition()-58);
        Handler.advance(900);
        check(entering.speed>1 && entering.speed<=1.0251,"recuperación inicial");
        Handler.advance(3300);
        near(entering.speed,1,"tempo después de recuperar la fase");
        check(Math.abs(player.getCurrentPosition()-cross.plan.start-entering.getCurrentPosition())<5,"alineación tras latencia");
    }
    private void edge(int limit,int sign,int percent){
        options.put("mixLimit",limit);
        beats.in=new BeatIndex.Grid(100,0);
        beats.out=new BeatIndex.Grid(100+sign*limit,0);
        check(sound.setSpeed(player,percent),"velocidad base");
        position=duration-Math.round(10100*sound.speed());
        player.seekTo(position);
        MediaPlayer entering=prepareNext();
        near(entering.speed,sound.speed()*(1+sign*limit*.01),"tope de tempo");
        near(entering.pitch,1,"tono");
        check(cross.adopt(),"relevo con límite");
        Handler.advance(6500);
        near(entering.speed,percent*.01,"mantener velocidad elegida");
    }
    private void wide(int a,int b,String expected){
        beats.out=new BeatIndex.Grid(a,116);
        beats.in=new BeatIndex.Grid(b,269);
        options.put("wideMix",!expected.isEmpty());
        warmMusic();cross.check();Handler.advance(560);
        Handler.until(()->music.ready(followingTrack()),"precarga dispares");
        cross.check();Handler.advance(8400);
        check(cross.deck!=null,"arranque "+a+"/"+b);
        MediaPlayer incoming=cross.deck.player;
        String status=details().getString("mixStatus");
        check(status.contains(expected.isEmpty()?"Fundiendo":expected),status+" "+a+"/"+b);
        check(Math.abs(incoming.speed-1)<=.080001,"límite de velocidad");
        near(incoming.pitch,1,"tono de la entrante");
        if(expected.equals("Relevo")||expected.isEmpty())near(incoming.speed,1,"velocidad de relevo");
        else near(incoming.speed,1.0*a/b*(a>b?2d/3:1.5), "velocidad entre pulsos");
        if(trip==null)near(incoming.gain*incoming.gain+player.gain*player.gain,1,"potencia en mezcla de ritmos distintos");
        check(cross.adopt()&&incoming==player&&incoming.starts==1,"un único inicio");
        Handler.advance(5200);near(incoming.speed,1,"fin del ajuste");
    }
    private void winamp(){
        options.put("skinId","winamp").put("ampOn",true).put("ampVolume",50).put("ampPre",-6)
            .put("ampBalance",-50).put("ampBands",new org.json.JSONArray("[4,3,2,1,0,0,1,2,3,4]"));
        refreshAmp();
        double scale=.5*RadioMix.linear(-6);
        near(player.gain,scale,"preamplificador con balance a la izquierda");
        near(player.right,.5*scale,"canal derecho");
        MediaPlayer entering=prepareNext();
        near(entering.right,.5*entering.gain,"balance del segundo plato");
        near(player.gain*player.gain+entering.gain*entering.gain,scale*scale,"potencia del cruce");
        int live=Build.VERSION.SDK_INT>=28?2:0,edits=DynamicsProcessing.edits;
        check(DynamicsProcessing.live==live,"efecto por sesión");
        options.getJSONArray("ampBands").put(9,12);
        options.put("ampBalance",100);refreshAmp();Handler.advance(150);
        near(player.gain,0,"canal izquierdo de salida silenciado");
        near(entering.gain,0,"canal izquierdo de entrada silenciado");
        check(DynamicsProcessing.edits==edits+live,"una banda actualizada en cada plato");
        check(cross.adopt(),"relevo del ecualizador");
        near(entering.right,scale,"preamplificador tras el relevo");
        options.put("skinId","classic");refreshAmp();
        near(entering.right,1,"restaurar volumen al salir del diseño");
        near(entering.gain,1,"restaurar balance al salir del diseño");
        check(DynamicsProcessing.live==0,"liberar ambos ecualizadores");
    }
    private void spoken(int mode){
        options.put("beatMix",false);
        lastTrack=current();planned=reserved=true;silence=mode==1?0:3000;
        warmMusic();outro.check();
        Handler.advance(650);
        Handler.until(()->music.ready(followingTrack()),"precarga con DJ");
        if(mode==2)pause(false);
        if(mode==3)seek(40000);
        if(mode==4)stopAfter=1;
        if(mode==5)planned=false;
        if(mode==6)routed=true;
        if(mode==7)voiceError=true;
        for(int p=0;p<5;p++){Handler.advance(1100);if(index==0)position=player.getCurrentPosition();}
        if(mode>=2&&mode<=7){
            check(index==0&&voices==0&&outro.ending==null,"interrupción de salida "+mode);
            routed=false;return;
        }
        if(mode==1){
            check(index==0&&voices==0,"respetar canción sin silencio");Handler.advance(3000);
        }
        check(index==1&&voices==1&&outro.ending!=null,"abrir el micro antes del final");
        check(original.playing&&!player.playing&&original.gain>0&&original.gain<1,"fundido real y entrada reservada");
        float gain=original.gain;
        Handler.advance(150);check(original.gain<gain,"atenuación progresiva");
        if(mode==8)pause(false);
        if(mode==9)seek(100);
        Handler.advance(1300);
        check(original.released && outro.ending==null && voices==1,"fin sin repetir DJ");
    }
    private static void endings(){
        int rate=16000;short[] pcm=new short[12*rate];
        Arrays.fill(pcm,(short)8000);
        check(OutroFade.silence(pcm,rate,0,12000)==0,"final sin silencio");
        Arrays.fill(pcm,rate*9,pcm.length,(short)0);
        check(OutroFade.silence(pcm,rate,0,12000)==2920,"tres segundos de silencio");
        pcm[pcm.length-2]=1000;
        check(OutroFade.silence(pcm,rate,0,12000)==0,"nota tras pausa");
        pcm[pcm.length-2]=0;
        check(OutroFade.silence(pcm,rate,0,30000)==0,"stream incompleto");
        for(int i=0;i<9*rate;i++)pcm[i]=(short)(12000d*(9*rate-i)/(9*rate));
        int end=OutroFade.silence(pcm,rate,0,12000);
        check(end>=2920&&end<3000,"cola de volumen decreciente");
        near(OutroFade.level(0,1100),1,"fundido desde el nivel actual");
        near(OutroFade.level(1100,1100),0,"fundido hasta silencio");
    }
    private static void ampLevels(){
        for(int i=0;i<AmpSettings.HZ.length;i++){
            int[] values=new int[AmpSettings.HZ.length];
            values[i]=18;
            AmpSettings settings=new AmpSettings(new JSONObject().put("ampBands",new org.json.JSONArray(values)));
            check(settings.legacy(AmpSettings.HZ)[i]==1200,"tope de banda "+i);
            int[] gains=settings.legacy(new int[]{60,230,910,3600,14000});
            check(Arrays.stream(gains).max().getAsInt()>0,"banda "+i+" en un ecualizador de cinco canales");
        }
        short[] pcm=new short[44100];
        AmpFft fft=new AmpFft(44100);
        org.json.JSONArray silence=fft.measure(pcm,22050);
        for(int i=0;i<19;i++)near(silence.getDouble(i),0,"sin señal");
        for(int i=0;i<pcm.length;i++)pcm[i]=(short)Math.round(15000*Math.sin(i*2*Math.PI*1000/44100));
        org.json.JSONArray frames=AmpFft.frames(pcm,44100,()->false);
        check(frames.length()==13,"paso de 80 ms");
        org.json.JSONArray row=frames.getJSONArray(2);
        check(row.length()==19&&row.getDouble(8)>.89,"tono de 1 kHz");
        for(int i=0;i<19;i++)if(i!=8)check(row.getDouble(i)<.5,"energía fuera de banda");
        check(AmpFft.frames(pcm,44100,()->true).length()==0,"cancelación del visor");
    }
    public static void main(String[] args){
        ampLevels();endings();
        for(int i=0;i<=9;i++)try(RadioService radio=new RadioService("local")){radio.spoken(i);}
        for(String kind:new String[]{"subsonic","trip","remote"})try(RadioService radio=new RadioService(kind)){radio.spoken(0);}
        for(int api:new int[]{26,35}){
            Build.VERSION.SDK_INT=api;
            try(RadioService radio=new RadioService("local")){radio.winamp();}
        }
        for(String source:new String[]{"local","trip","remote","subsonic"}){
            try(RadioService radio=new RadioService(source)){radio.visibility();}
            try(RadioService radio=new RadioService(source)){radio.transport();}
            try(RadioService radio=new RadioService(source)){radio.wrap();}
            for(boolean queued:new boolean[]{true,false})try(RadioService radio=new RadioService(source)){radio.jumping(queued);}
            try(RadioService radio=new RadioService(source)){radio.wide(90,137,"2:3");}
            try(RadioService radio=new RadioService(source)){radio.wide(137,90,"3:2");}
            try(RadioService radio=new RadioService(source)){radio.wide(68,186,"Relevo");}
            try(RadioService radio=new RadioService(source)){radio.wide(68,186,"");}
            for(boolean manual:new boolean[]{false,true})try(RadioService radio=new RadioService(source)){radio.finish(manual);}
            for(int i=0;i<9;i++)try(RadioService radio=new RadioService(source)){radio.interrupt(i);}
        }
        for(int i=0;i<7;i++)try(RadioService radio=new RadioService("subsonic")){radio.prevent(i);}
        for(boolean fail:new boolean[]{true,false})try(RadioService radio=new RadioService("local")){radio.plain(fail);}
        try(RadioService radio=new RadioService("remote")){radio.skip();}
        try(RadioService radio=new RadioService("remote")){radio.latency();}
        for(int limit:new int[]{4,8,12})for(int sign:new int[]{1,-1})for(int speed:new int[]{80,100,125})
            try(RadioService radio=new RadioService("local")){radio.edge(limit,sign,speed);}
        // El número de reproductores que llegaron a crearse antes de cancelar
        // la precarga asíncrona puede variar, todos deben quedar liberados.
        check(checks>=600,"cobertura incompleta");
        System.out.println("OK · "+scenarios+" escenarios de doble reproductor y precarga.");
    }
}
class AirPlayer extends android.media.MediaPlayer {void equalize(String target,AmpSettings amp){}}
