package es.ivsu.ondia;

import android.content.Context;
import android.media.AudioManager;
import android.media.MediaPlayer;
import android.media.audiofx.LoudnessEnhancer;
import android.media.session.MediaController;
import android.os.Handler;
import org.json.JSONObject;
import static android.media.session.PlaybackState.*;

/**
 * Ejecuta la máquina de estados y la cabina reales. El reloj de test-preload
 * avanza solo cuando se pide. Guionista, síntesis, decodificación y confirmación
 * de pausa son independientes para poder invertir el orden de los avisos.
 */
public final class UniversalProbe implements UniversalDJ.Host, AutoCloseable {
    private static int checks;
    private static void check(boolean ok, String message) {
        checks++;
        if (!ok) throw new AssertionError(message);
    }

    private final Context context = new Context();
    private final MediaController music = new MediaController("com.example.music");
    private final UniversalDJ dj;
    private final JSONObject config = new JSONObject().put("mode","fixed").put("interval",1)
        .put("engine","eleven").put("elevenWriter","gemini").put("elevenVoice",ElevenVoice.VOICE)
        .put("_eleven","eleven-test").put("_gemini","gem-test");
    private JSONObject status;
    private int begins, ends, reports;

    private UniversalProbe() {
        Handler.reset();
        MediaPlayer.reset();
        Robot.reset();
        UniversalAccess.granted = true;
        context.sessions.sessions.add(new MediaController(context.getPackageName()));
        context.sessions.sessions.add(music);
        music.track(1);
        music.state(STATE_PLAYING,1,65000);
        dj = new UniversalDJ(context,new Piper(),this);
    }

    public boolean begin(String name) { begins++; return true; }
    public void end() { ends++; }
    public void show(JSONObject value) { status = value; reports++; }
    public JSONObject settings() { return new JSONObject(config.toString()); }

    public void close() {
        dj.release();
        for (Robot r : Robot.all) r.finish();
        Handler.idle();
        check(!dj.active() && begins == ends,"sesión de servicio equilibrada");
        check(music.callback == null && context.sessions.listener == null && UniversalAccess.listener == null,
            "sin observadores al salir");
        check(MediaPlayer.all.stream().allMatch(m -> m.released),"sin reproductores olvidados");
        check(LoudnessEnhancer.sessions.isEmpty() && context.audio.focus == null,"liberar ganancia y foco");
    }

    private void start() {
        dj.command("refresh","");
        check(status.getJSONArray("devices").length() == 1,"no ofrecer la propia sesión de Ondia");
        dj.command("start",status.getJSONArray("devices").getJSONObject(0).getString("id"));
        Handler.idle();
        check(dj.active() && begins == 1 && music.callback != null,"inicio " + status);
    }

    private void play(int index) {
        music.track(index);
        music.state(STATE_PLAYING,index,0);
        Handler.advance(1200);
    }

    private Robot waitFor(int request, int title) {
        Handler.until(() -> Robot.all.size() >= request, "falta Tema " + title + " " + status);
        Robot r = Robot.all.get(request-1);
        check(("Gemini presenta Tema "+title).equals(r.text),"guion inesperado " + r.text);
        return r;
    }

    private void validate(Robot request) {
        request.finish();
        Handler.until(() -> MediaPlayer.all.stream().anyMatch(m -> m.ident == request.id && m.requested),
            "decodificar "+request.text);
        MediaPlayer validation = MediaPlayer.all.stream().filter(m -> m.ident == request.id).findFirst().get();
        check(music.pauses == 0,"el reproductor sigue sonando mientras se valida el audio");
        validation.resolve();
        Handler.idle();
        check(validation.released && !validation.started && music.pauses == 0,
            "esperar también al decodificador de salida");
    }

    private MediaPlayer output(Robot request) {
        MediaPlayer voice = MediaPlayer.all.stream().filter(m -> m.ident == request.id && !m.released)
            .findFirst().orElseThrow(() -> new AssertionError("salida no creada " + status));
        check(voice.requested && !voice.started,"preparación asíncrona");
        return voice;
    }

    private MediaPlayer pauseRequested() {
        start();
        Handler.advance(2000);
        play(2);
        Robot r = waitFor(1,2);
        validate(r);
        MediaPlayer voice = output(r);
        voice.resolve();
        Handler.idle();
        check(music.pauses == 1 && !voice.started && context.audio.requests == 0,
            "esperar confirmación de pausa antes de pedir el foco o hablar " + status);
        return voice;
    }

