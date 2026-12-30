using System;
using System.IO;
using System.Linq;
using System.Collections.Generic;
using System.ComponentModel;
using System.Threading.Tasks;
using System.Windows;
using System.Windows.Controls;
using System.Windows.Controls.Primitives;
using System.Windows.Input;
using System.Windows.Media;
using System.Windows.Threading;
using Microsoft.Win32;

namespace Ondia;
public partial class MainWindow : Window {
    readonly Catalog db=Catalog.Load();
    readonly Dictionary<string,Song> catalog=new();
    readonly List<Song> queue=new();
    List<Song> view=new();
    string page="Biblioteca",list="";
    readonly DispatcherTimer timer=new(){Interval=TimeSpan.FromMilliseconds(90)};
    readonly DispatcherTimer persist=new(){Interval=TimeSpan.FromSeconds(25)};
    static readonly string[] formats={".mp3",".wav",".aac",".m4a",".wma",".flac",".ogg",".opus",".aif",".aiff"};
    readonly Dictionary<string,Button> links=new();
    bool closing;
    int index;
    static Visibility Show(bool v)=>v?Visibility.Visible:Visibility.Collapsed;
    Brush BrushOf(string key)=>(Brush)FindResource(key);
    void Note(string s){Status.Text=s;}
    void Save(){
        if(current!=null){
            db.Offset=current.Source=="radio"?0:opened?main.Position.TotalMilliseconds:resume;
            db.Position=index;
            db.Queue=queue.Select(s=>s.Id).ToList();
        }
        try{db.Save();}catch(IOException){Note("Falta espacio para guardar la biblioteca.");}
        catch(UnauthorizedAccessException){Note("No se pudo escribir en la carpeta de Ondia.");}
    }
    public MainWindow(){
        SetupProviders();InitializeComponent();ConnectDials();
        foreach(var s in db.Songs)catalog[s.Id]=s;
        foreach(var id in db.Queue)if(catalog.TryGetValue(id,out var t)&&!t.Hidden)queue.Add(t);
        Volume.Value=db.Volume;
        foreach(var (name,icon) in new[]{
            ("Biblioteca","\uE8F1"),("Favoritas","\uEB51"),("Listas","\uE8FD"),("Cola","\uE768"),
            ("Radio","\uE93E"),("Etiquetas","\uE8EC"),("Estadísticas","\uE9D9"),
            ("Mi DJ","\uE720"),("Mezcla","\uE9E9"),("Personalizar","\uE790"),("Conexión","\uE774")
        }){
            var b=Btn("",()=>Navigate(name));
            b.Margin=new Thickness(0,name is "Radio" or "Mi DJ"?16:2,0,1);
            b.Padding=new Thickness(12,10,8,10);b.HorizontalContentAlignment=HorizontalAlignment.Left;
            var row=new StackPanel{Orientation=Orientation.Horizontal};
            row.Children.Add(new TextBlock{Text=icon,FontFamily=new FontFamily("Segoe MDL2 Assets"),VerticalAlignment=VerticalAlignment.Center,Width=28});
            row.Children.Add(new TextBlock{Text=name});b.Content=row;
            links[name]=b;Nav.Children.Add(b);
        }
        ApplySkin(db.Skin);Navigate("Biblioteca");RefreshRepeat();
        timer.Tick+=(_,_)=>Tick();timer.Start();
        persist.Tick+=(_,_)=>{if(playing)Save();};persist.Start();
        if(queue.Count>0){
            index=Math.Clamp(db.Position,0,queue.Count-1);
            current=queue[index];resume=db.Offset;ShowTrack();
        }
        if(Environment.GetCommandLineArgs().Length>1)
            Loaded+=async(_,_)=>await Import(Environment.GetCommandLineArgs().Skip(1).ToArray());
    }
    void Navigate(string name,string selected=""){
        CancelAccountView();EndStory();ClearLyrics();CancelStationSearch();page=name;list=selected;Heading.Text=list.Length>0?list:name;
        foreach(var pair in links){
            pair.Value.SetResourceReference(BackgroundProperty,pair.Key==name?"Hover":"Chrome");
            pair.Value.SetResourceReference(ForegroundProperty,pair.Key==name?"Accent":"Muted");
        }
        Fields.Children.Clear();Detail.ScrollToTop();
        bool collection=page is "Biblioteca" or "Favoritas" or "Cola" || list.Length>0;
        Music.Visibility=Show(collection);Detail.Visibility=Show(!collection);
        Action.Content=name switch {
            "Biblioteca"=>"Añadir", "Favoritas" or "Cola"=>"Reproducir", "Listas"=>"Pedir al DJ",
            "Radio"=>"Añadir URL","Estadísticas"=>"Wrapped","Letra"=>"Importar LRC",_=>""
        };
        Action.Visibility=Show((string)Action.Content!="");
        if(collection){Search.Clear();Refresh();return;}
        switch(name){
            case "Listas":ListsPage();break;
            case "Etiquetas":TagsPage();break;
            case "Estadísticas":Stats();break;
            case "Mi DJ":DjPage();break;
            case "Mezcla":MixPage();break;
            case "Personalizar":Themes();break;
            case "Conexión":ServerPage();break;
            case "Letra":LyricsPage();break;
            case "Radio":RadioPage();break;
        }
    }
    void MainAction(object sender,RoutedEventArgs e){
        switch(page){
            case "Biblioteca":ImportClick(sender,e);break;
            case "Cola":case "Favoritas":if(view.Count>0)StartView(0);break;
            case "Radio":StationForm();break;
            case "Letra":ImportLyrics();break;
            case "Estadísticas":Story();break;
            case "Listas":RequestList();break;
        }
    }
    IEnumerable<Song> Library=>db.Songs.Where(s=>!s.Hidden&&s.Source!="radio");
    string[] Labels(Song s)=>s.Tags.Split(',',StringSplitOptions.TrimEntries|StringSplitOptions.RemoveEmptyEntries);
    void Refresh(){
        CatalogCount.Text=Library.Count().ToString("N0")+" canciones";
        if(!Music.IsVisible&&Music.Visibility!=Visibility.Visible)return;
        var q=Search.Text.Trim();
        SearchHint.Visibility=Show(q.Length==0);
        IEnumerable<Song> items=page switch {
            "Cola"=>queue,
            "Favoritas"=>db.Songs.Where(x=>x.Favorite&&!x.Hidden),
            "Listas"=>db.Lists.GetValueOrDefault(list,new()).Where(catalog.ContainsKey).Select(id=>catalog[id]).Where(x=>!x.Hidden),
            "Etiquetas"=>Library.Where(x=>Labels(x).Contains(list,StringComparer.CurrentCultureIgnoreCase)),
            _=>Library
        };
        if(q!="")items=items.Where(x=>(x.Title+" "+x.Subtitle+" "+x.Genre).Contains(q,StringComparison.CurrentCultureIgnoreCase));
        view=items.ToList();
        var hours=TimeSpan.FromMilliseconds(view.Sum(x=>x.Ms));
        Count.Text=$"{view.Count:N0} temas  ·  {(int)hours.TotalHours} h {hours.Minutes} min";
        Songs.ItemsSource=view;Songs.SelectedItem=current;
        Empty.Visibility=Show(view.Count==0);Folder.Visibility=Show(page=="Biblioteca"&&q=="");
        EmptyTitle.Text=q!=""?"Sin resultados":page=="Biblioteca"?"Tu primera sesión":"Sin canciones";
        EmptyDetail.Text=q!=""?"Prueba con otro título o artista.":page=="Biblioteca"?
            "Arrastra aquí tu música o elige una carpeta. También puedes conectar tu servidor Subsonic.":"Elige una canción en Biblioteca.";
    }
    void SearchChanged(object sender,TextChangedEventArgs e){if(IsLoaded)Refresh();}
    void StartView(int at){
        if(at<0||at>=view.Count)return;
        if(page=="Cola"&&Search.Text==""){Begin(at);return;}
        queue.Clear();queue.AddRange(view);Begin(at);
    }
    void PlayRow(object sender,RoutedEventArgs e)=>StartView(view.IndexOf((Song)((Button)sender).DataContext));
    void SongsKeyDown(object sender,KeyEventArgs e){if(e.Key==Key.Enter){StartView(Songs.SelectedIndex);e.Handled=true;}}
    void Shuffle(object sender,RoutedEventArgs e){
        var items=Music.Visibility==Visibility.Visible&&view.Count>0?view:queue.Count>0?queue:Library.ToList();
        if(items.Count==0){Note("Añade música para empezar.");return;}
        var copy=items.ToArray();Random.Shared.Shuffle(copy);
        // Sesiones por afinidad sin agrupar las pistas por intérprete.
        if(copy.Length>8)copy=copy.GroupBy(s=>s.Genre).SelectMany(g=>g.OrderBy(x=>x.Bpm==0?130:x.Bpm)).ToArray();
        queue.Clear();queue.AddRange(copy);Begin(0);if(page=="Cola")Refresh();
    }
    void Like(Song s){
        s.Favorite=!s.Favorite;
        if(s==current)Heart.Content=s.Heart;
        if(s.Source=="radio"){UpdateBank();RefreshRadioRows();}
        Refresh();
        Save();
    }
    void LikeRow(object sender,RoutedEventArgs e)=>Like((Song)((Button)sender).DataContext);
    void LikeNow(object sender,RoutedEventArgs e){if(current!=null)Like(current);}
    void QueueClick(object sender,RoutedEventArgs e)=>Navigate("Cola");
    void LyricsClick(object sender,RoutedEventArgs e)=>Navigate("Letra");
    void MixClick(object sender,RoutedEventArgs e)=>Navigate("Mezcla");
    void DjClick(object sender,RoutedEventArgs e)=>Navigate("Mi DJ");
    void More(object sender,RoutedEventArgs e){
        var b=(Button)sender;var s=(Song)b.DataContext;
        var menu=new ContextMenu{PlacementTarget=b,Placement=PlacementMode.Bottom};
        void Add(string caption,Action run){var item=new MenuItem{Header=caption};item.Click+=(_,_)=>run();menu.Items.Add(item);}
        Add("Escuchar a continuación",()=>Insert(s,true));
        Add("Añadir a la cola",()=>Insert(s,false));
        Add("Editar etiquetas",()=>EditTags(s));
        Add("Añadir a una lista",()=>AddList(s));
        if(page=="Cola"){
            int pos=queue.IndexOf(s);
            if(pos>0)Add("Subir",()=>Move(pos,-1));
            if(pos+1<queue.Count)Add("Bajar",()=>Move(pos,1));
            if(s!=current)Add("Quitar de la cola",()=>{
                queue.Remove(s);index=queue.IndexOf(current!);Replan();Refresh();Save();
            });
        }
        if(page=="Listas"&&list!="")Add("Quitar de la lista",()=>{db.Lists[list].Remove(s.Id);Refresh();Save();});
        if(page=="Biblioteca"&&s!=current)Add("Ocultar en la biblioteca",()=>{
            s.Hidden=true;queue.RemoveAll(t=>t==s);index=Math.Max(0,queue.IndexOf(current!));Replan();Refresh();Save();
        });
        menu.IsOpen=true;
    }
    void Insert(Song song,bool soon){
        if(song==current){Note("Este tema ya está sonando.");return;}
        queue.Remove(song);index=Math.Max(0,queue.IndexOf(current!));
        queue.Insert(soon?Math.Min(index+1,queue.Count):queue.Count,song);Replan();
        if(current==null){current=queue[0];ShowTrack();}
        if(page=="Cola")Refresh();Save();Note("Cola actualizada.");
    }
    void Move(int from,int step){
        int to=from+step;
        if(from<0||to<0||to>=queue.Count)return;
        (queue[from],queue[to])=(queue[to],queue[from]);
        index=Math.Max(0,queue.IndexOf(current!));Replan();Refresh();Save();
    }
    async void ImportClick(object sender,RoutedEventArgs e){
        var dialog=new OpenFileDialog{Multiselect=true,Filter="Audio|"+string.Join(';',formats.Select(f=>"*"+f))};
        if(dialog.ShowDialog(this)==true)await Import(dialog.FileNames);
    }
    async void FolderClick(object sender,RoutedEventArgs e){
        var dialog=new OpenFolderDialog{Title="Elige carpetas de música",Multiselect=true};
        if(dialog.ShowDialog(this)==true)await Import(dialog.FolderNames);
    }
    async void DropFiles(object sender,DragEventArgs e){
        if(e.Data.GetData(DataFormats.FileDrop) is string[] paths)await Import(paths);
    }
    bool importing;
    async Task Import(string[] paths){
        if(importing){Note("Aún se está leyendo la carpeta.");return;}
        importing=true;Note("Leyendo canciones y carátulas…");
        try{
            var known=db.Songs.Where(s=>s.Source=="local").Select(s=>s.Location).ToHashSet(StringComparer.OrdinalIgnoreCase);
            var files=await Task.Run(()=>paths.SelectMany(x=>Directory.Exists(x)?
                Directory.EnumerateFiles(x,"*",new EnumerationOptions{RecurseSubdirectories=true,IgnoreInaccessible=true,AttributesToSkip=FileAttributes.ReparsePoint}):
                new[]{x}).Where(x=>File.Exists(x)&&formats.Contains(Path.GetExtension(x),StringComparer.OrdinalIgnoreCase)&&known.Add(x)).ToArray());
            int n=0;
            foreach(var group in files.Chunk(64)){
                var batch=await Task.Run(()=>group.Select(Song.Read).ToArray());
                if(closing)return;
                foreach(var song in batch){
                    db.Songs.Add(song);catalog[song.Id]=song;
                }
                n+=batch.Length;Note($"Importando {n} de {files.Length}…");Refresh();
            }
            Navigate("Biblioteca");Save();Note($"{n} canciones añadidas.");
        }catch(Exception ex)when(ex is IOException or UnauthorizedAccessException or ArgumentException){Note("No se pudo leer la carpeta completa.");}
        finally{importing=false;}
    }
    void KeyPressed(object sender,KeyEventArgs e){
        if(Keyboard.FocusedElement is TextBoxBase or PasswordBox or ComboBox)return;
        if(e.Key==Key.MediaNextTrack)NextClick(sender,e);
        else if(e.Key==Key.MediaPreviousTrack)PreviousClick(sender,e);
        else if(e.Key==Key.MediaPlayPause||e.Key==Key.Space&&Keyboard.FocusedElement is not Button)Toggle(sender,e);
        else if(e.Key==Key.O&&Keyboard.Modifiers==ModifierKeys.Control)ImportClick(sender,e);
        else return;
        e.Handled=true;
    }
    void ClosingApp(object? sender,CancelEventArgs e){
        closing=true;CancelAccounts();StopSleeves();CancelEnergy();CancelStationSearch();timer.Stop();persist.Stop();EndStory();ClearLyrics();Save();ResetStandby();StopVoice();main.Close();standby.Close();
    }
}
