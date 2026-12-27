package es.ivsu.ondia;

import android.media.MediaPlayer;
import android.os.Handler;
import java.util.Arrays;
import org.json.JSONArray;
import org.json.JSONObject;
import static es.ivsu.ondia.Probe.check;
import static es.ivsu.ondia.Probe.song;

/** Cabina real, proveedores y reloj simulados. Ningún audio debe arrancar aquí. */
public final class ExternalProbe {
    static final class Result implements RadioDJ.ExternalResult {
        int calls,ms;
        byte[] bytes;
        String text,error;
        void delivered(){
            check(Thread.currentThread()==Robot.main,"entrega en hilo principal");
            check(++calls==1,"una única entrega por petición");
        }
        public void ready(byte[] audio,int duration,String script){
            delivered();
            bytes=audio;ms=duration;text=script;
        }
        public void failed(String reason){
            delivered();
            error=reason;
        }
        void failure(){
            Handler.until(()->calls>0,"fallo de voz");
            check(error!=null && !error.trim().isEmpty() && bytes==null,"motivo de fallo sin audio");
        }
    }

    static Result request(Probe p,int n){
        Result result=new Result();
        p.dj.externalPrepare(song(n-1),song(n),n,result);
        check(result.calls==0,"la petición es asíncrona");
        return result;
    }

    static void resolve(Probe p,Result result,int index){
        Robot r=p.waitFor(index);
        MediaPlayer validator=p.render(r);
        check(result.calls==0,"esperar hasta que el decodificador confirme el clip");
        validator.resolve();Handler.idle();
        check(result.calls==1 && result.ms==15000 && Arrays.equals(result.bytes,r.audio()),"audio y duración");
        check(result.error==null && !result.text.trim().isEmpty(),"guion");
        check(validator.released && !validator.started,"liberar sin emitir");
        validator.fail();validator.resolve();Handler.advance(200000);
        check(result.calls==1 && p.bedWarm==0 && p.bedDiscard==0,"no duplicar ni preparar cama musical");
        p.quiet();
    }

    static void engines(String engine){
        try(Probe p=new Probe(engine)){
            Result result=request(p,1);
            p.waitFor(0);
            p.dj.configure(p.cfg.put("djGain",-9));
            resolve(p,result,0);
            p.dj.externalHeard(true);
            p.quiet();
        }
    }

    static Result bridge(Probe p,int n){
        Result result=new Result();
        p.dj.externalBridge(song(n),n,result);
        check(result.calls==0,"la despedida se prepara en segundo plano");
        return result;
    }

    static void bridgeEngines(String engine){
        try(Probe p=new Probe(engine)){
            String soul="Habla con calma. Sin bromas. Evita «seguimos».";
            p.dj.configure(p.cfg.put("soul",soul).put("length","long").put("research",true));
            Result result=bridge(p,5);
            resolve(p,result,0);
            check(result.text.split(" ").length<=9 && !result.text.toLowerCase().contains("seguimos"),
                    "el enlace es breve y respeta las pautas incluso con duración larga");
            check(!result.text.contains("Presento") && !result.text.contains("Tema 6"),"sin anunciar otro tema");
            p.dj.externalHeard(true);
        }
    }

    static void bridgeWriter(){
        try(Probe p=new Probe("eleven")){
            String soul="Sin saludos y en voz baja.";
            p.dj.configure(p.cfg.put("soul",soul).put("elevenWriter","gemini").put("research",true));
            Result first=bridge(p,8);
            Robot obsolete=p.waitFor(0);
            ElevenVoice.Request old=ElevenVoice.last;
            Result result=bridge(p,9);
            check(old.cancelled,"cancelar un enlace anterior");
            p.waitQuiet(obsolete);
            resolve(p,result,1);
            check(first.calls==0 && result.text.equals("Se despide Tema 9"),"confirmar solo el último enlace");
            JSONObject body=DirectVoice.last.received;
            check(body.getBoolean("outro") && "short".equals(body.getString("length")) && !body.getBoolean("research"),
                    "sin búsquedas ni historias al despedir");
            check(body.getJSONObject("current").getString("title").equals("Tema 9") && body.isNull("upcoming")
                    && body.isNull("previous") && body.getInt("played")==9,"solo la canción saliente");
            check(body.getString("soul").equals(soul) && body.getJSONArray("recent").length()==0,
                    "pautas intactas e historial sin previsiones descartadas");
            p.dj.externalHeard(true);
            DirectVoice.forcedBridge="Y ahora viene Otra Canción.";
            Result next=bridge(p,10);
            resolve(p,next,2);
            check(!next.text.contains("Otra Canción"),"descartar un anuncio inventado antes de sintetizar");
            check(DirectVoice.last.received.getJSONArray("recent").getString(0).equals(result.text),
                    "recordar el enlace que sí sonó");
        }finally{DirectVoice.forcedBridge=null;}
    }

