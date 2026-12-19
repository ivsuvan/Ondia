package es.ivsu.ondia;

import org.json.JSONObject;
import es.ivsu.ondia.LivePlay.Frame;
import es.ivsu.ondia.LivePlay.Cadence;

/** Simula señales de sesión. La promoción real depende de Android y de su fabricante. */
public class TestLivePlay {
    static int checks;
    static void verify(boolean ok,String message){
        if(!ok)throw new AssertionError(message);
        checks++;
    }

    static JSONObject song()throws Exception{
        return new JSONObject().put("id","p1").put("title","Kilómetro azul").put("artist","Doble Prisma");
    }
    static Frame frame(int position)throws Exception{
        return new Frame(false,false,song(),null,position,200000,1f);
    }

    static void devices(){
        // El parámetro puede venir de Build.MANUFACTURER o de Build.BRAND.
        for(String brand:new String[]{"vivo","Vivo"," VIVO ","vivo Mobile Communication Co., Ltd.","iQOO","iqoo "}) {
            verify(LivePlay.systemPlayer(brand,"otro"),"Fabricante reconocido "+brand);
            verify(LivePlay.systemPlayer("BBK",brand),"Marca reconocida "+brand);
        }
        for(String other:new String[]{"",null,"Samsung","OPPO","OnePlus","Google","Xiaomi","Redmi","POCO","vivosmart","InVivo","iQooish"}){
            verify(!LivePlay.systemPlayer(other,other),"Mantener la actividad opcional en otros fabricantes");
        }
        verify(LivePlay.systemPlayer(null,"vivo")&&LivePlay.systemPlayer("iQOO",null),"Información parcial");
        for(String old:new String[]{null,"","old","live"}){
            verify("live".equals(LivePlay.resolveMode(old,true)),"Modo por defecto con actividades");
            verify("card".equals(LivePlay.resolveMode(old,false)),"Modo por defecto en Android anterior");
        }
        verify("card".equals(LivePlay.resolveMode("legacy",false)),"Compatibilidad requiere actividades");
        for(String mode:new String[]{"live","card","legacy","system"})
            verify(mode.equals(LivePlay.resolveMode(mode,true)),"Mantener el modo seleccionado");
    }

    static void states(){
        String[] statuses={"unsupported","permission","notifications","promotion","channel",
                "demoted","pending","active","idle"};
        for(int i=0;i<statuses.length;i++){
            String reason=LivePlay.reason(i>0,i>1,i>2,i>3,i>4,i==5?"demoted":"",i==6||i==7,i==7);
            verify(reason.equals(statuses[i]),"Estado "+statuses[i]);
        }
        verify(LivePlay.lost(false,0).equals("rejected"),"Sin promoción inicial");
        verify(LivePlay.lost(false,-1).equals("rejected"),"Rechazo del sistema");
        verify(LivePlay.lost(true,0).equals("demoted"),"Vuelta a notificación simple");
        verify(LivePlay.lost(true,-1).equals("dismissed"),"Descarte");
    }

    static void frames()throws Exception{
        JSONObject block=new JSONObject().put("label","Heavy metal").put("number",2).put("count",4);
        Frame f=new Frame(false,false,song(),block,150000,240000,1.5f);
        verify(f.title.equals("Kilómetro azul") && f.text.equals("Doble Prisma"),"Metadatos");
        verify(f.detail.equals("Heavy metal · 2/4 · 1,5×"),"Tanda y velocidad");
        verify(f.caption().equals("4:00 · Heavy metal · 2/4 · 1,5×"),"Duración total y tanda");
        verify(f.timed && f.remaining==60000L && f.progress==625 && f.chip.isEmpty(),"Tiempo restante real");
        Frame dj=new Frame(true,true,song(),block,150000,240000,1f);
        verify(!dj.timed && dj.chip.equals("DJ") && dj.text.contains("Kilómetro azul"),"Micrófono");
        Frame wait=new Frame(false,true,song(),null,200,23000,1f);
        verify(!wait.timed && wait.chip.length()<7 && wait.text.contains("Preparando"),"Esperando audio");
        Frame empty=new Frame(false,false,new JSONObject().put("title","  ").put("artist","<unknown>"),block,100,0,1f);
        verify(!empty.timed && empty.chip.equals("2/4") && !empty.title.isEmpty(),"Duración desconocida");
        Frame broken=new Frame(false,false,song(),null,-700,Integer.MAX_VALUE,Float.NaN);
        verify(broken.progress==0 && broken.remaining==Integer.MAX_VALUE,"Valores no válidos");
        Frame longSong=new Frame(false,false,song(),null,2000000000,Integer.MAX_VALUE,.5f);
        verify(longSong.progress>900 && longSong.progress<1000 && longSong.remaining==294967294L,"Sin desbordamiento");
        Frame past=new Frame(false,false,song(),null,200003,200000,1f);
        verify(past.remaining==0 && past.progress==1000,"Cola de la canción");
    }

