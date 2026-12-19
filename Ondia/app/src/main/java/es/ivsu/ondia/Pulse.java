package es.ivsu.ondia;

import android.content.Context;
import android.content.res.AssetFileDescriptor;
import android.media.AudioFormat;
import android.media.MediaCodec;
import android.media.MediaExtractor;
import android.media.MediaFormat;
import android.net.Uri;
import org.json.JSONObject;

import java.io.File;
import java.nio.ByteBuffer;

/** Clasificación acústica aproximada. Solo en el hilo de análisis, sin escribir audio a disco. */
final class Pulse {
    private static final int SECONDS=9, FPS=100, MAX=SECONDS*FPS;
    private static final String SLOW="ritmo tranquilo", MID="medio tiempo", FAST="ritmo intenso";
    private Pulse(){}

    private static boolean cancelled(long until){
        return Thread.currentThread().isInterrupted() || System.nanoTime()-until>=0;
    }

    static final class Result {
        final String label;
        final float gain;
        final int cue;
        Result(String label,float gain,int cue){this.label=label;this.gain=gain;this.cue=cue;}
    }
    static String inspect(Context context, JSONObject track){
        Result r=measure(context,track);
        return r==null?"":r.label;
    }
    /** Solo para archivos concedidos a Ondia. Una apertura del descriptor, tres
     * tramos acotados, sin enviar la pista ni crear copias de audio en disco. */
    static Result measure(Context context, JSONObject track){
        if(context==null || track==null || !"local".equals(track.optString("src"))
                || Thread.currentThread().isInterrupted())return null;
        String path=track.optString("uri","");
        if(!path.startsWith("content://"))return null;
        return measure(context,Uri.parse(path),track.optLong("duration",0));
    }

    /** La sesión entrega el fichero privado recién copiado, nunca una URL del catálogo. */
    static Result measureFile(Context context,File file,long durationMs){
        if(file==null || !file.isFile() || Thread.currentThread().isInterrupted())return null;
        return measure(context,Uri.fromFile(file),durationMs);
    }

    private static Result measure(Context context,Uri uri,long durationMs){
        final long until=System.nanoTime()+16000000000L;
        WindowSet windows=null;
        try(AssetFileDescriptor file=context.getContentResolver().openAssetFileDescriptor(uri,"r")){
            if(file==null || cancelled(until))return null;
            MediaExtractor extractor=new MediaExtractor();
            try{
                if(file.getDeclaredLength()>=0)
                    extractor.setDataSource(file.getFileDescriptor(),file.getStartOffset(),file.getDeclaredLength());
                else if(file.getStartOffset()==0)extractor.setDataSource(file.getFileDescriptor());
                else return null;
                for(int i=0;i<extractor.getTrackCount() && !cancelled(until);i++){
                    MediaFormat format=extractor.getTrackFormat(i);
                    String mime=format.getString(MediaFormat.KEY_MIME);
                    if(mime==null || !mime.startsWith("audio/"))continue;
                    extractor.selectTrack(i);
                    long duration=format.containsKey(MediaFormat.KEY_DURATION)?
                        format.getLong(MediaFormat.KEY_DURATION):0;
                    if(duration<=0)duration=durationMs*1000L;
                    windows=readWindows(extractor,format,mime,duration,until);
                    break;
                }
            }finally{extractor.release();}
        }catch(Exception unsupported){return null;}
        // Soltar el códec y el descriptor antes de ejecutar el clasificador de voz.
        if(windows==null || Thread.currentThread().isInterrupted())return null;
        float[] input=windows.start.intro();
        int cue=-1;
        if(input!=null && input.length>=TrackLevels.CUE_RATE){
            try{
                int found=VocalCue.detect(context,input);
                if(found>=0 && found<=input.length*1000L/TrackLevels.CUE_RATE)cue=found;
            }catch(Exception | LinkageError unavailable){
                // Conservar ganancia y ritmo aunque falle el detector.
            }
        }
        if(Thread.currentThread().isInterrupted())return null;
        return new Result(windows.label,TrackLevels.gain(windows.start,windows.body,windows.late),cue);
    }

    private static final class WindowSet {
        final TrackLevels.Window start=new TrackLevels.Window(true);
        TrackLevels.Window body,late;
        String label="";
    }

