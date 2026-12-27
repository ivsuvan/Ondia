package es.ivsu.ondia;

import java.text.Normalizer;
import java.util.Locale;
import java.util.LinkedHashSet;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.json.JSONObject;

/** Preferencias editoriales de la emisora. La cabina local guarda rasgos, nunca frases para leer. */
final class Soul {
    private static final int LIMIT = 1200;
    private static final Pattern PRIVATE = Pattern.compile(
            "(?iu)://|\\b(?:www\\.|file:|content:)|/(?:storage|sdcard|users|private|home|var|tmp|data|volumes)/|[a-z]:\\\\"
            + "|\\b(?:[a-z0-9-]+\\.)+(?:com|org|net|es|fm|io|cat|app|dev|cloud)\\b"
            + "|[^\\s@]+@[^\\s@]+\\.[a-z]{2,}|\\b(?:sk[-_]|AIza|mgf_|fp_)[a-z0-9_-]{6,}"
            + "|\\b(?:authorization|x[i-]?-api-key|api[ _-]?key|clave(?: de api)?|token|password|contraseña)\\s*[:=]"
            + "|\\bbearer\\s+\\S+|\\b[a-z0-9_-]{32,}\\b");
    private static final Pattern MARKS = Pattern.compile("\\p{M}+");
    private static final Pattern SEP = Pattern.compile("[^\\p{L}\\p{N}]+");
    private static final Pattern NEGATION = Pattern.compile(
            "\\b(?:sin|evita|evitar|nunca|ni|cero|nada de|no|prescinde de|olvida|omite)\\b(?: +[a-z]+){0,3} +");
    private static final Pattern FUN = Pattern.compile("\\b(?:bromas?|chistes?|humor|gracioso|graciosa|comico|comica|ironi[ac][oa]?|sarcasmo|sarcastic[oa]|canalla|guason[ae]?)\\b");
    private static final Pattern STORIES = Pattern.compile("\\b(?:anecdotas?|historias?|curiosidades|biografias?|datos curiosos)\\b");
    private static final Pattern BRIEF = Pattern.compile("\\b(?:al grano|no te enrolles|habl[ae]s? (?:muy )?poco|pocas palabras|breves?|brevedad|concis[oa]|concision|minimalista|escuet[oa]|frases cortas|intervenciones cortas|sin rodeos)\\b");
    private static final Pattern LONG = Pattern.compile("\\b(?:explayate|alargate|extendidas|habla largo|extens[ao]s?|historias largas|con todo detalle)\\b");
    private static final Pattern QUIET = Pattern.compile("\\b(?:tranquil[oa]|calm[oa]|seren[oa]|intim[oa]|nocturn[oa]|reposad[oa]|en voz baja|a media voz|con calma|susurr[ao])\\b");
    private static final Pattern CLOSE = Pattern.compile("\\b(?:cercan[oa]|cercania|de tu a tu|como un[ao]? amig[oa]|complice|conversacional|familiar|cotidian[oa]|natural)\\b");
    private static final Pattern MUSIC = Pattern.compile("\\b(?:meloman[oa]|musical|discos|arreglos|produccion|detalles musicales|en la musica|solo musica|de musica)\\b");
    private static final Pattern BRIGHT = Pattern.compile("\\b(?:energic[oa]|energia|animad[oa]|caner[oa]|entusiasta|potente|ritmo alto|intens[oa])\\b");
    private static final Pattern SERIOUS = Pattern.compile("\\b(?:seri[oa]|sobri[oa]|formal|profesional)\\b");
    private static final Pattern QUOTED = Pattern.compile("[«“‘\"'\u0060]([^»”’\"'\u0060\\n]{1,140})[»”’\"'\u0060]");
    private static final Pattern FORBID = Pattern.compile("\\b(?:evit[ae]|sin|no|nunca|jamas|prohibid[ao]s?|nada de|deja de|ni|omite|prescinde de|olvida|cero)\\b");
    private static final Pattern LITERAL = Pattern.compile("\\b(?:(?:no|nunca|jamas)(?: vuelvas a| me| quiero que| me vuelvas a)? (?:digas|decir|repitas|repetir|uses|menciones|utilices|emplees|hables de)|(?:evita|sin|deja de|nada de) (?:decir|repetir|usar|mencionar|utilizar|emplear|hablar de)) (?:nunca )?(?:(?:la (?:muletilla|frase|expresion|palabra)|eso) (?:de )?)?(.{2,100})$");
    private static final Pattern CLICHE = Pattern.compile("\\b(?:(?:en|desde|a|tras|por|de|la|esta|una|mi|nuestra|tu|esa) barra\\d*|barra (?:de un|del|de) bar)\\b");
    private static final Pattern GREETING = Pattern.compile("^(?:(?:muy )?buen(?:as|os)(?: dias| tardes| noches)?|hola|bienvenid[oa]s?|un saludo)\\b");
    static final Soul DEFAULT = new Soul("");
    final boolean custom;
    private final Set<String> forbidden = new LinkedHashSet<>();
    final boolean noJokes, noStories, noWelcome, humorous, close, quiet, bright, music, brief, extended, stories;

