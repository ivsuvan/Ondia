using System;
using System.IO;
using System.Collections.Generic;
using System.Linq;
using System.Text;
using System.Text.Json;
using System.Text.Json.Serialization;
using System.Security.Cryptography;
using System.Windows.Media.Imaging;
using System.Runtime.InteropServices;
using NAudio.Wave;

namespace Ondia;

public sealed class Song {
    public string Id { get; set; } = Guid.NewGuid().ToString("N");
    public string Location { get; set; } = "";
    public string Title { get; set; } = "";
    public string Artist { get; set; } = "";
    public string Album { get; set; } = "";
    public string Genre { get; set; } = "";
    public string Tags { get; set; } = "";
    public string Lyrics { get; set; } = "";
    public string CoverId { get; set; } = "";
    public string Picture { get; set; } = "";
    public string Source { get; set; } = "local";
    public string Server { get; set; } = "";
    public double Ms { get; set; }
    public double Bpm { get; set; }
    public double Phase { get; set; }
    public double Gain { get; set; }
    public bool Measured { get; set; }
    [JsonIgnore] public byte[]? Energy { get; set; }
    public bool Favorite { get; set; }
    public bool Hidden { get; set; }
    [JsonIgnore] public string Subtitle => string.Join("  ·  ", new[]{Artist,Album,Tags}.Where(x=>x.Length>0));
    [JsonIgnore] public string Time => Source=="radio" ? "Directo" : Ms>0 ? Stamp(Ms) : "";
    [JsonIgnore] public string Detail => Title+"\n"+Subtitle+(Bpm>0?"\n"+Math.Round(Bpm)+" BPM":"");
    [JsonIgnore] public string Heart => Favorite ? "\uEB52" : "\uEB51";
    [JsonIgnore] public BitmapImage? Thumb => Image(110);
    public static string Stamp(double ms) => DialScale.Clock(ms);
    public BitmapImage? Image(int width) {
        if(Picture.Length==0)return null;
        try {
            var image=new BitmapImage();
            image.BeginInit();image.DecodePixelWidth=width;image.CacheOption=BitmapCacheOption.OnLoad;
            image.UriSource=new Uri(Path.Combine(Catalog.Home,Path.GetFileName(Picture)));image.EndInit();image.Freeze();
            return image;
        }catch{return null;}
    }
    public static Song Read(string file) {
        var song=new Song{Location=file,Title=Path.GetFileNameWithoutExtension(file),Artist="Artista desconocido"};
        try {
            using var media=TagLib.File.Create(file);
            var t=media.Tag;
            song.Title=t.Title??song.Title;song.Artist=t.JoinedPerformers is {Length:>0} a?a:song.Artist;
            song.Album=t.Album??"";song.Genre=t.FirstGenre??"";song.Bpm=t.BeatsPerMinute;
            song.Ms=media.Properties.Duration.TotalMilliseconds;
            song.Lyrics=t.Lyrics??"";
            if(t.Pictures.FirstOrDefault() is { } pic && pic.Data.Count<12*1024*1024) {
                song.Picture=song.Id+".art";
                File.WriteAllBytes(Path.Combine(Catalog.Home,song.Picture),pic.Data.Data);
            }
        }catch{/* El decodificador puede leer archivos sin etiquetas válidas. */}
        return song;
    }
}

public sealed class Listen {
    public string Id { get; set; } = "";
    public DateTime At { get; set; } = DateTime.Now;
    public double Seconds { get; set; }
}

