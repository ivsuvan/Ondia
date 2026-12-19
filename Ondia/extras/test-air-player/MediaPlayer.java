package android.media;

import android.content.Context;
import android.net.Uri;
import java.io.FileDescriptor;
import java.io.IOException;

/** Doble de MediaPlayer para las pistas de la radio. Cualquier uso inesperado
 * del transporte nativo fallará en lugar de simular una salida local. */
public class MediaPlayer {
    public static final int MEDIA_ERROR_UNKNOWN=1, MEDIA_ERROR_IO=-1004, SEEK_CLOSEST=3;
    public interface OnCompletionListener {void onCompletion(MediaPlayer mp);}
    public interface OnPreparedListener {void onPrepared(MediaPlayer mp);}
    public interface OnErrorListener {boolean onError(MediaPlayer mp,int what,int extra);}
    public static int opened,closed;

    public MediaPlayer(){
        // https://android.googlesource.com/platform/frameworks/base/+/refs/heads/main/media/java/android/media/MediaPlayer.java
        // MediaPlayer(Context,int) crea TimeProvider(this).
        // Su constructor lee el reloj, antes de inicializar los campos de AirPlayer.
        try{
            int position=getCurrentPosition();
            boolean playing=isPlaying();
            assert position==0&&!playing;
        }catch(IllegalStateException unprepared){
            // Es la única excepción que TimeProvider espera en esta fase.
        }
        // baseRegisterPlayer(getAudioSessionId()), una vez creada la sesión nativa.
        assert getAudioSessionId()>0;
        opened++;
    }
    public int getAudioSessionId(){return 7;}
    public void release(){closed++;}
    public void setOnPreparedListener(OnPreparedListener l){throw new AssertionError();}
    public void setOnCompletionListener(OnCompletionListener l){throw new AssertionError();}
    public void setOnErrorListener(OnErrorListener l){throw new AssertionError();}
    public void setAudioAttributes(AudioAttributes a){throw new AssertionError();}
    public void setWakeMode(Context c,int mode){throw new AssertionError();}
    public void setDataSource(Context c,Uri uri) throws IOException{throw new AssertionError();}
    public void setDataSource(MediaDataSource s){throw new AssertionError();}
    public void setDataSource(FileDescriptor fd) throws IOException{throw new AssertionError();}
    public void setDataSource(FileDescriptor fd,long start,long size) throws IOException{throw new AssertionError();}
    public void prepareAsync(){throw new AssertionError();}
    public void start(){throw new AssertionError();}
    public void pause(){throw new AssertionError();}
    public boolean isPlaying(){throw new AssertionError();}
    public int getDuration(){throw new AssertionError();}
    public int getCurrentPosition(){throw new AssertionError();}
    public void setVolume(float left,float right){throw new AssertionError();}
    public void setPlaybackParams(PlaybackParams params){throw new AssertionError();}
    public void seekTo(int ms){throw new AssertionError();}
    public void seekTo(long ms,int mode){throw new AssertionError();}
}
