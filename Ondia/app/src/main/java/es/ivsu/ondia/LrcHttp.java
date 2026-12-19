package es.ivsu.ondia;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.InterruptedIOException;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.ThreadLocalRandom;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.locks.ReentrantLock;
import javax.net.ssl.HttpsURLConnection;

/** Los tres destinos son fijos. Nunca se envía la sesión de Ondia ni se siguen redirecciones. */
enum LrcHttp {
    LRCLIB("https://lrclib.net/api/",1400),
    UNISON("https://unison.betterlyrics.org/lyrics?",500),
    OVH("https://api.lyrics.ovh/v1/",1500);

    private static final int CAP=2*1024*1024;
    private final String base;
    private final long gap;
    private final ReentrantLock lock=new ReentrantLock(true);
    private long next,backoff;
    LrcHttp(String base,long gap){this.base=base;this.gap=gap;}

    static void check()throws InterruptedIOException {
        if(Thread.currentThread().isInterrupted())throw new InterruptedIOException();
    }
    private static long now(){return TimeUnit.NANOSECONDS.toMillis(System.nanoTime());}

    String get(String path)throws IOException {
        check();
        try{
            lock.lockInterruptibly();
            try{
                if(backoff>now())throw new IOException("El proveedor ha pedido una pausa.");
                long wait=next-now();
                if(wait>0)Thread.sleep(wait);
                check();
                long then=now();
                try{return read(path);}
                catch(IOException e){
                    check();
                    backoff=Math.max(backoff,now()+5000L);
                    throw e;
                }finally{
                    // Una sola petición a cada servidor. Pausa también tras una respuesta lenta.
                    next=Math.max(then+gap,now()+350L);
                }
            }finally{lock.unlock();}
        }catch(InterruptedException e){
            Thread.currentThread().interrupt();throw new InterruptedIOException();
        }
    }

    private String read(String path)throws IOException {
        HttpsURLConnection c=(HttpsURLConnection)new URL(base+path).openConnection();
        c.setRequestMethod("GET");c.setInstanceFollowRedirects(false);
        c.setConnectTimeout(5000);c.setReadTimeout(7000);c.setUseCaches(false);
        c.setRequestProperty("User-Agent","Ondia/1.26.1 (ondia://about; Android)");
        c.setRequestProperty("Accept","application/json");
        try{
            int status=c.getResponseCode();
            check();
            if(status==404 || status==400 || status==204)return "";
            if(status==429 || status==503) {
                long seconds=c.getHeaderFieldLong("Retry-After",-1);
                long delay=seconds>=0?TimeUnit.SECONDS.toMillis(seconds):
                    Math.max(60000L,c.getHeaderFieldDate("Retry-After",0)-System.currentTimeMillis());
                delay=Math.min(delay,Long.MAX_VALUE/2);
                backoff=now()+delay+ThreadLocalRandom.current().nextLong(250L,Math.max(500L,delay/5));
            }
            if(status!=200 || c.getContentLengthLong()>CAP)throw new IOException("Fuente no disponible.");
            try(InputStream input=c.getInputStream();ByteArrayOutputStream data=new ByteArrayOutputStream()){
                int len;byte[] chunk=new byte[16384];
                while((len=input.read(chunk))!=-1){
                    check();
                    if(data.size()+len>CAP)throw new IOException("Respuesta demasiado grande.");
                    data.write(chunk,0,len);
                }
                check();
                return new String(data.toByteArray(),StandardCharsets.UTF_8);
            }
        }finally{c.disconnect();}
    }
}
