package es.ivsu.ondia;

import android.media.AudioFormat;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.Random;

/** PCM sintético con una rejilla de pulsos y su posición real dentro de la pista. */
public final class TestBeatDetector {
    private static int checks;
    static void expect(boolean pass,String what){checks++;if(!pass)throw new AssertionError(what);}
    private static BeatIndex.Grid probe(double bpm,double when,double offset,int hz,int length,double gain,int mode){
        Pulse.Envelope profile=new Pulse.Envelope(null,2000);
        ByteBuffer b=ByteBuffer.allocate(4096).order(ByteOrder.LITTLE_ENDIAN);
        Random random=new Random(703);
        byte[] scratch=new byte[16384];
        for(int i=0;i<hz*length&&!profile.full();i++){
            double t=i/(double)hz+(when-offset)*.001;
            double beat=60.0/bpm;
            double local=t-beat*Math.floor(t/beat);
            double amp=Math.cos(2*Math.PI*62*local)*Math.exp(-25*local);
            double hats=(random.nextDouble()*2-1)*Math.exp(-55*(local%(.5*beat)));
            if(mode==1)amp=.49*amp+.10*hats+.08*Math.sin(2*Math.PI*330*t);
            if(mode==2)amp=random.nextDouble()*2-1;
            if(mode==3)amp=Math.sin(2*Math.PI*440*t);
            if(mode==4)amp*=Math.max(0,1.0-i/(double)(hz*length));
            if(mode==5)amp=local<.002?1:0;
            if(mode==6)amp=.6*amp+.30*Math.cos(2*Math.PI*62*(local%(beat*.5)))*Math.exp(-25*(local%(beat*.5)))+.07*Math.sin(2*Math.PI*330*t);
            if(mode==7)amp*=Math.floor(t/beat)%4==0?1:.7;
            b.putShort((short)Math.round(gain*amp*32767));
            if(!b.hasRemaining()||i==hz*length-1){
                b.flip();
                if(!profile.read(b,scratch,hz,1,AudioFormat.ENCODING_PCM_16BIT))throw new AssertionError();
                b.clear();
            }
        }
        return profile.beats(when);
    }

    private static double phaseError(BeatIndex.Grid g,double t){
        double diff=(t-g.phaseMs)/g.periodMs();
        return Math.abs(diff-Math.rint(diff))*g.periodMs();
    }

    private static void pulse(double bpm,double start,double offset,int hz,int length,double gain,int mode){
        BeatIndex.Grid g=probe(bpm,start,offset,hz,length,gain,mode);
        String label=bpm+" BPM desde "+start+" ms, modo "+mode;
        expect(g!=null,"Sin medida "+label);
        expect(Math.abs(g.bpm-bpm)<.25,label+" detectados "+g.bpm);
        expect(g.confidence>0 && g.confidence<=1,label+" confianza "+g.confidence);
        expect(g.phaseMs>=0 && g.phaseMs<g.periodMs(),label+" fase fuera del intervalo");
        double k=Math.ceil((start-offset)*bpm/60000);
        for(int i=0;i<=Math.floor(length*bpm/60);i++){
            double expected=(k+i)*60000/bpm+offset;
            double error=phaseError(g,expected);
            expect(error<17,label+" desfase "+error+" en "+expected);
        }
    }

