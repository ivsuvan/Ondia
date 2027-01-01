// SPDX-License-Identifier: GPL-3.0-only
using System;

namespace Ondia;

// La caja del plato abarca el ancho del reproductor. Solo el borde izquierdo
// recorta el disco, incluso si al reducir la ventana limita la altura.
internal readonly record struct Turntable(double X,double Y,double Radius,double PivotX,double PivotY){
    internal const double Label=.36,FirstGroove=.92,LastGroove=.42;

    internal static Turntable Fit(double width,double height){
        double r=Math.Min(.49*width,.48*height);
        return new(Math.Min(.32*width,.86*r),height/2,r,.85*width,height/2-.73*r);
    }

    double Distance=>Math.Sqrt((PivotX-X)*(PivotX-X)+(PivotY-Y)*(PivotY-Y));
    internal double ArmLength=>Distance-.18*Radius;

    // El brazo es rígido. La intersección de su arco con el surco de destino
    // determina el ángulo, tanto al reproducir como al buscar una posición.
    internal double Angle(double ms,double duration){
        if(Radius<=0)return 0;
        double played=duration>0&&double.IsFinite(ms)?Math.Clamp(ms/duration,0,1):0;
        double groove=Radius*(FirstGroove-(FirstGroove-LastGroove)*played);
        double d=Distance,l=ArmLength;
        double cosine=(d*d+l*l-groove*groove)/(2*d*l);
        return (Math.Atan2(Y-PivotY,X-PivotX)-Math.Acos(Math.Clamp(cosine,-1,1)))*180/Math.PI;
    }
}
