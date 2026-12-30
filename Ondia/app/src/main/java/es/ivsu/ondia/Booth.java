package es.ivsu.ondia;

import es.ivsu.ondia.RadioDJ.Song;
import java.text.Normalizer;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;
import java.util.Random;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Decisiones editoriales de la cabina. Funciona igual con voz local y de nube.
 * Una propuesta precargada o cancelada nunca entra en la memoria de antena. */
final class Booth {
    private final Random dice;
    private final ArrayDeque<Heard> history = new ArrayDeque<>();
    private static final int MEMORY = 64;
    private static final Pattern SPACE = Pattern.compile("[\\p{Cntrl}\\s]+");
    private static final Pattern MARKS = Pattern.compile("\\p{M}+");
    private static final Pattern NON_WORD = Pattern.compile("[^\\p{L}\\p{N}]+");
    private static final Pattern FILE = Pattern.compile("(?i)\\.(?:mp3|aac|ogg|flac|opus|wav|m4a|wma|m4b)$");
    private static final Pattern EDITION = Pattern.compile("[\\[(]([^\\[\\]()]+)[\\])]| [–—-] (.+)$");
    private static final Pattern EMPTY = Pattern.compile("(?iu)^(?:<?unknown>?(?: (?:artist|album))?|sin t[ií]tulo|este tema|null|(?:artista|[aá]lbum) desconocido|(?:track|pista)[ _-]*\\d+|\\d{1,2})$");
    private static final Pattern TECH = Pattern.compile("(?i)(?:://|file:|/storage/|/sdcard/|/users/|[a-z]:\\\\|www\\.|sk-[a-z0-9_-]{16,}|[^ ]+@[^ ]+\\.[a-z]{2,})");

    private String persona="complice", length="auto";
    private String basePersona=persona, baseLength=length;
    private Soul soul=Soul.DEFAULT;
    private Song outgoing;
    Booth(Random random) { this.dice = random; }

    /** El personaje se mantiene aunque cambie la voz que lo interpreta. */
    void setPersona(String id){
        basePersona="canalla".equals(id)||"melomano".equals(id)||"sereno".equals(id)?id:"complice";
        persona=soul.character(basePersona);
    }

    void setLength(String id){
        baseLength="short".equals(id)||"long".equals(id)?id:"auto";
        length=soul.span(baseLength);
    }

    void setSoul(String value){
        soul=Soul.from(value);
        persona=soul.character(basePersona);
        length=soul.span(baseLength);
    }

    private static int words(String phrase){
        int n=0;
        boolean inside=false;
        for(int i=0;i<phrase.length();i++){
            if(Character.isWhitespace(phrase.charAt(i)))inside=false;
            else if(!inside){n++;inside=true;}
        }
        return n;
    }

    private static String span(String line){
        int n=words(line);
        return n<=8?"short":n<38?"medium":"long";
    }

    // El reloj sigue lo emitido, incluso cuando el guion de la nube se aparta
    // de la propuesta local. Preparar o saltar una entrada no lo pone a cero.
    private boolean afterLong(){
        return !history.isEmpty()&&"long".equals(history.getFirst().length);
    }

    private String nextLength(String style,boolean manual,boolean block,Song track){
        if("short".equals(length))return "short";
        boolean leisurely="long".equals(length), minimal="Minimalista".equals(style);
        int small=leisurely?12:manual?14:29;
        int full=leisurely?57:manual?36:block?25:20;
        if("sereno".equals(persona)&&!leisurely){small+=9;full-=4;}
        if(minimal&&!leisurely){small=72;full=3;}
        if(!leisurely&&!manual&&!block&&track!=null&&track.duration>0&&track.duration<90000)full=0;
        if(afterLong()){full=0;small=leisurely?29:minimal?85:63;}
        int same=0;
        String last=history.isEmpty()?"":history.getFirst().length;
        for(Heard h:history){
            if(!last.equals(h.length))break;
            same++;
        }
        if("short".equals(last))small=same>1?0:small/3;
        if("medium".equals(last)&&same>=2){small+=13; if(full>0)full+=14; if(same>=3)small=100-full;}
        if(!leisurely&&!minimal&&full>0&&history.size()>=4){
            int gap=0;
            for(Heard h:history){if("long".equals(h.length))break;gap++;}
            if(gap>=4)full=Math.min(72,full+10*(gap-3));
        }
        int draw=dice.nextInt(100);
        return draw<full?"long":draw<small+full?"short":"medium";
    }

    /** Se pasa la pista real que precede a la propuesta, también en las precargas. */
    void context(Song previous){outgoing=previous;}

    private String direction(){
        if(soul.custom)return "";
        switch(persona){
            case "canalla":return "Humor seco cuando encaje. Puedes reírte de ti, nunca del oyente. ";
            case "melomano":return "Una observación musical precisa, sin dar lecciones. ";
            case "sereno":return "Confidencia a media voz. Una imagen pequeña, una pausa. Prescinde de exclamaciones y coletillas. ";
            default:return "Cercanía e ironía suave, sin frases de animador. ";
        }
    }

    static final class Plan {
        final String kind, intent, local, length;
        private final String form, artist, title, fact, theme, normalized;

        private Plan(String kind, String intent, String local, String form, String artist, String title, String fact, String theme) {
            this.kind = kind;
            this.intent = cut(intent, 420);
            this.local = local;
            this.normalized = fold(local);
            this.length = span(local);
            this.form = form;
            this.artist = artist;
            this.title = title;
            this.fact = fact;
            this.theme = theme;
        }
    }

    private static final class Heard {
        final Plan plan;
        final String spoken, length;
        Heard(Plan plan, String words) { this.plan=plan; spoken=fold(words); length=span(words); }
    }

    Booth snapshot(){return snapshot(32);}
    Booth snapshot(int count){
        Booth copy=new Booth(new Random(dice.nextLong()));
        copy.history.addAll(history);
        while(copy.history.size()>count)copy.history.removeLast();
        copy.persona=persona;copy.length=length;copy.outgoing=outgoing;
        copy.soul=soul;copy.basePersona=basePersona;copy.baseLength=baseLength;
        return copy;
    }

    void reset() { history.clear(); outgoing=null; }

    void heard(Plan plan, String spoken) {
        if (plan==null || spoken==null || spoken.trim().isEmpty()) return;
        history.addFirst(new Heard(plan, spoken));
        if (history.size() > MEMORY) history.removeLast();
    }

    private static String text(String raw) {
        return raw==null ? "" : SPACE.matcher(raw).replaceAll(" ").trim();
    }
    private static String cut(String s, int max) {
        if (s.length()<=max) return s;
        int space=s.lastIndexOf(' ',max);
        if (space>=max/2) return s.substring(0,space);
        return s.substring(0, Character.isHighSurrogate(s.charAt(max-1)) ? max-1 : max);
    }
    private static String label(String s, int max) {
        s=FILE.matcher(text(s)).replaceFirst("").replace('_',' ').trim();
        if (EMPTY.matcher(s).matches() || TECH.matcher(s).find() || fold(s).isEmpty()) return "";
        return cut(s,max);
    }
    private static String fold(String s) {
        String plain=Normalizer.normalize(s.toLowerCase(Locale.ROOT),Normalizer.Form.NFD);
        return NON_WORD.matcher(MARKS.matcher(plain).replaceAll("")).replaceAll(" ").trim();
    }
    private static String sentence(String s) {
        String t=text(s);
        if (t.isEmpty() || ".?!…".indexOf(t.charAt(t.length()-1))>=0) return t;
        return t+".";
    }
    private static String n(int count) {
        String[] small={"cero","una","dos","tres","cuatro","cinco","seis","siete","ocho","nueve","diez","once","doce"};
        return count>=0 && count<small.length ? small[count] : count==21 ? "veintiuna" : String.valueOf(count);
    }
    private static String songs(int count) {
        return count==1 ? "una canción" : count<=0 ? "unas cuantas canciones" : n(count)+" canciones";
    }
    private static boolean same(String a, String b) { return !a.isEmpty() && a.equalsIgnoreCase(b); }
    private static boolean mentions(String normalized, String word) {
        return !word.isEmpty() && (" "+normalized+" ").contains(" "+word+" ");
    }

    private int since(String kind) {
        int age=0;
        for (Heard h:history) { if (kind.equals(h.plan.kind)) return age; age++; }
        return MEMORY+1;
    }
    private boolean said(String name, int horizon) {
        if (name.isEmpty()) return true;
        String token=fold(name);
        for (Heard h:history) {
            if (horizon--<=0) break;
            if (mentions(h.spoken,token)) return true;
        }
        return false;
    }

    /** Primero se sortea el tipo de intervención, después un giro poco usado de ese tipo.
     * Añadir veinte chistes al repertorio no hace que toda la programación se vuelva cómica. */
    private final class Menu {
        final String artist,title,album;
        String theme="";
        final Map<String,ArrayList<Plan>> choices = new LinkedHashMap<>();
        Menu(String artist,String title,String album){ this.artist=artist;this.title=title;this.album=album; }
        void add(String kind,String form,String line,String intent) { add(kind,form,line,intent,""); }
        void add(String kind,String form,String line,String intent,String fact) {
            if((soul.noJokes&&"joke".equals(kind)) || (soul.noWelcome&&"welcome".equals(kind)))return;
            String complete=sentence(line);
            if (complete.isEmpty() || complete.length()>415 || words(complete)>58) return;
            ArrayList<Plan> group=choices.get(kind);
            if (group==null) { group=new ArrayList<>();choices.put(kind,group); }
            group.add(new Plan(kind,direction()+intent,complete,form,artist,title,fact,theme));
        }

        // Se elige una pieza entera. Nunca se cortan frases o anécdotas por tiempo.
        // Una idea reciente cede el sitio aunque ahora incluya otros metadatos.
        void prefer(String requested){
            boolean block=choices.containsKey("block");
            if(soul.brief&&"short".equals(length)){
                // Un repertorio agotado puede repetir un giro, nunca alargar a la fuerza el turno.
                for(ArrayList<Plan> group:choices.values())group.removeIf(p->!"short".equals(p.length));
                choices.values().removeIf(ArrayList::isEmpty);
                if(choices.isEmpty())add(block?"block":"short","brief-music","Seguimos con música.","Cede el paso a la canción.");
            }
            Map<String,ArrayList<Plan>> selected=new LinkedHashMap<>();
            // La preferencia de duración no debe volver a introducir una expresión vetada.
            for(ArrayList<Plan> group:choices.values())group.removeIf(p->soul.vetoLocal(p.normalized,artist,title,album));
            choices.values().removeIf(ArrayList::isEmpty);
            if(choices.isEmpty()){
                String tag=!title.isEmpty()?title:!artist.isEmpty()?artist:"Música";
                add(block?"block":"short","credit-only",tag,"Da paso al tema sin fórmulas de entrada.");
            }
            int best=-1;
            for(ArrayList<Plan> group:choices.values()) for(Plan p:group) {
                boolean longForm="long".equals(p.length);
                if(longForm&&afterLong()||"short".equals(length)&&!"short".equals(p.length))continue;
                if(!block&&since(p.kind)==0)continue;
                String spoken=p.normalized;
                int rank=requested.equals(p.length)?12:"medium".equals(p.length)?6:"short".equals(p.length)?4:2;
                int age=0;
                for(Heard h:history){
                    if(age<(longForm?MEMORY:block?16:12)&&spoken.equals(h.spoken)){rank=-1;break;}
                    if(age<6&&Soul.sameEdge(spoken,h.spoken)){rank=-1;break;}
                    if(h.plan.form.equals(p.form)){
                        if(longForm&&age<20){rank=-1;break;}
                        if(age<(block?9:5))rank-=3;
                    }
                    age++;
                }
                if(rank<0||rank<best)continue;
                if(rank>best){best=rank;selected.clear();}
                selected.computeIfAbsent(p.kind,key->new ArrayList<>()).add(p);
            }
            if(!selected.isEmpty()){
                choices.clear();
                choices.putAll(selected);
            }
        }

        // Elige la entrada que mejor respira en antena. El desempate es aleatorio.
        Plan fresh(String kind) {
            Plan best=null;
            int bestScore=-1,tied=0;
            for (Plan p:choices.get(kind)) {
                int score=100,age=0;
                String normalized=p.normalized;
                for (Heard h:history) {
                    if (h.spoken.equals(normalized)) score=Math.min(score,age);
                    if (h.plan.form.equals(p.form)) score=Math.min(score,38+age);
                    age++;
                }
                if (score==100 && p.form.startsWith("title-")) score+=20;
                if (score==100 && p.form.startsWith("host-")) score+=12;
                if (score>bestScore) { bestScore=score;best=p;tied=1; }
                else if (score==bestScore && dice.nextInt(++tied)==0) best=p;
            }
            return best;
        }

