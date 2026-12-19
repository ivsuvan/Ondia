package es.ivsu.ondia;

import android.content.Context;
import android.net.Uri;
import android.os.Handler;
import android.os.Looper;
import com.k2fsa.sherpa.onnx.*;
import java.io.*;
import java.nio.*;
import java.text.Normalizer;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Pattern;
import java.util.concurrent.*;
import org.json.JSONObject;


/** El audio de los modelos locales se produce en memoria en el worker de RadioDJ.
 * La descarga es explícita y no depende del proveedor de OpenAI. */
final class Piper {
    interface Listener {
        void progress(JSONObject state);
        void finished(boolean activate,boolean hd,String message);
    }
    private final VoicePack files;
    private final KokoroPack large;
    private boolean hdAvailable,hdTransfer,usingHD;
    private final Listener listener;
    private final Context app;
    private final Handler ui=new Handler(Looper.getMainLooper());
    private final ExecutorService installer=Executors.newSingleThreadExecutor();
    private volatile boolean closed,abort;
    private volatile Thread task;
    private OfflineTts tts;
    private int percent=-1;
    private boolean removing;
    private String error="";
    private boolean available;

    Piper(Context c,Listener listener) {
        this.app=c.getApplicationContext();
        this.listener=listener;
        files=new VoicePack(new File(app.getFilesDir(),"voz"));
        large=new KokoroPack(new File(app.getFilesDir(),"kokoro"));
        available=files.installed();hdAvailable=large.installed();
    }
    boolean ready(){return available && !(removing && !hdTransfer);}
    boolean readyHD(){return hdAvailable && !(removing && hdTransfer);}
    private static void put(JSONObject obj,String key,Object value){
        try{obj.put(key,value);}catch(org.json.JSONException ignored){}
    }
    JSONObject state(){
        JSONObject o=new JSONObject();
        put(o,"hdInstalled",hdAvailable);put(o,"hdTransfer",hdTransfer);
        put(o,"installed",available);put(o,"percent",percent);
        put(o,"removing",removing);put(o,"error",error);return o;
    }
    void install(Uri uri,boolean delete){install(uri,delete,false);}
    void install(Uri uri,boolean delete,boolean hd){
        if(closed || percent>=0 || delete!=(hd?hdAvailable:available))return;
        hdTransfer=hd;
        abort=false;removing=delete;percent=0;error="";
        listener.progress(state());
        installer.execute(()->{
            task=Thread.currentThread();
            String failure="";
            try{
                if(abort||closed)throw new InterruptedIOException();
                if(delete){
                    synchronized(Piper.this){
                        if(hd==usingHD)unload();
                        if(hd)large.remove();else files.remove();
                        if(hd?large.installed():files.installed())throw new IOException();
                    }
                }
                else{
                    VoicePack.Progress progress=n->{
                        if(!closed && !abort)ui.post(()->{
                            if(!closed && n!=percent && !abort){percent=n;listener.progress(state());}
                        });
                    };
                    if(uri==null){if(hd)large.install(progress);else files.install(progress);}
                    else{
                        try(InputStream in=app.getContentResolver().openInputStream(uri)){
                            if(in==null)throw new IOException();
                            if(hd)large.importFile(in,progress);else files.importFile(in,progress);
                        }
                    }
                }
            }catch(Exception e){
                if(!abort)failure=hd && !delete?"No se pudo instalar Kokoro. Comprueba el espacio disponible o importa el paquete completo v1.0.":uri!=null?"No se reconoce el modelo. Usa el archivo original de voces de Ondia.":
                        delete?"No se pudo borrar el paquete.":"No se pudo instalar la voz. Comprueba la red y el espacio disponible, o importa el paquete.";
            }finally{task=null;Thread.interrupted();}
            boolean ok=hd?large.installed():files.installed();
            final String result=failure;
            if(!closed)ui.post(()->{
                if(closed)return;
                if(hd)hdAvailable=ok;else available=ok;percent=-1;removing=false;error=result;
                listener.progress(state());
                listener.finished(!delete && ok && !abort && result.isEmpty(),hd,
                        !result.isEmpty()?result:abort?"Descarga cancelada.":delete?"Paquete eliminado.":hd?"Kokoro ya está disponible con tres voces.":"Dos voces listas para usar sin conexión.");
            });
        });
    }
    void cancel(){
        if(removing || percent<0)return;
        abort=true;
        Thread t=task;
        if(t!=null)t.interrupt();
    }
    // Liberación en el mismo monitor que la inferencia, nunca en el hilo de la interfaz.
    private synchronized void unload(){
        if(tts!=null){try{tts.release();}finally{tts=null;}}
    }
    void idle(){if(!closed)installer.execute(this::unload);}
    void close(){
        closed=true;cancel();
        installer.execute(this::unload);installer.shutdown();
        ui.removeCallbacksAndMessages(null);
    }
    byte[] render(String line,int speaker,float speed) throws IOException {
        return synth(line,speaker==1?1:0,speed,false);
    }
    static int speaker(String voice){
        return "alex".equals(voice)?KokoroPack.ALEX:"santa".equals(voice)?KokoroPack.SANTA:KokoroPack.DORA;
    }
    byte[] renderKokoro(String line,String voice,float speed) throws IOException {
        return synth(line,speaker(voice),speed,true);
    }
    // Se mantiene un único modelo residente. El cambio de motor y la inferencia
    // se serializan para no duplicar el consumo de memoria.
    private synchronized byte[] synth(String line,int speaker,float speed,boolean hd) throws IOException {
        if(closed || Thread.currentThread().isInterrupted())throw new InterruptedIOException();
        if(tts!=null && usingHD!=hd)unload();
        if(tts==null){
            OfflineTtsConfig cfg=new OfflineTtsConfig();
            if(hd){
                if(!large.installed())throw new IOException();
                OfflineTtsKokoroModelConfig k=cfg.getModel().getKokoro();
                k.setModel(large.model().getAbsolutePath());
                k.setVoices(large.voices().getAbsolutePath());
                k.setDataDir(large.dataDir().getAbsolutePath());
                k.setTokens(large.tokens().getAbsolutePath());
                k.setLang("es");
                k.setDictDir("");k.setLexicon("");
            }else{
                if(!files.installed())throw new IOException();
                OfflineTtsVitsModelConfig v=cfg.getModel().getVits();
                v.setModel(files.model().getAbsolutePath());
                v.setTokens(files.tokens().getAbsolutePath());
                v.setDataDir(files.dataDir().getAbsolutePath());
            }
            cfg.getModel().setNumThreads(hd?Math.min(4,Math.max(2,Runtime.getRuntime().availableProcessors()/2)):2);
            cfg.getModel().setProvider("cpu");
            cfg.setMaxNumSentences(1);
            cfg.setSilenceScale(0.82f);
            usingHD=hd;
            tts=new OfflineTts(null,cfg);
            if(tts.numSpeakers()<=speaker || tts.sampleRate()!=(hd?24000:22050)){
                unload();throw new IOException("Paquete de voz no compatible.");
            }
        }
        if(Thread.currentThread().isInterrupted()||closed)throw new InterruptedIOException();
        Mix mix=new Mix(hd?24000:22050);
        for(Phrase part:phrases(line,speed)){
            if(closed || Thread.currentThread().isInterrupted())throw new InterruptedIOException();
            GeneratedAudio result=tts.generate(part.text,speaker,part.speed);
            if(result.getSampleRate()!=mix.rate)throw new IOException();
            mix.push(result.getSamples(),part.pauseBefore);
        }
        if(Thread.currentThread().isInterrupted()||closed)throw new InterruptedIOException();
        return mix.finish();
    }

