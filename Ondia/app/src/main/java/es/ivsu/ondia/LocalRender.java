package es.ivsu.ondia;

import android.content.Context;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.speech.tts.TextToSpeech;
import android.speech.tts.Voice;

import java.io.File;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicLong;

/** Prepara la voz de Android sin pedir foco de audio ni reproducir nada. */
final class LocalRender {
    interface Result { void finished(byte[] audio); }
    private static final String PREFIX="ondia-render-";
    private static final AtomicLong SEQUENCE=new AtomicLong();
    private static final int MAX_BYTES=6*1024*1024;
    private final Handler ui=new Handler(Looper.getMainLooper());
    private final ExecutorService worker=Executors.newSingleThreadExecutor();
    private final Context app;
    private volatile Job active;
    private boolean closed;

    LocalRender(Context context){
        app=context.getApplicationContext();
        worker.execute(()->{
            // Si el proceso anterior desapareció en plena síntesis no llegó a borrar su archivo.
            try{
                File[] files=app.getCacheDir().listFiles((dir,name)->name.startsWith(PREFIX) && name.endsWith(".wav"));
                // Puede haber otra cabina activa preparando una sesión de viaje.
                // Cada síntesis en curso tiene un plazo de 35 s y limpia su propio WAV.
                long stale=System.currentTimeMillis()-10*60*1000L;
                if(files!=null)for(File f:files)if(f.lastModified()<stale)f.delete();
            }catch(RuntimeException ignored){}
        });
    }

    // Las solicitudes y entregas se serializan en el hilo de la interfaz. El motor,
    // el acceso al disco y la mezcla trabajan en un único hilo independiente.
    void render(TextToSpeech tts,Voice chosen,String text,float rate,float pitch,Result result){
        if(closed){ui.post(()->result.finished(null));return;}
        cancel();
        Job job=new Job(tts,chosen,text,rate,pitch,result);
        active=job;
        ui.postDelayed(job.timeout,35000);
        worker.execute(job::start);
    }

    boolean event(String id,boolean success){
        if(id==null || !id.startsWith(PREFIX))return false;
        Job job=active;
        if(job!=null)worker.execute(()->job.accept(id,success));
        return true;
    }

    void cancel(){
        Job job=active;
        if(job==null)return;
        active=null;
        ui.removeCallbacks(job.timeout);
        worker.execute(job::abort);
    }

    void close(){
        if(closed)return;
        cancel();
        closed=true;
        worker.shutdown();
    }

    private final class Job {
        final TextToSpeech tts;
        final Voice voice;
        final String text;
        final float rate,pitch;
        final Result result;
        final Runnable timeout;
        File file;
        String pending;
        List<Piper.Phrase> parts;
        final List<Wave> waves=new ArrayList<>();
        int index,bytes;
        boolean whole;

        Job(TextToSpeech t,Voice v,String s,float r,float p,Result callback){
            tts=t;voice=v;text=s;rate=r;pitch=p;result=callback;
            timeout=()->{if(active==this){cancel();result.finished(null);}};
        }

        void start(){
            if(active!=this)return;
            try{
                parts=Piper.phrases(text,rate);
                if(parts.isEmpty() || tts.setVoice(voice)!=TextToSpeech.SUCCESS)throw new IOException();
                tts.setPitch(pitch);
                whole=parts.size()==1;
                next();
            }catch(Exception e){finish(null);}
        }

        void next() throws IOException{
            if(active!=this)return;
            Piper.Phrase part=parts.get(index);
            tts.setSpeechRate(whole && parts.size()>1?rate:part.speed);
            file=File.createTempFile(PREFIX,".wav",app.getCacheDir());
            if(active!=this){unlink();return;}
            String id=PREFIX+SEQUENCE.incrementAndGet();
            if(tts.synthesizeToFile(whole?text:part.raw,new Bundle(),file,id)!=TextToSpeech.SUCCESS)
                throw new IOException();
            pending=id;
        }

