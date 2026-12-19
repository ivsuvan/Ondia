package android.content;
import java.io.*;
public class Context {
 final File dir;
 public Context(File f){dir=f;}
 public Context getApplicationContext(){return this;}
 public File getFilesDir(){return dir;}
 public Context getSharedPreferences(String k,int x){return this;}
 public Context edit(){return this;}
 public Context remove(String s){return this;}
 public void apply(){}
}
