package es.ivsu.ondia;

import android.content.Context;
import android.media.AudioAttributes;
import android.media.AudioFormat;
import android.media.MediaCodec;
import android.media.MediaDataSource;
import android.media.MediaExtractor;
import android.media.MediaFormat;
import android.media.MediaPlayer;
import android.media.PlaybackParams;
import android.net.Uri;
import android.os.Handler;
import android.os.Looper;
import android.os.ParcelFileDescriptor;

import java.io.FileDescriptor;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;

/** Plato sin salida al altavoz local. Conserva los callbacks y el reloj que
 * usan la cabina del DJ, los fundidos y la cola. Nunca se prepara ni arranca
 * el reproductor nativo de la superclase. El decodificador posee el extractor
 * y el códec, mientras que el mezclador solo toca PCM en memoria. */
final class AirPlayer extends MediaPlayer implements AirMixer.Input, SessionGain.Software {
    private interface Source { void open(MediaExtractor ex) throws IOException; }
    private final AirMixer mixer;
    private final Handler owner;
    private final AirPcm pcm=new AirPcm();
    // Compartimos solo la etapa con la interfaz, nunca la URL de origen
    // ni las excepciones del transporte, que pueden llevar credenciales.
    private volatile String stage="abrir el audio";
    String failureStage(){return stage;}
    private Source source;
    private ParcelFileDescriptor fd;
    private Thread worker;
    private volatile boolean released;
    private volatile int generation;
    private boolean ready,playing,eof,finished;
    private int duration,seekMs;
    private float left=1,right=1,speed=1;
    private OnPreparedListener prepared;
    private OnCompletionListener completed;
    private OnErrorListener error;

    AirPlayer(AirMixer mixer){
        Looper looper=Looper.myLooper();
        owner=new Handler(looper==null?Looper.getMainLooper():looper);
        this.mixer=mixer;
        mixer.add(this);
    }

    @Override public void setOnPreparedListener(OnPreparedListener listener){prepared=listener;}
    @Override public void setOnCompletionListener(OnCompletionListener listener){completed=listener;}
    @Override public void setOnErrorListener(OnErrorListener listener){error=listener;}
    @Override public void setWakeMode(Context c,int mode){} // Lo mantiene la sesión Cast.
    @Override public void setAudioAttributes(AudioAttributes ignored){}

    private void checkSource(){
        if(source!=null||released||worker!=null)throw new IllegalStateException();
    }

    @Override public void setDataSource(Context context,Uri uri){
        checkSource();
        Context app=context.getApplicationContext();
        source=ex->ex.setDataSource(app,uri,null);
    }

    @Override public void setDataSource(MediaDataSource stream){
        checkSource();
        source=ex->ex.setDataSource(stream);
    }

    @Override public void setDataSource(FileDescriptor file) throws IOException {
        setDataSource(file,0,-1);
    }

    @Override public void setDataSource(FileDescriptor file,long offset,long length) throws IOException {
        checkSource();
        // Los llamantes cierran el descriptor del asset al terminar este método.
        fd=ParcelFileDescriptor.dup(file);
        source=ex->{
            if(length<0)ex.setDataSource(fd.getFileDescriptor());
            else ex.setDataSource(fd.getFileDescriptor(),offset,length);
        };
    }

    private void closeFd(){
        if(fd!=null)try{fd.close();}catch(IOException ignored){}
        fd=null;
    }

    @Override public void prepareAsync(){
        if(source==null||worker!=null||released)throw new IllegalStateException();
        worker=new Thread(this::decode,"Ondia · Pista Cast");
        worker.start();
    }

    @Override public void release(){
        synchronized(pcm){
            if(released)return;
            released=true;playing=false;
            pcm.notifyAll();
        }
        mixer.remove(this);
        if(worker!=null)worker.interrupt();else closeFd();
        owner.removeCallbacksAndMessages(null);
        prepared=null;completed=null;error=null;
        super.release();
    }

