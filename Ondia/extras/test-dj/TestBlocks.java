package es.ivsu.ondia;

import es.ivsu.ondia.Blocks.Run;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.Set;

/** Pruebas JVM del planificador de la emisora. Solo datos sintéticos, sin red ni Android. */
public class TestBlocks {
    private static int checks;
    private static void verify(boolean ok, String label) {
        if (!ok) throw new AssertionError(label);
        checks++;
    }

    private final Map<String,JSONObject> tracks = new LinkedHashMap<>();
    private final Map<String,String> overrides = new HashMap<>();

    private void add(String id, String artist, String album, String genre) throws Exception {
        tracks.put(id, new JSONObject().put("id", id).put("title", "Tema " + id).put("artist", artist)
                .put("album", album).put("genre", genre).put("duration", 210000));
    }

    private List<Run> plan(int size, String wanted, int seed) {
        return Blocks.build(new ArrayList<>(tracks.keySet()), tracks, overrides, size, wanted, new Random(seed));
    }

    private static ArrayList<String> flatten(List<Run> runs) {
        ArrayList<String> ids = new ArrayList<>();
        for (Run run : runs) ids.addAll(run.ids);
        return ids;
    }

    private static void checkCoverage(List<Run> runs, Set<String> selected) {
        List<String> all = flatten(runs);
        verify(all.size() == selected.size() && new HashSet<>(all).equals(selected), "Sin repeticiones ni pérdidas");
    }

    private static void tags() {
        for (String empty : new String[]{null, "", " ", "12", "(255)", "9999", "<unknown>", "N/A",
                "Sin género", "Other", "Sin etiqueta", "Género desconocido", "Various Artists", "https://ejemplo"})
            verify(Blocks.family(empty).isEmpty(), "Sin género fiable en " + empty);
        String[][] cases = {
            {"0","blues"}, {"(9)", "heavy metal"}, {"(17)", "rock"}, {"17", "rock"}, {"(17)(14)", "rock"},
            {"20", "alternativa"}, {"40", "rock alternativo"}, {"52", "electrónica"}, {"(137)", "heavy metal"},
            {"138", "black metal"}, {"144", "thrash metal"}, {"147", "synthpop"},
            {"(17)Alternative Rock", "rock alternativo"}, {"(12)Trance", "trance"},
            {" HEAVY-METAL ", "heavy metal"}, {"Metal", "heavy metal"}, {"NÜ-METAL", "nu metal"},
            {"Power-Metal", "power metal"}, {"DoomMetal", "doom metal"},
            {"Progressive Metal", "metal progresivo"}, {"Róck alternativo", "rock alternativo"},
            {"Hip-Hop/Rap", "hip hop"}, {"r & b", "R&B"}, {"Drum & Bass", "drum and bass"},
            {"Indie-Pop", "indie pop"}, {"Pop/Rock", "pop rock"}, {"Electronic", "electrónica"},
            {"reggaetón", "reguetón"}, {"Música Clásica", "clásica"}, {"Jazz; Rock", "jazz"},
            {"Unknown|Pop", "pop"}, {"Soul\u0000Jazz", "soul"}, {"Mi estilo", "mi estilo"}
        };
        for (String[] c : cases) {
            String label = Blocks.family(c[0]);
            verify(label.equals(c[1]) && Blocks.family(label).equals(label), "Etiqueta " + c[0] + " > " + label);
        }
    }

    private void inputs() throws Exception {
        verify(Blocks.build(null, null, null, 0, null, null).isEmpty(), "Parámetros ausentes");
        verify(plan(0, "", 42).isEmpty(), "Biblioteca vacía");
        add("a", "Nombre", "Disco", "jazz");
        add("b", "Otro", "", "heavy");
        add("c", "Fuera", "", "heavy");
        overrides.put("a", "metal");
        verify(Blocks.effective("a", tracks, overrides).equals("heavy metal"), "Estilo manual");
        verify(Blocks.effective("b", tracks, null).equals("heavy metal"), "Etiqueta sin intervención");
        List<String> input = Collections.unmodifiableList(Arrays.asList("a", "b", "a", "", null, "ausente"));
        List<Run> runs = Blocks.build(input, tracks, overrides, 1, "HEAVY", null);
        checkCoverage(runs, new HashSet<>(Arrays.asList("a", "b")));
        verify(runs.size() == 1 && runs.get(0).label.equals("heavy metal"), "Se respeta el ajuste manual");
        verify(tracks.get("a").getString("genre").equals("jazz") && input.size() == 6, "Entradas sin modificar");
        runs = Blocks.build(Arrays.asList("a"), tracks, null, 0, null, new Random(0));
        checkCoverage(runs, Collections.singleton("a"));
    }

