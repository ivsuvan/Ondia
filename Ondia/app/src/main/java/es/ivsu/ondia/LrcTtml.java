package es.ivsu.ondia;

import java.io.StringReader;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import javax.xml.parsers.SAXParserFactory;
import org.xml.sax.Attributes;
import org.xml.sax.InputSource;
import org.xml.sax.SAXException;
import org.xml.sax.helpers.DefaultHandler;

/** Convierte el TTML de Unison a LRC mejorado. No se carga contenido externo. */
final class LrcTtml extends DefaultHandler {
    private static final Pattern CLOCK=Pattern.compile("(?:(?:(\\d{1,2}):)?(\\d{1,4}):)?(\\d{1,8}(?:[.,]\\d{1,6})?)(ms|s)?");
    private final StringBuilder output=new StringBuilder();
    private final StringBuilder line=new StringBuilder();
    private int start=-1,body=-1,depth,skip,paragraph,count,declared=-1,latest;
    private boolean text;

    static String decode(String xml,int duration) {
        if(xml==null || xml.isEmpty() || xml.length()>Lyrics.LIMIT ||
                xml.contains("<!DOCTYPE") || xml.contains("<!ENTITY"))return "";
        try {
            SAXParserFactory factory=SAXParserFactory.newInstance();
            factory.setNamespaceAware(true);
            factory.setValidating(false);
            LrcTtml reader=new LrcTtml();
            factory.newSAXParser().parse(new InputSource(new StringReader(xml)),reader);
            if(duration>0 && ((reader.declared>0 && Math.abs(reader.declared-duration)>3000) ||
                    reader.latest>duration+3000))return "";
            return reader.output.toString().trim();
        }catch(Exception invalid){return "";}
    }

    private static int ms(String value) {
        if(value==null)return -1;
        Matcher m=CLOCK.matcher(value.trim());
        if(!m.matches())return -1;
        int hours=m.group(1)==null?0:Integer.parseInt(m.group(1));
        int minutes=m.group(2)==null?0:Integer.parseInt(m.group(2));
        double seconds=Double.parseDouble(m.group(3).replace(',','.'));
        if(m.group(2)!=null && (seconds>=60 || m.group(4)!=null))return -1;
        if("ms".equals(m.group(4)))seconds/=1000;
        double result=(hours*3600+minutes*60+seconds)*1000;
        return result>86400000?-1:(int)Math.round(result);
    }

    private static String stamp(int time){
        return String.format(Locale.ROOT,"%02d:%02d.%03d",time/60000,(time/1000)%60,time%1000);
    }

    @Override public InputSource resolveEntity(String pub,String sys)throws SAXException {
        throw new SAXException("Entidad externa no admitida.");
    }
    @Override public void startElement(String uri,String local,String name,Attributes a)throws SAXException {
        if(++depth>64 || Thread.currentThread().isInterrupted())throw new SAXException("Documento descartado.");
        if(skip!=0)return;
        if("body".equals(local)){
            body=depth;declared=ms(a.getValue("dur"));return;
        }
        if(body<0)return;
        if("metadata".equals(local)||"translation".equals(local)||"transliteration".equals(local)){
            skip=depth;return;
        }
        int begin=ms(a.getValue("begin"));
        if("p".equals(local)){
            if(paragraph!=0 || ++count>5000)throw new SAXException("Párrafo no válido.");
            paragraph=depth;
            line.setLength(0);text=false;start=begin;
        }else if(paragraph!=0){
            if("br".equals(local)){line.append(' ');return;}
            if("span".equals(local) && begin>=0){
                if(start<0)start=begin;
                latest=Math.max(latest,begin);
                line.append('<').append(stamp(begin)).append('>');
            }
        }
        if(line.length()>Lyrics.LIMIT)throw new SAXException("Verso demasiado largo.");
    }
    @Override public void characters(char[] chars,int from,int len){
        if(paragraph==0 || skip!=0)return;
        for(int i=from;i<from+len;i++){
            char ch=chars[i];
            if(Character.isWhitespace(ch)){
                if(line.length()>0 && line.charAt(line.length()-1)!=' ')line.append(' ');
            }else{
                line.append(ch);text=true;
            }
        }
    }
    @Override public void endElement(String uri,String local,String name)throws SAXException {
        if(skip==depth)skip=0;
        if(paragraph==depth){
            if(text){
                if(start>=0){
                    output.append('[').append(stamp(start)).append(']');
                    latest=Math.max(latest,start);
                }
                output.append(line.toString().trim()).append('\n');
                if(output.length()>Lyrics.LIMIT)throw new SAXException("Letra demasiado larga.");
            }
            paragraph=0;
        }
        if(body==depth)body=-1;
        depth--;
    }
}
