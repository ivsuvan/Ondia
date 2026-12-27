package es.ivsu.ondia;

import android.media.MediaDescription;
import android.media.MediaMetadata;
import android.media.session.MediaSession.QueueItem;
import java.util.Arrays;
import org.json.JSONObject;
import static android.media.MediaMetadata.*;
import static es.ivsu.ondia.UniversalTrack.*;

/** Metadatos de sesiones sintéticas, sin música ni proveedores externos. */
public final class TestUniversalTrack {
    private static int checks;
    private static void check(boolean ok,String message){
        checks++;
        if(!ok)throw new AssertionError(message);
    }

    private static MediaMetadata song(String id,String title,String artist){
        return new MediaMetadata().put(METADATA_KEY_MEDIA_ID,id)
                .put(METADATA_KEY_TITLE,title).put(METADATA_KEY_ARTIST,artist);
    }

    private static QueueItem q(long index,String id,String title,String artist){
        return new QueueItem(new MediaDescription(id,title,artist),index);
    }

    private static UniversalTrack after(UniversalTrack now,long active,QueueItem... queue){
        return next(Arrays.asList(queue),active,now);
    }

    private static void metadata(){
        check(current(null)==null,"sin metadatos");
        check(current(new MediaMetadata())==null,"sin título");
        check(current(song("a","  \t\n ","Cantante"))==null,"título vacío");
        String scheme="content://privado/musica?sesion=secreta";
        UniversalTrack track=current(song(scheme,"  Un\t\n di\u0301a  \u202e"," Los\u00a0\u00a0cuatro ")
                .put(METADATA_KEY_DISPLAY_TITLE,"Error").put(METADATA_KEY_DISPLAY_SUBTITLE,"Otro artista")
                .put(METADATA_KEY_ALBUM,"Viento").put(METADATA_KEY_DURATION,"181020"));
        check(track.title.equals("Un día") && track.artist.equals("Los cuatro"),"NFC, espacios y dirección");
        check(track.album.equals("Viento") && track.duration==181020,"álbum y duración en milisegundos");
        JSONObject o=track.json();
        check(o.length()==5 && !o.toString().contains("privado") && !o.toString().contains("secreta"),"sin identificadores externos");
        check(o.optLong("duration")==181020 && o.optString("title").equals(track.title) &&
                o.optString("artist").equals(track.artist) && o.optString("album").equals(track.album),"campos públicos");
        String id=current(song("otro","UN DÍA","los cuatro")).json().getString("id");
        check(!id.isEmpty() && id.equals(o.getString("id")),"identificador independiente del origen");
        check(!id.equals(current(song(null,"Un día","Otra banda")).json().getString("id")),"id propio de cada intérprete");
        for(String bad:new String[]{scheme,"file:/storage/emulated/0/song.mp3","/storage/privado/song",
                "miplataforma:track:secreto","C:\\Users\\Privado","ver https://example.com/token","www.example.com/a"}){
            check(current(song(null,bad,"Grupo"))==null,"no leer rutas como títulos");
            UniversalTrack hidden=current(song(null,"Luz",bad).put(METADATA_KEY_ALBUM,bad));
            check(hidden.artist.isEmpty() && hidden.album.isEmpty(),"no exportar rutas ni URI");
        }
        UniversalTrack fallback=current(song(null,"<unknown>","unknown artist")
                .put(METADATA_KEY_DISPLAY_TITLE,"Sal").put(METADATA_KEY_DISPLAY_SUBTITLE,"Luz • Mar")
                .put(METADATA_KEY_ALBUM,"Mar").put(METADATA_KEY_DURATION,"-1"));
        check(fallback.title.equals("Sal") && fallback.artist.equals("Luz") && fallback.duration==0,"segunda línea y duración desconocida");
        UniversalTrack album=current(song("x","Tema",null).put(METADATA_KEY_DISPLAY_SUBTITLE,"Álbum")
                .put(METADATA_KEY_ALBUM,"Álbum").put(METADATA_KEY_ALBUM_ARTIST,"Autor")
                .put(METADATA_KEY_DURATION,"invalido"));
        check(album.artist.equals("Autor") && album.duration==0,"no tomar el álbum por el artista");
        String longTitle=new String(new char[159]).replace('\0','x')+"🎧 final";
        check(current(song("x",longTitle,null)).title.length()==159,"no partir un par de sustitutos");
    }

