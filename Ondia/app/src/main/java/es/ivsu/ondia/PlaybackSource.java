package es.ivsu.ondia;

import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.ServiceConnection;
import android.content.pm.ApplicationInfo;
import android.content.pm.PackageManager;
import android.content.pm.Signature;
import android.media.MediaDescription;
import android.media.browse.MediaBrowser.MediaItem;
import android.media.session.MediaSession;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import android.os.Process;
import android.service.media.MediaBrowserService;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import org.json.JSONObject;

/** El sistema, Android Auto y el asistente usan el mismo token, cola y
 * controles. La proyección no necesita una segunda sesión de reproducción. */
public final class PlaybackSource extends MediaBrowserService implements ServiceConnection {
    static final String QUEUE="ondia.queue", LAST="ondia.recent";
    private static final String AUTO="com.google.android.projection.gearhead",
            SEARCH="com.google.android.googlequicksearchbox", GEMINI="com.google.android.apps.bard";
    private static final String LIMIT="androidx.media.MediaBrowserCompat.Extras.KEY_ROOT_CHILDREN_LIMIT";
    private static final String AUTO_CERT="fdb00c43dbde8b51cb312aa81d3b5fa17713adb94b28f598d77f8eb89daceedf";
    private static final String GOOGLE_CERT="f0fd6c5b410f25cb25c3b53346c8972fae30f8ee7411df910480ad6b2d60db83";
    private boolean bound,published,projection;
    private RadioService radio;
    private MediaSession session;
    private final SourceWindow window=new SourceWindow();
    private final Handler ui=new Handler(Looper.getMainLooper());
    private final ExecutorService worker=Executors.newSingleThreadExecutor();

