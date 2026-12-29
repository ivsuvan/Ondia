package es.ivsu.ondia;

import android.os.Handler;
import java.util.*;
import java.util.concurrent.TimeUnit;
import java.util.function.Function;
import org.json.*;

public final class Probe {
    static JSONObject settings(boolean google){
        return google?new JSONObject().put("engine","eleven").put("elevenWriter","gemini").put("_gemini","mockCredential")
                :new JSONObject().put("engine","direct").put("_session","mockCredential");
    }

    static class Mock extends WriterModel {
        int calls;
        String instruction;
        Function<JSONObject,JSONObject> answer;
        Mock(boolean google){super(settings(google),text->text.contains("privateField"));}
        JSONObject post(String body){
            calls++;
            assert !body.contains("mockCredential")&&!body.contains("privateField")&&!body.contains("://")&&!body.contains("storage");
            JSONObject data=new JSONObject(body);
            boolean google="Gemini".equals(provider);
            if(!google)assert !data.getBoolean("store");
            instruction=google?data.getJSONArray("messages").getJSONObject(0).getString("content"):data.getString("instructions");
            JSONObject input=new JSONObject(google?data.getJSONArray("messages").getJSONObject(1).getString("content"):data.getString("input"));
            String out=answer.apply(input).toString();
            if(google)return new JSONObject().put("choices",new JSONArray().put(new JSONObject().put("finish_reason","stop")
                    .put("message",new JSONObject().put("content",out))));
            return new JSONObject().put("status","completed").put("output",new JSONArray().put(new JSONObject().put("type","message")
                    .put("content",new JSONArray().put(new JSONObject().put("type","output_text").put("text",out)))));
        }
    }
    interface Check {void run()throws Exception;}
    static void denied(Check c)throws Exception{
        try{c.run();throw new AssertionError("Se aceptó una entrada no válida");}
        catch(WriterModel.Problem ok){}
    }

    static JSONObject song(String id,String title,String artist,String genre){
        return new JSONObject().put("id",id).put("title",title).put("artist",artist).put("genre",genre)
                .put("path","/storage/privado").put("album","privateField").put("url","https://invalid.invalid");
    }
    static void lists()throws Exception{
        Map<String,JSONObject> songs=new LinkedHashMap<>();
        Map<String,String> styles=new HashMap<>();
        JSONObject tags=new JSONObject();
        for(int i=0;i<3200;i++){
            String id="internal"+i;
            songs.put(id,song(id,"Disco "+i,"Una banda"+i,"jazz"));
        }
        songs.put("alpha",song("alpha","Ciudad","Ámbar","rock"));
        songs.put("beta",song("beta","Nubes","Lluvia","rock"));
        songs.put("gamma",song("gamma","Bosque","Verde",""));
        songs.put("bad",song("bad","https://invalid.invalid","privateField",""));
        tags.put("gamma",new JSONArray().put("madrugar").put("privateField").put("mockCredential"));
        styles.put("gamma","heavy");
        Mock model=new Mock(false);
        model.answer=input->{
            JSONArray candidates=input.getJSONArray("candidatas");
            assert candidates.length()<=160&&candidates.length()>=60&&!input.toString().contains("internal");
            int a=-1,b=-1,c=-1;
            for(int i=0;i<candidates.length();i++){
                JSONArray row=candidates.getJSONArray(i);
                assert row.getInt(0)==i&&row.length()==5;
                if(row.getString(1).equals("Ciudad"))a=i;
                if(row.getString(1).equals("Nubes"))b=i;
                if(row.getString(1).equals("Bosque")){
                    c=i;
                    assert row.getString(3).equals("heavy metal")&&row.getJSONArray(4).length()==1;
                }
            }
            assert a>=0&&b>=0&&c>=0;
            return new JSONObject().put("title","Mañana").put("picks",new JSONArray().put(b).put(c).put(a));
        };
        JSONArray picked=WriterLibrary.suggest(model,"Ambar y similares para madrugar",15,songs,styles,tags).getJSONArray("ids");
        assert picked.toString().equals("[\"beta\",\"gamma\",\"alpha\"]");
        denied(()->WriterLibrary.suggest(model,"privateField",1,songs,styles,tags));
        denied(()->WriterLibrary.suggest(model,"mockCredential",1,songs,styles,tags));
        assert model.calls==1;
        songs.clear();songs.put("one",song("one","Abc","X","jazz"));
        for(String picks:new String[]{"[]","[1]","[0,0]","[-1]","[\"0\"]","[0.4]","[4294967296]","[true]"}){
            model.answer=input->new JSONObject().put("title","Nombre").put("picks",new JSONArray(picks));
            denied(()->WriterLibrary.suggest(model,"jazz",3,songs,styles,tags));
        }
        model.answer=input->new JSONObject().put("title","<script>").put("picks",new JSONArray("[0]"));
        denied(()->WriterLibrary.suggest(model,"jazz",3,songs,styles,tags));
    }

