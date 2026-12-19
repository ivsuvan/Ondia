package es.ivsu.ondia;

import java.io.ByteArrayInputStream;
import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.Arrays;
import java.util.Random;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

/** Pruebas JVM sin Android, red, música ni cuentas reales. */
public class TestSubsonicStream {
    static int checks;
    static final byte[] audio = new byte[2_647_391];
    static final Random random = new Random(90118L);

    private static void expect(boolean ok, String name) {
        if (!ok) throw new AssertionError(name);
        checks++;
    }

    private static class Source implements SubsonicReader.Source {
        int calls, accepted, delivered;
        boolean ranges = true, unknown, truncated, alwaysShort, badRange, wrongEnd, expired, feed;
        int chunk = Integer.MAX_VALUE, http;
        String mime = "audio/mpeg; charset=utf-8", encoding;
        volatile Reply last;

        @Override public HttpURLConnection open() throws IOException {
            calls++;
            return last = new Reply(this);
        }
        @Override public void send(HttpURLConnection original) throws IOException {
            Reply reply = (Reply)original;
            expect(!reply.sent && !reply.getInstanceFollowRedirects() && !reply.getUseCaches(), "config");
            expect("identity".equals(reply.getRequestProperty("Accept-Encoding")), "identity");
            String range = reply.getRequestProperty("Range");
            if (calls == 1 || ranges) expect(range != null && range.matches("bytes=[0-9]+-"), "range before POST");
            long offset = !ranges || range == null ? 0 : Long.parseLong(range.substring(6,range.length()-1));
            if (offset >= audio.length) {
                reply.status = 416;
                reply.range = "bytes */" + audio.length;
            } else {
                reply.start = (int)offset;
                reply.length = Math.min(chunk, audio.length - reply.start);
                if (ranges) {
                    int first = badRange ? reply.start + 1 : reply.start;
                    int last = reply.start + reply.length - (wrongEnd ? 0 : 1);
                    reply.range = "bytes " + first + "-" + last + "/" + (unknown?"*":audio.length);
                }
                reply.status = http != 0 ? http : ranges ? 206 : 200;
            }
            reply.sent = true;
            accepted++;
        }
    }

    private static class Reply extends HttpURLConnection {
        final Source source;
        int status, start, length;
        String range;
        boolean sent;
        final CountDownLatch blocked = new CountDownLatch(1);
        final CountDownLatch done = new CountDownLatch(1);
        Reply(Source source) throws IOException {
            super(new URL("https://example.invalid/stream"));
            this.source = source;
        }
        @Override public int getResponseCode() throws IOException {
            expect(sent,"POST before response");
            return status;
        }
        @Override public String getHeaderField(String key) { return "Content-Range".equals(key) ? range : null; }
        @Override public long getContentLengthLong() {return source.unknown ? -1 : length;}
        @Override public String getContentType() {return source.mime;}
        @Override public String getContentEncoding() {return source.encoding;}
        @Override public InputStream getInputStream() throws IOException {
            if (source.expired) throw new IOException("private URL");
            if (source.feed) return new InputStream(){
                @Override public int read() throws IOException {
                    blocked.countDown();
                    try { done.await(3,TimeUnit.SECONDS); } catch (InterruptedException e) { Thread.currentThread().interrupt(); }
                    throw new IOException("cancelled");
                }
            };
            int n = source.alwaysShort || source.truncated && source.calls == 1 ? 1030 : length;
            return new ByteArrayInputStream(audio,start,n){
                @Override public int read(byte[] b,int off,int len) {
                    int got = super.read(b,off,len);
                    if (got>0) source.delivered += got;
                    return got;
                }
            };
        }
        @Override public void connect() {}
        @Override public void disconnect() {done.countDown();}
        @Override public boolean usingProxy() {return false;}
    }

    private static void check(SubsonicReader reader,int offset,int size) throws IOException {
        byte[] buffer = new byte[size+11];
        Arrays.fill(buffer,(byte)0xab);
        int n = reader.readAt(offset,buffer,7,size);
        int wanted = size==0 ? 0 : offset<0 || offset>=audio.length ? -1 : Math.min(size,audio.length-offset);
        expect(n==wanted,"size "+offset+" / "+n+" vs "+wanted);
        for(int i=0;i<buffer.length;i++) {
            byte want = i>=7 && i<7+n ? audio[offset+i-7] : (byte)0xab;
            if(buffer[i]!=want)throw new AssertionError("different at "+offset+" + "+i);
        }
    }

