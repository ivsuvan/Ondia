package es.ivsu.ondia;

import android.content.Context;
import org.json.JSONObject;

class Pulse {
    static class Result {int cue;}
}
class PulseIndex {
    static Pulse.Result decode(String raw){
        Pulse.Result r=new Pulse.Result();
        r.cue=Integer.parseInt(raw);
        return r;
    }
}
class Lyrics {
    static final int LIMIT=512*1024;
    static String clean(String s){return s;}
    static boolean timed(String s){return s.contains("[");}
    String custom="";
    JSONObject custom(JSONObject item){
        return custom.isEmpty()?null:new JSONObject().put("text",custom);
    }
}
class LyricSync {
    static final LyricSync instance=new LyricSync();
    static LyricSync shared(Context c){return instance;}
    final Lyrics files=new Lyrics();
    boolean net;
    boolean canFetch(){return net;}
    LyricSyncStore.Entry saved;
    LyricSyncStore.Entry cached(JSONObject item){return saved;}
}
class LyricSyncStore {
    static final int REMOVED=-2;
    static class Entry {int quality;String body="";}
    static boolean eligible(JSONObject track){return track.has("id");}
}
