package es.ivsu.ondia;

import android.media.audiofx.DynamicsProcessing;
import android.media.audiofx.Equalizer;
import android.os.Build;
import java.util.Arrays;

/** Una instancia por sesión de música, también durante el fundido. */
final class AmpEqualizer {
    private TenBands full;
    private Equalizer nativeEq;
    private boolean fallback;
    private int[] previous;

    boolean apply(int id,AmpSettings settings){
        if(id<=0)return false;
        if(Arrays.equals(previous,settings.bands))return true;
        if(Build.VERSION.SDK_INT>=28 && !fallback){
            try{
                if(full==null)full=new TenBands(id,settings);
                else full.change(previous,settings);
                previous=settings.bands;
                return true;
            }catch(RuntimeException|LinkageError unavailable){
                release();fallback=true;
            }
        }
        try{
            if(nativeEq==null)nativeEq=new Equalizer(0,id);
            short[] range=nativeEq.getBandLevelRange();
            int[] centers=new int[nativeEq.getNumberOfBands()];
            if(centers.length==0){release();return false;}
            for(short i=0;i<centers.length;i++)centers[i]=nativeEq.getCenterFreq(i)/1000;
            int[] gains=settings.legacy(centers);
            for(short i=0;i<centers.length;i++)
                nativeEq.setBandLevel(i,(short)Math.min(range[1],Math.max(range[0],gains[i])));
            if(previous==null && nativeEq.setEnabled(true)!=0){release();return false;}
            previous=settings.bands;
            return true;
        }catch(RuntimeException unavailable){
            release();return false;
        }
    }
    void release(){
        if(full!=null)try{full.release();}catch(RuntimeException|LinkageError ignored){}
        if(nativeEq!=null)try{nativeEq.release();}catch(RuntimeException ignored){}
        full=null;nativeEq=null;previous=null;
    }

    // Mantener las referencias al efecto de API 28 fuera de la clase cargada en Android 8.
    @android.annotation.TargetApi(28)
    private static final class TenBands {
        private final DynamicsProcessing effect;
        void release(){effect.release();}
        TenBands(int id,AmpSettings value){
            int n=AmpSettings.HZ.length;
            DynamicsProcessing.Eq eq=new DynamicsProcessing.Eq(true,true,n);
            for(int i=0;i<n;i++)eq.setBand(i,band(i,value));
            DynamicsProcessing.Config config=new DynamicsProcessing.Config.Builder(
                    DynamicsProcessing.VARIANT_FAVOR_FREQUENCY_RESOLUTION,2,true,n,false,0,false,0,true)
                .setPreEqAllChannelsTo(eq)
                .setLimiterAllChannelsTo(new DynamicsProcessing.Limiter(true,true,0,1.5f,80,20,-.5f,0))
                .build();
            effect=new DynamicsProcessing(0,id,config);
            try{
                if(effect.setEnabled(true)!=0)throw new IllegalStateException();
            }catch(RuntimeException unavailable){effect.release();throw unavailable;}
        }
        private static DynamicsProcessing.EqBand band(int i,AmpSettings value){
            return new DynamicsProcessing.EqBand(true,AmpSettings.upper(i),value.bands[i]);
        }
        void change(int[] old,AmpSettings value){
            for(int i=0;i<value.bands.length;i++)if(old[i]!=value.bands[i])
                effect.setPreEqBandAllChannelsTo(i,band(i,value));
        }
    }
}