    private void acknowledge() {
        music.state(STATE_PAUSED,2,1300);
        Handler.advance(500);
    }

    private MediaPlayer speaking() {
        MediaPlayer voice = pauseRequested();
        acknowledge();
        check(voice.isPlaying() && music.plays == 0 && context.audio.focus != null,
            "voz con pausa confirmada y foco " + status);
        return voice;
    }

    private static void idle() {
        try (UniversalProbe p = new UniversalProbe()) {
            p.dj.refresh();
            Handler.advance(3600000);
            check(p.context.sessions.reads == 0 && p.context.sessions.listener == null,
                "sin descubrir sesiones fuera del selector");
            UniversalAccess.granted = false;
            p.dj.command("refresh","");
            check(p.context.sessions.reads == 0 && p.context.sessions.listener == null,
                "sin consultar sesiones si falta el permiso");
            UniversalAccess.granted = true;
            p.dj.command("refresh","");
            check(p.context.sessions.listener != null && p.music.callback == null,"selección sin controlar");
            int initial = p.reports;
            p.dj.command("refresh","");
            check(p.reports == initial + 1,"actualizar la pantalla aunque no cambie la lista");
            p.music.duration=7200000;
            p.music.track(1);
            p.dj.hidden();
            check(p.context.sessions.listener == null,"sin vigilar con el selector oculto");
            p.start();
            p.dj.hidden();
            Handler.advance(30000);
            int reads = p.context.sessions.reads + p.music.reads, reports = p.reports;
            Handler.advance(3600000);
            check(p.dj.active() && reads == p.context.sessions.reads + p.music.reads && reports == p.reports,
                "sesión estable sin sondeos ni actualizaciones periódicas");
            check(Robot.all.isEmpty() && p.music.pauses == 0,"no presentar la canción a mitad");
            for (int i=0; i<120; i++) p.music.state(STATE_PLAYING,1,65000+i*100);
            Handler.idle();
            check(p.reports == reports && reads == p.context.sessions.reads + p.music.reads,
                "no sondear ni redibujar por actualizaciones de posición");
            p.music.state(STATE_PAUSED,1,75000);
            Handler.advance(601000);
            check(!p.dj.active() && p.context.sessions.listener == null && p.music.plays == 0,
                "liberar tras diez minutos de pausa manual");
        }
    }

    private static void noQueue() {
        try (UniversalProbe p = new UniversalProbe()) {
            MediaPlayer voice = p.speaking();
            voice.finish();
            voice.finish();
            Handler.idle();
            check(voice.released && p.context.audio.focus == null && p.music.plays == 1,
                "devolver el transporte una sola vez al terminar");
            for (int i=0; i<10; i++) {
                p.music.track(2);
                p.music.state(STATE_PLAYING,2,1300+i);
                Handler.advance(1600);
            }
            check(Robot.all.size() == 1 && p.music.pauses == 1,"ignorar avisos repetidos y reanudaciones");
        }
    }

    private static void ahead() {
        try (UniversalProbe p = new UniversalProbe()) {
            p.music.queue(1,2);
            p.start();
            Handler.advance(3000);
            Robot obsolete = p.waitFor(1,2);
            ElevenVoice.Request old = ElevenVoice.last;
            for (int i=0; i<3; i++) {
                p.music.track(1);
                p.music.queue(1,2);
                p.music.state(STATE_PLAYING,1,68000+i);
                Handler.advance(2500);
            }
            check(!old.cancelled && Robot.all.size() == 1,"conservar la previsión si se repite la cola");
            p.music.queue(1,3);
            Handler.advance(2200);
            check(old.cancelled,"cancelar la solicitud si cambia la lista");
            obsolete.finish();
            Robot current = p.waitFor(2,3);
            p.validate(current);
            check("ready".equals(p.status.optString("phase")) && MediaPlayer.all.size() == 1,
                "precarga validada sin mantener decodificador ni pausar");
            p.music.state(STATE_PLAYING,3,0);
            Handler.idle();
            p.music.track(3);
            Handler.advance(1200);
            MediaPlayer voice = p.output(current);
            voice.resolve();
            Handler.idle();
            check(p.music.pauses == 1 && !voice.started && Robot.all.size() == 2,
                "usar el audio previsto sin volver a sintetizar ni hablar antes de tiempo");
            p.music.state(STATE_PAUSED,3,1200);
            Handler.advance(500);
            check(voice.isPlaying() && voice.ident == current.id,"suena la voz de la cola corregida");
            p.dj.command("skipVoice","");
            check(voice.released && p.music.plays == 1,"saltar la intervención devuelve la música");
        }
    }

