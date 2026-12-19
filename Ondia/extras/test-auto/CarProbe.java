package es.ivsu.ondia;

import java.util.*;
import org.json.*;

public final class CarProbe {
    static JSONObject song(String title,String artist,String album,int number){
        return new JSONObject().put("title",title).put("artist",artist).put("album",album)
                .put("trackNumber",number).put("src","local").put("genre","Pop")
                .put("uri","content://privado/documento").put("secret","secreto");
    }
    static CarCatalog.Item get(CarCatalog c,String key,String title){
        for(CarCatalog.Item row:c.children(key))if(title.equals(row.title))return row;
        throw new AssertionError(title);
    }
    static int leaves(CarCatalog c,String key,Set<String> seen,int depth){
        assert depth<9;
        List<CarCatalog.Item> rows=c.children(key);
        assert rows.size()<=32;
        int n=0;
        for(CarCatalog.Item row:rows){
            assert !row.key.contains("privado")&&!row.title.contains("secreto")&&!row.subtitle.contains("privado");
            assert c.lookup(row.key)==row;
            if(row.play!=null){
                assert seen.add(row.key);
                n++;
            }else n+=leaves(c,row.key,seen,depth+1);
        }
        return n;
    }
    public static void main(String[] args){
        Map<String,JSONObject> songs=new LinkedHashMap<>();
        songs.put("d1",song("Demo","Ondia","Muestra",0).put("src","demo"));
        songs.put("s2",song("Pájaro azul","Rocío","Mar",2).put("src","subsonic"));
        songs.put("s1",song("Sol","Rocío","Mar",1));
        songs.put("s3",song("Sol de enero","Rocío","Otro álbum",1));
        JSONObject shelves=new JSONObject().put("fav",new JSONArray().put("antigua").put("s1"))
            .put("lists",new JSONArray().put(new JSONObject().put("name","Mañanas").put("ids",new JSONArray().put("s2").put("s1"))));
        JSONArray trips=new JSONArray().put(new JSONObject().put("name","Carretera").put("id","sesion").put("tracks",30))
            .put(new JSONObject().put("broken",true).put("name","Incompleta"));
        CarCatalog c=new CarCatalog(songs,shelves,trips,null);
        for(int limit=1;limit<=4;limit++){
            List<CarCatalog.Item> tabs=c.children(CarCatalog.HOME+limit);
            assert tabs.size()==limit;
            for(CarCatalog.Item tab:tabs)assert tab.play==null;
            if(limit==1)assert c.children(tabs.get(0).key).size()==4;
        }
        assert c.children(CarCatalog.TRIPS).size()==1;
        assert get(c,CarCatalog.TRIPS,"Carretera").play.trip.equals("sesion");
        CarCatalog.Item favorites=get(c,CarCatalog.LISTS,"Favoritas");
        assert c.children(favorites.key).size()==1;
        assert get(c,favorites.key,"Sol").play.playlist.equals("fav");
        String list=get(c,CarCatalog.LISTS,"Mañanas").key;
        assert get(c,list,"Sol").play.index==1;
        assert get(c,list,"Sol").play.playlist.equals("list-0");
        assert get(c,CarCatalog.MUSIC,"Mezclar biblioteca").play.mixed;
        String albums=get(c,CarCatalog.MUSIC,"Álbumes").key;
        String album=get(c,albums,"Mar").key;
        assert c.children(album).get(0).title.equals("Sol");
        assert c.children(album).get(1).title.equals("Pájaro azul");
        assert c.search("Pajaro azul de Rocio","","","","","").ids.equals(Collections.singletonList("s2"));
        assert c.search("","Sol","Rocío","","","").ids.equals(Collections.singletonList("s1"));
        assert c.search("","","Rocio","","","").ids.size()==3;
        assert c.search("","","","mar","","").ids.equals(Arrays.asList("s1","s2"));
        assert c.search("","","","","pop","").ids.size()==3;
        assert c.search("","","","","","mananas").playlist.equals("list-0");
        assert c.search("favoritas","","","","","").playlist.equals("fav");
        assert c.search("","","","","","").ids.isEmpty();
        assert c.search("no existe","","","","","")==null;
        assert c.children("auto.home09").isEmpty();
        List<String> tape=Arrays.asList("s2","s1","s2");
        CarCatalog trip=new CarCatalog(songs,shelves,trips,tape);
        assert trip.children(CarCatalog.HOME+4).size()==2;
        assert trip.children(CarCatalog.LISTS).isEmpty()&&trip.children(CarCatalog.TRIPS).isEmpty();
        assert get(trip,CarCatalog.MUSIC,"Volver a la biblioteca").play.trip.isEmpty();
        assert trip.lookup(favorites.key)==null;
        assert trip.search("Sol de enero","","","","","")==null;
        assert trip.search("Sol","","","","","").index==1;
        assert trip.search("Pajaro azul","","","","","").ids==tape;
        assert trip.children(get(trip,CarCatalog.MUSIC,"Canciones del viaje").key).get(2).play.index==2;

        Map<String,JSONObject> big=new LinkedHashMap<>(songs);
        for(int i=0;i<4096;i++)big.put("privado"+i,song("Nº "+i,"Banda "+i,"Sesiones",i));
        CarCatalog full=new CarCatalog(big,new JSONObject(),null,null);
        assert full.children(CarCatalog.HOME+4).size()==2;
        assert leaves(full,get(full,CarCatalog.MUSIC,"Canciones").key,new HashSet<>(),0)==4099;
        assert leaves(full,get(full,CarCatalog.MUSIC,"Artistas").key,new HashSet<>(),0)==4099;
        System.out.println("OK · navegación, listas, favoritas, viajes, voz y 4099 canciones con claves opacas");
    }
}
