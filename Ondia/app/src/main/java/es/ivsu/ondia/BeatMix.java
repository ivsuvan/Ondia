package es.ivsu.ondia;

/** Geometría de la mezcla. Todos los tiempos usan milisegundos del archivo
 * saliente, salvo la duración solicitada, que se expresa en segundos reales. */
final class BeatMix {
    static final int MIN_MS=1800;
    final int start,end;
    final double ratio;
    final boolean matched;
    // 0: sin cuadrícula, 1: normal/medio/doble, 2+: compás cruzado, -1: relevo.
    final int pattern;
    final double pivot;
    private static final int[][] GROUPS={{3,2},{2,3},{4,3},{3,4},{5,4},{4,5},{5,3},{3,5}};

    private BeatMix(int start,int end,double ratio,int pattern,double pivot){
        this.start=start;this.end=end;this.ratio=ratio;this.pattern=pattern;
        matched=pattern>0;this.pivot=pivot;
    }
    static int seconds(int value){return value==4||value==12||value==16?value:8;}
    static int percent(int value){return value==4||value==12?value:8;}

    private static boolean valid(BeatIndex.Grid grid){
        return grid!=null&&Double.isFinite(grid.bpm)&&grid.bpm>0&&Double.isFinite(grid.phaseMs);
    }
    /** Un tempo a la mitad o al doble es la misma cuadrícula con otra
     * subdivisión. Nunca acelerar a 2× solo porque cambie la interpretación. */
    static double ratio(BeatIndex.Grid out,BeatIndex.Grid in,int limit){
        if(!valid(out)||!valid(in))return 0;
        double r=out.bpm/in.bpm;
        if(r<.75)r*=2;
        else if(r>1.5)r/=2;
        return Math.abs(r-1)<=percent(limit)*.01+1e-8?r:0;
    }
    /** Tres golpes de salida y dos de entrada al mismo tiempo, por ejemplo.
     * Se prefiere la relación más simple dentro del margen, sin ampliarlo. */
    static int pattern(BeatIndex.Grid out,BeatIndex.Grid in,int limit,boolean wide){
        if(!valid(out)||!valid(in))return 0;
        if(ratio(out,in,limit)>0)return 1;
        if(!wide)return 0;
        for(int i=0;i<GROUPS.length;i++){
            if(Math.abs(factor(out,in,i+2)-1)<=percent(limit)*.01+1e-8)return i+2;
        }
        return -1;
    }
    private static double factor(BeatIndex.Grid out,BeatIndex.Grid in,int code){
        int[] beats=GROUPS[code-2];
        return out.bpm*beats[1]/(in.bpm*beats[0]);
    }
    static String relation(int code){
        int[] beats=GROUPS[code-2];
        return beats[0]+":"+beats[1];
    }

