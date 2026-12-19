package es.ivsu.ondia;

/** El análisis solo recorta silencio contiguo al final verificado del fichero. */
final class OutroFade {
    static final int FADE_MS=1100;
    private OutroFade(){}
    static int silence(short[] samples,int hz,int startMs,int duration){
        if(hz<8000 || duration<4000 || samples.length==0)return 0;
        int end=startMs+(int)(samples.length*1000L/hz);
        // Una descarga parcial no equivale a un final silencioso.
        if(Math.abs(end-duration)>180)return 0;
        int block=hz/25;
        int i=samples.length;
        while(i>=block){
            long power=0;
            int peak=0;
            for(int j=i-block;j<i;j++){
                int level=Math.abs((int)samples[j]);
                if(level>peak)peak=level;
                power+=level*level;
            }
            if(peak>250 || power>3600L*block)break;
            i-=block;
        }
        int quiet=(int)((samples.length-i)*1000L/hz);
        if(quiet<280)return 0;
        // Deja el borde próximo al último sonido aun si el contenedor redondea su duración.
        return Math.max(0,Math.min(Math.min(duration-3000,12000),duration-end+quiet-80));
    }
    static int remaining(int duration,int position,int silence,float speed){
        return Math.max(0,Math.round((duration-position-silence)/speed));
    }
    static float level(long elapsed,int length){
        float left=1-Math.max(0,Math.min(1,elapsed/(float)Math.max(1,length)));
        return left*left*left;
    }
}
