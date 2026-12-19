package es.ivsu.ondia;

import java.io.*;
import java.net.*;
import java.security.cert.*;
import java.util.concurrent.*;
import javax.net.ssl.*;

public class CastProbe implements CastSession.Events{
    static int port;
    static final CastWire.ReceiverTrust trust=new CastWire.ReceiverTrust();
    final BlockingQueue<String> records=new LinkedBlockingQueue<>();
    final CastSession session=new CastSession(this);
    static final String first="http://127.0.0.1:42000/audio/";
    static final InetAddress loop=InetAddress.getLoopbackAddress();
    static void check(boolean good){if(!good)throw new AssertionError();}
    public void connected(CastSession owner,InetAddress remote,InetAddress local){
        check(owner==session&&remote.isLoopbackAddress()&&local.isLoopbackAddress());
        records.add("connected");
    }
    public void status(CastSession owner,long revision,String state,long position,String reason){
        if(revision==owner.revision())records.add(state+" "+position+" "+reason);
    }
    public void error(CastSession owner,String message){records.add("error "+message);}
    final BlockingQueue<Integer> volumes=new LinkedBlockingQueue<>();
    public void volume(CastSession owner,int percent){volumes.add(percent);}
    void level(int n)throws Exception{check(Integer.valueOf(n).equals(volumes.poll(2,TimeUnit.SECONDS)));}
    void next(String expected)throws Exception{
        String event=records.poll(expected.equals("error El receptor")?19000:5000,TimeUnit.MILLISECONDS);
        if(event==null||!event.startsWith(expected))throw new AssertionError("Esperado "+expected+" recibido "+event);
    }
    void start()throws Exception{
        session.start(raw->{raw.connect(new InetSocketAddress("127.0.0.1",port),2000);return trust.open(raw);});
    }
    void load(int n){
        session.load(first+n,"audio/mpeg","Café con té","Música 🎸",12345,180000,n!=3);
    }
    void close()throws Exception{
        session.disconnect();
        String event=records.poll(175,TimeUnit.MILLISECONDS);
        if(event!=null)throw new AssertionError("Evento tras cierre "+event);
    }
    void test(String scenario)throws Exception{
        start();
        if(scenario.equals("launchFailed")){next("error Este dispositivo");close();return;}
        next("connected");
        switch(scenario){
            case "normal":
                load(1);session.play(false);session.seek(42135);
                next("BUFFERING 12345");next("PLAYING 12345");next("PLAYING 42135");next("PAUSED 42135");
                session.play(true);next("PLAYING 42135");next("PLAYING 44385");
                load(2);next("BUFFERING 12345");next("PLAYING 12345");next("IDLE 180000 FINISHED");
                load(3);next("BUFFERING 12345");next("PAUSED 12345");break;
            case "join":break;
            case "loadError":load(1);next("error El receptor no pudo abrir");break;
            case "closed":case "appGone":next("error El receptor cerró");break;
            case "invalid":session.load("http://example.invalid/song","audio/mpeg","A","B",0,0,true);next("error No se ha podido preparar");break;
            case "timeout":next("error El receptor");break;
            case "cancelled":load(1);next("BUFFERING");next("PLAYING");next("IDLE 12345 CANCELLED");break;
            case "startup":
                load(1);next("BUFFERING 12345");next("PLAYING 12345");break;
            case "paused":
                load(1);next("BUFFERING");next("PAUSED 12345");next("PAUSED 12345");
                session.play(true);next("PLAYING 12345");break;
            case "volume":
                level(37);session.volume(-1);session.volume(101);
                session.volume(62);level(62);
                level(-1);session.volume(82);level(34);
                level(-1);session.volume(75);level(34);break;
            case "remote":case "replacement":
                load(1);next("BUFFERING");next("PLAYING");next("IDLE 12345 INTERRUPTED");break;
            case "legacy":
                level(-1);session.volume(70);break;
            case "network":load(1);next("error El receptor no pudo descargar");break;
            case "broken":next("error Se perdió");break;
        }
        close();
    }
    static void safeUrls()throws Exception{
        check(CastSession.safeUrl(first+1,loop));
        InetAddress ula=InetAddress.getByName("fd00::21");
        String full="http://["+ula.getHostAddress()+"]:42000/audio";
        check(CastSession.safeUrl(full,ula));
        check(CastSession.sameSource(full,"http://[fd00::21]:42000/audio",ula));
        check(!CastSession.sameSource(full,"http://[fd00::22]:42000/audio",ula));
        check(!CastSession.sameSource(full,"http://[fd00::21]:42000/other",ula));
        check(!CastSession.sameSource(full,"http://[fd00::21]:42001/audio",ula));
        for(String url:new String[]{null,"","not a URL","http://user@127.0.0.1:42000/audio",
                "https://127.0.0.1:42000/audio","http://127.0.0.1:42000@other:42000/song","file:///sdcard/audio",
                "http://127.0.0.1:80/secret","http://127.0.0.1:90000/foo","http://10.0.0.1:43000/file",
                "http://127.0.0.1:42000/","http://127.0.0.1:42000/audio#credentials","http://127.0.0.1:41000/x?key=secret"})
            check(!CastSession.safeUrl(url,loop));
    }
    static void cert(String filename)throws Exception{
        try(InputStream data=new FileInputStream(filename)){
            X509Certificate c=(X509Certificate)CertificateFactory.getInstance("X.509").generateCertificate(data);
            try{trust.checkServerTrusted(new X509Certificate[]{c},"RSA");throw new AssertionError("Se aceptó un cambio de certificado");}
            catch(CertificateException expected){}
        }
    }
    static void parser()throws Exception{
        for(byte[] value:new byte[][]{{},{1},{0,0,0,0},{0,1,0,1},{0,0,0,1,0},{0,0,0,1,10},
                {0,0,0,2,18,30},{0,0,0,5,18,-1,-1,-1,-1},{0,0,0,4,18,0,18,0}}){
            try{CastWire.read(new DataInputStream(new ByteArrayInputStream(value)));throw new AssertionError("Trama no rechazada");}
            catch(IOException expected){}
        }
    }
    public static void main(String[] args)throws Exception{
        port=Integer.parseInt(args[0]);safeUrls();parser();
        SSLContext system=SSLContext.getDefault();
        for(String scenario:new String[]{"normal","join","loadError","closed","invalid","timeout","cancelled","appGone","launchFailed","startup","paused","volume","remote","replacement","legacy","network","broken"}){
            CastProbe probe=new CastProbe();
            try{probe.test(scenario);}finally{probe.session.disconnect();}
            System.out.println("OK emisor local "+scenario);
        }
        cert(args[1]);check(system==SSLContext.getDefault());
        try(InputStream leaf=new FileInputStream(args[2]);InputStream ca=new FileInputStream(args[3])){
            CertificateFactory factory=CertificateFactory.getInstance("X.509");
            X509Certificate local=(X509Certificate)factory.generateCertificate(leaf),root=(X509Certificate)factory.generateCertificate(ca);
            CastWire.ReceiverTrust alternate=new CastWire.ReceiverTrust();
            alternate.checkServerTrusted(new X509Certificate[]{local,root},"RSA");
            alternate.checkServerTrusted(new X509Certificate[]{local},"RSA");
            System.out.println("OK receptor con CA interna con y sin raíz enviada");
        }
        System.out.println("OK URL local, tramas truncadas o enormes, certificado cambiado, TLS general intacto.");
    }
}
