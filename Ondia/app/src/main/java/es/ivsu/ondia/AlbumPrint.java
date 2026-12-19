package es.ivsu.ondia;

import java.util.Arrays;

/** Impresión local de la carátula para la sesión y su aviso. Mismas tintas que press.js.
 * Se ejecuta al preparar la portada, nunca en el reloj de reproducción. */
final class AlbumPrint {
    private AlbumPrint(){}

    static boolean enabled(PlayerLook look){
        return look==PlayerLook.CYBER || look==PlayerLook.BRISA ||
                look==PlayerLook.PIXEL || look==PlayerLook.LINDE || look==PlayerLook.WINAMP;
    }

    private static int red(int color){return color>>16&255;}
    private static int green(int color){return color>>8&255;}
    private static int blue(int color){return color&255;}
    private static int clamp(double n){return n>=255?255:n<0?0:(int)(n+.5);}
    private static int rgb(double r,double g,double b){return 0xff000000|clamp(r)<<16|clamp(g)<<8|clamp(b);}
    private static double sat(double n){return n<0?0:n>1?1:n;}
    private static int luma(int p){return (red(p)*72+green(p)*148+blue(p)*36)>>8;}

    private static double[] levels(int[] gray){
        int[] count=new int[256];
        for(int v:gray)count[v]++;
        double cut=gray.length*.016;
        int lo=0,hi=255;
        for(int a=0;lo<104 && a<cut;lo++)a+=count[lo];
        for(int a=0;hi>151 && a<cut;hi--)a+=count[hi];
        return new double[]{lo*.71,255-(255-hi)*.71};
    }

    private static final int[] LCD={0xff112f2a,0xff245149,0xff44735a,0xff70985e,0xff9fbd74,0xffc3db95};
    private static final int[] BAYER={0,8,2,10,12,4,14,6,3,11,1,9,15,7,13,5};

    // La miniatura de 51 dp debe conservar píxeles enteros tras el escalado del sistema.
    private static void handheld(int[] src,int[] out,int n){
        int step=Math.max(1,n/52),width=(n+step-1)/step;
        int[] gray=new int[width*width];
        for(int y=0,k=0;y<n;y+=step){
            if(Thread.currentThread().isInterrupted())return;
            for(int x=0;x<n;x+=step,k++){
                int right=Math.min(n,x+step),bottom=Math.min(n,y+step),value=0;
                for(int j=y;j<bottom;j++)for(int i=x;i<right;i++)value+=luma(src[j*n+i]);
                gray[k]=value/((right-x)*(bottom-y));
            }
        }
        double[] range=levels(gray);
        for(int y=0,k=0;y<width;y++)for(int x=0;x<width;x++,k++){
            int h=gray[x>0?k-1:k]+gray[x<width-1?k+1:k];
            int v=gray[y>0?k-width:k]+gray[y<width-1?k+width:k];
            double ink=gray[k]+(4*gray[k]-h-v)*.115;
            double offset=(BAYER[(x&3)|((y&3)<<2)]-7.5)*.044;
            int color=LCD[(int)Math.round(5*sat((ink-range[0])/(range[1]-range[0]))+offset)];
            int right=Math.min(n,(x+1)*step),bottom=Math.min(n,(y+1)*step);
            for(int j=y*step;j<bottom;j++)Arrays.fill(out,j*n+x*step,j*n+right,color);
        }
    }

    // Trama inclinada, sombras de tinta y un registro rojo desplazado en los bordes.
    private static void poster(int[] src,int[] out,int[] gray,int n){
        double[] range=levels(gray);
        double scale=255/(range[1]-range[0]);
        int dx=Math.max(1,Math.round(n/130f)),dy=n>=160?1:0;
        int period=Math.max(8,Math.round(n/38f));
        double[] wave=new double[period];
        for(int i=0;i<period;i++)wave[i]=Math.cos(i*2*Math.PI/period);
        for(int y=0,k=0;y<n;y++){
            if(Thread.currentThread().isInterrupted())return;
            for(int x=0;x<n;x++,k++){
                int raw=gray[k],p=src[k];
                double l=sat((raw*.52+(raw-range[0])*scale*.48)/255);
                int shifted=gray[(x>=dx?k-dx:k)+(y+dy<n?dy*n:0)];
                double register=sat((shifted-raw-9)/129.),shadow=sat((raw-shifted-12)/148.);
                double dot=(wave[(2*x+y)%period]+wave[(n*2+x-2*y)%period])*.5;
                double screen=n>=160?(sat(.5+(l-.5+dot*.47)*5)-l)*60:0;
                double ink=l*(1-l)*(2*l-1)*167;
                double base=8+l*232+ink+screen-35*shadow,chroma=.75+.17*l;
                out[k]=rgb(base*1.024+(red(p)-raw)*chroma+89*register+3,
                        base+(green(p)-raw)*chroma-14*register,
                        base*.965+(blue(p)-raw)*chroma-14*register+1);
            }
        }
    }

    // El límite por distancia de color conserva la silueta de cada plano.
    private static void brush(int[] src,int[] dst,int n,int step,int stride){
        for(int y=0,j=0;y<n;y++){
            if(Thread.currentThread().isInterrupted())return;
            for(int x=0;x<n;x++,j++){
                int axis=stride==1?x:y,c=src[j];
                double r=red(c)*6,g=green(c)*6,b=blue(c)*6,sum=6;
                for(int offset=-2;offset<=2;offset++){
                    if(offset==0||axis+offset*step<0||axis+offset*step>=n)continue;
                    int p=src[j+offset*step*stride];
                    int d=Math.abs(red(p)-red(c))+Math.abs(green(p)-green(c))+Math.abs(blue(p)-blue(c));
                    if(d>=170)continue;
                    double weight=(Math.abs(offset)==1?5:3)*(1-d/170.);
                    r+=red(p)*weight;g+=green(p)*weight;b+=blue(p)*weight;sum+=weight;
                }
                dst[j]=rgb(r/sum,g/sum,b/sum);
            }
        }
    }