    @Override public void start(){
        synchronized(pcm){
            if(!ready||released)throw new IllegalStateException();
            if(finished)seekTo(0);
            playing=true;
        }
    }
    @Override public void pause(){synchronized(pcm){playing=false;}}
    // MediaPlayer crea TimeProvider en super() y consulta el reloj mediante
    // métodos virtuales antes de inicializar los campos de AirPlayer. En ese
    // instante aún no hay pista ni un búfer sobre el que sincronizar.
    @Override public boolean isPlaying(){
        if(pcm==null)return false;
        synchronized(pcm){return playing;}
    }
    @Override public int getDuration(){
        if(pcm==null)return 0;
        synchronized(pcm){return duration;}
    }
    @Override public int getCurrentPosition(){
        if(pcm==null)return 0;
        synchronized(pcm){
            int pos=seekMs+pcm.positionMs();
            return duration>0?Math.min(duration,pos):pos;
        }
    }
    @Override public void seekTo(int ms){seekTo(ms,SEEK_CLOSEST);}
    @Override public void seekTo(long ms,int mode){
        synchronized(pcm){
            if(!ready||released)throw new IllegalStateException();
            seekMs=(int)Math.max(0,Math.min(ms,duration>0?duration:Integer.MAX_VALUE));
            generation++;pcm.clear();
            eof=finished=false;
            pcm.notifyAll();
        }
    }

    @Override public void setVolume(float l,float r){
        if(pcm==null)return;
        synchronized(pcm){
            // La normalización puede superar 0 dB. El limitador actúa al final.
            left=Float.isFinite(l)?Math.max(0,l):0;
            right=Float.isFinite(r)?Math.max(0,r):0;
        }
    }

    void equalize(String target,AmpSettings amp){
        // Solo la salida de música invoca Sound.tone. La voz y los fondos
        // siguen en su propio plato con su balance y nivel sin ecualizar.
        int[] centers=amp.on?AmpSettings.HZ:new int[]{60,250,1000,4000,16000};
        int[] levels=new int[centers.length];
        for(int i=0;i<centers.length;i++)
            levels[i]=amp.on?100*amp.bands[i]:Sound.gain(target,centers[i]);
        synchronized(pcm){pcm.equalize(centers,levels);}
    }

    @Override public void setPlaybackParams(PlaybackParams params){
        float rate=params.getSpeed();
        if(!(rate>=.70f&&rate<=1.41f))throw new IllegalArgumentException();
        synchronized(pcm){speed=rate;}
    }

    @Override public void mix(float[] out,int frames){
        synchronized(pcm){
            if(!playing||released)return;
            if(pcm.mix(out,frames,left,right,speed,eof)>0)pcm.notifyAll();
            if(eof&&pcm.empty()){
                playing=false;finished=true;
                final int ticket=generation;
                owner.post(()->{
                    if(!released&&ticket==generation&&completed!=null)completed.onCompletion(this);
                });
            }
        }
    }

    private void signalReady(){
        if(ready)return;
        ready=true;
        owner.post(()->{if(!released&&prepared!=null)prepared.onPrepared(this);});
    }

    private void decode(){
        MediaExtractor ex=null;
        try{
            ex=new MediaExtractor();
            try{source.open(ex);}finally{closeFd();}
            if(released)return;
            stage="leer la pista de audio";
            for(int i=0;i<ex.getTrackCount();i++){
                MediaFormat input=ex.getTrackFormat(i);
                String mime=input.getString(MediaFormat.KEY_MIME);
                if(mime==null||!mime.startsWith("audio/"))continue;
                ex.selectTrack(i);
                if(input.containsKey(MediaFormat.KEY_DURATION)){
                    long ms=input.getLong(MediaFormat.KEY_DURATION)/1000;
                    synchronized(pcm){duration=(int)Math.max(0,Math.min(ms,Integer.MAX_VALUE));}
                }
                stage="decodificar el audio";
                produce(ex,input,mime);
                return;
            }
            throw new IOException("No hay una pista de audio.");
        }catch(Exception failure){
            if(!released)owner.post(()->{
                if(!released&&error!=null)error.onError(this,MEDIA_ERROR_UNKNOWN,MEDIA_ERROR_IO);
            });
        }finally{
            closeFd();
            if(ex!=null)try{ex.release();}catch(RuntimeException ignored){}
        }
    }

