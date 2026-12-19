package es.ivsu.ondia;
import org.json.*;
class Net {
 static JSONObject post(String url,String token,String path,JSONObject body){return Robot.online("openai",body);}
}