    private static WindowSet readWindows(MediaExtractor extractor,MediaFormat format,String mime,
                                         long duration,long until) throws Exception {
        WindowSet result=new WindowSet();
        final boolean raw="audio/raw".equals(mime);
        final long[] points={0L,duration/3,(duration/10)*7};
        final int count=duration>90000000L?3:duration>30000000L?2:1;
        MediaCodec codec=null;
        try{
            for(int i=0;i<count && !cancelled(until);i++){
                if(i!=0){
                    extractor.seekTo(points[i],MediaExtractor.SEEK_TO_PREVIOUS_SYNC);
                    if(codec!=null)codec.flush();
                }
                if(!raw && codec==null){
                    codec=MediaCodec.createDecoderByType(mime);
                    codec.configure(format,null,null,0);
                    codec.start();
                }
                TrackLevels.Window window=i==0?result.start:new TrackLevels.Window(false);
                Envelope profile=new Envelope(window);
                long deadline=Math.min(until,System.nanoTime()+7500000000L);
                boolean ok=raw?raw(extractor,format,deadline,profile):decode(extractor,codec,deadline,profile);
                if(!ok || !window.hasAudio() || Thread.currentThread().isInterrupted()){
                    if(i==0)return null;
                    break;
                }
                if(i>0 && !window.enough())break;
                if(i==1)result.body=window;
                if(i==2)result.late=window;
                if(i==1 || result.label.isEmpty()){
                    String label=profile.label();
                    if(!label.isEmpty())result.label=label;
                }
            }
        }catch(Exception unsupported){
            if(!result.start.enough())throw unsupported;
        }finally{if(codec!=null)codec.release();}
        // Un primer paquete aislado de una canción larga no es representativo.
        if(duration>5000000L && !result.start.enough())return null;
        return result.start.hasAudio() && !Thread.currentThread().isInterrupted()?result:null;
    }

    private static int encoding(MediaFormat format){
        return format.containsKey(MediaFormat.KEY_PCM_ENCODING)?
            format.getInteger(MediaFormat.KEY_PCM_ENCODING):AudioFormat.ENCODING_PCM_16BIT;
    }

    /** El mezclador necesita ataques cerca de cada transición. Conservamos el
     * tiempo real del primer paquete, que no siempre coincide con seekTo(). */
    static BeatIndex.Grid beats(MediaExtractor extractor,MediaFormat format,String mime,long startUs,long until)
            throws Exception{
        if(startUs>0)extractor.seekTo(startUs,MediaExtractor.SEEK_TO_PREVIOUS_SYNC);
        long firstUs=extractor.getSampleTime();
        if(firstUs<0 || Math.abs(firstUs-startUs)>1500000L || cancelled(until))return null;
        Envelope profile=new Envelope(null,20*FPS);
        MediaCodec codec=null;
        try{
            if("audio/raw".equals(mime)){
                if(!raw(extractor,format,until,profile))return null;
            }else{
                codec=MediaCodec.createDecoderByType(mime);
                codec.configure(format,null,null,0);
                codec.start();
                if(!decode(extractor,codec,until,profile))return null;
            }
        }finally{if(codec!=null)codec.release();}
        return cancelled(until)?null:profile.beats(firstUs/1000.0);
    }

    // Los WAV PCM ya salen decodificados del extractor. Algunos teléfonos
    // carecen de un componente MediaCodec para el tipo audio/raw.
    private static boolean raw(MediaExtractor extractor, MediaFormat format,long until,Envelope profile){
        int rate=format.getInteger(MediaFormat.KEY_SAMPLE_RATE);
        int channels=format.getInteger(MediaFormat.KEY_CHANNEL_COUNT);
        int encoding=encoding(format);
        ByteBuffer pcm=ByteBuffer.allocate(262144);
        byte[] scratch=new byte[16384];
        while(!profile.full()){
            if(profile.enough(until))break;
            pcm.clear();
            int n=extractor.readSampleData(pcm,0);
            if(n<0)break;
            pcm.position(0).limit(n);
            if(!profile.read(pcm,scratch,rate,channels,encoding))return false;
            if(!extractor.advance())break;
        }
        return true;
    }

