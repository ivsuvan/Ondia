// SPDX-License-Identifier: GPL-3.0-only
using System;
using System.Collections.Generic;
using System.Diagnostics;
using System.IO;
using System.Linq;
using System.Net;
using System.Net.Http;
using System.Net.Sockets;
using System.Security.Cryptography;
using System.Text;
using System.Text.Json;
using System.Text.Json.Serialization;
using System.Text.RegularExpressions;
using System.Threading;
using System.Threading.Tasks;

namespace Ondia;

internal sealed class ProviderError(string message):Exception(message);

// No se incluyen las sesiones en ondia.json. En Windows, seal y unseal usan
// DPAPI con el perfil del usuario. La configuración de un proveedor no se
// reutiliza en ningún otro dominio.
internal sealed record Login {
    public string Client {get;init;}="";
    public string Host {get;init;}="urn:uuid:"+Guid.NewGuid();
    public string Subject {get;init;}="";
    public string Email {get;init;}="";
    public string Access {get;init;}="";
    public string Refresh {get;init;}="";
    public string IdToken {get;init;}="";
    public string Scope {get;init;}="";
    public string Secret {get;init;}="";
    public string Project {get;init;}="";
    public long Expires {get;init;}
    public bool Welcomed {get;set;}
    [JsonIgnore] public bool SignedIn=>Access.Length>0;
    [JsonIgnore] public bool Allowed=>SignedIn&&Scope.Split(' ').Contains(
        Project==""?"chatgpt.tokens.use.direct":ProviderLogin.Cloud);
    public Login SignedOut()=>this with {Access="",Refresh="",IdToken="",Expires=0,Scope="",Email="",Secret=""};
}