    private void inference() throws Exception {
        add("1", "La Banda", "Luz", "rock");
        add("2", "la banda", " Luz ", "");
        add("3", "La Banda", "Luz", "");
        add("4", "Otro", "Luz", "");
        add("5", "La Banda", "Sombra", "");
        verify(Blocks.effective("2", tracks, overrides).isEmpty(), "La etiqueta directa no inventa información");
        List<String> selection = Arrays.asList("2", "3", "4", "5");
        List<Run> runs = Blocks.build(selection, tracks, overrides, 4, "rock", new Random(0));
        verify(Blocks.choices(selection,tracks,overrides).get("rock")==2,"El selector incluye la inferencia válida");
        Run first = runs.get(0);
        verify(first.reason.equals("genre") && first.label.equals("rock") && first.ids.size() == 2
                && first.ids.containsAll(Arrays.asList("2", "3")), "Solo mismo artista y disco, también fuera de la selección");
        checkCoverage(runs, new HashSet<>(selection));
        add("6", "La Banda", "Luz", "jazz");
        runs = Blocks.build(Arrays.asList("2", "3"), tracks, overrides, 4, "rock", new Random(0));
        verify(runs.get(0).reason.equals("mix"), "Etiquetas contradictorias impiden inferencias");
        overrides.put("6", "Rock");
        overrides.put("3", "");
        runs = Blocks.build(Arrays.asList("1", "2", "3"), tracks, overrides, 4, "rock", new Random(0));
        verify(runs.get(0).ids.size() == 2 && !runs.get(0).ids.contains("3"), "Una corrección prevalece sobre la inferencia");
    }

    private void noTags() throws Exception {
        add("b", "Dúo", "La ciudad", "");
        add("a", "Dúo", "La ciudad", "");
        tracks.get("a").put("trackNumber", 1);
        tracks.get("b").put("trackNumber", 2);
        add("c", "Grupo", "Uno", "");
        add("d", "Grupo", "Dos", "");
        add("e", "Artista desconocido", "<unknown>", "");
        add("f", "Artista desconocido", "", "");
        add("g", "Uno", "Grandes éxitos", "");
        add("h", "Dos", "Grandes éxitos", "");
        add("i", "Tres", "Viaje en tren", "");
        add("j", "Cuatro", "Viaje en tren", "");
        List<Run> runs = plan(5, "", 20);
        checkCoverage(runs, tracks.keySet());
        verify(runs.size() == 2, "Una mezcla variada sin inventar estilos");
        for (Run run : runs) {
            verify(run.reason.equals("mix") && run.label.equals("mezcla libre"), "Ninguna discografía como tanda");
            verify(!run.ids.contains("a") || !run.ids.contains("b"), "Repartir álbumes de una misma banda");
            verify(!run.ids.contains("c") || !run.ids.contains("d"), "Repartir diferentes discos de una misma banda");
        }
        verify(Blocks.choices(ids(),tracks,overrides).isEmpty(), "Sin estilos ficticios");
    }

    private List<String> ids(){return new ArrayList<>(tracks.keySet());}

    private List<Run> named(int size, String wanted, int seed, String mode) {
        return Blocks.build(ids(), tracks, overrides, size, wanted, new Random(seed), mode);
    }

