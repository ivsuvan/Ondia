// SPDX-License-Identifier: GPL-3.0-only
using System;
using System.Globalization;
using System.Windows;
using System.Windows.Controls;
using System.Windows.Input;
using System.Windows.Media;

namespace Ondia;

// Slider mantiene navegación con teclado y automatización de Windows. La aguja
// ofrece una preescucha visual, el motor cambia de posición solo al soltar.
public sealed class DialStrip : Slider {
    string skin="Original";
    byte[]? energy;
    int count,channel=-1;
    bool updating,drag;
    Point origin;
    public bool Dragging=>drag;
    public event Action<double>? Preview;
    public event Action<double>? Commit;
    public event Action? Cancel;
    public DialStrip(){
        IsDirectionReversed=false;Focusable=true;Cursor=Cursors.Hand;
        ValueChanged+=(_,_)=>{
            InvalidateVisual();
            if(!updating&&!drag&&IsEnabled)Commit?.Invoke(Value);
        };
        Unloaded+=(_,_)=>Abort();
    }
    public void SetLevels(byte[] samples){energy=samples;InvalidateVisual();}
    public void Track(string theme,double ms,double position,byte[]? samples){
        Abort();skin=theme;energy=samples;channel=-1;
        updating=true;
        Maximum=DialScale.Duration(ms);SmallChange=5000;LargeChange=10000;
        IsEnabled=Maximum>0;
        updating=false;
        MoveTo(position);InvalidateVisual();
    }
    public void Channels(string theme,int size,int selected){
        Abort();skin=theme;count=size;channel=selected;
        updating=true;
        Maximum=Math.Max(0,size-1);SmallChange=LargeChange=1;
        IsEnabled=size>=2&&selected>=0;
        updating=false;
        MoveTo(Math.Max(0,selected));InvalidateVisual();
    }
    public void MoveTo(double value){
        if(drag)return;
        updating=true;Value=Math.Clamp(DialScale.Duration(value),0,Maximum);updating=false;
    }
    void Pointer(Point p){
        double? next=channel<0?DialScale.Seek(p.X,ActualWidth,Maximum)
            :StationBank.Select(count,channel,ActualWidth,p.X);
        if(next.HasValue){Value=next.Value;Preview?.Invoke(Value);}
    }
    public void Abort(){
        if(!drag)return;
        drag=false;
        if(IsMouseCaptured)ReleaseMouseCapture();
        Cancel?.Invoke();
    }
    protected override void OnPreviewMouseLeftButtonDown(MouseButtonEventArgs e){
        e.Handled=true;
        if(!IsEnabled||!CaptureMouse())return;
        Focus();origin=e.GetPosition(this);drag=true;Pointer(origin);
    }
    protected override void OnMouseMove(MouseEventArgs e){
        if(!drag)return;
        Point p=e.GetPosition(this);
        if(Math.Abs(p.Y-origin.Y)>12&&Math.Abs(p.Y-origin.Y)>Math.Abs(p.X-origin.X))Abort();
        else Pointer(p);
        e.Handled=true;
    }
    protected override void OnPreviewMouseLeftButtonUp(MouseButtonEventArgs e){
        if(!drag)return;
        e.Handled=true;Pointer(e.GetPosition(this));drag=false;
        ReleaseMouseCapture();Commit?.Invoke(Value);
    }
    protected override void OnLostMouseCapture(MouseEventArgs e){Abort();base.OnLostMouseCapture(e);}
    protected override void OnPreviewKeyDown(KeyEventArgs e){
        if(drag){if(e.Key==Key.Escape)Abort();e.Handled=true;return;}
        base.OnPreviewKeyDown(e);
    }
    protected override void OnRender(DrawingContext dc){
        double w=ActualWidth,h=ActualHeight;
        if(w<8||h<8)return;
        dc.DrawRectangle(Brushes.Transparent,null,new Rect(0,0,w,h));
        var accent=(Brush)FindResource("Accent");
        var ink=(Brush)FindResource("Ink");
        if(channel>=0){Radio(dc,w,h,accent,ink);return;}
        w-=2*DialScale.Inset;
        dc.PushTransform(new TranslateTransform(DialScale.Inset,0));
        bool classic=skin=="Winamp";
        if(classic)ink=accent;
        double x=w*DialScale.Fraction(Value,Maximum);
        bool smooth=skin is "Original" or "Prisma" or "Brisa" or "Linde";
        if(Maximum>0&&!smooth){
            dc.PushOpacity(.52);
            foreach(var tick in DialScale.Ticks(w,Maximum)){
                double len=tick.major?7:3;
                dc.DrawRectangle(ink,null,new Rect(tick.x,h-len,tick.major?1.5:1,len));
            }
            dc.Pop();
        }
        var levels=DialScale.Columns(energy,(int)(w/(skin switch {"Original" or "8 bits"=>5.4,"Surco" or "Brisa"=>3,"Linde"=>3.5,_=>4})));
        if(smooth&&levels.Length==0){
            dc.PushOpacity(.29);
            dc.DrawRoundedRectangle(ink,null,new Rect(0,h/2-2,w,4),2,2);dc.Pop();
            if(Maximum>0){
                dc.DrawRoundedRectangle(accent,null,new Rect(0,h/2-2,x,4),2,2);
                double radius=drag?7:5;
                dc.DrawEllipse(accent,null,new Point(Math.Clamp(x,radius,Math.Max(radius,w-radius)),h/2),radius,radius);
            }
            dc.Pop();return;
        }
        if(levels.Length==0){
            dc.PushOpacity(.33);
            dc.DrawRectangle(ink,null,new Rect(0,h*.50,w,2));dc.Pop();
            dc.DrawRectangle(accent,null,new Rect(0,h*.50,x,2));
        }else{
            double step=w/levels.Length,amplitude=Math.Max(4,h-(smooth?8:15)),mid=smooth?h/2:3+amplitude/2;
            for(int i=0;i<levels.Length;i++){
                double cx=(i+.5)*step,loud=levels[i]/255d;
                double height=Math.Max(2,amplitude*loud),width=Math.Max(1,step-1.6);
                double top=mid-height/2;
                var pen=skin=="iPod Classic"?ink:accent;
                bool future=cx>x;
                if(future){pen=ink;dc.PushOpacity(.33);}
                switch(skin){
                    case "Original" or "Prisma":
                        dc.DrawRoundedRectangle(pen,null,new Rect(cx-width/2,top,width,height),width/2,width/2);
                        break;
                    case "Pulso" or "Cinta":
                        dc.DrawRectangle(pen,null,new Rect(cx-width/2,3+amplitude-height,width,height));
                        break;
                    case "Surco":
                        dc.DrawRoundedRectangle(pen,null,new Rect(cx-.9,top,1.8,height),.9,.9);break;
                    case "Cyberpunk":
                        dc.DrawRectangle(pen,null,new Rect(cx-width/2,mid-height*.7,width,.7*height));
                        dc.DrawRectangle(ink,null,new Rect(cx-width/2,mid+1,width,.27*height));break;
                    case "Brisa":
                        double previous=i>0?levels[i-1]/255d:loud;
                        double next=i+1<levels.Length?levels[i+1]/255d:loud;
                        double rise=Math.Max(2,amplitude*(previous+loud*2+next)/4);
                        dc.DrawRoundedRectangle(pen,null,new Rect(cx-width/2,mid-rise/2,width,rise),1.2,1.2);
                        break;
                    case "8 bits" or "Winamp":
                        double row=classic?3:5;
                        int blocks=Math.Max(1,(int)(height/row));
                        for(int j=0;j<blocks;j++){
                            var color=classic&&!future&&j==blocks-1?Brushes.Orange:pen;
                            dc.DrawRectangle(color,null,new Rect(cx-width/2,3+amplitude-(j+1)*row,width,row-1));
                        }
                        break;
                    case "Linde":
                        var path=new StreamGeometry();
                        using(var g=path.Open()){
                            g.BeginFigure(new Point(cx,top),true,true);
                            g.LineTo(new Point(cx+1.3,mid),false,false);
                            g.LineTo(new Point(cx,top+height),false,false);
                            g.LineTo(new Point(cx-1.3,mid),false,false);
                        }
                        dc.DrawGeometry(pen,null,path);break;
                    default:
                        dc.DrawRectangle(pen,null,new Rect(cx-width/2,top,width,height));break;
                }
                if(future)dc.Pop();
            }
        }
        if(Maximum>0&&smooth){
            double mark=drag?4:2.4;
            dc.DrawRoundedRectangle(accent,null,new Rect(x-mark/2,1,mark,h-2),mark/2,mark/2);
        }else if(Maximum>0){
            var needle=classic?Brushes.Orange:accent;
            double width=drag?3.5:2;
            dc.DrawRectangle((Brush)FindResource("Chrome"),null,new Rect(x-width/2-1,2,width+2,h-2));
            dc.DrawRectangle(needle,null,new Rect(x-width/2,2,width,h-2));
            var tip=new StreamGeometry();
            using(var g=tip.Open()){
                g.BeginFigure(new Point(x-3,0),true,true);
                g.LineTo(new Point(x+3,0),false,false);
                g.LineTo(new Point(x,6),false,false);
            }
            dc.DrawGeometry(needle,null,tip);
        }
        dc.Pop();
    }
    void Radio(DrawingContext dc,double w,double h,Brush accent,Brush ink){
        var (start,size)=StationBank.Window(count,channel,w);
        double cell=w/Math.Max(1,size);
        for(int i=0;i<size;i++){
            int n=i+start;
            bool selected=n==(int)Value;
            double center=(i+.5)*cell;
            for(int j=-4;j<=4;j++){
                double length=j==0?(selected?37:28):Math.Abs(j)==2?14:9;
                double width=j==0?(selected?3:2):1;
                if(j!=0)dc.PushOpacity(.42);
                dc.DrawRectangle(j==0&&selected?accent:ink,null,new Rect(center+j*cell/9-width/2,h-24-length,width,length));
                if(j!=0)dc.Pop();
            }
            if(selected)dc.DrawEllipse(accent,null,new Point(center,h-62),3,3);
            var label=new FormattedText((n+1).ToString("00"),CultureInfo.CurrentCulture,FlowDirection.LeftToRight,
                new Typeface(new FontFamily("Consolas"),FontStyles.Normal,selected?FontWeights.Bold:FontWeights.Normal,FontStretches.Normal),
                16,selected?accent:ink,VisualTreeHelper.GetDpi(this).PixelsPerDip);
            dc.DrawText(label,new Point(center-label.Width/2,h-21));
        }
    }
}

