package es.ivsu.ondia;

import org.json.JSONObject;

import java.text.Normalizer;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.PriorityQueue;
import java.util.Random;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Planificación local de tandas. No modifica la selección ni las etiquetas originales. */
final class Blocks {
    private Blocks() {}

    static final class Run {
        final String label, reason;
        final ArrayList<String> ids = new ArrayList<>();
        Run(String label, String reason) { this.label = label; this.reason = reason; }
    }

    private static final String METAL = "heavy metal", ROCK = "rock", POP = "pop",
        ELECTRO = "electrónica", CLASSICAL = "clásica", LATIN = "música latina";
    private static final Pattern MARKS = Pattern.compile("\\p{M}+");
    private static final Pattern SPACE = Pattern.compile("[\\p{Z}\\s\\p{Cntrl}]+");
    private static final Pattern EXTRA = Pattern.compile("[^\\p{L}\\p{N}]+");
    private static final Pattern NUMBER = Pattern.compile("^\\((\\d{1,3})\\)\\s*(.*)$|^#?(\\d{1,3})$");
    private static final Pattern DIVIDE = Pattern.compile("[;/|,\\u0000]+");
    private static final Pattern LETTER = Pattern.compile("\\p{L}");
    private static final Set<String> BLANK = new HashSet<>(Arrays.asList(
        "", "unknown", "unknownartist", "unknownalbum", "unknowngenre", "desconocido",
        "albumdesconocido", "artistadesconocido", "generodesconocido", "sinalbum",
        "singenero", "sinartista", "sinestilo", "sinclasificar", "sinidentificar", "sinetiqueta",
        "sinetiquetas", "unknownstyle", "desconocida", "notset",
        "unclassified", "other", "otro", "otros", "general", "misc", "miscellaneous",
        "null", "none", "na", "varios", "various", "variousartists", "variosartistas",
        "artistasvarios", "variosinterpretes", "va", "music", "musica", "audio"));
    private static final Map<String,String> NAMES = new HashMap<>();
    private static final Map<String,String> PARENT = new HashMap<>();

    // TCON de ID3v2 e índices heredados de ID3v1/Winamp. Se omiten categorías ambiguas.
    private static final String[] NUMERIC = (
        "blues|rock clásico|country|dance|disco|funk|grunge|hip hop|jazz|heavy metal|" +
        "new age|clásicos de otras épocas||pop|R&B|rap|reggae|rock|techno|industrial|" +
        "alternativa|ska|death metal||bandas sonoras|eurotechno|ambient|trip hop|vocal|jazz funk|" +
        "fusión|trance|clásica|instrumental|acid|house|música de videojuegos||góspel|noise|" +
        "rock alternativo|bass|soul|punk|space|música de meditación|pop instrumental|rock instrumental|música étnica|gótico|" +
        "darkwave|techno industrial|electrónica|pop folk|eurodance|dream|rock sureño|||gangsta rap|" +
        "éxitos|rap cristiano|pop funk|jungle|música nativa americana|cabaret|new wave|psicodelia|rave|musicales|" +
        "|lo-fi|tribal|acid punk|acid jazz|polca|retro|musicales|rock and roll|hard rock|" +
        "folk|folk rock|folclore|swing|fast fusion|bebop|música latina|revival|música celta|bluegrass|" +
        "vanguardia|rock gótico|rock progresivo|rock psicodélico|rock sinfónico|rock lento|big band|coral|música ligera|acústica|" +
        "||chanson|ópera|música de cámara|sonatas|sinfonías||||" +
        "|slow jam|club|tango|samba|folclore|baladas|power ballads|soul|freestyle|" +
        "dúos|punk rock|solos de batería|a capela|eurohouse|dancehall|goa|drum and bass|club house|hardcore|" +
        "terror|indie|britpop||punk polaco|beat|rap cristiano|heavy metal|black metal|crossover|" +
        "música cristiana|rock cristiano|merengue|salsa|thrash metal|anime|J-pop|synthpop"
    ).split("\\|", -1);

