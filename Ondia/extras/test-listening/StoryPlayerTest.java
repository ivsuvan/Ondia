package es.ivsu.ondia;

import java.io.IOException;
import java.util.*;
import java.util.concurrent.*;
import java.util.function.Consumer;
import org.json.JSONObject;

public class StoryPlayerTest implements StoryAudio.Host {
    private final List<String> events=new ArrayList<>();
    private boolean audible=true;
    private MediaDataSource stream;
    public MediaDataSource stream(JSONObject t){return stream=new MediaDataSource(t.optString("id"));}
    public float volume(JSONObject t){return .8f;}
    public boolean audible(){return audible;}
    public void result(String request,String status,String id){events.add(request+"/"+status+"/"+id);}
    private static JSONObject song(String id,String src){
        return new JSONObject().put("id",id).put("src",src).put("uri",id).put("duration",180000);
    }
    public static void main(String[] args)throws Exception{
        int previous=0;
        for(int i=0;i<5;i++){
            int at=StoryAudio.startAt(180000,i,8000,0);
            assert at>previous && at+8000<=179000;
            assert StoryAudio.startAt(180000,i,8000,2700)==at+2700;
            previous=at;
        }
        assert StoryAudio.startAt(0,0,8000,0)==0;
        assert StoryAudio.startAt(2500,2,8000,6500)==1500;
        StoryPlayerTest host=new StoryPlayerTest();
        StoryAudio audio=new StoryAudio(new Context(),new AudioAttributes(),host);
        try{host.check(audio);}finally{audio.release();}
        assert Handler.timers.isEmpty() && Handler.posts.isEmpty();
        assert AssetFileDescriptor.open==0;
        System.out.println("OK · fragmentos, fundidos, fin nativo, reanudación, cancelaciones, alternativas y pérdida de foco");
    }
    private void check(StoryAudio audio)throws Exception{
        JSONObject local=song("a","local"),net=song("b","subsonic"),demo=song("d1","demo");
        audio.play("tema",List.of(local),1,0,8000);
        MediaPlayer one=Handler.prepared(180000);
        assert one.seek==StoryAudio.startAt(180000,1,8000,0) && !one.started;
        one.seeked.accept(one);
        assert one.started && !one.loop && one.volume==0;
        assert events.remove(0).equals("tema/playing/a");
        Handler.advance(300);
        assert one.volume==.8f;
        Handler.advance(7500);
        assert one.volume>0 && one.volume<.8f && !one.released;
        Handler.advance(200);
        assert one.released && Handler.timers.isEmpty();

        audio.play("corta",List.of(net),2,6500,8000);
        MediaPlayer shortSong=Handler.prepared(2500);
        assert shortSong.loop && shortSong.seek==1500;
        shortSong.seeked.accept(shortSong);
        assert events.remove(0).equals("corta/playing/b");
        Handler.advance(1500);
        assert shortSong.released && stream.closed;

        // Una búsqueda tardía y un error de la pista anterior no pueden arrancar ni saltar la nueva.
        audio.play("vieja",List.of(net),2,0,8000);
        MediaPlayer old=Handler.prepared(-1);
        assert old.seek==StoryAudio.startAt(180000,2,8000,0);
        audio.play("nueva",List.of(demo),3,0,8000);
        assert old.released && stream.closed;
        old.seeked.accept(old);old.error.fail(old,1,2);
        assert !old.started && events.isEmpty();
        MediaPlayer current=Handler.prepared(8000);
        assert current.started && events.remove(0).equals("nueva/playing/d1");
        audio.stop();
        assert current.released && Handler.timers.isEmpty();

        audio.play("cerrada",List.of(local),1,0,8000);
        Runnable late=Handler.take();
        audio.stop();
        late.run();
        assert MediaPlayer.latest==current && AssetFileDescriptor.open==0;

        audio.play("alternativa",List.of(song("perdida","local"),song("sin-red","remote"),local),3,0,8000);
        Handler.take().run();
        Handler.take().run();
        assert stream.closed;
        MediaPlayer backup=Handler.prepared(6000);
        assert backup.started && events.remove(0).equals("alternativa/playing/a");
        backup.complete.accept(backup);
        assert backup.released && Handler.timers.isEmpty();

        audio.play("lenta",List.of(net,local),4,0,8000);
        MediaPlayer stalled=Handler.opened();
        Handler.advance(2650);
        assert stalled.released && stream.closed;
        stalled.ready.accept(stalled);
        assert !stalled.started;
        MediaPlayer stalledAgain=Handler.opened();
        Handler.advance(1550);
        assert stalledAgain.released && events.remove(0).equals("lenta/missing/");
        audio.play("sin-temas",List.of(),3,0,8000);
        assert events.remove(0).equals("sin-temas/missing/");

        audio.play("interrumpida",List.of(net),0,0,8000);
        audible=false;
        MediaPlayer denied=Handler.prepared(4200);
        assert !denied.started && denied.released && stream.closed;
        assert events.remove(0).equals("interrumpida/interrupted/") && events.isEmpty();
    }
}