        Plan pick(String bias,boolean manual,String style,boolean specific,boolean known) {
            int sum=0; Plan chosen=null;
            for(String kind:choices.keySet()){
                int age=since(kind);
                if (age==0 && choices.size()>1) continue;
                Plan p=fresh(kind);
                int weight;
                switch(kind){
                    case "story": weight="stories".equals(bias)?150: ("music".equals(bias)?50:known?62:29); break;
                    case "joke": weight="fun".equals(bias)?148:("music".equals(bias)?4:("stories".equals(bias)?14:32)); break;
                    case "detail": weight="music".equals(bias)||p.form.startsWith("title-")?55:22;break;
                    case "link": weight="music".equals(bias)?55:28;break;
                    case "play": weight=specific?52:("fun".equals(bias)?36:13);break;
                    case "welcome": weight=51;break;
                    case "callback": weight=37;break;
                    case "short": weight=16;break;
                    case "station": weight=9;break;
                    default: weight=16;break;
                }
                if ("melomano".equals(persona) && ("detail".equals(kind)||"story".equals(kind))) weight+=25;
                if ("canalla".equals(persona) && ("joke".equals(kind)||"callback".equals(kind))) weight+=21;
                if ("sereno".equals(persona)){
                    if ("joke".equals(kind)&&!"fun".equals(bias))weight=Math.max(1,weight/5);
                    if ("short".equals(kind)||"intro".equals(kind))weight+=26;
                }
                if (manual) {
                    boolean special="story".equals(kind)||"joke".equals(kind)||"detail".equals(kind)||"play".equals(kind);
                    weight=special?weight*2:Math.max(1,weight/3);
                }
                if ("Minimalista".equals(style)) {
                    if ("short".equals(kind))weight*=4;
                    if (p.local.length()>95)weight=Math.max(1,weight/3);
                }
                if ("Nocturno".equals(style) && "joke".equals(kind) && !"fun".equals(bias))weight/=2;
                if ("Enérgico".equals(style) && ("link".equals(kind)||"play".equals(kind)))weight+=8;
                if (soul.close&&("intro".equals(kind)||"callback".equals(kind)))weight+=32;
                if (soul.music&&("link".equals(kind)||"detail".equals(kind)))weight+=48;
                if (soul.humorous&&"joke".equals(kind))weight+=60;
                if (age==1 && !"fun".equals(bias) && !"stories".equals(bias)) weight/=2;
                if (age==2 && "station".equals(kind)) weight=1;
                String normalized=p.normalized;
                int i=0;
                for (Heard h:history) {
                    if (i<12 && normalized.equals(h.spoken)) { weight=0;break; }
                    if (i<9 && p.form.equals(h.plan.form)) weight=Math.max(1,weight/7);
                    i++;
                }
                if (weight>0 && dice.nextInt(sum+=weight)<weight) chosen=p;
            }
            if (chosen!=null) return chosen;
            return fresh(choices.keySet().iterator().next());
        }
    }

    /** Enlace sobre el final de una canción cuando la lista es privada.
     * Son frases completas. Un título largo cede su sitio a otro enfoque. */
    Plan bridge(Song song,String style,String listener){
        String artist=label(song.artist,54),title=label(song.title,76),album=label(song.album,64);
        String name=label(listener,36);
        Menu menu=new Menu(artist,title,album);
        String intent="Despide la canción que está terminando. La siguiente es desconocida. "
                +"No anuncies títulos ni artistas nuevos. Una sola frase, sin saludar ni cerrar la emisión.";
        if(!title.isEmpty()){
            menu.add("short","bye-title","Ahí queda "+title,intent);
            menu.add("short","bye-end","Así termina "+title,intent);
            menu.add("short","bye-name","Por si buscabas el título. "+title,intent);
            menu.add("short","bye-played","Acaba de sonar "+title,intent);
            if(!artist.isEmpty())menu.add("short","bye-credit","Eso era "+title+", de "+artist,intent);
        }
        if(!artist.isEmpty()){
            menu.add("short","bye-artist","Dejamos aquí a "+artist,intent);
            menu.add("short","bye-last","Unos segundos más con "+artist,intent);
            menu.add("short","bye-heard","Acabamos de escuchar a "+artist,intent);
        }
        if(!album.isEmpty() && !same(album,artist) && !same(album,title))
            menu.add("short","bye-album","El disco se llama "+album,intent);
        if(!name.isEmpty() && !said(name,6))
            menu.add("short","bye-you","¿Con qué parte te quedas, "+name+"?",intent);
        if("sereno".equals(persona) || "Nocturno".equals(style)){
            menu.add("short","bye-fade","Dejamos que se apague despacio.",intent);
            menu.add("short","bye-space","Un respiro. Y seguimos.",intent);
            menu.add("short","bye-second","Aquí me quedaría un segundo más.",intent);
        }else if("canalla".equals(persona) && !soul.noJokes){
            menu.add("short","bye-bis","Por poco le doy a repetir.",intent);
            menu.add("short","bye-late","Justo ahora me aprendía la letra.",intent);
            menu.add("short","bye-sing","Iba a cantar. Ya pasó el peligro.",intent);
        }else if("melomano".equals(persona)){
            menu.add("short","bye-listen","Fíjate en cómo se va.",intent);
            menu.add("short","bye-call","¿La reconocerías solo por el final?",intent);
            menu.add("short","bye-first","Me gustan estos últimos compases.",intent);
        }else{
            menu.add("short","bye-save","Esta me la guardo para luego.",intent);
            menu.add("short","bye-fast","¿A ti también se te hizo corta?",intent);
            menu.add("short","bye-send","¿A quién se la mandarías?",intent);
        }
        menu.add("short","bye-more","Nos queda música. Seguimos.",intent);
        menu.add("short","bye-moment","Me quedo con ese final.",intent);
        menu.add("short","bye-last-note","Hasta la última nota.",intent);
        menu.add("short","bye-handover","Vamos a por otra.",intent);
        menu.choices.get("short").removeIf(p->!"short".equals(p.length));
        menu.prefer("short");
        return menu.fresh("short");
    }

    Plan plan(Song previous,Song song,boolean first,boolean manual,String style,String station,String listener,
              String fact,boolean allowResearch,String bias,int played,String slot) {
        style=soul.tone(style);
        bias=soul.preference(bias);
        if(soul.noStories){fact="";allowResearch=false;}
        String artist=song==null?"":label(song.artist,54),title=song==null?"":label(song.title,76);
        String album=song==null?"":label(song.album,64);
        String by=previous==null?"":label(previous.artist,54), prior=previous==null?"":label(previous.title,76);
        String stationName=label(station,46),name=label(listener,36);
        if (stationName.isEmpty())stationName="Ondia";
        if (said(name,5))name="";
        String address=name.isEmpty()?"":", "+name;
        String credit=title.isEmpty()?artist:title+(artist.isEmpty()?"":", de "+artist);
        String localized=credit.isEmpty()?"":sentence(credit);
        boolean night="madrugada".equals(slot)||"noche".equals(slot);
        Menu m=new Menu(artist,title,album);
        String lead=manual?"En cuanto vuelva la música":"Cuando arranque";
        if(first&&!manual){
            if ("Nocturno".equals(style) && !night) {
                m.add("welcome","quietOpen","Bienvenida la calma. Me acerco un poquito al micro y empezamos. "+localized,
                      "Saluda con intimidad, casi al oído. No presupongas que es de noche.");
            } else if (night) {
                m.add("welcome","nightDoor","Pasa, que a estas horas hay sitio de sobra. "+localized,
                      "Abre en tono íntimo, como quien deja una luz encendida. Una frase y música.");
                m.add("welcome","nightLow","Buenas noches"+address+". Cerquita del micro para no despertar a nadie. "+localized,
                      "Da la bienvenida a una sola persona. Un detalle cotidiano de la noche.");
            } else {
                m.add("welcome","start","Qué bien que hayas venido"+address+". Mira por dónde vamos a empezar. "+localized,
                      "Entra a media conversación, como si acabaras de elegir el primer disco.");
                m.add("welcome","switch","Ya puedes soltar el botón"+address+". De la música me encargo yo. "+localized,
                      "Abre con un guiño a quien acaba de pulsar reproducir. Una sola frase.");
            }
            m.add("welcome","tune","Aquí "+stationName+". Ponte a gusto"+address+". "+localized,
                  "Bienvenida brevísima, como si acabaras de abrir el micro. No uses saludo de locutor genérico.");
        }
        if (!credit.isEmpty()) {
            if (!title.isEmpty())m.add("intro","credit","Por si luego te preguntas cómo se llamaba. "+localized,
                  "Menciona el título como respuesta a una pregunta imaginaria. Evita leer una ficha.");
            m.add("short","cut",localized,"Da solo el dato que hace falta para reconocer el tema. Siete palabras si caben.");
            if (!artist.isEmpty()&&!title.isEmpty()){
                m.add("intro","artistFirst",artist+" con "+title,"Empieza por el artista. Un inciso y directamente a la música.");
                m.add("intro","startWith",manual?"Lo que estábamos escuchando era "+localized:"Te dejo con "+localized,
                      "Identifica la canción en una frase de conversación, sin indicativo ni presentación personal.");
            }
            if (!album.isEmpty()&&!same(album,artist)){
                if (same(album,title))
                    m.add("detail","titleAlbum","Una sola pista para acordarse de dos cosas. El tema y el disco se llaman "+title,
                          "La canción y el álbum tienen el mismo título. Sácale un poco de juego a esa coincidencia.");
                else {
                    m.add("detail","album","Por si luego quieres buscar el disco, se llama "+sentence(album)+" "+localized,
                          "Recomienda dónde encontrar el tema mencionando el álbum de forma casual.");
                    if (!title.isEmpty()) m.add("detail","titles",sentence(album)+" Ese es el disco. Y esta, "+title,
                          "Juega con los nombres del disco y el tema, sin atribuirles un significado real.");
                }
            }
        }
        if (!title.isEmpty() && !artist.isEmpty()) {
            m.add("short","shortArtist","Ahora, "+artist,"Solo el artista. No añadas nada más.");
            if (!manual) m.add("short","justTitle","Va "+title,"Entra directamente con el título. Deja una pausa pequeña al final.");
        }
        if(!said(stationName,4)) {
            m.add("station","dial","Si esto tuviera una ruedecita para sintonizar, yo la dejaría aquí. "+stationName,
                  "Un indicativo actual con un guiño a la época de la radio de dial. No añadas una despedida.");
            m.add("station","name","Estás en "+sentence(stationName)+" "+localized,
                  "Di el nombre de la emisora de pasada, y solo uno de los dos, artista o título.");
        }
        if(!name.isEmpty() && !first && played>=2 && !credit.isEmpty()) {
            m.add("intro","toYou",name+", esta va para ti. "+localized,
                  "Dedica el tema al oyente por su nombre sin presuponer que conoce la canción.");
        }
        m.add("short","go",manual?"Te devuelvo la canción.":"Todo tuyo.",
              "Dos o tres palabras cómplices. No hagas un segundo cierre.");
        m.add("play","listen",lead+", a ver en qué te fijas primero. ¿En la melodía o en el ritmo?",
              "Propón un pequeño juego de escucha. Pregunta por un detalle sin afirmar de antemano qué suena.");
        m.add("play","albumArt","Si tuvieras que hacerle una foto a esta canción, ¿dónde irías a hacerla?",
              "Invita a imaginar una portada para el tema a partir del título. Evita topicazos de viaje.");
        m.add("play","postcard","Piensa en alguien a quien le mandarías esta canción. Ya tienes la dedicatoria.",
              "Haz que quien escucha piense en una persona concreta, sin pedir respuesta ni usar su nombre.");
        if (!title.isEmpty() && !title.endsWith("?"))
            m.add("play","film","¿Qué escena de una película titularías "+title+"?",
                  "Improvisa la primera imagen de una película ficticia cuyo título sea el del tema. Marca que es imaginación.");
        if (!manual && !first && previous!=null) {
            if (Song.same(previous,song)&&!credit.isEmpty()) {
                m.add("link","again","¿Otra vez? Pues otra vez. Hay canciones que piden bis.",
                      "Repite la misma canción con un guiño breve, sin suponer quién lo decidió.");
            } else if (same(by,artist)) {
                m.add("link","double","¿Y si nos quedamos un poquito más con "+artist+"? "+sentence(title),
                      "Seguimos con el mismo artista, pero cambiamos de tema. Haz un relevo rápido.");
                if (same(album,previous.album))
                    m.add("link","stay","Ni siquiera hay que cambiar de disco. Seguimos en "+sentence(album)+" "+sentence(title),
                          "Mismo artista, mismo disco. Destaca la continuidad sin afirmar que sean pistas contiguas del álbum.");
            } else if (same(title,prior) && !by.isEmpty()&&!artist.isEmpty()) {
                m.add("link","twins","El título se queda. Cambiamos de "+by+" a "+artist,
                      "Dos títulos iguales y distintos artistas. No des por hecho que sea una versión.");
            } else if (!by.isEmpty()&&!artist.isEmpty()) {
                m.add("link","change","Ahí se queda "+sentence(by)+" Y por aquí asoma "+artist,
                      "Despide al artista anterior y recibe a quien entra con un giro breve. Sin inventar conexiones.");
                m.add("link","handover","De "+by+" a "+artist+" en lo que dura esta frase.",
                      "Pasa el micro entre los dos artistas en una sola frase de menos de quince palabras.");
                if (!prior.isEmpty()&&!title.isEmpty()&&!same(title,prior))
                    m.add("link","bill","Si esto fuera un programa doble, en el cartel pondría "+prior+" y "+title,
                          "Monta un programa doble imaginario con los títulos de ambas canciones.");
            }
        }
        if (!manual && !first && since("callback")>3 && history.size()>=2)
            addCallback(m,localized);
        if (!manual && !first && !artist.isEmpty() && !same(by,artist) && since("callback")>3 && history.size()>=2) {
            int i=0;
            for (Heard h:history) {
                if (++i>6)break;
                if (i<2 || !same(h.plan.artist,artist)) continue;
                if (!title.isEmpty() && same(h.plan.title,title)) {
                    m.add("callback","recognise","A ver cuántas notas necesitas para reconocerla. Esta ya ha pasado por aquí.",
                          "Este tema ya pasó por la sesión. Juega a reconocer su arranque. No reveles artista ni título.");
                } else if (!title.isEmpty() && !h.plan.title.isEmpty() && mentions(h.spoken,fold(h.plan.title))) {
                    m.add("callback","lastVisit","Antes fue "+sentence(h.plan.title)+" Vuelve "+artist+", esta vez con "+title,
                          "Recupera una mención anterior de este artista entre las frases recientes. Si no está clara, limítate a decir que vuelve.");
                } else {
                    m.add("callback","return","¿A que te suena el nombre? Vuelve "+artist,
                          "Vuelve el artista después de algún otro tema. Haz una llamada breve al recuerdo, sin concretar cuánto tiempo ha pasado.");
                }
                break;
            }
        }
        addVersion(m,title);
        addTiming(m,song,first?null:previous,manual,night,slot,localized);
        boolean special=addTitlePlay(m,title,localized);
        if(!soul.noJokes)addHumour(m,night,slot);
        addVoice(m,artist,title,album,localized,manual,first,night,previous);
        addInterludes(m,previous,song,manual,first,night,album,"");
        String note=text(fact);
        if (note.length()>285 || words(note)>58 || TECH.matcher(note).find())note="";
        boolean factKnown=!note.isEmpty(),repeated=false;
        for (Heard h:history) {
            if (factKnown && h.plan.fact.equals(note)) { repeated=true; break; }
            if (!factKnown && h.plan.kind.equals("story") && same(h.plan.artist,artist) && same(h.plan.title,title)) {
                repeated=true;break;
            }
        }
        if (!repeated && factKnown) {
            m.add("story","file-"+note.hashCode(),note,
                  "Cuenta este dato de la ficha como una pequeña historia. Empieza por el detalle raro y reserva el nombre para el remate si cuadra. Sin añadir hechos.",note);
            addFactLead(m,note,"story","");
        } else if (!repeated && text(fact).isEmpty() && allowResearch && !artist.isEmpty() && !"short".equals(length) && !"Minimalista".equals(style)) {
            // Si la búsqueda falla, el locutor local dice una línea completa y no inventa la anécdota.
            Plan fallback=m.fresh(soul.noJokes?"play":"joke");
            if ("short".equals(fallback.length))fallback=m.fresh("play");
            if (!"short".equals(fallback.length))m.add("story",fallback.form,fallback.local,
                  "Busca una anécdota documentada de la canción, su grabación o su intérprete. Cuéntala con sencillez. Sin bulos ni palabras textuales inventadas.");
        }
        m.prefer(nextLength(style,manual,false,song));
        return m.pick(bias,manual,style,special,factKnown);
    }