    private static boolean decode(MediaExtractor extractor, MediaCodec codec,long until,Envelope profile){
        MediaCodec.BufferInfo info=new MediaCodec.BufferInfo();
        byte[] scratch=new byte[16384];
        boolean sentEnd=false, finished=false;
        int rate=0, channels=0, encoding=0;
        while(!finished && !profile.full()){
            if(profile.enough(until))break;
            // Alimentar y drenar por lotes cortos para evitar un tiempo de espera por paquete.
            boolean work=false;
            for(int i=0;i<4 && !sentEnd;i++){
                int index=codec.dequeueInputBuffer(0);
                if(index<0)break;
                ByteBuffer input=codec.getInputBuffer(index);
                if(input==null)return false;
                input.clear();
                int n=extractor.readSampleData(input,0);
                if(n<0){
                    codec.queueInputBuffer(index,0,0,0,MediaCodec.BUFFER_FLAG_END_OF_STREAM);
                    sentEnd=true;
                }else{
                    if((extractor.getSampleFlags()&MediaExtractor.SAMPLE_FLAG_ENCRYPTED)!=0)return false;
                    codec.queueInputBuffer(index,0,n,extractor.getSampleTime(),0);
                    extractor.advance();
                }
                work=true;
            }
            for(int j=0;j<6 && !profile.full();j++){
                int index=codec.dequeueOutputBuffer(info,j==0 && !work?2500:0);
                if(index==MediaCodec.INFO_OUTPUT_FORMAT_CHANGED){rate=0;continue;}
                if(index<0)break;
                try{
                    if(info.size>0 && (info.flags&MediaCodec.BUFFER_FLAG_CODEC_CONFIG)==0){
                        if(rate==0){
                            MediaFormat f=codec.getOutputFormat();
                            rate=f.getInteger(MediaFormat.KEY_SAMPLE_RATE);
                            channels=f.getInteger(MediaFormat.KEY_CHANNEL_COUNT);
                            encoding=encoding(f);
                        }
                        ByteBuffer pcm=codec.getOutputBuffer(index);
                        if(pcm==null)return false;
                        pcm.position(0).limit(info.offset+info.size).position(info.offset);
                        if(!profile.read(pcm,scratch,rate,channels,encoding))return false;
                    }
                    if((info.flags&MediaCodec.BUFFER_FLAG_END_OF_STREAM)!=0){finished=true;break;}
                }finally{codec.releaseOutputBuffer(index,false);}
            }
        }
        return true;
    }

    /** Envuelve en tres bandas la energía de las muestras, con una medida cada 10 ms. */
    static final class Envelope {
        private final TrackLevels.Window window;
        Envelope(){this(null);}
        Envelope(TrackLevels.Window window){this(window,MAX);}
        Envelope(TrackLevels.Window window,int frames){
            this.window=window;
            power=new double[3][frames];
        }
        private final double[][] power;
        private int rate,frame,clock;
        private double dc,lo,hi,alphaDC,alphaLo,alphaHi;
        private double bass,body,air;
        private int inFrame;
        boolean full(){return window!=null?window.full():frame==power[0].length;}
        BeatIndex.Grid beats(double startMs){return BeatDetector.measure(power,frame,FPS,startMs);}
        boolean enough(long until){
            return cancelled(until);
        }

        boolean read(ByteBuffer input,byte[] buf,int hz,int channels,int encoding){
            if(hz<8000 || hz>384000 || channels<1 || channels>16)return false;
            if(window!=null && !window.format(hz))return false;
            if(rate!=hz){
                rate=hz;
                alphaDC=1-Math.exp(-2*Math.PI*24/hz);
                alphaLo=1-Math.exp(-2*Math.PI*155/hz);
                alphaHi=1-Math.exp(-2*Math.PI*2450/hz);
                clock=inFrame=0;
                bass=body=air=dc=lo=hi=0;
            }
            int width;
            switch(encoding){
                case AudioFormat.ENCODING_PCM_8BIT:width=1;break;
                case AudioFormat.ENCODING_PCM_16BIT:width=2;break;
                case AudioFormat.ENCODING_PCM_24BIT_PACKED:width=3;break;
                case AudioFormat.ENCODING_PCM_32BIT:
                case AudioFormat.ENCODING_PCM_FLOAT:width=4;break;
                default:return false;
            }
            int stride=channels*width;
            while(input.remaining()>=stride && !full()){
                if(Thread.currentThread().isInterrupted())return false;
                int length=Math.min(input.remaining(),buf.length);
                length-=length%stride;
                if(length==0)return false;
                input.get(buf,0,length);
                for(int i=0;i<length && !full();i+=stride){
                    double left=sample(buf,i,width,encoding);
                    double right=channels>=2?sample(buf,i+width,width,encoding):left;
                    double center=channels>=3?sample(buf,i+width*2,width,encoding):0;
                    if(window!=null)window.accept(left,right,center,channels);
                    if(frame<power[0].length){
                        // La suma asimétrica se usa solo para ritmo, nunca para nivelar.
                        double x=channels>=2?.56*left+.44*right:left;
                        if(channels>=3)x=.7*x+.3*center;
                        add(x);
                    }
                }
            }
            return true;
        }

        private static double sample(byte[] b,int i,int width,int encoding){
            if(width==2)return ((b[i]&255)|(b[i+1]<<8))/32768.0;
            if(width==1)return ((b[i]&255)-128)/128.0;
            if(width==3)return ((b[i]&255)|((b[i+1]&255)<<8)|(b[i+2]<<16))/8388608.0;
            int bits=(b[i]&255)|((b[i+1]&255)<<8)|((b[i+2]&255)<<16)|(b[i+3]<<24);
            if(encoding!=AudioFormat.ENCODING_PCM_FLOAT)return bits/2147483648.0;
            float v=Float.intBitsToFloat(bits);
            return Float.isFinite(v)?Math.max(-1f,Math.min(1f,v)):0;
        }

