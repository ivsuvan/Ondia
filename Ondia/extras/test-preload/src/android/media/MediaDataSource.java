package android.media;
public abstract class MediaDataSource {
 public abstract long getSize();
 public abstract int readAt(long pos,byte[] buf,int off,int n);
 public abstract void close();
}
