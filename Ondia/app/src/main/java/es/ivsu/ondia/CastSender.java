package es.ivsu.ondia;

import android.content.Context;
import android.net.Network;
import android.net.nsd.NsdManager;
import android.net.nsd.NsdServiceInfo;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import java.net.*;
import java.nio.charset.StandardCharsets;
import java.util.*;
import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

/** Descubrimiento por DNS-SD y control de un único receptor elegido por el usuario. */
final class CastSender implements CastSession.Events {
    interface Listener {
        void onDevices(JSONArray rows);
        void onConnected(InetAddress receiver,InetAddress local);
        void onStatus(String playerState,long positionMs,String reason);
        void onError(String message);
        default void onError(String message,int loadError){onError(message);}
        default void onVolume(int percent){}
    }

    private static final String SERVICE="_googlecast._tcp.";
    private static final int MAX_SERVICES=64;
    private final Handler main=new Handler(Looper.getMainLooper());
    private final NsdManager nsd;
    private final Listener listener;
    private final Map<String,Target> devices=new LinkedHashMap<>();
    private final Map<String,CastWire.ReceiverTrust> trust=new LinkedHashMap<>();
    private Discovery search;
    private CastSession session;
    private boolean released;

    CastSender(Context context,Listener listener){
        nsd=(NsdManager)context.getApplicationContext().getSystemService(Context.NSD_SERVICE);
        this.listener=listener;
    }
    private void ui(Runnable work){
        if(Looper.myLooper()!=main.getLooper()){main.post(()->ui(work));return;}
        if(!released)work.run();
    }
    private static boolean isLan(InetAddress peer){
        if(peer instanceof Inet4Address)return peer.isSiteLocalAddress()||peer.isLinkLocalAddress();
        // Direcciones IPv6 locales únicas. Las link-local necesitarían una zona
        // de interfaz que el receptor no puede inferir a partir de una URL.
        return peer instanceof Inet6Address&&(peer.getAddress()[0]&0xfe)==0xfc;
    }
    private static InetAddress address(NsdServiceInfo info){
        if(Build.VERSION.SDK_INT>=34){
            InetAddress ula=null;
            for(InetAddress peer:info.getHostAddresses()){
                if(!isLan(peer))continue;
                if(peer instanceof Inet4Address)return peer;
                ula=peer;
            }
            if(ula!=null)return ula;
        }
        InetAddress peer=info.getHost();
        return isLan(peer)?peer:null;
    }
    private static String attribute(NsdServiceInfo info,String key){
        byte[] data=info.getAttributes().get(key);
        if(data==null||data.length>512)return "";
        return new String(data,StandardCharsets.UTF_8).replaceAll("[\\p{Cc}\\p{Cf}]","").trim();
    }
    private static final class Target {
        final String name,id,service;
        final InetAddress peer;
        final int port;
        final Network network;
        Target(NsdServiceInfo info,NsdServiceInfo announcement,InetAddress peer){
            this.peer=peer;service=announcement.getServiceName();port=info.getPort();
            Network origin=null;
            if(Build.VERSION.SDK_INT>=33){
                origin=info.getNetwork();
                if(origin==null)origin=announcement.getNetwork();
            }
            network=origin;
            String device=attribute(info,"id").replace("-","").toLowerCase(Locale.ROOT);
            String stable=device.matches("[a-f0-9]{32}")?device:service+"@"+peer.getHostAddress();
            id=UUID.nameUUIDFromBytes(stable.getBytes(StandardCharsets.UTF_8)).toString();
            String label=attribute(info,"fn");
            if(label.isEmpty())label=attribute(info,"md");
            if(label.isEmpty())label=service.replaceAll("[\\p{Cc}\\p{Cf}]","").trim();
            name=label.isEmpty()?"Dispositivo Cast":label.substring(0,Math.min(label.length(),96));
        }
        void connect(Socket socket)throws Exception{
            if(!isLan(peer)||port<1024||port>65535)throw new NoRouteToHostException();
            if(network!=null)network.bindSocket(socket);
            socket.connect(new InetSocketAddress(peer,port),6000);
            InetAddress local=socket.getLocalAddress();
            if(!isLan(local)||local.getAddress().length!=peer.getAddress().length||
                    peer.equals(local)||!peer.equals(socket.getInetAddress()))throw new NoRouteToHostException();
            socket.setTcpNoDelay(true);
        }
    }

    void scan(){ui(()->{
        endSearch();
        devices.clear();
        if(nsd==null){scanError();return;}
        Discovery next=new Discovery();
        search=next;
        try{nsd.discoverServices(SERVICE,NsdManager.PROTOCOL_DNS_SD,next);}
        catch(RuntimeException error){search=null;scanError();return;}
        publish();
    });}
    void stopScan(){ui(this::endSearch);}
    private void endSearch(){
        Discovery previous=search;
        search=null;
        if(previous==null)return;
        previous.cancelResolution();
        try{nsd.stopServiceDiscovery(previous);}catch(RuntimeException ignored){}
        // Se conserva la última lista visible hasta el siguiente scan o release.
    }
    private void publish(){
        JSONArray rows=new JSONArray();
        for(Target t:devices.values()){
            try{rows.put(new JSONObject().put("id",t.id).put("name",t.name));}
            catch(JSONException ignored){}
        }
        listener.onDevices(rows);
    }
    private void scanError(){
        publish();
        if(session==null)listener.onError("No se pudo buscar dispositivos Cast. Comprueba la red wifi y el acceso a la red local.");
    }

