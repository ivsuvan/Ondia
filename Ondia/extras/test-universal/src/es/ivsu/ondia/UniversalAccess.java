package es.ivsu.ondia;

import android.content.ComponentName;
import android.content.Context;

final class UniversalAccess {
    static boolean granted;
    static Runnable listener;
    static void observe(Runnable value) { listener = value; }
    static ComponentName component(Context context) { return new ComponentName(); }
    static boolean allowed(Context context) { return granted; }

    static void revoke() {
        granted = false;
        if (listener != null) listener.run();
    }
}
