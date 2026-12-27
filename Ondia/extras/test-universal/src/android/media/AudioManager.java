package android.media;

public final class AudioManager {
    public static final int AUDIOFOCUS_GAIN_TRANSIENT = 2, AUDIOFOCUS_GAIN_TRANSIENT_MAY_DUCK = 3, AUDIOFOCUS_GAIN = 1,
        AUDIOFOCUS_LOSS = -1, AUDIOFOCUS_LOSS_TRANSIENT = -2, AUDIOFOCUS_LOSS_TRANSIENT_CAN_DUCK = -3,
        AUDIOFOCUS_REQUEST_GRANTED = 1, AUDIOFOCUS_REQUEST_FAILED = 0, MODE_NORMAL = 0, MODE_IN_CALL = 2;
    public interface OnAudioFocusChangeListener { void onAudioFocusChange(int change); }

    public int requests, mode = MODE_NORMAL;
    public boolean busy, deny;
    public AudioFocusRequest focus;
    public int getMode() { return mode; }
    public boolean isMusicActive() { return busy; }

    public int requestAudioFocus(AudioFocusRequest request) {
        requests++;
        if (focus != null) throw new AssertionError("Foco duplicado");
        if (deny) return AUDIOFOCUS_REQUEST_FAILED;
        focus = request;
        return AUDIOFOCUS_REQUEST_GRANTED;
    }

    public int abandonAudioFocusRequest(AudioFocusRequest request) {
        if (focus == request) focus = null;
        return AUDIOFOCUS_REQUEST_GRANTED;
    }

    public void loseFocus() {
        AudioFocusRequest old = focus;
        old.handler.post(() -> old.listener.onAudioFocusChange(AUDIOFOCUS_LOSS_TRANSIENT));
    }
}
