// SPDX-License-Identifier: GPL-3.0-only
using System;
using System.Windows;
using System.Windows.Media;
using System.Windows.Media.Animation;
using System.Windows.Media.Imaging;

namespace Ondia;

public partial class MainWindow {
    (Song? track,string file,string skin,bool contrast) lit;
    static AlbumPalette? SampleLight(BitmapSource source){
        if(source.PixelWidth==0||source.PixelHeight==0)return null;
        var small=new TransformedBitmap(source,new ScaleTransform(32d/source.PixelWidth,32d/source.PixelHeight));
        var image=new FormatConvertedBitmap(small,PixelFormats.Bgra32,null,0);
        int width=image.PixelWidth,height=image.PixelHeight;
        byte[] raw=new byte[width*height*4];
        image.CopyPixels(raw,width*4,0);
        return AlbumPalette.FromPixels(raw,width,height);
    }
    static Brush Halo(AlbumPalette palette,double strength){
        // Se prepara una sola vez por portada. El dibujo se escala con el panel
        // y se desvanece antes de llegar al título y a los controles de audio.
        var group=new DrawingGroup();
        using(var dc=group.Open()){
            void Spot(AlbumTint tint,double x,double y){
                Color color=Color.FromRgb(tint.R,tint.G,tint.B);
                var wash=new RadialGradientBrush{Center=new Point(x,y),GradientOrigin=new Point(x,y),RadiusX=.83,RadiusY=.39};
                Color Stop(byte opacity)=>Color.FromArgb(opacity,color.R,color.G,color.B);
                wash.GradientStops.Add(new GradientStop(Stop(220),0));
                wash.GradientStops.Add(new GradientStop(Stop(136),.48));
                wash.GradientStops.Add(new GradientStop(Stop(0),1));
                dc.DrawRectangle(wash,null,new Rect(0,0,1,1));
            }
            Spot(palette.Left,.07,.29);
            Spot(palette.Right,.93,.35);
        }
        var brush=new DrawingBrush(group){Stretch=Stretch.Fill,Opacity=strength};
        brush.Freeze();
        return brush;
    }
    void UpdateLight(BitmapSource? art){
        var key=(current,current?.Picture??"",db.Skin,SystemParameters.HighContrast);
        if(art!=null&&lit==key&&LightLayer.Background!=null)return;
        lit=key;
        LightLayer.BeginAnimation(OpacityProperty,null);
        LightLayer.Background=null;
        if(art==null||current==null||current.Source=="radio"||SystemParameters.HighContrast)return;
        double amount=db.Skin switch {
            "Original"=>.69,"Prisma"=>.76,"Surco" or "Linde"=>.29,
            "Brisa" or "iPod Classic"=>.14,"Pulso" or "Cyberpunk"=>.25,_=>0
        };
        if(amount<=0)return;
        try{
            if(SampleLight(art) is not AlbumPalette palette)return;
            LightLayer.Background=Halo(palette,amount);
            if(SystemParameters.ClientAreaAnimation)
                LightLayer.BeginAnimation(OpacityProperty,new DoubleAnimation(0,1,TimeSpan.FromMilliseconds(280)){FillBehavior=FillBehavior.Stop});
        }catch(Exception e)when(e is InvalidOperationException or ArgumentException or NotSupportedException or System.Runtime.InteropServices.COMException){
            // Una miniatura no compatible deja el fondo de la propia edición.
        }
    }
}