    static {
        for (String s : NUMERIC) if (!s.trim().isEmpty()) add("",s);
        add(METAL, METAL, "metal", "heavy", "metal pesado", "heavy rock");
        add(METAL, "metal progresivo", "progressive metal", "prog metal");
        add(METAL, "metal sinfónico", "symphonic metal");
        add(METAL, "metal alternativo", "alternative metal", "alt metal");
        add(METAL, "thrash metal", "thrash", "trash metal");
        add(METAL, "nu metal", "nü metal", "new metal");
        add(METAL, "metal gótico", "gothic metal");
        add(METAL, "death metal melódico", "melodic death metal", "melodeath");
        for (String label : new String[]{"metalcore","deathcore","power metal","speed metal","doom metal",
                "glam metal","folk metal","industrial metal","groove metal","black metal","death metal"})
            add(METAL, label);
        add(ROCK, "rock clásico", "classic rock");
        add(ROCK, "hard rock", "rock duro");
        add(ROCK, "rock alternativo", "alternative rock", "alt rock", "alternrock");
        add(ROCK, "rock progresivo", "prog rock", "progressive rock");
        add(ROCK, "rock en español", "spanish rock", "rock español", "rock en castellano");
        add(ROCK, "rock latino", "latin rock");
        add(ROCK, "rock psicodélico", "psychedelic rock", "psych rock");
        add(ROCK, "rock and roll", "rock & roll", "rock n roll");
        add(ROCK, "rock sinfónico", "symphonic rock");
        add(ROCK, "rock gótico", "gothic rock");
        add(ROCK, "rock sureño", "southern rock");
        add(ROCK, "grunge"); add(ROCK, "post rock"); add(ROCK, "garage rock");
        add("punk","punk rock");
        add("indie", "indie rock", "rock indie"); add("indie","indie pop", "pop indie");
        add("", "alternativa", "alternative", "alternativo", "música alternativa");
        add(POP, "pop rock", "rock pop", "pop/rock", "rock/pop");
        add(POP, "pop latino", "latin pop"); add(POP, "pop en español", "spanish pop", "pop español");
        add(POP, "pop electrónico", "electropop", "electronic pop");
        add(POP, "synthpop", "synth pop"); add(POP,"K-pop"); add(POP,"J-pop"); add(POP,"britpop");
        add(POP, "dance pop"); add(POP, "dream pop"); add(POP, "pop punk", "punk pop");
        add("", ELECTRO, "electronic", "electronica", "electronic music", "EDM", "música electrónica", "electro");
        add(ELECTRO,"drum and bass", "drum & bass", "drum n bass", "DnB", "D&B");
        add(ELECTRO,"techno", "tecno"); add(ELECTRO,"tech house"); add(ELECTRO,"deep house");
        for (String label : new String[]{"house","dance","trance","jungle","ambient","dubstep",
                "synthwave","eurodance","electro house","trip hop","downtempo","rave","eurohouse",
                "lo-fi","minimal techno","breakbeat","eurotechno","techno industrial","club house"})
            add(ELECTRO, label);
        add("", "hip hop", "hip hop/rap", "rap/hip hop"); add("hip hop","rap");
        add("hip hop","trap"); add("hip hop","gangsta rap", "gangsta");
        add("", "R&B", "rnb", "rhythm and blues", "rhythm & blues", "r&b/soul", "r and b");
        add("soul", "neo soul"); add("jazz","jazz fusión", "jazz fusion", "fusion jazz");
        for (String s : new String[]{"bebop","jazz funk","swing","big band","acid jazz","smooth jazz"})
            add("jazz",s);
        add("", LATIN, "latin", "latino", "latina", "latin music");
        add(LATIN,"reguetón","reggaeton","reggaetón","reggeton");
        for (String s : new String[]{"salsa","merengue","bachata","tango","cumbia","samba","bolero",
                "ranchera","bossa nova","dembow","mariachi"}) add(LATIN,s);
        add("", "cantautor","singer songwriter", "canción de autor", "cantautores");
        add("", "bandas sonoras", "banda sonora", "soundtrack","soundtracks","OST","BSO","film score","original score","original motion picture soundtrack");
        add("", "clásica","classical","classical music","música clásica","clásico","clasica");
        add(CLASSICAL,"música de cámara","chamber music"); add(CLASSICAL,"ópera");
        add(CLASSICAL,"sinfonías","symphony","sinfonía"); add(CLASSICAL,"sonatas","sonata");
        add("folk","folk rock"); add("folk","música celta", "celtic", "celta");
        add("", "flamenco"); add("flamenco","rumba flamenca"); add("flamenco","flamenco fusión");
        add("", "baladas", "ballad", "balada", "ballads");
        add("", "acústica","acoustic","acústico"); add("", "reggae"); add("", "blues");
        add("", "folk"); add("", "country"); add("", "funk"); add("", "disco");
    }

