package es.ivsu.ondia;

/** Verifica la interfaz binaria con un JVM de escritorio sin emulador.
 * Falla si las pruebas podrían terminar usando el motor de reserva. */
public final class NativeSmoke {
    static void check(boolean ok){if(!ok)throw new AssertionError();}
    public static void main(String[] args){
        check(OndiaEngine.available());
        check(OndiaEngine.window(7500,180000,1)==6000);
        check(OndiaEngine.gain(new double[]{.01,.01,1e-5},.6)==2);
        double[] grid=new double[4];
        double[] pulses=new double[1500];
        for(int i=17;i<pulses.length;i+=50)pulses[i]=.6;
        check(OndiaEngine.detect(pulses,pulses,pulses,1500,100,0,grid));
        check(Math.abs(grid[0]-120)<.1);
        check(Math.abs(OndiaEngine.consensus(grid)-120)<.1);
        double[] mix=new double[5];
        check(OndiaEngine.plan(180000,180000,0,1,8,4,120,0,80,40,1,mix));
        check(mix[3]==2 && mix[4]>mix[0] && mix[4]<mix[1]);
        check(OndiaEngine.envelope(mix[0],mix[1],mix[4],mix[3],mix[4])==.5);
        check(OndiaEngine.compensate(1,0,8000,0,1,500,450,4,120)>1);
        float[] stereo=new float[2304];
        stereo[0]=1.25f;stereo[1]=-.625f;
        float gain=OndiaEngine.limit(stereo,1);
        check(gain<1 && Math.abs(stereo[0]-.955f)<.00001 && stereo[1]==-.5f*stereo[0]);
        check(!OndiaEngine.detect(new double[1],pulses,pulses,1500,100,0,grid));
        check(!OndiaEngine.plan(180000,180000,0,1,8,4,120,0,80,40,1,new double[4]));
        check(OndiaEngine.limit(new float[1],1)<0);
        System.out.println("Rust JNI OK · pulso, cruce 3 a 2, nivel, voz, fase y límites");
    }
}
