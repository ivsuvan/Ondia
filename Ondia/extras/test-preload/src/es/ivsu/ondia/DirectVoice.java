package es.ivsu.ondia;
import org.json.*;
class DirectVoice {
 static class Failure extends RuntimeException{Failure(){super("Fallo de guion simulado.");}}
 static volatile Writer last;
 static volatile boolean fail,block;
 static volatile String forcedBridge;
 static final class Writer {
    volatile boolean cancelled;
    String key;
    JSONObject received;
    JSONObject compose(String key,JSONObject body,boolean gemini){
       if(gemini?(!"gem-test".equals(key)&&!"gem-new".equals(key)) : !"test".equals(key))
           throw new AssertionError("wrong key sent to writer");
       if(body.has("_session") || body.has("_eleven") || body.has("_gemini") || body.has("_magnific")
               || body.optBoolean("preview") || gemini && body.optBoolean("research"))
           throw new AssertionError("invalid script request");
       this.key=key;received=body;
       last=this;
       if(fail)throw new Failure();
       if(block)new Robot("writer","busy").await();
       if(body.optBoolean("outro"))
           return new JSONObject().put("text",forcedBridge==null?"Se despide "+body.getJSONObject("current").optString("title"):forcedBridge);
       return new JSONObject().put("text",(gemini?"Gemini presenta ":"Presento ")+body.getJSONObject("current").optString("title"));
    }
    void cancel(){cancelled=true;}
 }
 static JSONObject generate(String key,JSONObject body){return Robot.online("direct",body);}
}
