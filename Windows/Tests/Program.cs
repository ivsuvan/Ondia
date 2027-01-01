// SPDX-License-Identifier: GPL-3.0-only
using System;
using System.Globalization;
using System.IO;
using System.Linq;
using System.Text.Json;
using System.Threading;
using System.Threading.Tasks;
using Ondia;

int checks=0;
void Check(bool ok,string name){
    if(!ok)throw new Exception(name);
    checks++;
}
CultureInfo.CurrentCulture=new("en-US");
CultureInfo.CurrentUICulture=new("ca-ES");
var target=Lyrics.Language();
Check(target.Name=="ca-ES","Usar el idioma de la interfaz, aunque la región sea distinta");
CultureInfo.CurrentUICulture=new("ar-EG");
Check(Lyrics.Language().TextInfo.IsRightToLeft,"El idioma de lectura admite escritura de derecha a izquierda");
var raw="[ar:Prueba]\r\n[00:04.25][00:01.2] Uno\n[00:02.321]<00:02.300>Dos\r[00:03.5]\r[00:05,123]Tres";
var cues=Lyrics.Parse(raw);
var copy=cues.ToArray();
Check(cues.Select(v=>v.Time).SequenceEqual(new double?[]{1200,2321,4250,5123}),"Orden estable, varias marcas y fracciones de segundo");
Check(cues.Select(v=>v.Original).SequenceEqual(new[]{"Uno","Dos","Uno","Tres"}),"Las marcas jamás se mandan al modelo");
var calls=0;
Task<string> Reply(string role,string data,CancellationToken cancel){
    calls++;
    Check(role.Contains("ca-ES"),"Destino automático");
    using var payload=JsonDocument.Parse(data);
    var input=payload.RootElement.GetProperty("lines");
    Check(input.GetArrayLength()==3,"Un solo envío por verso repetido");
    return Task.FromResult("""{"lines":[{"index":2,"text":"(Tres)"},{"index":1,"text":"Dos"},{"index":0,"text":"Un"}]}""");
}
var notes=await Lyrics.Translate(cues,target,Reply,default);
Check(calls==1&&notes.SequenceEqual(new[]{"(Un)","","(Un)",""}),"Respetar índices aunque lleguen desordenados, sin duplicados");
Check(cues.SequenceEqual(copy),"Mantener texto original y tiempos");
var plain=Lyrics.Parse(" Uno \n\n[Puente]\nDos\nTres");
Check(plain.Length==5&&plain.All(v=>v.Time==null)&&plain[0].Original==" Uno ","Texto plano y huecos intactos");
notes=await Lyrics.Translate(plain,target,(_,_,_)=>Task.FromResult("""{"lines":[{"index":0,"text":"(Un)"},{"index":1,"text":"  "},{"index":2,"text":"tres"}]}"""),default);
Check(notes.SequenceEqual(new[]{"(Un)","","","","(tres)"}),"Sin paréntesis vacíos y sin traducir títulos de sección");
foreach(var response in new[]{
    """{"lines":[{"index":0,"text":"Uno"}]}""",
    """{"lines":[{"index":0,"text":"Uno"},{"index":1,"text":"Dos"},{"index":0,"text":"Tres"}]}""",
    """{"lines":[{"index":0,"text":"Uno"},{"index":1,"text":"Dos"},{"index":5,"text":"Tres"}]}""",
    """{"lines":[{"index":0,"text":"Uno"},{"index":1,"text":"Dos\nDues"},{"index":2,"text":"Tres"}]}""",
    """{"lines":[{"index":0,"text":"[00:11]Uno"},{"index":1,"text":"Dos"},{"index":2,"text":"Tres"}]}"""
}){
    try{
        await Lyrics.Translate(cues,target,(_,_,_)=>Task.FromResult(response),default);
        throw new Exception("Se aceptó una respuesta incorrecta");
    }catch(InvalidDataException){Check(cues.SequenceEqual(copy),"Una traducción fallida conserva originales y marcas");}
}
using var job=new CancellationTokenSource();
try{
    await Lyrics.Translate(cues,target,(_,_,_)=>{job.Cancel();return Task.FromResult("{}");},job.Token);
    throw new Exception("Se aplicó una respuesta cancelada");
}catch(OperationCanceledException){Check(cues.SequenceEqual(copy),"Cancelación antes de aplicar una respuesta tardía");}
int batches=0;
var many=Lyrics.Parse(string.Join("\n",Enumerable.Range(1,151).Select(i=>"Fila "+i)));
var annotations=await Lyrics.Translate(many,target,(_,input,_)=>{
    batches++;
    using var doc=JsonDocument.Parse(input);
    var lines=doc.RootElement.GetProperty("lines").EnumerateArray().Select(v=>v.GetProperty("index").GetInt32())
        .Reverse().Select(i=>new {index=i,text="Text "+(i+1)});
    return Task.FromResult(JsonSerializer.Serialize(new{lines}));
},default);
Check(batches==3&&Enumerable.Range(0,151).All(i=>annotations[i]=="(Text "+(i+1)+")"),"Alineación de tres lotes");
Console.WriteLine($"OK · {checks} comprobaciones de letras bilingües de Windows");

