package es.ivsu.ondia;

import java.io.IOException;
import java.util.*;
import org.json.*;
import static es.ivsu.ondia.CollectionStore.put;

/** Misma secuencia para la vista previa y la descarga. Solo se cuenta música.
 * La cobertura se calcula descontando el tiempo en que suenan dos pistas. */
final class TripPlan {
    static final int LIMIT=4096;
    static final long HOUR=3600000L, RESERVE=64L<<20;
    final String token=UUID.randomUUID().toString(),source;
    final long seed,target;
    final int hours;
    final boolean dj;
    final Map<String,JSONObject> library;
    final ArrayList<String> order=new ArrayList<>();
    final HashMap<Integer,JSONObject> labels=new HashMap<>();
    final ArrayList<String> preview=new ArrayList<>();
    final String mode;
    final int interval,min,max;
    private BitSet selected=new BitSet();
    String planner="";
    int expected;
    long estimate,estimatedMs,overlapMs;
    private final int mixMs,mixLimit,speed,slowest;
    int unique;
    private static long duration(JSONObject t){
        long ms=t.optLong("duration");
        return ms>0?ms:210000;
    }

    // No contar como tiempo extra la ralentización opcional. Así también queda
    // cubierta la duración original si la salida ignora PlaybackParams.
    private long playingTime(long ms){
        return speed==100?ms:(long)Math.floor(ms*(100.0/speed));
    }

    /** Cota por transición antes de conocer la fase o los BPM. El motor limita
     * el cruce al tercio de cada archivo y devuelve la velocidad a su valor
     * habitual durante 4 s. Reservar también esa posible aceleración. Aunque
     * haya DJ, se puede quitar una voz al revisar el plan o fallar al grabar. */
    private long overlap(String previous,String current,long out,long in){
        if(mixMs==0 || previous==null || previous.equals(current))return 0;
        // A velocidad reducida también algunos clips cortos admiten el cruce.
        if(out*100.0<3*1800L*slowest || in*10000.0<3*1800L*slowest*(100-mixLimit))return 0;
        long from=Math.min(mixMs,(playingTime(out)+2)/3);
        long to=(playingTime(in)+2)/3;
        long entry=Math.min(to,(from*(100+mixLimit)+99)/100);
        // Si solo cabe una entrada ralentizada, no se puede perder más tiempo
        // al recuperar el tempo. En los demás casos redondear hacia arriba.
        long recovery=to<=1800?0:(4000L*mixLimit+99+mixLimit)/(100+mixLimit);
        return entry+recovery+24; // Margen de disparo y redondeo del reproductor.
    }
    TripPlan(Map<String,JSONObject> library,List<String> queue,int current,JSONObject blocks,
             Set<String> fav,Map<String,String> styles,JSONObject options,String source,int hours,boolean dj)
            throws IOException {
        this(library,queue,current,blocks,fav,styles,options,source,hours,dj,new Random().nextLong());
    }
    TripPlan(Map<String,JSONObject> library,List<String> queue,int current,JSONObject blocks,
             Set<String> fav,Map<String,String> styles,JSONObject options,String source,int hours,boolean dj,long seed)
            throws IOException {
        if(hours<1||hours>24)throw new IOException("Elige entre 1 y 24 horas.");
        this.seed=seed;
        mode=options.optString("mode","smart");
        interval=options.optInt("interval",3);min=options.optInt("min",2);max=options.optInt("max",5);
        if(!Arrays.asList("smart","fixed","random").contains(mode)||interval<1||interval>12
                ||min<1||max>12||max<min)throw new IOException("Revisa la frecuencia de las intervenciones.");
        this.hours=hours;this.source=source;this.library=library;this.dj=dj;
        // Congelar las preferencias de la revisión. El pedido nunca vuelve a
        // generar el plan de voces en función de las duraciones ya descargadas.
        boolean mix=options.optBoolean("beatMix",false);
        int seconds=options.optInt("mixSeconds",8),limit=options.optInt("mixLimit",8);
        mixMs=mix?1000*(seconds==4||seconds==12||seconds==16?seconds:8):0;
        mixLimit=limit==4||limit==12?limit:8;
        int requested=mix?Math.max(80,Math.min(125,options.optInt("speed",100))):100;
        speed=Math.max(100,requested);slowest=Math.min(100,requested);
        target=HOUR*hours;
        if("queue".equals(source)){
            // Incluir primero lo que queda de la cola, con sus tandas.
            for(int i=0;i<queue.size();i++){
                int position=(current+i)%queue.size();
                String id=queue.get(position);
                if(!library.containsKey(id))continue;
                JSONObject label=blocks.optJSONObject(Integer.toString(position));
                if(label!=null)labels.put(order.size(),label);
                order.add(id);
            }
        }else if("library".equals(source)||"fav".equals(source)){
            ArrayList<String> ids=new ArrayList<>();
            for(Map.Entry<String,JSONObject> e:library.entrySet()){
                if("fav".equals(source)){if(!fav.contains(e.getKey()))continue;}
                else if("demo".equals(e.getValue().optString("src")))continue;
                ids.add(e.getKey());
            }
            if(ids.isEmpty()&&"library".equals(source))ids.addAll(library.keySet());
            if(ids.size()<2)order.addAll(ids);
            else{
                // Aplicar la misma mezcla por estilos y separación de artistas que en la radio.
                Random rng=new Random(seed);
                Collections.shuffle(ids,rng);
                for(Blocks.Run run:Blocks.build(ids,library,styles,options.optInt("tanda",0),"",rng,options.optString("grouping","blend")))
                    order.addAll(run.ids);
            }
        }
        if(order.isEmpty())throw new IOException("fav".equals(source)?"Añade canciones a Favoritas para usarlas en el viaje.":"No hay canciones disponibles en esta selección.");
        Set<String> used=new HashSet<>();
        String previous=null;
        long previousMs=0;
        for(int i=0;estimatedMs<target;i++){
            if(i>=LIMIT)throw tooShort();
            String id=order.get(i%order.size());
            preview.add(id);
            JSONObject t=library.get(id);
            long ms=duration(t);
            long discount=overlap(previous,id,previousMs,ms);
            estimatedMs+=playingTime(ms)-discount;
            overlapMs+=discount;
            previous=id;previousMs=ms;
            // Solo una copia de música aunque aparezca varias veces.
            if(used.add(id)){
                long bytes=t.optLong("size");
                estimate+=(bytes>0?bytes:ms*32L)+96*1024;
            }
        }
        unique=used.size();
    }

