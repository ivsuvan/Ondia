package es.ivsu.ondia;

import android.content.Context;
import android.content.SharedPreferences;
import java.io.IOException;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.regex.Pattern;
import org.json.*;

/**
 * Una copia solo cruza el diálogo nativo y el selector de documentos como bytes
 * cifrados. No restauramos cachés, rutas, permisos, modelos ni claves de Android.
 * Se reconstruyen las rutas de red para la cuenta incluida en el archivo.
 */
final class BackupPlan {
    static final class Failure extends IOException {
        Failure(String message){super(message);}
    }
    private static final String[] PROVIDERS={"openai","magnific","eleven","gemini","grok"};
    private static final String[] PREFS={"radio","api_vault","programming","viajes","lyrics","lyrics-sync","tempo-choices","ondia.progress"};
    private static final Pattern ID=Pattern.compile("[a-zA-Z0-9][a-zA-Z0-9_-]{0,191}");
    private static final int LIMIT=100000;
    private static final String PENDING="backupLocal", PENDING_TEMPO="backupTempo";
    private static final String INVALID="El archivo no contiene una copia válida de Ondia.";
    private final RadioService owner;
    final Map<String,JSONObject> before;
    final Map<String,JSONObject> tracks=new LinkedHashMap<>();
    private final Map<String,String> aliases=new HashMap<>();
    private final Map<String,String> secrets=new LinkedHashMap<>();
    private final JSONArray pending=new JSONArray();
    private final Map<String,Map<String,Object>> changes=new LinkedHashMap<>();
    private final boolean android,ios;
    private final String summary;
    final JSONArray listening;
    private boolean used;

    // Valores independientes del reproductor activo, capturados en el hilo principal.
    static final class Snapshot {
        final Map<String,JSONObject> tracks;
        final String address,token,options,shelves,queue;
        final boolean ai;
        final int position;
        JSONArray listening;
        Snapshot(CollectionStore store){
            tracks=store.tracks;address=store.address;token=store.token;ai=store.ai;
            options=store.options.toString();shelves=store.shelves.toString();
            queue=store.queue().toString();position=store.position();
        }
    }

    private static void require(boolean good) throws Failure {if(!good)throw new Failure(INVALID);}
    private static String text(Object value,int max) throws Failure {
        require(value instanceof String);
        String s=(String)value;
        require(s.length()<=max && s.indexOf('\0')<0);
        return s;
    }
    private static String id(Object value) throws Failure {
        String s=text(value,192);
        require(ID.matcher(s).matches());
        return s;
    }
    private static int number(Object value,int lo,int hi) throws Failure {
        require(value instanceof Number);
        int n=((Number)value).intValue();
        require(n>=lo && n<=hi && ((Number)value).doubleValue()==n);
        return n;
    }
    private static boolean flag(Object value) throws Failure {
        require(value instanceof Boolean);
        return Boolean.TRUE.equals(value);
    }
    private static JSONObject fields(JSONObject source,String names,int len) throws Exception {
        JSONObject out=new JSONObject();
        for(String key:names.split(" "))if(!source.isNull(key))out.put(key,text(source.opt(key),len));
        return out;
    }
    private static SharedPreferences prefs(Context context,String name){
        return context.getSharedPreferences(name,Context.MODE_PRIVATE);
    }
    private static String tempoId(JSONObject t){
        return t.optString("src")+"|"+t.optString("id")+"|"+t.optString("stamp")+"|"+t.optLong("duration");
    }
    private static JSONObject nativeSettings(Context context,Snapshot snap,JSONObject options) throws Exception {
        JSONObject nativeData=new JSONObject().put("options",options);
        for(String name:new String[]{"programming","viajes","lyrics","lyrics-sync","ondia.progress"}){
            JSONObject values=new JSONObject();
            for(Map.Entry<String,?> entry:prefs(context,name).getAll().entrySet()){
                String key=entry.getKey();
                if("lyrics".equals(name)&&!key.startsWith("offset-")&&!"size".equals(key))continue;
                if("programming".equals(name)&&"styles".equals(key))values.put(key,new JSONObject((String)entry.getValue()));
                else if("lyrics".equals(name)||"viajes".equals(name)||"mode".equals(key)||"syncNotice16".equals(key)
                        ||"playerStyle16".equals(key)||"originPanel".equals(key))values.put(key,entry.getValue());
            }
            nativeData.put(name,values);
        }
        SharedPreferences tempos=prefs(context,"tempo-choices");
        JSONObject choices=CollectionStore.parse(prefs(context,"radio").getString(PENDING_TEMPO,"{}"));
        for(JSONObject t:snap.tracks.values()){
            String value=tempos.getString(tempoId(t),null);
            if(value!=null)choices.put(t.getString("id"),new JSONObject(value));
        }
        return nativeData.put("tempos",choices);
    }
    private static JSONObject trackFields(JSONObject t) throws Exception {
        JSONObject out=fields(t,"id src title artist album genre",2048);
        out.put("duration",Math.max(0,Math.min(Integer.MAX_VALUE,t.optLong("duration"))));
        out.put("trackNumber",Math.max(0,t.optInt("trackNumber")));
        if("subsonic".equals(t.optString("src"))){
            for(String key:"subId cover suffix contentType transcodedSuffix transcodedContentType modified".split(" "))
                if(!t.isNull(key))out.put(key,text(t.opt(key),1024));
            for(String key:new String[]{"year","size","bpm"})if(t.opt(key) instanceof Number && t.optDouble(key)>0)out.put(key,t.get(key));
        }
        return out;
    }
    static JSONObject portableTrack(JSONObject row) throws Exception {
        JSONObject t=trackFields(row);
        if("remote".equals(t.optString("src"))){
            String path=row.getString("stream");
            require(path.startsWith("/v1/audio/"));
            t.put("key",path.substring("/v1/audio/".length())).put("cover",!row.optString("cover").isEmpty())
                    .put("hasLyrics",!row.optString("lyrics").isEmpty());
        }
        return t;
    }

