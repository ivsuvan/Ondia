package es.ivsu.ondia;

import java.text.Collator;
import java.text.Normalizer;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import java.util.regex.Pattern;
import org.json.JSONArray;
import org.json.JSONObject;

/** Instantánea de la biblioteca que se puede recorrer en el coche. Los índices
 * y búsquedas se calculan fuera del hilo de audio, sin abrir conexiones ni leer
 * archivos. Solo se entregan a Android títulos y claves opacas de esta sesión. */
final class CarCatalog {
    static final String HOME="auto.home", RADIO="auto.radio", MUSIC="auto.music",
            LISTS="auto.lists", TRIPS="auto.trips";
    private static final int LIMIT=32;
    private static final Pattern MARKS=Pattern.compile("\\p{M}+"), PUNCT=Pattern.compile("[^\\p{L}\\p{N}]+");
    private final Map<String,JSONObject> tracks;
    private final JSONArray fav,lists,trips;
    private final List<String> offline;
    private final Map<String,Item> known=new ConcurrentHashMap<>();
    private final Map<String,List<Item>> pages=new HashMap<>();
    private final String prefix=UUID.randomUUID().toString()+".";
    private int serial;
    private volatile List<String> all;

    CarCatalog(Map<String,JSONObject> tracks, JSONObject shelves, JSONArray trips,List<String> offline){
        this.tracks=tracks;
        fav=shelves.optJSONArray("fav");
        lists=shelves.optJSONArray("lists");
        this.trips=trips;
        this.offline=offline;
    }

    static final class Pick {
        final List<String> ids;
        final int index;
        final String playlist,trip;
        final boolean mixed;
        Pick(List<String> ids,int index,String playlist,boolean mixed){
            this.ids=ids;this.index=index;this.playlist=playlist;this.mixed=mixed;trip=null;
        }
        Pick(String trip){
            this.trip=trip;ids=Collections.emptyList();index=0;playlist="";mixed=false;
        }
    }

    static final class Item {
        final String key,title,subtitle;
        final Pick play;
        Item(String key,String title,String subtitle,Pick play){
            this.key=key;this.title=title;this.subtitle=subtitle;this.play=play;
        }
    }
    private Item item(String key,String title,String subtitle,Pick pick){
        Item row=new Item(key==null?prefix+(serial++):key,title,subtitle,pick);
        known.put(row.key,row);
        return row;
    }
    Item lookup(String key){return key==null?null:known.get(key);}
    private static String text(String value){
        String visible=value==null?"":value.trim();
        return visible.substring(0,Math.min(visible.length(),180));
    }
    private static String fold(String value){
        String plain=Normalizer.normalize(text(value),Normalizer.Form.NFD).toLowerCase(Locale.ROOT);
        return PUNCT.matcher(MARKS.matcher(plain).replaceAll("")).replaceAll(" ").trim();
    }
    private static String count(int n){return n+(n==1?" canción":" canciones");}

