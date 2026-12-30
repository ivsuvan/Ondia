using System;
using System.IO;
using System.Linq;
using System.Collections.Generic;
using System.Threading;
using System.Windows.Markup;
using System.Windows;
using System.Windows.Controls;
using System.Windows.Media;
using System.Windows.Media.Imaging;
using System.Windows.Threading;
using Microsoft.Win32;

namespace Ondia;
public partial class MainWindow {
    readonly List<(double time,TextBlock line,TextBlock annotation)> lines=new();
    int lyricPosition=-1;
    Song? lyricSong;
    CancellationTokenSource? lyricJob;
    void CancelTranslation(){
        var job=lyricJob;
        lyricJob=null;
        job?.Cancel();
    }
    void ClearLyrics(){
        CancelTranslation();lyricSong=null;lines.Clear();lyricPosition=-1;
    }
    void ImportLyrics(){
        var song=current;
        if(song==null){Note("Elige primero un tema.");return;}
        var pick=new OpenFileDialog{Filter="Letra sincronizada o texto|*.lrc;*.txt"};
        if(pick.ShowDialog(this)!=true||song!=current||page!="Letra")return;
        try{
            if(new FileInfo(pick.FileName).Length>256*1024)throw new IOException();
            song.Lyrics=File.ReadAllText(pick.FileName);Save();LyricsPage();
        }catch(Exception){Note("No se pudo importar la letra. Admite archivos de hasta 256 KB.");}
    }
    void LyricsPage(){
        ClearLyrics();Fields.Children.Clear();Detail.ScrollToTop();
        var song=lyricSong=current;
        if(song==null){Hint("Selecciona una canción para abrir su letra.");return;}
        Section(song.Title);Hint(song.Artist);
        string text=song.Lyrics;
        if(text==""&&song.Source=="local"){
            var path=Path.ChangeExtension(song.Location,".lrc");
            try{if(File.Exists(path)&&new FileInfo(path).Length<=256*1024)text=File.ReadAllText(path);}
            catch(Exception){Note("No se pudo leer el archivo LRC.");}
        }
        if(string.IsNullOrWhiteSpace(text)){Hint("Puedes importar una letra o poner un archivo LRC con el mismo nombre que tu canción en su carpeta.");return;}
        var verses=Lyrics.Parse(text);
        if(verses.Length>2400&&verses[0].Time==null){Hint("Letra demasiado extensa para traducirla.");Text(text,20);return;}
        var translate=Add("Traducir",()=>{});
        translate.ToolTip="Envía esta letra al proveedor de guion seleccionado";
        var rows=verses.Select(verse=>{
            bool timed=verse.Time.HasValue;
            var line=Text(verse.Original,timed?21:20,timed);
            line.FontWeight=FontWeights.SemiBold;
            line.Margin=new Thickness(0,8,0,2);
            var annotation=Text("",15,true);
            annotation.Margin=new Thickness(0,0,0,6);
            annotation.Visibility=Visibility.Collapsed;
            if(verse.Time is double ms){
                line.Cursor=annotation.Cursor=System.Windows.Input.Cursors.Hand;
                line.MouseLeftButtonUp+=(_,_)=>Jump(ms);
                annotation.MouseLeftButtonUp+=(_,_)=>Jump(ms);
                lines.Add((ms,line,annotation));
            }
            return (line,annotation);
        }).ToArray();
        if(lines.Count>0){
            Detail.UpdateLayout();
            SyncLyric(Seek.Value);
        }
        bool visible=false;
        string[]? notes=null;
        void ToggleNotes(){
            if(notes==null)return;
            // Tras cambiar las alturas, mantener la fila activa en su sitio.
            // Para texto sin marcas, el ancla es el primer verso visible.
            double Y(TextBlock row)=>row.TranslatePoint(new Point(),Fields).Y;
            var anchor=lyricPosition>=0?lines[lyricPosition].line:
                rows.LastOrDefault(r=>Y(r.line)<=Detail.VerticalOffset).line??rows[0].line;
            double offset=Detail.VerticalOffset-Y(anchor);
            visible=!visible;
            for(int i=0;i<rows.Length;i++)rows[i].annotation.Visibility=Show(visible&&notes[i].Length>0);
            translate.Content=visible?"Ocultar traducción":"Mostrar traducción";
            translate.ToolTip=null;
            Detail.UpdateLayout();
            Detail.ScrollToVerticalOffset(Math.Max(0,Y(anchor)+offset));
        }
        bool Active()=>!closing&&page=="Letra"&&current==song&&Fields.Children.Contains(translate);
        translate.Click+=async(_,_)=>{
            if(lyricJob!=null){CancelTranslation();translate.Content="Traducir";return;}
            if(notes!=null){ToggleNotes();return;}
            if(db.Ai.Writer=="Local"){Note("Configura antes el guion en Mi DJ.");return;}
            var language=Lyrics.Language();
            if(language.Name.Length==0){Note("No se ha podido determinar el idioma de Windows.");return;}
            string warning="Se enviará la letra al modelo de guion configurado. ¿Traducirla a "+language.NativeName+"?";
            if(MessageBox.Show(this,warning,"Traducción",MessageBoxButton.YesNo)!=MessageBoxResult.Yes||!Active())return;
            using var job=new CancellationTokenSource();
            lyricJob=job;
            translate.Content="Cancelar traducción";
            try{
                var result=await Lyrics.Translate(verses,language,Write,job.Token);
                if(lyricJob!=job||!Active())return;
                if(!result.Any(s=>s.Length>0)){Note("No hay versos distintos del original.");return;}
                var xml=XmlLanguage.GetLanguage(language.IetfLanguageTag);
                var direction=language.TextInfo.IsRightToLeft?FlowDirection.RightToLeft:FlowDirection.LeftToRight;
                for(int i=0;i<rows.Length;i++){
                    var row=rows[i].annotation;
                    row.Text=result[i];row.Language=xml;row.FlowDirection=direction;
                }
                notes=result;
                ToggleNotes();
            }catch(ProviderError error){
                if(lyricJob==job&&Active())Note(error.Message);
            }catch(ArgumentOutOfRangeException){
                if(lyricJob==job&&Active())Note("La letra es demasiado extensa para traducirla.");
            }catch(Exception){
                if(lyricJob==job&&Active())Note("No se pudo traducir la letra. Puedes volver a intentarlo.");
            }finally{
                if(lyricJob==job){
                    lyricJob=null;
                    if(notes==null)translate.Content="Traducir";
                }
            }
        };
    }
    void SyncLyric(double ms){
        int nextLine=lines.FindLastIndex(l=>l.time<=ms);if(nextLine==lyricPosition)return;
        void Highlight(int i,bool active){
            lines[i].line.SetResourceReference(TextBlock.ForegroundProperty,active?"Accent":"Muted");
            lines[i].annotation.SetResourceReference(TextBlock.ForegroundProperty,active?"Ink":"Muted");
        }
        if(lyricPosition>=0&&lyricPosition<lines.Count)Highlight(lyricPosition,false);
        lyricPosition=nextLine;if(nextLine<0)return;
        Highlight(nextLine,true);
        var row=lines[nextLine].line;
        Detail.ScrollToVerticalOffset(Math.Max(0,row.TranslatePoint(new Point(),Fields).Y-Detail.ViewportHeight*.36));
    }
    IEnumerable<Listen> Played=>db.History.Where(h=>h.Seconds>=1&&catalog.ContainsKey(h.Id));
    static string Duration(double value){
        var span=TimeSpan.FromSeconds(value);
        return (int)span.TotalHours+" h "+span.Minutes+" min "+span.Seconds+" s";
    }
    void Stats(){
        var logs=Played.Reverse().ToList();
        if(logs.Count==0){Hint("Las estadísticas empiezan cuando escuchas tu primera canción.");return;}
        var tracks=logs.Where(l=>catalog[l.Id].Source!="radio").ToList();
        Text(Duration(logs.Sum(x=>x.Seconds)),30).FontWeight=FontWeights.Bold;
        Hint($"{tracks.Count:N0} escuchas · {tracks.Select(l=>l.Id).Distinct().Count():N0} temas distintos · {logs.Count-tracks.Count:N0} sesiones de radio");
        Section("Más escuchadas");
        foreach(var group in tracks.GroupBy(l=>l.Id).OrderByDescending(g=>g.Count()).ThenByDescending(g=>g.Sum(l=>l.Seconds)).Take(5)){
            var song=catalog[group.Key];Text($"{song.Title}  ·  {group.Count()}");Hint(song.Artist);
        }
        Section("Géneros");
        foreach(var g in tracks.GroupBy(x=>catalog[x.Id].Genre).OrderByDescending(g=>g.Sum(l=>l.Seconds)))
            Text((g.Key==""?"Sin clasificar":g.Key)+"   ·   "+Duration(g.Sum(l=>l.Seconds)));
        Section("Historial");
        int rendered=0;
        void MoreRows(){
            foreach(var l in logs.Skip(rendered).Take(50)){
                var song=catalog[l.Id];
                var row=Text(song.Title+"  ·  "+song.Artist);
                row.FontWeight=FontWeights.SemiBold;
                Hint(l.At.ToString("dd/MM/yyyy HH:mm")+"   ·   "+Duration(l.Seconds));
                rendered++;
            }
            if(rendered<logs.Count){
                var more=Btn("Mostrar más",()=>{});
                more.Click+=(_,_)=>{Fields.Children.Remove(more);MoreRows();};Fields.Children.Add(more);
            }
        }
        MoreRows();
    }
    readonly DispatcherTimer storyClock=new(){Interval=TimeSpan.FromSeconds(7)};
    EventHandler? currentSlide;
    void EndStory(){storyClock.Stop();storyClock.Tick-=currentSlide;currentSlide=null;}
    void Story(){
        var logs=Played.Where(x=>catalog[x.Id].Source!="radio").ToList();
        if(logs.Count==0){Note("Escucha al menos una canción para preparar tu historia.");return;}
        var best=logs.GroupBy(x=>x.Id).OrderByDescending(g=>g.Count()).ThenByDescending(g=>g.Sum(l=>l.Seconds)).First();
        var song=catalog[best.Key];
        var artist=logs.GroupBy(x=>catalog[x.Id].Artist).MaxBy(g=>g.Sum(l=>l.Seconds))!;
        var styles=logs.Select(x=>catalog[x.Id].Genre).Where(x=>x!="").GroupBy(x=>x).OrderByDescending(g=>g.Count()).ToList();
        var cards=new List<(string title,string headline,string caption,string paper,string ink)>{
            ("Tus minutos",Math.Floor(logs.Sum(l=>l.Seconds)/60).ToString("N0"),$"Entre {logs.Count} escuchas y {logs.Select(x=>x.Id).Distinct().Count()} temas distintos.","#FA865A","#17171F"),
            ("El tema al que vuelves",song.Title,$"{song.Artist}   ·   {best.Count()} escuchas","#221842","#FFDBA8"),
            ("Tu artista",artist.Key,Duration(artist.Sum(l=>l.Seconds)),"#9BE2D8","#0F2F31")
        };
        if(styles.Count>0)cards.Add(("Tu sonido",styles[0].Key,$"{styles.Count} géneros en tu biblioteca escuchada","#1E243C","#FFD460"));
        int n=0;
        if(!playing){
            if(current!=null&&current.Source!="radio")Toggle(this,new RoutedEventArgs());
            else if(!song.Hidden){queue.Clear();queue.Add(song);Begin(0);}
        }
        EndStory();
        void Paint(){
            Editor("Wrapped");
            var card=cards[n];
            SolidColorBrush ColorOf(string hex)=>new((Color)ColorConverter.ConvertFromString(hex));
            var area=new Grid{Width=360,Height=640,Background=ColorOf(card.paper),ClipToBounds=true};
            var ink=ColorOf(card.ink);
            var view=new Viewbox{Height=Math.Clamp(Detail.ActualHeight-115,240,610),Stretch=Stretch.Uniform,Child=area};
            if(n==1&&song.Image(600) is { } img)area.Children.Add(new Image{Source=img,Width=290,Height=290,VerticalAlignment=VerticalAlignment.Top,Margin=new Thickness(0,68,0,0),Stretch=Stretch.UniformToFill});
            else{
                var bars=new StackPanel{Orientation=Orientation.Horizontal,VerticalAlignment=VerticalAlignment.Top,HorizontalAlignment=HorizontalAlignment.Center,Height=265,Margin=new Thickness(0,84,0,0)};
                for(int i=0;i<15;i++){
                    var height=45+210*Math.Abs(Math.Sin(.41*(i+3*n)));
                    bars.Children.Add(new System.Windows.Shapes.Rectangle{Width=14,Height=height,Margin=new Thickness(3,0,3,0),RadiusX=n==0?7:0,RadiusY=n==0?7:0,Fill=ink});
                }
                area.Children.Add(bars);
            }
            TextBlock Line(string value,double size,double y,double h,FontWeight weight){
                var line=new TextBlock{Text=value,FontSize=size,FontWeight=weight,Foreground=ink,Margin=new Thickness(28,y,28,0),MaxHeight=h,VerticalAlignment=VerticalAlignment.Top,TextWrapping=TextWrapping.Wrap};
                area.Children.Add(line);return line;
            }
            Line("ondia   /   "+(n+1)+" de "+cards.Count,19,23,30,FontWeights.Bold);
            Line(card.title,18,382,32,FontWeights.SemiBold);
            Line(card.headline,card.headline.Length>16?32:48,419,121,FontWeights.Bold);
            Line(card.caption,17,553,67,FontWeights.Normal);
            Fields.Children.Add(view);
            var controls=new System.Windows.Controls.Primitives.UniformGrid{Rows=1};Fields.Children.Add(controls);
            controls.Children.Add(Btn("Anterior",()=>{n=(n+cards.Count-1)%cards.Count;Paint();}));
            controls.Children.Add(Btn("Siguiente",()=>{n=(n+1)%cards.Count;Paint();}));
            Add("Guardar imagen para compartir",()=>{
                storyClock.Stop();
                var save=new SaveFileDialog{FileName="Ondia-Wrapped-"+(n+1)+".png",Filter="Imagen PNG|*.png"};
                if(save.ShowDialog(this)!=true)return;
                try{
                    var frame=new RenderTargetBitmap(1080,1920,288,288,PixelFormats.Pbgra32);
                    frame.Render(area);var png=new PngBitmapEncoder();png.Frames.Add(BitmapFrame.Create(frame));
                    using var output=File.Create(save.FileName);png.Save(output);Note("Imagen guardada sin audio.");
                }catch(Exception){Note("No se pudo guardar la imagen.");}
            },true);
            Add("Volver a estadísticas",()=>{storyClock.Stop();Navigate("Estadísticas");});
        }
        Paint();
        EventHandler? advance=null;
        advance=(_,_)=>{
            if(Heading.Text!="Wrapped"||++n>=cards.Count){storyClock.Stop();storyClock.Tick-=advance;return;}
            Paint();
        };
        currentSlide=advance;storyClock.Tick+=advance;storyClock.Start();
    }
}
