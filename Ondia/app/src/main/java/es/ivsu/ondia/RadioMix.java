package es.ivsu.ondia;

/** Cálculos en tiempo de pista salvo las duraciones de micro y espera, que son
 * milisegundos de reloj. -1 = sin datos. Un cero sí cuenta como entrada vocal. */
final class RadioMix {
    static final int MARGIN=1500, MIN_WINDOW=2000, RELEASE=450;
    static final float OVERLAY=linear(-14);
    private RadioMix(){}

    static int earliest(int analysis,int lyric){
        if(analysis<0 && lyric<0)return -1;
        if(analysis<0)return lyric;
        if(lyric<0)return analysis;
        return Math.min(analysis,lyric);
    }

    /** -1 conserva el fondo de cabina. Si la voz dura más que la intro, solo se
     * mezclan las últimas palabras. Una pista muy corta también limita la mezcla. */
    static int delay(int introMs,int songMs,int voiceMs,float rate){
        if(introMs<=0 || songMs<=0 || voiceMs<=0 || !(rate>=.8f && rate<=1.25f))return -1;
        int available=OndiaEngine.available()?(int)OndiaEngine.window(introMs,songMs,rate):
                (int)Math.floor((Math.min(introMs,songMs)-MARGIN)/rate);
        if(available<MIN_WINDOW)return -1;
        return Math.max(0,voiceMs-available);
    }

    /** Segunda defensa si el reloj de un decodificador se frena o llega una
     * marca de letra más temprana mientras suenan ambos reproductores. */
    static boolean atLimit(int introMs,int positionMs,float rate){
        return introMs<=0 || positionMs>=introMs-Math.ceil((RELEASE+250)*rate);
    }
    static int voice(int dB){return Math.max(-12,Math.min(12,dB));}
    static float music(float dB){
        return Float.isNaN(dB) || Float.isInfinite(dB)?0f:Math.max(-12f,Math.min(9f,dB));
    }
    static float linear(float dB){return (float)Math.pow(10,dB/20d);}
    static float attenuation(float dB,float envelope){
        return Math.max(0f,Math.min(1f,envelope))*linear(Math.min(0f,dB));
    }
    static int boost(float dB){return Math.max(0,Math.round(dB*100f));}
}