    private static void add(String parent, String label, String... variants) {
        NAMES.put(key(label),label);
        for (String variant:variants) NAMES.put(key(variant),label);
        if (!parent.isEmpty()) PARENT.put(label,parent);
    }

    private static String key(String s) {
        String stripped=MARKS.matcher(Normalizer.normalize(s,Normalizer.Form.NFD)).replaceAll("");
        return EXTRA.matcher(stripped.toLowerCase(Locale.ROOT)).replaceAll("");
    }

    private static String clean(String s) {
        if (s == null) return "";
        String name=SPACE.matcher(s).replaceAll(" ").trim();
        return name.length()>200 || BLANK.contains(key(name)) ? "" : name;
    }

    /** Devuelve la etiqueta directa. Una etiqueta personalizada desconocida sigue siendo utilizable. */
    static String family(String genre) {
        if (genre==null || genre.isEmpty() || genre.length()>1024) return "";
        String raw=genre.trim();
        if(raw.contains("://") || raw.startsWith("/") || raw.equalsIgnoreCase("N/A"))return "";
        String full = raw.indexOf('/')>=0 && raw.indexOf(';')<0 ? NAMES.get(key(raw)) : null;
        if(full!=null)return full;
        for (String part:DIVIDE.split(raw)) {
            String s=part.trim();
            Matcher m=NUMBER.matcher(s);
            String numeric="";
            if(m.matches()) {
                int n=Integer.parseInt(m.group(1)==null ? m.group(3) : m.group(1));
                if (n<NUMERIC.length) numeric=NUMERIC[n].trim();
                s=m.group(2)==null?"":m.group(2).trim();
                if (s.startsWith("(") || s.isEmpty()) {
                    if (!numeric.isEmpty()) return numeric;
                    continue;
                }
            }
            s=clean(s);
            if (!s.isEmpty() && s.length()<=48 && LETTER.matcher(s).find() &&
                    s.indexOf('<')<0 && s.indexOf('>')<0 && s.indexOf(':')<0) {
                String label=NAMES.get(key(s));
                if(label!=null)return label;
                if(numeric.isEmpty())return s.toLowerCase(Locale.ROOT);
            }
            if(!numeric.isEmpty())return numeric;
        }
        return "";
    }

    static String parent(String genre) {
        if(genre==null || genre.isEmpty())return "";
        String label=PARENT.get(genre);
        if(label!=null)return label;
        if(genre.endsWith(" metal") || genre.startsWith("metal "))return METAL;
        if(genre.endsWith(" rock") || genre.startsWith("rock "))return ROCK;
        if(genre.endsWith(" jazz") || genre.startsWith("jazz "))return "jazz";
        if(genre.endsWith(" pop") || genre.startsWith("pop "))return POP;
        if(genre.endsWith(" house") || genre.endsWith(" techno"))return ELECTRO;
        return genre;
    }

    static String effective(String id, Map<String,JSONObject> tracks, Map<String,String> overrides) {
        JSONObject t = tracks==null || id==null ? null : tracks.get(id);
        if(t==null)return "";
        return family(overrides!=null && overrides.containsKey(id) ? overrides.get(id) : t.optString("genre",""));
    }

    private static String pulse(String value){
        String p=value.trim().toLowerCase(Locale.ROOT);
        switch(p){
            case "ritmo tranquilo":case "medio tiempo":case "ritmo intenso":return p;
            default:return "";
        }
    }

    private static final class Track {
        final String id, artist, record, pulse;
        String genre;
        Track(String id, JSONObject t, String label){
            this.id=id;genre=label;
            String name=clean(t.optString("artist","")).toLowerCase(Locale.ROOT);
            String album=clean(t.optString("album","")).toLowerCase(Locale.ROOT);
            record=name.isEmpty() || album.isEmpty() ? "" : name+"\n"+album;
            // Solo agrupamos por esta clave para SEPARAR artistas en el orden de escucha.
            // Dos canciones sin intérprete conocido no tienen por qué ser del mismo artista.
            artist=name.isEmpty() ? "\n"+id : name;
            pulse=pulse(t.optString("pulse",""));
        }
    }

