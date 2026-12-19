package es.ivsu.ondia;

import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Primer texto cantado de un LRC o LRC mejorado. Misma regla que en el Mac.
 * Un desfase positivo adelanta la letra. La cabina se encarga por separado
 * del margen de seguridad y de la velocidad de la música. */
final class LyricCue {
    private LyricCue(){}
    private static final String CLOCK="\\s*(?:(\\d{1,2}):(?=\\d{2}:\\d{2}[.,]))?(\\d{1,5}):([0-5]?\\d)(?:[.,:](\\d{1,3}))?\\s*";
    private static final Pattern LINE=Pattern.compile("\\["+CLOCK+"\\]");
    private static final Pattern WORD=Pattern.compile("<"+CLOCK+">");
    private static final Pattern OFFSET=insensitive("^\\[offset\\s*:\\s*([+-]?\\d+)\\s*\\]");
    private static final Pattern LETTER=Pattern.compile("[\\p{L}\\p{N}]");
    private static final Pattern SEP=Pattern.compile("\\s+[-–—·/|]\\s+");
    private static final Pattern META=insensitive("^\\[(?:ar|al|ti|au|by|re|ve|la|length|artist|title|album|language|id|tool|author|editor|version|source|encoding)\\s*:");
    private static final Pattern CREDIT=insensitive("^(?:(?:lyrics?(?: by)?|letra(?: de)?|escrit[ao] por|written by|music(?: by)?|m[uú]sica|compos(?:er|itor|ed by)|produced by|producer|artista?|t[ií]tulo|title|[áa]lbum|cr[eé]ditos|subt[ií]tulos|sync(?:ed)?(?: by)?|sincronizad[ao](?: por)?|transcri(?:bed|pci[oó]n)|traduc(?:ci[oó]n|ida)|作词|作曲|编曲|作詞)\\s*[:：]|(?:synced by|sync by|lyrics by|music by|written by|composed by|produced by|transcribed by|sincronizad[ao] por|letra de|subt[ií]tulos por)\\s+|(?:https?://|www\\.))");
    private static final Pattern STAGE=insensitive("^(?:(?:intro|interlude|intro(?:ducci[oó]n)? instrumental|instrumental(?: intro)?|guitar solo|solo de guitarra|music|m[uú]sica|silencio|silence|interludio)|[\\[(](?:intro|instrumental|music|m[uú]sica|interlude|interludio|verse|verso|estrofa|chorus|estribillo|pre[- ]?chorus|bridge|puente|guitar solo|solo de guitarra|silencio|silence|outro|break|coro)(?:\\s+\\d+)?(?:\\s*:[^\\])]{0,120})?[\\])])[\\s.…!♪♫]*$");

    private static Pattern insensitive(String regex){
        return Pattern.compile(regex,Pattern.CASE_INSENSITIVE|Pattern.UNICODE_CASE);
    }
    private static long time(Matcher m){
        String part=m.group(4);
        int ms=part==null?0:Integer.parseInt((part+"00").substring(0,3));
        return ((m.group(1)==null?0:Long.parseLong(m.group(1))*3600)+
                Long.parseLong(m.group(2))*60+Long.parseLong(m.group(3)))*1000+ms;
    }
    private static boolean vocalText(String part){
        String s=part.trim();
        return LETTER.matcher(s).find()&&!META.matcher(s).find()&&!CREDIT.matcher(s).find()
                && !STAGE.matcher(s).matches();
    }
    // Un título solo también puede ser la primera frase cantada. Se descarta
    // únicamente si la línea contiene además el nombre del artista.
    private static boolean heading(String line,String artist,String title){
        if(artist.isEmpty()||title.isEmpty()||line.length()>500)return false;
        String[] parts=SEP.split(line.trim(),3);
        return parts.length==2&&((parts[0].equalsIgnoreCase(artist)&&parts[1].equalsIgnoreCase(title))||
                (parts[1].equalsIgnoreCase(artist)&&parts[0].equalsIgnoreCase(title)));
    }
    /** -1 sin letra sincronizada, 0 si se debe evitar el solapamiento. */
    static int firstMs(String text,int offset,long duration){
        return firstMs(text,offset,duration,"","");
    }
    static int firstMs(String text,int offset,long duration,String artist,String title){
        if(text==null||text.isEmpty()||text.length()>512*1024)return -1;
        long first=Long.MAX_VALUE,delta=0;
        boolean unsafe=false;
        if(text.charAt(0)=='\ufeff')text=text.substring(1);
        for(String row:text.split("[\\r\\n]")){
            String line=row.trim();
            Matcher meta=OFFSET.matcher(line);
            if(meta.find()){
                try{delta=Math.min(3600000,Math.max(-3600000,Long.parseLong(meta.group(1))));}
                catch(NumberFormatException ex){return 0;}
                line=line.substring(meta.end()).trim();
            }
            if(line.isEmpty()||META.matcher(line).find())continue;
            Matcher tag=LINE.matcher(line);
            int at=0;
            long origin=-1,earliest=Long.MAX_VALUE;
            while(tag.region(at,line.length()).lookingAt()){
                long t=time(tag);
                if(origin<0)origin=t;
                earliest=Math.min(earliest,t);
                at=tag.end();
            }
            String body=line.substring(at).trim();
            Matcher word=body.indexOf('<')>=0?WORD.matcher(body):null;
            String plain=word==null?body:word.replaceAll("");
            if(!vocalText(plain)||(origin<6000&&heading(plain,artist,title)))continue;
            long voice=origin;
            if(word!=null){
                // Con líneas repetidas se desplaza la marca de la primera
                // palabra respecto de la primera marca de verso escrita.
                word.reset();
                at=0;
                while(word.find()){
                    if(LETTER.matcher(body).region(at,word.start()).find())break;
                    voice=time(word);
                    at=word.end();
                }
            }
            if(voice<0){if(first==Long.MAX_VALUE)unsafe=true;continue;}
            first=Math.min(first,voice+(origin<0?0:earliest-origin));
        }
        if(first==Long.MAX_VALUE)return -1;
        long when=first-delta-Math.max(-30000,Math.min(30000,offset));
        if(unsafe||when<=0||when>=86400000||(duration>0&&when>=duration))return 0;
        return (int)when;
    }
}