checks=0;
Check(DialScale.Clock(3601001)=="1:00:01"&&DialScale.Clock(999,true)=="0:01","Reloj, horas y redondeo del restante");
Check(DialScale.Clock(double.NaN)=="0:00"&&DialScale.Seek(1,2,1)==null,"Datos imposibles");
Check(DialScale.Seek(3,106,1200)==0&&DialScale.Seek(103,106,1200)==1200&&DialScale.Seek(53,106,1200)==600,"Correspondencia entre aguja y toque");
Check(DialScale.Seek(-6,132,540)==0&&DialScale.Seek(450,132,540)==540,"Límites del gesto");
Check(DialScale.Fraction(1500,1000)==1&&DialScale.Fraction(-10,3000)==0&&DialScale.Fraction(10,0)==0,"Sin duración ni valores fuera de escala");
foreach(double duration in new[]{.5,999,17000,175300,7142000,1333000000}){
    var ticks=DialScale.Ticks(180,duration).ToArray();
    Check(ticks[0]==(0,true)&&ticks[^1]==(180,true)&&ticks.Length<=37,"Marcas del dial");
    Check(ticks.Zip(ticks.Skip(1)).All(t=>t.First.x<t.Second.x),"Marcas sin duplicar");
}
var silence=new TrackEnergy(600);
silence.Add(new float[1200],2);
Check(silence.Finish().Length==0,"Silencio sin onda artificial");
var partial=new TrackEnergy(2000);
partial.Add(new float[]{1,1},2);
Check(partial.Finish().Length==0,"No representar una lectura incompleta");
var song=new TrackEnergy(512);
song.Add(new float[512],2);
song.Add(Enumerable.Range(0,512).Select(i=>i%2==0?1f:-1f).ToArray(),2);
var bars=DialScale.Columns(song.Finish(),32);
Check(bars.Take(16).All(b=>b==0)&&bars.Skip(16).All(b=>b==255)&&bars.Length==32,"Lectura estéreo real hasta el final, sin cancelar canales opuestos");
Check(DialScale.Columns(new byte[]{1,130,4,0,2},2).SequenceEqual(new byte[]{130,4}),"Retener picos al reducir columnas");
var channels=Enumerable.Range(0,12).Select(i=>new Preset("s"+i,"Canal "+i.ToString("D2"),"https://radio.example/"+i)).ToList();
var bank=new StationBank(channels.AsEnumerable().Reverse().Concat(channels).Append(new Preset("extra","Prueba","http://example.test/")));
Check(bank.Count==12&&bank.Channels.SequenceEqual(channels),"Dial por nombre, sin duplicados ni emisiones inseguras");
Check(bank.Neighbor("s0",-1)==null&&bank.Neighbor("s11",1)==null&&bank.Neighbor("s5",-1)==channels[4],"Extremos y emisora vecina");
Check(StationBank.Window(12,5,260)==(3,5)&&StationBank.Window(12,11,260)==(7,5),"Cinco memorias y recentrado");
Check(StationBank.Select(12,5,260,0)==3&&StationBank.Select(12,5,260,260)==7,"Seleccionar al soltar");
Check(StationBank.Select(0,-1,260,1)==null&&StationBank.Select(1,0,260,23)==null&&StationBank.Select(4,1,0,23)==null,"Dial sin selección");
static bool IsStation(string id)=>id.StartsWith("s",StringComparison.Ordinal);
var queue=new[]{"s0"}.ToList();
var single=new StationBank(channels.Take(1));
Check(single.Transport(queue,0,IsStation,"s0",1,1)==(-1,null),"Una emisora sola no tiene siguiente canal");
Check(bank.Transport(queue,0,IsStation,"s0",1,0)==(-1,channels[1]),"En radio las teclas recorren las memorias");
queue.Add("B");
Check(single.Transport(queue,0,IsStation,"s0",1,0)==(1,null),"Escuchar a continuación funciona con una sola emisora");
Check(bank.Transport(queue,0,IsStation,"s0",-1,0)==(-1,null),"Al principio de la cola mixta sin repetición");
Check(bank.Transport(queue,0,IsStation,"s0",-1,1)==(1,null),"Repetir cola mixta permite volver a la última pista");
queue.Insert(0,"A");
Check(bank.Transport(queue,1,IsStation,"s0",-1,2)==(0,null)&&bank.Transport(queue,1,IsStation,"s0",1,2)==(2,null),
    "Los controles respetan las dos pistas vecinas de una emisora con repetición de tema");