    private static IOException tooShort(){
        return new IOException("Hay demasiados fragmentos cortos. Prueba con menos horas u otra selección.");
    }
    // El DJ recibe únicamente datos musicales, nunca la ruta descargada ni credenciales.
    static JSONArray program(List<String> ids,Map<String,JSONObject> library,Map<Integer,JSONObject> labels){
        JSONArray out=new JSONArray();
        for(int i=0;i<ids.size();i++){
            JSONObject row=new JSONObject(),t=library.get(ids.get(i));
            for(String key:new String[]{"id","title","artist","album","genre","trackNumber","duration","src"})
                put(row,key,t.opt(key));
            if(!labels.isEmpty()){
                put(row,"inBlocks",true);
                JSONObject label=labels.get(i);
                if(label!=null){
                    JSONObject copy=new JSONObject();
                    put(copy,"count",Math.min(ids.size()-i,label.optInt("count",1)));
                    put(copy,"label",label.optString("label"));put(copy,"reason",label.optString("reason"));
                    put(row,"block",copy);
                }
            }
            out.put(row);
        }
        return out;
    }
    void frequency(JSONObject options){
        put(options,"mode",mode);put(options,"interval",interval);
        put(options,"min",min);put(options,"max",max);
    }
    static JSONArray indices(BitSet turns){
        JSONArray out=new JSONArray();
        for(int i=turns.nextSetBit(0);i>=0;i=turns.nextSetBit(i+1))out.put(i);
        return out;
    }
    static BitSet checkTurns(JSONArray turns,int size)throws IOException{
        String error="Revisa las canciones marcadas para el DJ.";
        if(turns==null||turns.length()>size)throw new IOException(error);
        BitSet set=new BitSet(size);
        for(int n=0;n<turns.length();n++){
            Object raw=turns.opt(n);
            if(!(raw instanceof Number))throw new IOException(error);
            int i=((Number)raw).intValue();
            if(i<0||i>=size||((Number)raw).doubleValue()!=i||set.get(i))throw new IOException(error);
            set.set(i);
        }
        return set;
    }
    void confirm(JSONObject cmd)throws IOException{
        if(cmd.has("turns"))selected=checkTurns(cmd.optJSONArray("turns"),dj?preview.size():0);
        expected=selected.cardinality();
    }
    private static String display(String s){return s.length()<=112?s:s.substring(0,111)+"…";}
    JSONObject estimate(JSONObject settings,long free){
        JSONObject timing=new JSONObject();
        frequency(timing);put(timing,"enabled",dj);
        // Las tandas aportan contexto al guion. El usuario decide dónde habrá voz,
        // incluso si la cola ya traía sus propias cabeceras.
        selected=dj?RadioDJ.tripTurns(timing,program(preview,library,Collections.emptyMap()),seed):new BitSet();
        expected=selected.cardinality();
        planner=dj&&"smart".equals(mode)?TripSuggestion.provider(settings):"";
        String id=settings.optString("engine","android");
        boolean paid=false;
        String engine;
        switch(id){
            case "grok":engine="Grok";paid=true;break;
            case "gemini":engine="Gemini";paid=true;break;
            case "eleven":engine="ElevenLabs";paid=true;break;
            case "direct":case "openai":engine="OpenAI";paid=true;break;
            case "magnific":engine="Magnific";paid=true;break;
            case "studio":engine="Estudio de voces";paid=true;break;
            case "omni":engine="OmniVoice";break;
            case "piper":engine="Piper";break;
            case "kokoro":engine="Kokoro";break;
            default:engine="Android";break;
        }
        JSONObject a=new JSONObject();
        put(a,"hours",hours);put(a,"source",source);put(a,"dj",dj);put(a,"tracks",preview.size());put(a,"unique",unique);
        put(a,"duration",estimatedMs);put(a,"repeat",unique<preview.size());put(a,"expected",expected);
        put(a,"overlapMs",overlapMs);
        long clipBytes=(paid?384L:896L)*1024L;
        put(a,"size",estimate+expected*clipBytes);put(a,"clipBytes",clipBytes);put(a,"free",free);
        put(a,"paid",dj&&(paid||!TripSuggestion.provider(settings).isEmpty()));put(a,"engine",engine);put(a,"token",token);
        frequency(a);
        if(dj){
            JSONArray playlist=new JSONArray();
            for(String key:preview){
                JSONObject song=library.get(key),row=new JSONObject();
                put(row,"title",display(song.optString("title")));put(row,"artist",display(song.optString("artist")));
                playlist.put(row);
            }
            put(a,"playlist",playlist);put(a,"turns",indices(selected));put(a,"planner",planner);
        }
        if(free<=RESERVE)put(a,"error","Libera espacio en el móvil para guardar la sesión.");
        return a;
    }

