package es.ivsu.ondia;
import java.util.Arrays;
final class TestAirPcm {
    public static void main(String[] args) {
        for(float speed:new float[]{.70f,.80f,.99f,1f,1.07f,1.25f,1.41f}){
            test(speed,false);
            test(speed,true);
        }
        // El último bloque puede contener desde una sola muestra hasta una trama completa.
        AirPcm pcm=new AirPcm();
        float[] data=new float[2304],over=new float[2304];
        Arrays.fill(data,.3f);
        for(int i=1;i<=1152;i++){
            pcm.clear();
            pcm.append(data,i);
            float speed=i%2==0?1.41f:.7f;
            int frames=0;
            while(!pcm.empty()){
                Arrays.fill(over,.2f);
                int n=pcm.mix(over,1152,2f,.5f,speed,true);
                assert n>0;
                for(int j=0;j<n;j++){
                    assert Math.abs(over[2*j]-.8f)<1e-5;
                    assert Math.abs(over[2*j+1]-.35f)<1e-5;
                }
                frames+=n;
            }
            assert Math.abs(frames-(i/(double)speed))<=1.0001;
        }
        System.out.println("Correctos los 1152 finales parciales con mezcla, ganancia y balance.");
    }
    static void test(float speed, boolean eq) {
        AirPcm pcm = new AirPcm();
        int expected=44100*15;
        if(eq)pcm.equalize(new int[]{60,170,310,600,1000,3000,6000,12000,14000,16000},
                       new int[]{200,400,300,-200,300,100,-200,-100,100,300});
        float[] in=new float[2048],out=new float[2304];
        int generated=0,played=0,cycles=0;
        float last=0;
        while(true){
            while(generated<expected&&pcm.space()>=1024){
                int n=Math.min(1024,expected-generated);
                for(int i=0;i<n;i++,generated++){
                    in[i*2]=(float)(.25*Math.sin(2*Math.PI*440*generated/44100));
                    in[i*2+1]=-in[i*2];
                }
                pcm.append(in,n);
            }
            Arrays.fill(out,0);
            int n=pcm.mix(out,1152,.4f,.8f,speed,generated==expected);
            for(int i=0;i<n;i++){
                float value=out[2*i];
                assert Float.isFinite(value)&&Math.abs(value)<.5f;
                assert Math.abs(out[2*i+1]+2*value)<1e-4;
                if(last<=0&&value>0)cycles++;
                last=value;
            }
            played+=n;
            if(generated==expected&&pcm.empty())break;
            if(n!=1152)throw new Error("Se agotó el búfer");
        }
        double freq=cycles*44100./played;
        System.out.printf("Velocidad %s, EQ %s, %d muestras, %.3f Hz%n",speed,eq,played,freq);
        assert Math.abs(freq-440)<1;
        assert Math.abs(played-expected/(double)speed)<1.001;
        assert pcm.positionMs()==15000;
    }
}
