package es.ivsu.ondia;

import android.content.Context;
import android.content.res.AssetFileDescriptor;
import android.media.*;
import android.net.Uri;
import android.os.Process;
import android.os.SystemClock;
import java.util.concurrent.*;
import java.util.function.BooleanSupplier;
import org.json.JSONObject;

/** Carga una ventana de muestras alrededor de la aguja mientras se ve Surco.
 * La vía auxiliar solo reproduce mientras se toca. El transporte normal
 * continúa a cargo del MediaPlayer y su única sesión multimedia. */
final class VinylAudio {
    private final ExecutorService decode=Executors.newSingleThreadExecutor();
    private final ExecutorService sound=Executors.newSingleThreadExecutor();
    private volatile int version;
    private volatile VinylPcm clip;
    private volatile Touch touch;
    private JSONObject track;
    private int center;
    private long requestAt;

    private static final class Touch {
        final int start;
        volatile double position;
        final float level;
        Touch(int start,float level){this.start=start;position=start;this.level=level;}
    }
    synchronized void clear(){
        stop();
        version++;
        track=null;clip=null;
    }
    void close(){
        clear();
        decode.shutdownNow();sound.shutdownNow();
    }
    void prepare(Context ctx,JSONObject song,int ms,MediaDataSource stream,StreamCache cache,
                 SubsonicClient server,String address,String token,boolean direct){
        if(song==null)return;
        if(song!=track)clear();
        long now=SystemClock.elapsedRealtime();
        if(track==song && Math.abs(ms-center)<(direct?1700:6400) &&
                (clip!=null||now-requestAt<(direct?900:4800)))return;
        int v=++version;
        center=ms;track=song;requestAt=now;
        decode.execute(()->{
            if(v!=version)return;
            priority(Process.THREAD_PRIORITY_BACKGROUND);
            BooleanSupplier cancelled=()->v!=version;
            MediaExtractor extractor=new MediaExtractor();
            MediaDataSource input=null;
            try{
                String src=song.optString("src");
                if("local".equals(src)||"demo".equals(src)){
                    try(AssetFileDescriptor fd="demo".equals(src)?
                        ctx.getAssets().openFd("demo/"+song.getString("id").substring(1)+".mp3"):
                        ctx.getContentResolver().openAssetFileDescriptor(Uri.parse(song.getString("uri")),"r")){
                        if(fd==null)return;
                        if(fd.getDeclaredLength()<0)extractor.setDataSource(fd.getFileDescriptor());
                        else extractor.setDataSource(fd.getFileDescriptor(),fd.getStartOffset(),fd.getDeclaredLength());
                    }
                }else{
                    input=cache.cached(song,server,address,token);
                    if(input==null && stream instanceof VinylTap)input=((VinylTap)stream).snapshot();
                    if(input==null)return;
                    extractor.setDataSource(input);
                }
                VinylPcm decoded=VinylPcm.decode(extractor,ms,cancelled);
                synchronized(this){if(v==version)clip=decoded;}
            }catch(Exception unavailable){
                // La aguja puede seguir frenando y desplazándose si el contenedor
                // aún no permite extraer muestras a ambos lados del punto actual.
            }finally{
                try{extractor.release();}catch(Exception ignored){}
                if(input!=null)try{input.close();}catch(Exception ignored){}
            }
        });
    }
    void hold(int start,float level,AudioAttributes attrs){
        Touch hand=touch=new Touch(start,level);
        sound.execute(()->play(hand,attrs));
    }
    void move(int ms){if(touch!=null)touch.position=ms;}
    void stop(){touch=null;}

    private static void priority(int value){
        try{Process.setThreadPriority(value);}catch(RuntimeException ignored){}
    }
    private void play(Touch hand,AudioAttributes attrs){
        if(hand!=touch)return;
        priority(Process.THREAD_PRIORITY_AUDIO);
        AudioTrack out=null;
        try{
            final int hz=48000, channel=AudioFormat.CHANNEL_OUT_MONO,format=AudioFormat.ENCODING_PCM_16BIT;
            int min=AudioTrack.getMinBufferSize(hz,channel,format);
            if(min<0)return;
            out=new AudioTrack.Builder().setAudioAttributes(attrs)
                .setAudioFormat(new AudioFormat.Builder().setSampleRate(hz).setChannelMask(channel).setEncoding(format).build())
                .setPerformanceMode(AudioTrack.PERFORMANCE_MODE_LOW_LATENCY)
                .setTransferMode(AudioTrack.MODE_STREAM).setBufferSizeInBytes(Math.max(1920,min)).build();
            if(hand!=touch)return;
            out.setBufferSizeInFrames(960);
            out.play();
            short[] block=new short[240];
            VinylMotor motor=new VinylMotor(hand.start);
            while(hand==touch&&!Thread.currentThread().isInterrupted()){
                motor.render(clip,block,hz,hand.position,hand.level);
                int offset=0;
                while(offset<block.length&&hand==touch){
                    int n=out.write(block,offset,block.length-offset,AudioTrack.WRITE_BLOCKING);
                    if(n<=0)return;
                    offset+=n;
                }
            }
        }catch(RuntimeException unsupported){
            // El dispositivo puede rechazar una segunda vía de audio.
        }finally{
            if(out!=null){
                try{out.pause();out.flush();}catch(RuntimeException ignored){}
                try{out.release();}catch(RuntimeException ignored){}
            }
            priority(Process.THREAD_PRIORITY_DEFAULT);
        }
    }
}
