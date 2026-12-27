package es.ivsu.ondia;

import android.app.Activity;
import android.app.NotificationManager;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.os.Build;
import android.provider.Settings;
import android.service.notification.NotificationListenerService;

/**
 * Android concede acceso a MediaSessionManager a los listeners autorizados.
 * No hay callbacks de notificaciones, ni consultas a su contenido. Android
 * enlaza este componente por su cuenta, incluso con el DJ apagado.
 */
public final class UniversalAccess extends NotificationListenerService {
    private static Runnable onChange;
    static void observe(Runnable listener){onChange=listener;}
    private static void changed(){if(onChange!=null)onChange.run();}
    @Override public void onListenerConnected(){changed();}
    @Override public void onListenerDisconnected(){changed();}

    static ComponentName component(Context context){
        return new ComponentName(context,UniversalAccess.class);
    }
    static boolean allowed(Context context){
        ComponentName component=component(context);
        try{
            if(Build.VERSION.SDK_INT>=27)
                return context.getSystemService(NotificationManager.class).isNotificationListenerAccessGranted(component);
            String list=Settings.Secure.getString(context.getContentResolver(),"enabled_notification_listeners");
            if(list!=null)for(String name:list.split(":"))
                if(component.equals(ComponentName.unflattenFromString(name)))return true;
        }catch(RuntimeException ignored){}
        return false;
    }
    static boolean open(Activity activity){
        if(Build.VERSION.SDK_INT>=30)try{
            activity.startActivity(new Intent(Settings.ACTION_NOTIFICATION_LISTENER_DETAIL_SETTINGS)
                .putExtra(Settings.EXTRA_NOTIFICATION_LISTENER_COMPONENT_NAME,component(activity).flattenToString()));
            return true;
        }catch(RuntimeException unsupported){}
        try{
            activity.startActivity(new Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS));
            return true;
        }catch(RuntimeException unsupported){return false;}
    }
}