    static void bridgeVariety(){
        Booth booth=new Booth(new java.util.Random(631L));
        booth.setPersona("canalla");
        booth.setSoul("Habla con calma. Sin bromas. Evita «se apague» y «seguimos».");
        java.util.Set<String> recent=new java.util.HashSet<>();
        for(int i=0;i<12;i++){
            Booth.Plan plan=booth.bridge(RadioDJ.Song.from(song(9)),"Cercano","");
            check("short".equals(plan.length) && "short".equals(plan.kind),"frase corta");
            check(!plan.local.contains("repetir") && !plan.local.contains("cantar") &&
                    !plan.local.contains("la letra") && !plan.local.toLowerCase().contains("seguimos") &&
                    !plan.local.contains("se apague"),"personalidad y coletillas");
            check(recent.add(plan.local),"evitar despedidas idénticas");
            booth.heard(plan,plan.local);
        }
    }

    static void history(){
        try(Probe p=new Probe("eleven")){
            String soul="Habla con calma. Sin chistes.";
            p.dj.configure(p.cfg.put("soul",soul).put("elevenWriter","gemini"));
            for(int i=0;i<4;i++){
                int n=i+1;
                Result result=request(p,n);
                resolve(p,result,i);
                JSONObject body=DirectVoice.last.received;
                check(body.optString("soul").equals(soul) && !body.optString("slot").isEmpty(),"personalidad y franja");
                check(body.optJSONObject("previous").optString("title").equals("Tema "+i)
                    && body.optJSONObject("current").optString("title").equals("Tema "+n)
                    && body.optInt("played")==n,"contexto de canciones externas");
                check(result.text.equals("Gemini presenta Tema "+n),"guionista y voz independientes");
                JSONArray recent=body.optJSONArray("recent");
                check(recent.length()==Math.max(0,i-1),"solo se recuerdan emisiones reales");
                if(i>=2)check(recent.optString(0).equals("Gemini presenta Tema 2"),"descartar la primera previsión");
                if(i==0)p.dj.externalCancel();
                else p.dj.externalHeard(i!=1);
                p.dj.externalHeard(true);
            }
        }
    }

    static void cancellation(){
        try(Probe p=new Probe("eleven")){
            Result untouched=request(p,1);
            p.dj.externalCancel();Handler.idle();
            check(untouched.calls==0 && Robot.all.isEmpty(),"cancelar antes de solicitar el guion");
            Result first=request(p,2);
            Robot old=p.waitFor(0);
            ElevenVoice.Request request=ElevenVoice.last;
            Result next=request(p,3);
            check(request.cancelled,"cancelar el sintetizador en vuelo");
            p.waitQuiet(old);
            MediaPlayer obsolete=p.render(p.waitFor(1));
            Result latest=request(p,4);
            obsolete.resolve();obsolete.fail();
            check(obsolete.released && first.calls==0 && next.calls==0,"descartar síntesis y decodificación obsoletas");
            resolve(p,latest,2);
            Result changed=request(p,5);
            Robot cancelled=p.waitFor(3);
            p.dj.configure(p.cfg.put("soul","Sin prisas."));
            p.waitQuiet(cancelled);
            check(changed.calls==0,"cambio de personalidad");
            Result released=request(p,6);
            Robot stopped=p.waitFor(4);
            p.dj.release();p.waitQuiet(stopped);
            check(released.calls==0,"sin entrega después del cierre");
        }
    }

    static void errors(){
        try(Probe p=new Probe("eleven")){
            p.dj.configure(p.cfg.put("enabled",false));
            request(p,1).failure();
            p.dj.configure(p.cfg.put("enabled",true).put("_eleven",""));
            request(p,2).failure();
            p.dj.configure(p.cfg.put("_eleven","eleven-test"));
            request(p,-1).failure();
            check(Robot.all.isEmpty(),"sin sintetizar al faltar ajustes o canción");
            Result failed=request(p,3);
            Robot bad=p.waitFor(0);bad.failed=true;bad.finish();
            failed.failure();
            check(Robot.all.size()==1,"sin cambiar de voz a escondidas");
            Result undecodable=request(p,4);
            MediaPlayer player=p.render(p.waitFor(1));player.fail();
            undecodable.failure();player.resolve();
            check(player.released,"liberar al fallar la decodificación");
            Result timeout=request(p,5);
            Robot late=p.waitFor(2);
            Handler.advance(70001);timeout.failure();
            p.waitQuiet(late);
            check(ElevenVoice.last.cancelled && timeout.calls==1,"cancelar al vencer el plazo");
            p.dj.players=()->new MediaPlayer(){public int getDuration(){return -1;}};
            Result duration=request(p,6);
            p.render(p.waitFor(3)).resolve();duration.failure();
            p.quiet();
        }
    }

    public static void main(String[] args){
        for(String e:new String[]{"local","piper","kokoro","omni","direct","openai","magnific","eleven","studio"}){
            engines(e);bridgeEngines(e);
        }
        bridgeWriter();bridgeVariety();
        history();cancellation();errors();
        System.out.println("DJ universal, 9 motores · "+Probe.checks+" comprobaciones correctas.");
    }
}
