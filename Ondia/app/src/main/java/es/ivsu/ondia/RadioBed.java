package es.ivsu.ondia;

import android.content.Context;
import android.content.res.AssetFileDescriptor;
import android.media.AudioAttributes;
import android.media.MediaPlayer;
import android.os.Handler;
import android.os.HandlerThread;
import java.util.Locale;
import java.util.Objects;
import java.util.Random;

/** Fondo del micro. La reserva nunca suena hasta que el DJ da paso a la voz.
 * El servicio llama desde el hilo principal. Cada motor usa su propio Looper
 * para los archivos, los reproductores, sus callbacks y las rampas de volumen. */
final class RadioBed {
    private final Context app;
    private Motor motor;
    java.util.function.Supplier<MediaPlayer> players=MediaPlayer::new;
    RadioBed(Context c,Handler ignored){app=c.getApplicationContext();}

    private Motor engine(){
        if(motor==null)motor=new Motor(app,players);
        return motor;
    }

    void warm(String label,String style,AudioAttributes attrs,float volume){
        if(volume<=0){discard();return;}
        Motor m=engine();
        m.work.post(()->m.prepare(label,style,attrs));
    }

    void start(String label,String style,AudioAttributes attrs,float volume){
        if(volume<=0){stop();discard();return;}
        Motor m=engine();
        final int request=++m.sequence;
        m.work.post(()->{
            if(request!=m.sequence)return;
            m.stop();
            m.prepare(label,style,attrs);
            if(m.reserve==null || request!=m.sequence)return;
            m.current=m.reserve;m.reserve=null;
            m.active=request;m.target=volume;
            if(m.current.ready)m.begin();
        });
    }

    void fade(float to,int steps){
        Motor m=motor;
        if(m!=null)m.work.post(()->m.fade(to,steps));
    }

    /** Detener la voz anterior al cambiar de pista conserva la siguiente reserva. */
    void stop(){
        Motor m=motor;
        if(m!=null){m.sequence++;m.work.post(m::stop);}
    }

    void discard(){
        Motor m=motor;
        if(m!=null)m.work.post(m::discard);
    }

    void release(){
        Motor m=motor;motor=null;
        if(m==null)return;
        m.sequence++;
        m.work.postAtFrontOfQueue(()->{
            m.stop();m.discard();m.work.getLooper().quit();
        });
    }

    private static final class Motor {
        private final Context app;
        private final Handler work;
        private final Random rng=new Random();
        private final String[] names={"groove","night","rock"};
        private volatile int sequence;
        private int active,last=-1,ramp;
        private float level,target;
        private Track current,reserve;
        private final java.util.function.Supplier<MediaPlayer> players;
        Motor(Context c,java.util.function.Supplier<MediaPlayer> factory){
            players=factory;
            app=c;
            HandlerThread thread=new HandlerThread("Ondia · Fondo");
            thread.start();
            work=new Handler(thread.getLooper());
        }

        private int select(String label,String style){
            String s=label==null?"":label.toLowerCase(Locale.ROOT);
            if(s.contains("metal")||s.contains("rock")||s.contains("punk"))return 2;
            if("Nocturno".equals(style)||s.contains("clásica")||s.contains("jazz"))return 1;
            return last==-1?rng.nextInt(names.length):(last+1+rng.nextInt(names.length-1))%names.length;
        }

        private void prepare(String label,String style,AudioAttributes attrs){
            if(reserve!=null && Objects.equals(label,reserve.label) && Objects.equals(style,reserve.style)
                    && Objects.equals(attrs,reserve.attrs))return;
            discard();
            int n=select(label,style);
            try(AssetFileDescriptor fd=app.getAssets().openFd("booth/"+names[n]+".mp3")){
                Track t=reserve=new Track(label,style,attrs,n,players.get());
                MediaPlayer p=t.player;
                p.setAudioAttributes(attrs);
                p.setDataSource(fd.getFileDescriptor(),fd.getStartOffset(),fd.getLength());
                p.setOnPreparedListener(mp->{
                    t.ready=true;
                    if(current==t)begin();
                });
                p.setOnErrorListener((mp,a,b)->{
                    if(t==current)stop();
                    if(t==reserve)discard();
                    return true;
                });
                p.setOnCompletionListener(mp->{if(current==t)stop();});
                p.prepareAsync();
            }catch(Exception e){discard();}
        }

        private void begin(){
            if(active!=sequence || target<=0 || current.started)return;
            try{
                current.player.setVolume(0f,0f);
                current.player.start();current.started=true;last=current.index;
                fade(target,10);
            }catch(RuntimeException bad){stop();}
        }

        private void fade(float to,int steps){
            target=to;
            if(current==null || !current.started)return;
            final float from=level;
            final int version=++ramp,count=Math.max(1,steps);
            work.post(new Runnable(){int i=0;
                public void run(){
                    if(ramp!=version || active!=sequence || current==null)return;
                    level=from+(to-from)*(++i)/count;
                    try{current.player.setVolume(level,level);}catch(RuntimeException e){stop();return;}
                    if(i<count)work.postDelayed(this,18);
                }
            });
        }

        private void stop(){
            ramp++;level=0;target=0;
            Track t=current;current=null;
            if(t!=null)t.release();
        }

        private void discard(){
            Track t=reserve;reserve=null;
            if(t!=null)t.release();
        }
    }

    private static final class Track {
        final MediaPlayer player;
        final String label,style;
        final AudioAttributes attrs;
        final int index;
        boolean ready,started;
        Track(String label,String style,AudioAttributes attrs,int index,MediaPlayer player){
            this.player=player;
            this.label=label;this.style=style;this.attrs=attrs;this.index=index;
        }
        void release(){try{player.release();}catch(RuntimeException ignored){}}
    }
}