    private void produce(MediaExtractor ex,MediaFormat input,String mime) throws Exception {
        ByteBuffer raw="audio/raw".equals(mime)?ByteBuffer.allocateDirect(512*1024):null;
        while(!released){
            final int ticket,ms;
            synchronized(pcm){ticket=generation;ms=seekMs;}
            long target=ms*1000L;
            if(ticket!=0)ex.seekTo(Math.max(0,target-150000L),MediaExtractor.SEEK_TO_PREVIOUS_SYNC);
            Writer w=new Writer(ticket,target);
            if(raw==null)compressed(ex,input,mime,w);
            else while(w.active()){
                long time=ex.getSampleTime();
                raw.clear();
                int size=ex.readSampleData(raw,0);
                if(size<=0)break;
                raw.position(0);raw.limit(size);
                w.append(raw,input,input,time);
                if(!w.active()||!ex.advance())break;
            }
            w.finish();
            synchronized(pcm){
                if(!w.active())continue;
                if(pcm.frames()==0&&!ready)throw new IOException("Audio vacío.");
                eof=true;signalReady();
                while(w.active())pcm.wait(); // Permite volver a buscar al final.
            }
        }
    }

    private void compressed(MediaExtractor ex,MediaFormat input,String mime,Writer w) throws Exception {
        MediaCodec codec=MediaCodec.createDecoderByType(mime);
        try{
            codec.configure(input,null,null,0);
            codec.start();
            MediaCodec.BufferInfo info=new MediaCodec.BufferInfo();
            MediaFormat output=null;
            boolean last=false;
            long stalled=0;
            while(w.active()){
                boolean fed=false;
                int id=last?-1:codec.dequeueInputBuffer(0);
                if(id>=0){
                    long time=ex.getSampleTime();
                    ByteBuffer buf=codec.getInputBuffer(id);
                    if(buf==null)throw new IOException("Falta el búfer de entrada.");
                    // El primer paquete de un AAC puede preceder al segundo
                    // cero. Solo el resultado de la lectura señala el final.
                    int size=ex.readSampleData(buf,0);
                    if(size<0){
                        last=true;
                        codec.queueInputBuffer(id,0,0,0,MediaCodec.BUFFER_FLAG_END_OF_STREAM);
                    }else{
                        if((ex.getSampleFlags()&MediaExtractor.SAMPLE_FLAG_ENCRYPTED)!=0)
                            throw new IOException("Pista no disponible.");
                        codec.queueInputBuffer(id,0,size,time,0);
                        ex.advance();
                    }
                    fed=true;
                }
                int slot=codec.dequeueOutputBuffer(info,fed?0:5000);
                if(fed||slot>=0)stalled=0;
                else if(stalled==0)stalled=System.nanoTime();
                else if(System.nanoTime()-stalled>10_000_000_000L)throw new IOException("Decodificador detenido.");
                if(slot==MediaCodec.INFO_OUTPUT_FORMAT_CHANGED)output=codec.getOutputFormat();
                if(slot<0)continue;
                try{
                    if(info.size>0&&(info.flags&MediaCodec.BUFFER_FLAG_CODEC_CONFIG)==0){
                        ByteBuffer buf=codec.getOutputBuffer(slot);
                        if(buf==null)throw new IOException("Falta audio decodificado.");
                        buf.position(info.offset);buf.limit(info.offset+info.size);
                        MediaFormat fmt=output!=null?output:codec.getOutputFormat(slot);
                        w.append(buf,fmt,input,info.presentationTimeUs);
                    }
                }finally{codec.releaseOutputBuffer(slot,false);}
                if((info.flags&MediaCodec.BUFFER_FLAG_END_OF_STREAM)!=0)break;
            }
        }finally{codec.release();}
    }

