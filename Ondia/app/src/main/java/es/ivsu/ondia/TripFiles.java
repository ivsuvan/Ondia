package es.ivsu.ondia;

import android.content.Context;
import android.content.SharedPreferences;
import android.content.res.AssetFileDescriptor;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.media.MediaExtractor;
import android.media.MediaFormat;
import android.media.MediaMetadataRetriever;
import android.net.Uri;
import android.os.CancellationSignal;

import org.json.JSONObject;

import java.io.*;
import java.net.HttpURLConnection;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import static es.ivsu.ondia.CollectionStore.put;

/** Materializa canciones en el directorio privado de una sesión. El manifiesto
 * solo contiene nombres relativos. La uri de reproducción se construye al abrirlo. */
final class TripFiles {
    private static final long FREE=64L*1024*1024;
    private static final int BUFFER=64*1024, ART_LIMIT=8*1024*1024;
    private static final String BROKEN="No se pudo leer la canción completa de la sesión.";
    private final Context app;
    private final String address,token;
    private final SubsonicClient server;
    private final LyricSync sync;
    private final Catalog catalog;
    private final SharedPreferences prefs;
    private final CancellationSignal signal=new CancellationSignal();
    private volatile boolean cancelled;
    private volatile SubsonicReader current;
    private volatile InputStream local;
    private Thread worker;

    TripFiles(Context context,String address,String token,SubsonicClient client){
        app=context.getApplicationContext();
        this.address=address;this.token=token;
        // La cancelación de un viaje no debe cortar la reproducción en directo.
        server=client==null?null:client.copy();
        sync=LyricSync.shared(app);
        catalog=new Catalog(app);
        prefs=app.getSharedPreferences("lyrics",Context.MODE_PRIVATE);
    }

    static final class NoSpace extends IOException {
        NoSpace(){super("Falta espacio en el móvil para guardar la sesión. Prueba con menos horas.");}
    }

    void cancel(){
        synchronized(this){
            if(cancelled)return;
            cancelled=true;
            if(worker!=null)worker.interrupt();
        }
        SubsonicReader read=current;
        if(read!=null)read.close();
        if(server!=null)server.cancel();
        InputStream input=local;
        new Thread(()->{
            try{signal.cancel();}catch(RuntimeException ignored){}
            if(input!=null)try{input.close();}catch(Exception ignored){}
        },"ondia-cierre-viaje").start();
    }

    private static void interrupted() throws InterruptedIOException {
        if(Thread.currentThread().isInterrupted())throw new InterruptedIOException("Preparación cancelada.");
    }
    private void check() throws InterruptedIOException {
        if(cancelled)throw new InterruptedIOException("Preparación cancelada.");
        interrupted();
    }
    static void space(File dir,long count)throws NoSpace {
        if(dir.getUsableSpace()-FREE<Math.max(1,count))throw new NoSpace();
    }

    /** Copia secuencial acotada en memoria. Si el servidor cambia el tamaño de
     * la respuesta o corta el rango, no confirmar el archivo incompleto. */
    static long copy(File target,InputStream input,SubsonicReader reader,long length)throws IOException {
        File dir=target.getParentFile();
        interrupted();
        if(reader!=null)length=reader.size();
        space(dir,length);
        if(!target.createNewFile())throw new IOException(BROKEN);
        boolean done=false;
        try{
            byte[] buf=new byte[BUFFER];
            long count=0,next=0;
            try(FileOutputStream output=new FileOutputStream(target)){
                while(true){
                    interrupted();
                    int n=reader!=null?reader.readAt(count,buf,0,buf.length):input.read(buf);
                    if(n<0)break;
                    if(n==0||length>=0 && n>length-count)throw new IOException(BROKEN);
                    if(count+n>next){
                        long window=length<0?1024*1024:Math.min(1024*1024,length-count);
                        space(dir,window);
                        next=count+window;
                    }
                    output.write(buf,0,n);
                    count+=n;
                }
                interrupted();
                if(reader!=null)length=reader.knownSize();
                if(count==0 || (length>=0 && count!=length))throw new IOException(BROKEN);
                output.getFD().sync();
            }
            if(target.length()!=count)throw new IOException(BROKEN);
            done=true;
            return count;
        }catch(IOException error){
            interrupted();
            space(dir,1);
            throw error;
        }finally{
            if(!done)target.delete();
        }
    }

