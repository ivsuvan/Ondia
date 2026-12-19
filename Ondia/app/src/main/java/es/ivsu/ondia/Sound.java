package es.ivsu.ondia;

import android.media.MediaPlayer;
import android.media.PlaybackParams;
import android.media.audiofx.Equalizer;

/** Los tratamientos se limitan a la sesión de música, nunca a la voz, el
 * fondo del DJ ni al resto de aplicaciones. */
final class Sound {
    private Equalizer equalizer;
    private AmpEqualizer graphic;
    private String curve="flat";
    private float actual=1;
    float speed(){return actual;}
    boolean setSpeed(MediaPlayer player,int percent){
        // Solo mientras ya reproduce. setPlaybackParams en pausa iniciaría el tema.
        return tempo(player,Math.max(80,Math.min(percent,125))/100f,false);
    }
    /** La sincronización admite decimales de BPM. Se conserva la afinación y
     * se respeta la velocidad del usuario, incluso en los extremos del control. */
    boolean tempo(MediaPlayer player,float value){
        return tempo(player,value,true);
    }
    private boolean tempo(MediaPlayer player,float value,boolean precise){
        if(!Float.isFinite(value)||value<.70f||value>1.41f)return false;
        if(value==actual)return true;
        try{
            PlaybackParams params=new PlaybackParams().allowDefaults().setPitch(1f).setSpeed(value);
            if(precise)params.setAudioFallbackMode(PlaybackParams.AUDIO_FALLBACK_MODE_FAIL);
            player.setPlaybackParams(params);
            actual=value;return true;
        }catch(RuntimeException refused){return false;}
    }
    boolean tone(MediaPlayer player,String target,AmpSettings amp){
        if(player instanceof AirPlayer){
            ((AirPlayer)player).equalize(target,amp);
            return true;
        }
        if(amp.on){
            if(graphic==null){disableEQ();graphic=new AmpEqualizer();}
            try{return graphic.apply(player.getAudioSessionId(),amp);}
            catch(RuntimeException unavailable){disableEQ();return false;}
        }
        if(graphic!=null)disableEQ();
        if(target.equals(curve))return true;
        disableEQ();
        if("flat".equals(target))return true;
        try{
            int id=player.getAudioSessionId();if(id<=0)return false;
            Equalizer eq=equalizer=new Equalizer(0,id);
            short[] range=eq.getBandLevelRange();
            short count=eq.getNumberOfBands();
            for(short i=0;i<count;i++){
                int hz=eq.getCenterFreq(i)/1000;
                eq.setBandLevel(i,(short)Math.min(range[1],Math.max(range[0],gain(target,hz))));
            }
            if(count>0 && eq.setEnabled(true)==0){curve=target;return true;}
        }catch(RuntimeException device){}
        disableEQ();return false;
    }
    static int gain(String preset,int hz){
        // Centésimas de decibelio. Usamos sustracción para reservar margen de pico.
        switch(preset){
            case "warm":return hz<150?0:hz<500?-110:hz<4000?-300:-420;
            case "bass":return hz<130?0:hz<350?-240:-480;
            case "clear":return hz<300?-400:hz<850?-170:hz<4200?0:-220;
            case "bright":return hz<500?-350:hz<3500?-200:0;
            case "rock":return hz<160?-40:hz<600?-230:hz<2000?-310:hz<6000?0:-90;
            default:return 0;
        }
    }
    private void disableEQ(){
        if(graphic!=null){graphic.release();graphic=null;}
        if(equalizer!=null)try{equalizer.release();}catch(Exception ignored){}
        equalizer=null;curve="flat";
    }
    void reset(){disableEQ();actual=1f;}
}
