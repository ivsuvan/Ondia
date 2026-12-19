package es.ivsu.ondia;

import java.io.*;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.MessageDigest;
import java.security.cert.CertificateException;
import java.security.cert.X509Certificate;
import java.net.Socket;
import java.net.ProtocolException;
import javax.net.ssl.*;
import org.json.JSONException;
import org.json.JSONObject;

/** Canal Cast V2. No registra proveedores ni modifica las conexiones TLS del resto de Ondia. */
final class CastWire {
    private static final int LIMIT=65536;
    final String from,to,namespace;
    final JSONObject body;

    private CastWire(String from,String to,String namespace,JSONObject body){
        this.from=from;this.to=to;this.namespace=namespace;this.body=body;
    }

    /** Los receptores Cast presentan un certificado local de corta duración.
     * La primera elección en una LAN de confianza fija su huella en memoria. */
    static final class ReceiverTrust implements X509TrustManager {
        private byte[] fingerprint;
        private long expires;
        @Override public X509Certificate[] getAcceptedIssuers(){return new X509Certificate[0];}
        @Override public void checkClientTrusted(X509Certificate[] chain,String algorithm)throws CertificateException{
            throw new CertificateException("Solo se acepta un receptor");
        }
        @Override public synchronized void checkServerTrusted(X509Certificate[] chain,String algorithm)throws CertificateException{
            if(chain==null||chain.length==0)throw new CertificateException("Falta el certificado de Cast");
            X509Certificate leaf=chain[0];
            try{
                // Algunos televisores entregan una cadena de su CA privada y
                // otros omiten la raíz. La identidad seleccionada se fija en la hoja.
                for(int i=0;i<chain.length;i++){
                    X509Certificate cert=chain[i];
                    cert.checkValidity();
                    if(i+1<chain.length)cert.verify(chain[i+1].getPublicKey());
                    else if(cert.getIssuerX500Principal().equals(cert.getSubjectX500Principal()))
                        cert.verify(cert.getPublicKey());
                }
                byte[] value=MessageDigest.getInstance("SHA-256").digest(leaf.getEncoded());
                if(fingerprint!=null&&System.currentTimeMillis()<expires&&!MessageDigest.isEqual(fingerprint,value))
                    throw new CertificateException("Ha cambiado el certificado de Cast");
                fingerprint=value;
                expires=leaf.getNotAfter().getTime();
            }catch(GeneralSecurityException e){throw new CertificateException("Certificado de Cast no válido",e);}
        }
        SSLSocket open(Socket peer)throws GeneralSecurityException,IOException{
            SSLContext ctx=SSLContext.getInstance("TLS");
            ctx.init(null,new TrustManager[]{this},null);
            SSLSocket tls=(SSLSocket)ctx.getSocketFactory().createSocket(peer,
                    peer.getInetAddress().getHostAddress(),peer.getPort(),true);
            tls.setSoTimeout(6500);
            tls.startHandshake();
            tls.setSoTimeout(16000);
            return tls;
        }
    }

    // CastMessage (protobuf): versión 0, origen, destino, espacio, tipo STRING, JSON UTF-8.
    private static void bytes(ByteArrayOutputStream buf,int field,String value){
        byte[] data=value.getBytes(StandardCharsets.UTF_8);
        buf.write((field<<3)|2);
        int n=data.length;
        while(n>=128){buf.write((n&127)|128);n>>>=7;}
        buf.write(n);
        buf.write(data,0,data.length);
    }
    static void write(DataOutputStream out,String from,String to,String namespace,JSONObject body)throws IOException{
        ByteArrayOutputStream buf=new ByteArrayOutputStream(256);
        buf.write(8);buf.write(0);
        bytes(buf,2,from);bytes(buf,3,to);bytes(buf,4,namespace);
        buf.write(40);buf.write(0);
        bytes(buf,6,body.toString());
        if(buf.size()>LIMIT)throw new ProtocolException();
        out.writeInt(buf.size());buf.writeTo(out);out.flush();
    }
    private static int varint(ByteArrayInputStream in)throws IOException{
        int value=0;
        for(int i=0;i<=28;i+=7){
            int b=in.read();
            if(b<0||(i==28&&b>7))throw new ProtocolException();
            value|=(b&127)<<i;
            if(b<128)return value;
        }
        throw new ProtocolException();
    }
    static CastWire read(DataInputStream in)throws IOException,JSONException{
        int size=in.readInt();
        if(size<1||size>LIMIT)throw new ProtocolException();
        byte[] frame=new byte[size];in.readFully(frame);
        ByteArrayInputStream data=new ByteArrayInputStream(frame);
        String[] text=new String[7];
        int version=-1,kind=-1;
        while(data.available()>0){
            int tag=varint(data),field=tag>>>3,wire=tag&7;
            if(field==0)throw new ProtocolException();
            if(wire==0){
                int value=varint(data);
                if(field==1)version=value;
                if(field==5)kind=value;
                continue;
            }
            int len=wire==2?varint(data):wire==5?4:wire==1?8:-1;
            if(len<0||len>data.available())throw new ProtocolException();
            if(wire==2&&(field==2||field==3||field==4||field==6)){
                if(text[field]!=null)throw new ProtocolException();
                text[field]=new String(frame,size-data.available(),len,StandardCharsets.UTF_8);
            }
            data.skip(len);
        }
        if(version!=0||kind!=0||text[2]==null||text[3]==null||text[4]==null||text[6]==null)return null;
        // Hay canales auxiliares que transmiten texto sin JSON en el mismo socket.
        if(!CastSession.handles(text[4]))return null;
        return new CastWire(text[2],text[3],text[4],new JSONObject(text[6]));
    }
}
