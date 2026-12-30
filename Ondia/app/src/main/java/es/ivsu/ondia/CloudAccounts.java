package es.ivsu.ondia;

import android.accounts.Account;
import android.accounts.AccountManager;
import android.content.Context;
import android.content.SharedPreferences;
import java.time.*;
import java.util.Base64;
import org.json.*;
import static es.ivsu.ondia.CollectionStore.put;

/** Sesiones y mediciones privadas del servicio. Solo se publica status(). */
final class CloudAccounts implements TripSuggestion.TextAccount {
    static final String GOOGLE_SCOPE="oauth2:https://www.googleapis.com/auth/cloud-platform";
    static final String GOOGLE="https://generativelanguage.googleapis.com/v1beta";
    static final String GROK="https://api.grok.com/v1";
    static final String[] IDS={"chatgpt","gemini","grok","openai"};
    final ChatPlan chat;
    private final AccountManager manager;
    private final KeyVault vault;
    private final SharedPreferences usage;
    private volatile JSONObject google=new JSONObject();
    private volatile String model="";
    private volatile String error="";
    volatile int revision;

    CloudAccounts(Context context){
        this(AccountManager.get(context),new KeyVault(context),context.getSharedPreferences("dj_usage",Context.MODE_PRIVATE));
    }
    CloudAccounts(AccountManager manager,KeyVault vault,SharedPreferences usage){
        this.manager=manager;
        this.vault=vault;
        this.usage=usage;
        chat=new ChatPlan(vault);
    }
    void load(){
        try{chat.load();}catch(Exception e){error="Vuelve a iniciar sesión con ChatGPT.";}
        try{
            String saved=vault.read("google");
            if(!saved.isEmpty())google=new JSONObject(saved);
        }catch(Exception e){error="Vuelve a autorizar Google.";}
        revision++;
    }
    boolean google(){return google.has("account");}
    boolean available(String id,DJKeys keys){
        if("chatgpt".equals(id))return chat.available();
        if("gemini".equals(id)&&google())return true;
        return keys.has(id);
    }
    void google(String account,String project,String token)throws Exception{
        if(!project.matches("[a-z][a-z0-9-]{4,28}[a-z0-9]")||account.isEmpty()||token==null||token.isEmpty())
            throw new AIHTTP.Problem(0,"Faltan la cuenta o el ID del proyecto en Google Cloud.");
        AIHTTP.json(AIHTTP.call(GOOGLE+"/models",token,project,null,false,null)).getJSONArray("models");
        JSONObject next=new JSONObject().put("account",account).put("project",project);
        vault.write("google",next.toString());
        google=next;
    }
    void forgetGoogle()throws Exception{
        vault.write("google","");
        google=new JSONObject();
    }
    void changed(String id){
        revision++;
        if("chatgpt".equals(id))model="";
        usage.edit().remove(id+".pause").remove(id+".remaining").remove(id+".limit").remove(id+".checked").apply();
        error="";
    }
    private synchronized void today(String id){
        String date=LocalDate.now().toString();
        if(!date.equals(usage.getString(id+".day","")))
            usage.edit().putString(id+".day",date).remove(id+".requests").remove(id+".scripts")
                .remove(id+".voices").remove(id+".text").remove(id+".errors").apply();
    }
    JSONObject status(){
        JSONObject out=new JSONObject();
        put(out,"chat",chat.account());put(out,"plan",chat.available());put(out,"model",model);
        put(out,"google",google.optString("account",""));put(out,"error",error);
        for(String id:IDS){
            today(id);
            JSONObject stats=new JSONObject();
            for(String key:new String[]{"requests","scripts","voices","text","errors","cap","pause","remaining","limit","checked"})
                put(stats,key,usage.getLong(id+"."+key,("remaining".equals(key)||"limit".equals(key))?-1:0));
            put(out,id,stats);
        }
        return out;
    }
    String variety(String id,String preference){
        today(id);
        long total=usage.getLong(id+".cap",0);
        long remaining=total>0?Math.max(0,total-usage.getLong(id+".requests",0)):-1;
        String local=ScriptVariety.mode(preference,remaining,total);
        long remote=usage.getLong(id+".remaining",-1),limit=usage.getLong(id+".limit",-1);
        String provider=ScriptVariety.mode(preference,remote,limit);
        if(usage.getLong(id+".pause",0)>System.currentTimeMillis())return ScriptVariety.mode(preference,0,0);
        if("save".equals(local)||"save".equals(provider))return "save";
        if(remote<0)return local;
        return total<=0||"fresh".equals(local)?provider:local;
    }
    void cap(String id,long value){
        usage.edit().putLong(id+".cap",Math.max(0,Math.min(value,10000))).apply();
    }
    private synchronized void increment(String id,String key){
        String name=id+"."+key;
        usage.edit().putLong(name,usage.getLong(name,0)+1).apply();
    }
    private synchronized void start(String id)throws AIHTTP.Problem{
        today(id);
        long pause=usage.getLong(id+".pause",0),cap=usage.getLong(id+".cap",0);
        if(pause>System.currentTimeMillis())throw new AIHTTP.Problem(429,"Proveedor en pausa. Consulta Cuentas y consumo.");
        if(cap>0&&usage.getLong(id+".requests",0)>=cap)throw new AIHTTP.Problem(429,"Límite diario de Ondia alcanzado.");
        increment(id,"requests");
    }
    private static long number(String str){
        try{return Long.parseLong(str);}catch(Exception e){return -1;}
    }
    static long until(String value,long now){
        long seconds=number(value);
        if(seconds>=0&&seconds<31536000)return now+seconds*1000;
        try{return ZonedDateTime.parse(value,java.time.format.DateTimeFormatter.RFC_1123_DATE_TIME).toInstant().toEpochMilli();}
        catch(Exception e){return Long.MAX_VALUE;}
    }
    AIHTTP.Limits observer(String id){
        return (c,status)->{
            SharedPreferences.Editor edit=usage.edit();
            if(status==429)edit.putLong(id+".pause",until(c.getHeaderField("Retry-After"),System.currentTimeMillis()));
            for(String k:new String[]{"remaining","limit"}){
                long n=number(c.getHeaderField("x-ratelimit-"+k+"-requests"));
                if(n>=0)edit.putLong(id+"."+k,n);
            }
            edit.apply();
        };
    }
    interface Job<T>{T run()throws Exception;}
    <T>T measure(String id,String kind,Job<T> job)throws Exception{
        start(id);
        try{
            T result=job.run();
            increment(id,kind);
            return result;
        }catch(Exception e){
            increment(id,"errors");
            if((e instanceof AIHTTP.Problem && ((AIHTTP.Problem)e).status==429 ||
                    e instanceof DirectVoice.Failure && ((DirectVoice.Failure)e).limited)
                    && usage.getLong(id+".pause",0)<=System.currentTimeMillis())
                usage.edit().putLong(id+".pause",Long.MAX_VALUE).apply();
            throw e;
        }
    }
    private byte[] request(String id,String key,String path,JSONObject body)throws Exception{
        String base=ChatPlan.API,project="",token=key;
        switch(id){
            case "chatgpt":token=chat.access();break;
            case "gemini":
                base=GOOGLE;
                JSONObject g=google;
                if(g.has("account")){
                    project=g.getString("project");
                    token=manager.blockingGetAuthToken(new Account(g.getString("account"),"com.google"),GOOGLE_SCOPE,false);
                }else project=null;
                break;
            case "grok":base=GROK;break;
            case "openai":break;
            default:throw new IllegalArgumentException();
        }
        if(token==null||token.isEmpty())throw new AIHTTP.Problem(401,"Vuelve a conectar el proveedor.");
        try{
            return AIHTTP.call(base+path,token,project,body==null?null:body.toString(),false,observer(id));
        }catch(AIHTTP.Problem e){
            if(e.status==401&&"gemini".equals(id)&&project!=null)manager.invalidateAuthToken("com.google",token);
            throw e;
        }
    }
    void check(String id,String key,boolean manual)throws Exception{
        JSONObject catalog=AIHTTP.json(request(id,key,"/models",null));
        if("chatgpt".equals(id))model=firstModel(catalog);
        else catalog.getJSONArray("gemini".equals(id)?"models":"data");
        SharedPreferences.Editor edit=usage.edit().putLong(id+".checked",System.currentTimeMillis());
        if(manual&&usage.getLong(id+".pause",0)==Long.MAX_VALUE)edit.remove(id+".pause");
        edit.apply();
    }
    static String firstModel(JSONObject data)throws Exception{
        JSONArray list=data.getJSONArray("models");
        for(int i=0;i<list.length();i++){
            JSONObject row=list.getJSONObject(i);
            String slug=row.optString("slug","");
            if(slug.matches("[a-zA-Z0-9_.-]{1,120}")&&"list".equals(row.optString("visibility","")))return slug;
        }
        throw new AIHTTP.Problem(403,"Este plan de ChatGPT no ofrece modelos para Ondia.");
    }
    static JSONObject prompt(String id,String model,JSONObject input)throws Exception{
        String instruction=input.getString("instructions"),text=input.getString("input");
        if("gemini".equals(id)){
            JSONObject system=new JSONObject().put("parts",new JSONArray().put(new JSONObject().put("text",instruction)));
            JSONObject user=new JSONObject().put("role","user").put("parts",new JSONArray().put(new JSONObject().put("text",text)));
            return new JSONObject().put("systemInstruction",system).put("contents",new JSONArray().put(user));
        }
        JSONArray messages=new JSONArray();
        boolean plan="chatgpt".equals(id);
        if(!plan)messages.put(new JSONObject().put("role","system").put("content",instruction));
        messages.put(new JSONObject().put("role","user").put("content",text));
        JSONObject out=new JSONObject().put("model",plan?model:"grok-4.7").put("store",false).put("input",messages);
        if(plan)out.put("stream",true).put("instructions",instruction);
        return out;
    }
    @Override public boolean linked(String id){
        return "chatgpt".equals(id)?chat.available():"gemini".equals(id)&&google();
    }
    // Listas, traducciones y propuestas de viaje solo tras una petición expresa.
    @Override public JSONObject query(String name,String key,JSONObject data)throws Exception{
        String id=name.toLowerCase(java.util.Locale.ROOT);
        if("chatgpt".equals(id)&&model.isEmpty())check(id,key,false);
        try{
            return measure(id,"text",()->{
                if("openai".equals(id))return AIHTTP.json(request(id,key,"/responses",data));
                if("gemini".equals(id)){
                    JSONArray messages=data.getJSONArray("messages");
                    JSONObject prompt=new JSONObject().put("instructions",messages.getJSONObject(0).getString("content"))
                            .put("input",messages.getJSONObject(1).getString("content"));
                    JSONObject body=prompt(id,"",prompt);
                    JSONObject shape=data.getJSONObject("response_format").getJSONObject("json_schema").getJSONObject("schema");
                    body.put("generationConfig",new JSONObject().put("responseMimeType","application/json")
                            .put("responseJsonSchema",shape).put("maxOutputTokens",data.getInt("max_tokens")));
                    JSONObject reply=AIHTTP.json(request(id,key,"/models/gemini-3.8-flash:generateContent",body));
                    JSONObject row=reply.getJSONArray("candidates").getJSONObject(0);
                    if(!"STOP".equals(row.optString("finishReason")))throw WriterModel.invalid();
                    JSONArray parts=row.getJSONObject("content").getJSONArray("parts");
                    JSONObject message=new JSONObject().put("content",parts.getJSONObject(parts.length()-1).getString("text"));
                    return new JSONObject().put("choices",new JSONArray().put(new JSONObject().put("message",message).put("finish_reason","stop")));
                }
                JSONObject body=prompt(id,model,data).put("text",data.getJSONObject("text"));
                byte[] raw=request(id,key,"/responses",body);
                return "chatgpt".equals(id)?AIHTTP.completed(raw):AIHTTP.json(raw);
            });
        }catch(AIHTTP.Problem problem){throw new WriterModel.Problem(problem.getMessage());}
    }
    JSONObject compose(String id,String key,JSONObject body)throws Exception{
        JSONObject context=DirectVoice.context(body);
        JSONObject input=DirectVoice.request(context,DirectVoice.writing(body,body.optString("style","Cercano")));
        if("chatgpt".equals(id)&&model.isEmpty())check(id,key,false);
        return measure(id,"scripts",()->{
            boolean gemini="gemini".equals(id);
            byte[] raw=request(id,key,gemini?"/models/gemini-3.8-flash:generateContent":"/responses",prompt(id,model,input));
            JSONObject reply="chatgpt".equals(id)?AIHTTP.completed(raw):AIHTTP.json(raw);
            if(!gemini)return DirectVoice.extract(reply,context);
            JSONObject candidate=reply.getJSONArray("candidates").getJSONObject(0);
            if(!"STOP".equals(candidate.optString("finishReason")))throw new AIHTTP.Problem(0,"Gemini dejó el guion incompleto.");
            JSONArray parts=candidate.getJSONObject("content").getJSONArray("parts");
            return DirectVoice.validate(parts.getJSONObject(parts.length()-1).getString("text"),new JSONObject(),context);
        });
    }
    static JSONObject speech(String id,String voice,String text,String style,int pace)throws Exception{
        if("grok".equals(id))return new JSONObject().put("text",text).put("voice_id",voice).put("language","es-ES")
                .put("speed",pace/100.0).put("output_format",new JSONObject().put("codec","mp3"));
        if(!"gemini".equals(id))throw new IllegalArgumentException();
        JSONObject meta=new JSONObject().put("type","speech_metadata").put("style",style);
        JSONObject line=new JSONObject().put("type","text").put("text",text).put("annotations",new JSONArray().put(meta));
        JSONObject step=new JSONObject().put("type","user_input").put("content",new JSONArray().put(line));
        JSONObject config=new JSONObject().put("speech_config",new JSONArray().put(new JSONObject().put("voice",voice)));
        return new JSONObject().put("model","gemini-3.8-flash-tts").put("store",false).put("input",new JSONArray().put(step))
                .put("response_format",new JSONObject().put("type","audio")).put("generation_config",config);
    }
    static byte[] wave(JSONObject reply)throws Exception{
        JSONArray steps=reply.getJSONArray("steps");
        for(int i=0;i<steps.length();i++){
            JSONObject step=steps.getJSONObject(i);
            if(!"model_output".equals(step.optString("type")))continue;
            JSONArray content=step.getJSONArray("content");
            for(int j=0;j<content.length();j++){
                JSONObject part=content.getJSONObject(j);
                if("audio".equals(part.optString("type"))){
                    byte[] data=Base64.getDecoder().decode(part.getString("data"));
                    if(data.length>44&&data[0]=='R'&&data[1]=='I'&&data[2]=='F'&&data[3]=='F')return data;
                }
            }
        }
        throw new AIHTTP.Problem(0,"Gemini no devolvió audio WAV.");
    }
    byte[] speak(String id,String key,String voice,String text,String style,int pace)throws Exception{
        return measure(id,"voices",()->{
            boolean gemini="gemini".equals(id);
            byte[] raw=request(id,key,gemini?"/interactions":"/tts",speech(id,voice,text,style,pace));
            return gemini?wave(AIHTTP.json(raw)):raw;
        });
    }
}