    private static final class Group {
        final String label,reason;
        final ArrayList<Track> songs;
        Group(String label,String reason,ArrayList<Track> songs){
            this.label=label;this.reason=reason;this.songs=songs;
        }
    }

    private static <T> void addTo(Map<String,ArrayList<T>> map,String name,T item) {
        ArrayList<T> items=map.get(name);
        if(items==null){items=new ArrayList<>();map.put(name,items);}
        items.add(item);
    }

    private static void recordGenre(Track song,Map<String,String> genres){
        if(song.genre.isEmpty() || !genres.containsKey(song.record))return;
        String previous=genres.get(song.record);
        genres.put(song.record,previous==null || previous.equals(song.genre)?song.genre:"");
    }

    /** Rellenar solo huecos con artista y álbum idénticos y etiquetas conocidas unánimes.
     * El nombre del disco o del artista nunca es una categoría de programación. */
    private static void infer(List<Track> songs,Set<String> selected,Map<String,JSONObject> tracks,
                              Map<String,String> overrides){
        Map<String,String> genres=new HashMap<>();
        for(Track song:songs)if(song.genre.isEmpty() && !song.record.isEmpty())genres.put(song.record,null);
        if(genres.isEmpty())return;
        for(Track song:songs)recordGenre(song,genres);
        if(songs.size()<tracks.size())for(Map.Entry<String,JSONObject> entry:tracks.entrySet()){
            if(entry.getValue()==null || selected.contains(entry.getKey()))continue;
            String value=effective(entry.getKey(),tracks,overrides);
            if(!value.isEmpty())recordGenre(new Track(entry.getKey(),entry.getValue(),value),genres);
        }
        for(Track song:songs)
            if(song.genre.isEmpty() && (overrides==null || !overrides.containsKey(song.id))){
                String inferred=genres.get(song.record);
                if(inferred!=null)song.genre=inferred;
            }
    }

    private static ArrayList<Track> select(List<String> ids,Map<String,JSONObject> tracks,
                                           Map<String,String> overrides,boolean acoustic){
        ArrayList<Track> songs=new ArrayList<>();
        if(tracks==null || ids==null || ids.isEmpty())return songs;
        Set<String> seen=new HashSet<>();
        for(String id:ids)if(id!=null && !id.isEmpty() && seen.add(id) && tracks.get(id)!=null)
            songs.add(new Track(id,tracks.get(id),acoustic?"":effective(id,tracks,overrides)));
        if(!acoustic)infer(songs,seen,tracks,overrides);
        return songs;
    }

    /** Las opciones cuentan la selección real, también las etiquetas de sus subgéneros.
     * Los dos contadores se solapan deliberadamente, pero la cola nunca duplica una canción. */
    static Map<String,Integer> choices(List<String> ids,Map<String,JSONObject> tracks,
                                       Map<String,String> overrides){
        return choices(ids,tracks,overrides,"style");
    }
    static Map<String,Integer> choices(List<String> ids,Map<String,JSONObject> tracks,
                                       Map<String,String> overrides,String mode){
        boolean acoustic="energy".equals(mode);
        Map<String,Integer> result=new LinkedHashMap<>();
        for(Track song:select(ids,tracks,overrides,acoustic)){
            String exact=acoustic?song.pulse:song.genre;
            if(exact.isEmpty())continue;
            result.put(exact,result.getOrDefault(exact,0)+1);
            String root=acoustic?exact:parent(exact);
            if(!exact.equals(root))result.put(root,result.getOrDefault(root,0)+1);
        }
        result.values().removeIf(n->n<2);
        return result;
    }

    private static boolean diverse(List<Track> tracks){
        if(tracks.size()<2)return false;
        String name=tracks.get(0).artist;
        for(int i=1;i<tracks.size();i++)if(!name.equals(tracks.get(i).artist))return true;
        return false;
    }

