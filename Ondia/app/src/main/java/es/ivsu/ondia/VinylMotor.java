package es.ivsu.ondia;

/** Seguidor del ángulo de la mano. La posición viene del plato en milisegundos
 * absolutos. Dos polos amortiguan la cuantización táctil y suavizan la inversión
 * del sentido sin invertir ni copiar el búfer entero. Sin asignaciones en el bucle. */
final class VinylMotor {
    // El reloj es común a ambos caminos. Un cambio de clip o de motor
    // durante el gesto nunca reinicia la posición ni la velocidad de la mano.
    private final double[] state=new double[3];
    private boolean nativeReady=OndiaEngine.available();
    VinylMotor(double ms){state[0]=ms;}
    double position(){return state[0];}

    private static native boolean renderBlock(double[] state, short[] samples,
            int sampleRate, int startMs, short[] out, int hz, double destination, double level);

    void render(VinylPcm clip,short[] out,int hz,double destination,double level){
        if(nativeReady){
            try{
                if(renderBlock(state,clip==null?null:clip.samples,clip==null?0:clip.sampleRate,
                        clip==null?0:clip.startMs,out,hz,destination,level))return;
            }catch(UnsatisfiedLinkError incompatible){nativeReady=false;}
        }
        double cursor=state[0], speed=state[1], amplitude=state[2];
        double dt=1000.0/hz;
        double step=clip==null?0:clip.sampleRate/1000.0;
        for(int n=0;n<out.length;n++){
            double error=destination-cursor;
            double accel=(error/12-2*speed)/12;
            speed=Math.max(-5,Math.min(5,speed+accel*dt));
            cursor+=speed*dt;
            double idx=clip==null?-1:(cursor-clip.startMs)*step;
            if(idx<0||idx>=clip.samples.length-1){
                out[n]=0;amplitude=0;continue;
            }
            int i=(int)idx;
            double target=Math.min(1,Math.abs(speed)*15)*level;
            amplitude+=(target-amplitude)*dt/3;
            double x=clip.samples[i]+(clip.samples[i+1]-clip.samples[i])*(idx-i);
            out[n]=(short)Math.max(-32767,Math.min(32767,Math.round(x*amplitude)));
        }
        state[0]=cursor;state[1]=speed;state[2]=amplitude;
    }
}
