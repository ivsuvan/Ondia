package es.ivsu.ondia;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.Arrays;
import java.util.List;

/** El plan de locución y el montaje de audio se pueden probar sin cargar el motor nativo. */
public final class TestProsody {
    private static int checks;
    private static void test(boolean ok,String message){
        checks++;
        if(!ok)throw new AssertionError(message);
    }
    private static List<Piper.Phrase> plan(String s,int count){
        List<Piper.Phrase> result=Piper.phrases(s,1f);
        test(result.size()==count,"Fragmentación inesperada ("+result.size()+") de "+s);
        if(count>0)test(result.get(0).pauseBefore==0,"Silencio inicial artificial");
        return result;
    }
    private static void phrasing(){
        plan("DJ, súbelo.",1);
        plan("¿Te acuerdas de «Where Is My Mind?»? Esta va por ti.",2);
        plan("El título es «Todo. Otra vez». Ojo al final.",2);
        plan("Se llama “¡Eh! ¿Quién está ahí?”. Vamos con ella.",2);
        plan("El tema “All Night (Live! In Madrid)” dura 3.5 minutos. De momento.",2);
        plan("Ahora suena R.E.M. Unplugged. Y después, otra joya.",2);
        plan("De J. S. Bach a Dr. Dre. Ni tan mal.",2);
        plan("Mira, Mr. Brightside. Vaya recuerdo.",2);
        plan("Ahora, Another Brick in the Wall, vol. 2. Atento.",2);
        plan("Arranca la cara B. Esa era la buena.",2);
        plan("El disco de EE. UU. que buscabas. Qué bueno.",2);
        plan("Hombre... pues claro. ¿Qué te pensabas?",2);
        plan("¿¡Otra vez!? ¡Qué remedio!",2);
        plan("¿Preguntas? ¡Sí! Otra. ¿De verdad? Claro. Vale. Te toca.",7);
        plan("  \n\t…  ",0);
        List<Piper.Phrase> single=plan("  ¿Y el DJ?\nEn la cocina.  ",2);
        test(single.get(0).text.equals("¿Y el diyéi?"),"Pronunciación de DJ");
        test(single.get(1).text.equals("En la cocina."),"Respuesta");
        List<Piper.Phrase> question=plan("¿Te acuerdas de todas aquellas cintas? Yo tampoco.",2);
        List<Piper.Phrase> answer=plan("El karaoke lo paga el que deje de cantar. Tengo un plan.",2);
        List<Piper.Phrase> linked=plan("Sin prisas. Esta va a necesitar algo de tiempo.",2);
        List<Piper.Phrase> hint=plan("Te iba a decir... Me callo.",2);
        test(hint.get(1).pauseBefore==plan("Te iba a decir… Me callo.",2).get(1).pauseBefore,
             "Los dos tipos de puntos suspensivos deben durar lo mismo");
        test(answer.get(1).pauseBefore>linked.get(1).pauseBefore,"Aire previo al remate");
        test(question.get(1).pauseBefore>answer.get(1).pauseBefore,"Aire tras pregunta");
        test(question.get(0).speed<1f && question.get(1).speed<question.get(0).speed,"Cierre con intención");
        test(linked.get(0).speed>linked.get(1).speed,"Entrada ágil");
        List<Piper.Phrase> longLine=plan("Hay una canción que siempre acabas olvidando, con lo bien que la recuerdas cuando suena. Esta vez voy a dejar que la escuches antes de decirte su nombre.",2);
        test(longLine.get(1).pauseBefore>linked.get(1).pauseBefore,"Respiración tras una frase larga");
        for(float rate:new float[]{.64f,.8f,1f,1.2f,1.42f}){
            List<Piper.Phrase> parts=Piper.phrases("¿Y si lo dejamos en una más? De acuerdo. Mañana madrugo, que conste.",rate);
            for(Piper.Phrase p:parts){
                test(p.speed>=.78f && p.speed<=1.28f,"Fuera de velocidades seguras");
                test(p.pauseBefore>=0 && p.pauseBefore<=525,"Pausa desmedida");
            }
        }
        List<Piper.Phrase> capped=plan("Hola. Hola. Hola. Hola. Hola. Hola. Hola. Hola. Hola. Hola. Hola. Adiós.",10);
        test(capped.get(9).text.endsWith("Adiós."),"Conservar el final del texto");
    }
    private static float[] tone(int lead,int tail,float level){
        float[] x=new float[lead+4410+tail];
        Arrays.fill(x,lead,lead+4410,level);
        return x;
    }
    private static void gap(int lead,int tail,int ms) throws Exception {
        Piper.Mix mix=new Piper.Mix();
        mix.push(tone(150,tail,.3f),0);
        mix.push(tone(lead,180,-.25f),ms);
        byte[] wav=mix.finish();
        ByteBuffer b=ByteBuffer.wrap(wav).order(ByteOrder.LITTLE_ENDIAN);
        test(b.getInt(24)==22050 && b.getInt(40)==wav.length-44,"WAV PCM incompleto");
        int end=0,start=-1,positive=0,negative=0;
        for(int i=44;i<wav.length;i+=2){
            short v=b.getShort(i);
            if(v>0){positive++;end=i;}
            if(v<0){negative++;if(start<0)start=i;}
        }
        test(positive==4410 && negative==4410,"No recortar la frase");
        test((start-end)/2-1==22050*ms/1000,"La pausa incluye el silencio real de los dos fragmentos");
    }
    private static void audio() throws Exception {
        gap(0,0,180);
        gap(130,1230,330);
        gap(8000,12500,170);
        gap(2000,1100,408);
        float[] x=tone(0,440,.30f),y=tone(880,0,-.25f);
        Arrays.fill(x,4410,x.length,.0013f);
        Arrays.fill(y,0,880,-.0012f);
        Piper.Mix noise=new Piper.Mix();
        noise.push(x,0);
        noise.push(y,308);
        ByteBuffer b=ByteBuffer.wrap(noise.finish()).order(ByteOrder.LITTLE_ENDIAN);
        test(b.getInt(40)==2*(8820+22050*308/1000),"Contar los bordes de baja energía");
        test(Math.abs(b.getShort(44))<Math.abs(b.getShort(244))/50,"Evitar clics al entrar");
        test(Math.abs(b.getShort(b.capacity()-2))<Math.abs(b.getShort(b.capacity()-202))/50,"Evitar clics al salir");
        Piper.Mix mix=new Piper.Mix();
        for(int i=0;i<30;i++)mix.push(tone(0,0,.25f),i==0?0:225);
        test(mix.finish().length>22050*2*12,"El montaje largo conserva todas las frases");
        boolean bad=false;
        try{mix.push(new float[300],300);}catch(IOException expected){bad=true;}
        test(bad,"Descartar una toma vacía en lugar de omitir una frase");
        bad=false;
        try{mix.push(tone(0,0,.2f),-1);}catch(IOException expected){bad=true;}
        test(bad,"Rechazar pausa negativa");
        bad=false;
        try{for(int i=0;i<150;i++)mix.push(tone(0,50,.25f),230);}
        catch(IOException expected){bad=true;}
        test(bad,"No entregar el audio truncado si no cabe");
    }
    public static void main(String[] args) throws Exception{
        phrasing();
        audio();
        System.out.println("OK · "+checks+" comprobaciones de fraseo y pausas del DJ.");
    }
}