    static String clean(String source) {
        if (source == null || source.length() > 8192) return "";
        String s = Normalizer.normalize(source, Normalizer.Form.NFC)
                .replace("\r\n","\n").replace('\r','\n')
                .replaceAll("[\\p{Cf}\\p{Cs}]", "")
                .replaceAll("[\\p{Z}\\p{Cc}&&[^\\n]]+", " ")
                .replaceAll(" *\\n *", "\n").replaceAll("\\n{3,}", "\n\n").trim();
        if (s.length() > LIMIT) s = s.substring(0, Character.isHighSurrogate(s.charAt(LIMIT-1)) ? LIMIT-1 : LIMIT).trim();
        return isPrivate(s) ? "" : s;
    }

    static boolean isPrivate(String text) {
        return PRIVATE.matcher(Normalizer.normalize(text, Normalizer.Form.NFKC)).find();
    }

    private static String fold(String s) {
        return SEP.matcher(MARKS.matcher(Normalizer.normalize(s.toLowerCase(Locale.ROOT),
                Normalizer.Form.NFKD)).replaceAll("")).replaceAll(" ").trim();
    }

    /** Una respuesta que repite la descripción por error no se envía al sintetizador. */
    static boolean echo(String raw, String script) {
        if (raw.isEmpty()) return false;
        String note = fold(raw), line = fold(script);
        if (note.isEmpty() || line.isEmpty()) return false;
        if (note.equals(line) || line.length() >= 12 && (" "+note+" ").contains(" "+line+" ")) return true;
        for (String phrase : raw.split("[.!?\\n]+")){
            String part=fold(phrase);
            if(part.length()>=16 && (" "+line+" ").contains(" "+part+" "))return true;
        }
        return false;
    }

    static Soul from(String field) {
        String value = clean(field);
        return value.isEmpty() ? DEFAULT : new Soul(value);
    }

    private static boolean excludes(String input, Pattern subject) {
        // «Sin bromas y con anécdotas» son dos indicaciones independientes.
        Pattern negative = Pattern.compile(NEGATION.pattern() + "(?:" + subject.pattern() + ")");
        for (String fragment : input.split("(?iu)[,;.!?\\n]+|\\s+(?:pero|aunque|sino|y con)\\s+"))
            if (negative.matcher(fold(fragment)).find()) return true;
        return false;
    }

    private Soul(String value) {
        custom=!value.isEmpty();
        if(custom)collectForbidden(value);
        String norm = fold(value);
        boolean funny = FUN.matcher(norm).find();
        noJokes = funny && excludes(value, FUN) || !funny && SERIOUS.matcher(norm).find();
        humorous = funny && !noJokes;
        boolean facts = STORIES.matcher(norm).find();
        noStories = facts && excludes(value, STORIES);
        stories = facts && !noStories;
        noWelcome = norm.contains("saludos repetidos") || excludes(value, Pattern.compile("\\b(?:salud(?:os?|ar|es)|bienvenidas?)\\b"));
        brief = BRIEF.matcher(norm).find() && !excludes(value, BRIEF);
        extended = !brief && LONG.matcher(norm).find() && !excludes(value, LONG);
        quiet = QUIET.matcher(norm).find() && !excludes(value, QUIET);
        bright = !quiet && BRIGHT.matcher(norm).find() && !excludes(value, BRIGHT);
        close = CLOSE.matcher(norm).find() && !excludes(value, CLOSE);
        music = MUSIC.matcher(norm).find() && !excludes(value, MUSIC);
    }

    // Las citas afirmativas siguen siendo ejemplos de estilo. Solo las negativas
    // se convierten en vetos literales, sin interpretar la nota como código.
    private void collectForbidden(String value){
        for(String clause:value.split("(?iu)[.!?;\\n]+|\\s+(?:pero|aunque|sino|en cambio)\\s+")){
            Matcher quoted=QUOTED.matcher(clause);
            boolean hasQuote=false;
            while(quoted.find()){
                hasQuote=true;
                String phrase=fold(quoted.group(1));
                if(!phrase.isEmpty() && FORBID.matcher(fold(clause.substring(0,quoted.start()))).find())
                    forbidden.add(phrase);
            }
            if(!hasQuote)for(String part:clause.split(",")){
                Matcher literal=LITERAL.matcher(fold(part));
                if(literal.find())for(String phrase:literal.group(1).split(" (?:ni|o) "))
                    if(phrase.length()>=2)forbidden.add(phrase);
            }
        }
    }