    static SubsonicReader.Source source(JSONObject original,String address,String token,SubsonicClient server)throws IOException {
        String src=original.optString("src"),id=original.optString("id");
        if("subsonic".equals(src) && server!=null && server.matches(original)){
            final String key=original.optString("subId");
            return new SubsonicReader.Source(){
                @Override public HttpURLConnection open()throws IOException {
                    return server.open("stream","id",key,"format","raw");
                }
                @Override public void send(HttpURLConnection c)throws IOException {server.send(c);}
            };
        }
        if("remote".equals(src) && address!=null && token!=null){
            final String path=original.optString("stream");
            if(path.matches("/v1/audio/[a-zA-Z0-9_-]{1,128}") &&
                    id.equals("r"+Integer.toHexString(address.hashCode())+"_"+path.substring("/v1/audio/".length())))
                return ()->Net.connect(address,token,path);
        }
        throw new IOException("Vuelve a enlazar el servidor de música.");
    }

    private long audio(JSONObject original,File target)throws IOException {
        String src=original.optString("src"),id=original.optString("id");
        if("local".equals(src)||"demo".equals(src)){
            boolean demo="demo".equals(src);
            Uri uri=Uri.parse(original.optString("uri"));
            if(demo?!id.matches("d[123]"):!"content".equals(uri.getScheme()))throw new IOException(BROKEN);
            try(AssetFileDescriptor fd=demo?app.getAssets().openFd("demo/"+id.substring(1)+".mp3"):
                    app.getContentResolver().openAssetFileDescriptor(uri,"r",signal)){
                if(fd==null)throw new IOException(BROKEN);
                long length=fd.getLength();
                try(InputStream input=fd.createInputStream()){
                    local=input;check();
                    return copy(target,input,null,length);
                }finally{local=null;}
            }
        }
        // El mismo lector que usa Subsonic en directo, sin la caché temporal
        // para saltos. Valida rangos, tipo y errores JSON de Nextcloud.
        try(SubsonicReader reader=new SubsonicReader(source(original,address,token,server),null)){
            current=reader;check();
            return copy(target,null,reader,-1);
        }finally{current=null;}
    }