    private void styles() throws Exception {
        add("1", "A", "", "heavy metal");
        add("3", "A", "", "power metal");
        add("4", "B", "", "Power Metal");
        List<Run> combined = plan(3, "Heavy", 0);
        verify(combined.size() == 1 && combined.get(0).ids.size() == 3 && combined.get(0).ids.get(0).equals("1"),
                "Un solo heavy puede abrir con otros dos power metal");
        verify(plan(3, "power metal", 0).get(0).label.equals("power metal"), "Prioridad del subestilo pedido");
        add("2", "B", "", "thrash metal");
        add("5", "C", "", "Disco");
        add("6", "D", "", "Disco");
        add("7", "E", "", "Flamenco");
        Map<String,Integer> labels=Blocks.choices(ids(),tracks,overrides);
        verify(labels.size()==3 && labels.get("heavy metal")==4 && labels.get("power metal")==2 &&
                labels.get("disco")==2,"Conteos de variantes, categorías y pistas sueltas");
        for (int seed = 0; seed < 100; seed++) {
            List<Run> runs = plan(3, "Heavy", seed);
            checkCoverage(runs, tracks.keySet());
            verify(runs.get(0).label.equals("heavy metal") && runs.get(0).ids.get(0).equals("1"),
                    "Prioridad manual y parentesco entre subestilos");
            List<Run> auto=plan(3,"",seed);
            for (Run run : auto) if (run.ids.contains("3")) verify(run.label.equals("power metal") && run.ids.contains("4"),
                    "Conservar el subestilo concreto si tiene suficientes pistas");
            verify(plan(3, "Power Metal", seed).get(0).label.equals("power metal"), "Subestilo solicitado");
            verify(plan(0, "flamenco", seed).get(0).ids.get(0).equals("7"), "Estilo solicitado con un solo tema");
        }
    }

    private void related() throws Exception {
        add("a","A","","Power metal");
        add("b","B","","thrash metal");
        add("c","C","","tech house");
        add("d","D","","techno");
        Map<String,Integer> choices=Blocks.choices(ids(),tracks,null,"blend");
        verify(choices.size()==2 && choices.get("heavy metal")==2 && choices.get("electrónica")==2,
                "Familias amplias disponibles aunque cada etiqueta solo tenga un tema");
        for(String category:choices.keySet()){
            List<Run> runs=named(4,category,42,"blend");
            verify(runs.get(0).label.equals(category) && runs.get(0).ids.size()==2,"Abrir con la familia elegida");
            checkCoverage(runs,tracks.keySet());
        }
        add("e","A","","Power metal");
        add("f","B","","thrash metal");
        for(Run run:plan(4,"",21))if(run.ids.contains("a"))
            verify(run.label.equals("heavy metal") && run.ids.size()==4, "Cruzar subgéneros para reunir varios artistas");
    }

    private void acoustic() throws Exception {
        String easy="ritmo tranquilo", loud="ritmo intenso", med="medio tiempo";
        for(int i=1;i<=8;i++){
            String genre=i<3?"indie":i<5?"funk":i<7?"jazz":"";
            String artist=i<3?"A":i<5?"B":i==5?"C":i==6?"D":"Otro";
            add(""+i,artist,"Disco "+artist,genre);
            tracks.get(""+i).put("pulse",i<=2?easy:i==3?loud:i==4?easy:i<=6?med:i==7?loud:"");
        }
        Map<String,Integer> labels=Blocks.choices(ids(),tracks,overrides,"energy");
        verify(labels.size()==3 && labels.get(easy)==3 && labels.get(loud)==2 && labels.get(med)==2,
                "Cantidad real por nivel de energía");
        for(int seed=1;seed<25;seed++){
            List<Run> energy=named(3,loud,seed,"energy");
            verify(energy.get(0).reason.equals("pulse") && energy.get(0).label.equals(loud),
                    "Pulso prioritario sin usar etiquetas");
            checkCoverage(energy,tracks.keySet());
            for(Run run:energy)for(String id:run.ids) {
                if(id.equals("8"))verify(run.reason.equals("mix"),"El perfil ausente no se inventa");
                else verify(run.reason.equals("pulse") && run.label.equals(tracks.get(id).getString("pulse")),
                        "Perfiles homogéneos sin fingir géneros");
            }
            List<Run> blend=named(3,"",seed,"blend");
            checkCoverage(blend,tracks.keySet());
            for(Run run:blend){
                if(run.ids.contains("1"))verify(run.label.equals(easy) && run.ids.contains("4"),
                        "Variar intérprete con el mismo pulso en vez de monográfico");
                if(run.ids.contains("3"))verify(run.label.equals(loud) && run.ids.contains("7"),
                        "Rescatar tema sin etiqueta por pulso compatible");
                if(run.ids.contains("5"))verify(run.reason.equals("genre") && run.label.equals("jazz") && run.ids.contains("6"),
                        "Prioridad del estilo con artistas variados");
            }
            List<Run> chosen=named(3,"indie",seed,"blend");
            verify(chosen.get(0).label.equals("indie") && chosen.get(0).ids.containsAll(Arrays.asList("1","2")),
                    "El estilo elegido expresamente prevalece sobre la energía");
            for(Run run:plan(3,"",seed))verify(!run.reason.equals("pulse"),"No usar el pulso en modo estilo");
        }
        tracks.get("1").put("pulse","jazz");
        tracks.get("2").put("pulse","jazz");
        for(Run run:named(4,"jazz",1,"energy"))verify(!run.label.equals("jazz"),"Un texto ajeno no es un pulso");
    }

