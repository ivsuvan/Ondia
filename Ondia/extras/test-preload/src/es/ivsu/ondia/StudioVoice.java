package es.ivsu.ondia;

class StudioVoice {
    boolean privateValue(String s){return false;}
    static final class Failure extends Exception {}
    static String delivery(String dialect,String expression,String style,String persona,String kind){
        return dialect+" "+kind;
    }
    static class Request {
        byte[] generate(StudioVoice client,String text,String voice,String model,int pace,String directions){
            if(client==null || !voice.equals("default") || !model.equals("tts-1") ||
                    !directions.startsWith("es-ES") || pace!=100)
                throw new AssertionError("unexpected studio request");
            return new Robot("studio",text).await();
        }
        void cancel(){}
    }
}
