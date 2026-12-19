package es.ivsu.ondia;

import android.content.Context;
import android.content.res.AssetFileDescriptor;
import android.media.AudioAttributes;
import android.media.MediaDataSource;
import android.media.MediaPlayer;
import android.net.Uri;
import android.os.Handler;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import org.json.JSONObject;

/**
 * Un reproductor de reserva. Solo precarga la red si el servicio aporta una
 * fuente, con la mezcla activada. El servicio siempre decide cuándo arrancar.
 */
final class NextTrack {
    private final Context app;
    private final Handler ui;
    private final AudioAttributes attrs;
    private final ExecutorService opening=Executors.newSingleThreadExecutor();
    private JSONObject target;
    java.util.function.Supplier<MediaPlayer> players=MediaPlayer::new;
    private MediaPlayer reserve;
    private Callable<MediaDataSource> pending;
    private MediaDataSource stream;
    private boolean ready;
    private int generation;
    private final Runnable load=this::open;

    NextTrack(Context context,Handler handler,AudioAttributes attributes){
        // Los descriptores entregados al hilo principal deben cerrarse incluso
        // si el servicio retira sus propios callbacks al finalizar.
        app=context.getApplicationContext();ui=new Handler(handler.getLooper());attrs=attributes;
    }

    void queue(JSONObject song,Callable<MediaDataSource> source){
        if(target==song)return;
        clear();
        if(song==null || source==null && !("local".equals(song.optString("src")) || "demo".equals(song.optString("src"))))return;
        target=song;pending=source;
        // No abrir un archivo por cada pulsación si se encadenan varios saltos.
        ui.postDelayed(load,550);
    }

    private void open(){
        int ticket=generation;
        JSONObject song=target;
        if(song==null)return;
        if(pending!=null){
            // Construir la fuente no ejecuta red. La primera consulta de tamaño
            // puede leer del servidor y se hace siempre en el hilo de apertura.
            try{
                final MediaDataSource data=stream=pending.call();
                pending=null;
                opening.execute(()->{
                    try{data.getSize();ui.post(()->primeStream(ticket,data));}
                    catch(Exception unavailable){ui.post(()->{if(ticket==generation)clear();});}
                });
            }catch(Exception unavailable){clear();}
            return;
        }
        final boolean demo="demo".equals(song.optString("src"));
        final String id=song.optString("id"),uri=song.optString("uri");
        opening.execute(()->{
            try{
                AssetFileDescriptor fd=demo?app.getAssets().openFd("demo/"+id.substring(1)+".mp3"):
                        app.getContentResolver().openAssetFileDescriptor(Uri.parse(uri),"r");
                if(fd==null)return;
                if(!ui.post(()->prime(ticket,fd)))fd.close();
            }catch(Exception ignored){} // La apertura normal sigue disponible.
        });
    }

    private MediaPlayer create(){
        MediaPlayer p=reserve=players.get();
        p.setAudioAttributes(attrs);
        p.setOnPreparedListener(mp->{if(mp==reserve)ready=true;});
        p.setOnErrorListener((mp,what,extra)->{if(mp==reserve)clear();return true;});
        return p;
    }

    private void primeStream(int ticket,MediaDataSource data){
        if(ticket!=generation || data!=stream)return;
        try{
            MediaPlayer p=create();
            p.setDataSource(data);
            p.prepareAsync();
        }catch(Exception unavailable){clear();}
    }

    private void prime(int ticket,AssetFileDescriptor source){
        try(AssetFileDescriptor fd=source){
            if(ticket!=generation)return;
            MediaPlayer p=create();
            if(fd.getDeclaredLength()<0)p.setDataSource(fd.getFileDescriptor());
            else p.setDataSource(fd.getFileDescriptor(),fd.getStartOffset(),fd.getDeclaredLength());
            p.prepareAsync();
        }catch(Exception ignored){if(ticket==generation)clear();}
    }

    /** Se traspasan juntos el reproductor y su fuente, que sigue viva durante la mezcla. */
    static final class Deck {
        final MediaPlayer player;
        final MediaDataSource stream;
        Deck(MediaPlayer player,MediaDataSource stream){this.player=player;this.stream=stream;}
        void release(){
            closeStream(stream);
            try{player.release();}catch(RuntimeException ignored){}
        }
    }
    boolean ready(JSONObject song){return ready && target==song && reserve!=null;}
    int duration(JSONObject song){return ready(song)?reserve.getDuration():0;}
    Deck take(JSONObject song){
        Deck result=null;
        if(ready(song)){
            result=new Deck(reserve,stream);reserve=null;stream=null;
        }
        clear();
        return result;
    }

    static void closeStream(MediaDataSource data){
        if(data!=null)try{data.close();}catch(Exception ignored){}
    }
    void clear(){
        generation++;ui.removeCallbacks(load);
        MediaPlayer old=reserve;
        closeStream(stream);stream=null;pending=null;
        reserve=null;ready=false;target=null;
        if(old!=null)try{old.release();}catch(RuntimeException ignored){}
    }

    void close(){clear();opening.shutdownNow();}
}
