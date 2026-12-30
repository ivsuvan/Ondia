using System;
using System.IO;
using System.Linq;
using System.Threading;
using System.Threading.Tasks;
using System.Windows;
using System.Windows.Controls;
using System.Windows.Input;
using System.Windows.Media;
using System.Windows.Media.Animation;
using System.Speech.Synthesis;

namespace Ondia;

public partial class MainWindow {
    MediaPlayer main=new(),standby=new(),voice=new();
    CancellationTokenSource preparation=new();
    Song? current,next;
    Listen? log;
    double[] plan=new double[5];
    double resume,lastPosition,mix,voiceGain=1;
    bool opened,playing,ready,mixing,seeking;
    int turns;
    bool decisionMade,introduce;
    string? prepared;
    DateTime lastTick=DateTime.UtcNow,opening;
    int NextIndex(bool natural=false)=>natural&&db.Repeat==2?index:index+1<queue.Count?index+1:db.Repeat==1?0:-1;
    Uri Location(Song song){
        if(song.Source=="subsonic"){
            if(song.Server!=db.Server)throw new InvalidOperationException();
            return Subsonic("stream",song.Location);
        }
        if(song.Source=="radio"&&!Secure(song.Location))throw new InvalidOperationException();
        return new Uri(song.Location,UriKind.Absolute);
    }
    void Begin(int at,double start=0,bool announce=false){
        if(at<0||at>=queue.Count)return;
        var readyVoice=announce?prepared:null;
        if(readyVoice!=null)prepared=null;
        ResetStandby();if(!announce)StopVoice();main.Close();main=new MediaPlayer();
        opened=false;opening=DateTime.UtcNow;playing=true;resume=0;lastPosition=0;index=at;current=queue[index];log=null;decisionMade=false;introduce=false;
        ShowTrack();ListenTo(main);Refresh();
        try{
            main.Volume=0;main.Open(Location(current));resume=start;
            if(readyVoice!=null)SpeakFile(readyVoice);
        }catch(Exception ex)when(ex is IOException or ArgumentException or InvalidOperationException){
            Fail();
        }
    }
    void ListenTo(MediaPlayer device){
        device.MediaOpened+=(_,_)=>{
            if(device==main&&current!=null){
                opened=true;
                if(device.NaturalDuration.HasTimeSpan&&current.Source!="radio")current.Ms=device.NaturalDuration.TimeSpan.TotalMilliseconds;
                if(resume>0&&resume<current.Ms)device.Position=TimeSpan.FromMilliseconds(resume);
                resume=0;Levels();if(playing)device.Play();ShowTrack();Prepare();
            }else if(device==standby&&next!=null){
                if(device.NaturalDuration.HasTimeSpan)next.Ms=device.NaturalDuration.TimeSpan.TotalMilliseconds;
                ready=true;UpdatePlan();
            }
        };
        device.MediaFailed+=(_,_)=>{
            if(device==main)Fail();
            else if(device==standby){mixing=false;ready=false;mix=0;Levels();}
        };
        device.MediaEnded+=(_,_)=>{
            if(device!=main||!playing)return;
            if(current?.Source=="radio"){playing=false;opened=false;ShowTrack();Note("La emisora ha terminado. Pulsa reproducir para volver a conectar.");return;}
            int n=NextIndex(true);
            if(n<0){playing=false;opened=false;main.Close();StopVoice();ShowTrack();return;}
            if(mixing&&ready&&next==queue[n]){
                main.Close();main=standby;standby=new MediaPlayer();index=n;current=next;next=null;
                opened=true;mixing=false;ready=false;mix=0;log=null;decisionMade=false;introduce=false;lastPosition=0;
                main.SpeedRatio=1;Levels();ShowTrack();Refresh();Prepare();
            }else Begin(n,0,true);
        };
    }
    void Fail(){
        ResetStandby();main.Close();StopVoice();opened=false;playing=false;ShowTrack();
        Note("No se pudo reproducir. Comprueba la ruta, la conexión y los formatos instalados en Windows.");
    }
    void ResetStandby(){
        preparation.Cancel();preparation.Dispose();preparation=new CancellationTokenSource();
        if(prepared!=null)DeleteVoice(prepared);
        prepared=null;standby.Close();standby=new MediaPlayer();ready=false;mixing=false;mix=0;next=null;
        if(opened)Levels();
    }
    void Replan(bool prepareVoice=true){
        ResetStandby();UpdateSleeves();
        if(current?.Source=="radio")UpdateStationKeys();
        else if(current!=null){ShowTempo();ForwardKey.IsEnabled=NextIndex()>=0;}
        if(opened)Prepare(prepareVoice);
    }
    async Task Measure(Song song){
        if(song.Source!="local"||song.Measured)return;
        var data=await Task.Run(()=>Engine.Measure(song.Location));
        if(data==null||closing)return;
        if(data[0]>0){song.Bpm=data[0];song.Phase=data[1];}
        song.Gain=data[2];song.Measured=true;
    }
    async void Prepare(bool prepareVoice=true){
        var track=current;
        if(track==null||!opened||track.Source=="radio")return;
        var token=preparation.Token;
        _=CoverFor(track,token);
        int n=NextIndex(true);var following=n>=0?queue[n]:null;
        next=following;
        if(following!=null&&following!=track&&following.Source!="radio"){
            if(db.Mix>0)try{
                ListenTo(standby);standby.Volume=0;standby.Open(Location(following));
            }catch(InvalidOperationException){ready=false;}
            if(db.Dj&&prepareVoice){
                if(!decisionMade){introduce=++turns>=Math.Max(1,db.Interval);decisionMade=true;}
                if(introduce){turns=0;_ = PrepareVoice(track,following,token);}
            }
        }
        await Measure(track);if(closing||token.IsCancellationRequested)return;
        Levels();ShowTempo();
        if(following!=null&&db.Mix>0)await Measure(following);
        if(!closing&&!token.IsCancellationRequested)UpdatePlan();
    }
    void UpdatePlan(){
        if(!mixing&&current!=null&&next!=null)plan=Engine.Plan(current,next,db.Mix);
    }
    void ShowTempo(){
        if(current==null)return;
        Session.Text=current.Source=="radio"?"RADIO FM":mixing?"EN MEZCLA":
            $"TEMA {index+1} DE {queue.Count}"+(current.Bpm>0?$"  ·  {current.Bpm:0} BPM":"");
    }
    void ShowTrack(){
        if(current==null)return;
        PlayingTitle.Text=current.Title;PlayingTitle.ToolTip=current.Detail;
        Title=current.Title+" · Ondia";
        Artist.Text=current.Subtitle;Artist.ToolTip=current.Subtitle;Heart.Content=current.Heart;
        ShowArtwork();
        Play.Content=playing?"\uE769":"\uE768";
        ShowTempo();ShowConsole();ReadEnergy();
        if(page=="Letra"&&lyricSong!=current)LyricsPage();
        if(SystemParameters.ClientAreaAnimation)ArtFrame.BeginAnimation(OpacityProperty,new DoubleAnimation(.45,1,TimeSpan.FromMilliseconds(225)));
    }
    void ShowArtwork(){
        if(current==null)return;
        Artwork.Source=current.Image(700);
        Decorate();
        if(Artwork.Source!=null)Label.Fill=new ImageBrush(Artwork.Source){Stretch=Stretch.UniformToFill};
        else Label.SetResourceReference(System.Windows.Shapes.Shape.FillProperty,"Accent");
        Placeholder.Visibility=Show(Artwork.Source==null);
    }
    void ResizeArt(object sender,SizeChangedEventArgs e){
        ChannelFrame.Height=Math.Clamp(Stage.ActualHeight-194,62,116);
        SizeArt();
    }
    void Levels(){
        double Level(Song? s)=>Math.Min(1,db.Volume*(db.Normalize?Math.Pow(10,(s?.Gain??0)/20):1)*voiceGain);
        main.Volume=Level(current)*Math.Cos(mix*Math.PI/2);
        standby.Volume=Level(next)*Math.Sin(mix*Math.PI/2);
        voice.Volume=Math.Clamp(db.Volume*db.VoiceVolume,0,1);
    }
    void Tick(){
        var now=DateTime.UtcNow;double delta=Math.Clamp((now-lastTick).TotalSeconds,0,.4);lastTick=now;
        if(playing&&!opened&&(now-opening).TotalSeconds>30){Fail();return;}
        if(!playing||!opened||current==null)return;
        double pos=main.Position.TotalMilliseconds;
        bool live=current.Source=="radio";
        if(!seeking&&!live){
            Seek.MoveTo(pos);ShowClock(pos);
            if(Vinyl.IsVisible)Needle.X2=289-88*Math.Clamp(pos/Math.Max(1,current.Ms),0,1);
            if(page=="Letra")SyncLyric(pos);
        }
        if(!main.IsBuffering&&(live||pos>lastPosition)&&!seeking){
            if(log==null){log=new Listen{Id=current.Id};db.History.Add(log);}
            log.Seconds+=delta;
            if(live)RadioClock.Text=DialScale.Clock(log.Seconds*1000);
        }
        lastPosition=pos;
        if(!live&&!seeking&&ready&&plan[1]>0&&pos>=plan[0]){
            if(!mixing){
                standby.SpeedRatio=plan[2];standby.Play();mixing=true;ShowTempo();
            }
            mix=Engine.Fade(plan,pos);Levels();
        }
        if(prepared!=null&&!seeking&&current.Ms>0&&current.Ms-pos<=4500){
            string v=prepared;prepared=null;introduce=false;SpeakFile(v);
        }
        double target=speaking?.24:1;
        if(Math.Abs(voiceGain-target)>.001){
            voiceGain+=Math.Clamp(target-voiceGain,-delta*3.5,delta*1.6);Levels();
        }
    }
    void Toggle(object sender,RoutedEventArgs e){
        if(current==null){
            if(view.Count>0)StartView(0);
            else if(Library.Any()){Navigate("Biblioteca");StartView(0);}
            else Note("Añade música o elige una emisora.");
            return;
        }
        if(!opened){if(playing){main.Close();playing=false;ShowTrack();}else Begin(index,resume);return;}
        if(current.Source=="radio"&&playing){
            playing=false;opened=false;main.Close();ShowTrack();return;
        }
        playing=!playing;
        if(playing){main.Play();if(mixing)standby.Play();if(speaking)voice.Play();}
        else {main.Pause();if(mixing)standby.Pause();if(speaking)voice.Pause();}
        Play.Content=playing?"\uE769":"\uE768";ShowClock(Seek.Value);Save();
    }
    void PreviousClick(object sender,RoutedEventArgs e){
        if(current==null)return;
        if(current.Source=="radio"){StepStation(-1);return;}
        int back=SleeveIndex(-1);
        if(main.Position.TotalSeconds>4||back<0)Jump(0);
        else Begin(back);
    }
    void NextClick(object sender,RoutedEventArgs e){if(current?.Source=="radio"){StepStation(1);return;}int n=NextIndex();if(n>=0)Begin(n);}
    void RepeatClick(object sender,RoutedEventArgs e){db.Repeat=(db.Repeat+1)%3;RefreshRepeat();Replan();Save();}
    void RefreshRepeat(){
        Repeat.Content=db.Repeat==2?"\uE8ED":"\uE8EE";
        Repeat.ToolTip=db.Repeat==0?"Sin repetición":db.Repeat==1?"Repetir cola":"Repetir tema";
        Repeat.SetResourceReference(ForegroundProperty,db.Repeat==0?"Muted":"Accent");
    }
    void VolumeChanged(object sender,RoutedPropertyChangedEventArgs<double> e){db.Volume=e.NewValue;Levels();}
    void Spin(object sender,MouseWheelEventArgs e){Jump(Seek.Value+e.Delta*5000/120.0);e.Handled=true;}
    void Jump(double value){
        if(current==null||current.Source=="radio")return;
        value=Math.Clamp(value,0,current.Ms);
        if(page=="Letra")SyncLyric(value);
        if(!opened){resume=value;Seek.MoveTo(value);ShowClock(value);return;}
        if(mixing){standby.Pause();standby.Position=TimeSpan.Zero;mixing=false;mix=0;Levels();ShowTempo();}
        main.Position=TimeSpan.FromMilliseconds(value);Seek.MoveTo(value);ShowClock(value);
    }
    bool speaking;
    string? clip;
    void StopVoice(){
        var old=voice;voice=new MediaPlayer();old.Close();speaking=false;voiceGain=1;
        if(clip!=null)DeleteVoice(clip);
        clip=null;
    }
    static void DeleteVoice(string path){try{File.Delete(path);}catch(IOException){}catch(UnauthorizedAccessException){}}
    void SpeakFile(string path){
        StopVoice();clip=path;speaking=true;voiceGain=.24;
        var device=voice;
        device.MediaEnded+=(_,_)=>{if(voice==device)StopVoice();};
        device.MediaFailed+=(_,_)=>{if(voice==device){StopVoice();Note("No se pudo reproducir la locución.");}};
        Levels();device.Open(new Uri(path));if(playing)device.Play();
    }
    static Task LocalVoice(string text,string person,string path,CancellationToken cancel)=>Task.Run(()=>{
        using var tts=new SpeechSynthesizer();
        var local=tts.GetInstalledVoices().FirstOrDefault(v=>v.Enabled&&v.VoiceInfo.Culture.Name=="es-ES");
        if(person.Length>0)tts.SelectVoice(person);
        else if(local!=null)tts.SelectVoice(local.VoiceInfo.Name);
        tts.SetOutputToWaveFile(path);tts.Speak(text);
    },cancel);
    async Task PrepareVoice(Song before,Song after,CancellationToken cancel,bool immediate=false){
        string? path=null;
        try{
            // Evita gastar una solicitud de guion si ya se conoce el bloqueo de la voz.
            if(db.VoiceProvider!="Windows"&&db.Ai.Meter(db.VoiceProvider).Exhausted){
                Note("La voz de "+db.VoiceProvider+" está en pausa o ha alcanzado su límite. Revisa Mi DJ.");
                return;
            }
            string text=await Intro(before,after,cancel);
            cancel.ThrowIfCancellationRequested();
            path=Path.Combine(Catalog.Home,"dj-"+Guid.NewGuid().ToString("N")+VoiceExtension(db.VoiceProvider));
            if(db.VoiceProvider=="Windows")await LocalVoice(text,db.Voice,path,cancel);
            else await CloudVoice(text,path,cancel);
            cancel.ThrowIfCancellationRequested();
            if(immediate)SpeakFile(path);else prepared=path;
            path=null;
        }catch(OperationCanceledException)when(cancel.IsCancellationRequested){}
        catch(ProviderError error){Note(error.Message);}
        catch(Exception){Note("DJ no disponible. Revisa la voz, el proveedor y las claves de Mi DJ.");}
        finally{if(path!=null)DeleteVoice(path);}
    }
}
