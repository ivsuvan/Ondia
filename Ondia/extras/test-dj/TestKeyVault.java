package es.ivsu.ondia;

import android.content.SharedPreferences;
import java.io.IOException;
import java.lang.reflect.Proxy;
import java.security.GeneralSecurityException;
import java.util.Base64;
import java.util.HashMap;
import java.util.Map;
import javax.crypto.KeyGenerator;
import javax.crypto.SecretKey;
import org.json.JSONObject;

/** Prueba JVM de los sobres AES-GCM reales y preferencias en memoria. */
public final class TestKeyVault {
    private static int checks;
    private static void check(boolean ok){if(!ok)throw new AssertionError();checks++;}
    private interface Action { void run() throws Exception; }
    private static void fails(Action action) throws Exception {
        try{action.run();throw new AssertionError("Se esperaba un error");}
        catch(GeneralSecurityException | IOException | IllegalArgumentException expected){checks++;}
    }

    private static final class FakeKeys implements KeyVault.Keys {
        final Map<String,SecretKey> active=new HashMap<>();
        boolean locked;
        public SecretKey get(String alias,boolean create)throws Exception {
            if(locked)throw new GeneralSecurityException();
            if(!active.containsKey(alias)){
                if(!create)throw new GeneralSecurityException();
                KeyGenerator gen=KeyGenerator.getInstance("AES");
                gen.init(256);
                active.put(alias,gen.generateKey());
            }
            return active.get(alias);
        }
        public void delete(String alias){active.remove(alias);}
    }

    private static final class Settings {
        final Map<String,String> disk=new HashMap<>();
        boolean fail;
        SharedPreferences prefs(){
            return (SharedPreferences)Proxy.newProxyInstance(getClass().getClassLoader(),
                    new Class<?>[]{SharedPreferences.class},(p,m,a)->{
                if(m.getName().equals("getString"))return disk.getOrDefault((String)a[0],(String)a[1]);
                if(m.getName().equals("edit"))return editor();
                throw new AssertionError(m.getName());
            });
        }
        private SharedPreferences.Editor editor(){
            return (SharedPreferences.Editor)Proxy.newProxyInstance(getClass().getClassLoader(),
                    new Class<?>[]{SharedPreferences.Editor.class},(p,m,a)->{
                switch(m.getName()){
                    case "putString":
                        if(a[1]==null)disk.remove(a[0]);
                        else disk.put((String)a[0],(String)a[1]);
                        return p;
                    case "remove":disk.remove(a[0]);return p;
                    case "commit":boolean ok=!fail;fail=false;return ok;
                    default:throw new AssertionError(m.getName());
                }
            });
        }
    }
    private static void testRouting(KeyVault vault,Settings prefs)throws Exception {
        String saved=prefs.disk.put("gemini",prefs.disk.get("eleven"));
        DJKeys loaded=DJKeys.read(vault);
        check(loaded.status(false).getBoolean("geminiFailed"));
        check(loaded.has("eleven") && !loaded.has("gemini"));
        prefs.disk.put("gemini",saved);
        loaded=DJKeys.read(vault);
        JSONObject flags=loaded.status(false);
        for(String id:new String[]{"eleven","magnific","openai","gemini"})check(flags.getBoolean(id));
        check(!flags.getBoolean("geminiFailed") && !flags.toString().contains("synthetic-api-secret"));
        JSONObject settings=new JSONObject().put("engine","eleven").put("elevenVoice","id-de-prueba")
                .put("token","synthetic-api-secret-token").put("url","estudio-local");
        for(String writer:new String[]{"local","gemini","openai"}){
            JSONObject job=new JSONObject(settings.toString()).put("elevenWriter",writer)
                    .put("_session","stale").put("_magnific","stale").put("_gemini","stale");
            loaded.attach(job);
            check(!job.has("url") && !job.has("token") && !job.has("_magnific"));
            check(job.getString("_eleven").equals("synthetic-api-secret-eleven"));
            check("openai".equals(writer)?job.getString("_session").equals("synthetic-api-secret-openai"):!job.has("_session"));
            check("gemini".equals(writer)?job.getString("_gemini").equals("synthetic-api-secret-gemini"):!job.has("_gemini"));
            CollectionStore.stripSecrets(job);
            check(!job.toString().contains("synthetic-api-secret") && writer.equals(job.getString("elevenWriter")));
        }
        JSONObject legacy=new JSONObject().put("engine","magnific").put("magWriter",true);
        loaded.attach(legacy);
        check(legacy.has("_magnific") && legacy.has("_session") && !legacy.has("_eleven") && !legacy.has("_gemini"));
        loaded.update("gemini","",false);
        settings.put("elevenWriter","gemini");
        loaded.availableWriters(settings);
        check("local".equals(settings.getString("elevenWriter")) && "eleven".equals(settings.getString("engine")));
        check(loaded.has("openai") && loaded.has("eleven"));
        loaded.clear();
        check(!loaded.has("eleven") && !loaded.has("openai"));
    }

