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
    TextBlock? counter;
    TextBlock ArtLabel(string text,double x,double y,double width,double size,string font,string color,bool right=false){
        var label=new TextBlock{Text=text,Width=width,TextTrimming=TextTrimming.CharacterEllipsis,
            FontSize=size,FontFamily=new FontFamily(font),FontWeight=FontWeights.Bold,
            Foreground=Paint(color),TextAlignment=right?TextAlignment.Right:TextAlignment.Left};
        Canvas.SetTop(label,y);Canvas.SetLeft(label,x);Decoration.Children.Add(label);return label;
    }
    void CoverInset(double x,double y,double width,double height){
        Brush brush=Artwork.Source is ImageSource art?new ImageBrush(art){Stretch=Stretch.UniformToFill}:Paint("#181B17");
        var image=new Rectangle{Width=width,Height=height,Fill=brush};
        Canvas.SetLeft(image,x);Canvas.SetTop(image,y);Decoration.Children.Add(image);
        if(Artwork.Source==null){
            var logo=new Path{Data=Geometry.Parse("M4 20V39 M19 9V50 M34 0V59 M49 14V45 M64 20V39"),
                Width=width*.56,Height=height*.56,Stretch=Stretch.Uniform,Stroke=Paint("#FF8157"),
                StrokeStartLineCap=PenLineCap.Round,StrokeEndLineCap=PenLineCap.Round,StrokeThickness=width*.055};
            Canvas.SetLeft(logo,x+width*.22);Canvas.SetTop(logo,y+height*.22);Decoration.Children.Add(logo);
        }
        Artwork.Opacity=0;
    }
    void Poster(){
        Shape("M0 0H300V300H0Z","#FF8157");
        Shape("M12 38H207V250H12Z","#14160F");
        CoverInset(12,38,195,212);
        ArtLabel("ONDIA / FM",12,9,92,14,"Consolas","#10120D");
        ArtLabel((current?.Genre is {Length:>0} genre?genre:"RADIO").ToUpperInvariant(),126,9,163,14,"Consolas","#10120D",true);
        Shape("M97 18H123","","#10120D",2);
        int n=current==null?0:index+1;
        counter=ArtLabel(n.ToString("00"),210,28,80,n>999?26:n>99?40:56,"Impact","#10120D",true);
        ArtLabel("PISTA",212,97,77,13,"Consolas","#10120D",true);
        for(int i=0;i<5;i++){
            int y=134+i*19;
            Shape($"M219 {y}l70 22v12l-70 -22Z","#10120D");
        }
        ArtLabel((current?.Album is {Length:>0} album?album:"ONDIA").ToUpperInvariant(),12,265,277,15,"Consolas","#10120D");
    }
    void Cassette(){
        Shape("M0 0H300V300H0Z","#191E20");
        Shape("M9 49H291V251H9Z","#26292C","#0A0C0D",4);
        Shape("M18 60H282V210H18Z","#F3E9CB");
        Shape("M18 109H282V121H18Z","#E19B41");
        Shape("M18 121H282V134H18Z","#D66436");
        Shape("M18 134H282V148H18Z","#9E3833");
        Shape("M18 148H282V210H18Z","#19393C");
        CoverInset(25,67,35,35);
        ArtLabel(current?.Album is {Length:>0} album?album:current?.Title??"Ondia",67,65,167,15,"Georgia","#1A1D20");
        ArtLabel("ONDIA  /  STEREO",67,87,165,10,"Consolas","#1A1D20");
        ArtLabel("A",241,65,27,25,"Consolas","#1A1D20");
        Shape("M88 110 H212 A28 28 0 0 1 212 166 H88 A28 28 0 0 1 88 110Z","#17191B","#0B0B0B",3);
        Shape("M122 124H178V152H122Z","#988D79");
        for(int i=0;i<=6;i++){
            int x=124+i*8;
            Shape($"M{x} 124v{(i%3==0?10:5)}","","#F3E9CB",1);
        }
        foreach(double x in new[]{88,212}){
            var hub=new Ellipse{Width=32,Height=32,Stroke=Paint("#F3E9CB"),StrokeThickness=5};
            Canvas.SetLeft(hub,x-16);Canvas.SetTop(hub,122);Decoration.Children.Add(hub);
            for(int i=0;i<6;i++)Decoration.Children.Add(new Line{X1=x,Y1=121,X2=x,Y2=129,
                Stroke=Paint("#F3E9CB"),StrokeThickness=5,RenderTransform=new RotateTransform(60*i,x,138)});
        }
        ArtLabel("TYPE I    NORMAL",26,187,154,11,"Consolas","#F3E9CB");
        counter=ArtLabel((current==null?0:index+1).ToString("00"),190,175,84,21,"Consolas","#F3E9CB",true);
        Shape("M65 248L79 217H221L235 248Z","#191B1C","#101112",2);
        Shape("M112 231H128V239H112Z M172 231H188V239H172Z","#050608");
    }
    void Decorate(){
        string id=db.Skin;
        UpdateLight(Artwork.Source as BitmapSource);
        PlayingTitle.FontWeight=FontWeights.Bold;PlayingTitle.FontSize=24;
        PlayingTitle.FontStyle=FontStyles.Normal;
        Artist.FontStyle=FontStyles.Normal;
        Artist.SetResourceReference(TextBlock.ForegroundProperty,"Muted");
        ArtFrame.Background=BrushOf("Surface");
        bool digital=id is "Cyberpunk" or "8 bits" or "Winamp";
        Application.Current.Resources["ControlRadius"]=new CornerRadius(digital?0:id=="Linde"?4:8);
        counter=null;Decoration.Children.Clear();
        var panel=BrushOf("Chrome");var accent=BrushOf("Accent");
        Sidebar.Background=Studio.Background=panel;
        Sidebar.BorderThickness=Studio.BorderThickness=new Thickness(0);
        Sidebar.BorderBrush=Studio.BorderBrush=accent;
        HeadingBand.Background=null;Heading.Margin=new Thickness(0);Heading.FontSize=28;
        Artwork.Opacity=1;Artwork.Margin=new Thickness(0);Artwork.OpacityMask=null;
        RenderOptions.SetBitmapScalingMode(Artwork,BitmapScalingMode.HighQuality);
        PlayingTitle.FontFamily=Heading.FontFamily=FontFamily;
        PlayingTitle.SetResourceReference(TextBlock.ForegroundProperty,"Ink");
        Transport.Background=null;
        foreach(var b in links.Values){b.BorderThickness=new Thickness(0);b.FontSize=digital?13:14;}
        var move=new TranslateTransform();
        ArtFrame.RenderTransform=move;
        void Slide(bool horizontal,double from,int ms){
            if(SystemParameters.ClientAreaAnimation)move.BeginAnimation(horizontal?TranslateTransform.XProperty:TranslateTransform.YProperty,
                new DoubleAnimation(from,0,TimeSpan.FromMilliseconds(ms)){DecelerationRatio=.8});
        }
        switch(id){
            case "Prisma":
                PlayingTitle.FontFamily=new FontFamily("Segoe UI Semilight");
                PlayingTitle.FontWeight=FontWeights.Normal;PlayingTitle.FontSize=29;
                Artwork.OpacityMask=Fade("#FFFFFFFF","#A0FFFFFF",90);
                ArtFrame.Background=Brushes.Transparent;
                break;
            case "Pulso":
                PlayingTitle.FontFamily=new FontFamily("Impact");PlayingTitle.FontSize=28;
                Poster();break;
            case "Cinta":
                Studio.Background=Cell(panel,Paint("#342A3030"),"M0 1H5",5);
                PlayingTitle.FontFamily=new FontFamily("Consolas");
                PlayingTitle.Foreground=Paint("#E7FFCD");
                Cassette();break;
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
                PlayingTitle.FontStyle=FontStyles.Italic;
                PlayingTitle.FontFamily=new FontFamily("Georgia");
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
                Artist.FontStyle=FontStyles.Italic;
                Artist.SetResourceReference(TextBlock.ForegroundProperty,"Accent");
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
                PlayingTitle.SetResourceReference(TextBlock.ForegroundProperty,"Accent");
                PlayingTitle.FontFamily=new FontFamily("Consolas");
                HeadingBand.Background=Cell(panel,Paint("#776953"),"M0 2H4",4);
                Heading.Margin=new Thickness(10,3,0,3);Heading.FontSize=23;
                Studio.Background=Fade("#363752","#191927",90);
                Shape("M3 3H297V297H3Z","","#B2B4C7",5);
                Shape("M7 7H293V293H7Z","","#050609",4);
                break;
            case "Surco":
                PlayingTitle.FontWeight=FontWeights.Normal;
                PlayingTitle.FontSize=27;
                Studio.Background=Cell(panel,Paint("#1CFFA765"),"M0 0V12 M4 0V12",12);
                break;
            default:Slide(true,10,230);break;
        }
        if(id!="Brisa")Heading.FontWeight=FontWeights.Bold;
    }
}
