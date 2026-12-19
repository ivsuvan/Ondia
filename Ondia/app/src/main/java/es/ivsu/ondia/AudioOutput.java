package es.ivsu.ondia;

import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.media.AudioManager;
import android.media.MediaRouter2;
import android.os.Build;
import android.provider.Settings;
import android.widget.Toast;

/** Controles locales compartidos por el panel de reproducción y la aplicación. */
final class AudioOutput {
    private AudioOutput() {}

    static void show(Activity host) {
        if (Build.VERSION.SDK_INT >= 34) {
            try {
                if (Api34.select(host)) return;
            } catch (RuntimeException | LinkageError unavailable) {
                // Hay fabricantes que no ofrecen el selector fuera de System UI.
            }
        }
        if (Build.VERSION.SDK_INT >= 29 && open(host, Settings.Panel.ACTION_VOLUME)) return;
        try {
            host.getSystemService(AudioManager.class).adjustStreamVolume(
                    AudioManager.STREAM_MUSIC, AudioManager.ADJUST_SAME, AudioManager.FLAG_SHOW_UI);
        } catch (RuntimeException unavailable) {
            if (!open(host, Settings.ACTION_SOUND_SETTINGS))
                Toast.makeText(host, "Abre los ajustes de sonido de Android.", Toast.LENGTH_SHORT).show();
        }
    }

    static void bluetooth(Activity host) {
        if (!open(host, Settings.ACTION_BLUETOOTH_SETTINGS))
            Toast.makeText(host, "Abre los ajustes de Bluetooth de Android.", Toast.LENGTH_SHORT).show();
    }

    private static boolean open(Activity host, String action) {
        try {
            host.startActivity(new Intent(action));
            return true;
        } catch (RuntimeException unavailable) {
            return false;
        }
    }

    @android.annotation.TargetApi(34)
    private static final class Api34 {
        static boolean select(Context context) {
            return MediaRouter2.getInstance(context).showSystemOutputSwitcher();
        }
    }
}