    private static void interruption(String cause) {
        try (UniversalProbe p = new UniversalProbe()) {
            MediaPlayer voice = p.speaking();
            boolean stopped = false;
            switch (cause) {
                case "foco": p.context.audio.loseFocus(); break;
                case "posición": p.music.state(STATE_PAUSED,2,25000); break;
                case "índice": p.music.state(STATE_PAUSED,3,0); break;
                case "usuario": p.music.state(STATE_PLAYING,2,1300); break;
                case "permiso": UniversalAccess.revoke(); stopped = true; break;
                case "excepción":
                    p.context.sessions.denied = true;
                    p.dj.refresh();
                    stopped = true;
                    break;
                case "sesión": p.music.destroy(); stopped = true; break;
                case "local": p.dj.localPlayback(); stopped = true; break;
                case "desconexión": p.dj.unplug(); stopped = true; break;
                case "remoto": p.music.remote(); stopped = true; break;
                case "otra app":
                    MediaController other = new MediaController("com.example.other");
                    other.state(STATE_PLAYING,42,0);
                    p.context.sessions.sessions.add(other);
                    p.context.sessions.changed();
                    break;
                case "sustitución":
                    p.context.sessions.sessions.remove(p.music);
                    p.context.sessions.sessions.add(new MediaController(p.music.getPackageName()));
                    p.context.sessions.changed();
                    stopped = true;
                    break;
                default: throw new AssertionError(cause);
            }
            Handler.idle();
            check(voice.released && p.context.audio.focus == null,"interrumpir locución por " + cause);
            if (stopped) check(!p.dj.active() && p.music.callback == null,"desvincular al perder " + cause);
            voice.finish();
            voice.fail();
            Handler.advance(30000);
            check(p.music.plays == 0 && p.music.pauses == 1,"no reanudar por error tras " + cause);
        }
    }

    private static void failure() {
        try (UniversalProbe p = new UniversalProbe()) {
            p.music.queue(1,2);
            p.start();
            Handler.advance(3000);
            Robot failed = p.waitFor(1,2);
            failed.failed = true;
            failed.finish();
            Handler.until(() -> "listening".equals(p.status.optString("phase")),"fallo de precarga");
            Handler.advance(180000);
            check(Robot.all.size() == 1 && p.music.pauses == 0 && p.context.audio.requests == 0
                && "listening".equals(p.status.optString("phase")),
                "un error de síntesis anticipada no genera una cadena de reintentos");
        }
        try (UniversalProbe p = new UniversalProbe()) {
            MediaPlayer voice = p.pauseRequested();
            Handler.advance(5000);
            check(!voice.started && voice.released && p.music.plays == 0,
                "abandonar si la app ignora la pausa");
        }
        try (UniversalProbe p = new UniversalProbe()) {
            MediaPlayer voice = p.pauseRequested();
            p.context.audio.deny = true;
            p.acknowledge();
            check(!voice.started && voice.released && p.music.plays == 1,"recuperación si se deniega el foco");
        }
        try (UniversalProbe p = new UniversalProbe()) {
            MediaPlayer voice = p.pauseRequested();
            p.context.audio.mode = AudioManager.MODE_IN_CALL;
            p.acknowledge();
            check(!voice.started && voice.released && p.music.plays == 0,"no interferir con llamadas");
        }
        try (UniversalProbe p = new UniversalProbe()) {
            MediaPlayer voice = p.pauseRequested();
            MediaPlayer.failStart = true;
            p.acknowledge();
            check(!voice.started && voice.released && p.music.plays == 1,"recuperación si falla el arranque");
        }
        try (UniversalProbe p = new UniversalProbe()) {
            MediaPlayer voice = p.speaking();
            voice.fail();
            check(voice.released && p.music.plays == 1,"recuperación si falla la locución");
        }
        try (UniversalProbe p = new UniversalProbe()) {
            MediaPlayer voice = p.speaking();
            Handler.advance(30000);
            check(voice.released && p.music.plays == 1,"recuperación si el reproductor de voz se bloquea");
        }
    }

