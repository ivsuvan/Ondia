package es.ivsu.ondia;

import java.util.*;
import java.util.function.Function;
import java.util.function.ToDoubleFunction;
import java.util.regex.Pattern;
import org.json.JSONArray;
import org.json.JSONObject;

/** Orden musical de la sesión. Solo consulta metadatos en memoria y trabaja
 * en una ventana acotada. No decodifica audio ni accede al servidor. */
final class SessionOrder {
    private static final String[] NAMES={"Apertura","Subida","Cima","Respiro","Cierre"};
    private static final Pattern FEAT=Pattern.compile("\\s+(?:feat|ft|featuring)\\.?\\s+");
    private static final Pattern CALM=Pattern.compile("ambient|downtempo|balada|lo.?fi|ac[uú]stic|cl[aá]sica|cantautor");
    private static final Pattern HARD=Pattern.compile("heavy|metal|punk|hard rock|hardcore|techno|rave|drum and bass");
    private static final Pattern SOFT=Pattern.compile("folk|jazz|blues|soul|bossa nova|reggae");
    private static final Pattern DANCE=Pattern.compile("house|electr[oó]|dance|disco|rock|trance|funk|salsa");
    private static final int CANDIDATES=64;

    private static double fraction(int i,int n){
        return (i+.5)*Math.ceil(n/20d)/Math.max(1,n)%1;
    }
    static String mood(int i,int n){
        if(n<=0||i<0||i>=n)return "";
        double x=fraction(i,n);
        return NAMES[x<.20?0:x<.45?1:x<.65?2:x<.80?3:4];
    }
    static double target(int i,int n){
        double x=fraction(i,n);
        if(x<.2)return .24+x*.95;
        if(x<.45)return .43+(x-.2)*1.50;
        if(x<.65)return .82+.13*Math.sin((x-.45)*Math.PI/.2);
        if(x<.8)return .65-(x-.65)*1.45;
        return .46+.18*Math.sin((x-.8)*Math.PI/.2)-.95*(x-.8);
    }
    private static double strength(String pulse,String style,double bpm){
        if("ritmo tranquilo".equals(pulse))return .23;
        if("medio tiempo".equals(pulse))return .48;
        if("ritmo intenso".equals(pulse))return .80;
        double guess=CALM.matcher(style).find()?.20:HARD.matcher(style).find()?.86:
                SOFT.matcher(style).find()?.34:DANCE.matcher(style).find()?.69:.50;
        return bpm==0?guess:.74*Math.min(1,Math.max(0,(bpm-60)/96))+.26*guess;
    }
    private static final class Song {
        final String id,artist,genre;
        final double energy,bpm;
        Song(String id,Map<String,JSONObject> tracks,Map<String,String> styles,
             Function<String,String> pulse,ToDoubleFunction<JSONObject> tempo){
            this.id=id;
            JSONObject song=tracks.get(id);
            if(song==null){artist=genre="";energy=.5;bpm=0;return;}
            String name=song.optString("artist","").toLowerCase(Locale.ROOT).trim();
            artist=FEAT.split(name,2)[0];
            String style=Blocks.effective(id,tracks,styles);
            genre=Blocks.parent(style);
            double speed=tempo.applyAsDouble(song);
            // Sólo pulsos medidos en el audio. Sin ellos se usa la energía del tema.
            bpm=speed>=35 && speed<=300?speed:0;
            String label=pulse.apply(id);
            energy=strength(label==null?song.optString("pulse",""):label,style+" "+genre,bpm);
        }
    }

