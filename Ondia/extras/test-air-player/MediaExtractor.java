package android.media;

import android.content.Context;
import android.net.Uri;
import android.os.ParcelFileDescriptor;
import java.io.FileDescriptor;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;

/** Cada paquete representa 20 ms. Los MP3 son fichas que interpreta el doble
 * de MediaCodec. Una locución sin comprimir pasa directamente al mezclador. */
public class MediaExtractor {
    public static final int SEEK_TO_PREVIOUS_SYNC=0, SAMPLE_FLAG_ENCRYPTED=2;
    public static final AtomicInteger active=new AtomicInteger();
    public static volatile long lastSeek=-1;
    public static volatile int assetOpens,uriOpens;
    private static final int PACKETS=50;
    private int kind, packet;
    public MediaExtractor(){active.incrementAndGet();}
    public void release(){active.decrementAndGet();}

    public void setDataSource(MediaDataSource s) throws IOException {
        byte[] one=new byte[1];
        if(s.readAt(0,one,0,1)!=1)throw new IOException("Fuente vacía");
        kind=one[0];
    }
    public void setDataSource(Context c,Uri uri,Map<String,String> headers) throws IOException {
        assert uri.toString().equals("content://media/external/audio/media/9");
        kind='M';uriOpens++;
    }
    public void setDataSource(FileDescriptor fd) throws IOException {setDataSource(fd,0,-1);}
    public void setDataSource(FileDescriptor fd,long start,long size) throws IOException {
        assert ParcelFileDescriptor.copies.containsKey(fd);
        assert start==420 && size==1280;
        kind='M';assetOpens++;
    }
    public int getTrackCount(){return kind=='X'?0:2;}
    public MediaFormat getTrackFormat(int i){
        MediaFormat f=MediaFormat.createAudioFormat(i==0?"video/avc":kind=='R'?"audio/raw":"audio/mpeg",
                                                   kind=='R'?22050:44100,kind=='R'?1:2);
        f.setLong(MediaFormat.KEY_DURATION,PACKETS*20_000L);
        return f;
    }
    public void selectTrack(int i){assert i==1;}
    public void seekTo(long us,int mode){
        assert mode==SEEK_TO_PREVIOUS_SYNC;
        packet=(int)(us/20000);
        lastSeek=us;
    }
    public int getSampleFlags(){return kind=='E'?SAMPLE_FLAG_ENCRYPTED:0;}
    public long getSampleTime(){
        if(packet>=PACKETS||kind=='Z')return -1;
        if(packet==0&&kind=='N')return -15000;
        return packet*20000L;
    }
    public int readSampleData(ByteBuffer data,int offset){
        if(packet>=PACKETS||kind=='Z')return -1;
        data.position(offset);
        if(kind=='R'){
            data.order(ByteOrder.LITTLE_ENDIAN);
            for(int i=0;i<441;i++)data.putShort((short)4096);  // mono a 1/8
        }else data.put((byte)kind).put((byte)packet);
        data.flip();
        return data.remaining();
    }
    public boolean advance(){return ++packet<PACKETS;}
}