    /** Al elegir la categoría amplia entran todas las variantes compatibles. En automático
     * se respeta un subgénero si reúne artistas distintos y no deja otra tanda monográfica. */
    private static void genres(ArrayList<Track> songs,String wanted,List<Group> groups,ArrayList<Track> spare){
        Map<String,ArrayList<Track>> buckets=new LinkedHashMap<>();
        for(Track t:songs){
            if(t.genre.isEmpty())spare.add(t);
            else addTo(buckets,parent(t.genre),t);
        }
        for(Map.Entry<String,ArrayList<Track>> bucket:buckets.entrySet()){
            String broad=bucket.getKey();
            ArrayList<Track> family=bucket.getValue();
            if(broad.equals(wanted)){
                groups.add(new Group(broad,"genre",family));
                continue;
            }
            Map<String,ArrayList<Track>> exact=new LinkedHashMap<>();
            for(Track t:family)addTo(exact,t.genre,t);
            ArrayList<Track> requested=exact.remove(wanted);
            if(requested!=null)groups.add(new Group(wanted,"genre",requested));
            if(exact.isEmpty())continue;
            if(exact.size()==1){
                ArrayList<Track> one=exact.values().iterator().next();
                if(one.size()>1)groups.add(new Group(one.get(0).genre,"genre",one));
                else spare.addAll(one);
                continue;
            }
            ArrayList<Track> related=new ArrayList<>();
            ArrayList<Group> narrow=new ArrayList<>();
            for(Map.Entry<String,ArrayList<Track>> entry:exact.entrySet()){
                if(!broad.equals(entry.getKey()) && diverse(entry.getValue()))
                    narrow.add(new Group(entry.getKey(),"genre",entry.getValue()));
                else related.addAll(entry.getValue());
            }
            if(!related.isEmpty() && !diverse(related) && !narrow.isEmpty()){
                // No dejar un resto de un solo intérprete si hay variantes que encajan.
                int smallest=0;
                for(int i=1;i<narrow.size();i++)
                    if(narrow.get(i).songs.size()<narrow.get(smallest).songs.size())smallest=i;
                related.addAll(narrow.remove(smallest).songs);
            }
            if(!related.isEmpty())groups.add(new Group(broad,"genre",related));
            groups.addAll(narrow);
        }
    }

    /** El pulso es una categoría acústica, nunca se presenta como un género.
     * En modo combinado conserva los géneros elegidos o con variedad de artistas.
     * Una etiqueta ocupada por una sola banda puede cruzarse con otra de pulso afín. */
    private static void acoustic(List<Group> groups,ArrayList<Track> spare,String wanted,boolean byPulse){
        ArrayList<Group> candidates=new ArrayList<>();
        if(!byPulse)for(Group g:groups)
            if(!g.label.equals(wanted) && !diverse(g.songs))candidates.add(g);
        Map<String,ArrayList<Track>> rhythm=new LinkedHashMap<>();
        for(Track t:spare)if(!t.pulse.isEmpty())addTo(rhythm,t.pulse,t);
        for(Group g:candidates)for(Track t:g.songs)if(!t.pulse.isEmpty())addTo(rhythm,t.pulse,t);
        Set<String> accepted=new HashSet<>();
        for(Map.Entry<String,ArrayList<Track>> e:rhythm.entrySet()){
            if(diverse(e.getValue()) || (byPulse && (e.getValue().size()>1 || e.getKey().equals(wanted)))){
                accepted.add(e.getKey());
                groups.add(new Group(e.getKey(),"pulse",e.getValue()));
            }
        }
        if(!accepted.isEmpty()){
            spare.removeIf(t->accepted.contains(t.pulse));
            for(Group g:candidates){
                g.songs.removeIf(t->accepted.contains(t.pulse));
                if(g.songs.size()==1){spare.addAll(g.songs);g.songs.clear();}
            }
            groups.removeIf(g->g.songs.isEmpty());
        }
        if(!byPulse){
            // Si quedan varias pistas sin estilo de un mismo pulso, ese pulso sí es fiable.
            Map<String,ArrayList<Track>> rest=new LinkedHashMap<>();
            for(Track t:spare)if(!t.pulse.isEmpty())addTo(rest,t.pulse,t);
            for(Map.Entry<String,ArrayList<Track>> e:rest.entrySet())if(e.getValue().size()>1){
                accepted.add(e.getKey());
                groups.add(new Group(e.getKey(),"pulse",e.getValue()));
            }
            spare.removeIf(t->accepted.contains(t.pulse));
        }
    }

