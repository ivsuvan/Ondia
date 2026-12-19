package es.ivsu.ondia;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.graphics.Bitmap;
import android.graphics.drawable.Icon;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.service.notification.StatusBarNotification;

import java.util.Locale;
import org.json.JSONException;
import org.json.JSONObject;

/**
 * El seguimiento opcional usa el aviso del servicio en los equipos que
 * necesitan una tarjeta única. Solo la vía de compatibilidad publica el 52.
 * Todas las llamadas se hacen en el hilo principal del servicio.
 */
final class LivePlay {
    static final String CHANNEL="ondia.progress";
    private static final int ID=52;
    private static final long AUDIT_MS=4500L, CONFIRM_MS=1450L;
    private final Context app;
    private final NotificationManager manager;
    private final SharedPreferences prefs;
    private final Handler ui=new Handler(Looper.getMainLooper());
    private final Cadence cadence=new Cadence();
    private final boolean supported,unified;
    private String mode;
    private boolean primaryLive,primaryPlaying,primaryActive,primaryRejected,primaryPosted,refreshCard;
    private long primarySince,primaryCheck;
    private final Cadence primaryCadence=new Cadence();
    private static final String MODE="playerStyle16";
    private boolean permission,notifications,promotion,channel;
    private boolean posted,active,closed;
    private String refusal;
    private long checkedAt,attemptAt,inspectedAt;
    private Bitmap cover,thumbnail;

    private int accent=CoverColors.DEFAULT_BAR;
    private PlayerLook look=PlayerLook.CLASSIC;
    private int selectedTint;

    // El fabricante compone la píldora con el icono y la cuenta atrás del aviso.
    // No hay una vista flotante ni un segundo reproductor al cambiar de diseño.
    int symbol(){return look.icon;}
    int tint(){return selectedTint==0?accent:selectedTint;}
    boolean appearance(JSONObject options,int uiMode){
        PlayerLook next=PlayerLook.find(options.optString("skinId"));
        int color=next==PlayerLook.CLASSIC?0:
                next.accent(PlayerLook.light(options,uiMode),options.optString("accent"));
        if(look==next && selectedTint==color)return false;
        look=next;selectedTint=color;
        cadence.reset();
        if(standalone())refreshCard=true;
        return true;
    }

    // En OriginOS no podemos dar por hecho que la sesión multimedia sea visible.
    static boolean systemPlayer(String manufacturer,String brand){
        return vivoFamily(manufacturer)||vivoFamily(brand);
    }

    private static boolean vivoFamily(String name){
        if(name==null)return false;
        String s=name.trim().toLowerCase(Locale.ROOT);
        return s.equals("vivo")||s.startsWith("vivo ")||s.equals("iqoo")||s.startsWith("iqoo ");
    }

    boolean unified(){return unified;}
    boolean origin(){return unified && "system".equals(mode);}
    boolean panelEnabled(boolean general){return origin()?prefs.getBoolean("originPanel",false):general;}
    void setOriginPanel(boolean on){if(origin())prefs.edit().putBoolean("originPanel",on).apply();}
    String mode(){return mode;}
    boolean legacy(){return unified && "legacy".equals(mode);}
    boolean standalone(){return unified && ("live".equals(mode)||"card".equals(mode));}
    static String resolveMode(String value,boolean supported){
        if("system".equals(value)||"card".equals(value))return value;
        if(supported&&"legacy".equals(value))return value;
        return supported?"live":"card";
    }
    void mode(String value){
        if(closed||!unified)return;
        remove();endPlayer();
        mode=resolveMode(value,supported);
        prefs.edit().putString(MODE,mode).apply();
        retry();
    }

    // Conservar la elección si ya se permitían avisos y el móvil admite Live Updates.
    static boolean migrate(JSONObject options,int sdk,boolean permission){
        if(!options.has("floating"))return false;
        boolean optedIn=options.optBoolean("floating",false);
        options.remove("floating");
        if(optedIn && sdk>=36 && permission)try{options.put("chip",true);}catch(JSONException ignored){}
        return true;
    }

