// SPDX-License-Identifier: GPL-3.0-only
using System;
using System.Collections.Generic;
using System.Linq;

namespace Ondia;

// La aguja y el gesto comparten los mismos márgenes y la misma escala.
internal static class DialScale {
    public const double Inset=3;
    public static double Duration(double ms)=>double.IsFinite(ms)&&ms>0?ms:0;
    public static double Fraction(double ms,double length)=>Duration(length)==0?0:Math.Clamp(Duration(ms)/length,0,1);
    public static double? Seek(double x,double width,double ms){
        if(!double.IsFinite(x)||!double.IsFinite(width)||width<=2*Inset||Duration(ms)==0)return null;
        return Math.Clamp((x-Inset)/(width-2*Inset),0,1)*ms;
    }
    public static string Clock(double ms,bool up=false){
        var seconds=(long)Math.Min(1e12,up?Math.Ceiling(Duration(ms)/1000):Duration(ms)/1000);
        return seconds<3600?$"{seconds/60}:{seconds%60:00}":$"{seconds/3600}:{seconds/60%60:00}:{seconds%60:00}";
    }
    static readonly double[] steps={1,2,5,10,15,30,60,120,300,600,900,1800,3600,7200,18000,36000};
    public static IEnumerable<(double x,bool major)> Ticks(double width,double ms){
        double seconds=Duration(ms)/1000;
        if(!double.IsFinite(width)||width<=0||seconds<=0)yield break;
        int n=(int)Math.Clamp(width/5,1,128);
        double step=steps.FirstOrDefault(v=>seconds/v<=n,seconds/n);
        int group=step is 15 or 900?4:step is 10 or 600?6:5;
        for(int i=0;i<n&&i*step<seconds;i++){
            double x=width*(i*step/seconds);
            if(i==0||x<=width-3)yield return (x,i%group==0);
        }
        yield return (width,true);
    }
    public static byte[] Columns(byte[]? values,int count){
        if(values==null||count<1||values.Length==0)return Array.Empty<byte>();
        count=Math.Min(count,values.Length);
        var bins=new byte[count];
        for(int i=0;i<count;i++)
            for(int j=i*values.Length/count;j<(i+1)*values.Length/count;j++)bins[i]=Math.Max(bins[i],values[j]);
        return bins;
    }
}

// Lectura incremental de energía por canal. No se guarda el audio en memoria.
internal sealed class TrackEnergy {
    const int Resolution=256;
    readonly double[] sums=new double[Resolution];
    readonly int[] sizes=new int[Resolution];
    readonly long frames;
    long cursor;
    public TrackEnergy(long frames){this.frames=frames;}
    public void Add(ReadOnlySpan<float> samples,int channels){
        if(frames<=0||channels<1)return;
        for(int i=0;i<=samples.Length-channels&&cursor<frames;i+=channels,cursor++){
            int bin=(int)(cursor*Resolution/frames);
            for(int c=0;c<channels;c++){
                double v=samples[i+c];
                if(double.IsFinite(v))sums[bin]+=v*v;
            }
            sizes[bin]++;
        }
    }
    public byte[] Finish(){
        // Un archivo parcial no debe dibujar el final como un silencio.
        if(frames<=0||cursor<0.98*frames)return Array.Empty<byte>();
        var levels=sums.Select((v,i)=>Math.Sqrt(v/Math.Max(1,sizes[i]))).ToArray();
        double peak=levels.Max();
        return peak<=0?Array.Empty<byte>():levels.Select(v=>(byte)Math.Round(255*v/peak)).ToArray();
    }
}

internal readonly record struct Preset(string Id,string Title,string Address);
internal sealed class StationBank {
    readonly Dictionary<string,int> positions;
    public Preset[] Channels {get;}
    public int Count=>Channels.Length;
    public StationBank(IEnumerable<Preset> items){
        Channels=items.Where(s=>Uri.TryCreate(s.Address,UriKind.Absolute,out var uri)
                                &&uri.Scheme=="https"&&uri.UserInfo.Length==0&&uri.Host.Length>0)
            .DistinctBy(s=>s.Id).OrderBy(s=>s.Title,StringComparer.CurrentCultureIgnoreCase)
            .ThenBy(s=>s.Id,StringComparer.Ordinal).ToArray();
        positions=Channels.Select((item,index)=>(item.Id,index)).ToDictionary(x=>x.Id,x=>x.index);
    }
    public int Index(string? id)=>id!=null?positions.GetValueOrDefault(id,-1):-1;
    public Preset? At(int i)=>i>=0&&i<Count?Channels[i]:null;
    public Preset? Neighbor(string? id,int delta){
        int i=Index(id);
        return i<0||delta is not (-1 or 1)?null:At(i+delta);
    }
    // Favoritas, listas y «Escuchar a continuación» admiten música junto a
    // una emisora. Solo en una sesión de radio pura las teclas recorren el dial.
    static bool Mixed<T>(IReadOnlyList<T> queue,int current,Func<T,bool> isRadio)=>
        current>=0&&current<queue.Count&&isRadio(queue[current])&&queue.Any(item=>!isRadio(item));
    public (int position,Preset? station) Transport<T>(IReadOnlyList<T> queue,int current,Func<T,bool> isRadio,
                                                       string? id,int delta,int repeat){
        if(Mixed(queue,current,isRadio))return (SleeveOrder.Neighbor(queue.Count,current,delta,repeat),null);
        return (-1,Neighbor(id,delta));
    }
    public static int Tune<T>(List<T> queue,int current,Func<T,bool> isRadio,T station){
        if(Mixed(queue,current,isRadio)){
            queue[current]=station;
            return current;
        }
        queue.Clear();queue.Add(station);
        return 0;
    }
    // El tramo permanece fijo durante todo el arrastre y se centra al soltar.
    public static (int start,int size) Window(int count,int current,double width){
        if(count<=0||current<0||current>=count||!double.IsFinite(width)||width<=0)return (0,0);
        int size=Math.Min(count,(int)Math.Clamp(width/48,1,5));
        return (Math.Clamp(current-size/2,0,count-size),size);
    }
    public static int? Select(int count,int current,double width,double x){
        var (start,size)=Window(count,current,width);
        if(size<2||!double.IsFinite(x))return null;
        return start+Math.Min(size-1,(int)(Math.Clamp(x/width,0,1)*size));
    }
}

// Las fundas representan saltos manuales. «Repetir tema» solo interviene
// cuando el audio llega al final, igual que al pulsar Anterior y Siguiente.
internal static class SleeveOrder {
    public static int Neighbor(int count,int current,int offset,int repeat){
        if(count<2||current<0||current>=count||offset is not (-1 or 1))return -1;
        int target=current+offset;
        if(target>=0&&target<count)return target;
        return repeat==1?(target<0?count-1:0):-1;
    }
}
