using System;
using System.Windows;
using System.Windows.Controls;
using System.Windows.Media;
using System.Windows.Media.Imaging;
using System.Windows.Shapes;
using System.Windows.Media.Animation;

namespace Ondia;

public partial class MainWindow {
    static Color Tone(string hex)=>(Color)ColorConverter.ConvertFromString(hex);
    static SolidColorBrush Paint(string hex)=>new(Tone(hex));
    static Brush Fade(string a,string b,double angle)=>new LinearGradientBrush(Tone(a),Tone(b),angle);
    static Brush Cell(Brush paper,Brush pen,string strokes,double edge,double weight=1){
        var pattern=new DrawingGroup();
        pattern.Children.Add(new GeometryDrawing(paper,null,new RectangleGeometry(new Rect(0,0,edge,edge))));
        pattern.Children.Add(new GeometryDrawing(null,new Pen(pen,weight),Geometry.Parse(strokes)));
        var brush=new DrawingBrush(pattern){ViewportUnits=BrushMappingMode.Absolute,Viewport=new Rect(0,0,edge,edge),TileMode=TileMode.Tile};
        brush.Freeze();return brush;
    }
    void Shape(string d,string fill,string stroke="",double weight=1){
        var item=new Path{Data=Geometry.Parse(d),StrokeThickness=weight};
        if(fill!="")item.Fill=Paint(fill);
        if(stroke!="")item.Stroke=Paint(stroke);
        Decoration.Children.Add(item);
    }
    static BitmapSource Pixels(BitmapSource original){
        // El remuestreo se hace una vez por portada, nunca en el temporizador.
        var small=new TransformedBitmap(original,new ScaleTransform(48d/original.PixelWidth,48d/original.PixelHeight));
        var image=new FormatConvertedBitmap(small,PixelFormats.Bgra32,null,0);
        int width=image.PixelWidth,height=image.PixelHeight;
        byte[] rgb=new byte[width*height*4];image.CopyPixels(rgb,width*4,0);
        for(int p=0;p<rgb.Length;p+=4){
            rgb[p]=(byte)(rgb[p]&0xC0);rgb[p+1]=(byte)(rgb[p+1]&0xE0);rgb[p+2]=(byte)(rgb[p+2]&0xE0);
        }
        var result=BitmapSource.Create(width,height,96,96,PixelFormats.Bgra32,null,rgb,width*4);result.Freeze();return result;
    }
    void Decorate(){
        string id=db.Skin;
        bool digital=id is "Cyberpunk" or "8 bits" or "Winamp";
        Application.Current.Resources["ControlRadius"]=new CornerRadius(digital?0:id=="Linde"?4:8);
        Decoration.Children.Clear();
        var panel=BrushOf("Chrome");var accent=BrushOf("Accent");
        Sidebar.Background=Studio.Background=panel;
        Sidebar.BorderThickness=Studio.BorderThickness=new Thickness(0);
        Sidebar.BorderBrush=Studio.BorderBrush=accent;
        HeadingBand.Background=null;Heading.Margin=new Thickness(0);Heading.FontSize=28;
        Artwork.Opacity=1;Artwork.Margin=new Thickness(0);Artwork.OpacityMask=null;
        RenderOptions.SetBitmapScalingMode(Artwork,BitmapScalingMode.HighQuality);
        PlayingTitle.FontFamily=Heading.FontFamily=FontFamily;
        Transport.Background=null;
        foreach(var b in links.Values){b.BorderThickness=new Thickness(0);b.FontSize=digital?13:14;}
        var move=new TranslateTransform();
        ArtFrame.RenderTransform=move;
        void Slide(bool horizontal,double from,int ms){
            if(SystemParameters.ClientAreaAnimation)move.BeginAnimation(horizontal?TranslateTransform.XProperty:TranslateTransform.YProperty,
                new DoubleAnimation(from,0,TimeSpan.FromMilliseconds(ms)){DecelerationRatio=.8});
        }
        switch(id){
            case "Cyberpunk":
                Studio.Background=Cell(panel,Paint("#163E5135"),"M0 0H10 M0 4H10 M0 8H10",10);
                Sidebar.BorderThickness=new Thickness(0,0,2,0);
                Heading.FontSize=25;Heading.Margin=new Thickness(12,5,0,5);
                HeadingBand.Background=Fade("#233124","#00131B17",0);
                Shape("M0 0H300V300H0Z","#1B11DB91");
                Shape("M0 0H300V27L272 0H42L0 42Z M300 268V300H268Z M0 292H62L70 300H0Z","#080A0A");
                Shape("M0 4H28L0 32Z M225 297H262L297 262V299H225Z","#C4FF47");
                Shape("M11 70V42L42 11H110 M267 288L289 266V224","","#C4FF47",2);
                Shape("M9 233V277H59 M221 12H258L288 42","","#FB52A7",3);
                for(int i=0;i<31;i++)Decoration.Children.Add(new Line{X1=0,Y1=8+i*10,X2=300,Y2=8+i*10,Stroke=Paint("#24152023"),StrokeThickness=2});
                Slide(true,22,140);break;
            case "Brisa":
                Sidebar.Background=Fade("#D6EDF4","#F8F3DE",80);
                Studio.Background=Fade("#D9F0F6","#F5EBD3",95);
                Heading.FontSize=30;Heading.FontWeight=FontWeights.Light;
                Artwork.OpacityMask=Fade("#FFFFFFFF","#B0FFFFFF",90);
                Shape("M-12 248 Q54 218 115 251 T240 251 T360 248 V310H-12Z","#BDE9F8F9");
                Shape("M-8 255 Q74 288 160 254 T326 256V304H-8Z","#BF6BC3CC");
                Shape("M-4 285 Q68 260 153 276 T310 271 V304H-4Z","#C6258395");
                Shape("M12 36Q30 25 48 36 M42 43Q57 33 72 43 M222 52Q230 42 239 52 Q248 42 256 49","","#E8FFFFFF",2);
                Slide(false,18,440);break;
            case "8 bits":
                if(Artwork.Source is BitmapSource cover)Artwork.Source=Pixels(cover);
                RenderOptions.SetBitmapScalingMode(Artwork,BitmapScalingMode.NearestNeighbor);
                Sidebar.Background=Cell(panel,Paint("#35455F86"),"M3 4H5",10,2);
                Studio.Background=Fade("#141731","#303357",90);Studio.BorderThickness=new Thickness(3,0,0,0);
                HeadingBand.Background=BrushOf("Surface");Heading.Margin=new Thickness(8,3,0,3);
                for(int i=0;i<4;i++){
                    var corner=new Path{Data=Geometry.Parse("M0 0H48V8H8V48H0Z M8 8H16V16H8Z"),Fill=accent,
                        RenderTransform=new RotateTransform(i*90,150,150)};
                    Decoration.Children.Add(corner);
                }
                Shape("M8 16H16V40H8Z M16 8H40V16H16Z M260 284H284V292H260Z M284 260H292V284H284Z","#F15877");
                Slide(false,-14,100);break;
            case "Linde":
                Sidebar.Background=Fade("#111E19","#24382A",45);
                Studio.Background=Fade("#243627","#141E19",90);Studio.BorderThickness=new Thickness(1,0,0,0);
                Heading.FontSize=27;HeadingBand.Background=Fade("#1BEBCB88","#00212C23",0);Heading.Margin=new Thickness(10,4,0,4);
                Shape("M0 0H300V138Q262 56 150 7Q38 56 0 138Z","#141E19");
                Shape("M7 292V142Q36 65 150 14Q264 65 293 142V292Z","","#EBCB88",2);
                Shape("M12 287V143Q43 69 150 21Q257 69 288 143V287Z","","#B2EBCB88",1);
                Shape("M22 84Q14 53 24 20 M24 50Q39 23 78 19 M282 83Q288 44 271 18 M279 51Q253 20 224 18","","#CCB679",1.3);
                Shape("M21 57Q2 49 9 29Q23 36 21 57 M37 35Q42 11 57 13Q58 22 37 35 M269 33Q256 14 245 14Q247 24 269 33 M282 58Q294 31 293 34Q299 50 282 58 M150 264L162 282L150 300L138 282Z","#EBCB88");
                Slide(false,8,320);break;
            case "iPod Classic":
                Sidebar.Background=Fade("#FEFEFE","#B8BFC9",95);Studio.Background=Fade("#F7F9FA","#BBC2CB",24);
                HeadingBand.Background=Fade("#FFFFFF","#C7D0DA",90);Heading.Margin=new Thickness(9,3,0,3);Heading.FontSize=24;
                Shape("M1 1H299V299H1Z","","#18191C",5);
                Shape("M4 291H296V296H4Z","#197CEE");
                Slide(true,16,220);break;
            case "Winamp":
                HeadingBand.Background=Cell(panel,Paint("#776953"),"M0 2H4",4);
                Heading.Margin=new Thickness(10,3,0,3);Heading.FontSize=23;
                Studio.Background=Fade("#363752","#191927",90);
                Shape("M3 3H297V297H3Z","","#B2B4C7",5);
                Shape("M7 7H293V293H7Z","","#050609",4);
                break;
            case "Surco":
                Studio.Background=Cell(panel,Paint("#1CFFA765"),"M0 0V12 M4 0V12",12);
                break;
            default:Slide(true,10,230);break;
        }
        if(id!="Brisa")Heading.FontWeight=FontWeights.Bold;
    }
}