    static final class Phrase {
        final String text,raw;
        final float speed;
        final int pauseBefore;
        Phrase(String line,float speed,int gap){
            raw=line;
            this.text=normalize(line);
            this.speed=Math.max(.78f,Math.min(1.28f,speed));
            this.pauseBefore=gap;
        }
    }

    private static final Pattern ABBREV=Pattern.compile(
        "(?iu)(?:^|\\s)(?:(?:\\p{L}\\.){2,}|(?:mr|mrs|ms|dr|dra|sr|sra|srta|prof|dña|feat|ft|vol|op|st|vs|prod|núm|nº|pág|p|ej|art|av|ee|uu|jr)\\.)$");
    private static final Pattern INITIAL=Pattern.compile("(?:^|\\s)\\p{Lu}\\.$");
    private static final Pattern SIDE=Pattern.compile("(?iu)\\b(?:cara|lado|parte|plan|tipo|letra) [A-Z]\\.$");
    private static final Pattern WORD=Pattern.compile("[\\p{L}\\p{N}]");

    // Los títulos y las siglas necesitan conservar su contexto dentro de la misma toma.
    private static List<String> units(String line){
        String s=Normalizer.normalize(line,Normalizer.Form.NFC)
                .replaceAll("[\\p{Cntrl}\\s]+"," ").replaceAll("\\.{3,}","…").trim();
        List<String> result=new ArrayList<>();
        int start=0,depth=0;
        boolean quoted=false;
        for(int i=0;i+2<s.length() && result.size()<9;i++){
            char c=s.charAt(i);
            if(c=='"')quoted=!quoted;
            else if("«“([".indexOf(c)>=0)depth++;
            else if("»”)]".indexOf(c)>=0)depth=Math.max(0,depth-1);
            if(depth!=0 || quoted || s.charAt(i+1)!=' ')continue;
            if("»”\")]".indexOf(c)>=0 && i>start)c=s.charAt(i-1);
            if(".?!…".indexOf(c)<0)continue;
            char next=s.charAt(i+2);
            if(!Character.isUpperCase(next) && !Character.isDigit(next) && "¿¡«“\"(".indexOf(next)<0)continue;
            String part=s.substring(start,i+1);
            if(c=='.' && (ABBREV.matcher(part).find() ||
                    (INITIAL.matcher(part).find() && !SIDE.matcher(part).find())))continue;
            if(!WORD.matcher(part).find())continue;
            result.add(part);
            start=i+2;
        }
        String tail=s.substring(start);
        if(WORD.matcher(tail).find())result.add(tail);
        return result;
    }