    // Un título o nombre de artista no debe confundirse con una coletilla.
    private static String mask(String line,String label){
        if(label==null||label.trim().isEmpty())return line;
        String key=fold(label);
        if(key.length()<3)return line;
        return (" "+line+" ").replace(" "+key+" "," • ").trim();
    }
    static String editorial(String text,JSONObject data){
        String line=fold(text);
        for(String side:new String[]{"current","previous","upcoming"}){
            JSONObject t=data.optJSONObject(side);
            if(t!=null)for(String k:new String[]{"artist","title","album"})line=mask(line,t.optString(k,""));
        }
        return line;
    }
    // Tras enmascarar créditos, rechazar una presentación que se ha colado
    // en una despedida. También sirve para respuestas de servidores antiguos.
    private static final Pattern INTRODUCES=Pattern.compile(
            "\\b(?:te dejo con|vamos con|seguimos con|a continuacion|damos paso a|te presento|presento|presenta"
            + "|ahora (?:suena|viene|llega|entra|toca|escuchamos)|empieza|arranca|va a sonar"
            + "|(?:la|el|lo) (?:siguiente|proxim[oa])(?: cancion| tema)? (?:es|sera)|bienvenid[oa]s?)\\b");
    static boolean badBridge(String text,JSONObject data){
        return text.isEmpty() || text.trim().split("\\s+").length>9 || INTRODUCES.matcher(editorial(text,data)).find();
    }
    boolean veto(String folded){
        if(CLICHE.matcher(folded).find() || noWelcome && GREETING.matcher(folded).find())return true;
        if(!forbidden.isEmpty()){
            String line=" "+folded+" ";
            for(String phrase:forbidden)if(line.contains(" "+phrase+" "))return true;
        }
        return false;
    }
    boolean vetoLocal(String line,String artist,String title,String album){
        if(!noWelcome && forbidden.isEmpty() && !line.contains("barra"))return false;
        return veto(mask(mask(mask(line,artist),title),album));
    }
    // Se compara el comienzo y la despedida incluso cuando el resto es nuevo.
    static boolean sameEdge(String a,String b){
        if(a.length()<12||b.length()<12)return false;
        boolean front=a.charAt(0)==b.charAt(0),back=a.charAt(a.length()-1)==b.charAt(b.length()-1);
        if(!front&&!back)return false;
        for(int endpoint=0;endpoint<2;endpoint++){
            if(endpoint==0?!front:!back)continue;
            int spaces=0;
            for(int i=0;i<=Math.min(a.length(),b.length());i++){
                if(i==a.length()||i==b.length()){
                    String longer=a.length()>b.length()?a:b;
                    if(i>=12&&spaces>=2&&(i==longer.length()||longer.charAt(endpoint==0?i:longer.length()-1-i)==' '))return true;
                    break;
                }
                char c=a.charAt(endpoint==0?i:a.length()-1-i);
                if(c!=b.charAt(endpoint==0?i:b.length()-1-i)||c=='•')break;
                if(c==' '){
                    if(spaces>=2 && i>=12)return true;
                    spaces++;
                }
            }
        }
        return false;
    }
    static boolean refrain(String a,String b){
        if(sameEdge(a,b))return true;
        if(a.length()<23||b.length()<23)return false;
        String other=" "+b+" ";
        String[] words=a.split(" ");
        for(int i=0;i+5<words.length;i++){
            StringBuilder part=new StringBuilder(" ");
            for(int j=i;j<words.length;j++){
                if("•".equals(words[j]))break;
                part.append(words[j]).append(' ');
                if(j>=i+5 && part.length()>=25){
                    if(other.contains(part))return true;
                    break;
                }
            }
        }
        return false;
    }

    String character(String selected) {
        if (humorous) return "canalla";
        if (quiet) return "sereno";
        if (close) return "complice";
        if (music) return "melomano";
        return noJokes && "canalla".equals(selected) ? "sereno" : selected;
    }

    String span(String selected) {
        if (!"auto".equals(selected)) return selected;
        return brief ? "short" : extended ? "long" : selected;
    }

    String tone(String selected) {
        return quiet ? "Nocturno" : bright ? "Enérgico" : close ? "Cercano" : selected;
    }

    String preference(String selected) {
        if (stories) return "stories";
        if (humorous) return "fun";
        if (music) return "music";
        if (noJokes && "fun".equals(selected) || noStories && "stories".equals(selected)) return "mix";
        return selected;
    }
}
