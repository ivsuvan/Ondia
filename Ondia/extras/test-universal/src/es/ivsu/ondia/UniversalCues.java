package es.ivsu.ondia;

import android.content.Context;
import android.os.Handler;
import android.os.Looper;
import java.util.Map;
import java.util.function.Consumer;
import org.json.JSONObject;

// Reloj de Android simulado. Las letras reales se prueban en test-universal-cues.
final class UniversalCues {
    static final class Marks {
        static final Marks NONE=new Marks(-1,-1,-1);
        final long firstMs,lastMs,durationMs;
        Marks(long first,long last,long duration){firstMs=first;lastMs=last;durationMs=duration;}
        boolean matches(long duration){return durationMs>0 && duration>0 && Math.abs(durationMs-duration)<=1800;}
    }
    static Marks from=Marks.NONE,to=Marks.NONE;
    static int queries;
    final Handler ui=new Handler(Looper.getMainLooper());
    UniversalCues(Context context){from=to=Marks.NONE;queries=0;}
    void library(Map<String,JSONObject> songs){}
    void clear(){ui.removeCallbacksAndMessages(null);}
    void release(){clear();}
    void request(UniversalTrack track,boolean online,Consumer<Marks> result){
        if(online)queries++;
        ui.post(()->result.accept("Tema 1".equals(track.title)?from:to));
    }
}
