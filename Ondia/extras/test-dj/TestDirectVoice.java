package es.ivsu.ondia;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;
import java.util.Base64;
import org.json.JSONArray;
import org.json.JSONObject;

/** Simula respuestas de los dos protocolos con datos sintéticos. No abre conexiones. */
public class TestDirectVoice {
    private static int checks;
    private static final String PHRASE = "Dejamos atrás Marea Alta y nos quedamos con Aire.";
    private static final String LONG = "Imagínate que estás recogiendo la tienda de discos. Acabas de apagar las luces del escaparate y te queda una sola caja por cerrar. Debajo de todas esas fundas transparentes descubres el vinilo que llevabas meses buscando. ¿Vas a dejarlo ahí hasta mañana? Venga, abre un poquito la persiana. Que hoy cerramos tarde. Empezamos con Amanecer.";
    private static void check(boolean ok) {
        if (!ok) throw new AssertionError("Fallo en comprobación " + (checks + 1));
        checks++;
    }
    interface Attempt { void run() throws Exception; }
    private static void rejects(Attempt f) throws Exception {
        try {
            f.run();
            throw new AssertionError("Se esperaba un aviso seguro");
        } catch (DirectVoice.Failure safe) {
            check(safe.getCause() == null && !safe.getMessage().contains("privado"));
        }
    }

    private static JSONObject reply(String text, boolean spoken) throws Exception {
        JSONObject c = new JSONObject().put("type", spoken ? "output_audio" : "output_text")
                .put(spoken ? "transcript" : "text", text);
        JSONObject m = new JSONObject().put("type","message").put("content",new JSONArray().put(c));
        return new JSONObject().put("status","completed").put("output",new JSONArray().put(m));
    }
    private static JSONObject event(String type) throws Exception {return new JSONObject().put("type",type);}
    private static JSONObject chunk(int size) throws Exception {
        byte[] pcm = new byte[size];
        for (int i=0;i<pcm.length;i++) pcm[i] = (byte)(i & 255);
        return event("response.output_audio.delta").put("delta",Base64.getEncoder().encodeToString(pcm));
    }
    private static JSONObject done(String text) throws Exception {
        return event("response.done").put("response",reply(text,true));
    }
    private static DirectVoice.Reading start() throws Exception {
        DirectVoice.Reading r = new DirectVoice.Reading(PHRASE,"marin","Estilo.");
        JSONObject command = r.event(event("session.created"));
        check(command.getString("type").equals("response.create"));
        check(r.event(event("session.created")) == null);
        JSONObject response=command.getJSONObject("response");
        check(response.getString("conversation").equals("none"));
        check(response.getString("instructions").contains("Estilo."));
        JSONObject output = response.getJSONObject("audio").getJSONObject("output");
        check(output.getJSONObject("format").getInt("rate")==24000);
        check(output.getString("voice").equals("marin"));
        check(response.getJSONArray("input").getJSONObject(0).getJSONArray("content")
                .getJSONObject(0).getString("text").equals(PHRASE));
        return r;
    }
    private static JSONObject story(String text, String url) throws Exception {
        JSONObject response = reply(text, false);
        JSONObject annotation = new JSONObject().put("type", "url_citation").put("url", url)
                .put("title", "Revista de música");
        response.getJSONArray("output").getJSONObject(0).getJSONArray("content").getJSONObject(0)
                .put("annotations",new JSONArray().put(annotation));
        return response;
    }