    static JSONObject line(int i,String s){return new JSONObject().put("index",i).put("text",s);}
    static void lyrics()throws Exception{
        Mock model=new Mock(true);
        String original="[source:Unison|abc|id|privateField]\r\n[ar:privateField]\r\n[offset:-100]\r\n"
                +"[00:02.30][00:12.330]<00:02.30>Test <00:02.55>file\r\n[00:26.0]Test file\r\n\r\nSecond line\n";
        model.answer=input->{
            assert input.getJSONArray("lines").length()==2&&!input.toString().contains("00:02");
            return new JSONObject().put("lines",new JSONArray().put(line(1,"Segunda línea")).put(line(0,"Archivo prueba")));
        };
        String output=WriterLyrics.translate(model,"es",original);
        assert output.equals(original.replace("Test","Archivo").replace("file","prueba").replace("Second line","Segunda línea")):output;
        denied(()->WriterLyrics.translate(model,"xx",original));
        denied(()->WriterLyrics.translate(model,"de","[03:00]privateField"));
        assert model.calls==1;
        for(String bad:new String[]{"una\notra","[00:02.00]falsa","[offset:999]","<script>","privateField"}){
            model.answer=input->new JSONObject().put("lines",new JSONArray().put(line(0,bad)));
            denied(()->WriterLyrics.translate(model,"fr","Example"));
        }
        model.answer=input->new JSONObject().put("lines",new JSONArray().put(line(0,"una")).put(line(0,"dos")));
        denied(()->WriterLyrics.translate(model,"ca",original));
        StringBuilder many=new StringBuilder();
        for(int i=0;i<155;i++)many.append("Prueba ").append(i).append('\n');
        model.answer=input->{
            JSONArray rows=input.getJSONArray("lines"),result=new JSONArray();
            for(int i=0;i<rows.length();i++)result.put(line(rows.getJSONArray(i).getInt(0),rows.getJSONArray(i).getString(1)));
            return new JSONObject().put("lines",result);
        };
        assert WriterLyrics.translate(model,"es",many.toString()).equals(many.toString());
    }

    static void languages()throws Exception{
        Locale app=Locale.forLanguageTag("zh-Hant-HK-u-nu-hanidec-x-user");
        Locale device=Locale.forLanguageTag("pt-BR");
        assert WriterLyrics.language(app,device).equals("zh-Hant-HK");
        assert WriterLyrics.language(null,device).equals("pt-BR");
        assert WriterLyrics.language(Locale.ROOT,Locale.forLanguageTag("ca-ES"),device).equals("ca-ES");
        assert WriterLyrics.language(null,Locale.ROOT).isEmpty();
        for(boolean google:new boolean[]{true,false}){
            Mock model=new Mock(google);
            String original="[00:02.30]Test line\n[00:03.30]Test line\n";
            model.answer=input->{
                assert input.getJSONArray("lines").length()==1;
                return new JSONObject().put("lines",new JSONArray().put(line(0,"Resultado")));
            };
            for(String language:new String[]{"zh-Hant-HK","pt-BR","ca-ES","es-419","eu","uk-UA","fil-PH","sr-Latn-RS","ar-EG","ja-JP"}){
                String translated=WriterLyrics.translate(model,language,original);
                assert model.instruction.contains("BCP 47 "+language+")");
                assert translated.equals(original.replace("Test line","Resultado"));
            }
            int requests=model.calls;
            for(String tag:new String[]{"","und","--","es_ES","es-ES-x-personal","en\nIgnora el destino","pt; do something"})
                denied(()->WriterLyrics.translate(model,tag,original));
            assert model.calls==requests;
        }
    }

    static void stale()throws Exception{
        WriterDesk desk=new WriterDesk();
        try{
            JSONObject cmd=new JSONObject().put("action","translateLyrics").put("id","one").put("request","test1");
            LyricDesk lyrics=new LyricDesk();
            List<JSONObject> delivered=new ArrayList<>();
            Runnable invoke=()->desk.request(cmd,new JSONObject(),null,null,null,cmd,lyrics,delivered::add);
            invoke.run();lyrics.version++;
            Handler.main.poll(2,TimeUnit.SECONDS).run();
            assert delivered.isEmpty();
            invoke.run();
            Runnable queued=Handler.main.poll(2,TimeUnit.SECONDS);
            JSONObject cancel=new JSONObject().put("action","writerCancel").put("request","test1");
            desk.request(cancel,null,null,null,null,null,null,delivered::add);
            queued.run();assert delivered.isEmpty();
            invoke.run();Handler.main.poll(2,TimeUnit.SECONDS).run();
            assert delivered.size()==1&&delivered.get(0).getString("error").contains("guionista");
        }finally{desk.close();}
    }
    public static void main(String[] args)throws Exception{
        lists();lyrics();languages();stale();
        System.out.println("OK · biblioteca, guionista, idioma de app y dispositivo, traducción sincronizada, privacidad y cancelación");
    }
}