    private static void cancel() {
        try (UniversalProbe p = new UniversalProbe()) {
            p.start();
            p.play(2);
            Robot slow = p.waitFor(1,2);
            Handler.advance(16000);
            check(ElevenVoice.last.cancelled,"cancelar síntesis al pasar la entrada");
            slow.finish();
            Handler.until(() -> slow.completed,"devolver audio tardío");
            Handler.advance(2000);
            check(MediaPlayer.all.isEmpty() && p.music.pauses == 0,"no pausar por una respuesta tardía");
        }
        try (UniversalProbe p = new UniversalProbe()) {
            p.start();
            p.music.track(2);
            p.music.state(STATE_PLAYING,2,0);
            Handler.advance(200);
            p.play(3);
            Robot r = p.waitFor(1,3);
            p.validate(r);
            MediaPlayer voice = p.output(r);
            p.music.state(STATE_PLAYING,3,75000);
            Handler.idle();
            voice.resolve();
            Handler.idle();
            check(voice.released && !voice.started && p.music.pauses == 0,"descartar al avanzar en la canción");
        }
        try (UniversalProbe p = new UniversalProbe()) {
            p.start();
            p.play(2);
            Robot r = p.waitFor(1,2);
            p.validate(r);
            MediaPlayer voice = p.output(r);
            p.music.track(4);
            Handler.idle();
            voice.resolve();
            check(voice.released && p.music.pauses == 0,"descartar el decodificador de un tema saltado");
        }
    }

    private static void buffering() {
        try (UniversalProbe p = new UniversalProbe()) {
            p.music.queue(1,2);
            p.start();
            Handler.advance(3000);
            Robot ready = p.waitFor(1,2);
            p.validate(ready);
            p.music.callback.onMetadataChanged(null);
            p.music.track(2);
            p.music.state(STATE_BUFFERING,2,0);
            Handler.advance(22000);
            check(p.music.pauses == 0 && MediaPlayer.all.size() == 1,"no pausar una pista en carga");
            p.music.state(STATE_PLAYING,2,0);
            Handler.advance(1200);
            MediaPlayer voice=p.output(ready);
            voice.resolve();
            p.acknowledge();
            check(voice.isPlaying() && Robot.all.size() == 1,"conservar el adelanto durante el cambio de pista");
        }
    }

    private static void cadence(String mode,int gap) {
        try (UniversalProbe p = new UniversalProbe()) {
            p.config.put("enabled",false).put("mode",mode).put("interval",gap)
                    .put("min",gap).put("max",gap);
            MediaPlayer voice=p.speaking();
            voice.finish();
            p.music.state(STATE_PLAYING,2,1300);
            Handler.advance(1200);
            for (int i=3;i<2+gap;i++) {
                p.play(i);
                Handler.advance(3000);
                check(Robot.all.size()==1,"respetar la frecuencia en "+mode);
            }
            p.play(2+gap);
            p.waitFor(2,2+gap);
            check(Robot.all.size()==2,"turno siguiente en "+mode);
            check(!p.config.getBoolean("enabled"),"mantener apagado el DJ de la biblioteca");
        }
    }

    private static void controls() {
        try (UniversalProbe p = new UniversalProbe()) {
            p.music.actions |= ACTION_SKIP_TO_NEXT;
            p.start();
            Handler.advance(20000);
            p.dj.command("request","");
            Robot r = p.waitFor(1,1);
            p.validate(r);
            MediaPlayer voice = p.output(r);
            voice.resolve();
            p.music.state(STATE_PAUSED,1,85000);
            Handler.advance(500);
            check(voice.isPlaying(),"intervención manual fuera del comienzo");
            p.dj.command("previous","");
            check(voice.isPlaying() && p.music.previous == 0,"no enviar controles incompatibles");
            p.dj.command("next","");
            check(voice.released && p.music.next == 1 && p.music.plays == 0,"salto sin reanudar el tema saliente");
            p.music.track(2);
            p.music.state(STATE_PAUSED,2,0);
            Handler.advance(601000);
            check(!p.dj.active(),"liberar si el salto durante la locución mantiene la app en pausa");
        }
        try (UniversalProbe p = new UniversalProbe()) {
            MediaPlayer voice = p.speaking();
            p.dj.command("stop","");
            check(voice.released && !p.dj.active() && p.music.plays == 1,"desactivar devuelve la música");
        }
    }

