package es.ivsu.ondia;

import android.media.AudioFormat;
import android.media.MediaCodec;
import android.media.MediaExtractor;
import android.media.MediaFormat;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.Arrays;
import java.util.concurrent.CancellationException;
import java.util.function.BooleanSupplier;

/** Ventana de audio mono para el plato. El llamante es dueño del extractor.
 * El decodificador trabaja fuera del hilo de reproducción y del de interfaz. */
final class VinylPcm {
    public final short[] samples;
    public final int sampleRate, startMs;

    VinylPcm(short[] samples,int sampleRate,int startMs){
        this.samples=samples;
        this.sampleRate=sampleRate;
        this.startMs=startMs;
    }

    static VinylPcm decode(MediaExtractor extractor,int centerMs,BooleanSupplier cancelled) throws Exception {
        return decode(extractor,new Window(Math.max(0,centerMs),10000,10000,cancelled));
    }

    static VinylPcm ahead(MediaExtractor extractor,int startMs,BooleanSupplier cancelled) throws Exception {
        return decode(extractor,new Window(Math.max(0,startMs),1800,14000,cancelled));
    }

    static VinylPcm tail(MediaExtractor extractor,int duration,BooleanSupplier cancelled)throws Exception{
        Window window=new Window(Math.max(0,duration-320),12000,750,cancelled);
        window.peakChannel=true;
        return decode(extractor,window);
    }

    private static VinylPcm decode(MediaExtractor extractor,Window window) throws Exception {
        read(extractor,window);
        return window.finish();
    }

    /** Reutiliza el lector PCM para medir una pista sin retener su audio. */
    static int[] measure(MediaExtractor extractor,int durationMs,BooleanSupplier cancelled) throws Exception {
        if(durationMs<1000 || durationMs>600000)return null;
        Window window=new Window(0,0,durationMs,cancelled);
        window.deadline=System.nanoTime()+25000000000L;
        window.energy=new DialEnergy();
        window.peakChannel=true;
        read(extractor,window);
        if(window.rate==0 || window.startUs>150000 || window.count<window.limit*.98)return null;
        return window.energy.bins();
    }

    private static void read(MediaExtractor extractor,Window window) throws Exception {
        window.check();
        for(int i=0;i<extractor.getTrackCount();i++){
            MediaFormat format=extractor.getTrackFormat(i);
            String mime=format.getString(MediaFormat.KEY_MIME);
            if(mime==null||!mime.startsWith("audio/"))continue;
            extractor.selectTrack(i);
            // Dar al códec unos paquetes para recuperar el estado al buscar en MP3.
            if(window.fromUs>150000)extractor.seekTo(window.fromUs-150000,MediaExtractor.SEEK_TO_PREVIOUS_SYNC);
            window.check();
            long first=extractor.getSampleTime();
            if(first<0||first<window.fromUs-2500000L)throw new IOException("No se pudo situar el plato.");
            if("audio/raw".equals(mime))window.raw(extractor,format);
            else window.compressed(extractor,format,mime);
            window.check();
            return;
        }
        throw new IOException("No hay una pista de audio.");
    }

    private static final class Window {
        final long fromUs,untilUs,centerUs;
        final BooleanSupplier cancelled;
        long deadline=System.nanoTime()+8000000000L;
        short[] mono;
        long startUs;
        int count,rate,limit;
        DialEnergy energy;
        boolean peakChannel;

        Window(int centerMs,int beforeMs,int afterMs,BooleanSupplier cancelled){
            centerUs=centerMs*1000L;
            fromUs=Math.max(0,centerUs-beforeMs*1000L);
            untilUs=centerUs+afterMs*1000L;
            this.cancelled=cancelled;
        }
        void check() throws IOException {
            if(Thread.currentThread().isInterrupted()||cancelled.getAsBoolean())throw new CancellationException();
            if(System.nanoTime()-deadline>=0)throw new IOException("Tiempo de lectura agotado.");
        }
        boolean full(){return limit>0&&count==limit;}
        void raw(MediaExtractor ex,MediaFormat format) throws IOException {
            ByteBuffer block=ByteBuffer.allocateDirect(512*1024);
            while(!full()){
                check();
                long time=ex.getSampleTime();
                if(time<0||time>=untilUs)break;
                block.clear();
                int n=ex.readSampleData(block,0);
                if(n<=0)break;
                block.position(0);block.limit(n);
                append(block,format,time);
                if(full()||!ex.advance())break;
            }
        }

