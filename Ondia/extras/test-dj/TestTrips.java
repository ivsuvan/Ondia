package es.ivsu.ondia;

import java.io.File;
import java.io.IOException;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.*;
import org.json.JSONArray;
import org.json.JSONObject;

/** Viajes reproducibles sin Android, red, proveedores ni datos del usuario.
 * La función Copy simula la lectura de la duración real al guardar cada pista. */
public final class TestTrips {
    private static final long FREE=16L<<30;
    private static final int MINUTE=60_000;
    private static final String PRIVATE="solo-en-la-fuente-de-prueba";
    private static final List<String> QUEUE=Arrays.asList("a","b","c");
    private static int checks;
    private interface Attempt {void run() throws IOException;}
    private static void check(boolean ok,String message){
        if(!ok)throw new AssertionError(message);
        checks++;
    }
    private static void reject(Attempt job,String message){
        try{job.run();throw new AssertionError("Se aceptó "+message);}
        catch(IOException expected){check(!String.valueOf(expected.getMessage()).contains(PRIVATE),message);}
    }
    private static String read(File f)throws IOException{
        return new String(Files.readAllBytes(f.toPath()),StandardCharsets.UTF_8);
    }
    private static void write(File dir,String name,String text)throws IOException{
        Files.write(new File(dir,name).toPath(),text.getBytes(StandardCharsets.UTF_8));
    }
    private static Map<String,JSONObject> songs(int ms){
        Map<String,JSONObject> lib=new LinkedHashMap<>();
        String[] source={"subsonic","remote","local","demo"};
        int n=0;
        for(String id:Arrays.asList("a","b","c","demo")){
            JSONObject song=new JSONObject().put("id",id).put("src",source[n++])
                    .put("title","Canción "+id).put("artist","Intérprete "+id).put("album","Prueba")
                    .put("genre","rock").put("duration",ms).put("size",5000).put("trackNumber",n)
                    .put("uri","content://"+PRIVATE).put("url","https://example.invalid/"+PRIVATE)
                    .put("token",PRIVATE).put("_session",PRIVATE).put("_eleven",PRIVATE);
            lib.put(id,song);
        }
        return lib;
    }
    private static JSONObject prefs(){
        return new JSONObject().put("mode","fixed").put("interval",3).put("enabled",true)
                .put("engine","eleven").put("soul",PRIVATE).put("_eleven",PRIVATE);
    }
    private static TripPlan queue(int hours,int ms,boolean dj)throws IOException{
        return new TripPlan(songs(ms),QUEUE,0,new JSONObject(),Collections.emptySet(),
                Collections.emptyMap(),prefs(),"queue",hours,dj);
    }
    private static JSONObject copied(JSONObject song,int index,int ms){
        return TripFiles.metadata(song,index,5,ms,new Pulse.Result("suave",-2.5f,7200));
    }
    private static TripPlan.Result actual(TripPlan plan,int realMs)throws IOException{
        return plan.download((song,n,time)->copied(song,n,realMs));
    }
    private static void hours()throws IOException{
        final int ms=247_333;
        for(int h=1;h<=24;h++){
            long target=3_600_000L*h;
            TripPlan p=queue(h,ms,true);
            JSONObject estimate=p.estimate(prefs(),FREE);
            int count=(int)((target+ms-1)/ms);
            check(p.target==target && p.hours==h,"horas solicitadas");
            check(estimate.getInt("tracks")==count && estimate.getLong("duration")==ms*(long)count,"duración estimada");
            check(estimate.getBoolean("repeat") && estimate.getInt("unique")==3,"aviso de repetición");
            check(estimate.getInt("expected")==(count+2)/3 && estimate.getBoolean("paid"),"turnos y coste");
            check(!estimate.toString().contains(PRIVATE) && estimate.getString("token").equals(p.token),"presupuesto anónimo");
            Set<String> copies=new HashSet<>();
            TripPlan.Result r=p.download((song,n,time)->{
                check(time==(long)n*ms && copies.add(song.getString("id")),"no descargar dos veces");
                return copied(song,n,ms);
            });
            check(r.ms>=target && r.ms-ms<target && r.ms==(long)count*ms,"último tema completo");
            check(r.ids.equals(p.preview) && r.songs.size()==3 && r.skipped==0,"misma secuencia que la vista previa");
            check(!r.tracks().toString().contains(PRIVATE),"solo datos musicales para el DJ");
        }
        reject(()->queue(0,ms,true),"cero horas");
        reject(()->queue(25,ms,true),"más de un día");
        reject(()->queue(24,1,true),"demasiados fragmentos");
        TripPlan p=queue(1,0,false);
        JSONObject e=p.estimate(prefs(),FREE);
        check(e.getInt("tracks")==18 && e.getInt("expected")==0 && !e.getBoolean("paid"),"música sin DJ y duración desconocida");
        check(p.estimate(prefs(),TripPlan.RESERVE).has("error"),"reserva de espacio");
        check(actual(p,20*MINUTE).ids.size()==3,"ajustar la previsión al medir el audio");
        check(actual(queue(1,60*MINUTE,false),11*MINUTE).ids.size()==6,"ampliar al acortarse las canciones");
        check(actual(queue(1,4*MINUTE,true),75*MINUTE).ms==75*MINUTE,"una sola grabación larga, íntegra");
        reject(()->actual(p,1),"duración real demasiado corta");
    }
    private static void sources()throws IOException{
        Map<String,JSONObject> lib=songs(5*MINUTE);
        Map<String,String> styles=Collections.emptyMap();
        Set<String> fav=new HashSet<>(Arrays.asList("a","c","no-existe"));
        for(String source:new String[]{"library","fav"}){
            TripPlan p=new TripPlan(lib,QUEUE,0,new JSONObject(),fav,styles,prefs(),source,1,true);
            List<String> ids=source.equals("library")?QUEUE:Arrays.asList("a","c");
            check(p.order.size()==ids.size() && p.order.containsAll(ids),"filtrar "+source);
            check(p.estimate(prefs(),FREE).getInt("expected")==4,"mantener frecuencia del DJ en "+source);
            check(actual(p,5*MINUTE).ids.equals(p.preview),"respetar el orden de "+source);
        }
        TripPlan demo=new TripPlan(Collections.singletonMap("demo",lib.get("demo")),QUEUE,0,new JSONObject(),
                fav,styles,prefs(),"library",1,false);
        check(demo.unique==1 && demo.preview.size()==12,"biblioteca de demostración");
        reject(()->new TripPlan(lib,QUEUE,0,new JSONObject(),Collections.emptySet(),styles,prefs(),"fav",1,true),"favoritas vacías");
        reject(()->new TripPlan(lib,Collections.emptyList(),0,new JSONObject(),fav,styles,prefs(),"queue",1,true),"cola vacía");
        TripPlan q=new TripPlan(lib,Arrays.asList("a","b","no-existe","c"),1,new JSONObject(),fav,styles,prefs(),"queue",1,true);
        check(q.order.equals(Arrays.asList("b","c","a")),"cola desde la pista actual, sin identificadores antiguos");
    }
    private static void degradation()throws IOException{
        TripPlan p=queue(1,10*MINUTE,true);
        List<String> attempts=new ArrayList<>();
        TripPlan.Result r=p.download((song,n,time)->{
            attempts.add(song.getString("id"));
            return n==0?null:copied(song,n,n==1?0:10*MINUTE);
        });
        check(attempts.equals(QUEUE) && r.skipped==2,"descartar solo una vez cada pista inaccesible");
        check(r.ids.equals(Collections.nCopies(6,"c")) && r.ms==TripPlan.HOUR,"cubrir el viaje con la pista disponible");
        reject(()->p.download((t,n,time)->null),"ninguna canción accesible");
        reject(()->p.download((t,n,time)->{throw new TripFiles.NoSpace();}),"disco lleno");
        Thread.currentThread().interrupt();
        try{reject(()->p.download((t,n,time)->{throw new AssertionError("Se ignoró la cancelación");}),"cancelación");}
        finally{Thread.interrupted();}
    }
    private static void blocks()throws IOException{
        JSONObject header=new JSONObject().put("label","rock").put("reason","style").put("count",3);
        TripPlan p=new TripPlan(songs(8*MINUTE),QUEUE,0,new JSONObject().put("0",header),
                Collections.emptySet(),Collections.emptyMap(),prefs(),"queue",1,true);
        TripPlan.Result r=actual(p,8*MINUTE);
        check(r.ids.size()==8 && r.blocks.size()==3,"repetir las tandas de la cola");
        check(r.blocks.get(6).getInt("count")==2 && header.getInt("count")==3,"adaptar solo la última cabecera");
        check(r.tracks().getJSONObject(0).getJSONObject("block").getString("label").equals("rock"),"conservar el estilo");
        check(r.tracks().getJSONObject(1).getBoolean("inBlocks") && !r.tracks().getJSONObject(1).has("block"),"interior de la tanda");
        int count=RadioDJ.tapeCount(prefs(),r.tracks(),p.seed);
        check(count==3 && p.estimate(prefs(),FREE).getInt("expected")==count,"proyectar también las tandas repetidas");
        TripPlan.Result skipped=p.download((song,n,time)->n==1?null:copied(song,n,8*MINUTE));
        check(skipped.skipped==1 && skipped.blocks.isEmpty() && skipped.ms>=TripPlan.HOUR,"retirar las cabeceras obsoletas");
    }
    private static String uuid(){return UUID.randomUUID().toString();}
    private static void folders(TripVault vault,File sandbox)throws IOException{
        String id=uuid();
        for(String bad:new String[]{"","..","../"+id,"/"+id,id+".part",id+"/m0.audio",id+"x"}){
            check(!TripVault.valid(bad),"carpeta no válida");
            reject(()->vault.folder(bad,false),"ruta fuera de la sesión");
            reject(()->vault.delete(bad),"borrado fuera de la sesión");
        }
        check(TripVault.valid(id),"UUID interno");
        File partial=vault.begin(id);
        write(partial,"m0.audio","pista");
        reject(()->vault.begin(id),"doble descarga");
        reject(()->vault.publish(id,"A medias",1,new TripPlan.Result(),new JSONArray()),"música incompleta");
        check(vault.list(false).length()==0 && partial.exists(),"descarga invisible antes de finalizar");
        write(vault.root,"ajeno.part","conservar");
        check(vault.list(true).length()==0 && !partial.exists(),"recuperar tras cierre durante la descarga");
        check(new File(vault.root,"ajeno.part").exists(),"no eliminar otros archivos");
        if(!System.getProperty("os.name").startsWith("Windows")){
            File foreign=new File(sandbox,"vecino");
            Files.createDirectories(foreign.toPath());
            write(foreign,"original","intacto");
            File link=new File(vault.root,id);
            Files.createSymbolicLink(link.toPath(),foreign.toPath());
            reject(()->vault.open(id),"enlace a otra carpeta");
            reject(()->vault.delete(id),"eliminar destino de un enlace");
            Files.delete(link.toPath());
            Files.createSymbolicLink(new File(vault.root,id+".part").toPath(),foreign.toPath());
            vault.list(true);
            check("intacto".equals(read(new File(foreign,"original"))),"no seguir enlaces al recuperar");
        }
    }

