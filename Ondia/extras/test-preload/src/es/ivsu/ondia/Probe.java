package es.ivsu.ondia;
import org.json.*;
import java.util.*;
import android.content.Context;
import android.media.MediaPlayer;
import android.media.audiofx.LoudnessEnhancer;
import android.os.Handler;
import android.os.SystemClock;
/** Contrato de RadioDJ, sin reproducción real. El reloj virtual se mueve a petición
 * de cada escenario. Los hilos de planificación y síntesis de RadioDJ son reales. */
public final class Probe implements RadioDJ.Listener,AutoCloseable {
    static int checks,passed,failed;
    static String test;
    static void check(boolean ok,String name){checks++;if(!ok)throw new AssertionError(name);}
    static JSONObject song(int n){
        if(n<0)return null;
        return new JSONObject().put("id","id"+n).put("title","Tema "+n).put("artist","Grupo "+n)
         .put("album","Álbum "+n).put("duration",240000);
    }
    final RadioDJ dj;
    final String engine;
    final JSONObject cfg;
    int air,holds,unholds,completed,skipped;
    @Override public void onTapeSkip(){skipped++;}
    final List<String> info=new ArrayList<>();
    boolean held,cast;
    byte[] castAudio;
    int castDuration;
    String castText;
    @Override public void onCastVoice(byte[] audio,int duration,String text){
        check(cast&&held&&castAudio==null,"una sola entrega por intervención");
        check(air==0&&MediaPlayer.all.stream().noneMatch(m->m.started),"locución local antes del receptor");
        castAudio=audio;castDuration=duration;castText=text;
    }
    int bedWarm,bedDiscard;
    public void onWarm(String label){bedWarm++;}
    public void onDiscard(){bedDiscard++;}
    String last="",lastLabel="";
    JSONObject current;
    @Override public void onInfo(String message){if(!message.isEmpty())info.add(message);}
    @Override public void onIdle(){}
    @Override public void onHold(boolean value,String label){
        check(held!=value,"hold duplicate");
        held=value;
        if(value){
            lastLabel=label;
            holds++;
            if(cast)check(MediaPlayer.all.stream().anyMatch(x->x.ready&&x.released&&!x.started),"el validador local no se ha liberado");
            else check(MediaPlayer.all.stream().anyMatch(x->x.ready&&!x.released),"music suspended without a prepared voice");
        }else unholds++;
    }
    @Override public void onAir(boolean value,String text){
        if(value){
            check(held,"DJ started without music pause");
            check(!text.trim().isEmpty(),"empty voice");
            if(cast)check(text.equals(castText)&&MediaPlayer.all.stream().noneMatch(m->m.started),"la locución solo debe sonar en Cast");
            else check(MediaPlayer.all.stream().anyMatch(MediaPlayer::isPlaying),"DJ announced without voice playback");
            air++;last=text;
        }else completed++;
    }
    Probe(String engine){
        this.engine=engine;
        Handler.reset();MediaPlayer.reset();Robot.reset();
        DirectVoice.last=null;DirectVoice.fail=false;DirectVoice.block=false;ElevenVoice.last=null;
        dj=new RadioDJ(new Context(),this,new Piper());
        cfg=new JSONObject().put("engine",engine).put("enabled",true).put("mode","fixed").put("interval",1)
            .put("url","test").put("token","test").put("_session","test").put("_magnific","mag-test").put("_studio",new StudioVoice())
            .put("_eleven","eleven-test").put("_gemini","gem-test").put("elevenVoice",ElevenVoice.VOICE);
        dj.configure(cfg);Handler.idle();
    }
    @Override public void close(){
        dj.release();
        for(Robot r: Robot.all)r.finish();
        Handler.idle();
        for(MediaPlayer m: MediaPlayer.all)check(m.released,"player leaked");
        check(LoudnessEnhancer.sessions.isEmpty(),"gain leaked");
        check(holds==unholds && air==completed,"hold/voice not released");
    }
    void enter(int n,int next){enter(song(n),song(next),0);}
    void enter(JSONObject n,JSONObject next,long offset,JSONObject... future){
        dj.stop();
        dj.onTrack(current,n,next,current==null,offset);
        if(future.length>0)horizon(future);else if(next!=null)horizon(next);else horizon();
        current=n;
        if(!dj.holding())dj.musicStarted(offset);
        Handler.idle();
    }
    void quiet(){
        check(!dj.holding()&&!held&&holds==0&&air==0,"unsolicited DJ");
        check(MediaPlayer.all.stream().noneMatch(m->m.started),"stale player started");
    }
    Robot waitFor(int i){
        Handler.until(()->Robot.all.size()>i,"voice request "+(i+1)+" early in song");
        Robot r=Robot.all.get(i);
        check(engine.equals(r.engine),"voice engine "+r.engine);
        return r;
    }
    Robot warm(){
        enter(1,2);quiet();
        Handler.advance(15000);
        Robot r=waitFor(0);
        if("direct".equals(engine)||"openai".equals(engine))check(r.text.equals("Tema 2"),"wrong planned song "+r.text);
        quiet();return r;
    }
    MediaPlayer render(Robot r){
        r.finish();
        Handler.until(()->MediaPlayer.all.stream().anyMatch(m->m.ident==r.id&&m.requested),"decode "+r.id);
        return MediaPlayer.all.stream().filter(m->m.ident==r.id).findFirst().get();
    }
    MediaPlayer ready(Robot r){
        MediaPlayer m=render(r);
        m.resolve();Handler.idle();
        check(!m.started&&!m.released,"preparation played or released early");
        return m;
    }
    void waitQuiet(Robot r){
        r.finish();Handler.until(()->r.completed,"stale worker returns");
        try{Thread.sleep(8);}catch(Exception e){throw new AssertionError(e);}
        Handler.advance(30000);quiet();
    }
    void outro(boolean fail){
        Robot r=warm();
        check(!dj.readyForOutro(),"esperar a que esté preparada");
        MediaPlayer voice=ready(r);
        check(dj.readyForOutro()&&!dj.openOutro(song(1),song(3)),"no presentar un salto");
        MediaPlayer.failStart=fail;
        boolean opened=dj.openOutro(song(1),song(2));
        if(fail){
            check(!opened&&!voice.started&&voice.released&&!dj.holding(),"fallo sin cortar la música");return;
        }
        check(opened && voice.started && !dj.readyForOutro() && voice.level<.5f,"ataque sin abrir dos veces");
        enter(2,3);
        check(air==1 && holds==1 && dj.holding() && Robot.all.size()==1,"una única locución");
        Handler.advance(180);
        check(voice.level>.99f,"fin de rampa del DJ");
        voice.finish();Handler.idle();dj.musicStarted(0);
        check(!dj.holding()&&unholds==1,"volver al tema entrante");
    }
    void readyCut(){
        MediaPlayer m=ready(warm());
        check(dj.reserveIntro(),"La mezcla debe respetar el siguiente turno");
        dj.configure(cfg.put("beatMix",true).put("mixLimit",8).put("mixSeconds",12));
        check(dj.reserveIntro()&&!m.released&&Robot.all.size()==1,"Mezcla conserva la voz preparada");
        Handler.advance(10000);quiet();
        long t=SystemClock.elapsedRealtime();
        enter(2,3);
        check(m.started && m.startedAt==t && m.preparedAt<t,"not playing pre-decoded audio immediately");
        check(dj.holding()&&held&&holds==1&&air==1,"one expected voice");
        check(Robot.all.size()==1,"unexpected re-synthesis before prepared audio");
        if("openai".equals(engine)||"direct".equals(engine))check(last.equals("Presento Tema 2"),"wrong announcement");
        m.finish();Handler.idle();
        check(m.released&&!held&&completed==1&&air==1,"did not immediately give music back");
        dj.musicStarted(0);
        Handler.advance(15000);
        MediaPlayer m2=ready(waitFor(1));
        enter(3,-1);
        check(m2.started&&air==2&&holds==2,"fixed 1 second transition");
        m2.finish();Handler.idle();check(!held,"second completion");
    }
    void castVoice(boolean manual,boolean reject){
        cast=true;dj.castOutput(true);
        Robot r;
        MediaPlayer voice;
        if(manual){
            enter(1,-1);Handler.advance(2000);quiet();
            dj.request();quiet();
            r=waitFor(0);voice=render(r);quiet();
            voice.resolve();Handler.idle();
        }else{
            r=warm();voice=ready(r);
            check(!dj.readyForOutro(),"Cast no debe solapar música y locución");
            enter(2,-1);
        }
        check(voice.released&&!voice.started&&held&&dj.holding(),"esperar al receptor sin salida local");
        check(Arrays.equals(castAudio,r.audio())&&castDuration==voice.getDuration(),"audio y duración de Cast");
        check(castText!=null&&!castText.trim().isEmpty()&&air==0,"esperar PLAYING para anotar el turno");
        if(!reject){
            dj.castVoiceStarted();dj.castVoiceStarted();
            Handler.advance(90000);
            check(held&&air==1&&completed==0,"una sola presentación sin reloj de cierre local");
        }
        dj.finishCastVoice(!reject);dj.finishCastVoice(!reject);
        dj.castVoiceStarted();Handler.idle();
        check(!held&&!dj.holding()&&holds==1&&unholds==1,"devolver la canción una sola vez");
        check(air==(reject?0:1)&&completed==air,"no registrar un formato rechazado como escuchado");
        check(Robot.all.size()==1,"sin volver a sintetizar la voz");
        dj.castOutput(false);
    }
    void pendingCut(){
        Robot r=warm();
        enter(2,-1);quiet();
        check(Robot.all.size()==1,"duplicate synth at boundary");
        waitQuiet(r);
        check(MediaPlayer.all.isEmpty()||MediaPlayer.all.stream().allMatch(m->m.released),"late voice retained");
    }
    void pendingPrepare(){
        MediaPlayer m=render(warm());
        quiet();enter(2,-1);quiet();
        check(m.released,"late decoder leaked");
        m.resolve();m.finish();m.fail();Handler.advance(30000);quiet();
    }
    void reorder(){
        MediaPlayer m=ready(warm());
        dj.setUpcoming(song(9));Handler.idle();check(m.released,"old queue retained");
        Handler.advance(15000);MediaPlayer m2=ready(waitFor(1));
        enter(9,-1);
        check(m2.started && !m.started && air==1,"old queue item announced");
        m2.finish();
    }
    void paused(){
        Robot r=warm();
        dj.stop();quiet();
        r.finish();Handler.until(()->r.completed,"synthesis finishes in pause");
        try{Thread.sleep(8);}catch(Exception e){throw new AssertionError(e);}
        Handler.idle();
        for(MediaPlayer m:MediaPlayer.all)if(m.requested&&!m.ready)m.resolve();
        Handler.advance(50000);quiet();
        dj.resume();dj.musicStarted(15000);Handler.advance(1000);quiet();
    }
    void rapidSkip(){
        Robot r=warm();
        for(int i=2;i<=14;i++){enter(i,i==14?-1:i+1);Handler.advance(120);quiet();}
        waitQuiet(r);
        check(Robot.all.size()==1,"rapid skips trigger more generation");
    }
    void staleReady(){
        MediaPlayer m=ready(warm());
        enter(6,-1);Handler.advance(30000);
        quiet();check(m.released,"stale spot retained");
    }
    void skipSpeaking(){
        MediaPlayer m=ready(warm());
        enter(2,3);check(air==1&&held,"not speaking");
        enter(3,-1);check(!held&&m.released,"skip did not release speaking DJ");
        m.finish();m.fail();Handler.advance(30000);
        check(air==1&&completed==1&&!held,"stale callbacks changed new song");
    }
    void disabled(){
        MediaPlayer m=ready(warm());
        dj.configure(cfg.put("enabled",false));
        check(m.released,"disabled queue leaked");
        enter(2,3);Handler.advance(250000);quiet();
        check(Robot.all.size()==1,"disabled synthesis");
    }
    void offset(){
        MediaPlayer m=ready(warm());
        enter(song(2),null,38000);Handler.advance(30000);
        quiet();check(m.released,"seek did not invalidate spot");
    }
    void errorPrepare(){
        MediaPlayer m=render(warm());
        m.fail();Handler.idle();
        check(m.released,"broken player retained");
        enter(2,-1);quiet();Handler.advance(90000);quiet();
    }
    void emptyQueue(){
        enter(1,-1);Handler.advance(240000);quiet();
        check(Robot.all.isEmpty(),"synthesis with no successor");
    }
    void changedBlock(){
        MediaPlayer m=ready(warm());
        JSONObject two=song(2).put("inBlocks",true).put("block",new JSONObject().put("label","Heavy metal").put("count",3));
        enter(two,null,0);Handler.advance(30000);quiet();
        check(m.released,"wrong style announcement retained");
    }
    void failStart(){
        MediaPlayer m=ready(warm());
        MediaPlayer.failStart=true;
        enter(2,-1);
        check(m.released&&!held&&air==0&&holds==0,"failed automatic player paused music");
        Handler.advance(30000);
        check(!held&&air==0&&holds==0,"failed player delayed hold");
        check(bedDiscard==1,"failed voice retained its music bed");
    }