    // Cada canción mide 240 s. El DJ dura 15 s. En la primera quedan 25 s
    // al entrar la sesión y todavía hay voz cantada hasta el segundo 230.
    private Robot upcoming(boolean privateQueue,long ending,long intro) {
        music.state(STATE_PLAYING,1,215000);
        if(!privateQueue)music.queue(1,2,3);
        UniversalCues.from=new UniversalCues.Marks(5500,ending,240000);
        UniversalCues.to=new UniversalCues.Marks(intro,232000,240000);
        start();
        Handler.advance(3000);
        Handler.until(()->!Robot.all.isEmpty(),"anticipación "+status);
        Robot r=Robot.all.get(0);
        check((privateQueue?"Se despide Tema 1":"Gemini presenta Tema 2").equals(r.text),
            "guion adecuado a los datos disponibles "+r.text);
        validate(r);
        check("ready".equals(status.optString("phase")) && !status.optString("timing").isEmpty(),
            "adelanto visible antes de la ventana "+status);
        return r;
    }

    private MediaPlayer mix(boolean privateQueue,long intro) {
        Robot r=upcoming(privateQueue,230000,intro);
        Handler.advance(11000);
        MediaPlayer voice=output(r);
        voice.resolve();
        Handler.advance(999);
        check(!voice.started && music.pauses==0 && context.audio.requests==0,
            "la voz no pisa la última frase");
        Handler.advance(1);
        check(voice.started && music.pauses==0 && context.audio.focus!=null &&
            context.audio.focus.gain==AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_MAY_DUCK &&
            "mixing".equals(status.optString("phase")) && status.optBoolean("canSkip"),
            "atenuación durante la salida instrumental "+status);
        return voice;
    }

