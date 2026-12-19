package es.ivsu.ondia;

import java.util.ArrayDeque;
import java.util.Arrays;
import java.util.HashSet;
import java.util.Random;
import java.util.Set;
import org.json.JSONObject;
import es.ivsu.ondia.Booth.Plan;
import es.ivsu.ondia.RadioDJ.Song;

/** Simula emisiones y precargas descartadas en la JVM, sin Internet ni motor TTS. */
public final class TestBooth {
    private static int checks;
    private static final String FACT="Para La luz del patio, Sira Nilo comparte cartel con un gato. Búscalo en la portada.";
    private static final String[] STYLES={"Cercano","Nocturno","Enérgico","Minimalista"};
    private static final String[] SLOTS={"madrugada","mañana","mediodía","tarde","noche"};

    private static Song song(String title,String artist,String album,long ms)throws Exception {
        return new Song(new JSONObject().put("id","id-"+title).put("title",title).put("artist",artist)
                .put("album",album).put("duration",ms));
    }

    private static void check(boolean ok,String message) {
        if (!ok)throw new AssertionError(message);
        checks++;
    }

    private static void valid(Plan p) {
        check(!p.local.isEmpty() && p.local.length()<=415,"Duración de guion "+p.local);
        int words=p.local.split("\\s+").length;
        check(words<=58 && p.length.equals(words<=8?"short":words<38?"medium":"long"),"Longitud de intervención "+p.local);
        check(!p.intent.isEmpty() && p.intent.length()<=420,"Consigna demasiado larga");
        check(!p.local.contains("null")&&!p.local.contains("<unknown>")&&!p.local.contains("..")
                &&!p.local.contains(" .")&&!p.local.contains(",.")&&!p.local.contains("  "),"Guion mal formado "+p.local);
    }

    private static Plan plan(Booth b,Song before,Song s,int i,boolean manual,String note,boolean online,String bias) {
        return b.plan(before,s,i==0,manual,STYLES[i%4],"Radio Sol","Alba",note,online,bias,i,SLOTS[i%5]);
    }

    private static int frequency(String bias,Song s,String kind,boolean research) {
        Booth b=new Booth(new Random(9473));
        int hit=0;
        for(int i=1;i<=360;i++) {
            // Precargas canceladas. No deben consumir ni la historia ni el tema de un chiste.
            Plan p=plan(b,null,s,i,false,research?"":FACT,research,bias);
            valid(p);
            if(kind.equals(p.kind))hit++;
            if("story".equals(p.kind))
                check(research?!p.local.contains("gato"):FACT.equals(p.local),"Procedencia del texto de reserva");
        }
        return hit;
    }

    private static void stories(Song s) {
        int humour=frequency("fun",s,"joke",false),music=frequency("music",s,"joke",false);
        int history=frequency("stories",s,"story",false),regular=frequency("mix",s,"story",false);
        check(humour>music*3 && humour>30,"Preferencia por el humor");
        check(history>regular && regular>5,"Preferencia por historias");
        check(frequency("stories",s,"story",true)>30,"Investigación con salida local independiente");
        Booth b=new Booth(new Random(32));
        Plan story=null;
        for(int i=1;i<100 && story==null;i++){
            Plan p=plan(b,null,s,i,false,FACT,true,"stories");
            if("story".equals(p.kind))story=p;
        }
        check(story!=null && FACT.equals(story.local),"Anécdota ausente");
        b.heard(story,"");
        for(int i=1;i<40;i++) {
            Plan p=plan(b,null,s,i,false,FACT,true,"stories");
            if("story".equals(p.kind)){b.heard(p,"El gato posa en la portada de La luz del patio."); break;}
            check(i<39,"Una precarga vacía consumió la anécdota");
        }
        for(int i=0;i<80;i++) {
            check(!"story".equals(plan(b,null,s,i,false,FACT,true,"stories").kind),"Anécdota repetida");
            check(!"story".equals(plan(b,null,s,i,false,"https://ejemplo.test/x",true,"stories").kind),"URL como anécdota");
            check(!"story".equals(plan(b,null,s,i,false,"",true,"stories").kind),"Investigación duplicada");
        }
        b.reset();
        boolean again=false;
        for(int i=0;i<50;i++)again|="story".equals(plan(b,null,s,i,false,FACT,false,"stories").kind);
        check(again,"Memoria de otra sesión");
    }