Check(StationBank.Tune(queue,1,IsStation,"s3")==1&&queue.SequenceEqual(new[]{"A","s3","B"}),
    "Sintonizar en la cola mixta solo sustituye la emisora activa");
queue.RemoveAt(2);
Check(bank.Transport(queue,1,IsStation,"s3",1,0)==(-1,null),"El último directo de la cola no salta al canal contiguo");
queue.RemoveAt(0);
Check(bank.Transport(queue,0,IsStation,"s3",-1,0)==(-1,channels[2]),"Al quitar la música se vuelve al dial");
Check(StationBank.Tune(queue,0,IsStation,"s2")==0&&queue.SequenceEqual(new[]{"s2"}),"La sintonización independiente conserva una emisora");
Console.WriteLine($"OK · {checks} comprobaciones del dial, energía real y radio");

checks=0;
string[] shuffled={"D","B","A","C"};
Check(shuffled[SleeveOrder.Neighbor(4,1,-1,0)]=="D"&&shuffled[SleeveOrder.Neighbor(4,1,1,0)]=="A","Las fundas siguen la cola barajada");
Check(SleeveOrder.Neighbor(4,0,-1,0)==-1&&SleeveOrder.Neighbor(4,3,1,0)==-1,"Sin funda al terminar sin repetición");
Check(SleeveOrder.Neighbor(4,0,-1,1)==3&&SleeveOrder.Neighbor(4,3,1,1)==0,"Repetir cola enlaza los dos extremos");
Check(SleeveOrder.Neighbor(4,2,1,2)==3&&SleeveOrder.Neighbor(4,3,1,2)==-1,"Repetir tema respeta los saltos manuales");
Check(SleeveOrder.Neighbor(0,0,1,1)==-1&&SleeveOrder.Neighbor(1,0,-1,1)==-1&&SleeveOrder.Neighbor(1,0,1,1)==-1,"Sin fundas con un solo tema");
string[] repeated={"A","C","A","D"};
Check(repeated[SleeveOrder.Neighbor(4,2,-1,1)]=="C"&&repeated[SleeveOrder.Neighbor(4,2,1,1)]=="D","Dos posiciones del mismo tema conservan vecinos diferentes");
(repeated[1],repeated[3])=(repeated[3],repeated[1]);
Check(repeated[SleeveOrder.Neighbor(4,2,-1,1)]=="D"&&repeated[SleeveOrder.Neighbor(4,2,1,1)]=="C","Reordenación sin cambiar la posición actual");
Console.WriteLine($"OK · {checks} comprobaciones de las portadas vecinas");