    private static int duration(File audio)throws IOException {
        // Verificar la pista que se ha descargado. La duración del catálogo
        // puede ser cero, estar redondeada o pertenecer a otra edición.
        try(FileInputStream in=new FileInputStream(audio)){
            MediaExtractor extractor=new MediaExtractor();
            try{
                extractor.setDataSource(in.getFD());
                for(int i=0;i<extractor.getTrackCount();i++){
                    MediaFormat format=extractor.getTrackFormat(i);
                    String type=format.getString(MediaFormat.KEY_MIME);
                    if(type==null||!type.startsWith("audio/"))continue;
                    long ms=format.containsKey(MediaFormat.KEY_DURATION)?format.getLong(MediaFormat.KEY_DURATION)/1000:0;
                    if(ms>0 && ms<=Integer.MAX_VALUE)return (int)ms;
                }
            }finally{extractor.release();}
        }catch(IOException|RuntimeException ignored){/* Segunda lectura con el lector de metadatos. */}
        try(FileInputStream in=new FileInputStream(audio)){
            MediaMetadataRetriever metadata=new MediaMetadataRetriever();
            try{
                metadata.setDataSource(in.getFD());
                String has=metadata.extractMetadata(MediaMetadataRetriever.METADATA_KEY_HAS_AUDIO);
                int ms=Integer.parseInt(metadata.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION));
                if("yes".equalsIgnoreCase(has)&&ms>0)return ms;
            }finally{try{metadata.release();}catch(Exception ignored){}}
        }catch(RuntimeException ignored){}
        throw new IOException(BROKEN);
    }

    private byte[] artwork(JSONObject original,File audio){
        try{
            if("demo".equals(original.optString("src"))){
                BitmapFactory.Options opts=new BitmapFactory.Options();opts.inSampleSize=2;
                try(InputStream in=app.getAssets().open("demo/covers.png")){
                    Bitmap sheet=BitmapFactory.decodeStream(in,null,opts);
                    if(sheet==null)return null;
                    Bitmap tile=null;
                    try{
                        int side=sheet.getHeight();
                        tile=Bitmap.createBitmap(sheet,(original.optString("id").charAt(1)-'1')*side,0,side,side);
                        ByteArrayOutputStream data=new ByteArrayOutputStream();
                        return tile.compress(Bitmap.CompressFormat.JPEG,89,data)?data.toByteArray():null;
                    }finally{if(tile!=null && tile!=sheet)tile.recycle();sheet.recycle();}
                }
            }
            byte[] cached=catalog.art(original,address,token,server);
            if(cached!=null || "local".equals(original.optString("src")))return cached;
            check();
            try(FileInputStream in=new FileInputStream(audio)){
                MediaMetadataRetriever metadata=new MediaMetadataRetriever();
                try{
                    metadata.setDataSource(in.getFD());
                    return Catalog.jpeg(metadata.getEmbeddedPicture());
                }finally{try{metadata.release();}catch(Exception ignored){}}
            }
        }catch(Exception|OutOfMemoryError badCover){return null;}
    }

    static JSONObject prefer(JSONObject candidate,JSONObject fallback){
        if(candidate==null||candidate.optString("text").isEmpty())return fallback;
        if(fallback==null || fallback.optString("text").isEmpty())return candidate;
        if(candidate.optBoolean("custom") || Lyrics.timed(candidate.optString("text")))return candidate;
        return Lyrics.timed(fallback.optString("text"))?fallback:candidate;
    }

    private JSONObject lookup(JSONObject original,File audio,int duration)throws IOException {
        String src=original.optString("src");
        JSONObject mine=sync.files.custom(original);
        if(mine!=null&&!mine.optString("text").isEmpty()){
            String id=original.optString("id");
            if(prefs.getBoolean("online-"+id,false))put(mine,"source",prefs.getString("provider-"+id,"LRCLIB"));
            return mine;
        }
        LyricSyncStore.Entry row=sync.cached(original);
        JSONObject best=row==null?null:row.cached();
        if(best!=null && Lyrics.timed(best.optString("text")) && !"local".equals(src))return best;
        check();
        JSONObject origin="subsonic".equals(src)?
            sync.files.fromSubsonic(original,server):sync.files.origin(original,address,token);
        best=prefer(origin,best);
        if(best!=null && Lyrics.timed(best.optString("text")))return best;
        check();
        // La copia íntegra del servidor puede incluir un LRC ausente en la API.
        if(!"local".equals(src)){
            try(InputStream input=new BufferedInputStream(new FileInputStream(audio))){
                String embedded=Lyrics.clean(LyricTags.read(input));
                best=prefer(Lyrics.answer(original,embedded,"Incluida en la canción",false,""),best);
            }catch(Exception noTags){/* Conservamos la mejor letra anterior. */}
        }
        if(best!=null && Lyrics.timed(best.optString("text")))return best;
        boolean plain=best!=null&&!best.optString("text").isEmpty();
        // El ajuste de privacidad y las eliminaciones manuales también se
        // respetan al crear una sesión. No transmitir datos de la cuenta.
        if("demo".equals(src) || row!=null && row.quality==LyricSyncStore.REMOVED || !sync.canFetch())return best;
        check();
        try{
            LrcLookup.Result hit=LrcLookup.find(original,duration,plain);
            String text=Lyrics.clean(hit.text);
            if(!plain||Lyrics.timed(text))return Lyrics.answer(original,text,hit.source,false,"");
        }catch(Exception missing){check();}
        return best;
    }

    static JSONObject metadata(JSONObject original,int index,long size,int duration,Pulse.Result measured){
        JSONObject item=new JSONObject();
        for(String field:new String[]{"id","artist","title","album","genre","trackNumber"})
            if(!original.isNull(field))put(item,field,original.opt(field));
        put(item,"src","local");put(item,"tripAudio","m"+index+".audio");
        put(item,"audioBytes",size);put(item,"duration",duration);
        put(item,"hasLyrics",false);put(item,"timedLyrics",false);
        if(measured!=null){
            put(item,"gainDb",RadioMix.music(measured.gain));
            if(!measured.label.isEmpty())put(item,"pulse",measured.label);
        }
        put(item,"introMs",measured==null?-1:measured.cue);
        return item;
    }

    private static void save(File file,byte[] data)throws IOException {
        space(file.getParentFile(),data.length);
        try(FileOutputStream out=new FileOutputStream(file)){
            out.write(data);out.getFD().sync();
        }
    }

    JSONObject prepare(JSONObject original,File dir,int index)throws IOException {
        synchronized(this){
            check();
            if(worker!=null || index<0 || original==null || original.optString("id").isEmpty())throw new IOException(BROKEN);
            worker=Thread.currentThread();
        }
        File audio=new File(dir,"m"+index+".audio"),poster=new File(dir,"m"+index+".jpg"),lrc=new File(dir,"m"+index+".lrc");
        boolean started=false,done=false;
        try{
            if(!dir.isDirectory() || audio.exists() || poster.exists() || lrc.exists())throw new IOException(BROKEN);
            started=true;
            long bytes=audio(original,audio);
            check();
            int ms=duration(audio);
            Pulse.Result measured=Pulse.measureFile(app,audio,ms);
            check();
            JSONObject item=metadata(original,index,bytes,ms,measured);
            byte[] cover=artwork(original,audio);
            check();
            if(cover!=null && cover.length>0 && cover.length<=ART_LIMIT){
                save(poster,cover);
                put(item,"tripArt",poster.getName());
            }
            JSONObject lyrics;
            try{lyrics=lookup(original,audio,ms);}
            catch(RuntimeException unavailable){lyrics=null;}
            check();
            if(lyrics!=null && !lyrics.optString("text").isEmpty()){
                String text=lyrics.optString("text");
                save(lrc,text.getBytes(StandardCharsets.UTF_8));
                put(item,"tripLyrics",lrc.getName());
                put(item,"lyricsSource",lyrics.optString("source","Letra sin conexión"));
                put(item,"hasLyrics",true);put(item,"timedLyrics",Lyrics.timed(text));
                int offset=prefs.getInt("offset-"+item.optString("id"),0);
                int cue=LyricCue.firstMs(text,offset,ms,item.optString("artist").trim(),item.optString("title").trim());
                put(item,"introMs",RadioMix.earliest(item.optInt("introMs",-1),cue));
            }
            check();
            done=true;
            return item;
        }catch(NoSpace noSpace){throw noSpace;}
        catch(Exception failure){
            check();
            space(dir,1);
            throw new IOException(BROKEN); // Nunca incluir URL, rutas ni credenciales.
        }finally{
            if(started && !done){audio.delete();poster.delete();lrc.delete();}
            synchronized(this){worker=null;}
        }
    }

    private static File checked(File dir,String name)throws IOException {
        File file=new File(dir,name);
        if(!file.getCanonicalFile().equals(new File(dir.getCanonicalFile(),name)))throw new IOException(BROKEN);
        return file;
    }

    static JSONObject restore(File dir,JSONObject item)throws IOException {
        String name=item.optString("tripAudio");
        if(!name.matches("m[0-9]{1,10}\\.audio") || item.optInt("duration")<=0)throw new IOException(BROKEN);
        File audio=checked(dir,name);
        if(!audio.isFile() || audio.length()<=0 || audio.length()!=item.optLong("audioBytes"))throw new IOException(BROKEN);
        JSONObject restored=CollectionStore.parse(item.toString());
        String prefix=name.substring(0,name.length()-6);
        for(String field:new String[]{"tripArt","tripLyrics"}){
            String expected=prefix+("tripArt".equals(field)?".jpg":".lrc");
            if(item.has(field) && !expected.equals(item.optString(field)))throw new IOException(BROKEN);
        }
        put(restored,"src","local");
        try{put(restored,"uri",new URI("file","",audio.getAbsolutePath(),null).toASCIIString());}
        catch(Exception error){throw new IOException(BROKEN);}
        return restored;
    }

    /** Las lecturas de reproducción solo admiten vecinos de la pista comprobada. */
    private static File sibling(JSONObject item,String suffix)throws IOException {
        File audio;
        try{audio=new File(URI.create(item.optString("uri")));}
        catch(Exception error){throw new IOException(BROKEN);}
        String name=audio.getName();
        if(!name.matches("m[0-9]{1,10}\\.audio")||!name.equals(item.optString("tripAudio")))throw new IOException(BROKEN);
        return checked(audio.getParentFile(),name.substring(0,name.length()-6)+suffix);
    }

    static File edited(JSONObject item){
        try{return sibling(item,".edit");}
        catch(IOException bad){throw new IllegalArgumentException(BROKEN);}
    }

    static byte[] cover(JSONObject item){
        if(!item.has("tripArt"))return null;
        try{return Net.read(new FileInputStream(sibling(item,".jpg")),ART_LIMIT);}
        catch(Exception missing){return null;}
    }

    static JSONObject lyrics(JSONObject item){
        if(item.has("tripLyrics")){
            try{
                String text=Lyrics.decode(Net.read(new FileInputStream(sibling(item,".lrc")),Lyrics.LIMIT));
                return Lyrics.answer(item,text,item.optString("lyricsSource","Letra sin conexión"),false,"");
            }catch(Exception unreadable){return Lyrics.answer(item,"","",false,"No se pudo abrir la letra de esta sesión.");}
        }
        return Lyrics.answer(item,"","",false,"");
    }
}
