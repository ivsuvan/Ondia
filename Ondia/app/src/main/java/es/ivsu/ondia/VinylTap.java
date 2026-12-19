package es.ivsu.ondia;

import android.media.MediaDataSource;
import java.io.IOException;
import java.util.BitSet;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.Map;

/** Conserva los bytes que el reproductor ya recibió. Una lectura del plato
 * jamás llama al origen, tampoco para obtener el tamaño o cerrar una copia. */
final class VinylTap extends MediaDataSource {
    private static final int PAGE=32768, MAX_PAGES=128;
    private final MediaDataSource input;
    private final LinkedHashMap<Long,Block> pages=new LinkedHashMap<>(MAX_PAGES,0.75f,true);
    private volatile long length=-1;
    private boolean closed;

    private static final class Block {
        final byte[] data;
        final BitSet valid;
        boolean shared;
        Block(){
            data=new byte[PAGE];
            valid=new BitSet(PAGE);
        }
        Block(Block old){
            data=old.data.clone();
            valid=(BitSet)old.valid.clone();
        }
    }

    VinylTap(MediaDataSource input){this.input=input;}

    @Override public long getSize() throws IOException {
        long size=input.getSize();
        if(size>=0)length=size;
        return size;
    }
    @Override public int readAt(long pos,byte[] dst,int off,int count) throws IOException {
        // No mantener el bloqueo de la copia durante una lectura de red.
        int n=input.readAt(pos,dst,off,count);
        if(n>0&&pos>=0)save(pos,dst,off,n);
        return n;
    }
    private synchronized void save(long pos,byte[] src,int off,int left){
        if(closed)return;
        while(left>0){
            long key=pos/PAGE;
            int at=(int)(pos%PAGE),n=Math.min(left,PAGE-at);
            Block b=pages.get(key);
            if(b==null){
                if(pages.size()>=MAX_PAGES){
                    // Preservar cabecera y los índices que ciertos M4A guardan al final.
                    long size=length;
                    java.util.Iterator<Long> it=pages.keySet().iterator();
                    while(it.hasNext()){
                        long k=it.next();
                        if(k<8||(size>0&&k>=size/PAGE-4&&k<=size/PAGE))continue;
                        it.remove();break;
                    }
                }
                pages.put(key,b=new Block());
            }
            if(b.valid.nextClearBit(at)<at+n){
                if(b.shared)pages.put(key,b=new Block(b));
                System.arraycopy(src,off,b.data,at,n);
                b.valid.set(at,at+n);
            }
            left-=n;off+=n;pos+=n;
        }
    }
    synchronized MediaDataSource snapshot(){
        // La copia comparte páginas inmutables. Solo se duplican al completarlas.
        for(Block b:pages.values())b.shared=true;
        return new Snapshot(new HashMap<>(pages),length);
    }
    @Override public void close() throws IOException {
        synchronized(this){
            if(closed)return;
            closed=true;pages.clear();
        }
        input.close();
    }

    private static final class Snapshot extends MediaDataSource {
        private final Map<Long,Block> data;
        private final long size;
        Snapshot(Map<Long,Block> data,long size){this.data=data;this.size=size;}
        @Override public long getSize(){return size;}
        @Override public synchronized int readAt(long pos,byte[] dst,int off,int count){
            if(count==0)return 0;
            if(pos<0||(size>=0&&pos>=size))return -1;
            int done=0;
            while(done<count){
                Block b=data.get(pos/PAGE);
                int from=(int)(pos%PAGE);
                if(b==null||!b.valid.get(from))break;
                int n=Math.min(count-done,b.valid.nextClearBit(from)-from);
                System.arraycopy(b.data,from,dst,off+done,n);
                done+=n;pos+=n;
            }
            return done==0?-1:done;
        }
        @Override public synchronized void close(){data.clear();}
    }
}