    static byte[] export(Context context,Snapshot snap,char[] password) throws Exception {
        KeyVault vault=new KeyVault(context);
        JSONObject keys=new JSONObject();
        try{
            for(String key:PROVIDERS){
                String secret=vault.read(key);
                if(!secret.isEmpty())keys.put(key,secret);
            }
            for(String key:new String[]{"studio","subsonic"}){
                String packed=vault.read(key);
                if(!packed.isEmpty())keys.put(key,new JSONObject(packed));
            }
        }catch(Exception e){throw new Failure("Android no pudo abrir una de las claves. Revisa las conexiones antes de exportar.");}
        if(!snap.address.isEmpty()&&!snap.token.isEmpty())
            keys.put("remote",new JSONObject().put("url",snap.address).put("token",snap.token).put("ai",snap.ai));
        JSONObject options=androidOptions(new JSONObject(snap.options));
        JSONObject nativeData=nativeSettings(context,snap,options);
        if(snap.listening!=null)nativeData.put("listeningV1",snap.listening);
        JSONObject shelves=new JSONObject(snap.shelves);
        if(!shelves.has("fav"))shelves.put("fav",new JSONArray());
        if(!shelves.has("lists"))shelves.put("lists",new JSONArray());
        JSONArray lists=shelves.getJSONArray("lists");
        Set<String> seen=new HashSet<>();
        for(int i=0;i<lists.length();i++){
            JSONObject list=lists.getJSONObject(i);
            String key=list.optString("id","");
            if(key.isEmpty()||!seen.add(key))list.put("id",UUID.randomUUID().toString());
        }
        JSONArray rows=new JSONArray();
        for(JSONObject t:snap.tracks.values())rows.put(portableTrack(t));
        JSONArray waiting=new JSONArray(prefs(context,"radio").getString(PENDING,"[]"));
        for(int i=0;i<waiting.length();i++){
            JSONObject row=waiting.getJSONObject(i);
            if(!snap.tracks.containsKey(row.getString("id")))rows.put(portableTrack(row));
        }
        require(rows.length()<=LIMIT);
        JSONObject queue=new JSONObject(snap.queue).put("position",Math.max(0,snap.position));
        if(!queue.has("ids"))queue.put("ids",new JSONArray()).put("index",0).put("repeat",1).put("shuffle",false);
        JSONObject root=new JSONObject().put("format","ondia").put("version",1).put("platform","android")
                .put("createdAt",System.currentTimeMillis()).put("keys",keys).put("native",nativeData)
                .put("options",portableOptions(options,nativeData.getJSONObject("programming").optJSONObject("styles")))
                .put("shelves",shelves).put("tracks",rows).put("queue",queue);
        byte[] plain=root.toString().getBytes(StandardCharsets.UTF_8);
        try{return BackupCodec.encrypt(plain,password);}
        catch(IOException e){throw new Failure(e.getMessage());}
        finally{Arrays.fill(plain,(byte)0);}
    }

    static BackupPlan inspect(RadioService service,Map<String,JSONObject> current,byte[] encrypted,char[] password) throws Exception {
        byte[] plain;
        try{plain=BackupCodec.decrypt(encrypted,password);}
        catch(IOException e){throw new Failure(e.getMessage());}
        try{
            // Prevenir anidamientos desmesurados antes del analizador recursivo de Android.
            int depth=0;boolean quoted=false;
            for(int i=0;i<plain.length;i++){
                int c=plain[i];
                if(quoted && c=='\\'){i++;continue;}
                if(c=='"')quoted=!quoted;
                else if(!quoted && (c=='['||c=='{'))require(++depth<=24);
                else if(!quoted && (c==']'||c=='}'))require(--depth>=0);
            }
            require(depth==0&&!quoted);
            return new BackupPlan(service,current,new JSONObject(new String(plain,StandardCharsets.UTF_8)));
        }catch(Failure e){throw e;}
        catch(Exception | StackOverflowError e){throw new Failure(INVALID);}
        finally{Arrays.fill(plain,(byte)0);}
    }

    // Los ajustes portátiles usan unidades y nombres distintos de los de Android.
    private static final String STRINGS="scriptVariety djWriter grokVoice geminiVoice castMode skinId platterSpeed soul studioModel studioVoice studioName elevenVoice elevenName elevenModel elevenWriter magModel magVoice magName theme accent artShape dialect voiceModel expression length persona grouping bias mode engine voice style station listener dedication eq lastOpenVoice";
    private static final String FLAGS="wideMix djShuffle beatMix levelMusic swipe resumePosition keepStreams studioWriter studioDirect talkIntro universalCuesOnline magWriter autoEnergy chip enabled research djMuted castRadio ampOn";
    private static final String NUMBERS="speed mixSeconds mixLimit fadeIn jumpSeconds streamCache cacheGb djGain magStability magSpeed voicePace neuralSpeed tanda interval min max bed ampVolume ampBalance ampPre";