    private boolean trusted(String client,int uid,boolean car){
        if(client==null||uid<0)return false;
        try{
            PackageManager pm=getPackageManager();
            // El framework comprueba el par paquete/UID. Se vuelve a validar
            // para las apps de proyección antes de exponer la biblioteca.
            if(uid==Process.SYSTEM_UID || uid==Process.myUid() ||
                    checkPermission("android.permission.MEDIA_CONTENT_CONTROL",-1,uid)==PackageManager.PERMISSION_GRANTED)
                return true;
            if(!car)return false;
            ApplicationInfo info=pm.getApplicationInfo(client,0);
            if(info.uid!=uid)return false;
            if((info.flags&(ApplicationInfo.FLAG_SYSTEM|ApplicationInfo.FLAG_UPDATED_SYSTEM_APP))!=0)return true;
            String cert=AUTO.equals(client)?AUTO_CERT:GOOGLE_CERT;
            byte[] fingerprint=new byte[32];
            for(int i=0;i<32;i++)fingerprint[i]=(byte)Integer.parseInt(cert.substring(i*2,i*2+2),16);
            if(Build.VERSION.SDK_INT>=28)
                return pm.hasSigningCertificate(client,fingerprint,PackageManager.CERT_INPUT_SHA256);
            Signature[] signatures=pm.getPackageInfo(client,PackageManager.GET_SIGNATURES).signatures;
            return signatures!=null && signatures.length==1 && Arrays.equals(fingerprint,
                MessageDigest.getInstance("SHA-256").digest(signatures[0].toByteArray()));
        }catch(Exception ignored){return false;}
    }
    boolean inCar(){return projection;}
    boolean trustedController(MediaSession session){
        if(!projection)return false;
        if(Build.VERSION.SDK_INT<28)return true;
        try{
            android.media.session.MediaSessionManager.RemoteUserInfo controller=session.getCurrentControllerInfo();
            String name=controller.getPackageName();
            return trusted(name,controller.getUid(),AUTO.equals(name)||SEARCH.equals(name)||GEMINI.equals(name));
        }catch(RuntimeException refused){return false;}
    }
    @Override public BrowserRoot onGetRoot(String client,int uid,Bundle hints){
        boolean car=AUTO.equals(client)||SEARCH.equals(client)||GEMINI.equals(client);
        if(!trusted(client,uid,car))return null;
        if(!bound)bound=bindService(new Intent(this,RadioService.class),this,Context.BIND_AUTO_CREATE);
        if(!bound)return null;
        if(AUTO.equals(client)&&!projection){
            projection=true;
            if(radio!=null)ui.post(()->{if(radio!=null)radio.carConnected();});
        }
        if(hints!=null&&hints.getBoolean("android.service.media.extra.RECENT",false))return new BrowserRoot(LAST,null);
        int limit=hints==null?4:Math.max(1,Math.min(4,hints.getInt(LIMIT,4)));
        return new BrowserRoot(car?CarCatalog.HOME+limit:QUEUE,null);
    }
    @Override public void onServiceConnected(ComponentName name,IBinder binder){
        radio=((RadioService.Local)binder).service();
        radio.attachSource(this);
    }
    @Override public void onServiceDisconnected(ComponentName name){radio=null;}
    void publish(MediaSession value){
        session=value;
        if(!published){published=true;setSessionToken(value.getSessionToken());}
        changed();
    }
    void changed(){
        if(!published||radio==null)return;
        List<MediaSession.QueueItem> items=new ArrayList<>();
        for(MediaItem item:radio.sourceTracks(this,false)){
            MediaDescription description=item.getDescription();
            items.add(new MediaSession.QueueItem(description,queueId(description.getMediaId())));
        }
        session.setQueue(items);
        session.setQueueTitle("A continuación");
        notifyChildrenChanged(QUEUE);notifyChildrenChanged(LAST);notifyChildrenChanged(CarCatalog.RADIO);
    }
    void libraryChanged(){
        if(!published)return;
        for(int i=1;i<=4;i++)notifyChildrenChanged(CarCatalog.HOME+i);
        notifyChildrenChanged(CarCatalog.MUSIC);
        notifyChildrenChanged(CarCatalog.LISTS);
        notifyChildrenChanged(CarCatalog.TRIPS);
    }
    private static MediaItem item(CarCatalog.Item row){
        MediaDescription description=new MediaDescription.Builder().setMediaId(row.key)
                .setTitle(row.title).setSubtitle(row.subtitle).build();
        return new MediaItem(description,row.play==null?MediaItem.FLAG_BROWSABLE:MediaItem.FLAG_PLAYABLE);
    }
    @Override public void onLoadChildren(String root,Result<List<MediaItem>> result){
        if(radio==null){result.sendResult(Collections.emptyList());return;}
        if(QUEUE.equals(root)||LAST.equals(root)||CarCatalog.RADIO.equals(root)){
            result.sendResult(radio.sourceTracks(this,LAST.equals(root)));return;
        }
        CarCatalog library=radio.carLibrary();
        result.detach();
        worker.execute(()->{
            List<MediaItem> rows=new ArrayList<>();
            try{for(CarCatalog.Item entry:library.children(root))rows.add(item(entry));}
            catch(RuntimeException ignored){rows.clear();}
            ui.post(()->result.sendResult(radio!=null&&library==radio.carLibrary()?rows:Collections.emptyList()));
        });
    }
    @Override public void onLoadItem(String key,Result<MediaItem> result){
        if(radio!=null){
            for(MediaItem song:radio.sourceTracks(this,false)){
                if(song.getMediaId().equals(key)){result.sendResult(song);return;}
            }
            CarCatalog.Item entry=radio.carLibrary().lookup(key);
            if(entry!=null){result.sendResult(item(entry));return;}
        }
        result.sendResult(null);
    }
    List<MediaItem> list(List<String> ids,int first,Map<String,JSONObject> tracks,boolean recent){
        window.sync(ids,first);
        ArrayList<MediaItem> result=new ArrayList<>();
        for(int i=0;i<window.size()&&(!recent||i==0);i++){
            JSONObject row=tracks.get(ids.get(first+i));
            if(row==null)continue;
            MediaDescription description=new MediaDescription.Builder().setMediaId(window.key(i))
                .setTitle(row.optString("title")).setSubtitle(row.optString("artist"))
                .setDescription(row.optString("album")).build();
            result.add(new MediaItem(description,MediaItem.FLAG_PLAYABLE));
        }
        return result;
    }
    String currentKey(){return window.size()==0?null:window.key(0);}
    private static long queueId(String key){return UUID.fromString(key).getMostSignificantBits()&Long.MAX_VALUE;}
    long active(){return window.size()==0?-1:queueId(window.key(0));}
    int find(String key,List<String> queue){return window.find(key,queue);}
    int find(long key,List<String> queue){
        for(int i=0;i<window.size();i++)if(queueId(window.key(i))==key)return window.find(window.key(i),queue);
        return -1;
    }
    @Override public void onDestroy(){
        if(radio!=null)radio.attachSource(null);
        if(bound)unbindService(this);
        worker.shutdownNow();session=null;bound=false;radio=null;super.onDestroy();
    }
}
