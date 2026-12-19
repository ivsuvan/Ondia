package es.ivsu.ondia;

/** Detector de pulso de una sola ventana. Las posiciones se miden en muestras
 * de la envolvente (10 ms), salvo al convertir el resultado a milisegundos. */
final class BeatDetector {
    private BeatDetector(){}
    private static final double LOW=56, HIGH=195;

    // Puntos de inicio en microsegundos. Cada ventana ocupa como máximo
    // 20 s. En temas cortos evitamos votar dos veces con las mismas muestras.
    static long[] windows(long durationUs){
        if(durationUs<40000000L)return new long[]{durationUs<=20000000L?0:(durationUs-20000000L)/2};
        long first=durationUs/4-10000000L,last=durationUs-durationUs/4-10000000L;
        if(durationUs<80000000L)return new long[]{first,last};
        return new long[]{first,durationUs/2-10000000L,last};
    }

    // El consenso representa sólo el tempo. Las fases de los extremos de
    // la pista son independientes, no se extrapolan desde el centro.
    static double consensus(BeatIndex.Grid... samples){
        if(OndiaEngine.available() && samples.length>0 && samples.length<=32){
            double[] readings=new double[4*samples.length];
            int i=0;
            for(BeatIndex.Grid g:samples){
                if(g!=null){
                    readings[i]=g.bpm;readings[i+1]=g.phaseMs;
                    readings[i+2]=g.confidence;readings[i+3]=g.halfPhaseMs;
                }
                i+=4;
            }
            double tempo=OndiaEngine.consensus(readings);
            if(Double.isFinite(tempo))return tempo;
        }
        int valid=0,best=0;
        double weight=0,tempo=0;
        for(BeatIndex.Grid centre:samples){
            if(centre==null)continue;
            valid++;
            int matches=0;
            double sum=0,total=0;
            for(BeatIndex.Grid sample:samples){
                if(sample==null||Math.abs(sample.bpm-centre.bpm)>.03*Math.min(sample.bpm,centre.bpm))continue;
                matches++;sum+=sample.bpm*sample.confidence;total+=sample.confidence;
            }
            if(matches>best || matches==best && total>weight){
                best=matches;weight=total;tempo=sum/total;
            }
        }
        // No promediar pulsos incompatibles, tampoco 81 y 162. Un solo
        // tramo con ritmo exige mayor confianza que dos que coincidan.
        return 2*best>valid && (best>1||weight>.50)?tempo:0;
    }

