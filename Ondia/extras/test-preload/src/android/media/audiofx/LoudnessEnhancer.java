package android.media.audiofx;
import java.util.HashMap;
import java.util.Map;
public final class LoudnessEnhancer {
    public static final Map<Integer,Integer> sessions=new HashMap<>();
    public static boolean unsupported;
    private final int id;
    public LoudnessEnhancer(int id){
        if(unsupported)throw new UnsupportedOperationException();
        if(id<=0||sessions.containsKey(id))throw new AssertionError("Invalid audio session");
        this.id=id;sessions.put(id,0);
    }
    public void setTargetGain(int value){
        if(value<=0 || value>1200 || !sessions.containsKey(id))throw new AssertionError("Invalid gain");
        sessions.put(id,value);
    }
    public int setEnabled(boolean enabled){return 0;}
    public void release(){if(sessions.remove(id)==null)throw new AssertionError("Effect released twice");}
}
