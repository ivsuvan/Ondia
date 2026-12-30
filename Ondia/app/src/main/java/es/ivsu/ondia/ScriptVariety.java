package es.ivsu.ondia;

import java.util.LinkedHashMap;
import java.util.Map;
import org.json.JSONArray;
import org.json.JSONObject;

/** Solo vive en la sesión. Las canciones, nombres y guiones no se escriben en disco. */
final class ScriptVariety {
    private final Map<String,String> lines=new LinkedHashMap<String,String>(64,.75f,true){
        @Override protected boolean removeEldestEntry(Map.Entry<String,String> entry){return size()>64;}
    };
    static String mode(String value,long remaining,long total){
        if("save".equals(value)||"balanced".equals(value)||"fresh".equals(value))return value;
        if(remaining<0)return "balanced";
        if(remaining<=2 || total>0&&remaining<=total*.20)return "save";
        return total>0&&remaining>total*.60?"fresh":"balanced";
    }
    static int memory(String mode){return "fresh".equals(mode)?64:"save".equals(mode)?8:32;}
    static String key(JSONObject data){
        if(data.optBoolean("preview")||data.optBoolean("outro")||data.optBoolean("research")
                ||data.has("blockLabel")||!data.optString("fact","").isEmpty()||data.isNull("current"))return "";
        // Una referencia al tema anterior, al siguiente o al tramo del día debe seguir siendo cierta.
        JSONArray fields=new JSONArray();
        for(String name:new String[]{"current","previous","upcoming","moment","slot","persona","style","station","listener","soul"})
            fields.put(data.opt(name));
        return fields.toString();
    }
    synchronized String reuse(String mode,String key,JSONArray recent){
        if(key.isEmpty()||"fresh".equals(mode))return null;
        String line=lines.get(key);
        if(line==null)return null;
        int skip="save".equals(mode)?1:10;
        if(recent.length()<skip)return null;
        for(int i=recent.length()-skip;i<recent.length();i++)
            if(line.equalsIgnoreCase(recent.optString(i,"").trim()))return null;
        return line;
    }
    synchronized void save(String mode,String key,String line){
        if(!key.isEmpty()&&!"fresh".equals(mode)&&!line.trim().isEmpty())lines.put(key,line.trim());
    }
}