    // Fraseo según la intención. Una pregunta da tiempo para pensar y un remate
    // corto se separa de la preparación. El interior de cada idea queda en manos de Piper.
    static List<Phrase> phrases(String line,float speed){
        List<String> parts=units(line);
        List<Phrase> out=new ArrayList<>(parts.size());
        String previous="";
        for(int i=0;i<parts.size();i++){
            String p=parts.get(i);
            boolean closing=i>0 && i==parts.size()-1;
            boolean punch=closing && p.length()<=32 && previous.length()>=25;
            boolean question=p.indexOf('¿')>=0 || p.endsWith("?");
            float pace=1f;
            if(question)pace=.978f;
            else if(punch)pace=.958f;
            else if(p.endsWith("!"))pace=1.023f;
            else if(p.endsWith("…"))pace=.969f;
            else if(closing)pace=.987f;
            else if(p.length()>=64)pace=1.016f;
            else if(p.length()<=18 && parts.size()>1)pace=1.025f;
            int gap=0;
            if(i>0){
                if(previous.endsWith("…"))gap=425;
                else if(previous.endsWith("?"))gap=punch?408:344;
                else if(punch)gap=330;
                else if(previous.endsWith("!"))gap=170;
                else if(previous.length()<20)gap=164;
                else if(previous.length()>=72)gap=307;
                else gap=200+previous.length();
                if(question && !previous.endsWith("?"))gap+=35;
                // Mantener algo de aire incluso con el regulador al máximo.
                gap=Math.round(gap*Math.max(.9f,Math.min(1.12f,1f+(1f-speed)*.48f)));
            }
            out.add(new Phrase(p,pace*speed,gap));
            previous=p;
        }
        return out;
    }

