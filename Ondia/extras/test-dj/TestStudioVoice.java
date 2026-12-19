package es.ivsu.ondia;

import com.sun.net.httpserver.HttpServer;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.atomic.*;
import org.json.*;

/** JDK 17+ y org.json. Todo el tráfico de prueba se queda en 127.0.0.1. */
public class TestStudioVoice {
    static int checks;
    static final String SECRET="test-credential";
    interface Step {void go() throws Exception;}
    static void check(boolean ok){if(!ok)throw new AssertionError("Fallo en prueba "+(checks+1));checks++;}
    static void fail(Step fn)throws Exception{
        try{fn.go();throw new AssertionError("Se esperaba un error");}
        catch(StudioVoice.Failure f){check(!f.getMessage().contains(SECRET) && !f.getMessage().contains("654321"));}
    }
    static String delivery(String kind){
        return StudioVoice.delivery("es-ES","bold","Nocturno","sereno",kind);
    }
    static byte[] generate(StudioVoice c,String id)throws Exception{
        return new StudioVoice.Request().generate(c,"Hola, aquí estamos.",id,"tts-1",104,delivery("story"));
    }
    public static void main(String[] args)throws Exception{
        for(String url:new String[]{"http://10.2.3.4:3976","http://192.168.10.1","http://172.31.0.1",
                "http://127.0.0.1","http://localhost","http://[::1]:3976","https://example.org/studio","http://100.64.13.42"}){
            check(StudioVoice.address(url+"/v1/audio/speech/").equals(url));
            check(StudioVoice.address(url+"/v1/").equals(url));
        }
        for(String url:new String[]{null,"","https://bad.domain:0","https://example.test:65536",
             "http://192.168.1.2.example.com","http://192.168.1.01","http://192.168.1.256","http://172.32.0.1",
             "http://100.128.0.1","https://name:password@host/","http://127.0.0.1@another.test",
             "http://host","http://127.1","https://host/../x","https://host/x?token=654321",
             "file:///tmp","https://host/#bad","https://host/%2Fpath","https://host/a\\b"})
            fail(()->StudioVoice.address(url));
        fail(()->new StudioVoice("http://localhost","x\r\nSecond: y","",false));
        fail(()->new StudioVoice("http://localhost","","12345",false));
        check(!delivery("block").equals(delivery("joke")));
        check(delivery("joke").contains("Castilian Spanish"));
        AtomicReference<JSONObject> payload=new AtomicReference<>();
        AtomicReference<String> mode=new AtomicReference<>("catalog");
        AtomicInteger hits=new AtomicInteger();
        HttpServer server=HttpServer.create(new InetSocketAddress("127.0.0.1",0),0);
        String url="http://127.0.0.1:"+server.getAddress().getPort()+"/studio";
        server.createContext("/",exchange->{
            hits.incrementAndGet();
            String endpoint=exchange.getRequestURI().toString();
            byte[] data=new byte[960];
            int status=200;
            if(!("Bearer "+SECRET).equals(exchange.getRequestHeaders().getFirst("Authorization")) ||
                    !"654321".equals(exchange.getRequestHeaders().getFirst("X-OmniVoice-Pin")))status=401;
            else if(mode.get().equals("redirect")){
                exchange.getResponseHeaders().set("Location",url+"/next");status=302;
            }else if(endpoint.equals("/studio/v1/audio/voices") && exchange.getRequestMethod().equals("GET")){
                if(mode.get().equals("phone"))status=405;
                else if(mode.get().equals("invalid"))data="{}".getBytes();
                else if(mode.get().equals("big"))data=new byte[1024*1024+1];
                else data=("{\"ondia\":"+mode.get().equals("mac")+",\"voices\":["
                    +"{\"type\":\"openai_alias\",\"id\":\"alloy\"},"
                    +"{\"type\":\"profile\",\"voice_id\":\"luna\",\"name\":\"Luna\",\"language\":\"es-ES\"},"
                    +"{\"id\":\"luna\"},{\"id\":\""+SECRET+"\"},{\"id\":\"654321\"},"
                    +"{\"id\":\"two\",\"name\":\"echo "+SECRET+"\",\"language\":\"654321\"}]}")
                    .getBytes(StandardCharsets.UTF_8);
            }else if(endpoint.equals("/studio/v1/models"))
                data="{\"data\":[{\"id\":\"omni\",\"capability\":\"speech\"}]}".getBytes();
            else if(endpoint.equals("/studio/v1/audio/speech") && exchange.getRequestMethod().equals("POST")){
                java.io.ByteArrayOutputStream out=new java.io.ByteArrayOutputStream();
                int b;
                while((b=exchange.getRequestBody().read())!=-1)out.write(b);
                payload.set(new JSONObject(new String(out.toByteArray(),StandardCharsets.UTF_8)));
                if(!mode.get().equals("wrongWav")){
                    System.arraycopy("RIFF0000WAVE".getBytes(),0,data,0,12);
                    exchange.getResponseHeaders().set("Content-Type","audio/wav");
                }
            }else status=404;
            if(status>=400)data=("Error: "+SECRET).getBytes(StandardCharsets.UTF_8);
            exchange.sendResponseHeaders(status,data.length);
            try{exchange.getResponseBody().write(data);}finally{exchange.close();}
        });
        server.start();
        try{
            StudioVoice client=new StudioVoice(url,SECRET,"654321",false);
            StudioVoice restored=StudioVoice.unpack(client.pack());
            check(client.base.equals(restored.base));
            StudioVoice.Catalog list=restored.catalog();
            check(!list.server.ondia && !list.server.phone && list.rows.length()==2);
            check(list.rows.getJSONObject(0).getString("name").equals("Luna"));
            check(!list.rows.toString().contains(SECRET) && !list.rows.toString().contains("654321"));
            check(generate(list.server,"luna").length==960);
            JSONObject body=payload.get();
            check(body.getString("voice").equals("luna") && body.getString("language").equals("es"));
            check(body.getString("response_format").equals("wav") && body.getString("model").equals("tts-1"));
            check(body.getDouble("speed")==1.04 && body.getString("instructions").equals(delivery("story")));
            check(body.length()==7 && !body.toString().contains(SECRET));
            JSONObject quiet=client.payload("Fíjate en esto.","default","voxcpm2",150,"");
            check(!quiet.has("instructions") && quiet.getDouble("speed")==1.15 && quiet.getString("model").equals("voxcpm2"));
            mode.set("mac");StudioVoice mac=client.catalog().server;
            check(mac.ondia && !mac.phone && StudioVoice.unpack(mac.pack()).ondia);
            generate(mac,"luna");
            check(payload.get().has("instructions") && !payload.get().has("language"));
            mode.set("phone");StudioVoice phone=client.catalog().server;
            check(!phone.ondia && phone.phone && StudioVoice.unpack(phone.pack()).phone);
            generate(phone,"default");check(payload.get().length()==4 && !payload.get().has("model"));
            mode.set("invalid");fail(client::catalog);
            mode.set("wrongWav");fail(()->generate(client,"default"));
            mode.set("big");fail(client::catalog);
            fail(()->new StudioVoice(url,"wrong","654321",false).catalog());
            mode.set("redirect");int before=hits.get();
            fail(client::catalog);fail(()->generate(client,"luna"));
            fail(()->generate(client,SECRET));fail(()->generate(client,"x/.."));
            StudioVoice.Request req=new StudioVoice.Request();req.cancel();
            fail(()->req.generate(client,"Toma.","default","tts-1",100,""));
            check(hits.get()==before+2);
        }finally{server.stop(0);}
        System.out.println("OK · "+checks+" comprobaciones del estudio de voces.");
    }
}