    // Una entrada escrita para la curiosidad concreta del archivo, sin alterar
    // el dato, su coincidencia con el título ni el enlace que lo acompaña.
    private void addFactLead(Menu m,String note,String kind,String task){
        String key=fold(note),lead="";
        if(key.contains("doscientas copias")&&key.contains("mecano"))
            lead="Tener un disco y conseguir que alguien te lo ponga en la radio son dos cosas muy distintas.";
        else if(key.contains("estopa")&&key.contains("el ballenero"))
            lead="A mí me encantaría revolver en la papelera de los primeros ensayos de una banda.";
        else if(key.contains("el viaje de copperpot"))
            lead="¿Qué haces cuando se te atasca un nombre? Igual va a ser mejor parar un rato.";
        else if(key.contains("amaral")&&key.contains("marta"))
            lead="Cada vez que sale un nombre propio en una canción me quedo con la misma duda. ¿Esa persona se reconocerá?";
        else if(key.contains("calella de palafrugell"))
            lead="Hay discos que te dan ganas de abrir una ventana. En este caso hasta sabemos dónde estaba la ventana.";
        else if(key.contains("scrambled eggs"))
            lead="Antes de ponerle nombre a una canción yo probaría a decirlo en voz alta. Aunque igual eso nos privaría de cosas como esta.";
        else if(key.contains("semaforo")&&key.contains("billie eilish"))
            lead="La próxima vez que estés esperando para cruzar una calle, escucha un segundo. A lo mejor ahí hay una canción.";
        else if(key.contains("mason")&&key.contains("peniques"))
            lead="A veces me pregunto cómo sería hacer la lista de la compra para grabar un disco.";
        else if(key.contains("sting")&&key.contains("piano"))
            lead="Si hubiera un botón de borrar para los pequeños desastres de un estudio, yo le pondría una tapa de seguridad.";
        else if(key.contains("ac dc")&&key.contains("campana"))
            lead="Me quedé pensando en lo que tuvo que costar mover esto. Y todavía había que encontrarle el sonido.";
        else if(key.contains("shakira")&&key.contains("tiendas"))
            lead="Hay una frase que da miedo cuando das un trabajo por terminado. Espera, que tengo una idea.";
        else if(key.contains("michael jackson")&&key.contains("compases"))
            lead="Si alguna vez discutes con alguien sobre cuánto debería durar una introducción, acuérdate de esta historia.";
        else if(key.contains("prince")&&key.contains("el bajo"))
            lead="Resulta curioso lo que se echa de menos en una canción solo cuando alguien te dice que falta.";
        else if(key.contains("brian may")&&key.contains("palmas"))
            lead="Te propongo una prueba. Da dos palmadas, si puedes. Qué poquita cosa suena, ¿verdad?";
        else if(key.contains("coldplay")&&key.contains("extras"))
            lead="A veces el tiempo te estropea un rodaje y te acaba haciendo el favor del año.";
        else if(key.contains("soda stereo")&&key.contains("la primera"))
            lead="Yo a la primera toma le pondría una etiqueta bien grande. Guardar, por si acaso.";
        if(!lead.isEmpty())m.add(kind,"file-lead-"+note.hashCode(),lead+" "+note,
              task+"Abre con una observación personal ligada a la ficha. Da espacio al dato y termina en su remate. No añadas hechos.",note);
    }

    /** Una escena puede servir de despedida entre dos temas o de entrada a una
     * tanda. El comienzo y el cierre se escriben juntos para cada escena. */
    private void scene(Menu m,String task,String kind,String form,String line,String cue){
        if(soul.noJokes&&"joke".equals(kind))return;
        m.add(task.isEmpty()?kind:"block",form,line,task+cue);
    }

