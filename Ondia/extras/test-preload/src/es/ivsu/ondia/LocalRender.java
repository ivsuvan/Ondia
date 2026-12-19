package es.ivsu.ondia;
import android.speech.tts.*;
import android.os.*;
class LocalRender {
 interface Result { void finished(byte[] audio); }
 LocalRender(android.content.Context ctx){}
 void render(TextToSpeech tts,Voice chosen,String text,float rate,float pitch,Result result){
    Robot r=new Robot("local",text);
    r.done=()->new Handler(Looper.getMainLooper()).post(()->{r.completed=true;result.finished(r.failed?null:r.audio());});
 }
 void cancel(){}
 void close(){}
 boolean event(String id,boolean ok){return false;}
}
