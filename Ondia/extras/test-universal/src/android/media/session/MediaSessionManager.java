package android.media.session;

import android.content.ComponentName;
import android.os.Handler;
import java.util.ArrayList;
import java.util.List;

public final class MediaSessionManager {
    public interface OnActiveSessionsChangedListener {
        void onActiveSessionsChanged(List<MediaController> sessions);
    }

    public final List<MediaController> sessions = new ArrayList<>();
    public int reads;
    public boolean denied;
    public OnActiveSessionsChangedListener listener;
    private Handler handler;

    public List<MediaController> getActiveSessions(ComponentName component) {
        reads++;
        if (denied) throw new SecurityException("Acceso revocado");
        return new ArrayList<>(sessions);
    }

    public void addOnActiveSessionsChangedListener(OnActiveSessionsChangedListener value, ComponentName component, Handler handler) {
        if (listener != null) throw new AssertionError("Suscripción duplicada");
        if (denied) throw new SecurityException("Acceso revocado");
        listener = value;
        this.handler = handler;
    }

    public void removeOnActiveSessionsChangedListener(OnActiveSessionsChangedListener value) {
        if (listener == value) listener = null;
    }

    public void changed() {
        if (listener == null) return;
        OnActiveSessionsChangedListener old = listener;
        List<MediaController> snapshot = new ArrayList<>(sessions);
        handler.post(() -> old.onActiveSessionsChanged(snapshot));
    }
}
