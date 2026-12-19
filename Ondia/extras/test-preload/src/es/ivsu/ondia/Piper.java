package es.ivsu.ondia;
import java.util.*;
class Piper {
 static class Phrase { float speed; int pauseBefore; String raw; }
 static List<Phrase> phrases(String s,float f){return Collections.singletonList(new Phrase());}
 byte[] render(String text,int voice,float speed){return new Robot("piper",text).await();}
 byte[] renderKokoro(String text,String voice,float speed){return new Robot("kokoro",text).await();}
 void idle(){}
}
