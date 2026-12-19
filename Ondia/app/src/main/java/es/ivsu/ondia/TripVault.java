package es.ivsu.ondia;

import java.io.*;
import java.util.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;
import org.json.*;
import static es.ivsu.ondia.CollectionStore.put;

/** Los nombres de las carpetas son identificadores internos. No se usa el
 * nombre del viaje ni ningún título como parte de una ruta. Solo al terminar
 * toda la música se publica la sesión. Cada voz se confirma por separado. */
final class TripVault {
    static final String BROKEN="No se ha podido abrir la sesión completa en el móvil.";
    final File root;
    TripVault(File root){this.root=root;}
    static boolean valid(String id){
        return id!=null&&id.matches("[0-9a-f]{8}-(?:[0-9a-f]{4}-){3}[0-9a-f]{12}");
    }
    File folder(String id,boolean partial)throws IOException{
        if(!valid(id))throw new IOException(BROKEN);
        File f=new File(root,id+(partial?".part":""));
        if(Files.isSymbolicLink(f.toPath()))throw new IOException(BROKEN);
        return f;
    }
    File begin(String id)throws IOException{
        if(!root.isDirectory()&&!root.mkdirs())throw new IOException("No se pudo crear la carpeta de sesiones.");
        File f=folder(id,true);
        if(folder(id,false).exists()||!f.mkdir())throw new IOException("No se pudo iniciar la descarga.");
        return f;
    }
    private static void write(File to,JSONObject value)throws IOException{
        File part=new File(to.getParentFile(),to.getName()+".tmp");
        try{
            try(FileOutputStream out=new FileOutputStream(part)){
                out.write(value.toString().getBytes(StandardCharsets.UTF_8));out.getFD().sync();
            }
            Files.move(part.toPath(),to.toPath(),StandardCopyOption.ATOMIC_MOVE,StandardCopyOption.REPLACE_EXISTING);
        }finally{part.delete();}
    }
    private static JSONObject read(File f,long limit)throws IOException{
        if(!f.isFile()||f.length()>limit||Files.isSymbolicLink(f.toPath()))throw new IOException(BROKEN);
        try{return new JSONObject(new String(Files.readAllBytes(f.toPath()),StandardCharsets.UTF_8));}
        catch(JSONException e){throw new IOException(BROKEN);}
    }
    static void remove(File dir)throws IOException{
        if(!dir.exists())return;
        if(!Files.isSymbolicLink(dir.toPath())&&dir.isDirectory()){
            File[] files=dir.listFiles();
            if(files==null)throw new IOException("No se pudo leer la carpeta.");
            for(File f:files)remove(f);
        }
        if(!dir.delete())throw new IOException("No se pudo liberar el espacio ocupado por la sesión.");
    }
    void delete(String id)throws IOException{
        File dir=folder(id,false),trash=folder(id,true);
        remove(trash);
        if(dir.exists()){
            Files.move(dir.toPath(),trash.toPath(),StandardCopyOption.ATOMIC_MOVE);
            remove(trash);
        }
    }
    static final class Data {
        final File dir;
        final String id;
        final LinkedHashMap<String,JSONObject> songs=new LinkedHashMap<>();
        final ArrayList<String> ids=new ArrayList<>();
        final Map<Integer,JSONObject> labels=new HashMap<>();
        final JSONObject blocks=new JSONObject(), clips=new JSONObject(), summary=new JSONObject();
        final JSONArray turns;
        long duration;
        Data(File dir,JSONObject doc)throws IOException{
            this.dir=dir;id=dir.getName();
            JSONArray rows=doc.optJSONArray("songs"),order=doc.optJSONArray("order");
            turns=doc.optJSONArray("turns");
            JSONObject groups=doc.optJSONObject("blocks");
            if(rows==null||order==null||turns==null||order.length()==0||order.length()>TripPlan.LIMIT||
                    !id.equals(doc.optString("id"))||turns.length()>order.length())throw new IOException(BROKEN);
            for(int i=0;i<rows.length();i++){
                JSONObject row=rows.optJSONObject(i);
                if(row==null||row.optString("id").isEmpty())throw new IOException(BROKEN);
                songs.put(row.optString("id"),TripFiles.restore(dir,row));
            }
            int levels=0,lyrics=0,synced=0;
            for(int i=0;i<order.length();i++){
                String key=order.optString(i);
                JSONObject item=songs.get(key);
                if(item==null)throw new IOException(BROKEN);
                ids.add(key);duration+=item.optLong("duration");
                if(item.has("gainDb"))levels++;
                if(item.optBoolean("hasLyrics") && new File(dir,item.optString("tripLyrics")).isFile()){
                    lyrics++;if(item.optBoolean("timedLyrics"))synced++;
                }
                JSONObject b=groups==null?null:groups.optJSONObject(String.valueOf(i));
                if(b!=null){labels.put(i,b);put(blocks,String.valueOf(i),b);}
            }
            int last=-1;
            for(int i=0;i<turns.length();i++){
                int at=turns.optInt(i,-1);
                if(at<=last||at>=ids.size())throw new IOException(BROKEN);
                last=at;
                try{
                    JSONObject clip=read(new File(dir,"dj-"+at+".json"),32768);
                    File audio=new File(dir,"dj-"+at+".audio");
                    if(audio.getName().equals(clip.optString("file"))&&clip.optInt("ms")>0&&
                       audio.isFile()&&audio.length()>0&&audio.length()==clip.optLong("bytes")&&!Files.isSymbolicLink(audio.toPath()))
                        put(clips,String.valueOf(at),clip);
                }catch(IOException missing){/* Puede completarse la voz sin tocar las demás. */}
            }
            int hours=doc.optInt("hours");
            if(hours<1||hours>24||duration<TripPlan.HOUR*hours)throw new IOException(BROKEN);
            put(summary,"id",id);put(summary,"name",doc.optString("name","Viaje"));
            put(summary,"created",doc.optLong("created"));put(summary,"hours",hours);
            put(summary,"duration",duration);put(summary,"tracks",ids.size());put(summary,"unique",songs.size());
            put(summary,"levels",levels);put(summary,"lyrics",lyrics);put(summary,"synced",synced);
            put(summary,"clips",clips.length());put(summary,"expected",turns.length());
            long bytes=0;File[] all=dir.listFiles();
            if(all!=null)for(File f:all)bytes+=f.length();
            put(summary,"size",bytes);
            int skipped=doc.optInt("skipped");put(summary,"skipped",skipped);
            String note=skipped>0?"Pistas sustituidas por falta de acceso: "+skipped+". ":"";
            if(clips.length()<turns.length()){
                try{note+=read(new File(dir,"notice.json"),8192).optString("message");}
                catch(IOException missing){note+="Faltan locuciones. Puedes completarlas sin repetir las anteriores.";}
            }
            put(summary,"error",note.trim());
        }
        JSONArray program(){return TripPlan.program(ids,songs,labels);}
        void storeVoice(int index,JSONObject voice)throws IOException{
            File audio=new File(dir,"dj-"+index+".audio");
            if(!audio.isFile()||audio.length()==0||!audio.getName().equals(voice.optString("file")))throw new IOException(BROKEN);
            put(voice,"bytes",audio.length());
            write(new File(dir,"dj-"+index+".json"),voice);
            put(clips,String.valueOf(index),voice);
        }
        void notice(String text){
            JSONObject doc=new JSONObject();put(doc,"message",text);
            try{write(new File(dir,"notice.json"),doc);}catch(IOException ignored){}
        }
    }
    Data open(String id)throws IOException{
        File dir=folder(id,false);
        return new Data(dir,read(new File(dir,"session.json"),32<<20));
    }
    Data publish(String id,String name,int hours,TripPlan.Result r,JSONArray turns)throws IOException{
        File staging=folder(id,true),finalDir=folder(id,false);
        if(r.ms<TripPlan.HOUR*hours||r.ids.isEmpty()||finalDir.exists())throw new IOException(BROKEN);
        JSONObject doc=new JSONObject(),blocks=new JSONObject();
        for(Map.Entry<Integer,JSONObject> e:r.blocks.entrySet())put(blocks,String.valueOf(e.getKey()),e.getValue());
        JSONArray rows=new JSONArray();
        for(JSONObject track:r.songs.values()){
            TripFiles.restore(staging,track);
            JSONObject safe=new JSONObject();
            for(String key:new String[]{"id","title","artist","album","genre","trackNumber","src","duration","tripAudio","tripArt",
                    "tripLyrics","audioBytes","hasLyrics","timedLyrics","lyricsSource","introMs","gainDb","pulse"})
                if(track.has(key))put(safe,key,track.opt(key));
            rows.put(safe);
        }
        put(doc,"id",id);put(doc,"name",name);put(doc,"hours",hours);put(doc,"created",System.currentTimeMillis());
        put(doc,"songs",rows);put(doc,"order",new JSONArray(r.ids));put(doc,"blocks",blocks);put(doc,"turns",turns);
        put(doc,"skipped",r.skipped);
        write(new File(staging,"session.json"),doc);
        Files.move(staging.toPath(),finalDir.toPath(),StandardCopyOption.ATOMIC_MOVE);
        return open(id);
    }
    JSONArray list(boolean recover){
        List<JSONObject> all=new ArrayList<>();
        File[] dirs=root.listFiles();
        if(dirs!=null)for(File f:dirs){
            String name=f.getName();
            if(recover&&name.endsWith(".part")&&valid(name.substring(0,name.length()-5))){
                try{remove(f);}catch(IOException ignored){}
            }
            if(!valid(name))continue;
            try{all.add(open(name).summary);}
            catch(IOException e){
                JSONObject broken=new JSONObject();
                put(broken,"id",name);put(broken,"name","Sesión incompleta");put(broken,"broken",true);put(broken,"error",BROKEN);
                for(String k:new String[]{"duration","hours","tracks","levels","clips","expected","size","lyrics","synced","created"})put(broken,k,0);
                all.add(broken);
            }
        }
        all.sort((a,b)->Long.compare(b.optLong("created"),a.optLong("created")));
        return new JSONArray(all);
    }
}
