package es.ivsu.ondia;

import java.util.function.Supplier;
import org.json.JSONObject;

/**
 * Sustituye la decisión de programación y la síntesis, sin red ni credenciales.
 * La prueba de transporte verifica el audio real de la voz de demostración.
 */
final class PreparedDJ {
    static final int LENGTH=4945;
    final RadioService service;
    boolean remote,held,announced;
    String text;
    int completed,skipped,voices;

    PreparedDJ(RadioService service){this.service=service;}
    void output(Supplier<MediaPlayer> players){service.voice=players;}
    void castOutput(boolean remote){this.remote=remote;}
    void onTrack(JSONObject before,JSONObject item,JSONObject next,boolean first,long ms){
        service.tracksPlanned++;
        if(remote&&ms==0)request();
    }
    void request(){
        assert !held&&remote;
        held=true;service.onHold(true,"");
        text="Ahora viene "+service.current().getString("title");
        service.onCastVoice(new byte[]{1,2,3},LENGTH,text);
    }
    void castVoiceStarted(){
        if(!held||announced)return;
        voices++;announced=true;
        service.onAir(true,text);
    }
    void finishCastVoice(boolean complete){
        if(!held)return;
        if(complete)completed++;else skipped++;
        if(announced)service.onAir(false,"");
        held=announced=false;service.onHold(false,"");
    }
    void silenceNow(){finishCastVoice(false);}
    boolean holding(){return held;}
    void stop(){finishCastVoice(false);}
    void discardAhead(){}
    void duck(boolean value){}
    void musicStarted(long position){}
    void syncPosition(long position){}
    void resume(){}
}