    private static final class Draft implements Comparable<Draft>{
        final Track[] places;
        final Group group;
        int filled,tie;
        Draft(Group group,int length,Random rng){
            this.group=group;places=new Track[length];tie=rng.nextInt();
        }
        int free(){return places.length-filled;}
        @Override public int compareTo(Draft other){
            int c=Integer.compare(other.free(),free());
            if(c==0)c=Integer.compare(other.places.length,places.length);
            return c!=0?c:Integer.compare(tie,other.tie);
        }
    }

    /** Repartir las canciones de cada músico entre todas las tandas antes de repetirlo
     * en alguna. Se empieza por los más abundantes y los huecos más grandes. */
    private static ArrayList<Draft> split(Group group,int size,String wanted,Random rng){
        int n=group.songs.size();
        int count=size==0?0:Math.max((n+5)/6, Math.min(n/2,Math.round((float)n/size)));
        ArrayList<Draft> out=new ArrayList<>();
        for(int left=n;left>0;){
            int amount;
            if(left<=3)amount=left;
            else if(size>0){
                amount=left/count;
                if(rng.nextInt(count)<left%count)amount++;
                count--;
            }else{
                amount=2+rng.nextInt(Math.min(left,5)-1);
                if(left-amount==1)amount--;
            }
            out.add(new Draft(group,amount,rng));
            left-=amount;
        }
        Collections.shuffle(group.songs,rng);
        Map<String,ArrayList<Track>> artists=new LinkedHashMap<>();
        for(Track t:group.songs)addTo(artists,t.artist,t);
        ArrayList<ArrayList<Track>> libraries=new ArrayList<>(artists.values());
        libraries.sort((a,b)->Integer.compare(b.size(),a.size()));
        PriorityQueue<Draft> slots=new PriorityQueue<>(out);
        ArrayList<Draft> used=new ArrayList<>();
        ArrayList<Draft> reserved=new ArrayList<>();
        Draft first=null;
        for(ArrayList<Track> same: libraries){
            for(Track t:same){
                if(slots.isEmpty()){
                    if(used.isEmpty()){slots.addAll(reserved);reserved.clear();}
                    else {slots.addAll(used);used.clear();}
                }
                Draft d=slots.remove();
                d.places[d.filled++]=t;
                if(d.free()>0){
                    d.tie=rng.nextInt();
                    // Dejar sitio a otro artista antes de completar una tanda monográfica.
                    if(d.free()==1 && d.places[0].artist.equals(t.artist))reserved.add(d);
                    else used.add(d);
                }
                if(first==null && wanted.equals(group.label) && wanted.equals(t.genre))first=d;
            }
            slots.addAll(used);used.clear();slots.addAll(reserved);reserved.clear();
        }
        if(first!=null)Collections.swap(out,0,out.indexOf(first));
        return out;
    }

    private static final class Pool implements Comparable<Pool> {
        final ArrayDeque<Draft> pending;
        int tie;
        Pool(List<Draft> entries,Random rng) {pending=new ArrayDeque<>(entries);tie=rng.nextInt();}
        @Override public int compareTo(Pool other){
            int c=Integer.compare(other.pending.size(),pending.size());
            return c!=0 ? c : Integer.compare(tie,other.tie);
        }
    }

    /** Alternar categorías sin perder la elección de apertura. */
    private static ArrayList<Draft> alternate(List<Pool> inputs,Random rng,int requested,boolean pair) {
        PriorityQueue<Pool> queue=new PriorityQueue<>();
        ArrayList<Draft> out=new ArrayList<>();
        Pool last=null;
        for(int i=0;i<inputs.size();i++){
            Pool current=inputs.get(i);
            if(i==requested){
                if(pair)current.tie=Integer.MIN_VALUE;
                last=current;out.add(current.pending.remove());
            }
            else if(!current.pending.isEmpty())queue.add(current);
        }
        while(!queue.isEmpty()){
            Pool next=queue.remove();
            out.add(next.pending.remove());
            if(last!=null && !last.pending.isEmpty()){
                if(!pair)last.tie=rng.nextInt();
                queue.add(last);
            }
            last=next;
        }
        if(last!=null)out.addAll(last.pending);
        return out;
    }

