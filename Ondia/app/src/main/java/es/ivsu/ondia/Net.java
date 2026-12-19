package es.ivsu.ondia;

import android.media.MediaDataSource;
import android.os.Looper;
import java.io.*;
import java.net.*;
import java.nio.charset.StandardCharsets;
import org.json.JSONObject;

/** Only the paired server may receive the pairing token. No redirects. */
final class Net {
    static String base(String raw) throws IOException {
        try {
            URI uri = new URI(raw.trim());
            String host = uri.getHost(), path = uri.getRawPath();
            if(host==null || uri.getRawUserInfo()!=null || uri.getRawFragment()!=null ||
               uri.getRawQuery()!=null || uri.getRawAuthority().endsWith(":") ||
               uri.getPort()>65535 || uri.getPort()==0) throw new Exception();
            if ("http".equals(uri.getScheme())) {
                if(!host.matches("(?:10|127|192\\.168|172\\.(?:1[6-9]|2[0-9]|3[01]))\\..*") ||
                   !host.matches("\\d{1,3}(?:\\.\\d{1,3}){3}"))
                    throw new IOException("Usa HTTPS o una IP privada de tu red Wi-Fi para HTTP.");
                for(String part:host.split("\\."))if(Integer.parseInt(part)>255 || (part.length()>1 && part.charAt(0)=='0'))throw new Exception();
            } else if(!"https".equals(uri.getScheme()))throw new Exception();
            // Mac también admite un servidor tras un proxy HTTPS en una subruta.
            if(path==null||path.equals("/"))path="";
            if(!path.isEmpty()){
                if(!"https".equals(uri.getScheme()) || path.length()>1024 ||
                        !path.matches("(?:/[A-Za-z0-9._~-]+)+/?"))throw new IOException();
                for(String part:path.split("/"))if(part.equals(".")||part.equals(".."))throw new IOException();
                path=path.replaceFirst("/$","");
            }
            return uri.getScheme()+"://"+uri.getRawAuthority()+path;
        } catch(IOException e){throw e;}
          catch(Exception e){throw new IOException("Introduce una dirección completa, por ejemplo http://192.168.1.20:8787");}
    }
    static HttpURLConnection connect(String baseUrl,String token,String path) throws IOException {
        if(!path.matches("/v1/[a-zA-Z0-9_/-]+") || token.trim().length()==0 ||
            token.contains("\r") || token.contains("\n"))throw new IOException("Revisa el código de enlace y la dirección.");
        HttpURLConnection c=(HttpURLConnection)new URL(base(baseUrl)+path).openConnection();
        c.setConnectTimeout(7000);
        c.setReadTimeout(18000);
        c.setInstanceFollowRedirects(false);
        c.setUseCaches(false);
        c.setRequestProperty("Authorization","Bearer "+token);
        c.setRequestProperty("Accept-Encoding","identity");
        return c;
    }
    static byte[] read(InputStream is, int limit) throws IOException {
        try (InputStream input=is; ByteArrayOutputStream data=new ByteArrayOutputStream()) {
            int n; byte[] b=new byte[16384];
            while((n=input.read(b))!=-1) {
                if(data.size()+n>limit)throw new IOException("La respuesta supera el tamaño admitido.");
                data.write(b,0,n);
            }
            return data.toByteArray();
        }
    }
    private static byte[] response(HttpURLConnection c,int limit) throws Exception {
        int status=c.getResponseCode();
        if(status!=200) {
            if(status==401 || status==403) throw new IOException("El servidor ha rechazado el código de enlace.");
            if(status==429)throw new IOException("Se alcanzó el límite de peticiones del servidor.");
            if(status==503)throw new IOException("El servidor no tiene disponible la voz de OpenAI.");
            throw new IOException("Error del servidor ("+status+").");
        }
        return read(c.getInputStream(),limit);
    }
    static byte[] getBytes(String url,String token,String path,int limit) throws Exception {
        HttpURLConnection c=connect(url,token,path);
        try{return response(c,limit);}finally{c.disconnect();}
    }
    static JSONObject post(String url,String token,String path,JSONObject body) throws Exception {
        HttpURLConnection c=connect(url,token,path);
        try{
            c.setRequestMethod("POST"); c.setDoOutput(true); c.setReadTimeout(61000);
            c.setRequestProperty("Content-Type","application/json; charset=utf-8");
            byte[] data=body.toString().getBytes(StandardCharsets.UTF_8);
            c.setFixedLengthStreamingMode(data.length);
            try(OutputStream os=c.getOutputStream()){os.write(data);}
            return new JSONObject(new String(response(c,5*1024*1024),StandardCharsets.UTF_8));
        } finally{c.disconnect();}
    }

    /** Bounded RAM, byte range seeks and no credentials in the URL or in native player logs. */
    static final class Stream extends MediaDataSource {
        private final String base, token, path;
        private byte[] block;
        private long start=-1;
        private volatile long size=-1;
        private volatile boolean closed=false;
        private volatile HttpURLConnection pending;
        Stream(String base,String token,String path) {
            this.base=base;this.token=token;this.path=path;
        }
        private void fetch(long from) throws IOException {
            if(closed)throw new IOException("Cerrado");
            long end=from+(from==0?131071:524287);
            if(size>0)end=Math.min(end,size-1);
            HttpURLConnection c=connect(base,token,path);
            pending=c;
            try {
                if(closed)throw new IOException("Cerrado");
                c.setRequestProperty("Range","bytes="+from+"-"+end);
                if(c.getResponseCode()!=206)throw new IOException("El servidor no admite rangos.");
                String cr=c.getHeaderField("Content-Range");
                if(cr==null || !cr.startsWith("bytes "+from+"-"))throw new IOException("Rango incorrecto.");
                long total=Long.parseLong(cr.substring(cr.lastIndexOf('/')+1));
                byte[] next=read(c.getInputStream(),524288);
                if(next.length!=Math.min(total-1,end)-from+1) throw new IOException("Datos incompletos.");
                block=next;start=from;size=total;
            } catch(NumberFormatException e){throw new IOException("Rango no válido.");}
            finally{pending=null;c.disconnect();}
        }
        @Override public long getSize() throws IOException {
            // Al saltar fuera de la caché, algunos decodificadores consultan
            // el tamaño desde setDataSource antes de llamar a prepareAsync.
            if(Looper.myLooper()==Looper.getMainLooper())return size;
            synchronized(this){
                if(size<0)fetch(0);
                return size;
            }
        }
        @Override public synchronized int readAt(long pos,byte[] buf,int off,int len) throws IOException {
            if(len==0)return 0;
            if(closed || pos<0 || (size>=0 && pos>=size))return -1;
            if(start<0 || pos<start || pos>=start+block.length)fetch(pos);
            int i=(int)(pos-start), n=Math.min(len,block.length-i);
            if(n<=0)return -1;
            System.arraycopy(block,i,buf,off,n);return n;
        }
        @Override public void close() {
            closed=true;
            HttpURLConnection c=pending;
            if(c!=null)new Thread(c::disconnect,"cancelar-stream").start();
        }
    }
}
