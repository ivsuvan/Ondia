// SPDX-License-Identifier: GPL-3.0-only
package es.ivsu.ondia;

import java.io.*;
import java.math.BigInteger;
import java.net.*;
import java.nio.charset.StandardCharsets;
import java.security.*;
import java.security.spec.RSAPublicKeySpec;
import java.util.*;
import java.util.function.Consumer;
import org.json.*;

/** Cliente público de Sign in with ChatGPT para aplicaciones locales de código abierto.
 * Los códigos y las credenciales se quedan en la capa nativa. */
final class ChatPlan {
    static final String ISSUER="https://auth.openai.com",API="https://api.openai.com/v1";
    static final String INITIAL="dynamic_agent_client",USE="chatgpt.tokens.use.direct";
    private static final String EXCHANGE=ISSUER+"/api/accounts/oauth/token";
    private static final Base64.Encoder B64=Base64.getUrlEncoder().withoutPadding();
    private static final SecureRandom rng=new SecureRandom();
    private final KeyVault vault;
    private volatile ServerSocket listener;
    private volatile JSONObject session=new JSONObject();
    private volatile boolean closed;

    ChatPlan(KeyVault vault){this.vault=vault;}
    void load() throws Exception{
        String raw=vault.read("chatgpt");
        if(!raw.isEmpty())session=new JSONObject(raw);
    }
    boolean connected(){return session.has("id_token")||session.has("access_token");}
    boolean available(){return session.has("access_token")&&granted(session.optString("scope",""));}
    String account(){return connected()?session.optString("email","Cuenta vinculada"):"";}
    static boolean granted(String scope){return Arrays.asList(scope.split(" +")).contains(USE);}
    private static String random(){
        byte[] bytes=new byte[32];rng.nextBytes(bytes);return B64.encodeToString(bytes);
    }
    private static void require(boolean valid) throws IOException{if(!valid)throw new IOException();}
    static String challenge(String verifier) throws Exception{
        return B64.encodeToString(MessageDigest.getInstance("SHA-256").digest(verifier.getBytes(StandardCharsets.US_ASCII)));
    }
    // Limitar cada petición local, incluidas las que no son la redirección del navegador.
    private static String line(InputStream in) throws IOException{
        ByteArrayOutputStream data=new ByteArrayOutputStream();
        int b;
        while((b=in.read())!=-1&&b!='\n'){
            if(b!='\r')data.write(b);
            require(data.size()<16384);
        }
        require(b=='\n');
        return data.toString("US-ASCII");
    }
    static Map<String,String> callback(String line,String state)throws Exception{
        String[] parts=line.split(" ");
        require(parts.length==3&&parts[0].equals("GET")&&parts[1].startsWith("/auth/callback?"));
        Map<String,String> params=new HashMap<>();
        for(String field:parts[1].substring(parts[1].indexOf('?')+1).split("&")){
            String[] pair=field.split("=",2);
            require(pair.length==2);
            require(params.put(URLDecoder.decode(pair[0],"UTF-8"),URLDecoder.decode(pair[1],"UTF-8"))==null);
        }
        require(state.equals(params.get("state")));
        return params;
    }
    private Map<String,String> receive(ServerSocket server,String state)throws Exception{
        long end=System.nanoTime()+180000000000L;
        while(!closed&&System.nanoTime()<end){
            server.setSoTimeout(1200);
            try(Socket socket=server.accept()){
                if(!socket.getInetAddress().isLoopbackAddress())continue;
                socket.setSoTimeout(1800);
                InputStream in=new BufferedInputStream(socket.getInputStream());
                Map<String,String> params;
                try{
                    params=callback(line(in),state);
                    boolean host=false;
                    for(int i=0;i<80;i++){
                        String header=line(in);
                        if(header.isEmpty())break;
                        if(header.equalsIgnoreCase("Host: 127.0.0.1:"+server.getLocalPort()))host=true;
                    }
                    require(host);
                }catch(Exception invalid){continue;}
                String page="HTTP/1.1 200 OK\r\nContent-Type: text/html; charset=utf-8\r\nCache-Control: no-store\r\nReferrer-Policy: no-referrer\r\nContent-Security-Policy: default-src 'none'\r\nConnection: close\r\n\r\n<meta name=viewport content='width=device-width,initial-scale=1'><title>Ondia</title><h2>Ondia</h2>Ya puedes volver a la aplicación para comprobar la conexión.";
                socket.getOutputStream().write(page.getBytes(StandardCharsets.UTF_8));
                return params;
            }catch(SocketTimeoutException timeout){/* Se respeta el plazo total. */}
        }
        throw new AIHTTP.Problem(0,"Se agotó el tiempo para iniciar sesión. Inténtalo otra vez.");
    }
    static JSONObject identity(String token,String client,String nonce,JSONArray keys,long now)throws Exception{
        String[] parts=token.split("\\.",-1);
        require(parts.length==3);
        Base64.Decoder decode=Base64.getUrlDecoder();
        JSONObject header=AIHTTP.json(decode.decode(parts[0]));
        require("RS256".equals(header.getString("alg"))&&!header.has("crit"));
        String kid=header.getString("kid");
        require(!kid.isEmpty());
        JSONObject jwk=null;
        for(int i=0;i<keys.length();i++){
            JSONObject k=keys.getJSONObject(i);
            if(kid.equals(k.optString("kid")) && "RSA".equals(k.optString("kty")) &&
                    "sig".equals(k.optString("use","sig")) && "RS256".equals(k.optString("alg","RS256")))jwk=k;
        }
        require(jwk!=null);
        RSAPublicKeySpec spec=new RSAPublicKeySpec(new BigInteger(1,decode.decode(jwk.getString("n"))),
                new BigInteger(1,decode.decode(jwk.getString("e"))));
        Signature sig=Signature.getInstance("SHA256withRSA");
        sig.initVerify(KeyFactory.getInstance("RSA").generatePublic(spec));
        sig.update((parts[0]+"."+parts[1]).getBytes(StandardCharsets.US_ASCII));
        require(sig.verify(decode.decode(parts[2])));
        JSONObject claims=AIHTTP.json(decode.decode(parts[1]));
        JSONArray aud=claims.optJSONArray("aud");
        boolean valid=client.equals(claims.opt("aud"));
        for(int i=0;aud!=null&&i<aud.length();i++)if(client.equals(aud.opt(i)))valid=true;
        require(valid&&client.equals(claims.optString("azp",aud!=null&&aud.length()>1?"":client)));
        require(ISSUER.equals(claims.opt("iss"))&&nonce.equals(claims.opt("nonce"))&&
            claims.getLong("exp")>now&&claims.optLong("nbf",0)<=now+30&&!claims.getString("sub").isEmpty());
        return claims;
    }
    private static JSONObject exchange(String body)throws Exception{
        return AIHTTP.json(AIHTTP.call(EXCHANGE,null,"",body,true,null));
    }
    private synchronized void save(JSONObject next)throws Exception{
        require(!closed);
        vault.write("chatgpt",next.toString());session=next;
    }
    private static JSONObject credentials(JSONObject old,JSONObject result)throws Exception{
        if(result.has("access_token")){
            require("Bearer".equalsIgnoreCase(result.getString("token_type")));
            require(!result.getString("access_token").isEmpty());
        }else require(!old.has("access_token")&&result.has("id_token"));
        JSONObject next=new JSONObject(old.toString());
        for(String key:new String[]{"access_token","refresh_token","scope","id_token"})
            if(!result.isNull(key))next.put(key,result.getString(key));
        long ttl=Math.min(31536000,Math.max(1,result.optLong("expires_in",300)));
        next.put("until",System.currentTimeMillis()+ttl*1000);
        return next;
    }
    void login(Consumer<String> open,boolean other)throws Exception{
        JSONObject old=session;
        String host=old.optString("host","");
        if(host.isEmpty()){
            host="urn:uuid:"+UUID.randomUUID();
            old=new JSONObject(old.toString()).put("host",host);save(old);
        }
        String id=other?INITIAL:old.optString("client_id",INITIAL);
        String state=random(),nonce=random(),verifier=random(),redirect;
        Map<String,String> reply;
        try(ServerSocket server=new ServerSocket(0,4,InetAddress.getByName("127.0.0.1"))){
            listener=server;
            redirect="http://127.0.0.1:"+server.getLocalPort()+"/auth/callback";
            String query=AIHTTP.form("client_id",id,"ext_agent_host_id",host,"response_type","code","redirect_uri",redirect,
                    "scope","openid profile email offline_access resource.invoke "+USE,"resource",API,
                    "state",state,"nonce",nonce,"code_challenge_method","S256","code_challenge",challenge(verifier));
            if(INITIAL.equals(id))query+="&agent_name_hint=Ondia";
            else{
                if(connected()&&!available())query+="&prompt=consent";
                if(old.has("id_token"))query+="&"+AIHTTP.form("id_token_hint",old.getString("id_token"));
            }
            open.accept(ISSUER+"/api/accounts/authorize?"+query);
            reply=receive(server,state);
        }finally{listener=null;}
        if(reply.get("error")!=null)throw new AIHTTP.Problem(0,"No se autorizó la conexión con ChatGPT.");
        String issued=reply.get("client_id");
        if(issued==null)issued=id;
        require(!issued.isEmpty()&&!INITIAL.equals(issued)&&(INITIAL.equals(id)||id.equals(issued)));
        String code=reply.get("code");
        require(code!=null&&!code.isEmpty());
        JSONObject result=exchange(AIHTTP.form("grant_type","authorization_code","client_id",issued,"code",code,
                "code_verifier",verifier,"redirect_uri",redirect,"resource",API));
        JSONArray keys=AIHTTP.publicInfo(ISSUER+"/.well-known/jwks.json").getJSONArray("keys");
        JSONObject user=identity(result.getString("id_token"),issued,nonce,keys,System.currentTimeMillis()/1000);
        require(!old.has("sub")||INITIAL.equals(id)||old.getString("sub").equals(user.getString("sub")));
        JSONObject next=new JSONObject().put("host",host).put("client_id",issued).put("sub",user.getString("sub"))
                .put("email",user.optString("email","Cuenta vinculada"));
        save(credentials(next,result));
    }
    synchronized String access() throws Exception{
        if(!available()||closed)throw new AIHTTP.Problem(401,"Autoriza el uso del plan de ChatGPT en Cuentas.");
        if(session.optLong("until")<System.currentTimeMillis()+60000){
            if(!session.has("refresh_token"))throw new AIHTTP.Problem(401,"Vuelve a iniciar sesión con ChatGPT.");
            JSONObject result;
            try{
                result=exchange(AIHTTP.form("grant_type","refresh_token","client_id",session.getString("client_id"),
                        "refresh_token",session.getString("refresh_token"),"resource",API));
            }catch(AIHTTP.Problem e){
                if(e.code.matches("invalid_grant|invalid_refresh_token|token_expired|refresh_token_expired|refresh_token_invalidated|refresh_token_reused")){
                    discardTokens();
                    throw new AIHTTP.Problem(401,"Vuelve a iniciar sesión con ChatGPT.");
                }
                throw e;
            }
            save(credentials(session,result));
            if(!available())throw new AIHTTP.Problem(403,"Debes autorizar el plan en ChatGPT.");
        }
        return session.getString("access_token");
    }
    private synchronized JSONObject discardTokens()throws Exception{
        JSONObject old=session;
        JSONObject registration=new JSONObject();
        for(String k:new String[]{"host","sub","client_id"})if(old.has(k))registration.put(k,old.getString(k));
        session=registration;
        save(registration);
        return old;
    }
    synchronized boolean logout()throws Exception{
        JSONObject old=discardTokens();
        if(!old.has("refresh_token"))return true;
        for(int attempt=0;attempt<2;attempt++){
            try{
                URI endpoint=new URI(AIHTTP.publicInfo(ISSUER+"/.well-known/openid-configuration").getString("revocation_endpoint"));
                require(endpoint.toString().startsWith(ISSUER+"/"));
                AIHTTP.call(endpoint.toString(),null,"",AIHTTP.form("token",old.getString("refresh_token"),
                        "token_type_hint","refresh_token","client_id",old.getString("client_id")),true,null);
                return true;
            }catch(Exception e){if(attempt==0)Thread.sleep(750);}
        }
        return false;
    }
    void cancel(){
        ServerSocket server=listener;
        try{if(server!=null)server.close();}catch(IOException ignored){}
    }
    void close(){closed=true;cancel();}
}