    static JSONObject androidOptions(JSONObject source) throws Exception {
        JSONObject out=fields(source,STRINGS,8192);
        for(String key:FLAGS.split(" "))if(!source.isNull(key))out.put(key,flag(source.opt(key)));
        for(String key:NUMBERS.split(" "))if(!source.isNull(key))
            out.put(key,number(source.opt(key),-100,10000));
        if(source.has("ampBands")){
            JSONArray bands=source.getJSONArray("ampBands");
            require(bands.length()<=10);
            for(int i=0;i<bands.length();i++)number(bands.opt(i),-12,12);
            out.put("ampBands",bands);
        }
        if(out.has("soul"))out.put("soul",Soul.clean(out.getString("soul")));
        require(out.optString("persona","complice").matches("complice|canalla|sereno|melomano"));
        require(out.optString("engine","android").matches("android|direct|openai|magnific|eleven|studio|piper|kokoro|omni|gemini|grok"));
        require(out.optString("skinId","classic").matches("classic|surco|pulso|prisma|cinta|cyber|brisa|pixel|linde|winamp|ipod"));
        require(out.optString("mode","smart").matches("smart|fixed|random"));
        if(out.has("castMode")){
            String mode=out.getString("castMode");
            require(mode.matches("radio|song|dj"));
            out.put("castRadio","radio".equals(mode));
        }
        if(!out.optString("studioVoice").isEmpty()&&!StudioVoice.validId(out.optString("studioVoice")))out.put("studioVoice","default");
        if(!StudioVoice.validModel(out.optString("studioModel","tts-1")))out.put("studioModel","tts-1");
        return out;
    }
    private static void move(JSONObject o,String from,String to,double scale){
        if(!o.has(from))return;
        Object v=o.remove(from);
        if(scale!=1 && v instanceof Number){
            double n=((Number)v).doubleValue()*scale;
            if(scale>1)v=Math.round(n);else v=n;
        }
        CollectionStore.put(o,to,v);
    }
    static JSONObject portableOptions(JSONObject source,JSONObject styles) throws Exception {
        JSONObject o=new JSONObject(source.toString());
        String engine=o.optString("engine","android");
        o.put("engine","direct".equals(engine)?"openai":"openai".equals(engine)?"remote":
                ("android".equals(engine)||"omni".equals(engine))?"system":engine);
        if("magnific".equals(engine))o.put("voice",o.optString("magVoice"));
        if("eleven".equals(engine))o.put("voice",o.optString("elevenVoice"));
        if("studio".equals(engine))o.put("studioMode","server").put("studioServerVoice",o.optString("studioVoice","default"));
        String writer="direct".equals(engine)?"openai":"eleven".equals(engine)?o.optString("elevenWriter","local"):
                ("studio".equals(engine)&&o.optBoolean("studioWriter")||"magnific".equals(engine)&&o.optBoolean("magWriter"))?"openai":"local";
        if(!"auto".equals(o.optString("djWriter","auto"))&&!"openai".equals(engine))writer=o.getString("djWriter");
        o.put("writerProvider",writer).put("writer",!"local".equals(writer));
        if("smart".equals(o.optString("mode","smart")))o.put("mode","auto");
        if("blend".equals(o.optString("grouping","blend")))o.put("grouping","mix");
        if("mix".equals(o.optString("bias","mix")))o.put("bias","auto");
        move(o,"grouping","blockMode",1);move(o,"tanda","blockSize",1);move(o,"resumePosition","resume",1);
        move(o,"autoEnergy","autoAnalyse",1);move(o,"jumpSeconds","skip",1);move(o,"fadeIn","fade",1);
        move(o,"speed","speed",.01);move(o,"bed","bed",.01);
        move(o,"piper".equals(engine)||"kokoro".equals(engine)?"neuralSpeed":"voicePace","rate",.01);
        move(o,"ampVolume","volume",.01);
        String persona=o.optString("persona");
        o.put("style","canalla".equals(persona)?"fun":"sereno".equals(persona)?"night":"melomano".equals(persona)?"music":"close");
        if("fun".equals(o.optString("bias")))o.put("bias","jokes");
        o.put("shape","soft".equals(o.optString("artShape","soft"))?"round":o.optString("artShape"));
        o.remove("eq");
        if(styles!=null)o.put("overrides",styles);
        return o;
    }
    static JSONObject fromPortable(JSONObject source) throws Exception {
        JSONObject o=new JSONObject(source.toString());
        String engine=o.optString("engine","system");
        o.put("engine","openai".equals(engine)?"direct":"remote".equals(engine)?"openai":
                "system".equals(engine)||"studio".equals(engine)&&!"server".equals(o.optString("studioMode"))?"android":engine);
        if("magnific".equals(engine))o.put("magVoice",o.optString("voice"));
        if("eleven".equals(engine)&&o.optString("elevenVoice").isEmpty())o.put("elevenVoice",o.optString("voice"));
        if("studio".equals(engine))o.put("studioVoice",o.optString("studioServerVoice","default"));
        String writer=o.optString("writerProvider","local");
        if("eleven".equals(engine))o.put("elevenWriter",writer.matches("gemini|openai")?writer:"local");
        if(!o.has("djWriter")&&writer.matches("grok|chatgpt|gemini|openai"))o.put("djWriter",writer);
        if("magnific".equals(engine))o.put("magWriter","openai".equals(writer));
        if("studio".equals(engine))o.put("studioWriter","openai".equals(writer));
        if("auto".equals(o.optString("mode","auto")))o.put("mode","smart");
        if("mix".equals(o.optString("blockMode","mix")))o.put("blockMode","blend");
        if("auto".equals(o.optString("bias","auto")))o.put("bias","mix");
        if(o.optInt("interval")<=0)o.put("interval",3);
        if(o.has("fade"))o.put("fade",Math.round(o.optDouble("fade",1)));
        move(o,"blockMode","grouping",1);move(o,"blockSize","tanda",1);move(o,"resume","resumePosition",1);
        move(o,"autoAnalyse","autoEnergy",1);move(o,"skip","jumpSeconds",1);move(o,"fade","fadeIn",1);
        move(o,"speed","speed",100);move(o,"bed","bed",100);
        move(o,"rate","piper".equals(engine)||"kokoro".equals(engine)?"neuralSpeed":"voicePace",100);
        move(o,"volume","ampVolume",100);
        String style=o.optString("style");
        o.put("persona","fun".equals(style)?"canalla":"night".equals(style)?"sereno":"music".equals(style)?"melomano":"complice");
        if("jokes".equals(o.optString("bias")))o.put("bias","fun");
        o.put("artShape","round".equals(o.optString("shape","round"))?"soft":o.optString("shape"));
        o.remove("eq");o.remove("style");
        return androidOptions(o);
    }

