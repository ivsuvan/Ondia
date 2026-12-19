package es.ivsu.ondia;

import android.media.AudioFormat;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.LinkedHashMap;

/** Prueba JVM de nivelación, remuestreo de la intro y caché de análisis. */
public class TestTrackLevels {
    private static int ok;
    private static void test(boolean value,String what){
        if(!value)throw new AssertionError(what);
        ok++;
    }
    private static void near(double got,double want,double eps,String what){
        test(Math.abs(got-want)<=eps,what+" ("+got+", esperado "+want+")");
    }
    private static TrackLevels.Window constant(double amplitude,int ms){
        TrackLevels.Window w=new TrackLevels.Window(false);
        w.format(16000);
        for(int i=0;i<ms*16 && !w.full();i++)w.accept(amplitude,amplitude,0,1);
        return w;
    }
    private static double db(double value){return 20*Math.log10(value);}
    private static TrackLevels.Window tone(int hz,double freq,double a,boolean invert){
        int frames=hz;
        TrackLevels.Window w=new TrackLevels.Window(true);
        Pulse.Envelope decoder=new Pulse.Envelope(w);
        ByteBuffer b=ByteBuffer.allocate(1000).order(ByteOrder.LITTLE_ENDIAN);
        byte[] scratch=new byte[921];
        for(int i=0;i<frames;i++){
            float v=(float)(a*Math.sin(2*Math.PI*freq*i/hz));
            b.putFloat(v);b.putFloat(invert?-v:v);
            if(b.remaining()<8 || i+1==frames){
                b.flip();
                if(!decoder.read(b,scratch,hz,2,AudioFormat.ENCODING_PCM_FLOAT))
                    throw new AssertionError("Formato PCM");
                b.clear();
            }
        }
        return w;
    }
    private static double rms(float[] input){
        double sum=0;
        for(float x:input)sum+=x*x;
        return Math.sqrt(sum/input.length);
    }
    private static void levels(){
        near(TrackLevels.gain(null,null,null),0,0,"Sin medición");
        near(TrackLevels.gain(constant(0,3200),null,null),0,0,"Silencio");
        near(TrackLevels.gain(constant(.0001,3000),null,null),0,0,"Ruido de fondo");
        near(TrackLevels.gain(constant(.01,8500),null,null),9,.01,"Techo de subida");
        near(TrackLevels.gain(constant(.95,4700),null,null),-12,.01,"Techo de atenuación");
        near(TrackLevels.gain(constant(.1,70),null,null),2,.01,"Pista corta");
        TrackLevels.Window quiet=constant(.06,6000),loud=constant(.35,3800);
        near(db(.06)+TrackLevels.gain(quiet,null,null),-18,.05,"Sube la pista suave");
        near(db(.35)+TrackLevels.gain(loud,null,null),-18,.05,"Atenúa la pista fuerte");
        near(TrackLevels.gain(constant(.075,7000),loud,loud),TrackLevels.gain(loud,null,null),0,
                "Si hay dos pasajes con señal se omite la introducción");
        near(TrackLevels.gain(quiet,loud,constant(0,4000)),TrackLevels.gain(loud,null,null),.05,
                "Puerta relativa sobre la potencia útil");
        TrackLevels.Window clipped=constant(.055,900);
        clipped.accept(.998,.998,0,2);
        near(TrackLevels.gain(clipped,quiet,quiet),0,0,"Pico en la intro limita la subida");
        TrackLevels.Window peak=constant(.06,800);
        peak.accept(.25,-.65,0,2);
        near(TrackLevels.gain(peak,quiet,quiet),-1-db(.65),.05,"Tope de pico estéreo");
        near(TrackLevels.gain(quiet,quiet,loud),TrackLevels.gain(loud,null,null),.05,
                "Se descartan bloques 10 dB por debajo de la media");
        test(!new TrackLevels.Window(true).format(300),"Frecuencia incorrecta");
        TrackLevels.Window body=constant(.125,15000);
        test(body.full() && body.intro()==null,"Ventana central limitada, sin almacenar PCM");
    }
    private static void resampling(){
        for(int hz:new int[]{8000,16000,22050,44100,48000,88200,96000,192000}){
            TrackLevels.Window w=tone(hz,1000,.2,false);
            float[] resampled=w.intro();
            test(resampled.length==16000,"Reloj de 16 kHz desde "+hz);
            near(rms(resampled),.2/Math.sqrt(2),.005,"Amplitud después de remuestrear "+hz);
            int zeros=0;
            for(int i=1;i<resampled.length;i++)if(resampled[i]>0 && resampled[i-1]<=0)zeros++;
            test(Math.abs(zeros-1000)<=1,"Tono sin deriva a "+hz);
            near(TrackLevels.gain(w,null,null),-18-db(.2/Math.sqrt(2)),.05,"RMS a "+hz);
        }
        TrackLevels.Window anti=tone(48000,1000,.2,true);
        near(rms(anti.intro()),0,0,"Suma mono de canales opuestos");
        near(TrackLevels.gain(anti,null,null),-18-db(.2/Math.sqrt(2)),.05,
                "La cancelación de fase no modifica el nivel");
        test(rms(tone(48000,15500,.9,false).intro())<.015,"Reducción de alias de frecuencias altas");
        TrackLevels.Window start=new TrackLevels.Window(true);
        start.format(44100);
        int n=0;
        while(!start.full() && n<31*44100){start.accept(.2,.2,0,1);n++;}
        test(n==30*44100 && start.intro().length==480000,"Intro hasta treinta segundos");
    }
    private static void cache(){
        for(int cue:new int[]{-1,0,4300,30000}){
            Pulse.Result before=new Pulse.Result("medio tiempo",-.9f,cue);
            Pulse.Result after=PulseIndex.decode(PulseIndex.encode(before));
            test(after!=null && after.cue==cue && before.label.equals(after.label)
                    && Math.abs(before.gain-after.gain)<.0001,"Restaurar análisis "+cue);
        }
        for(String bad:new String[]{"","medio tiempo","a0|0|5100|","a1|foo|-1|","a1|10|-3|",
                "a1|10|40000|","a1|-121|-1|","a1|91|-1|","a1|50|-1|incorrecto"}){
            test(PulseIndex.decode(bad)==null,"Rechazar caché incompatible");
        }
        Pulse.Result quiet=PulseIndex.decode(PulseIndex.encode(new Pulse.Result("",0,-1)));
        test(quiet!=null && quiet.label.isEmpty(),"Recordar el análisis de un silencio");
        LinkedHashMap<String,Integer> track=new LinkedHashMap<>();
        track.put("c",1);track.put("b",2);track.put("a",3);
        test("a".equals(PulseIndex.nextId(track,"a","b")),"Primero la canción actual");
        track.remove("a");
        test("b".equals(PulseIndex.nextId(track,"a","b")),"Después la siguiente");
        track.remove("b");
        test("c".equals(PulseIndex.nextId(track,null,null)),"Después el orden del catálogo");
    }
    public static void main(String[] args){
        levels();resampling();cache();
        System.out.println("OK · "+ok+" comprobaciones de nivel, intro y caché");
    }
}