    LivePlay(Context ctx){
        app=ctx.getApplicationContext();
        manager=app.getSystemService(NotificationManager.class);
        unified=systemPlayer(Build.MANUFACTURER,Build.BRAND);
        supported=Build.VERSION.SDK_INT>=36 && manager!=null;
        prefs=app.getSharedPreferences("ondia.progress",Context.MODE_PRIVATE);
        mode=unified?resolveMode(prefs.getString(MODE,""),supported):"";
        refusal=unified?"":prefs.getString("blocked","");
        if(manager!=null && (unified||supported)){
            // Limpiar solo el aviso de progreso, también al actualizar desde
            // versiones que lo publicaban en vivo. Preservar el audio y los viajes.
            try{manager.cancel(ID);}catch(RuntimeException ignored){}
        }
    }

    boolean blocked(){return !refusal.isEmpty();}

    /** Exclusivamente tras pulsar el usuario «activar» o «reintentar». */
    void retry(){
        if(closed)return;
        refusal="";
        primaryRejected=false;
        prefs.edit().remove("blocked").apply();
        checkedAt=0L;
    }

    private boolean checkAccess(boolean create){
        checkedAt=SystemClock.elapsedRealtime();
        permission=false;notifications=false;promotion=false;channel=false;
        try{
            permission=Build.VERSION.SDK_INT<33 || app.checkSelfPermission("android.permission.POST_NOTIFICATIONS")
                ==PackageManager.PERMISSION_GRANTED;
            notifications=manager!=null && manager.areNotificationsEnabled();
            if(manager==null || !supported&&!unified)return false;
            boolean simple=unified&&("card".equals(mode)||"system".equals(mode));
            if(supported&&!simple)promotion=Api36.allowed(manager);
            NotificationChannel c=manager.getNotificationChannel(simple?RadioService.CHANNEL:CHANNEL);
            if(c==null && !simple && create && permission && notifications && (promotion||standalone())){
                c=new NotificationChannel(CHANNEL,"Progreso en directo",NotificationManager.IMPORTANCE_LOW);
                c.setDescription("Seguimiento del tema y de las tandas en la barra de estado.");
                c.setSound(null,null);c.enableVibration(false);c.enableLights(false);c.setShowBadge(false);
                manager.createNotificationChannel(c);
                c=manager.getNotificationChannel(CHANNEL);
            }
            channel=c==null?simple||!create:c.getImportance()>NotificationManager.IMPORTANCE_MIN;
        }catch(RuntimeException|LinkageError unavailable){
            return false;
        }
        return permission && notifications && promotion && channel;
    }

    JSONObject state(){return state(false);}

    // Evitar consultas al sistema en cada actualización del deslizador de la canción.
    JSONObject state(boolean refresh){
        if(refresh || checkedAt==0L || SystemClock.elapsedRealtime()-checkedAt>=AUDIT_MS){
            if(!checkAccess(false) && posted)remove();
        }
        JSONObject info=new JSONObject();
        String reason=reason(supported,permission,notifications,promotion,channel,refusal,posted,active);
        if(unified&&!legacy()){
            auditPrimary();
            reason="system".equals(mode)?"system":!permission?"permission":!notifications?"notifications":
                    !channel?"channel":"card".equals(mode)?"card":!promotion?"promotion":
                    !primaryPosted?"idle":!primaryPlaying?"paused":primaryRejected?"rejected":
                    primaryActive?"active":"pending";
        }
        try{
            info.put("supported",supported).put("unified",unified).put("mode",mode).put("originPanel",origin() && panelEnabled(false))
                    .put("permission",permission).put("notifications",notifications)
                    .put("promotion",promotion).put("channel",channel).put("active","active".equals(reason))
                    .put("blocked",blocked()).put("reason",reason);
        }catch(JSONException ignored){}
        return info;
    }

    static String reason(boolean supported,boolean permission,boolean notifications,boolean promotion,
                         boolean channel,String refusal,boolean posted,boolean active){
        return !supported?"unsupported":!permission?"permission":!notifications?"notifications":
                !promotion?"promotion":!channel?"channel":!refusal.isEmpty()?refusal:
                active?"active":posted?"pending":"idle";
    }