public sealed class Catalog {
    public static readonly string Home=Path.Combine(Environment.GetFolderPath(Environment.SpecialFolder.LocalApplicationData),"Ondia");
    static readonly string Store=Path.Combine(Home,"ondia.json");
    public List<Song> Songs { get; set; } = new();
    public List<Listen> History { get; set; } = new();
    public Dictionary<string,List<string>> Lists { get; set; } = new();
    public List<string> Queue { get; set; } = new();
    public int Position { get; set; }
    public double Offset { get; set; }
    public double Volume { get; set; }=.78;
    public int Repeat { get; set; }=1;
    public int Mix { get; set; }=8;
    public bool Normalize { get; set; }=true;
    public string Skin { get; set; }="Original";
    public bool Dj { get; set; }
    public int Interval { get; set; }=3;
    public string Personality { get; set; }="";
    public string Voice { get; set; }="";
    public string VoiceProvider { get; set; }="Windows";
    public double VoiceVolume { get; set; }=1;
    [JsonPropertyName("options")] public DjSettings Ai { get; set; }=new();
    public string Writer { get; set; }="gpt-4.1-mini";
    public string Endpoint { get; set; }="https://api.openai.com/v1/chat/completions";
    public string WriterSecret { get; set; }="";
    public string VoiceSecret { get; set; }="";
    public string Server { get; set; }="";
    public string Login { get; set; }="";
    public string ServerSecret { get; set; }="";
    public static string Protect(string key)=>key.Length==0?"":Convert.ToBase64String(ProtectedData.Protect(Encoding.UTF8.GetBytes(key),null,DataProtectionScope.CurrentUser));
    public static string Unprotect(string key){
        if(key.Length==0)return "";
        try{return Encoding.UTF8.GetString(ProtectedData.Unprotect(Convert.FromBase64String(key),null,DataProtectionScope.CurrentUser));}
        catch{return "";}
    }
    public static Catalog Load(){
        Directory.CreateDirectory(Home);
        if(!File.Exists(Store))return new Catalog();
        try{return JsonSerializer.Deserialize<Catalog>(File.ReadAllText(Store))??new Catalog();}
        catch(JsonException){
            File.Copy(Store,Store+"."+DateTime.Now.Ticks+".bak");
            return new Catalog();
        }
    }
    public void Save(){
        string tmp=Store+".tmp";
        using(var file=File.Create(tmp))JsonSerializer.Serialize(file,this);
        File.Move(tmp,Store,true);
    }
}

internal static class Engine {
    const string Lib="ondia_engine.dll";
    [DllImport(Lib,CallingConvention=CallingConvention.Cdecl)] static extern void ondia_plan(double a,double b,double seconds,double ta,double pa,double tb,double pb,[Out] double[] result);
    [DllImport(Lib,CallingConvention=CallingConvention.Cdecl)] static extern void ondia_measure([In] float[] pcm,nuint samples,nuint rate,[Out] double[] result);
    [DllImport(Lib,CallingConvention=CallingConvention.Cdecl)] static extern double ondia_fade(double start,double end,double pivot,double kind,double pos);
    public static double[] Plan(Song a,Song b,int seconds){
        var p=new double[5];
        if(seconds>0)ondia_plan(a.Ms,b.Ms,seconds,a.Bpm,a.Phase,b.Bpm,b.Phase,p);
        return p;
    }
    public static double Fade(double[] p,double pos)=>ondia_fade(p[0],p[1],p[4],p[3],pos);
    public static double[]? Measure(string path){
        try {
            using var reader=new MediaFoundationReader(path);
            var samples=reader.ToSampleProvider();
            int rate=samples.WaveFormat.SampleRate,ch=samples.WaveFormat.Channels;
            if(ch<1||ch>12||rate is <8000 or >192000)return null;
            var buffer=new float[4096*ch];var mono=new float[rate*30];
            int i=0;
            while(i<mono.Length){
                int n=samples.Read(buffer,0,buffer.Length);
                if(n<ch)break;
                for(int j=0;j+ch<=n&&i<mono.Length;j+=ch) {
                    for(int k=0;k<ch;k++)mono[i]+=buffer[j+k]/ch;
                    i++;
                }
            }
            var result=new double[3];
            ondia_measure(mono,(nuint)i,(nuint)rate,result);
            return result;
        }catch{return null;}
    }
}
