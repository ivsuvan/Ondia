package es.ivsu.ondia;

import android.media.MediaPlayer;
import android.media.audiofx.LoudnessEnhancer;

/** Una instancia por reproductor. El efecto de Android aplica la ganancia
 * positiva en milibelios y comprime picos. Las bajadas y los fundidos usan la
 * atenuación de MediaPlayer, que por sí sola no permite superar 0 dB. */
final class SessionGain {
    interface Software {}
    private LoudnessEnhancer amp;
    private int applied;
    private boolean unsupported;

    boolean set(MediaPlayer player,float dB,float envelope){
        return set(player,dB,envelope,1f,1f);
    }

    boolean set(MediaPlayer player,float dB,float envelope,float left,float right){
        if(player instanceof Software){
            float scale=Math.max(0,Math.min(1,envelope))*RadioMix.linear(dB);
            try{player.setVolume(scale*left,scale*right);return true;}
            catch(RuntimeException gone){return false;}
        }
        int next=RadioMix.boost(dB);
        if(next!=applied && !unsupported){
            if(next==0)reset();
            else try{
                if(amp==null){
                    int id=player.getAudioSessionId();
                    if(id<=0)throw new IllegalStateException();
                    amp=new LoudnessEnhancer(id);
                }
                amp.setTargetGain(next);
                if(applied==0 && amp.setEnabled(true)!=0)throw new IllegalStateException();
                applied=next;
            }catch(RuntimeException refused){
                reset();unsupported=true;
            }
        }
        float scale=RadioMix.attenuation(dB,envelope);
        try{player.setVolume(scale*left,scale*right);}catch(RuntimeException gone){return false;}
        return next==0 || !unsupported;
    }

    void reset(){
        if(amp!=null)try{amp.release();}catch(RuntimeException ignored){}
        amp=null;applied=0;unsupported=false;
    }
}
