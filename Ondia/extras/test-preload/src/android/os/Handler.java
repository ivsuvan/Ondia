package android.os;
import java.util.*;
import java.util.function.BooleanSupplier;
public class Handler {
    public Handler(Looper looper) {}
    static final class Entry implements Comparable<Entry> {
        final long at,seq;
        final Handler owner;
        final Runnable task;
        Entry(Handler h,Runnable t,long a){owner=h;task=t;at=a;seq=++s;}
        public int compareTo(Entry o){return at==o.at?Long.compare(seq,o.seq):Long.compare(at,o.at);}
    }
    static volatile long now=200000;
    private static long s;
    private static final PriorityQueue<Entry> events=new PriorityQueue<>();
    public boolean post(Runnable r){ return postDelayed(r,0); }
    public boolean postDelayed(Runnable r,long ms){
        synchronized(events){events.add(new Entry(this,r,now+Math.max(0,ms)));events.notifyAll();}
        return true;
    }
    public void removeCallbacks(Runnable r){synchronized(events){events.removeIf(e->e.owner==this && e.task==r);}}
    public void removeCallbacksAndMessages(Object token){synchronized(events){events.removeIf(e->e.owner==this);}}
    public static void reset(){synchronized(events){events.clear();now=200000;}}
    public static void idle(){advance(0);}
    public static void advance(long ms){
        final long end=now+ms;
        for(int i=0;i<10000;i++){
            Entry e;
            synchronized(events){e=events.peek();if(e==null||e.at>end){now=end;return;}events.poll();now=e.at;}
            e.task.run();
        }
        throw new AssertionError("Infinite loop");
    }
    public static void until(BooleanSupplier done,String context){
        long end=System.nanoTime()+5_000_000_000L;
        while(true){
            idle();
            if(done.getAsBoolean())return;
            if(System.nanoTime()>=end)throw new AssertionError("Timeout "+context);
            synchronized(events){try{events.wait(2);}catch(InterruptedException ex){throw new AssertionError(ex);}}
        }
    }
}