checks=0;
foreach(var (width,height) in new[]{(310,220),(310,465),(380,358),(420,213),(420,480)}){
    var deck=Turntable.Fit(width,height);
    double r=deck.Radius;
    Check(deck.X<r&&deck.X+r<width&&deck.Y>=r&&deck.Y+r<=height,"Solo se recorta el lado izquierdo del vinilo");
    Check(deck.X>r*Turntable.Label&&deck.X<=.34*width,"La etiqueta queda entera y descentrada");
    Check(deck.PivotX+.20*r<width&&deck.PivotY-.20*r>0,"El pivote y el contrapeso caben en el reproductor");
    Check(deck.Angle(-10,100)==deck.Angle(0,100)&&deck.Angle(10,0)==deck.Angle(0,100)
          &&deck.Angle(120,100)==deck.Angle(100,100),"Duración desconocida y extremos de búsqueda");
    double previous=double.NegativeInfinity;
    for(int ms=0;ms<=100;ms+=10){
        double angle=deck.Angle(ms,100)*Math.PI/180;
        double x=deck.PivotX+Math.Cos(angle)*deck.ArmLength;
        double y=deck.PivotY+Math.Sin(angle)*deck.ArmLength;
        double distance=Math.Sqrt((x-deck.X)*(x-deck.X)+(y-deck.Y)*(y-deck.Y))/r;
        double groove=Turntable.FirstGroove-(Turntable.FirstGroove-Turntable.LastGroove)*ms/100;
        Check(angle>previous&&Math.Abs(distance-groove)<1e-8&&distance>Turntable.Label+.05
              &&x>.05*r&&x<width-.05*r&&y>.05*r&&y<height-.05*r,"La aguja recorre los surcos sin salirse ni tapar la etiqueta");
        previous=angle;
    }
}
Console.WriteLine($"OK · {checks} comprobaciones del plato de Surco");
checks=0;
foreach(var (width,height) in new[]{(272,155),(272,272),(310,480),(382,290),(382,550)}){
    var layout=SleeveLayout.Fit(width,height,true);
    double angle=SleeveLayout.Tilt*Math.PI/180;
    double edge=layout.Back*(Math.Cos(angle)+Math.Sin(angle))/2;
    Check(edge*2<=height&&edge+layout.Offset<=width/2d,"Las carátulas inclinadas caben en la columna");
    Check(layout.Back/2+layout.Offset>layout.Side/2+8,"Las dos fundas sobresalen detrás de la central");
    Check(SleeveLayout.Fit(width,height,false).Side==Math.Min(width,height),"Sin vecinos, la portada aprovecha el ancho");
}
Check(AlbumPalette.FromPixels(new byte[8],2,1)==null,"No hay color prestado de píxeles transparentes");
Check(AlbumPalette.FromPixels(new byte[7],2,1)==null,"Una miniatura incompleta se descarta");
var hue=AlbumPalette.FromPixels(new byte[]{0,0,255,255,255,0,0,255},2,1);
Check(hue is AlbumPalette sample&&sample.Left.R>sample.Left.B&&sample.Right.B>sample.Right.R,
      "El rojo de la izquierda y el azul de la derecha iluminan el lado correcto");
var gray=AlbumPalette.FromPixels(new byte[]{181,181,181,255,34,8,90,0},2,1);
Check(gray is AlbumPalette neutral&&neutral.Left.R==neutral.Left.G&&neutral.Right.G==neutral.Right.B,
      "Las fotos en blanco y negro no generan matices falsos");
var trim=AlbumPalette.FromPixels(new byte[]{0,0,0,255,10,224,10,255,255,255,255,255},3,1);
Check(trim is AlbumPalette tint&&tint.Left.G>tint.Left.R&&tint.Right.G>tint.Right.B,
      "Los bordes blancos y negros no enmascaran el color de la fotografía");
Console.WriteLine($"OK · {checks} comprobaciones de luz ambiental y geometría");
await AccountTests.Run();