    private void addInterludes(Menu m,Song before,Song song,boolean manual,boolean first,
                               boolean night,String album,String task){
        boolean block=!task.isEmpty();
        String title=m.title,artist=m.artist;
        String old=before==null?"":label(before.title,52),by=before==null?"":label(before.artist,42);
        boolean link=before!=null&&!manual&&!first;
        // Intervenciones que admiten un silencio al final. También sirven si
        // los archivos no tienen un título o un intérprete utilizables.
        scene(m,task,"intro","aside-dedicate","Esta es para ti.",
              "Una dedicatoria de cuatro palabras.");
        scene(m,task,"play","aside-tap","¿La reconoces?",
              "Invita a reconocer la canción. Una sola pregunta corta.");
        scene(m,task,"short","aside-room","Hazle un hueco a esta.",
              "Pide un hueco para la canción con mucha cercanía.");
        scene(m,task,"intro","aside-nohint","Esta vez, sin pistas.",
              "No des pistas. Deja que la descubra.");
        scene(m,task,"short","aside-ready",manual?"Te dejo seguir.":"Dale.",
              "Una o dos palabras al dar paso a la música.");
        scene(m,task,"short","aside-nod","Sí. Esta.",
              "Una duda breve ya resuelta.");
        scene(m,task,"joke","aside-applause","Los aplausos, para luego.",
              "Un amago de solemnidad en cuatro palabras.");
        scene(m,task,"short","aside-listen","Escucha esto.",
              "Invita a escuchar con dos palabras.");
        scene(m,task,"play","aside-test","A ver qué te parece.",
              "Pregunta implícita, antes de escuchar.");
        scene(m,task,"intro","aside-wager","Aquí va mi apuesta.",
              "Lanza tu apuesta en una sola frase.");
        scene(m,task,"joke","aside-breath","¿Yo? Hoy vengo a hacer los coros.",
              "Una broma muy corta a tu costa.");
        scene(m,task,"short","aside-close","Cerquita. Así.",
              "Acércate un instante al micro.");
        scene(m,task,"play","aside-pardon","¿Me dejas poner una más?",
              "Pide una canción más, de pasada.");
        scene(m,task,"intro","aside-pocket","Me guardaba esta.",
              "Un pequeño secreto entre dos.");
        scene(m,task,"short","aside-full","Y ahora, música.",
              "Da paso en tres palabras.");
        scene(m,task,"play","aside-opinion","Me interesa tu veredicto.",
              "Quieres saber su opinión. No solicites una respuesta.");
        scene(m,task,"joke","aside-curtain","Con permiso. Me quito.",
              "Autodespedida rápida con un punto de humor.");
        scene(m,task,"intro","aside-ear","Esta, al oído.",
              "Dedicatoria muy breve, casi en voz baja.");
        scene(m,task,"short","aside-alone","Os dejo a solas.",
              "Cede el sitio a la música.");
        scene(m,task,"play","aside-trust","¿Te fías de mí?",
              "Una pregunta de confianza, muy corta.");
        scene(m,task,"intro","aside-first","Me hacía ilusión ponértela.",
              "Confidencia de una sola frase.");
        if(!artist.isEmpty())scene(m,task,"intro","aside-head",sentence(artist)+" Qué ganas.",
              "Solo el artista y las ganas que te hacía ponerlo.");
        if(!title.isEmpty())scene(m,task,"intro","aside-title",sentence(title),
              "Solo el título. Deja que el nombre haga el trabajo.");
        if(link&&!by.isEmpty()&&!same(by,artist))
            scene(m,task,"link","aside-exit","Así se despide "+by,"Despide a quien acaba de sonar.");
        if(link&&!old.isEmpty()&&!same(old,title)&&!title.isEmpty()){
            scene(m,task,"link","page-ticket","Si me dejas hacer un poco de trampa, voy a poner estos dos títulos juntos. "+
                    sentence(old)+" Y ahora, "+sentence(title)+
                    " Imagínatelos en una entrada de cine, en sesión doble. Yo iría. Eso sí, por cómo se llaman no tengo ni idea de qué me voy a encontrar.",
                    "Improvisa un programa doble de cine con los dos títulos. Es una fantasía, no una comparación del sonido.");
        }
        if(link&&!by.isEmpty()&&!artist.isEmpty()&&!same(by,artist)){
            scene(m,task,"link","page-door","Me hace gracia pensar en el cambio de turno en esta radio. Imagínate que al abrirse la puerta del estudio se cruzasen "+
                    by+" y "+sentence(artist)+" A mí me encantaría oír esa conversación. Aunque igual se limitan a preguntar dónde está el café.",
                    "Imagina un cruce en la puerta de la emisora entre los dos artistas. Solo una escena hipotética.");
            scene(m,task,"link","page-order","¿Sabes qué me da rabia? Poner dos canciones juntas y que luego, al oírlas por separado, me falte la otra. "+
                    "Voy a correr el riesgo. Acaba de sonar "+sentence(by)+" A ver si a partir de hoy, cuando termine esa, echas de menos a "+artist,
                    "Habla del efecto de acostumbrarse a escuchar dos temas seguidos. Enlaza los dos nombres.");
        }
        if(!title.isEmpty()&&title.length()<=48){
            scene(m,task,"play","page-credits","Voy a hacerte una pregunta un poco rara. Si al final del día salieran unos títulos de crédito con toda la gente que se ha cruzado contigo, ¿a quién pondrías primero? Mientras lo piensas, yo pongo la música. "+title,
                  "Imagina los créditos de un día cualquiera con esta canción. Deja la pregunta en el aire.");
            if(!album.isEmpty()&&!same(album,artist)&&!same(album,title))
                scene(m,task,"detail","page-liner","Me gusta ese momento de darle la vuelta a la carátula de un disco y leer los títulos. Hay uno que te llama la atención y vas a por él, aunque esté el último. Del disco "+album+" yo me he quedado con "+title,
                        "Comenta el placer de escoger un tema por el título. Sin atribuir una posición a esta pista.");
        }
        if(!manual&&!block&&song!=null&&song.duration>=420000&&song.duration<3600000)
            scene(m,task,"detail","page-coffee","En lo que dura esta canción da tiempo a poner la cafetera, preparar dos tazas y tener una de esas conversaciones que empiezan con «¿tú tienes un minuto?». Bueno, a empezar la conversación. Porque luego, por mucho que dure la canción, nos vamos a quedar sin tiempo.",
                  "Dura al menos siete minutos. Una escena cotidiana que explique cómo se puede ir ese tiempo.");
        if(night)scene(m,task,"play","page-light","Me gusta esa hora en la que van quedando cada vez menos ventanas encendidas. Siempre me pregunto qué estará haciendo la persona que apague la última. Oye, igual está esperando a que termine una canción. Por si acaso, esta también va para ella.",
                     "Una dedicatoria imaginaria a la última ventana iluminada. Sin situar al oyente en ningún sitio.");
        scene(m,task,"play","page-bus","A veces, en el autobús, alguien lleva los auriculares puestos y va moviendo los labios. A mí me entran unas ganas tremendas de saber qué canción será. Sobre todo si en un momento dado deja de cantar, coge aire y levanta un dedo. Ahí viene la buena.",
              "Imagina a alguien que canta para sí en el autobús. Termina con el detalle del gesto.");
        scene(m,task,"intro","page-post","Lo bonito de dedicar una canción por la radio es la duda. ¿La estará escuchando? ¿Habrá puesto la radio a tiempo? Yo, por si acaso, voy a dedicar esta a quien haya llegado justo ahora. Mira qué bien. Por una vez sabemos seguro que ha llegado.",
              "Una dedicatoria para quien acaba de sintonizar. No des por hecho quién es.");
        scene(m,task,"joke","page-friend","Siempre hay alguien que te dice que conoce un atajo para llegar antes. A mí me gustaría conocer a alguien que supiera el camino exacto para que, al llegar a la puerta de casa, se acabara justo la canción. Eso sí que sería un buen navegador.",
              "Imagina un navegador que sincroniza la llegada con la canción.");
        if(!manual)scene(m,task,"intro","page-record","¿Te acuerdas de grabar canciones de la radio? Un dedo en el botón de pausa, esperando a que el de la radio se callara de una vez. Y luego, con el tiempo, hasta te aprendías la frase que se había colado al principio. Bueno, esta te la dejo limpia.",
              "Evoca las grabaciones caseras de la radio y el deseo de que nadie pise la canción.");
        scene(m,task,"play","page-four","Antes de mandarle una canción a alguien, ¿la escuchas entera otra vez? A mí me parece de lo más curioso. Te la sabes de memoria, pero en cuanto piensas en la persona que va a recibirla, te da por escucharla como si fuera la primera vez.",
              "Una observación sobre cómo cambia una canción cuando la recomendamos.");
        switch(persona){
            case "complice":
                scene(m,task,"intro","host-tapeletter","A ver, una cinta de noventa. Cuarenta y cinco minutos por cara. Te pasabas la tarde entera eligiendo canciones y al final te quedaban dos minutos y medio para meter una de cuatro. ¿Y sabes lo peor? Que era justo la que le querías dedicar.",
                      "Evoca la frustración de grabar una cinta para alguien y quedarse sin sitio justo en la dedicatoria. Déjala pendiente.");
                scene(m,task,"play","host-send","Cuando alguien te manda una canción y a los diez segundos te pregunta si te ha gustado, ¿qué haces? Yo esperaría. Al menos lo que dure la canción. Y si me gusta mucho, el doble. Que hay cosas que se contestan mejor después de escucharlas dos veces.",
                      "Una reflexión cómplice sobre la impaciencia de quien te recomienda un disco.");
                scene(m,task,"play","host-memory","Hay gente con la que llevas años sin hablar y de pronto oyes una canción y sabes exactamente a quién se la mandarías. Incluso sabes lo que te va a contestar. Me gusta pensar que en cualquier momento, al otro lado, alguien puede estar haciendo lo mismo.",
                      "Una reflexión sobre volver a ponerse en contacto por una canción, sin atribuir recuerdos al oyente.");
                break;
            case "melomano":
                scene(m,task,"play","host-quiet","Hay una prueba que me gusta hacer con los discos. Ponerlos muy, muy bajito. Tanto que, si te pones a pasar las páginas de un libro, ya te pierdes la mitad. Lo curioso es descubrir qué parte de la canción se empeña en llegar hasta ti.",
                      "Propón escuchar a muy poco volumen y observar qué queda. Sin afirmar cómo suena el tema.");
                scene(m,task,"play","host-finish","A mí me gusta mucho fijarme en cómo se despiden las canciones. Hay finales que te dejan un instante esperando otra nota y otros en los que sabes perfectamente cuándo va a caer la última. Voy a hacer una cosa. Me guardo la opinión y escuchamos.",
                      "Invita a fijarse en cómo termina la canción, sin describir su final.");
                scene(m,task,"play","host-pocket","Una pregunta de tienda de discos. Entras a buscar una canción y la persona que está detrás del mostrador te pide que la tararees. ¿Por dónde empezarías? Hay veces que te sale de maravilla un trocito minúsculo de la mitad y del principio no te acuerdas ni por casualidad.",
                      "Evoca la búsqueda de un disco tarareando un trocito. Habla como alguien que recomienda música.");
                break;
            case "canalla":
                scene(m,task,"joke","host-seat","En los conciertos siempre hay alguien que dice que se ve estupendamente desde el fondo. Luego da un pasito. Otro pasito. Y cuando te quieres dar cuenta, se ha metido entre el cantante y el batería. Bueno, pues aquí en primera fila te he dejado un hueco.",
                      "Una pequeña escena cómica sobre cómo acercarse al escenario en un concierto.");
                scene(m,task,"joke","host-check","Yo creo que la prueba de sonido de un concierto debería incluir un momento para el público. A ver, los de la derecha, ¿se oye? Los de la izquierda, ¿bien? Y los dos de atrás que habéis venido a contaros las vacaciones, ¿os molesta mucho la música?",
                      "Imagina una prueba de sonido para el público. Guarda el remate para el final.");
                scene(m,task,"joke","host-flat","Para montar un grupo en un piso hay que empezar por elegir bien a los vecinos. El de abajo, a la batería. El de arriba, al bajo. Los de los lados, a los coros. Ya tienes la banda. Lo que no tienes es a quién venderle la entrada.",
                      "Imagina una banda de vecinos y el problema de llenar la sala. Evita nombrar grupos reales.");
                break;
            case "sereno":
                scene(m,task,"intro","host-soft","A veces, en una casa, alguien pone música en la otra punta y te llega un poquito por el pasillo. Te acercas para oír mejor y acabas ahí, de pie, apoyado en el marco de la puerta, hasta que se acaba la canción. Me gusta mucho esa imagen.",
                      "Una imagen de compañía al otro lado de un pasillo. Deja respirar las palabras.");
                scene(m,task,"intro","host-window","Imagínate un viaje en tren, junto a la ventanilla. Hay un camino que va todo el rato al lado de las vías y de pronto se separa. A mí, en ese punto, me entran ganas de saber adónde va el camino. Voy a dejarte un rato mirando por la ventana.",
                      "Una escena imaginada de tren y un camino que se pierde. Sin suponer dónde está el oyente.");
                scene(m,task,"play","host-lamp","Hay ratos en los que apetece estar con alguien que pueda guardar silencio sin preguntarte si te pasa algo. Si hoy es uno de esos ratos, a mí me parece un plan estupendo. Te dejo la música puesta y me quedo aquí al lado.",
                      "Ofrece una compañía discreta, sin presuponer el estado de ánimo de nadie.");
                break;
        }
        if(!manual&&!first)revisit(m,task);
    }

    private void revisit(Menu m,String task){
        int age=0;
        for(Heard h:history){
            if(++age>5||h.plan.form.startsWith("reply-"))break;
            if(age<2||!h.spoken.equals(fold(h.plan.local)))continue;
            String answer;
            switch(h.plan.form){
                case "host-tapeletter":answer="He arreglado lo de la dedicatoria. Dale la vuelta a la cinta. Va la primera de la cara B. Esta es para ti.";break;
                case "host-seat":answer="Oye, que desde el fondo se ve de maravilla. Bueno, un pasito más.";break;
                case "host-flat":answer="Ya tenemos público para el grupo de vecinos. Se ha apuntado el del quinto.";break;
                case "host-pocket":answer="¿Seguimos en la tienda de discos? A ver si con esta te sale el principio.";break;
                case "host-soft":answer="Voy a dejar la puerta abierta. Así se oye mejor desde el pasillo.";break;
                default:continue;
            }
            scene(m,task,"callback","reply-"+h.plan.form,answer,
                    "Retoma un detalle de la intervención anterior sin repetirla. Si no está en la memoria, cede el sitio a la música.");
            return;
        }
    }

