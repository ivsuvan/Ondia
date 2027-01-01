// SPDX-License-Identifier: GPL-3.0-only
using System;

namespace Ondia;

// Cálculos independientes de WPF para poder probar orden, recorte y color.
internal readonly record struct SleeveLayout(double Side,double Back,double Offset){
    public const double Tilt=7;
    public static SleeveLayout Fit(double width,double height,bool stack){
        // El extremo superior girado también debe caber dentro de la columna.
        double side=Math.Max(0,Math.Min(stack?width*.78:width,height));
        return new(side,side*.86,side*.157);
    }
}

internal readonly record struct AlbumTint(byte R,byte G,byte B);
internal readonly record struct AlbumPalette(AlbumTint Left,AlbumTint Right) {
    // Muestras reducidas en BGRA, dos focos con solape en el centro.
    // Una franja blanca o negra en la portada no debe dominar toda la luz.
    public static AlbumPalette? FromPixels(ReadOnlySpan<byte> pixels,int width,int height){
        if(width<1||height<1||width>64||height>64||pixels.Length!=width*height*4)return null;
        Pool left=default,right=default;
        for(int y=0;y<height;y++)for(int x=0;x<width;x++){
            int p=(y*width+x)*4;
            int r=pixels[p+2],g=pixels[p+1],b=pixels[p],alpha=pixels[p+3];
            if(alpha<32)continue;
            double hi=Math.Max(r,Math.Max(g,b)),lo=Math.Min(r,Math.Min(g,b));
            double chroma=(hi-lo)/255;
            double weight=(alpha/255d)*(.05+chroma*chroma)*(.15+hi/255d);
            double fraction=(x+.5)/width;
            left.Add(r,g,b,(1-fraction)*(1-fraction)*weight);
            right.Add(r,g,b,fraction*fraction*weight);
        }
        if(left.Weight==0||right.Weight==0)return null;
        return new AlbumPalette(left.Tint(),right.Tint());
    }
    struct Pool {
        public double Weight;
        double red,green,blue;
        public void Add(int r,int g,int b,double weight){
            Weight+=weight;red+=r*weight;green+=g*weight;blue+=b*weight;
        }
        public AlbumTint Tint(){
            double r=red/Weight,g=green/Weight,b=blue/Weight;
            double gray=.2126*r+.7152*g+.0722*b;
            // Solo se acentúa el matiz existente. Los grises siguen siendo neutros.
            double gain=Math.Min(1.48,200/Math.Max(1,Math.Max(r,Math.Max(g,b))));
            byte Channel(double value)=>(byte)Math.Clamp(Math.Round((gray+(value-gray)*1.32)*gain),0,222);
            return new AlbumTint(Channel(r),Channel(g),Channel(b));
        }
    }
}