    static BeatMix plan(int outMs,int inMs,int position,float speed,int seconds,int limit,
                        BeatIndex.Grid out,BeatIndex.Grid in){
        return plan(outMs,inMs,position,speed,seconds,limit,out,in,false);
    }
    /** La pista entrante arranca desde cero. Se desplaza el disparo sin
     * recortar la canción. El ritmo no medido conserva el fundido normal. */
    static BeatMix plan(int outMs,int inMs,int position,float speed,int seconds,int limit,
                        BeatIndex.Grid out,BeatIndex.Grid in,boolean wide){
        if(outMs<=0||inMs<=0||position<0||position>=outMs||!(speed>=.70f&&speed<=1.41f))return null;
        if(OndiaEngine.available()){
            double[] p=new double[5];
            if(OndiaEngine.plan(outMs,inMs,position,speed,seconds,limit,
                    valid(out)?out.bpm:0,valid(out)?out.phaseMs:0,
                    valid(in)?in.bpm:0,valid(in)?in.phaseMs:0,wide?1:0,p)){
                if(p[1]==0)return null;
                return new BeatMix((int)p[0],(int)p[1],p[2],(int)p[3],p[4]);
            }
        }
        int code=pattern(out,in,limit,wide);
        double r=code==1?ratio(out,in,limit):code>1?factor(out,in,code):1;
        double length=Math.min(Math.min(outMs/3d,inMs/(3*r)),seconds(seconds)*1000d*speed);
        if(code<0)length=Math.min(length,3600*speed);
        double start=Math.max(outMs-length,position-22*speed);
        double pivot=0;
        if(code==1){
            double phase=out.phaseMs-in.phaseMs/r;
            double period=out.periodMs();
            start=phase+Math.ceil((start-phase)/period-1e-8)*period;
        }else if(code!=0){
            // Buscar la coincidencia más cercana a la mitad del solape real.
            // Las dos cuadrículas coinciden en el instante de igual volumen.
            double center=(start+outMs)*.5, period=out.periodMs();
            double beat=out.phaseMs+Math.rint((center-out.phaseMs)/period)*period;
            double best=Double.POSITIVE_INFINITY, launch=start;
            for(int k=-2;k<=2;k++){
                double outAt=beat+k*period;
                double inAt=in.phaseMs+Math.floor(((outAt-start)*r-in.phaseMs)/in.periodMs()+1e-8)*in.periodMs();
                double from=outAt-inAt/r;
                if(outMs-from<MIN_MS*speed || outAt<from+.19*(outMs-from) || outAt>from+.81*(outMs-from))continue;
                double cost=Math.abs(outAt-(from+outMs)*.5)+.22*(from-start);
                if(cost<best){best=cost;pivot=outAt;launch=from;}
            }
            if(!Double.isFinite(best)){code=0;r=1;}
            else start=launch;
        }
        if(!Double.isFinite(start)||outMs-start<MIN_MS*speed)return null;
        return new BeatMix((int)Math.round(start),outMs,r,code,pivot);
    }
    float progress(int position){
        return Math.min(1f,Math.max(0f,(position-start)/(float)(end-start)));
    }
    /** Concentrar la parte audible de los dos ritmos en el pulso compartido.
     * Cuando no hay relación útil se cede el primer plano en un relevo breve. */
    float envelope(int position){
        if(OndiaEngine.available())return (float)OndiaEngine.envelope(start,end,pivot,pattern,position);
        if(pivot==0)return progress(position);
        double t=position<=pivot?(position-start)/(pivot-start):(end-position)/(end-pivot);
        t=Math.max(0,Math.min(1,t));
        double fade=.5*Math.pow(t,pattern<0?4:2);
        return (float)(position<=pivot?fade:1-fade);
    }
    static float incoming(float progress){return (float)Math.sin(progress*Math.PI*.5);}
    static float outgoing(float progress){return (float)Math.cos(progress*Math.PI*.5);}
    /** Compensar una vez la latencia inicial que delatan los dos relojes.
     * La corrección retira o añade como máximo 2,5 puntos de tempo durante
     * la primera mitad, siempre dentro del tope elegido por el oyente. */
    float correctionEnd(){return pivot==0?.5f:(float)((pivot-start)/(end-start));}
    double compensate(int at,int inside,int limit,BeatIndex.Grid in){
        if(!matched||in==null||inside<=0)return ratio;
        if(OndiaEngine.available())return OndiaEngine.compensate(ratio,start,end,pivot,pattern,at,inside,limit,in.bpm);
        double budget=(pivot==0?.5*(end-start):pivot-start)-(at-start);
        if(budget<500)return ratio;
        double error=Math.IEEEremainder((at-start)*ratio-inside,in.periodMs());
        if(!Double.isFinite(error)||Math.abs(error)<28)return ratio;
        double cap=percent(limit)*.01;
        double adjustment=Math.max(-.025,Math.min(.025,error/budget));
        return Math.max(1-cap,Math.min(1+cap,ratio+adjustment));
    }
    /** Retirada suave del ajuste de tempo, sin salto en los extremos. */
    static float ease(float initial,float normal,float progress){
        float p=Math.min(1f,Math.max(0f,progress));
        return p>=1?normal:initial+(normal-initial)*p*p*(3-2*p);
    }
}