    // Los selectores de Android solo ofrecen 3 o 4 temas de precarga y fundidos
    // de 4, 8, 12 o 16 s. Un valor fuera de la lista desactivaría la precarga.
    private static boolean fitIOS(JSONObject options) throws JSONException {
        boolean changed=false;
        if(options.has("streamCache")){
            int n=options.getInt("streamCache"),depth=n<=0?0:n<=3?3:4;
            options.put("streamCache",depth);
            changed=n!=depth;
        }
        if(options.has("mixSeconds")){
            int n=options.getInt("mixSeconds"),seconds=Math.min(16,Math.max(4,4*Math.round(n/4f)));
            options.put("mixSeconds",seconds);
            changed|=n!=seconds;
        }
        return changed;
    }

    private void change(String name,String key,Object value){
        changes.computeIfAbsent(name,k->new LinkedHashMap<>()).put(key,value);
    }
    private static String tag(JSONObject t){
        return (t.optString("title").trim()+"\n"+t.optString("artist").trim()+"\n"+
                Math.round(t.optDouble("duration",0)/1000)).toLowerCase(Locale.ROOT);
    }
    private static Map<String,JSONObject> byTag(Map<String,JSONObject> tracks){
        Map<String,JSONObject> byTag=new HashMap<>();
        for(JSONObject t:tracks.values())if("local".equals(t.optString("src"))){
            String key=tag(t);
            byTag.put(key,byTag.containsKey(key)?null:t);
        }
        return byTag;
    }
    private static JSONObject match(Map<String,JSONObject> existing,Map<String,JSONObject> tags,JSONObject row){
        JSONObject t=existing.get(row.optString("id"));
        // Un número de MediaStore se puede reutilizar en otro móvil.
        if(t==null || !"local".equals(t.optString("src")) || !tag(row).equals(tag(t)))
            t=tags.get(tag(row));
        if(t==null || row.optString("title").trim().isEmpty())return null;
        if(!row.optString("album").isEmpty() && !t.optString("album").isEmpty() &&
                !row.optString("album").equalsIgnoreCase(t.optString("album")))return null;
        if(row.optInt("trackNumber")>0 && t.optInt("trackNumber")>0 &&
                row.optInt("trackNumber")!=t.optInt("trackNumber"))return null;
        return t;
    }
    private void readTracks(JSONArray rows,SubsonicClient sub,String remote) throws Exception {
        require(rows.length()<=LIMIT);
        for(Map.Entry<String,JSONObject> e:before.entrySet()){
            String src=e.getValue().optString("src");
            if(sub!=null&&"subsonic".equals(src)||remote!=null&&"remote".equals(src))continue;
            tracks.put(e.getKey(),e.getValue());
        }
        Map<String,JSONObject> tags=byTag(before);
        Set<String> seen=new HashSet<>();
        // Una referencia pendiente nunca debe ocultar otra fila de la misma copia.
        Set<String> reserved=new HashSet<>(tracks.keySet());
        for(int i=0;i<rows.length();i++)reserved.add(id(rows.getJSONObject(i).opt("id")));
        for(int i=0;i<rows.length();i++){
            JSONObject row=rows.getJSONObject(i);
            String old=id(row.opt("id")),src=text(row.opt("src"),20);
            require(seen.add(old));
            String key;
            if("demo".equals(src)){require(old.matches("d[123]"));continue;}
            number(row.opt("duration"),0,Integer.MAX_VALUE);
            JSONObject t=trackFields(row);
            if("local".equals(src)){
                require(old.startsWith("l"));
                JSONObject local=match(before,tags,t);
                if(local==null){
                    if(tracks.containsKey(old)){
                        String distinct="l"+Catalog.hash(old+"\n"+tag(t));
                        for(int n=1;!reserved.add(distinct);n++)
                            distinct="l"+Catalog.hash(old+"\n"+tag(t)+"\n"+n);
                        aliases.put(old,distinct);t.put("id",distinct);
                    }
                    pending.put(t);
                }else aliases.put(old,local.getString("id"));
                continue;
            }else if("subsonic".equals(src)){
                require(sub!=null);
                String subId=text(t.opt("subId"),1024);
                require(!subId.isEmpty()&&!subId.matches("(?s).*[\\p{Cntrl}].*")&&
                        !t.optString("cover").matches("(?s).*[\\p{Cntrl}].*"));
                key="s"+Catalog.hash(sub.scope()+"\n"+subId);
                t.put("scope",sub.scope());
            }else if("remote".equals(src)){
                require(remote!=null);
                String k=text(row.opt("key"),128);
                require(k.matches("[A-Za-z0-9_-]+"));
                key="r"+Integer.toHexString(remote.hashCode())+"_"+k;
                t.put("stream","/v1/audio/"+k).put("cover",row.optBoolean("cover")?"/v1/cover/"+k:"")
                        .put("lyrics",row.optBoolean("hasLyrics")?"/v1/lyrics/"+k:"");
            }else throw new Failure(INVALID);
            require(!tracks.containsKey(key));
            tracks.put(key,t.put("id",key));aliases.put(old,key);
        }
    }
    private String mapped(Object old) throws Failure {
        String key=id(old);
        // Si un favorito antiguo de iOS carece de ficha, no atribuirlo a una
        // canción de Android que por casualidad tenga el mismo identificador.
        if(ios && tracks.containsKey(key) && !aliases.containsKey(key))require(key.matches("d[123]"));
        return aliases.getOrDefault(key,key);
    }
    private JSONArray refs(JSONArray source) throws Exception {
        require(source.length()<=300000);
        JSONArray out=new JSONArray();
        for(int i=0;i<source.length();i++)out.put(mapped(source.opt(i)));
        return out;
    }
    private JSONObject shelves(JSONObject source) throws Exception {
        JSONArray lists=source.getJSONArray("lists"),out=new JSONArray();
        require(lists.length()<=20000);
        for(int i=0;i<lists.length();i++){
            JSONObject item=lists.getJSONObject(i);
            out.put(new JSONObject().put("name",text(item.opt("name"),400))
                    .put("id",item.has("id")?id(item.opt("id")):"list-"+i)
                    .put("ids",refs(item.getJSONArray("ids"))));
        }
        JSONObject tags=new JSONObject(),raw=source.optJSONObject("tags");
        if(raw!=null)for(Iterator<String> it=raw.keys();it.hasNext();){
            String key=it.next();JSONArray labels=raw.getJSONArray(key),clean=new JSONArray();
            require(labels.length()<=64);
            for(int i=0;i<labels.length();i++)clean.put(text(labels.opt(i),80));
            tags.put(mapped(key),clean);
        }
        JSONArray stations=source.optJSONArray("stations"),cleanStations=new JSONArray();
        if(stations!=null)for(int i=0;i<stations.length();i++){
            JSONObject row=stations.getJSONObject(i);
            String link=text(row.opt("url"),2048);
            URI uri=new URI(link);
            require("https".equalsIgnoreCase(uri.getScheme())&&uri.getHost()!=null&&uri.getUserInfo()==null);
            JSONObject station=fields(row,"country tags codec info",512);
            if(!row.isNull("bitrate"))station.put("bitrate",number(row.opt("bitrate"),0,Integer.MAX_VALUE));
            cleanStations.put(station.put("url",link).put("name",text(row.opt("name"),400)));
        }
        return new JSONObject().put("lists",out).put("fav",refs(source.getJSONArray("fav"))).put("tags",tags).put("stations",cleanStations);
    }
    private JSONObject queue(JSONObject q,JSONObject nativeData) throws Exception {
        JSONArray ids=refs(q.getJSONArray("ids"));
        JSONObject out=new JSONObject().put("ids",ids).put("index",number(q.opt("index"),0,Math.max(0,ids.length()-1)))
                .put("repeat",number(q.opt("repeat"),0,2)).put("shuffle",flag(q.opt("shuffle")));
        JSONObject extra=android?q:nativeData;
        if(extra.has("original"))out.put("original",refs(extra.getJSONArray("original")));
        if(extra.has("pins")){
            JSONArray pins=extra.getJSONArray("pins");
            for(int i=0;i<pins.length();i++)number(pins.opt(i),0,Integer.MAX_VALUE);
            out.put("pins",pins);
        }
        if(android){
            String playlist=q.optString("playlist","");
            if(playlist.matches("fav|list-[0-9]{1,6}"))out.put("playlist",playlist);
            JSONObject blocks=q.optJSONObject("blocks"),clean=new JSONObject();
            if(blocks!=null)for(Iterator<String> it=blocks.keys();it.hasNext();){
                String start=it.next();
                require(start.matches("[0-9]{1,6}"));
                JSONObject b=blocks.getJSONObject(start);
                clean.put(start,fields(b,"label reason",1200).put("count",number(b.opt("count"),1,300000)));
            }
            out.put("blocks",clean).put("planner",2);
        }
        change("radio","position",number(q.opt("position"),0,Integer.MAX_VALUE));
        return out;
    }
    private void styles(JSONObject values) throws Exception {
        if(values==null)return;
        JSONObject clean=new JSONObject();
        for(Iterator<String> it=values.keys();it.hasNext();){
            String key=it.next();
            clean.put(mapped(key),text(values.opt(key),100));
        }
        change("programming","styles",clean.toString());
    }
    private void features(JSONObject data) throws Exception {
        JSONObject lyrics=data.optJSONObject("lyrics");
        if(lyrics!=null){
            if(lyrics.has("size"))change("lyrics","size",Math.min(40,number(lyrics.opt("size"),16,48)));
            for(Iterator<String> it=lyrics.keys();it.hasNext();){
                String key=it.next();
                if(key.startsWith("offset-"))change("lyrics","offset-"+mapped(key.substring(7)),number(lyrics.opt(key),-30000,30000));
            }
        }
        JSONObject sync=android?data.optJSONObject("lyrics-sync"):lyrics;
        if(sync!=null && sync.has("mode")){
            String mode=text(sync.get("mode"),8);require(mode.matches("off|wifi|all"));
            change("lyrics-sync","mode",mode);
        }
        JSONObject tempos=android?data.optJSONObject("tempos"):new JSONObject();
        JSONArray macChoices=data.optJSONArray("beatChoices");
        if(!android&&macChoices!=null)for(int i=0;i<macChoices.length();i++){
            JSONArray entry=macChoices.getJSONArray(i);
            tempos.put(id(entry.opt(0)),entry.getJSONObject(1));
        }
        JSONObject missing=new JSONObject();
        if(tempos!=null)for(Iterator<String> it=tempos.keys();it.hasNext();){
            String key=it.next();
            JSONObject t=tracks.get(mapped(key)),choice=tempos.getJSONObject(key);
            double scale=choice.getDouble("scale"),target=choice.getDouble("target");
            if(!android&&((scale!=2&&scale!=.5)||target<35||target>300))continue;
            require((scale==2||scale==.5)&&target>=35&&target<=300);
            JSONObject value=new JSONObject().put("scale",scale).put("target",target);
            if(t!=null)change("tempo-choices",tempoId(t),value.toString());
            else missing.put(mapped(key),value);
        }
        change("radio",PENDING_TEMPO,missing.toString());
        if(!android)return;
        JSONObject program=data.optJSONObject("programming");
        if(program!=null){
            styles(program.has("styles")?program.getJSONObject("styles"):new JSONObject());
            if(program.has("syncNotice16"))change("programming","syncNotice16",flag(program.opt("syncNotice16")));
        }
        JSONObject live=data.optJSONObject("ondia.progress");
        if(live!=null){
            if(live.has("playerStyle16")){
                String value=text(live.opt("playerStyle16"),12);require(value.matches("legacy|system|card|live"));
                change("ondia.progress","playerStyle16",value);
            }
            if(live.has("originPanel"))change("ondia.progress","originPanel",flag(live.opt("originPanel")));
        }
        JSONObject trips=data.optJSONObject("viajes");
        if(trips!=null)for(Iterator<String> it=trips.keys();it.hasNext();){
            String key=it.next();
            if(TripVault.valid(key)&&trips.optLong(key,-1)>=0)change("viajes",key,trips.getLong(key));
        }
    }
    private static long whole(Object value,long min,long max) throws Failure {
        require(value instanceof Integer||value instanceof Long);
        long number=((Number)value).longValue();
        require(number>=min && number<=max);
        return number;
    }
    private JSONArray readListening(JSONObject data) throws Exception {
        if(!android||!data.has("listeningV1"))return new JSONArray();
        JSONArray visits=data.getJSONArray("listeningV1");
        require(visits.length()<=LIMIT);
        for(int i=0;i<visits.length();i++){
            JSONObject row=visits.getJSONObject(i);
            String key=text(row.opt("visit"),36);
            require(UUID.fromString(key).toString().equals(key));
            // También se conservan escuchas de canciones que ya no están en la biblioteca.
            row.put("id",mapped(row.opt("id")));
            for(String col:new String[]{"title","artist","genre"})text(row.opt(col),8192);
            whole(row.opt("at"),1,253402300799999L);
            whole(row.opt("ms"),1000,31557600000L);
        }
        return visits;
    }
    private BackupPlan(RadioService service,Map<String,JSONObject> current,JSONObject root) throws Exception {
        owner=service;before=current;
        require("ondia".equals(root.opt("format")));
        if(!Integer.valueOf(1).equals(root.opt("version")))throw new Failure("Esta versión de la copia no es compatible.");
        android="android".equals(root.opt("platform"));
        ios="ios".equals(root.opt("platform"));
        require(android||ios||"mac".equals(root.opt("platform")));
        require(root.opt("createdAt") instanceof Number && root.optLong("createdAt")>=0);
        // El bloque privado de iOS contiene preferencias y referencias exclusivas
        // de Apple. Solo se toma el contrato común, incluso si hay campos con
        // nombres coincidentes en native (pins, original, lyrics, opciones…).
        JSONObject keys=root.getJSONObject("keys"),data=ios?new JSONObject():root.getJSONObject("native");
        int count=0;
        for(String key:PROVIDERS)if(keys.has(key)){
            String secret=text(keys.opt(key),2048);
            require(secret.matches("[!-~]+")&&(!"eleven".equals(key)||DJKeys.validElevenInput(secret)));
            secrets.put(key,secret);count++;
        }
        StringBuilder sources=new StringBuilder();
        SubsonicClient sub=null;
        if(keys.has("subsonic")){
            JSONObject saved=keys.getJSONObject("subsonic");
            for(String key:new String[]{"url","mode","secret"})text(saved.opt(key),2048);
            sub=SubsonicClient.unpack(saved);
            JSONObject clean=new JSONObject().put("url",sub.url).put("port",sub.port).put("user",sub.user)
                    .put("mode",sub.mode).put("secret",saved.getString("secret")).put("account",saved.optString("account",sub.user));
            secrets.put("subsonic",clean.toString());
            sources.append("\nSubsonic · ").append(new URI(sub.base).getRawAuthority());
        }
        String remote=null;
        if(keys.has("remote")){
            JSONObject saved=keys.getJSONObject("remote");
            try{remote=Net.base(text(saved.opt("url"),1500));}
            catch(IOException e){throw new Failure("La dirección del servidor no es compatible. Usa HTTPS o una IP privada sin ruta para HTTP.");}
            String token=text(saved.opt("token"),2048);
            require(token.matches("[!-~]+")&&!token.startsWith("sk-"));
            change("radio","url",remote);change("radio","pair",token);change("radio","ai",saved.optBoolean("ai"));
            sources.append("\nServidor · ").append(new URI(remote).getRawAuthority());
        }
        if(keys.has("studio")){
            JSONObject saved=keys.getJSONObject("studio");
            for(String key:new String[]{"url","token","pin"})text(saved.opt(key),2048);
            StudioVoice studio=StudioVoice.unpack(saved.toString());
            secrets.put("studio",studio.pack());
            sources.append("\nEstudio · ").append(new URI(studio.base).getRawAuthority());
        }
        readTracks(root.getJSONArray("tracks"),sub,remote);
        listening=readListening(data);
        JSONObject options=root.getJSONObject("options");
        JSONObject restored=android?androidOptions(data.getJSONObject("options")):fromPortable(options);
        boolean adjusted=ios&&fitIOS(restored);
        if(!android){
            styles(options.optJSONObject("overrides"));
            JSONObject local=service==null?new JSONObject():androidOptions(new JSONObject(prefs(service,"radio").getString("options","{}")));
            for(Iterator<String> it=restored.keys();it.hasNext();){
                String key=it.next();local.put(key,restored.opt(key));
            }
            restored=local;
        }
        JSONObject shelves=shelves(root.getJSONObject("shelves"));
        JSONObject queue=queue(root.getJSONObject("queue"),data);
        features(data);
        change("radio","options",restored.toString());change("radio","shelves",shelves.toString());
        change("radio","queue",queue.toString());change("radio",PENDING,pending.toString());
        summary="Copia de "+(android?"Android":ios?"iOS":"Mac")+" · "+count+" claves de API\n"+
                shelves.getJSONArray("fav").length()+" favoritos · "+shelves.getJSONArray("lists").length()+" listas · "+
                queue.getJSONArray("ids").length()+" temas en cola"+sources+
                (listening.length()>0?"\n\nHistorial · "+listening.length()+" escuchas. Se añadirán al historial de este dispositivo sin duplicar visitas.":"\n\nSe conservará el historial de este dispositivo.")+
                "\n\nSe sustituirán los ajustes compatibles, los favoritos, las listas y la cola. Se conservan las claves y fuentes que no aparecen en la copia."+
                (adjusted?"\n\nLa precarga y el fundido se adaptarán a los valores disponibles en Android.":"")+
                (pending.length()>0?"\n\nFaltan "+pending.length()+" temas locales. Vuelve a añadir sus carpetas para enlazarlos.":"")+
                "\n\nLa música, las sesiones descargadas y los modelos de voz se quedan en el dispositivo de origen. Reinstala los modelos que necesites.";
    }
    String summary(){return summary;}
    synchronized void apply() throws Exception {
        if(used)throw new Failure("Abre de nuevo el archivo de copia.");
        used=true;
        try{owner.applyBackup(this);}
        finally{secrets.clear();changes.clear();}
    }