    private void suppress(String reason){
        refusal=reason;
        prefs.edit().putString("blocked",reason).apply();
        remove();
    }

    private void remove(){
        ui.removeCallbacks(confirm);
        if(posted)try{manager.cancel(ID);}catch(RuntimeException ignored){}
        posted=false;active=false;
        cadence.reset();
        cover=null;thumbnail=null;accent=CoverColors.DEFAULT_BAR;
    }

    void close(){
        closed=true;
        remove();endPlayer();
    }

    private final Runnable confirm=()->{if(!closed && posted)inspect(SystemClock.elapsedRealtime());};

    /** Un permiso concedido no garantiza la promoción. Comprobar la copia que aceptó
     * el sistema, sin volver a publicar si se descartó o dejó de estar promocionada. */
    private boolean inspect(long now){
        inspectedAt=now;
        if(!posted || !supported)return false;
        try{
            int result=Api36.status(manager,ID);
            if(result>0){active=true;return true;}
            if(!active && now-attemptAt<CONFIRM_MS){
                ui.removeCallbacks(confirm);
                ui.postDelayed(confirm,CONFIRM_MS-(now-attemptAt));
                return false;
            }
            suppress(lost(active,result));
        }catch(RuntimeException|LinkageError unavailable){
            suppress("rejected");
        }
        return false;
    }

    static String lost(boolean active,int status){
        return !active?"rejected":status<0?"dismissed":"demoted";
    }

    // El servicio es el único propietario de 51. Nunca lo cancelamos desde aquí.
    void endPlayer(){
        primaryPlaying=primaryPosted=primaryLive=primaryActive=primaryRejected=refreshCard=false;
        primaryCadence.reset();
        if(standalone()){cover=null;thumbnail=null;accent=CoverColors.DEFAULT_BAR;}
    }

    void playerFailed(){
        primaryLive=primaryActive=false;
        primaryRejected=true;
    }

    private void auditPrimary(){
        if(!primaryLive)return;
        long now=SystemClock.elapsedRealtime();
        if(now-primarySince<CONFIRM_MS || (primaryCheck!=0 && now-primaryCheck<AUDIT_MS))return;
        primaryCheck=now;
        try{
            if(Api36.status(manager,RadioService.PLAYBACK_ID)>0){primaryActive=true;return;}
        }catch(RuntimeException|LinkageError unavailable){/* Continuar con controles normales. */}
        playerFailed();
        refreshCard=true;
    }

    boolean due(boolean holding,boolean loading,JSONObject track,JSONObject block,int position,
                int duration,float speed,Bitmap art){
        if(!standalone()||closed||track==null)return false;
        auditPrimary();
        return refreshCard||primaryCadence.due(new Frame(holding,loading,track,block,position,duration,speed),
                SystemClock.elapsedRealtime(),art!=cover);
    }

    private PendingIntent button(String name){
        Intent intent=new Intent(app,RadioService.class).setAction(name);
        return PendingIntent.getService(app,RadioService.PLAYBACK_ID,intent,
                PendingIntent.FLAG_IMMUTABLE|PendingIntent.FLAG_UPDATE_CURRENT);
    }

