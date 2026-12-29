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
