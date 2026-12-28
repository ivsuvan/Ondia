package es.ivsu.ondia;

import android.content.Context;
import android.content.res.AssetFileDescriptor;
import android.media.AudioAttributes;
import android.media.MediaDataSource;
import android.media.MediaPlayer;
import android.net.Uri;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import org.json.JSONObject;

/** Reproductor de primer plano exclusivo de Wrapped. No tiene cola, DJ ni contador de escuchas. */
final class StoryAudio {
    interface Host {
        MediaDataSource stream(JSONObject song) throws IOException;
        float volume(JSONObject song);
        boolean audible();
        void result(String request,String status,String id);
    }
    private final Context app;
    private final AudioAttributes attrs;
    private final Host host;
    private final Handler ui=new Handler(Looper.getMainLooper());
    private final ExecutorService opening=Executors.newFixedThreadPool(2);
    private final List<JSONObject> options=new ArrayList<>();
    private String request;
    private Clip clip;
    private int elapsed,duration,part;
    private long deadline;
    private final Runnable timeout=this::next;

    StoryAudio(Context app,AudioAttributes attrs,Host host){
        this.app=app.getApplicationContext();this.attrs=attrs;this.host=host;
    }
    void play(String key,List<JSONObject> picks,int story,int offset,int ms){
        stop();
        request=key;options.addAll(picks);
        part=story;duration=Math.max(1000,Math.min(8000,ms));
        elapsed=Math.min(duration-1,Math.max(0,offset));
        deadline=SystemClock.uptimeMillis()+4200;
        next();
    }
    private void next(){
        discard();
        long left=deadline-SystemClock.uptimeMillis();
        if(options.isEmpty()||left<100){
            host.result(request,"missing","");return;
        }
        clip=new Clip(options.remove(0));
        ui.postDelayed(timeout,options.isEmpty()?left:Math.min(left,2650));
        clip.open();
    }
    private void discard(){
        ui.removeCallbacks(timeout);
        Clip old=clip;clip=null;
        if(old!=null)old.release();
    }
    void stop(){
        discard();options.clear();request=null;
    }
    void release(){stop();opening.shutdownNow();}

    // Un mismo tema puede representar varias tarjetas. Variar el punto de entrada
    // incluso si solo hay una canción y reservar el último segundo para el cierre.
    static int startAt(int length,int story,int duration,int elapsed){
        if(length<=0)return 0;
        if(length<=duration)return elapsed%length;
        int room=Math.max(0,length-duration-1000);
        int[] percent={19,36,51,63,76};
        int start=(int)(Math.min(240000,room)*(long)percent[Math.max(0,Math.min(4,story))]/100);
        return start+elapsed;
    }

    private final class Clip {
        final JSONObject song;
        MediaPlayer player;
        MediaDataSource source;
        Future<?> pending;
        long began;
        boolean playing;
        float volume;
        final Runnable fade=this::fade;
        Clip(JSONObject track){song=track;}

        void open(){
            String src=song.optString("src"),id=song.optString("id"),uri=song.optString("uri");
            try{
                if("demo".equals(src)||"local".equals(src)){
                    pending=opening.submit(()->{
                        try{
                            AssetFileDescriptor fd="demo".equals(src)?
                                app.getAssets().openFd("demo/"+id.substring(1)+".mp3"):
                                app.getContentResolver().openAssetFileDescriptor(Uri.parse(uri),"r");
                            if(fd==null)throw new IOException();
                            if(!ui.post(()->prepare(fd)))fd.close();
                        }catch(Exception e){ui.post(this::failed);}
                    });
                }else{
                    // Resolver la cuenta en el servicio. Solo el trabajador lee de la red.
                    final MediaDataSource data=source=host.stream(song);
                    pending=opening.submit(()->{
                        try{data.getSize();ui.post(()->prepare(null));}
                        catch(Exception e){ui.post(this::failed);}
                    });
                }
            }catch(Exception e){failed();}
        }
        void prepare(AssetFileDescriptor descriptor){
            try(AssetFileDescriptor fd=descriptor){
                if(clip!=this)return;
                MediaPlayer mp=player=new MediaPlayer();
                mp.setAudioAttributes(attrs);
                mp.setOnErrorListener((m,what,extra)->{failed();return true;});
                mp.setOnCompletionListener(m->{if(clip==this)discard();});
                mp.setOnPreparedListener(m->seek());
                if(fd==null)mp.setDataSource(source);
                else if(fd.getDeclaredLength()<0)mp.setDataSource(fd.getFileDescriptor());
                else mp.setDataSource(fd.getFileDescriptor(),fd.getStartOffset(),fd.getDeclaredLength());
                mp.prepareAsync();
            }catch(Exception unavailable){failed();}
        }
        void seek(){
            if(clip!=this)return;
            try{
                int length=player.getDuration();
                if(length<=0)length=song.optInt("duration");
                if(length>0&&length<duration)player.setLooping(true);
                int start=startAt(length,part,duration,elapsed);
                if(start==0){begin();return;}
                player.setOnSeekCompleteListener(m->begin());
                player.seekTo((long)start,MediaPlayer.SEEK_CLOSEST_SYNC);
            }catch(RuntimeException e){failed();}
        }
        void begin(){
            if(clip!=this||playing)return;
            if(!host.audible()){discard();host.result(request,"interrupted","");return;}
            try{
                ui.removeCallbacks(timeout);
                player.setOnSeekCompleteListener(null);
                volume=host.volume(song);
                player.setVolume(0,0);
                player.start();
                began=SystemClock.uptimeMillis();playing=true;
                host.result(request,"playing",song.optString("id"));
                fade();
            }catch(RuntimeException e){failed();}
        }
        void fade(){
            if(clip!=this)return;
            int age=(int)(SystemClock.uptimeMillis()-began),left=duration-elapsed-age;
            if(left<=0){discard();return;}
            float level=volume*Math.min(1f,Math.min(age/260f,left/420f));
            try{player.setVolume(level,level);}
            catch(RuntimeException e){failed();return;}
            ui.postDelayed(fade,age<260||left<=420?20:Math.min(300,left-420));
        }
        void failed(){
            if(clip!=this)return;
            if(!playing){next();return;}
            discard();host.result(request,"missing","");
        }
        void release(){
            ui.removeCallbacks(fade);
            if(pending!=null)pending.cancel(true);
            NextTrack.closeStream(source);
            if(player!=null)try{player.release();}catch(RuntimeException ignored){}
        }
    }
}
