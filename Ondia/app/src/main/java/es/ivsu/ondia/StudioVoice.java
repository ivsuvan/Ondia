package es.ivsu.ondia;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.Proxy;
import java.net.URI;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.HashSet;
import java.util.Locale;
import org.json.JSONArray;
import org.json.JSONObject;

/** Cliente de VoiceStudio y Ondia Mac. El destino y sus credenciales se guardan juntos. */
final class StudioVoice {
    static final class Failure extends Exception {
        Failure(String message){super(message);}
    }
    final String base;
    private final String token,pin;
    final boolean ondia,phone;

    StudioVoice(String address,String token,String pin,boolean ondia) throws Failure {
        this(address,token,pin,ondia,false);
    }
    private StudioVoice(String address,String token,String pin,boolean ondia,boolean phone) throws Failure {
        base=address(address);
        if(token==null || !token.matches("[!-~]{0,2048}"))
            throw new Failure("Pega solo la clave del estudio, sin espacios.");
        if(pin==null || !(pin.isEmpty() || pin.matches("[0-9]{6}")))
            throw new Failure("El PIN de VoiceStudio tiene seis cifras.");
        this.token=token;this.pin=pin;this.ondia=ondia;this.phone=phone;
    }

    private static boolean privateIP(String host){
        if("localhost".equals(host) || "[::1]".equals(host) || "::1".equals(host))return true;
        if(!host.matches("[0-9]{1,3}(?:\\.[0-9]{1,3}){3}"))return false;
        String[] parts=host.split("\\.");
        for(String p:parts)if((p.length()>1 && p.startsWith("0")) || Integer.parseInt(p)>255)return false;
        int a=Integer.parseInt(parts[0]),b=Integer.parseInt(parts[1]);
        return a==127 || a==10 || a==100 && b>=64 && b<128 || a==192 && b==168 || a==172 && b>=16 && b<=31;
    }
    static String address(String raw) throws Failure {
        try{
            if(raw==null || raw.length()>512)throw new IllegalArgumentException();
            URI uri=new URI(raw.trim());
            String scheme=uri.getScheme().toLowerCase(Locale.ROOT);
            String host=uri.getHost().toLowerCase(Locale.ROOT);
            int port=uri.getPort();
            if(host.isEmpty() || host.contains("%") || uri.getRawUserInfo()!=null ||
               uri.getRawFragment()!=null || uri.getRawQuery()!=null || uri.getRawAuthority().endsWith(":") ||
               port==0 || port>65535)throw new IllegalArgumentException();
            if(scheme.equals("http")){
                if(!privateIP(host))throw new Failure("Para HTTP usa una IP privada de tu red. En Internet utiliza HTTPS.");
            }else if(!scheme.equals("https"))throw new IllegalArgumentException();
            String path=uri.getRawPath();
            if(path==null)path="";
            path=path.replaceFirst("/$","").replaceFirst("/v1(?:/audio/(?:voices|speech))?$","");
            if(!path.matches("(?:/[A-Za-z0-9._~-]+)*") || path.contains("//"))throw new IllegalArgumentException();
            for(String segment:path.split("/"))if(segment.equals(".") || segment.equals(".."))throw new IllegalArgumentException();
            if(host.indexOf(':')>=0 && !host.startsWith("["))host="["+host+"]";
            return scheme+"://"+host+(port>0?":"+port:"")+path;
        }catch(Failure e){throw e;}
        catch(Exception e){throw new Failure("Escribe la URL completa del estudio, con http:// o https:// y el puerto.");}
    }