    private void diversity() throws Exception {
        // En 8 tandas de 4 caben los cuatro artistas, incluso con metadatos de un disco entero.
        for(int i=0;i<32;i++)add(""+i,"Artista "+i/8,"Disco "+i/8,"");
        for(int seed=1;seed<=20;seed++){
            String last="";
            for(Run run:plan(4,"",seed)){
                Set<String> names=new HashSet<>();
                for(String id:run.ids){
                    String artist=tracks.get(id).getString("artist");
                    verify(!artist.equals(last),"Sin empalme repetido");
                    names.add(artist);last=artist;
                }
                verify(run.ids.size()==4 && names.size()==4,"Cada tanda cuenta con cuatro artistas");
            }
        }
        // Un artista domina el inventario pero quedan cinco invitados para repartir.
        tracks.clear();
        for(int i=0;i<20;i++)add(""+i,i<15?"Principal":"Extra "+i,"","rock");
        for(Run run:plan(4,"",23)){
            int guestCount=0;
            for(String id:run.ids)if(!tracks.get(id).getString("artist").equals("Principal"))guestCount++;
            verify(guestCount==1,"No agotar pronto a los artistas menos representados");
        }
    }

    private void rotation() throws Exception {
        String[] genres = {"Rock", "Pop", "Jazz"};
        for (int i = 0; i < 36; i++) add("id" + i, "Artista " + i % 2, "Álbum", genres[i % 3]);
        Set<String> starts = new HashSet<>();
        for (int seed = 1; seed <= 30; seed++) {
            List<Run> runs = plan(3, "", seed);
            checkCoverage(runs, tracks.keySet());
            starts.add(runs.get(0).label);
            String previous = "", artist = "";
            for (Run run : runs) {
                verify(!run.label.equals(previous) && run.ids.size() == 3, "Rotación y tamaño fijo");
                previous = run.label;
                for (String id : run.ids) {
                    verify(Blocks.effective(id, tracks, overrides).equals(run.label), "Estilo anunciado");
                    String next = tracks.get(id).getString("artist");
                    verify(!next.equals(artist), "Alternar artistas");
                    artist = next;
                }
            }
        }
        verify(starts.size() == genres.length, "Otro día puede empezar con cualquier estilo");
        verify(flatten(plan(0, "", 23)).equals(flatten(plan(0, "", 23))), "Semilla reproducible");
    }

