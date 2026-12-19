package es.ivsu.ondia;

class ElevenVoice {
    static final class Failure extends Exception {}
    static final String VOICE="KHCvMklQZZo0O30ERnVn", SECOND="EopSJRjPquazQewytwcx";
    static final String DEFAULT="eleven_multilingual_v2";
    static boolean validId(String id){return VOICE.equals(id)||SECOND.equals(id);}
    static boolean validModel(String model){return DEFAULT.equals(model)||"eleven_v3".equals(model);}
    static volatile Request last;

    static final class Request {
        String voice,model,key;
        volatile boolean cancelled;
        byte[] generate(String key,String text,String model,String voice) {
            if(!("eleven-test".equals(key)||"eleven-new".equals(key)) || !validId(voice) || !validModel(model)
                    || text.trim().isEmpty() || text.contains("gem-test") || text.contains("mag-test"))
                throw new AssertionError("incorrect ElevenLabs request");
            this.model=model;
            this.voice=voice;
            this.key=key;
            last=this;
            return new Robot("eleven",text).await();
        }
        void cancel(){cancelled=true;}
    }
}
