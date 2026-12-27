package android.media;

public final class MediaDescription {
    private final String id, title, subtitle;

    public MediaDescription(String id, String title, String subtitle) {
        this.id = id;
        this.title = title;
        this.subtitle = subtitle;
    }

    public String getMediaId() { return id; }
    public CharSequence getTitle() { return title; }
    public CharSequence getSubtitle() { return subtitle; }
}