    // Construir primero el aviso completo. Si Android impide los avisos ordinarios,
    // dejar que el servicio utilice su notificación multimedia con MediaSession.
    Notification player(boolean playing,boolean holding,boolean loading,JSONObject track,JSONObject block,
                        int position,int duration,float speed,Bitmap art,PendingIntent open){
        if(!standalone()||closed||track==null)return null;
        long now=SystemClock.elapsedRealtime();
        Frame f=new Frame(playing&&holding,playing&&loading,track,block,position,duration,speed);
        primaryPosted=true;primaryPlaying=playing;refreshCard=false;
        primaryCadence.record(f,now);
        boolean eligible=checkAccess(true);
        if(cover!=art){
            cover=art;
            thumbnail=art==null||art.isRecycled()?null:Bitmap.createScaledBitmap(art,160,160,true);
            accent=thumbnail==null?CoverColors.DEFAULT_BAR:CoverColors.from(thumbnail).bar;
        }
        if(playing && "live".equals(mode) && eligible && !primaryRejected){
            try{
                Notification n=Api36.build(app,f,thumbnail,look,tint(),open,true);
                if(n!=null){
                    if(!primaryLive){primarySince=now;primaryCheck=0L;}
                    primaryLive=true;
                    return n;
                }
            }catch(RuntimeException|LinkageError unavailable){/* Usar la tarjeta básica. */}
            playerFailed();
        }
        primaryLive=primaryActive=false;
        if(!permission||!notifications || ("card".equals(mode)&&!channel))return null;
        if(!channel){
            NotificationChannel playback=manager.getNotificationChannel(RadioService.CHANNEL);
            if(playback==null || playback.getImportance()<=NotificationManager.IMPORTANCE_MIN)return null;
        }
        String id="live".equals(mode)&&channel?CHANNEL:RadioService.CHANNEL;
        Notification.Builder b=new Notification.Builder(app,id)
                .setSmallIcon(symbol()).setColor(tint())
                .setContentTitle(f.title).setContentText(playing?f.text:"En pausa · "+f.text)
                .setOnlyAlertOnce(true).setOngoing(playing).setShowWhen(false)
                .setVisibility(Notification.VISIBILITY_PRIVATE).setContentIntent(open)
                .setCategory(Notification.CATEGORY_PROGRESS)
                .addAction(R.drawable.panel_prev,"Anterior",button("prev"))
                .addAction(playing?R.drawable.panel_pause:R.drawable.panel_play,
                        playing?"Pausa":"Reproducir",button(playing?"pause":"play"))
                .addAction(R.drawable.panel_next,"Siguiente",button("next"));
        if(f.timed||playing)b.setProgress(1000,f.progress,!f.timed);
        if(!f.caption().isEmpty())b.setSubText(f.caption());
        if(thumbnail!=null)b.setLargeIcon(thumbnail);
        if(Build.VERSION.SDK_INT>=31)b.setForegroundServiceBehavior(Notification.FOREGROUND_SERVICE_IMMEDIATE);
        if(!playing)b.setDeleteIntent(button("close"));
        return b.build();
    }

    void sync(boolean enabled,boolean playing,boolean holding,boolean loading,JSONObject track,
              JSONObject block,int position,int duration,float speed,Bitmap art){
        if(!supported || closed || (unified&&!legacy()))return;
        if(!enabled || !playing || track==null || blocked()){
            if(posted)remove();else cadence.reset();
            return;
        }
        long now=SystemClock.elapsedRealtime();
        if(posted && !active){
            if(now-attemptAt<CONFIRM_MS || !inspect(now))return;
        }
        if(!posted && checkedAt!=0L && now-checkedAt<AUDIT_MS &&
                (!permission || !notifications || !promotion || !channel))return;
        Frame f=new Frame(holding,loading,track,block,position,duration,speed);
        boolean due=cadence.due(f,now,cover!=art);
        if(!due && (!posted || now-inspectedAt<AUDIT_MS))return;
        if(!checkAccess(true)){
            if(posted)remove();
            return;
        }
        if(posted && !inspect(now))return;
        if(!due)return;
        try{
            if(cover!=art){
                cover=art;
                thumbnail=art==null || art.isRecycled()?null:Bitmap.createScaledBitmap(art,160,160,true);
                accent=thumbnail==null?CoverColors.DEFAULT_BAR:CoverColors.from(thumbnail).bar;
            }
            Notification n=Api36.build(app,f,thumbnail,look,tint(),PanelActivity.button(app),false);
            if(n==null){suppress("rejected");return;}
            boolean first=!posted;
            posted=true;
            manager.notify(ID,n);
            cadence.record(f,now);
            if(first){
                attemptAt=now;
                ui.postDelayed(confirm,550);
            }
        }catch(RuntimeException|LinkageError unavailable){
            suppress("rejected");
        }
    }

