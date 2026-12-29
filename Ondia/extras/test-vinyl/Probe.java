package es.ivsu.ondia;
import android.os.*;
import java.util.*;
import org.json.JSONObject;

class VinylPcm {
    int startMs,sampleRate=48000;
    short[] samples=new short[96000];
}
class VinylAudio {
    boolean open;
    int ms;
    void hold(int n,float level,Object attrs){open=true;ms=n;}
    void prepare(Object... settings){}
    void stop(){open=false;}
    void move(int n){ms=n;}
    void clear(){stop();}
}
class MediaPlayer {
    static final int SEEK_CLOSEST=3;
    int at=12000,seeks,starts;
    boolean playing=true;
    boolean isPlaying(){return playing;}
    void seekTo(long ms,int mode){assert mode==SEEK_CLOSEST;seeks++;at=(int)ms;}
    int getCurrentPosition(){return at;}
    void pause(){playing=false;}
    void start(){starts++;playing=true;}
}
class Probe {
    // @PLATE
    final Handler ui=new Handler(Looper.getMainLooper());
    final Plate v=new Plate();
    final JSONObject options=new JSONObject().put("skinId","surco");
    final List<String> queue=Arrays.asList("x","y");
    final Object stream=null,cache=null,sub=null,attrs=null,address=null,token=null;
    Object deck,station;
    Probe store=this,sound=this,view=this,dj=this,cross=this;
    float gainDb=0,volume=1,rate=1,normal=1;
    Runnable restore=()->{};
    boolean dead,live,overlap,duck,returning,visible=true,prepared=true,wantsPlay=true,started=true,ready=true;
    int duration=22000,position,index;
    MediaPlayer player=new MediaPlayer();
    boolean active(){return visible;}
    boolean holding(){return false;}
    boolean tempo(MediaPlayer owner,float value){assert owner==player&&player.playing;rate=value;return true;}
    float speed(){return rate;}
    void savePosition(int pos){}
    void syncPosition(int pos){}
    void status(){}
    void stopBlend(){}
    void failed(){throw new AssertionError();}
    Object getApplicationContext(){return this;}
    Object current(){return this;}
    void send(String phase,int delta,double velocity){
        v.command(new JSONObject().put("phase",phase).put("id","x").put("delta",delta).put("rate",velocity));
    }
    void hold(){send("hold",0,0);}
    void check(){
        hold();assert !player.playing && v.audio.open;
        for(int i=0;i<100;i++){send("move",-i*50,-2);Handler.advance(25);}
        assert v.held() && v.audio.ms==7050 && player.seeks==0;
        send("release",-5000,-1);assert player.at==7000 && player.playing && rate==1 && !v.audio.open;
        hold();send("release",9000,3);assert rate>1&&rate<=1.41f && player.at==15000;
        Handler.advance(320);assert rate>1 && rate<1.3f;
        Handler.advance(550);assert rate==1 && !v.boosting;
        hold();send("move",-2000,-2);send("cancel",-1000,3);assert player.playing&&player.at==15000 && rate==1;
        hold();Handler.advance(1800);assert player.playing && !v.held();
        hold();visible=false;v.refresh();assert player.playing && !v.audio.open;
        visible=true;live=true;hold();assert !v.held();
        live=false;station=this;hold();assert !v.held() && !v.audio.open;
        station=null;deck=this;hold();assert !v.held();
        deck=null;hold();wantsPlay=false;v.clear();send("release",1000,1);assert !player.playing;
        wantsPlay=true;player.start();hold();player=new MediaPlayer();send("release",1000,1);assert player.starts==0;
        hold();index=1;v.clear();player=new MediaPlayer();send("release",1000,1);assert player.starts==0;
    }
    static void motor(){
        VinylPcm data=new VinylPcm();
        for(int i=0;i<data.samples.length;i++)data.samples[i]=(short)(i/2-24000);
        VinylMotor motor=new VinylMotor(1000);short[] block=new short[240];
        motor.render(data,block,48000,1000,1);for(short s:block)assert s==0;
        for(int i=0;i<18;i++)motor.render(data,block,48000,1800,1);
        assert motor.position()>1340 && block[0]>0 && block[239]>block[0];
        for(int i=0;i<40;i++)motor.render(data,block,48000,300,1);
        assert motor.position()<580 && block[0]<0 && block[239]<block[0];
        for(int i=0;i<70;i++)motor.render(data,block,48000,300,1);
        assert Math.abs(motor.position()-300)<.001;for(short s:block)assert s==0;
        motor.render(null,block,48000,320,1);for(short s:block)assert s==0;
    }
    public static void main(String[] args){
        Handler.reset();new Probe().check();motor();
        System.out.println("OK · Freno, inversión con PCM, impulso, retorno al tempo, pausa, cierre, pérdida de foco y cambio de pista.");
    }
}
