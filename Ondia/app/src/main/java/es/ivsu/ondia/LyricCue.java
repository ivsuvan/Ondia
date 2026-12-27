package es.ivsu.ondia;

import java.util.Arrays;
import java.util.TreeMap;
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
        return firstMs(text,offset,duration,artist,title,null);
    }

    /** Para transiciones externas. Solo se recuerdan tiempos, nunca los versos.
     * El orden en el fichero LRC no tiene por qué ser el orden de escucha. */
    static final class Ending {
        private final TreeMap<Long,Long> lines=new TreeMap<>();
        private long shift;
        private boolean incomplete;

        private void add(long at,long begin,String body,String plain,Matcher word){
            if(lines.size()>=4096){incomplete=true;return;}
            // Un instante LRC marca el comienzo. Reservar la última frase
            // completa, incluso si es mucho más larga que las anteriores.
            long tail=Math.max(5100,1800L+plain.length()*155L);
            if(word!=null){
                word.reset();
                long last=-1;
                int index=0;
                while(word.find()){
                    last=time(word);
                    index=word.end();
                }
                if(last>=begin && last-begin<=30000){
                    // Algunas letras incluyen una marca explícita después
                    // de la última palabra. Las demás solo dan su ataque.
                    String finalText=body.substring(index).trim();
                    tail=last-begin+(finalText.isEmpty()?950L:Math.max(3000,finalText.length()*200L));
                    tail=Math.max(2400,tail);
                }
            }
            Long old=lines.get(at);
            lines.put(at,Math.max(old==null?0:old,tail));
        }
        boolean reliable(long duration){
            return !incomplete && duration>0 && lines.size()>=3 &&
                    lines.lastKey()-lines.firstKey()>=8000 && lines.lastKey()-shift<=duration+1800;
        }
        long lastMs(long duration){
            if(!reliable(duration))return -1;
            long last=lines.lastKey(),start=last-shift;
            // Una transcripción que acaba mucho antes que la canción puede
            // estar cortada, aunque sus primeros versos sean correctos.
            if(start<duration*0.55 || duration-start>45000)return -1;
            long[] gaps=new long[5];
            int n=0;
            long later=last;
            for(long earlier:lines.descendingKeySet()){
                long gap=later-earlier;
                if(gap>=1000 && gap<=12000)gaps[n++]=gap;
                if(n==gaps.length)break;
                later=earlier;
            }
            Arrays.sort(gaps,0,n);
            long tail=Math.max(lines.get(last),n==0?0:gaps[n/2]+1100);
            long end=start+tail;
            return end>=duration-750?duration:end;
        }
    }

    static int firstMs(String text,int offset,long duration,String artist,String title,Ending ending){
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
            long origin=-1,earliest=Long.MAX_VALUE,latest=-1;
            while(tag.region(at,line.length()).lookingAt()){
                long t=time(tag);
                if(origin<0)origin=t;
                earliest=Math.min(earliest,t);
                latest=Math.max(latest,t);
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
            if(voice<0){
                if(first==Long.MAX_VALUE)unsafe=true;
                if(ending!=null)ending.incomplete=true;
                continue;
            }
            if(ending!=null)ending.add(voice+(origin<0?0:latest-origin),voice,body,plain,word);
            first=Math.min(first,voice+(origin<0?0:earliest-origin));
        }
        if(first==Long.MAX_VALUE)return -1;
        long shift=delta+Math.max(-30000,Math.min(30000,offset));
        if(ending!=null)ending.shift=shift;
        long when=first-shift;
        if(unsafe||when<=0||when>=86400000||(duration>0&&when>=duration))return 0;
        return (int)when;
    }
}
