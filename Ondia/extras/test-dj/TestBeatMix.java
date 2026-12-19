package es.ivsu.ondia;

import es.ivsu.ondia.BeatIndex.Grid;

/** Casos numéricos de sincronización sin reproductores ni archivos. */
public class TestBeatMix {
    private static int checks;
    static void check(boolean value,String what){
        checks++;
        if(!value)throw new AssertionError(what);
    }
    static void near(double a,double b,double delta,String what){
        check(Math.abs(a-b)<=delta,what+" "+a+" ≠ "+b);
    }
    static void aligned(Grid a,Grid b,int seconds,float speed,int limit){
        BeatMix p=BeatMix.plan(182843,134700,10000,speed,seconds,limit,a,b);
        check(p!=null&&p.matched,"Debe sincronizar");
        check(Math.abs(p.ratio-1)<=limit/100d+1e-8,"Límite");
        check(speed*p.ratio>=.70&&speed*p.ratio<=1.41,"Velocidad admitida");
        check(p.end==182843&&p.start>=p.end-speed*seconds*1000-1,"Duración máxima");
        near(p.progress(p.start-200),0,1e-6,"Antes de comenzar");
        near(p.progress(p.end+200),1,1e-6,"Después de terminar");
        // Muestrear las pulsaciones de la entrante que coinciden con la
        // saliente, también a doble tiempo y a medio tiempo.
        for(int i=0;i<8;i+=2){
            double instant=p.start+(b.phaseMs+i*b.periodMs())/p.ratio;
            near(Math.IEEEremainder(instant-a.phaseMs,a.periodMs()),0,.501,"Fase de pulso");
        }
        BeatMix late=BeatMix.plan(182843,134700,p.start+103,speed,seconds,limit,a,b);
        check(late!=null && late.start>p.start+103,"Salto tardío al siguiente pulso");
    }
    static void wide(double out,double in,int limit,int countOut,int countIn){
        for(float speed:new float[]{.80f,1f,1.25f}){
            for(int seconds:new int[]{4,8,12,16}){
                Grid a=new Grid(out,178),b=new Grid(in,364);
                BeatMix p=BeatMix.plan(120000,92000,100,speed,seconds,limit,a,b,true);
                check(p!=null&&p.matched&&p.pattern>1,"Cruce de pulsos");
                check(BeatMix.relation(p.pattern).equals(countOut+":"+countIn),"Subdivisión "+p.pattern);
                check(Math.abs(1-p.ratio)<=limit*.01+1e-8,"Margen en compás cruzado");
                near(p.ratio*in*countOut,out*countIn,1e-6,"Proporción de los pulsos");
                near(Math.IEEEremainder(p.pivot-a.phaseMs,a.periodMs()),0,1e-6,"Golpe saliente en el relevo");
                near(Math.IEEEremainder((p.pivot-p.start)*p.ratio-b.phaseMs,b.periodMs()),0,.57,"Golpe entrante en el relevo");
                near(p.envelope((int)Math.round(p.pivot)),.5,.003,"Cruce en el pulso común");
                near(p.envelope(p.start),0,1e-6,"Silencio inicial");
                near(p.envelope(p.end),1,1e-6,"Nivel final");
                float last=0;
                for(int i=p.start;i<=p.end;i+=31){
                    float v=p.envelope(i);
                    near(Math.pow(BeatMix.incoming(v),2)+Math.pow(BeatMix.outgoing(v),2),1,.00001,"Potencia constante");
                    check(v>=last&&v<=1,"Volumen progresivo");last=v;
                }
                BeatMix simple=BeatMix.plan(120000,92000,100,speed,seconds,limit,a,b,false);
                check(!simple.matched&&simple.pivot==0&&simple.ratio==1,"Conservar el fundido clásico");
            }
        }
    }
    public static void main(String[] args){
        wide(90,135,8,2,3);wide(136,90,8,3,2);
        wide(120,90,4,4,3);wide(90,120,4,3,4);
        wide(125,100,4,5,4);wide(100,125,4,4,5);
        wide(150,90,4,5,3);wide(90,150,4,3,5);
        Grid slow=new Grid(68,300),fast=new Grid(186,120);
        BeatMix relay=BeatMix.plan(150000,140000,100,1,16,4,slow,fast,true);
        check(relay!=null&&relay.pattern<0&&relay.ratio==1&&!relay.matched,"Relevo a velocidad original");
        check(relay.end-relay.start<=3600&&relay.end-relay.start>=1800,"Relevo breve");
        near(relay.envelope((int)relay.pivot),.5,.006,"Relevo en el pulso común");
        near(Math.IEEEremainder(relay.pivot-slow.phaseMs,slow.periodMs()),0,.001,"Relevo en pulso saliente");
        near(Math.IEEEremainder(relay.pivot-relay.start-fast.phaseMs,fast.periodMs()),0,.51,"Relevo en pulso entrante");
        check(BeatMix.plan(140000,140000,1,1,8,8,null,fast,true).pattern==0,"Sin inventar pulsos");
        check(BeatMix.seconds(-1)==8&&BeatMix.seconds(100)==8&&BeatMix.percent(28)==8,"Normalización");
        for(int limit:new int[]{4,8,12}){
            for(int sign:new int[]{1,-1}){
                Grid out=new Grid(100+sign*limit,267.3),in=new Grid(100,31.7);
                near(BeatMix.ratio(out,in,limit),1+sign*limit*.01,1e-7,"Incluye ambos límites");
                Grid far=new Grid(100+sign*(limit+.01),267.3);
                check(BeatMix.ratio(far,in,limit)==0,"Exceso sobre el límite");
                for(float speed:new float[]{.8f,1f,1.25f}){
                    for(int seconds:new int[]{4,8,12,16}){
                        aligned(out,in,seconds,speed,limit);
                        aligned(new Grid(155,303.2),new Grid(78.4,199.2),seconds,speed,limit);
                        aligned(new Grid(78.4,199.2),new Grid(155,303.2),seconds,speed,limit);
                    }
                }
            }
        }
        aligned(new Grid(108,11),new Grid(122,194),8,1f,12);
        Grid both=new Grid(120,0);
        BeatMix equal=BeatMix.plan(100000,120000,0,1,8,8,both,both);
        near(equal.compensate(93000,940,8,both),1.02,1e-6,"Recuperar 60 ms de latencia");
        near(equal.compensate(93000,1060,8,both),.98,1e-6,"Corregir adelanto");
        near(equal.compensate(93000,990,8,both),1,1e-6,"No alterar el pulso por pequeñas variaciones");
        near(equal.compensate(93000,500,8,both),1,1e-6,"Un pulso entero ya está en fase");
        near(equal.compensate(93000,800,8,both),1.025,1e-6,"Corrección acotada");
        BeatMix edge=BeatMix.plan(100000,120000,0,1,8,4,new Grid(104,0),new Grid(100,0));
        near(edge.compensate(edge.start+1000,970,4,new Grid(100,0)),1.04,1e-6,"Nunca rebasar el tope");
        for(Grid out:new Grid[]{null,new Grid(140,67),new Grid(Double.NaN,0),new Grid(120,Double.NaN)}){
            BeatMix plain=BeatMix.plan(94000,180000,100,1,8,8,out,new Grid(120,25));
            check(plain!=null&&!plain.matched&&plain.ratio==1&&plain.start==86000,"Fundido sin BPM");
        }
        check(BeatMix.plan(100000,120000,99820,1,8,8,null,null)==null,"Búsqueda al final");
        check(BeatMix.plan(0,120000,0,1,8,8,null,null)==null,"Duración desconocida");
        check(BeatMix.plan(100000,3000,0,1,8,8,null,null)==null,"Siguiente muy corta");
        check(BeatMix.plan(100000,120000,0,0,8,8,null,null)==null,"Velocidad inválida");
        float last=1;
        for(int i=0;i<=1000;i++){
            float p=i/1000f;
            float a=BeatMix.outgoing(p),b=BeatMix.incoming(p);
            near(a*a+b*b,1,1e-6,"Potencia en el fundido");
            float v=BeatMix.ease(.92f,1,p);
            check(v>=.92f&&v<=1 && (i==0||v>=last),"Recuperación progresiva");
            last=v;
        }
        check(last==1f,"Ritmo original");
        System.out.println("OK · "+checks+" comprobaciones de mezcla, fase, potencia y límites.");
    }
}