    static final class Mix {
        static final int RATE=22050;
        final int rate;
        Mix(){this(RATE);}
        Mix(int sampleRate){rate=sampleRate;samples=new float[rate*35];}
        private final float[] samples;
        private int pos,tail;
        // El modelo también devuelve ruido muy suave a los lados. Contarlo
        // como parte del silencio sin eliminar consonantes de poco volumen.
        private int quiet(float[] pcm,int from,int step,int available){
            final int frame=rate/500;
            int n=0;
            while(n+frame<=available){
                float power=0;
                for(int i=0;i<frame;i++){
                    float v=pcm[from+step*(n+i)];
                    power+=v*v;
                }
                if(power>frame*.003f*.003f)break;
                n+=frame;
            }
            return n;
        }
        void push(float[] pcm,int pauseBefore) throws IOException {
            if(pcm==null || pcm.length==0 || pauseBefore<0 || pauseBefore>1000)throw new IOException();
            final float floor=.00085f;
            int first=0,last=pcm.length;
            while(first<last && Math.abs(pcm[first])<floor)first++;
            while(last>first && Math.abs(pcm[last-1])<floor)last--;
            if(first==last)throw new IOException();
            // Contabilizar las colas del modelo en la pausa, sin apilarlas.
            int maxLead=rate*50/1000,maxEnd=rate*95/1000;
            int lead=Math.min(first,maxLead),end=Math.min(pcm.length-last,maxEnd);
            int pre=lead+quiet(pcm,first,1,Math.min(last-first,maxLead-lead));
            int gap=Math.max(0,rate*pauseBefore/1000-tail-pre);
            tail=end+quiet(pcm,last-1,-1,Math.min(last-first,maxEnd-end));
            int length=lead+(last-first)+end;
            if(length>samples.length-pos-gap)throw new IOException();
            pos+=gap;
            System.arraycopy(pcm,first-lead,samples,pos,length);
            // Una rampa de 3 ms evita clics cuando el modelo no termina en cero.
            int ramp=Math.min(rate*3/1000,length/2);
            for(int i=0;i<ramp;i++){
                float g=(i+1f)/ramp;
                samples[pos+i]*=g;
                samples[pos+length-i-1]*=g;
            }
            pos+=length;
        }
        byte[] finish() throws IOException {
            return wav(java.util.Arrays.copyOf(samples,pos),rate);
        }
    }
    static String normalize(String s) {
        return Normalizer.normalize(s,Normalizer.Form.NFC)
                .replaceAll("(?iu)\\bD[Jj]\\b","diyéi")
                .replaceAll("(?iu)\\bheavy metal\\b","jevi métal")
                .replaceAll("(?iu)\\bheavy\\b","jevi")
                .replaceAll("(?iu)\\bjazz\\b","yas")
                .replace("…",", ").replace(" · ",", ").replace(" & "," y ")
                .replaceAll("[«»“”]","").replaceAll("[\\p{Cntrl}\\s]+"," ").trim();
    }
    // WAV mono PCM16, con margen para picos y sin realzar el silencio de entrada.
    static byte[] wav(float[] a,int sr) throws IOException{
        if(sr<8000 || sr>96000 || a==null || a.length<sr/6 || a.length>sr*35)throw new IOException();
        float peak=0;int first=-1,last=0;
        for(int i=0;i<a.length;i++){
            float v=Math.abs(a[i]);if(!Float.isFinite(v))throw new IOException();
            peak=Math.max(peak,v);
            if(v>.0035f){if(first<0)first=i;last=i;}
        }
        if(peak<.01f || first<0)throw new IOException();
        first=Math.max(0,first-sr/15);last=Math.min(a.length,last+sr/8);
        int size=(last-first)*2;
        ByteBuffer b=ByteBuffer.allocate(44+size).order(ByteOrder.LITTLE_ENDIAN);
        b.putInt(0x46464952).putInt(36+size).putInt(0x45564157).putInt(0x20746d66);
        b.putInt(16).putShort((short)1).putShort((short)1).putInt(sr).putInt(2*sr);
        b.putShort((short)2).putShort((short)16).putInt(0x61746164).putInt(size);
        float gain=Math.min(2.5f,.91f/peak)*32767f;
        for(int i=first;i<last;i++)b.putShort((short)Math.round(a[i]*gain));
        return b.array();
    }
}