        private void add(double x){
            dc+=alphaDC*(x-dc);x-=dc;
            lo+=alphaLo*(x-lo);
            hi+=alphaHi*(x-hi);
            bass+=lo*lo;
            body+=(hi-lo)*(hi-lo);
            air+=(x-hi)*(x-hi);
            inFrame++;
            clock+=FPS;
            if(clock>=rate){
                power[0][frame]=bass/inFrame;
                power[1][frame]=body/inFrame;
                power[2][frame]=air/inFrame;
                frame++;clock-=rate;inFrame=0;
                bass=body=air=0;
            }
        }

        String label(){
            if(frame<4*FPS || Thread.currentThread().isInterrupted())return "";
            int n=frame;
            double[] rms=new double[3];
            double total=0;
            for(int k=0;k<3;k++){
                for(int i=0;i<n;i++)rms[k]+=power[k][i];
                total+=rms[k];
                rms[k]=Math.sqrt(rms[k]/n);
            }
            if(total/n<1e-9)return "";
            int active=0;
            for(int i=0;i<n;i++)if(power[0][i]+power[1][i]+power[2][i] > total/n*.004)active++;
            if(active<Math.min(n/4,120))return "";
            // Los ataques se miden con respecto al nivel local de cada banda. Una
            // remasterización más fuerte no debería cambiar de categoría un tema.
            double[] envelope=new double[n];
            double[] weights={.46,.28,.26};
            for(int k=0;k<3;k++){
                double floor=rms[k]*.13+1e-9;
                double weight=weights[k]*Math.min(1,12*rms[k]/Math.sqrt(total/n));
                double[] p=power[k];
                for(int i=6;i<n;i++){
                    double now=Math.sqrt((p[i]+p[i-1])*.5);
                    double before=Math.sqrt((p[i-2]+p[i-3]+p[i-4]+p[i-5])*.25);
                    if(now>before)envelope[i]+=weight*Math.min(1.7,Math.log((now+floor)/(before+floor)));
                }
            }
            return classify(envelope,rms[2]/Math.sqrt(total/n));
        }
    }

    /** Periodicidad de los ataques, su densidad y el peso relativo de los agudos.
     * El tempo solo orienta. No se publica como una medición de BPM. */
    private static String classify(double[] env,double brightness){
        int n=env.length;
        double mean=0,energy=0;
        for(double e:env){mean+=e;energy+=e*e;}
        mean/=n;
        if(energy/n<.001)return SLOW;
        int peaks=0;
        double threshold=Math.max(.14,1.25*Math.sqrt(energy/n));
        for(int i=6;i<n-1;i++){
            if(env[i]>=threshold && env[i]>=env[i-1] && env[i]>env[i+1]){
                peaks++;i+=7;
            }
        }
        double density=peaks*(double)FPS/n;
        double[] smooth=new double[n];
        for(int i=1;i<n-1;i++)smooth[i]=(.25*env[i-1]+.5*env[i]+.25*env[i+1])-mean;
        double[] correlations=new double[306];
        for(int lag=29;lag<correlations.length;lag++){
            if((lag&31)==0 && Thread.currentThread().isInterrupted())return "";
            double ab=0,aa=0,bb=0;
            for(int i=lag;i<n;i++){
                double a=smooth[i],b=smooth[i-lag];
                ab+=a*b;aa+=a*a;bb+=b*b;
            }
            correlations[lag]=ab/(Math.sqrt(aa*bb)+1e-12);
        }
        int period=0;
        double best=0;
        for(int lag=31;lag<=100;lag++){
            double score=.64*correlations[lag]+.23*near(correlations,lag*2)+.13*near(correlations,lag*3);
            if(score>best){best=score;period=lag;}
        }
        if(period==0 || best<.24){
            if(density<1.9 && brightness<.31)return SLOW;
            if(density>5.6 && brightness>.29)return FAST;
            return MID;
        }
        // La alternancia de bombo y caja suele dar un máximo a la mitad de
        // tempo. Comprobar si el pulso intermedio también es consistente.
        if(period>=62){
            int half=period/2;
            if(correlations[half+1]>correlations[half])half++;
            if(correlations[half]>=.8*best)period=half;
        }
        double tempo=60.0*FPS/period;
        double drive=tempo+Math.max(-5,Math.min(12,(density-2.5)*3))
                +Math.max(-3,Math.min(6,(brightness-.18)*22));
        if(drive<94)return SLOW;
        if(drive>=120)return FAST;
        return MID;
    }

    private static double near(double[] values,int center){
        return Math.max(values[center],Math.max(values[center-1],values[center+1]));
    }
}
