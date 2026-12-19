package android.speech.tts;
import java.util.*;
public class TextToSpeech{
 public static final int SUCCESS=0,QUEUE_FLUSH=0,QUEUE_ADD=1;
 public static class Engine{public static final String KEY_FEATURE_NOT_INSTALLED="missing";}
 public interface OnInitListener{void onInit(int x);}
 public TextToSpeech(android.content.Context c,OnInitListener l){l.onInit(SUCCESS);}
 public int setAudioAttributes(android.media.AudioAttributes a){return SUCCESS;}
 public int setOnUtteranceProgressListener(UtteranceProgressListener l){return SUCCESS;}
 public Set<Voice> getVoices(){return Collections.singleton(new Voice());}
 public int setVoice(Voice v){return SUCCESS;}
 public int setPitch(float p){return SUCCESS;}
 public int setSpeechRate(float s){return SUCCESS;}
 public int playSilentUtterance(long ms,int mode,String id){return SUCCESS;}
 public int speak(CharSequence text,int mode,android.os.Bundle b,String id){throw new AssertionError("Live TTS path not pre-rendered");}
 public int stop(){return SUCCESS;}
 public void shutdown(){}
}