    String pack() throws Exception {
        return new JSONObject().put("url",base).put("token",token).put("pin",pin).put("ondia",ondia).put("phone",phone).toString();
    }
    static StudioVoice unpack(String value) throws Exception {
        if(value==null || value.isEmpty())return null;
        JSONObject row=new JSONObject(value);
        return new StudioVoice(row.getString("url"),row.getString("token"),row.getString("pin"),row.getBoolean("ondia"),row.optBoolean("phone",false));
    }
    StudioVoice identified(boolean mac,boolean mobile) throws Failure {
        return mac==ondia && mobile==phone?this:new StudioVoice(base,token,pin,mac,mobile);
    }
    boolean privateValue(String s){
        return !token.isEmpty() && (s.equals(token) || token.length()>=6 && s.contains(token)) || !pin.isEmpty() && s.contains(pin);
    }
    static boolean validId(String id){
        return id!=null && id.matches("[\\p{L}\\p{M}0-9][\\p{L}\\p{M}0-9 ._:+'-]{0,127}") &&
               !id.matches("(?i)^(sk[-_]|fp_|mgf_|bearer).*");
    }
    static boolean validModel(String model){
        return model!=null && model.matches("(?:tts-1|voxcpm2|omnivoice|omnivoice-gguf)");
    }
    private String label(String s,int max){
        if(s.isEmpty() || s.length()>max || privateValue(s) || s.matches("(?i).*(?:[\\p{C}<>@]|://|\\b(?:sk[-_]|fp_|mgf_|bearer)).*"))return "";
        return s.trim();
    }
    static final class Catalog {
        final StudioVoice server;
        final JSONArray rows;
        Catalog(StudioVoice server,JSONArray rows){this.server=server;this.rows=rows;}
    }
    Catalog parse(JSONObject data) throws Exception {
        JSONArray array=data.optJSONArray("voices");
        if(array==null)throw new Failure("La dirección no devuelve un catálogo de VoiceStudio u Ondia.");
        HashSet<String> seen=new HashSet<>();
        JSONArray rows=new JSONArray();
        for(int i=0;i<array.length() && rows.length()<500;i++){
            JSONObject row=array.optJSONObject(i);
            if(row==null || "openai_alias".equals(row.optString("type")))continue;
            String id=row.optString("voice_id",row.optString("id","")).trim();
            if("default".equals(id) || !validId(id) || privateValue(id) || !seen.add(id))continue;
            String name=label(row.optString("name",""),90);
            String lang=label(row.optString("language",""),24);
            rows.put(new JSONObject().put("id",id).put("name",name.isEmpty()?id:name).put("language",lang));
        }
        return new Catalog(identified(data.optBoolean("ondia",false),false),rows);
    }
    Catalog catalog() throws Failure {
        try{
            Request req=new Request();
            byte[] data=req.download(this,null,1024*1024,"voices");
            if(data!=null)return parse(new JSONObject(new String(data,StandardCharsets.UTF_8)));
            // La app VoiceStudio para móviles solo anuncia su modelo activo.
            byte[] reply=req.download(this,null,128*1024,"models");
            JSONArray models=new JSONObject(new String(reply,StandardCharsets.UTF_8)).getJSONArray("data");
            for(int i=0;i<models.length();i++){
                JSONObject m=models.optJSONObject(i);
                if(m!=null && "speech".equals(m.optString("capability")))
                    return new Catalog(identified(false,true),new JSONArray());
            }
            throw new Failure("Activa la síntesis de voz en la API del otro móvil.");
        }catch(Failure e){throw e;}
        catch(Exception e){throw new Failure("El catálogo del estudio no se ha podido leer.");}
    }

    static String delivery(String dialect,String expression,String style,String persona,String kind){
        String accent="sur".equals(dialect)?"Light Andalusian Spanish":"canarias".equals(dialect)?"Soft Canarian Spanish":
                "libre".equals(dialect)?"Spanish":"Castilian Spanish from Spain";
        String energy="bold".equals(expression)?"expressive, varied pitch":"soft".equals(expression)?"understated":"natural phrasing";
        String tone="Nocturno".equals(style)?"warm and unhurried":"Enérgico".equals(style)?"bright, brisk":
                "Minimalista".equals(style)?"calm and direct":"conversational";
        String character="canalla".equals(persona)?"dry wit":"melomano".equals(persona)?"curious":
                "sereno".equals(persona)?"relaxed":"friendly";
        String focus;
        switch(kind){
            case "joke":focus="slight pause before the deadpan punchline";break;
            case "story":focus="intimate storytelling, land the final detail softly";break;
            case "detail":focus="stress one interesting detail";break;
            case "block":focus="build anticipation, crisp finish";break;
            case "play":case "callback":focus="lightly amused, playful aside";break;
            case "welcome":focus="greet one listener, gentle smile";break;
            case "short":focus="quick aside, clear ending";break;
            case "link":focus="subtle lift at the transition";break;
            default:focus="give the artist name room";
        }
        return accent+", "+character+", "+tone+", "+energy+", "+focus;
    }

