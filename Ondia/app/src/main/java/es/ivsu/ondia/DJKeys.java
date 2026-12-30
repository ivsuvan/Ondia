package es.ivsu.ondia;

import java.util.HashMap;
import java.util.HashSet;
import org.json.JSONObject;
import static es.ivsu.ondia.CollectionStore.put;

/** Credenciales en memoria del servicio. El WebView solo recibe estado público. */
final class DJKeys {
    private static final String[] IDS={"openai","magnific","eleven","gemini","grok"};
    private final HashMap<String,String> values=new HashMap<>();
    private final HashSet<String> failed=new HashSet<>();

    static String name(String id){
        if("openai".equals(id))return "OpenAI";
        if("magnific".equals(id))return "Magnific";
        if("eleven".equals(id))return "ElevenLabs";
        if("gemini".equals(id))return "Gemini";
        if("grok".equals(id))return "Grok";
        return null;
    }
    // El portapapeles de Android puede incluir marcas de dirección, espacios
    // no separables o comillas. Nunca concatenar trozos de dos claves.
    static String elevenInput(String pasted){
        if(pasted==null)return "";
        String s=pasted.replaceAll("[\\p{Cf}]","").replaceAll("^[\\p{Z}\\s]+|[\\p{Z}\\s]+$","");
        if(s.regionMatches(true,0,"xi-api-key:",0,11))s=s.substring(11).trim();
        if(s.length()>1){
            char a=s.charAt(0),b=s.charAt(s.length()-1);
            if((a==b && (a=='"'||a=='\''||a=='`'))||(a=='“'&&b=='”')||(a=='‘'&&b=='’'))
                s=s.substring(1,s.length()-1).trim();
        }
        return s;
    }
    static boolean validElevenInput(String s){
        return s!=null && s.matches("[!-~]{12,1024}") && !s.startsWith("sk-proj-") &&
            !s.startsWith("sk-svcacct-") && !s.contains("://") && !s.contains("\"") && !s.contains("'");
    }
    static DJKeys read(KeyVault vault){
        DJKeys loaded=new DJKeys();
        for(String id:IDS){
            try{
                String saved=vault.read(id);
                if("eleven".equals(id)&&!saved.isEmpty()){
                    saved=elevenInput(saved);
                    if(!validElevenInput(saved)){loaded.update(id,"",true);continue;}
                }
                loaded.update(id,saved,false);
            }
            catch(Exception e){loaded.update(id,"",true);}
        }
        return loaded;
    }
    void update(String id,String value,boolean failure){
        if(name(id)==null)throw new IllegalArgumentException("Servicio desconocido.");
        if(failure)failed.add(id);else failed.remove(id);
        if(failure||value.isEmpty())values.remove(id);else values.put(id,value);
    }
    void clear(){values.clear();failed.clear();}
    String key(String id){return values.getOrDefault(id,"");}
    boolean has(String id){return values.containsKey(id);}
    boolean privateValue(String text){
        for(String key:values.values())if(text.contains(key))return true;
        return false;
    }
    JSONObject status(boolean busy){
        JSONObject state=new JSONObject();
        for(String id:IDS)put(state,id,has(id));
        put(state,"openFailed",failed.contains("openai"));
        put(state,"magFailed",failed.contains("magnific"));
        put(state,"elevenFailed",failed.contains("eleven"));
        put(state,"grokFailed",failed.contains("grok"));
        put(state,"geminiFailed",failed.contains("gemini"));
        put(state,"busy",busy);
        return state;
    }
    void availableWriters(JSONObject options){
        if(!has("openai")){put(options,"magWriter",false);put(options,"studioWriter",false);}
        String writer=options.optString("elevenWriter","local");
        if(!"local".equals(writer) && (!("openai".equals(writer)||"gemini".equals(writer))||!has(writer)))
            put(options,"elevenWriter","local");
    }
    // El argumento es siempre una copia de las preferencias. Solo el proveedor
    // de audio y el redactor seleccionados reciben las claves que necesitan.
    void attach(JSONObject job){
        String engine=job.optString("engine");
        job.remove("_session");job.remove("_magnific");job.remove("_eleven");job.remove("_gemini");job.remove("_grok");job.remove("_accounts");
        String chosen=job.optString("djWriter","auto");
        if("grok".equals(chosen)||"grok".equals(engine))put(job,"_grok",key("grok"));
        if("gemini".equals(chosen)||"gemini".equals(engine))put(job,"_gemini",key("gemini"));
        if("openai".equals(chosen))put(job,"_session",key("openai"));
        if("eleven".equals(engine)){
            job.remove("url");job.remove("token");
            put(job,"_eleven",key("eleven"));
            String writer=job.optString("elevenWriter","local");
            if("auto".equals(chosen)&&"openai".equals(writer))put(job,"_session",key("openai"));
            else if("auto".equals(chosen)&&"gemini".equals(writer))put(job,"_gemini",key("gemini"));
        }else{
            boolean mag="magnific".equals(engine);
            if("direct".equals(engine)||"auto".equals(chosen)&&(mag&&job.optBoolean("magWriter")||
                    "studio".equals(engine)&&job.optBoolean("studioWriter")))put(job,"_session",key("openai"));
            if(mag)put(job,"_magnific",key("magnific"));
        }
    }
}
