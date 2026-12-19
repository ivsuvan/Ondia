package es.ivsu.ondia;

import java.io.*;
import java.net.*;
import java.nio.charset.StandardCharsets;
import java.security.cert.Certificate;
import java.util.*;
import javax.net.ssl.HttpsURLConnection;
import org.json.*;

/** La planificación no toca las APIs de voz. Las dos APIs de texto son simulaciones en memoria. */
public final class TestTripPlanning {
    static int checks,calls;
    static final String TEXT="solo-texto-prueba", AUDIO="solo-audio-prueba";
    static final long SPACE=10000000000L;
    static final Map<String,JSONObject> lib=new LinkedHashMap<>();
    static final List<String> ids=Arrays.asList("a","b","c","d");
    static void ok(boolean expr,String note){
        checks++;if(!expr)throw new AssertionError(note);
    }
    interface Action {void exec()throws Exception;}
    static void reject(Action work)throws Exception{
        try{work.exec();throw new AssertionError("Aceptó un plan no válido");}
        catch(IOException|JSONException good){checks++;}
    }
    static JSONObject options(String mode,int n)throws Exception{
        return new JSONObject().put("mode",mode).put("interval",n).put("min",2).put("max",5)
                .put("engine","eleven").put("_eleven",AUDIO).put("elevenWriter","openai")
                .put("_session",TEXT).put("token","dato-reservado").put("soul","nota privada del oyente");
    }
    static TripPlan plan(JSONObject cfg,boolean enabled)throws Exception{
        JSONObject groups=new JSONObject().put("0",new JSONObject().put("label","pop").put("count",4));
        return new TripPlan(lib,ids,0,groups,Collections.emptySet(),Collections.emptyMap(),cfg,"queue",2,enabled,12L);
    }
    static void freq()throws Exception{
        for(int n=1;n<=12;n++){
            JSONObject cfg=options("fixed",n);
            TripPlan p=plan(cfg,true);
            JSONObject info=p.estimate(cfg,SPACE);
            JSONArray turns=info.getJSONArray("turns");
            ok(info.getJSONArray("playlist").length()==24&&turns.length()==(24+n-1)/n,"cantidad antes de descargar");
            for(int i=0;i<turns.length();i++)ok(turns.getInt(i)==i*n,"la tanda no altera el intervalo");
            ok(!info.toString().contains(TEXT)&&!info.toString().contains(AUDIO)&&!info.has("soul"),"revisión sin claves ni nota");
            ok(info.getString("planner").isEmpty(),"fijo no pide IA");
        }
        JSONObject cfg=options("random",2);
        TripPlan p=plan(cfg,true);
        JSONArray t=p.estimate(cfg,SPACE).getJSONArray("turns");
        ok(t.toString().equals(plan(cfg,true).estimate(cfg,SPACE).getJSONArray("turns").toString()),"sin tirada extra");
        for(int i=1;i<t.length();i++){
            int gap=t.getInt(i)-t.getInt(i-1);ok(gap>=2&&gap<=5,"rango");
        }
        JSONObject local=options("smart",4).put("elevenWriter","local");
        TripPlan q=plan(local,true);
        JSONObject smart=q.estimate(local,SPACE);
        ok(smart.getInt("expected")>0&&smart.getString("planner").isEmpty(),"automático sin credenciales de red");
        ok(!smart.getJSONArray("turns").toString().equals("[0,4,8,12,16,20]"),"decisiones del DJ, no cabeceras");
        TripPlan silent=plan(cfg,false);
        ok(!silent.estimate(cfg,SPACE).has("playlist")&&silent.expected==0,"solo música");
        reject(()->silent.confirm(new JSONObject().put("turns",new JSONArray("[0]"))));
        reject(()->plan(options("fixed",13),true));
        reject(()->plan(options("random",3).put("max",1),true));
        reject(()->plan(options("otro",3),true));
        ok(calls==0,"no se toca la red con los selectores");
    }
    static void manual()throws Exception{
        JSONObject cfg=options("smart",2);
        TripPlan p=plan(cfg,true);
        p.estimate(cfg,SPACE);
        for(String bad:new String[]{"[-1]","[24]","[1,1]","[1.5]","[false]","[null]","[\"3\"]","[9999999999999]"})
            reject(()->p.confirm(new JSONObject().put("turns",new JSONArray(bad))));
        JSONArray custom=new JSONArray("[15,1,9,4,5]");
        p.confirm(new JSONObject().put("turns",custom));custom.put(18);
        ok(p.expected==5,"copia validada");
        TripPlan.Result all=p.download((track,num,elapsed)->track);
        ok(all.turns.toString().equals("[1,4,5,9,15]"),"edición manual y ocurrencias repetidas");
        TripPlan.Result missed=p.download((track,num,elapsed)->"b".equals(track.optString("id"))?null:track);
        ok(missed.turns.toString().equals("[3,11]"),"al faltar una canción no se transfiere la voz");
        ok(missed.ids.get(3).equals("a")&&missed.ids.get(11).equals("d"),"los temas aún coinciden");
        TripPlan.Result fewer=p.download((track,num,elapsed)->new JSONObject().put("duration",1200000));
        ok(fewer.turns.toString().equals("[1,4,5]"),"solo apariciones en el tiempo disponible");
        TripPlan.Result more=p.download((track,num,elapsed)->new JSONObject().put("duration",60000));
        ok(more.turns.toString().equals(all.turns.toString()),"más horas no autorizan más locuciones");
        p.confirm(new JSONObject().put("turns",new JSONArray()));
        ok(p.download((track,num,elapsed)->track).turns.length()==0,"quitar todas las voces");
        ok(calls==0,"sin solicitar voz ni texto");
    }
    static void mixes()throws Exception{
        JSONObject off=options("fixed",3).put("beatMix",false).put("speed",125).put("mixSeconds",16);
        TripPlan plain=plan(off,true);
        ok(plain.preview.size()==24&&plain.estimate(off,SPACE).getLong("overlapMs")==0,
            "al desactivar, mismo cálculo de horas y turnos que antes");
        for(int seconds:new int[]{4,8,12,16})for(int limit:new int[]{4,8,12})for(int speed:new int[]{80,100,125}){
            JSONObject o=options("fixed",3).put("beatMix",true).put("mixSeconds",seconds)
                    .put("mixLimit",limit).put("speed",speed);
            TripPlan p=plan(o,false);
            JSONObject e=p.estimate(o,SPACE);
            TripPlan.Result r=p.download((song,index,elapsed)->song);
            int n=r.ids.size();
            ok(r.ids.equals(p.preview)&&e.getInt("tracks")==n,"orden y tamaño coinciden con la revisión");
            ok(e.getLong("duration")==r.ms && e.getLong("overlapMs")==r.overlapMs,
                    "misma cobertura al medir los archivos");
            long one=30000000L/Math.max(100,speed);
            ok(r.ms>=p.target&&r.ms-one<p.target,"mínimo de temas enteros para el viaje");
            ok(r.ms+r.overlapMs==n*one,"contar el primer tema completo");
            BeatMix timing=BeatMix.plan(300000,300000,0,speed/100f,seconds,limit,
                    new BeatIndex.Grid(100+limit,0),new BeatIndex.Grid(100,0));
            ok(timing.matched,"tempo dentro del margen configurado");
            // Modelo más exigente que la rampa real. La entrada conserva la
            // aceleración máxima en los cuatro segundos de recuperación.
            double loss=(timing.end-timing.start)*timing.ratio+4000*(1-1/timing.ratio);
            double heard=100.0/speed*(n*300000.0-(n-1)*loss);
            ok(heard>=p.target,"duración mínima incluso al acelerar las entradas");
        }
        JSONObject cfg=options("fixed",3).put("beatMix",true).put("mixSeconds",16).put("mixLimit",12);
        TripPlan p=plan(cfg,true);
        JSONObject e=p.estimate(cfg,SPACE);
        ok(e.getInt("tracks")==26 && e.getJSONArray("playlist").length()==26,
                "revisar las canciones suplementarias antes de elegir las voces");
        p.confirm(new JSONObject().put("turns",new JSONArray("[1,4,25]")));
        cfg.put("beatMix",false).put("mixSeconds",4);
        TripPlan.Result same=p.download((song,num,elapsed)->song);
        ok(same.overlapMs==e.getLong("overlapMs") && same.turns.toString().equals("[1,4,25]"),
                "conservar el presupuesto aprobado");
        TripPlan.Result others=p.download((song,num,elapsed)->new JSONObject().put("duration",180000));
        ok(others.ids.size()>26 && others.ms>=p.target && others.turns.toString().equals("[1,4,25]"),
                "duraciones reales menores sin pedir más voces");
        TripPlan.Result solo=p.download((song,num,elapsed)->"a".equals(song.optString("id"))?song:null);
        ok(solo.overlapMs==0 && solo.ids.size()==24 && solo.turns.toString().equals("[1]"),
                "repetición sobre sí misma sin solape ni migración de voces");
        TripPlan.Result snippets=p.download((song,num,elapsed)->new JSONObject().put("duration",3000));
        ok(snippets.overlapMs==0 && snippets.ms==p.target,"fragmentos demasiado cortos para el cruce");
        TripPlan slow=plan(options("fixed",3).put("beatMix",true).put("speed",80),false);
        TripPlan.Result shortCuts=slow.download((song,num,elapsed)->new JSONObject().put("duration",4800));
        ok(shortCuts.overlapMs>0 && shortCuts.ids.size()*4000L>=slow.target,
                "clips que solo admiten cruce al reproducir más despacio");
        ok(calls==0,"sin red durante la revisión de mezclas");
    }

