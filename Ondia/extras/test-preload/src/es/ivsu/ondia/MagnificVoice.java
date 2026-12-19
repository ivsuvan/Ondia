package es.ivsu.ondia;
class MagnificVoice {
 static class Failure extends RuntimeException {}
 static byte[] generate(String key,String text,String model,String voice,double stability,double speed){
    if(!"mag-test".equals(key) || !voice.equals("KHCvMklQZZo0O30ERnVn") || !model.equals("v4") ||
       stability!=.5 || speed!=1.0 || text.length()==0)throw new AssertionError("incorrect voice request");
    return new Robot("magnific",text).await();
 }
}
