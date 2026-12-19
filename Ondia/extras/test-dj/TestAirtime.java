package es.ivsu.ondia;

/** Secuencias recibidas del motor TTS y del reproductor. No requiere permiso de ventanas. */
public class TestAirtime {
    static int checks;
    static void check(boolean ok,String name){if(!ok)throw new AssertionError(name);checks++;}
    public static void main(String[] args){
        RadioDJ.Feedback f=new RadioDJ.Feedback();
        check(f.forSpot("auto",false).equals("auto"),"Al principio no hay señal");
        f.end(false);
        check(f.forSpot("auto",false).equals("short"),"Entrada automática después de cortar al DJ");
        check(f.forSpot("auto",true).equals("auto"),"No penalizar una petición manual");
        check(f.forSpot("long",false).equals("long"),"Preferencia expresa del oyente");
        check(f.forSpot("short",false).equals("short"),"Respetar la opción de cuñas");
        f.end(true);
        check(f.forSpot("auto",false).equals("auto"),"No encadenar la reacción");
        f.end(false);f.reset();
        check(f.forSpot("auto",false).equals("auto"),"No trasladar a otra sesión");
        RadioDJ.Policy policy=new RadioDJ.Policy(new java.util.Random(1));
        policy.configure("fixed",3,1,1,true);
        RadioDJ.Song song=new RadioDJ.Song(new org.json.JSONObject());
        RadioDJ.Song[] path={song,song,song,song};
        policy.add(125000);policy.heard(125000);
        check(policy.nextIndex(song,path)==2,"Proyectar la canción que abre la siguiente entrada");
        check(policy.since==1 && policy.played==1 && policy.duration==125000,"La previsión no consume la escucha");
        check(!policy.due(song,song),"No contar saltos rápidos");
        policy.add(135000);
        check(policy.nextIndex(song,path)==1,"Reducir la distancia al avanzar");
        policy.add(225000);
        check(policy.nextIndex(song,path)==0 && policy.due(song,song),"Entrada lista para el próximo cambio");
        check(policy.nextIndex(song,new RadioDJ.Song[0])==-1,"Fin de la cola");
        check(NowCard.time(0).equals("0:00"),"Inicio");
        check(NowCard.time(-1).equals("0:00"),"Fuera de rango");
        check(NowCard.time(1027000).equals("17:07"),"Posición de referencia");
        check(NowCard.time(3903000).equals("1:05:03"),"Disco de más de una hora");
        check(NowCard.time(3599999).equals("59:59"),"Cambio de formato");
        System.out.println("OK · "+checks+" comprobaciones de continuidad, locuciones y controles.");
    }
}
