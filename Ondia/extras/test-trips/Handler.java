package android.os;
import java.util.concurrent.*;
import java.util.function.*;
public class Handler {
 public BlockingQueue<Runnable> main=new LinkedBlockingQueue<>();
 public Runnable delayed;
 public boolean post(Runnable r){return main.offer(r);}
 public boolean postDelayed(Runnable r,long t){ assert t==15000; delayed=r; return true;}
 public void removeCallbacks(Runnable r){ if(delayed==r)delayed=null;}
 public void waitFor(BooleanSupplier cond) throws Exception {
   long start=System.nanoTime();
   while(!cond.getAsBoolean()){
     Runnable r=main.poll(2,TimeUnit.SECONDS);
     if(r==null||System.nanoTime()-start>3_000_000_000L)throw new AssertionError("timeout");
     r.run();
   }
 }
}
