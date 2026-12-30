// SPDX-License-Identifier: GPL-3.0-only
using System;
using System.Collections.Generic;
using System.IO;
using System.Linq;
using System.Net;
using System.Net.Http;
using System.Net.Http.Headers;
using System.Security.Cryptography;
using System.Text;
using System.Text.Json;
using System.Threading;
using System.Threading.Tasks;
using Ondia;

internal static class AccountTests {
    static int checks;
    static void Check(bool value,string name){
        if(!value)throw new Exception(name);
        checks++;
    }
    static void Reject(Action run,string name){
        try{run();}
        catch(ProviderError){checks++;return;}
        throw new Exception(name);
    }
    static async Task RejectAsync(Func<Task> run,string name){
        try{await run();}
        catch(ProviderError){checks++;return;}
        throw new Exception(name);
    }
    internal static async Task Run(){
        Check(ProviderLogin.Challenge("dBjftJeZ4CVP-mB92K27uhbUJU1p1r_wW1gFWFOEjXk")=="E9Melhoa2OwvFrEMTJguCHaoeK1t8URWbuGJSstw-cM","PKCE de RFC 7636");
        const string callback="/auth/callback?state=xyz&code=once";
        Check(ProviderLogin.Callback(callback+"&client_id=oaiapp_1","xyz","")==("once","oaiapp_1"),"Registro dinámico");
        Check(ProviderLogin.Callback(callback,"xyz","saved")==("once","saved"),"Reautorización sin cambio de cliente");
        Reject(()=>ProviderLogin.Callback(callback+"&client_id=bad","xyz","saved"),"Cliente diferente");
        Reject(()=>ProviderLogin.Callback(callback,"xyz",""),"Falta registro");
        Reject(()=>ProviderLogin.Callback(callback+"&state=xyz","xyz","saved"),"Parámetro duplicado");
        Reject(()=>ProviderLogin.Callback(callback,"wrong","saved"),"Estado equivocado");
        Reject(()=>ProviderLogin.Callback(callback+"&error=access_denied","xyz","saved"),"Permiso denegado");
        Reject(()=>ProviderLogin.GoogleProject("invalid","prueba-demo"),"Validar cliente de Google");
        ProviderLogin.GoogleProject("123-example.apps.googleusercontent.com","prueba-demo");
        SignedIdentity();
        var legacy=new DjSettings();
        legacy.Migrate("https://my.example/v1/chat/completions","special","protected1","OpenAI","coral","protected2");
        Check(legacy.Writer=="Compatible"&&legacy.Key("Compatible")=="protected1"&&legacy.Model("Compatible")=="special","Migrar guion");
        Check(legacy.Key("OpenAI",true)=="protected2"&&legacy.Key("OpenAI")=="","Separar credenciales de voz");
        legacy.Migrate(DjSettings.OpenEndpoint,"unused","","ElevenLabs","","");
        Check(legacy.Writer=="Compatible","Migración única");
        var app=new DjSettings();
        app.Migrate(DjSettings.OpenEndpoint,"original","old","ElevenLabs","custom","tts");
        Check(app.Writer=="OpenAI"&&app.Model("OpenAI")=="original"&&app.Voices["ElevenLabs"]=="custom"&&app.Key("ElevenLabs")=="tts","Migrar OpenAI y ElevenLabs");
        Check(!DjSettings.Speakers.Contains("ChatGPT")&&!DjSettings.Writers.Contains("ElevenLabs"),"Capacidades separadas");
        Check(DjSettings.VoiceList["Gemini"].Distinct().Count()==30&&DjSettings.VoiceList["Grok"].Distinct().Count()==28&&DjSettings.VoiceList["OpenAI"].Distinct().Count()==10,"Voces integradas");
        string folder=Directory.CreateTempSubdirectory("ondia-test").FullName;
        try{await Providers(folder);}finally{Directory.Delete(folder,true);}
        await Variety();
        Console.WriteLine($"OK · {checks} comprobaciones de cuentas, cuotas, guion, voces y variedad");
    }
    static void SignedIdentity(){
        using var key=RSA.Create(2048);
        var pub=key.ExportParameters(false);
        var keys=JsonSerializer.SerializeToElement(new{keys=new[]{new{kty="RSA",kid="test",e=ProviderLogin.B64(pub.Exponent!),n=ProviderLogin.B64(pub.Modulus!)}}});
        string Sign(string iss,string client,string nonce,int expires){
            string header=ProviderLogin.B64(JsonSerializer.SerializeToUtf8Bytes(new{kid="test",alg="RS256"}));
            string body=ProviderLogin.B64(JsonSerializer.SerializeToUtf8Bytes(new{iss,aud=client,sub="person",email="a@example.test",exp=expires,nonce}));
            string input=header+"."+body;
            return input+"."+ProviderLogin.B64(key.SignData(Encoding.ASCII.GetBytes(input),HashAlgorithmName.SHA256,RSASignaturePadding.Pkcs1));
        }
        foreach(bool google in new[]{true,false}){
            string good=Sign(google?"https://accounts.google.com":"https://auth.openai.com","desktop","nonce",270);
            Check(ProviderLogin.Validate(good,keys,google,"desktop","nonce",240)==("person","a@example.test"),"Identidad firmada");
            Reject(()=>ProviderLogin.Validate(good,keys,!google,"desktop","nonce",240),"Emisor incorrecto");
            Reject(()=>ProviderLogin.Validate(good,keys,google,"desktop","wrong",240),"Nonce distinto");
            Reject(()=>ProviderLogin.Validate(good,keys,google,"desktop","nonce",280),"Caducidad");
            Reject(()=>ProviderLogin.Validate(good,keys,google,"other","nonce",240),"Audiencia incorrecta");
        }
    }
    sealed class Handler:HttpMessageHandler {
        internal readonly Queue<Func<HttpRequestMessage,string,HttpResponseMessage>> Steps=new();
        protected override async Task<HttpResponseMessage> SendAsync(HttpRequestMessage req,CancellationToken cancel){
            var body=req.Content==null?"":await req.Content.ReadAsStringAsync(cancel);
            return Steps.Dequeue()(req,body);
        }
    }
    static HttpResponseMessage Reply(string value,HttpStatusCode status=HttpStatusCode.OK)=>new(status){Content=new StringContent(value)};
    static async Task Providers(string folder){
        var server=new Handler();
        using var http=new HttpClient(server);
        var chat=new ProviderLogin(http,folder,false,x=>x,x=>x);
        var google=new ProviderLogin(http,folder,true,x=>x,x=>x);
        var sample=new Login{Client="demo",Subject="subject",Access="temporary",Refresh="replace",IdToken="signed",Scope="chatgpt.tokens.use.direct"};
        void Set(string name,Login login,params Login[] more)=>File.WriteAllText(Path.Combine(folder,name+".dpapi"),JsonSerializer.Serialize(new ProviderLogin.Sessions(login,more)));
        var first=chat.Authorize(new(),"http://127.0.0.1:7777/auth/callback","state","nonce","pkce");
        Check(first.Contains("dynamic_agent_client")&&first.Contains("agent_name_hint=Ondia")&&first.Contains("ext_agent_host_id")&&first.Contains("code_challenge_method=S256"),"Primer registro");
        var next=chat.Authorize(sample,"http://127.0.0.1:7777/auth/callback","state","nonce","pkce");
        Check(next.Contains("client_id=demo")&&next.Contains("id_token_hint=signed")&&!next.Contains("agent_name_hint")&&!next.Contains("temporary")&&!next.Contains("replace"),"Retorno sin claves en la URL");
        Set("chatgpt",sample,sample with {Client="other",Subject="third",Access="only-theirs"});
        server.Steps.Enqueue((req,body)=>{
            Check(req.RequestUri!.Host=="auth.openai.com"&&body.Contains("grant_type=refresh_token")&&body.Contains("client_id=demo")&&body.Contains("refresh_token=replace")&&!body.Contains("scope="),"Rotación de sesión");
            return Reply("""{"access_token":"new","token_type":"Bearer","refresh_token":"rotated","expires_in":3600}""");
        });
        Check((await chat.Access(default)).Allowed&&chat.Read().Refresh=="rotated","Conservar permisos y nueva renovación");
        Check(chat.Accounts().Length==2&&chat.Accounts()[1].Access=="only-theirs","Aislar registros");
        var settings=new DjSettings{Writer="ChatGPT"};
        var api=new DjProviders(http,settings,"https://my.example/v1/chat/completions",chat,google,x=>x);
        server.Steps.Enqueue((req,body)=>{
            Check(req.RequestUri!.AbsoluteUri=="https://api.openai.com/v1/models"&&req.Headers.Authorization?.Parameter=="new","Catálogo con OAuth");
            return Reply("""{"models":[{"slug":"hide","visibility":"hidden"},{"slug":"show","display_name":"Modelo de prueba","visibility":"list"}]}""");
        });
        await api.Probe("ChatGPT",default);
        Check(settings.Model("ChatGPT")=="show"&&settings.ChatModels.Length==1&&settings.ChatNames["show"]=="Modelo de prueba","Modelos visibles");
        server.Steps.Enqueue((req,body)=>{
            var payload=JsonDocument.Parse(body).RootElement;
            Check(req.RequestUri!.AbsolutePath=="/v1/responses"&&!payload.GetProperty("store").GetBoolean()&&payload.GetProperty("stream").GetBoolean()&&payload.GetProperty("model").GetString()=="show","Responses SSE");
            return Reply("""
                event: response.output_text.delta
                data: {"type":"response.output_text.delta","delta":"Hola"}

                data: {"type":"response.output_text.delta","delta":" de nuevo."}
                data: {"type":"response.completed","response":{"status":"completed","usage":{"total_tokens":117}}}
                """);
        });
        Check(await api.Write("intro","test",default)=="Hola de nuevo.","Reconstruir solo el resultado");
        var plan=settings.Meter("ChatGPT");
        Check(plan.Scripts==1&&plan.Tokens==117&&plan.Requests==1,"Contar el consumo real");
        await RejectAsync(()=>DjProviders.ReadStream(new StringReader("data: {\"type\":\"response.output_text.delta\",\"delta\":\"cortado\"}"),plan,default),"Descartar texto incompleto");
        await RejectAsync(()=>DjProviders.ReadStream(new StringReader("data: {\"type\":\"response.failed\",\"response\":{\"error\":{\"code\":\"subscription_sharing_usage_limit_exceeded\"}}}"),plan,default),"Agotamiento en SSE");
        Check(plan.Paused&&plan.Retry==null,"No inventar renovaciones");
        await RejectAsync(()=>api.Write("ignored","no call",default),"No reenviar sin margen");
        server.Steps.Enqueue((req,body)=>Reply("""{"revocation_endpoint":"https://auth.openai.com/oauth/revoke"}"""));
        server.Steps.Enqueue((req,body)=>{
            Check(body.Contains("token=rotated")&&body.Contains("token_type_hint=refresh_token")&&body.Contains("client_id=demo"),"Revocar renovación vigente");
            return Reply("");
        });
        Check(await chat.SignOut(false,default)&&!chat.Read().SignedIn&&chat.Read().Client=="demo"&&chat.Read().IdToken==""&&chat.Accounts().Length==2,"Cerrar sesión guardando registro");
        settings.Writer="Gemini";settings.Keys["gemini"]="google-key";
        server.Steps.Enqueue((req,body)=>{
            Check(req.Headers.GetValues("x-goog-api-key").Single()=="google-key"&&req.Headers.Authorization==null&&req.RequestUri!.AbsolutePath.EndsWith("gemini-3.8-flash:generateContent"),"Gemini por clave");
            var r=Reply("""{"candidates":[{"content":{"parts":[{"text":"privado","thought":true},{"text":"Público"}]}}],"usageMetadata":{"totalTokenCount":42}}""");
            r.Headers.Add("x-ratelimit-remaining-requests","5");r.Headers.Add("x-ratelimit-limit-requests","10");
            return r;
        });
        Check(await api.Write("test","song",default)=="Público"&&settings.Meter("Gemini").Tokens==42&&settings.Meter("Gemini").Available==5,"Filtrar pensamientos y leer cuotas");
        Set("google",sample with {Project="proyecto-demo",Scope=ProviderLogin.Cloud,Expires=DateTimeOffset.UtcNow.ToUnixTimeSeconds()+3600});
        settings.GoogleOAuth=true;
        var wav=RealtimeVoice.Wave(new byte[4800]);
        Check(wav.Length==4844&&BitConverter.ToInt32(wav,24)==24000&&BitConverter.ToInt32(wav,40)==4800,"PCM de Realtime a WAV");
        var realtime=JsonDocument.Parse(RealtimeVoice.Request("coral","Frase")).RootElement;
        Check(realtime.GetProperty("response").GetProperty("audio").GetProperty("output").GetProperty("voice").GetString()=="coral","Voz elegida de Realtime");
        server.Steps.Enqueue((req,body)=>{
            Check(req.RequestUri!.AbsolutePath=="/v1beta/interactions"&&req.Headers.GetValues("x-goog-user-project").Single()=="proyecto-demo"&&!req.Headers.Contains("x-goog-api-key")&&req.Headers.Authorization?.Parameter=="temporary","Gemini por OAuth sin mezclar credenciales");
            Check(body.Contains("gemini-3.8-flash-tts")&&body.Contains("Kore")&&body.Contains("speech_config"),"Gemini TTS");
            return Reply(JsonSerializer.Serialize(new{steps=new[]{new{type="model_output",content=new[]{new{type="audio",data=wav}}}}}));
        });
        Check((await api.Speak("Gemini","Kore","Prueba",default)).SequenceEqual(wav),"WAV de Gemini");
        settings.Keys["elevenlabs"]="eleven-demo";
        server.Steps.Enqueue((req,body)=>{
            Check(req.Headers.GetValues("xi-api-key").Single()=="eleven-demo"&&req.RequestUri!.AbsolutePath=="/v2/voices","Consultar voces de ElevenLabs");
            return Reply("""{"voices":[{"voice_id":"sample","name":"Una"}],"next_page_token":"page 2"}""");
        });
        server.Steps.Enqueue((req,body)=>{
            Check(req.RequestUri!.Query.Contains("next_page_token=page%202"),"Paginación protegida");
            return Reply("""{"voices":[{"voice_id":"sample2","name":"Dos"}],"next_page_token":"page 2"}""");
        });
        await api.Probe("ElevenLabs",default);
        Check(settings.ElevenVoices.Length==2&&settings.ElevenVoices[1].StartsWith("sample2"),"Conservar todas las páginas sin bucles");
        settings.Writer="Grok";settings.Keys["grok"]="xai-key";
        server.Steps.Enqueue((req,body)=>{
            Check(req.RequestUri!.AbsoluteUri=="https://api.grok.com/v1/responses"&&req.Headers.Authorization?.Parameter=="xai-key"&&body.Contains("grok-4.7")&&body.Contains("\"store\":false"),"Guion de Grok");
            return Reply("""{"status":"completed","output":[{"type":"reasoning"},{"type":"message","content":[{"type":"output_text","text":"Prueba"}]}],"usage":{"total_tokens":12}}""");
        });
        Check(await api.Write("test","song",default)=="Prueba","Texto de Grok");
        server.Steps.Enqueue((req,body)=>{
            Check(req.RequestUri!.AbsoluteUri=="https://api.grok.com/v1/tts"&&body.Contains("\"voice_id\":\"eve\"")&&body.Contains("\"language\":\"es-ES\""),"Grok TTS");
            return new(HttpStatusCode.OK){Content=new ByteArrayContent(new byte[200])};
        });
        Check((await api.Speak("Grok","eve","Prueba",default)).Length==200&&settings.Meter("Grok").Characters==6,"Voz y caracteres");
        server.Steps.Enqueue((req,body)=>{
            Check(req.RequestUri!.AbsolutePath=="/v1/tts/voices","Catálogo de Grok");
            return Reply("""{"voices":[{"voice_id":"eve","name":"Eve"},{"voice_id":"new"}]}""");
        });
        await api.LoadGrokVoices(default);
        Check(settings.CatalogVoices("Grok").SequenceEqual(new[]{"eve","new"}),"Voces del catálogo actualizado");
        await RejectAsync(()=>api.Speak("Grok","not-a-voice","",default),"Rechazar voz inválida");
        server.Steps.Enqueue((req,body)=>{
            var r=Reply("""{"error":{"code":"rate_limit_exceeded"}}""",HttpStatusCode.TooManyRequests);
            r.Headers.RetryAfter=new RetryConditionHeaderValue(TimeSpan.FromMinutes(2));return r;
        });
        await RejectAsync(()=>api.Write("test","song",default),"Pausa HTTP 429");
        Check(settings.Meter("Grok").Paused&&settings.Meter("Grok").Retry>DateTimeOffset.UtcNow,"Respetar Retry-After");
        string json=JsonSerializer.Serialize(settings);
        Check(json.Contains("\"grok\":\"xai-key\"")&&!json.Contains("only-theirs")&&!json.Contains("temporary")&&!json.Contains("rotated")&&!json.Contains("proyecto-demo"),"Separar cuentas OAuth de las opciones");
        Set("chatgpt",sample);
        server.Steps.Enqueue((req,body)=>Reply("""{"error":"temporarily_unavailable"}""",HttpStatusCode.ServiceUnavailable));
        await RejectAsync(()=>chat.Access(default),"Distinguir error temporal");
        Check(chat.Read().SignedIn,"No borrar credenciales en un error temporal");
        server.Steps.Enqueue((req,body)=>Reply("""{"error":"invalid_grant"}""",HttpStatusCode.BadRequest));
        await RejectAsync(()=>chat.Access(default),"Renovación revocada");
        Check(!chat.Read().SignedIn&&chat.Read().Client=="demo","Eliminar la sesión revocada sin perder el registro");
        Check(server.Steps.Count==0,"Secuencia simulada completa");
    }
    static async Task Variety(){
        var s=new DjSettings{Writer="Grok"};
        var meter=s.Meter("Grok");
        Check(s.ScriptVariety=="auto"&&DjRotation.Effective("auto",meter)=="balanced","Margen desconocido");
        meter.Cap=100;meter.Requests=10;
        Check(DjRotation.Effective("auto",meter)=="fresh","Margen amplio");
        meter.Quota(2,50);
        Check(DjRotation.Effective("auto",meter)=="save","Usar el límite más restrictivo");
        meter.QuotaSample=DateTimeOffset.UtcNow.AddMinutes(-3);
        Check(DjRotation.Effective("auto",meter)=="fresh","Ignorar una lectura antigua");
        meter.Requests=95;Check(DjRotation.Effective("auto",meter)=="save","Poco margen local");
        meter.Requests=100;Reject(meter.Begin,"No sobrepasar el tope diario");
        meter.Date=meter.Date.AddDays(-1);meter.Today();Check(meter.Cap==100&&meter.Requests==0,"Restablecer solo uso diario");
        int calls=0;
        Task<string> Play(string title="A",string personality="personal",string voice="Windows")=>s.Rotation.Intro(s,title,"Ada","rock","prev",personality,voice,
            (role,content,token)=>Task.FromResult("Presentación "+(++calls)),default);
        s.ScriptVariety="save";
        var first=await Play();var again=await Play();
        Check(first!=again&&calls==1,"Ahorro evita repetir dos veces seguidas sin gasto extra");
        Check(await Play()==first&&calls==1,"Reutilizar tras una variación");
        await Play("B");Check(calls==2,"Separar canciones");
        await Play("A","otra");Check(calls==3,"Invalidar al cambiar de personalidad");
        s.ScriptVariety="balanced";
        for(int i=0;i<12;i++)await Play(i%2==0?"A":"B");
        Check(calls>5&&calls<15,"Equilibrada alterna reutilización y generación");
        s.ScriptVariety="fresh";int before=calls;
        for(int i=0;i<5;i++)await Play();
        Check(calls==before+5,"Máxima variedad omite la caché");
        meter.Requests=99;before=calls;await Play(voice:"Grok");
        Check(calls==before,"Reservar una petición para voz cuando comparte límite");
        meter.Requests=100;await Play();Check(calls==before,"Agotado el guion sigue en local");
        string saved=JsonSerializer.Serialize(s);
        Check(saved.Contains("\"scriptVariety\":\"fresh\"")&&JsonSerializer.Deserialize<DjSettings>(saved)!.ScriptVariety=="fresh","Persistencia de variedad");
        s.Writer="Local";var local=new HashSet<string>();
        for(int i=0;i<9;i++)local.Add(await Play());
        Check(local.Count==9,"Variedad local sin repetición inmediata");
    }
}
