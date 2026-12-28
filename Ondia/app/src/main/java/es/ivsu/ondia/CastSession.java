package es.ivsu.ondia;

import java.io.*;
import java.net.*;
import java.util.UUID;
import java.util.ArrayDeque;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicLong;
import javax.net.ssl.SSLSocket;
import javax.net.ssl.SSLHandshakeException;
import org.json.JSONArray;
import org.json.JSONObject;

/** Una conexión, un lector TLS y una cola serie para todos los envíos y cambios de estado. */
final class CastSession {
    interface Connector { SSLSocket open(Socket raw)throws Exception; }
    interface Events {
        void connected(CastSession owner,InetAddress remote,InetAddress local);
        void status(CastSession owner,long revision,String state,long position,String reason);
        void error(CastSession owner,String message);
        default void volume(CastSession owner,int percent){}
    }
    private interface Job { void run()throws Exception; }
    private static final String PREFIX="urn:x-cast:com.google.cast.";
    private static final String HEART=PREFIX+"tp.heartbeat",LINK=PREFIX+"tp.connection",
            RECEIVER=PREFIX+"receiver",MEDIA=PREFIX+"media",DEFAULT_APP="CC1AD845";
    private static final String DEVICE="receiver-0",SENDER="sender-0";
    private final String client="client-"+UUID.randomUUID();
    private final Events events;
    private final ScheduledExecutorService serial=Executors.newSingleThreadScheduledExecutor(
            r->new Thread(r,"Ondia Cast · control"));
    private final AtomicLong revision=new AtomicLong();
    private final Socket raw=new Socket(Proxy.NO_PROXY);
    private volatile boolean closing;
    private volatile int loadError;
    int loadError(){return loadError;}
    private DataOutputStream out;
    private InetAddress local;
    private String transport="",sessionId="",url="",state="";
    private int seq,launchId,loadId,lastReply,confirmApp;
    private static final long VOICE_LOAD_MS=8000;
    private final ArrayDeque<String> retiredUrls=new ArrayDeque<>();
    private final ArrayDeque<Integer> mediaPolls=new ArrayDeque<>();
    private boolean connected,appClosed,canAdjust,muted,live,voice;
    private int volume=-1,level=-1;
    private long nextReceiverPoll,readyFallback,missingSince;
    private long mediaId=-1,previousMediaId=-1,pendingMediaId=-1;
    private long mediaRevision,lastPosition,pendingSeek=-1;
    private Boolean pendingPlay;
    private long lastPing,lastPong,lastStatus,nextPoll,deadline,bufferSince;

    static boolean handles(String namespace){
        return HEART.equals(namespace)||LINK.equals(namespace)||RECEIVER.equals(namespace)||MEDIA.equals(namespace);
    }
    CastSession(Events events){this.events=events;}
    long revision(){return revision.get();}
    private static long now(){return System.nanoTime()/1000000L;}