    private static void queue(){
        UniversalTrack now=current(song("m1","Uno","Grupo"));
        QueueItem one=q(90,"m1","Uno","Grupo · Álbum");
        QueueItem two=q(21,"m2","Dos","Otro • Disco");
        QueueItem three=q(78,"m3","Tres","Banda");
        check(next(null,90,now)==null && after(now,90)==null && after(null,90,one,two)==null,"sin cola o sin canción actual");
        check(after(now,90,one)==null && after(now,90,two,one)==null,"último elemento");
        UniversalTrack planned=after(now,90,one,two,three);
        check(planned.title.equals("Dos") && planned.artist.equals("Otro") && planned.album.isEmpty(),"siguiente por posición activa");
        check(planned.matches(current(song("m2","Dos","Otro"))),"confirmar la previsión");
        check(!planned.matches(current(song("m2","Dos","Distinto"))),"id reciclado con otro artista");
        check(!planned.matches(current(song("m2","Tres","Otro"))),"id reciclado con otro título");
        check(!planned.matches(current(song("m3","Dos","Otro"))),"id de otra canción");
        check(!planned.matches(null),"actualización incompleta");
        check(after(now,21,two,three,one)==null,"posición antigua con la pista actual al final");
        check(after(now,21,two,one,three).title.equals("Tres"),"tras reordenar se localiza el tema real");
        check(after(now,90,one,three,two).title.equals("Tres"),"cambio del orden futuro");
        check(after(now,90,two,three)==null,"la cola ya no contiene la pista");
        check(after(now,-1,one,two).title.equals("Dos"),"posición desconocida, coincidencia única");
        check(after(now,-1,q(7,"m1","Uno",null),three).title.equals("Tres"),"id de medio sin artista");
        check(after(now,-1,q(7,"m1",null,null),three).title.equals("Tres"),"posición identificada solo por id de medio");
        check(after(now,-1,q(7,"m1",null,"Otro"),three)==null,"no asumir un artista contradictorio sin título");
        check(after(now,-1,q(7,null,"UNO","grupo"),three).title.equals("Tres"),"título y artista sin id de medio");
        check(after(now,-1,q(7,"m1","Uno","Otro"),three)==null,"conflicto con el artista real");
        check(after(now,90,q(90,"m1","Uno","Otro"),three)==null,"no confiar solo en el id activo");
        check(after(now,90,one,null,three)==null,"no saltar una entrada vacía");
        check(after(now,90,one,q(3,"m2",null,"Otro"))==null,"sin título siguiente");
        check(after(now,90,one,q(3,"m1","Dos","Otro"))==null,"no anunciar id duplicado");
        check(after(now,90,one,q(3,"m2","Uno","Grupo"))==null,"no repetir título y artista");
        check(after(now,90,one,q(3,"m2","Uno","Otro")).artist.equals("Otro"),"otro intérprete con el mismo título");
        check(after(now,90,one,q(90,"m2","Dos","Otro"))==null,"identificador activo duplicado");
        QueueItem repeat=q(22,"m1","Uno","Grupo");
        check(after(now,-1,one,two,repeat,three)==null,"misma pista en dos posiciones");
        check(after(now,22,one,two,repeat,three).title.equals("Tres"),"posición confirmada entre repeticiones");
        UniversalTrack sparse=current(song(null,"Uno",null));
        QueueItem titleOnly=q(5,null,"Uno",null);
        check(after(sparse,-1,titleOnly,two)==null,"título solo no demuestra la posición");
        check(after(sparse,5,titleOnly,two).title.equals("Dos"),"título con posición publicada");
    }

    public static void main(String[] args){
        metadata();
        queue();
        System.out.println("Metadatos y cola externa · "+checks+" comprobaciones correctas.");
    }
}