    public static void main(String[] args)throws Exception {
        String example="sk_synthetic_Eleven_012345";
        for(String wrapped:new String[]{"\u00a0"+example+"\u202f","\ufeff"+example+"\u200b",
                "  \""+example+"\" ","‘"+example+"’","XI-API-Key: "+example, example}){
            check(example.equals(DJKeys.elevenInput(wrapped)));
            check(DJKeys.validElevenInput(DJKeys.elevenInput(wrapped)));
        }
        for(String invalid:new String[]{null,"","https://example.com","one-key\ntwo-keys",
                "sk-proj-synthetic","sk-svcacct-synthetic","two different keys","short"})
            check(!DJKeys.validElevenInput(DJKeys.elevenInput(invalid)));
        Settings prefs=new Settings();
        FakeKeys keys=new FakeKeys();
        KeyVault initial=new KeyVault(prefs.prefs(),keys);
        String[] providers={"openai","magnific","eleven","gemini","grok","chatgpt","google"};
        for(String id:providers){
            check(initial.read(id).isEmpty());
            initial.write(id,"synthetic-api-secret-"+id);
            String saved=prefs.disk.get(id);
            check(!saved.contains("synthetic-api-secret"));
            initial.write(id,"synthetic-api-secret-"+id);
            check(!saved.equals(prefs.disk.get(id)));
        }
        check(keys.active.size()==providers.length && prefs.disk.size()==providers.length);
        KeyVault reloaded=new KeyVault(prefs.prefs(),keys);
        for(String id:providers)check(reloaded.read(id).equals("synthetic-api-secret-"+id));
        testRouting(reloaded,prefs);
        String server="{\"user\":\"usuario-de-prueba\",\"secret\":\"secreto-de-prueba\"}";
        initial.write("subsonic",server);
        check(!prefs.disk.get("subsonic").contains("secreto-de-prueba"));
        check(!prefs.disk.get("subsonic").contains("usuario-de-prueba"));
        check(reloaded.read("subsonic").equals(server));
        prefs.fail=true;
        fails(()->reloaded.write("subsonic","fallo"));
        check(initial.read("subsonic").equals(server));
        reloaded.write("subsonic","");
        check(initial.read("subsonic").isEmpty());
        for(String id:providers)check(initial.read(id).equals("synthetic-api-secret-"+id));
        initial.write("studio","studio-token-guarantee");
        check(!prefs.disk.get("studio").contains("studio-token-guarantee"));
        check(reloaded.read("studio").equals("studio-token-guarantee"));
        prefs.disk.put("studio",prefs.disk.get("openai"));
        fails(()->reloaded.read("studio"));
        reloaded.write("studio","");
        check(initial.read("studio").isEmpty());
        check(initial.read("openai").equals("synthetic-api-secret-openai"));
        String good=prefs.disk.get("eleven");
        initial.write("eleven","\""+example+"\"");
        DJKeys normalized=DJKeys.read(reloaded);
        check(example.equals(normalized.key("eleven")));
        check(!normalized.status(false).toString().contains(example));
        initial.write("eleven","sk-proj-synthetic");
        DJKeys wrong=DJKeys.read(reloaded);
        check(!wrong.has("eleven") && wrong.status(false).getBoolean("elevenFailed"));
        check(wrong.has("openai") && wrong.has("magnific") && wrong.has("gemini"));
        prefs.disk.put("eleven",good);
        prefs.disk.put("eleven",prefs.disk.get("openai"));
        fails(()->reloaded.read("eleven"));
        for(int position:new int[]{0,1,13,22,-1}){
            byte[] box=Base64.getDecoder().decode(good);
            box[position<0?box.length-1:position]^=1;
            prefs.disk.put("eleven",Base64.getEncoder().encodeToString(box));
            fails(()->reloaded.read("eleven"));
        }
        for(String value:new String[]{"","bad-data","AQ=="}){
            prefs.disk.put("eleven",value);
            fails(()->reloaded.read("eleven"));
        }
        reloaded.write("eleven","");
        check(reloaded.read("eleven").isEmpty() && keys.active.size()==providers.length-1);
        reloaded.write("eleven","");
        check(!prefs.disk.containsKey("eleven"));
        prefs.disk.put("eleven",good);
        fails(()->reloaded.read("eleven"));
        check(keys.active.size()==providers.length-1);
        reloaded.write("eleven","replacement");
        check(reloaded.read("eleven").equals("replacement"));
        prefs.disk.put("eleven",good);
        fails(()->reloaded.read("eleven"));
        for(String id:new String[]{null,"","unknown","openai.","MAGNIFIC"}){
            fails(()->reloaded.read(id));
            fails(()->reloaded.write(id,"x"));
        }
        keys.locked=true;
        fails(()->reloaded.read("openai"));
        fails(()->reloaded.write("openai","danger"));
        keys.locked=false;
        prefs.fail=true;
        fails(()->reloaded.write("openai","danger"));
        check(reloaded.read("openai").equals("synthetic-api-secret-openai"));
        check(reloaded.read("magnific").equals("synthetic-api-secret-magnific"));
        reloaded.write("magnific","changed");
        check(initial.read("magnific").equals("changed"));
        fails(()->reloaded.write("magnific",null));
        fails(()->reloaded.write("magnific",new String(new char[8193])));
        for(String id:providers)reloaded.write(id,"");
        check(keys.active.isEmpty() && prefs.disk.isEmpty());
        System.out.println("OK · "+checks+" comprobaciones de cifrado, separación de guion y voz y borrado independiente.");
    }
}