    private void addSetPieces(Menu m,String task,String reason){
        String tag=m.theme;
        if(!tag.isEmpty()&&"genre".equals(reason)){
            m.add("block","flash-invite","Un poco de "+sentence(tag)+" ¿Te apuntas?",
                    task+"Nombra el estilo e invita a escuchar, en muy pocas palabras.");
            m.add("block","flash-solo","Me apetece "+tag,task+"Solo un antojo musical en voz alta.");
            m.add("block","flash-signal","¿Qué tal si ponemos "+tag+"?",
                    task+"Un gesto de dar paso al estilo de la tanda. Brevísimo.");
            m.add("block","page-label","Me hace gracia lo de las etiquetas. Escribes "+tag+
                    " en una caja, empiezas a meter discos y al tercero ya tienes a alguien discutiendo si ese va dentro o fuera. En esta radio vamos a hacer una cosa. Primero los ponemos y luego, si eso, discutimos.",
                    task+"Juega con lo discutible que es ordenar los discos por estilos, sin cuestionar los datos.");
            m.add("block","page-recommend","Si alguien te pidiera que le explicaras qué es eso de "+tag+
                    ", ¿qué canción le pondrías? Mira que parece una pregunta fácil, hasta que te dicen que solo puedes poner una. Yo he hecho un poquito de trampa y voy a poner varias.",
                    task+"Imagina elegir un solo tema para presentar el género. Reconoce que has escogido varios.");
            String genre=fold(tag);
            String link=null,idea=null;
            if(containsOne(genre,"heavy","metal","thrash","metalcore","deathcore")){
                switch(persona){
                    case "melomano":
                        link="Hoy me apetece escuchar un rato de "+sentence(tag)+" Y si te fijas, hay una cosa curiosa. A veces aprietas los dientes con la parte más rápida y, sin embargo, es justo cuando los músicos dejan un hueco cuando te entran más ganas de mover la cabeza.";
                        idea="El efecto de dejar un hueco en medio de la intensidad, sin atribuirlo a ningún tema concreto.";
                        break;
                    case "sereno":
                        link="Si me preguntaras qué música elegiría para estar en calma, te diría que depende del día. Hay días en que necesito una canción que ocupe todo el espacio y no me deje sitio para pensar en nada más. Hoy voy a probar con un poco de "+sentence(tag);
                        idea="El efecto tranquilizador que puede tener una música que te absorbe por completo.";
                        break;
                    case "canalla":
                        link="Me he propuesto despertar tu lado más heavy sin que mañana tengas que explicarle al fisio cómo te has hecho eso en el cuello. Empezamos marcando el ritmo con un dedo y luego ya vamos viendo. Te dejo con un rato de "+sentence(tag);
                        idea="Activar el lado más heavy con cuidado de ese cuello. Un toque de humor.";
                        break;
                    default:
                        link="Hay una cosa que me encanta de la guitarra imaginaria. La puedes afinar en dos segundos, no necesitas enchufe y cuando llega la parte difícil basta con poner cara de estar pasándolo fatal. Venga, que tengo por aquí un poco de "+sentence(tag)+" El primer solo te lo dejo a ti.";
                        idea="La guitarra imaginaria y la expresión que pondrías con una nota difícil.";
                }
            }else if(containsOne(genre,"rock","punk","grunge")){
                link="A ver, ¿dónde se ensaya mejor un concierto de "+tag+
                        "? Yo voto por el ascensor. Tienes espejo, una acústica bastante decente y, si a mitad de actuación se abre la puerta, hasta tienes público. Eso sí, conviene llevar preparado algo cortito.";
                idea="Imagina un ensayo improvisado en un ascensor.";
            }else if(containsOne(genre,"pop","synthpop","britpop")){
                link="Para mí, una buena canción de "+tag+
                        " tiene una prueba bastante injusta. La oyes una vez un martes y el viernes, mientras cortas una cebolla, te descubres cantándola entera. Hoy voy a dejarte unas cuantas. A ver cuál aparece por la cocina.";
                idea="La canción pegadiza que uno acaba cantando en la cocina.";
            }else if(containsOne(genre,"jazz","soul","swing","blues","funk")){
                link="Con el "+tag+" me pasa una cosa. A veces me quedo siguiendo un detalle tan pequeño que, cuando acaba el tema, me apetece volver al principio para escuchar todo lo que me he perdido. A ver qué te llama la atención a ti.";
                idea="Invita a elegir un detalle de la música sin anticipar lo que va a sonar.";
            }else if(containsOne(genre,"disco","dance","electronica","electronic","techno","house","trance","edm")){
                link="¿Quién será la primera persona que se atreve a salir a una pista vacía? Hay que tener valor. A la segunda ya se lo han puesto bastante más fácil. Mira, voy a salir yo y tú te lo piensas. Tengo un rato de "+tag+" por delante.";
                idea="Ofrece romper el hielo en una pista de baile imaginaria.";
            }else if(containsOne(genre,"rap","hip hop","trap")){
                link="Una cosa que me gusta hacer con el "+tag+
                        " es dejar de perseguir cada palabra un momento y escuchar dónde cae. Luego vuelvo a poner el tema y ya me quedo con lo que cuenta. Igual por eso, cuando me pongo, siempre acabo escuchándolo todo dos veces.";
                idea="Comparte dos formas de escuchar una frase, por el ritmo y por su significado.";
            }else if(containsOne(genre,"bandas sonoras","banda sonora","soundtrack")){
                link="Hay una cosa muy divertida que se puede hacer con las bandas sonoras. Mirar por la ventana, elegir una escena de lo más normal y esperar a que cambie la música. De repente, ese señor que venía a recoger un paquete sabe demasiado.";
                idea="Una escena cotidiana imaginada que cambia de sentido con la banda sonora.";
            }
            if(link!=null)m.add("block","portrait-"+idea,link,task+idea+" Un solo relato breve, con un giro al final.");
        }
        if("pulse".equals(reason)){
            String story=null;
            switch(tag){
                case "ritmo tranquilo":
                    story="Hay un momento precioso cuando llegas a casa y te quedan unos segundos de canción en los auriculares. Tienes la llave en la mano y, en vez de abrir, te esperas. Bueno, pues las que vienen ahora van un poco a ese ritmo. Sin ninguna prisa.";break;
                case "medio tiempo":
                    story="Un pie ya está marcando el ritmo. El otro dice que él ha venido a tomarse algo, que le han prometido una silla y que no piensa moverse de ahí. Vamos a darles un ratito a medio tiempo y a ver en qué queda la cosa.";break;
                case "ritmo intenso":
                    story="Hay canciones que cambian la forma de andar. Vas de paseo, empiezas a seguir el ritmo y en un descuido le estás pidiendo paso a un ciclista. Bueno, pues a las que vienen ahora les he notado cierta prisa. Yo iría dejando sitio.";break;
            }
            if(story!=null)m.add("block","portrait-"+tag,story,task+"Una escena de andar por casa sobre el movimiento que te sugiere el ritmo.");
        }
        if(!m.title.isEmpty()){
            m.add("block","page-cassette","Si esto fuera una cinta para llevar en el coche, pondría "+m.title+
                    " al principio. Es la canción que más veces vas a oír. Sobre todo si cada vez que bajas a por el pan alguien se entretiene en rebobinar la cinta. Alguien como yo, por ejemplo.",
                    task+"Imagina una cinta con la música de la selección y a quién pondrías primero.");
        }
        m.add("block","page-vote","Tengo una duda con el orden. Me gusta mucho la primera, pero hay una que viene después que igual se merecía abrir. Claro que si te digo cuál es, ya te estoy haciendo trampas. Vamos a probar así. Tú juega a cambiar una de sitio.",
                task+"Has dudado al ordenar los temas. Invita a escuchar y cambiar uno de sitio mentalmente.");
        m.add("block","page-sleeve","¿Tú también le ponías nombre a las cintas que grababas? Había quien hasta se curraba la portada. Luego las metías todas en la misma caja y acababas reconociéndolas por el color del boli con el que habías escrito los títulos. Para estas canciones me pido el azul.",
                task+"La costumbre de escribir a mano los nombres de las canciones en las carátulas.");
    }

    private void addVoice(Menu m,String artist,String title,String album,String credit,boolean manual,
                          boolean first,boolean night,Song before) {
        String creditEnd=credit.isEmpty()?"":" "+credit;
        switch(persona){
            case "sereno":
                if (!manual && !first && before!=null && !same(title,before.title)) {
                    String prior=label(before.title,52);
                    if (!prior.isEmpty())m.add("link","host-breathe",
                            sentence(prior)+" Me apetecía dejar ese título un poquito más en el aire."+creditEnd,
                            "Despedida íntima. Di el título que sale y deja respirar las palabras.");
                }
                m.add("intro","host-footsteps",night?"Hay algo en la música a estas horas. Parece que la han puesto solo para ti."+creditEnd:
                    "A veces apetece cerrar la puerta y escuchar una canción entera."+creditEnd,
                    "Un momento a solas con una canción. No des por hecho dónde está quien escucha.");
                m.add("short","host-still",manual?"Seguimos donde lo dejamos.":"Me quedo a escuchar."+creditEnd,
                      "Un breve inciso, como quien se sienta a escuchar a tu lado.");
                break;
            case "melomano":
                if(!album.isEmpty()&&!same(album,title)&&!same(album,artist) && !title.isEmpty())
                    m.add("detail","host-sleeve",sentence(title)+" Si le das la vuelta a la funda, el disco que buscamos se llama "+album,
                          "Menciona cómo encontrar este corte en su álbum. No asegures que existe edición física.");
                if(!title.isEmpty())m.add("play","host-sequence",
                        "Si fuera tuyo el disco, ¿dónde pondrías "+title+"? ¿Abriendo o cerrando?",
                        "Invita a imaginar la secuencia del disco. No presupongas la posición de esta pista.");
                m.add("play","host-arrangement","A veces sigues una canción entera sin hacerle caso a la melodía. Prueba a seguir lo que hay detrás."+creditEnd,
                      "Invita a seguir el arreglo en segundo plano sin nombrar instrumentos que desconoces.");
                break;
            case "canalla":
                m.add("intro","host-dj","Iba a presentarla en inglés. He hecho una prueba y, por el bien de todos, lo dejamos aquí."+creditEnd,
                      "Un segundo de falsa solemnidad. Interrúmpete con una pulla hacia ti y presenta el tema.");
                if(!manual&&!first&&!artist.isEmpty())m.add("short","host-nightshift",
                      sentence(artist)+" A mí me pagan por quitarme de en medio.",
                      "Cede el sitio al artista con un remate seco a tu costa.");
                m.add("joke","host-whistle","Un grupo de música es como un grupo de amigos. Al final, el que tiene furgoneta acaba en todas las fotos.",
                      "Broma breve sobre el grupo y la furgoneta. Evita aludir a este artista.");
                break;
            default:
                if (!manual&&!first&&!title.isEmpty())m.add("intro","host-save",
                        "Esta te la estaba guardando."+creditEnd,"Presenta una canción como un pequeño regalo que te has reservado.");
                m.add("play","host-two","Si al acabar quieres volver a ponerla, yo no se lo digo a nadie."+creditEnd,
                      "Un secreto compartido sobre volver a poner un disco. Sin afirmar que ya lo conoce.");
                if (!manual&&!first&&before!=null&&!artist.isEmpty()&&!same(artist,before.artist))
                    m.add("link","host-seam","Me apetecía ponerlas juntas. A ver qué te parece la pareja."+creditEnd,
                          "Cuenta que te apetecía juntar las dos canciones. Ni comparaciones de sonido ni datos inventados.");
                break;
        }
    }

    /** Segunda parte de un guiño después de otra intervención. La voz en la nube puede
     * haber contado algo distinto de lo previsto. Importa lo que oyó la persona. */
    private void addCallback(Menu m,String credit) {
        int i=0;
        for (Heard h:history) {
            if (++i>5 || h.plan.kind.equals("callback"))break;
            if (i<2 || !h.plan.form.startsWith("joke-"))continue;
            String topic=h.plan.form.substring(5),line;
            switch(topic) {
                case "el triángulo": line="¿Te acuerdas del triángulo? Pues hoy te dejo elegir a ti cuándo dar el golpe.";break;
                case "el karaoke": line="Por cierto, ya funciona el segundo micro del karaoke. Se acabaron las excusas.";break;
                case "aparcar con música": line="Para aparcar bajábamos la radio. Para recordar dónde está el coche, ya no tengo truco.";break;
                case "la batería imaginaria": line="No desmontes todavía la batería imaginaria. "+credit;break;
                case "pedir una canción": line="¡Ya sé cuál era la que hacía así! Esta.";break;
                case "los coros": line="Si hay letra, acuérdate del truco. Toda la confianza del mundo en la última sílaba.";break;
                case "las listas de madrugada": line="Lo de «una más y a dormir»… vamos a tener que renegociarlo.";break;
                case "tocar en un grupo": line="Para el grupo que íbamos a montar nos falta lo más difícil. Ponernos de acuerdo con el nombre.";break;
                default: continue;
            }
            if (!h.spoken.equals(fold(h.plan.local)))continue;
            m.add("callback","recall-"+topic,line,
                  "Recupera el chiste anterior sobre "+topic+" con un remate nuevo. Si no está en las últimas frases, haz un guiño breve al título.");
            break;
        }
    }

    /** Solo una indicación explícita de edición entre paréntesis o tras un guion.
     * Un tema que simplemente se llama «Live» no implica que se grabara en directo. */
    private static void addVersion(Menu m,String title) {
        Matcher matcher=EDITION.matcher(title);
        while(matcher.find()){
            String tag=fold(matcher.group(1)==null?matcher.group(2):matcher.group(1));
            String line,version;
            if (tag.equals("live")||tag.startsWith("live at ")||tag.startsWith("live in ")||
                    tag.startsWith("live from ")||containsOne(tag,"en directo","en vivo")) {
                version="en directo";
                line="Aquí pone «en directo». Siempre me da por buscar a esa persona del público que se sabe todo, hasta las pausas.";
            } else if (containsOne(tag,"acoustic","acustico","acustica","unplugged")){
                version="acústica";
                line="Versión acústica. Si te dejaran entrar al estudio, ¿añadirías algo o dejarías las manos quietas?";
            } else if (containsOne(tag,"radio edit","radio version","version radio")){
                version="para radio";
                line="Versión para radio. Menos mal, por un momento he pensado que nos habíamos equivocado de sitio.";
            } else if (containsOne(tag,"remix","remezcla")){
                version="remezcla";
                line="Una remezcla. Y una duda. ¿Cuánto hay que cambiar una canción para que empiece a ser otra?";
            } else if (tag.equals("instrumental")||tag.equals("version instrumental")){
                version="instrumental";
                line="Versión instrumental. Me quito de en medio para que siga siéndolo.";
            } else if (containsOne(tag,"demo","maqueta")){
                version="maqueta";
                line="Esta viene marcada como maqueta. ¿Te ha pasado alguna vez que prefieres el borrador?";
            } else continue;
            m.add("detail","title-version-"+version,line,
                  "La etiqueta del título identifica una edición "+version+
                  ". Comenta qué curiosidad te despierta sin suponer cómo suena ni dar por hecho que hay otra versión concreta.");
            break;
        }
    }