    private static void research(JSONObject data) throws Exception {
        data.put("listener","privado").put("station","privado").put("slot","privado")
                .put("previous", new JSONObject().put("title","privado"))
                .put("recent", new JSONArray().put("privado"))
                .put("intent","privado").put("fact","privado").put("kind","story");
        data.getJSONObject("current").put("artist","La Banda").put("album","Agua");
        for (Object flag : new Object[]{false,"true",1,JSONObject.NULL}) {
            data.put("research",flag);
            check(!DirectVoice.request(DirectVoice.context(data),"").has("tools"));
        }
        data.put("research",true).put("preview",true);
        check(!DirectVoice.request(DirectVoice.context(data),"").has("tools"));
        data.put("preview",false).put("kind","joke");
        check(!DirectVoice.request(DirectVoice.context(data),"").has("tools"));
        data.put("kind","story");
        JSONObject info = DirectVoice.context(data);
        JSONObject body = DirectVoice.request(info,"privado");
        check(body.getJSONArray("tools").getJSONObject(0).getString("type").equals("web_search"));
        check(body.getInt("max_tool_calls") == 1 && body.getString("tool_choice").equals("required"));
        check(!body.getBoolean("store") && !body.toString().contains("privado"));
        JSONObject labels = new JSONObject(body.getString("input"));
        check(labels.length()==3 && labels.getString("artist").equals("La Banda")
                && labels.getString("album").equals("Agua") && labels.getString("title").equals("Marea Alta"));
        String url = "https://noticias.example/musica/entrevista?tema=aire";
        for (String marker : new String[]{"", " ([Revista]("+url+"))", " [1]", " \uE200cite\uE202turn4\uE201"}) {
            JSONObject extracted = DirectVoice.extract(story(PHRASE+marker,url),info);
            check(extracted.getString("text").equals(PHRASE));
            check(extracted.getString("sourceUrl").equals(url));
            check(extracted.getString("sourceTitle").equals("Revista de música"));
        }
        for (String bad : new String[]{"http://noticias.example","https://privado@test.example",
                "javascript:alert(1)","https://localhost","https://127.0.0.1/a","https://foo bar.es/"})
            rejects(()->DirectVoice.extract(story(PHRASE,bad),info));
        rejects(()->DirectVoice.extract(reply(PHRASE,false),info));
        rejects(()->DirectVoice.extract(story("SIN_FUENTE",url),info));
        rejects(()->DirectVoice.extract(story("Una prueba. [marcador]",url),info));
        JSONObject misplaced = story(PHRASE,url);
        misplaced.getJSONArray("output").getJSONObject(0).put("phase","commentary");
        misplaced.getJSONArray("output").put(reply(PHRASE,false).getJSONArray("output").getJSONObject(0));
        rejects(()->DirectVoice.extract(misplaced,info));
        info.getJSONArray("recent").put(PHRASE);
        rejects(()->DirectVoice.extract(story(PHRASE+" [1]",url),info));
    }

    private static void editorial() throws Exception {
        StringBuilder intent = new StringBuilder();
        for(int i=0;i<500;i++) intent.append("x");
        JSONObject data = new JSONObject().put("kind","block").put("intent",intent.toString())
                .put("fact","Apunte").put("moment","now").put("blockReason","genre")
                .put("blockCount",4).put("blockLabel","Rock");
        JSONObject info = DirectVoice.context(data);
        check(info.getString("intent").length()==420 && info.getString("fact").equals("Apunte"));
        check(info.getInt("blockCount")==4 && info.getString("blockReason").equals("genre"));
        check(info.getString("blockLabel").equals("Rock") && info.getString("moment").equals("now"));
        check(DirectVoice.request(info,"").getString("instructions").contains("en pausa"));
        data.put("blockReason","otro");
        info = DirectVoice.context(data);
        check(info.getString("blockReason").equals("mix") && info.getString("blockLabel").isEmpty());
        JSONObject shortInfo = DirectVoice.context(data.put("moment","before").put("kind","short"));
        check(!shortInfo.has("blockReason") && DirectVoice.request(shortInfo,"").getString("instructions")
                .contains("aún no ha empezado"));
        rejects(()->DirectVoice.extract(reply("Uno dos tres cuatro cinco seis siete ocho nueve diez",false),shortInfo));
    }

