package android.speech.tts;
import java.util.*;
public class Voice {
 public Locale getLocale(){return Locale.forLanguageTag("es-ES");}
 public String getName(){return "voz-es";}
 public Set<String> getFeatures(){return Collections.emptySet();}
 public boolean isNetworkConnectionRequired(){return false;}
 public int getQuality(){return 300;}
}