    private static void runStation(Song[] library) {
        Booth b=new Booth(new Random(772));
        Set<String> seen=new HashSet<>(),jokes=new HashSet<>();
        ArrayDeque<String> recent=new ArrayDeque<>();
        String last="";
        Song before=null;
        int marked=0;
        for(int i=0;i<640;i++){
            Song s=library[i%library.length];
            Plan p=plan(b,before,s,i,false,"",false,i%3==0?"fun":"mix");
            valid(p);
            check(!"story".equals(p.kind),"Se inventó una historia");
            check(!p.kind.equals(last),"Dos turnos iguales seguidos "+p.kind);
            check(!recent.contains(p.local),"Texto duplicado "+p.local);
            check(!p.local.contains("file:")&&!p.local.contains("Artista desconocido")&&!p.local.contains("Pista 02"),
                    "Marcador en antena");
            if("joke".equals(p.kind))jokes.add(p.local);
            if(p.local.contains("intermitente")||p.local.contains("persiana")||p.local.contains("zapatillas"))marked++;
            recent.addFirst(p.local);
            if(recent.size()>12)recent.removeLast();
            seen.add(p.kind);last=p.kind;
            b.heard(p,p.local);
            before=s;
        }
        check(seen.containsAll(Arrays.asList("intro","short","detail","station","callback","play","joke","link")),"Cobertura "+seen);
        check(marked>=2 && jokes.size()>=15,"Repertorio limitado");
    }

    private static void manual(Song s,Song before) {
        int specials=0;
        Booth b=new Booth(new Random(478));
        for (int i=0;i<160;i++) {
            Plan p=b.plan(before,s,true,true,STYLES[i%4],"","",FACT,false,"mix",i,SLOTS[i%5]);
            valid(p);
            check(!p.kind.equals("welcome")&&!p.kind.equals("link")&&!p.local.contains("Cuando arranque")
                    &&!p.local.contains("primera nota"),"Promesa de principio en una pausa");
            if(Arrays.asList("story","joke","detail","play").contains(p.kind))specials++;
            b.heard(p,p.local);
        }
        check(specials>=90,"Pocas intervenciones especiales a petición");
    }

    private static void callbacks(Song a,Song b,Song c) {
        Booth booth=new Booth(new Random(162));
        Plan joke=null;
        for(int i=1;i<=600 && joke==null;i++){
            Plan p=plan(booth,null,a,i,false,"",false,"fun");
            if(p.local.contains("triángulo"))joke=p;
        }
        check(joke!=null,"Falta chiste de referencia");
        for(boolean delivered:new boolean[]{true,false}){
            booth.reset();
            booth.heard(joke,delivered?joke.local:"Los aplausos, para el final.");
            Plan second=plan(booth,a,b,1,false,"",false,"music");
            booth.heard(second,second.local);
            boolean callback=false;
            for(int i=2;i<70;i++){
                Plan p=plan(booth,b,c,i,false,"",false,"mix");
                if("callback".equals(p.kind)&&p.local.contains("triángulo"))callback=true;
            }
            check(delivered==callback,"El recuerdo debe corresponder al texto emitido");
        }
    }

    private static void versions()throws Exception {
        Booth booth=new Booth(new Random(301));
        String[] editions={"(Live at Palacio)","[Acústica]","- Radio Edit","(Calle Remix)","(Instrumental)","- Demo",""};
        for(String suffix:editions) {
            Song s=song(suffix.isEmpty()?"Live":"Nada "+suffix,"El Oeste","",0);
            boolean detail=false;
            for(int i=1;i<40;i++) {
                Plan p=plan(booth,null,s,i,false,"",false,"music");
                if("detail".equals(p.kind)) detail=true;
            }
            check(detail!=suffix.isEmpty(),"Uso incorrecto de la etiqueta "+s.title);
        }
    }