    private static void characters() throws Exception {
        JSONObject data = new JSONObject().put("kind","block").put("blockReason","pulse")
                .put("current", new JSONObject().put("title","Mañana").put("artist","La Banda"))
                .put("previous", new JSONObject().put("title","Ayer")).put("intent","Sigue el guiño del calendario.")
                .put("blockLabel","medio tiempo").put("blockCount",3);
        java.util.Set<String> directions = new java.util.HashSet<>(), deliveries = new java.util.HashSet<>();
        for (String id : new String[]{"complice","melomano","canalla","sereno"}) {
            JSONObject info = DirectVoice.context(data.put("persona",id));
            check(info.getString("persona").equals(id));
            JSONObject body = DirectVoice.request(info,"Tono");
            String script = body.getString("instructions");
            check(script.contains("pulso aproximado") && script.contains("recuento blockCount es opcional"));
            check(directions.add(script));
            String read = DirectVoice.delivery(data,"Tono");
            check(read.contains("Tono") && deliveries.add(read));
            JSONObject labels = new JSONObject(body.getString("input"));
            check(labels.getJSONObject("previous").getString("title").equals("Ayer"));
            check(labels.getString("intent").contains("calendario"));
        }
        check(DirectVoice.context(new JSONObject()).getString("persona").equals("complice"));
        data.put("persona",new JSONObject().put("instrucción","privado"));
        check(DirectVoice.context(data).getString("persona").equals("complice"));
        for (String pulse : new String[]{"ritmo tranquilo","medio tiempo","ritmo intenso"}) {
            JSONObject info = DirectVoice.context(data.put("blockLabel",pulse));
            check(info.getString("blockReason").equals("pulse") && info.getString("blockLabel").equals(pulse));
        }
        for (String bad : new String[]{"", "123 BPM", "metal", "/storage/privado"}) {
            JSONObject info = DirectVoice.context(data.put("blockLabel",bad));
            check(info.getString("blockReason").equals("mix") && info.getString("blockLabel").isEmpty());
        }
        for (String old : new String[]{"artist","album","genre"}) {
            JSONObject info = DirectVoice.context(data.put("blockReason",old).put("blockLabel","Ejemplo"));
            check(info.getString("blockReason").equals(old) && info.getString("blockLabel").equals("Ejemplo"));
        }
        data.put("blockLabel","https://privado.example").put("intent","/storage/privado")
                .put("fact","mailto:privado@example.org").put("recent",new JSONArray().put("https://privado.example"));
        check(!DirectVoice.context(data).toString().contains("privado"));
        data.put("fact","Primera toma.").put("persona","canalla");
        check(DirectVoice.delivery(data,"").contains("confidencia"));
        data.put("kind","story").put("research",true);
        String query = DirectVoice.request(DirectVoice.context(data),"").toString();
        check(!query.contains("privado") && !query.contains("Primera toma") && !query.contains("canalla"));
        check(DirectVoice.delivery(data.put("preview",true),"").contains("gracia"));
    }

    private static String words(int n) {
        StringBuilder text = new StringBuilder("Sol");
        while (--n>0) text.append(" luz");
        return text.toString();
    }

    private static void lengths() throws Exception {
        String[] modes={"short","medium","long"};
        int[] lower={3,12,38}, upper={9,29,60};
        JSONObject data = new JSONObject().put("blockReason","genre").put("blockLabel","Pop")
                .put("current", new JSONObject().put("title","Amanecer").put("artist","La Banda"))
                .put("listener","privado").put("recent",new JSONArray().put(LONG));
        java.util.Set<String> readings = new java.util.HashSet<>();
        for(int i=0;i<modes.length;i++){
            data.put("length",modes[i]).put("kind","block");
            check(readings.add(DirectVoice.delivery(data,"Tono")));
            final int min=lower[i], max=upper[i];
            for(String kind:new String[]{"block","joke","link","story","detail"}){
                JSONObject info = DirectVoice.context(data.put("kind",kind));
                check(info.getString("length").equals(modes[i]));
                check(info.getJSONArray("recent").getString(0).equals(LONG));
                JSONObject body=DirectVoice.request(info,"Tono");
                check(body.getString("instructions").contains("entre "+min+" y "+max+" palabras"));
                check(!body.getString("instructions").contains("cita web"));
                for(int n:new int[]{min,max}) check(DirectVoice.extract(reply(words(n),false),info).getString("text").equals(words(n)));
                rejects(()->DirectVoice.extract(reply(words(min-1),false),info));
                rejects(()->DirectVoice.extract(reply(words(max+1),false),info));
            }
        }
        JSONObject info = DirectVoice.context(data.put("kind","block").put("recent",new JSONArray()));
        check(DirectVoice.extract(reply(LONG,false),info).getString("text").equals(LONG));
        StringBuilder edge=new StringBuilder(words(60));
        while(edge.length()<415) edge.append('a');
        check(DirectVoice.extract(reply(edge.toString(),false),info).getString("text").equals(edge.toString()));
        rejects(()->DirectVoice.extract(reply(edge.toString()+"a",false),info));
        JSONObject storyInfo=DirectVoice.context(data.put("kind","story").put("research",true));
        JSONObject search=DirectVoice.request(storyInfo,"privado");
        check(search.getInt("max_tool_calls")==1 && !search.toString().contains("privado"));
        check(search.getString("instructions").contains("entre 38 y 60 palabras"));
        check(new JSONObject(search.getString("input")).length()==3);
        String url="https://noticias.example/historia";
        check(DirectVoice.extract(story(LONG+" [1]",url),storyInfo).getString("text").equals(LONG));
        rejects(()->DirectVoice.extract(reply(LONG,false),storyInfo));
        for(Object bad:new Object[]{"extra privado",4,JSONObject.NULL,new JSONArray()}){
            JSONObject legacy=DirectVoice.context(data.put("kind","block").put("length",bad));
            check(!legacy.has("length"));
            check(DirectVoice.request(legacy,"").getString("instructions").contains("Máximo 32 palabras"));
            rejects(()->DirectVoice.extract(reply(LONG,false),legacy));
        }
        DirectVoice.Reading reading=new DirectVoice.Reading(LONG,"cedar","Tono.");
        JSONObject response=reading.event(event("session.created")).getJSONObject("response");
        check(response.getInt("max_output_tokens")>700);
        check(response.getJSONArray("input").getJSONObject(0).getJSONArray("content").getJSONObject(0).getString("text").equals(LONG));
        reading.event(chunk(48000*16));reading.event(chunk(48000*16));
        reading.event(done(LONG+"…"));
        check(reading.result.getString("text").equals(LONG));
        check(Base64.getDecoder().decode(reading.result.getString("audio")).length==44+48000*32);
        DirectVoice.Reading overflow=new DirectVoice.Reading(LONG,"cedar","Tono.");
        overflow.event(event("session.created"));
        overflow.event(chunk(48000*20));
        rejects(()->overflow.event(chunk(48000*12+2)));
    }

