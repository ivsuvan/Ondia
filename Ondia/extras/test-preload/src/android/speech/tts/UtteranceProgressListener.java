package android.speech.tts;
public abstract class UtteranceProgressListener{
 public abstract void onStart(String x);
 public abstract void onDone(String x);
 public abstract void onError(String x);
 public void onError(String x,int e){}
 public void onStop(String x,boolean b){}
}