    private static void blocks(Song first) {
        Booth b=new Booth(new Random(7221));
        Set<String> phrases=new HashSet<>();
        for(int i=0;i<7;i++) {
            Plan p=b.block("heavy metal","genre",4,first,"Cercano",false,"Alba");
            valid(p);
            check(p.kind.equals("block")&&!p.local.toLowerCase(java.util.Locale.ROOT).contains("rock"),
                    "Presentación heavy "+p.local);
            check(phrases.add(p.local),"Se repitió un guiño de estilo");
            b.heard(p,p.local);
        }
        for(String reason:new String[]{"genre","pulse","album","artist","mix"}) {
            for(int i=0;i<70;i++) {
                String label=reason.equals("genre")?"pop":reason.equals("pulse")?"medio tiempo":"Proyecto Inventado";
                Plan p=b.block(label,reason,3,first,STYLES[i%4],i%2==0,"Alba");
                valid(p);
                check(p.kind.equals("block"),"Tipo de intervención");
                check(!p.local.contains("Proyecto Inventado"),"Un artista o un disco no es una categoría "+p.local);
                check(!p.local.contains("heavy"),"Género inventado");
                b.heard(p,p.local);
            }
        }
        valid(b.block(null,null,0,null,null,false,null));
        Plan story=b.blockStory("Sira Nilo","artist",3,first,FACT);
        valid(story);
        check("block".equals(story.kind)&&story.local.endsWith(FACT),"Bloque con ficha "+story.local);
        b.heard(story,story.local);
        check(!b.blockStory("Sira Nilo","artist",3,first,FACT).local.contains(FACT),"Repetición de apertura con ficha");
        for(int i=1;i<30;i++)
            check(!"story".equals(plan(b,null,first,i,false,FACT,true,"stories").kind),"La ficha ya sonó en el bloque");
        valid(b.blockStory("rock","genre",3,first,null));
        String max=new String(new char[285]).replace('\0','x');
        Plan longStory=b.blockStory(max,"album",50,first,max);
        valid(longStory);
        check(longStory.local.contains(max),"Ficha truncada");
    }

    private static final String[] PERSONAS={"complice","melomano","sereno","canalla"};
    private static final String[] THEMES={"heavy metal","pop","medio tiempo","jazz","heavy metal","hip hop","indie",
            "rock clásico","ritmo intenso","ritmo tranquilo","heavy metal","flamenco","música electrónica","heavy metal","soul","funk","heavy metal"};
    private static final String[] NAMES={"Capitana","Enrique","Lola","Rita","Soleá","Yolanda","Julio","Santi","Carlos",
            "Lía","Kevin","José","Las hermanas Ruiz","Marc","Saúl","Tú","Los Críticos"};

    private static Song blockTrack(int i)throws Exception{
        return new Song(new JSONObject().put("title","El puerto").put("artist",NAMES[i%NAMES.length]).put("album","Suerte")
                .put("duration",180000).put("inBlocks",true));
    }
    private static String tagType(String tag){
        return tag.startsWith("ritmo")||tag.equals("medio tiempo")?"pulse":"genre";
    }