    private static void performances() throws Exception {
        java.util.Set<String> readings = new java.util.HashSet<>(), writings = new java.util.HashSet<>();
        for (String id : "marin cedar coral alloy ash ballad echo sage shimmer verse".split(" ")) {
            JSONObject data = new JSONObject().put("voice",id).put("preview",true);
            check(writings.add(DirectVoice.writing(data,"Cercano")));
            for(String dialect : new String[]{"es-ES","sur","canarias","libre"}) {
                data.put("dialect",dialect);
                for(String express : new String[]{"natural","soft","bold"}) {
                    String delivery = DirectVoice.delivery(data.put("expression",express),"Cercano");
                    check(readings.add(delivery));
                    DirectVoice.Reading test = new DirectVoice.Reading(DirectVoice.SAMPLE,id,delivery);
                    JSONObject cmd=test.event(event("session.created")).getJSONObject("response");
                    check(cmd.getJSONObject("audio").getJSONObject("output").getString("voice").equals(id));
                    check(cmd.getJSONArray("input").getJSONObject(0).getJSONArray("content")
                            .getJSONObject(0).getString("text").equals(DirectVoice.SAMPLE));
                    check(cmd.getString("instructions").contains(delivery));
                }
            }
        }
        check(writings.size()==10 && readings.size()==120);
        String endpoint="wss://api.openai.com/v1/realtime?model=gpt-realtime-2.1";
        check(DirectVoice.audioEndpoint(new JSONObject()).equals(endpoint+"-mini"));
        for(Object bad : new Object[]{true,"mini","FULL","full&privado",JSONObject.NULL,new JSONArray()})
            check(DirectVoice.audioEndpoint(new JSONObject().put("voiceModel",bad)).equals(endpoint+"-mini"));
        check(DirectVoice.audioEndpoint(new JSONObject().put("voiceModel","full")).equals(endpoint));
        String standard=DirectVoice.delivery(new JSONObject(),"");
        check(standard.contains("España peninsular") && standard.contains("Distingue"));
        for(Object bad : new Object[]{"privado",true,JSONObject.NULL,new JSONArray(),new JSONObject(),92.3}){
            JSONObject data=new JSONObject().put("dialect",bad).put("voicePace",bad).put("expression",bad);
            check(DirectVoice.delivery(data,"").equals(standard));
            check(DirectVoice.pace(data)==100);
        }
        check(DirectVoice.pace(new JSONObject().put("voicePace",120))==115);
        check(DirectVoice.pace(new JSONObject().put("voicePace",50))==85);
        for(int pace : new int[]{85,95,101,115}){
            DirectVoice.Reading r = new DirectVoice.Reading(PHRASE,"cedar",standard,pace);
            check(r.event(event("session.updated"))==null);
            JSONObject update = r.event(event("session.created"));
            check(update.getString("type").equals("session.update"));
            JSONObject session = update.getJSONObject("session");
            check(session.getString("type").equals("realtime"));
            JSONObject out=session.getJSONObject("audio").getJSONObject("output");
            check(out.getString("voice").equals("cedar") && out.getDouble("speed")==pace/100.0);
            check(out.getJSONObject("format").getInt("rate")==24000);
            check(r.event(event("session.created"))==null);
            check(r.event(chunk(2500))==null);
            JSONObject request = r.event(event("session.updated"));
            check(request.getString("type").equals("response.create"));
            check(!request.getJSONObject("response").has("audio"));
            check(r.event(event("session.updated"))==null);
            r.event(chunk(5200));r.event(done(PHRASE));
            check(Base64.getDecoder().decode(r.result.getString("audio")).length==5244);
        }
        rejects(()->{
            DirectVoice.Reading r = new DirectVoice.Reading(PHRASE,"cedar",standard,90);
            r.event(event("session.created"));r.event(event("error").put("error","privado"));
        });
    }