    /** Convierte mono o estéreo a la frecuencia común. La fracción de muestra
     * se conserva entre paquetes para no desfasar la voz y los dos platos. */
    private final class Writer {
        final int ticket;
        final long target;
        final float[] scratch=new float[2048];
        int n;
        double phase,ratio;
        boolean first=true;
        float previousL,previousR;
        Writer(int generation,long target){ticket=generation;this.target=target;}
        boolean active(){return !released&&ticket==generation;}

        void flush() throws InterruptedException {
            if(n==0)return;
            synchronized(pcm){
                while(active()&&pcm.space()<n)pcm.wait();
                if(active()){
                    pcm.append(scratch,n);
                    if(!ready&&pcm.ready())signalReady();
                }
            }
            n=0;
        }

        void finish() throws InterruptedException {
            if(!first&&active())sample(previousL,previousR);
            flush();
        }

        void sample(float l,float r) throws InterruptedException {
            if(first){first=false;previousL=l;previousR=r;return;}
            while(phase<1){
                scratch[n*2]=previousL+(l-previousL)*(float)phase;
                scratch[n*2+1]=previousR+(r-previousR)*(float)phase;
                if(++n==scratch.length/2)flush();
                phase+=ratio;
            }
            phase-=1;
            previousL=l;previousR=r;
        }

        void append(ByteBuffer buf,MediaFormat fmt,MediaFormat input,long pts) throws Exception {
            int hz=(fmt.containsKey(MediaFormat.KEY_SAMPLE_RATE)?fmt:input).getInteger(MediaFormat.KEY_SAMPLE_RATE);
            int channels=(fmt.containsKey(MediaFormat.KEY_CHANNEL_COUNT)?fmt:input).getInteger(MediaFormat.KEY_CHANNEL_COUNT);
            if(hz<8000||hz>192000||channels<1||channels>16)throw new IOException("Formato no compatible.");
            int encoding=fmt.containsKey(MediaFormat.KEY_PCM_ENCODING)?
                    fmt.getInteger(MediaFormat.KEY_PCM_ENCODING):AudioFormat.ENCODING_PCM_16BIT;
            int bytes;
            switch(encoding){
                case AudioFormat.ENCODING_PCM_8BIT:bytes=1;break;
                case AudioFormat.ENCODING_DEFAULT:
                case AudioFormat.ENCODING_PCM_16BIT:bytes=2;break;
                case AudioFormat.ENCODING_PCM_24BIT_PACKED:bytes=3;break;
                case AudioFormat.ENCODING_PCM_FLOAT:
                case AudioFormat.ENCODING_PCM_32BIT:bytes=4;break;
                default:throw new IOException("Codificación PCM no compatible.");
            }
            ratio=(double)hz/AirPcm.RATE;
            int stride=bytes*channels,frames=buf.remaining()/stride;
            if(first&&target>pts){
                long skip=((target-pts)*hz+999999L)/1000000L;
                if(skip>=frames)return;
                buf.position(buf.position()+(int)skip*stride);
                frames-=skip;
            }
            buf.order(ByteOrder.LITTLE_ENDIAN);
            for(int i=0;i<frames&&active();i++){
                float l=read(buf,encoding),r=channels==1?l:read(buf,encoding);
                if(channels>2){
                    float center=read(buf,encoding)*.7071f;
                    l+=center;r+=center;
                    if(channels>3)buf.position(buf.position()+(channels-3)*bytes);
                }
                sample(l,r);
            }
        }

        float read(ByteBuffer buf,int encoding){
            switch(encoding){
                case AudioFormat.ENCODING_PCM_8BIT:return ((buf.get()&255)-128)/128f;
                case AudioFormat.ENCODING_DEFAULT:
                case AudioFormat.ENCODING_PCM_16BIT:return buf.getShort()/32768f;
                case AudioFormat.ENCODING_PCM_24BIT_PACKED:buf.get();return buf.getShort()/32768f;
                case AudioFormat.ENCODING_PCM_32BIT:return buf.getInt()/2147483648f;
                default:float f=buf.getFloat();return Float.isFinite(f)?Math.max(-1,Math.min(1,f)):0;
            }
        }
    }
}