    private static void voices(boolean show)throws Exception{
        Set<String> directions=new HashSet<>(),openings=new HashSet<>();
        for(String id:PERSONAS) {
            Booth b=new Booth(new Random(932));
            b.setPersona(id);
            if(show)System.out.println(id);
            Song previous=null;
            int counts=0,shorts=0,named=0,seams=0;
            ArrayDeque<String> recent=new ArrayDeque<>();
            for(int i=0;i<17*8;i++){
                String tag=THEMES[i%THEMES.length];
                Song next=blockTrack(i);
                b.context(previous);
                Plan p=b.block(tag,tagType(tag),4,next,"Cercano",false,"Alba");
                if(show&&i<17)System.out.println("  "+tag+" — "+p.local);
                valid(p);
                if(i==0){directions.add(p.intent.split("\\.")[0]);openings.add(p.local);}
                if(p.local.length()<48)shorts++;
                String line=p.local.toLowerCase(java.util.Locale.ROOT);
                if(line.contains(tag))named++;
                if(line.contains("cuatro canciones"))counts++;
                if(previous!=null&&p.local.contains(previous.artist))seams++;
                if(tagType(tag).equals("pulse"))check(p.intent.contains("análisis local"),"Pulso ignorado en consigna");
                check(!recent.contains(p.local),"Duplicado en una sesión de tandas "+p.local);
                recent.addFirst(p.local);
                if(recent.size()>8)recent.removeLast();
                b.heard(p,p.local);
                previous=next;
            }
            if(show)System.out.println("  Menciones de estilo / recuentos / incisos / enlaces: "+named+"/"+counts+"/"+shorts+"/"+seams);
            check(counts>=2 && counts<40,"Abuso o ausencia de recuentos");
            check(named>20 && shorts>16 && seams>=2,"Faltan enlaces, categorías o incisos");
        }
        check(directions.size()==4 && openings.size()>=3,"Faltan personajes diferenciados");
    }

    private static void pulseAndMemory()throws Exception{
        Song one=blockTrack(0),two=blockTrack(1),three=blockTrack(2);
        Booth b=new Booth(new Random(9));b.setPersona("sereno");
        String[] tags={"ritmo tranquilo","medio tiempo","ritmo intenso"};
        for(String tag:tags){
            for(int i=0;i<50;i++){
                Plan p=b.block(tag,"pulse",3,one,"Cercano",false,"");
                check(!p.local.toLowerCase(java.util.Locale.ROOT).contains("heavy metal")&&p.intent.contains(tag),"Pulso sin inferir género");
                b.heard(p,p.local);
            }
        }
        b.reset();
        b.setPersona("complice");
        Plan x=null;
        for(int i=0;i<150&&x==null;i++){
            Plan p=b.block("jazz","genre",2,one,"Cercano",false,"");
            if(p.local.contains("un auricular para ti"))x=p;
        }
        check(x!=null,"Falta guiño del auricular");
        for(boolean aired:new boolean[]{false,true}){
            b.reset();
            b.heard(x,aired?x.local:"Solo un apunte.");
            b.context(one);
            Plan cut=b.block("indie","genre",2,two,"Cercano",false,"");
            b.heard(cut,cut.local);
            b.context(two);
            boolean callback=false;
            for(int i=0;i<100;i++){
                Plan p=b.block("rock","genre",3,three,"Cercano",false,"");
                if(p.local.contains("mi auricular"))callback=true;
            }
            check(callback==aired,"Un recuerdo necesita un antecedente emitido.");
        }
    }

    private static void lengthChoices(boolean show)throws Exception{
        for(boolean blocks:new boolean[]{false,true}){
            int automatic=0;
            for(String mode:new String[]{"auto","short","long"}){
                int shortOnes=0,longOnes=0,mediumOnes=0;
                for(String id:PERSONAS){
                    Booth booth=new Booth(new Random(5));
                    booth.setPersona(id);
                    booth.setLength(mode);
                    Song last=null;
                    String len="";
                    for(int i=0;i<100;i++){
                        Song song=blockTrack(i);
                        String tag=THEMES[i%THEMES.length];
                        booth.context(last);
                        Plan p=blocks?booth.block(tag,tagType(tag),3,song,"Cercano",false,""):
                                booth.plan(last,song,i==0,false,"Cercano","Ondia","","",false,"mix",3,"tarde");
                        valid(p);
                        check(!("long".equals(p.length)&&"long".equals(len)),"Dos turnos largos consecutivos");
                        if("short".equals(p.length))shortOnes++;
                        else if("long".equals(p.length))longOnes++;
                        else mediumOnes++;
                        booth.heard(p,p.local);
                        last=song;
                        len=p.length;
                    }
                }
                if(show)System.out.println((blocks?"Tandas ":"Normal ")+mode+" (breves, medias y largas) "
                        +shortOnes+", "+mediumOnes+", "+longOnes);
                if("auto".equals(mode)){
                    automatic=longOnes;
                    check(shortOnes>60 && mediumOnes>100 && longOnes>45 && longOnes<155,"Escasa variedad de duraciones.");
                }else if("short".equals(mode))check(shortOnes==400,"El modo breve debe limitar la duración.");
                else check(longOnes>automatic+20,"El modo reposado deja poco espacio al desarrollo.");
            }
        }
        // El límite también vale sin metadatos ni géneros de los que tirar.
        Booth sparse=new Booth(new Random(4725));
        sparse.setLength("short");
        Song none=new Song(new JSONObject());
        for(int i=0;i<100;i++){
            Plan p=i<50?sparse.block("","mix",3,none,"Cercano",false,""):
                    sparse.plan(none,none,false,false,"Cercano","Ondia","","",false,"mix",2,"tarde");
            check(p.length.equals("short"),"Inciso sin metadatos demasiado largo.");
            sparse.heard(p,p.local);
        }
    }

