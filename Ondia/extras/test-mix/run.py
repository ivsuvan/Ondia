"""Prueba del cruce de RadioService y de la precarga real con un reloj y reproductores virtuales."""
import sys
import subprocess as sp
from pathlib import Path
from tempfile import TemporaryDirectory
if len(sys.argv)!=2:
    raise SystemExit('Uso: python3 extras/test-mix/run.py /ruta/json.jar')
here=Path(__file__).resolve().parent
src=here.parents[1]/'app/src/main/java/es/ivsu/ondia'
fake=here.parent/'test-preload/src/android/os'
stubs={
'android.content.Context':'''public Context getApplicationContext(){return this;}
public Context getContentResolver(){return this;}public Context getAssets(){return this;}
public android.content.res.AssetFileDescriptor openAssetFileDescriptor(android.net.Uri uri,String mode){return openFd("");}
public android.content.res.AssetFileDescriptor openFd(String path){return new android.content.res.AssetFileDescriptor();}''',
'android.content.res.AssetFileDescriptor implements AutoCloseable':'''public void close(){}
public long getDeclaredLength(){return 2000000;}public long getStartOffset(){return 0;}
public Object getFileDescriptor(){return this;}''',
'android.net.Uri':'public static Uri parse(String path){return new Uri();}',
'android.annotation.@interface TargetApi':'int value();',
'android.os.Build':'public static class VERSION {public static int SDK_INT=35;}',
'android.media.audiofx.DynamicsProcessing':'''public static final int VARIANT_FAVOR_FREQUENCY_RESOLUTION=0;
public static int live,edits;
public static class EqBand{
 final float cutoff,gain;
 public EqBand(boolean on,float hz,float db){assert on&&hz>0&&Math.abs(db)<=12;cutoff=hz;gain=db;}
}
public static class Eq{
 final EqBand[] levels;
 public Eq(boolean used,boolean on,int count){assert used&&on&&count==10;levels=new EqBand[count];}
 public void setBand(int i,EqBand band){if(i>0)assert levels[i-1].cutoff<band.cutoff;levels[i]=band;}
}
public static class Limiter{
 public Limiter(boolean used,boolean on,int g,float a,float r,float ratio,float threshold,float out){assert used&&on;}
}
public static class Config{
 public static class Builder{
  public Builder(int v,int c,boolean a,int n,boolean b,int m,boolean d,int k,boolean limiter){assert a&&n==10&&c==2&&limiter;}
  public Builder setPreEqAllChannelsTo(Eq eq){assert eq.levels[9]!=null;return this;}
  public Builder setLimiterAllChannelsTo(Limiter limit){return this;}
  public Config build(){return new Config();}
 }
}
public DynamicsProcessing(int p,int id,Config c){assert id>0;live++;}
public void setPreEqBandAllChannelsTo(int i,EqBand b){assert i>=0&&i<10;edits++;}
public int setEnabled(boolean b){return 0;}public void release(){live--;assert live>=0;}''',
'android.os.PowerManager':'public static final int PARTIAL_WAKE_LOCK=1;',
'android.media.AudioAttributes':'',
'android.media.MediaDataSource':'''public boolean closed;
public long getSize(){if(closed)throw new IllegalStateException();return 4560000;}
public void close(){closed=true;}''',
'android.media.PlaybackParams':'''public static final int AUDIO_FALLBACK_MODE_FAIL=2;
public float speed=1,pitch=1;
public PlaybackParams allowDefaults(){return this;}
public PlaybackParams setAudioFallbackMode(int i){return this;}
public PlaybackParams setPitch(float p){pitch=p;return this;}
public PlaybackParams setSpeed(float s){speed=s;return this;}''',
'android.media.audiofx.Equalizer':'''public Equalizer(int a,int b){}
public short[] getBandLevelRange(){return new short[]{-1200,1200};}
public short getNumberOfBands(){return 5;}public int getCenterFreq(int i){return i*100000;}
public void setBandLevel(short a,short b){}public int setEnabled(boolean b){return 0;}public void release(){}''',
'android.media.audiofx.LoudnessEnhancer':'''public LoudnessEnhancer(int a){}
public void setTargetGain(int n){}public int setEnabled(boolean b){return 0;}public void release(){}''',
'android.media.MediaPlayer':'''public static final List<MediaPlayer> all=new ArrayList<>();
public MediaPlayer(){all.add(this);}
public interface Done{void accept(MediaPlayer p);}
public interface Error{boolean fail(MediaPlayer p,int w,int x);}
public Done ready,done;public Error error;
public boolean playing,released,refuse,stuck;
public float gain=1,right=1,speed=1,pitch=1;public int starts;
public double mark;public long at;
public void setDataSource(Object data,long... params){}
public void setAudioAttributes(AudioAttributes a){}
public void setOnPreparedListener(Done r){ready=r;}
public void setOnCompletionListener(Done r){done=r;}
public void setOnErrorListener(Error r){error=r;}
public void prepareAsync(){ready.accept(this);}
public void setWakeMode(Object o,int type){}
public void setVolume(float a,float b){if(released)throw new AssertionError("volumen tardío");gain=a;right=b;}
public void release(){released=true;playing=false;}
public void setPlaybackParams(PlaybackParams pp){
 if(refuse)throw new IllegalArgumentException();if(!playing)throw new AssertionError("velocidad en pausa");
 mark=point();at=now();speed=pp.speed;pitch=pp.pitch;
}
public void start(){if(released)throw new AssertionError("arranque tardío");starts++;playing=true;at=now();}
public void pause(){mark=point();at=now();playing=false;}
public int getAudioSessionId(){return all.indexOf(this)+1;}
public boolean isPlaying(){return playing;}
public int getDuration(){return 120000;}
long now(){return android.os.SystemClock.elapsedRealtime();}
double point(){return mark+(playing&&!stuck?(now()-at)*speed:0);}
public void seekTo(int p){mark=p;at=now();}
public int getCurrentPosition(){return (int)Math.round(point());}''',
}
service=(src/'RadioService.java').read_text()
def section(start,end):
    return service[service.index(start):service.index(end,service.index(start)+len(start))]
