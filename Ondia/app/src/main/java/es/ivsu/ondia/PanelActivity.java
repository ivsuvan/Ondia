package es.ivsu.ondia;

import android.app.*;
import android.content.*;
import android.os.*;
import android.view.*;
import android.widget.*;

/** Superficie independiente. Al cerrarla se vuelve directamente a la aplicación anterior. */
public final class PanelActivity extends Activity implements ServiceConnection {
    private RadioService service;
    private NowCard card;
    private boolean bound,visible;
    static Intent intent(Context c){
        return new Intent(c,PanelActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK|Intent.FLAG_ACTIVITY_EXCLUDE_FROM_RECENTS|Intent.FLAG_ACTIVITY_NO_ANIMATION);
    }
    static PendingIntent button(Context c){
        return PendingIntent.getActivity(c,76,intent(c),PendingIntent.FLAG_IMMUTABLE|PendingIntent.FLAG_UPDATE_CURRENT);
    }
    private int dp(int v){return Math.round(v*getResources().getDisplayMetrics().density);}
    @Override public void onCreate(Bundle b){
        super.onCreate(b);
        FrameLayout surface=new FrameLayout(this);
        surface.setOnClickListener(v->finish());
        if(Build.VERSION.SDK_INT>=30){
            getWindow().setDecorFitsSystemWindows(false);
            surface.setOnApplyWindowInsetsListener((v,i)->{
                android.graphics.Insets in=i.getInsets(WindowInsets.Type.systemBars()|WindowInsets.Type.displayCutout());
                v.setPadding(in.left,in.top,in.right,in.bottom);return WindowInsets.CONSUMED;
            });
        }
        card=new NowCard(this,(cmd,ms)->{
            switch(cmd){
                case "collapse":finish();break;
                case "open":
                    startActivity(new Intent(this,MainActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK|Intent.FLAG_ACTIVITY_CLEAR_TOP|Intent.FLAG_ACTIVITY_SINGLE_TOP));
                    finish();break;
                case "output":AudioOutput.show(this);break;
                default:if(service!=null)service.control(cmd,ms);
            }
        });
        FrameLayout.LayoutParams lp=new FrameLayout.LayoutParams(-1,-2,Gravity.TOP|Gravity.CENTER_HORIZONTAL);
        lp.setMargins(dp(8),dp(6),dp(8),dp(8));
        surface.addView(card,lp);
        surface.addOnLayoutChangeListener((v,l,t,r,d,ol,ot,or,od)->{
            int available=r-l-v.getPaddingLeft()-v.getPaddingRight()-dp(16);
            int width=Math.min(dp(466),available);
            if(width>0 && width!=lp.width){lp.width=width;card.post(()->card.setLayoutParams(lp));}
        });
        setContentView(surface);
        bound=bindService(new Intent(this,RadioService.class),this,BIND_AUTO_CREATE);
        if(!bound)finish();
        card.reveal();
    }
    void display(NowCard.Frame frame){if(visible && frame!=null)card.show(frame);}
    @Override protected void onNewIntent(Intent i){
        super.onNewIntent(i);setIntent(i);
        if(visible && service!=null)service.panel(this,true);
    }
    @Override public void onServiceConnected(ComponentName name,IBinder binder){
        service=((RadioService.Local)binder).service();
        if(visible)service.panel(this,true);
    }
    @Override public void onServiceDisconnected(ComponentName name){service=null;finish();}
    @Override public void onStart(){super.onStart();visible=true;if(service!=null)service.panel(this,true);}
    @Override public void onStop(){
        visible=false;if(service!=null)service.panel(this,false);
        super.onStop();if(!isChangingConfigurations())finish();
    }
    @Override public void onDestroy(){
        if(service!=null)service.panel(this,false);
        service=null;if(bound)unbindService(this);super.onDestroy();
    }
}

