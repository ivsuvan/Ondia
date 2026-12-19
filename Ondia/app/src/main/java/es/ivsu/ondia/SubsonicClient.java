package es.ivsu.ondia;

import android.content.Context;
import java.io.*;
import java.net.*;
import java.nio.charset.StandardCharsets;
import java.security.*;
import java.util.*;
import org.json.*;

/** Una sesión por cuenta. Nunca se proporciona una URL de audio al decodificador. */
final class SubsonicClient {
    static final class Failure extends IOException {
        final int code;
        Failure(int code,String message){super(message);this.code=code;}
    }
    final String url,host,port,base,mode,user;
    final int effectivePort;
    private final String secret;
    private volatile String account,identity;
    private volatile boolean cancelled;
    private final Map<HttpURLConnection,byte[]> pending=Collections.synchronizedMap(new WeakHashMap<>());
    private final Set<HttpURLConnection> browsing=Collections.synchronizedSet(new HashSet<>());
    private static final SecureRandom rng=new SecureRandom();

    /** Solo dirección y puerto. El enlace a Music nunca contiene las credenciales. */
    static final class Endpoint {
        final String url,host,port,base;
        final int effectivePort;
        Endpoint(String input,String suppliedPort){
            try {
                String raw=input.trim();
                if(!raw.contains("://"))raw="https://"+raw;
                URI uri=new URI(raw);
                String scheme=uri.getScheme().toLowerCase(Locale.ROOT);
                if(uri.getHost()==null || uri.getRawUserInfo()!=null || uri.getRawFragment()!=null ||
                   uri.getRawQuery()!=null || uri.getRawAuthority().endsWith(":") ||
                   uri.getPort()>65535 || uri.getPort()==0 || raw.length()>1500)throw new IOException();
                host=uri.getHost().toLowerCase(Locale.ROOT);
                int def="https".equals(scheme)?443:80;
                String h=scheme+"://"+host;
                Net.base(h);
                String decoded=uri.getPath();
                if(decoded.contains("\\") || decoded.matches("(?s).*[\\p{Cntrl}].*") ||
                   uri.getRawPath().matches("(?i).*%2f.*"))throw new IOException();
                for(String segment:decoded.split("/"))if(segment.equals("..") || segment.equals("."))throw new IOException();
                String path=uri.getRawPath().replaceFirst("/+$","").replaceFirst("(?i)/rest(?:/ping(?:\\.view)?)?$","");
                String explicit=suppliedPort.trim();
                if(!explicit.isEmpty() && !explicit.matches("[0-9]{1,5}"))throw new IOException();
                int number=explicit.isEmpty()?uri.getPort():Integer.parseInt(explicit);
                if(number==0 || number>65535)throw new IOException();
                effectivePort=number<0?def:number;
                port=effectivePort==def?"":String.valueOf(effectivePort);
                url=h+path;
                base=h+(port.isEmpty()?"":":"+port)+path;
            }catch(Exception invalid){
                throw new IllegalArgumentException("Revisa la URL y el puerto (1 a 65535). Usa HTTPS y evita incluir claves o parámetros en la dirección.");
            }
        }
        String musicPage(){
            if(!base.startsWith("https://") || !base.endsWith("/apps/music/subsonic"))return "";
            return base.substring(0,base.length()-"subsonic".length());
        }
    }

    SubsonicClient(String input,String suppliedPort,String mode,String username,String password){
        if(!"key".equals(mode) && !"token".equals(mode) && !"music".equals(mode))
            throw new IllegalArgumentException("Elige el método de acceso.");
        this.mode=mode;
        Endpoint endpoint=new Endpoint(input,suppliedPort);
        url=endpoint.url;host=endpoint.host;port=endpoint.port;base=endpoint.base;
        effectivePort=endpoint.effectivePort;
        if(base.startsWith("http://") && !"token".equals(mode) && !"127.0.0.1".equals(host))
            throw new IllegalArgumentException("La clave de Music requiere HTTPS.");
        user="key".equals(mode)?"":username.trim();
        if((user.isEmpty() && !"key".equals(mode)) || user.length()>512 || user.matches("(?s).*[\\p{Cntrl}].*"))
            throw new IllegalArgumentException("Escribe tu usuario del servidor.");
        secret="token".equals(mode)?password:password.trim();
        if(secret.trim().isEmpty() || secret.length()>2048 || secret.matches("(?s).*[\\p{Cntrl}].*"))
            throw new IllegalArgumentException("Introduce una clave válida.");
        setAccount(user);
    }

