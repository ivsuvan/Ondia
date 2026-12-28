package es.ivsu.ondia;

import android.content.SharedPreferences;
import java.io.*;
import java.util.*;
import java.nio.file.*;
import java.nio.charset.StandardCharsets;
import org.json.*;

public final class Probe {
    static final char[] password="Una prueba con acento á 🪩".toCharArray();
    static byte[] encrypt(JSONObject root)throws Exception{
        return BackupCodec.encrypt(root.toString().getBytes(StandardCharsets.UTF_8),password);
    }
    static void reject(RadioService service,byte[] encrypted)throws Exception{
        try{
            BackupPlan.inspect(service,service.store.tracks,encrypted,password);
            throw new AssertionError("La copia inválida pasó la inspección");
        }catch(BackupPlan.Failure expected){}
    }
    static void listening(RadioService source,RadioService destination,byte[] legacy)throws Exception{
        // Antes de 2.4.2 el historial no viajaba en la copia. No debe ordenarse ningún borrado.
        JSONObject old=new JSONObject(new String(BackupCodec.decrypt(legacy,password),StandardCharsets.UTF_8));
        assert !old.getJSONObject("native").has("listeningV1");
        assert BackupPlan.inspect(destination,destination.store.tracks,legacy,password).listening.length()==0;
        JSONObject play=new JSONObject().put("visit",UUID.randomUUID().toString()).put("id","temaRetirado")
                .put("title","Mañana").put("artist","Caro").put("genre","Folk")
                .put("at",1700999000000L).put("ms",1000);
        JSONObject repeat=new JSONObject(play.toString()).put("visit",UUID.randomUUID().toString())
                .put("at",1700999025000L).put("ms",15234);
        BackupPlan.Snapshot snapshot=new BackupPlan.Snapshot(source.store);
        snapshot.listening=new JSONArray().put(play).put(repeat);
        byte[] file=BackupPlan.export(source,snapshot,password);
        JSONObject root=new JSONObject(new String(BackupCodec.decrypt(file,password),StandardCharsets.UTF_8));
        assert root.getJSONObject("native").getJSONArray("listeningV1").length()==2;
        BackupPlan plan=BackupPlan.inspect(destination,destination.store.tracks,file,password);
        // Dos escuchas del mismo tema son distintas aunque el tema ya no esté en la biblioteca.
        assert plan.listening.length()==2;
        for(int i=0;i<2;i++){
            JSONObject row=plan.listening.getJSONObject(i),expected=snapshot.listening.getJSONObject(i);
            for(String key:new String[]{"visit","id","title","artist","genre"})
                assert row.getString(key).equals(expected.getString(key));
            assert row.getLong("at")==expected.getLong("at") && row.getLong("ms")==expected.getLong("ms");
        }
        JSONObject nativeData=root.getJSONObject("native");
        // El identificador de MediaStore cambia de un móvil a otro, el de la visita se conserva.
        RadioService linked=new RadioService(new File(destination.getFilesDir(),"linked"));
        JSONObject local=new JSONObject(source.store.tracks.get("lm99").toString()).put("id","lm77");
        linked.store.tracks.put("lm77",local);
        JSONObject oldPlay=new JSONObject(play.toString()).put("id","lm99")
                .put("title",local.getString("title")).put("artist",local.getString("artist"));
        nativeData.put("listeningV1",new JSONArray().put(oldPlay));
        JSONObject mapped=BackupPlan.inspect(linked,linked.store.tracks,encrypt(root),password).listening.getJSONObject(0);
        assert mapped.getString("id").equals("lm77");
        assert mapped.getString("visit").equals(oldPlay.getString("visit"));
        nativeData.put("listeningV1",new JSONObject());
        reject(destination,encrypt(root));
        for(Object[] test:new Object[][]{
                {"visit","1-1-1-1-1"},{"id",""},{"genre",JSONObject.NULL},{"title",42},
                {"at",0},{"at",1700999000000.5},{"ms",999},{"ms",1000.5}}){
            JSONObject bad=new JSONObject(repeat.toString()).put((String)test[0],test[1]);
            nativeData.put("listeningV1",new JSONArray().put(play).put(bad));
            reject(destination,encrypt(root));
        }
    }
    public static void main(String[] args)throws Exception{
        RadioService android=new RadioService(new File(args[0],"phone"));
        JSONObject neural=BackupPlan.fromPortable(new JSONObject().put("engine","piper").put("rate",1.17));
        assert neural.getInt("neuralSpeed")==117;
        assert BackupPlan.portableOptions(neural,null).getDouble("rate")==1.17;
        assert BackupPlan.portableOptions(new JSONObject().put("engine","direct"),null).getString("writerProvider").equals("openai");
        String data=Files.readString(Path.of("fixture-mac.json"));
        JSONObject mac=new JSONObject(data);
        JSONObject local=new JSONObject(mac.getJSONArray("tracks").getJSONObject(0).toString())
                .put("id","lm99").put("uri","content://media/1").put("device",true).put("stamp","v1");
        android.store.tracks.put("lm99",local);
        android.store.options.put("castRadio",true);
        android.store.setOptions(android.store.options);
        mac.getJSONArray("tracks").getJSONObject(0).put("uri","file:///never/import");
        mac.getJSONArray("tracks").getJSONObject(2).put("stream","https://never.example.org/stream");
        mac.getJSONObject("options").put("_session","prohibido").put("token","prohibido").put("url","prohibido");
        byte[] file=encrypt(mac);
        BackupPlan plan=BackupPlan.inspect(android,android.store.tracks,file,password);
        assert plan.listening.length()==0;
        assert !plan.summary().contains("ficticia") && !plan.summary().contains("124625");
        KeyVault vault=new KeyVault(android);
        assert vault.read("eleven").isEmpty();
        plan.apply();
        assert vault.read("eleven").equals("ficticia-eleven");
        assert !android.getSharedPreferences("api_vault",0).getAll().toString().contains("ficticia");
        assert android.store.tracks.size()==4;
        assert android.store.tracks.get("lm99")==local;
        assert !android.store.tracks.toString().contains("never");
        assert !android.store.options.toString().contains("prohibido");
        assert android.store.options.getBoolean("castRadio");
        assert android.store.options.getString("elevenWriter").equals("gemini");
        assert android.store.options.getInt("speed")==100 && android.store.options.getInt("fadeIn")==2;
        assert android.store.shelves.getJSONArray("fav").getString(1).equals("lm99");
        assert android.store.queue().getJSONArray("ids").getString(0).equals("lm99");
        assert android.store.queue().getInt("index")==1 && android.store.position()==17298;
        assert android.getSharedPreferences("programming",0).getString("styles","").contains("lm99");
        assert android.getSharedPreferences("lyrics-sync",0).getString("mode","").equals("wifi");
        assert android.store.address.equals("https://example.org/radio");
        assert SubsonicClient.load(android).port.equals("8443");
        assert StudioVoice.unpack(vault.read("studio")).phone;
        android.store.options.put("persona","melomano").put("artShape","square").put("bias","fun");
        android.getSharedPreferences("lyrics",0).edit().putInt("offset-lm99",-284).apply();
        android.getSharedPreferences("tempo-choices",0).edit().putString("local|lm99|v1|238000",
                new JSONObject().put("target",81).put("scale",.5).toString()).apply();
        android.getSharedPreferences("ondia.progress",0).edit().putString("playerStyle16","system").apply();
        JSONObject station=new JSONObject().put("name","Radio del Parque").put("url","https://example.invalid/radio")
                .put("country","ES").put("tags","jazz,soul").put("codec","MP3").put("bitrate",128).put("info","ES · MP3");
        android.store.shelves.put("stations",new JSONArray().put(station)
                .put(new JSONObject().put("name","Enlace manual").put("url","https://example.invalid/manual")));
        byte[] exported=BackupPlan.export(android,new BackupPlan.Snapshot(android.store),password);
        String plain=new String(BackupCodec.decrypt(exported,password),StandardCharsets.UTF_8);
        JSONObject converted=new JSONObject(plain).getJSONObject("options");
        assert converted.getString("bias").equals("jokes")&&converted.getString("style").equals("music");
        assert converted.getString("shape").equals("square");
        assert !plain.contains("content:") && !plain.contains("never");
        if(args.length>1&&!args[1].isEmpty())Files.writeString(Path.of(args[1]),plain);
        RadioService other=new RadioService(new File(args[0],"destination"));
        listening(android,other,exported);
        KeyVault otherKeys=new KeyVault(other);
        otherKeys.write("eleven","ficticia-anterior");
        SharedPreferences secure=other.getSharedPreferences("api_vault",0);
        Map<String,?> previous=secure.getAll();
        other.getSharedPreferences("radio",0).fail=true;
        try{
            BackupPlan.inspect(other,other.store.tracks,exported,password).apply();
            throw new AssertionError("No se detectó el fallo de escritura");
        }catch(BackupPlan.Failure expected){}
        assert previous.equals(secure.getAll()) && other.getSharedPreferences("radio",0).getAll().isEmpty();
        assert otherKeys.read("eleven").equals("ficticia-anterior");
        File db=new File(other.getFilesDir(),"tracks.json");
        assert db.mkdir();
        try{
            BackupPlan.inspect(other,other.store.tracks,exported,password).apply();
            throw new AssertionError("No se detectó un catálogo bloqueado");
        }catch(BackupPlan.Failure expected){}
        assert db.delete() && previous.equals(secure.getAll());
        BackupPlan.inspect(other,other.store.tracks,exported,password).apply();
        assert !secure.getAll().equals(android.getSharedPreferences("api_vault",0).getAll());
        JSONArray restoredStations=other.store.shelves.getJSONArray("stations");
        assert restoredStations.length()==2;
        JSONObject restored=restoredStations.getJSONObject(0);
        for(String key:new String[]{"name","url","country","tags","codec","info"})
            assert station.getString(key).equals(restored.getString(key));
        assert restored.getInt("bitrate")==128;
        assert restoredStations.getJSONObject(1).getString("url").equals("https://example.invalid/manual");
        assert otherKeys.read("eleven").equals("ficticia-eleven");
        assert !other.store.tracks.containsKey("lm99");
        assert other.store.options.getString("persona").equals("melomano");
        assert other.getSharedPreferences("ondia.progress",0).getString("playerStyle16","").equals("system");
        other.store.tracks.put("lm88",local.put("id","lm88").put("uri","content://media/2"));
        BackupPlan.relink(other,other.store,other.store.tracks);
        assert other.store.shelves.getJSONArray("fav").getString(1).equals("lm88");
        assert other.store.queue().getJSONArray("ids").getString(0).equals("lm88");
        assert other.getSharedPreferences("lyrics",0).getInt("offset-lm88",0)==-284;
        assert other.getSharedPreferences("tempo-choices",0).contains("local|lm88|v1|238000");
        file[20]^=1;reject(other,file);
        JSONObject broken=new JSONObject(data);
        broken.getJSONObject("keys").getJSONObject("remote").put("url","https://example.org/../otro");
        reject(other,encrypt(broken));
        broken=new JSONObject(data);
        broken.getJSONObject("keys").getJSONObject("studio").put("pin","irrelevante");
        reject(other,encrypt(broken));
        broken=new JSONObject(data);
        broken.getJSONArray("tracks").getJSONObject(2).put("key","../audio");
        reject(other,encrypt(broken));
        broken=new JSONObject(data);
        broken.getJSONObject("keys").remove("remote");
        reject(other,encrypt(broken));
        JSONObject partial=new JSONObject(data);
        partial.getJSONObject("keys").remove("eleven");
        otherKeys.write("eleven","ficticia-preservada");
        BackupPlan.inspect(other,other.store.tracks,encrypt(partial),password).apply();
        assert otherKeys.read("eleven").equals("ficticia-preservada");
        System.out.println("OK · Mac y Android · remapeo · claves · rollback · historial opcional y validación");
    }
}
