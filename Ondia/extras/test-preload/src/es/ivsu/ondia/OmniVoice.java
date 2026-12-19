package es.ivsu.ondia;
import android.content.Context;

class OmniVoice {
    static byte[] render(Context app,String text,String voice,float pace){
        if(pace<.8f || pace>1.2f)throw new AssertionError("invalid pacing");
        return new Robot("omni",text).await();
    }
}
