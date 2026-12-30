package es.ivsu.ondia;

import android.content.*;
import android.util.AtomicFile;
import java.io.*;
import java.util.*;
import java.nio.charset.StandardCharsets;
import org.json.*;

final class CollectionStore {
    private final AtomicFile db;
    private final SharedPreferences prefs;
    volatile Map<String,JSONObject> tracks=Collections.emptyMap();
    volatile String address="",token="";
    boolean ai;
    JSONObject options=new JSONObject(), shelves=new JSONObject();
    CollectionStore(Context c) {
        prefs=c.getSharedPreferences("radio",Context.MODE_PRIVATE);
        db=new AtomicFile(new File(c.getFilesDir(),"tracks.json"));
        address=prefs.getString("url","");token=prefs.getString("pair","");ai=prefs.getBoolean("ai",false);
        options=parse(prefs.getString("options","{}"));
        stripSecrets(options);
        shelves=parse(prefs.getString("shelves","{}"));
        try{
            JSONArray demos=new JSONArray(new String(Net.read(c.getAssets().open("demo/tracks.json"),20000),StandardCharsets.UTF_8));
            tracks=map(demos);
        }catch(Exception e){throw new IllegalStateException(e);}
    }
    static JSONObject parse(String s){try{return new JSONObject(s);}catch(Exception e){return new JSONObject();}}
    static Map<String,JSONObject> map(JSONArray items) throws JSONException {
        Map<String,JSONObject> m=new LinkedHashMap<>();
        for(int i=0;i<items.length();i++){
            JSONObject t=items.getJSONObject(i);
            // Una ficha antigua con campos ausentes todavía no se ha sondeado.
            if(t.isNull("genre") || t.isNull("trackNumber")){
                if(t.optBoolean("device"))t.put("tagsPending",true);
                if(t.isNull("genre"))t.put("genre","");
                if(t.isNull("trackNumber"))t.put("trackNumber",0);
            }
            m.put(t.getString("id"),t);
        }
        return m;
    }
    Map<String,JSONObject> read() {
        Map<String,JSONObject> m=new LinkedHashMap<>(tracks);
        try{m.putAll(map(new JSONArray(new String(db.readFully(),StandardCharsets.UTF_8))));}
        catch(Exception ignored){}
        return m;
    }
    static String encode(Map<String,JSONObject> data,boolean forUI){
        JSONArray arr=new JSONArray();
        for(JSONObject t:data.values()) {
            if(!forUI && "demo".equals(t.optString("src")))continue;
            if(forUI){
                JSONObject clean=new JSONObject();
                for(String f:new String[]{"id","title","artist","album","duration","src"})
                    put(clean,f,t.opt(f));
                put(clean,"genre",t.optString("genre",""));
                put(clean,"trackNumber",t.optInt("trackNumber",0));
                put(clean,"art",(!"remote".equals(t.optString("src")) && !"subsonic".equals(t.optString("src"))) || !t.optString("cover").isEmpty());
                arr.put(clean);
            } else arr.put(t);
        }
        return arr.toString();
    }
    void write(Map<String,JSONObject> snapshot) throws IOException {
        byte[] bytes=encode(snapshot,false).getBytes(StandardCharsets.UTF_8);
        FileOutputStream out=db.startWrite();
        try{out.write(bytes);db.finishWrite(out);}catch(IOException e){db.failWrite(out);throw e;}
    }
    static void put(JSONObject obj,String key,Object value){
        try{obj.put(key,value);}catch(JSONException ignored){}
    }
    private static String identity(JSONObject t){
        return (t.optString("title").trim()+"\n"+t.optString("artist").trim()+"\n"+
            t.optLong("duration")/1000L).toLowerCase(Locale.ROOT);
    }

