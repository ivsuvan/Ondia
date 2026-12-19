"""Prueba de la API Android mediante un NSD ficticio. El enlace de red lanza antes de connect()."""
from pathlib import Path
import tempfile,os,subprocess
base=Path(__file__).resolve().parents[3]
src=base/'Ondia/app/src/main/java/es/ivsu/ondia'
test=base/'Ondia/extras/test-cast-sender'
support={
'android.content.Context':'''
public class Context{
 public static final String NSD_SERVICE="nsd";
 public android.net.nsd.NsdManager nsd=new android.net.nsd.NsdManager();
 public Context getApplicationContext(){return this;}
 public Object getSystemService(String key){return nsd;}
}''',
'android.os.Build':'''public class Build{public static class VERSION{public static int SDK_INT=36;}}''',
'android.os.Looper':'''
public class Looper{
 static final Thread main=Thread.currentThread();
 static final Looper single=new Looper();
 public static Looper getMainLooper(){return single;}
 public static Looper myLooper(){return Thread.currentThread()==main?single:null;}
}''',
'android.os.Handler':'''
public class Handler{
 public Handler(Looper l){}
 public Looper getLooper(){return Looper.single;}
 static final java.util.Queue<Runnable> ready=new java.util.concurrent.ConcurrentLinkedQueue<>();
 static final java.util.Map<Runnable,Long> later=new java.util.HashMap<>();
 public boolean post(Runnable r){ready.add(r);return true;}
 public boolean postDelayed(Runnable r,long delay){later.put(r,delay);return true;}
 public void removeCallbacks(Runnable r){later.remove(r);}
 public void removeCallbacksAndMessages(Object token){later.clear();ready.clear();}
 public static void pump(){for(Runnable r;(r=ready.poll())!=null;)r.run();}
 public static void tick(long ms){
  for(Runnable r:new java.util.ArrayList<>(later.keySet()))if(later.containsKey(r)&&later.get(r)<=ms){later.remove(r);r.run();}
  pump();
 }
}''',
'android.net.Network':'''
public class Network{
 public volatile boolean attempted;
 public void bindSocket(java.net.Socket s)throws java.io.IOException{
  attempted=true;throw new java.io.IOException("Se impide cualquier conexión en la prueba de NSD");
 }
}''',
'android.net.nsd.NsdServiceInfo':'''
import java.net.*;
import java.util.*;
public class NsdServiceInfo{
 public String name,type="_googlecast._tcp.";
 public int port=8009;
 public android.net.Network net=new android.net.Network();
 public java.util.Map<String,byte[]> attrs=new HashMap<>();
 public List<InetAddress> addresses=new ArrayList<>();
 public NsdServiceInfo(String key,String... ips)throws Exception{
  name=key;
  for(String ip:ips)addresses.add(InetAddress.getByName(ip));
  attrs.put("fn",("Altavoz "+key).getBytes("UTF-8"));
 }
 public String getServiceName(){return name;}
 public String getServiceType(){return type;}
 public int getPort(){return port;}
 public Map<String,byte[]> getAttributes(){return attrs;}
 public android.net.Network getNetwork(){if(android.os.Build.VERSION.SDK_INT<33)throw new AssertionError();return net;}
 public List<InetAddress> getHostAddresses(){if(android.os.Build.VERSION.SDK_INT<34)throw new AssertionError();return addresses;}
 public InetAddress getHost(){return addresses.isEmpty()?null:addresses.get(0);}
}''',
'android.net.nsd.NsdManager':'''
public class NsdManager{
 public static final int PROTOCOL_DNS_SD=1;
 public interface DiscoveryListener{
  void onDiscoveryStarted(String t);void onDiscoveryStopped(String t);
  void onStartDiscoveryFailed(String t,int c);void onStopDiscoveryFailed(String t,int c);
  void onServiceFound(NsdServiceInfo i);void onServiceLost(NsdServiceInfo i);
 }
 public interface ResolveListener{
  void onResolveFailed(NsdServiceInfo i,int code);void onServiceResolved(NsdServiceInfo i);
 }
 public DiscoveryListener discovery;
 public ResolveListener resolution;
 public NsdServiceInfo current;
 public boolean fail;
 public void discoverServices(String type,int mode,DiscoveryListener d){
  assert type.equals("_googlecast._tcp.")&&mode==PROTOCOL_DNS_SD;
  if(fail)throw new SecurityException();
  discovery=d;d.onDiscoveryStarted(type);
 }
 public void stopServiceDiscovery(DiscoveryListener prev){assert discovery==prev;discovery=null;}
 public void resolveService(NsdServiceInfo i,ResolveListener l){assert resolution==null;current=i;resolution=l;}
 public void stopServiceResolution(ResolveListener old){
  assert android.os.Build.VERSION.SDK_INT>=34&&resolution==old;
  current=null;resolution=null;
 }
 public void complete(boolean success){
  ResolveListener l=resolution;NsdServiceInfo i=current;resolution=null;current=null;
  if(success)l.onServiceResolved(i);else l.onResolveFailed(i,2);
 }
}'''
}
with tempfile.TemporaryDirectory() as t:
 d=Path(t)
 files=[]
 for fqcn,body in support.items():
  package,name=fqcn.rsplit('.',1)
  f=d/(name+'.java')
  f.write_text('package '+package+';\n'+body)
  files.append(f)
 jar=Path(os.environ.get('JSON_JAR',base/'android-build/json.jar'))
 subprocess.run(['java','-m','jdk.compiler/com.sun.tools.javac.Main','-encoding','UTF-8','-cp',jar,'-d',d,*files,test/'DiscoveryProbe.java',*[src/(name+'.java') for name in ('CastSender','CastSession','CastWire')]],check=True)
 subprocess.run(['java','-ea','-cp',str(d)+os.pathsep+str(jar),'es.ivsu.ondia.DiscoveryProbe'],check=True,timeout=12)