    // Se reutiliza la memoria de los pinceles para el plano de luminancia.
    private static void cel(int[] src,int[] out,int[] gray,int n){
        int step=Math.max(1,Math.round(n/170f));
        brush(src,gray,n,1,1);brush(gray,out,n,1,n);
        if(n>144){brush(out,gray,n,step,1);brush(gray,out,n,Math.max(1,step-1),n);}
        for(int k=0;k<gray.length;k++)gray[k]=luma(out[k]);
        int seed=7643;
        for(int y=0,k=0;y<n;y++){
            if(Thread.currentThread().isInterrupted())return;
            for(int x=0;x<n;x++,k++){
                int p=out[k],v=gray[k];
                double l=v/255.;
                int h=gray[x>0?k-1:k]-gray[x<n-1?k+1:k];
                int d=gray[y>0?k-n:k]-gray[y<n-1?k+n:k];
                double ink=sat((Math.abs(h)+Math.abs(d)-21)/160.)*.43;
                seed=seed*1664525+1013904223;
                double grain=n>144?seed/2147483648.*3.6:0;
                double shade=(Math.round(v/24.)*24-v)*.61;
                double wash=13+v*.92+shade+grain+l*(1-l)*25;
                out[k]=rgb((wash+(red(p)-v)*.99+5*l)*(1-ink)+ink*19,
                        (wash+(green(p)-v)*.99+6)*(1-ink)+ink*43,
                        (wash+(blue(p)-v)*.97+15-18*l)*(1-ink)+ink*65);
            }
        }
    }

    // Vidrio con juntas y reflejos concentrados en el perímetro del medallón.
    private static void glass(int[] src,int[] out,int[] gray,int n){
        double[] bend=new double[n];
        for(int i=0;i<n;i++)bend[i]=Math.sin(i*17./n)*.126+Math.sin(i*31./n)*.04;
        for(int y=0,k=0;y<n;y++){
            if(Thread.currentThread().isInterrupted())return;
            for(int x=0;x<n;x++,k++){
                int v=gray[k],p=src[k];
                double l=v/255.;
                int h=gray[x>0?k-1:k]-gray[x<n-1?k+1:k];
                int d=gray[y>0?k-n:k]-gray[y<n-1?k+n:k];
                double edge=sat((Math.abs(h)+Math.abs(d)-26)/155.);
                double xc=(double)x/n-.5,yc=(double)y/n-.5,rim=sat((xc*xc+yc*yc)*4.7);
                double u=6.3*xc+5.4*yc+bend[y],w=5.8*xc-6.5*yc+bend[x];
                double a=u-Math.floor(u),b=w-Math.floor(w);
                double seam=Math.min(Math.min(a,1-a),Math.min(b,1-b));
                double lead=n>144?sat(1-seam*n/8.6):0;
                double gleam=n>144?sat(1-Math.abs(seam*n-14)/8):0;
                double pane=(a+b-1)*rim*18;
                double ink=1-.38*edge-rim*(.43*lead+.10);
                double gold=gleam*rim*22+.27*Math.max(0,h+d-75)*l;
                double low=(1-l)*(1-l),high=l*l*l;
                double tone=16+l*218+l*(1-l)*(2*l-1)*83+pane;
                double chroma=.86+.7*l*(1-l);
                out[k]=rgb((tone+(red(p)-v)*chroma+22*low+23*high+gold)*ink+27*(1-ink),
                        (tone+(green(p)-v)*chroma+3*low+7*high+gold*.77)*ink+12*(1-ink),
                        (tone+(blue(p)-v)*chroma+25*low-13*high+gold*.25)*ink+39*(1-ink));
            }
        }
    }

    // Las líneas del monitor se integran en la carátula de la sesión multimedia.
    private static void phosphor(int[] src,int[] out,int n){
        int step=Math.max(1,n/128);
        for(int y=0,k=0;y<n;y++){
            if(Thread.currentThread().isInterrupted())return;
            double scan=(y/step%2==0)?1:.82;
            for(int x=0;x<n;x++,k++){
                double luminance=sat((luma(src[k])-9)/221.)*scan;
                out[k]=rgb(96*luminance,255*luminance,128*luminance);
            }
        }
    }

    static int[] paint(int[] input,int side,PlayerLook look){
        if(!enabled(look))return input;
        if(side<=0 || (long)side*side!=input.length)throw new IllegalArgumentException("Portada no cuadrada");
        int[] out=new int[input.length];
        if(look==PlayerLook.WINAMP){
            phosphor(input,out,side);
        }else if(look==PlayerLook.PIXEL){
            handheld(input,out,side);
        }else{
            int[] gray=new int[input.length];
            if(look==PlayerLook.BRISA)cel(input,out,gray,side);
            else{
                for(int i=0;i<input.length;i++)gray[i]=luma(input[i]);
                if(look==PlayerLook.CYBER)poster(input,out,gray,side);
                else glass(input,out,gray,side);
            }
        }
        return Thread.currentThread().isInterrupted()?input:out;
    }
}