    /** Los navegadores de coche no paginan. Cada rango abre otro nivel y
     * cada canción mantiene como contexto el grupo entero, no solo el rango. */
    private interface Rows {Item get(int i);String title(int i);}
    private interface Menu {List<Item> load();}
    private final Map<String,Menu> menus=new HashMap<>();
    private Item menu(String name,String description,Menu menu){
        Item folder=item(null,name,description,null);
        menus.put(folder.key,menu);
        return folder;
    }
    private List<Item> ranges(Rows rows,int start,int end){
        List<Item> result=new ArrayList<>();
        if(end-start<=LIMIT){
            for(int i=start;i<end;i++)result.add(rows.get(i));
        }else{
            int step=(end-start+LIMIT-1)/LIMIT;
            for(int i=start;i<end;i+=step){
                final int a=i,b=Math.min(end,i+step);
                String label=(a+1)+"–"+b;
                result.add(menu(label+" · "+rows.title(a),"Hasta "+rows.title(b-1),()->ranges(rows,a,b)));
            }
        }
        return result;
    }
    private List<Item> songs(List<String> ids,String playlist){
        return ranges(new Rows(){
            public String title(int i){return text(tracks.get(ids.get(i)).optString("title","Sin título"));}
            public Item get(int i){
                return item(null,title(i),text(tracks.get(ids.get(i)).optString("artist")),new Pick(ids,i,playlist,false));
            }
        },0,ids.size());
    }
    private List<String> library(){
        if(all==null){
            List<String> personal=new ArrayList<>();
            for(Map.Entry<String,JSONObject> e:tracks.entrySet())
                if(!"demo".equals(e.getValue().optString("src")))personal.add(e.getKey());
            if(personal.isEmpty())personal.addAll(tracks.keySet());
            all=personal;
        }
        return all;
    }
    private List<Item> sortedSongs(){
        List<String> sorted=new ArrayList<>(library());
        Collator order=Collator.getInstance(new Locale("es"));
        sorted.sort((a,b)->order.compare(tracks.get(a).optString("title"),tracks.get(b).optString("title")));
        return songs(sorted,"");
    }
    private List<Item> groups(String field){
        Map<String,List<String>> groups=new TreeMap<>(Collator.getInstance(new Locale("es")));
        for(String id:library()){
            JSONObject row=tracks.get(id);
            String name=text(row.optString(field));
            if(name.isEmpty())name="Sin identificar";
            groups.computeIfAbsent(name,k->new ArrayList<>()).add(id);
        }
        List<String> names=new ArrayList<>(groups.keySet());
        return ranges(new Rows(){
            public String title(int i){return names.get(i);}
            public Item get(int i){
                String name=title(i);
                List<String> ids=groups.get(name);
                return menu(name,count(ids.size()),()->{
                    if("album".equals(field))ids.sort(Comparator.comparingInt(id->tracks.get(id).optInt("trackNumber")));
                    return songs(ids,"");
                });
            }
        },0,names.size());
    }
    private List<String> valid(JSONArray entries){
        List<String> result=new ArrayList<>();
        if(entries!=null)for(int i=0;i<entries.length();i++){
            String id=entries.optString(i);
            if(tracks.containsKey(id))result.add(id);
        }
        return result;
    }
    private List<Item> lists(){
        List<Item> shelves=new ArrayList<>();
        List<String> liked=valid(fav);
        if(!liked.isEmpty())shelves.add(menu("Favoritas",count(liked.size()),()->songs(liked,"fav")));
        if(lists!=null)for(int i=0;i<lists.length();i++){
            JSONObject row=lists.optJSONObject(i);
            if(row==null)continue;
            List<String> ids=valid(row.optJSONArray("ids"));
            if(ids.isEmpty())continue;
            String playlist="list-"+i;
            shelves.add(menu(text(row.optString("name","Lista")),count(ids.size()),()->songs(ids,playlist)));
        }
        return folders(shelves);
    }
    private List<Item> folders(List<Item> items){
        return ranges(new Rows(){
            public String title(int i){return items.get(i).title;}
            public Item get(int i){return items.get(i);}
        },0,items.size());
    }
    private boolean tripsAvailable(){
        if(trips!=null)for(int i=0;i<trips.length();i++){
            JSONObject row=trips.optJSONObject(i);
            if(row!=null && !row.optBoolean("broken"))return true;
        }
        return false;
    }

    List<Item> children(String key){
        if(key==null)return Collections.emptyList();
        List<Item> cached=pages.get(key);
        if(cached!=null)return cached;
        List<Item> rows=new ArrayList<>();
        if(key.startsWith(HOME)&&key.length()==HOME.length()+1&&key.charAt(HOME.length())>='1'&&key.charAt(HOME.length())<='4'){
            rows.add(item(RADIO,"Radio","En reproducción y siguientes",null));
            if(offline!=null)rows.add(item(MUSIC,"Viaje","Sesión sin conexión",null));
            else{
                rows.add(item(MUSIC,"Biblioteca","Canciones, artistas, álbumes y estilos",null));
                if(fav!=null&&fav.length()>0 || lists!=null&&lists.length()>0)
                    rows.add(item(LISTS,"Listas","Favoritas y listas guardadas",null));
                if(tripsAvailable())rows.add(item(TRIPS,"Viajes","Sesiones sin conexión",null));
            }
            int limit=key.charAt(HOME.length())-'0';
            if(limit>0 && limit<rows.size()){
                if(limit==1){
                    pages.put(HOME+".more",rows);
                    rows=Collections.singletonList(item(HOME+".more","Ondia","Explorar",null));
                    pages.put(key,rows);
                    return rows;
                }
                List<Item> extra=new ArrayList<>(rows.subList(limit-1,rows.size()));
                rows=new ArrayList<>(rows.subList(0,limit-1));
                rows.add(menu("Más","Explorar Ondia",()->extra));
            }
        }else if(MUSIC.equals(key)){
            if(offline!=null){
                rows.add(item(null,"Volver a la biblioteca","Salir del viaje y reanudar la cola",new Pick("")));
                rows.add(menu("Canciones del viaje",count(offline.size()),()->songs(offline,"")));
            }else{
                rows.add(item(null,"Mezclar biblioteca",count(library().size()),new Pick(library(),0,"",true)));
                rows.add(menu("Canciones",count(library().size()),this::sortedSongs));
                rows.add(menu("Artistas","",()->groups("artist")));
                rows.add(menu("Álbumes","",()->groups("album")));
                rows.add(menu("Estilos","",()->groups("genre")));
            }
        }else if(offline==null && LISTS.equals(key))rows=lists();
        else if(offline==null && TRIPS.equals(key)){
            if(trips!=null)for(int i=0;i<trips.length();i++){
                JSONObject row=trips.optJSONObject(i);
                if(row!=null&&!row.optBoolean("broken"))
                    rows.add(item(null,text(row.optString("name","Viaje")),count(row.optInt("tracks")),new Pick(row.optString("id"))));
            }
            rows=folders(rows);
        }else{
            Menu menu=menus.get(key);
            if(menu==null)return Collections.emptyList();
            rows=menu.load();
        }
        pages.put(key,rows);
        return rows;
    }

