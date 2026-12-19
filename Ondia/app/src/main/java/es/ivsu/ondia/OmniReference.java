package es.ivsu.ondia;

import android.content.Context;
import android.content.res.AssetFileDescriptor;
import android.media.*;
import android.net.Uri;
import android.os.SystemClock;
import java.io.*;
import java.nio.*;
import java.nio.file.*;
import java.util.Arrays;

/** Importación voluntaria. El archivo interno contiene solo una muestra PCM y su texto. */
final class OmniReference {
    final float[] samples;
    final String transcript;
    static final int RATE=24000, MAX_SECONDS=120;
    static final String LENGTH="Elige una grabación de al menos 3 segundos y como máximo 2 minutos.";
    static final String BAD="Prueba con un WAV PCM de 16 bits o un M4A sin protección.";
    static final String SILENCE="La grabación está demasiado baja o contiene demasiado silencio.";
    static final String MISMATCH="Escribe solo lo que se oye en este fragmento. Comprueba que no falta ninguna palabra.";
    OmniReference(float[] samples,String transcript){this.samples=samples;this.transcript=transcript;}
    static File target(File root){return new File(root,"propia.pcm");}
    static boolean present(File root){
        File f=target(root);long len=f.length();
        return len>=RATE*3*2 && len<=RATE*10*2+1024 && f.isFile() && !Files.isSymbolicLink(f.toPath());
    }
    static void remove(File root)throws IOException{
        Files.deleteIfExists(target(root).toPath());
        Files.deleteIfExists(new File(root,"propia.part").toPath());
    }
    static OmniReference load(File root)throws IOException {
        if(!present(root))throw new IOException("Falta la muestra de voz.");
        return read(new FileInputStream(target(root)));
    }
    static OmniReference read(InputStream data)throws IOException {
        try(DataInputStream in=new DataInputStream(new BufferedInputStream(data))){
            if(in.readInt()!=0x4F4E4431)throw new IOException(BAD);
            String transcript=in.readUTF();
            int len=in.readInt();
            if(len<3*RATE || len>10*RATE || transcript.length()<8 || transcript.length()>225)
                throw new IOException(BAD);
            float[] samples=new float[len];
            for(int i=0;i<len;i++)samples[i]=in.readShort()/32768f;
            return new OmniReference(samples,transcript);
        }
    }
    /** La escucha y el guardado comparten el mismo PCM. No retenemos el audio largo. */
    static final class Clip {
        final int start;
        final short[] pcm;
        Clip(float[] mono,int start,int end)throws IOException {
            if(start<0 || end>mono.length || end-start<3*RATE || end-start>10*RATE)throw new IOException(LENGTH);
            this.start=start;
            float peak=0;
            double energy=0;
            for(int i=start;i<end;i++){
                float s=mono[i];
                peak=Math.max(peak,Math.abs(s));
                energy+=(double)s*s;
            }
            if(!Float.isFinite(peak))throw new IOException(BAD);
            if(peak<.01 || Math.sqrt(energy/(end-start))<.0025)throw new IOException(SILENCE);
            pcm=new short[end-start];
            float gain=.85f*32767/peak;
            for(int i=0;i<pcm.length;i++)pcm[i]=(short)Math.round(mono[start+i]*gain);
        }
        String transcript(String text)throws IOException {
            String words=text.replaceAll("[\\p{C}\\[\\]<>|]+"," ").replaceAll("\\s+"," ").trim();
            float cps=(float)words.length()*RATE/pcm.length;
            if(words.length()<8 || words.length()>225 || cps<4 || cps>34)throw new IOException(MISMATCH);
            return words;
        }
        void save(File root,String text)throws IOException {
            String words=transcript(text);
            if(!root.isDirectory() && !root.mkdirs())throw new IOException(BAD);
            File tmp=new File(root,"propia.part");
            Files.deleteIfExists(tmp.toPath());
            try {
                try(DataOutputStream out=new DataOutputStream(new BufferedOutputStream(new FileOutputStream(tmp)))){
                    out.writeInt(0x4F4E4431);
                    out.writeUTF(words);out.writeInt(pcm.length);
                    for(short s:pcm)out.writeShort(s);
                }
                Files.move(tmp.toPath(),target(root).toPath(),StandardCopyOption.ATOMIC_MOVE,StandardCopyOption.REPLACE_EXISTING);
            } finally {tmp.delete();}
        }
    }
    static Clip[] fromAudio(Context c,Uri uri)throws IOException {
        if(!"content".equals(uri.getScheme()))throw new IOException(BAD);
        MediaExtractor extractor=new MediaExtractor();
        try(AssetFileDescriptor fd=c.getContentResolver().openAssetFileDescriptor(uri,"r")){
            if(fd==null)throw new IOException(BAD);
            if(fd.getLength()<0)extractor.setDataSource(fd.getFileDescriptor());
            else extractor.setDataSource(fd.getFileDescriptor(),fd.getStartOffset(),fd.getLength());
            for(int i=0;i<extractor.getTrackCount();i++){
                MediaFormat input=extractor.getTrackFormat(i);
                String mime=input.getString(MediaFormat.KEY_MIME);
                if(mime!=null && mime.startsWith("audio/")){
                    extractor.selectTrack(i);
                    // La duración se mide en muestras de audio, incluso si faltan metadatos.
                    return decode(extractor,input,mime).finish();
                }
            }
            throw new IOException(BAD);
        }finally{extractor.release();}
    }
    private static Accumulator decode(MediaExtractor ex,MediaFormat fmt,String mime)throws IOException {
        Accumulator a=new Accumulator();
        if("audio/raw".equals(mime)){
            ByteBuffer data=ByteBuffer.allocate(524288);
            while(true){
                data.clear();int read=ex.readSampleData(data,0);if(read<0)break;
                if(read==0)throw new IOException(BAD);
                data.position(0);data.limit(read);
                a.append(data,fmt);if(!ex.advance())break;
                if(Thread.currentThread().isInterrupted())throw new InterruptedIOException();
            }
            return a;
        }
        if(("audio/mp4a-latm".equals(mime) || "audio/mpeg".equals(mime)) && fmt.containsKey(MediaFormat.KEY_DURATION))
            a.presentationUs=fmt.getLong(MediaFormat.KEY_DURATION);
        MediaCodec codec=MediaCodec.createDecoderByType(mime);
        try{
            codec.configure(fmt,null,null,0);codec.start();
            MediaCodec.BufferInfo info=new MediaCodec.BufferInfo();
            boolean last=false;
            long deadline=SystemClock.elapsedRealtime()+90000;
            long stalled=SystemClock.elapsedRealtime()+15000;
            while(SystemClock.elapsedRealtime()<Math.min(deadline,stalled)){
                if(Thread.currentThread().isInterrupted())throw new InterruptedIOException();
                if(!last){
                    int index=codec.dequeueInputBuffer(5000);
                    if(index>=0){
                        ByteBuffer data=codec.getInputBuffer(index);if(data==null)throw new IOException(BAD);
                        int size=ex.readSampleData(data,0);
                        if(size<0){last=true;codec.queueInputBuffer(index,0,0,0,MediaCodec.BUFFER_FLAG_END_OF_STREAM);}
                        else{codec.queueInputBuffer(index,0,size,ex.getSampleTime(),0);ex.advance();}
                    }
                }
                int out=codec.dequeueOutputBuffer(info,5000);
                if(out>=0){
                    try{
                        if(info.size>0){
                            ByteBuffer data=codec.getOutputBuffer(out);
                            if(data==null)throw new IOException(BAD);
                            data.position(info.offset);data.limit(info.offset+info.size);
                            a.append(data,codec.getOutputFormat(out));
                            stalled=SystemClock.elapsedRealtime()+15000;
                        }
                    }finally{codec.releaseOutputBuffer(out,false);}
                    if((info.flags&MediaCodec.BUFFER_FLAG_END_OF_STREAM)!=0)return a;
                }
            }
            throw new IOException(BAD);
        }finally{codec.release();}
    }
    /** Mezcla y remuestrea por bloques sin cargar el WAV original. Cada muestra de
     * entrada ocupa RATE unidades de tiempo y cada salida ocupa hz. Se conserva
     * la fracción entre bloques para evitar deriva incluso a 44,1 kHz. */
    static final class Accumulator {
        private float[] mono;
        private int frames,hz,count,phase;
        private double area;
        long presentationUs;

