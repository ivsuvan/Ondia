package es.ivsu.ondia;

import com.sun.net.httpserver.HttpServer;
import java.io.*;
import java.net.*;
import java.nio.file.Files;
import java.util.Arrays;
import java.util.Queue;
import java.util.Random;
import java.util.concurrent.ConcurrentLinkedQueue;
import static java.nio.charset.StandardCharsets.UTF_8;
import org.json.JSONObject;

/** JVM: dos servidores de prueba en loopback, disco privado temporal y ningún servicio de pago. */
public final class TestTripFiles {
    private static int n;
    private static final String SECRET="clave-privada-de-prueba";
    private static final String ROOT="/nextcloud/index.php/apps/music/subsonic";
    private static void check(boolean ok,String msg){if(!ok)throw new AssertionError(msg);n++;}
    private interface Checked {void run()throws Exception;}
    private static void reject(Checked command)throws Exception{
        try{command.run();throw new AssertionError("Se esperaba un error.");}
        catch(IOException rejected){check(!rejected.toString().contains(SECRET),"privacidad");}
    }
    private static long save(File target,SubsonicReader.Source source)throws IOException{
        try(SubsonicReader reader=new SubsonicReader(source,null)){
            return TripFiles.copy(target,null,reader,-1);
        }
    }
    private static void clear(File file){
        if(!Files.isSymbolicLink(file.toPath()) && file.isDirectory())
            for(File child:file.listFiles())clear(child);
        file.delete();
    }
    public static void main(String[] args)throws Exception{
        File root=Files.createTempDirectory("Ondia viajes á #").toFile();
        HttpServer http=HttpServer.create(new InetSocketAddress("127.0.0.1",0),0);
        String url="http://127.0.0.1:"+http.getAddress().getPort();
        byte[] source=new byte[1_256_182];
        new Random(342).nextBytes(source);
        source[0]='I';source[1]='D';source[2]='3';
        Queue<String> logs=new ConcurrentLinkedQueue<>();
        http.createContext("/",x->{
            try{
                String range=x.getRequestHeaders().getFirst("Range");
                String path=x.getRequestURI().getPath();
                boolean sub=path.startsWith(ROOT);
                String query=x.getRequestURI().getQuery();
                String auth=x.getRequestHeaders().getFirst("Authorization");
                if(sub && path.endsWith("/rest/stream.view") && query.contains("format=raw") && query.contains("id=998")
                    && query.contains("&t=") && !query.contains(SECRET) && auth==null)logs.add("sub");
                else if(path.startsWith("/v1/audio/") && ("Bearer "+SECRET).equals(auth) && query==null)logs.add("remote");
                else logs.add("unexpected");
                if(path.endsWith("bad")){
                    x.getResponseHeaders().set("Content-Type","application/octet-stream");
                    byte[] message=("  {\"error\":\""+SECRET+"\"}").getBytes(UTF_8);
                    x.sendResponseHeaders(200,message.length);
                    x.getResponseBody().write(message);
                }else if(path.endsWith("redirect")){
                    x.getResponseHeaders().set("Location",url+"/v1/audio/other");
                    x.sendResponseHeaders(301,-1);
                }else if(sub){
                    int first=Integer.parseInt(range.substring(6,range.length()-1));
                    int count=Math.min(242_730,source.length-first);
                    x.getResponseHeaders().set("Content-Type","audio/mpeg");
                    x.getResponseHeaders().set("Content-Range","bytes "+first+"-"+(first+count-1)+"/"+source.length);
                    x.sendResponseHeaders(206,count);
                    x.getResponseBody().write(source,first,count);
                }else{
                    // Respuesta 200 de tamaño desconocido, sin rangos.
                    x.getResponseHeaders().set("Content-Type","audio/mpeg");
                    x.sendResponseHeaders(200,0);
                    x.getResponseBody().write(source);
                }
            }finally{x.close();}
        });
        http.start();
        try{
            SubsonicClient server=new SubsonicClient(url+ROOT,"","token","ejemplo",SECRET);
            JSONObject song=new JSONObject().put("id","sabc").put("src","subsonic").put("scope",server.scope())
                .put("subId","998").put("title","Viaje").put("artist","Grupo de prueba").put("album","Prueba")
                .put("token",SECRET).put("url",url).put("cover",SECRET).put("uri",SECRET).put("duration",100);
            File dir=new File(root,"viaje.part");
            check(dir.mkdir(),"carpeta");
            File audio=new File(dir,"m0.audio");
            check(save(audio,TripFiles.source(song,url,SECRET,server.copy()))==source.length,"descarga Subsonic completa");
            check(Arrays.equals(source,Files.readAllBytes(audio.toPath())),"bytes íntegros al reanudar");
            check(logs.size()>1,"varios rangos");
            while(!logs.isEmpty())check("sub".equals(logs.poll()),"cuentas aisladas");
            reject(()->TripFiles.source(song,url,SECRET,new SubsonicClient(url+ROOT,"","token","otro",SECRET)));
            reject(()->TripFiles.source(song,url,SECRET,null));
            String prefix="r"+Integer.toHexString(url.hashCode())+"_";
            for(String key:new String[]{"ok","bad","redirect"}){
                JSONObject remote=new JSONObject().put("id",prefix+key).put("src","remote").put("stream","/v1/audio/"+key);
                File f=new File(dir,key+".audio");
                SubsonicReader.Source from=TripFiles.source(remote,url,SECRET,server);
                if(key.equals("ok")){
                    check(save(f,from)==source.length,"Ondia sin Content-Length");
                    check(Arrays.equals(source,Files.readAllBytes(f.toPath())),"bytes Ondia");
                }else{
                    reject(()->save(f,from));
                    check(!f.exists(),"sin archivos de error");
                }
                check(logs.size()==1&&"remote".equals(logs.poll()),"sin redirecciones ni credenciales cruzadas");
                reject(()->TripFiles.source(remote,url+"/otra",SECRET,server));
            }

            // A partir de aquí no hay un servidor disponible.
            http.stop(0);http=null;
            File local=new File(dir,"m1.audio");
            reject(()->TripFiles.copy(local,new ByteArrayInputStream(source),null,source.length+1));
            reject(()->TripFiles.copy(local,new ByteArrayInputStream(source),null,source.length-1));
            reject(()->TripFiles.copy(local,new ByteArrayInputStream(new byte[0]),null,-1));
            reject(()->TripFiles.space(dir,Long.MAX_VALUE));
            check(!local.exists(),"no queda un archivo truncado");
            try{
                InputStream endless=new ByteArrayInputStream(source){
                    @Override public int read(byte[] b,int off,int len){
                        Thread.currentThread().interrupt();return super.read(b,off,len);
                    }
                };
                reject(()->TripFiles.copy(local,endless,null,-1));
                check(Thread.currentThread().isInterrupted(),"cancelación conservada");
            }finally{Thread.interrupted();}
            check(!local.exists(),"cancelado sin resto en disco");
            check(TripFiles.copy(local,new ByteArrayInputStream(source),null,source.length)==source.length,"copia local");
            reject(()->TripFiles.copy(local,new ByteArrayInputStream(source),null,-1));
            check(Arrays.equals(source,Files.readAllBytes(local.toPath())),"proteger copia existente");

            JSONObject item=TripFiles.metadata(song,0,audio.length(),199250,new Pulse.Result("medio tiempo",-3.7f,14920));
            check(!item.toString().contains(SECRET) && !item.toString().contains(url)
                && !item.has("uri") && !item.has("scope") && !item.has("subId"),"manifiesto limpio");
            check(item.getInt("duration")==199250 && item.optInt("introMs")==14920,"tiempos reales");
            check(Math.abs(item.getDouble("gainDb")+3.7)<.01,"nivel en decibelios");
            check("medio tiempo".equals(item.getString("pulse")),"ritmo conservado");
            String text="[00:08.34]De viaje con tu música\n[00:17.61]Por la carretera";
            byte[] cover={1,2,3,4};
            Files.write(new File(dir,"m0.jpg").toPath(),cover);
            Files.write(new File(dir,"m0.lrc").toPath(),text.getBytes(UTF_8));
            item.put("tripLyrics","m0.lrc").put("lyricsSource","Subsonic").put("tripArt","m0.jpg");
            File finalDir=new File(root,"viaje");
            check(dir.renameTo(finalDir),"cambio de nombre de sesión");
            JSONObject playable=TripFiles.restore(finalDir,item);
            check(!item.has("uri"),"la restauración no muta el manifiesto");
            check(new File(new URI(playable.getString("uri"))).equals(new File(finalDir,"m0.audio")),"uri de disco");
            check("local".equals(playable.getString("src")),"sin red");
            check(Arrays.equals(cover,TripFiles.cover(playable)),"carátula de la copia");
            JSONObject lyric=TripFiles.lyrics(playable);
            check(lyric.optString("text").equals(text)&&lyric.getString("source").equals("Subsonic"),"letra sincronizada");
            check(TripFiles.edited(playable).getParentFile().equals(finalDir),"edición aislada");
            check(RadioMix.earliest(playable.getInt("introMs"),LyricCue.firstMs(text,0,199250))==8340,"inicio conservador");
            JSONObject mine=Lyrics.answer(song,"Mi letra","Mi letra",true,"");
            JSONObject plain=Lyrics.answer(song,"Otra","Carpeta",false,"");
            check(TripFiles.prefer(mine,lyric)==mine,"letra del usuario");
            check(TripFiles.prefer(plain,lyric)==lyric,"tiempos mejores que solo letra");
            check(TripFiles.prefer(lyric,plain)==lyric,"conservar tiempos");
            check(TripFiles.prefer(null,plain)==plain,"sin tiempos, conservar texto");
            check(TripFiles.prefer(null,null)==null,"sin letra disponible");
            String pub=CollectionStore.encode(java.util.Collections.singletonMap("sabc",playable),true);
            check(!pub.contains("tripAudio")&&!pub.contains("file:")&&!pub.contains(SECRET),"no filtrar rutas al WebView");
            for(String name:new String[]{"../m0.audio","/tmp/privado","m0.lrc","m1/../m0.audio"}){
                reject(()->TripFiles.restore(finalDir,new JSONObject(item.toString()).put("tripAudio",name)));
            }
            reject(()->TripFiles.restore(finalDir,new JSONObject(item.toString()).put("tripArt","../m0.jpg")));
            reject(()->TripFiles.restore(finalDir,new JSONObject(item.toString()).put("tripLyrics","m1.lrc")));
            reject(()->TripFiles.restore(finalDir,new JSONObject(item.toString()).put("audioBytes",50L)));
            if(!System.getProperty("os.name").startsWith("Windows")){
                Files.createSymbolicLink(new File(finalDir,"m2.audio").toPath(),new File(finalDir,"m0.audio").toPath());
                JSONObject link=TripFiles.metadata(song,2,source.length,199250,null);
                reject(()->TripFiles.restore(finalDir,link));
            }
            System.out.println("Viajes · "+n+" comprobaciones de descarga, letras, normalización, privacidad y recuperación sin red.");
        }finally{
            if(http!=null)http.stop(0);
            clear(root);
        }
    }
}