    void authenticate() throws IOException {
        call("ping");
        if("key".equals(mode)){
            try{
                JSONObject info=call("tokenInfo").optJSONObject("tokenInfo");
                if(info!=null && !info.isNull("username")){
                    String name=info.optString("username","").trim();
                    if(!name.isEmpty() && name.length()<=512)setAccount(name);
                }
            }catch(Failure e){
                if(e.code!=0 && e.code!=10 && e.code!=50 && e.code!=70 && e.code!=404 && e.code!=405 && e.code!=501)throw e;
            }
        }
        check();
    }
    boolean privateValue(String note){return !secret.isEmpty()&&(note.equals(secret)||secret.length()>=6&&note.contains(secret));}
    String scope(){return identity;}
    private void setAccount(String account){
        this.account=account;
        // Las claves regeneradas para el mismo usuario de Music conservan los favoritos.
        identity=Catalog.hash(base+"\n"+(account.isEmpty()?"key\n"+secret:"user\n"+account));
    }
    boolean matches(JSONObject track){
        return "subsonic".equals(track.optString("src")) && scope().equals(track.optString("scope"))
            && !track.optString("subId","").isEmpty();
    }
    SubsonicClient copy(){
        SubsonicClient c=new SubsonicClient(url,port,mode,user,secret);
        c.setAccount(account);
        return c;
    }
    void save(Context context) throws Exception {
        JSONObject saved=new JSONObject().put("url",url).put("port",port).put("mode",mode)
                .put("user",user).put("secret",secret).put("account",account);
        new KeyVault(context).write("subsonic",saved.toString());
    }
    static void clear(Context context) throws Exception { new KeyVault(context).write("subsonic",""); }
    static SubsonicClient load(Context context) throws IOException {
        try{
            String saved=new KeyVault(context).read("subsonic");
            if(saved.isEmpty())return null;
            return unpack(new JSONObject(saved));
        }catch(Exception e){throw new IOException("Vuelve a configurar el acceso a Subsonic.");}
    }
    static SubsonicClient unpack(JSONObject j) throws JSONException {
        SubsonicClient c=new SubsonicClient(j.getString("url"),j.optString("port",""),j.getString("mode"),
                j.optString("user",""),j.getString("secret"));
        String account=j.optString("account",c.user);
        if(account.length()>512 || account.matches("(?s).*[\\p{Cntrl}].*"))
            throw new IllegalArgumentException("Cuenta no válida.");
        c.setAccount(account);
        return c;
    }
    static SubsonicClient forTrack(Context context,JSONObject track) throws IOException {
        SubsonicClient c=load(context);
        if(c==null || !c.matches(track))throw new IOException("La cuenta de Subsonic ha cambiado.");
        return c;
    }
    void check() throws IOException {
        if(cancelled || Thread.currentThread().isInterrupted())throw new InterruptedIOException("Lectura cancelada.");
    }
    void cancel(){
        cancelled=true;
        // Un cierre de socket puede esperar a la red en versiones antiguas de Android.
        HttpURLConnection[] connections=browsing.toArray(new HttpURLConnection[0]);
        if(connections.length>0)new Thread(()->{
            for(HttpURLConnection c:connections)try{c.disconnect();}catch(Exception ignored){}
        },"ondia-sub-cancel").start();
    }
    private static String hex(byte[] data){
        StringBuilder out=new StringBuilder(data.length*2);
        String digits="0123456789abcdef";
        for(byte b:data)out.append(digits.charAt((b>>4)&15)).append(digits.charAt(b&15));
        return out.toString();
    }
    private static void add(StringBuilder form,String name,String value) throws IOException {
        form.append('&').append(name).append('=').append(URLEncoder.encode(value,"UTF-8"));
    }

