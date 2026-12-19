package es.ivsu.ondia;

import android.content.Context;
import android.media.MediaPlayer;
import android.os.Handler;
import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.util.Arrays;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.FutureTask;
import org.json.JSONArray;
import org.json.JSONObject;
import static es.ivsu.ondia.Probe.check;

/** Reloj, sintetizadores y descodificador simulados. Graba y lee archivos reales
 * en almacenamiento temporal, sin red ni credenciales de usuario. */
public final class TapeProbe{
    private final File folder;
    TapeProbe()throws IOException{folder=Files.createTempDirectory("ondia-sesiones-").toFile();}
    void clean(){
        File[] files=folder.listFiles();
        if(files!=null)for(File f:files)if(!f.delete())throw new AssertionError("borrado");
    }
    static JSONObject song(int i){return Probe.song(i).put("_tapeIndex",i);}
    static JSONArray songs(int n){
        JSONArray t=new JSONArray();
        for(int i=0;i<n;i++)t.put(song(i));
        return t;
    }
    static RadioDJ.TapeRecorder recorder(JSONObject o,JSONArray t){
        return new RadioDJ.TapeRecorder(new Context(),new Piper(),o,t,2328L);
    }
    FutureTask<JSONObject> begin(RadioDJ.TapeRecorder rec,int index){
        FutureTask<JSONObject> f=new FutureTask<>(()->rec.record(index,folder));
        Thread t=new Thread(f);t.setDaemon(true);t.start();return f;
    }
    static void failure(FutureTask<JSONObject> task)throws Exception{
        Handler.until(task::isDone,"cancelación");
        try{task.get();throw new AssertionError("Se esperaba un fallo.");}
        catch(ExecutionException e){check(e.getCause() instanceof IOException,"fallo de grabación");}
    }
    static MediaPlayer pending(int index){
        Handler.until(()->MediaPlayer.all.size()>index&&MediaPlayer.all.get(index).requested,"decodificación de pista "+index);
        return MediaPlayer.all.get(index);
    }
    static MediaPlayer prepared(int index){
        MediaPlayer clip=pending(index);
        clip.resolve();Handler.idle();return clip;
    }
    JSONObject record(Probe p,RadioDJ.TapeRecorder rec,int i)throws Exception{
        int prev=Robot.all.size(),n=MediaPlayer.all.size();
        FutureTask<JSONObject> f=begin(rec,i);
        Robot r=p.waitFor(prev);
        r.finish();
        MediaPlayer clip=prepared(n);
        Handler.until(f::isDone,"grabación de pista "+i);
        JSONObject metadata=f.get();
        check(clip.released&&!clip.started,"grabación silenciosa");
        check(metadata.optString("file").equals("dj-"+i+".audio")&&metadata.optInt("ms")==15000,"duración");
        check(!metadata.optString("text").isEmpty()&&metadata.length()==4,"metadatos");
        for(String key:new String[]{"eleven-test","mag-test","gem-test","_session","_studio","https://"})
            check(!metadata.toString().contains(key),"secreto en manifiesto");
        check(Arrays.equals(r.audio(),Files.readAllBytes(new File(folder,metadata.optString("file")).toPath())),"audio sin cambios");
        return metadata;
    }
    void cadence(){
        JSONArray tracks=songs(360);
        JSONObject o=new JSONObject().put("enabled",true).put("mode","fixed").put("interval",3);
        check(RadioDJ.tapeCount(o,tracks,2328L)==120,"cadencia de seis horas");
        o.put("mode","random").put("min",2).put("max",5);
        try(RadioDJ.TapeRecorder r=recorder(o,tracks)){
            check(r.count()==RadioDJ.tapeCount(o,tracks,2328L),"estimación reproducible");
            int prev=-1;
            for(int i=0;i<360;i++)if(r.due(i)){
                check(prev==-1?i==0:i-prev>=2&&i-prev<=5,"intervalo aleatorio");prev=i;
            }
            o.put("mode","fixed").put("interval",1);
            try(RadioDJ.TapeRecorder retry=new RadioDJ.TapeRecorder(new Context(),new Piper(),o,tracks,r.indices())){
                check(retry.indices().toString().equals(r.indices().toString()),"reintento conserva turnos");
            }
        }
        check(RadioDJ.tapeCount(o.put("enabled",false),tracks,2328L)==0,"sesión de solo música");
        Handler.idle();
    }
    void play(String engine)throws Exception{
        try(Probe p=new Probe(engine)){
            JSONArray tracks=songs(4);
            p.cfg.put("interval",2).put("soul","Habla con calma. Sin chistes.");
            if(engine.equals("eleven"))p.cfg.put("elevenWriter","gemini");
            JSONObject manifest=new JSONObject();
            try(RadioDJ.TapeRecorder r=recorder(p.cfg,tracks)){
                check(r.count()==2 && r.due(0)&&r.due(2)&&!r.due(1),"turnos correctos");
                failure(begin(r,1));
                manifest.put("0",record(p,r,0));
                if(engine.equals("eleven")){
                    check(DirectVoice.Writer.class.isInstance(DirectVoice.last),"guionista real del DJ");
                    check(DirectVoice.last.received.optString("soul").equals(p.cfg.optString("soul")),"personalidad");
                    check(DirectVoice.last.received.optString("slot").isEmpty(),"no fijar franja al grabar");
                    check(manifest.optJSONObject("0").optString("text").equals("Gemini presenta Tema 0"),"guion en el manifiesto");
                }
                failure(begin(r,0));
                manifest.put("2",record(p,r,2));
                failure(begin(r,2));
            }
            Handler.idle();
            check(p.air==0 && p.holds==0 && !p.dj.holding(),"grabación interfiere");
            p.dj.tape(folder,manifest);
            p.enter(song(0),song(1),0,song(1),song(2));
            check(p.dj.holding()&&!p.held,"espera al primer archivo");
            MediaPlayer first=prepared(2);
            check(p.held&&p.air==1&&first.started&&first.ident==1&&p.dj.autoRemainingMs()==15000,"primera locución");
            check(p.last.equals(manifest.optJSONObject("0").optString("text")),"texto original");
            first.finish();Handler.idle();p.dj.musicStarted(0);
            MediaPlayer warm=prepared(3);
            check(!p.dj.reserveIntro(),"Viaje permite cruce antes de canción sin voz");
            check(!warm.started&&warm.ident==2,"preparación anticipada del siguiente corte");
            p.enter(song(1),song(2),0);
            check(p.dj.reserveIntro(),"Viaje reserva siguiente voz grabada");
            check(!p.dj.holding()&&p.air==1,"ignorar turno sin locución");
            check(p.dj.readyForOutro() && p.dj.openOutro(song(1),song(2)) && warm.started,
                    "fundido sobre el tema anterior con la voz del viaje");
            p.enter(song(2),song(3),0);
            check(warm.started&&p.held&&p.air==2,"entrada sin espera");
            warm.finish();Handler.idle();p.dj.musicStarted(0);
            p.enter(song(0),null,0);
            MediaPlayer previous=prepared(4);
            check(previous.started&&p.air==3,"salto manual al comienzo");
            p.enter(song(2),null,13000);
            check(previous.released&&!p.dj.holding(),"no repetir al reanudar a mitad");
            p.dj.request();
            MediaPlayer manual=prepared(5);
            check(manual.started&&p.air==4&&p.dj.autoRemainingMs()==-1,"repetición bajo demanda");
            manual.finish();Handler.idle();p.dj.musicStarted(13000);
            p.dj.preview();Handler.advance(40000);
            check(p.air==4&&Robot.all.size()==2,"sin gasto al probar voz en modo avión");
            p.dj.tape(folder,new JSONObject());
            p.enter(song(0),song(1),0);p.dj.request();
            Handler.advance(30000);
            check(!p.dj.holding()&&Robot.all.size()==2,"sin llamadas con manifiesto vacío");
            p.dj.tape(folder,manifest);
            p.enter(song(0),null,0);
            Handler.until(()->MediaPlayer.all.size()>6&&MediaPlayer.all.get(6).requested,"archivo en espera");
            MediaPlayer pending=MediaPlayer.all.get(6);
            Handler.advance(3200);
            check(!p.dj.holding()&&p.skipped==1&&pending.released,"liberación por tiempo");
            pending.resolve();Handler.idle();
            check(!pending.started&&!p.held,"descartar callback antiguo");
            check(new File(folder,"dj-2.audio").delete(),"retirar archivo");
            p.enter(song(2),null,0);
            Handler.until(()->!p.dj.holding(),"recuperar canción si falla la lectura");
            check(p.skipped==2&&Robot.all.size()==2,"no reintentar por internet");
            p.dj.tape(null,null);
            p.enter(1,2);Handler.advance(20000);
            p.waitFor(2);
        }finally{clean();}
    }
    void airplaneFailures()throws Exception{
        try(Probe p=new Probe("eleven")){
            JSONObject manifest=new JSONObject();
            for(int i=0;i<3;i++){
                String name="dj-"+i+".audio";
                byte[] audio=new byte[512];Arrays.fill(audio,(byte)(10+i));
                Files.write(new File(folder,name).toPath(),audio);
                manifest.put(""+i,new JSONObject().put("file",name).put("ms",15000).put("text","Presento "+i).put("label","Heavy metal"));
            }
            p.dj.tape(folder,manifest);
            p.enter(song(0),null,0);
            MediaPlayer first=pending(0);
            p.dj.configure(p.cfg.put("engine","direct").put("soul","Otro estilo"));
            p.dj.preview();p.dj.request();
            check(!first.released&&p.dj.holding(),"mantener la carga al cambiar de voz");
            first.fail();Handler.idle();
            check(!p.dj.holding()&&first.released&&p.skipped==1,"error al decodificar al comienzo");
            p.enter(song(1),null,0);
            MediaPlayer second=prepared(1);
            check(p.lastLabel.equals("Heavy metal"),"conservar el estilo de la cama musical");
            p.dj.configure(p.cfg.put("engine","local").put("djGain",-5));
            check(second.started&&!second.released&&p.held&&second.level<1,"cambiar de motor durante la locución y ajustar el volumen");
            second.fail();Handler.idle();
            check(!p.held&&second.released&&p.skipped==1,"error durante la locución");
            p.enter(song(2),null,0);
            MediaPlayer.failStart=true;
            MediaPlayer bad=prepared(2);
            MediaPlayer.failStart=false;
            check(bad.released&&!p.dj.holding()&&p.skipped==2,"error al lanzar un archivo en espera");
            p.enter(song(0),null,0);
            MediaPlayer old=pending(3);
            p.enter(song(1),null,0);
            old.resolve();old.fail();Handler.idle();
            check(old.released&&!old.started&&p.dj.holding(),"descartar callbacks tras saltar");
            MediaPlayer current=prepared(4);
            check(current.started&&current.ident==11,"archivo del salto actual");
            p.dj.configure(p.cfg.put("enabled",false));
            p.dj.request();p.dj.preview();p.dj.refreshVoices();Handler.advance(100000);
            check(current.released&&!p.dj.holding(),"desactivar la voz al escuchar un viaje");
            p.dj.configure(p.cfg.put("engine","eleven").put("enabled",true));
            p.enter(song(9),song(2),0);
            MediaPlayer ready=prepared(5);
            MediaPlayer.failStart=true;
            p.enter(song(2),null,0);
            MediaPlayer.failStart=false;
            check(ready.released&&!p.dj.holding()&&p.skipped==2,"no reanudar dos veces tras fallar un clip precargado");
            p.enter(song(1),null,0);
            MediaPlayer skipped=pending(6);
            p.dj.silenceNow();skipped.resolve();Handler.idle();
            check(p.skipped==3&&skipped.released&&!skipped.started&&!p.dj.holding(),"saltar una locución antes de decodificar");
            Handler.advance(240000);
            check(Robot.all.isEmpty()&&DirectVoice.last==null&&ElevenVoice.last==null,"sin llamadas a proveedores ni a TTS");
        }finally{clean();}
        try(Probe p=new Probe("eleven")){
            Robot online=p.warm();
            p.dj.tape(folder,new JSONObject());
            p.enter(song(0),song(1),0);
            p.waitQuiet(online);
            check(Robot.all.size()==1&&ElevenVoice.last.cancelled,"cancelar la solicitud online previa al viaje");
        }
    }
    void failureAndCancel()throws Exception{
        try(Probe p=new Probe("eleven");RadioDJ.TapeRecorder r=recorder(p.cfg,songs(3))){
            FutureTask<JSONObject> f=begin(r,0);
            Robot request=p.waitFor(0);request.failed=true;request.finish();
            failure(f);
            check(Robot.all.size()==1&&folder.list().length==0,"no reemplazar la voz del usuario");
            FutureTask<JSONObject> pending=begin(r,1);
            Robot voice=p.waitFor(1);
            r.close();Handler.idle();failure(pending);
            voice.finish();
            Handler.until(()->voice.completed,"cierre de solicitud");
            Handler.advance(30000);
            check(ElevenVoice.last.cancelled&&folder.list().length==0,"cancelación en vuelo");
            failure(begin(r,2));check(Robot.all.size()==2,"cerrado");
        }finally{clean();}
    }
    void bounds()throws Exception{
        try(Probe p=new Probe("eleven");RadioDJ.TapeRecorder r=recorder(p.cfg,songs(43))){
            for(int i=0;i<43;i++)record(p,r,i);
            check(Robot.all.size()==43&&r.count()==43,"el viaje tiene su presupuesto confirmado");
        }finally{clean();}
    }
    public static void main(String[] args)throws Exception{
        TapeProbe suite=new TapeProbe();
        try{
            suite.cadence();
            for(String e:new String[]{"local","piper","kokoro","omni","direct","openai","magnific","eleven","studio"})suite.play(e);
            suite.failureAndCancel();
            suite.airplaneFailures();
            suite.bounds();
            System.out.println("Sesiones sin conexión, 9 motores · "+Probe.checks+" comprobaciones correctas.");
        }finally{suite.clean();suite.folder.delete();}
    }
}