    void horizon(JSONObject... items){
        JSONArray a=new JSONArray();
        for(JSONObject t:items)a.put(t);
        dj.horizon(a);
    }
    void blockSkip(){
        JSONObject a=song(1).put("inBlocks",true),b=song(2).put("inBlocks",true);
        JSONObject c=song(3).put("inBlocks",true).put("block",new JSONObject().put("label","Heavy metal")
         .put("reason","Estilo").put("count",3));
        enter(a,b,0);horizon(b,c);
        quiet();Handler.advance(15000);
        Robot r=waitFor(0);
        if("direct".equals(engine)||"openai".equals(engine))check(r.text.equals("Tema 3"),"wrong block planned");
        MediaPlayer m=ready(r);
        Handler.advance(30000);quiet();
        enter(b,c,0);horizon(c);Handler.advance(140);quiet();
        enter(c,null,0);
        check(held&&air==1&&m.started,"queued block missed after skip");
        m.finish();Handler.idle();check(!held,"queued block not finished");
    }
    void manual(){
        enter(1,-1);Handler.advance(2000);quiet();
        dj.request();quiet();
        Robot r=waitFor(0);quiet();
        MediaPlayer m=render(r);quiet();
        m.resolve();Handler.idle();
        check(air==1&&held&&m.started,"manual request not played after prep");
        check(dj.autoRemainingMs()==-1,"manual spot permitted talkover");
        m.finish();Handler.idle();check(!held,"manual did not release");
    }
    void cancelManual(){
        enter(1,-1);Handler.advance(2000);quiet();
        dj.request();quiet();
        Robot r=waitFor(0);quiet();
        enter(2,-1);
        waitQuiet(r);
    }
    void twoWorkers(){
        Robot old=warm();
        enter(2,3);quiet();
        Handler.advance(15000);quiet();
        old.finish();
        Handler.until(()->old.completed,"old worker returns");
        Robot current=waitFor(1);
        MediaPlayer m=ready(current);quiet();
        enter(3,-1);check(air==1&&m.started&&held,"late worker displaces fresh result");
        m.finish();Handler.idle();check(!held,"fresh did not release");
    }
    void natural(){
        MediaPlayer m=ready(warm());
        Handler.advance(225000);quiet();
        enter(2,-1);
        check(held&&m.started&&air==1,"lost prepared clip over natural duration");
        Handler.advance(9000);check(held,"premature release");
        m.finish();Handler.idle();check(!held,"natural end");
    }
    void sameQueue(){
        MediaPlayer m=ready(warm());
        dj.setUpcoming(song(2));Handler.advance(50000);
        check(!m.released&&Robot.all.size()==1,"identical queue caused regeneration");
        enter(2,-1);
        check(m.started&&held,"identical queue did not play");
        m.finish();Handler.idle();
    }
    void mixedCallbacks(){
        MediaPlayer mOld=render(warm());
        enter(2,3);quiet();
        Handler.advance(15000);
        MediaPlayer mCurrent=ready(waitFor(1));
        mOld.resolve();mOld.fail();mOld.finish();Handler.idle();quiet();
        enter(3,-1);check(mCurrent.started&&air==1&&held,"old decoder ruined fresh result");
        mOld.resolve();mOld.fail();mOld.finish();Handler.idle();
        check(air==1&&held&&!mCurrent.released,"stale callback cancelled playback");
        mCurrent.finish();Handler.idle();
    }
    void largerCadence(){
        dj.configure(cfg.put("interval",3));
        MediaPlayer m=ready(warm());
        enter(2,3);check(air==1&&held&&m.started,"first intervention in cadence");
        m.finish();dj.musicStarted(0);
        Handler.advance(240000);
        check(Robot.all.size()==1,"early prep for song 3");
        enter(3,4);check(!held&&air==1,"interrupted song 3");
        Handler.advance(240000);
        check(Robot.all.size()==1,"early prep for song 4");
        enter(4,5);check(!held&&air==1,"interrupted song 4");
        Handler.advance(15000);
        MediaPlayer m5=ready(waitFor(1));Handler.advance(225000);
        enter(5,-1);check(air==2&&held&&m5.started,"missed third song interval");
        m5.finish();Handler.idle();
    }
    void sampleVoice(){
        dj.configure(cfg.put("enabled",false).put("url","").put("token","").put("_session",""));
        dj.preview(()->new byte[512]);Handler.idle();quiet();
        Handler.until(()->MediaPlayer.all.stream().anyMatch(x->x.requested),"decode sample");
        check(Robot.all.isEmpty(),"sample invoked a speech engine");
        MediaPlayer m=MediaPlayer.all.get(0);
        m.resolve();Handler.idle();
        check(held&&air==1&&m.started&&RadioDJ.CASTING.equals(last),"sample missing");
        check(dj.autoRemainingMs()==-1,"sample permitted talkover");
        check(LoudnessEnhancer.sessions.get(m.getAudioSessionId())==600,"sample gain missing");
        m.finish();Handler.idle();
        check(!dj.previewPending()&&!held&&completed==1,"sample retained");
        dj.preview(()->{throw new java.io.IOException();});
        Handler.until(()->!dj.previewPending(),"sample error retained focus");
        check(!held&&Robot.all.isEmpty(),"unexpected synthesis after a missing asset");
        dj.preview(()->new byte[512],true);
        Handler.until(()->MediaPlayer.all.size()==2 && MediaPlayer.all.get(1).requested,"decode Lara");
        check(dj.laraSample() && Robot.all.isEmpty(),"requested speech for Lara sample");
        MediaPlayer lara=MediaPlayer.all.get(1);
        lara.resolve();Handler.idle();
        check(held && lara.started && RadioDJ.LARA.equals(last),"wrong Lara sample");
        dj.cancelLara();Handler.idle();
        check(!held && lara.released && !dj.previewPending() && !dj.laraSample(),"preview not released");
    }
    void writer(){
        if(engine.equals("eleven"))dj.configure(cfg.put("elevenWriter","openai"));
        else dj.configure(cfg.put(engine.equals("studio")?"studioWriter":"magWriter",true));
        Robot r=warm();
        check(r.text.equals("Presento Tema 2"),"unexpected script");
        MediaPlayer m=ready(r);
        enter(2,3);
        check(m.started && air==1 && last.equals(r.text),"wrong narration");
        m.finish();Handler.idle();
        check(RadioDJ.forMagnific("[laughs] A","turbo","Enérgico","short").equals("(laughs) A"),"unexpected tags");
        check(RadioDJ.forMagnific("Una tanda","v4","Enérgico","block").startsWith("[excited]"),"missing delivery");
        check(RadioDJ.forMagnific("Una. Dos","v3","Nocturno","story").contains("[pause"),"missing pause");
    }
    void gemini(){
        dj.configure(cfg.put("elevenWriter","gemini").put("research",true).put("elevenModel","eleven_v3"));
        Robot r=warm();
        check("Gemini presenta Tema 2".equals(r.text),"wrong writer");
        check("eleven_v3".equals(ElevenVoice.last.model),"wrong model");
        MediaPlayer m=ready(r);
        enter(2,-1);
        check(last.equals(r.text)&&m.started,"wrong Gemini audio");
        m.finish();Handler.idle();
    }
    void writerFailure(){
        DirectVoice.fail=true;
        dj.configure(cfg.put("elevenWriter","gemini"));
        Robot r=warm();
        check(DirectVoice.last!=null&&"gem-test".equals(DirectVoice.last.key),"unexpected writer");
        check(Robot.all.size()==1&&!r.text.isEmpty()&&!r.text.startsWith("Gemini presenta"),"missing local script fallback");
        MediaPlayer m=ready(r);
        enter(2,-1);
        check(last.equals(r.text)&&m.started&&Robot.all.size()==1,"repeated paid request");
        m.finish();Handler.idle();
    }
    void cancelWriter(){
        DirectVoice.block=true;
        dj.configure(cfg.put("elevenWriter","gemini"));
        enter(1,2);Handler.advance(15000);
        Handler.until(()->!Robot.all.isEmpty(),"writer not started");
        Robot writer=Robot.all.get(0);
        check("writer".equals(writer.engine),"unexpected synthesis");
        enter(2,-1);quiet();
        check(DirectVoice.last.cancelled,"writer not cancelled");
        waitQuiet(writer);
        check(Robot.all.size()==1&&ElevenVoice.last==null,"generated obsolete audio");
    }
    void changeEleven(){
        MediaPlayer old=ready(warm());
        check(DirectVoice.last==null&&ElevenVoice.DEFAULT.equals(ElevenVoice.last.model),"defaults");
        String[][] options={{"elevenVoice",ElevenVoice.SECOND},{"elevenModel","eleven_v3"},{"_eleven","eleven-new"},
                {"elevenWriter","openai"},{"elevenWriter","gemini"},{"_gemini","gem-new"}};
        for(int i=0;i<options.length;i++){
            dj.configure(cfg.put(options[i][0],options[i][1]));
            check(old.released,"stale "+options[i][0]);
            Handler.advance(5000);
            old=ready(waitFor(i+1));
            check(ElevenVoice.SECOND.equals(ElevenVoice.last.voice),"stale ElevenLabs voice");
        }
        check("eleven-new".equals(ElevenVoice.last.key)&&"gem-new".equals(DirectVoice.last.key),"stale credentials");
    }
    void previewOff(){
        dj.configure(cfg.put("enabled",false).put("elevenWriter","gemini"));
        previewVoice();
        check(DirectVoice.last==null&&RadioDJ.CASTING.equals(last),"preview used a text model");
    }
    void invalidEleven(){
        for(String field:new String[]{"elevenVoice","elevenModel","_eleven"}){
            JSONObject bad=new JSONObject(cfg.toString()).put(field,"");
            dj.configure(bad);
            dj.preview();Handler.idle();
            check(!dj.previewPending()&&!info.isEmpty()&&Robot.all.isEmpty(),"accepted empty "+field);
        }
    }
    void previewVoice(){
        dj.preview();Handler.idle();quiet();
        check(dj.previewPending(),"preview missing during prep");
        MediaPlayer m=render(waitFor(0));quiet();m.resolve();Handler.idle();
        check(held&&air==1&&m.started,"preview did not start");
        check(dj.autoRemainingMs()==-1,"preview permitted talkover");
        check(LoudnessEnhancer.sessions.get(m.getAudioSessionId())==600,"preview gain missing");
        m.finish();Handler.idle();
        check(!dj.previewPending()&&!held&&completed==1,"preview retained");
    }
    void gain(){
        MediaPlayer m=ready(warm());
        int session=m.getAudioSessionId();
        check(LoudnessEnhancer.sessions.get(session)==600,"missing default +6 dB");
        check(dj.autoRemainingMs()==-1,"announced during prefetch");
        dj.configure(cfg.put("djGain",12));
        check(!m.released && LoudnessEnhancer.sessions.get(session)==1200,"lost prefetch on gain change");
        enter(2,3);
        check(dj.autoRemainingMs()==15000,"missing duration of prepared spot");
        Handler.advance(1234);
        check(dj.autoRemainingMs()==13766,"missing real duration");
        dj.configure(cfg.put("djGain",-6));
        check(held && LoudnessEnhancer.sessions.isEmpty() && Math.abs(m.level-.501187f)<.001f,"real time cut");
        dj.duck(true);
        check(held && Math.abs(m.level-.1253f)<.001f,"lost relative duck");
        dj.configure(cfg.put("djGain",50));
        check(held && LoudnessEnhancer.sessions.get(session)==1200 && m.level==.25f,"saturated hardware cap");
        dj.duck(false);
        check(m.level==1 && Robot.all.size()==1,"unexpected re-synthesis");
        dj.endOverlap();
        check(!held && m.released && LoudnessEnhancer.sessions.isEmpty(),"guard did not stop voice");
        dj.endOverlap();
        m.finish();Handler.idle();check(completed==1 && !held,"double release");
    }
    void gainUnsupported(){
        LoudnessEnhancer.unsupported=true;
        MediaPlayer m=ready(warm());enter(2,3);
        check(held && m.level==1 && info.size()==1,"no gain fallback");
        dj.configure(cfg.put("djGain",-100));
        check(held && Math.abs(m.level-.251188f)<.001f,"cut unsupported");
        m.finish();Handler.idle();check(!held,"missing release");
    }
    void timeout(){
        Robot old=warm();
        Handler.advance(240000);quiet();enter(2,-1);
        waitQuiet(old);
        if("eleven".equals(engine))check(ElevenVoice.last.cancelled,"timed out TTS still pending");
    }
    void noSession(){
        dj.configure(cfg.put("enabled",false));
        enter(1,2);Handler.advance(240000);enter(2,3);Handler.advance(240000);
        quiet();check(Robot.all.isEmpty(),"DJ disabled started worker");
    }