    private void addTiming(Menu m,Song song,Song previous,boolean manual,boolean night,String slot,String credit) {
        long ms=song==null?0:song.duration;
        if (ms>=10000 && ms<60000) {
            m.add("detail","tiny","Dura menos de un minuto. Como debería durar un audio que empieza con «te lo resumo».",
                  "El tema completo dura menos de un minuto. Mete una comparación inesperada y termina ahí mismo.");
        } else if (ms>=60000 && ms<120000) {
            m.add("detail","coffee","Menos de dos minutos. Si ibas a hacerte un café, pídelo corto. "+credit,
                  "Dura menos de dos minutos. Una frase breve con una comparación que quepa en ese tiempo.");
        } else if (ms>=120000 && ms<3600000) {
            int min=(int)(ms/60000);
            String units=n(min)+" minutos";
            String spoken=ms%60000<1000 ? units : ms%60000>54000 ? "casi "+n(min+1)+" minutos" :
                          ms%60000<10000 ? "poco más de "+units : units+" y pico";
            if(ms>=420000) {
                m.add("detail","keys","Esto dura "+spoken+". Le dejo las llaves y que cierre al salir.",
                      "Dura "+spoken+". Una broma con el tiempo que cabe dentro de esta canción. No des por hecho que hay solos.");
                if (!manual&&!credit.isEmpty())m.add("detail","timeOff","Me cojo "+spoken+" de vacaciones. Al mando, "+credit,
                      "Tienes un descanso de "+spoken+". Deja al artista a cargo de la cabina.");
            } else if (ms>=299000 && ms<305000) {
                m.add("detail","late","Unos cinco minutos. De los de reloj, no de los de «ya estoy llegando». "+credit,
                      "Dura unos cinco minutos. Juega con lo que significa esa medida para quien llega tarde.");
            } else if (ms%60000<1000) {
                m.add("detail","exact",capital(n(min))+
                      " minutos clavados. Da gusto cuando hasta el cronómetro se pone de acuerdo. "+credit,
                      "La duración figura como "+units+" justos. Observación al vuelo sobre la cifra redonda.");
            } else if(!manual&&!credit.isEmpty()) {
                m.add("detail","clock","Te propongo un trato. Tú me das "+spoken+" y yo te pongo "+credit,
                      "La canción dura "+spoken+". Propón intercambiar ese tiempo por el título.");
            }
        }
        if (!manual && previous!=null && previous.duration>=30000 && ms>=30000) {
            if(previous.duration<3600000 && ms>=2*previous.duration)
                m.add("link","twice","En esta cabe dos veces la que acabamos de escuchar. "+credit,
                      "Este tema dura al menos el doble que el anterior. Haz la comparación sin entrar en cifras.");
            if(ms<3600000 && previous.duration>=2*ms)
                m.add("link","half","A esta le basta la mitad de lo que duraba la anterior. "+credit,
                      "La duración se reduce a la mitad o menos. Compara los tiempos sin inventar un cambio de ritmo.");
        }
        if (night) {
            m.add("play","lights","Hay canciones que suenan distintas cuando se apagan las luces. ¿Tú qué dices? "+credit,
                  "Pregunta si esta música cambia al escucharla a oscuras. Tono de confidencia.");
        } else if ("mañana".equals(slot)) {
            m.add("play","alarm","¿Pondrías esta de despertador o te gusta demasiado para hacerle eso?",
                  "Pregunta si la usaría como despertador. Una pequeña contradicción cotidiana.");
        } else if ("tarde".equals(slot)) {
            m.add("play","afternoon","Si esta tarde se convirtiera en película, ¿dónde pondrías esta? ¿Al principio o en los créditos?",
                  "Imagina esta tarde como una película y pregúntate dónde encajaría el tema.");
        }
    }

    /** Un título puede sugerir una imagen. No se deduce de él la letra ni la historia del grupo. */
    private static boolean containsOne(String words,String... tokens) {
        for (String token:tokens) if(mentions(words,token)) return true;
        return false;
    }
    private boolean addTitlePlay(Menu m,String title,String credit) {
        if (title.isEmpty())return false;
        String t=fold(title), topic, line;
        if (containsOne(t,"lluvia","llueve","rain","rainy","storm","tormenta")) {
            topic="lluvia"; line="¿Tú también le buscas el ritmo a los limpiaparabrisas? "+credit;
        } else if (containsOne(t,"kilometro","kilometros","carretera","road","highway","drive","viaje")) {
            topic="carretera"; line=sentence(title)+" A ver cuánto tarda el intermitente en meterse en la canción.";
        } else if (containsOne(t,"mar","playa","olas","ocean","sea","beach","sal en el aire")) {
            topic="mar"; line=sentence(title)+" Solo con el título ya tengo arena en las zapatillas.";
        } else if (containsOne(t,"luz","luces","light","lights","sol","sun","amanecer")) {
            topic="luz"; line=sentence(title)+" ¿A ti qué luz te pide ese título? ¿La de una farola o la que entra por la persiana?";
        } else if (containsOne(t,"azul","verde","rojo","blue","red","yellow","rosa","negro","black","white","blanco")) {
            topic="color"; line="A ver si al acabar le pondrías a la canción el mismo color que lleva en el título. "+credit;
        } else if (containsOne(t,"ciudad","calle","city","barrio","street","avenida")) {
            topic="calle"; line=sentence(title)+" Ya me imagino los títulos de crédito pasando por las ventanillas de un autobús.";
        } else if (containsOne(t,"amor","love","corazon","heart","beso","besos","kiss")) {
            topic="dedicatoria"; line=sentence(title)+" Dedicársela a alguien con ese título sin escucharla antes… eso sí que es arriesgarse.";
        } else if (containsOne(t,"viernes","friday","lunes","monday","sabado","sunday","domingo")) {
            topic="semana"; line="Si el calendario se rigiera por los títulos de las canciones, hoy tocaría "+title;
        } else if (containsOne(t,"baila","bailar","baile","dance","dancing")) {
            topic="baile"; line="Bailar solo con los hombros también cuenta. "+credit;
        } else if (containsOne(t,"invierno","frio","winter","cold","nieve","snow")) {
            topic="frío"; line=sentence(title)+" Solo de leer el título me apetece agarrar una taza calentita con las dos manos.";
        } else if (containsOne(t,"casa","home","hogar")) {
            topic="casa"; line="Hay canciones que son de cocina y otras que piden salón. ¿Dónde pondrías esta? "+credit;
        } else if (title.endsWith("?")) {
            topic="pregunta"; line=sentence(title)+" La pregunta viene en el título. A ver si aparece la respuesta.";
        } else return false;
        m.add("play","title-"+topic,line,
              "El título sugiere un juego con "+topic+". Saca una imagen concreta de ahí. Que quede claro que es cosa tuya, sin interpretar la letra.");
        return true;
    }

    private static void joke(Menu m,String theme,String line) {
        m.add("joke","joke-"+theme,line,"Improvisa un chiste breve de observación sobre "+theme+
              ". Escena reconocible y remate seco, como si se te acabara de ocurrir. Deja el remate al final, sin explicarlo.");
    }
    private void addHumour(Menu m,boolean night,String slot) {
        joke(m,"el karaoke","El karaoke empieza con «yo no canto» y acaba con «pásame el otro micro, que este no va».");
        joke(m,"la letra","La forma más rápida de aprenderte una letra es cantarla mal delante de quien se la sabe.");
        joke(m,"aparcar con música","Qué misterio, el volumen del coche. Lo bajas para aparcar y, oye, ves mejor.");
        joke(m,"el triángulo","El instrumento más difícil de tocar es el triángulo. Te despistas un segundo y has ido para nada.");
        joke(m,"los coros","Hay quien se sabe toda la letra y quien entra con una seguridad tremenda en la última sílaba.");
        joke(m,"los bises","Me hace gracia cuando un grupo se despide y deja todas las guitarras en el escenario. Algo me dice que vuelven.");
        joke(m,"cantar a dúo","Qué bonito, cantar a dúo en el coche. Hasta que el del disco se equivoca justo donde tú te sabes la letra.");
        joke(m,"la batería imaginaria","Ten cuidado con la batería imaginaria. Como la montes mal, vas a estar dando al mismo plato toda la canción.");
        joke(m,"pedir una canción","Hay una frase que da miedo en cualquier cabina. ¿Me pones una que hace así?");
        joke(m,"las palmas","En un concierto, dar palmas es fácil. Lo difícil es decidir quién tiene autoridad para dejar de darlas.");
        joke(m,"los auriculares","Llevar un auricular en cada oreja y que alguien te pregunte si estás escuchando algo. Ahora, a ti.");
        joke(m,"tocar en un grupo","¿Te apetece montar un grupo? Tú pones el local de ensayo y yo les digo a mis padres que ya tengo trabajo.");
        joke(m,"cantar en la ducha","En la ducha se canta mejor por la acústica. Y porque si el público se pone pesado, cierras la mampara.");
        joke(m,"adivinar canciones","¿Adivinar una canción en tres segundos? Eso es fácil. Lo difícil es acordarte de cómo se llama.");
        joke(m,"la canción del verano","Hay canciones del verano que se quedan en la cabeza hasta febrero. Y luego encima te renuevan el contrato.");
        joke(m,"grabar un concierto","¿Cuándo se ven los vídeos que grabamos en los conciertos? Cuando el móvil dice que no le queda espacio.");
        joke(m,"el final del disco","¿Sabes cuándo te has aprendido de verdad un disco? Cuando acaba una canción y ya estás cantando la que iba después.");
        joke(m,"ritmo en la cocina","La diferencia entre fregar y hacer percusión es dejar el plato en el escurreplatos justo a tiempo.");
        if (night) {
            joke(m,"las listas de madrugada","«Una más y a dormir». Qué buen nombre para una lista de cuatro horas.");
            joke(m,"el volumen de noche","Si ya duermen todos, el solo de batería se hace con las cejas.");
            joke(m,"el silencio nocturno","A estas horas, abrir una bolsa de patatas es dar un concierto.");
        } else if ("mañana".equals(slot)) {
            joke(m,"las alarmas","Quien inventó el botón de repetir seguro que tenía un despertador con muy buena música.");
        }
    }

    private static String capital(String s) {
        return s.isEmpty() ? s : s.substring(0,1).toUpperCase(Locale.ROOT)+s.substring(1);
    }

    private static String category(String raw,String reason) {
        String tag=label(raw,48);
        if("genre".equals(reason))return tag;
        if("pulse".equals(reason) && ("ritmo intenso".equals(tag)||"medio tiempo".equals(tag)||"ritmo tranquilo".equals(tag)))return tag;
        return "";
    }

    private static String brief(String tag,String reason) {
        if(tag.isEmpty())return "";
        if("genre".equals(reason))return " de "+tag;
        if("medio tiempo".equals(tag))return " a medio tiempo";
        return " con "+tag;
    }

    private static String feel(String tag,String reason) {
        if(tag.isEmpty())return "Por aquí";
        if("genre".equals(reason))return capital(tag);
        if("ritmo intenso".equals(tag))return "A buen ritmo";
        if("medio tiempo".equals(tag))return "A medio tiempo";
        return "Sin prisa";
    }

    /** Evita arrancar todos los pases con un rótulo de género aislado. */
    private String introduction(String tag,String reason,String subject){
        if(tag.isEmpty())return "";
        String[] options;
        if("genre".equals(reason)){
            options=new String[]{"Hoy me apetece poner un poco de "+tag,"¿Qué tal si nos quedamos un rato con "+tag+"?",
                    "A mí ahora me pide el cuerpo "+tag,"Vamos con "+tag,"Tengo por aquí algo de "+tag,
                    "Hacemos un hueco para algo de "+tag,"Déjame poner un poco de "+tag,"Tengo ganas de "+tag,subject};
        }else if("ritmo tranquilo".equals(tag)){
            options=new String[]{"Vamos sin prisa","Bajamos un poquito el ritmo","Tómatelo con calma",subject};
        }else if("medio tiempo".equals(tag)){
            options=new String[]{"Vamos a medio tiempo","Ni despacio ni a la carrera",subject};
        }else{
            options=new String[]{"Nos ponemos en marcha","Vamos a darle un poco de vida a esto",subject};
        }
        int start=dice.nextInt(options.length);
        for(int i=0;i<options.length;i++){
            String line=options[(start+i)%options.length];
            String[] words=line.split(" ");
            String lead=words.length>2?words[0]+" "+words[1]+" "+words[2]:line;
            if(!said(lead,6))return sentence(line)+" ";
        }
        return sentence(subject)+" ";
    }

