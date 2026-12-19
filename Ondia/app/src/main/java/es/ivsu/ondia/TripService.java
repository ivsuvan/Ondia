package es.ivsu.ondia;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.ServiceConnection;
import android.content.pm.ServiceInfo;
import android.graphics.drawable.Icon;
import android.os.Build;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import android.os.PowerManager;
import android.os.SystemClock;
import org.json.JSONObject;

/** Mantiene viva la preparación que el usuario ha iniciado en pantalla.
 * La cola, el trabajo y su cancelación pertenecen a RadioService. */
public final class TripService extends Service implements ServiceConnection {
    private static final String CHANNEL="ondia.trips";
    private static final String START="es.ivsu.ondia.trip.START", CANCEL="es.ivsu.ondia.trip.CANCEL";
    private static final String ID="jobId";
    private static final int NOTICE=7403;
    private static final long LEASE_MS=30*60_000L;
    private final Handler ui=new Handler(Looper.getMainLooper());
    private NotificationManager notifications;
    private PendingIntent open, cancel;
    private PowerManager.WakeLock cpu;
    private RadioService radio;
    private boolean binding, foreground, closed, stopping, cancelSent;
    private String jobId, name="Sesión sin conexión", phase="Preparando la sesión…", title="";
    private int done, total, percent;
    private long lastNotice, renewAfter;
    private final Runnable abort=()->close(true,true);
    private final Runnable publish=this::publishNow;

    static void launch(Context context,String jobId) throws RuntimeException {
        if(jobId==null || jobId.isEmpty())throw new IllegalArgumentException("Falta la sesión.");
        Intent request=new Intent(context,TripService.class).setAction(START).putExtra(ID,jobId);
        if(context.startForegroundService(request)==null)
            throw new IllegalStateException("Android no pudo iniciar la preparación.");
    }

    @Override public IBinder onBind(Intent intent){return null;}

    @Override public int onStartCommand(Intent intent,int flags,int startId){
        if(closed)return START_NOT_STICKY;
        String id=intent==null?null:intent.getStringExtra(ID);
        if(id==null || id.isEmpty() || !START.equals(intent.getAction())){
            // Una acción de una notificación anterior nunca debe parar otra sesión.
            if(jobId==null)stopSelf(startId);
            else if(jobId.equals(id) && CANCEL.equals(intent.getAction()) && !stopping){
                stopping=true;
                publishNow();
                if(radio!=null){
                    ui.postDelayed(abort,30_000);
                    requestCancel();
                }
            }
            return START_NOT_STICKY;
        }
        if(jobId!=null)return START_NOT_STICKY;
        jobId=id;
        try{
            notifications=getSystemService(NotificationManager.class);
            NotificationChannel channel=new NotificationChannel(CHANNEL,"Sesiones sin conexión",
                    NotificationManager.IMPORTANCE_LOW);
            channel.setShowBadge(false);
            notifications.createNotificationChannel(channel);
            open=PendingIntent.getActivity(this,NOTICE,new Intent(this,MainActivity.class),
                    PendingIntent.FLAG_IMMUTABLE|PendingIntent.FLAG_UPDATE_CURRENT);
            cancel=PendingIntent.getService(this,NOTICE,
                    new Intent(this,TripService.class).setAction(CANCEL).putExtra(ID,jobId),
                    PendingIntent.FLAG_IMMUTABLE|PendingIntent.FLAG_CANCEL_CURRENT);
            if(Build.VERSION.SDK_INT>=29)
                startForeground(NOTICE,notification(),ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC);
            else startForeground(NOTICE,notification());
            foreground=true;
            cpu=getSystemService(PowerManager.class).newWakeLock(PowerManager.PARTIAL_WAKE_LOCK,
                    "Ondia::PrepararSesion");
            cpu.setReferenceCounted(false);
            renewCpu();
            // También se debe liberar la conexión tras un bindService fallido.
            binding=true;
            ui.postDelayed(abort,15_000);
            if(!bindService(new Intent(this,RadioService.class),this,BIND_AUTO_CREATE))abort.run();
        }catch(RuntimeException unavailable){
            // RadioService conserva la sesión pendiente y detecta el fallo de arranque.
            abort.run();
        }
        return START_NOT_STICKY;
    }

