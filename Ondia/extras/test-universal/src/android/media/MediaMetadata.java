package android.media;

import java.util.HashMap;

public final class MediaMetadata {
    public static final String METADATA_KEY_TITLE = "title",
        METADATA_KEY_DISPLAY_TITLE = "displayTitle", METADATA_KEY_ARTIST = "artist",
        METADATA_KEY_ALBUM_ARTIST = "albumArtist", METADATA_KEY_DISPLAY_SUBTITLE = "subtitle",
        METADATA_KEY_ALBUM = "album", METADATA_KEY_MEDIA_ID = "mediaId",
        METADATA_KEY_DURATION = "duration";

    private final HashMap<String, String> values = new HashMap<>();

    public MediaMetadata put(String key, String value) { values.put(key, value); return this; }
    public String getString(String key) { return values.get(key); }
    public long getLong(String key) { return Long.parseLong(values.getOrDefault(key, "0")); }
}
