package android.content;
import java.io.*;
import java.util.*;

public class Context {
    public static final int MODE_PRIVATE=0;
    private final Map<String,SharedPreferences> storage=new HashMap<>();
    private final File dir;
    public Context(File path){dir=path;dir.mkdirs();}
    public File getFilesDir(){return dir;}
    public Context getAssets(){return this;}
    public InputStream open(String path) throws IOException{
        return new ByteArrayInputStream("[{\"src\":\"demo\",\"id\":\"d1\",\"title\":\"Demo\",\"duration\":60000}]".getBytes());
    }
    public SharedPreferences getSharedPreferences(String name,int flags){
        return storage.computeIfAbsent(name,k->new SharedPreferences());
    }
}
