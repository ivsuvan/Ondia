package es.ivsu.ondia;
import android.content.Context;
import android.net.nsd.*;
import android.os.*;
import java.net.InetAddress;
import org.json.JSONArray;

public class DiscoveryProbe implements CastSender.Listener{
    JSONArray rows;
    int errors;
    public void onDevices(JSONArray visible){assert Looper.myLooper()==Looper.getMainLooper();rows=visible;}
    public void onError(String msg){assert Looper.myLooper()==Looper.getMainLooper();errors++;}
    public void onConnected(InetAddress a,InetAddress b){throw new AssertionError();}
    public void onStatus(String s,long t,String reason){throw new AssertionError();}
    void run(int api)throws Exception{
        Build.VERSION.SDK_INT=api;
        Context app=new Context();
        NsdManager nsd=app.nsd;
        CastSender sender=new CastSender(app,this);
        assert rows==null;
        sender.scan();assert rows.length()==0;
        NsdManager.DiscoveryListener discovery=nsd.discovery;
        NsdServiceInfo wrong=new NsdServiceInfo("impresora","192.168.2.3");
        wrong.type="_ipp._tcp.";discovery.onServiceFound(wrong);assert nsd.current==null;
        NsdServiceInfo speaker=new NsdServiceInfo("salón","192.168.2.7");
        speaker.type="._googlecast._tcp.";
        Thread other=new Thread(()->discovery.onServiceFound(speaker));
        other.start();other.join();assert nsd.current==null;
        Handler.pump();assert nsd.current==speaker;
        NsdServiceInfo bedroom=new NsdServiceInfo("dormitorio","10.2.5.11");
        discovery.onServiceFound(speaker);discovery.onServiceFound(bedroom);
        assert nsd.current==speaker;
        nsd.complete(true);assert nsd.current==bedroom&&rows.length()==1;
        assert rows.getJSONObject(0).getString("name").equals("Altavoz salón");
        String id=rows.getJSONObject(0).getString("id");
        assert rows.getJSONObject(0).length()==2&&!id.contains("192.168.");
        discovery.onServiceLost(bedroom);nsd.complete(true);assert rows.length()==1;
        for(String ip:new String[]{"127.0.0.1","0.0.0.0","224.0.0.1","192.0.2.1","::1","fe80::1","2001:db8::3"}){
            discovery.onServiceFound(new NsdServiceInfo("fuera-"+ip,ip));
            nsd.complete(true);assert rows.length()==1;
        }
        NsdServiceInfo forbidden=new NsdServiceInfo("puerto","192.168.1.1");forbidden.port=80;
        discovery.onServiceFound(forbidden);nsd.complete(true);assert rows.length()==1;
        NsdServiceInfo alt=new NsdServiceInfo("patio","fd00::2");
        discovery.onServiceFound(alt);nsd.complete(false);
        Handler.tick(350);nsd.complete(true);assert rows.length()==2;
        discovery.onServiceLost(alt);assert rows.length()==1;
        if(api>=34){
            discovery.onServiceFound(new NsdServiceInfo("sin zona","fe80::2","192.168.1.2"));
            nsd.complete(true);assert rows.length()==2;
        }
        sender.stopScan();assert nsd.discovery==null;
        int n=rows.length();discovery.onServiceLost(speaker);assert rows.length()==n;
        sender.connect("inventado");assert errors==1;
        if(api>=33){
            sender.connect(id);
            for(int i=0;i<100&&errors<2;i++){Thread.sleep(10);Handler.pump();}
            assert speaker.net.attempted&&errors==2;
        }
        sender.scan();assert rows.length()==0;
        nsd.discovery.onServiceFound(speaker);
        NsdManager.ResolveListener pending=nsd.resolution;
        sender.stopScan();pending.onServiceResolved(speaker);assert rows.length()==0;
        nsd.fail=true;int before=errors;sender.scan();assert errors==before+1;
        sender.release();sender.release();sender.scan();sender.connect("other");assert errors==before+1;
        System.out.println("OK NSD simulado API "+api+" · nombre, LAN, duplicados, reintentos, bajas, red elegida y cierre");
    }
    public static void main(String[] args)throws Exception{
        for(int api:new int[]{26,32,33,34,35,36})new DiscoveryProbe().run(api);
    }
}
