package es.ivsu.ondia;

import android.content.Context;
import org.json.*;
import java.util.*;
import java.nio.charset.StandardCharsets;
import java.text.Normalizer;

/** Datos de la edición incluida. La coincidencia de intérprete es exacta
 * y los datos sobre una grabación exigen además el título correspondiente. */
final class Stories {
    private final Map<String,List<JSONObject>> byArtist=new HashMap<>();
    private final Set<String> used=new HashSet<>();
    private static String key(String s){
        return Normalizer.normalize(s.toLowerCase(Locale.ROOT),Normalizer.Form.NFD)
                .replaceAll("\\p{M}+","").replaceAll("[\\p{Z}\\s]+"," ").trim();
    }
    Stories(Context context){
        try {
            read(new JSONArray(new String(Net.read(context.getAssets().open("stories.json"),500000),StandardCharsets.UTF_8)));
        }catch(Exception ignored){}
        String[] facts={
            "La luz del patio dura justo un minuto. Y en ese minuto caben ochenta y cuatro pulsos. El gato de la portada no parece tener intención de contarlos.",
            "Kilómetro azul va a ciento ocho pulsaciones por minuto. Y el viaje se nos acaba antes del minuto. A ver dónde nos da tiempo a llegar.",
            "De los tres temas de muestra, Sal en el aire es el que lleva el pulso más rápido. Ciento veintidós por minuto."
        };
        for(int i=0;i<facts.length;i++)try{
            byArtist.put("#d"+(i+1),Collections.singletonList(new JSONObject().put("fact",facts[i])));
        }catch(Exception ignored){}
    }
    Stories(JSONArray input) throws JSONException {read(input);}
    private void read(JSONArray rows) throws JSONException {
        for(int i=0;i<rows.length();i++){
            JSONObject row=rows.getJSONObject(i);
            String a=key(row.getString("artist"));
            if(!a.isEmpty() && !row.optString("fact").isEmpty() && row.optString("sourceUrl").startsWith("https://"))
                byArtist.computeIfAbsent(a,x->new ArrayList<>()).add(row);
        }
    }
    JSONObject find(RadioDJ.Song song,Random random){
        if(song==null)return null;
        List<JSONObject> all=byArtist.get(song.demo?"#"+song.id:key(song.artist));
        if(all==null)return null;
        JSONObject best=null;int hits=0,priority=0;
        String t=key(song.title);
        for(JSONObject row:all){
            if(used.contains(row.optString("fact")))continue;
            String title=key(row.optString("title",""));
            int score=title.isEmpty()?1:title.equals(t)?2:0;
            if(score==0 || score<priority)continue;
            if(score>priority){hits=0;priority=score;}
            if(random.nextInt(++hits)==0)best=row;
        }
        return best;
    }
    void heard(JSONObject fact){if(fact!=null)used.add(fact.optString("fact"));}
}
