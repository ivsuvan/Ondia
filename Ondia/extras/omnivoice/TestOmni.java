package es.ivsu.ondia;

import android.media.AudioFormat;
import java.io.*;
import java.nio.*;
import java.net.URL;
import java.nio.file.*;
import java.util.Arrays;

public final class TestOmni {
    static int checks;
    static void expect(boolean good){
        if(!good)throw new AssertionError("Prueba "+(checks+1));
        checks++;
    }
    static void downloadTests(File folder)throws Exception{
        OmniPack pack=new OmniPack(folder);
        expect(!pack.ready() && pack.saved()==0);
        for(String url:new String[]{"https://huggingface.co/foo","https://us.aws.cdn.hf.co/file",
                "https://cdn-lfs.huggingface.co:443/a","https://cas-bridge.xethub.hf.co/download"})
            expect(OmniPack.allowed(new URL(url)));
        for(String url:new String[]{"http://huggingface.co/","https://huggingface.co.ejemplo.com/",
                "https://nohf.co/","https://user:pass@huggingface.co/","https://huggingface.co:444/file"})
            expect(!OmniPack.allowed(new URL(url)));
        File broken=new File(folder,OmniRuntime.LM+".part");
        Files.write(broken.toPath(),new byte[120]);
        expect(pack.saved()==120 && !pack.ready());
        expect(!OmniPack.digest(broken,0));
        Thread.currentThread().interrupt();
        try {pack.install(p->{});throw new AssertionError("Aceptó una descarga cancelada");}
        catch(InterruptedIOException expected){expect(Thread.interrupted());}
        expect(pack.saved()==120);
        pack.remove();
        expect(pack.saved()==0 && !pack.ready());
        File link=new File(folder,OmniRuntime.LM);
        Files.createSymbolicLink(link.toPath(),new File(folder,"otro").toPath());
        try {pack.verify();throw new AssertionError("Aceptó un enlace");}
        catch(IOException expected){expect(expected.getMessage().equals(OmniPack.INVALID));}
        Files.delete(link.toPath());
    }
    interface Operation { void run()throws IOException; }
    static void rejected(String reason,Operation f)throws IOException{
        try{f.run();throw new AssertionError("Se esperaba un error de validación");}
        catch(IOException e){expect(reason.equals(e.getMessage()));}
    }
    static void referenceTests(File folder)throws Exception{
        float[] samples=new float[4*24000];
        for(int i=0;i<samples.length;i++)samples[i]=(float)Math.sin(.1*i)*.4f;
        String t="¿Cómo va esa mañana? El siguiente tema va por ti.";
        expect(!OmniReference.present(folder));
        OmniReference.Clip clip=new OmniReference.Clip(samples,0,samples.length);
        clip.save(folder,t);
        expect(OmniReference.present(folder));
        OmniReference read=OmniReference.load(folder);
        expect(t.equals(read.transcript));
        expect(read.samples.length==samples.length);
        for(int i=0;i<samples.length;i++)expect(clip.pcm[i]==read.samples[i]*32768);
        rejected(OmniReference.MISMATCH,()->clip.save(folder,"Hola"));
        expect(t.equals(OmniReference.load(folder).transcript));
        expect(!new File(folder,"propia.part").exists());
        clip.save(folder,t+"  Hola.");
        expect(OmniReference.load(folder).transcript.equals(t+" Hola."));
        longAudio(folder);
        OmniReference.remove(folder);
        expect(!OmniReference.present(folder));
    }
    // Equivalente a un WAV de 21 MB, estéreo de 44,1 kHz. Solo habla al final.
    static void longAudio(File folder)throws Exception{
        OmniReference.Accumulator a=new OmniReference.Accumulator();
        int hz=44100;
        ByteBuffer b=ByteBuffer.allocate(4093*4).order(ByteOrder.LITTLE_ENDIAN);
        for(int frame=0;frame<120*hz;){
            b.clear();
            while(b.hasRemaining() && frame<120*hz){
                short s=frame>=110*hz && frame<118*hz?(short)(14000*Math.sin(.03*frame)):0;
                b.putShort(s).putShort((short)0);
                frame++;
            }
            b.flip();
            a.append(b,hz,2,AudioFormat.ENCODING_PCM_16BIT);
        }
        OmniReference.Clip clip=a.finish()[0];
        expect(clip.start>=100*24000 && clip.start+clip.pcm.length<=120*24000);
        expect(clip.pcm.length>=3*24000 && clip.pcm.length<=10*24000);
        int peak=0;
        for(short s:clip.pcm)peak=Math.max(peak,Math.abs(s));
        expect(Math.abs(peak-27852)<=1);
        // Un solo fotograma estéreo adicional ya supera el límite.
        rejected(OmniReference.LENGTH,()->a.append(ByteBuffer.allocate(4),hz,2,AudioFormat.ENCODING_PCM_16BIT));
        a.presentationUs=120000001;
        rejected(OmniReference.LENGTH,()->a.append(ByteBuffer.allocate(4),hz,2,AudioFormat.ENCODING_PCM_16BIT));
        a.presentationUs=120000000;
        a.append(ByteBuffer.allocate(33*4),hz,2,AudioFormat.ENCODING_PCM_16BIT);
        expect(a.finish()[0].start==clip.start);
        rejected(OmniReference.LENGTH,()->a.append(ByteBuffer.allocate(hz*4),hz,2,AudioFormat.ENCODING_PCM_16BIT));
        expect(OmniReference.load(folder).transcript.endsWith("Hola."));
        String words="Esta es la frase que aparece al final de la grabación. Vamos a escucharla otra vez.";
        clip.save(folder,words);
        OmniReference saved=OmniReference.load(folder);
        expect(saved.transcript.equals(words) && saved.samples.length==clip.pcm.length);
        for(int i=0;i<clip.pcm.length;i++)expect(saved.samples[i]*32768==clip.pcm[i]);
    }
    static void audioTests()throws Exception{
        OmniReference.Accumulator a=new OmniReference.Accumulator();
        ByteBuffer b=ByteBuffer.allocate(3*8000*4).order(ByteOrder.LITTLE_ENDIAN);
        for(int i=0;i<3*8000;i++)b.putFloat((float)Math.sin(.13*i)*.5f);
        b.flip();b.limit(b.limit()-4);
        a.append(b,8000,1,AudioFormat.ENCODING_PCM_FLOAT);
        rejected(OmniReference.LENGTH,()->a.finish());
        b.limit(b.capacity());
        a.append(b,8000,1,AudioFormat.ENCODING_PCM_FLOAT);
        OmniReference.Clip[] options=a.finish();
        expect(options.length==1 && options[0].start==0 && options[0].pcm.length==3*24000);
        OmniReference.Accumulator broken=new OmniReference.Accumulator();
        rejected(OmniReference.BAD,()->broken.append(ByteBuffer.allocate(3),8000,1,AudioFormat.ENCODING_PCM_16BIT));
        rejected(OmniReference.BAD,()->broken.append(ByteBuffer.wrap(new byte[]{0,0,-64,127}),8000,1,AudioFormat.ENCODING_PCM_FLOAT));
        Thread.currentThread().interrupt();
        try {a.finish();throw new AssertionError("Aceptó una selección cancelada");}
        catch(InterruptedIOException expected){expect(Thread.interrupted());}
    }
    public static void main(String[] args)throws Exception{
        File folder=Files.createTempDirectory("ondia-omni").toFile();
        try{downloadTests(folder);referenceTests(folder);audioTests();}
        finally{Files.delete(folder.toPath());}
        if(args.length>0){
            File dir=new File(args[0]);
            for(int i=0;i<2;i++)expect(OmniPack.digest(new File(dir,OmniPack.NAMES[i]),i));
        }
        if(args.length>1){
            OmniReference ref=OmniReference.read(new FileInputStream(args[1]));
            expect(ref.samples.length==102720);
            expect(ref.transcript.equals("Llevo toda la mañana tarareando este estribillo. A ver cuánto te dura a ti."));
        }
        System.out.println("OmniVoice · "+checks+" comprobaciones correctas.");
    }
}
