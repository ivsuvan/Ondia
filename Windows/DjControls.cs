// SPDX-License-Identifier: GPL-3.0-only
using System;
using System.Collections.Generic;
using System.Diagnostics;
using System.IO;
using System.Linq;
using System.Speech.Synthesis;
using System.Threading;
using System.Threading.Tasks;
using System.Windows;
using System.Windows.Controls;

namespace Ondia;

public partial class MainWindow {
    static readonly Dictionary<string,(string features,string access,string usage)> services=new(){
        ["ChatGPT"]=("Solo guion · plan de ChatGPT","","https://chatgpt.com/settings/usage"),
        ["Gemini"]=("Guion y voz · proyecto de Google","https://aistudio.google.com/apikey","https://aistudio.google.com/usage"),
        ["Grok"]=("Guion y voz · clave de xAI","https://console.x.ai","https://console.x.ai"),
        ["OpenAI"]=("Guion y voz Realtime · API","https://platform.openai.com/api-keys","https://platform.openai.com/usage"),
        ["ElevenLabs"]=("Solo voz · clave e ID de voz","https://elevenlabs.io/app/settings/api-keys","https://elevenlabs.io/app/usage"),
        ["Compatible"]=("Solo guion · URL de Chat Completions","","")
    };
    void Link(string title,string url){
        Add(title,()=>OpenLink(url));
    }
    void OpenLink(string url){
        try{Process.Start(new ProcessStartInfo(url){UseShellExecute=true});}
        catch{Note("No se pudo abrir el navegador.");}
    }
    bool Connected(string id,bool voice=false){
        try{
            return id switch{
                "Local" or "Windows"=>true,
                "ChatGPT"=>chatLogin.Read().Allowed,
                "Gemini" when db.Ai.GoogleOAuth=>googleLogin.Read().Allowed,
                _=>Catalog.Unprotect(db.Ai.Key(id,voice))!=""
            };
        }catch(ProviderError){return false;}
    }
    string Summary(string id){
        var m=db.Ai.Meter(id);
        string access=id switch{
            "ChatGPT"=>"Plan de ChatGPT",
            "Gemini" when db.Ai.GoogleOAuth=>"OAuth de Google",
            _=>"Clave API"
        };
        bool ready=Connected(id)||Connected(id,true);
        string status=m.Exhausted?"En pausa o sin margen":ready?access+" · configurado":"Sin configurar";
        return $"{status}  ·  Hoy {m.Requests}"+(m.Cap>0?$" de {m.Cap}":"")+" solicitudes";
    }
    void DjAccounts(){
        Section("Cuentas y uso");
        Hint("Conecta las cuentas primero. Después elige por separado quién escribe y quién habla.");
        var account=Choice("Proveedor",services.Keys.ToArray(),db.Ai.Writer=="Local"?"ChatGPT":db.Ai.Writer);
        var status=Text("");
        refreshUsage=()=>{
            var id=(string)account.SelectedItem;
            status.Text=services[id].features+"\n"+Summary(id);
        };
        account.SelectionChanged+=(_,_)=>refreshUsage?.Invoke();
        refreshUsage();
        Add("Gestionar cuenta y límites",()=>AccountPage((string)account.SelectedItem));
        Section("Presentaciones");
    }
    static string[] InstalledVoices(){
        try{
            using var tts=new SpeechSynthesizer();
            return tts.GetInstalledVoices().Where(x=>x.Enabled).Select(x=>x.VoiceInfo.Name).ToArray();
        }catch{return Array.Empty<string>();}
    }
    void DjControls(CheckBox enabled,ComboBox interval,TextBox profile){
        var variety=Choice("Variedad de los guiones",DjRotation.Names,DjRotation.Names[Math.Max(0,Array.IndexOf(DjRotation.Values,db.Ai.ScriptVariety))]);
        var varietyText=Text("",13,true);
        void VarietyChanged()=>varietyText.Text=variety.SelectedIndex switch{
            1=>"Recupera presentaciones guardadas de la canción y alterna con frases locales para ahorrar guion.",
            2=>"Alterna guiones guardados y nuevos. Evita las tres últimas presentaciones.",
            3=>"Pide un guion nuevo y evita las ocho últimas presentaciones. Puede aumentar el consumo.",
            _=>"Adapta la variedad a los límites conocidos. Con poco margen reutiliza más y, sin información, elige Equilibrada."
        };
        variety.SelectionChanged+=(_,_)=>VarietyChanged();
        VarietyChanged();
        Hint("La reutilización ahorra texto. Una voz externa puede consumir cuota en cada intervención.");
        Add("Borrar guiones guardados en este equipo",()=>{db.Ai.Rotation.Clear();Save();Note("Se han borrado los guiones guardados.");});
        Section("Guion");
        var author=Choice("Guionista",DjSettings.Writers,db.Ai.Writer);
        var writing=Text("",13,true);
        var chatLabel=Text("Modelo del plan de ChatGPT",13,true);
        var chatModel=Choice("",new[]{"Conecta ChatGPT en Cuentas y uso"},"");
        var usageLink=Add("Gestionar uso del plan de ChatGPT",()=>OpenLink(services["ChatGPT"].usage));
        void WriterChanged(){
            string id=(string)author.SelectedItem;
            bool plan=id=="ChatGPT";
            usageLink.Visibility=chatLabel.Visibility=chatModel.Visibility=Show(plan);
            if(plan&&db.Ai.ChatModels.Length>0){
                chatModel.ItemsSource=db.Ai.ChatModels.Select(m=>db.Ai.ChatNames.GetValueOrDefault(m,m)).ToArray();
                chatModel.SelectedIndex=Math.Max(0,Array.IndexOf(db.Ai.ChatModels,db.Ai.Model(id)));
            }
            writing.Text=id switch{
                "Local"=>"Presentaciones breves sin conexión.",
                "ChatGPT"=>"Los guiones, listas y traducciones consumen los límites de tu plan de ChatGPT. La voz se configura aparte.",
                _=>db.Ai.Model(id)+" · Facturación independiente de las suscripciones personales."
            };
        }
        author.SelectionChanged+=(_,_)=>WriterChanged();
        WriterChanged();
        Hint("El guionista externo recibe la personalidad y los metadatos de los temas. También se usa para listas y traducciones solicitadas.");
        Section("Voz");
        var speaker=Choice("Síntesis",DjSettings.Speakers,db.VoiceProvider);
        var voice=Choice("Voz",new[]{"Automática"},"");
        var help=Text("",13,true);
        var selected=new Dictionary<string,string>(db.Ai.Voices);
        string last="";
        void SpeakerChanged(){
            if(last!="")selected[last]=voice.Text;
            var id=last=(string)speaker.SelectedItem;
            string saved=selected.GetValueOrDefault(id,"");
            string[] names=id switch{
                "Windows"=>InstalledVoices().Prepend("Automática").ToArray(),
                "ElevenLabs"=>db.Ai.ElevenVoices,
                _=>db.Ai.CatalogVoices(id)
            };
            voice.IsEditable=id=="ElevenLabs";
            voice.ItemsSource=names;
            if(id=="ElevenLabs")voice.Text=names.FirstOrDefault(x=>x.StartsWith(saved+" · "))??saved;
            else voice.SelectedItem=names.Contains(saved)?saved:names[0];
            help.Text=id switch{
                "Windows"=>"Automática da prioridad al español de España.",
                "ElevenLabs"=>"Elige una voz de tu cuenta o pega su ID. Actualiza el catálogo en Cuentas y uso.",
                "OpenAI"=>"Realtime utiliza tu clave API de OpenAI. La sesión de ChatGPT solo da acceso al guion.",
                "Gemini"=>"Gemini 3.8 Flash TTS · "+(db.Ai.GoogleOAuth?"OAuth de Google":"clave de Gemini"),
                _=>"Grok TTS · clave de xAI"
            };
        }
        speaker.SelectionChanged+=(_,_)=>SpeakerChanged();
        SpeakerChanged();
        Hint("Las voces externas reciben la locución y pueden tener coste. Todas las voces de DJ son sintéticas.");
        string Person(){
            var v=voice.Text.Trim();
            return (string)speaker.SelectedItem switch{
                "Windows" when v=="Automática"=>"",
                "ElevenLabs"=>v.Split(" · ",2)[0],
                _=>v
            };
        }
        Add("Probar voz · usa una solicitud si es externa",async()=>{
            string id=(string)speaker.SelectedItem,person=Person();
            if(!Connected(id,true)){Note("Conecta "+id+" antes de probar la voz.");return;}
            await AccountAction(async token=>{
                StopExample();
                string path=Path.Combine(Catalog.Home,"dj-"+Guid.NewGuid().ToString("N")+VoiceExtension(id));
                const string phrase="Estás en Ondia. ¿Te apetece escuchar una canción más?";
                try{
                    if(id=="Windows")await LocalVoice(phrase,person,path,token);
                    else await File.WriteAllBytesAsync(path,await Providers.Speak(id,person,phrase,token),token);
                    token.ThrowIfCancellationRequested();
                    exampleFile=path;example.Open(new Uri(path));example.Play();
                    Note("Prueba de voz de "+id+".");
                }finally{if(exampleFile!=path)DeleteVoice(path);}
            });
        });
        var gain=Choice("Volumen del DJ",new[]{"50","75","100","125","150","200"},Math.Round(db.VoiceVolume*100).ToString());
        Add("Guardar DJ",()=>{
            string writer=(string)author.SelectedItem,id=(string)speaker.SelectedItem,person=Person();
            if(!Connected(writer)||!Connected(id,true)){Note("Falta configurar el guionista o la voz en Cuentas y uso.");return;}
            if(id!="Windows"&&person==""){Note("Selecciona una voz.");return;}
            if(writer=="ChatGPT"){
                int n=chatModel.SelectedIndex;
                if(n<0||n>=db.Ai.ChatModels.Length){Note("Actualiza los modelos de ChatGPT en Cuentas y uso.");return;}
                db.Ai.Models[writer]=db.Ai.ChatModels[n];
            }
            db.Ai.ScriptVariety=DjRotation.Values[variety.SelectedIndex];
            db.Dj=enabled.IsChecked==true;db.Interval=int.Parse((string)interval.SelectedItem);
            db.Personality=profile.Text.Trim();db.Ai.Writer=writer;
            db.VoiceProvider=id;db.Voice=db.Ai.Voices[id]=person;
            db.VoiceVolume=double.Parse((string)gain.SelectedItem)/100;
            RefreshDj();Note("Configuración del DJ guardada.");
        },true);
    }

