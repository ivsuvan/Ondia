package es.ivsu.ondia;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;

/** Clasificador local de canto. Los pesos y la estandarización provienen de
 * la misma red que en el Mac. Cada llamada conserva solo 64 espectros breves.
 * La entrada es una señal mono en el intervalo [-1,1] muestreada a 16 kHz.
 */
final class VocalNet {
    static final int BYTES=45396, LENGTH=16640, STEP=8192;
    private static final int FFT=512, HOP=256, FRAMES=64, BANDS=29, FEATURES=210;
    private static final int[] BINS={2,4,6,8,10,12,14,16,19,22,25,28,32,36,41,46,52,59,
            67,76,86,98,111,125,141,159,179,201,226,257};
    private static final int[] MOTION={2,9,20,38,76,138,226};
    private static final int[] LONG_LAGS={1,6,16},SHORT_LAGS={1,5,14};
    private static final int[] REVERSE=new int[FFT];
    private static final double[] COS=new double[FFT/2],SIN=new double[FFT/2];
    private static final float[] HANN=new float[FFT];
    static{
        for(int i=0;i<FFT;i++){
            HANN[i]=(float)(.5-.5*Math.cos(2*Math.PI*i/(FFT-1)));
            REVERSE[i]=Integer.reverse(i)>>>23;
        }
        for(int i=0;i<FFT/2;i++){
            COS[i]=Math.cos(-2*Math.PI*i/FFT);
            SIN[i]=Math.sin(-2*Math.PI*i/FFT);
        }
    }

    private final float[] weights=new float[BYTES/4];
    VocalNet(byte[] data){
        if(data.length!=BYTES)throw new IllegalArgumentException("Tamaño del modelo de canto");
        ByteBuffer.wrap(data).order(ByteOrder.LITTLE_ENDIAN).asFloatBuffer().get(weights);
        for(int i=0;i<weights.length;i++){
            if(!Float.isFinite(weights[i]) || (i>=FEATURES && i<2*FEATURES && weights[i]<=0))
                throw new IllegalArgumentException("Parámetro de canto no válido");
        }
    }

    // Transformación de la energía espectral, 29 bandas y su forma centrada.
    private static final class Frame {
        final double[] magnitude=new double[226],band=new double[BANDS],shape=new double[BANDS];
        void read(float[] signal,int at,double[] re,double[] im){
            for(int i=0;i<FFT;i++){
                float s=signal[at+i];
                int bin=REVERSE[i];
                re[bin]=Float.isFinite(s)?s*HANN[i]:0;
                im[bin]=0;
            }
            // FFT radix 2 in situ. Solo se conserva la mitad no redundante.
            for(int half=1;half<FFT;half*=2){
                int stride=FFT/(2*half);
                for(int start=0;start<FFT;start+=2*half){
                    for(int i=start,k=0;i<start+half;i++,k+=stride){
                        int j=i+half;
                        double x=re[j]*COS[k]-im[j]*SIN[k],y=im[j]*COS[k]+re[j]*SIN[k];
                        re[j]=re[i]-x;im[j]=im[i]-y;
                        re[i]+=x;im[i]+=y;
                    }
                }
            }
            double total=0;
            for(int b=0;b<BANDS;b++){
                double sum=0;
                for(int k=BINS[b];k<BINS[b+1];k++){
                    double power=re[k]*re[k]+im[k]*im[k];
                    sum+=power;
                    if(k<magnitude.length)magnitude[k]=Math.sqrt(power+1e-8);
                }
                band[b]=sum;total+=sum;
            }
            double mean=0;
            for(int b=0;b<BANDS;b++){
                band[b]=Math.log(band[b]+1e-6*total+1e-9);
                mean+=band[b];
            }
            mean/=BANDS;
            for(int b=0;b<BANDS;b++)shape[b]=band[b]-mean;
        }
    }

    private static double deviation(double s,double ss,int n){
        return Math.sqrt(Math.max(0,ss/n-(s/n)*(s/n)));
    }

