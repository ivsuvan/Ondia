package es.ivsu.ondia;

import java.util.Arrays;

/**
 * Nivel constante por canción, sin intervenir en la dinámica interna de la mezcla.
 * Es una estimación de RMS por ventanas, no una medición de LUFS ni de pico real.
 * Se mide en los canales originales antes de convertir la introducción a mono.
 */
final class TrackLevels {
    static final int CUE_RATE=16000, INTRO_SECONDS=30, BODY_SECONDS=9;
    private static final double ABS_GATE=1e-6; // -60 dBFS en potencia
    private static final double TARGET=-18;
    private TrackLevels(){}

    static final class Window {
        private final int seconds;
        private final double[] power;
        private final float[] mono;
        private double sum,peak;
        private int rate,frames,blockFrames,blocks,written,phase;
        // Antialias para el remuestreo de la intro. Butterworth de segundo orden,
        // seguido de integración fraccional del área de cada muestra.
        private double b0,a1,a2,z1,z2,area;
        Window(boolean intro){
            seconds=intro?INTRO_SECONDS:BODY_SECONDS;
            power=new double[seconds*5/2+1];
            mono=intro?new float[CUE_RATE*seconds]:null;
        }
        boolean format(int hz){
            if(rate==hz)return true;
            if(frames!=0 || hz<8000 || hz>384000)return false;
            rate=hz;
            if(mono!=null && hz>CUE_RATE){
                double k=Math.tan(Math.PI*7100.0/hz),q=Math.sqrt(2)*k;
                double norm=1/(1+q+k*k);
                b0=k*k*norm;
                a1=2*(k*k-1)*norm;
                a2=(1-q+k*k)*norm;
            }
            return true;
        }
        boolean full(){return rate>0 && frames>=rate*seconds;}
        boolean hasAudio(){return frames>0;}
        boolean enough(){return rate>0 && frames>=rate*4;}
        void accept(double l,double r,double center,int channels){
            double energy=channels<2?l*l:(l*l+r*r)*.5;
            double sample=channels<2?l:(l+r)*.5;
            double top=Math.max(Math.abs(l),Math.abs(r));
            if(channels>=3){
                energy=(energy*2+center*center)/3;
                sample=.7*sample+.3*center;
                top=Math.max(top,Math.abs(center));
            }
            peak=Math.max(peak,top);
            sum+=energy;
            frames++;blockFrames++;
            if(blockFrames*5>=rate*2){
                power[blocks++]=sum/blockFrames;
                sum=0;blockFrames=0;
            }
            if(mono!=null && written<mono.length)resample(sample);
        }
        private void resample(double x){
            if(rate==CUE_RATE){mono[written++]=(float)x;return;}
            if(rate>CUE_RATE){
                double y=b0*x+z1;
                z1=2*b0*x-a1*y+z2;
                z2=b0*x-a2*y;
                x=y;
            }
            int room=CUE_RATE;
            while(room>0 && written<mono.length){
                int n=Math.min(room,rate-phase);
                area+=x*n;phase+=n;room-=n;
                if(phase==rate){
                    mono[written++]=(float)Math.max(-1,Math.min(1,area/rate));
                    phase=0;area=0;
                }
            }
        }
        float[] intro(){
            if(mono==null || written==0)return null;
            return written==mono.length?mono:Arrays.copyOf(mono,written);
        }
        private int size(){return blocks!=0?blocks:blockFrames>0?1:0;}
        private double block(int i){return blocks==0?sum/blockFrames:power[i];}
        private boolean useful(){
            for(int i=0;i<size();i++)if(block(i)>=ABS_GATE)return true;
            return false;
        }
    }

    /** Dos ventanas de cuerpo con señal son preferibles a incluir también un
     * arranque suave. El límite de pico tiene en cuenta siempre las tres. */
    static float gain(Window intro,Window body,Window late){
        boolean useBodyOnly=body!=null && late!=null && body.useful() && late.useful();
        Window[] windows={intro,body,late};
        if(OndiaEngine.available()){
            int count=0;double maximum=0;
            for(Window part:windows){
                if(part==null)continue;
                maximum=Math.max(maximum,part.peak);
                if(part!=intro||!useBodyOnly)count+=part.size();
            }
            if(count==0)return 0;
            double[] blocks=new double[count];
            int at=0;
            for(Window part:windows){
                if(part==null || part==intro&&useBodyOnly)continue;
                for(int i=0;i<part.size();i++)blocks[at++]=part.block(i);
            }
            double level=OndiaEngine.gain(blocks,maximum);
            if(Double.isFinite(level))return (float)level;
        }
        double gate=ABS_GATE,mean=0,peak=0;
        for(int pass=0;pass<2;pass++){
            double sum=0;int n=0;
            for(Window part:windows){
                if(part==null)continue;
                peak=Math.max(peak,part.peak);
                if(part==intro && useBodyOnly)continue;
                for(int i=0;i<part.size();i++){
                    double value=part.block(i);
                    if(value>=gate){sum+=value;n++;}
                }
            }
            if(n==0)return 0;
            mean=sum/n;
            gate=Math.max(ABS_GATE,mean*.1); // excluir tramos 10 dB por debajo de la media útil
        }
        if(!(mean>0) || !(peak>0) || !Double.isFinite(mean))return 0;
        double db=Math.max(-12,Math.min(9,TARGET-10*Math.log10(mean)));
        if(db>0)db=Math.min(db,Math.max(0,-1-20*Math.log10(peak)));
        return Math.round(db*10)/10f;
    }
}