    public static void main(String[] args) throws Exception {
        JSONObject data = new JSONObject().put("url","privado").put("token","privado").put("id","privado");
        JSONObject song = new JSONObject().put("title","Marea Alta").put("uri","privado").put("file","privado");
        JSONArray history = new JSONArray();
        for(int i=0;i<12;i++) history.put("Selección "+i);
        data.put("current",song).put("recent",history);
        JSONObject context = DirectVoice.context(data);
        check(!context.toString().contains("privado"));
        check(context.getJSONObject("current").length()==3);
        check(context.getJSONArray("recent").length()==12 && context.getJSONArray("recent").getString(0).equals("Selección 0"));
        JSONObject body = DirectVoice.request(context,"Estilo.");
        JSONArray sentHistory = new JSONObject(body.getString("input")).getJSONArray("recent");
        check(sentHistory.length()==6 && sentHistory.getString(0).equals("Selección 6"));
        check(!body.getBoolean("store") && !body.toString().contains("privado"));
        check(DirectVoice.extract(reply("«"+PHRASE+"»",false),context).getString("text").equals(PHRASE));
        rejects(()->DirectVoice.extract(reply(PHRASE,false),context.put("recent",new JSONArray().put(PHRASE.toUpperCase()))));
        rejects(()->DirectVoice.extract(reply("https://privado",false),context));
        rejects(()->DirectVoice.extract(reply(PHRASE,false).put("status","incomplete"),context));
        research(data);
        editorial();
        characters();
        lengths();
        performances();
        rejects(()->DirectVoice.generate("",data));
        rejects(()->DirectVoice.generate("privado\r\nprivado",data));
        DirectVoice.Reading good = start();
        good.event(chunk(2500));good.event(chunk(3500));
        good.event(event("response.output_audio_transcript.done").put("transcript",PHRASE));
        good.event(done(""));
        check(good.result.getString("text").equals(PHRASE));
        byte[] wav = Base64.getDecoder().decode(good.result.getString("audio"));
        ByteBuffer b = ByteBuffer.wrap(wav).order(ByteOrder.LITTLE_ENDIAN);
        check(wav.length==6044 && b.getInt(4)==6036 && b.getInt(40)==6000);
        check(new String(wav,0,4,StandardCharsets.US_ASCII).equals("RIFF"));
        check(new String(wav,8,8,StandardCharsets.US_ASCII).equals("WAVEfmt "));
        check(b.getShort(20)==1 && b.getShort(22)==1 && b.getShort(34)==16);
        check(b.getInt(24)==24000 && b.getInt(28)==48000 && b.getShort(32)==2);
        check(wav[44]==0 && wav[45]==1 && wav[2544]==0 && wav[2545]==1);
        DirectVoice.Reading fallback = start();
        fallback.event(chunk(4800));fallback.event(done(PHRASE));
        check(fallback.result.getString("text").equals(PHRASE));
        rejects(()->start().event(event("error").put("error","privado")));
        rejects(()->start().event(event("response.output_audio.delta").put("delta","!")));
        rejects(()->start().event(chunk(960002)));
        rejects(()->{DirectVoice.Reading r=start();r.event(chunk(4801));r.event(done(PHRASE));});
        rejects(()->{DirectVoice.Reading r=start();r.event(chunk(6000));r.event(done("Mensaje ajeno al guion"));});
        rejects(()->{DirectVoice.Reading r=start();r.event(chunk(6000));r.event(done(PHRASE+" Ayer."));});
        rejects(()->{DirectVoice.Reading r=start();r.event(chunk(6000));r.event(done(PHRASE).put("response",
                new JSONObject().put("status","cancelled")));});
        for(int n:new int[]{401,403,429,502}) check(!DirectVoice.httpError(n,true).getMessage().isEmpty());
        System.out.println("OK · "+checks+" comprobaciones de guion, eventos, privacidad y WAV.");
    }
}
