package es.ivsu.ondia;

import org.json.JSONObject;
import static es.ivsu.ondia.LyricSyncStore.*;

/** Reglas que pueden verificarse sin iniciar Android, una base o una sesión de red. */
public final class TestLyricSync {
    private static int checked;
    private static void test(boolean condition){
        if(!condition)throw new AssertionError("Sincronización, caso "+(checked+1));
        checked++;
    }
    public static void main(String[] args)throws Exception{
        JSONObject t=new JSONObject().put("id","l1").put("src","local").put("title","Prueba")
            .put("artist","Coro").put("album","Directo").put("duration",180000)
            .put("device",true).put("uri","content://media/1").put("folderLyrics","content://tree/2");
        test(eligible(t));
        test(!eligible(new JSONObject().put("id","d1").put("src","demo")));
        test(!eligible(new JSONObject().put("src","local")));
        test(eligible(new JSONObject().put("id","r1").put("src","remote")));
        String key=meta(t);
        t.put("url","omitir-servidor").put("token","omitir-codigo").put("cover","omitir-caratula");
        test(key.equals(meta(t)) && !meta(t).contains("omitir"));
        test(key.equals(meta(new JSONObject(key))));
        for(String field:new String[]{"title","artist","album","duration","uri","folderLyrics","src","id"})
            test(!key.equals(meta(new JSONObject(key).put(field,"otro"))));
        test(quality("[01:04]Una línea",WAITING)==TIMED);
        test(quality("[ar:Coro]\nTexto",WAITING)==PLAIN);
        test(quality("",REMOVED)==REMOVED);
        test("pending".equals(label(WAITING)));
        test("ready".equals(label(TIMED)) && "ready".equals(label(PLAIN)));
        test("removed".equals(label(REMOVED)) && "missing".equals(label(MISSING)));
        test(delay(MISSING,0,false)==3*DAY);
        test(delay(PLAIN,0,false)==7*DAY);
        test(delay(WAITING,1,false)==15*MINUTE);
        test(delay(WAITING,2,false)==30*MINUTE);
        test(delay(WAITING,8,false)==8*60*MINUTE);
        for(int failures=0;failures<10;failures++){
            test(delay(TIMED,failures,false)==NEVER);
            test(delay(REMOVED,failures,false)==NEVER);
            test(delay(PLAIN,failures,true)==NEVER);
            test(delay(PLAIN,failures,false)>0 && delay(PLAIN,failures,false)<NEVER);
        }
        test("off".equals(LyricSync.mode("off")));
        test("wifi".equals(LyricSync.mode("wifi")));
        test("all".equals(LyricSync.mode("all")));
        System.out.println("OK · "+checked+" reglas de caché, privacidad y reintentos de letras.");
    }
}