    /** Con dos artistas y tandas impares no basta con alternarlos dentro de cada bloque.
     * Probar las dos paridades de arranque, sin cambiar el tamaño ni la categoría.
     * Si faltan pistas para mantener el turno se conserva el reparto por variedad. */
    private static ArrayList<Run> duet(List<Draft> drafts,String first,String wanted){
        Group opening=drafts.get(0).group;
        Map<Group,ArrayDeque<Track>> a=new HashMap<>(),b=new HashMap<>();
        boolean turn=true;
        ArrayList<Run> result=new ArrayList<>(drafts.size());
        for(Draft d:drafts){
            Group g=d.group;
            if(!a.containsKey(g)){
                a.put(g,new ArrayDeque<>());b.put(g,new ArrayDeque<>());
                boolean exact=false;
                for(Track song:g.songs){
                    ArrayDeque<Track> pool=(song.artist.equals(first)?a:b).get(g);
                    if(g==opening && !wanted.isEmpty() && song.genre.equals(wanted)){
                        exact=true;pool.addFirst(song);
                    }else pool.addLast(song);
                }
                if(exact && (a.get(g).isEmpty() || !a.get(g).peek().genre.equals(wanted)))return null;
            }
            Run run=new Run(g.label,g.reason);
            for(int i=0;i<d.places.length;i++){
                Track next=(turn?a:b).get(g).pollFirst();
                if(next==null)return null;
                run.ids.add(next.id);
                turn=!turn;
            }
            result.add(run);
        }
        return result;
    }

    /** Cada tramo contiene a lo sumo seis pistas. Basta retener la mejor alternativa
     * por último artista para optimizar también los empalmes entre tramos. */
    private static final class Path {
        final String last;
        final Run run;
        Path previous;
        int repeats=Integer.MAX_VALUE, spacing=Integer.MAX_VALUE;
        Path(String last,Group group){this.last=last;run=new Run(group.label,group.reason);}
        boolean better(int count,int penalty){
            return count<repeats || count==repeats && penalty<spacing;
        }
    }

    private static final class Arrange {
        final Path[] options;
        final Track[] chosen,tracks;
        final Path[] previous;
        final boolean[] used;
        final String exact;
        Arrange(Draft draft,Path[] previous,String wanted,Random rng){
            this.previous=previous;
            tracks=draft.places;
            Collections.shuffle(Arrays.asList(tracks),rng);
            boolean direct=false;
            ArrayList<Path> distinct=new ArrayList<>(tracks.length);
            for(Track t:tracks){
                if(!wanted.isEmpty() && t.genre.equals(wanted))direct=true;
                boolean exists=false;
                for(Path p:distinct)if(p.last.equals(t.artist)){exists=true;break;}
                if(!exists)distinct.add(new Path(t.artist,draft.group));
            }
            exact=direct?wanted:"";
            chosen=new Track[tracks.length];used=new boolean[tracks.length];
            options=distinct.toArray(new Path[0]);
            visit(0,null,0,0);
        }

