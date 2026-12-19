package es.ivsu.ondia;
import android.app.*;
import android.content.Context;
import android.os.*;
import android.graphics.Bitmap;
import java.util.*;
import org.json.*;
public final class Probe {
  static int checks, vivoScenarios, otherScenarios;
  static final Bitmap art=new Bitmap();
  static void check(boolean condition,String message){
    checks++;
    if(!condition)throw new AssertionError(message+" "+Build.BRAND+" "+Build.VERSION.SDK_INT);
  }
  static JSONObject song(String title){
    return new JSONObject().put("id",title).put("title",title).put("artist","artist");
  }
  static void configure(String maker,String brand,int sdk){
    Build.MANUFACTURER=maker;Build.BRAND=brand;Build.VERSION.SDK_INT=sdk;
  }
  static Context context(){
    Context c=new Context();
    c.nm.tray.put(51,new Notification());
    c.nm.tray.put(7403,new Notification());
    c.nm.createNotificationChannel(new NotificationChannel(RadioService.CHANNEL,"Música",NotificationManager.IMPORTANCE_LOW));
    return c;
  }
  static void signal(LivePlay p,boolean enabled,boolean playing,boolean dj,boolean loading,String title,int time){
    p.sync(enabled,playing,dj,loading,song(title),null,time,199000,1f,new Bitmap());
  }
  static void intact(Context c,Notification trip){
    check(c.nm.tray.get(7403)==trip&&c.nm.tray.containsKey(51),"playback and trip kept");
    check(!c.nm.cancelled.contains(51)&&!c.nm.cancelled.contains(7403),"no cross-cancel");
    check(Handler.queued()==0,"no pending callbacks");
  }
  // RadioService publicaría la notificación devuelta (o MediaStyle si es null) con ID 51.
  static void frame(Context c,LivePlay p,boolean playing,boolean dj,boolean loading,String title,int time,String expected){
    PendingIntent open=new PendingIntent();
    int before=c.nm.posts.size();
    Notification n=p.player(playing,dj,loading,song(title),null,time,199000,1f,art,open);
    check(c.nm.posts.size()==before,"player builds only");
    if(expected.equals("system")){
      check(n==null,"use MediaStyle");
      n=new Notification(); // Sustituto de la tarjeta del sistema, construida por el servicio.
    }else{
      check(n!=null,"missing "+expected);
      check(dj?n.title.contains("DJ"):title.equals(n.title),"current title "+title);
      check(n.open==open,"player intent");
      NotificationChannel channel=c.nm.getNotificationChannel(n.channel);
      check(channel!=null&&channel.getImportance()>NotificationManager.IMPORTANCE_MIN,"enabled channel");
      check(n.timeout==0&&(n.delete==null||!"unpin".equals(n.delete.action)),"no expiry or unpin on 51");
      check(n.ongoing==playing,"ongoing while playing");
      check(Build.VERSION.SDK_INT<31||n.foregroundBehavior==Notification.FOREGROUND_SERVICE_IMMEDIATE,"immediate foreground");
      check(n.actions.equals(List.of("prev",playing?"pause":"play","next")),"controls "+n.actions);
      boolean live=expected.equals("live");
      check(n.promoted==live&&(n.style instanceof Notification.ProgressStyle)==live,"style "+expected);
      int progress=live?((Notification.ProgressStyle)n.style).progress:n.progress;
      check(progress==(dj||loading?-1:time*1000/199000),"track progress");
    }
    c.nm.notify(51,n);
    signal(p,true,playing,dj,loading,title,time);
    check(c.nm.posts.size()==before+1&&c.nm.tray.get(51)==n,"single service update");
    check(c.nm.tray.keySet().equals(Set.of(51,7403)),"no second player");
    check(Handler.queued()==0,"no secondary callback");
  }
  static LivePlay select(Context c,LivePlay p,String mode,String expected){
    p.mode(mode);
    check(p.mode().equals(expected),"select "+mode);
    check(!c.nm.tray.containsKey(52),"mode change clears legacy");
    p.close();
    LivePlay reopened=new LivePlay(c);
    check(reopened.mode().equals(expected)&&reopened.state().getString("mode").equals(expected),"persist "+expected);
    return reopened;
  }
  static void vivo(String manufacturer,String brand,int sdk,boolean grant,boolean hadRefusal){
    configure(manufacturer,brand,sdk);Context c=context();
    c.granted=grant;
    boolean allowed=grant||sdk<33;
    if(hadRefusal)c.prefs.edit().putString("blocked","demoted").apply();
    Notification trip=c.nm.tray.get(7403);
    String initial=sdk>=36?"live":"card";
    String expected=allowed?initial:"system";
    String classic=allowed?"card":"system";
    c.nm.tray.put(52,new Notification()); // Aviso anterior sin retirar
    LivePlay p=new LivePlay(c);
    check(p.unified()&&p.state().getBoolean("unified")&&p.mode().equals(initial),"default mode");
    check(!c.nm.tray.containsKey(52)&&!p.blocked(),"stale cleared");
    frame(c,p,true,false,false,"Before He Cheats",195000,expected);
    Handler.advance(5300);
    if(allowed&&sdk>=36)check(p.state(true).getBoolean("active"),"primary live active");
    for(int skip=0;skip<7;skip++){
      Handler.advance(35);
      frame(c,p,true,false,true,"skip"+skip,0,expected);
    }
    frame(c,p,true,false,false,"Fight Like a Girl",67000,expected);
    frame(c,p,true,true,false,"Fight Like a Girl",67000,expected);
    frame(c,p,false,false,false,"Fight Like a Girl",67000,classic);
    frame(c,p,true,false,false,"Fight Like a Girl",68000,expected);
    c.nm.promote=false;
    p.state(true);
    frame(c,p,true,false,false,"Fight Like a Girl",69000,classic);
    c.nm.promote=true;
    p.retry();
    frame(c,p,true,false,false,"Fight Like a Girl",70000,expected);
    p=select(c,p,"card","card");
    frame(c,p,true,false,false,"Classic",0,classic);
    frame(c,p,false,false,false,"Classic",1000,classic);
    p=select(c,p,"system","system");
    check(p.origin()&&!p.panelEnabled(true),"no extra panel");
    p.setOriginPanel(true);
    p=select(c,p,"system","system");
    check(p.panelEnabled(false)&&p.state().getBoolean("originPanel"),"independent persisted panel");
    p.setOriginPanel(false);
    frame(c,p,true,false,false,"OriginOS",0,"system");
    p=select(c,p,"live",initial);
    check(!p.origin()&&p.panelEnabled(true)&&!p.panelEnabled(false),"restore ordinary preference");
    frame(c,p,true,false,false,"Back",0,expected);
    check(!c.nm.posts.contains(52),"52 never posted outside legacy");
    if(sdk<36)check(c.nm.promotions==0,"no API 36 call");
    intact(c,trip);
    p=select(c,p,"legacy",sdk>=36?"legacy":"card");
    if(sdk>=36){
      check(p.player(true,false,false,song("Legacy"),null,0,199000,1f,null,new PendingIntent())==null,"legacy MediaStyle");
      signal(p,true,true,false,false,"Legacy",0);
      check(c.nm.tray.containsKey(52)==allowed,"legacy opt-in");
      p.mode("live"); // También debe retirar el aviso cuando aún espera confirmación.
      Handler.advance(5300);
      frame(c,p,true,false,false,"Back",0,expected);
    }
    p.close();
    Handler.advance(40000);
    signal(p,true,true,false,false,"closed",0);
    check(!c.nm.tray.containsKey(52),"closed");
    intact(c,trip);
    vivoScenarios++;
  }
  static void rejected(){
    configure("vivo","vivo",36);Context c=context();
    Notification trip=c.nm.tray.get(7403);
    LivePlay p=new LivePlay(c);
    frame(c,p,true,false,false,"Before He Cheats",12000,"live");
    // El sistema acepta el aviso, pero en la copia de la bandeja falta el indicador de promoción.
    c.nm.tray.get(51).flags&=~Notification.FLAG_PROMOTED_ONGOING;
    Handler.advance(1000);
    check("pending".equals(p.state().getString("reason")),"allow system to confirm");
    Handler.advance(4300);
    JSONObject state=p.state(true);
    check(state.getBoolean("promotion")&&!state.getBoolean("active")&&
        "rejected".equals(state.getString("reason")),"unpromoted 51 "+state);
    check(p.due(false,false,song("Before He Cheats"),null,17300,199000,1f,art),"refresh rejected live");
    frame(c,p,true,false,false,"Before He Cheats",17300,"card");
    check(!p.due(false,false,song("Before He Cheats"),null,17300,199000,1f,art),"no refresh loop");
    frame(c,p,true,false,false,"Fight Like a Girl",0,"card");
    p.retry();
    frame(c,p,true,false,false,"Fight Like a Girl",2000,"live");
    p.close();
    intact(c,trip);
    vivoScenarios++;
  }
  static void permissions(){
    configure("vivo","vivo",36);Context c=context();
    Notification trip=c.nm.tray.get(7403);
    LivePlay p=new LivePlay(c);
    frame(c,p,true,false,false,"First",0,"live");
    c.granted=false;
    frame(c,p,true,false,false,"First",5000,"system");
    check("permission".equals(p.state().getString("reason")),"permission revoked");
    c.granted=true;c.nm.enabled=false;
    frame(c,p,true,false,false,"First",10000,"system");
    check("notifications".equals(p.state().getString("reason")),"notifications disabled");
    c.nm.enabled=true;
    c.nm.getNotificationChannel(LivePlay.CHANNEL).importance=NotificationManager.IMPORTANCE_NONE;
    frame(c,p,true,false,false,"Second",0,"card");
    check("channel".equals(p.state().getString("reason")),"progress channel disabled");
    c.nm.getNotificationChannel(RadioService.CHANNEL).importance=NotificationManager.IMPORTANCE_NONE;
    frame(c,p,true,false,false,"Second",1000,"system");
    c.nm.getNotificationChannel(LivePlay.CHANNEL).importance=NotificationManager.IMPORTANCE_LOW;
    frame(c,p,true,false,false,"Second",5000,"live");
    p.mode("card");
    frame(c,p,true,false,false,"Second",10000,"system");
    p.close();
    intact(c,trip);
    vivoScenarios++;
  }
  static void generic(String maker,String brand,int sdk,boolean grant){
    configure(maker,brand,sdk);Context c=context();
    c.granted=grant;
    Notification trip=c.nm.tray.get(7403);
    LivePlay p=new LivePlay(c);
    p.mode("card");
    check(!p.unified()&&!p.state(true).getBoolean("unified"),"other phone");
    check(p.player(true,false,false,song("Track"),null,0,100,1f,null,new PendingIntent())==null,"keep MediaStyle");
    signal(p,false,true,false,false,"Before He Cheats",192000);
    check(c.nm.posts.isEmpty(),"disabled");
    signal(p,true,true,false,false,"Before He Cheats",196000);
    Handler.advance(2300);
    if(grant&&sdk>=36){
      check(c.nm.posts.equals(List.of(52)),"normal promotion posted");
      Notification n=c.nm.tray.get(52);
      check(n.title.equals("Before He Cheats"),"first title");
      check(n.style instanceof Notification.ProgressStyle&&n.timeout==65000&&"unpin".equals(n.delete.action),"original pill");
      check(p.state().getBoolean("active"),"normal promotion active");
      signal(p,true,true,false,false,"Fight Like a Girl",2000);
      check(c.nm.tray.get(52).title.equals("Fight Like a Girl"),"new title");
      Handler.advance(3500);
      signal(p,true,true,true,false,"Fight Like a Girl",4000);
      check(c.nm.tray.get(52).title.contains("DJ"),"normal DJ label");
      signal(p,true,false,false,false,"Fight Like a Girl",4200);
      check(!c.nm.tray.containsKey(52),"pause");
      signal(p,true,true,false,false,"Fight Like a Girl",4400);
      check(c.nm.tray.containsKey(52),"resume");
    }else check(c.nm.posts.isEmpty(),"unsupported or denied");
    p.close();
    check(c.nm.tray.keySet().equals(Set.of(51,7403)),"original active notifications");
    intact(c,trip);
    otherScenarios++;
  }
  static void themes(String maker){
    configure(maker,maker,36);
    Context c=context();LivePlay p=new LivePlay(c);
    Notification trip=c.nm.tray.get(7403);
    Set<Integer> icons=new HashSet<>(),trackers=new HashSet<>();
    boolean single=p.standalone();int id=single?51:52;
    Handler.advance(2500);
    int position=1000;
    for(PlayerLook look:PlayerLook.values()){
      JSONObject settings=new JSONObject().put("skinId",look.id).put("accent","auto").put("theme","system");
      check(PlayerLook.find(look.id)==look,"saved appearance");
      check(PlayerLook.light(settings,16)&&!PlayerLook.light(settings,32),"device day and night");
      check(look.background(true)!=look.background(false),"day and night background");
      check(look.accent(true,"auto")!=look.accent(false,"auto"),"day and night tint");
      check(look.accent(false,"aqua")==0xff56d8ca,"custom tint");
      p.appearance(settings,32);
      check(!p.appearance(settings,32),"unchanged appearance");
      if(single)frame(c,p,true,false,false,"Radio",position,"live");
      else p.sync(true,true,false,false,song("Radio"),null,position,199000,1f,art);
      Notification n=c.nm.tray.get(id);
      check(n!=null&&n.promoted,"request live update");
      check(n.chronometer&&n.countdown,"system countdown");
      check(n.icon==look.icon&&icons.add(n.icon),"distinct chip icon");
      Notification.ProgressStyle style=(Notification.ProgressStyle)n.style;
      check(style.tracker==look.tracker&&trackers.add(style.tracker),"distinct tracker");
      check(style.color==n.color&&n.color==p.tint(),"matching progress tint");
      check(look==PlayerLook.CLASSIC||n.color==look.accent(false,"auto"),"automatic tint");
      Handler.advance(1900);position+=1900;
      if(single)frame(c,p,true,true,false,"Radio",position,"live");
      else p.sync(true,true,true,false,song("Radio"),null,position,199000,1f,art);
      Notification voice=c.nm.tray.get(id);
      check(voice.icon==look.icon&&"DJ".equals(voice.shortText),"DJ chip preserves identity");
      Handler.advance(1900);position+=1900;
      if(single)frame(c,p,true,false,false,"Radio",position,"live");
      else p.sync(true,true,false,false,song("Radio"),null,position,199000,1f,art);
      if(single)check(!c.nm.posts.contains(52),"no floating secondary player");
    }
    check(PlayerLook.find("unknown")==PlayerLook.CLASSIC,"fallback on old preferences");
    check(PlayerLook.find("winamp")==PlayerLook.WINAMP,"Winamp recognition");
    check(icons.size()==PlayerLook.values().length&&trackers.size()==icons.size(),"distinct icons for every theme");
    p.close();intact(c,trip);
  }
  public static void main(String[] args){
    themes("vivo");themes("Xiaomi");
    rejected();permissions();
    for(int sdk:new int[]{26,35,36,37})for(boolean grant:new boolean[]{true,false}){
      for(boolean old:new boolean[]{true,false}){
        vivo("vivo","vivo",sdk,grant,old);
        vivo("VIVO","other",sdk,grant,old);
        vivo("OTHER"," iQOO ",sdk,grant,old);
        vivo("iQOO","other",sdk,grant,old);
        vivo("vivo Mobile Communication Co., Ltd.","other",sdk,grant,old);
        vivo("OTHER","ViVo",sdk,grant,old);
      }
      generic("Google","Pixel",sdk,grant);
      generic("Xiaomi","Xiaomi",sdk,grant);
    }
    System.out.println("OK vivo/iQOO scenarios="+vivoScenarios+" other="+otherScenarios+" checks="+checks);
  }
}
