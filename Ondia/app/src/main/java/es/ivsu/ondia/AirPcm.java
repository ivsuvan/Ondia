package es.ivsu.ondia;

/** Una pista de la emisión. Sin asignaciones ni esperas en el mezclador.
 * El reloj avanza solo con las muestras que realmente se han entregado.
 * El dueño protege con el mismo cerrojo la lectura y la escritura. */
final class AirPcm {
    static final int RATE=44100;
    private static final int SIZE=65536, MASK=SIZE-1, HOP=882, SEARCH=300;
    private final float[] samples=new float[SIZE*2];
    private final float[] block=new float[HOP*2];
    private long written,continuation;
    private double position;
    private int used,count;
    private float step;
    private int[] gains;
    private Band[] eq;
    private boolean nativeReady=OndiaEngine.available();

    // Los índices circulares caben en un int. El desplazamiento devuelto
    // se suma al reloj absoluto, que no da la vuelta al llegar al fin del anillo.
    private static native int overlap(float[] samples,float[] block,int previous,
                                      int from,int center,int span,int frames);

    void clear(){
        position=written=0;
        continuation=0;
        used=count=0;
        if(eq!=null)for(Band filter:eq)filter.clear();
    }

    long frames(){return written;}
    int positionMs(){return (int)(position*1000/RATE);}
    boolean ready(){return written>=3*HOP;}
    boolean empty(){return position>=written && used==count;}
    int space(){
        // El solapamiento puede consultar una cola anterior al cursor lógico.
        return SIZE-2*HOP-(int)(written-(long)position);
    }

    /** Bloque estéreo ya remuestreado. El productor espera si no cabe. */
    void append(float[] data,int frames){
        int at=(int)written&MASK,first=Math.min(frames,SIZE-at);
        System.arraycopy(data,0,samples,2*at,2*first);
        if(first<frames)System.arraycopy(data,first*2,samples,0,2*(frames-first));
        written+=frames;
    }

    int mix(float[] out,int n,float left,float right,float speed,boolean end){
        int dest=0;
        while(dest<n){
            if(used==count&&!next(speed,end))break;
            int k=Math.min(n-dest,count-used);
            for(int i=0;i<k;i++){
                out[2*dest]+=block[2*used]*left;
                out[2*dest+1]+=block[2*used+1]*right;
                dest++;used++;
            }
            position=Math.min(written,position+k*(double)step);
        }
        return dest;
    }

    // WSOLA. Se avanza el cursor a la velocidad deseada pero se leen las
    // ventanas a su frecuencia original. Los canales comparten el desfase.
    private boolean next(float speed,boolean end){
        if(position>=written||!end&&written-position<2*HOP+SEARCH)return false;
        int n=(int)Math.min(Math.min(HOP,written),Math.ceil((written-position)/speed));
        long expected=Math.round(position);
        long start=Math.max(0,Math.min(written-n,expected));
        boolean join=position>0 && continuation!=start && continuation+n<=written;
        boolean rendered=false;
        if(join&&speed!=1f){
            long from=Math.max(0,start-SEARCH),to=Math.min(written-n,start+SEARCH);
            if(nativeReady){
                try{
                    int offset=overlap(samples,block,(int)continuation&MASK,(int)from&MASK,
                            (int)(start-from),(int)(to-from),n);
                    if(offset>=0 && offset<=to-from){start=from+offset;rendered=true;}
                }catch(UnsatisfiedLinkError incompatible){nativeReady=false;}
            }
            if(!rendered){
                start=match(start,from,to,n,4);
                start=match(start,Math.max(from,start-3),Math.min(to,start+3),n,1);
            }
        }
        if(!rendered)readBlock(start,n,join);
        if(eq!=null)for(Band filter:eq)filter.process(block,n);
        continuation=start+n;
        used=0;count=n;step=speed;
        return true;
    }

    private void readBlock(long start,int n,boolean join){
        if(!join||start==continuation){
            int at=(int)start&MASK,first=Math.min(n,SIZE-at);
            System.arraycopy(samples,2*at,block,0,2*first);
            if(first<n)System.arraycopy(samples,0,block,2*first,2*(n-first));
        }else for(int i=0;i<n;i++){
            int a=2*((int)(continuation+i)&MASK),b=2*((int)(start+i)&MASK);
            float t=(i+1f)/n;
            t=t*t*(3-2*t);
            block[2*i]=samples[a]+t*(samples[b]-samples[a]);
            block[2*i+1]=samples[a+1]+t*(samples[b+1]-samples[a+1]);
        }
    }

    private long match(long center,long from,long to,int n,int stride){
        long best=center;
        float lowest=Float.MAX_VALUE;
        for(long j=from;j<=to;j+=stride){
            float cost=(float)Math.abs(j-center)*1e-8f;
            for(int i=0;i<n && cost<lowest;i+=4){
                int a=2*((int)(continuation+i)&MASK),b=2*((int)(j+i)&MASK);
                float l=samples[a]-samples[b],r=samples[a+1]-samples[b+1];
                cost+=l*l+r*r;
            }
            if(cost<lowest){lowest=cost;best=j;}
        }
        return best;
    }

    /** Filtros de campana en cascada. El ancho depende de la distancia entre
     * centros, más estrecha para las bandas altas del ecualizador gráfico. */
    void equalize(int[] hz,int[] levels){
        if(java.util.Arrays.equals(gains,levels))return;
        gains=levels.clone();
        int n=0;
        for(int value:levels)if(value!=0)n++;
        eq=n==0?null:new Band[n];
        for(int i=0,j=0;i<hz.length;i++){
            if(levels[i]==0)continue;
            double lo=i>0?hz[i-1]:hz[i]*(double)hz[i]/hz[i+1];
            double hi=i<hz.length-1?hz[i+1]:hz[i]*(double)hz[i]/hz[i-1];
            double width=Math.sqrt(hz[i]*hi)-Math.sqrt(hz[i]*lo);
            eq[j++]=new Band(hz[i],levels[i],hz[i]/width);
        }
    }

    private static final class Band {
        final float b0,b1,b2,a2;
        float l1,l2,r1,r2;
        Band(int hz,int gain,double q){
            double w=2*Math.PI*hz/RATE,A=Math.pow(10,gain/4000.);
            double alpha=Math.sin(w)/(2*q),den=1+alpha/A;
            b0=(float)((1+alpha*A)/den);
            b1=(float)(-2*Math.cos(w)/den);
            b2=(float)((1-alpha*A)/den);
            a2=(float)((1-alpha/A)/den);
        }
        void clear(){l1=l2=r1=r2=0;}
        void process(float[] data,int n){
            for(int i=0;i<n*2;i+=2){
                float l=data[i],r=data[i+1];
                float outL=b0*l+l1,outR=b0*r+r1;
                l1=b1*(l-outL)+l2;l2=b2*l-a2*outL;
                r1=b1*(r-outR)+r2;r2=b2*r-a2*outR;
                data[i]=outL;data[i+1]=outR;
            }
        }
    }
}