    static final class Result {
        final CollectionStore store;
        final DJKeys keys;
        final StudioVoice studio;
        final SubsonicClient sub;
        final String library;
        final String mode,sync;
        Result(Context context,Map<String,JSONObject> tracks) throws Exception {
            store=new CollectionStore(context);
            store.tracks=tracks;
            KeyVault vault=new KeyVault(context);
            keys=DJKeys.read(vault);
            sub=SubsonicClient.load(context);
            studio=StudioVoice.unpack(vault.read("studio"));
            library=CollectionStore.encode(tracks,true);
            mode=prefs(context,"ondia.progress").getString("playerStyle16","");
            sync=prefs(context,"lyrics-sync").getString("mode","all");
        }
    }
    static boolean write(SharedPreferences preferences,Map<String,?> values,boolean replace){
        SharedPreferences.Editor editor=preferences.edit();
        if(replace)editor.clear();
        for(Map.Entry<String,?> entry:values.entrySet()){
            String key=entry.getKey();
            Object value=entry.getValue();
            if(value instanceof Boolean)editor.putBoolean(key,(Boolean)value);
            else if(value instanceof Integer)editor.putInt(key,(Integer)value);
            else if(value instanceof Long)editor.putLong(key,(Long)value);
            else if(value instanceof String)editor.putString(key,(String)value);
            else if(value instanceof Float)editor.putFloat(key,(Float)value);
            else return false;
        }
        return editor.commit();
    }
    // Guardar primero los sobres anteriores, nunca el contenido descifrado en un
    // temporal. Solo se escriben claves no vacías para no destruir los alias.
    // El último paso de la transacción es el AtomicFile del catálogo.
    Result commit(Context context,CollectionStore previous) throws Exception {
        Map<String,Map<String,?>> saved=new LinkedHashMap<>();
        for(String name:PREFS)if("api_vault".equals(name)||changes.containsKey(name))
            saved.put(name,prefs(context,name).getAll());
        try{
            KeyVault vault=new KeyVault(context);
            for(Map.Entry<String,String> e:secrets.entrySet()){
                vault.write(e.getKey(),e.getValue());
                if(!e.getValue().equals(vault.read(e.getKey())))throw new IOException();
            }
            for(Map.Entry<String,Map<String,Object>> e:changes.entrySet())
                if(!write(prefs(context,e.getKey()),e.getValue(),false))throw new IOException();
            Result result=new Result(context,tracks);
            previous.write(tracks);
            return result;
        }catch(Exception e){
            boolean ok=true;
            for(Map.Entry<String,Map<String,?>> entry:saved.entrySet()){
                try{ok&=write(prefs(context,entry.getKey()),entry.getValue(),true);}
                catch(RuntimeException problem){ok=false;}
            }
            throw new Failure(ok?"No se pudo guardar la copia. Se han conservado los datos anteriores. Revisa el espacio disponible.":
                    "Android no pudo recuperar todos los ajustes anteriores. Libera espacio y vuelve a importar.");
        }
    }

