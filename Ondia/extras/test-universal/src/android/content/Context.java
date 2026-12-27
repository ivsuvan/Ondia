package android.content;

import android.content.pm.PackageManager;
import android.media.AudioManager;
import android.media.session.MediaSessionManager;

public final class Context {
    public final MediaSessionManager sessions = new MediaSessionManager();
    public final AudioManager audio = new AudioManager();
    public Context getApplicationContext() { return this; }
    public PackageManager getPackageManager() { return new PackageManager(); }
    public String getPackageName() { return "es.ivsu.ondia"; }

    public <T> T getSystemService(Class<T> type) {
        if (type == MediaSessionManager.class) return type.cast(sessions);
        if (type == AudioManager.class) return type.cast(audio);
        throw new AssertionError(type);
    }
}
