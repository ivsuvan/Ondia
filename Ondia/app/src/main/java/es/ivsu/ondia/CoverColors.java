package es.ivsu.ondia;

import android.graphics.Bitmap;
import android.graphics.Color;

/** Una paleta compartida por el aviso de Android y el panel desplegado. */
final class CoverColors {
    static final int DEFAULT_BAR=0xffff855e;
    final int dark,shade,light,bar;

    private CoverColors(float hue,float other,boolean neutral){
        dark=Color.HSVToColor(new float[]{hue,.77f,.57f});
        shade=Color.HSVToColor(new float[]{other,.70f,.41f});
        light=Color.HSVToColor(new float[]{hue,.41f,1f});
        bar=neutral?DEFAULT_BAR:Color.HSVToColor(new float[]{hue,.66f,.96f});
    }

    // Muestra fija independiente de la resolución de la imagen. Se calcula al cambiar la carátula.
    static CoverColors from(Bitmap art){
        float[] bins=new float[36],hsv=new float[3];
        if(art!=null && !art.isRecycled()){
            int w=art.getWidth(),h=art.getHeight();
            for(int y=0;y<16;y++)for(int x=0;x<16;x++){
                int c=art.getPixel((2*x+1)*w/32,(2*y+1)*h/32);
                if(Color.alpha(c)<160)continue;
                Color.colorToHSV(c,hsv);
                if(hsv[2]>.12f && hsv[1]>.11f)bins[Math.min(35,(int)(hsv[0]/10))]+=hsv[1]*hsv[1]*hsv[2];
            }
        }
        int[] pair=dominant(bins);
        return new CoverColors(pair[0],pair[1],pair[2]==0);
    }

    static int[] dominant(float[] bins){
        float best=.35f;int top=-1;
        for(int i=0;i<36;i++)if(bins[i]>best){best=bins[i];top=i;}
        if(top<0)return new int[]{351,15,0};
        int hue=top*10+5,other=(hue+332)%360;
        float runner=best*.22f;
        for(int i=0;i<36;i++){
            int gap=Math.abs(i-top);
            if(Math.min(gap,36-gap)>2 && bins[i]>runner){runner=bins[i];other=i*10+5;}
        }
        return new int[]{hue,other,1};
    }
}
