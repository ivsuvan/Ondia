package es.ivsu.ondia;

import android.content.Context;
import android.content.res.AssetFileDescriptor;
import android.media.MediaDataSource;
import android.media.MediaExtractor;
import android.net.Uri;
import java.io.IOException;
import org.json.JSONObject;

/** La lectura auxiliar de una canción remota solo recibe una copia privada o
 * una referencia de caché. No utiliza la fuente abierta por MediaPlayer. */
final class LocalPcm {
    private LocalPcm(){}
    static MediaDataSource open(MediaExtractor extractor,Context app,JSONObject song,MediaDataSource stream,
                                StreamCache cache,SubsonicClient server,String address,String token)throws Exception{
        String src=song.optString("src"),id=song.getString("id");
        if("demo".equals(src)||"local".equals(src)){
            boolean demo="demo".equals(src);
            Uri uri=Uri.parse(song.optString("uri"));
            if(demo?!id.matches("d[123]"):!"content".equals(uri.getScheme()) &&
                    !("file".equals(uri.getScheme())&&song.has("tripAudio")))throw new IOException();
            try(AssetFileDescriptor fd=demo?app.getAssets().openFd("demo/"+id.substring(1)+".mp3"):
                    app.getContentResolver().openAssetFileDescriptor(uri,"r")){
                if(fd==null)throw new IOException();
                if(fd.getDeclaredLength()>=0)extractor.setDataSource(fd.getFileDescriptor(),fd.getStartOffset(),fd.getDeclaredLength());
                else if(fd.getStartOffset()==0)extractor.setDataSource(fd.getFileDescriptor());
                else throw new IOException();
            }
            return null;
        }
        MediaDataSource source=cache.cached(song,server,address,token);
        if(source==null && stream instanceof VinylTap)source=((VinylTap)stream).snapshot();
        if(source==null)throw new IOException();
        try{extractor.setDataSource(source);return source;}
        catch(Exception|LinkageError failure){
            try{source.close();}catch(Exception ignored){}
            throw failure;
        }
    }
}
