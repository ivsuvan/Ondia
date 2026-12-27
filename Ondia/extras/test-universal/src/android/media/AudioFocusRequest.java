package android.media;

import android.os.Handler;
import android.os.Looper;

public final class AudioFocusRequest {
    public int gain;
    AudioManager.OnAudioFocusChangeListener listener;
    Handler handler;

    public static final class Builder {
        private final AudioFocusRequest request = new AudioFocusRequest();
        public Builder(int gain) {
            request.gain=gain;
            if (gain != AudioManager.AUDIOFOCUS_GAIN_TRANSIENT && gain != AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_MAY_DUCK)
                throw new AssertionError("El foco de una intervención debe ser transitorio");
        }
        public Builder setAudioAttributes(AudioAttributes attributes) { return this; }
        public Builder setWillPauseWhenDucked(boolean value) { return this; }
        public Builder setOnAudioFocusChangeListener(AudioManager.OnAudioFocusChangeListener listener) {
            return setOnAudioFocusChangeListener(listener, new Handler(Looper.getMainLooper()));
        }
        public Builder setOnAudioFocusChangeListener(AudioManager.OnAudioFocusChangeListener listener, Handler handler) {
            request.listener = listener;
            request.handler = handler;
            return this;
        }
        public AudioFocusRequest build() { return request; }
    }
}
