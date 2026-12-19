package es.ivsu.ondia;

import org.json.*;
import java.util.*;
import es.ivsu.ondia.RadioDJ.Song;
import es.ivsu.ondia.RadioDJ.Policy;

/** Cruza decisiones de cola, política de voz y uso del archivo local. */
public class TestEmission {
    private static void require(boolean ok) {
        if(!ok)throw new AssertionError();
    }
    public static void main(String[] args) throws Exception {
        Random random=new Random(14);
        JSONObject music=new JSONObject().put("id","a1").put("artist","La Banda").put("title","Mañana");
        JSONObject slot=new JSONObject().put("label","heavy metal").put("reason","genre").put("count",3);
        Song normal=new Song(music), head=new Song(music.put("inBlocks",true).put("block",slot));
        music.remove("block");
        Song middle=new Song(music);
        require(!Song.sameSlot(head,middle) && !Song.sameSlot(middle,normal));
        require(Song.sameSlot(middle,new Song(music)));
        require(((JSONObject)Song.json(head)).length()==3);
        for(String mode:new String[]{"smart","random","fixed"}){
            Policy p=new Policy(random);
            p.configure(mode,1,1,1,true);
            for(int i=0;i<42;i++){
                Song start=i%3==0?head:middle;
                boolean talk=p.due(null,start);
                require(talk==(i%3==0));
                require(talk==p.due(null,start));
                p.add(220000);
                if(talk)p.heard(220000);
            }
        }
        JSONObject group=new JSONObject().put("artist","la banda").put("sourceUrl","https://example.com/1").put("fact","Primera ficha.");
        JSONObject track=new JSONObject(group.toString()).put("title","Manana").put("fact","Segunda ficha.");
        JSONObject wrong=new JSONObject(group.toString()).put("title","Otro tema").put("fact","Tercera ficha.");
        Stories notes=new Stories(new JSONArray().put(group).put(track).put(wrong));
        require(notes.find(new Song(new JSONObject().put("artist","Otra Banda")),random)==null);
        require(notes.find(normal,random)==track);
        require(notes.find(normal,random)==track);
        notes.heard(track);
        require(notes.find(normal,random)==group);
        notes.heard(group);
        require(notes.find(normal,random)==null);
        System.out.println("OK · Cabeceras de tanda, privacidad, coincidencia de historias y memoria.");
    }
}
