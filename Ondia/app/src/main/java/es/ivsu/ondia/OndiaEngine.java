package es.ivsu.ondia;

/** API privada de la mesa. Las pruebas JVM y las compilaciones de desarrollo
 * sin el módulo usan el cálculo de compatibilidad. Ambos comparten el reloj
 * y los datos de las pistas, sin copiar ni migrar la biblioteca. */
final class OndiaEngine {
    private static final boolean READY=load();
    private OndiaEngine(){}
    private static boolean load(){
        try{
            System.loadLibrary("ondia_engine");
            return abi()==200 && Math.abs(gain(new double[]{.01},.5)-2)<1e-8;
        }catch(LinkageError|SecurityException unavailable){return false;}
    }
    static boolean available(){return READY;}
    private static native int abi();
    static native boolean detect(double[] bass,double[] mid,double[] high,int frames,int hz,double startMs,double[] result);
    static native double consensus(double[] readings);
    static native double gain(double[] power,double peak);
    static native double window(double introMs,double songMs,double rate);
    static native float limit(float[] pcm,float previous);
    static native boolean plan(double outMs,double inMs,double positionMs,double speed,double seconds,double limit,
                               double outBpm,double outPhase,double inBpm,double inPhase,double wide,double[] result);
    static native double envelope(double start,double end,double pivot,double pattern,double position);
    static native double compensate(double ratio,double start,double end,double pivot,double pattern,
                                     double at,double inside,double limit,double inBpm);
}