    // En Android antiguos solo se admite una resolución a la vez. Cada generación
    // desecha resultados de búsquedas canceladas o de dispositivos ya retirados.
    private final class Discovery implements NsdManager.DiscoveryListener {
        private final Map<String,NsdServiceInfo> found=new HashMap<>();
        private final ArrayDeque<NsdServiceInfo> pending=new ArrayDeque<>();
        private NsdManager.ResolveListener active;
        private Runnable expiry;
        private boolean retry;
        @Override public void onDiscoveryStarted(String type){}
        @Override public void onDiscoveryStopped(String type){ui(()->{if(search==this){search=null;cancelResolution();}});}
        @Override public void onStartDiscoveryFailed(String type,int code){
            ui(()->{if(search==this){endSearch();scanError();}});
        }
        @Override public void onStopDiscoveryFailed(String type,int code){}
        @Override public void onServiceFound(NsdServiceInfo info){ui(()->{
            if(search!=this||found.size()>=MAX_SERVICES)return;
            String name=info.getServiceName(),type=info.getServiceType();
            if(name==null||name.isEmpty()||type==null||found.containsKey(name))return;
            if(type.startsWith("."))type=type.substring(1);
            if(!SERVICE.equalsIgnoreCase(type)&&!SERVICE.equalsIgnoreCase(type+"."))return;
            found.put(name,info);pending.add(info);resolveNext();
        });}
        @Override public void onServiceLost(NsdServiceInfo info){ui(()->{
            if(search!=this)return;
            String key=info.getServiceName();
            NsdServiceInfo previous=found.remove(key);
            if(previous!=null)pending.remove(previous);
            if(devices.values().removeIf(t->t.service.equals(key)))publish();
        });}
        void cancelResolution(){
            NsdManager.ResolveListener before=active;
            active=null;
            if(expiry!=null)main.removeCallbacks(expiry);
            expiry=null;
            if(before!=null&&Build.VERSION.SDK_INT>=34)try{nsd.stopServiceResolution(before);}
            catch(RuntimeException ignored){}
        }
        void resolveNext(){
            if(search!=this||active!=null||pending.isEmpty())return;
            NsdServiceInfo service=pending.removeFirst();
            String name=service.getServiceName();
            active=new NsdManager.ResolveListener(){
                @Override public void onResolveFailed(NsdServiceInfo info,int code){
                    ui(()->{
                        if(search!=Discovery.this||active!=this)return;
                        main.removeCallbacks(expiry);active=null;
                        if(!retry&&found.get(name)==service){
                            retry=true;pending.addFirst(service);
                            main.postDelayed(Discovery.this::resolveNext,350);
                        }else{
                            retry=false;resolveNext();
                        }
                    });
                }
                @Override public void onServiceResolved(NsdServiceInfo info){
                    ui(()->{
                        if(search!=Discovery.this||active!=this)return;
                        main.removeCallbacks(expiry);active=null;retry=false;
                        InetAddress peer=address(info);
                        if(found.get(name)==service&&peer!=null&&info.getPort()>=1024&&info.getPort()<=65535){
                            Target t=new Target(info,service,peer);
                            if(!devices.containsKey(t.id)){devices.put(t.id,t);publish();}
                        }
                        resolveNext();
                    });
                }
            };
            expiry=()->{if(search==this){cancelResolution();retry=false;resolveNext();}};
            main.postDelayed(expiry,8000);
            try{nsd.resolveService(service,active);}
            catch(RuntimeException e){cancelResolution();retry=false;main.post(this::resolveNext);}
        }
    }

    void connect(String id){ui(()->{
        Target chosen=devices.get(id);
        if(chosen==null){
            listener.onError("El receptor ya no está disponible. Vuelve a buscarlo en tu red wifi.");return;
        }
        drop();
        endSearch();
        if(trust.size()>=MAX_SERVICES&&!trust.containsKey(id))trust.remove(trust.keySet().iterator().next());
        CastWire.ReceiverTrust cert=trust.computeIfAbsent(id,k->new CastWire.ReceiverTrust());
        session=new CastSession(this);
        session.start(raw->{chosen.connect(raw);return cert.open(raw);});
    });}
    void load(String url,String mime,String title,String artist,long ms,long durationMs,boolean autoplay){
        ui(()->{if(session!=null)session.load(url,mime,title,artist,ms,durationMs,autoplay);});
    }
    void loadVoice(String url,String mime,String title,String artist,long ms,long durationMs,boolean autoplay){
        ui(()->{if(session!=null)session.loadVoice(url,mime,title,artist,ms,durationMs,autoplay);});
    }
    void loadLive(String url,String mime,String title,String artist,boolean autoplay){
        ui(()->{if(session!=null)session.loadLive(url,mime,title,artist,autoplay);});
    }
    void play(){ui(()->{if(session!=null)session.play(true);});}
    void pause(){ui(()->{if(session!=null)session.play(false);});}
    void seek(long ms){ui(()->{if(session!=null)session.seek(ms);});}
    void volume(int percent){ui(()->{if(session!=null)session.volume(percent);});}
    void disconnect(){ui(this::drop);}
    private void drop(){
        CastSession old=session;session=null;
        if(old!=null)old.disconnect();
    }
    void release(){ui(()->{
        released=true;endSearch();drop();
        devices.clear();trust.clear();main.removeCallbacksAndMessages(null);
    });}
    @Override public void connected(CastSession owner,InetAddress remote,InetAddress local){
        ui(()->{if(owner==session)listener.onConnected(remote,local);});
    }
    @Override public void status(CastSession owner,long version,String state,long pos,String reason){
        ui(()->{if(owner==session&&version==owner.revision())listener.onStatus(state,pos,reason);});
    }
    @Override public void volume(CastSession owner,int percent){
        ui(()->{if(owner==session)listener.onVolume(percent);});
    }
    @Override public void error(CastSession owner,String message){
        ui(()->{if(owner==session){session=null;listener.onError(message,owner.loadError());}});
    }
}