    void start(Connector connector){
        new Thread(()->{
            String error="No se pudo conectar al receptor. Comprueba la red wifi.";
            try(SSLSocket tls=connector.open(raw)){
                DataInputStream input=new DataInputStream(new BufferedInputStream(tls.getInputStream()));
                DataOutputStream output=new DataOutputStream(new BufferedOutputStream(tls.getOutputStream()));
                InetAddress source=tls.getLocalAddress();
                submit(()->{
                    local=source;out=output;
                    lastPong=now();deadline=lastPong+24000;
                    send(DEVICE,LINK,link());
                    send(DEVICE,RECEIVER,request("GET_STATUS"));nextReceiverPoll=now()+1500;
                    serial.scheduleWithFixedDelay(()->run(this::tick),0,500,TimeUnit.MILLISECONDS);
                });
                error="Se perdió la conexión con el receptor.";
                Semaphore pending=new Semaphore(48);
                while(!closing){
                    CastWire msg=CastWire.read(input);
                    if(msg==null)continue;
                    if(!pending.tryAcquire())throw new ProtocolException();
                    submit(()->{try{receive(msg);}finally{pending.release();}});
                }
            }catch(SocketTimeoutException e){error="El receptor no responde. Comprueba la red wifi.";}
            catch(SSLHandshakeException e){error="No se pudo verificar el certificado del receptor Cast.";}
            catch(Exception ignored){}
            finally{
                try{raw.close();}catch(IOException ignored){}
                final String reason=error;
                submit(()->finish(reason));
            }
        },"Ondia Cast · receptor").start();
    }
    private void submit(Job job){
        if(closing)return;
        try{serial.execute(()->run(job));}catch(RejectedExecutionException ignored){}
    }
    private void run(Job job){
        if(closing)return;
        try{job.run();}catch(Exception e){finish("Se perdió la comunicación con el receptor Cast.");}
    }
    private static JSONObject json(Object... fields)throws Exception{
        JSONObject j=new JSONObject();
        for(int i=0;i<fields.length;i+=2)j.put((String)fields[i],fields[i+1]);
        return j;
    }
    private JSONObject request(String action)throws Exception{
        return json("type",action,"requestId",++seq);
    }
    private void send(String to,String namespace,JSONObject msg)throws IOException{
        CastWire.write(out,DEVICE.equals(to)?SENDER:client,to,namespace,msg);
    }
    private JSONObject link()throws Exception{
        // Plataforma Android, conexión local y emisor propio (sin declararse SDK de Google).
        return json("type","CONNECT","origin",new JSONObject(),"userAgent","Ondia/Android",
                "connType",0,"senderInfo",json("sdkType",0,"platform",1,"connectionType",1));
    }
    private JSONObject mediaRequest(String action)throws Exception{
        JSONObject msg=request(action);
        if(!sessionId.isEmpty())msg.put("sessionId",sessionId);
        return msg;
    }
    private void tick()throws Exception{
        long t=now();
        if(t-lastPong>15500){finish("El receptor Cast dejó de responder.");return;}
        if(loadId!=0&&mediaRevision!=revision())return;
        if(deadline>0&&t>=deadline){
            if(voice&&loadId!=0){
                if(lastPong>deadline-VOICE_LOAD_MS&&missingSince==0&&!appClosed){
                    idle("ERROR");return;
                }
            }else{
                finish(!connected?"No se pudo abrir el reproductor Cast.":"El receptor no ha podido cargar la canción.");
                return;
            }
        }
        if(t-lastPing>=5000||lastPing==0){send(DEVICE,HEART,json("type","PING"));lastPing=t;}
        // Entre LAUNCH y la activación real puede haber varios RECEIVER_STATUS.
        if(transport.isEmpty()){
            if(t>=nextReceiverPoll){
                send(DEVICE,RECEIVER,request("GET_STATUS"));nextReceiverPoll=t+1500;
            }
            return;
        }
        if(missingSince>0&&t-missingSince>=750){
            if(confirmApp!=0&&t-missingSince>4500){finish("No se pudo confirmar la sesión de Cast.");return;}
            if(confirmApp==0){send(DEVICE,RECEIVER,request("GET_STATUS"));confirmApp=seq;}
        }
        // Algunos receptores antiguos no responden en el canal multimedia sin un LOAD.
        if(!connected&&t>=readyFallback&&missingSince==0)ready();
        if(loadId==0)return;
        if(bufferSince!=0&&t-bufferSince>45000){finish("El receptor no recibe suficiente audio.");return;}
        if(mediaId>=0&&t-lastStatus>16000){finish("El receptor ya no informa de la reproducción.");return;}
        if(t>=nextPoll){
            // Un sondeo sin mediaSessionId también identifica cambios de propietario
            // y ofrece el contenido completo cuando el primer estado llegó incompleto.
            send(transport,MEDIA,request("GET_STATUS"));
            if(mediaPolls.size()>=16)mediaPolls.removeFirst();
            mediaPolls.addLast(seq);
            nextPoll=t+("PAUSED".equals(state)?2000:1000);
        }
    }
    private void receive(CastWire msg)throws Exception{
        if(!"*".equals(msg.to)&&!SENDER.equals(msg.to)&&!client.equals(msg.to))return;
        String type=msg.body.optString("type");
        int id=msg.body.optInt("requestId");
        if(DEVICE.equals(msg.from)){
            if(HEART.equals(msg.namespace)){
                if("PING".equals(type))send(DEVICE,HEART,json("type","PONG"));
                if("PONG".equals(type))lastPong=now();
                return;
            }
            if(RECEIVER.equals(msg.namespace)){
                if("RECEIVER_STATUS".equals(type))receiver(msg.body);
                else if(("LAUNCH_ERROR".equals(type)||"INVALID_REQUEST".equals(type))&&transport.isEmpty()
                        &&(id==0||id==launchId||launchId==0)){
                    finish("Este dispositivo no ha podido abrir el reproductor Cast.");
                }
                return;
            }
        }else if(!msg.from.equals(transport)||transport.isEmpty())return;
        if(LINK.equals(msg.namespace)&&"CLOSE".equals(type)){
            if(DEVICE.equals(msg.from)){remoteClosed();return;}
            // Un cambio de aplicación cierra el canal anterior antes de anunciar
            // el siguiente. Verificar el receptor sin lanzar de nuevo la app.
            if(missingSince==0)missingSince=now();
            appClosed=true;
            return;
        }
        if(!MEDIA.equals(msg.namespace)||!transport.equals(msg.from))return;
        if(!connected){
            if(("MEDIA_STATUS".equals(type)||"INVALID_PLAYER_STATE".equals(type))&&missingSince==0)ready();
            return;
        }
        if(loadId==0||mediaRevision!=revision()||id>0&&id<loadId)return;
        if("MEDIA_STATUS".equals(type)){
            if(id>0&&id<lastReply)return;
            mediaStatus(msg.body.optJSONArray("status"),id);
        }else if(id==loadId||id==0&&mediaId<0&&(previousMediaId<0||voice)&&"LOAD_FAILED".equals(type)){
            if("LOAD_FAILED".equals(type)||"INVALID_REQUEST".equals(type)
                    ||"INVALID_PLAYER_STATE".equals(type)||"ERROR".equals(type)){
                int code=msg.body.optInt("detailedErrorCode",0);
                // Una voz puede usar un formato distinto del tema siguiente.
                // El receptor conserva el canal para recibir su próximo LOAD.
                if(voice){
                    if(id==0&&previousMediaId>=0&&msg.body.optLong("mediaSessionId",-1)==previousMediaId)return;
                    idle(code==102||code==104?"UNSUPPORTED":"ERROR");
                    return;
                }
                loadError=code;
                finish(loadFailure(loadError));
            }else if("LOAD_CANCELLED".equals(type)&&id==loadId)idle("CANCELLED");
        }
    }
    private static String loadFailure(int code){
        if(code==103)return "El receptor no pudo descargar el audio desde el móvil (Cast 103).";
        if(code==102||code==104)return "El receptor no admite el formato de esta canción (Cast "+code+").";
        return "El receptor no pudo abrir esta pista. Comprueba la red y el formato de audio.";
    }
    private void ready(){
        if(connected)return;
        connected=true;deadline=0;
        events.connected(this,raw.getInetAddress(),local);
        events.volume(this,volume);
    }
    private void remoteClosed(){
        if(loadId!=0&&mediaRevision==revision()){
            idle("INTERRUPTED");finish(null);
        }else finish("El receptor cerró la sesión de Cast.");
    }
    private static boolean offersMedia(JSONObject app){
        JSONArray list=app.optJSONArray("namespaces");
        if(list==null)return true; // Receptores antiguos que omiten la lista.
        for(int i=0;i<list.length();i++){
            JSONObject ns=list.optJSONObject(i);
            if(MEDIA.equals(ns==null?list.optString(i):ns.optString("name")))return true;
        }
        return false;
    }
    private void volumeStatus(JSONObject info){
        if(info==null)return; // Un aviso parcial puede actualizar solo la aplicación.
        if(info.has("controlType")){
            String type=info.optString("controlType");
            canAdjust="master".equalsIgnoreCase(type)||"attenuation".equalsIgnoreCase(type);
        }
        if(info.has("muted"))muted=info.optBoolean("muted",true);
        if(info.has("level")){
            double value=info.optDouble("level",-1);
            level=value>=0&&value<=1?(int)Math.round(value*100):-1;
        }
        // Algunos receptores desactivan el silencio si cambia el nivel.
        int next=canAdjust&&!muted?level:-1;
        if(volume==next)return;
        volume=next;
        if(connected)events.volume(this,volume);
    }
    void volume(int percent){
        if(percent<0||percent>100)return;
        submit(()->{
            if(connected&&volume>=0)
                send(DEVICE,RECEIVER,request("SET_VOLUME").put("volume",json("level",percent/100.)));
        });
    }
    private void receiver(JSONObject body)throws Exception{
        JSONObject status=body.optJSONObject("status");
        if(status==null)return;
        volumeStatus(status.optJSONObject("volume"));
        JSONArray apps=status.optJSONArray("applications");
        int id=body.optInt("requestId");
        // Los anuncios de volumen o espera pueden omitir todas las aplicaciones.
        if(apps==null&&!transport.isEmpty()&&(confirmApp==0||id!=confirmApp))return;
        JSONObject current=null;
        if(apps!=null)for(int i=0;i<apps.length();i++){
            JSONObject app=apps.optJSONObject(i);
            if(app!=null&&DEFAULT_APP.equalsIgnoreCase(app.optString("appId"))){current=app;break;}
        }
        if(current==null){
            if(!transport.isEmpty()){
                if(confirmApp!=0&&id==confirmApp){remoteClosed();return;}
                if(missingSince==0)missingSince=now();
            }else if(launchId==0){
                send(DEVICE,RECEIVER,request("LAUNCH").put("appId",DEFAULT_APP));
                launchId=seq;nextReceiverPoll=now()+1500;
            }
            return;
        }
        String target=current.optString("transportId",""),session=current.optString("sessionId","");
        if(target.isEmpty()||!offersMedia(current))return;
        if(target.length()>256||session.length()>256||DEVICE.equals(target)||"*".equals(target))
            throw new ProtocolException();
        boolean sameTarget=transport.equals(target);
        boolean sameSession=session.isEmpty()||sessionId.isEmpty()||session.equals(sessionId);
        if(connected&&!sameSession){remoteClosed();return;}
        if(appClosed&&sameTarget&&sameSession&&confirmApp!=0&&id==confirmApp){remoteClosed();return;}
        if(appClosed&&sameTarget&&sameSession)return;
        missingSince=0;confirmApp=0;appClosed=false;
        if(!session.isEmpty())sessionId=session;
        if(sameTarget&&sameSession)return;
        transport=target;
        send(transport,LINK,link());
        send(transport,MEDIA,request("GET_STATUS"));
        readyFallback=now()+1500;
    }
    // La URL siempre se refiere al proxy de esta misma interfaz, nunca a la biblioteca
    // de origen, una dirección introducida desde la interfaz o una clave del usuario.
    static boolean safeUrl(String value,InetAddress local){
        if(value==null||value.length()>1024||local==null)return false;
        try{
            URI u=new URI(value);
            return "http".equalsIgnoreCase(u.getScheme())&&localHost(u,local)
                    &&u.getPort()>=1024&&u.getPort()<65536&&u.getRawUserInfo()==null
                    &&u.getRawQuery()==null&&u.getRawFragment()==null&&u.getRawPath()!=null&&u.getRawPath().length()>1;
        }catch(URISyntaxException e){return false;}
    }
    private static String label(String s){
        return s==null?"":s.substring(0,Math.min(s.length(),512));
    }
    void load(String source,String mime,String title,String artist,long position,long duration,boolean autoplay){
        load(source,mime,title,artist,position,duration,autoplay,false,false);
    }
    void loadVoice(String source,String mime,String title,String artist,long position,long duration,boolean autoplay){
        load(source,mime,title,artist,position,duration,autoplay,false,true);
    }
    void loadLive(String source,String mime,String title,String artist,boolean autoplay){
        load(source,mime,title,artist,0,0,autoplay,true,false);
    }
    private void load(String source,String mime,String title,String artist,long position,long duration,
                      boolean autoplay,boolean broadcast,boolean narration){
        long next=revision.incrementAndGet();
        submit(()->{
            if(next!=revision())return;
            if(transport.isEmpty()||!safeUrl(source,local)){
                finish("No se ha podido preparar el audio en tu red local.");return;
            }
            live=broadcast;voice=narration;
            JSONObject info=json("metadataType",3,"title",label(title),"artist",label(artist));
            JSONObject media=json("contentId",source,"contentUrl",source,"contentType",label(mime),
                    "streamType",live?"LIVE":"BUFFERED","metadata",info);
            if(!live&&duration>0)media.put("duration",duration/1000.);
            if(mediaId>=0)previousMediaId=mediaId;
            if(!url.isEmpty()){
                if(retiredUrls.size()>=4)retiredUrls.removeFirst();
                retiredUrls.addLast(url);
            }
            mediaRevision=next;mediaId=pendingMediaId=-1;state="";url=source;lastPosition=Math.max(0,position);
            pendingSeek=-1;pendingPlay=null;bufferSince=0;mediaPolls.clear();
            JSONObject msg=mediaRequest("LOAD").put("media",media)
                    .put("autoplay",autoplay).put("repeatMode","REPEAT_OFF").put("customData",new JSONObject());
            // Una emisora siempre arranca en el directo. El reloj de la
            // canción pertenece a la mesa del móvil, incluso al adelantar.
            if(!live)msg.put("currentTime",lastPosition/1000.);
            loadId=seq;lastReply=seq;deadline=now()+(voice?VOICE_LOAD_MS:25000);nextPoll=now()+2000;
            send(transport,MEDIA,msg);
        });
    }
    // Un receptor puede volver a serializar una dirección IPv6 en forma comprimida.
    // Sólo se interpretan literales numéricos. Nunca se resuelve un nombre por DNS.
    private static boolean localHost(URI u,InetAddress local){
        if(!(local instanceof Inet6Address))return local.getHostAddress().equals(u.getHost());
        String host=u.getHost();
        if(host==null)return false;
        if(host.startsWith("[")&&host.endsWith("]"))host=host.substring(1,host.length()-1);
        if(host.indexOf(':')<0||host.length()>39||!host.matches("[0-9a-fA-F:]+"))return false;
        try{return local.equals(InetAddress.getByName(host));}catch(UnknownHostException e){return false;}
    }
    static boolean sameSource(String expected,String actual,InetAddress local){
        if(expected.equals(actual))return true;
        if(!(local instanceof Inet6Address)||!safeUrl(actual,local))return false;
        try{
            URI a=new URI(expected),b=new URI(actual);
            return a.getPort()==b.getPort()&&a.getRawPath().equals(b.getRawPath());
        }catch(URISyntaxException e){return false;}
    }
    private boolean retired(String content,String source){
        for(String old:retiredUrls)
            if(sameSource(old,content,local)||sameSource(old,source,local))return true;
        return false;
    }
    private void mediaStatus(JSONArray rows,int id)throws Exception{
        // Antes de cargar, al hacer seek y durante el búfer puede no haber todavía
        // un reproductor activo. Un estado vacío nunca significa «cancelado».
        if(rows==null||rows.length()==0)return;
        boolean polled=mediaPolls.removeFirstOccurrence(id);
        boolean different=false,matching=false;
        for(int i=0;i<rows.length();i++){
            JSONObject row=rows.optJSONObject(i);
            if(row==null)continue;
            long sid=row.optLong("mediaSessionId",-1);
            JSONObject media=row.optJSONObject("media");
            String content=media==null?"":media.optString("contentId","");
            String source=media==null?"":media.optString("contentUrl","");
            boolean ours=sameSource(url,content,local)||sameSource(url,source,local);
            if(!ours&&(!content.isEmpty()||!source.isEmpty())){
                if(!retired(content,source))different=true;
                continue;
            }
            if(sid<0||mediaId>=0&&mediaId!=sid)continue;
            // Un salto puede provocar un IDLE/INTERRUPTED de la sesión anterior.
            // No adoptamos una sesión por un aviso anónimo que no identifica la pista.
            if(mediaId<0&&!ours&&sid==previousMediaId&&sid!=pendingMediaId)continue;
            if(mediaId<0&&id!=loadId&&!ours&&sid!=pendingMediaId)continue;
            matching=true;
            String next=row.optString("playerState"),reason=row.optString("idleReason","");
            JSONObject ext=row.optJSONObject("extendedStatus");
            if("LOADING".equals(next)||"IDLE".equals(next)&&reason.isEmpty()&&(row.optInt("loadingItemId")>0
                    ||ext!=null&&"LOADING".equals(ext.optString("playerState"))))next="BUFFERING";
            if(!live&&mediaId<0&&"BUFFERING".equals(next)){
                pendingMediaId=sid;
                if(!next.equals(state)){
                    state=next;nextPoll=now()+1000;
                    events.status(this,mediaRevision,state,lastPosition,"");
                }
                continue;
            }
            if("IDLE".equals(next)){
                if(!"FINISHED".equals(reason)&&!"CANCELLED".equals(reason)
                        &&!"INTERRUPTED".equals(reason)&&!"ERROR".equals(reason)){
                    if(mediaId<0&&(ours||id==loadId))pendingMediaId=sid;
                    continue;
                }
                if(mediaId<0&&!ours&&sid!=pendingMediaId&&"FINISHED".equals(reason))continue;
                if(voice&&"ERROR".equals(reason)){
                    int code=row.optInt("detailedErrorCode",0);
                    if(code==102||code==104)reason="UNSUPPORTED";
                }
            }else if(!"PLAYING".equals(next)&&!"BUFFERING".equals(next)&&!"PAUSED".equals(next))continue;
            lastStatus=now();
            if(mediaId<0)nextPoll=lastStatus+1000;
            mediaId=sid;if(id<=seq)lastReply=Math.max(lastReply,id);deadline=0;
            if("BUFFERING".equals(next)){if(bufferSince==0)bufferSince=lastStatus;}else bufferSince=0;
            double seconds=row.optDouble("currentTime",-1);
            boolean hasTime=seconds>=0&&Double.isFinite(seconds);
            if(hasTime)lastPosition=Math.round(seconds*1000);
            state=next;
            if("IDLE".equals(state)){idle(reason);return;}
            if(pendingSeek>=0){sendSeek(pendingSeek);pendingSeek=-1;}
            if(pendingPlay!=null){sendPlay(pendingPlay);pendingPlay=null;}
            events.status(this,mediaRevision,state,hasTime?lastPosition:-1,"");
            return;
        }
        // Un GET_STATUS propio puede verificar que otro emisor ha sustituido la
        // canción. Un anuncio espontáneo atrasado no es señal suficiente.
        if(polled&&different&&!matching&&(voice||mediaId>=0&&!"BUFFERING".equals(state)))idle("INTERRUPTED");
    }
    private void idle(String reason){
        if(mediaId>=0)previousMediaId=mediaId;
        loadId=0;mediaId=pendingMediaId=-1;deadline=0;
        events.status(this,mediaRevision,"IDLE",lastPosition,reason);
    }
    private void sendPlay(boolean play)throws Exception{
        send(transport,MEDIA,mediaRequest(play?"PLAY":"PAUSE").put("mediaSessionId",mediaId));
    }
    private void sendSeek(long ms)throws Exception{
        send(transport,MEDIA,mediaRequest("SEEK").put("mediaSessionId",mediaId).put("currentTime",ms/1000.));
    }
    void play(boolean play){
        long version=revision();
        submit(()->{if(loadId!=0&&version==mediaRevision){if(mediaId<0)pendingPlay=play;else sendPlay(play);}});
    }
    void seek(long position){
        long version=revision(),ms=Math.max(0,position);
        submit(()->{if(!live&&loadId!=0&&version==mediaRevision){if(mediaId<0)pendingSeek=ms;else sendSeek(ms);}});
    }
    void disconnect(){submit(()->finish(null));}
    private void finish(String failure){
        if(closing)return;
        closing=true;
        if(failure==null&&out!=null)try{
            // Parar sólo la sesión que corresponde a nuestra última URL.
            if(mediaId>=0)send(transport,MEDIA,mediaRequest("STOP").put("mediaSessionId",mediaId));
            if(!transport.isEmpty())send(transport,LINK,json("type","CLOSE"));
            send(DEVICE,LINK,json("type","CLOSE"));
        }catch(Exception ignored){}
        try{raw.close();}catch(IOException ignored){}
        serial.shutdownNow();
        if(failure!=null)events.error(this,failure);
    }
}
