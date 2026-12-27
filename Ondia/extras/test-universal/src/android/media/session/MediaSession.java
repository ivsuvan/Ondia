package android.media.session;

import android.media.MediaDescription;

public final class MediaSession {
    public static final class Token {}

    public static final class QueueItem {
        public static final int UNKNOWN_ID = -1;
        private final MediaDescription description;
        private final long id;

        public QueueItem(MediaDescription description, long id) {
            this.description = description;
            this.id = id;
        }

        public long getQueueId() { return id; }
        public MediaDescription getDescription() { return description; }
    }
}
