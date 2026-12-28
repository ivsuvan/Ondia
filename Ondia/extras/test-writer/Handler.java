package android.os;
import java.util.concurrent.*;
public class Handler {
    public static final BlockingQueue<Runnable> main=new LinkedBlockingQueue<>();
    public Handler(Looper looper){}
    public boolean post(Runnable job){return main.offer(job);}
}
