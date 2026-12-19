package android.os;
public class Looper {
    static final Looper MAIN=new Looper();
    static final Thread OWNER=Thread.currentThread();
    public static Looper getMainLooper(){return MAIN;}
    public static Looper myLooper(){return Thread.currentThread()==OWNER?MAIN:null;}
}
