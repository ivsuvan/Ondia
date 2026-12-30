// SPDX-License-Identifier: GPL-3.0-only
package es.ivsu.ondia;

import java.io.*;
import java.net.*;
import java.nio.charset.StandardCharsets;
import javax.net.ssl.HttpsURLConnection;
import org.json.*;

/** Transporte acotado y sin redirecciones. Las excepciones de red no viajan a la vista. */
final class AIHTTP {
    static final class Problem extends IOException {
        final int status;
        final String code;
        Problem(int status,String hint){this(status,hint,"");}
        Problem(int status,String hint,String code){super(hint);this.status=status;this.code=code;}
    }
    static String form(String... pairs) throws IOException {
        StringBuilder out=new StringBuilder();
        for(int i=0;i<pairs.length;i+=2){
            if(out.length()!=0)out.append('&');
            out.append(URLEncoder.encode(pairs[i],"UTF-8")).append('=').append(URLEncoder.encode(pairs[i+1],"UTF-8"));
        }
        return out.toString();
    }
    static JSONObject json(byte[] bytes) throws JSONException {
        return new JSONObject(new String(bytes,StandardCharsets.UTF_8));
    }
    static byte[] read(InputStream stream,int max) throws IOException {
        byte[] chunk=new byte[8192];
        ByteArrayOutputStream out=new ByteArrayOutputStream();
        long stop=System.nanoTime()+35000000000L;
        while(true){
            if(Thread.currentThread().isInterrupted()||System.nanoTime()>stop)throw new InterruptedIOException();
            int n=stream.read(chunk);
            if(n<0)return out.toByteArray();
            if(out.size()+n>max)throw new IOException();
            out.write(chunk,0,n);
        }
    }
    interface Limits { void observe(HttpsURLConnection c,int status); }
    static byte[] call(String address,String token,String project,String body,boolean form,Limits limits) throws Exception {
        HttpsURLConnection c=(HttpsURLConnection)new URL(address).openConnection();
        try{
            c.setInstanceFollowRedirects(false);
            c.setConnectTimeout(7000);c.setReadTimeout(18000);
            c.setUseCaches(false);c.setAllowUserInteraction(false);
            if(token!=null){
                if(project==null)c.setRequestProperty("x-goog-api-key",token);
                else{
                    c.setRequestProperty("Authorization","Bearer "+token);
                    if(!project.isEmpty())c.setRequestProperty("x-goog-user-project",project);
                }
            }
            if(body!=null){
                if(token!=null&&body.contains(token))throw new IOException();
                byte[] bytes=body.getBytes(StandardCharsets.UTF_8);
                c.setRequestMethod("POST");c.setDoOutput(true);
                c.setRequestProperty("Content-Type",form?"application/x-www-form-urlencoded":"application/json");
                c.setFixedLengthStreamingMode(bytes.length);
                try(OutputStream out=c.getOutputStream()){out.write(bytes);}
            }
            int status=c.getResponseCode();
            if(limits!=null)limits.observe(c,status);
            if(status<200||status>=300){
                String code="";
                try(InputStream errors=c.getErrorStream()){
                    if(errors!=null){
                        JSONObject data=json(read(errors,32768));
                        JSONObject error=data.optJSONObject("error");
                        code=error==null?data.optString("error",""):error.optString("code","");
                    }
                }catch(Exception ignored){}
                if(!code.matches("[A-Za-z0-9_]{1,90}"))code="";
                throw new Problem(status,status==429?"Límite de uso alcanzado. Consulta el consumo en Cuentas.":status==401?"Credencial caducada o no válida. Vuelve a conectar.":status==403?"El proveedor ha denegado el acceso. Revisa los permisos y el plan.":status==503?"Servicio no disponible. Inténtalo más tarde.":"El proveedor rechazó la petición ("+status+").",code);
            }
            try(InputStream in=c.getInputStream()){return read(in,form?65536:4000000);}
        }finally{c.disconnect();}
    }
    static JSONObject publicInfo(String url) throws Exception {
        return json(call(url,null,"",null,false,null));
    }
    static JSONObject completed(byte[] stream) throws Exception {
        // Responses emite JSON en líneas data:. Nunca usar texto parcial como locución.
        BufferedReader reader=new BufferedReader(new InputStreamReader(new ByteArrayInputStream(stream),StandardCharsets.UTF_8));
        String line;
        while((line=reader.readLine())!=null){
            if(!line.startsWith("data:"))continue;
            String value=line.substring(5).trim();
            if(value.isEmpty()||"[DONE]".equals(value))continue;
            JSONObject event=new JSONObject(value);
            String type=event.optString("type","");
            if("response.completed".equals(type))return event.getJSONObject("response");
            if(type.equals("response.failed")||type.equals("response.incomplete")||type.equals("error")){
                JSONObject data=event.optJSONObject("response");
                if(data==null)data=event;
                JSONObject error=data.optJSONObject("error");
                String code=(error!=null?error:data).optString("code","");
                if("subscription_sharing_usage_limit_exceeded".equals(code))
                    throw new Problem(429,"Límite de ChatGPT. Revisa el uso de Ondia en ChatGPT.");
                if("subscription_sharing_user_not_eligible".equals(code))
                    throw new Problem(403,"La cuenta o el espacio de trabajo no pueden compartir el plan.");
                if("subscription_sharing_usage_unavailable".equals(code))
                    throw new Problem(503,"ChatGPT no ha podido comprobar el saldo. Inténtalo después.");
                break;
            }
        }
        throw new Problem(0,"ChatGPT no completó la respuesta.");
    }
}
