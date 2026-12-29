package es.ivsu.ondia;

import java.util.Arrays;

public final class DialEnergyTest {
    public static void main(String[] args) {
        DialEnergy silence = new DialEnergy();
        silence.add(0,0,8000);
        if(silence.bins()!=null)throw new AssertionError("El silencio no genera niveles");
        DialEnergy a = new DialEnergy(), b = new DialEnergy();
        for(int i=0;i<1920;i++){
            int sample=i<640?0:i<1280?8192:32768;
            a.add(-sample,i,1920);
            b.add(sample,i,1920);
        }
        int[] bins=a.bins();
        if(bins.length!=192 || !Arrays.equals(bins,b.bins()))throw new AssertionError("Signo");
        for(int i=0;i<bins.length;i++){
            int expected = i<64?0:i<128?128:255;
            if(bins[i]!=expected)throw new AssertionError("Intervalo "+i);
        }
        DialEnergy longTrack = new DialEnergy();
        int frames=192000*600;
        longTrack.add(-32768,frames-1,frames);
        if(longTrack.bins()[191]!=255)throw new AssertionError("Último intervalo");
        System.out.println("Dial · silencio, escala, signo, límites y pistas largas OK");
    }
}