    Robot awaitFailure(){
        Robot old=warm();
        old.failed=true;old.finish();
        Handler.until(()->Robot.all.size()==2||!info.isEmpty(),"fallback failed");
        quiet();
        if("local".equals(engine)){check(Robot.all.size()==1,"local retries on failure");return null;}
        Handler.until(()->Robot.all.size()==2,"fallback delivery");
        Robot local=Robot.all.get(1);
        check(local.engine.equals("local"),"fallback wrong engine");
        return local;
    }
    void fallbackReady(){
        Robot local=awaitFailure();
        if(local==null){enter(2,-1);Handler.advance(80000);quiet();return;}
        MediaPlayer m=ready(local);
        Handler.advance(6000);quiet();
        enter(2,-1);check(m.started&&air==1&&held,"fallback missing");
        m.finish();Handler.idle();check(!held,"fallback not released");
    }
    void fallbackLate(){
        Robot local=awaitFailure();
        enter(2,-1);quiet();
        if(local!=null)waitQuiet(local);
    }
    void holdRelease(){
        MediaPlayer m=ready(warm());
        enter(2,-1);
        check(air==1&&held&&m.started,"not speaking");
        Handler.advance(50000);
        check(air==1&&!held&&m.released&&completed==1,"lost timeout");
        m.finish();Handler.idle();
        check(air==1&&!held&&completed==1,"double completion");
    }
    void projected(){
        dj.configure(cfg.put("interval",3));
        MediaPlayer m=ready(warm());
        enter(2,3);horizon(song(3),song(4),song(5),song(6));
        check(air==1&&held&&m.started,"first intervention in cadence");
        m.finish();dj.musicStarted(0);
        Handler.advance(3000);
        Robot r=waitFor(1);
        if("direct".equals(engine)||"openai".equals(engine))check(r.text.equals("Tema 5"),"wrong cadence target");
        MediaPlayer m5=ready(r);
        Handler.advance(235000);
        check(!dj.reserveIntro(),"La mezcla puede entrar si la voz es posterior");
        enter(song(3),song(4),0,song(4),song(5),song(6));check(!held&&air==1,"interrupted song 3");
        Handler.advance(240000);
        enter(song(4),song(5),0,song(5),song(6));check(!held&&air==1,"interrupted song 4");
        Handler.advance(240000);
        check(dj.reserveIntro(),"La mezcla deja libre la siguiente entrada");
        enter(5,6);
        check(air==2&&held&&m5.started,"lost projected announcement");
        m5.finish();Handler.idle();
    }
    void sameProjectedSkip(){
        dj.configure(cfg.put("interval",3));
        MediaPlayer m=ready(warm());
        enter(2,3);horizon(song(3),song(4),song(5),song(6));
        check(air==1&&held&&m.started,"first intervention in cadence");
        m.finish();dj.musicStarted(0);
        Handler.advance(3000);
        MediaPlayer m5=ready(waitFor(1));
        enter(song(3),song(4),0,song(4),song(5),song(6));check(!held&&air==1,"interrupted song 3");
        Handler.advance(250);
        enter(song(4),song(5),0,song(5),song(6));check(!held&&air==1,"interrupted song 4");
        Handler.advance(250);
        enter(5,6);
        check(air==1&&!held&&!m5.started,"should not force speech after <1800ms skips in fixed mode");
    }
    void invalidation(){
        MediaPlayer old=ready(warm());
        if(engine.equals("omni"))cfg.put("_omniRevision",1);
        else cfg.put("_studio",new StudioVoice());
        dj.configure(cfg);
        check(old.released,"stale profile retained");
        Handler.advance(5000);
        MediaPlayer fresh=ready(waitFor(1));
        enter(2,-1);
        check(!old.started&&fresh.started&&air==1&&held,"wrong profile played");
        fresh.finish();Handler.idle();
    }
    void changing(){
        MediaPlayer m=ready(warm());
        dj.configure(cfg.put("persona","canalla").put("voice","test"));
        check(m.released,"old persona not cleared");
        Handler.advance(5000);
        MediaPlayer fresh=ready(waitFor(1));
        enter(2,-1);
        check(!m.started&&fresh.started&&air==1&&held,"old persona spoken");
        fresh.finish();Handler.idle();
    }
    void bed(){
        MediaPlayer m=ready(warm());check(bedWarm==1&&bedDiscard==0,"bed not warmed");
        dj.setUpcoming(song(9));Handler.idle();
        check(m.released&&bedDiscard==1,"bed stash retained for stale voice");
        Handler.advance(15000);MediaPlayer m2=ready(waitFor(1));
        check(bedWarm==2,"second bed not warmed");
        enter(9,-1);
        check(m2.started && !m.started && air==1&&bedDiscard==1,"new bed not activated");
        m2.finish();
    }
    void run(String name){
        switch(name){
            case "cast":castVoice(false,false);break;
            case "castManual":castVoice(true,false);break;
            case "castRejected":castVoice(false,true);break;
            case "gain":gain();break;
            case "gainUnsupported":gainUnsupported();break;
            case "sample":sampleVoice();break;
            case "writer":writer();break;
            case "gemini":gemini();break;
            case "writerFailure":writerFailure();break;
            case "cancelWriter":cancelWriter();break;
            case "changeEleven":changeEleven();break;
            case "previewOff":previewOff();break;
            case "invalidEleven":invalidEleven();break;
            case "invalidation":invalidation();break;
            case "preview":previewVoice();break;
            case "timeout":timeout();break;
            case "off":noSession();break;
            case "fallback":fallbackReady();break;
            case "fallbackLate":fallbackLate();break;
            case "watchdog":holdRelease();break;
            case "projected":projected();break;
            case "under":sameProjectedSkip();break;
            case "voice":changing();break;
            case "bed":bed();break;
            case "manual":manual();break;
            case "manualSkip":cancelManual();break;
            case "workers":twoWorkers();break;
            case "natural":natural();break;
            case "sameQueue":sameQueue();break;
            case "staleCallbacks":mixedCallbacks();break;
            case "cadence":largerCadence();break;
            case "horizon":blockSkip();break;
            case "ready":readyCut();break;
            case "outro":outro(false);break;
            case "outroFail":outro(true);break;
            case "pending":pendingCut();break;
            case "decode":pendingPrepare();break;
            case "reorder":reorder();break;
            case "pause":paused();break;
            case "rapid":rapidSkip();break;
            case "stale":staleReady();break;
            case "talking":skipSpeaking();break;
            case "disable":disabled();break;
            case "offset":offset();break;
            case "decodeError":errorPrepare();break;
            case "empty":emptyQueue();break;
            case "newBlock":changedBlock();break;
            case "startError":failStart();break;
            default:throw new AssertionError(name);
        }
    }
    public static void main(String[] args){
        for(String eng:(args.length>0?args[0]:"local,piper,kokoro,openai,direct,magnific,omni,studio,eleven").split(",")){
            int first=passed;
            String extra="";
            if(eng.equals("magnific")||eng.equals("studio")||eng.equals("eleven"))extra+=",writer";
            if(eng.equals("omni")||eng.equals("studio"))extra+=",invalidation";
            if(eng.equals("eleven"))extra+=",gemini,writerFailure,cancelWriter,changeEleven,previewOff,invalidEleven";
            for(String name:(args.length>1?args[1]:"cast,castManual,castRejected,gain,gainUnsupported,ready,outro,outroFail,pending,decode,reorder,pause,rapid,stale,talking,disable,offset,decodeError,empty,newBlock,startError,manual,manualSkip,workers,natural,sameQueue,staleCallbacks,cadence,horizon,preview,sample,timeout,off,fallback,fallbackLate,watchdog,projected,under,voice,bed"+extra).split(",")){
                test=eng+" "+name;
                try(Probe p=new Probe(eng)){p.run(name);}
                catch(Throwable t){failed++;System.err.println(test+" "+t);if(args.length>1)t.printStackTrace();continue;}
                passed++;
            }
            System.out.println(eng+" OK "+(passed-first));
        }
        System.out.println("OK="+passed+" assertions="+checks+" failures="+failed);
        if(failed>0)System.exit(1);
    }
}