    // Al volver a importar desde la otra fuente, conservar el ID de favoritos y
    // cola. Si existen varias ediciones no atribuir etiquetas a la equivocada.
    static void mergeLocal(Map<String,JSONObject> all,Map<String,JSONObject> items,boolean device){
        Map<String,JSONObject> previous=new HashMap<>();
        for(JSONObject t:all.values()){
            if(!"local".equals(t.optString("src")) || t.optBoolean("device")==device)continue;
            String key=identity(t);
            previous.put(key,previous.containsKey(key)?null:t);
        }
        if(previous.isEmpty())return;
        Iterator<JSONObject> it=items.values().iterator();
        while(it.hasNext()){
            JSONObject fresh=it.next();
            String key=identity(fresh);
            JSONObject old=previous.get(key);
            if(old==null)continue;
            String album=old.optString("album"), other=fresh.optString("album");
            if(!album.isEmpty() && !other.isEmpty() && !album.equalsIgnoreCase(other))continue;
            int track=old.optInt("trackNumber"), number=fresh.optInt("trackNumber");
            if(track>0 && number>0 && track!=number)continue;
            boolean addGenre=old.optString("genre").isEmpty() && !fresh.optString("genre").isEmpty();
            boolean addTrack=track==0 && number>0;
            boolean addLyrics=!fresh.optString("folderLyrics").isEmpty() &&
                    !old.optString("folderLyrics").equals(fresh.optString("folderLyrics"));
            if(addGenre || addTrack || addLyrics){
                JSONObject updated=new JSONObject();
                for(Iterator<String> keys=old.keys();keys.hasNext();){
                    String field=keys.next();put(updated,field,old.opt(field));
                }
                if(addGenre)put(updated,"genre",fresh.optString("genre"));
                if(addLyrics)put(updated,"folderLyrics",fresh.optString("folderLyrics"));
                if(addTrack)put(updated,"trackNumber",number);
                all.put(old.optString("id"),updated);
            }
            previous.remove(key);
            it.remove();
        }
    }
    JSONObject settings(){
        JSONObject o=parse(options.toString());put(o,"url",address);put(o,"token",token);return o;
    }
    static void stripSecrets(JSONObject o){
        o.remove("token");o.remove("url");o.remove("_session");o.remove("_magnific");o.remove("_studio");o.remove("_omniRevision");
        o.remove("_eleven");o.remove("_gemini");o.remove("_grok");o.remove("_accounts");
    }
    void setOptions(JSONObject o){
        stripSecrets(o);
        if("openai".equals(o.optString("engine")) && !ai){put(o,"engine","android");put(o,"voice","");}
        options=o;prefs.edit().putString("options",o.toString()).apply();
    }
    void setShelves(JSONObject o){shelves=o;prefs.edit().putString("shelves",o.toString()).apply();}
    void setServer(String url,String code,boolean supportsAI) {
        if(!address.equals(url) || !token.equals(code) || !supportsAI){
            if("openai".equals(options.optString("engine"))){
                put(options,"engine","android");put(options,"voice","");setOptions(options);
            }
        }
        address=url;token=code;ai=supportsAI;
        prefs.edit().putString("url",address).putString("pair",token).putBoolean("ai",ai).apply();
    }
    static Map<String,JSONObject> remote(String url,String code,boolean[] ai) throws Exception {
        JSONObject data=new JSONObject(new String(Net.getBytes(url,code,"/v1/library",20*1024*1024),StandardCharsets.UTF_8));
        JSONArray a=data.getJSONArray("tracks");
        String prefix="r"+Integer.toHexString(url.hashCode())+"_";
        Map<String,JSONObject> m=new LinkedHashMap<>();
        for(int i=0;i<a.length();i++){
            JSONObject t=a.getJSONObject(i);
            String key=t.getString("id");
            if(!key.matches("[a-zA-Z0-9_-]{1,128}"))continue;
            JSONObject c=new JSONObject().put("id",prefix+key).put("src","remote").put("stream","/v1/audio/"+key)
                .put("cover",t.optString("cover").isEmpty()?"":"/v1/cover/"+key)
                .put("lyrics",t.optString("lyrics").equals("/v1/lyrics/"+key)?"/v1/lyrics/"+key:"")
                .put("genre",t.isNull("genre")?"":Catalog.genre(t.optString("genre")))
                .put("trackNumber",Catalog.trackNumber(t.optString("trackNumber"),false))
                .put("duration",Math.max(0,t.optLong("duration",0)));
            for(String label:new String[]{"title","artist","album"}){
                String v=t.optString(label);c.put(label,v.substring(0,Math.min(v.length(),400)));
            }
            m.put(prefix+key,c);
        }
        ai[0]=data.optBoolean("ai");return m;
    }
    JSONObject queue(){return parse(prefs.getString("queue","{}"));}
    void saveQueue(JSONObject q){prefs.edit().putString("queue",q.toString()).apply();}
    void savePosition(int n){prefs.edit().putInt("position",n).apply();}
    int position(){return prefs.getInt("position",0);}
}