        void append(ByteBuffer b,MediaFormat format)throws IOException{
            int rate=format.getInteger(MediaFormat.KEY_SAMPLE_RATE), channels=format.getInteger(MediaFormat.KEY_CHANNEL_COUNT);
            int kind=format.containsKey(MediaFormat.KEY_PCM_ENCODING)?format.getInteger(MediaFormat.KEY_PCM_ENCODING):AudioFormat.ENCODING_PCM_16BIT;
            append(b,rate,channels,kind);
        }
        void append(ByteBuffer b,int rate,int channels,int kind)throws IOException{
            if(Thread.currentThread().isInterrupted())throw new InterruptedIOException();
            if(channels<1 || channels>2 || rate<8000 || rate>192000 || (hz!=0 && hz!=rate))throw new IOException(BAD);
            int bytes;
            switch(kind){
                case AudioFormat.ENCODING_PCM_8BIT:bytes=1;break;
                case AudioFormat.ENCODING_PCM_16BIT:bytes=2;break;
                case AudioFormat.ENCODING_PCM_24BIT_PACKED:bytes=3;break;
                case AudioFormat.ENCODING_PCM_32BIT:
                case AudioFormat.ENCODING_PCM_FLOAT:bytes=4;break;
                default:throw new IOException(BAD);
            }
            int stride=channels*bytes;
            if(b.remaining()%stride!=0)throw new IOException(BAD);
            int incoming=b.remaining()/stride;
            int remaining=MAX_SECONDS*rate-frames;
            if(incoming>remaining){
                // AAC y MP3 pueden completar el último paquete con muestras
                // extra. Solo se omiten si la duración de reproducción cabe.
                if(presentationUs<=0 || presentationUs>MAX_SECONDS*1000000L)throw new IOException(LENGTH);
                int presented=(int)((presentationUs*rate+500000)/1000000);
                if(incoming>presented+rate*65/1000-frames)throw new IOException(LENGTH);
                int keep=Math.max(0,presented-frames);
                b.limit(b.position()+keep*stride);
            }
            if(hz==0){hz=rate;mono=new float[MAX_SECONDS*RATE];}
            frames+=incoming;
            b.order(ByteOrder.LITTLE_ENDIAN);
            while(b.hasRemaining()){
                double sum=0;
                for(int c=0;c<channels;c++){
                    switch(kind){
                        case AudioFormat.ENCODING_PCM_8BIT:sum+=((b.get()&255)-128)/128f;break;
                        case AudioFormat.ENCODING_PCM_16BIT:sum+=b.getShort()/32768f;break;
                        case AudioFormat.ENCODING_PCM_24BIT_PACKED:
                            sum+=((b.getShort()&65535)|(b.get()<<16))/8388608f;break;
                        case AudioFormat.ENCODING_PCM_32BIT:sum+=b.getInt()/2147483648f;break;
                        default:sum+=b.getFloat();
                    }
                }
                if(!Double.isFinite(sum))throw new IOException(BAD);
                double sample=sum/channels;
                int left=RATE;
                while(left>0){
                    int used=Math.min(hz-phase,left);
                    area+=sample*used;
                    phase+=used;left-=used;
                    if(phase==hz){
                        mono[count++]=(float)(area/hz);
                        phase=0;area=0;
                    }
                }
            }
        }
        Clip[] finish()throws IOException {
            if(Thread.currentThread().isInterrupted())throw new InterruptedIOException();
            if(count<3*RATE)throw new IOException(LENGTH);
            OmniSlice.Slice[] selected=OmniSlice.options(mono,RATE,count);
            Clip[] clips=new Clip[selected.length];
            int good=0;
            for(OmniSlice.Slice s:selected){
                if(Thread.currentThread().isInterrupted())throw new InterruptedIOException();
                try{clips[good]=new Clip(mono,s.start,s.end);good++;}
                catch(IOException ex){if(!SILENCE.equals(ex.getMessage()))throw ex;}
            }
            if(good==0)throw new IOException(SILENCE);
            return good==clips.length?clips:Arrays.copyOf(clips,good);
        }
    }
}