    private static void transitions() {
        try(UniversalProbe p=new UniversalProbe()){
            p.music.actions|=ACTION_SKIP_TO_NEXT;
            p.start();
            Handler.advance(22000);
            Handler.until(()->!Robot.all.isEmpty(),"adelanto con cola oculta");
            Robot r=Robot.all.get(0);
            p.validate(r);
            check(p.music.pauses==0 && "Se despide Tema 1".equals(r.text),
                "tener lista la despedida mucho antes del último minuto");
            p.dj.command("next","");
            p.play(4);
            p.output(r).resolve();Handler.idle();
            check(p.music.pauses==1 && Robot.all.size()==1,"reutilizar la despedida en un salto sin cola");
        }
        try(UniversalProbe p=new UniversalProbe()){
            MediaPlayer voice=p.mix(false,9000);
            p.music.state(STATE_PAUSED,1,230200);
            Handler.advance(2600);
            p.music.state(STATE_PAUSED,1,230200);
            Handler.advance(1000);
            check(voice.isPlaying() && p.music.pauses==0,"respetar la pausa elegida por la otra app");
            voice.finish();
            check(p.context.audio.focus==null && p.music.plays==0,"devolver el foco sin duplicar la reanudación externa");
        }
        try(UniversalProbe p=new UniversalProbe()){
            Robot r=p.upcoming(false,-1,7000);
            Handler.advance(21000);
            MediaPlayer voice=p.output(r);
            voice.resolve();Handler.advance(1000);
            p.music.track(2);
            Handler.advance(1000);
            check(p.music.pauses==1,"pausa si la app comparte el nuevo tema sin reiniciar su reloj");
            p.acknowledge();
            check(voice.isPlaying(),"reutilizar la voz a pesar de la posición antigua");
            voice.finish();
            check(p.music.plays==1,"devolver el control a la misma pista");
        }
        for(boolean titleFirst:new boolean[]{false,true})try(UniversalProbe p=new UniversalProbe()){
            MediaPlayer voice=p.mix(false,9000);
            Handler.advance(10000);
            if(titleFirst)p.music.track(2);else p.music.state(STATE_PLAYING,2,0);
            Handler.advance(440);
            check(p.music.pauses==0,"esperar a recibir los dos avisos");
            if(titleFirst)p.music.state(STATE_PLAYING,2,440);else p.music.track(2);
            Handler.advance(4560);
            check(voice.isPlaying() && p.music.pauses==0,"voz continua sobre la introducción");
            voice.finish();
            Handler.advance(900);
            check(voice.released && p.context.audio.focus==null && p.music.plays==0
                && Robot.all.size()==1,"devolver nivel sin enviar PLAY ni duplicar voz");
        }
        try(UniversalProbe p=new UniversalProbe()){
            MediaPlayer voice=p.mix(false,2500);
            Handler.advance(10000);
            p.music.state(STATE_PLAYING,2,0);p.music.track(2);
            Handler.advance(2019);
            check(p.music.pauses==0,"dejar sonar la parte segura de la intro");
            Handler.advance(1);
            check(p.music.pauses==1 && voice.isPlaying(),"retener la entrada antes del cantante");
            p.music.state(STATE_PAUSED,2,2150);
            Handler.advance(2980);
            voice.finish();
            check(p.music.plays==1 && p.context.audio.focus==null,"reanudar tras rematar la frase");
        }
        try(UniversalProbe p=new UniversalProbe()){
            MediaPlayer voice=p.mix(true,-1);
            Handler.advance(9520);
            check(p.music.pauses==1,"cola privada, proteger la primera sílaba del próximo tema");
            p.music.state(STATE_PAUSED,1,239650);Handler.advance(5480);
            voice.finish();
            check(p.music.plays==1,"soltar la última fracción de la pista");
            p.music.state(STATE_PLAYING,1,239650);Handler.advance(350);
            p.play(2);
            check(Robot.all.size()==1 && p.music.pauses==1,"sin segunda locución tras el cambio");
        }
        for(long stop:new long[]{-1,240000})try(UniversalProbe p=new UniversalProbe()){
            Robot r=p.upcoming(true,stop,-1);
            Handler.advance(21000);
            MediaPlayer voice=p.output(r);
            voice.resolve();Handler.advance(1000);
            check(p.music.pauses==0 && !voice.started,"final vocal o desconocido, esperar al cambio");
            p.music.track(2);Handler.advance(500);
            p.music.state(STATE_PLAYING,2,500);Handler.advance(100);
            check(p.music.pauses==1 && !voice.started,"pausa al cambiar con el enlace ya listo");
            p.music.state(STATE_PAUSED,2,PLAYBACK_POSITION_UNKNOWN);Handler.advance(200);
            check(voice.isPlaying(),"la fuente no publica posición en pausa");
            voice.finish();
            check(p.music.plays==1,"no esperar al tiempo límite si la pausa está confirmada");
        }
        try(UniversalProbe p=new UniversalProbe()){
            MediaPlayer voice=p.mix(false,9000);
            Handler.advance(1100);
            p.music.state(STATE_BUFFERING,1,231100);
            Handler.advance(600);
            p.music.state(STATE_PLAYING,1,231100);
            Handler.advance(3000);
            check(voice.isPlaying(),"una recarga breve no corta el DJ");
            p.context.audio.loseFocus();
            Handler.idle();
            check(!voice.isPlaying() && p.music.plays==0,"pérdida de foco mientras habla sobre la música");
        }
        try(UniversalProbe p=new UniversalProbe()){
            p.music.actions|=ACTION_SKIP_TO_NEXT;
            Robot r=p.upcoming(false,230000,0);
            p.dj.command("next","");
            p.music.track(2);Handler.advance(510);
            p.music.state(STATE_PLAYING,2,510);Handler.advance(110);
            p.output(r).resolve();Handler.idle();
            check(p.music.pauses==1 && Robot.all.size()==1,"salto manual reutiliza la voz de destino");
        }
        try(UniversalProbe p=new UniversalProbe()){
            p.config.put("universalCuesOnline",false);
            Robot r=p.upcoming(false,230000,7500);
            check(UniversalCues.queries==0,"respetar letras sin red");
            p.music.state(STATE_PLAYING,1,32000);
            Handler.advance(35000);
            check(MediaPlayer.all.size()==1 && p.music.pauses==0,"retrasar el plazo al rebobinar");
            p.music.state(STATE_PLAYING,1,229200);
            Handler.advance(100);
            MediaPlayer voice=p.output(r);voice.resolve();
            Handler.advance(700);
            check(voice.isPlaying(),"recalcular el enlace al adelantar");
        }
    }

    public static void main(String[] args) {
        transitions();
        idle();
        noQueue();
        ahead();
        buffering();
        cadence("fixed",3);
        cadence("random",3);
        cadence("smart",2);
        for (String cause : new String[]{"foco","posición","índice","usuario","permiso","excepción","sesión","local","desconexión",
                                        "remoto","otra app","sustitución"}) interruption(cause);
        cancel();
        failure();
        controls();
        System.out.println("DJ universal y sesiones · "+checks+" comprobaciones correctas.");
    }
}