    JSONObject payload(String text,String voice,String model,int pace,String instructions) throws Exception {
        if(text==null || text.isEmpty() || text.length()>900 || !validId(voice) || privateValue(voice) ||
                !validModel(model) || ondia && !"tts-1".equals(model))
            throw new Failure("Revisa el guion, el modelo y la voz del estudio.");
        String safe=text.replace('[',' ').replace(']',' ').replace('(',' ').replace(')',' ').replaceAll("\\s+"," ").trim();
        if(safe.isEmpty())throw new Failure("El guion está vacío.");
        JSONObject body=new JSONObject().put("input",safe).put("voice",voice).put("model",model)
                .put("speed",Math.min(115,Math.max(85,pace))/100.0).put("response_format","wav");
        if(phone){
            body.remove("model");
            return body.put("voice","default");
        }
        if(!ondia)body.put("language","es");
        if(instructions!=null && !instructions.isEmpty())body.put("instructions",instructions);
        return body;
    }
    static final class Request {
        private volatile boolean cancelled;
        private volatile HttpURLConnection pending;
        void cancel(){
            cancelled=true;
            HttpURLConnection c=pending;
            if(c!=null)new Thread(c::disconnect,"cancelar-voz").start();
        }
        private void check() throws InterruptedException {
            if(cancelled || Thread.currentThread().isInterrupted())throw new InterruptedException();
        }
        byte[] generate(StudioVoice studio,String text,String voice,String model,int pace,String instructions) throws Exception {
            byte[] wav=download(studio,studio.payload(text,voice,model,pace,instructions),8*1024*1024,"speech");
            if(wav.length<500 || !new String(wav,0,4,StandardCharsets.US_ASCII).equals("RIFF")
                    || !new String(wav,8,4,StandardCharsets.US_ASCII).equals("WAVE"))
                throw new Failure("El estudio no ha enviado una voz WAV válida.");
            return wav;
        }
        private byte[] download(StudioVoice studio,JSONObject body,int limit,String endpoint) throws Failure {
            boolean speech=body!=null;
            HttpURLConnection c=null;
            try{
                check();
                URL url=new URL(studio.base+("models".equals(endpoint)?"/v1/models":"/v1/audio/"+endpoint));
                c=(HttpURLConnection)("http".equals(url.getProtocol())?url.openConnection(Proxy.NO_PROXY):url.openConnection());
                pending=c;
                check();
                c.setConnectTimeout(7000);
                c.setReadTimeout(speech?172000:12000);
                c.setInstanceFollowRedirects(false);
                c.setUseCaches(false);
                c.setRequestProperty("Accept-Encoding","identity");
                c.setRequestProperty("Accept",speech?"audio/wav, application/octet-stream":"application/json");
                if(!studio.token.isEmpty())c.setRequestProperty("Authorization","Bearer "+studio.token);
                if(!studio.pin.isEmpty())c.setRequestProperty("X-OmniVoice-Pin",studio.pin);
                if(speech){
                    c.setRequestMethod("POST");c.setDoOutput(true);
                    c.setRequestProperty("Content-Type","application/json; charset=utf-8");
                    byte[] data=body.toString().getBytes(StandardCharsets.UTF_8);
                    c.setFixedLengthStreamingMode(data.length);
                    try(OutputStream out=c.getOutputStream()){check();out.write(data);}
                }
                check();
                int status=c.getResponseCode();
                if(status==401 || status==403)throw new Failure("Revisa la clave o el PIN. El enlace puede haber caducado.");
                if(status==400 || status==409 || status==422)throw new Failure("Revisa el ID de voz y el modelo instalado en el estudio.");
                if(status==429 || status==503)throw new Failure("El estudio está ocupado o preparando el modelo. Prueba en un momento.");
                if((status==404 || status==405) && "voices".equals(endpoint))return null;
                if(status==404)throw new Failure("No se encontró el recurso. Comprueba la URL del estudio y el perfil.");
                if(status!=200)throw new Failure("El estudio no ha respondido correctamente (HTTP "+status+").");
                if(c.getContentLengthLong()>limit)throw new Failure("La respuesta del estudio es demasiado grande.");
                try(InputStream input=c.getInputStream();ByteArrayOutputStream out=new ByteArrayOutputStream()){
                    byte[] data=new byte[16384];
                    int n;
                    while((n=input.read(data))!=-1){
                        check();
                        if(out.size()+n>limit)throw new Failure("La respuesta del estudio es demasiado grande.");
                        out.write(data,0,n);
                    }
                    return out.toByteArray();
                }
            }catch(Failure e){throw e;}
            catch(java.net.SocketTimeoutException e){throw new Failure("El estudio ha tardado demasiado en responder.");}
            catch(Exception e){throw new Failure("No se pudo conectar. Comprueba que el estudio está activo y la red es accesible.");}
            finally{pending=null;if(c!=null)c.disconnect();}
        }
    }
}
