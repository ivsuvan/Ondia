package android.content;
import java.util.*;

public class SharedPreferences {
    private final Map<String,Object> map=new HashMap<>();
    public Map<String,Object> getAll(){return new HashMap<>(map);}
    public String getString(String k,String fallback){return (String)map.getOrDefault(k,fallback);}
    public boolean getBoolean(String k,boolean fallback){return (Boolean)map.getOrDefault(k,fallback);}
    public int getInt(String k,int fallback){return (Integer)map.getOrDefault(k,fallback);}
    public boolean contains(String k){return map.containsKey(k);}
    public Editor edit(){return new Editor();}
    public boolean fail;
    public final class Editor {
        public Editor clear(){map.clear();return this;}
        public Editor remove(String key){map.remove(key);return this;}
        public Editor putString(String k,String v){map.put(k,v);return this;}
        public Editor putBoolean(String k,boolean v){map.put(k,v);return this;}
        public Editor putInt(String k,int v){map.put(k,v);return this;}
        public Editor putLong(String k,long v){map.put(k,v);return this;}
        public Editor putFloat(String k,float v){map.put(k,v);return this;}
        public boolean commit(){boolean ok=!fail;fail=false;return ok;}
        public void apply(){}
    }
}