    interface Copy {
        // null indica que una pista aislada no está disponible en su origen.
        JSONObject fetch(JSONObject track,int number,long ms) throws IOException;
    }
    static final class Result {
        final LinkedHashMap<String,JSONObject> songs=new LinkedHashMap<>();
        final ArrayList<String> ids=new ArrayList<>();
        final Map<Integer,JSONObject> blocks=new HashMap<>();
        final JSONArray turns=new JSONArray();
        long ms,overlapMs;
        int skipped;
        JSONArray tracks(){return program(ids,songs,blocks);}
    }
    Result download(Copy copy)throws IOException {
        Result r=new Result();
        HashSet<String> failed=new HashSet<>();
        int number=0,misses=0,available=new HashSet<>(order).size();
        String previous=null;
        long previousMs=0;
        for(int cursor=0;r.ms<target;cursor++){
            if(Thread.currentThread().isInterrupted())throw new IOException("Preparación cancelada.");
            if(r.ids.size()>=LIMIT)throw tooShort();
            int pos=cursor%order.size();
            String id=order.get(pos);
            if(failed.contains(id))continue;
            JSONObject t=r.songs.get(id);
            if(t==null){
                t=copy.fetch(library.get(id),number++,r.ms);
                if(t==null||t.optLong("duration")<=0){
                    failed.add(id);r.skipped++;
                    if(++misses>=5 || failed.size()==available)
                        throw new IOException("No se pudieron copiar las canciones. Comprueba la red y el acceso a la música.");
                    continue;
                }
                r.songs.put(id,t);misses=0;
            }
            if(labels.containsKey(pos))r.blocks.put(r.ids.size(),labels.get(pos));
            // Conservar la aparición elegida, también al repetir el mismo tema.
            // Al faltar una pista su voz se omite, nunca pasa a la siguiente.
            if(selected.get(cursor))r.turns.put(r.ids.size());
            r.ids.add(id);
            long ms=t.optLong("duration");
            long discount=overlap(previous,id,previousMs,ms);
            r.ms+=playingTime(ms)-discount;
            r.overlapMs+=discount;
            previous=id;previousMs=ms;
        }
        if(r.skipped>0)r.blocks.clear();
        // Evitar una tanda a medias al terminar la sesión.
        for(Map.Entry<Integer,JSONObject> e:new ArrayList<>(r.blocks.entrySet())){
            if(e.getKey()+e.getValue().optInt("count")>r.ids.size()){
                JSONObject label=CollectionStore.parse(e.getValue().toString());
                put(label,"count",r.ids.size()-e.getKey());r.blocks.put(e.getKey(),label);
            }
        }
        return r;
    }
}