    private static void consensus(){
        for(long duration:new long[]{-1,0,6000000,19999999,20000000,39999999,40000000,45000001,79999999,80000000,180000000}){
            long[] starts=BeatDetector.windows(duration);
            expect(starts.length==(duration<40000000?1:duration<80000000?2:3),"Número de tramos "+duration);
            long previous=-20000000L;
            for(long start:starts){
                expect(start>=previous+20000000 && start+20000000<=Math.max(duration,20000000L),"Sin superposición");
                previous=start;
            }
        }
        expect(java.util.Arrays.equals(BeatDetector.windows(180000000),new long[]{35000000,80000000,125000000}),"Centros de la pista");
        BeatIndex.Grid a=probe(81,35000,81,16000,20,.75,6);
        BeatIndex.Grid b=probe(81.25,80000,81,44100,20,.3,6);
        BeatIndex.Grid c=probe(162,125000,81,16000,20,.6,7);
        BeatIndex.Grid d=probe(127,35000,72,16000,20,.8,1);
        BeatIndex.Grid silence=probe(80,0,0,16000,20,0,0);
        BeatIndex.Grid noise=probe(120,0,0,16000,20,.9,2);
        expect(a!=null&&b!=null&&c!=null&&d!=null&&silence==null&&noise==null,"Sondas de audio válidas");
        double pair=BeatDetector.consensus(a,b);
        expect(pair>81 && pair<81.25,"Dos tramos compatibles");
        expect(BeatDetector.consensus(a,c,b)==pair,"Mayoría a medio tiempo");
        expect(Math.abs(BeatDetector.consensus(c,c,a)-162)<.2,"Mayoría a tiempo rápido");
        expect(BeatDetector.consensus(silence,c,noise)==c.bpm,"Un tramo claro");
        expect(BeatDetector.consensus(silence,new BeatIndex.Grid(120,0,.50),noise)==0,"No aceptar un solo tramo débil");
        expect(BeatDetector.consensus(a,c)==0,"No promediar octavas");
        expect(BeatDetector.consensus(d,c,a)==0,"Sin mayoría");
        expect(BeatDetector.consensus(silence,noise)==0,"Silencio y ruido");
        expect(BeatDetector.consensus(new BeatIndex.Grid(100,0),new BeatIndex.Grid(103,0))==101.5,"Tolerancia de 3 %");
        expect(BeatDetector.consensus(new BeatIndex.Grid(100,0),new BeatIndex.Grid(103.2,0))==0,"Desacuerdo entre tramos");
    }

    public static void main(String[] args)throws Exception{
        if(args.length>0){
            Pulse.Envelope e=new Pulse.Envelope(null,2000);
            byte[] data=new byte[32768],scratch=new byte[16384];
            int n;
            while((n=System.in.read(data))>0&&!e.full())
                e.read(ByteBuffer.wrap(data,0,n),scratch,22050,1,AudioFormat.ENCODING_PCM_16BIT);
            BeatIndex.Grid grid=e.beats(Double.parseDouble(args[0]));
            if(grid==null)System.out.println("Sin tempo seguro");
            else System.out.printf("%.2f BPM · fase %.2f ms · confianza %.3f%n",grid.bpm,grid.phaseMs,grid.confidence);
            return;
        }
        consensus();
        for(double bpm:new double[]{61,72,80,87,96,103.75,111,118,123,128,134.25,145,151,160,169,180,192}){
            pulse(bpm,0,137,22050,20,.75,0);
            pulse(bpm,247123.35,231,16000,18,.2,1);
            pulse(bpm,101238.1,194,11025,18,.75,5);
        }
        // Comprobar la fase en las dos mitades de un compás, con contratiempos
        // y con un único acento al inicio de cada grupo de cuatro.
        for(int start:new int[]{0,208132,217861}){
            pulse(81,start,183,16000,18,.72,6);
            pulse(81,start,614,44100,18,.15,6);
            pulse(162,start,221,16000,18,.7,0);
            pulse(162,start,201,16000,18,.7,7);
            pulse(174,start,93,44100,18,.4,7);
        }
        BeatIndex.Grid source=new BeatIndex.Grid(162,72,.72,72+60000d/162);
        BeatIndex.Grid slower=source.prefer(81,.5);
        expect(slower.bpm==81 && slower.detectedBpm==162 && slower.scale==.5,"Elección manual");
        expect(Math.abs(slower.phaseMs-source.halfPhaseMs)<1e-8,"Elección de fase acentuada");
        expect(source.bpm==162 && source.scale==1,"Pulso automático intacto");
        expect(new BeatIndex.Grid(81,50).prefer(81,.5).bpm==81,"No dividir la otra ventana dos veces");
        expect(new BeatIndex.Grid(81,533).prefer(162,2).phaseMs<60000d/162,"Fase al duplicar");
        expect(source.prefer(130,.5)==source,"No imponer otra velocidad sin relación binaria");
        expect(source.prefer(324,2)==source,"Fuera de margen");
        pulse(124,0,78,44100,14,.62,1);
        pulse(107,128459.1,73,48000,18,.68,4);
        expect(probe(125,0,0,8000,18,0,0)==null,"Silencio");
        expect(probe(125,0,0,16000,4,.9,0)==null,"Tramo breve");
        expect(probe(125,0,0,16000,18,.9,2)==null,"Ruido sin pulso");
        expect(probe(125,0,0,44100,18,.9,3)==null,"Tono sostenido");
        System.out.println("OK · "+checks+" comprobaciones de tempo, fase y confianza");
    }
}