// Perforaciones decorativas de altavoz, independientes de la señal de internet.
public sealed class StationGrille : FrameworkElement {
    public string Skin {get;set;}="Original";
    protected override void OnRender(DrawingContext dc){
        double w=ActualWidth,h=ActualHeight,step=Math.Max(4,h/15);
        int nx=(int)(w/step),ny=(int)(h/step);
        var ink=(Brush)FindResource("Ink");var accent=(Brush)FindResource("Accent");
        for(int row=0;row<ny;row++)for(int col=0;col<nx;col++){
            double x=col-(nx-1)/2d,y=row-(ny-1)/2d;
            double radius=Math.Sqrt(x*x+y*y)/Math.Max(1,(ny-1)/2d);
            double dx=2*x/nx,dy=2*y/ny;
            double a=step*.44,b=a;
            bool mark;
            switch(Skin){
                case "Surco":if(radius>1.02)continue;mark=radius<.39;if((int)(radius*7)%2==0)a=b=step*.28;break;
                case "Cyberpunk":mark=(col+row/2)%9<3;a=step*.73;break;
                case "Brisa":mark=dy>.33*Math.Sin(dx*4);if(!mark)a=b=step*.28;break;
                case "8 bits":mark=(col/3+row/3)%2==0;a=b=step*.8;break;
                case "Linde":if(Math.Abs(dx)>1-Math.Pow(Math.Max(0,-dy),2))continue;mark=Math.Abs(dx)+Math.Abs(dy)<.50;b=step*.66;break;
                case "Winamp":mark=row%4==0;a=step*.87;b=step*.29;break;
                case "iPod Classic":if(radius>1.02||radius<.32)continue;mark=radius>.86;break;
                default:mark=Math.Abs(radius-.70)<.075;a=b=step*(.60-Math.Min(1,radius)*.33);break;
            }
            var pt=new Point(w/2+x*step,h/2+y*step);
            if(!mark)dc.PushOpacity(.60);
            if(Skin is "Winamp" or "8 bits" or "Cyberpunk")dc.DrawRectangle(mark?accent:ink,null,new Rect(pt.X-a/2,pt.Y-b/2,a,b));
            else dc.DrawEllipse(mark?accent:ink,null,pt,a/2,b/2);
            if(!mark)dc.Pop();
        }
    }
}
