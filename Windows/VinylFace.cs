// SPDX-License-Identifier: GPL-3.0-only
using System;
using System.Windows;
using System.Windows.Media;

namespace Ondia;

public sealed class VinylFace: FrameworkElement{
    public static readonly DependencyProperty CoverProperty=DependencyProperty.Register(
        nameof(Cover),typeof(ImageSource),typeof(VinylFace),
        new FrameworkPropertyMetadata(null,FrameworkPropertyMetadataOptions.AffectsRender));
    public ImageSource? Cover{get=>(ImageSource?)GetValue(CoverProperty);set=>SetValue(CoverProperty,value);}

    // WPF conserva el dibujo del plato. En cada actualización del reloj solo
    // cambia la transformación del brazo, sin redibujar los surcos ni la foto.
    readonly RotateTransform arm=new();
    Turntable deck;
    double position,duration;

    internal void Seek(double ms,double maximum){
        position=ms;duration=maximum;
        arm.Angle=deck.Angle(position,duration);
    }

    protected override void OnRender(DrawingContext dc){
        deck=Turntable.Fit(ActualWidth,ActualHeight);
        if(deck.Radius<1)return;
        var accent=(Brush)FindResource("Accent");
        var scale=new ScaleTransform(deck.Radius,deck.Radius);
        dc.PushTransform(new TranslateTransform(deck.X,deck.Y));
        dc.PushTransform(scale);
        Record(dc,accent);
        dc.Pop();dc.Pop();
        dc.PushTransform(new TranslateTransform(deck.PivotX,deck.PivotY));
        dc.PushTransform(scale);
        Tonearm(dc,accent);
        dc.Pop();dc.Pop();
    }

    static LinearGradientBrush Finish(double angle,params (double offset,byte value)[] stops){
        var brush=new LinearGradientBrush{StartPoint=new(.5-Math.Cos(angle)/2,.5-Math.Sin(angle)/2),
            EndPoint=new(.5+Math.Cos(angle)/2,.5+Math.Sin(angle)/2)};
        foreach(var (offset,value) in stops)brush.GradientStops.Add(new GradientStop(Color.FromRgb(value,value,value),offset));
        brush.Freeze();
        return brush;
    }
    static readonly Brush metal=Finish(Math.PI/2,(0,109),(.22,248),(.55,197),(1,83));
    static readonly Brush rim=Finish(.85,(0,201),(.35,57),(.6,21),(1,150));
    static readonly Brush lacquer=Finish(-.82,(0,8),(.16,17),(.29,40),(.37,20),(.56,7),(.75,35),(.89,15),(1,9));

    void Record(DrawingContext dc,Brush accent){
        var center=new Point();
        dc.DrawEllipse(rim,null,center,1,1);
        dc.DrawEllipse(Brushes.Black,null,center,.989,.989);
        dc.DrawEllipse(lacquer,null,center,.97,.97);
        var fine=new Pen(new SolidColorBrush(Color.FromArgb(43,235,226,210)),.65/deck.Radius);
        var band=new Pen(new SolidColorBrush(Color.FromArgb(72,235,226,210)),.95/deck.Radius);
        int rings=Math.Clamp((int)(deck.Radius/5),4,44);
        for(int i=0;i<=rings;i++){
            double r=Turntable.LastGroove+(Turntable.FirstGroove-Turntable.LastGroove)*i/rings;
            dc.DrawEllipse(null,i%7==0?band:fine,center,r,r);
        }
        const double label=Turntable.Label;
        Brush art=Cover==null?accent:new ImageBrush(Cover){Stretch=Stretch.UniformToFill};
        dc.DrawEllipse(art,new Pen(Brushes.Black,.009),center,label,label);
        dc.DrawEllipse(null,fine,center,label+.02,label+.02);
        dc.DrawEllipse(metal,new Pen(Brushes.Black,.01),center,.032,.032);
        dc.DrawEllipse(Brushes.Black,null,center,.013,.013);
    }

    void Tonearm(DrawingContext dc,Brush accent){
        double length=deck.ArmLength/deck.Radius;
        dc.DrawEllipse(rim,new Pen(Brushes.Black,.012),new Point(),.129,.129);
        dc.DrawEllipse(Brushes.Black,null,new Point(),.106,.106);
        arm.Angle=deck.Angle(position,duration);
        dc.PushTransform(arm);
        dc.DrawRoundedRectangle(metal,null,new Rect(-.185,-.058,.12,.116),.015,.015);
        dc.DrawRoundedRectangle(metal,new Pen(Brushes.Black,.005),new Rect(0,-.021,length-.12,.042),.012,.012);
        dc.DrawRoundedRectangle(rim,new Pen(Brushes.Black,.007),new Rect(length-.17,-.045,.188,.09),.016,.016);
        dc.DrawRectangle(accent,null,new Rect(length-.069,-.045,.022,.09));
        dc.DrawEllipse(accent,null,new Point(length,0),.014,.014);
        dc.Pop();
        dc.DrawEllipse(metal,null,new Point(),.081,.081);
        dc.DrawEllipse(rim,null,new Point(),.046,.046);
        dc.DrawEllipse(accent,null,new Point(),.021,.021);
    }
}
