package android.content;
public class Context {
    public static final int MODE_PRIVATE=0;
    public Context getApplicationContext(){return this;}
    public Context getSharedPreferences(String name,int mode){return this;}
    public String pulse="";
    public int shift;
    public String getString(String id,String fallback){return "local1".equals(id)?pulse:fallback;}
    public int getInt(String id,int fallback){return "offset-local1".equals(id)?shift:fallback;}
}
