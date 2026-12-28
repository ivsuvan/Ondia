using System;
using System.Collections.Generic;
using System.IO;
using System.Linq;
using System.Speech.Synthesis;
using System.Windows;
using System.Windows.Controls;
using System.Windows.Media;
using System.Windows.Shapes;
using Microsoft.Win32;

namespace Ondia;

public partial class MainWindow {
    Button Btn(string label,Action run,bool primary=false){
        var b=new Button{Content=label,Margin=new Thickness(0,4,0,4),FontWeight=FontWeights.SemiBold};
        b.SetResourceReference(BackgroundProperty,primary?"Accent":"Surface");
        b.SetResourceReference(ForegroundProperty,primary?"OnAccent":"Ink");
        b.Click+=(_,_)=>run();
        return b;
    }
    Button Add(string label,Action run,bool primary=false){
        var b=Btn(label,run,primary);Fields.Children.Add(b);return b;
    }
    TextBlock Text(string text,double size=14,bool muted=false){
        var t=new TextBlock{Text=text,FontSize=size,TextWrapping=TextWrapping.Wrap,Margin=new Thickness(0,4,0,8)};
        t.SetResourceReference(TextBlock.ForegroundProperty,muted?"Muted":"Ink");
        Fields.Children.Add(t);return t;
    }
    void Section(string title){
        var t=Text(title,19);t.FontWeight=FontWeights.SemiBold;t.Margin=new Thickness(0,Fields.Children.Count==1?0:20,0,9);
    }
    void Hint(string text)=>Text(text,13,true);
    TextBox Input(string title,string value,bool multiline=false){
        Text(title,13,true);
        var t=new TextBox{Text=value,Margin=new Thickness(0,0,0,12),MaxLength=multiline?12000:2048};
        if(multiline){t.AcceptsReturn=true;t.TextWrapping=TextWrapping.Wrap;t.Height=100;t.VerticalContentAlignment=VerticalAlignment.Top;t.VerticalScrollBarVisibility=ScrollBarVisibility.Auto;}
        Fields.Children.Add(t);return t;
    }
    PasswordBox Password(string label,string secret){
        Text(label,13,true);
        var p=new PasswordBox{Password=Catalog.Unprotect(secret),Margin=new Thickness(0,0,0,12),MaxLength=2048};
        Fields.Children.Add(p);return p;
    }
    ComboBox Choice(string title,string[] values,string initial){
        Text(title,13,true);
        var box=new ComboBox{ItemsSource=values,SelectedItem=values.Contains(initial)?initial:values[0],Margin=new Thickness(0,0,0,12),Padding=new Thickness(8,6,8,6)};
        Fields.Children.Add(box);return box;
    }
    CheckBox Check(string label,bool value){
        var box=new CheckBox{Content=label,IsChecked=value};Fields.Children.Add(box);return box;
    }
    void Editor(string title){
        Heading.Text=title;Music.Visibility=Visibility.Collapsed;Detail.Visibility=Visibility.Visible;
        Fields.Children.Clear();Detail.ScrollToTop();Action.Visibility=Visibility.Collapsed;
    }
    void EditTags(Song s){
        Editor("Etiquetas");Section(s.Title);
        var tags=Input("Separadas por comas",s.Tags);
        Add("Guardar",()=>{
            s.Tags=string.Join(", ",tags.Text.Split(',',StringSplitOptions.RemoveEmptyEntries|StringSplitOptions.TrimEntries).Distinct(StringComparer.CurrentCultureIgnoreCase));
            Save();Navigate(page,list);
        },true);
        Add("Cancelar",()=>Navigate(page,list));
    }
    void TagsPage(){
        var labels=Library.SelectMany(Labels).Distinct(StringComparer.CurrentCultureIgnoreCase).OrderBy(t=>t).ToList();
        if(labels.Count==0)Hint("Usa el menú de una canción para asignar etiquetas como viaje o guitarra.");
        foreach(var label in labels)Add(label,()=>Navigate("Etiquetas",label));
    }
    void ListsPage(){
        Hint("Pide una selección al modelo de guion o crea una lista desde el menú de cada canción.");
        foreach(var name in db.Lists.Keys.OrderBy(x=>x))Add(name+"   ·   "+db.Lists[name].Count,()=>Navigate("Listas",name));
        Add("Importar M3U",ImportList);
    }
    void ImportList(){
        var dialog=new OpenFileDialog{Filter="Lista M3U|*.m3u;*.m3u8"};
        if(dialog.ShowDialog(this)!=true)return;
        try{
            string folder=System.IO.Path.GetDirectoryName(dialog.FileName)!,name=System.IO.Path.GetFileNameWithoutExtension(dialog.FileName);
            var lookup=Library.Where(s=>s.Source=="local").GroupBy(s=>s.Location,StringComparer.OrdinalIgnoreCase)
                .ToDictionary(g=>g.Key,g=>g.First().Id,StringComparer.OrdinalIgnoreCase);
            var ids=File.ReadLines(dialog.FileName).Select(x=>x.Trim()).Where(x=>x!=""&&!x.StartsWith('#')&&!x.Contains("://"))
                .Select(x=>System.IO.Path.GetFullPath(x,folder)).Where(lookup.ContainsKey).Select(x=>lookup[x]).Distinct().ToList();
            if(ids.Count==0){Note("No hay coincidencias. Importa primero los archivos de música.");return;}
            if(!db.Lists.TryAdd(name,ids)){Note("Ya existe una lista con ese nombre.");return;}
            Save();Navigate("Listas",name);
        }catch(Exception){Note("No se pudo leer la lista.");}
    }
    void AddList(Song s){
        Editor("Añadir a lista");Section(s.Title);
        void Include(string name){
            name=name.Trim();if(name=="")return;
            if(!db.Lists.TryGetValue(name,out var entries))entries=db.Lists[name]=new();
            if(!entries.Contains(s.Id))entries.Add(s.Id);
            Save();Navigate("Listas",name);
        }
        var input=Input("Crear lista","");Add("Crear y añadir",()=>Include(input.Text),true);
        foreach(var name in db.Lists.Keys)Add(name,()=>Include(name));
        Add("Cancelar",()=>Navigate(page,list));
    }
    void RequestList(){
        Editor("Pedir una lista");
        var name=Input("Nombre de la lista","");
        var prompt=Input("Tu petición al DJ","Rock con energía para empezar la mañana, unas 12 canciones.",true);
        Hint("El modelo de guion elegirá entre hasta 450 temas de tu biblioteca. Recibirá títulos, artistas, géneros y etiquetas.");
        var send=Add("Pedir al DJ",()=>{},true);
        send.Click+=async(_,_)=>{send.IsEnabled=false;await GenerateList(name.Text.Trim(),prompt.Text.Trim());send.IsEnabled=true;};
        Add("Volver",()=>Navigate("Listas"));
    }
    void MixPage(){
        Section("Motor de Rust");
        var on=Check("Nivelar el volumen de la música local",db.Normalize);
        var seconds=Choice("Transición entre temas",new[]{"0","4","8","12","16"},db.Mix.ToString());
        Hint("Duración en segundos. Cero desactiva la mezcla. El motor calcula el tempo y la fase de los archivos locales al prepararlos. Si no detecta un pulso fiable, utiliza un fundido.");
        if(current!=null)Hint(current.Title+"  ·  "+(current.Bpm>0?$"{current.Bpm:0.#} BPM":"Sin pulso medido")+$"  ·  {current.Gain:+0.0;-0.0;0.0} dB");
        Add("Guardar sonido",()=>{
            db.Mix=int.Parse((string)seconds.SelectedItem);db.Normalize=on.IsChecked==true;Replan();Save();Note("Ajustes de mezcla guardados.");
        },true);
        Section("Orden de reproducción");
        Add("Mezclar el orden",()=>Shuffle(this,new RoutedEventArgs()));
        Add("Cambiar repetición",()=>{RepeatClick(this,new RoutedEventArgs());Note(Repeat.ToolTip.ToString()!);});
    }
    void DjPage(){
        var enabled=Check("Presentar canciones durante la sesión",db.Dj);
        var interval=Choice("Una intervención cada… temas",new[]{"1","2","3","4","5","6","8","10"},db.Interval.ToString());
        var profile=Input("Personalidad del DJ",db.Personality,true);
        Add("Pedirle una lista al DJ",RequestList);
        Add("Hablar ahora",async()=>{
            if(current==null||!playing||current.Source=="radio"){Note("Pon una canción antes de llamar al DJ.");return;}
            await PrepareVoice(current,current,preparation.Token,true);
        });
        Section("Guion");
        Hint("Sin clave se usan presentaciones breves locales. Con clave se envían el contexto musical y la personalidad a la dirección configurada.");
        var url=Input("URL compatible con Chat Completions",db.Endpoint);
        var writer=Input("Modelo",db.Writer);
        var key=Password("Clave del guion",db.WriterSecret);
        url.TextChanged+=(_,_)=>key.Clear();
        Section("Voz");
        var provider=Choice("Síntesis",new[]{"Windows","OpenAI","ElevenLabs"},db.VoiceProvider);
        var voice=Input("Nombre de voz o ID de ElevenLabs",db.Voice);
        var secret=Password("Clave de voz independiente",db.VoiceSecret);
        provider.SelectionChanged+=(_,_)=>{voice.Clear();secret.Clear();};
        Hint("Las voces externas reciben solo el guion. OpenAI usa coral por defecto. Con Windows puedes dejar el nombre vacío para priorizar una voz es-ES.");
        try{
            using var tts=new SpeechSynthesizer();
            Hint("Instaladas en Windows · "+string.Join(", ",tts.GetInstalledVoices().Where(x=>x.Enabled).Select(x=>x.VoiceInfo.Name)));
        }catch(InvalidOperationException){Hint("No se han detectado voces instaladas en Windows.");}
        var gain=Choice("Volumen del DJ",new[]{"50","75","100","125","150","200"},Math.Round(db.VoiceVolume*100).ToString());
        Add("Guardar DJ",()=>{
            if(!Secure(url.Text.Trim())){Note("El guion necesita una dirección HTTPS.");return;}
            db.Dj=enabled.IsChecked==true;db.Interval=int.Parse((string)interval.SelectedItem);
            db.Personality=profile.Text.Trim();db.Endpoint=url.Text.Trim();db.Writer=writer.Text.Trim();
            db.WriterSecret=Catalog.Protect(key.Password.Trim());db.Voice=voice.Text.Trim();
            db.VoiceProvider=(string)provider.SelectedItem;db.VoiceSecret=Catalog.Protect(secret.Password.Trim());
            db.VoiceVolume=double.Parse((string)gain.SelectedItem)/100;
            turns=0;decisionMade=false;if(!db.Dj)StopVoice();Replan();Save();Note("Configuración del DJ guardada.");
        },true);
    }
    record Skin(string Base,string Rail,string Tile,string Highlight,string Foreground,string Secondary,string Font,bool light=false);
    static readonly Dictionary<string,Skin> skins=new(){
        ["Original"]=new("#151519","#111116","#202126","#FF996D","#FAF8F3","#B2B3BE","Segoe UI"),
        ["Surco"]=new("#211C18","#15110F","#322A24","#EDBB77","#F4EBD5","#C8BFAE","Georgia"),
        ["Cyberpunk"]=new("#101412","#080A0A","#1A2220","#C4FF47","#F1F6EC","#BCC7B4","Consolas"),
        ["Brisa"]=new("#F0F6F5","#DBEDEB","#FFFFFF","#146575","#183943","#3D6169","Segoe UI",true),
        ["8 bits"]=new("#222843","#11152C","#303859","#FFD25A","#FAFCFF","#C6CBEB","Consolas"),
        ["Linde"]=new("#212C23","#141E19","#2F3D32","#EBCB88","#FBF2D8","#C3BFA4","Palatino Linotype"),
        ["iPod Classic"]=new("#F9FBFF","#E1E5EA","#FFFFFF","#095DBC","#11171E","#414D5E","Arial",true),
        ["Winamp"]=new("#242439","#171728","#34344F","#78F86D","#E1E4F0","#B7BECF","Tahoma")
    };
    void ApplySkin(string name){
        if(!skins.TryGetValue(name,out var skin))skin=skins["Original"];
        db.Skin=name;FontFamily=new FontFamily(skin.Font);
        void Set(string key,string color)=>Application.Current.Resources[key]=new SolidColorBrush((Color)ColorConverter.ConvertFromString(color));
        Set("Ground",skin.Base);Set("Chrome",skin.Rail);Set("Surface",skin.Tile);Set("Accent",skin.Highlight);
        Set("Ink",skin.Foreground);Set("Muted",skin.Secondary);Set("OnAccent",skin.light?"#FFFFFF":"#0E1117");
        Set("Hover",skin.light?"#CAD9E7":"#3B4049");Set("Line",skin.light?"#ABBCCB":"#464853");
        Heading.FontFamily=FontFamily;
        Wheel.Visibility=Show(name=="iPod Classic");Transport.Visibility=Show(name!="iPod Classic");
        Vinyl.Visibility=Show(name=="Surco");
        ArtFrame.CornerRadius=new CornerRadius(name is "Cyberpunk" or "Winamp" or "8 bits"?0:12);
        Artwork.Visibility=Show(name!="Surco");
        Artwork.Source=current?.Image(700);Decorate();
    }
    void Themes(){
        foreach(var (name,skin) in skins){
            var preview=Btn("",()=>{ApplySkin(name);Save();Navigate("Personalizar");});
            preview.HorizontalContentAlignment=HorizontalAlignment.Stretch;preview.Height=65;
            preview.Background=new SolidColorBrush((Color)ColorConverter.ConvertFromString(skin.Rail));
            var strip=new DockPanel();
            var accent=new SolidColorBrush((Color)ColorConverter.ConvertFromString(skin.Highlight));
            strip.Children.Add(new Rectangle{Fill=accent,Width=6,Margin=new Thickness(0,0,15,0)});
            var caption=new TextBlock{Text=name+(name==db.Skin?"   ✓":""),FontWeight=FontWeights.SemiBold,FontSize=18,VerticalAlignment=VerticalAlignment.Center,FontFamily=new FontFamily(skin.Font),Foreground=accent};
            strip.Children.Add(caption);preview.Content=strip;Fields.Children.Add(preview);
        }
    }
}