    /** Una petición genérica vuelve a la cola. Se priorizan los campos
     * interpretados por el asistente y después el texto libre. */
    Pick search(String query,String title,String artist,String album,String genre,String playlist){
        String q=fold(query),t=fold(title),a=fold(artist),b=fold(album),g=fold(genre),p=fold(playlist);
        boolean structured=!t.isEmpty()||!a.isEmpty()||!b.isEmpty()||!g.isEmpty();
        if(offline==null && (!p.isEmpty() || !structured&&!q.isEmpty())){
            String name=p.isEmpty()?q:p;
            if(name.equals("favoritas")||name.equals("favoritos")){
                List<String> ids=valid(fav);
                if(!ids.isEmpty())return new Pick(ids,0,"fav",false);
            }
            if(lists!=null)for(int i=0;i<lists.length();i++){
                JSONObject row=lists.optJSONObject(i);
                if(row!=null && name.equals(fold(row.optString("name")))){
                    List<String> ids=valid(row.optJSONArray("ids"));
                    if(!ids.isEmpty())return new Pick(ids,0,"list-"+i,false);
                }
            }
        }
        if(q.isEmpty()&&!structured)return p.isEmpty()?new Pick(Collections.emptyList(),0,"",false):null;
        List<String> ids=offline==null?library():offline;
        List<String> result=new ArrayList<>();
        int best=0,offlineIndex=-1;
        for(int i=0;i<ids.size();i++){
            if(Thread.currentThread().isInterrupted())return null;
            String id=ids.get(i);
            JSONObject song=tracks.get(id);if(song==null)continue;
            String st=fold(song.optString("title")),sa=fold(song.optString("artist")),
                sb=fold(song.optString("album")),sg=fold(song.optString("genre"));
            int score;
            if(structured && st.contains(t)&&sa.contains(a)&&sb.contains(b)&&sg.contains(g))
                score=6+(!t.isEmpty()&&st.equals(t)?2:0)+(!a.isEmpty()&&sa.equals(a)?1:0)+(!b.isEmpty()&&sb.equals(b)?1:0);
            else if(q.isEmpty())continue;
            else if(st.equals(q)||(st+" de "+sa).equals(q)||(st+" "+sa).equals(q)||(sa+" "+st).equals(q))score=5;
            else if(sa.equals(q)||sb.equals(q)||sg.equals(q))score=4;
            else if(st.startsWith(q))score=3;
            else if(st.contains(q)||sa.contains(q)||sb.contains(q)||sg.contains(q))score=2;
            else continue;
            if(score>best){best=score;offlineIndex=i;result.clear();}
            if(score==best&&offline==null)result.add(id);
        }
        if(best==0)return null;
        if(offline!=null)return new Pick(offline,offlineIndex,"",false);
        if(!b.isEmpty()||q.equals(fold(tracks.get(result.get(0)).optString("album"))))
            result.sort(Comparator.comparingInt(id->tracks.get(id).optInt("trackNumber")));
        return new Pick(result,0,"",false);
    }
}
