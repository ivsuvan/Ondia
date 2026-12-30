// SPDX-License-Identifier: GPL-3.0-only
using System;
using System.Collections.Generic;
using System.Text.Json.Serialization;
using System.IO;
using System.Linq;
using System.Net.Http;
using System.Net.Http.Headers;
using System.Net.Http.Json;
using System.Text;
using System.Text.Json;
using System.Threading;
using System.Threading.Tasks;

namespace Ondia;

public sealed class DjSettings {
    internal const string OpenEndpoint="https://api.openai.com/v1/chat/completions";
    internal static readonly string[] Writers={"Local","ChatGPT","Gemini","Grok","OpenAI","Compatible"};
    internal static readonly string[] Speakers={"Windows","Gemini","Grok","OpenAI","ElevenLabs"};
    internal static readonly Dictionary<string,string[]> VoiceList=new(){
        ["Gemini"]="Kore Zephyr Puck Charon Fenrir Leda Orus Aoede Callirrhoe Autonoe Enceladus Iapetus Umbriel Algieba Despina Erinome Algenib Rasalgethi Laomedeia Achernar Alnilam Schedar Gacrux Pulcherrima Achird Zubenelgenubi Vindemiatrix Sadachbia Sadaltager Sulafat".Split(),
        ["Grok"]="eve carina zagan helix orion luna iris altair zenith perseus helios lux kepler rigel cosmo celeste ursa sirius lumen castor naksh atlas aurora liora ara leo rex sal".Split(),
        ["OpenAI"]="coral alloy ash ballad echo sage shimmer verse marin cedar".Split()
    };
    public string Writer {get;set;}="";
    [JsonPropertyName("scriptVariety")] public string ScriptVariety {get;set;}="auto";
    public DjRotation Rotation {get;set;}=new();
    public bool GoogleOAuth {get;set;}
    [JsonPropertyName("keys")] public Dictionary<string,string> Keys {get;set;}=new();
    public Dictionary<string,string> Voices {get;set;}=new();
    public Dictionary<string,string> Models {get;set;}=new(){
        ["OpenAI"]="gpt-4.1-mini",["Grok"]="grok-4.7",["Gemini"]="gemini-3.8-flash"
    };
    public Dictionary<string,string> ChatNames {get;set;}=new();
    public string[] ChatModels {get;set;}=Array.Empty<string>();
    public string[] GrokVoices {get;set;}=Array.Empty<string>();
    internal string[] CatalogVoices(string id)=>id=="Grok"&&GrokVoices.Length>0?GrokVoices:VoiceList[id];
    public string[] ElevenVoices {get;set;}=Array.Empty<string>();
    public Dictionary<string,DjUsage> Usage {get;set;}=new();
    internal DjUsage Meter(string id){
        if(!Usage.TryGetValue(id,out var meter))Usage[id]=meter=new();
        meter.Today();
        return meter;
    }
    internal string Key(string id,bool voice=false)=>Keys.GetValueOrDefault(
        voice&&id=="OpenAI"&&Keys.GetValueOrDefault("openaivoz","")!=""?"openaivoz":id.ToLowerInvariant(),"");
    internal string Model(string id)=>Models.GetValueOrDefault(id,"");
    internal void Migrate(string endpoint,string model,string writerKey,string provider,string voice,string voiceKey){
        if(Writer!="")return;
        string original=endpoint==OpenEndpoint?"OpenAI":"Compatible";
        Writer=writerKey==""?"Local":original;
        Models[original]=model;
        Keys[original.ToLowerInvariant()]=writerKey;
        if(provider=="ElevenLabs")Keys[provider.ToLowerInvariant()]=voiceKey;
        if(provider=="OpenAI")Keys["openaivoz"]=voiceKey;
        Voices[provider]=voice;
    }
    internal void Catalog(string[] models){
        if(models.Length==0)throw new ProviderError("La cuenta no ofrece modelos de guion disponibles.");
        ChatModels=models;
        if(!models.Contains(Model("ChatGPT")))Models["ChatGPT"]=models[0];
    }
}

