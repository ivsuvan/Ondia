package android.media.session;

import android.media.MediaDescription;
import android.media.MediaMetadata;
import android.media.session.MediaSession.QueueItem;
import android.os.Handler;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;
import static android.media.MediaMetadata.*;
import static android.media.session.PlaybackState.*;

/** Una orden de transporte no es una confirmación. La prueba decide cuándo y
 * en qué orden llegan los eventos del reproductor, incluso tras desvincularse. */
public final class MediaController {
    public static class Callback {
        public void onPlaybackStateChanged(PlaybackState value) {}
        public void onMetadataChanged(MediaMetadata value) {}
        public void onQueueChanged(List<QueueItem> value) {}
        public void onAudioInfoChanged(PlaybackInfo value) {}
        public void onSessionDestroyed() {}
    }

    public static final class PlaybackInfo {
        public static final int PLAYBACK_TYPE_LOCAL = 1, PLAYBACK_TYPE_REMOTE = 2;
        public int type = PLAYBACK_TYPE_LOCAL;
        public int getPlaybackType() { return type; }
    }

    public final class TransportControls {
        public void pause() { pauses++; }
        public void play() { plays++; }
        public void skipToNext() { next++; }
        public void skipToPrevious() { previous++; }
    }

    private final String pkg;
    private final MediaSession.Token token = new MediaSession.Token();
    private final PlaybackInfo info = new PlaybackInfo();
    private PlaybackState state;
    private MediaMetadata metadata;
    private List<QueueItem> queue;
    private Handler handler;
    public Callback callback;
    public long duration = 240000;
    public int reads, pauses, plays, next, previous;
    public long actions = ACTION_PAUSE | ACTION_PLAY;

    public MediaController(String pkg) { this.pkg = pkg; }
    public String getPackageName() { return pkg; }
    public PlaybackInfo getPlaybackInfo() { reads++; return info; }
    public PlaybackState getPlaybackState() { reads++; return state; }
    public MediaMetadata getMetadata() { reads++; return metadata; }
    public List<QueueItem> getQueue() { reads++; return queue; }
    public MediaSession.Token getSessionToken() { return token; }
    public TransportControls getTransportControls() { return new TransportControls(); }

    public void registerCallback(Callback value, Handler handler) {
        if (callback != null) throw new AssertionError("Suscripción duplicada a " + pkg);
        callback = value;
        this.handler = handler;
    }
    public void unregisterCallback(Callback value) {
        if (callback == value) callback = null;
    }
    private void emit(Consumer<Callback> event) {
        Callback old = callback;
        if (old != null) handler.post(() -> event.accept(old));
    }

    private static MediaDescription description(int index) {
        return new MediaDescription("id"+index, "Tema "+index, "Grupo "+index);
    }

    public void queue(int... indices) {
        List<QueueItem> items = new ArrayList<>();
        for (int id : indices) items.add(new QueueItem(description(id), id));
        queue = items;
        emit(c -> c.onQueueChanged(items));
    }

    public void track(int index) {
        MediaDescription song = description(index);
        MediaMetadata value = new MediaMetadata()
            .put(METADATA_KEY_TITLE, song.getTitle().toString())
            .put(METADATA_KEY_ARTIST, song.getSubtitle().toString())
            .put(METADATA_KEY_MEDIA_ID, song.getMediaId())
            .put(METADATA_KEY_DURATION, Long.toString(duration));
        metadata = value;
        emit(c -> c.onMetadataChanged(value));
    }

    public void state(int mode, long index, long position) {
        PlaybackState value = new PlaybackState(mode, index, position, actions);
        state = value;
        emit(c -> c.onPlaybackStateChanged(value));
    }

    public void remote() {
        info.type = PlaybackInfo.PLAYBACK_TYPE_REMOTE;
        emit(c -> c.onAudioInfoChanged(info));
    }

    public void destroy() { emit(Callback::onSessionDestroyed); }
}
