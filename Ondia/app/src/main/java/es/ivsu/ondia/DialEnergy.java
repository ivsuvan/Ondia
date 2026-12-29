package es.ivsu.ondia;

/** Resumen por intervalos de tiempo. El reloj no depende de este análisis. */
final class DialEnergy {
    private static final int SIZE=192;
    private final double[] power=new double[SIZE];
    private final int[] samples=new int[SIZE];

    void add(int sample,int frame,int length){
        int bin=(int)(frame*(long)SIZE/length);
        power[bin]+=(double)sample*sample;
        samples[bin]++;
    }

    int[] bins(){
        double max=0;
        for(int i=0;i<SIZE;i++)if(samples[i]>0)max=Math.max(max,power[i]/samples[i]);
        if(max<=0)return null;
        int[] summary=new int[SIZE];
        for(int i=0;i<SIZE;i++)if(samples[i]>0)
            summary[i]=(int)Math.round(255*Math.sqrt(Math.sqrt(power[i]/samples[i]/max)));
        return summary;
    }
}
