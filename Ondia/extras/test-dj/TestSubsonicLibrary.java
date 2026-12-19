package es.ivsu.ondia;

import java.io.IOException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import org.json.JSONObject;

/** Servidores simulados, sin red ni credenciales. */
public class TestSubsonicLibrary {
    private static int checks;
    private static void verify(boolean ok, String label) {
        ++checks;
        if (!ok) throw new AssertionError(label);
    }

    private static JSONObject json(String data) {
        try { return new JSONObject(data); }
        catch (Exception e) { throw new AssertionError(e); }
    }

    private static String param(String[] params, String key) {
        for (int i = 0; i < params.length; i += 2)
            if (key.equals(params[i])) return params[i + 1];
        throw new AssertionError("Falta " + key);
    }

    private static void fails(SubsonicLibrary.Source source, String error) {
        try {
            SubsonicLibrary.scan("test", source, null);
            throw new AssertionError("Se entregó un catálogo incompleto");
        } catch (IOException expected) {
            verify(expected.getMessage().contains(error), "Error inesperado: " + expected);
        }
    }

    private static void music() throws Exception {
        SubsonicLibrary.Source nextcloud = (method, p) -> {
            verify("search3".equals(method), "Búsqueda Nextcloud");
            verify(param(p, "query").isEmpty(), "Consulta vacía pero presente");
            verify("0".equals(param(p, "artistCount")) && "0".equals(param(p, "albumCount")), "Solo canciones");
            switch (param(p, "songOffset")) {
                case "0":
                    return json("{searchResult3:{artist:[],album:[],song:["
                        + "{id:'track-12',title:'Un día',artist:'Niña',album:'Este',duration:181.25,year:'2017',"
                        + "track:'04/11',genre:'Rock',bpm:128,coverArt:'album-45',path:'/privado',stream:'privado'},"
                        + "{id:'track-13',title:'Otra',genre:null,coverArt:null,artist:null,duration:-1}]}}");
                case "2":
                    return json("{searchResult3:{song:[{id:'track-13'},{id:'track-14',isVideo:true},"
                        + "{id:'track-15',genres:[{name:'Soul'}],artists:[{name:'Nina'}]}]}}");
                case "5": return json("{searchResult3:{song:[]}}");
                default: throw new AssertionError("Paginación");
            }
        };
        List<Integer> counts = new ArrayList<>();
        Map<String, JSONObject> songs = SubsonicLibrary.scan("a", nextcloud, counts::add);
        verify(counts.equals(Arrays.asList(2, 3)), "Progreso sin duplicados ni vídeos");
        JSONObject[] tracks = songs.values().toArray(new JSONObject[0]);
        JSONObject first = tracks[0], second = tracks[1], third = tracks[2];
        verify(songs.size() == 3 && songs.containsKey(first.getString("id")), "Claves por canción");
        verify(first.getString("id").matches("s[0-9a-f]{32}"), "Clave local segura");
        verify("subsonic".equals(first.getString("src")) && "a".equals(first.getString("scope"))
            && "track-12".equals(first.getString("subId")), "Origen y vínculo");
        verify("Un día".equals(first.getString("title")) && "Niña".equals(first.getString("artist"))
            && "Este".equals(first.getString("album")), "Etiquetas");
        verify("album-45".equals(first.getString("cover")) && first.getInt("duration") == 181250, "Portada y milisegundos");
        verify(first.getInt("year") == 2017 && first.getInt("trackNumber") == 4 && first.getInt("bpm") == 128, "Números");
        verify(!first.toString().contains("privado"), "No guarda rutas ni enlaces");
        verify(second.getString("artist").isEmpty() && second.getString("cover").isEmpty() &&
            second.getString("genre").isEmpty() && second.getInt("duration") == 0, "Nulos y duración negativa");
        verify("Nina".equals(third.getString("artist")) && "Soul".equals(third.getString("genre")), "OpenSubsonic");
        verify(songs.keySet().equals(SubsonicLibrary.scan("a", nextcloud, null).keySet()), "Mismas claves al sincronizar");
        verify(!songs.keySet().equals(SubsonicLibrary.scan("b", nextcloud, null).keySet()), "Aislamiento de cuentas");
    }

    private static void pagination() throws Exception {
        List<Integer> starts = new ArrayList<>(), counts = new ArrayList<>();
        Map<String, JSONObject> songs = SubsonicLibrary.scan("a", (m, p) -> {
            int offset = Integer.parseInt(param(p, "songOffset"));
            int size = Math.min(200, Integer.parseInt(param(p, "songCount")));
            starts.add(offset);
            StringBuilder rows = new StringBuilder("{searchResult3:{song:[");
            for (int i = offset; i < Math.min(offset + size, 1037); i++) {
                if (i != offset) rows.append(',');
                rows.append("{id:").append(i).append(",title:'Intro'}");
            }
            return json(rows.append("]}}").toString());
        }, counts::add);
        verify(songs.size() == 1037, "Conserva temas con igual título y distinto ID");
        verify(starts.equals(Arrays.asList(0, 200, 400, 600, 800, 1000, 1037)), "Límite inferior en servidor");
        verify(counts.get(counts.size() - 1) == 1037, "Progreso final");
    }

