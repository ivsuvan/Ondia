package es.ivsu.ondia;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

/** Ajustes propios del frontal Winamp. Fuera de él, los dos canales son transparentes. */
final class AmpSettings {
    static final int[] HZ={60,170,310,600,1000,3000,6000,12000,14000,16000};
    static final AmpSettings BYPASS=new AmpSettings(new JSONObject());
    final boolean on;
    final int volume,balance,pre;
    final int[] bands=new int[HZ.length];
    final float left,right;

    static AmpSettings read(JSONObject options){
        return "winamp".equals(options.optString("skinId"))?new AmpSettings(options):BYPASS;
    }
    AmpSettings(JSONObject o){
        on=o.optBoolean("ampOn",false);
        volume=limit(o.optInt("ampVolume",100),0,100);
        balance=limit(o.optInt("ampBalance",0),-100,100);
        pre=limit(o.optInt("ampPre",0),-12,12);
        JSONArray levels=o.optJSONArray("ampBands");
        if(levels!=null)for(int i=0;i<bands.length;i++)bands[i]=limit(levels.optInt(i,0),-12,12);
        left=volume*(100-Math.max(0,balance))/10000f;
        right=volume*(100+Math.min(0,balance))/10000f;
    }
    int gain(){return on?pre:0;}
    void save(JSONObject o)throws JSONException{
        JSONArray levels=new JSONArray();
        for(int band:bands)levels.put(band);
        o.put("ampOn",on).put("ampBands",levels).put("ampPre",pre)
            .put("ampVolume",volume).put("ampBalance",balance);
    }
    private static int limit(int value,int lo,int hi){return Math.max(lo,Math.min(hi,value));}

    // DynamicsProcessing usa el límite superior de cada intervalo, no su centro.
    static float upper(int i){
        return i==HZ.length-1?24000f:(float)Math.sqrt(HZ[i]*HZ[i+1]);
    }

    /** En equipos con menos bandas, repartir cada deslizador entre los dos
     * centros más próximos en octavas. Las tres bandas altas siguen actuando. */
    int[] legacy(int[] centers){
        int n=centers.length;
        double[] sum=new double[n],weight=new double[n];
        for(int i=0;i<HZ.length;i++){
            int hz=HZ[i],hi=0;
            while(hi<n-1 && centers[hi]<hz)hi++;
            double part=1;
            if(hi>0 && hz<centers[hi] && centers[hi-1]>0 && centers[hi-1]<centers[hi]){
                double low=centers[hi-1];
                part=Math.log(hz/low)/Math.log(centers[hi]/low);
                sum[hi-1]+=(1-part)*bands[i];weight[hi-1]+=1-part;
            }
            sum[hi]+=part*bands[i];weight[hi]+=part;
        }
        int[] gains=new int[n];
        for(int i=0;i<n;i++){
            if(weight[i]>0)gains[i]=(int)Math.round(100*sum[i]/weight[i]);
            else {
                int nearest=0;
                for(int j=1;j<HZ.length && centers[i]>upper(j-1);j++)nearest=j;
                gains[i]=100*bands[nearest];
            }
        }
        return gains;
    }
}