public sealed class DjUsage {
    public DateOnly Date {get;set;}
    public int Cap {get;set;}
    public int Requests {get;set;}
    public int Scripts {get;set;}
    public int Voices {get;set;}
    public int Errors {get;set;}
    public long Tokens {get;set;}
    public long Characters {get;set;}
    public string Limits {get;set;}="";
    public DateTimeOffset Sample {get;set;}
    public DateTimeOffset? Retry {get;set;}
    public bool Paused {get;set;}
    public DateTimeOffset QuotaSample {get;set;}
    public long Available {get;set;}
    public long Maximum {get;set;}
    internal bool RecentQuota=>QuotaSample<=DateTimeOffset.UtcNow&&DateTimeOffset.UtcNow-QuotaSample<TimeSpan.FromMinutes(1);
    internal bool LastRequest=>Cap>0&&Requests>=Cap-1||RecentQuota&&Available<=1;
    internal bool Exhausted=>Paused||Cap>0&&Requests>=Cap||RecentQuota&&Available==0;
    internal void Quota(long remaining,long limit){
        if(remaining<0||limit<0)return;
        Available=remaining;Maximum=limit;QuotaSample=DateTimeOffset.UtcNow;
    }
    internal void Today(){
        var today=DateOnly.FromDateTime(DateTime.Now);
        if(Date!=today){
            Requests=Scripts=Voices=Errors=0;
            Tokens=Characters=0;
            Date=today;
        }
        if(Retry<=DateTimeOffset.UtcNow){Retry=null;Paused=false;}
    }
    internal void Begin(){
        Today();
        if(Paused)throw new ProviderError(Retry!=null?$"Límite del proveedor. Reintenta tras {Retry.Value.ToLocalTime():g}.":"Proveedor en pausa. Consulta el uso y reanúdalo en Mi DJ.");
        if(Cap>0&&Requests>=Cap)throw new ProviderError("Has alcanzado el límite diario de Ondia para este proveedor.");
        if(RecentQuota&&Available==0)throw new ProviderError("El proveedor acaba de indicar que no quedan solicitudes. Espera antes de volver a intentarlo.");
        Requests++;
    }
    internal void Record(string sample){
        if(sample=="")return;
        Limits=sample;
        Sample=DateTimeOffset.Now;
    }
    internal void Headers(HttpResponseHeaders headers){
        string Value(string key)=>headers.TryGetValues("x-ratelimit-"+key,out var v)?v.FirstOrDefault()??"":"";
        var parts=new List<string>();
        foreach(string unit in new[]{"requests","tokens"}){
            if(!long.TryParse(Value("remaining-"+unit),out var n))continue;
            string max=long.TryParse(Value("limit-"+unit),out var m)?$" de {m}":"";
            if(unit=="requests")Quota(n,m);
            string reset=Value("reset-"+unit);
            if(reset.Length>32||!reset.All(c=>char.IsAsciiLetterOrDigit(c)||c=='.'))reset="";
            parts.Add($"{(unit=="requests"?"Peticiones":"Tokens")} restantes · {n}{max}"+(reset==""?"":" · reinicio "+reset));
        }
        Record(string.Join("\n",parts));
    }
    internal ProviderError Failure(string code,int status=0,RetryConditionHeaderValue? retry=null){
        if(code is "subscription_sharing_usage_limit_exceeded" or "subscription_sharing_usage_unavailable" or "rate_limit_exceeded" or "insufficient_quota"||status==429){
            Paused=true;
            Retry=retry?.Date;
            if(retry?.Delta is TimeSpan span&&span.TotalSeconds>0)Retry=DateTimeOffset.UtcNow+span;
            return new("Cuota agotada o temporalmente indisponible. Revisa los límites en Mi DJ.");
        }
        if(code is "subscription_sharing_user_not_eligible" or "subscription_sharing_unsupported_capability" or "subscription_sharing_route_not_supported"){
            Paused=true;Retry=null;
            return new("Tu plan, tu espacio de trabajo o el modelo elegido no permite esta petición. Revisa el acceso antes de reanudarlo.");
        }
        if(status==403)return new("Sin permiso para este servicio. Comprueba el plan, proyecto y modelo.");
        if(status==401)return new("Acceso rechazado. Vuelve a conectar la cuenta o revisa la clave.");
        return new("El proveedor rechazó la petición. Revisa el modelo, la voz y los permisos.");
    }
}