    HttpURLConnection open(String method,String... params) throws IOException {
        check();
        if(!method.matches("[a-zA-Z0-9]+") || params.length%2!=0)throw new IOException("Método incorrecto.");
        StringBuilder form=new StringBuilder("v=1.16.1&c=Ondia&f=json");
        boolean post=!"token".equals(mode);
        if("key".equals(mode))add(form,"apiKey",secret);
        else{
            add(form,"u",user);
            if("music".equals(mode))add(form,"p","enc:"+hex(secret.getBytes(StandardCharsets.UTF_8)));
            else{
                // Algoritmo del protocolo Subsonic clásico. Cada petición usa una sal nueva.
                byte[] nonce=new byte[16];rng.nextBytes(nonce);String salt=hex(nonce);
                try{
                    byte[] digest=MessageDigest.getInstance("MD5").digest((secret+salt).getBytes(StandardCharsets.UTF_8));
                    add(form,"t",hex(digest));add(form,"s",salt);
                }catch(NoSuchAlgorithmException e){throw new IOException("Método de acceso no disponible.");}
            }
        }
        for(int i=0;i<params.length;i+=2){
            if(!params[i].matches("[a-zA-Z0-9]+"))throw new IOException("Parámetro incorrecto.");
            add(form,params[i],params[i+1]);
        }
        HttpURLConnection c=(HttpURLConnection)new URL(base+"/rest/"+method+".view"+(post?"":"?"+form)).openConnection();
        c.setConnectTimeout(10500);c.setReadTimeout(25000);
        c.setInstanceFollowRedirects(false);c.setUseCaches(false);
        c.setRequestProperty("Accept-Encoding","identity");
        c.setRequestProperty("User-Agent","Ondia/1.26.1 (Android)");
        if(post){
            c.setRequestMethod("POST");c.setDoOutput(true);
            c.setRequestProperty("Content-Type","application/x-www-form-urlencoded; charset=UTF-8");
            byte[] data=form.toString().getBytes(StandardCharsets.UTF_8);
            c.setFixedLengthStreamingMode(data.length);
            pending.put(c,data);
        }
        return c;
    }
    void send(HttpURLConnection c) throws IOException {
        check();
        if(!"token".equals(mode)){
            byte[] body=pending.remove(c);
            if(body==null)throw new IOException("Petición caducada.");
            try(OutputStream out=c.getOutputStream()){out.write(body);}
            finally{Arrays.fill(body,(byte)0);}
        }
    }

    private static Failure failure(int code){
        String message;
        switch(code){
            case 40:case 44:case 401:case 403:message="Acceso rechazado. Revisa la clave de API de Music o tus datos de Subsonic.";break;
            case 41:message="El servidor rechaza el acceso estándar. Para Nextcloud, elige la clave de Music.";break;
            case 10:case 42:case 43:message="Revisa el método de acceso y los datos de Subsonic.";break;
            case 20:case 30:message="Versión de Subsonic incompatible.";break;
            case 50:message="Tu cuenta no tiene permiso para esta operación.";break;
            case 404:case 405:message="Revisa la ruta completa de Subsonic y el método de acceso.";break;
            case 429:message="Demasiadas consultas. Vuelve a probar en unos minutos.";break;
            default:message=code>=300 && code<400?"Usa la URL final del servidor. Ondia no reenvía la clave en redirecciones.":
                    "El servidor ha devuelto un error de Subsonic ("+code+").";
        }
        return new Failure(code,message);
    }
    private byte[] request(int limit,String method,String... params) throws IOException {
        HttpURLConnection c=open(method,params);
        browsing.add(c);
        try{
            send(c);
            int status=c.getResponseCode();
            if(status!=200)throw failure(status);
            // Evita duplicar varios MB en memoria al descargar varias carátulas a la vez.
            long size=c.getContentLengthLong();
            if(size>limit)throw new IOException("Respuesta demasiado grande.");
            byte[] data;
            if(size>0){
                data=new byte[(int)size];
                try(DataInputStream in=new DataInputStream(c.getInputStream())){in.readFully(data);}
            }else data=Net.read(c.getInputStream(),limit);
            check();
            return data;
        }finally{browsing.remove(c);c.disconnect();}
    }
    JSONObject call(String method,String... params) throws IOException {
        byte[] response=request(8*1024*1024,method,params);
        try{
            JSONObject data=new JSONObject(new String(response,StandardCharsets.UTF_8)).getJSONObject("subsonic-response");
            if(!"ok".equals(data.getString("status"))){
                JSONObject error=data.optJSONObject("error");
                throw failure(error==null?0:error.optInt("code",0));
            }
            return data;
        }catch(JSONException bad){throw new Failure(-1,"La respuesta no es de Subsonic. Revisa la URL completa y el puerto.");}
    }
    byte[] cover(String id,int limit) throws IOException {
        try{return request(limit,"getCoverArt","id",id,"size","768");}
        catch(Failure e){throw e;}
        catch(IOException e){
            check();
            // Un servidor sin miniatura a 768 px puede servir una copia menor.
            return request(limit,"getCoverArt","id",id,"size","320");
        }
    }
}