class SystemClock {
    static long now=1000;
    static long uptimeMillis(){return now;}
}
class Looper {static Looper getMainLooper(){return null;}}
class Handler {
    static final BlockingQueue<Runnable> posts=new LinkedBlockingQueue<>();
    static final Map<Runnable,Long> timers=new LinkedHashMap<>();
    Handler(Looper looper){}
    boolean post(Runnable r){return posts.offer(r);}
    void postDelayed(Runnable r,long ms){timers.put(r,SystemClock.now+ms);}
    void removeCallbacks(Runnable r){timers.remove(r);}
    static Runnable take()throws Exception{
        Runnable r=posts.poll(2,TimeUnit.SECONDS);
        assert r!=null:"No se recibió la respuesta del hilo de apertura";
        return r;
    }
    static MediaPlayer opened()throws Exception{
        MediaPlayer last=MediaPlayer.latest;
        take().run();
        assert last!=MediaPlayer.latest;
        return MediaPlayer.latest;
    }
    static MediaPlayer prepared(int ms)throws Exception{
        MediaPlayer player=opened();
        player.duration=ms;player.ready.accept(player);
        return player;
    }
    static void advance(long ms){
        long until=SystemClock.now+ms;
        while(!timers.isEmpty()){
            Map.Entry<Runnable,Long> job=Collections.min(timers.entrySet(),Map.Entry.comparingByValue());
            if(job.getValue()>until)break;
            SystemClock.now=job.getValue();
            timers.remove(job.getKey());
            job.getKey().run();
        }
        SystemClock.now=until;
    }
}
class Context {
    Context getApplicationContext(){return this;}
    Context getAssets(){return this;}
    Context getContentResolver(){return this;}
    AssetFileDescriptor openFd(String path){assert path.equals("demo/1.mp3");return new AssetFileDescriptor(2000);}
    AssetFileDescriptor openAssetFileDescriptor(String path,String mode){
        return path.equals("perdida")?null:new AssetFileDescriptor(-1);
    }
}
class AssetFileDescriptor implements AutoCloseable {
    static int open;
    final long length;
    AssetFileDescriptor(long length){this.length=length;open++;}
    long getDeclaredLength(){return length;}
    int getStartOffset(){return 10;}
    Object getFileDescriptor(){return this;}
    public void close(){open--;}
}
class MediaDataSource {
    final String id;
    boolean closed;
    MediaDataSource(String id){this.id=id;}
    long getSize()throws IOException{
        if(id.equals("sin-red"))throw new IOException();
        return 2000;
    }
}
class NextTrack {static void closeStream(MediaDataSource s){if(s!=null)s.closed=true;}}
class AudioAttributes {}
class Uri {static String parse(String s){return s;}}
class MediaPlayer {
    static final int SEEK_CLOSEST_SYNC=2;
    static MediaPlayer latest;
    interface Error {boolean fail(MediaPlayer m,int what,int extra);}
    Error error;
    Consumer<MediaPlayer> ready,seeked,complete;
    boolean started,released,loop;
    float volume;
    long seek=-1;
    int duration;
    MediaPlayer(){latest=this;}
    void setAudioAttributes(AudioAttributes a){}
    void setOnErrorListener(Error e){error=e;}
    void setOnPreparedListener(Consumer<MediaPlayer> cb){ready=cb;}
    void setOnCompletionListener(Consumer<MediaPlayer> cb){complete=cb;}
    void setOnSeekCompleteListener(Consumer<MediaPlayer> cb){seeked=cb;}
    void setDataSource(Object input){assert input!=null;}
    void setDataSource(Object fd,long start,long length){assert start==10 && length==2000;}
    void prepareAsync(){}
    int getDuration(){return duration;}
    void setLooping(boolean value){loop=value;}
    void seekTo(long at,int mode){assert mode==SEEK_CLOSEST_SYNC;seek=at;}
    void setVolume(float l,float r){assert l==r && !released;volume=l;}
    void start(){assert !started && !released;started=true;}
    void release(){assert !released;released=true;}
}