    private static void actualWords()throws Exception{
        Booth b=new Booth(new Random(345));b.setPersona("complice");b.setLength("long");
        Song song=blockTrack(0);
        Plan tape=null;
        for(int i=0;i<500&&tape==null;i++){
            Plan p=b.block("jazz","genre",3,song,"Cercano",false,"");
            if(p.local.contains("una cinta de noventa"))tape=p;
        }
        check(tape!=null && tape.length.equals("long"),"Falta la escena de la cinta");
        for(boolean aired:new boolean[]{true,false}){
            b.reset();
            b.heard(tape,aired?tape.local:"Hay una canción para ti.");
            b.context(song);
            Plan flash=null;
            for(int i=0;i<500&&flash==null;i++){
                Plan p=b.block("heavy metal","genre",3,song,"Cercano",false,"");
                if(aired)check(!p.length.equals("long"),"Una reserva descartada consumió el descanso.");
                if(p.local.equals("Un poco de heavy metal. ¿Te apuntas?"))flash=p;
            }
            check(flash!=null && flash.length.equals("short"),"Falta la cuña de heavy metal");
            b.heard(flash,flash.local);
            boolean reply=false;
            for(int i=0;i<160&&!reply;i++){
                Plan p=b.block("soul","genre",3,song,"Cercano",false,"");
                reply=p.local.contains("He arreglado lo de la dedicatoria");
                if(reply)check(p.length.equals("medium"),"Se espera un remate de extensión intermedia.");
            }
            check(reply==aired,"Un recuerdo nunca debe proceder de una propuesta que no se emitió.");
            b.reset();
            // Una voz externa puede haberse extendido aunque pidamos pocas palabras.
            b.heard(flash,tape.local);
            for(int i=0;i<40;i++)
               check(!b.block("jazz","genre",3,song,"Cercano",false,"").length.equals("long"),"Descanso tras voz de nube.");
            check(!b.blockStory("jazz","genre",3,song,tape.local).length.equals("long"),"Dos historias seguidas.");
        }
    }

    public static void main(String[] args)throws Exception {
        Song a=song("La luz del patio","Sira Nilo","Ventanas",183500);
        Song b=song("Kilómetro azul","Cruce","Trayecto",472000);
        Song c=song("Sal en el aire","Aire","Sal en el aire",92000);
        Song d=song("Los días largos","Sira Nilo","Ventanas",300000);
        Song e=song("Pista 02","Artista desconocido","file:/sdcard/musica",0);
        Song f=song("El patio","Aire","El patio",55000);
        stories(a);
        runStation(new Song[]{a,b,c,d,e,f});
        manual(a,b);
        callbacks(a,b,c);
        versions();
        blocks(a);
        voices(args.length>0&&"--ejemplos".equals(args[0]));
        pulseAndMemory();
        lengthChoices(args.length>0&&"--ejemplos".equals(args[0]));
        actualWords();
        System.out.println("Booth OK, "+checks+" comprobaciones");
    }
}
