package es.ivsu.ondia;

import java.io.File;
import java.io.IOException;
import java.io.InterruptedIOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;

/** JNI solo en el proceso de síntesis. No depende de la interfaz de la app. */
final class OmniRuntime {
    static final int RATE=24000;
    static final String LM="omnivoice-base-Q8_0.gguf", CODEC="omnivoice-tokenizer-F32.gguf";
    static { System.loadLibrary("ondia_omni"); }
    private static native float[] speech(byte[] lm,byte[] codec,byte[] words,byte[] attrs,
                                         float[] samples,byte[] transcript,int seed,float pace);
    private static boolean cancelled(){return Thread.currentThread().isInterrupted();}
    private static byte[] utf8(String value){return value.getBytes(StandardCharsets.UTF_8);}

    static byte[] speak(File root,String line,String voice,float pace,float[] sample,String transcript)
            throws IOException {
        int seed;
        String design;
        switch(voice){
            case "lara":design="female, young adult, moderate pitch";seed=17;break;
            case "sofia":design="female, middle-aged, low pitch";seed=213;break;
            case "marcos":design="male, young adult, moderate pitch";seed=67;break;
            case "dario":design="male, middle-aged, low pitch";seed=819;break;
            case "luna":
            case "propia":
                if(sample==null || transcript==null || transcript.isEmpty())throw new IOException("Importa primero tu muestra de voz.");
                design="";seed=42;break;
            default:throw new IOException("Elige una voz de OmniVoice.");
        }
        String text=line.replaceAll("[\\p{C}\\[\\]<>|]+"," ").replaceAll("\\s+"," ").trim();
        if(text.isEmpty() || text.length()>720 || !Float.isFinite(pace))throw new IOException("No se pudo leer este texto.");
        if(cancelled())throw new InterruptedIOException();
        float[] samples=speech(utf8(new File(root,LM).getAbsolutePath()),utf8(new File(root,CODEC).getAbsolutePath()),
                utf8(text),utf8(design),sample,transcript==null?null:utf8(transcript),seed,Math.max(.8f,Math.min(1.2f,pace)));
        if(cancelled())throw new InterruptedIOException();
        if(samples==null || samples.length<RATE/5)throw new IOException("OmniVoice no ha podido generar este audio.");
        return wave(samples);
    }
    private static byte[] wave(float[] pcm)throws IOException {
        int n=pcm.length*2;
        float peak=0f;
        for(float p:pcm) {
            if(!Float.isFinite(p))throw new IOException("OmniVoice ha generado un audio no válido.");
            peak=Math.max(peak,Math.abs(p));
        }
        if(peak<.0005f)throw new IOException("OmniVoice ha devuelto silencio.");
        ByteBuffer b=ByteBuffer.allocate(44+n).order(ByteOrder.LITTLE_ENDIAN);
        b.put(utf8("RIFF")).putInt(n+36).put(utf8("WAVEfmt ")).putInt(16).putShort((short)1)
                .putShort((short)1).putInt(RATE).putInt(RATE*2).putShort((short)2).putShort((short)16)
                .put(utf8("data")).putInt(n);
        float gain=Math.min(5f,.77f/peak)*32767f;
        for(float p:pcm)b.putShort((short)Math.round(p*gain));
        return b.array();
    }
}