    private static void saveVoice(TripVault.Data data,int at,String text)throws IOException{
        String name="dj-"+at+".audio";
        write(data.dir,name,text);
        data.storeVoice(at,new JSONObject().put("file",name).put("ms",3800)
                .put("text",text).put("label","Tanda de rock"));
    }
    private static List<Integer> missing(TripVault.Data data){
        List<Integer> indices=new ArrayList<>();
        for(int i=0;i<data.turns.length();i++){
            int at=data.turns.getInt(i);
            if(!data.clips.has(String.valueOf(at)))indices.add(at);
        }
        return indices;
    }
    private static void voices(TripVault vault,TripVault.Data data)throws IOException{
        check(missing(data).equals(Arrays.asList(0,2,4)),"plan original de intervenciones");
        reject(()->data.storeVoice(0,new JSONObject().put("file","dj-0.audio")),"voz sin archivo");
        saveVoice(data,0,"Primera locución");
        saveVoice(data,4,"Última locución");
        write(data.dir,"dj-2.audio","sin confirmar");
        reject(()->data.storeVoice(2,new JSONObject().put("file","../dj-2.audio")),"nombre de voz inválido");
        data.notice("Falta una locución");
        TripVault.Data retry=vault.open(data.id);
        check(retry.summary.getInt("expected")==3 && retry.summary.getInt("clips")==2,"conservar las voces terminadas");
        check(retry.summary.getString("error").contains("Falta una locución"),"aviso hasta completar la sesión");
        check(missing(retry).equals(Collections.singletonList(2)),"omitir las intervenciones ya guardadas");
        for(int index:missing(retry))saveVoice(retry,index,"Segunda locución");
        TripVault.Data restored=new TripVault(vault.root).open(data.id);
        check(missing(restored).isEmpty() && restored.summary.getString("error").isEmpty(),"sesión completada al reintentar");
        check("Primera locución".equals(read(new File(data.dir,"dj-0.audio"))),"no sobrescribir la primera voz");
        check(restored.clips.getJSONObject("4").getString("text").equals("Última locución"),"asociar por posición aunque se repita la canción");
        write(data.dir,"dj-2.audio","corte");
        write(data.dir,"dj-4.json","{");
        TripVault.Data damaged=vault.open(data.id);
        check(missing(damaged).equals(Arrays.asList(2,4)) && damaged.duration==TripPlan.HOUR,"fallo de voz independiente del audio musical");
    }
    private static void recovery(TripVault vault)throws IOException{
        String id=uuid();
        File tmp=vault.begin(id);
        String timed="[00:07.20]Una letra de prueba";
        TripPlan.Result music=queue(1,10*MINUTE,true).download((src,n,time)->{
            JSONObject row=copied(src,n,10*MINUTE);
            write(tmp,"m"+n+".audio","pista");
            if(n<2){
                String file="m"+n+".lrc";
                write(tmp,file,n==0?timed:"Letra sin marcas");
                row.put("tripLyrics",file).put("hasLyrics",true).put("timedLyrics",n==0).put("lyricsSource","Local");
            }
            if(n==0){write(tmp,"m0.jpg","foto");row.put("tripArt","m0.jpg");}
            // Aunque el origen tuviera campos de sesión, no pertenecen al archivo sin conexión.
            return row.put("url",PRIVATE).put("uri",PRIVATE).put("token",PRIVATE).put("_eleven",PRIVATE).put("soul",PRIVATE);
        });
        music.blocks.put(0,new JSONObject().put("label","rock").put("reason","style").put("count",3));
        String name="Tren a León / 100 %";
        vault.publish(id,name,1,music,new JSONArray().put(0).put(2).put(4));
        check(!tmp.exists() && vault.list(true).length()==1,"publicar solo al terminar");
        reject(()->vault.begin(id),"sobrescribir una sesión publicada");
        TripVault.Data d=new TripVault(vault.root).open(id);
        JSONObject summary=d.summary;
        check(d.id.equals(id) && name.equals(summary.getString("name")),"nombre visible separado de la carpeta");
        check(summary.getInt("tracks")==6 && summary.getInt("unique")==3 && summary.getLong("duration")==TripPlan.HOUR,"resumen por posición");
        check(summary.getInt("levels")==6 && summary.getInt("lyrics")==4 && summary.getInt("synced")==2,"letras ausentes, planas y sincronizadas");
        check(summary.getLong("size")>0 && d.labels.get(0).getInt("count")==3,"espacio ocupado y tandas recuperadas");
        String manifest=read(new File(d.dir,"session.json"));
        for(String json:new String[]{manifest,d.program().toString(),CollectionStore.encode(d.songs,true),summary.toString()})
            check(!json.contains(PRIVATE) && !json.contains("file:") && !json.contains(vault.root.getPath()),"sin credenciales ni rutas de origen");
        for(JSONObject track:d.songs.values()){
            File audio=new File(URI.create(track.getString("uri")));
            check("local".equals(track.getString("src")) && audio.getParentFile().equals(d.dir) && "pista".equals(read(audio)),"reproducir la copia privada");
            check(track.getInt("introMs")==7200 && Math.abs(track.getDouble("gainDb")+2.5)<.01,"nivel e inicio de voz locales");
        }
        check(timed.equals(TripFiles.lyrics(d.songs.get("a")).getString("text")),"recuperar la letra sin servidor");
        check(Arrays.equals(TripFiles.cover(d.songs.get("a")),"foto".getBytes(StandardCharsets.UTF_8)),"carátula sin red");
        voices(vault,d);
        Files.delete(new File(d.dir,"m0.lrc").toPath());
        check(vault.open(id).summary.getInt("synced")==0,"seguir escuchando música si se pierde una letra");
        for(JSONObject bad:new JSONObject[]{
                new JSONObject(manifest).put("id",uuid()),new JSONObject(manifest).put("hours",2),
                new JSONObject(manifest).put("turns",new JSONArray().put(2).put(2)),
                new JSONObject(manifest).put("turns",new JSONArray().put(6)),
                new JSONObject(manifest).put("order",new JSONArray().put("fuera"))}){
            write(d.dir,"session.json",bad.toString());
            reject(()->vault.open(id),"manifiesto inconsistente");
        }
        write(d.dir,"session.json",manifest);
        write(d.dir,"m0.audio","x");
        reject(()->vault.open(id),"audio truncado");
        check(vault.list(true).getJSONObject(0).optBoolean("broken"),"sesión dañada identificable");
        vault.delete(id);
        check(!d.dir.exists() && vault.list(false).length()==0,"eliminar sin afectar otros archivos");
    }
    public static void main(String[] args)throws Exception{
        hours();sources();degradation();blocks();
        File sandbox=Files.createTempDirectory("Ondia pruebas de viaje ").toFile();
        try{
            TripVault vault=new TripVault(new File(sandbox,"Música #1"));
            folders(vault,sandbox);
            recovery(vault);
        }finally{TripVault.remove(sandbox);}
        System.out.println("Viajes · "+checks+" comprobaciones de planificación, recuperación y privacidad.");
    }
}