    // Los datos, tiempos y decisiones se pueden probar sin Android ni permisos.
    static final class Frame {
        final String id,title,text,detail,chip;
        final boolean timed;
        final int progress,position,duration;
        final float speed;
        final long remaining;
        final int phase;
        Frame(boolean holding,boolean loading,JSONObject track,JSONObject block,int position,int duration,float speed){
            this.duration=Math.max(0,duration);
            this.position=Math.max(0,Math.min(position,this.duration));
            this.speed=speed>0f && Float.isFinite(speed)?Math.min(4f,Math.max(.25f,speed)):1f;
            phase=holding?1:loading?2:0;
            timed=phase==0 && this.duration>0;
            progress=timed?(int)(1000L*this.position/this.duration):0;
            remaining=timed?Math.round((this.duration-this.position)/(double)this.speed):0L;
            id=track.optString("id","");
            String song=clean(track.optString("title","")), artist=clean(track.optString("artist",""));
            if(song.isEmpty())song="Ondia";
            String group=block==null?"":clean(block.optString("label",""));
            int number=block==null?0:block.optInt("number"),count=block==null?0:block.optInt("count");
            String order=number>0 && number<=count && count<=99?number+"/"+count:"";
            title=holding?"DJ al micrófono":song;
            text=holding?song+(artist.isEmpty()?"":" · "+artist):loading?"Preparando el tema…":
                    artist.isEmpty()?"Reproduciendo":artist;
            String badge=group.isEmpty()?"":group+(order.isEmpty()?"":" · "+order);
            if(this.speed!=1f && timed){
                String rate=String.format(Locale.ROOT,"%.2f",this.speed).replaceAll("0+$","").replaceAll("\\.$","").replace('.',',');
                badge+=(badge.isEmpty()?"":" · ")+rate+"×";
            }
            detail=badge;
            // Durante la canción Android lleva la cuenta atrás sin despertar al servicio cada segundo.
            chip=holding?"DJ":loading?"…":timed?"":order.isEmpty()?"Aire":order;
        }

        String caption(){
            if(!timed)return detail;
            return NowCard.time(duration)+(detail.isEmpty()?"":" · "+detail);
        }

        private static String clean(String value){
            String s=value.replaceAll("[\\p{Cntrl}\\p{Z}\\s]+"," ").trim();
            if(s.equalsIgnoreCase("<unknown>") || s.equalsIgnoreCase("null") || s.equalsIgnoreCase("artista desconocido"))return "";
            if(s.length()<=100)return s;
            return s.substring(0,Character.isHighSurrogate(s.charAt(99))?99:100)+"…";
        }
    }

    static final class Cadence {
        private Frame last;
        private long at,loadingAt=-1L;
        void reset(){last=null;at=0L;loadingAt=-1L;}
        void record(Frame f,long now){last=f;at=now;}
        boolean due(Frame f,long now){return due(f,now,false);}
        boolean due(Frame f,long now,boolean newArt){
            if(f.phase==2){
                if(loadingAt<0)loadingAt=now;
                if(now-loadingAt<1250L)return false;
            }else loadingAt=-1L;
            if(last==null)return true;
            long elapsed=now-at;
            // Amortiguar saltos rápidos y eventos simultáneos de portada, cola y sesión.
            if(elapsed<900L)return false;
            if(newArt || f.phase!=last.phase || f.speed!=last.speed || f.duration!=last.duration ||
                    !f.id.equals(last.id) || !f.title.equals(last.title) || !f.text.equals(last.text) ||
                    !f.detail.equals(last.detail))return true;
            if(!f.timed)return elapsed>=30000L;
            long expected=Math.min(f.duration,last.position+Math.round(elapsed*(double)f.speed));
            // Sin avance, no inundar al sistema si la red deja de servir el tema.
            if(f.position!=last.position && Math.abs(f.position-expected)>2100L)return true;
            return elapsed>=Math.max(8000L,Math.min(18000L,Math.round((f.duration/20.0)/f.speed)));
        }
    }

