package es.ivsu.ondia;

import android.media.session.PlaybackState;
import android.os.SystemClock;

/** Convierte el último evento del reproductor en plazos puntuales en tiempo real.
 * Android comunica la posición a la hora del evento, no a la hora de leerla. */
final class UniversalClock {
    static final long UNKNOWN=-1;
    private static final long MAX_TAIL=12000, INTRO_SHARE=4500;
    private long anchor=-1,position=-1;
    private float speed;

    boolean update(PlaybackState s){
        long time=SystemClock.elapsedRealtime();
        long old=position();
        float oldSpeed=speed;
        position=s==null?-1:s.getPosition();
        speed=s!=null && s.getState()==PlaybackState.STATE_PLAYING?s.getPlaybackSpeed():0;
        if(!Float.isFinite(speed) || speed<0 || speed>8)speed=0;
        long stamp=s==null?0:s.getLastPositionUpdateTime();
        anchor=stamp>0 && stamp<=time?stamp:time;
        long value=position();
        return speed!=oldSpeed || (old<0)!=(value<0) || Math.abs(value-old)>450;
    }

    long position(){
        if(position<0)return UNKNOWN;
        return position+(long)(Math.max(0,SystemClock.elapsedRealtime()-anchor)*speed);
    }
    boolean reliable(){return position>=0 && speed>0;}
    // Si hay una búsqueda hacia delante un plazo vencido queda en cero.
    long until(long point){
        if(!reliable() || point<0)return UNKNOWN;
        return Math.max(0,(long)Math.ceil((point-position())/(double)speed));
    }
    // Se reparte la frase entre los últimos compases y una parte de la
    // introducción. Si la entrada es desconocida se intenta terminar antes
    // del cambio. Las marcas ya incluyen el margen del vocalista.
    long entry(long duration,long last,long first,int voiceMs){
        if(!reliable() || duration<=0 || last<0 || last>=duration || voiceMs<=0)return UNKNOWN;
        long intro=first>0?Math.min(INTRO_SHARE,(long)(first/speed)):0;
        long desired=Math.min(MAX_TAIL,Math.max(1400,voiceMs+550L-intro));
        long point=Math.max(last,duration-Math.round(desired*speed));
        return duration-point>=Math.round(750*speed)?point:UNKNOWN;
    }
}
