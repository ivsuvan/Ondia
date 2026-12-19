package es.ivsu.ondia;

import android.media.MediaDataSource;
import java.io.*;
import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.locks.ReentrantLock;
import org.json.JSONObject;

/**
 * Un lector de red por pista activa. El decodificador y el rellenado de
 * huecos comparten el mismo descriptor incluso al saltar a otra posición.
 * Sólo un fichero completo puede aparecer bajo la extensión .audio.
 */
final class ReplayCache implements Closeable {
    private static final long MIB=1024L*1024,RESERVE=96*MIB;
    private static final Object DISK=new Object();
    private static final Set<File> activeFiles=new HashSet<>();
    private final File root;
    private final ScheduledThreadPoolExecutor fill=new ScheduledThreadPoolExecutor(2);
    private final Map<String,Recording> opened=new HashMap<>();
    private volatile long generation,limit=5L*1024*MIB;
    private volatile boolean enabled,closed;
    private String current;
    private boolean started;
    private final Runnable changed;
    ReplayCache(File dir,Runnable changed){
        this.root=new File(dir,"replay-v1");
        this.changed=changed;
        fill.setRemoveOnCancelPolicy(true);
    }

    static String key(JSONObject song,SubsonicClient server,String address,String token){
        if(song==null)return null;
        String src=song.optString("src"),owner;
        if("subsonic".equals(src)&&server!=null&&server.matches(song))owner=server.scope();
        else if("remote".equals(src)&&address!=null&&!address.isEmpty()&&token!=null&&!token.isEmpty())
            owner=Catalog.hash(address+"\n"+token);
        else return null;
        StringBuilder b=new StringBuilder(owner);
        for(String field:new String[]{"src","id","stream","subId","title","artist","album","duration","revision","size","modified"}){
            String value=song.optString(field);
            b.append('|').append(value.length()).append(':').append(value);
        }
        return Catalog.hash(b.toString());
    }
    boolean enabled(){return enabled&&!closed;}
    synchronized void configure(boolean keep,int gb){
        if(closed)return;
        long bytes=gb==0?Long.MAX_VALUE:(gb==1||gb==10||gb==25?gb:5)*1024L*MIB;
        if(started&&enabled==keep&&limit==bytes)return;
        started=true;limit=bytes;
        if(!keep&&enabled)invalidate();
        enabled=keep;
        fill.execute(()->{
            synchronized(DISK){
                File[] files=root.listFiles();
                if(files!=null)for(File f:files)if(f.getName().endsWith(".part")&&!activeFiles.contains(f))f.delete();
                if(keep&&enabled())prune(0);
            }
        });
    }
    private void invalidate(){
        generation++;
        for(Recording r:opened.values()){
            if(closed||r.clients==0)r.dispose();
            else r.detach();
        }
        opened.clear();
    }
    // El hilo del servicio nunca espera a una petición de red para vaciar la caché.
    boolean clear(){
        synchronized(this){invalidate();}
        synchronized(DISK){
            boolean ok=true;
            File[] files=root.listFiles();
            if(files==null)return !root.exists();
            for(File f:files){
                String name=f.getName();
                if((name.endsWith(".part")||name.endsWith(".audio"))&&!activeFiles.contains(f)&&!f.delete()&&f.exists())ok=false;
            }
            return ok;
        }
    }
    private void prune(long reserve){
        File[] list=root.listFiles((dir,name)->name.endsWith(".audio"));
        if(list==null)return;
        long used=0;
        for(File f:list)used+=f.length();
        long needed=Math.max(used-(limit-reserve),RESERVE-root.getUsableSpace());
        if(needed<=0)return;
        Map<File,Long> ages=new HashMap<>();
        for(File f:list)ages.put(f,f.lastModified());
        Arrays.sort(list,Comparator.comparingLong(ages::get));
        for(File f:list){
            long length=f.length();
            if(f.delete())needed-=length;
            if(needed<=0)break;
        }
    }
    private File path(String key){return new File(root,key+".audio");}
    boolean contains(String key){return key!=null&&enabled()&&path(key).isFile();}
    StreamCache.Audio saved(String key,boolean play){
        if(!contains(key))return null;
        File f=path(key);
        try{
            RandomAccessFile in=new RandomAccessFile(f,"r");
            try{
                long length=in.readLong();
                if(length>0&&in.length()-8==length){
                    if(play)f.setLastModified(System.currentTimeMillis());
                    return new StreamCache.Audio(in,length,8);
                }
            }catch(IOException ignored){}
            in.close();
        }catch(IOException ignored){}
        return null;
    }
    synchronized void playing(String key){
        if(!enabled())return;
        if(key!=null&&!key.equals(current)) {
            File f=path(key);
            if(f.exists())f.setLastModified(System.currentTimeMillis());
        }
        current=key;
        Recording r=opened.get(key);
        if(r!=null)r.start();
    }
    synchronized MediaDataSource wrap(String key,MediaDataSource input){
        if(!enabled()||key==null)return input;
        Recording r=opened.get(key);
        if(r==null||r.invalid()){
            r=new Recording(key,input);
            opened.put(key,r);
        }else closeInput(input);
        r.clients++;
        if(key.equals(current))r.start();
        return r.client();
    }
    private static void closeInput(MediaDataSource s){
        try{s.close();}catch(IOException|RuntimeException ignored){}
    }
    private synchronized void drop(Recording r){
        if(r.clients!=0)return;
        // Al encadenar saltos no acumular una cola ilimitada de descargas.
        if(r.pumping&&!r.invalid()&&(r.running||opened.size()<=3))return;
        opened.remove(r.key,r);
        r.dispose();
    }
    @Override public synchronized void close(){
        if(closed)return;
        closed=true;
        invalidate();fill.shutdownNow();
    }