    /** Todo acceso a miembros exclusivos de Android 16 se aísla de Android 8 a 15. */
    @android.annotation.TargetApi(36)
    private static final class Api36 {
        // Notification.EXTRA_REQUEST_PROMOTED_ONGOING publicado en 36.1. La clave
        // literal documentada también funciona al compilar contra el SDK 36.0.
        private static final String REQUEST="android.requestPromotedOngoing";


        static boolean allowed(NotificationManager nm){return nm.canPostPromotedNotifications();}
        static int status(NotificationManager nm,int id){
            for(StatusBarNotification item:nm.getActiveNotifications()){
                if(item.getId()==id && item.getTag()==null){
                    return (item.getNotification().flags & Notification.FLAG_PROMOTED_ONGOING)!=0?1:0;
                }
            }
            return -1;
        }

        static PendingIntent action(Context app,String name){
            Intent intent=new Intent(app,RadioService.class).setAction(name);
            return PendingIntent.getService(app,ID,intent,PendingIntent.FLAG_IMMUTABLE|PendingIntent.FLAG_UPDATE_CURRENT);
        }

        static Notification.Action control(Context app,String name,String text,int icon){
            Notification.Action.Builder b=new Notification.Action.Builder(Icon.createWithResource(app,icon),text,action(app,name));
            if(Build.VERSION.SDK_INT>=37){
                // Sugerencias públicas de Android 17. Con el SDK 36 de compilación
                // conservamos los títulos accesibles en versiones sin estas opciones.
                try{
                    Notification.Action.Builder.class.getMethod("setStyleHint",int.class)
                            .invoke(b,3); // STYLE_ICON_ONLY
                    Notification.Action.Builder.class.getMethod("setEmphasisHint",int.class)
                            .invoke(b,"pause".equals(name)?1:2); // PRIMARY / SECONDARY
                }catch(ReflectiveOperationException|RuntimeException|LinkageError ignored){}
            }
            return b.build();
        }

        static Notification build(Context app,Frame f,Bitmap art,PlayerLook look,int accent,PendingIntent open,boolean primary){
            Bundle request=new Bundle();
            request.putBoolean(REQUEST,true);
            Notification.ProgressStyle style=new Notification.ProgressStyle();
            if(f.timed){
                style.addProgressSegment(new Notification.ProgressStyle.Segment(1000).setColor(accent))
                        .setStyledByProgress(true).setProgress(f.progress);
                style.setProgressTrackerIcon(Icon.createWithResource(app,look.tracker));
            }else style.setProgressIndeterminate(true);
            Notification.Builder b=new Notification.Builder(app,CHANNEL).addExtras(request)
                    .setSmallIcon(look.icon).setColor(accent)
                    .setContentTitle(f.title).setContentText(f.text)
                    .setOnlyAlertOnce(true).setOngoing(true).setLocalOnly(true)
                    .setVisibility(Notification.VISIBILITY_PRIVATE)
                    .setCategory(Notification.CATEGORY_PROGRESS).setStyle(style)
                    .setContentIntent(open)
                    .addAction(control(app,"prev","Anterior",R.drawable.panel_prev))
                    .addAction(control(app,"pause","Pausa",R.drawable.panel_pause))
                    .addAction(control(app,"next","Siguiente",R.drawable.panel_next));
            if(primary)b.setForegroundServiceBehavior(Notification.FOREGROUND_SERVICE_IMMEDIATE);
            else b.setDeleteIntent(action(app,"unpin")).setTimeoutAfter(65000L);
            if(art!=null)b.setLargeIcon(art);
            String caption=f.caption();
            if(!caption.isEmpty())b.setSubText(caption);
            if(f.timed){
                b.setShowWhen(true).setWhen(System.currentTimeMillis()+f.remaining)
                        .setUsesChronometer(true).setChronometerCountDown(true);
            }else b.setShowWhen(false).setShortCriticalText(f.chip);
            Notification n=b.build();
            return n.hasPromotableCharacteristics()?n:null;
        }
    }
}