parts=[
section('private final class Outro','@Override public void onInfo'),
section('private final class MixDeck','private void trackReady'),
section('private int following()','private void state()'),
section('private void releasePlayer()','private MediaDataSource source'),
section('private void watch(MediaPlayer','private void prepare()'),
section('private void refreshAmp()','/** Cuando el análisis'),
section('private void equalize(MediaPlayer','private void applySound()'),
section('private void pause(boolean transientLoss)','private void stopRadio()'),
section('private void beginMusic()','private boolean beginUniversal('),
section('private void seek(int ms)','@Override public int onStartCommand'),
section('private void jump(int target,String id)','// Separar artistas'),
section('private void switchTo(int i)','private void previous()'),
]
beats=(src/'BeatIndex.java').read_text()
grid=beats[beats.index("static final class Grid"):beats.index("private static final long RETRY")]
with TemporaryDirectory() as d:
    out=Path(d)
    files=[src/(name+'.java') for name in ['OndiaEngine','BeatMix','Sound','NextTrack','SessionGain','RadioMix','AmpSettings','AmpEqualizer','AmpFft','OutroFade']]
    files.extend([fake/'Looper.java',fake/'SystemClock.java'])
    def add(name,code):
        file=out/(name+'.java')
        file.write_text(code)
        files.append(file)
    add("Handler",(fake/'Handler.java').read_text().replace('public Handler(Looper looper)', 'public Looper getLooper(){return Looper.getMainLooper();}public Handler(Looper looper)'))
    for fullname,contents in stubs.items():
        package,name=fullname.rsplit('.',1)
        decl=name if name.startswith('@interface') else 'class '+name
        add(name.removeprefix('@interface ').split()[0],f'package {package}; import java.util.*; public {decl} {{\n{contents}\n}}')
    shell=(here/'Probe.java').read_text()
    add("RadioService",shell.replace('// @MIX', '\n'.join(parts)).replace('// @GRID',grid))
    sp.run(['java','-m','jdk.compiler/com.sun.tools.javac.Main','-cp',sys.argv[1],'-d',d,*files],check=True)
    sp.run(['java','-ea','-cp',d+':'+sys.argv[1],'es.ivsu.ondia.RadioService'],check=True)