    // Al autorizar una carpeta por primera vez, resolver las referencias que no
    // existían en el momento de la restauración. No abrir URI procedentes de la copia.
    static Map<String,String> relink(Context context,CollectionStore store,Map<String,JSONObject> all) throws Exception {
        SharedPreferences radio=prefs(context,"radio");
        String raw=radio.getString(PENDING,"[]");
        if("[]".equals(raw))return Collections.emptyMap();
        Map<String,JSONObject> tags=byTag(all);
        Map<String,String> resolved=new HashMap<>();
        JSONArray pending=new JSONArray(raw),waiting=new JSONArray();
        for(int i=0;i<pending.length();i++){
            JSONObject row=pending.getJSONObject(i),local=match(all,tags,row);
            if(local==null)waiting.put(row);
            else resolved.put(row.getString("id"),local.getString("id"));
        }
        if(resolved.isEmpty())return resolved;
        JSONObject shelves=new JSONObject(store.shelves.toString());
        remap(shelves.optJSONArray("fav"),resolved);
        JSONObject labels=shelves.optJSONObject("tags");
        if(labels!=null)for(Map.Entry<String,String> entry:resolved.entrySet()){
            if(labels.has(entry.getKey()))labels.put(entry.getValue(),labels.remove(entry.getKey()));
        }
        JSONArray lists=shelves.optJSONArray("lists");
        if(lists!=null)for(int i=0;i<lists.length();i++)remap(lists.getJSONObject(i).optJSONArray("ids"),resolved);
        JSONObject queue=store.queue();
        remap(queue.optJSONArray("ids"),resolved);remap(queue.optJSONArray("original"),resolved);
        radio.edit().putString(PENDING,waiting.toString()).putString("shelves",shelves.toString())
                .putString("queue",queue.toString()).apply();
        store.shelves=shelves;
        SharedPreferences program=prefs(context,"programming"),lyrics=prefs(context,"lyrics");
        JSONObject styles=CollectionStore.parse(program.getString("styles","{}"));
        SharedPreferences.Editor offsets=lyrics.edit();
        JSONObject pendingTempo=CollectionStore.parse(radio.getString(PENDING_TEMPO,"{}"));
        SharedPreferences.Editor tempos=prefs(context,"tempo-choices").edit();
        for(Map.Entry<String,String> e:resolved.entrySet()){
            String from=e.getKey(),to=e.getValue();
            if(pendingTempo.has(from))tempos.putString(tempoId(all.get(to)),pendingTempo.remove(from).toString());
            if(from.equals(to))continue;
            if(styles.has(from))styles.put(to,styles.remove(from));
            if(lyrics.contains("offset-"+from))offsets.putInt("offset-"+to,lyrics.getInt("offset-"+from,0)).remove("offset-"+from);
        }
        program.edit().putString("styles",styles.toString()).apply();offsets.apply();tempos.apply();
        radio.edit().putString(PENDING_TEMPO,pendingTempo.toString()).apply();
        return resolved;
    }
    private static void remap(JSONArray ids,Map<String,String> resolved) throws JSONException {
        if(ids!=null)for(int i=0;i<ids.length();i++){
            String after=resolved.get(ids.optString(i));
            if(after!=null)ids.put(i,after);
        }
    }
}