    static BeatIndex.Grid measure(double[][] power,int n,int hz,double startMs){
        if(n<hz*6||hz!=100||!Double.isFinite(startMs)||Thread.currentThread().isInterrupted())return null;
        if(OndiaEngine.available()){
            double[] g=new double[4];
            if(OndiaEngine.detect(power[0],power[1],power[2],n,hz,startMs,g)){
                if(Thread.currentThread().isInterrupted()||g[0]==0)return null;
                return new BeatIndex.Grid(g[0],g[1],g[2],g[3]);
            }
        }
        // La percusión grave da más información del pulso que las subdivisiones
        // de los platos. Usar cambios relativos evita depender de la ganancia.
        double[] rms=new double[3],weight={.60,.23,.17};
        double energy=0;
        for(int band=0;band<3;band++){
            double sum=0;
            for(int i=0;i<n;i++)sum+=power[band][i];
            rms[band]=Math.sqrt(sum/n);
            energy+=sum/n;
        }
        if(!(energy>1e-9))return null;
        double[] onset=new double[n];
        for(int band=0;band<3;band++){
            double[] p=power[band];
            double floor=.14*rms[band]+1e-9;
            double scale=weight[band]*Math.min(1,8*rms[band]/Math.sqrt(energy));
            for(int i=5;i<n;i++){
                double attack=Math.sqrt(p[i]);
                double before=Math.sqrt(.25*(p[i-1]+p[i-2]+p[i-3]+p[i-4]));
                if(attack>before)onset[i]+=scale*Math.min(2.2,Math.log((attack+floor)/(before+floor)));
            }
        }
        double ss=0;
        for(int i=5;i<n;i++)ss+=onset[i]*onset[i];
        double threshold=Math.max(.083,1.08*Math.sqrt(ss/n));

        // Un solo candidato por golpe. Un ruido breve no debe convertirse en
        // varios pulsos por su cola ni por el retardo entre bandas.
        double[] hits=new double[n],strength=new double[n];
        int count=0;
        for(int i=6;i<n-1;i++){
            if(onset[i]<threshold||onset[i]<onset[i-1]||onset[i]<=onset[i+1])continue;
            double v=onset[i]-threshold*.45;
            if(count>0 && i-hits[count-1]<7){
                if(v<=strength[count-1])continue;
                count--;
            }
            hits[count]=i;
            strength[count++]=v;
        }
        if(count<7 || hits[count-1]-hits[0]<hz*4.5)return null;
        double sumSquares=0;
        for(int i=0;i<count;i++)sumSquares+=strength[i]*strength[i];

        // Para cada tempo, acumular ataques por fase con una tolerancia de
        // 40 ms. Normalizar por el número de pulsos evita elegir el doble de
        // velocidad solo porque cada segundo golpe coincide con el metrónomo.
        double best=0,bestStep=0,bestPhase=0;
        double[] bins=new double[(int)Math.ceil(60*hz/LOW)+1];
        for(int bpm10=(int)(LOW*10);bpm10<=(int)(HIGH*10);bpm10++){
            if((bpm10&31)==0 && Thread.currentThread().isInterrupted())return null;
            double step=600.0*hz/bpm10;
            int size=(int)Math.round(step);
            java.util.Arrays.fill(bins,0,size,0);
            for(int p=0;p<count;p++){
                double cycle=hits[p]/step;
                double phase=(cycle-Math.floor(cycle))*size;
                int first=(int)phase-3;
                for(int j=first;j<first+8;j++){
                    double distance=.25*(phase-j);
                    int bin=j<0?j+size:j>=size?j-size:j;
                    bins[bin]+=strength[p]*(1-distance*distance);
                }
            }
            int peak=0;
            for(int j=1;j<size;j++)if(bins[j]>bins[peak])peak=j;
            double score=bins[peak]/Math.sqrt(sumSquares*n/step);
            if(score>best){
                best=score;bestStep=step;bestPhase=peak*step/size;
            }
        }
        if(best<.38)return null;
        // Ajuste de mínimos cuadrados de tiempo frente a número de pulso.
        // La fase pertenece al archivo entero, no al punto pedido al extractor.
        double sw=0,sx=0,sy=0,sxx=0,sxy=0,first=-1,last=-1;
        int matched=0;
        for(int i=0;i<count;i++){
            double t=hits[i],k=Math.rint((t-bestPhase)/bestStep);
            double distance=Math.abs(t-bestPhase-k*bestStep);
            if(distance>3.5)continue;
            double w=strength[i]*(1-distance*distance/16);
            sw+=w;sx+=w*k;sy+=w*t;sxx+=w*k*k;sxy+=w*k*t;
            if(first<0)first=t;
            last=t;matched++;
        }
        if(matched<7||matched<.34*n/bestStep||last-first<.48*n||sw<=0)return null;
        double fit=(sw*sxy-sx*sy)/(sw*sxx-sx*sx);
        double bpm=60*hz/fit;
        if(!Double.isFinite(bpm)||Math.abs(fit-bestStep)>.5||bpm<LOW-.1||bpm>HIGH+.1)return null;
        double periodMs=1000*fit/hz;
        double origin=startMs+1000*(sy-fit*sx)/(hz*sw);
        double phase=origin-Math.floor(origin/periodMs)*periodMs;
        // La envolvente logarítmica localiza ataques débiles pero comprime
        // su diferencia de nivel. Contrastar ahora pares de golpes en PCM.
        double anchor=(origin-startMs)/10;
        double contrast=alternation(power,n,anchor,fit);
        double accent=origin+(contrast<0?periodMs:0);
        double halfPhase=accent-Math.floor(accent/(2*periodMs))*2*periodMs;
        double required=.19+Math.max(0,160-bpm)*.006;
        if(bpm>=2*LOW && Math.abs(contrast)>=required)
            return new BeatIndex.Grid(bpm*.5,halfPhase,Math.min(1,best));
        return new BeatIndex.Grid(bpm,phase,Math.min(1,best),halfPhase);
    }

    private static double alternation(double[][] power,int n,double origin,double step){
        int pairs=0,even=0,odd=0,groups=0,slot=0;
        double sum=0;
        double[] bar=new double[8];
        int[] downbeat=new int[8];
        for(double at=origin;at+step+8<n;at+=2*step){
            if(at<12)continue;
            double a=attack(power,(int)Math.round(at)),b=attack(power,(int)Math.round(at+step));
            bar[slot++]=a;bar[slot++]=b;
            if(slot==8){
                slot=0;
                double powerSum=0;
                int peak=0;
                for(int i=0;i<8;i++){
                    powerSum+=bar[i]*bar[i];
                    if(bar[i]>bar[peak])peak=i;
                }
                if(powerSum>1e-9){
                    groups++;
                    if(bar[peak]*bar[peak]>.42*powerSum && bar[peak]>1.65*bar[peak^4])downbeat[peak]++;
                }
            }
            if(a+b<1e-5)continue;
            double contrast=(a-b)/(a+b);
            if(contrast>.10)even++;
            if(contrast<-.10)odd++;
            sum+=contrast;pairs++;
        }
        if(pairs>=6 && Math.max(even,odd)>=.70*pairs && Math.abs(sum/pairs)>=.19)return sum/pairs;
        // Corcheas sincopadas con un primer tiempo dominante cada ocho ataques.
        // Si el mismo acento se repite a los cuatro, conservar el pulso rápido.
        if(groups>=3)for(int i=0;i<8;i++)
            if(downbeat[i]>=3 && downbeat[i]>=.66*groups)return (i%2==0?1:-1)*.25;
        return 0;
    }
    private static double attack(double[][] power,int at){
        double energy=0;
        for(double[] band:power){
            double before=0,hit=0;
            for(int i=at-12;i<at-4;i++)before+=band[i];
            for(int i=at-3;i<at+8;i++)hit+=band[i];
            energy+=Math.max(0,hit-1.375*before)+.12*hit;
        }
        return Math.sqrt(energy);
    }
}