    // Estadísticas de envolvente y textura. El orden coincide con las 210
    // entradas de la capa densa, incluida la desviación poblacional.
    private static void features(Frame[] frames,double[] out){
        for(int b=0;b<BANDS;b++){
            double sum=0,ss=0,log=0,log2=0;
            for(Frame frame:frames){
                double a=frame.shape[b],u=frame.band[b];
                sum+=a;ss+=a*a;log+=u;log2+=u*u;
            }
            out[b]=sum/FRAMES;
            out[b+BANDS]=deviation(sum,ss,FRAMES);
            out[b+2*BANDS]=deviation(log,log2,FRAMES);
            for(int k=0;k<LONG_LAGS.length;k++){
                int lag=LONG_LAGS[k];
                double changes=0;
                for(int i=lag;i<FRAMES;i++)changes+=Math.abs(frames[i].shape[b]-frames[i-lag].shape[b]);
                out[b+(3+k)*BANDS]=changes/(FRAMES-lag);
            }
        }
        int index=6*BANDS;
        for(int lag:SHORT_LAGS){
            for(int region=0;region<MOTION.length-1;region++){
                double sum=0,ss=0;
                for(int t=lag;t<FRAMES;t++){
                    double[] a=frames[t].magnitude,b=frames[t-lag].magnitude;
                    double diff=0,power=0;
                    for(int k=MOTION[region];k<MOTION[region+1];k++){
                        double x=a[k],y=b[k],d=x-y;
                        diff+=d*d;power+=x*x+y*y;
                    }
                    double value=diff/(power+1e-9);
                    sum+=value;ss+=value*value;
                }
                out[index++]=sum/(FRAMES-lag);
                out[index++]=deviation(sum,ss,FRAMES-lag);
            }
        }
    }
    private int dense(double[] x,double[] y,int offset,boolean relu){
        int bias=offset+x.length*y.length;
        for(int j=0;j<y.length;j++){
            double sum=weights[bias+j];
            for(int i=0;i<x.length;i++)sum+=x[i]*weights[offset++];
            y[j]=relu?Math.max(0,sum):sum;
        }
        return bias+y.length;
    }

    double[] predict(float[] pcm){
        if(pcm==null || pcm.length<LENGTH)return new double[0];
        double[] scores=new double[1+(Math.min(480000,pcm.length)-LENGTH)/STEP];
        double[] re=new double[FFT],im=new double[FFT],x=new double[FEATURES];
        double[] one=new double[48],two=new double[16],logit=new double[1];
        Frame[] frames=new Frame[FRAMES];
        for(int i=0;i<FRAMES;i++)frames[i]=new Frame();
        for(int w=0;w<scores.length;w++){
            if(Thread.currentThread().isInterrupted())return new double[0];
            int begin=w*STEP;
            // Solo la mitad de los espectros es nueva tras el primer paso.
            if(w>0)for(int i=0;i<FRAMES/2;i++){
                Frame tmp=frames[i];frames[i]=frames[i+FRAMES/2];frames[i+FRAMES/2]=tmp;
            }
            for(int i=w>0?FRAMES/2:0;i<FRAMES;i++)frames[i].read(pcm,begin+i*HOP,re,im);
            double power=0;
            for(int i=begin;i<begin+LENGTH;i++){
                double value=pcm[i];
                if(Double.isFinite(value))power+=value*value;
            }
            if(power<LENGTH*1e-6)continue;
            features(frames,x);
            for(int i=0;i<FEATURES;i++){
                double norm=(x[i]-weights[i])/weights[i+FEATURES];
                x[i]=Math.min(5,Math.max(-5,norm));
            }
            int next=dense(x,one,FEATURES*2,true);
            next=dense(one,two,next,true);
            dense(two,logit,next,false);
            if(Double.isFinite(logit[0]))scores[w]=1/(1+Math.exp(-logit[0]));
        }
        return scores;
    }

    static int onset(double[] scores){
        if(scores==null || scores.length<3)return -1;
        // Si hay indicios de una voz en los primeros instantes, reservarle el inicio.
        int early=0;
        for(int i=0;i<Math.min(5,scores.length);i++){
            if(scores[i]>=.95)return 0;
            if(scores[i]>=.30 && ++early>=2)return 0;
        }
        int first=-1;
        for(int i=0;i+1<scores.length;i++){
            if(first<0 && scores[i]>=.70)first=i;
            if(scores[i]>=.8 && (scores[i+1]>=.8 || i+2<scores.length && scores[i+2]>=.8)){
                // Una vez confirmado el canto, proteger también una entrada
                // débil anterior incluso si el estribillo llega mucho después.
                int start=first;
                while(start>0 && start>first-2 && scores[start-1]>=.35)start--;
                int ms=start*512;
                return ms<3500?0:ms;
            }
        }
        return -1;
    }
}