    private void lengths() throws Exception {
        Set<Integer> lengths = new HashSet<>();
        for (int n = 1; n <= 49; n++) {
            add(String.valueOf(n), "Grupo", "", "punk");
            for (int size : new int[]{0, 2, 3, 4, 5, 6, 9}) {
                List<Run> runs = plan(size, "", n * 3);
                checkCoverage(runs, tracks.keySet());
                for (Run run : runs) {
                    int count = run.ids.size();
                    if (size == 0 && n > 1) lengths.add(count);
                    verify((count >= 2 || n == 1) && count <= (size == 0 ? 5 : 6), "Reparto sin pistas sueltas");
                    if (size >= 2 && n % size == 0 && size <= 6) verify(count == size, "Ajuste exacto posible");
                }
            }
        }
        verify(lengths.size() == 4, "El modo variable utiliza todo el intervalo");
    }

    private void mixedLibraries() throws Exception {
        String[] genres={"","rock","classic rock","drum & bass","house","new metal","power metal","jazz","heavy","swing","funk","electronic","17","(9)"};
        String[] profiles={"","ritmo tranquilo","medio tiempo","ritmo intenso"};
        Random r=new Random(98765);
        for(int round=0;round<240;round++){
            tracks.clear();overrides.clear();
            int n=1+r.nextInt(125),artists=1+r.nextInt(10);
            for(int i=0;i<n;i++){
                String id="p"+i;
                add(id, "Artista "+r.nextInt(artists), "Disco "+r.nextInt(10), genres[r.nextInt(genres.length)]);
                if(r.nextInt(10)==0)overrides.put(id,genres[r.nextInt(genres.length)]);
                tracks.get(id).put("pulse",profiles[r.nextInt(profiles.length)]);
            }
            for(String mode:new String[]{"energy","style","blend"}){
                Map<String,Integer> choices=Blocks.choices(ids(),tracks,overrides,mode);
                List<String> options=new ArrayList<>(choices.keySet());
                String wanted=options.isEmpty() || r.nextInt(3)==0?"":options.get(r.nextInt(options.size()));
                int size=r.nextInt(7);
                List<Run> runs=named(size,wanted,round,mode);
                checkCoverage(runs,tracks.keySet());
                if(!wanted.isEmpty())verify(runs.get(0).label.equals(wanted),"Selector y tanda coinciden en "+mode);
                for(Run run:runs){
                    verify(!run.ids.isEmpty() && run.ids.size()<=(size==0?5:6), "Longitud de tanda dentro del límite");
                    verify(run.reason.equals("mix") || run.reason.equals("genre") || run.reason.equals("pulse"),
                        "Categorías sin intérpretes ni álbumes");
                    for(String id:run.ids){
                        if(run.reason.equals("pulse"))verify(run.label.equals(tracks.get(id).optString("pulse")),"Energía coherente");
                        if(run.reason.equals("genre")){
                            String direct=Blocks.effective(id,tracks,overrides);
                            verify(direct.isEmpty() || direct.equals(run.label) || Blocks.parent(direct).equals(run.label),
                                    "Estilo coherente");
                        }
                    }
                }
            }
        }
    }

    private void library() throws Exception {
        String[] genres = {"rock", "heavy", "Indie", "Pop", "Electronic", "Techno", "", "Jazz"};
        for (int i = 0; i < 5000; i++)
            add("id" + i, "Artista " + i % 173, "Álbum " + i / 11, genres[i % genres.length]);
        long start = System.nanoTime();
        List<Run> runs = plan(0, "metal", 42);
        checkCoverage(runs, tracks.keySet());
        verify(runs.get(0).label.equals("heavy metal"), "Arranque en el estilo elegido");
        for (Run run : runs) verify(run.ids.size() >= 2 && run.ids.size() <= 5, "Tamaño en biblioteca grande");
        System.out.println("5.000 pistas y " + runs.size() + " tandas en " + (System.nanoTime() - start) / 1000000 + " ms.");
    }

    public static void main(String[] args) throws Exception {
        tags();
        new TestBlocks().inputs();
        new TestBlocks().inference();
        new TestBlocks().noTags();
        new TestBlocks().styles();
        new TestBlocks().related();
        new TestBlocks().acoustic();
        new TestBlocks().diversity();
        new TestBlocks().rotation();
        new TestBlocks().lengths();
        new TestBlocks().mixedLibraries();
        new TestBlocks().library();
        System.out.println("OK · " + checks + " comprobaciones de tandas musicales.");
    }
}
