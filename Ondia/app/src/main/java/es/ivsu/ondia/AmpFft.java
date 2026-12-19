package es.ivsu.ondia;

import java.util.Arrays;
import java.util.function.BooleanSupplier;
import org.json.JSONArray;
import org.json.JSONException;

/** Espectro de la propia canción, antes de los efectos. Una FFT por intervalo de 80 ms. */
final class AmpFft {
    static final int STEP=80;
    private static final int[] LIMITS={80,115,157,220,305,420,590,810,1100,1500,2000,2700,3600,4800,6400,8500,11000,14500,20000};
    private final int n;
    private final double[] real,imag,hann,cos,sin,peak=new double[LIMITS.length];
    private final int[] reverse,group;

    AmpFft(int hz){
        n=hz<=24000?1024:hz<=48000?2048:4096;
        real=new double[n];imag=new double[n];hann=new double[n];
        cos=new double[n/2];sin=new double[n/2];reverse=new int[n];group=new int[n/2];
        int bits=Integer.numberOfTrailingZeros(n),band=0;
        for(int i=0;i<n;i++){
            double phase=2*Math.PI*i/n;
            hann[i]=(.5-.5*Math.cos(phase))*4/(32768*n);
            reverse[i]=Integer.reverse(i)>>>(32-bits);
            if(i>=n/2)continue;
            cos[i]=Math.cos(phase);sin[i]=-Math.sin(phase);
            double f=i*(double)hz/n;
            while(band<LIMITS.length && f>=LIMITS[band])band++;
            group[i]=band;
        }
    }

    JSONArray measure(short[] pcm,int center)throws JSONException{
        for(int i=0;i<n;i++){
            int index=center+i-n/2;
            real[reverse[i]]=index<0||index>=pcm.length?0:pcm[index]*hann[i];
        }
        Arrays.fill(imag,0);
        for(int size=2;size<=n;size*=2){
            int half=size/2,stride=n/size;
            for(int start=0;start<n;start+=size)for(int j=0;j<half;j++){
                int a=start+j,b=a+half,k=j*stride;
                double x=real[b]*cos[k]-imag[b]*sin[k],y=real[b]*sin[k]+imag[b]*cos[k];
                real[b]=real[a]-x;imag[b]=imag[a]-y;
                real[a]+=x;imag[a]+=y;
            }
        }
        Arrays.fill(peak,0);
        for(int i=1;i<n/2 && group[i]<peak.length;i++){
            double power=real[i]*real[i]+imag[i]*imag[i];
            if(power>peak[group[i]])peak[group[i]]=power;
        }
        JSONArray result=new JSONArray();
        for(double p:peak){
            double db=10*Math.log10(Math.max(1e-8,p));
            result.put(Math.round(Math.min(1,Math.max(0,(db+72)/66))*100)/100d);
        }
        return result;
    }

    static JSONArray frames(short[] pcm,int hz,BooleanSupplier cancel)throws JSONException{
        AmpFft fft=new AmpFft(hz);
        JSONArray rows=new JSONArray();
        for(int ms=0;ms*(long)hz<pcm.length*1000L;ms+=STEP){
            if(cancel.getAsBoolean())break;
            rows.put(fft.measure(pcm,(int)((ms+STEP/2)*(long)hz/1000)));
        }
        return rows;
    }
}