    private static void progressive(File tmp,boolean ranged,boolean unknown) throws Exception {
        Source src = new Source();src.ranges=ranged;src.unknown=unknown;
        try(SubsonicReader reader=new SubsonicReader(src,tmp)){
            check(reader,0,0);check(reader,-2,3);
            expect(src.calls==0,"no network in constructor");
            expect(reader.size()==(unknown?-1:audio.length),"size discovery");
            expect(src.delivered==0,"headers first");
            check(reader,0,1);
            expect(src.delivered<=65536,"progressive start");
            for(int pos=0;pos<audio.length;pos+=5237) check(reader,pos,5237);
            check(reader,audio.length,1);
            expect(src.calls==(ranged && unknown?2:1),"single progressive request");
            expect(reader.size()==audio.length,"known at EOF");
            expect(src.delivered==audio.length,"received once");
            check(reader,0,100);
            check(reader,audio.length-100,800);
            for (int i=0;i<22;i++)check(reader,random.nextInt(audio.length),random.nextInt(63000));
            if(!ranged && tmp!=null)expect(src.calls==1,"cache on seeks without ranges");
            expect(src.accepted==src.calls,"POST for each request");
        }
    }

    private static void reject(Source src) throws Exception {
        try(SubsonicReader reader=new SubsonicReader(src,null)){
            try{reader.readAt(0,new byte[8192],0,8192);throw new AssertionError("invalid accepted");}
            catch(IOException expected){expect(expected.getCause()==null&&!expected.getMessage().contains("private"),"sanitized");}
        }
        expect(src.calls<=2 && src.last.done.await(2,TimeUnit.SECONDS),"cleanup");
    }

    public static void main(String[] args) throws Exception {
        random.nextBytes(audio);audio[0]='I';audio[1]='D';audio[2]='3';
        File tmp=Files.createTempDirectory("ondia-test-").toFile();
        for(boolean ranged:new boolean[]{true,false})for(boolean unknown:new boolean[]{true,false})
            progressive(tmp,ranged,unknown);
        progressive(null,false,false);
        expect(tmp.list().length==0 && tmp.delete(),"anonymous temporary file");
        Source limited=new Source();
        try(SubsonicReader reader=new SubsonicReader(limited,null,100003)){
            check(reader,0,5000);
            check(reader,2_000_000,9000);
            check(reader,100,100);
            try{
                reader.readAt(1_000_000,new byte[100],0,100);
                throw new AssertionError("El análisis excedió su presupuesto");
            }catch(IOException expected){
                expect(limited.delivered==100003 && limited.calls==2,"análisis acotado tras saltos");
            }
        }
        Source partial=new Source();partial.chunk=1023;
        try(SubsonicReader reader=new SubsonicReader(partial,null)){
            check(reader,0,8230);check(reader,1_798_324,16384);
            expect(partial.delivered<31000,"ranged seek");
            check(reader,0,1000);check(reader,1_799_044,890);
        }
        Source resume=new Source();resume.truncated=true;
        try(SubsonicReader reader=new SubsonicReader(resume,null)){
            check(reader,0,58000);
            expect(resume.calls==2,"resume after partial read");
        }
        Source noRange=new Source();noRange.ranges=false;
        try(SubsonicReader reader=new SubsonicReader(noRange,null)){
            check(reader,1_000_000,421);check(reader,73_000,1066);
            expect(noRange.calls==2,"seek by reopening on 200");
        }
        Source invalid=new Source();invalid.badRange=true;reject(invalid);
        invalid=new Source();invalid.alwaysShort=true;reject(invalid);
        invalid=new Source();invalid.wrongEnd=true;reject(invalid);
        invalid=new Source();invalid.expired=true;reject(invalid);
        invalid=new Source();invalid.encoding="gzip";reject(invalid);
        for(int code:new int[]{301,307,401,403,429,500}){
            invalid=new Source();invalid.http=code;reject(invalid);
            expect(invalid.calls==1,"no redirects or authorization retries");
        }
        for(String type:new String[]{"text/xml","application/xml;charset=UTF-8","application/json","application/problem+json","text/html"}){
            invalid=new Source();invalid.mime=type;reject(invalid);
        }
        byte[] prefix=Arrays.copyOf(audio,64);
        for(String error:new String[]{"\ufeff  <subsonic-response>","<?xml version=\"1.0\"?>"," { \"subsonic-response\":{} }","<!doctype html>"}){
            byte[] err=error.getBytes(StandardCharsets.UTF_8);
            System.arraycopy(err,0,audio,0,err.length);
            invalid=new Source();invalid.mime="application/octet-stream";reject(invalid);
            System.arraycopy(prefix,0,audio,0,prefix.length);
        }
        Source stop=new Source();stop.feed=true;
        SubsonicReader slow=new SubsonicReader(stop,null);
        slow.size();
        AtomicInteger result=new AtomicInteger();
        Thread thread=new Thread(()->{
            try{result.set(slow.readAt(0,new byte[5],0,5));}
            catch(IOException error){result.set(-1);}
        });
        thread.start();expect(stop.last.blocked.await(2,TimeUnit.SECONDS),"blocked response");
        long start=System.nanoTime();slow.close();slow.close();
        expect(System.nanoTime()-start<500_000_000L,"instant cancellation");
        thread.join(2000);expect(!thread.isAlive() && result.get()==-1,"no audio on cancellation");
        expect(slow.size()==-1,"closed");
        System.out.println("OK · "+checks+" comprobaciones de streaming Subsonic, saltos y cancelación.");
    }
}