    // Fijar posiciones en lugar de IDs permite repetir voluntariamente un tema.
    private final BitSet pins=new BitSet();
    private final Random random;
    SessionOrder(){this(new Random());}
    SessionOrder(Random random){this.random=random;}
    void clear(){pins.clear();}
    boolean pinned(int i){return i>=0&&pins.get(i);}
    JSONArray save(){
        JSONArray list=new JSONArray();
        for(int i=pins.nextSetBit(0);i>=0;i=pins.nextSetBit(i+1))list.put(i);
        return list;
    }
    void load(JSONArray list,int size){
        clear();
        if(list==null)return;
        for(int i=0;i<list.length();i++){
            int slot=list.optInt(i,-1);
            if(slot>=0&&slot<size)pins.set(slot);
        }
    }
    void insert(int slot,boolean forced){
        for(int i=pins.length();i>slot;i--)pins.set(i,pins.get(i-1));
        pins.set(slot,forced);
    }
    void remove(int slot){
        int last=pins.length();
        for(int i=slot;i<last;i++)pins.set(i,pins.get(i+1));
    }
    int move(List<String> queue,int index,int i,int j){
        if(i==j)return index;
        queue.add(j,queue.remove(i));
        remove(i);insert(j,true);
        if(index==i)return j;
        if(i<index&&index<=j)return index-1;
        if(i>index&&index>=j)return index+1;
        return index;
    }
    /** Al renovar el catálogo, desplazar las peticiones con sus pistas.
     * Mantener la ocurrencia exacta en curso aunque haya copias del mismo tema. */
    int retain(List<String> ids,int index,Set<String> live){
        int keep=0,current=-1;
        for(int i=0;i<ids.size();i++){
            String id=ids.get(i);
            if(!live.contains(id))continue;
            if(i==index)current=keep;
            pins.set(keep,pinned(i));
            ids.set(keep++,id);
        }
        pins.clear(keep,Math.max(keep,pins.length()));
        ids.subList(keep,ids.size()).clear();
        return Math.max(0,current);
    }
    /** Reflejar las altas y bajas de la lista que inició la sesión. La canción
     * actual, las ya escuchadas y las peticiones explícitas son independientes. */
    boolean refresh(List<String> queue,List<String> original,int index,
                    JSONArray before,JSONArray after,Set<String> live){
        if(before==null||after==null)return false;
        Set<String> gone=new HashSet<>(),added=new LinkedHashSet<>();
        for(int i=0;i<before.length();i++)gone.add(before.optString(i));
        for(int i=0;i<after.length();i++){
            String id=after.optString(i);
            if(!gone.remove(id)&&live.contains(id))added.add(id);
        }
        boolean changed=false;
        for(int i=queue.size()-1;i>index;i--){
            if(!pinned(i)&&gone.remove(queue.get(i))){
                original.remove(queue.remove(i));remove(i);
                changed=true;
            }
        }
        if(!added.isEmpty()){
            // No duplicar la pista en curso al marcarla de nuevo como favorita.
            added.remove(queue.get(index));
            queue.addAll(added);original.addAll(added);
            changed|=!added.isEmpty();
        }
        return changed;
    }
    /** Los intercambios son estables antes de start. La ventana de selección
     * puede alcanzar hasta 63 canciones más allá del último hueco a programar. */
    void arrange(List<String> ids,int start,int count,Map<String,JSONObject> tracks,
                 Map<String,String> styles,Function<String,String> pulse,ToDoubleFunction<JSONObject> tempo){
        int n=ids.size();
        if(start<0||start>=n-1||count<=0)return;
        int end=Math.min(start+count,n),base=Math.max(0,start-4);
        Song[] pool=new Song[Math.min(n,end+CANDIDATES)-base];
        for(int i=0;i<pool.length;i++)pool[i]=new Song(ids.get(base+i),tracks,styles,pulse,tempo);
        for(int slot=start;slot<end;slot++){
            if(pinned(slot))continue;
            int i=slot-base;
            Song prev=i>0?pool[i-1]:null;
            Song forced=pinned(slot+1)&&slot+1<n?pool[i+1]:null;
            boolean boundary=slot>0&&!mood(slot,n).equals(mood(slot-1,n));
            boolean run=i>=3&&prev.genre.equals(pool[i-2].genre)&&prev.genre.equals(pool[i-3].genre);
            double target=target(slot,n),best=Double.POSITIVE_INFINITY;
            int pick=i;
            for(int j=i;j<Math.min(pool.length,i+CANDIDATES);j++){
                if(pinned(j+base))continue;
                Song next=pool[j];
                double cost=2.8*Math.abs(next.energy-target)+.48*random.nextDouble();
                if(prev!=null){
                    cost+=(boundary?.25:.62)*Math.abs(next.energy-prev.energy);
                    if(next.id.equals(prev.id))cost+=8;
                    if(!next.artist.isEmpty()){
                        if(prev.artist.equals(next.artist))cost+=4;
                        else for(int k=Math.max(0,i-4);k<i-1;k++){
                            if(pool[k].artist.equals(next.artist)){cost+=.62;break;}
                        }
                    }
                    if(!next.genre.isEmpty()&&next.genre.equals(prev.genre))cost+=boundary||run?.34:-.34;
                    if(prev.bpm>0&&next.bpm>0){
                        double d=Math.abs(Math.log(prev.bpm/next.bpm)/Math.log(2));
                        cost+=Math.min(1,Math.abs(d-Math.rint(d))*3)*(boundary?.22:.67);
                    }
                }
                if(forced!=null&&!next.artist.isEmpty()&&next.artist.equals(forced.artist))cost+=2;
                if(cost<best){best=cost;pick=j;}
            }
            if(i!=pick){
                Song swap=pool[i];pool[i]=pool[pick];pool[pick]=swap;
                Collections.swap(ids,slot,pick+base);
            }
        }
    }
}
