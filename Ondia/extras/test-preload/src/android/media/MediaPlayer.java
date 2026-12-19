package android.media;
import java.util.*;
import android.os.*;
public class MediaPlayer {
    public interface OnCompletionListener {void onCompletion(MediaPlayer mp);}
    public interface OnPreparedListener {void onPrepared(MediaPlayer mp);}
    public interface OnErrorListener {boolean onError(MediaPlayer mp,int what,int extra);}
    OnCompletionListener completion;
    OnPreparedListener prepared;
    OnErrorListener error;
    public volatile boolean requested,ready,started,released;
    public int ident;
    public long preparedAt,startedAt;
    public static final List<MediaPlayer> all=new java.util.concurrent.CopyOnWriteArrayList<>();
    public static boolean failStart;
    public float level=1;
    private final int session;
    public MediaPlayer(){all.add(this);session=all.size();}
    public int getAudioSessionId(){return session;}
    public int getCurrentPosition(){return started?(int)(SystemClock.elapsedRealtime()-startedAt):0;}
    public void setAudioAttributes(AudioAttributes a){}
    public void setOnPreparedListener(OnPreparedListener l){prepared=l;}
    public void setOnCompletionListener(OnCompletionListener l){completion=l;}
    public void setOnErrorListener(OnErrorListener l){error=l;}
    public void setDataSource(MediaDataSource s){
        byte[] b=new byte[1];
        if(s.getSize()<1||s.readAt(0,b,0,1)!=1)throw new AssertionError("Empty clip");
        ident=b[0]&255;
    }
    public void prepareAsync(){requested=true;}
    public void prepare(){throw new AssertionError("prepare() should not run synchronously");}
    public void resolve(){
        if(!requested)throw new AssertionError("prepare not called");
        preparedAt=SystemClock.elapsedRealtime();ready=true;
        if(prepared!=null)prepared.onPrepared(this);
    }
    public void start(){
        if(released||!ready||started)throw new AssertionError("start() invalid");
        if(failStart)throw new IllegalStateException("simulated failure");
        started=true;startedAt=SystemClock.elapsedRealtime();
    }
    public void finish(){if(completion!=null)completion.onCompletion(this);}
    public void fail(){if(error!=null)error.onError(this,1,1);}
    public void release(){released=true;}
    public void stop(){}
    public boolean isPlaying(){return started&&!released;}
    public int getDuration(){return 15000;}
    public void setVolume(float l,float r){
        if(l<0 || l>1 || l!=r || released)throw new AssertionError("Volume");
        level=l;
    }
    public static void reset(){all.clear();failStart=false;android.media.audiofx.LoudnessEnhancer.unsupported=false;}
}
