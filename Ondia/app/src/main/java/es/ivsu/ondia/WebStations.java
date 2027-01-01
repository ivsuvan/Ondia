package es.ivsu.ondia;

import java.io.*;
import java.net.*;
import java.nio.charset.StandardCharsets;
import java.util.Locale;
import org.json.*;
import static es.ivsu.ondia.CollectionStore.put;

final class WebStations {
    static final int PAGE_SIZE=50;
    static boolean valid(String value){
        try{
            URI u=new URI(value);
            return value.length()<2048&&u.getHost()!=null&&u.getUserInfo()==null&&"https".equalsIgnoreCase(u.getScheme());
        }catch(Exception e){return false;}
    }
    static JSONObject countries(){
        Locale es=new Locale("es");
        JSONObject names=new JSONObject();
        for(String code:Locale.getISOCountries())put(names,code,new Locale("",code).getDisplayCountry(es));
        return names;
    }
    static String parameters(JSONObject cmd)throws IOException{
        String name=cmd.optString("query").trim();
        String country=cmd.optString("country").trim().toUpperCase(Locale.ROOT);
        String genre=cmd.optString("genre").trim();
        int offset=cmd.optInt("offset",0);
        if(name.length()>120||genre.length()>64||(!country.isEmpty()&&!country.matches("[A-Z]{2}"))||offset<0||offset>100000)
            throw new IllegalArgumentException();
        StringBuilder p=new StringBuilder("hidebroken=true&is_https=true&order=clickcount&reverse=true");
        if(!country.isEmpty())p.append("&countrycode=").append(country);
        if(!genre.isEmpty())p.append("&tag=").append(URLEncoder.encode(genre,"UTF-8"));
        if(!name.isEmpty())p.append("&name=").append(URLEncoder.encode(name,"UTF-8"));
        return p.append("&limit=").append(PAGE_SIZE).append("&offset=").append(offset).toString();
    }
    private static String text(JSONObject row,String key){
        return row.isNull(key)?"":row.optString(key).trim();
    }
    static void parse(JSONArray all,JSONObject result)throws JSONException{
        JSONArray rows=new JSONArray();
        for(int i=0;i<all.length();i++){
            JSONObject t=all.optJSONObject(i);
            if(t==null)continue;
            String url=text(t,"url_resolved");
            if(!valid(url))url=text(t,"url");
            String name=text(t,"name");
            if(!valid(url)||name.isEmpty())continue;
            String country=text(t,"countrycode").toUpperCase(Locale.ROOT);
            String codec=text(t,"codec");
            String tags=text(t,"tags");
            if(tags.length()>256)tags=tags.substring(0,256);
            rows.put(new JSONObject().put("name",name).put("url",url)
                .put("country",country).put("codec",codec).put("bitrate",t.optInt("bitrate"))
                .put("tags",tags).put("info",country+" · "+codec));
        }
        put(result,"rows",rows);
        put(result,"next",all.length()>=PAGE_SIZE?all.length():0);
    }
    static JSONObject search(JSONObject cmd){
        JSONObject result=new JSONObject();put(result,"request",cmd.optString("request"));
        String params;
        try{params=parameters(cmd);}
        catch(Exception invalid){put(result,"error","Revisa los filtros de búsqueda.");return result;}
        for(String host:new String[]{"de1","fi1","all"}){
            if(Thread.currentThread().isInterrupted())return result;
            HttpURLConnection c=null;
            try{
                c=(HttpURLConnection)new URL("https://"+host+".api.radio-browser.info/json/stations/search?"+params).openConnection();
                c.setConnectTimeout(4200);c.setReadTimeout(5500);
                c.setRequestProperty("User-Agent","Ondia/2.4.10 Android");c.setRequestProperty("Accept","application/json");
                ByteArrayOutputStream body=new ByteArrayOutputStream();
                try(InputStream in=c.getInputStream()){
                    byte[] buf=new byte[8192];int n;
                    while((n=in.read(buf))!=-1){
                        if(Thread.currentThread().isInterrupted())return result;
                        if(body.size()+n>1000000)throw new IOException();
                        body.write(buf,0,n);
                    }
                }
                parse(new JSONArray(new String(body.toByteArray(),StandardCharsets.UTF_8)),result);
                return result;
            }catch(Exception ignored){}finally{if(c!=null)c.disconnect();}
        }
        put(result,"error","No se pudo consultar el directorio. Comprueba tu conexión a internet.");return result;
    }
}