        void compressed(MediaExtractor ex,MediaFormat input,String mime) throws IOException {
            MediaCodec codec=MediaCodec.createDecoderByType(mime);
            try{
                codec.configure(input,null,null,0);
                codec.start();
                MediaCodec.BufferInfo info=new MediaCodec.BufferInfo();
                boolean eos=false;
                while(!full()){
                    check();
                    boolean fed=false;
                    if(!eos){
                        int slot=codec.dequeueInputBuffer(0);
                        if(slot>=0){
                            long time=ex.getSampleTime();
                            ByteBuffer buf=codec.getInputBuffer(slot);
                            if(buf==null)throw new IOException("Falta el búfer de entrada.");
                            if(time>=0&&(ex.getSampleFlags()&MediaExtractor.SAMPLE_FLAG_ENCRYPTED)!=0)
                                throw new IOException("Pista de audio protegida.");
                            int size=time<0||time>=untilUs+100000L?-1:ex.readSampleData(buf,0);
                            if(size<0){
                                eos=true;
                                codec.queueInputBuffer(slot,0,0,0,MediaCodec.BUFFER_FLAG_END_OF_STREAM);
                            }else{
                                codec.queueInputBuffer(slot,0,size,time,0);
                                ex.advance();
                            }
                            fed=true;
                        }
                    }
                    // Encolar sin una espera por paquete mientras haya sitio.
                    int out=codec.dequeueOutputBuffer(info,fed?0:2000);
                    if(out<0)continue;
                    try{
                        if(info.size>0&&(info.flags&MediaCodec.BUFFER_FLAG_CODEC_CONFIG)==0){
                            ByteBuffer buf=codec.getOutputBuffer(out);
                            if(buf==null)throw new IOException("Falta el audio descodificado.");
                            buf.position(info.offset);buf.limit(info.offset+info.size);
                            append(buf,codec.getOutputFormat(out),info.presentationTimeUs);
                        }
                    }finally{codec.releaseOutputBuffer(out,false);}
                    if((info.flags&MediaCodec.BUFFER_FLAG_END_OF_STREAM)!=0)break;
                }
            }finally{codec.release();}
        }

        // Usar la marca del primer bloque conservado. A partir de ahí el reloj es
        // el número de muestras para no acumular errores de redondeo entre paquetes.
        void append(ByteBuffer buf,MediaFormat fmt,long pts) throws IOException {
            int hz=fmt.getInteger(MediaFormat.KEY_SAMPLE_RATE);
            int channels=fmt.getInteger(MediaFormat.KEY_CHANNEL_COUNT);
            int encoding=fmt.containsKey(MediaFormat.KEY_PCM_ENCODING)?
                    fmt.getInteger(MediaFormat.KEY_PCM_ENCODING):AudioFormat.ENCODING_PCM_16BIT;
            if(hz<8000||hz>192000||channels<1||channels>16||(rate!=0&&rate!=hz))
                throw new IOException("Canales o frecuencia no compatibles.");
            int bytes;
            switch(encoding){
                case AudioFormat.ENCODING_PCM_8BIT:bytes=1;break;
                case AudioFormat.ENCODING_PCM_16BIT:bytes=2;break;
                case AudioFormat.ENCODING_PCM_24BIT_PACKED:bytes=3;break;
                case AudioFormat.ENCODING_PCM_FLOAT:
                case AudioFormat.ENCODING_PCM_32BIT:bytes=4;break;
                default:throw new IOException("Formato PCM no compatible.");
            }
            int stride=bytes*channels,frames=buf.remaining()/stride;
            buf.order(ByteOrder.LITTLE_ENDIAN);
            if(rate==0){
                if(pts>=untilUs||pts<fromUs-3000000L)throw new IOException("Tiempo de audio inválido.");
                int skip=(int)((Math.max(0,fromUs-pts)*hz+999999L)/1000000L);
                if(skip>=frames)return;
                buf.position(buf.position()+skip*stride);
                frames-=skip;
                rate=hz;
                startUs=pts+skip*1000000L/hz;
                limit=(int)(((untilUs-startUs)*hz+999999L)/1000000L);
                if(energy==null)mono=new short[limit];
            }
            int end=count+Math.min(frames,limit-count);
            while(count<end){
                if((count&4095)==0)check();
                int sum=0,peak=0;
                for(int c=0;c<channels;c++){
                    int old=sum;
                    switch(encoding){
                        case AudioFormat.ENCODING_PCM_8BIT:sum+=((buf.get()&255)-128)<<8;break;
                        case AudioFormat.ENCODING_PCM_16BIT:sum+=buf.getShort();break;
                        case AudioFormat.ENCODING_PCM_24BIT_PACKED:buf.get();sum+=buf.getShort();break;
                        case AudioFormat.ENCODING_PCM_32BIT:sum+=buf.getInt()>>16;break;
                        default:sum+=Math.max(-32768,Math.min(32767,Math.round(buf.getFloat()*32768f)));
                    }
                    if(peakChannel && Math.abs(sum-old)>Math.abs(peak))peak=sum-old;
                }
                // Para detectar silencio no deben anularse dos canales en oposición de fase.
                if(energy==null)mono[count++]=(short)(peakChannel?peak:sum/channels);
                else {
                    energy.add(peak,count,limit);
                    // Una muestra de cada ocho es suficiente para la escala del dial.
                    int skip=Math.min(7,end-count-1);
                    buf.position(buf.position()+skip*stride);
                    count+=1+skip;
                }
            }
        }
        VinylPcm finish() throws IOException {
            if(count<2||startUs>centerUs+50000L||startUs+count*1000000L/rate<centerUs-50000L)
                throw new IOException("El fragmento no contiene el punto de reproducción.");
            return new VinylPcm(full()?mono:Arrays.copyOf(mono,count),rate,(int)((startUs+500)/1000));
        }
    }
}
