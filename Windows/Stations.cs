// SPDX-License-Identifier: GPL-3.0-only
using System;
using System.Collections.Generic;
using System.Linq;
using System.Net.Http;
using System.Threading;
using System.Threading.Tasks;
using System.Windows;
using System.Windows.Automation;
using System.Windows.Controls;
using System.Windows.Input;
using System.Windows.Media;

namespace Ondia;

public partial class MainWindow {
    StackPanel? memories,results;
    readonly List<Song> directory=new();
    CancellationTokenSource? stationSearch;

    void CancelStationSearch(){
        stationSearch?.Cancel();stationSearch?.Dispose();stationSearch=null;
        directory.Clear();memories=results=null;
    }
    void StationForm(){
        CancelStationSearch();Fields.Children.Clear();Section("Añadir emisora");
        var name=Input("Nombre","");var url=Input("URL HTTPS del flujo","");
        Hint("Pega el flujo de audio, por ejemplo MP3 o AAC. Las páginas web de las emisoras no son flujos.");
        bool Valid(){
            if(Secure(url.Text.Trim()))return true;
            Note("La emisora necesita un enlace HTTPS válido.");return false;
        }
        Add("Guardar y escuchar",()=>{
            if(!Valid())return;
            RadioPlay(name.Text.Trim(),url.Text.Trim());RadioPage();
        },true);
        Add("Añadir a favoritas",()=>{
            if(!Valid())return;
            Remember(name.Text.Trim(),url.Text.Trim()).Favorite=true;Save();UpdateBank();RadioPage();
        });
        Add("Volver",RadioPage);
    }
    static Song NewStation(string name,string address)=>new(){
        Location=address,Title=name.Length>0?name:new Uri(address).Host,Source="radio",Artist="Radio en directo"
    };
    Song Remember(string name,string address){
        var station=db.Songs.FirstOrDefault(x=>x.Source=="radio"&&x.Location==address);
        if(station==null){
            station=NewStation(name,address);db.Songs.Add(station);catalog.Add(station.Id,station);
        }
        return station;
    }
    void RadioPlay(string name,string address){
        if(!Secure(address))return;
        var station=Remember(name,address);
        int at=StationBank.Tune(queue,index,IsRadio,station);
        Begin(at);Save();
    }
    void StationRow(StackPanel owner,Song entry){
        var station=entry;
        int n=bank.Index(station.Id);
        bool active=current?.Id==station.Id;
        bool running=active&&playing;
        var ink=BrushOf(active?"Ground":"Ink");
        var line=new DockPanel{Margin=new Thickness(9,4,5,4)};
        var plate=new Border{Child=line,Margin=new Thickness(0,0,0,6),Background=BrushOf(active?"Ink":"Surface"),
            CornerRadius=(CornerRadius)FindResource("ControlRadius")};
        var heart=Btn(station.Heart,()=>Like(Remember(station.Title,station.Location)));
        heart.ToolTip=station.Favorite?"Quitar de favoritas":"Guardar en favoritas";
        AutomationProperties.SetName(heart,heart.ToolTip+" "+station.Title);
        heart.FontFamily=new FontFamily("Segoe MDL2 Assets");heart.FontSize=17;
        heart.Foreground=active?ink:BrushOf(station.Favorite?"Accent":"Muted");
        heart.Background=Brushes.Transparent;heart.Width=44;heart.Height=44;heart.Padding=new Thickness(0);
        DockPanel.SetDock(heart,Dock.Right);line.Children.Add(heart);
        var play=Btn("",()=>{
            if(current?.Id==station.Id)Toggle(this,new RoutedEventArgs());
            else RadioPlay(station.Title,station.Location);
        });
        play.HorizontalContentAlignment=HorizontalAlignment.Stretch;play.VerticalContentAlignment=VerticalAlignment.Center;
        play.Background=Brushes.Transparent;play.Foreground=ink;play.Padding=new Thickness(0);play.MinHeight=44;
        AutomationProperties.SetName(play,(running?"Pausar ":"Escuchar ")+station.Title);
        var row=new DockPanel();
        var glyph=new TextBlock{Text=running?"\uE769":"\uE768",FontFamily=new FontFamily("Segoe MDL2 Assets"),
            VerticalAlignment=VerticalAlignment.Center,Width=28,FontSize=15,TextAlignment=TextAlignment.Center};
        DockPanel.SetDock(glyph,Dock.Right);row.Children.Add(glyph);
        if(n>=0){
            var number=new TextBlock{Text=(n+1).ToString("00"),FontSize=23,FontWeight=FontWeights.SemiBold,
                Foreground=active?ink:BrushOf("Accent"),VerticalAlignment=VerticalAlignment.Center};
            row.Children.Add(new Viewbox{Child=number,Width=49,Height=33,StretchDirection=StretchDirection.DownOnly,
                Margin=new Thickness(0,0,8,0)});
        }
        var copy=new StackPanel{VerticalAlignment=VerticalAlignment.Center,Margin=new Thickness(5,0,6,0)};
        copy.Children.Add(new TextBlock{Text=station.Title,ToolTip=station.Title,FontSize=16,FontWeight=FontWeights.SemiBold});
        string host=new Uri(station.Location).Host;
        copy.Children.Add(new TextBlock{Text=active?(!playing?"EN PAUSA":opened?"EN DIRECTO":"CONECTANDO…"):host,
            FontFamily=new FontFamily("Consolas"),FontSize=12,Opacity=.78,Margin=new Thickness(0,2,0,0)});
        row.Children.Add(copy);play.Content=row;line.Children.Add(play);
        owner.Children.Add(plate);
    }
    void RefreshRadioRows(){
        if(page!="Radio"||memories==null||results==null)return;
        results.Children.Clear();memories.Children.Clear();
        var saved=bank.Channels.Select(s=>catalog[s.Id]).ToList();
        var byAddress=saved.DistinctBy(s=>s.Location).ToDictionary(s=>s.Location);
        foreach(var result in directory)
            StationRow(results,byAddress.GetValueOrDefault(result.Location,result));
        void Group(string title,IEnumerable<Song> items){
            var songs=items.ToArray();
            if(songs.Length==0)return;
            memories.Children.Add(new TextBlock{Text=title,FontSize=18,FontWeight=FontWeights.SemiBold,Margin=new Thickness(0,16,0,9)});
            foreach(var song in songs)StationRow(memories,song);
        }
        Group("Favoritas",saved.Where(s=>s.Favorite));
        var recent=db.History.AsEnumerable().Reverse().Select(l=>l.Id).Distinct().Where(id=>bank.Index(id)>=0);
        // Antes de que llegue la primera muestra, la emisora activa todavía no tiene historial.
        var order=recent.Concat(db.Songs.AsEnumerable().Reverse().Select(s=>s.Id).Where(id=>bank.Index(id)>=0));
        if(current?.Source=="radio"&&bank.Index(current.Id)>=0)order=order.Prepend(current.Id);
        Group("Recientes",order.Distinct().Select(id=>catalog[id]).Where(s=>!s.Favorite));
        if(saved.Count==0&&directory.Count==0)
            memories.Children.Add(new TextBlock{Text="Busca por nombre o añade una URL para empezar tu dial.",
                TextWrapping=TextWrapping.Wrap,Margin=new Thickness(0,28,0,0),Foreground=BrushOf("Muted")});
    }
    void RadioPage(){
        CancelStationSearch();Fields.Children.Clear();UpdateBank();
        var search=new DockPanel{Margin=new Thickness(0,0,0,10)};
        var query=new TextBox{MaxLength=100,MinHeight=42};
        AutomationProperties.SetName(query,"Nombre de la emisora");
        var go=Btn("Buscar",()=>{},true);go.Margin=new Thickness(8,0,0,0);
        DockPanel.SetDock(go,Dock.Right);search.Children.Add(go);search.Children.Add(query);
        Fields.Children.Add(search);
        Hint("Busca emisoras por nombre en Radio Browser.");
        results=new StackPanel();memories=new StackPanel();
        Fields.Children.Add(results);Fields.Children.Add(memories);
        RefreshRadioRows();
        async Task Find(){
            string term=query.Text.Trim();
            if(term.Length<2){Note("Escribe al menos dos caracteres.");return;}
            stationSearch?.Cancel();stationSearch?.Dispose();
            stationSearch=new CancellationTokenSource();
            var token=stationSearch.Token;
            directory.Clear();RefreshRadioRows();Note("Buscando emisoras…");
            foreach(string region in new[]{"de1","nl1","at1"}){
                try{
                    using var req=new HttpRequestMessage(HttpMethod.Get,"https://"+region+".api.radio-browser.info/json/stations/search?hidebroken=true&limit=40&order=clickcount&reverse=true&name="+E(term));
                    using var doc=await Json(req,token);
                    if(token.IsCancellationRequested)return;
                    var seen=new HashSet<string>();
                    foreach(var item in doc.RootElement.EnumerateArray()){
                        string title=Str(item,"name").Trim(),address=Str(item,"url_resolved").Trim();
                        if(!Secure(address))address=Str(item,"url").Trim();
                        if(Secure(address)&&seen.Add(address))directory.Add(NewStation(title,address));
                    }
                    break;
                }catch(OperationCanceledException)when(token.IsCancellationRequested){return;}
                catch(Exception){
                    if(token.IsCancellationRequested)return;
                    directory.Clear();
                    if(region=="at1"){Note("Directorio no disponible. Puedes añadir una URL directamente.");return;}
                }
            }
            RefreshRadioRows();Note(directory.Count+" emisoras con flujo HTTPS.");
        }
        go.Click+=async(_,_)=>await Find();
        query.KeyDown+=async(_,e)=>{if(e.Key==Key.Enter){e.Handled=true;await Find();}};
        query.TextChanged+=(_,_)=>{
            if(stationSearch==null)return;
            stationSearch.Cancel();stationSearch.Dispose();stationSearch=null;
            directory.Clear();RefreshRadioRows();Note("");
        };
    }
}
