package es.ivsu.ondia;

import org.json.JSONArray;
import org.json.JSONObject;

/** Prueba los contratos reales del guionista, sin abrir conexiones. */
public final class BridgePrompt {
    private static JSONObject response(String line){
        JSONObject part=new JSONObject().put("type","output_text").put("text",line);
        JSONObject message=new JSONObject().put("type","message").put("content",new JSONArray().put(part));
        return new JSONObject().put("status","completed").put("output",new JSONArray().put(message));
    }
    public static void main(String[] args) throws Exception {
        JSONObject data=new JSONObject().put("outro",true).put("moment","now").put("kind","short")
                .put("current",new JSONObject().put("artist","Aurora").put("title","Empieza aquí"))
                .put("upcoming",new JSONObject().put("title","Previsión caducada")).put("research",true)
                .put("soul","Tono cercano. Sin chistes.").put("length","long");
        JSONObject info=DirectVoice.context(data);
        JSONObject request=DirectVoice.request(info,"Cercano");
        assert "outro".equals(info.getString("moment")) && "short".equals(info.getString("length"));
        assert info.isNull("upcoming") && !request.has("tools");
        assert request.getString("instructions").contains("está terminando");
        assert !request.getString("instructions").contains("aún no ha empezado");
        assert !request.getString("input").contains("caducada");
        assert request.getString("input").contains("Sin chistes");
        String good="Ahí queda Empieza aquí.";
        assert DirectVoice.extract(response(good),info).getString("text").equals(good);
        for(String bad:new String[]{"Te dejo con Sol.","Ahora llega el grupo Nube.","La siguiente es Luna."}){
            try{
                DirectVoice.extract(response(bad),info);
                throw new AssertionError("El guionista aceptó una presentación nueva");
            }catch(DirectVoice.Failure expected){}
        }
        System.out.println("OK · instrucciones y validación de enlaces para cola privada");
    }
}