        void accept(String id,boolean success){
            if(active!=this || !id.equals(pending))return;
            pending=null;
            try{
                if(!success || file.length()<45 || file.length()>MAX_BYTES-bytes)throw new IOException();
                byte[] audio=Files.readAllBytes(file.toPath());
                unlink();
                if(whole){finish(audio);return;}
                try{
                    int gap=parts.get(index).pauseBefore;
                    Wave w=new Wave(audio,gap>290?gap-235:0);
                    if(index>0 && !waves.get(0).compatible(w))throw new IOException();
                    bytes+=audio.length;
                    waves.add(w);
                }catch(IOException incompatible){
                    // Los motores con otro formato de salida conservan su propio fraseo.
                    whole=true;waves.clear();bytes=0;index=0;next();return;
                }
                if(++index<parts.size())next();
                else finish(Wave.join(waves));
            }catch(Exception failure){finish(null);}
        }

        void unlink(){if(file!=null){file.delete();file=null;}}
        void abort(){
            if(pending!=null)try{tts.stop();}catch(RuntimeException ignored){}
            pending=null;
            unlink();waves.clear();
        }
        void finish(byte[] audio){
            abort();
            ui.post(()->{
                if(active!=this)return;
                active=null;
                ui.removeCallbacks(timeout);
                result.finished(audio);
            });
        }
    }

    /** Conserva frecuencia y canales. Solo concatena fragmentos de PCM compatibles. */
    static final class Wave {
        final byte[] data;
        final int offset,size,silence,rate,align,bits,format;
        Wave(byte[] audio,int gapMs) throws IOException {
            data=audio;
            ByteBuffer b=ByteBuffer.wrap(audio).order(ByteOrder.LITTLE_ENDIAN);
            if(audio.length<45 || b.getInt(0)!=0x46464952 || b.getInt(8)!=0x45564157)throw new IOException();
            int fmt=-1,start=-1,len=0;
            for(int p=12;p<=audio.length-8;){
                int type=b.getInt(p),n=b.getInt(p+4);
                if(n<0 || n>audio.length-p-8)throw new IOException();
                if(type==0x20746d66 && n>=16)fmt=p+8;
                if(type==0x61746164){start=p+8;len=n;break;}
                p+=8+n+(n&1);
            }
            if(fmt<0 || start<0 || len==0)throw new IOException();
            format=b.getShort(fmt);rate=b.getInt(fmt+4);
            align=b.getShort(fmt+12);bits=b.getShort(fmt+14);
            int channels=b.getShort(fmt+2);
            if(!((format==1 && (bits==8 || bits==16)) || (format==3 && bits==32)) ||
                    rate<8000 || rate>96000 || channels<1 || channels>2 ||
                    align!=channels*bits/8 || len%align!=0)throw new IOException();
            offset=start;size=len;silence=(rate*gapMs/1000)*align;
        }
        boolean compatible(Wave w){
            return format==w.format && align==w.align && rate==w.rate && bits==w.bits;
        }
        static byte[] join(List<Wave> parts) throws IOException{
            Wave first=parts.get(0);
            int length=first.offset;
            for(Wave w:parts)length+=w.silence+w.size;
            if(length>MAX_BYTES)throw new IOException();
            byte[] out=new byte[length+(length&1)];
            System.arraycopy(first.data,0,out,0,first.offset);
            ByteBuffer b=ByteBuffer.wrap(out).order(ByteOrder.LITTLE_ENDIAN);
            b.putInt(4,out.length-8);b.putInt(first.offset-4,length-first.offset);
            int p=first.offset;
            for(Wave w:parts){
                if(w.bits==8)Arrays.fill(out,p,p+w.silence,(byte)128);
                p+=w.silence;
                System.arraycopy(w.data,w.offset,out,p,w.size);
                p+=w.size;
            }
            return out;
        }
    }
}