    private static void alternatives() throws Exception {
        Map<String, JSONObject> wildcard = SubsonicLibrary.scan("a", (m, p) -> {
            verify(m.equals("search3"), "Comodín");
            if (param(p, "query").isEmpty()) throw new SubsonicClient.Failure(10, "query");
            verify(param(p, "query").equals("*"), "Segunda consulta");
            return param(p, "songOffset").equals("0")
                ? json("{searchResult3:{song:{id:'mi id+1/2',title:'Luna'}}}") : json("{searchResult3:{}}");
        }, null);
        verify(wildcard.size() == 1 && "mi id+1/2".equals(wildcard.values().iterator().next().getString("subId")),
            "El ID remoto no se modifica");

        Map<String, JSONObject> albums = SubsonicLibrary.scan("a", (m, p) -> {
            if (m.equals("search3")) return json("{searchResult3:null}");
            if (m.equals("getAlbumList2")) {
                verify("alphabeticalByName".equals(param(p, "type")), "Orden estable");
                return param(p, "offset").equals("0") ? json("{albumList2:{album:[{id:7,songCount:1}]}}")
                    : json("{albumList2:[]}");
            }
            verify(m.equals("getAlbum") && "7".equals(param(p, "id")), "Álbum por identificador");
            return json("{album:{name:'Todo',artist:'Uno',coverArt:7,genre:'Jazz',year:1999,song:[{id:8}]}}");
        }, null);
        JSONObject song = albums.values().iterator().next();
        verify(song.getString("album").equals("Todo") && song.getString("cover").equals("7")
            && song.getString("genre").equals("Jazz") && song.getInt("year") == 1999, "Datos del álbum");

        List<String> dirs = new ArrayList<>();
        Map<String, JSONObject> folders = SubsonicLibrary.scan("a", (m, p) -> {
            if (m.equals("search3") || m.equals("getAlbumList2")) throw new SubsonicClient.Failure(70, "No disponible");
            if (m.equals("getIndexes"))
                return json("{indexes:{index:[{artist:[{id:1}]}],shortcut:[{id:1},{id:2}],child:[{id:'root'}]}}");
            verify(m.equals("getMusicDirectory"), "Explora directorios");
            String id = param(p, "id");
            verify(!dirs.contains(id), "No repite directorio");
            dirs.add(id);
            if ("1".equals(id)) return json("{directory:{child:[{id:3,isDir:true},{id:9}]}}");
            if ("2".equals(id)) return json("{directory:{}}");
            return json("{directory:{child:[{id:1,isDir:true},{id:10},{id:'root'}]}}");
        }, null);
        verify(folders.size() == 3 && dirs.equals(Arrays.asList("1", "2", "3")), "Raíz, subcarpetas y ciclos");
    }

    private static void errors() {
        fails((m,p) -> { throw new SubsonicClient.Failure(40, "Credenciales"); }, "Credenciales");
        fails((m,p) -> { throw new IOException("Sin conexión"); }, "Sin conexión");
        fails((m,p) -> json("{searchResult3:{},albumList2:{},indexes:{}}"), "no ha devuelto canciones");
        fails((m,p) -> {
            if ("0".equals(param(p, "songOffset"))) return json("{searchResult3:{song:[{id:1}]}}");
            throw new SubsonicClient.Failure(70, "Segundo lote");
        }, "Segundo lote");
        fails((m,p) -> json("{searchResult3:{song:[{id:1}]}}"), "repetido");
        fails((m,p) -> json("{searchResult3:{song:[{title:'Sin ID'}]}}"), "identificador");
        fails((m,p) -> json("{searchResult3:{song:'incompleto'}}"), "formato");
        fails((m,p) -> {
            if ("search3".equals(m)) return json("{searchResult3:{}}");
            if ("getAlbumList2".equals(m)) return json("{albumList2:{album:[{id:'a',songCount:3}]}}");
            return json("{album:{song:[{id:'c'}]}}");
        }, "incompleto");
        fails(new SubsonicLibrary.Source() {
            public JSONObject call(String m, String... p) { throw new AssertionError("Lectura cancelada"); }
            public void check() throws IOException { throw new IOException("Cancelada"); }
        }, "Cancelada");
    }

    public static void main(String[] args) throws Exception {
        music();
        pagination();
        alternatives();
        errors();
        System.out.println("SubsonicLibrary OK (" + checks + ")");
    }
}
