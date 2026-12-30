package es.ivsu.ondia;

import java.io.*;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.function.Predicate;
import javax.net.ssl.HttpsURLConnection;
import org.json.JSONArray;
import org.json.JSONObject;

/** Consultas de texto explícitas. La misma selección de guionista que las propuestas de viaje. */
class WriterModel {
    static final class Problem extends Exception {
        Problem(String message){super(message);}
    }

    private static final String OPEN="https://api.openai.com/v1/responses";
    private static final String GOOGLE="https://generativelanguage.googleapis.com/v1beta/openai/chat/completions";
    private static final String[] KEYS={"_grok","_gemini","_session","_eleven","_magnific","token"};
    private final JSONObject settings;
    private final Predicate<String> privateValue;
    final String provider;
    private final boolean google;
    private volatile boolean cancelled;
    private volatile HttpsURLConnection active;

    WriterModel(JSONObject settings,Predicate<String> privateValue){
        this.settings=settings;
        this.privateValue=privateValue;
        provider=TripSuggestion.provider(settings);
        google="Gemini".equals(provider);
    }

    void ready()throws Problem,InterruptedIOException{
        if(cancelled||Thread.currentThread().isInterrupted())throw new InterruptedIOException();
        if(provider.isEmpty())throw new Problem("Conecta tu cuenta y elige un guionista en Mi DJ.");
    }

    private boolean hasSecret(String text){
        for(String k:KEYS){
            String key=settings.optString(k);
            if(!key.isEmpty()&&text.contains(key))return true;
        }
        return false;
    }
    boolean sensitive(String text){return hasSecret(text)||privateValue.test(text)||Soul.isPrivate(text);}
    String checked(Object value,int limit)throws Problem{
        if(!(value instanceof String))throw invalid();
        String s=(String)value;
        if(s.isEmpty()||s.length()>limit||sensitive(s)||s.matches("(?s).*[\\p{Cc}\\p{Cf}\\p{Cs}\\p{Zl}\\p{Zp}<>].*")
                ||s.trim().isEmpty())throw invalid();
        return s.trim();
    }
    static Problem invalid(){return new Problem("El guionista devolvió una respuesta incompleta o no válida. Vuelve a intentarlo.");}

    void cancel(){
        cancelled=true;
        HttpsURLConnection c=active;
        if(c!=null)new Thread(c::disconnect,"ondia-cancelar-guion").start();
    }

    JSONObject query(String name,String instruction,JSONObject input,JSONObject fields,int tokens)throws Exception{
        ready();
        JSONObject schema=new JSONObject().put("type","object").put("properties",fields)
                .put("required",fields.names()).put("additionalProperties",false);
        JSONObject shape=new JSONObject().put("name",name).put("strict",true).put("schema",schema);
        JSONObject body=new JSONObject();
        if(google){
            JSONArray messages=new JSONArray().put(new JSONObject().put("role","system").put("content",instruction))
                    .put(new JSONObject().put("role","user").put("content",input.toString()));
            body.put("model","gemini-3.8-flash").put("messages",messages)
                    .put("response_format",new JSONObject().put("type","json_schema").put("json_schema",shape))
                    .put("max_tokens",tokens);
        }else{
            body.put("model","gpt-5.4-mini").put("store",false).put("instructions",instruction)
                    .put("input",input.toString()).put("text",new JSONObject().put("format",shape.put("type","json_schema")))
                    .put("max_output_tokens",tokens);
        }
        String payload=body.toString();
        if(payload.length()>100000||hasSecret(payload))throw new Problem("Revisa el texto. No se pueden enviar datos privados al guionista.");
        JSONObject response;
        if(settings.opt("_accounts") instanceof TripSuggestion.TextAccount){
            String key=settings.optString(google?"_gemini":"Grok".equals(provider)?"_grok":"_session");
            response=((TripSuggestion.TextAccount)settings.opt("_accounts")).query(provider,key,body);
        }else response=post(payload);
        ready();
        String result="";
        if(google){
            JSONObject choice=response.getJSONArray("choices").getJSONObject(0);
            if(!"stop".equals(choice.optString("finish_reason")))throw invalid();
            result=choice.getJSONObject("message").getString("content");
        }else{
            if(!"completed".equals(response.optString("status")))throw invalid();
            JSONArray out=response.getJSONArray("output");
            for(int i=0;i<out.length();i++){
                JSONObject item=out.getJSONObject(i);
                if(!"message".equals(item.optString("type")))continue;
                JSONArray parts=item.getJSONArray("content");
                if(!result.isEmpty()||parts.length()!=1||!"output_text".equals(parts.getJSONObject(0).optString("type")))throw invalid();
                result=parts.getJSONObject(0).getString("text");
            }
        }
        if(result.length()>64000||hasSecret(result))throw invalid();
        JSONObject value=new JSONObject(result);
        if(value.length()!=fields.length())throw invalid();
        return value;
    }

    // Los tests sustituyen únicamente el transporte. No se envían trazas ni respuestas HTTP a la interfaz.
    JSONObject post(String payload)throws Exception{
        byte[] data=payload.getBytes(StandardCharsets.UTF_8);
        HttpsURLConnection c=(HttpsURLConnection)new URL(google?GOOGLE:OPEN).openConnection();
        active=c;
        try{
            ready();
            c.setConnectTimeout(7000);c.setReadTimeout(42000);c.setInstanceFollowRedirects(false);
            c.setUseCaches(false);c.setRequestMethod("POST");c.setDoOutput(true);
            c.setRequestProperty("Content-Type","application/json");
            c.setRequestProperty("Authorization","Bearer "+settings.optString(google?"_gemini":"_session"));
            c.setFixedLengthStreamingMode(data.length);
            try(OutputStream out=c.getOutputStream()){ready();out.write(data);}
            ready();
            int status=c.getResponseCode();
            if(status==401||status==403)throw new Problem("Comprueba la clave y el acceso al modelo de "+provider+" en Mi DJ.");
            if(status==429)throw new Problem(provider+" ha alcanzado su límite de uso. Revisa tu cuota o inténtalo más tarde.");
            if(status!=200)throw new Problem(provider+" no pudo atender la petición. Inténtalo más tarde.");
            ByteArrayOutputStream bytes=new ByteArrayOutputStream();
            long until=System.nanoTime()+45_000_000_000L;
            try(InputStream in=c.getInputStream()){
                byte[] buffer=new byte[8192];
                for(int n;(n=in.read(buffer))!=-1;){
                    ready();
                    if(bytes.size()+n>196608||System.nanoTime()>=until)throw invalid();
                    bytes.write(buffer,0,n);
                }
            }
            return new JSONObject(new String(bytes.toByteArray(),StandardCharsets.UTF_8));
        }finally{active=null;c.disconnect();}
    }
}
