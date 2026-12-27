package android.media.session;

import android.os.SystemClock;

public final class PlaybackState {
    public static final int STATE_NONE = 0, STATE_STOPPED = 1, STATE_PAUSED = 2,
        STATE_PLAYING = 3, STATE_BUFFERING = 6, STATE_ERROR = 7, STATE_CONNECTING = 8;
    public static final long ACTION_PAUSE = 2, ACTION_PLAY = 4, ACTION_SKIP_TO_PREVIOUS = 16,
        ACTION_SKIP_TO_NEXT = 32, ACTION_PLAY_PAUSE = 512, PLAYBACK_POSITION_UNKNOWN = -1;

    private final int state;
    private final long id, position, actions, updated = SystemClock.elapsedRealtime();

    public PlaybackState(int state, long id, long position, long actions) {
        this.state = state;
        this.id = id;
        this.position = position;
        this.actions = actions;
    }

    public int getState() { return state; }
    public long getActions() { return actions; }
    public long getActiveQueueItemId() { return id; }
    public long getPosition() { return position; }
    public long getLastPositionUpdateTime() { return updated; }
    public float getPlaybackSpeed() { return state == STATE_PLAYING ? 1f : 0f; }
}
