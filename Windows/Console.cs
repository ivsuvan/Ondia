// SPDX-License-Identifier: GPL-3.0-only
using System;
using System.Linq;
using System.Threading;
using System.Threading.Tasks;
using System.Windows;
using System.Windows.Automation;
using System.Windows.Controls;
using System.Windows.Media;
using NAudio.Wave;

namespace Ondia;

public partial class MainWindow {
    bool remaining;
    StationBank bank=new(Array.Empty<Preset>());
    Song? scanning;
    CancellationTokenSource? energyTask;
    void ConnectDials(){
        Seek.Preview+=ms=>{seeking=true;ShowClock(ms);};
        Seek.Commit+=ms=>{seeking=false;Jump(ms);};
        Seek.Cancel+=()=>{
            seeking=false;
            double pos=opened?main.Position.TotalMilliseconds:resume;
            Seek.MoveTo(pos);ShowClock(pos);
        };
        StationDial.Preview+=value=>{
            int i=(int)value;
            StationPreview.Text=bank.At(i)?.Title??"Mi dial";
            BankSize.Text=$"{i+1} / {bank.Count}";
        };
        StationDial.Cancel+=ResetPreview;
        StationDial.Commit+=value=>{
            ResetPreview();
            if(current?.Source=="radio"&&bank.At((int)Math.Round(value)) is Preset target&&target.Id!=current.Id)
                RadioPlay(target.Title,target.Address);
        };
        Deactivated+=(_,_)=>{Seek.Abort();StationDial.Abort();};
    }
    void ResetPreview(){
        int selected=bank.Index(current?.Id);
        StationDial.MoveTo(Math.Max(selected,0));
        StationPreview.Text=bank.Count>1?"Mi dial":"Mi emisora";
        BankSize.Text=selected>=0?$"{selected+1} / {bank.Count}":"";
    }
    void StyleDials(){
        var theme=db.Skin;
        double radius=theme switch {"Cyberpunk" or "8 bits" or "Winamp"=>0,"Linde"=>4,"iPod Classic"=>9,"Surco"=>26,"Brisa"=>18,_=>14};
        Resources["KeyRadius"]=new CornerRadius(radius);
        Resources["PlayRadius"]=new CornerRadius(theme switch {"Surco"=>9,"Brisa"=>26,"Original"=>18,_=>radius});
        Resources["PlayFace"]=theme=="Original"?Paint("#FF7455"):BrushOf("Accent");
        Resources["KeyFace"]=theme=="Original"?Paint("#302E2E"):BrushOf("Surface");
        Resources["KeyBase"]=Paint(theme is "Brisa" or "iPod Classic"?"#350B1622":"#77010104");
        Resources["KeyRim"]=Paint(theme switch {"Winamp"=>"#72728E","Linde"=>"#99EBCB88","8 bits"=>"#8886BC", "Brisa" or "iPod Classic"=>"#2F25343C",_=>"#20FFFFFF"});
        Speaker.Skin=theme;Speaker.InvalidateVisual();
        Elapsed.FontFamily=theme switch {
            "Original"=>new FontFamily("Segoe UI Semilight"),"Winamp"=>new FontFamily("Consolas"),
            "Brisa"=>new FontFamily("Georgia"),_=>FontFamily
        };
        Elapsed.FontWeight=theme is "Surco" or "Linde" or "8 bits"?FontWeights.Bold:FontWeights.Normal;
        Elapsed.FontStyle=theme=="Brisa"?FontStyles.Italic:FontStyles.Normal;
        Elapsed.SetResourceReference(TextBlock.ForegroundProperty,theme=="Winamp"?"Accent":"Ink");
        Timeline.Background=theme=="Winamp"?Paint("#070C0B"):Brushes.Transparent;
        Timeline.Margin=theme=="Winamp"?new Thickness(4,4,4,12):new Thickness(0,0,0,12);
        ShowConsole();
    }
    void ShowConsole(){
        UpdateSleeves();
        bool live=current?.Source=="radio";
        bool wheel=db.Skin=="iPod Classic"&&!live;
        ArtFrame.Visibility=Show(!live&&db.Skin!="Surco");
        Vinyl.Visibility=Show(!live&&db.Skin=="Surco");
        TrackConsole.Visibility=MusicTools.Visibility=ShuffleKey.Visibility=Repeat.Visibility=Show(!live);
        RadioFace.Visibility=Tuning.Visibility=ChangeStation.Visibility=SoundOutput.Visibility=StationHeart.Visibility=Show(live);
        Wheel.Visibility=Show(wheel);Transport.Visibility=Show(!wheel);
        BackKey.IsEnabled=current!=null;
        ForwardKey.IsEnabled=current!=null&&NextIndex()>=0;
        double position=opened?main.Position.TotalMilliseconds:resume;
        Seek.Track(db.Skin,live?0:current?.Ms??0,position,current?.Energy);
        if(live){
            RadioTitle.Text=current!.Title;
            RadioTitle.ToolTip=current.Title;
            RadioHost.Text=Uri.TryCreate(current.Location,UriKind.Absolute,out var address)?address.Host:"";
            RadioClock.Text=DialScale.Clock((log?.Seconds??0)*1000);
            AirStatus.Text=playing?(opened?"En directo":"Conectando…"):"En pausa";
            AirLight.SetResourceReference(System.Windows.Shapes.Shape.FillProperty,playing?"Accent":"Muted");
            UpdateBank();
        }else{
            StationDial.Abort();
            ClockKey.IsEnabled=Seek.IsEnabled;
            Total.Text=Seek.Maximum>0?DialScale.Clock(Seek.Maximum):"–:––";
            ShowClock(position);
        }
        RefreshRadioRows();
    }
    void UpdateBank(){
        bank=new StationBank(db.Songs.Where(s=>s.Source=="radio"&&!s.Hidden).Select(s=>new Preset(s.Id,s.Title,s.Location)));
        if(current?.Source!="radio")return;
        int n=bank.Index(current.Id);
        StationHeart.Content=current.Heart;
        StationHeart.SetResourceReference(ForegroundProperty,current.Favorite?"Accent":"Ink");
        StationHeart.ToolTip=current.Favorite?"Quitar de favoritas":"Guardar en favoritas";
        AutomationProperties.SetName(StationHeart,(string)StationHeart.ToolTip);
        UpdateStationKeys();
        Channel.Text=n>=0?(n+1).ToString("00"):"––";
        StationDial.Channels(db.Skin,bank.Count,n);
        ResetPreview();
    }
    static bool IsRadio(Song song)=>song.Source=="radio";
    (int position,Preset? station) StationTarget(int delta)=>
        bank.Transport(queue,index,IsRadio,current?.Id,delta,db.Repeat);
    void UpdateStationKeys(){
        static bool Available((int position,Preset? station) t)=>t.position>=0||t.station.HasValue;
        BackKey.IsEnabled=Available(StationTarget(-1));
        ForwardKey.IsEnabled=Available(StationTarget(1));
    }
    void StepStation(int delta){
        var (position,station)=StationTarget(delta);
        if(position>=0)Begin(position);
        else if(station is Preset other)RadioPlay(other.Title,other.Address);
    }
    void OutputClick(object sender,RoutedEventArgs e){
        try{
            System.Diagnostics.Process.Start(new System.Diagnostics.ProcessStartInfo("ms-settings:sound"){UseShellExecute=true});
        }catch(Exception ex)when(ex is InvalidOperationException or System.ComponentModel.Win32Exception){
            Note("Selecciona la salida de audio en Configuración de Windows > Sistema > Sonido.");
        }
    }
    void StationListClick(object sender,RoutedEventArgs e)=>Navigate("Radio");
    void ToggleClock(object sender,RoutedEventArgs e){
        remaining=!remaining;
        ShowClock(Seek.Value);
    }
    void ShowClock(double ms){
        if(Vinyl.Visibility==Visibility.Visible)Vinyl.Seek(ms,Seek.Maximum);
        bool known=Seek.Maximum>0;
        string time=!known?"–:––":remaining?"−"+DialScale.Clock(Seek.Maximum-ms,true):DialScale.Clock(ms);
        if(Elapsed.Text!=time){
            Elapsed.Text=time;
            AutomationProperties.SetName(ClockKey,(remaining?"Tiempo restante ":"Tiempo transcurrido ")+time);
        }
        string mode=seeking?"POSICIÓN":remaining?"RESTANTE":!playing?"EN PAUSA":!opened?"CARGANDO":mixing?"EN MEZCLA":speaking?"MI DJ":db.Dj?"RADIO CON DJ":"EN EL AIRE";
        if(Mode.Text!=mode)Mode.Text=mode;
        ModeLight.Opacity=playing?1:.40;
    }
    void CancelEnergy(){
        energyTask?.Cancel();energyTask?.Dispose();energyTask=null;scanning=null;
    }
    // El motor de mezcla sigue analizando 30 s. La forma de onda tiene su
    // propio lector, con memoria acotada y cancelación al cambiar de pista.
    async void ReadEnergy(){
        if(scanning==current)return;
        CancelEnergy();
        if(current is not {Source:"local",Energy:null,Ms:>0} song||!opened||closing||!double.IsFinite(song.Ms))return;
        scanning=song;
        energyTask=new CancellationTokenSource();
        var token=energyTask.Token;
        double duration=song.Ms;
        try{
            var data=await Task.Run(()=>{
                token.ThrowIfCancellationRequested();
                using var reader=new MediaFoundationReader(song.Location);
                var pcm=reader.ToSampleProvider();
                int channels=pcm.WaveFormat.Channels,rate=pcm.WaveFormat.SampleRate;
                if(channels is <1 or >12||rate is <8000 or >192000)return Array.Empty<byte>();
                var energy=new TrackEnergy((long)Math.Round(duration*rate/1000));
                var buffer=new float[4096*channels];
                while(true){
                    token.ThrowIfCancellationRequested();
                    int size=pcm.Read(buffer,0,buffer.Length);
                    if(size<channels)break;
                    energy.Add(buffer.AsSpan(0,size),channels);
                }
                return energy.Finish();
            },token);
            if(token.IsCancellationRequested||closing||current!=song||duration!=song.Ms)return;
            song.Energy=data;
            Seek.SetLevels(data);
        }catch(OperationCanceledException)when(token.IsCancellationRequested){}
        catch(Exception ex)when(ex is not OutOfMemoryException){
            // El códec de la interfaz puede no estar disponible. Se conserva la regla.
        }
    }
}