    async Task AccountAction(Func<CancellationToken,Task> action){
        if(connecting!=null){Note("Espera a que termine la operación o cancélala.");return;}
        using var cts=connecting=new CancellationTokenSource();
        Note("Conectando…");
        try{await action(cts.Token);}
        catch(Exception ex)when(!closing&&!cts.IsCancellationRequested){
            Note(ex is ProviderError?ex.Message:ex is OperationCanceledException?"Se agotó el tiempo de espera.":"La operación no se completó. Comprueba la red y los permisos del servicio.");
        }catch(Exception)when(closing||cts.IsCancellationRequested){}
        finally{
            if(connecting==cts)connecting=null;
            refreshUsage?.Invoke();
        }
    }
    void AccountPage(string id){
        CancelAccountView();
        Editor(id+" · Mi DJ");
        var settings=db.Ai;
        var meter=settings.Meter(id);
        var info=services[id];
        bool chat=id=="ChatGPT",google=id=="Gemini";
        Add("‹  Volver a Mi DJ",()=>Navigate("Mi DJ"));
        Text(info.features,18);
        var state=Text("",14,true);
        void Reload(string message){
            Save();AccountPage(id);Note(message);
        }
        if(chat||google){
            var oauth=google?googleLogin:chatLogin;
            Login session;
            try{session=oauth.Read();}
            catch(ProviderError error){Text(error.Message);return;}
            Section(google?"Iniciar sesión con Google":"Plan de ChatGPT");
            if(session.SignedIn)Text((session.Email==""?"Sesión iniciada":session.Email)+(session.Allowed?" · con permiso":" · falta autorizar el uso"));
            ComboBox? accounts=null;
            Login[] saved=oauth.Accounts();
            if(chat){
                string Label(Login login)=>(login.Email==""?"Cuenta":login.Email)+" · "+login.Client[^Math.Min(8,login.Client.Length)..]+(login.Client==session.Client?" · actual":"");
                string[] choices=saved.Select(Label).Append("Añadir otra cuenta o espacio de trabajo").ToArray();
                if(saved.Length>0)accounts=Choice("Cuenta de ChatGPT",choices,session.Client==""?choices[^1]:choices[0]);
            }
            TextBox? client=null,project=null;
            PasswordBox? secret=null;
            if(google){
                Hint("Usa tu cliente OAuth de escritorio y un proyecto de Google Cloud con la API de Gemini habilitada. Concederás acceso a Cloud y el consumo se aplicará a ese proyecto. También puedes usar una clave abajo.");
                Link("Configurar cliente de escritorio","https://console.cloud.google.com/auth/clients");
                client=Input("ID de cliente de escritorio",session.Client);
                project=Input("ID de proyecto",session.Project);
                secret=Password("Secreto del cliente de escritorio, si corresponde","");
                secret.Password=session.Secret;
            }else{
                Hint("Genera guiones, listas y traducciones con los límites de tu cuenta. Para la voz puedes elegir Windows o conectar un servicio de pago aparte.");
            }
            Add(google?"Continuar con Google":"Continuar con ChatGPT",async()=>await AccountAction(async token=>{
                Note("Termina la conexión en el navegador.");
                string? selected=accounts==null?null:accounts.SelectedIndex==saved.Length?"":saved[accounts.SelectedIndex].Client;
                var login=await oauth.SignIn(client?.Text.Trim()??"",secret?.Password.Trim()??"",project?.Text.Trim()??"",token,selected);
                if(session.Client!=login.Client||session.Project!=login.Project){
                    meter.Limits="";meter.QuotaSample=default;meter.Retry=null;meter.Paused=false;
                }
                if(google)settings.GoogleOAuth=true;
                if(settings.Writer==id)settings.Rotation.Clear();
                if(chat){
                    settings.ChatModels=Array.Empty<string>();
                    settings.ChatNames.Clear();
                    if(login.Allowed&&!login.Welcomed){
                        MessageBox.Show(this,"Has conectado ChatGPT a Ondia. Al elegir ChatGPT como guionista, el texto se descontará de los límites de tu plan. Puedes consultar el uso o desconectar la cuenta aquí. La voz se elige aparte.","Cuenta conectada");
                        await oauth.Welcome(token);
                    }
                }
                if(login.Allowed){
                    try{await Providers.Probe(id,token);}
                    catch(Exception)when(!token.IsCancellationRequested){
                        Reload("Sesión iniciada. No pudimos consultar los modelos. Comprueba el acceso de nuevo.");return;
                    }
                }
                token.ThrowIfCancellationRequested();
                if(db.Ai.Writer==id||db.VoiceProvider==id)RefreshDj();
                Reload(login.Allowed?"Cuenta conectada. Elige el guion y la voz en Mi DJ.":"Sesión iniciada. Falta autorizar la generación.");
            }),true);
            Add("Cancelar conexión",()=>{CancelAccountView();AccountPage(id);Note("Operación cancelada.");});
            if(session.SignedIn)Add("Cerrar sesión",async()=>await AccountAction(async token=>{
                if(chat||settings.GoogleOAuth)DisableProvider(id);
                bool done=await oauth.SignOut(false,token);
                if(chat){settings.ChatModels=Array.Empty<string>();settings.ChatNames.Clear();settings.Models.Remove(id);}
                token.ThrowIfCancellationRequested();
                Reload(done?"Sesión cerrada.":"Sesión borrada en este equipo. Revisa la revocación en el proveedor.");
            }));
            else if(session.Client!="")Add("Olvidar registro y cambiar de cuenta",async()=>await AccountAction(async token=>{
                await oauth.SignOut(true,token);
                token.ThrowIfCancellationRequested();
                Reload("Registro olvidado. Puedes conectar otra cuenta.");
            }));
            if(session.SignedIn&&google&&!settings.GoogleOAuth)Add("Usar la sesión de Google",()=>{
                settings.GoogleOAuth=true;if(settings.Writer==id)settings.Rotation.Clear();
                if(settings.Writer==id||db.VoiceProvider==id)RefreshDj();
                Reload("La API de Gemini usará el proyecto de Google conectado.");
            });
        }
        if(!chat){
            Section(id=="Compatible"?"Servicio de guion":"Acceso por clave");
            if(id is "Grok" or "Gemini")Hint("La API tiene cuota propia. Las suscripciones personales de "+id+" no incluyen este acceso.");
            if(id=="OpenAI")Hint("Usa tu clave de la plataforma OpenAI. Si dejas vacía la clave independiente de voz, se usará la principal.");
            if(info.access!="")Link("Obtener una clave de "+id,info.access);
            var endpoint=id=="Compatible"?Input("URL HTTPS de Chat Completions",db.Endpoint):null;
            var model=DjSettings.Writers.Contains(id)?Input("Modelo de guion",settings.Model(id)):null;
            var key=Password("Clave de "+id,settings.Key(id));
            if(endpoint!=null)endpoint.TextChanged+=(_,_)=>key.Clear();
            if(id=="ElevenLabs")Hint("Al cambiar de clave, consulta de nuevo las voces de tu cuenta.");
            var own=id=="OpenAI"?Password("Clave de voz independiente, opcional",settings.Keys.GetValueOrDefault("openaivoz","")):null;
            Add(google?"Guardar clave y usarla para Gemini":"Guardar credenciales",()=>{
                if(model!=null&&model.Text.Trim()==""){Note("Escribe el modelo de guion.");return;}
                if(endpoint!=null&&!Secure(endpoint.Text.Trim())){Note("Indica una dirección HTTPS.");return;}
                string value=key.Password.Trim(),second=own?.Password.Trim()??"";
                if(value==""&&second==""){Note("Escribe una clave.");return;}
                try{
                    string protectedKey=Catalog.Protect(value),protectedVoice=Catalog.Protect(second);
                    if(id=="ElevenLabs"&&Catalog.Unprotect(settings.Key(id))!=value)settings.ElevenVoices=Array.Empty<string>();
                    settings.Keys[id.ToLowerInvariant()]=protectedKey;
                    if(own!=null)settings.Keys["openaivoz"]=protectedVoice;
                }catch{Note("No se pudo proteger la clave para este usuario de Windows.");return;}
                if(settings.Writer==id)settings.Rotation.Clear();
                if(endpoint!=null)db.Endpoint=endpoint.Text.Trim();
                if(model!=null)settings.Models[id]=model.Text.Trim();
                if(google)settings.GoogleOAuth=false;
                if(db.Ai.Writer==id||db.VoiceProvider==id)RefreshDj();
                Reload("Clave guardada. Puedes comprobar el acceso.");
            },true);
            if(settings.Key(id)!=""||settings.Key(id,true)!="")Add("Quitar clave de "+id,()=>{
                settings.Keys.Remove(id.ToLowerInvariant());
                if(own!=null)settings.Keys.Remove("openaivoz");
                if(id=="ElevenLabs")settings.ElevenVoices=Array.Empty<string>();
                if(id=="Grok")settings.GrokVoices=Array.Empty<string>();
                if(!google||!settings.GoogleOAuth)DisableProvider(id);
                Reload("Clave eliminada.");
            });
        }
        if(id!="Compatible"){
            Add(id=="ElevenLabs"?"Comprobar acceso y consultar voces":"Comprobar acceso y consultar modelos",async()=>await AccountAction(async token=>{
                await Providers.Probe(id,token);
                token.ThrowIfCancellationRequested();
                Reload("Catálogo accesible. La generación depende de los permisos y de la cuota.");
            }));
            if(id=="Grok")Add("Actualizar catálogo de voces de Grok",async()=>await AccountAction(async token=>{
                await Providers.LoadGrokVoices(token);
                token.ThrowIfCancellationRequested();
                Reload($"{settings.GrokVoices.Length} voces disponibles en Mi DJ.");
            }));
            if(chat&&settings.ChatModels.Length>0)Hint($"{settings.ChatModels.Length} modelos disponibles en el selector de Mi DJ.");
            if(id=="ElevenLabs")Hint($"{settings.ElevenVoices.Length} voces cargadas. Puedes introducir un ID manual en Mi DJ.");
        }
        Section("Uso de hoy en este equipo");
        var totals=Text("");
        var quota=Text("",13,true);
        refreshUsage=()=>{
            meter.Today();
            state.Text=Summary(id);
            totals.Text=$"{meter.Scripts} textos  ·  {meter.Voices} voces  ·  {meter.Errors} errores\n{meter.Characters:N0} caracteres de voz  ·  "+(meter.Tokens==0?"Sin tokens comunicados":$"{meter.Tokens:N0} tokens comunicados");
            string mode=DjRotation.Names[Array.IndexOf(DjRotation.Values,DjRotation.Effective(settings.ScriptVariety,meter))];
            quota.Text=(settings.Writer==id?"Variedad actual · "+mode+"\n":"")+(meter.Limits.Length>0?$"Última lectura del proveedor · {meter.Sample.ToLocalTime():g}\n{meter.Limits}":"El proveedor no ha comunicado el saldo de cuota.")+
                (meter.Paused?(meter.Retry!=null?$"\nEn pausa hasta {meter.Retry.Value.ToLocalTime():g}.":"\nEn pausa. Consulta tu cuenta antes de reanudar."):"");
        };
        refreshUsage();
        if(info.usage!="")Link("Ver uso y límites en "+id,info.usage);
        Hint("Los contadores incluyen solicitudes de texto y voz, incluso las pruebas y los intentos fallidos. Se reinician a medianoche. El proveedor puede tener otros límites y consumos.");
        var cap=Input("Máximo diario de solicitudes en Ondia · 0 sin tope local",meter.Cap.ToString());
        Add("Guardar límite",()=>{
            if(!int.TryParse(cap.Text,out int n)||n<0){Note("Introduce un número entero positivo o cero.");return;}
            meter.Cap=n;Save();refreshUsage?.Invoke();Note("Límite local actualizado.");
        });
        Add("Reanudar tras revisar la cuota",()=>{
            if(meter.Retry>DateTimeOffset.UtcNow){Note("Aún no ha pasado el plazo que indica el proveedor.");return;}
            meter.Paused=false;meter.Retry=null;Save();refreshUsage?.Invoke();Note("Proveedor disponible para la siguiente solicitud.");
        });
        Add("Volver a Mi DJ",()=>Navigate("Mi DJ"));
    }
    void DisableProvider(string id){
        if(db.Ai.Writer!=id&&db.VoiceProvider!=id)return;
        if(db.Ai.Writer==id){db.Ai.Writer="Local";db.Ai.Rotation.Clear();}
        if(db.VoiceProvider==id){db.VoiceProvider="Windows";db.Voice=db.Ai.Voices.GetValueOrDefault("Windows","");}
        RefreshDj(false);
    }
}
