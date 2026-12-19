package es.ivsu.ondia;

import android.media.AudioFormat;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.Random;

/** Ensayos en JVM. El clasificador recibe PCM en fragmentos, igual que en Android. */
public class TestPulse {
    private static int checks;
    private static void test(boolean ok,String message){
        if(!ok)throw new AssertionError(message);
        checks++;
    }

    private static final String SLOW="ritmo tranquilo", MID="medio tiempo", FAST="ritmo intenso";

    private static void sample(ByteBuffer b,int encoding,double v){
        v=Math.min(.99,Math.max(-.99,v));
        switch(encoding){
            case AudioFormat.ENCODING_PCM_8BIT:b.put((byte)(Math.round(v*127)+128));break;
            case AudioFormat.ENCODING_PCM_16BIT:b.putShort((short)Math.round(v*32767));break;
            case AudioFormat.ENCODING_PCM_24BIT_PACKED:
                int x=(int)Math.round(v*8388607);
                b.put((byte)x).put((byte)(x>>8)).put((byte)(x>>16));break;
            case AudioFormat.ENCODING_PCM_32BIT:b.putInt((int)Math.round(v*2147483647));break;
            case AudioFormat.ENCODING_PCM_FLOAT:b.putFloat((float)v);break;
            default:throw new AssertionError();
        }
    }

    private static String rhythm(int bpm,double volume,int rate,int channels,int encoding,boolean invert,
                                 boolean hats,int seconds){
        Random random=new Random(23);
        Pulse.Envelope profile=new Pulse.Envelope();
        ByteBuffer b=ByteBuffer.allocate(4096*channels).order(ByteOrder.LITTLE_ENDIAN);
        byte[] scratch=new byte[16384];
        for(int i=0;i<seconds*rate && !profile.full();i++){
            double t=i/(double)rate;
            double beat=bpm>0?t%(60.0/bpm):0;
            double hat=bpm>0?t%(30.0/bpm):0;
            double out=bpm==0?Math.sin(440*2*Math.PI*t):
                .77*Math.cos(2*Math.PI*66*beat)*Math.exp(-14*beat)+
                .11*Math.sin(2*Math.PI*330*t)+
                (hats?.27*(random.nextDouble()*2-1)*Math.exp(-70*hat):0);
            for(int c=0;c<channels;c++)sample(b,encoding,(invert && c==1?-1:1)*out*volume);
            if(b.remaining()<channels*4 || i+1==seconds*rate){
                b.flip();
                if(!profile.read(b,scratch,rate,channels,encoding))throw new AssertionError("Formato PCM");
                b.clear();
            }
        }
        return profile.label();
    }

    public static void main(String[] args) throws Exception {
        test(PulseIndex.retrySlow("",7001,true),"Reintentar tras el tiempo máximo del códec");
        test(!PulseIndex.retrySlow("",7001,false),"Nunca repetir dos veces");
        test(!PulseIndex.retrySlow("",500,true),"Omitir formatos incompatibles");
        test(!PulseIndex.retrySlow(MID,6000,true),"No repetir una medida útil");
        if(args.length>0){
            Pulse.Envelope p=new Pulse.Envelope();
            int hz=Integer.parseInt(args[0]);
            byte[] data=new byte[4096],scratch=new byte[16384];
            int n,left=0;
            while((n=System.in.read(data,left,data.length-left))>0){
                n+=left;
                p.read(ByteBuffer.wrap(data,0,n),scratch,hz,1,AudioFormat.ENCODING_PCM_16BIT);
                left=n%2;
                if(left>0)data[0]=data[n-1];
            }
            System.out.println(p.label());
            return;
        }
        for(int tempo:new int[]{71,82,103,112,130,148,174}){
            String expected=tempo<90?SLOW:tempo<120?MID:FAST;
            for(boolean hats:new boolean[]{false,true}){
                String answer=rhythm(tempo,.72,22050,1,AudioFormat.ENCODING_PCM_16BIT,false,hats,9);
                test(expected.equals(answer),"Ritmo "+tempo+", charles "+hats+" → "+answer);
                test(answer.equals(rhythm(tempo,.045,22050,1,AudioFormat.ENCODING_PCM_16BIT,false,hats,9)),
                    "Los dB no deciden la tanda");
                test(answer.equals(rhythm(tempo,.72,22050,1,AudioFormat.ENCODING_PCM_16BIT,false,hats,5)),
                    "Ventana parcial, tempo "+tempo);
            }
        }
        for(int enc:new int[]{AudioFormat.ENCODING_PCM_8BIT,AudioFormat.ENCODING_PCM_16BIT,
                AudioFormat.ENCODING_PCM_24BIT_PACKED,AudioFormat.ENCODING_PCM_32BIT,AudioFormat.ENCODING_PCM_FLOAT}){
            test(FAST.equals(rhythm(144,.88,16000,1,enc,false,true,9)),"PCM "+enc);
        }
        for(int hz:new int[]{8000,16000,22050,44100,48000,96000}){
            test(MID.equals(rhythm(105,.75,hz,2,AudioFormat.ENCODING_PCM_16BIT,true,true,8)),
                "Estéreo en contrafase a "+hz);
        }
        test(rhythm(72,0,22050,2,AudioFormat.ENCODING_PCM_16BIT,false,true,9).isEmpty(),"Silencio");
        test(rhythm(72,.3,22050,2,AudioFormat.ENCODING_PCM_16BIT,false,true,2).isEmpty(),"Demasiado corto");
        test(SLOW.equals(rhythm(0,.82,44100,1,AudioFormat.ENCODING_PCM_FLOAT,false,false,9)),"Tono sostenido");
        Thread.currentThread().interrupt();
        try{
            test(!new Pulse.Envelope().read(ByteBuffer.allocate(512),new byte[128],44100,1,
                AudioFormat.ENCODING_PCM_16BIT),"Interrupción durante el análisis");
            test(Thread.currentThread().isInterrupted(),"Interrupción sin consumir");
        }finally{Thread.interrupted();}
        System.out.println("OK · "+checks+" comprobaciones acústicas");
    }
}
