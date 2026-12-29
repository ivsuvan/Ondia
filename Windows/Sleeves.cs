// SPDX-License-Identifier: GPL-3.0-only
using System;
using System.Threading;
using System.Threading.Tasks;
using System.Windows;
using System.Windows.Automation;
using System.Windows.Controls;
using System.Windows.Media;

namespace Ondia;

public partial class MainWindow {
    CancellationTokenSource? covers;
    (Song? before,Song? after,string? beforeFile,string? afterFile) requested;
    int SleeveIndex(int offset)=>SleeveOrder.Neighbor(queue.Count,index,offset,db.Repeat);
    Song? SleeveTrack(int offset){
        int i=SleeveIndex(offset);
        if(i<0||current==null||current!=queue[index]||db.Skin!="Original"||current.Source=="radio")return null;
        return queue[i];
    }
    void StopSleeves(){
        covers?.Cancel();covers?.Dispose();covers=null;
    }
    void UpdateSleeves(){
        var left=SleeveTrack(-1);var right=SleeveTrack(1);
        var pair=(left,right,left?.Picture,right?.Picture);
        if(requested==pair){SizeArt();return;}
        requested=pair;StopSleeves();
        LeftCover.Source=RightCover.Source=null;
        LeftSleeve.Visibility=RightSleeve.Visibility=Visibility.Collapsed;
        LeftSleeve.Tag=RightSleeve.Tag=null;
        SizeArt();
        if(left==null&&right==null)return;
        covers=new CancellationTokenSource();
        _=ShowSleeve(-1,left,LeftSleeve,LeftCover,covers.Token);
        _=ShowSleeve(1,right,RightSleeve,RightCover,covers.Token);
    }
    async Task ShowSleeve(int offset,Song? song,Button button,Image cover,CancellationToken cancel){
        if(song==null||string.IsNullOrEmpty(song.Picture))return;
        // Image solo lee la miniatura en disco y devuelve un BitmapImage congelado.
        // Nunca se pide una portada de red ni se bloquea el hilo de reproducción.
        var bitmap=await Task.Run(()=>cancel.IsCancellationRequested?null:song.Image(340));
        if(bitmap==null||cancel.IsCancellationRequested||closing||song!=SleeveTrack(offset))return;
        cover.Source=bitmap;button.Tag=song;
        button.ToolTip=(offset<0?"Anterior · ":"Siguiente · ")+song.Title;
        AutomationProperties.SetName(button,(string)button.ToolTip);
        button.Visibility=Visibility.Visible;SizeArt();
    }
    void JumpSleeve(object sender,RoutedEventArgs e){
        int offset=sender==LeftSleeve?-1:1;
        int target=SleeveIndex(offset);
        if(target>=0&&((Button)sender).Tag is Song song&&song==SleeveTrack(offset))Begin(target);
    }
    void SizeArt(){
        bool stack=LeftSleeve.Visibility==Visibility.Visible||RightSleeve.Visibility==Visibility.Visible;
        double side=Math.Max(0,Math.Min(Stage.ActualWidth*(stack?.82:1),Stage.ActualHeight));
        ArtFrame.Height=ArtFrame.Width=side;
        ArtFrame.Clip=db.Skin=="Original"?new RectangleGeometry(new Rect(0,0,side,side),12,12):null;
        double back=side*.87,delta=side*.142;
        LeftSleeve.Height=RightSleeve.Height=LeftSleeve.Width=RightSleeve.Width=back;
        LeftCover.Height=RightCover.Height=LeftCover.Width=RightCover.Width=back;
        LeftCover.Clip=RightCover.Clip=new RectangleGeometry(new Rect(0,0,back,back),10,10);
        LeftSleeve.RenderTransform=new RotateTransform(-6,back/2,back/2);
        RightSleeve.RenderTransform=new RotateTransform(6,back/2,back/2);
        LeftSleeve.Margin=new Thickness(0,0,delta*2,0);
        RightSleeve.Margin=new Thickness(delta*2,0,0,0);
    }
}