    private static String blockAim(String theme,String reason) {
        if(theme.isEmpty())return "Selección libre, sin género común confirmado. ";
        if("pulse".equals(reason))return "El análisis local sugiere "+theme+". Sin género, cifras de tempo ni instrumentos supuestos. ";
        return "El hilo de la selección es el estilo de blockLabel. ";
    }

    private static String angle(String form){
        int i=form.indexOf('-');
        return i<0?form:form.substring(0,i);
    }

    /** Cada registro conserva varios giros. Evitamos encadenar la misma estructura,
     * contar siempre las pistas o repetir lo que de verdad se ha dicho al micro. */
    private static final Pattern COUNTED=Pattern.compile("\\b(?:dos|tres|cuatro|cinco|seis|[2-6]) (?:temas|canciones|cortes|seguidas)\\b");
    private Plan chooseBlock(Menu menu,String style){
        int sum=0;
        Plan result=null;
        for(Plan p:menu.choices.get("block")){
            String line=fold(p.local),kind=angle(p.form);
            boolean count=COUNTED.matcher(line).find();
            boolean tiny=line.length()<48;
            int weight;
            switch(kind) {
                case "host":weight=history.isEmpty()?90:48;break;
                case "reply":weight=450;break;
                case "flash":weight=42;break;
                case "portrait":weight=125;break;
                case "page":weight=32;break;
                case "aside":weight=3;break;
                case "back":weight=84;break;
                case "follow":weight=46;break;
                case "bridge":weight=28;break;
                case "pulse":case "genre":weight=history.isEmpty()?52:21;break;
                case "brief":weight=12;break;
                case "name":weight=15;break;
                case "number":weight=22;break;
                default:weight=11;
            }
            if("Minimalista".equals(style))weight=tiny?weight*5:Math.max(1,weight/12);
            if("Nocturno".equals(style)&&"genre".equals(kind))weight=Math.max(1,weight/2);
            if("sereno".equals(persona)){
                if("genre".equals(kind))weight=2;
                if(tiny)weight*=2;
            }
            if("canalla".equals(persona)&&"genre".equals(kind))weight+=12;
            if("melomano".equals(persona)&&"bridge".equals(kind))weight+=17;
            if(!menu.theme.isEmpty()&&mentions(line,fold(menu.theme))&&said(menu.theme,2))
                weight=Math.max(1,weight/3);
            int age=0;
            for (Heard h:history) {
                if(age<16 && line.equals(h.spoken)){weight=0;break;}
                if(age<9 && p.form.equals(h.plan.form)){weight=0;break;}
                if(age<2 && count && COUNTED.matcher(h.spoken).find()){weight=0;break;}
                if(age==0) {
                    if(h.spoken.length()>104)weight=tiny?weight*4:Math.max(1,weight/4);
                    if(kind.equals(angle(h.plan.form)))weight=Math.max(1,weight/8);
                    int second=line.indexOf(' ',line.indexOf(' ')+1);
                    if(second>0&&h.spoken.startsWith(line.substring(0,second+1)))weight=Math.max(1,weight/5);
                }
                age++;
            }
            if(weight>0 && dice.nextInt(sum+=weight)<weight)result=p;
        }
        return result==null?menu.fresh("block"):result;
    }

    /** Las aperturas con ficha ceden el espacio a la historia. Al leer una nota
     * larga no truncamos el final para hacer sitio al nombre de la tanda. */
    Plan blockStory(String label,String reason,int count,Song first,String fact) {
        if(soul.noStories)return block(label,reason,count,first,"Cercano",false,"");
        String note=text(fact);
        if(note.length()>285 || words(note)>58 || TECH.matcher(note).find() || "short".equals(length)
                || afterLong()&&"long".equals(span(note)))note="";
        for(Heard h:history)if(h.plan.fact.equals(note)){note="";break;}
        if(note.isEmpty())return block(label,reason,count,first,"Cercano",false,"");
        String tag=category(label,reason),many=songs(count);
        String artist=first==null?"":label(first.artist,54),title=first==null?"":label(first.title,76);
        Menu m=new Menu(artist,title,first==null?"":first.album);
        m.theme=tag;
        String subject=feel(tag,reason);
        String task=blockAim(tag,reason)+"Da paso a la selección y enlaza enseguida con el apunte documentado sobre quien abre. Evita ampliar la historia.";
        String intro;
        switch(persona){
            case "melomano":intro="Un apunte para el libreto.";break;
            case "canalla":intro="Ojo a esto.";break;
            case "sereno":intro="Una historia pequeñita.";break;
            default:intro="Antes de que suene, una cosa.";break;
        }
        m.add("block","host-aside",intro+" "+note,task,note);
        if(!tag.isEmpty())m.add("block","brief-fact",subject+". Y mira qué historia. "+note,task,note);
        if(!artist.isEmpty())m.add("block","bridge-fact","Empezamos con "+sentence(artist)+" "+note,task,note);
        m.add("block","number-fact",sentence(capital(many)+brief(tag,reason))+" "+note,task,note);
        m.add("block","bare-fact",note,task,note);
        addFactLead(m,note,"block",task);
        m.prefer(afterLong()?"medium":dice.nextInt(10)<("long".equals(length)?9:6)?"long":"medium");
        return chooseBlock(m,"");
    }

    private String outro(String artist,String title){
        if (artist.isEmpty()&&title.isEmpty())return "";
        String credit=artist.isEmpty()?title:artist;
        String[] links={"Para empezar, ","Con ","Voy con ","Te dejo con ","De entrada, ","Arrancamos con ","Primero, ","Empiezo por "};
        int start=dice.nextInt(links.length);
        for(int i=0;i<links.length;i++){
            String link=links[(start+i)%links.length];
            if(!said(link,4))return " "+link+sentence(credit);
        }
        return " "+sentence(credit);
    }

    /** Una entrada por tanda. El género procede de la etiqueta, el ritmo del
     * análisis de audio. Un artista nunca sirve como prueba de ninguno de ellos. */
    Plan block(String label,String reason,int count,Song first,String style,boolean manual,String listener) {
        style=soul.tone(style);
        String tag=category(label,reason),name=label(listener,36);
        String artist=first==null?"":label(first.artist,54),title=first==null?"":label(first.title,76);
        String album=first==null?"":label(first.album,54);
        String many=songs(count),phrase=capital(many),subject=feel(tag,reason);
        String creditLine=outro(artist,title);
        String open=tag.isEmpty()||dice.nextInt(3)==0?creditLine:"";
        String aim=blockAim(tag,reason);
        String task=aim+"Abre un rato de música seguida. Sin recuento. ";
        String announce=phrase+brief(tag,reason);
        Menu m=new Menu(artist,title,album);
        m.theme=tag;
        m.add("block","number-run",announce+"."+creditLine,
              aim+"Cuenta cuántas van seguidas y nombra al primer artista si está disponible. Concreción.");
        if(!tag.isEmpty()&&!creditLine.isEmpty())m.add("block","brief-sign",subject+"."+creditLine,task+"Una entrada de seis palabras. Una pincelada y fuera.");
        if(!tag.isEmpty()&&count>1)m.add("block","number-close",
                subject+". "+phrase+" seguidas, sin meter baza.",
                aim+"Menciona el hilo musical y la cantidad en dos golpes de voz.");
        if(!creditLine.isEmpty()&&count>1)m.add("block","brief-spot",
                "Esta va delante."+creditLine,task+"Nombra a quien abre. Cinco palabras bastan.");
        if(!tag.isEmpty()){
            if(!"genre".equals(reason))m.add("block","brief-plain",subject+".",task+"Basta indicar el hilo de la tanda en dos o tres palabras.");
            m.add("block","turn-hold",subject+". Me quedo aquí un rato."+open,
                  task+"Una idea. Te apetece quedarte aquí unas cuantas canciones.");
        }
        if(!name.isEmpty()&&!said(name,6)&&!"sereno".equals(persona))
            m.add("block","name-dedication",name+", estas van juntas. Ahora verás por qué."+open,
                  task+"Dedica la tanda a quien escucha. Usa su nombre solamente una vez.");
        if(!title.isEmpty()){
            m.add("block","brief-first",sentence(title)+" Y alguna sorpresa más.",
                  task+"Pon el título en primer plano y deja el resto en el aire.");
            if(!artist.isEmpty())m.add("block","turn-open","Para empezar, "+sentence(title)+" Con "+sentence(artist),
                    task+"Anuncia la canción que abre y deja pendiente la opinión del oyente.");
        }
        if(manual)m.add("block","turn-request","¿Me das paso? Pues te he guardado "+many+brief(tag,reason)+"."+open,
                  aim+"Te han dado paso. Di cuántas canciones llevas debajo del brazo.");
        addBlockVoice(m,subject,tag,album,open,task,reason,count);
        if(!soul.noJokes&&!tag.isEmpty()&&"genre".equals(reason))addGenre(m,tag,task);
        if(!soul.noJokes&&!tag.isEmpty()&&"pulse".equals(reason))addPulse(m,tag,open,task);
        if(!manual)addBlockLink(m,tag,reason,open,task);
        addInterludes(m,outgoing,first,manual,history.isEmpty(),false,album,task);
        if(!soul.noJokes)addSetPieces(m,task,reason);
        m.prefer(nextLength(style,manual,true,first));
        return chooseBlock(m,style);
    }

    private void addBlockVoice(Menu m,String subject,String tag,String album,String open,String task,String reason,int count){
        boolean genre=!tag.isEmpty()&&"genre".equals(reason);
        String where=genre?" de "+tag:"";
        String start=introduction(tag,reason,subject);
        switch(persona){
            case "canalla":
                m.add("block","host-hold",start+"Me han dicho que hable menos. Pues mira, hoy me pillan de buenas.",
                      task+"Finge que en la cabina te piden brevedad. Hazles caso a regañadientes.");
                m.add("block","host-draft","Acabo de lanzar el discurso a la papelera. ¡Triple!"+open,
                      task+"Tu presentación larguísima acaba en la papelera. Remate seco, sin explicar la gracia.");
                m.add("block","host-dispute",start+"En la cabina hemos votado y ha habido unanimidad. Aquí no hay nadie más."+open,
                      task+"Habla de una votación imaginaria en cabina. El único voto es el tuyo.");
                m.add("block","host-fader",start+"¿Ves el botoncito que pone micro? Mira qué bien funciona cuando lo apago.",
                      task+"Haz una broma con apagar el micro y deja el remate para la música.");
                m.add("block","host-exchange","Me dejaban poner una"+where+". Me he venido arriba."+open,
                      task+"Te ibas a conformar con una canción. Se te ha ido la mano.");
                break;
            case "melomano":
                if(!album.isEmpty()&&!same(album,m.artist))m.add("block","host-cover",
                        "La primera la encontrarás en "+sentence(album)+" A ver qué tal le sienta la compañía.",
                        task+"Menciona el álbum que abre. Invita a escuchar cómo encaja con lo que viene.");
                if(count>1)m.add("block","host-seam",start+"Me interesa lo que pasa justo cuando termina una canción y empieza la otra."+open,
                      task+"Invita a fijarse en el cambio entre las dos primeras canciones sin anticipar el sonido.");
                m.add("block","host-shop",start+"Si esto fuera mi tienda de discos, te guardaría estos detrás del mostrador."+open,
                      task+"Imagina elegir un par de discos para alguien de confianza. Evita decir que los has escuchado.");
                m.add("block","host-fit",start+"Estas las pondría juntas en la estantería. Por una vez, que le den al orden alfabético."+open,
                      task+"Una observación sobre las distintas maneras de acercarse a una idea musical.");
                m.add("block","host-tape","Cara A de una cinta"+where+" que me apetecía grabarte."+open,
                      task+"Da paso a la cara A de una cinta imaginaria que regalarías a quien te escucha.");
                m.add("block","host-open",start+"Le he dado una vuelta al orden. Me gusta más así."+open,
                      task+"Explica el gusto de elegir qué canción va primero. Sin nombrar las demás.");
                break;
            case "sereno":
                m.add("block","host-here",start+"Te hago un sitio."+open,task+"Invita a sentarse contigo. Apenas unas palabras.");
                m.add("block","host-slow",start+"Aquí podemos permitirnos el lujo de escuchar sin mirar el reloj.",
                      task+"Abre con calma. Un ratito sin mirar la hora.");
                m.add("block","host-distance","Hay música para compartir sin decir gran cosa."+open,
                      task+"Estar acompañados sin tener que hablar. Entra y sal en una frase.");
                m.add("block","host-near",start+"Yo también me quedo a escuchar.",
                      task+"Di lo mínimo. Te quedas a escuchar en silencio.");
                m.add("block","host-windows","Dejo la puerta entornada. La música se oye desde aquí."+open,
                      task+"Una imagen de casa, como una puerta entornada por la que se cuela la música.");
                break;
            default:
                m.add("block","host-ear","Toma, un auricular para ti. Me apetece que escuchemos esto juntos."+open,
                      task+"Comparte un auricular de forma figurada, como con alguien de mucha confianza.");
                m.add("block","host-message","Iba a decirte «escucha esta». Y luego me he acordado de otra. Y aquí estamos."+open,
                      task+"Ibas a mandar una canción y has acabado juntando unas cuantas.");
                m.add("block","host-order",start+"He dudado con cuál empezar. Ahora que lo pienso… sí, con esta.",
                      task+"Una pequeña duda resuelta sobre la marcha. Presenta solo a quien abre.");
                if(count>1)m.add("block","host-choice",start+"A ver si acierto. Yo diría que te vas a quedar con la segunda."+open,
                      task+"Una apuesta amistosa sobre cuál gustará más. Sin afirmar que conoces al oyente.");
                m.add("block","host-together",start+"Te pongo la primera y las demás van por mi cuenta."+open,
                      task+"Trato entre dos que se pasan discos. Empieza por el primer artista.");
                if(count>2)m.add("block","host-secret",start+"Hay una por ahí en medio que me hacía ilusión ponerte. No digo cuál.",
                      task+"Deja una pequeña intriga sobre tu elección personal. Sin inventar canciones.");
                break;
        }
    }

