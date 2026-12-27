package es.ivsu.ondia;
import org.json.*;
import java.util.concurrent.*;
import java.util.*;
import android.os.*;
class Robot {
 static final List<Robot> all=new CopyOnWriteArrayList<>();
 static Thread main;
 final int id;
 final String engine,text;
 final CountDownLatch gate=new CountDownLatch(1);
 volatile boolean completed;
 volatile boolean failed;
 volatile Runnable done;
 Robot(String engine,String text){
    this.engine=engine;this.text=text;
    synchronized(all){id=all.size()+1;all.add(this);}
 }
 static void reset(){main=Thread.currentThread();all.clear();}
 void finish(){gate.countDown();if(done!=null)done.run();}
 byte[] audio(){byte[] bytes=new byte[512];Arrays.fill(bytes,(byte)id);return bytes;}
 byte[] await(){
    if(Thread.currentThread()==main)throw new AssertionError("blocking speech on main");
    long end=System.nanoTime()+8_000_000_000L;
    while(true)try{
      long n=end-System.nanoTime();
      if(n<0||!gate.await(n,TimeUnit.NANOSECONDS))throw new AssertionError("test wait too long");
      break;
    } catch(InterruptedException ignored){/* deliberately simulate non-cooperating engine */}
    completed=true;
    if(failed)throw new IllegalStateException("simulated failure");
    return audio();
 }
 static JSONObject online(String engine,JSONObject body){
    String title=body.optJSONObject("current")==null?"demo":body.optJSONObject("current").optString("title");
    Robot r=new Robot(engine,title);
    String audio=java.util.Base64.getEncoder().encodeToString(r.await());
    return new JSONObject().put("text",(body.optBoolean("outro")?"Se despide ":"Presento ")+title).put("audio",audio);
 }
}
