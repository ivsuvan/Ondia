// SPDX-License-Identifier: GPL-3.0-only
using System;
using System.IO;
using System.Linq;
using System.Threading;
using System.Threading.Tasks;
using System.Windows.Media;

namespace Ondia;

public partial class MainWindow {
    readonly ProviderLogin chatLogin=new(net,Catalog.Home,false,Catalog.Protect,Catalog.Unprotect);
    readonly ProviderLogin googleLogin=new(net,Catalog.Home,true,Catalog.Protect,Catalog.Unprotect);
    CancellationTokenSource generation=new();
    CancellationTokenSource? connecting;
    Action? refreshUsage;
    readonly MediaPlayer example=new();
    string? exampleFile;
    DjProviders Providers=>new(net,db.Ai,db.Endpoint,chatLogin,googleLogin,Catalog.Unprotect);
    void SetupProviders(){
        db.Ai.Migrate(db.Endpoint,db.Writer,db.WriterSecret,db.VoiceProvider,db.Voice,db.VoiceSecret);
        db.WriterSecret=db.VoiceSecret="";
        if(db.VoiceProvider=="OpenAI"&&!DjSettings.VoiceList["OpenAI"].Contains(db.Voice))
            db.Voice=db.Ai.Voices["OpenAI"]="coral";
        example.MediaEnded+=(_,_)=>StopExample();
        example.MediaFailed+=(_,_)=>{StopExample();Note("Windows no pudo reproducir la prueba de voz.");};
    }
    void StopExample(){
        example.Close();
        if(exampleFile!=null)DeleteVoice(exampleFile);
        exampleFile=null;
    }
    void CancelAccountView(){
        connecting?.Cancel();connecting=null;
        refreshUsage=null;
        StopExample();
    }
    void CancelAccounts(){
        CancelAccountView();
        generation.Cancel();generation.Dispose();
    }
    void RefreshDj(bool prepare=true){
        generation.Cancel();generation.Dispose();generation=new();
        StopExample();
        turns=0;decisionMade=false;
        if(!db.Dj)StopVoice();
        Save();Replan(prepare);
    }
    static string VoiceExtension(string id)=>id is "Windows" or "OpenAI" or "Gemini"?".wav":".mp3";
    async Task<string> Write(string role,string data,CancellationToken cancel){
        using var cts=CancellationTokenSource.CreateLinkedTokenSource(cancel,generation.Token);
        try{return await Providers.Write(role,data,cts.Token);}
        finally{refreshUsage?.Invoke();}
    }
    async Task CloudVoice(string text,string path,CancellationToken cancel){
        using var cts=CancellationTokenSource.CreateLinkedTokenSource(cancel,generation.Token);
        try{
            byte[] audio=await Providers.Speak(db.VoiceProvider,db.Voice,text,cts.Token);
            await File.WriteAllBytesAsync(path,audio,cts.Token);
        }finally{refreshUsage?.Invoke();}
    }
}
