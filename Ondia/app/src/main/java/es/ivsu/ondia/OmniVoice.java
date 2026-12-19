package es.ivsu.ondia;

import android.app.*;
import android.content.*;
import android.content.res.Configuration;
import android.net.Uri;
import android.os.*;
import android.view.ContextThemeWrapper;
import android.widget.Toast;
import java.io.*;
import java.util.Arrays;
import java.util.concurrent.atomic.AtomicReference;

/** Acceso de Ondia al modelo opcional de voz en este teléfono. */
final class OmniVoice {
    static final int PICK=18481;
    private static final Uri LICENSE=Uri.parse("https://creativecommons.org/licenses/by-nc/4.0/deed.es");
    private static final AtomicReference<Thread> renderer=new AtomicReference<>();
    private static volatile Task task;
    private static OmniPack pack(Context c){return new OmniPack(OmniService.root(c));}
    // Con useLegacyPackaging el instalador extrae las bibliotecas de la ABI
    // elegida. Solo el proceso de síntesis debe cargar el motor opcional.
    static boolean supported(Context c){
        if(!android.os.Process.is64Bit() || !Arrays.asList(Build.SUPPORTED_64_BIT_ABIS).contains("arm64-v8a"))
            return false;
        String dir=c.getApplicationInfo().nativeLibraryDir;
        if(dir==null || dir.isEmpty())return false;
        File engine=new File(dir,"libondia_omni.so");
        return engine.isFile() && engine.canRead() && engine.length()>0;
    }
    private static final String UNAVAILABLE="OmniVoice requiere Android ARM de 64 bits y una versión de Ondia que incluya el motor local.";
    static boolean installed(Context c){return pack(c).ready();}
    static boolean hasReference(Context c){return OmniReference.present(OmniService.root(c));}
    static void close(){
        Task t=task;
        if(t!=null)t.pause();
        cancelVoice();
    }
    private static void cancelVoice(){
        Thread t=renderer.get();
        if(t!=null)t.interrupt();
    }
    static byte[] render(Context c,String text,String voice,float pace)throws IOException {
        if(!supported(c))throw new IOException(UNAVAILABLE);
        ActivityManager.MemoryInfo info=new ActivityManager.MemoryInfo();
        ActivityManager am=(ActivityManager)c.getSystemService(Context.ACTIVITY_SERVICE);
        if(am!=null){
            am.getMemoryInfo(info);
            if(info.lowMemory || info.availMem<1900000000L)
                throw new IOException("Falta memoria para OmniVoice. Cierra otras aplicaciones.");
        }
        Thread thread=Thread.currentThread();
        if(!renderer.compareAndSet(null,thread))throw new IOException("OmniVoice ya está trabajando.");
        try{
            pack(c).verify();
            if(thread.isInterrupted())throw new InterruptedIOException();
            return OmniService.render(c,text,voice,pace);
        }finally{renderer.compareAndSet(thread,null);}
    }
    static Context themed(Activity a){
        boolean light=(a.getResources().getConfiguration().uiMode & Configuration.UI_MODE_NIGHT_MASK)!=Configuration.UI_MODE_NIGHT_YES;
        try{
            String opt=a.getSharedPreferences("radio",0).getString("options","{}");
            String theme=new org.json.JSONObject(opt).optString("theme","dark");
            if(!theme.equals("system"))light=theme.equals("light");
        }catch(Exception ignored){}
        return new ContextThemeWrapper(a,light?android.R.style.Theme_Material_Light_Dialog_Alert:android.R.style.Theme_Material_Dialog_Alert);
    }
    static boolean alive(Activity a){return !a.isFinishing() && !a.isDestroyed();}
    static void notify(Context c,String msg){Toast.makeText(c.getApplicationContext(),msg,Toast.LENGTH_LONG).show();}
    static void configure(Activity a,Runnable onChange){
        if(!alive(a))return;
        Context c=themed(a);
        if(!supported(a)){
            new AlertDialog.Builder(c).setTitle("OmniVoice").setMessage(UNAVAILABLE+" Puedes conectar el Estudio de voces del Mac.").setPositiveButton("Cerrar",null).show();
            return;
        }
        if(task!=null){progress(a,task);return;}
        OmniPack files=pack(a);
        boolean own=hasReference(a);
        if(!files.ready()){
            long saved=files.saved();
            String more=saved>0?"\n\nConservas "+saved/1000000L+" MB. Puedes continuar la descarga.":"";
            AlertDialog d=new AlertDialog.Builder(c).setTitle("OmniVoice · 1,39 GB")
              .setMessage("Descarga opcional desde Hugging Face. Se recomiendan 8 GB de RAM, wifi y 1,5 GB de espacio libre. Preparar una frase en el móvil puede tardar más de un minuto.\n\nLos pesos de K2-FSA, convertidos por Serveurperso a GGUF, se ofrecen con licencia CC BY-NC 4.0. Solo para uso no comercial."+more)
              .setPositiveButton(saved>0?"Aceptar y seguir":"Aceptar y descargar",(dlg,i)->start(a,onChange,true,null,""))
              .setNegativeButton(saved>0?"Borrar datos":"Cancelar",saved>0?(dlg,i)->deletePrompt(a,onChange,false):null)
              .setNeutralButton("Licencia",null).show();
            d.getButton(AlertDialog.BUTTON_NEUTRAL).setOnClickListener(v->{
                try{a.startActivity(new Intent(Intent.ACTION_VIEW,LICENSE));}
                catch(ActivityNotFoundException unavailable){notify(a,LICENSE.toString());}
            });
            return;
        }
        String[] choices=own?new String[]{"Sustituir mi voz","Borrar mi voz","Borrar modelo y voz"}:
                new String[]{"Importar mi voz","Borrar modelo"};
        new AlertDialog.Builder(c).setTitle("OmniVoice en el móvil")
            .setItems(choices,(dlg,i)->{
                if(i==0)choose(a);
                else deletePrompt(a,onChange,own && i==1);
            }).setNegativeButton("Cerrar",null).show();
    }
    private static void choose(Activity a){
        new AlertDialog.Builder(themed(a)).setTitle("Tu voz de referencia")
            .setMessage("Elige una grabación de hasta 2 minutos con una sola voz, sin música ni ruido. OmniVoice necesita al menos 3 segundos.\n\nOndia elegirá un fragmento en este móvil. Podrás escucharlo antes de transcribirlo. Solo se guardarán el fragmento que elijas y su texto. El original se conserva.")
            .setPositiveButton("Elegir audio",(d,i)->{
                try{a.startActivityForResult(new Intent(Intent.ACTION_GET_CONTENT).setType("audio/*")
                    .addCategory(Intent.CATEGORY_OPENABLE).putExtra(Intent.EXTRA_LOCAL_ONLY,true),PICK);}
                catch(ActivityNotFoundException e){notify(a,"Falta una aplicación para elegir archivos de audio.");}
            }).setNegativeButton("Cancelar",null).show();
    }
    static void save(Activity a,Runnable onChange,OmniReference.Clip clip,String words){
        start(a,onChange,false,clip,words);
    }
    private static void deletePrompt(Activity a,Runnable onChange,boolean onlyVoice){
        String what=onlyVoice?"Se borrarán la copia de tu voz y su transcripción.":
                "Se borrarán los archivos de OmniVoice, la descarga parcial y cualquier referencia de voz.";
        new AlertDialog.Builder(themed(a)).setTitle("Borrar de este móvil")
                .setMessage(what+" Tus archivos originales se conservan.").setNegativeButton("Cancelar",null)
                .setPositiveButton("Borrar",(d,i)->start(a,onChange,false,null,onlyVoice?"voice":"all")).show();
    }
    private static final class Task {
        volatile int percent;
        volatile boolean paused,finished;
        Thread worker;
        final boolean download;
        Task(boolean download){this.download=download;}
        void pause(){paused=true;if(worker!=null)worker.interrupt();}
    }
    private static void progress(Activity a,Task job){
        if(job.finished || !alive(a))return;
        AlertDialog.Builder b=new AlertDialog.Builder(themed(a)).setTitle("OmniVoice").setMessage("Preparando archivos…")
                .setNegativeButton("Ocultar",null);
        if(job.download)b.setPositiveButton("Pausar",(d,i)->job.pause());
        AlertDialog d=b.show();
        Handler ui=new Handler(Looper.getMainLooper());
        Runnable poll=new Runnable(){
            @Override public void run(){
                if(!d.isShowing() || !alive(a))return;
                if(job.finished){d.dismiss();return;}
                if(job.download)d.setMessage(job.paused?"Pausando…":job.percent==99?"Verificando el modelo…":
                        "Descargando y verificando · "+job.percent+" %\nPuedes seguir escuchando música en Ondia.");
                ui.postDelayed(this,450);
            }
        };
        ui.post(poll);
    }
    private static void start(Activity a,Runnable onChange,boolean download,OmniReference.Clip clip,String words){
        if(task!=null){progress(a,task);return;}
        if((download || clip!=null) && !supported(a)){notify(a,UNAVAILABLE);return;}
        Task t=new Task(download);
        task=t;
        Context app=a.getApplicationContext();
        t.worker=new Thread(()->{
            String message;
            try {
                OmniPack files=pack(app);
                if(download){
                    files.install(n->t.percent=n);
                    message="OmniVoice está listo. Elige un perfil en Mi DJ.";
                } else if(clip!=null){
                    if(t.paused)throw new InterruptedIOException();
                    cancelVoice();clip.save(files.root,words);
                    message="Grabación guardada. Elige «Mi voz de referencia» en Mi DJ.";
                } else {
                    cancelVoice();
                    OmniReference.remove(files.root);
                    if("all".equals(words))files.remove();
                    message="Datos borrados de este móvil.";
                }
            }catch(Exception|OutOfMemoryError ex){
                String reason=ex.getMessage();
                if(t.paused && download)message="Descarga en pausa. Puedes continuar más tarde.";
                else if(ex instanceof IOException && (OmniReference.MISMATCH.equals(reason) || OmniPack.INVALID.equals(reason) || (reason!=null && reason.startsWith("Libera al menos 1,5 GB"))))message=reason;
                else message=download?"Descarga interrumpida. Revisa la conexión y el espacio disponible. Puedes reanudarla.":
                        (clip!=null?"No se pudo guardar la voz. Comprueba el espacio disponible.":"No se pudieron borrar todos los archivos.");
            }
            final String result=message;
            t.finished=true;
            a.runOnUiThread(()->{
                if(task==t)task=null;
                if(alive(a))onChange.run();
                notify(app,result);
            });
        },"Ondia-OmniVoice");
        t.worker.start();progress(a,t);
    }
}
