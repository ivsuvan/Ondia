package es.ivsu.ondia;
import java.util.*;
import org.json.*;
class LyricDesk {
    int version;
    String translationSource(String id){return "Texto de prueba";}
    int translationVersion(){return version;}
}
class CollectionStore {
    static void put(JSONObject obj,String key,Object value){obj.put(key,value);}
}
class TripPlan {
    int expected;
    String planner;
    List<String> preview;
    Map<String,JSONObject> library;
    static BitSet checkTurns(JSONArray unused,int size){throw new AssertionError();}
    static JSONArray indices(BitSet unused){throw new AssertionError();}
}
