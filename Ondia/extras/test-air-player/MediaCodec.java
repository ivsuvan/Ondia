package android.media;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.concurrent.atomic.AtomicInteger;

public final class MediaCodec {
    public static final int INFO_TRY_AGAIN_LATER=-1, INFO_OUTPUT_FORMAT_CHANGED=-2,
            BUFFER_FLAG_CODEC_CONFIG=2, BUFFER_FLAG_END_OF_STREAM=4;
    public static final class BufferInfo {public int size,offset,flags;public long presentationTimeUs;}
    public static final AtomicInteger active=new AtomicInteger();
    private final ByteBuffer in=ByteBuffer.allocateDirect(4096);
    private final ByteBuffer out=ByteBuffer.allocateDirect(8192).order(ByteOrder.LITTLE_ENDIAN);
    private final MediaFormat pcm=MediaFormat.createAudioFormat("audio/raw",44100,2);
    private int packet,kind,flags;
    private long time;
    private boolean queued,changed;
    public static MediaCodec createDecoderByType(String mime){
        assert "audio/mpeg".equals(mime);
        active.incrementAndGet();
        return new MediaCodec();
    }
    public void configure(MediaFormat format,Object surface,Object crypto,int flags){}
    public void start(){}
    public void release(){active.decrementAndGet();}
    public int dequeueInputBuffer(long timeout){return queued?INFO_TRY_AGAIN_LATER:0;}
    public ByteBuffer getInputBuffer(int i){return in.clear();}
    public void queueInputBuffer(int i,int offset,int size,long time,int flags){
        this.time=time;this.flags=flags;
        if(size>0){
            kind=in.get(offset);
            packet=in.get(offset+1);
            if(kind=='N')pcm.setInteger(MediaFormat.KEY_PCM_ENCODING,AudioFormat.ENCODING_DEFAULT);
            if(kind=='F')throw new IllegalStateException("Decodificador no disponible");
        }
        queued=true;
    }
    public int dequeueOutputBuffer(BufferInfo info,long timeout){
        if(!queued)return INFO_TRY_AGAIN_LATER;
        if(!changed && kind!='P'){
            changed=true;
            return INFO_OUTPUT_FORMAT_CHANGED;
        }
        info.presentationTimeUs=time;
        info.flags=flags;
        info.offset=8;
        info.size=flags==BUFFER_FLAG_END_OF_STREAM?0:882*4;
        out.clear().position(info.offset);
        short amp=(short)(packet<25?8192:16384);
        for(int i=0;i<info.size/4;i++)out.putShort(amp).putShort((short)-amp);
        out.flip().position(info.offset);
        return 0;
    }
    public ByteBuffer getOutputBuffer(int slot){return out.asReadOnlyBuffer();}
    public MediaFormat getOutputFormat(){return pcm;}
    public MediaFormat getOutputFormat(int slot){
        return packet==0?new MediaFormat():pcm;
    }
    public void releaseOutputBuffer(int slot,boolean render){
        assert queued&&!render;
        queued=false;
    }
}
