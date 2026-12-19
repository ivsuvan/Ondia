from pathlib import Path
import subprocess as sp
from tempfile import TemporaryDirectory
import os
import sys
if len(sys.argv)!=3:
    raise SystemExit("Uso: python3 extras/test-live/run.py /ruta/json.jar /ruta/android.jar")
work=Path(__file__).resolve().parent
source=work.parents[1]/'app/src/main/java/es/ivsu/ondia/LivePlay.java'
json,sdk=map(Path,sys.argv[1:])
drawables=sorted(f.stem for f in (work.parents[1]/'app/src/main/res/drawable').glob('*.xml'))
stubs={
'android.os.Build':'''public static String MANUFACTURER, BRAND, MODEL="V2562", DEVICE="mobile";
public static final class VERSION{public static int SDK_INT=36;}''',
'android.os.SystemClock':'''public static long now=15000;
public static long elapsedRealtime(){return now;}''',
'android.os.Looper':'public static Looper getMainLooper(){return new Looper();}',
'android.os.Handler':'''public Handler(Looper l){}
static final Map<Runnable,Long> pending=new LinkedHashMap<>();
public void removeCallbacks(Runnable f){pending.remove(f);}
public boolean postDelayed(Runnable f,long delay){pending.put(f,SystemClock.now+delay);return true;}
public static void advance(long ms){
 long end=SystemClock.now+ms;
 while(true){
  var e=pending.entrySet().stream().min(Map.Entry.comparingByValue()).orElse(null);
  if(e==null||e.getValue()>end)break;
  SystemClock.now=e.getValue();
  pending.remove(e.getKey());e.getKey().run();
 }
 SystemClock.now=end;
}
public static int queued(){return pending.size();}''',
'android.os.Bundle':'''public boolean promoted;
public void putBoolean(String key,boolean b){if(key.equals("android.requestPromotedOngoing"))promoted=b;}''',
'android.graphics.Bitmap':'''public boolean isRecycled(){return false;}
public static Bitmap createScaledBitmap(Bitmap image,int a,int b,boolean d){return image;}''',
'android.graphics.drawable.Icon':'public int id;public static Icon createWithResource(Context c,int i){Icon x=new Icon();x.id=i;return x;}',
'android.content.Context':'''public static final int MODE_PRIVATE=0;
public final NotificationManager nm=new NotificationManager();
public final SharedPreferences prefs=new SharedPreferences();
public int checks;
public boolean granted=true;
public int checkSelfPermission(String perm){checks++;return granted?0:-1;}
public Context getApplicationContext(){return this;}
public <T> T getSystemService(Class<T> c){return c.cast(nm);}
public SharedPreferences getSharedPreferences(String name,int mode){return prefs;}''',
'android.content.Intent':'''public String action;
public Intent(Context c,Class<?> k){}
public Intent setAction(String a){action=a;return this;}''',
'android.content.SharedPreferences':'''private final Map<String,String> m=new HashMap<>();
public String getString(String k,String d){return m.getOrDefault(k,d);}
public boolean getBoolean(String k,boolean d){return Boolean.parseBoolean(m.getOrDefault(k,Boolean.toString(d)));}
public SharedPreferences putBoolean(String k,boolean v){m.put(k,Boolean.toString(v));return this;}
public SharedPreferences edit(){return this;}
public SharedPreferences remove(String k){m.remove(k);return this;}
public SharedPreferences putString(String k,String v){m.put(k,v);return this;}
public void apply(){}''',
'android.service.notification.StatusBarNotification':'''private int id;
private Notification value;
public StatusBarNotification(int i,Notification n){id=i;value=n;}
public int getId(){return id;}public Notification getNotification(){return value;}
public String getTag(){return null;}''',
'android.app.NotificationManager':'''public static final int IMPORTANCE_LOW=2,IMPORTANCE_MIN=1,IMPORTANCE_NONE=0;
public List<Integer> posts=new ArrayList<>(),cancelled=new ArrayList<>();
public Map<Integer,Notification> tray=new HashMap<>();
public Map<String,NotificationChannel> channels=new HashMap<>();
public int promotions,accesses;
public boolean promote=true,enabled=true;
public boolean canPostPromotedNotifications(){promotions++;return promote;}
public boolean areNotificationsEnabled(){accesses++;return enabled;}
public void cancel(int id){tray.remove(id);cancelled.add(id);}
public NotificationChannel getNotificationChannel(String id){return channels.get(id);}
public void createNotificationChannel(NotificationChannel c){channels.putIfAbsent(c.id,c);}
public void notify(int id,Notification n){
 if(promote && n.promoted)n.flags|=Notification.FLAG_PROMOTED_ONGOING;
 posts.add(id);tray.put(id,n);
}
public StatusBarNotification[] getActiveNotifications(){return tray.entrySet().stream().map(e->new StatusBarNotification(e.getKey(),e.getValue())).toArray(StatusBarNotification[]::new);}''',
'android.app.NotificationChannel':'''public String id;public int importance;
public NotificationChannel(String id,String name,int importance){this.id=id;this.importance=importance;}
public int getImportance(){return importance;}public void setDescription(String s){}
public void setSound(Object a,Object b){} public void enableVibration(boolean b){}public void enableLights(boolean b){} public void setShowBadge(boolean b){}''',
'android.app.PendingIntent':'''public static final int FLAG_IMMUTABLE=1,FLAG_UPDATE_CURRENT=2;
public String action;
public static PendingIntent getService(Context c,int id,Intent i,int flags){
 PendingIntent p=new PendingIntent();p.action=i.action;return p;
}''',
'android.app.Notification':'''public int flags;
public String title,channel;
public boolean promoted,ongoing;
public int foregroundBehavior,progress=-1,icon,color;
public boolean chronometer,countdown;public String shortText;
public Object style;
public PendingIntent open,delete;
public long timeout;
public List<String> actions=new ArrayList<>();
public static final int VISIBILITY_PRIVATE=0,FLAG_PROMOTED_ONGOING=1,FOREGROUND_SERVICE_IMMEDIATE=1;
public static final String CATEGORY_PROGRESS="progress",CATEGORY_TRANSPORT="transport";
public boolean hasPromotableCharacteristics(){return true;}
public static class ProgressStyle{
 public int progress=-1;
 public int tracker,color;public static class Segment{int color;public Segment(int i){}public Segment setColor(int c){color=c;return this;}}
 public ProgressStyle addProgressSegment(Segment x){color=x.color;return this;}
 public ProgressStyle setStyledByProgress(boolean x){return this;}
 public ProgressStyle setProgress(int x){progress=x;return this;}
 public ProgressStyle setProgressTrackerIcon(Icon x){tracker=x.id;return this;}
 public ProgressStyle setProgressIndeterminate(boolean x){return this;}
}
public static class Action {
 String action;
 public static class Builder{
 Action result=new Action();
 public Builder(Icon i,String name,PendingIntent p){result.action=p.action;}
 public Action build(){return result;}
 }
}
public static class Builder {
 Notification result=new Notification();
 public Builder(Context c,String name){result.channel=name;}
 public Builder setSmallIcon(int icon){result.icon=icon;return this;}
 public Builder setColor(int color){result.color=color;return this;}
 public Builder setUsesChronometer(boolean enabled){result.chronometer=enabled;return this;}
 public Builder setChronometerCountDown(boolean enabled){result.countdown=enabled;return this;}
 public Builder setShortCriticalText(String text){result.shortText=text;return this;}
 public Builder setContentTitle(String s){result.title=s;return this;}
 public Builder addExtras(Bundle b){result.promoted=b.promoted;return this;}
 public Builder setOngoing(boolean b){result.ongoing=b;return this;}
 public Builder setStyle(Object s){result.style=s;return this;}
 public Builder setContentIntent(PendingIntent p){result.open=p;return this;}
 public Builder setDeleteIntent(PendingIntent p){result.delete=p;return this;}
 public Builder setTimeoutAfter(long ms){result.timeout=ms;return this;}
 public Builder addAction(Action a){result.actions.add(a.action);return this;}
 public Builder addAction(int i,String s,PendingIntent p){result.actions.add(p.action);return this;}
 public Builder setProgress(int max,int value,boolean indeterminate){result.progress=indeterminate?-1:value;return this;}
 public Builder setForegroundServiceBehavior(int value){result.foregroundBehavior=value;return this;}
 public Notification build(){return result;}'''+''.join('public Builder '+m+'(Object x){return this;}\n' for m in 'setContentText setOnlyAlertOnce setLocalOnly setVisibility setCategory setLargeIcon setSubText setShowWhen setWhen'.split())+'}',
'es.ivsu.ondia.CoverColors':'''public static final int DEFAULT_BAR=0;int bar=1;static CoverColors from(Bitmap b){return new CoverColors();}''',
'es.ivsu.ondia.PanelActivity':'static PendingIntent button(Context c){return new PendingIntent();}',
'es.ivsu.ondia.NowCard':'static String time(int t){return Integer.toString(t);}',
'es.ivsu.ondia.RadioService':'static final int PLAYBACK_ID=51; static final String CHANNEL="ondia.playback";',
'es.ivsu.ondia.R':'static class drawable{static final int '+','.join(f'{name}={i}' for i,name in enumerate(drawables,1))+';}',
}
with TemporaryDirectory() as td:
 d=Path(td)
 files=[]
 for f,body in stubs.items():
  p,n=f.rsplit('.',1)
  output=d/(n+'.java')
  output.write_text('package '+p+';import java.util.*;import android.app.*;import android.content.*;import android.graphics.*;import android.graphics.drawable.*;import android.os.*;import android.service.notification.*;public class '+n+'{'+body+'}')
  files.append(output)
 sp.run(['java','-m','jdk.compiler/com.sun.tools.javac.Main','-cp',os.pathsep.join(map(str,[json,sdk])),'-d',d,source,source.with_name('PlayerLook.java'),source.with_name('AlbumPrint.java'),*files,work/'Probe.java',work/'PrintProbe.java'],check=True)
 sp.run(['java','-ea','-cp',os.pathsep.join(map(str,[d,json,sdk])),'es.ivsu.ondia.Probe'],check=True)
 preview=[os.environ['ONDIA_PRINT_PREVIEW']] if os.environ.get('ONDIA_PRINT_PREVIEW') else []
 sp.run(['java','-ea','-Djava.awt.headless=true','-cp',os.pathsep.join(map(str,[d,json,sdk])),
         'es.ivsu.ondia.PrintProbe',work.parents[1]/'app/src/main/assets/demo/covers.png',*preview],check=True)