    @Override public void onServiceConnected(ComponentName component,IBinder binder){
        if(closed || radio!=null)return;
        ui.removeCallbacks(abort);
        if(!(binder instanceof RadioService.Local)){abort.run();return;}
        radio=((RadioService.Local)binder).service();
        if(stopping){abort.run();return;}
        try{
            if(!radio.startTripJob(jobId,this))finishJob();
        }catch(RuntimeException failed){abort.run();}
    }

    @Override public void onServiceDisconnected(ComponentName name){abort.run();}
    @Override public void onBindingDied(ComponentName name){abort.run();}
    @Override public void onNullBinding(ComponentName name){abort.run();}

    // Renovar solo mientras haya actividad. Un trabajo bloqueado no retiene la CPU indefinidamente.
    private void renewCpu(){
        long now=SystemClock.elapsedRealtime();
        if(now>=renewAfter || !cpu.isHeld()){
            cpu.acquire(LEASE_MS);
            renewAfter=now+LEASE_MS/2;
        }
    }

    void progress(JSONObject job){
        if(closed || !foreground || !jobId.equals(job.optString("id")))return;
        name=job.optString("name","");
        if(name.isEmpty())name="Sesión sin conexión";
        phase=job.optString("phase","Preparando la sesión…");
        title=job.optString("title","");
        total=Math.max(0,job.optInt("total"));
        done=Math.max(0,Math.min(total,job.optInt("done")));
        percent=Math.max(0,Math.min(100,job.optInt("percent")));
        stopping|=job.optBoolean("stopping");
        if(!stopping)renewCpu();
        // Los fragmentos descargados pueden llegar mucho más rápido que las notificaciones.
        ui.removeCallbacks(publish);
        long delay=lastNotice+800-SystemClock.elapsedRealtime();
        if(delay<=0 || stopping)publishNow();
        else ui.postDelayed(publish,delay);
    }

    private void publishNow(){
        if(closed || !foreground)return;
        ui.removeCallbacks(publish);
        lastNotice=SystemClock.elapsedRealtime();
        try{notifications.notify(NOTICE,notification());}
        catch(SecurityException ignored){/* La preparación sigue visible dentro de la app. */}
    }

    private Notification notification(){
        String line=stopping?"Cancelando la preparación…":phase;
        if(!stopping && total>0)line+=" · "+done+"/"+total+" · "+percent+" %";
        String detail=stopping || title.isEmpty()?line:line+"\n"+title;
        Notification.Builder b=new Notification.Builder(this,CHANNEL)
                .setSmallIcon(android.R.drawable.stat_sys_download)
                .setContentTitle(name).setContentText(line).setContentIntent(open)
                .setStyle(new Notification.BigTextStyle().bigText(detail))
                .setCategory(Notification.CATEGORY_PROGRESS).setOnlyAlertOnce(true)
                .setShowWhen(false).setVisibility(Notification.VISIBILITY_PRIVATE)
                .setOngoing(true).setProgress(100,percent,total==0 || stopping);
        if(Build.VERSION.SDK_INT>=31)b.setForegroundServiceBehavior(Notification.FOREGROUND_SERVICE_IMMEDIATE);
        if(!stopping)b.addAction(new Notification.Action.Builder(
                Icon.createWithResource(this,android.R.drawable.ic_menu_close_clear_cancel),
                "Cancelar",cancel).build());
        return b.build();
    }

    private void requestCancel(){
        if(radio==null || cancelSent)return;
        cancelSent=true;
        radio.cancelTripJob(jobId);
    }

    void finishJob(){close(false,true);}

    private void close(boolean interrupted,boolean stop){
        if(closed)return;
        closed=true;
        ui.removeCallbacksAndMessages(null);
        if(stop)stopSelf();
        try{
            if(interrupted)requestCancel();
        }finally{
            if(binding)try{unbindService(this);}catch(IllegalArgumentException ignored){}
            radio=null;
            if(cpu!=null && cpu.isHeld())cpu.release();
            if(cancel!=null)cancel.cancel();
            if(foreground)stopForeground(STOP_FOREGROUND_REMOVE);
        }
    }

    @Override public void onTimeout(int startId,int fgsType){abort.run();}
    @Override public void onDestroy(){
        try{close(true,false);}finally{super.onDestroy();}
    }
}