    static class Mock extends HttpsURLConnection {
        ByteArrayOutputStream body=new ByteArrayOutputStream();
        Mock(URL url){super(url);}
        public void connect(){}
        public void disconnect(){}
        public boolean usingProxy(){return false;}
        public String getCipherSuite(){return "";}
        public Certificate[] getLocalCertificates(){return null;}
        public Certificate[] getServerCertificates(){return null;}
        public OutputStream getOutputStream(){return body;}
        public int getResponseCode(){return 200;}
        public InputStream getInputStream(){
            calls++;
            boolean google="generativelanguage.googleapis.com".equals(url.getHost());
            ok(google||"api.openai.com".equals(url.getHost()),"solo destino de guion");
            ok(!getInstanceFollowRedirects()&&"POST".equals(getRequestMethod()),"destino fijo");
            ok(("Bearer "+TEXT).equals(getRequestProperty("Authorization")),"solo clave del redactor");
            String wire=new String(body.toByteArray(),StandardCharsets.UTF_8);
            for(String forbidden:new String[]{TEXT,AUDIO,"dato-reservado","nota privada","file:","/storage","https://","sk-prueba","privado@","subId"})
                ok(!wire.contains(forbidden),"datos privados");
            ok(wire.contains("Intérprete b")&&wire.contains("Tema d"),"datos musicales");
            String reply=google?"{\"choices\":[{\"finish_reason\":\"stop\",\"message\":{\"content\":\"{\\\"turns\\\":[2,5,13]}\"}}]}":
                "{\"status\":\"completed\",\"output\":[{\"type\":\"reasoning\"},{\"type\":\"message\",\"content\":[{\"type\":\"output_text\",\"text\":\"{\\\"turns\\\":[0,9]}\"}]}]}";
            return new ByteArrayInputStream(reply.getBytes(StandardCharsets.UTF_8));
        }
    }
    static void cloud()throws Exception{
        for(boolean google:new boolean[]{false,true}){
            JSONObject cfg=options("smart",2);
            if(google){cfg.remove("_session");cfg.put("_gemini",TEXT).put("elevenWriter","gemini");}
            TripPlan p=plan(cfg,true);
            JSONObject estimate=p.estimate(cfg,SPACE);
            ok(estimate.getString("planner").equals(google?"Gemini":"OpenAI"),"redactor activo");
            int before=calls;
            TripSuggestion cancelled=new TripSuggestion();cancelled.cancel();
            reject(()->cancelled.choose(p,cfg));
            ok(calls==before,"cancelada antes de enviar");
            JSONArray turns=new TripSuggestion().choose(p,cfg);
            ok(calls==before+1&&turns.toString().equals(google?"[2,5,13]":"[0,9]"),"una consulta sin TTS");
            ok(estimate.getInt("expected")==p.expected,"la sugerencia no sustituye la decisión");
            p.confirm(new JSONObject().put("turns",turns));
            ok(p.download((track,num,elapsed)->track).turns.toString().equals(turns.toString()),"se aplica solo al confirmar");
        }
        reject(()->TripSuggestion.parse(new JSONObject("{\"status\":\"incomplete\"}"),false,4));
        reject(()->TripSuggestion.parse(new JSONObject("{\"choices\":[{\"finish_reason\":\"length\"}]}"),true,4));
        for(String bad:new String[]{"[]","[0,4]","[-1]","[1,1]","[1.1]","[\"9\"]"}){
            JSONObject reply=new JSONObject().put("choices",new JSONArray().put(new JSONObject()
                    .put("message",new JSONObject().put("content","{\"turns\":"+bad+"}"))));
            reject(()->TripSuggestion.parse(reply,true,4));
        }
    }
    public static void main(String[] args)throws Exception{
        URL.setURLStreamHandlerFactory(proto->"https".equals(proto)?new URLStreamHandler(){
            protected URLConnection openConnection(URL url){return new Mock(url);}
        }:null);
        for(String id:ids)lib.put(id,new JSONObject().put("title","Tema "+id).put("artist","Intérprete "+id)
            .put("id",id).put("duration",300000).put("subId","dato-reservado").put("uri","file:///storage/privado"));
        lib.get("a").put("title","https://example.invalid").put("artist","privado@example.org");
        lib.get("c").put("title","sk-prueba1234567890").put("artist","/storage/private/path");
        freq();manual();mixes();cloud();
        System.out.println("Programación del viaje · "+checks+" comprobaciones, texto simulado, sin sintetizar voz.");
    }
}