    private void addPulse(Menu m,String tag,String open,String task){
        String[] lines;
        switch(tag){
            case "ritmo tranquilo":
                lines=new String[]{"Vamos un poquito más despacio. Que la prisa espere fuera.",
                        "Con calma. Como cuando das la vuelta larga para terminar de oír una canción.",
                        "Bajamos las revoluciones. Ya corre bastante el resto del mundo.",
                        "Voy a quitarle un poco de prisa al reloj."};break;
            case "medio tiempo":
                lines=new String[]{"A medio tiempo. El punto justo para llevar el ritmo con los hombros.",
                        "Hoy, a paso de paseo. Del de mirar escaparates.",
                        "Un pie va a bailar y el otro todavía se lo está pensando.",
                        "Vamos a buscar ese punto en el que el pie empieza a moverse solo."};break;
            case "ritmo intenso":
                lines=new String[]{"Vamos a darle un poco de trabajo a esas zapatillas.",
                        "Ahora sí, un poco de marcha. A ver quién se queda quieto.",
                        "Te cedo la batería. Con el borde de la mesa nos apañamos.",
                        "¿Tienes las manos libres? Es que llega el turno de la percusión de andar por casa."};break;
            default:return;
        }
        for(int i=0;i<lines.length;i++)m.add("block","pulse-"+tag+i,lines[i]+(i%2==0?open:""),
                task+"Apóyate en el pulso estimado con una imagen cotidiana. Por ejemplo, "+lines[i]);
    }

    /** Solo miramos turnos emitidos. Una locución descartada no da pie a un
     * recuerdo. Los guiños literales exigen que la frase haya sonado de verdad. */
    private void addBlockLink(Menu m,String tag,String reason,String open,String task){
        if(outgoing==null)return;
        String prev=label(outgoing.artist,54),lastTitle=label(outgoing.title,64);
        boolean genre="genre".equals(reason)&&!tag.isEmpty();
        if(!lastTitle.isEmpty()&&!same(lastTitle,m.title)){
            m.add("block","bridge-title",sentence(lastTitle)+" Esa era la que cerraba. Ahora, "+(genre?tag:!m.artist.isEmpty()?m.artist:"a otra cosa")+".",
                  task+"Despide por su título el tema que sale y da paso a la nueva selección.");
        }
        if(!prev.isEmpty()&&!m.artist.isEmpty()&&!same(prev,m.artist)){
            m.add("block","bridge-pair","¿Se te habría ocurrido poner a "+prev+" justo antes de "+m.artist+"?"+(genre?" Vamos con "+tag+".":""),
                  task+"Empareja a quien acaba de sonar y a quien abre, sin inventar una relación entre ellos.");
            m.add("block","bridge-close","De "+prev+" a "+sentence(m.artist)+(genre?" Un rato de "+sentence(tag):""),
                  task+"Nombra de pasada a quien sale y señala el hilo de lo siguiente.");
        }
        if(!outgoing.inBlocks)return;
        int age=0;
        boolean latest=true,contrast=false;
        for(Heard h:history){
            if(++age>6)break;
            if(!"block".equals(h.plan.kind))continue;
            String old=h.plan.theme;
            if(latest&&!old.isEmpty()&&!tag.isEmpty()&&!same(old,tag)){
                if("ritmo tranquilo".equals(old)&&"ritmo intenso".equals(tag)){
                    m.add("block","follow-up","Hasta aquí la calma. Voy a mover un poco los muebles."+open,
                          task+"Después de varias canciones tranquilas llega una selección de ritmo intenso. Un cambio con gracia.");
                }else if("ritmo intenso".equals(old)&&"ritmo tranquilo".equals(tag)){
                    m.add("block","follow-down","Ahí hemos dejado el listón alto. Vamos a recuperar el aliento."+open,
                          task+"De un pulso intenso a uno tranquilo. Propón un respiro breve.");
                }else if(genre && mentions(h.spoken,fold(old))&&!old.startsWith("ritmo ")&&!"medio tiempo".equals(old)){
                    m.add("block","follow-switch","Hemos tenido "+sentence(old)+" Ahora me apetece probar con "+sentence(tag)+open,
                          task+"Recuerda brevemente el estilo anterior si se mencionó en las últimas frases. Da paso al actual.");
                }
            }
            if(contrast&&genre&&same(tag,old)&&mentions(h.spoken,fold(tag))){
                m.add("block","back-return","Me quedé con ganas de más "+sentence(tag)+open,
                      task+"Vuelve el estilo después de haber pasado por otro. Una frase breve.");
            }
            if(latest&&!old.isEmpty()&&!same(tag,old))contrast=true;
            latest=false;
            if(age<2||!h.spoken.equals(fold(h.plan.local)))continue;
            String callback="";
            if("host-ear".equals(h.plan.form))callback="Todavía tienes mi auricular, ¿verdad? Pues quédatelo otro rato.";
            if("host-draft".equals(h.plan.form))callback="Por cierto, he fallado el triple. Desde aquí parecía que entraba.";
            if("host-tape".equals(h.plan.form))callback="¿Le damos la vuelta a la cinta? Ya tengo lista la cara B.";
            if("host-windows".equals(h.plan.form))callback="Por la puerta que dejamos entornada se ha colado otra canción.";
            if(!callback.isEmpty())m.add("block","back-"+h.plan.form,callback+open,
                    task+"Solo si se mencionó ese detalle, recupéralo sin repetir el chiste. Si falta, presenta la primera pista.");
        }
    }

    private static void addGenre(Menu m,String tag,String task) {
        String genre=fold(tag);
        String[] jokes=null;
        if (containsOne(genre,"heavy","metal","thrash","metalcore","deathcore")) {
            jokes=new String[]{
                "A ver si despertamos esa vena heavy que llevas dentro.",
                "¿Tienes a mano la guitarra imaginaria? Pues afina, que sales.",
                "Si llevas el pelo largo, hoy tiene trabajo. Y si no, se hace lo que se puede.",
                "La camiseta negra vale. La de estar por casa también.",
                "Hay que ir calentando el cuello. Con cariño, que luego vienen los lunes.",
                "Vamos a ver si ese salón tiene madera de festival.",
                "Que se vaya preparando la batería de los dedos en la mesa."
            };
        } else if (containsOne(genre,"rock","punk","rockabilly","grunge")) {
            jokes=new String[]{"La escoba hace de guitarra. La correa corre de tu cuenta.",
                "¿Tenías planes para esa rodilla? Tengo una propuesta para que lleve el ritmo.",
                "En primera fila queda sitio. Justo entre los dos altavoces."};
        } else if (containsOne(genre,"pop","synthpop","britpop")) {
            jokes=new String[]{"A ver qué se te pega antes, la melodía o las ganas de cantarla.",
                "¿Tienes un cepillo del pelo a mano? Pues ya tienes micro.",
                "Igual se te queda una de estas dando vueltas hasta mañana. A ver cuál."};
        } else if (containsOne(genre,"rap","hip hop","trap")) {
            jokes=new String[]{"Yo dejo las rimas en manos de profesionales.",
                "A ver cuánto aguanta esa cabeza sin marcar el ritmo."};
        } else if (containsOne(genre,"dance","disco","electronica","electronic","house","techno","edm","trance",
                               "eurodance","drum and bass","dubstep","breakbeat","rave","jungle")) {
            jokes=new String[]{"La pista de baile empieza justo donde tienes los pies.",
                "Vamos a probar si se puede bailar de cintura para arriba. Por si estás en el sofá."};
        } else if (containsOne(genre,"salsa","bachata","latino","latina","regueton","reggaeton","cumbia","merengue",
                               "rumba","tango","samba","dembow","bolero")) {
            jokes=new String[]{"Si no te sabes los pasos, inventa. Nadie está puntuando.",
                "Si bailas a solas, te toca decidir quién lleva a quién."};
        } else if (containsOne(genre,"jazz","swing","blues","soul","funk","r b","bebop","big band")) {
            jokes=new String[]{"¿Te imaginas la radio en un club pequeño? Te guardo una mesa.",
                "¿Chasqueas con la derecha o con la izquierda? Es por ir ensayando."};
        } else if (containsOne(genre,"flamenco","flamenca")) {
            jokes=new String[]{"A ver quién se atreve a entrar con las palmas.",
                "Hoy el mejor sitio para escucharlo igual es una silla de enea."};
        } else if (containsOne(genre,"clasica","classical","opera","musica de camara","sinfonias","sonatas")) {
            jokes=new String[]{"Hoy te dejo la batuta. Con un lápiz nos apañamos.",
                "Aquí se puede aplaudir cuando a uno le apetezca."};
        } else if (containsOne(genre,"indie","alternativo","alternativa","alternative")) {
            jokes=new String[]{"Si ya conocías esta selección antes que yo, hoy te toca presumir.",
                "Primera fila en un festival imaginario. Y sin hacer cola para las pulseras."};
        } else if (containsOne(genre,"bandas sonoras","banda sonora","soundtrack")) {
            jokes=new String[]{"Si la vida tuviera títulos de crédito, ¿con qué música saldría tu nombre?",
                "Palomitas a mano. Hoy la película te la imaginas tú."};
        } else if (containsOne(genre,"cantautor","folk","acustica","celta")) {
            jokes=new String[]{"Imagínate un concierto en una librería. Tú tienes sitio entre poesía y novela.",
                "¿Y si acercamos un poco las sillas?"};
        } else if (containsOne(genre,"country")) {
            jokes=new String[]{"Por aquí pasa una carretera larguísima aunque te quedes en casa.",
                "Las botas son opcionales. Con las zapatillas de andar por casa vale."};
        } else if (containsOne(genre,"ambient","downtempo","lo fi","trip hop","reggae","bossa nova")) {
            jokes=new String[]{"A ver si conseguimos que el reloj se quite las zapatillas de correr.",
                "¿Qué tal se te da no hacer absolutamente nada durante un rato?"};
        }
        if (jokes==null)return;
        for(int i=0;i<jokes.length;i++){
            String line;
            switch(i%4){
                case 0: line=jokes[i]+" Vamos con "+tag;break;
                case 1: line="Me he guardado un poco de "+tag+". "+jokes[i];break;
                case 2: line=jokes[i]+" Un rato de "+tag;break;
                default:line=capital(tag)+". "+jokes[i];break;
            }
            m.add("block","genre-"+jokes[i],line,task+"Como inspiración, sin copiarlo, "+jokes[i]);
        }
    }
}
