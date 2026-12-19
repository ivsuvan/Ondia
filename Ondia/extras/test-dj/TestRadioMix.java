package es.ivsu.ondia;

/** Ejecutar con RadioMix.java en una JVM. No usa dispositivos ni archivos de música. */
public final class TestRadioMix {
    private static int checks;
    static void check(boolean yes){checks++;if(!yes)throw new AssertionError(checks);}
    static void almost(float value,float target){check(Math.abs(value-target)<.0001f);}
    public static void main(String[] args){
        check(RadioMix.earliest(-1,-1)==-1);
        check(RadioMix.earliest(-1,5200)==5200);
        check(RadioMix.earliest(6100,-1)==6100);
        check(RadioMix.earliest(6100,5200)==5200);
        check(RadioMix.earliest(5200,6100)==5200);
        check(RadioMix.earliest(0,20000)==0);
        check(RadioMix.earliest(20000,0)==0);
        check(RadioMix.delay(0,120000,16000,1f)==-1);
        check(RadioMix.delay(4200,120000,-1,1f)==-1);
        check(RadioMix.delay(3499,120000,16000,1f)==-1);
        check(RadioMix.delay(3500,120000,16000,1f)==14000);
        check(RadioMix.delay(4000,120000,16000,1.25f)==14000);
        check(RadioMix.delay(6100,120000,3200,1f)==0);
        check(RadioMix.delay(6100,120000,7000,1f)==2400);
        check(RadioMix.delay(60000,2900,9000,1f)==-1);
        check(RadioMix.delay(60000,4400,9000,1f)==6100);
        check(!RadioMix.atLimit(10000,8500,1f));
        check(RadioMix.atLimit(10000,9300,1f));
        check(RadioMix.atLimit(10000,9150,1.25f));
        check(RadioMix.atLimit(0,100,1f));
        for(int intro=0;intro<40000;intro+=79)for(int voice=1000;voice<42500;voice+=841)
            for(int rate=80;rate<=125;rate+=5){
                float speed=rate/100f;
                int delay=RadioMix.delay(intro,120000,voice,speed);
                if(delay<0){check(intro-1500<2000*speed+.01);continue;}
                check(delay<voice);
                check((voice-delay)*speed<=intro-1500+.01);
                check(!RadioMix.atLimit(intro,(int)((voice-delay)*speed),speed));
            }
        check(RadioMix.voice(-25)==-12 && RadioMix.voice(100)==12);
        almost(RadioMix.music(-128),-12);
        almost(RadioMix.music(+22),9);
        almost(RadioMix.music(Float.NaN),0);
        almost(RadioMix.OVERLAY,.199526f);
        almost(RadioMix.attenuation(-6,1),.501187f);
        almost(RadioMix.attenuation(6,1),1);
        almost(RadioMix.attenuation(9,RadioMix.OVERLAY),.199526f);
        almost(RadioMix.attenuation(-6,.25f),.1252968f);
        almost(RadioMix.attenuation(-6,0),0);
        check(RadioMix.boost(6)==600 && RadioMix.boost(-6)==0);
        check(RadioMix.boost(2.5f)==250);
        System.out.println("RadioMix OK · "+checks+" verificaciones");
    }
}
