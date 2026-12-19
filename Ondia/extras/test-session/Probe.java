package es.ivsu.ondia;
import java.util.*;
import org.json.*;

class RadioDJ {static final int LOOKAHEAD=12;}
class BeatIndex {
    double tempo(JSONObject song){return 0;}
    static class Grid {double bpm;}
    Grid grid(JSONObject song,boolean tail){return null;}
}
public class Probe {
    private final SessionOrder order=new SessionOrder(new Random(91));
    private final ArrayList<String> queue=new ArrayList<>(),original=new ArrayList<>();
    private final Map<String,JSONObject> tracks=new HashMap<>();
    private final Map<String,String> overrides=new HashMap<>();
    private final BeatIndex beats=new BeatIndex();
    private final JSONObject options=new JSONObject();
    private final Probe store=this,energy=this,dj=this,cross=this;
    private final Probe sourceBrowser=this;
    private void changed(){}
    private String playlist="";
    private Object trip;
    private boolean shuffle;
    private JSONObject shelves=new JSONObject(),blocks=new JSONObject(),saved,last;
    private int index,repeat,position,plans,rejected;
    private String label(String id){return null;}
    private void setShelves(JSONObject value){shelves=value;}
    private void emit(String event,JSONObject q){last=q;}
    private void saveQueue(JSONObject value){saved=value;}
    private void savePosition(int ms){}
    private void state(){}
    private void status(){}
    private void msg(String text){}
    private void planDJ(){plans++;}
    private void discardAhead(){rejected++;}
    private void readLikes(){}
    private boolean adopt(){return false;}
    private int following(){return index+1;}
    private void clearBlocks(){blocks=new JSONObject();}
    private void switchTo(int i){index=i;extendSession();saveQueue();planDJ();}
    static void put(JSONObject o,String k,Object v){o.put(k,v);}
    // @METHODS
    private void act(String name,JSONObject cmd){
        int i=cmd.optInt("index",-1);
        String id=cmd.optString("id");
        switch(name){
            // @ACTIONS
            default:throw new AssertionError("Acción desconocida");
        }
        List<String> ref=new ArrayList<>(original),out=new ArrayList<>(queue);
        Collections.sort(ref);Collections.sort(out);
        check(ref.equals(out),"Conservar ocurrencias");
        check(last.getInt("index")==index&&last.getJSONArray("ids").getString(index).equals(queue.get(index)),"Cola coherente");
    }
    private static int checks;
    private static void check(boolean v,String text){checks++;if(!v)throw new AssertionError(text);}
    private JSONObject list(JSONArray ids){return new JSONObject().put("ids",ids);}
    private void run(){
        JSONArray ids=new JSONArray();
        for(int i=0;i<200;i++){
            String id="c"+i;
            tracks.put(id,new JSONObject().put("id",id).put("artist","a"+i%15).put("bpm",70+i%90));
            if(i<180)ids.put(id);
        }
        shelves.put("lists",new JSONArray().put(list(new JSONArray())).put(list(ids)));
        act("play",list(ids).put("id","c18").put("playlist","list-1"));
        check(index==18&&sessionMood().isEmpty(),"Arranque explícito");
        List<String> history=new ArrayList<>(queue.subList(0,index+1));
        act("shuffle",new JSONObject());
        check(shuffle&&!sessionMood().isEmpty()&&queue.subList(0,index+1).equals(history),"Conservar la escucha anterior");
        act("enqueue",new JSONObject().put("soon",true).put("id","c180"));
        check(queue.get(index+1).equals("c180"),"Petición inmediata");
        act("enqueue",new JSONObject().put("id","c181"));
        check(queue.get(queue.size()-1).equals("c181"),"Petición al final");
        String active=queue.get(index),drag=queue.get(82);
        act("move",new JSONObject().put("id",drag).put("index",82).put("to",21));
        check(queue.get(21).equals(drag)&&active.equals(queue.get(index)),"Arrastrar una canción");
        int previous=plans;
        act("move",new JSONObject().put("id","c195").put("index",82).put("to",21));
        check(previous==plans,"Ignorar evento antiguo");
        act("remove",new JSONObject().put("index",3));
        check(queue.get(20).equals(drag)&&queue.get(index+1).equals("c180"),"Actualizar posiciones");
        List<String> before=new ArrayList<>(queue.subList(0,69));
        String jump=queue.get(68);
        act("jump",new JSONObject().put("index",70).put("id",jump));
        check(index==68&&queue.subList(0,69).equals(before),"Saltar al ID de la carátula y mantener el historial");
        check(queue.get(queue.size()-1).equals("c181")&&rejected>=2,"Conservar petición y renovar el guion");
        JSONArray rows=new JSONArray().put(list(ids));
        shelves(new JSONObject().put("lists",rows),0);
        check("list-0".equals(playlist),"Cambiar índice de lista activa");
        String removed=queue.get(93);
        JSONArray changed=new JSONArray();
        for(int i=0;i<ids.length();i++)if(!removed.equals(ids.getString(i)))changed.put(ids.getString(i));
        changed.put("c188");
        shelves(new JSONObject().put("lists",new JSONArray().put(list(changed))),-1);
        check(!queue.contains(removed)&&queue.contains("c188")&&queue.get(index).equals(jump),"Cambiar una lista sin cortar la canción");
        check(saved.optString("playlist").equals(playlist)&&saved.getJSONArray("pins").length()>0,"Guardar estado");
        shelves(new JSONObject().put("lists",new JSONArray()),0);
        check(playlist.isEmpty()&&queue.get(index).equals(jump),"Eliminar lista durante reproducción");
        act("shuffle",new JSONObject());
        check(!shuffle&&queue.get(index).equals(jump),"Restaurar orden");
        options.put("djShuffle",false);
        act("play",list(ids).put("mix",true));
        check(sessionMood().isEmpty()&&shuffle,"Aleatorio convencional");
        List<String> fixed=new ArrayList<>(queue);
        act("jump",new JSONObject().put("index",94));
        check(queue.equals(fixed),"Sin planificación en modo convencional");
        System.out.println("OK · "+checks+" comprobaciones de cola del servicio, arrastre, listas y saltos.");
    }
    public static void main(String[] args){new Probe().run();}
}
