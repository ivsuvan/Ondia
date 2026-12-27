package es.ivsu.ondia;

import android.media.MediaDescription;
import android.media.MediaMetadata;
import android.media.session.MediaSession.QueueItem;

import org.json.JSONException;
import org.json.JSONObject;

import java.text.Normalizer;
import java.util.List;
import java.util.Locale;
import java.util.regex.Pattern;

/** Instantánea mínima de una canción. No retiene la sesión, la carátula,
 * la descripción libre, el Bundle ni la cola del otro reproductor. */
final class UniversalTrack {
    final String title,artist,album;
    final long duration;
    // Solo para contrastar dos avisos de la misma sesión, nunca para el guion.
    private final String mediaId;
    private static final Pattern SPACE=Pattern.compile("[\\p{Z}\\p{Cc}\\p{Cf}\\p{Cs}]+");
    private static final Pattern UNKNOWN=Pattern.compile(
            "(?iu)(?:<unknown>|unknown(?: artist| album| title)?|null|undefined|[-–—]|(?:artista |álbum |album |título )?desconocido)");
    private static final Pattern ADDRESS=Pattern.compile(
            "(?i)://|(?:^|\\s)(?:www\\.|/+[^\\s/]+/|[a-z][a-z0-9+.-]*:[^\\s:]+:|(?:content|file|data|mailto):\\S|[a-z]:\\\\)");

    private UniversalTrack(String title,String artist,String album,long duration,String id){
        this.title=title;
        this.artist=artist;
        this.album=album;
        this.duration=duration>0 && duration<=Integer.MAX_VALUE?duration:0;
        mediaId=key(id);
    }

    private static String key(String id){
        return id!=null && id.length()<=2048 && !id.trim().isEmpty()?id:"";
    }

    private static String label(CharSequence text){
        if(text==null || text.length()==0 || text.length()>2048)return "";
        String s=SPACE.matcher(text).replaceAll(" ").trim();
        if(s.isEmpty() || UNKNOWN.matcher(s).matches() || ADDRESS.matcher(s).find())return "";
        s=Normalizer.normalize(s,Normalizer.Form.NFC);
        if(s.length()<=160)return s;
        return s.substring(0,Character.isHighSurrogate(s.charAt(159))?159:160).trim();
    }

    private static String subtitle(CharSequence text){
        String s=label(text);
        // En varias aplicaciones la segunda línea es «Artista • Álbum».
        int i=s.indexOf(" • ");
        if(i<0)i=s.indexOf(" · ");
        return i<0?s:label(s.substring(0,i));
    }

    static UniversalTrack current(MediaMetadata m){
        if(m==null)return null;
        try{
            String title=label(m.getString(MediaMetadata.METADATA_KEY_TITLE));
            if(title.isEmpty())title=label(m.getString(MediaMetadata.METADATA_KEY_DISPLAY_TITLE));
            if(title.isEmpty())return null;
            String album=label(m.getString(MediaMetadata.METADATA_KEY_ALBUM));
            String artist=label(m.getString(MediaMetadata.METADATA_KEY_ARTIST));
            if(artist.isEmpty()){
                artist=subtitle(m.getString(MediaMetadata.METADATA_KEY_DISPLAY_SUBTITLE));
                if(artist.isEmpty() || artist.equalsIgnoreCase(album))
                    artist=label(m.getString(MediaMetadata.METADATA_KEY_ALBUM_ARTIST));
            }
            long duration=0;
            try{duration=m.getLong(MediaMetadata.METADATA_KEY_DURATION);}catch(RuntimeException ignored){}
            return new UniversalTrack(title,artist,album,duration,m.getString(MediaMetadata.METADATA_KEY_MEDIA_ID));
        }catch(RuntimeException malformed){return null;}
    }

    private static UniversalTrack queued(QueueItem item){
        MediaDescription d=item==null?null:item.getDescription();
        if(d==null)return null;
        String title=label(d.getTitle());
        return title.isEmpty()?null:new UniversalTrack(title,subtitle(d.getSubtitle()),"",0,d.getMediaId());
    }

    boolean matches(UniversalTrack other){
        if(other==null || !title.equalsIgnoreCase(other.title))return false;
        boolean ids=!mediaId.isEmpty() && !other.mediaId.isEmpty();
        if(ids && !mediaId.equals(other.mediaId))return false;
        return sameArtist(other.artist,ids);
    }

    private boolean sameArtist(String other,boolean sameId){
        return artist.equalsIgnoreCase(other) || sameId && (artist.isEmpty() || other.isEmpty());
    }

    private boolean at(QueueItem item,boolean active){
        MediaDescription d=item==null?null:item.getDescription();
        if(d==null)return false;
        // En listas largas, descartar por id antes de normalizar texto y sin
        // construir un objeto por cada canción de la biblioteca ajena.
        String id=key(d.getMediaId());
        boolean ids=!mediaId.isEmpty() && !id.isEmpty();
        if(ids && !mediaId.equals(id))return false;
        if(!active && !ids && artist.isEmpty())return false;
        CharSequence t=d.getTitle();
        if(t==null || t.length()==0){
            if(!ids)return false;
        }else if(!title.equalsIgnoreCase(label(t)))return false;
        return sameArtist(subtitle(d.getSubtitle()),ids);
    }

    static UniversalTrack next(List<QueueItem> queue,long activeId,UniversalTrack now){
        if(now==null || queue==null)return null;
        try{
            if(queue.size()<2)return null;
            int position=-1;
            // Es un identificador de posición, no un índice ni el id del medio.
            if(activeId!=QueueItem.UNKNOWN_ID){
                int i=0;
                for(QueueItem item:queue){
                    if(item!=null && item.getQueueId()==activeId){
                        if(position>=0)return null;
                        position=i;
                    }
                    i++;
                }
                if(position>=0 && !now.at(queue.get(position),true))position=-1;
            }
            // La cola y los metadatos llegan en avisos distintos. Un título a
            // secas no permite adivinar dónde está sonando la lista.
            if(position<0){
                int i=0;
                for(QueueItem item:queue){
                    if(now.at(item,false)){
                        if(position>=0)return null;
                        position=i;
                    }
                    i++;
                }
            }
            if(position<0 || position+1>=queue.size())return null;
            UniversalTrack next=queued(queue.get(position+1));
            if(next==null || !now.mediaId.isEmpty() && now.mediaId.equals(next.mediaId))return null;
            if(now.title.equalsIgnoreCase(next.title) && (now.artist.isEmpty() ||
                    next.artist.isEmpty() || now.artist.equalsIgnoreCase(next.artist)))return null;
            return next;
        }catch(RuntimeException malformed){return null;}
    }

    JSONObject json(){
        // Un id local estable incluso si cambia la sesión que anuncia la obra.
        String key=(title+"\n"+artist).toLowerCase(Locale.ROOT);
        try{
            return new JSONObject().put("id","universal-"+Integer.toHexString(key.hashCode()))
                    .put("title",title).put("artist",artist).put("album",album).put("duration",duration);
        }catch(JSONException impossible){throw new IllegalStateException(impossible);}
    }
}
