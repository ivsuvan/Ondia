package es.ivsu.ondia;

import android.content.Context;
import android.media.AudioAttributes;
import android.media.MediaCodec;
import android.media.MediaDataSource;
import android.media.MediaExtractor;
import android.media.MediaPlayer;
import android.net.Uri;
import android.os.Handler;
import android.os.Looper;
import android.os.ParcelFileDescriptor;

import java.io.ByteArrayOutputStream;
import java.io.FileDescriptor;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.util.concurrent.atomic.AtomicReference;

public final class TestAirPlayer {
    private static final Context context=new Context();

    private static MediaDataSource stream(char kind){
        return new MediaDataSource(){
            public long getSize(){return -1;}
            public int readAt(long pos,byte[] buf,int off,int n){
                if(pos!=0||kind=='!')return -1;
                buf[off]=(byte)kind;
                return 1;
            }
            public void close(){}
        };
    }

    private static final class Track implements AutoCloseable {
        final AirPlayer p;
        int prepared,done,errors;
        Track(AirMixer mixer) {
            p=new AirPlayer(mixer);
            p.setAudioAttributes(new AudioAttributes());
            p.setWakeMode(context,1);
            p.setOnPreparedListener(mp->{check(mp);prepared++;});
            p.setOnCompletionListener(mp->{check(mp);done++;});
            p.setOnErrorListener((mp,what,extra)->{check(mp);errors++;return true;});
        }
        void check(MediaPlayer mp){
            assert Looper.myLooper()==Looper.getMainLooper();
            assert mp==p;
        }
        void prepare(){
            p.prepareAsync();
            Handler.until(()->prepared+errors>0,"preparación");
        }
        void start(){
            prepare();
            assert prepared==1&&errors==0&&done==0;
            assert p.getDuration()==1000&&p.getCurrentPosition()==0&&!p.isPlaying();
            p.start();
            assert p.isPlaying();
        }
        @Override public void close(){p.release();}
    }

    private static AirMixer mixer(){
        return new AirMixer(()->{throw new AssertionError("Fallo en el mezclador");});
    }
    private static void released(){
        Handler.until(()->MediaExtractor.active.get()==0&&MediaCodec.active.get()==0,"liberar recursos");
        assert MediaPlayer.opened==MediaPlayer.closed;
        assert ParcelFileDescriptor.copies.isEmpty();
    }
    private static void durationAndSeek() throws IOException {
        for(char kind:new char[]{'M','N','P','L','A'}){
            try(AirMixer mixer=mixer();Track t=new Track(mixer)){
                AirPlayer p=t.p;
                if(kind=='L')p.setDataSource(context,Uri.parse("content://media/external/audio/media/9"));
                else if(kind=='A')p.setDataSource(new FileDescriptor(),420,1280);
                else p.setDataSource(stream(kind));
                t.start();
                float[] samples=new float[882*2];
                p.mix(samples,882);
                for(int i=0;i<samples.length;i+=2){
                    assert samples[i]==.25f&&samples[i+1]==-.25f;
                }
                assert p.getCurrentPosition()==20;
                p.pause();
                p.mix(samples,882);
                assert !p.isPlaying()&&p.getCurrentPosition()==20&&samples[0]==.25f;
                MediaExtractor.lastSeek=-1;
                p.seekTo(680);
                assert p.getCurrentPosition()==680;
                p.start();
                Handler.until(()->{
                    float[] after=new float[882*2];
                    p.mix(after,882);
                    if(p.getCurrentPosition()==680)return false;
                    assert after[0]==.5f&&after[1]==-.5f;
                    return true;
                },"primer bloque después del salto");
                assert MediaExtractor.lastSeek>=0&&MediaExtractor.lastSeek<=680000;
                assert p.getCurrentPosition()==700;
                Handler.until(()->{
                    p.mix(samples,882);
                    return t.done>0||t.errors>0;
                },"fin de pista");
                assert !p.isPlaying()&&p.getCurrentPosition()==1000;
                assert t.prepared==1&&t.done==1&&t.errors==0;
            }
            released();
        }
        assert MediaExtractor.uriOpens==1&&MediaExtractor.assetOpens==1;
        System.out.println("OK · MP3 simulado, marca negativa, formato parcial, URI y descriptor con desplazamiento");
    }
    private static void mixed() throws Exception {
        try(AirMixer mixer=mixer();Track song=new Track(mixer);Track voice=new Track(mixer)){
            song.p.setDataSource(stream('M'));
            voice.p.setDataSource(stream('R'));
            song.start();
            voice.start();
            assert new SessionGain().set(song.p,0,.5f);
            assert new SessionGain().set(voice.p,0,1f);
            mixer.running(true);
            ByteArrayOutputStream dst=new ByteArrayOutputStream();
            AtomicReference<IOException> failure=new AtomicReference<>();
            Thread receiver=new Thread(()->{
                try{mixer.write(dst);}catch(IOException e){failure.set(e);}
            });
            receiver.start();
            Handler.until(()->dst.size()>=1152*8||failure.get()!=null,"música y voz");
            mixer.close();
            receiver.join(2000);
            assert !receiver.isAlive()&&failure.get()==null;
            ByteBuffer block=ByteBuffer.wrap(dst.toByteArray());
            for(int i=0;i<1152;i++){
                assert block.getFloat()==.25f;  // +1/4 * 1/2 y 1/8
                assert block.getFloat()==0;     // -1/4 * 1/2 y 1/8
            }
            assert song.p.getCurrentPosition()>0&&voice.p.getCurrentPosition()>0;
            assert song.errors+voice.errors==0;
        }
        released();
        System.out.println("OK · el primer bloque de la radio contiene música estéreo y voz mono remuestreada");
    }
    private static void invalid(){
        for(char kind:new char[]{'!','X','Z','E','F'}){
            try(AirMixer mixer=mixer();Track t=new Track(mixer)){
                t.p.setDataSource(stream(kind));
                t.prepare();
                assert t.prepared==0&&t.errors==1&&t.done==0&&!t.p.isPlaying();
            }
            released();
        }
        try(AirMixer mixer=mixer();Track t=new Track(mixer)){
            t.p.setDataSource(stream('M'));
            t.p.prepareAsync();
            t.p.release();
            released();
            Handler.idle();
            assert t.errors+t.done+t.prepared==0;
        }
        released();
        System.out.println("OK · entrada vacía, sin pista, sin muestras, protegida, códec fallido y cancelación");
    }
    public static void main(String[] args) throws Exception {
        try(AirMixer mixer=mixer();Track t=new Track(mixer)){
            assert !t.p.isPlaying()&&t.p.getCurrentPosition()==0;
        }
        released();
        System.out.println("OK · lectura del reloj y de la sesión durante el constructor de MediaPlayer");
        durationAndSeek();
        mixed();
        invalid();
    }
}