internal sealed class ProviderLogin(HttpClient http,string folder,bool google,Func<string,string> seal,Func<string,string> unseal) {
    internal const string Resource="https://api.openai.com/v1";
    internal const string Cloud="https://www.googleapis.com/auth/cloud-platform";
    const string Dynamic="dynamic_agent_client";
    string TokenEndpoint=>google?"https://oauth2.googleapis.com/token":"https://auth.openai.com/api/accounts/oauth/token";
    string SessionPath=>Path.Combine(folder,google?"google.dpapi":"chatgpt.dpapi");
    internal sealed record Sessions(Login Active,Login[] Others);
    Sessions Stored(){
        if(!File.Exists(SessionPath))return new(new(),Array.Empty<Login>());
        try{return JsonSerializer.Deserialize<Sessions>(unseal(File.ReadAllText(SessionPath)))??throw new JsonException();}
        catch(Exception ex)when(ex is IOException or JsonException or CryptographicException or UnauthorizedAccessException){
            throw new ProviderError("Windows no pudo abrir la sesión guardada en este perfil.");
        }
    }
    public Login Read()=>Stored().Active;
    public Login[] Accounts(){
        var all=Stored();
        return all.Others.Prepend(all.Active).Where(x=>x.Client!="").ToArray();
    }
    void Save(Login value,bool switching=false){
        var previous=Stored();
        var others=previous.Others.Where(x=>x.Client!=value.Client);
        if(switching&&!google&&previous.Active.Client!=""&&previous.Active.Client!=value.Client)
            others=others.Append(previous.Active);
        string path=SessionPath+".new";
        File.WriteAllText(path,seal(JsonSerializer.Serialize(new Sessions(value,others.ToArray()))));
        File.Move(path,SessionPath,true);
    }
    async Task<FileStream> Lock(CancellationToken token){
        // Un solo intercambio por sesión. Dos ventanas no deben gastar el
        // mismo token de renovación mientras el proveedor lo está rotando.
        for(int i=0;;i++){
            token.ThrowIfCancellationRequested();
            try{return File.Open(SessionPath+".lock",FileMode.OpenOrCreate,FileAccess.ReadWrite,FileShare.None);}
            catch(IOException)when(i<250){await Task.Delay(100,token);}
        }
    }
    internal static string B64(byte[] b)=>Convert.ToBase64String(b).TrimEnd('=').Replace('+','-').Replace('/','_');
    static byte[] Decode(string s)=>Convert.FromBase64String(s.Replace('-','+').Replace('_','/')+new string('=',(4-s.Length%4)%4));
    internal static string Challenge(string verifier)=>B64(SHA256.HashData(Encoding.ASCII.GetBytes(verifier)));
    static string RandomText()=>B64(RandomNumberGenerator.GetBytes(32));
    static long Now=>DateTimeOffset.UtcNow.ToUnixTimeSeconds();
    static string S(JsonElement json,string key)=>json.TryGetProperty(key,out var v)&&v.ValueKind==JsonValueKind.String?v.GetString()!:"";
    static string Enc(string s)=>Uri.EscapeDataString(s);
    static ProviderError Expired()=>new("La sesión ha caducado. Vuelve a conectarte en Mi DJ.");
    static ProviderError Identity()=>new("No se pudo verificar la identidad. Se conserva la cuenta anterior.");
    internal string Authorize(Login old,string redirect,string state,string nonce,string verifier){
        var query=new Dictionary<string,string>{
            ["client_id"]=old.Client.Length==0?Dynamic:old.Client,["redirect_uri"]=redirect,
            ["response_type"]="code",["state"]=state,["nonce"]=nonce,
            ["code_challenge_method"]="S256",["code_challenge"]=Challenge(verifier),
            ["scope"]=google?"openid email "+Cloud:"openid profile email offline_access resource.invoke chatgpt.tokens.use.direct"
        };
        if(google){
            query["access_type"]="offline";
            query["prompt"]="consent";
        }else{
            query["resource"]=Resource;
            query["ext_agent_host_id"]=old.Host;
            if(old.Client=="")query["agent_name_hint"]="Ondia";
            else if(old.IdToken!="")query["id_token_hint"]=old.IdToken;
            if(old.SignedIn&&!old.Allowed)query["prompt"]="consent";
        }
        var url=google?"https://accounts.google.com/o/oauth2/v2/auth":"https://auth.openai.com/api/accounts/authorize";
        return url+"?"+string.Join('&',query.Select(x=>Enc(x.Key)+"="+Enc(x.Value)));
    }
    internal static (string code,string client) Callback(string target,string state,string client){
        const string prefix="/auth/callback?";
        if(!target.StartsWith(prefix,StringComparison.Ordinal)||target.Contains('#'))throw Identity();
        var values=new Dictionary<string,string>();
        foreach(var part in target[prefix.Length..].Split('&')){
            var item=part.Split('=',2);
            if(item.Length!=2||!values.TryAdd(WebUtility.UrlDecode(item[0]),WebUtility.UrlDecode(item[1])))throw Identity();
        }
        if(state==""||values.GetValueOrDefault("state")!=state)throw Identity();
        if(values.ContainsKey("error"))throw new ProviderError("No has concedido el permiso de acceso.");
        var issued=values.GetValueOrDefault("client_id",client);
        if(issued==""||issued==Dynamic||client!=""&&client!=issued||!Regex.IsMatch(issued,@"\A[\w.\-]{1,512}\z")
            ||!values.TryGetValue("code",out var code)||code.Length==0)throw Identity();
        return (code,issued);
    }
    static async Task<string> Request(NetworkStream stream,int port,CancellationToken cancel){
        byte[] buffer=new byte[16384];
        int used=0;
        while(used<buffer.Length){
            int n=await stream.ReadAsync(buffer.AsMemory(used),cancel);
            if(n==0)break;
            used+=n;
            var end=buffer.AsSpan(0,used).IndexOf("\r\n\r\n"u8);
            if(end<0)continue;
            var headers=Encoding.ASCII.GetString(buffer,0,end).Split("\r\n");
            var first=headers[0].Split(' ');
            if(first.Length==3&&first[0]=="GET"&&headers.Count(h=>h.StartsWith("Host:",StringComparison.OrdinalIgnoreCase))==1&&
              headers.Any(h=>h.Equals($"Host: 127.0.0.1:{port}",StringComparison.OrdinalIgnoreCase)))return first[1];
            break;
        }
        return "";
    }
    static async Task Reply(NetworkStream stream,bool ok,CancellationToken cancel){
        string body=ok?"Vuelve a Ondia para terminar de conectar la cuenta.":"Esta solicitud de acceso no es válida.";
        string status=ok?"200 OK":"400 Bad Request";
        string text=$"HTTP/1.1 {status}\r\nConnection: close\r\nContent-Type: text/plain; charset=utf-8\r\nCache-Control: no-store\r\nReferrer-Policy: no-referrer\r\nContent-Security-Policy: default-src 'none'\r\n\r\n{body}";
        await stream.WriteAsync(Encoding.UTF8.GetBytes(text),cancel);
    }
    async Task<(string code,string client,string nonce,string verifier,string redirect)> Browser(Login old,CancellationToken token){
        using var listener=new TcpListener(IPAddress.Loopback,0);
        listener.ExclusiveAddressUse=true;
        listener.Start();
        int port=((IPEndPoint)listener.LocalEndpoint).Port;
        string callback=$"http://127.0.0.1:{port}/auth/callback";
        var state=RandomText();var nonce=RandomText();var verifier=RandomText();
        Process.Start(new ProcessStartInfo(Authorize(old,callback,state,nonce,verifier)){UseShellExecute=true});
        while(true){
            using var socket=await listener.AcceptTcpClientAsync(token);
            using var stream=socket.GetStream();
            using var read=CancellationTokenSource.CreateLinkedTokenSource(token);
            read.CancelAfter(TimeSpan.FromSeconds(4));
            try{
                var target=await Request(stream,port,read.Token);
                if(!target.StartsWith("/auth/callback?",StringComparison.Ordinal)){await Reply(stream,false,read.Token);continue;}
                var result=Callback(target,state,old.Client);
                await Reply(stream,true,read.Token);
                return (result.code,result.client,nonce,verifier,callback);
            }catch(OperationCanceledException)when(!token.IsCancellationRequested){}
            catch(IOException){}
            catch(ProviderError){await Reply(stream,false,token);throw;}
        }
    }
    // Solo se confía en claves de la autoridad del proveedor. Nunca se sigue
    // un enlace de claves procedente del JWT o de la devolución del navegador.
    internal static (string subject,string email) Validate(string jwt,JsonElement jwks,bool google,string client,string nonce,long now){
        var p=jwt.Split('.');
        if(p.Length!=3||nonce.Length==0||client.Length==0)throw Identity();
        using var header=JsonDocument.Parse(Decode(p[0]));
        var h=header.RootElement;
        string kid=S(h,"kid");
        if(S(h,"alg")!="RS256"||kid==""||h.TryGetProperty("crit",out _))throw Identity();
        var key=jwks.GetProperty("keys").EnumerateArray().FirstOrDefault(k=>S(k,"kid")==kid&&S(k,"kty")=="RSA"
            &&S(k,"use") is "" or "sig"&&S(k,"alg") is "" or "RS256");
        if(key.ValueKind!=JsonValueKind.Object)throw Identity();
        using var rsa=RSA.Create();
        rsa.ImportParameters(new RSAParameters{Modulus=Decode(S(key,"n")),Exponent=Decode(S(key,"e"))});
        if(!rsa.VerifyData(Encoding.ASCII.GetBytes(p[0]+"."+p[1]),Decode(p[2]),HashAlgorithmName.SHA256,RSASignaturePadding.Pkcs1))throw Identity();
        using var claims=JsonDocument.Parse(Decode(p[1]));
        var c=claims.RootElement;
        var aud=c.GetProperty("aud");
        bool validAudience=aud.ValueKind==JsonValueKind.Array
            ?aud.EnumerateArray().Any(a=>a.GetString()==client)&&(aud.GetArrayLength()==1||S(c,"azp")==client)
            :S(c,"aud")==client;
        bool issuer=google?S(c,"iss") is "https://accounts.google.com" or "accounts.google.com":S(c,"iss")=="https://auth.openai.com";
        if(!issuer||!validAudience||S(c,"azp")!=""&&S(c,"azp")!=client||S(c,"nonce")!=nonce||S(c,"sub")==""
           ||c.GetProperty("exp").GetInt64()<=now||c.TryGetProperty("nbf",out var nbf)&&nbf.GetInt64()>now+60
           ||c.TryGetProperty("iat",out var iat)&&iat.GetInt64()>now+60)throw Identity();
        return (S(c,"sub"),S(c,"email"));
    }
    async Task<JsonDocument> Load(string url,CancellationToken token){
        using var response=await http.GetAsync(url,token);
        response.EnsureSuccessStatusCode();
        return JsonDocument.Parse(await response.Content.ReadAsByteArrayAsync(token));
    }
    async Task<Login> Exchange(Login old,Dictionary<string,string> fields,string? nonce,CancellationToken token){
        fields["client_id"]=old.Client;
        if(!google)fields["resource"]=Resource;
        else if(old.Secret!="")fields["client_secret"]=old.Secret;
        using var content=new FormUrlEncodedContent(fields);
        using var response=await http.PostAsync(TokenEndpoint,content,token);
        if(!response.IsSuccessStatusCode){
            if((int)response.StatusCode is 400 or 401){
                using var problem=JsonDocument.Parse(await response.Content.ReadAsByteArrayAsync(token));
                string error=S(problem.RootElement,"error");
                if(nonce==null&&error is ("invalid_grant" or "invalid_client" or "refresh_token_expired" or "refresh_token_reused" or "refresh_token_revoked")){
                    Save(old.SignedOut());
                    throw Expired();
                }
                throw new ProviderError("El proveedor rechazó la autorización. Revisa el cliente y vuelve a iniciar sesión.");
            }
            throw new ProviderError("No se pudo comprobar el acceso. Prueba de nuevo más tarde.");
        }
        using var json=JsonDocument.Parse(await response.Content.ReadAsByteArrayAsync(token));
        var body=json.RootElement;
        string access=S(body,"access_token"),refresh=S(body,"refresh_token"),scope=S(body,"scope");
        if(!S(body,"token_type").Equals("Bearer",StringComparison.OrdinalIgnoreCase)||access==""||
           !body.TryGetProperty("expires_in",out var span)||!span.TryGetInt32(out int seconds)||seconds<=0)throw Identity();
        if(nonce!=null){
            var jwt=S(body,"id_token");
            using var keys=await Load(google?"https://www.googleapis.com/oauth2/v3/certs":"https://auth.openai.com/.well-known/jwks.json",token);
            var (subject,email)=Validate(jwt,keys.RootElement,google,old.Client,nonce,Now);
            if(old.Subject!=""&&old.Subject!=subject)throw new ProviderError("La cuenta no coincide. Olvida el registro anterior para cambiarla.");
            old=old with {Subject=subject,Email=email,IdToken=jwt};
        }
        return old with {Access=access,Refresh=refresh!=""||nonce!=null?refresh:old.Refresh,
            Scope=scope!=""||nonce!=null?scope:old.Scope,Expires=Now+seconds};
    }
    internal static void GoogleProject(string client,string project){
        if(!Regex.IsMatch(client,@"\A[A-Za-z0-9_\-]+\.apps\.googleusercontent\.com\z")
           ||!Regex.IsMatch(project,@"\A[a-z][a-z0-9\-]{4,28}[a-z0-9]\z"))
            throw new ProviderError("Indica el ID de cliente OAuth de escritorio y el ID del proyecto de Google Cloud.");
    }
    public async Task<Login> SignIn(string client,string secret,string project,CancellationToken cancel,string? selected=null){
        if(google)GoogleProject(client,project);
        using var timeout=CancellationTokenSource.CreateLinkedTokenSource(cancel);
        timeout.CancelAfter(TimeSpan.FromMinutes(4));
        var token=timeout.Token;
        Login old,active;
        using(var setup=await Lock(token)){
            active=Read();
            if(active.Client=="")Save(active);
            old=active;
            if(!google&&selected!=null)
                old=selected==""?new Login{Host=active.Host}:Accounts().SingleOrDefault(x=>x.Client==selected)??throw Identity();
            if(google){
                if(old.Client!=""&&old.Client!=client)throw new ProviderError("Olvida la conexión anterior para cambiar de cliente de Google.");
                old=old with {Client=client,Secret=secret,Project=project};
            }
        }
        var session=await Browser(old,token);
        using var lease=await Lock(token);
        var current=Read();
        if(current!=active||old.Host!=active.Host||old.Client!=""&&old.Client!=session.client)throw Identity();
        if(old.Client==""&&Accounts().Any(x=>x.Client==session.client))throw Identity();
        var next=await Exchange(old with {Client=session.client},new(){
            ["grant_type"]="authorization_code",["code"]=session.code,
            ["code_verifier"]=session.verifier,["redirect_uri"]=session.redirect
        },session.nonce,token);
        token.ThrowIfCancellationRequested();
        Save(next,true);
        return next;
    }
    public async Task Welcome(CancellationToken token){
        using var lease=await Lock(token);
        var current=Read();
        if(current.Allowed)Save(current with {Welcomed=true});
    }
    public async Task<Login> Access(CancellationToken token,bool force=false){
        using var lease=await Lock(token);
        var current=Read();
        if(!current.SignedIn)throw Expired();
        if(!current.Allowed)throw new ProviderError("La cuenta no ha dado permiso para generar contenido. Revisa Mi DJ.");
        if(!force&&current.Expires>Now+90)return current;
        if(current.Refresh==""){Save(current.SignedOut());throw Expired();}
        var value=await Exchange(current,new(){["grant_type"]="refresh_token",["refresh_token"]=current.Refresh},null,token);
        Save(value);
        if(!value.Allowed)throw new ProviderError("Falta permiso para generar contenido. Vuelve a conectar la cuenta.");
        return value;
    }
    public async Task<bool> SignOut(bool forget,CancellationToken token){
        using var lease=await Lock(token);
        var old=Read();
        bool revoked=!old.SignedIn;
        try{
            if(old.SignedIn){
                var form=new Dictionary<string,string>{{"token",old.Refresh==""?old.Access:old.Refresh}};
                string url="https://oauth2.googleapis.com/revoke";
                if(!google){
                    if(old.Refresh=="")return false;
                    using var discovery=await Load("https://auth.openai.com/.well-known/openid-configuration",token);
                    url=S(discovery.RootElement,"revocation_endpoint");
                    if(!Uri.TryCreate(url,UriKind.Absolute,out var uri)||uri.Scheme!="https"||uri.Host!="auth.openai.com"||!uri.IsDefaultPort||uri.UserInfo!="")return false;
                    form["client_id"]=old.Client;
                    form["token_type_hint"]=old.Refresh==""?"access_token":"refresh_token";
                }
                for(int attempt=0;attempt<2;attempt++){
                    try{
                        using var data=new FormUrlEncodedContent(form);
                        using var result=await http.PostAsync(url,data,token);
                        if(result.StatusCode==HttpStatusCode.OK)return true;
                        if((int)result.StatusCode<500)break;
                    }catch(HttpRequestException)when(attempt==0){}
                    await Task.Delay(500,token);
                }
            }
        }catch(Exception e)when(e is HttpRequestException or OperationCanceledException or JsonException){}
        finally{Save(forget?new Login{Host=old.Host}:old.SignedOut());}
        return revoked;
    }
}