        void visit(int pos,Path before,int adjacent,int spacing){
            if(pos==tracks.length){
                String last=chosen[pos-1].artist;
                for(Path option:options)if(option.last.equals(last)){
                    if(option.better(adjacent,spacing)){
                        option.previous=before;option.repeats=adjacent;option.spacing=spacing;
                        option.run.ids.clear();
                        for(Track t:chosen)option.run.ids.add(t.id);
                    }
                    break;
                }
                return;
            }
            for(int i=0;i<tracks.length;i++){
                if(used[i])continue;
                Track item=tracks[i];
                if(pos==0 && !exact.isEmpty() && !exact.equals(item.genre))continue;
                String artist=item.artist;
                boolean duplicate=false;
                for(int j=0;j<i;j++)if(!used[j] && tracks[j].artist.equals(artist)
                        && (pos!=0 || exact.isEmpty() || exact.equals(tracks[j].genre))){
                    duplicate=true;break;
                }
                if(duplicate)continue;
                int repeats=adjacent,penalty=spacing;
                Path link=before;
                if(pos==0 && previous!=null){
                    repeats=Integer.MAX_VALUE;penalty=Integer.MAX_VALUE;
                    for(Path path:previous){
                        if(path.repeats==Integer.MAX_VALUE)continue;
                        int cost=path.repeats+(path.last.equals(artist)?1:0);
                        if(cost<repeats || cost==repeats && path.spacing<penalty){
                            link=path;repeats=cost;penalty=path.spacing;
                        }
                    }
                } else if(pos>0){
                    for(int j=pos-1;j>=0;j--)if(chosen[j].artist.equals(artist)){
                        int gap=pos-j;
                        if(gap==1)repeats+=3;
                        else penalty+=(6-gap)*(6-gap);
                        break;
                    }
                }
                chosen[pos]=item;used[i]=true;
                visit(pos+1,link,repeats,penalty);
                used[i]=false;
            }
        }
    }

    private static ArrayList<Run> arrange(List<Draft> drafts,String wanted,Random rng){
        Path[] endings=null;
        for(Draft d:drafts)
            endings=new Arrange(d,endings,endings==null?wanted:"",rng).options;
        ArrayList<Run> output=new ArrayList<>();
        if(endings==null)return output;
        Path best=endings[0];
        for(Path option:endings)if(best.better(option.repeats,option.spacing))best=option;
        for(Path current=best;current!=null;current=current.previous)output.add(current.run);
        Collections.reverse(output);
        return output;
    }

    static List<Run> build(List<String> ids,Map<String,JSONObject> tracks,Map<String,String> overrides,
                           int size,String wanted,Random rng){
        return build(ids,tracks,overrides,size,wanted,rng,"style");
    }

    /** Cada id válido sale una sola vez. Sin indicios fiables se mezcla con otras pistas
     * sin clasificar. No se convierte la discografía de un músico en una categoría. */
    static List<Run> build(List<String> ids,Map<String,JSONObject> tracks,Map<String,String> overrides,
                           int size,String wanted,Random rng,String mode){
        boolean byPulse="energy".equals(mode);
        ArrayList<Track> songs=select(ids,tracks,overrides,byPulse);
        if(songs.isEmpty())return new ArrayList<>();
        if(rng==null)rng=new Random();
        if(size!=0)size=Math.max(2,Math.min(6,size));
        wanted=byPulse && wanted!=null?pulse(wanted):family(wanted);
        ArrayList<Group> groups=new ArrayList<>();
        ArrayList<Track> spare=new ArrayList<>();
        if(byPulse)spare.addAll(songs);
        else genres(songs,wanted,groups,spare);
        if(byPulse || "blend".equals(mode))acoustic(groups,spare,wanted,byPulse);
        if(!spare.isEmpty())groups.add(new Group("mezcla libre","mix",spare));
        int requested=-1,largest=0,total=0;
        ArrayList<Pool> pools=new ArrayList<>();
        ArrayList<Integer> openers=new ArrayList<>();
        for(Group group:groups){
            int index=pools.size();
            List<Draft> drafts=split(group,size,wanted,rng);
            pools.add(new Pool(drafts,rng));
            total+=drafts.size();largest=Math.max(largest,drafts.size());
            if(!group.reason.equals("mix")){
                if(group.label.equals(wanted))requested=index;
                openers.add(index);
            }
        }
        if(requested<0 && !openers.isEmpty() && (largest*2<=total || groups.get(groups.size()-1).reason.equals("mix")))
            requested=openers.get(rng.nextInt(openers.size()));
        String a=songs.get(0).artist,b=null;
        for(Track song:songs)if(!song.artist.equals(a)){
            if(b==null)b=song.artist;
            else if(!song.artist.equals(b)){b=null;break;}
        }
        List<Draft> drafts=alternate(pools,rng,requested,b!=null);
        if(b!=null){
            boolean start=rng.nextBoolean();
            ArrayList<Run> perfect=duet(drafts,start?a:b,wanted);
            if(perfect==null)perfect=duet(drafts,start?b:a,wanted);
            if(perfect!=null)return perfect;
        }
        return arrange(drafts,wanted,rng);
    }
}