    private final class Recording {
        final String key;
        final MediaDataSource source;
        final long stamp=generation;
        final ReentrantLock reads=new ReentrantLock(true);
        final TreeMap<Long,Long> pieces=new TreeMap<>();
        volatile long length=-1;
        volatile boolean abandoned,published,played;
        boolean pumping,disposed;
        volatile boolean running;
        Future<?> task;
        int clients;
        File temp;
        RandomAccessFile out;
        long nextSpaceCheck;
        Recording(String key,MediaDataSource source){this.key=key;this.source=source;}
        boolean invalid(){return abandoned||closed||stamp!=generation;}
        void start(){
            if(played||invalid())return;
            played=pumping=true;
            task=fill.submit(()->{
                running=true;
                try{
                    android.os.Process.setThreadPriority(android.os.Process.THREAD_PRIORITY_BACKGROUND);
                    byte[] data=new byte[65536];
                    for(;;){
                        if(invalid()||published||Thread.currentThread().isInterrupted())break;
                        reads.lock();
                        try{
                            if(invalid()||published)break;
                            long gap;
                            synchronized(this){gap=pieces.getOrDefault(0L,0L);}
                            if(length>0&&gap>=length){commit();break;}
                            if(fetch(gap,data,0,data.length)<=0)break;
                        }finally{reads.unlock();}
                    }
                }catch(IOException|RuntimeException ignored){
                    // Una lectura posterior del propio reproductor aún puede completar los huecos.
                }finally{
                    synchronized(ReplayCache.this){pumping=false;drop(this);}
                }
            });
        }
        void dispose(){
            if(disposed)return;
            disposed=true;
            if(pumping&&task!=null)task.cancel(false);
            discard();
            closeInput(source);
        }
        synchronized void discard(){
            detach();
            if(out!=null)try{out.close();}catch(IOException ignored){}
            out=null;
        }
        // Revocar la publicación y desvincular el temporal sin quitar al
        // decodificador los bytes ya leídos. El último lector cierra el archivo.
        synchronized void detach(){
            abandoned=true;
            if(temp!=null){
                synchronized(DISK){activeFiles.remove(temp);temp.delete();}
                temp=null;
            }
        }
        synchronized int readDisk(long pos,byte[] buf,int off,int n){
            if(n<=0||pos<0||out==null||closed)return 0;
            Map.Entry<Long,Long> piece=pieces.floorEntry(pos);
            if(piece==null||piece.getValue()<=pos)return 0;
            try{
                out.seek(pos+8);
                int count=out.read(buf,off,(int)Math.min(n,piece.getValue()-pos));
                if(count>0)return count;
            }catch(IOException ignored){}
            discard();return 0;
        }
        synchronized void record(long pos,byte[] buf,int off,int n){
            if(invalid()||published)return;
            try{
                if(length>limit||pos>limit-n||pos<0||length>=0&&pos+n>length)throw new IOException();
                if(out==null){
                    synchronized(DISK){
                        if(!root.isDirectory()&&!root.mkdirs())throw new IOException();
                        temp=File.createTempFile("re-",".part",root);
                        activeFiles.add(temp);
                    }
                    out=new RandomAccessFile(temp,"rw");
                    out.writeLong(-1);
                }
                if(pos+n>=nextSpaceCheck){
                    if(root.getUsableSpace()<RESERVE+MIB)throw new IOException();
                    nextSpaceCheck=pos+n+MIB;
                }
                out.seek(pos+8);out.write(buf,off,n);
                long end=pos+n;
                Map.Entry<Long,Long> prev=pieces.floorEntry(pos);
                if(prev!=null&&prev.getValue()>=pos)pos=prev.getKey();
                Map.Entry<Long,Long> next;
                while((next=pieces.ceilingEntry(pos))!=null&&next.getKey()<=end){
                    end=Math.max(end,next.getValue());pieces.remove(next.getKey());
                }
                pieces.put(pos,end);
                if(played&&length>0&&pos==0&&end==length)commit();
            }catch(IOException|RuntimeException ex){discard();}
        }
        synchronized void commit(){
            if(invalid()||published||out==null||length<=0||pieces.getOrDefault(0L,0L)!=length)return;
            try{
                if(out.length()!=length+8||length+8>limit)throw new IOException();
                out.seek(0);out.writeLong(length);
                synchronized(DISK){
                    if(invalid()||!enabled()||!temp.renameTo(path(key)))throw new IOException();
                    activeFiles.remove(temp);temp=null;published=true;
                }
                fill.execute(()->{synchronized(DISK){if(enabled())prune(0);}changed.run();});
            }catch(IOException|RuntimeException ex){discard();}
        }
        int fetch(long pos,byte[] buf,int off,int n)throws IOException{
            if(n==0)return 0;
            if(pos<0||length>=0&&pos>=length)return -1;
            int local=readDisk(pos,buf,off,n);
            if(local>0)return local;
            synchronized(this){
                Long stop=pieces.higherKey(pos);
                if(out!=null&&stop!=null&&stop-pos<n)n=(int)(stop-pos);
            }
            int count=source.readAt(pos,buf,off,n);
            if(!invalid()&&!published){
                if(length<0)try{length=source.getSize();}catch(IOException ignored){}
                if(count>0)record(pos,buf,off,count);
                else if(count<0)commit();
            }
            return count;
        }
        MediaDataSource client(){
            return new MediaDataSource(){
                private volatile boolean released;
                @Override public long getSize()throws IOException{
                    if(released)return -1;
                    long size=length;
                    if(size<0){size=source.getSize();if(size>=0)length=size;}
                    return size;
                }
                @Override public int readAt(long pos,byte[] buf,int off,int n)throws IOException{
                    if(released)return -1;
                    int cached=readDisk(pos,buf,off,n);
                    if(cached>0)return cached;
                    reads.lock();
                    try{return released?-1:fetch(pos,buf,off,n);}
                    finally{reads.unlock();}
                }
                @Override public void close(){
                    synchronized(ReplayCache.this){
                        if(!released){released=true;clients--;drop(Recording.this);}
                    }
                }
            };
        }
    }
}
