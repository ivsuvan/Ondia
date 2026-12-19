package es.ivsu.ondia;
import android.content.Context;
import android.os.Handler;
import java.io.*;
import java.net.URI;
import java.nio.file.*;
import java.util.*;
import java.util.concurrent.*;
import org.json.*;
public class Probe implements TripDesk.Listener {
 final File root;
 final Handler h=new Handler();
 TripDesk desk;
 JSONObject last, estimate;
 TripVault.Data opened;
 boolean restarted;
 String active="";
 final Map<String,JSONObject> library=new LinkedHashMap<>();
 Probe(File root){this.root=root;
   for(String id:List.of("a","b","c"))
     library.put(id,new JSONObject().put("id",id).put("src","subsonic").put("uri","SECRET")
       .put("title","Tema "+id).put("duration",605000));
 }
 static JSONObject cfg(){return new JSONObject().put("token","SECRET").put("engine","eleven");}
 public String activeId(){return active;}
 public void event(String event,JSONObject value){
   assert !value.toString().contains("SECRET");
   switch(event) {
     case "trips":last=value;break;
     case "tripEstimate":estimate=value;break;
     default:throw new AssertionError(event);
   }
 }
 public boolean enter(TripVault.Data data,String library,boolean restart){
   assert !library.contains("SECRET");
   opened=data;active=data.id;restarted=restart;
   for(JSONObject t:data.songs.values()){
     assert t.getString("src").equals("local");
     assert new File(URI.create(t.getString("uri"))).isFile();
   }
   return true;
 }
 JSONArray items(){return last.getJSONArray("items");}
 JSONObject first(){return items().getJSONObject(0);}
 void reopen()throws Exception{
   if(desk!=null)desk.release();
   last=null;active="";opened=null;
   desk=new TripDesk(new Context(root),h,new Piper(),this);
   h.waitFor(()->last!=null);
 }
 JSONObject plan(boolean dj)throws Exception{
    estimate=null;
    desk.estimate(new JSONObject().put("hours",1).put("source","queue").put("dj",dj),library,
      List.of("a","b","c"),1,new JSONObject(),Set.of(),Map.of(),cfg());
    h.waitFor(()->estimate!=null);
    assert !estimate.has("error"):estimate;
    assert estimate.getInt("expected")== (dj ? 3 : 0);
    assert estimate.getInt("tracks")==6 && estimate.getBoolean("repeat");
    assert estimate.getBoolean("paid")==dj;
    return new JSONObject().put("token",estimate.getString("token")).put("name","  Viaje  de prueba   ");
 }
 TripService run(JSONObject cmd)throws Exception{
    desk.create(cmd,cfg(),new SubsonicClient());
    TripService worker=new TripService();String id=TripService.latest;
    assert id.equals(last.getJSONObject("job").getString("id"));
    assert !desk.start("incorrecto",worker);
    assert desk.start(id,worker);
    assert h.delayed==null;
    assert !desk.start(id,worker);
    return worker;
 }
 void finish(TripService worker)throws Exception{
    h.waitFor(()->worker.done);
    assert last.isNull("job");
    System.out.println(last.getString("message"));
 }
 void test()throws Exception{
    reopen();
    assert items().length()==0;
    finish(run(plan(true)));
    assert first().getInt("clips")==1 && first().getInt("expected")==3:first();
    assert first().getString("name").equals("Viaje de prueba");
    assert first().getInt("levels")==6 && first().getInt("synced")==6;
    assert first().getLong("duration")==3630000;
    String id=first().getString("id");
    File vault=new File(root,"viajes"),session=new File(vault,id);
    for(File f:session.listFiles())if(f.getName().endsWith(".json"))assert !Files.readString(f.toPath()).contains("SECRET");
    assert TripFiles.copies==3;
    assert RadioDJ.attempts.equals(List.of(0,2,4));
    reopen();
    assert first().getInt("clips")==1;
    desk.play(id,true);
    h.waitFor(()->opened!=null);
    assert restarted;
    assert opened.ids.equals(List.of("b","c","a","b","c","a"));
    assert opened.clips.length()==1;
    desk.delete(id);
    assert session.isDirectory() && last.getString("message").contains("Sal");
    active="";
    RadioDJ.partial=false;
    JSONObject retry=new JSONObject().put("action","tripRetry").put("id",id);
    finish(run(retry));
    assert first().getInt("clips")==3 && first().getString("error").isEmpty();
    assert TripFiles.copies==3;
    assert RadioDJ.attempts.equals(List.of(0,2,4,2,4));
    desk.create(retry,cfg(),null);
    assert last.isNull("job") && last.getString("message").contains("No quedan");
    reopen();
    desk.play(id,false);
    h.waitFor(()->opened!=null);
    assert !restarted;
    assert opened.clips.length()==3;
    active="";
    System.out.println("OK — reapertura parcial y completa, reintento sin volver a grabar ni descargar");
    TripFiles.blocked=new CountDownLatch(1);
    TripService worker=run(plan(true));
    assert TripFiles.blocked.await(1,TimeUnit.SECONDS);
    desk.cancel("incorrecto");assert !last.getJSONObject("job").getBoolean("stopping");
    desk.cancel(TripService.latest);assert last.getJSONObject("job").getBoolean("stopping");
    finish(worker);
    TripFiles.blocked=null;
    assert items().length()==1 && vault.listFiles().length==1;
    assert first().getString("id").equals(id);
    System.out.println("OK — cancelación en copia conserva la anterior y limpia el parcial");
    desk.create(plan(false),cfg(),null);
    Runnable timeout=h.delayed;
    String aborted=TripService.latest;
    timeout.run();h.delayed=null;
    assert last.isNull("job") && !desk.start(aborted,new TripService());
    desk.create(plan(true),cfg(),null);desk.cancel(TripService.latest);
    assert last.isNull("job") && h.delayed==null;
    finish(run(plan(false)));
    assert items().length()==2 && first().getInt("expected")==0;
    assert RadioDJ.attempts.size()==5;
    desk.delete(id);
    h.waitFor(()->items().length()==1);
    assert !session.exists();
    reopen();assert items().length()==1;
    System.out.println("OK — timeout de enlace, cancelación previa, sesión sin DJ y borrado");
    RadioDJ.attempts.clear();
    RadioDJ.blocked=new CountDownLatch(1);
    worker=run(plan(true));
    assert RadioDJ.blocked.await(1,TimeUnit.SECONDS);
    desk.cancel(TripService.latest);finish(worker);
    RadioDJ.blocked=null;
    assert items().length()==2 && first().getInt("clips")==1 && first().getInt("expected")==3;
    String partialId=first().getString("id");
    int copies=TripFiles.copies;
    reopen();desk.play(partialId,false);
    h.waitFor(()->opened!=null);
    assert opened.clips.length()==1 && opened.clips.has("0");
    active="";
    retry.put("id",partialId);
    finish(run(retry));
    assert first().getInt("clips")==3 && copies==TripFiles.copies;
    assert RadioDJ.attempts.equals(List.of(0,2,2,4));
    Files.write(new File(vault,partialId+"/dj-2.audio").toPath(),new byte[2]);
    reopen();
    assert first().getInt("clips")==2;
    finish(run(retry));
    assert first().getInt("clips")==3 && copies==TripFiles.copies;
    assert RadioDJ.attempts.equals(List.of(0,2,2,4,2));
    System.out.println("OK — cancelación al grabar, reapertura y sustitución selectiva de voz dañada");
    JSONObject old=plan(true);
    desk.invalidate();
    desk.create(old,cfg(),null);
    assert last.isNull("job");
    desk.create(plan(false),cfg(),null);
    String queuedId=TripService.latest;
    desk.sourceChanged("remote");assert !last.isNull("job");
    desk.sourceChanged("subsonic");
    assert last.isNull("job") && !desk.start(queuedId,new TripService());
    System.out.println("OK — invalidación de estimación y de preparación al cambiar de biblioteca");
    RadioDJ.attempts.clear();
    int countBefore=TripFiles.copies;
    estimate=null;
    JSONObject request=new JSONObject().put("source","queue").put("hours",1).put("dj",true)
        .put("mode","fixed").put("interval",4).put("min",1).put("max",3).put("requestId",16);
    desk.estimate(request,library,List.of("a","b","c"),1,new JSONObject(),Set.of(),Map.of(),cfg());
    h.waitFor(()->estimate!=null);
    assert estimate.getInt("requestId")==16&&estimate.getInt("interval")==4;
    JSONArray list=estimate.getJSONArray("playlist");
    assert list.getJSONObject(0).getString("title").equals("Tema b");
    assert RadioDJ.attempts.isEmpty()&&TripFiles.copies==countBefore;
    JSONObject cmd=new JSONObject().put("token",estimate.getString("token")).put("turns",new JSONArray("[6]"));
    desk.create(cmd,cfg(),null);
    assert last.isNull("job")&&RadioDJ.attempts.isEmpty();
    cmd.put("turns",new JSONArray("[1,3,4]"));
    finish(run(cmd));
    assert RadioDJ.attempts.equals(List.of(1,3,4)):RadioDJ.attempts;
    assert TripFiles.copies==countBefore+3;
    assert first().getInt("expected")==3;
    desk.play(first().getString("id"),true);
    h.waitFor(()->opened!=null);
    assert opened.turns.toString().equals("[1,3,4]"):opened.turns;
    active="";
    RadioDJ.attempts.clear();
    finish(run(plan(true).put("turns",new JSONArray())));
    assert RadioDJ.attempts.isEmpty()&&first().getInt("expected")==0;
    System.out.println("OK — revisión sin llamadas, validación de posiciones, activación manual, reapertura y solo música");
 }
 public static void main(String[] args)throws Exception{
   Probe p=new Probe(Files.createTempDirectory(Paths.get("."),"probe-").toFile());
   try{p.test();}finally{if(p.desk!=null)p.desk.release();TripVault.remove(p.root);}
 }
}
