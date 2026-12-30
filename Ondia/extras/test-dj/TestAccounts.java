package es.ivsu.ondia;

import java.nio.charset.StandardCharsets;
import java.security.*;
import java.security.interfaces.RSAPublicKey;
import java.util.Base64;
import org.json.*;

/** Protocolos y ajustes sin conexiones de red ni credenciales de proveedores. */
public final class TestAccounts {
    private static int total;
    private static void check(boolean ok){if(!ok)throw new AssertionError();total++;}
    interface Attempt{void run()throws Exception;}
    static void reject(Attempt a)throws Exception{
        try{a.run();throw new AssertionError();}catch(Exception expected){total++;}
    }
    static String encode(byte[] bytes){return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);}
    static byte[] utf8(String value){return value.getBytes(StandardCharsets.UTF_8);}
    static void identity()throws Exception{
        check(ChatPlan.challenge("dBjftJeZ4CVP-mB92K27uhbUJU1p1r_wW1gFWFOEjXk").equals("E9Melhoa2OwvFrEMTJguCHaoeK1t8URWbuGJSstw-cM"));
        check(ChatPlan.granted("openid "+ChatPlan.USE));
        check(!ChatPlan.granted("openid"));
        String line="GET /auth/callback?code=ok&state=state&client_id=client HTTP/1.1";
        check("client".equals(ChatPlan.callback(line,"state").get("client_id")));
        reject(()->ChatPlan.callback(line,"other"));
        reject(()->ChatPlan.callback(line.replace("?","?state=state&"),"state"));
        reject(()->ChatPlan.callback(line.replace("GET","POST"),"state"));
        KeyPairGenerator gen=KeyPairGenerator.getInstance("RSA");
        gen.initialize(2048);
        KeyPair pair=gen.generateKeyPair();
        RSAPublicKey pub=(RSAPublicKey)pair.getPublic();
        JSONArray jwks=new JSONArray().put(new JSONObject().put("kty","RSA").put("kid","test")
                .put("n",encode(pub.getModulus().toByteArray())).put("e",encode(pub.getPublicExponent().toByteArray())));
        JSONObject claims=new JSONObject().put("iss",ChatPlan.ISSUER).put("aud","client").put("sub","local")
                .put("nonce","unique").put("exp",2000);
        String data=encode(utf8("{\"alg\":\"RS256\",\"kid\":\"test\"}"))+"."+encode(utf8(claims.toString()));
        Signature signer=Signature.getInstance("SHA256withRSA");
        signer.initSign(pair.getPrivate());signer.update(utf8(data));
        String signed=data+"."+encode(signer.sign());
        check(ChatPlan.identity(signed,"client","unique",jwks,1000).getString("sub").equals("local"));
        reject(()->ChatPlan.identity(signed,"other","unique",jwks,1000));
        reject(()->ChatPlan.identity(signed,"client","replay",jwks,1000));
        reject(()->ChatPlan.identity(signed,"client","unique",jwks,2000));
        reject(()->ChatPlan.identity(signed,"client","unique",new JSONArray(),1000));
    }
    static void providers()throws Exception{
        JSONObject catalog=new JSONObject().put("models",new JSONArray()
            .put(new JSONObject().put("slug","private").put("visibility","hide"))
            .put(new JSONObject().put("slug","visible").put("visibility","list")));
        check("visible".equals(CloudAccounts.firstModel(catalog)));
        JSONObject source=new JSONObject().put("input","prueba").put("instructions","solo texto").put("max_output_tokens",23);
        JSONObject request=CloudAccounts.prompt("chatgpt","visible",source);
        check(request.getBoolean("stream")&&!request.getBoolean("store")&&!request.has("max_output_tokens"));
        check("user".equals(request.getJSONArray("input").getJSONObject(0).getString("role")));
        check(CloudAccounts.prompt("grok","",source).getString("model").equals("grok-4.7"));
        check(CloudAccounts.prompt("gemini","",source).has("systemInstruction"));
        JSONObject reply=AIHTTP.completed(utf8("event: response.completed\n"+
                "data: {\"type\":\"response.completed\",\"response\":{\"status\":\"completed\"}}\n\ndata: [DONE]\n"));
        check(reply.getString("status").equals("completed"));
        reject(()->AIHTTP.completed(utf8("data: {\"type\":\"response.output_text.delta\",\"delta\":\"parcial\"}\n")));
        try{
            AIHTTP.completed(utf8("data: {\"type\":\"error\",\"code\":\"subscription_sharing_usage_limit_exceeded\"}\n"));
            throw new AssertionError();
        }catch(AIHTTP.Problem limit){check(limit.status==429);}
        check(CloudAccounts.until("5",1000)==6000&&CloudAccounts.until(null,1000)==Long.MAX_VALUE);
        reject(()->CloudAccounts.speech("chatgpt","Kore","Prueba","",100));
        JSONObject gemini=CloudAccounts.speech("gemini","Kore","Prueba","Sereno",100);
        check(gemini.getJSONObject("generation_config").getJSONArray("speech_config").getJSONObject(0).getString("voice").equals("Kore"));
        JSONObject grok=CloudAccounts.speech("grok","luna","Prueba","",105);
        check(grok.getString("voice_id").equals("luna")&&grok.getDouble("speed")==1.05);
        byte[] wav=new byte[64];System.arraycopy(utf8("RIFF"),0,wav,0,4);
        JSONObject part=new JSONObject().put("type","audio").put("data",Base64.getEncoder().encodeToString(wav));
        JSONObject step=new JSONObject().put("type","model_output").put("content",new JSONArray().put(part));
        check(CloudAccounts.wave(new JSONObject().put("steps",new JSONArray().put(step))).length==64);
        reject(()->CloudAccounts.wave(new JSONObject().put("steps",new JSONArray())));
    }
    static void prefs()throws Exception{
        JSONObject o=new JSONObject().put("engine","grok").put("voice","luna").put("djWriter","chatgpt")
                .put("scriptVariety","save").put("_accounts","secret").put("_grok","secret");
        JSONObject saved=BackupPlan.androidOptions(o);
        check(!saved.toString().contains("secret"));
        JSONObject portable=BackupPlan.portableOptions(saved,null);
        check("chatgpt".equals(portable.optString("writerProvider")));
        JSONObject restored=BackupPlan.fromPortable(portable);
        check("luna".equals(restored.getString("voice"))&&"save".equals(restored.getString("scriptVariety")));
        CollectionStore.stripSecrets(o);check(!o.toString().contains("secret"));
        DJKeys keys=new DJKeys();keys.update("grok","only-in-memory",false);
        keys.attach(o);check(o.has("_grok")&&!o.has("_session"));
        check(!keys.status(false).toString().contains("only-in-memory"));
        JSONObject legacy=new JSONObject().put("engine","eleven").put("elevenWriter","openai");
        keys.update("openai","only-for-script",false);
        keys.attach(legacy);check(legacy.has("_session")&&!legacy.has("_grok"));
        legacy.put("djWriter","local");keys.attach(legacy);check(!legacy.has("_session"));
    }
    static void variety()throws Exception{
        check("balanced".equals(ScriptVariety.mode("auto",-1,-1)));
        check("balanced".equals(ScriptVariety.mode("auto",60,100)));
        check("save".equals(ScriptVariety.mode("auto",20,100)));
        check("save".equals(ScriptVariety.mode("auto",2,3)));
        check("fresh".equals(ScriptVariety.mode("auto",61,100)));
        check("fresh".equals(ScriptVariety.mode("fresh",0,10)));
        ScriptVariety cache=new ScriptVariety();
        JSONObject body=new JSONObject().put("current","A");
        String key=ScriptVariety.key(body);
        cache.save("save",key,"Prueba");
        JSONArray history=new JSONArray().put("Prueba");
        check(cache.reuse("save",key,history)==null);
        history.put("Otra");
        check("Prueba".equals(cache.reuse("save",key,history)));
        check(cache.reuse("balanced",key,history)==null);
        for(int i=0;i<9;i++)history.put("Otra "+i);
        check("Prueba".equals(cache.reuse("balanced",key,history)));
        check(cache.reuse("fresh",key,history)==null);
        check(cache.reuse("save",ScriptVariety.key(body.put("previous","B")),history)==null);
        check(ScriptVariety.key(body.put("research",true)).isEmpty());
    }
    static void usage()throws Exception{
        java.util.Map<String,Object> disk=new java.util.HashMap<>();
        ClassLoader loader=TestAccounts.class.getClassLoader();
        Class<?> editor=android.content.SharedPreferences.Editor.class;
        Object edits=java.lang.reflect.Proxy.newProxyInstance(loader,new Class<?>[]{editor},(p,m,a)->{
            switch(m.getName()){
                case "putLong":case "putString":disk.put((String)a[0],a[1]);return p;
                case "remove":disk.remove((String)a[0]);return p;
                case "apply":return null;
                default:throw new AssertionError(m.getName());
            }
        });
        Class<?> type=android.content.SharedPreferences.class;
        android.content.SharedPreferences prefs=(android.content.SharedPreferences)java.lang.reflect.Proxy.newProxyInstance(
            loader,new Class<?>[]{type},(p,m,a)->{
                if("edit".equals(m.getName()))return edits;
                if(m.getName().startsWith("get"))return disk.getOrDefault(a[0],a[1]);
                throw new AssertionError(m.getName());
            });
        CloudAccounts accounts=new CloudAccounts(null,null,prefs);
        accounts.cap("gemini",3);
        check(accounts.variety("gemini","auto").equals("fresh"));
        accounts.measure("gemini","scripts",()->"ok");
        check(accounts.variety("gemini","auto").equals("save"));
        accounts.measure("gemini","voices",()->"ok");
        reject(()->accounts.measure("gemini","scripts",()->{throw new java.io.IOException();}));
        reject(()->accounts.measure("gemini","scripts",()->{throw new AssertionError();}));
        JSONObject gemini=accounts.status().getJSONObject("gemini");
        check(gemini.getInt("requests")==3&&gemini.getInt("scripts")==1&&gemini.getInt("voices")==1&&gemini.getInt("errors")==1);
        disk.put("gemini.day","2000-01-01");
        check(accounts.status().getJSONObject("gemini").getInt("requests")==0&&accounts.status().getJSONObject("gemini").getInt("cap")==3);
        reject(()->accounts.measure("chatgpt","scripts",()->{throw new AIHTTP.Problem(429,"Límite");}));
        reject(()->accounts.measure("chatgpt","scripts",()->{throw new AssertionError();}));
        check(accounts.status().getJSONObject("chatgpt").getInt("requests")==1);
        CloudAccounts next=new CloudAccounts(null,null,prefs);
        check(next.status().getJSONObject("chatgpt").getLong("pause")==Long.MAX_VALUE);
        check(next.status().getJSONObject("grok").getInt("requests")==0);
    }
    public static void main(String[] args)throws Exception{
        identity();providers();prefs();variety();usage();
        System.out.println("Cuentas, voz y variedad · "+total+" comprobaciones OK");
    }
}
