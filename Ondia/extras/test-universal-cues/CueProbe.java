package es.ivsu.ondia;

import android.content.Context;
import android.media.MediaMetadata;
import android.os.Handler;
import android.os.Looper;
import java.util.Collections;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;
import java.io.InterruptedIOException;
import org.json.JSONArray;
import org.json.JSONObject;
import static es.ivsu.ondia.UniversalCues.Marks;

public class CueProbe {
    private static int checks;
    private static void check(boolean ok,String name){checks++;if(!ok)throw new AssertionError(name);}
    private static UniversalTrack song(String title,long duration){
        return UniversalTrack.current(new MediaMetadata().put("title",title).put("artist","La Banda")
                .put("duration",String.valueOf(duration)).put("mediaId","id-privado")
                .put("album","disco-privado"));
    }
    private static final String LRC="[00:00.00]La Banda - Sur\n[00:04.00](intro)\n"+
        "[00:14.20]Una estrella\n[00:45.00]Desde el mar\n[02:38.00]Niebla\n[02:42.00]Sal\n"+
        "[02:47.00]Luz\n[02:55.00]♪♫\n[02:58.00]Lyrics by Juan";
    private static JSONObject row(String title,long seconds){
        return new JSONObject().put("artistName","La Banda").put("trackName",title)
                .put("duration",seconds).put("syncedLyrics",LRC);
    }
    private static Marks timing(String text){return UniversalCues.timings(song("Sur",180000),text,0,180000);}
    private static void clock(){
        Marks m=timing(LRC);
        check(m.firstMs==12850,"margen anterior a la primera voz");
        check(m.lastMs>=172100 && m.lastMs<175000,"reservar la frase al completo");
        check(UniversalCues.timings(song("Sur",181400),LRC+"\n[02:59.00]Adiós",0,180000).lastMs==181400,
                "no aprovechar una diferencia de duración como fin instrumental");
        check(m.durationMs==180000 && m.matches(181200) && !m.matches(182000) && !m.matches(0),"misma edición");
        check(timing(LRC+"\n[02:59.00]Adiós").lastMs==180000,"no hablar sobre un tema cantado hasta el fin");
        check(timing(LRC.replace("[02:47.00]Luz","[02:47.00]Hoy vuelvo con toda mi gente que grita a mi lado, que grita hasta el final")).lastMs==180000,
                "frase larga junto al final");
        check(timing(LRC.replace("[02:47.00]Luz","[00:58.00][02:51.00]Luz")).lastMs>=176000,
                "última repetición de un verso");
        check(timing(LRC.replace("[02:47.00]Luz","[02:47.00]<02:48.00>Última <02:56.00>luz")).lastMs>=179000,
                "marca de la última palabra");
        check(timing(LRC.replace("[02:47.00]Luz","[02:47.00]<02:48.00>Última <02:56.00>luz<02:59.10>")).lastMs==180000,
                "cierre de LRC mejorado");
        check(timing(LRC+"\n[offset:+1500]").firstMs==11350,"desfase después de los versos");
        check(timing(LRC+"\n[offset:-1500]").lastMs==m.lastMs+1500,"desfase negativo");
        check(timing("Un fragmento sin reloj\n"+LRC)==Marks.NONE,"fragmento no sincronizado");
        check(timing(LRC.replace("[00:14.20]","[00:00.30]")).firstMs==0,"voz desde el inicio");
        check(timing("Una letra sin tiempos")==Marks.NONE,"sin referencias");
        check(timing("[00:03.00]A\n[00:15.00]B\n[00:22.00]C").lastMs==-1,"desconfiar de la transcripción truncada");
        check(timing("[00:03.00]A\n[00:15.00]B")==Marks.NONE,"pocos datos");
        check(timing(LRC+"\n[09:20.00]Reloj desajustado")==Marks.NONE,"reloj incompatible");
        check(timing("[offset:99999999999999999999999]\n"+LRC)==Marks.NONE,"offset inválido");
        check(LyricCue.firstMs(LRC,0,180000,"La Banda","Sur")==14200,"conservar detector de Ondia");
    }
    private static void versions(){
        UniversalTrack now=song("Sur",180000),next=song("Sur",0);
        JSONArray rows=new JSONArray().put(row("Sur",180));
        check(UniversalCues.pick(now,rows).firstMs==12850,"buscar título y artista");
        check(UniversalCues.pick(next,rows).firstMs==11050,"guarda adicional sin duración en la cola");
        rows.put(row("Sur",210));
        check(UniversalCues.pick(next,rows)==Marks.NONE,"dos ediciones de distinta duración");
        check(UniversalCues.pick(now,rows).firstMs==12850,"resolver edición al sonar");
        check(UniversalCues.pick(now,new JSONArray().put(row("Sur",192)))==Marks.NONE,"otra duración");
        check(UniversalCues.pick(now,new JSONArray().put(row("Sur (Live)",180)))==Marks.NONE,"distinguir directo");
        check(UniversalCues.pick(now,new JSONArray().put(row("Sur",180).put("artistName","Otro")))==Marks.NONE,"distinguir artista");
        JSONArray conflict=new JSONArray().put(row("Sur",180)).put(row("Sur",180).put("syncedLyrics",LRC.replace("00:14","00:24")));
        check(UniversalCues.pick(now,conflict)==Marks.NONE,"marcas contradictorias");
        JSONObject instrumental=row("Sur",180).put("instrumental",true).put("syncedLyrics","").put("plainLyrics","");
        Marks m=UniversalCues.pick(now,new JSONArray().put(instrumental));
        check(m.firstMs==180000 && m.lastMs==0,"instrumental explícita");
        instrumental.put("plainLyrics",JSONObject.NULL).put("syncedLyrics",JSONObject.NULL);
        check(UniversalCues.pick(now,new JSONArray().put(instrumental)).lastMs==0,"instrumental con campos nulos");
        check(UniversalCues.pick(now,new JSONArray().put(instrumental).put(row("Sur",180)))==Marks.NONE,"instrumental dudosa");
    }
    private static Marks read(UniversalCues c,UniversalTrack song,boolean online){
        AtomicReference<Marks> out=new AtomicReference<>();
        c.request(song,online,result->{
            check(Looper.myLooper()==Looper.getMainLooper(),"respuesta en el hilo principal");
            out.set(result);
        });
        check(out.get()==null,"respuesta diferida");
        Handler.until(()->out.get()!=null,"recibir marcas");
        return out.get();
    }
    private static void lookup(){
        Context ctx=new Context();
        AtomicInteger calls=new AtomicInteger();
        UniversalCues c=new UniversalCues(ctx,(server,path)->{
            calls.incrementAndGet();
            check(Looper.myLooper()==null,"trabajo fuera de la interfaz");
            check(server==LrcHttp.LRCLIB && path.equals("search?track_name=Sur&artist_name=La+Banda"),
                    "no enviar id, sesión o álbum");
            return new JSONArray().put(row("Sur",180)).toString();
        });
        try{
            LyricSync sync=LyricSync.shared(ctx);
            UniversalTrack now=song("Sur",180000);
            sync.net=false;
            check(read(c,now,true)==Marks.NONE && calls.get()==0,"respetar ajustes de red");
            sync.net=true;
            check(read(c,now,false)==Marks.NONE && calls.get()==0,"sin consentimiento");
            Handler.advance(46000);
            check(read(c,now,true).firstMs==12850 && calls.get()==1,"obtener marcas");
            check(read(c,now,true).firstMs==12850 && calls.get()==1,"reutilizar en memoria");
            check(read(c,song("https://example.invalid",180000),true)==Marks.NONE && calls.get()==1,"descartar URLs");
            JSONObject library=new JSONObject().put("id","local1").put("src","local").put("artist","La Banda").put("title","Sur")
                    .put("duration",180000).put("stamp","a");
            c.library(Collections.singletonMap("local1",library));
            sync.saved=new LyricSyncStore.Entry();sync.saved.body=LRC;
            ctx.pulse="180000|a|8000";ctx.shift=500;
            Marks local=read(c,now,true);
            check(local.firstMs==6650 && local.lastMs==timing(LRC).lastMs-500,"cruzar letra, desfase y voz detectada");
            check(calls.get()==1,"preferir caché");
            sync.files.custom=LRC.replace("00:14","00:06");
            ctx.pulse="180000|antiguo|0";
            c.library(Collections.singletonMap("local1",library));
            check(read(c,now,true).firstMs==4350,"preferir letra importada e invalidar medida acústica antigua");
            sync.files.custom="";sync.saved.quality=LyricSyncStore.REMOVED;
            c.library(Collections.singletonMap("local1",library));
            check(read(c,now,true)==Marks.NONE && calls.get()==1,"respetar letra eliminada");
            sync.saved=null;
        }finally{c.release();}
    }
    private static void cancellation()throws Exception{
        Context ctx=new Context();
        CountDownLatch begin=new CountDownLatch(2),done=new CountDownLatch(2);
        AtomicInteger callbacks=new AtomicInteger(),calls=new AtomicInteger();
        UniversalCues cues=new UniversalCues(ctx,(server,path)->{
            calls.incrementAndGet();begin.countDown();
            try{Thread.sleep(15000);}catch(InterruptedException e){throw new InterruptedIOException();}
            finally{done.countDown();}
            return "";
        });
        try{
            UniversalTrack a=song("Norte",180000),b=song("Sur",0);
            cues.request(a,true,r->callbacks.incrementAndGet());
            cues.request(b,true,r->callbacks.incrementAndGet());
            cues.request(a,true,r->callbacks.incrementAndGet());
            check(begin.await(2,TimeUnit.SECONDS) && calls.get()==2,"dos trabajos independientes y sin duplicados");
            cues.clear();
            check(done.await(2,TimeUnit.SECONDS),"cancelación de ambos trabajos");
            Handler.advance(10000);
            check(callbacks.get()==0,"no entregar tras el salto");
        }finally{cues.release();}
    }
    public static void main(String[] args)throws Exception{
        Handler.reset();Looper.getMainLooper();
        clock();versions();lookup();cancellation();
        System.out.println("Marcas de voz externas · "+checks+" comprobaciones correctas.");
    }
}