internal sealed class DjProviders(HttpClient http,DjSettings settings,string endpoint,ProviderLogin chat,ProviderLogin google,Func<string,string> decrypt) {
    const string Gemini="https://generativelanguage.googleapis.com/v1beta";
    const string Grok="https://api.grok.com/v1";
    const string Open="https://api.openai.com/v1";
    static string S(JsonElement item,string key)=>item.ValueKind==JsonValueKind.Object&&item.TryGetProperty(key,out var v)&&v.ValueKind==JsonValueKind.String?v.GetString()!:"";
    static long Count(JsonElement item,string usage="usage",string key="total_tokens")=>
        item.TryGetProperty(usage,out var info)&&info.ValueKind==JsonValueKind.Object&&info.TryGetProperty(key,out var n)&&n.ValueKind==JsonValueKind.Number&&n.TryGetInt64(out var v)&&v>0?v:0;
    internal static string[] Models(JsonElement root)=>root.GetProperty("models").EnumerateArray()
        .Where(x=>S(x,"visibility")=="list").Select(x=>S(x,"slug")).Where(x=>x!="").Distinct().ToArray();
    static string ResponseText(JsonElement response){
        var text=new StringBuilder();
        if(response.TryGetProperty("output",out var items))
            foreach(var item in items.EnumerateArray().Where(o=>S(o,"type")=="message"))
                foreach(var chunk in item.GetProperty("content").EnumerateArray().Where(c=>S(c,"type")=="output_text"))
                    text.Append(S(chunk,"text"));
        return text.ToString().Trim();
    }
    internal static async Task<string> ReadStream(TextReader lines,DjUsage meter,CancellationToken cancel){
        var output=new StringBuilder();
        long total=0;
        while(await lines.ReadLineAsync(cancel) is string line){
            total+=line.Length+1;
            if(total>16*1024*1024)throw new InvalidDataException();
            if(!line.StartsWith("data:",StringComparison.Ordinal))continue;
            string data=line[5..].Trim();
            if(data is "" or "[DONE]")continue;
            using var json=JsonDocument.Parse(data);
            var e=json.RootElement;
            switch(S(e,"type")){
                case "response.output_text.delta":output.Append(S(e,"delta"));break;
                case "response.completed":{
                    var response=e.GetProperty("response");
                    if(S(response,"status") is not ("" or "completed"))throw meter.Failure("");
                    meter.Tokens+=Count(response);
                    if(output.Length==0)output.Append(ResponseText(response));
                    if(output.Length==0)throw meter.Failure("");
                    return output.ToString().Trim();
                }
                case "response.incomplete":case "response.failed":case "error":{
                    var source=e.TryGetProperty("response",out var r)?r:e;
                    throw meter.Failure(source.TryGetProperty("error",out var error)?S(error,"code"):S(source,"code"));
                }
            }
        }
        throw new ProviderError("La respuesta quedó incompleta. Se descarta el guion.");
    }
    string ApiKey(string id,bool voice){
        string key=decrypt(settings.Key(id,voice));
        return key!=""?key:throw new ProviderError("Añade la clave de "+id+" en Mi DJ.");
    }
    // El destino compatible nunca puede recibir las credenciales de otro perfil.
    async Task<byte[]> Send(string id,bool voice,string url,object? body,CancellationToken cancel,bool stream=false){
        if(!Uri.TryCreate(url,UriKind.Absolute,out var address)||address.Scheme!="https"||address.UserInfo!="")
            throw new ProviderError("El proveedor necesita una dirección HTTPS válida.");
        var meter=settings.Meter(id);
        ProviderLogin? login=id=="ChatGPT"?chat:id=="Gemini"&&settings.GoogleOAuth?google:null;
        for(int attempt=0;;attempt++){
            using var req=new HttpRequestMessage(body==null?HttpMethod.Get:HttpMethod.Post,address);
            if(body!=null)req.Content=JsonContent.Create(body);
            if(login!=null){
                var account=await login.Access(cancel,attempt>0);
                req.Headers.Authorization=new AuthenticationHeaderValue("Bearer",account.Access);
                if(id=="Gemini")req.Headers.Add("x-goog-user-project",account.Project);
            }else{
                string key=ApiKey(id,voice);
                if(id=="Gemini")req.Headers.Add("x-goog-api-key",key);
                else if(id=="ElevenLabs")req.Headers.Add("xi-api-key",key);
                else req.Headers.Authorization=new AuthenticationHeaderValue("Bearer",key);
            }
            cancel.ThrowIfCancellationRequested();
            using var response=await http.SendAsync(req,stream?HttpCompletionOption.ResponseHeadersRead:HttpCompletionOption.ResponseContentRead,cancel);
            meter.Headers(response.Headers);
            using var timeout=CancellationTokenSource.CreateLinkedTokenSource(cancel);
            timeout.CancelAfter(TimeSpan.FromSeconds(60));
            if(stream&&response.IsSuccessStatusCode){
                using var lines=new StreamReader(await response.Content.ReadAsStreamAsync(timeout.Token),Encoding.UTF8);
                return Encoding.UTF8.GetBytes(await ReadStream(lines,meter,timeout.Token));
            }
            if(stream)await response.Content.LoadIntoBufferAsync(1024*1024).WaitAsync(timeout.Token);
            var buffer=await response.Content.ReadAsByteArrayAsync(cancel);
            if(response.IsSuccessStatusCode)return buffer;
            if((int)response.StatusCode==401&&attempt==0&&login!=null)continue;
            string code="";
            try{
                using var problem=JsonDocument.Parse(buffer);
                if(problem.RootElement.TryGetProperty("error",out var error))code=S(error,"code");
            }catch(JsonException){}
            throw meter.Failure(code,(int)response.StatusCode,response.Headers.RetryAfter);
        }
    }
    public async Task LoadGrokVoices(CancellationToken token){
        using var json=JsonDocument.Parse(await Send("Grok",true,Grok+"/tts/voices",null,token));
        var voices=json.RootElement.GetProperty("voices").EnumerateArray()
            .Select(x=>S(x,"voice_id")).Where(x=>x.Length is >0 and <129).Distinct().ToArray();
        if(voices.Length==0)throw new ProviderError("Grok no devolvió voces disponibles.");
        settings.GrokVoices=voices;
    }
    async Task LoadElevenVoices(CancellationToken token){
        const string url="https://api.elevenlabs.io/v2/voices?page_size=100";
        var seen=new HashSet<string>();
        var choices=new Dictionary<string,string>();
        string page="";
        do{
            string next=page==""?url:url+"&next_page_token="+Uri.EscapeDataString(page);
            using var json=JsonDocument.Parse(await Send("ElevenLabs",true,next,null,token));
            var root=json.RootElement;
            foreach(var item in root.GetProperty("voices").EnumerateArray()){
                string id=S(item,"voice_id");
                if(id!="")choices[id]=id+" · "+S(item,"name");
            }
            page=S(root,"next_page_token");
        }while(page!=""&&seen.Add(page)&&seen.Count<100);
        settings.ElevenVoices=choices.Values.ToArray();
    }
    public async Task Probe(string id,CancellationToken token){
        if(id=="ElevenLabs"){await LoadElevenVoices(token);return;}
        var url=id switch{
            "ChatGPT" or "OpenAI"=>Open+"/models","Gemini"=>Gemini+"/models","Grok"=>Grok+"/models",
            _=>throw new ProviderError("Para probar el guionista compatible, pide una presentación.")
        };
        bool voice=id=="OpenAI"&&settings.Key(id)=="";
        using var json=JsonDocument.Parse(await Send(id,voice,url,null,token));
        var root=json.RootElement;
        if(id=="ChatGPT"){
            settings.Catalog(Models(root));
            settings.ChatNames.Clear();
            foreach(var model in root.GetProperty("models").EnumerateArray()){
                string slug=S(model,"slug"),name=S(model,"display_name");
                if(name!=""&&settings.ChatModels.Contains(slug))settings.ChatNames[slug]=name;
            }
        }
    }
    public async Task<string> Write(string role,string data,CancellationToken cancel){
        string id=settings.Writer,model=settings.Model(id);
        var meter=settings.Meter(id);
        if(model==""||id=="ChatGPT"&&!settings.ChatModels.Contains(model))
            throw new ProviderError("Elige un modelo disponible en Mi DJ.");
        meter.Begin();
        try{
            string result;
            if(id=="ChatGPT"){
                var body=new{model,instructions=role,input=new[]{new{role="user",content=data}},store=false,stream=true};
                result=Encoding.UTF8.GetString(await Send(id,false,Open+"/responses",body,cancel,stream:true));
            }else if(id=="Grok"){
                var body=new{model,input=new[]{new{role="system",content=role},new{role="user",content=data}},store=false};
                using var json=JsonDocument.Parse(await Send(id,false,Grok+"/responses",body,cancel));
                var root=json.RootElement;
                if(S(root,"status")!="completed")throw meter.Failure("");
                meter.Tokens+=Count(root);
                result=ResponseText(root);
            }else if(id=="Gemini"){
                var body=new{systemInstruction=new{parts=new[]{new{text=role}}},contents=new[]{new{role="user",parts=new[]{new{text=data}}}}};
                string url=Gemini+"/models/"+Uri.EscapeDataString(model)+":generateContent";
                using var json=JsonDocument.Parse(await Send(id,false,url,body,cancel));
                var root=json.RootElement;
                meter.Tokens+=Count(root,"usageMetadata","totalTokenCount");
                var candidate=root.GetProperty("candidates")[0];
                if(S(candidate,"finishReason") is not ("" or "STOP"))throw meter.Failure("");
                result=string.Concat(candidate.GetProperty("content").GetProperty("parts").EnumerateArray()
                    .Where(x=>!x.TryGetProperty("thought",out var thought)||thought.ValueKind!=JsonValueKind.True)
                    .Select(x=>S(x,"text"))).Trim();
            }else{
                string url=id switch{
                    "OpenAI"=>DjSettings.OpenEndpoint,"Compatible"=>endpoint,
                    _=>throw new ProviderError("Elige un proveedor en Mi DJ.")
                };
                var body=new{model,messages=new[]{new{role="system",content=role},new{role="user",content=data}}};
                using var json=JsonDocument.Parse(await Send(id,false,url,body,cancel));
                var root=json.RootElement;
                meter.Tokens+=Count(root);
                var choice=root.GetProperty("choices")[0];
                if(S(choice,"finish_reason") is not ("" or "stop"))throw meter.Failure("");
                result=S(choice.GetProperty("message"),"content").Trim();
            }
            if(result=="")throw meter.Failure("");
            meter.Scripts++;
            return result;
        }catch(OperationCanceledException)when(cancel.IsCancellationRequested){throw;}
        catch{meter.Errors++;throw;}
    }
    internal static byte[] Audio(JsonElement root){
        if(S(root,"status") is not ("" or "completed"))throw new InvalidDataException();
        foreach(var step in root.GetProperty("steps").EnumerateArray().Where(x=>S(x,"type")=="model_output")){
            foreach(var part in step.GetProperty("content").EnumerateArray().Where(x=>S(x,"type")=="audio")){
                byte[] audio=part.GetProperty("data").GetBytesFromBase64();
                if(audio.Length>=44&&audio.AsSpan(0,4).SequenceEqual("RIFF"u8)&&audio.AsSpan(8,4).SequenceEqual("WAVE"u8))
                    return audio;
            }
        }
        throw new ProviderError("Gemini no ha devuelto audio WAV.");
    }
    public async Task<byte[]> Speak(string id,string voice,string text,CancellationToken cancel){
        var meter=settings.Meter(id);
        if(DjSettings.VoiceList.ContainsKey(id)&&!settings.CatalogVoices(id).Contains(voice))
            throw new ProviderError("Selecciona una voz disponible de "+id+" en Mi DJ.");
        meter.Begin();
        try{
            byte[] audio;
            switch(id){
                case "OpenAI":
                    audio=await RealtimeVoice.Speak(ApiKey(id,true),voice,text,meter,cancel);
                    break;
                case "Gemini":{
                    var annotation=new{type="speech_metadata",style="Conversación cercana y natural en español de España."};
                    var content=new[]{new{type="text",text,annotations=new[]{annotation}}};
                    var body=new{model="gemini-3.8-flash-tts",input=new[]{new{type="user_input",content}},
                        response_format=new{type="audio"},generation_config=new{speech_config=new[]{new{voice}}}};
                    using var json=JsonDocument.Parse(await Send(id,true,Gemini+"/interactions",body,cancel));
                    audio=Audio(json.RootElement);
                    meter.Tokens+=Count(json.RootElement);
                    break;
                }
                case "Grok":audio=await Send(id,true,Grok+"/tts",new{text,voice_id=voice,language="es-ES"},cancel);break;
                case "ElevenLabs":
                    if(voice==""||voice is "." or "..")throw new ProviderError("Indica el ID de voz de ElevenLabs.");
                    audio=await Send(id,true,"https://api.elevenlabs.io/v1/text-to-speech/"+Uri.EscapeDataString(voice),new{text,model_id="eleven_multilingual_v2"},cancel);
                    break;
                default:throw new ProviderError("Elige un proveedor de voz.");
            }
            if(audio.Length<44)throw new InvalidDataException();
            meter.Voices++;
            meter.Characters+=text.Length;
            return audio;
        }catch(OperationCanceledException)when(cancel.IsCancellationRequested){throw;}
        catch{meter.Errors++;throw;}
    }
}
