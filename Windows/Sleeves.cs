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
    (Song? before,Song? after,string? beforeFile,string? afterFile,string skin) requested;
    int SleeveIndex(int offset)=>SleeveOrder.Neighbor(queue.Count,index,offset,db.Repeat);
    Song? SleeveTrack(int offset){
        int i=SleeveIndex(offset);
        if(i<0||current==null||current!=queue[index]||current.Source=="radio")return null;
        if(db.Skin!="Original"&&!(db.Skin=="Prisma"&&offset==1&&db.Repeat!=2))return null;
        return queue[i];
    }
    void WarmSleeves(){
        if(!opened||!playing||closing||current==null||current.Source=="radio")return;
        var left=SleeveTrack(-1);var right=SleeveTrack(1);
        // Solo vecinos visibles, incluso si hay dos posiciones de la misma canción.
        if(left!=null&&left!=current)_=CoverFor(left,preparation.Token);
        if(right!=null&&right!=left&&right!=current)_=CoverFor(right,preparation.Token);
    }
    void StopSleeves(){
        covers?.Cancel();covers?.Dispose();covers=null;
    }
    void UpdateSleeves(){
        var left=SleeveTrack(-1);var right=SleeveTrack(1);
        // El salto manual no equivale al avance automático con repetición de pista.
        bool upcoming=right!=null&&db.Repeat!=2;
        UpNext.Visibility=Show(upcoming);
        NextCaption.Text=upcoming?right!.Title+(right.Artist.Length>0?" · "+right.Artist:""):"";
        UpNext.ToolTip="Abrir cola · "+NextCaption.Text;
        AutomationProperties.SetName(UpNext,"Abrir cola. Después, "+NextCaption.Text);
        var pair=(left,right,left?.Picture,right?.Picture,db.Skin);
        if(requested==pair){SizeArt();return;}
        requested=pair;StopSleeves();
        NextThumb.Source=LeftCover.Source=RightCover.Source=null;
        NextThumb.Visibility=Visibility.Collapsed;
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
        // La descarga, si hace falta, pertenece a la preparación de la cola.
        var bitmap=await Task.Run(()=>cancel.IsCancellationRequested?null:song.Image(340));
        if(bitmap==null||cancel.IsCancellationRequested||closing||song!=SleeveTrack(offset))return;
        if(offset>0){NextThumb.Source=bitmap;NextThumb.Visibility=Visibility.Visible;}
        if(db.Skin!="Original")return;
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
        var layout=SleeveLayout.Fit(Stage.ActualWidth,Stage.ActualHeight,stack);
        double side=layout.Side,back=layout.Back;
        ArtFrame.Height=ArtFrame.Width=side;
        if(db.Skin=="Prisma"){
            ArtFrame.Width=Stage.ActualWidth;
            ArtFrame.Height=Stage.ActualHeight;
        }
        var edge=db.Skin is "Original" or "Prisma"?14:0;
        ArtFrame.Clip=edge>0?new RectangleGeometry(new Rect(0,0,ArtFrame.Width,ArtFrame.Height),edge,edge):null;
        LeftSleeve.Height=RightSleeve.Height=LeftSleeve.Width=RightSleeve.Width=back;
        LeftCover.Height=RightCover.Height=LeftCover.Width=RightCover.Width=back;
        LeftCover.Clip=RightCover.Clip=new RectangleGeometry(new Rect(0,0,back,back),10,10);
        // Trasladar después del giro evita que un margen asimétrico cambie el ancho medido.
        Transform Side(double direction){
            var group=new TransformGroup();
            group.Children.Add(new RotateTransform(direction*SleeveLayout.Tilt,back/2,back/2));
            group.Children.Add(new TranslateTransform(direction*layout.Offset,0));
            group.Freeze();
            return group;
        }
        LeftSleeve.RenderTransform=Side(-1);
        RightSleeve.RenderTransform=Side(1);
    }
}
