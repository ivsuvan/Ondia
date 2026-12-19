package es.ivsu.ondia;

/** Seguidor del ángulo de la mano. La posición viene del plato en milisegundos
 * absolutos. Dos polos amortiguan la cuantización táctil y suavizan la inversión
 * del sentido sin invertir ni copiar el búfer entero. Sin asignaciones en el bucle. */
final class VinylMotor {
    private double cursor, speed, amplitude;
    VinylMotor(double ms){cursor=ms;}
    double position(){return cursor;}

    void render(VinylPcm clip,short[] out,int hz,double destination,double level){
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
    }
}
