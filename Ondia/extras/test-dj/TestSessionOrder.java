package es.ivsu.ondia;

import java.util.*;
import org.json.*;

public class TestSessionOrder {
    private static int checks;
    private static void check(boolean ok,String text){
        checks++;
        if(!ok)throw new AssertionError(text);
    }
    static Map<String,Integer> bag(List<String> ids){
        Map<String,Integer> values=new HashMap<>();
        for(String id:ids)values.put(id,values.getOrDefault(id,0)+1);
        return values;
    }
    static List<String> ids(String... values){return new ArrayList<>(Arrays.asList(values));}
    static void timeline(){
        check(SessionOrder.mood(0,0).isEmpty(),"Cola vacía");
        String[] phases={"Apertura","Subida","Cima","Respiro","Cierre"};
        int[] at={0,4,9,13,16};
        for(int i=0;i<5;i++){
            check(phases[i].equals(SessionOrder.mood(at[i],20)),"Tramo corto");
            check(phases[i].equals(SessionOrder.mood(400+at[i],500)),"Tramo largo");
        }
        for(int n=1;n<200;n++){
            for(int i=0;i<n;i++){
                double value=SessionOrder.target(i,n);
                check(value>=0&&value<=1,"Energía objetivo");
            }
        }
    }
    static void shape() throws Exception{
        String[] styles={"ambient","jazz","hip-hop","house","heavy metal"};
        int[] bpm={74,92,110,126,151};
        Map<String,JSONObject> tracks=new LinkedHashMap<>();
        for(int i=0;i<500;i++){
            String id="t"+i;
            tracks.put(id,new JSONObject().put("id",id).put("artist","Grupo "+(i%28))
                .put("genre",styles[i%5]).put("bpm",bpm[i%5]));
        }
        List<String> first=null;
        for(int seed=0;seed<20;seed++){
            List<String> queue=new ArrayList<>(tracks.keySet());
            Collections.shuffle(queue,new Random(seed));
            SessionOrder order=new SessionOrder(new Random(seed));
            int[] reads={0};
            order.arrange(queue,0,40,tracks,null,id->null,t->{reads[0]++;return 0;});
            check(reads[0]<=104,"Trabajo inicial acotado");
            for(int i=8;i<360;i+=8){
                List<String> past=new ArrayList<>(queue.subList(0,i+13));
                order.arrange(queue,i+13,20,tracks,null,id->null,t->0);
                check(past.equals(queue.subList(0,i+13)),"Respetar pista actual, historial y previsión de 12 canciones");
            }
            if(first==null)first=new ArrayList<>(queue.subList(0,20));
            else check(!first.equals(queue.subList(0,20)),"Variación entre semillas");
            double opening=0,peak=0,recovery=0;
            for(int i=0;i<360;i++){
                String id=queue.get(i);
                JSONObject song=tracks.get(id);
                if(i>0)check(!song.getString("artist").equals(tracks.get(queue.get(i-1)).getString("artist")),"No repetir artista seguido");
                double tempo=song.getDouble("bpm");
                switch(SessionOrder.mood(i,queue.size())){
                    case "Apertura":opening+=tempo/72;break;
                    case "Cima":peak+=tempo/72;break;
                    case "Respiro":recovery+=tempo/54;break;
                }
            }
            check(peak>opening+22&&peak>recovery+10,"Evolución de la energía por fases");
            List<String> kept=new ArrayList<>(queue.subList(0,101));
            List<String> rest=new ArrayList<>(queue.subList(184,queue.size()));
            order.arrange(queue,101,20,tracks,null,id->null,t->0);
            check(queue.subList(0,101).equals(kept)&&queue.subList(184,queue.size()).equals(rest),"Salto a otro tramo");
            check(tracks.size()==queue.size()&&new HashSet<>(queue).equals(tracks.keySet()),"Conservar las canciones");
        }
    }
    static void ignoreTags()throws Exception{
        Map<String,JSONObject> tracks=new LinkedHashMap<>();
        Map<String,Double> measured=new HashMap<>();
        for(int i=0;i<60;i++){
            String id="t"+i;
            tracks.put(id,new JSONObject().put("id",id));
            measured.put(id,i%2==0?81d:162d);
        }
        List<String> none=new ArrayList<>(tracks.keySet()),tagged=new ArrayList<>(none),nativeTempo=new ArrayList<>(none);
        new SessionOrder(new Random(5)).arrange(none,0,40,tracks,null,id->null,s->0);
        for(String id:tracks.keySet())tracks.get(id).put("bpm",measured.get(id));
        new SessionOrder(new Random(5)).arrange(tagged,0,40,tracks,null,id->null,s->0);
        check(none.equals(tagged),"Ignorar etiquetas BPM si aún no hay mediciones del audio");
        new SessionOrder(new Random(5)).arrange(nativeTempo,0,40,tracks,null,id->null,s->measured.get(s.optString("id")));
        check(!none.equals(nativeTempo),"Usar mediciones del audio para ordenar la cola");
    }
    static void pins(){
        SessionOrder order=new SessionOrder(new Random(1));
        List<String> queue=ids("a","b","c","d","c","e");
        Map<String,Integer> bag=bag(queue);
        int index=order.move(queue,1,5,0);
        check(index==2&&queue.equals(ids("e","a","b","c","d","c")),"Arrastre real hacia atrás");
        check(order.pinned(0),"Solicitud fijada");
        index=order.move(queue,index,0,3);
        check(index==1&&queue.equals(ids("a","b","c","e","d","c")),"Arrastre real hacia delante");
        check(!order.pinned(0)&&order.pinned(3),"Desplazar solicitudes");
        order.insert(2,true);queue.add(2,"d");
        check(order.pinned(2)&&order.pinned(4),"Poner a continuación");
        JSONArray saved=order.save();
        order.clear();order.load(saved,queue.size());
        check(order.pinned(2)&&order.pinned(4),"Fijaciones tras reiniciar");
        for(int n=0;n<21;n++){
            order.arrange(queue,2,20,Collections.emptyMap(),null,id->null,t->0);
            check(queue.get(2).equals("d")&&queue.get(4).equals("e"),"Respetar peticiones manuales");
            check(queue.get(index).equals("b"),"Conservar reproducción");
        }
        queue.remove(2);order.remove(2);
        check(order.pinned(3)&&bag.equals(bag(queue)),"No perder temas duplicados");
        index=order.retain(queue,index,new HashSet<>(ids("b","c","e")));
        check(index==0&&queue.get(index).equals("b")&&order.pinned(queue.indexOf("e")),"Renovación de catálogo");
        queue=ids("a","z","b","z","e");order.clear();
        index=order.retain(queue,3,new HashSet<>(ids("a","z","e")));
        check(index==2&&queue.get(index).equals("z"),"Mantener copia exacta en curso");
    }
    static void refresh(){
        List<String> queue=ids("a","b","c","d","e");
        List<String> original=new ArrayList<>(queue);
        Set<String> live=new HashSet<>(ids("a","b","c","d","e","f"));
        SessionOrder order=new SessionOrder(new Random(2));
        order.insert(2,true);queue.add(2,"f");original.add("f");
        JSONArray before=new JSONArray(ids("a","b","c","d","e"));
        JSONArray after=new JSONArray(ids("d","e","f","x"));
        check(order.refresh(queue,original,1,before,after,live),"Detectar edición");
        check(queue.equals(ids("a","b","f","d","e","f")),"Retener historial y petición al editar lista");
        check(bag(queue).equals(bag(original)),"Mantener orden de referencia");
        check(!order.refresh(queue,original,1,after,after,live),"Actualización sin cambios");
        check(order.refresh(queue,original,1,after,new JSONArray(),live),"Vaciar lista");
        check(queue.equals(ids("a","b","f"))&&order.pinned(2),"Vaciar sin interrumpir ni perder peticiones");
    }
    public static void main(String[] args)throws Exception{
        timeline();shape();ignoreTags();pins();refresh();
        System.out.println("OK · "+checks+" comprobaciones de energía, saltos, listas, orden y peticiones.");
    }
}
