package es.ivsu.ondia;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;
import org.json.JSONArray;
import org.json.JSONObject;

/** Fixtures sintéticos de BackupPayload.encode de iOS y del exportador real de Mac. */
public final class PortableProbe {
    private static JSONObject track(JSONObject root,String kind)throws Exception{
        JSONArray rows=root.getJSONArray("tracks");
        for(int i=0;i<rows.length();i++){
            JSONObject row=rows.getJSONObject(i);
            if(kind.equals(row.getString("src")))return row;
        }
        throw new AssertionError("Falta la fuente "+kind);
    }
    private static boolean contains(JSONArray ids,String id)throws Exception{
        for(int i=0;i<ids.length();i++)if(id.equals(ids.getString(i)))return true;
        return false;
    }
    private static JSONObject pending(RadioService service)throws Exception{
        String raw=service.getSharedPreferences("radio",0).getString("backupLocal","[]");
        JSONArray waiting=new JSONArray(raw);
        assert waiting.length()==1;
        return waiting.getJSONObject(0);
    }
    private static JSONObject exported(RadioService service)throws Exception{
        byte[] file=BackupPlan.export(service,new BackupPlan.Snapshot(service.store),Probe.password);
        return new JSONObject(new String(BackupCodec.decrypt(file,Probe.password),StandardCharsets.UTF_8));
    }
    private static void references(CollectionStore db,String local,String sub,String remote)throws Exception{
        JSONArray queue=db.queue().getJSONArray("ids");
        assert queue.length()==3 && queue.getString(0).equals(local) && queue.getString(1).equals(sub)
                && queue.getString(2).equals(remote);
        assert db.queue().getInt("index")==1 && db.position()==17298;
        JSONArray fav=db.shelves.getJSONArray("fav");
        assert contains(fav,local) && contains(fav,sub);
        JSONObject list=db.shelves.getJSONArray("lists").getJSONObject(0);
        assert list.getString("name").equals("Mi lista") && list.getJSONArray("ids").toString().equals(queue.toString());
    }
    private static void exchange(String tmp,JSONObject root,String expected)throws Exception{
        RadioService service=new RadioService(new File(tmp,"portable-"+expected));
        BackupPlan plan=BackupPlan.inspect(service,service.store.tracks,Probe.encrypt(root),Probe.password);
        assert plan.summary().startsWith("Copia de "+expected+" ") && plan.summary().contains("Faltan 1");
        assert !plan.summary().contains("ficticia") && !plan.summary().contains("credencial-privada");
        assert new KeyVault(service).read("eleven").isEmpty();
        plan.apply();
        CollectionStore db=service.store;
        KeyVault vault=new KeyVault(service);
        assert "ficticia-eleven".equals(vault.read("eleven"));
        assert StudioVoice.unpack(vault.read("studio")).phone;
        assert "winamp".equals(db.options.getString("skinId"));
        assert "eleven".equals(db.options.getString("engine"));
        assert "Pocas palabras y mucha música.".equals(db.options.getString("soul"));
        assert "https://example.org/radio".equals(db.address);
        SubsonicClient server=SubsonicClient.load(service);
        assert "8443".equals(server.port);
        String sub="s"+Catalog.hash(server.scope()+"\nalbum/5");
        String remote="r"+Integer.toHexString(db.address.hashCode())+"_track-57";
        assert server.matches(db.tracks.get(sub));
        assert db.tracks.get(remote).getString("stream").equals("/v1/audio/track-57");
        JSONObject song=pending(service);
        String waiting=song.getString("id");
        assert !db.tracks.containsKey(waiting);
        references(db,waiting,sub,remote);
        JSONObject again=exported(service);
        assert track(again,"local").getString("id").equals(waiting);
        assert !again.toString().contains("credencial-privada") && !again.toString().contains("custom.example");
        // La importación de Archivos puede otorgar un ID distinto al de la copia.
        JSONObject device=new JSONObject(song.toString()).put("id","lm12").put("uri","content://media/12");
        db.tracks.put("lm12",device);
        Map<String,String> remapped=BackupPlan.relink(service,db,db.tracks);
        assert "lm12".equals(remapped.get(waiting));
        references(db,"lm12",sub,remote);
        assert "[]".equals(service.getSharedPreferences("radio",0).getString("backupLocal",""));
    }
    private static void iosIsolation(String tmp,JSONObject fixture)throws Exception{
        JSONObject root=new JSONObject(fixture.toString());
        String old=track(root,"local").getString("id");
        RadioService service=new RadioService(new File(tmp,"ios-isolation"));
        service.getSharedPreferences("lyrics-sync",0).edit().putString("mode","off").apply();
        service.getSharedPreferences("ondia.progress",0).edit().putString("playerStyle16","live").apply();
        JSONObject collision=new JSONObject(track(root,"local").toString()).put("album","Otra edición")
                .put("uri","content://media/8");
        service.store.tracks.put(old,collision);
        track(root,"local").put("album","Edición original").put("uri","file:///ignorar").put("file","../ignorar");
        track(root,"remote").put("stream","https://ignorar.example");
        track(root,"subsonic").put("scope","ignorar");
        JSONObject platform=root.getJSONObject("native");
        platform.put("pins",new JSONArray().put(-1)).put("original",new JSONArray().put("../../ignorar"))
                .put("lyrics",new JSONObject().put("mode","all"))
                .put("ondia.progress",new JSONObject().put("playerStyle16","system"));
        platform.getJSONObject("ios").put("options",new JSONObject().put("skinId","ignorar"));
        root.getJSONObject("options").put("engine","system").put("speed",1.17).put("mode","auto")
                .put("streamCache",7).put("mixSeconds",13);
        BackupPlan.inspect(service,service.store.tracks,Probe.encrypt(root),Probe.password).apply();
        CollectionStore db=service.store;
        assert db.tracks.get(old)==collision && !pending(service).getString("id").equals(old);
        assert db.queue().getJSONArray("ids").getString(0).equals(pending(service).getString("id"));
        assert !db.queue().has("pins") && !db.queue().has("original");
        assert !db.tracks.toString().contains("ignorar") && !pending(service).toString().contains("ignorar");
        assert "android".equals(db.options.getString("engine")) && db.options.getInt("speed")==117;
        assert db.options.getInt("streamCache")==4 && db.options.getInt("mixSeconds")==12;
        assert db.options.getString("mode").equals("smart");
        assert "off".equals(service.getSharedPreferences("lyrics-sync",0).getString("mode",""));
        assert "live".equals(service.getSharedPreferences("ondia.progress",0).getString("playerStyle16",""));
        JSONObject bad=new JSONObject(fixture.toString());
        track(bad,"remote").put("key","../fuera");
        Probe.reject(service,Probe.encrypt(bad));
        Probe.reject(service,Probe.encrypt(new JSONObject(fixture.toString()).put("platform","desconocido")));
    }
    public static void main(String[] args)throws Exception{
        JSONObject ios=new JSONObject(Files.readString(Path.of(args[1])));
        exchange(args[0],ios,"iOS");
        exchange(args[0],new JSONObject(Files.readString(Path.of(args[2]))),"Mac");
        iosIsolation(args[0],ios);
        System.out.println("OK · iOS y Mac a Android · fuentes · reasociación local · aislamiento de datos nativos");
    }
}
