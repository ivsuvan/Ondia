package es.ivsu.ondia;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.FloatBuffer;
import java.nio.file.Files;
import java.nio.file.Paths;
import java.util.Arrays;

/** Verifica reglas de seguridad, lectura de pesos y reloj del detector.
 * Se puede pasar la ruta de assets/vocal.bin como único argumento. */
public class TestVocalNet {
    private static int checked;
    private static void test(boolean ok,String message){
        if(!ok)throw new AssertionError(message);
        checked++;
    }
    private static void invalid(byte[] weights){
        boolean refused=false;
        try{new VocalNet(weights);}catch(IllegalArgumentException error){refused=true;}
        test(refused,"El modelo erróneo debe rechazarse");
    }
    private static void rule(){
        test(VocalNet.onset(new double[]{1,1})==-1,"Fragmento excesivamente corto");
        test(VocalNet.onset(new double[]{.8,.82,0})==0,"Voz desde el principio");
        test(VocalNet.onset(new double[]{0,0,.96,0,0})==0,"Entrada precoz aislada");
        test(VocalNet.onset(new double[]{0,0,0,0,0,.96,0})==-1,"Una ventana tardía no basta");
        test(VocalNet.onset(new double[]{.3,0,0,0,.3,0})==0,"Indicios débiles al inicio");
        test(VocalNet.onset(new double[]{.3,0,0,0,0,.7})==-1,"No extrapolar indicios aislados");
        double[] early=new double[24];
        early[8]=.35;early[9]=.35;early[10]=.7;
        test(VocalNet.onset(early)==-1,"Esperar confirmación");
        early[16]=early[18]=.8;
        test(VocalNet.onset(early)==4096,"Proteger el primer posible ataque tras confirmar el canto");
        double[] scores=new double[30];
        test(VocalNet.onset(scores)==-1,"Sin pruebas de canto");
        scores[10]=.9;scores[13]=.95;
        test(VocalNet.onset(scores)==-1,"Aciertos inconexos");
        scores[12]=.8;
        test(VocalNet.onset(scores)==5120,"Se tolera un hueco de una ventana");
        scores[8]=scores[9]=scores[7]=.35;
        test(VocalNet.onset(scores)==4096,"Anticipar dos ventanas como máximo");
        scores[6]=scores[7]=.9;
        test(VocalNet.onset(scores)==0,"Sin margen suficiente");
    }
    public static void main(String[] args) throws Exception {
        rule();
        invalid(new byte[VocalNet.BYTES-1]);
        invalid(new byte[VocalNet.BYTES]);
        byte[] bytes=new byte[VocalNet.BYTES];
        FloatBuffer f=ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN).asFloatBuffer();
        for(int i=210;i<420;i++)f.put(i,1);
        // Red de juguete. Solo se activa una neurona en cada capa.
        int bias1=420+210*48,next=bias1+48,last=next+48*16+16;
        f.put(bias1,2);
        f.put(next,1.5f);
        f.put(last,1);
        f.put(last+16,-1);
        VocalNet net=new VocalNet(bytes);
        f.put(next,Float.NaN);
        invalid(bytes);
        test(net.predict(null).length==0,"Entrada nula");
        test(net.predict(new float[VocalNet.LENGTH-1]).length==0,"No completar con ruido");
        float[] x=new float[VocalNet.LENGTH+VocalNet.STEP];
        test(Arrays.equals(net.predict(x),new double[2]),"Silencio");
        Arrays.fill(x,Float.NaN);
        test(Arrays.equals(net.predict(x),new double[2]),"Muestras inválidas");
        Arrays.fill(x,.05f);
        double[] y=net.predict(x);
        test(y.length==2 && y[0]==y[1] && Math.abs(y[0]-1/(1+Math.exp(-2)))<1e-8,
                "Pesos transpuestos, sesgos y sigmoide");
        Thread.currentThread().interrupt();
        try{test(net.predict(x).length==0,"Se puede cancelar el análisis en segundo plano");}
        finally{Thread.interrupted();}
        if(args.length>0){
            net=new VocalNet(Files.readAllBytes(Paths.get(args[0])));
            float[] tone=new float[30*16000];
            for(int i=0;i<tone.length;i++)tone[i]=(float)Math.sin(2*Math.PI*440*i/16000)*.33f;
            double[] p=net.predict(tone);
            test(p.length==57,"57 predicciones por introducción de 30 segundos");
            for(double value:p)test(Double.isFinite(value) && value>=0 && value<=1,"Probabilidad válida");
        }
        System.out.println("OK · "+checked+" comprobaciones del modelo de canto");
    }
}