    static void cadence()throws Exception{
        Cadence c=new Cadence();
        int posts=0;
        for(int t=0;t<200000;t+=450){
            Frame f=frame(t);
            if(c.due(f,t)){
                c.record(f,t);posts++;
            }
        }
        verify(posts>=18 && posts<=20,"Unas veinte actualizaciones en doscientos segundos");
        c.reset();
        Frame loading=new Frame(false,true,song(),null,0,200000,1f);
        verify(!c.due(loading,0) && !c.due(loading,900),"No emitir cargas transitorias");
        verify(c.due(loading,1400),"Mostrar espera duradera");
        c.record(loading,1400);
        verify(!c.due(frame(0),1430),"Agrupar cambios consecutivos");
        verify(c.due(frame(900),2500),"Paso al tema");
        c.record(frame(900),2500);
        verify(c.due(frame(120000),4000),"Actualizar al adelantar manualmente");
        c.record(frame(120000),4000);
        verify(!c.due(frame(120000),7000),"Sin inundar la barra si se detiene el flujo");
        Frame dj=new Frame(true,false,song(),null,120000,200000,1f);
        verify(c.due(dj,7200),"DJ solicitado");
        c.record(dj,7200);
        verify(!c.due(dj,16300) && c.due(frame(120000),18300),"Retoma tras locución");
        c.reset();
        verify(c.due(frame(123000),18500),"Reanudar después de pausa");
        c.record(frame(0),20000);
        verify(!c.due(frame(899),20899,true),"Combinar cambios de portada cercanos");
        verify(c.due(frame(900),20900,true),"Publicar la portada tardía sin esperar un ciclo");
        c.record(frame(900),20900);
        verify(!c.due(frame(2800),22800,false),"Sin trabajo extra cuando se mantiene la portada");
    }

    public static void main(String[] args)throws Exception{
        devices();states();frames();cadence();
        for(int sdk:new int[]{26,35,36,37})for(boolean permit:new boolean[]{false,true}){
            JSONObject o=new JSONObject().put("floating",true).put("chip",false).put("bed",15);
            verify(LivePlay.migrate(o,sdk,permit),"Actualizar opción retirada");
            verify(!o.has("floating") && o.getInt("bed")==15,"Eliminar selección antigua y preservar el resto");
            verify(o.getBoolean("chip")== (sdk>=36 && permit),"Activar solo si es compatible y hay permiso");
            verify(!LivePlay.migrate(o,sdk,permit),"Migración única");
            JSONObject keep=new JSONObject().put("floating",false).put("chip",true);
            LivePlay.migrate(keep,sdk,permit);
            verify(keep.getBoolean("chip"),"Conservar actividad elegida");
            JSONObject off=new JSONObject().put("floating",false).put("chip",false);
            LivePlay.migrate(off,sdk,permit);
            verify(!off.getBoolean("chip"),"Conservar preferencia desactivada");
        }
        float[] colors=new float[36];
        verify(CoverColors.dominant(colors)[2]==0,"Paleta neutra sin portada");
        colors[35]=12;colors[0]=10;colors[14]=6;
        int[] pair=CoverColors.dominant(colors);
        verify(pair[0]==355 && pair[1]==145 && pair[2]==1,"Dos tonos distintos sin duplicar el rojo");
        System.out.println("OK · "+checks+" comprobaciones de seguimiento en directo.");
    }
}

