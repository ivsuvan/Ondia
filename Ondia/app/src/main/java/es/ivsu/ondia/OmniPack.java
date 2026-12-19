package es.ivsu.ondia;

import java.io.*;
import java.net.URL;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;
import java.security.*;
import java.util.Locale;
import javax.net.ssl.HttpsURLConnection;

/** Los dos ficheros están fijados a una revisión de Serveurperso/OmniVoice-GGUF.
 * Solo se activan después de comprobar ambos. Las descargas conservan el avance. */
final class OmniPack {
    static final String REV="017094167b5c9ed565a5076ac9b3b93c5ecf5c73";
    static final String BASE="https://huggingface.co/Serveurperso/OmniVoice-GGUF/resolve/"+REV+"/";
    static final String[] NAMES={OmniRuntime.LM,OmniRuntime.CODEC};
    static final long[] SIZES={656395008L,734300704L};
    static final String[] SHA={"2882d887921798aea13d45236556bdf8012842ab6f8cd2690943eead6289f298",
        "83820c6316da023076af7c1d06de5e38dcd09ae9f42203675bf8b3bd9a58e330"};
    static final long TOTAL=SIZES[0]+SIZES[1];
    static final String INVALID="El modelo no supera la comprobación de integridad. Vuelve a descargarlo.";
    final File root;
    final File marker;
    OmniPack(File dir){root=dir;marker=new File(root,"ready-"+REV);}
    interface Progress{void report(int percent);}
    private File file(int n){return new File(root,NAMES[n]);}
    private File partial(int n){return new File(root,NAMES[n]+".part");}
    boolean ready(){
        return marker.isFile() && file(0).length()==SIZES[0] && file(1).length()==SIZES[1];
    }
    long saved(){
        long bytes=0;
        for(int i=0;i<2;i++)bytes+=Math.min(SIZES[i],Math.max(file(i).length(),partial(i).length()));
        return bytes;
    }
    private static void check() throws InterruptedIOException{
        if(Thread.currentThread().isInterrupted())throw new InterruptedIOException("Pausa en la descarga.");
    }
    private void secureDir()throws IOException {
        if(Files.isSymbolicLink(root.toPath()) || (!root.isDirectory() && !root.mkdirs()))
            throw new IOException("No se pudo crear el directorio de OmniVoice.");
        for(int i=0;i<2;i++)if(Files.isSymbolicLink(file(i).toPath()) || Files.isSymbolicLink(partial(i).toPath()))
            throw new IOException(INVALID);
    }
    static boolean digest(File f,int i)throws IOException {
        if(!f.isFile() || f.length()!=SIZES[i] || Files.isSymbolicLink(f.toPath()))return false;
        MessageDigest md;
        try{md=MessageDigest.getInstance("SHA-256");}
        catch(NoSuchAlgorithmException e){throw new IOException(INVALID);}
        try(InputStream in=new FileInputStream(f)){
            byte[] buf=new byte[131072]; int n;
            while((n=in.read(buf))!=-1){check();md.update(buf,0,n);}
        }
        byte[] hash=md.digest();
        for(int k=0;k<32;k++)if((hash[k]&255)!=Integer.parseInt(SHA[i].substring(k*2,k*2+2),16))return false;
        return true;
    }
    private String stamp(){
        return root.getAbsolutePath()+":"+file(0).lastModified()+":"+file(1).lastModified()+":"+marker.lastModified();
    }
    // Dentro de la carpeta de la app, fuera de las copias de seguridad.
    private static volatile String validated="";
    void verify()throws IOException {
        secureDir();
        if(!ready())throw new IOException("Descarga primero OmniVoice.");
        String key=stamp();
        if(key.equals(validated))return;
        for(int i=0;i<2;i++)if(!digest(file(i),i)){
            Files.deleteIfExists(marker.toPath());
            throw new IOException(INVALID);
        }
        validated=key;
    }
    void install(Progress p)throws IOException{
        secureDir();
        Files.deleteIfExists(marker.toPath());validated="";
        long free=root.getUsableSpace();
        if(free>0 && free<TOTAL-saved()+100000000L)throw new IOException("Libera al menos 1,5 GB para instalar OmniVoice.");
        for(int i=0;i<2;i++) {
            check();
            File f=file(i),temp=partial(i);
            if(digest(f,i))continue;
            Files.deleteIfExists(f.toPath());
            if(temp.length()>SIZES[i])Files.delete(temp.toPath());
            if(temp.length()!=SIZES[i])transfer(i,temp,p);
            if(!digest(temp,i)){
                Files.deleteIfExists(temp.toPath());
                throw new IOException(INVALID);
            }
            Files.move(temp.toPath(),f.toPath(),StandardCopyOption.ATOMIC_MOVE);
        }
        check();
        if(!marker.createNewFile() || !ready())throw new IOException("No se pudo activar OmniVoice.");
        validated=stamp();
        p.report(100);
    }
    static boolean allowed(URL u){
        String h=u.getHost().toLowerCase(Locale.ROOT);
        return "https".equals(u.getProtocol()) && (u.getPort()<0 || u.getPort()==443)
            && u.getUserInfo()==null && (h.equals("huggingface.co")||h.endsWith(".huggingface.co")||h.endsWith(".hf.co"));
    }
    private void transfer(int i,File temp,Progress p)throws IOException{
        URL url=new URL(BASE+NAMES[i]);
        long offset=temp.length();
        for(int hop=0;hop<6;hop++) {
            check();
            if(!allowed(url))throw new IOException("El enlace de descarga no pertenece al proveedor del modelo.");
            HttpsURLConnection http=(HttpsURLConnection)url.openConnection();
            try{
                http.setConnectTimeout(15000);http.setReadTimeout(30000);
                http.setInstanceFollowRedirects(false);http.setUseCaches(false);
                http.setRequestProperty("Accept-Encoding","identity");
                if(offset>0)http.setRequestProperty("Range","bytes="+offset+"-");
                int code=http.getResponseCode();
                if(code==301 || code==302 || code==303 || code==307 || code==308){
                    String next=http.getHeaderField("Location");
                    if(next==null)throw new IOException("Falta un enlace de descarga.");
                    url=new URL(url,next);continue;
                }
                if(code==416 && offset>0){offset=0;url=new URL(BASE+NAMES[i]);continue;}
                if(code==200)offset=0;
                else if(code==206){
                    String expected="bytes "+offset+"-"+(SIZES[i]-1)+"/"+SIZES[i];
                    if(!expected.equalsIgnoreCase(http.getHeaderField("Content-Range")))throw new IOException(INVALID);
                }else throw new IOException("No se pudo descargar OmniVoice. Código HTTP "+code+".");
                long length=http.getContentLengthLong();
                if(length>=0 && length!=SIZES[i]-offset)throw new IOException(INVALID);
                try(InputStream in=http.getInputStream();FileOutputStream out=new FileOutputStream(temp,offset!=0)){
                    byte[] buf=new byte[131072];
                    int last=-1,n;
                    while((n=in.read(buf))!=-1){
                        check();offset+=n;
                        if(offset>SIZES[i])throw new IOException(INVALID);
                        out.write(buf,0,n);
                        int current=(int)(99*((i==0?0:SIZES[0])+offset)/TOTAL);
                        if(last!=current){last=current;p.report(current);}
                    }
                    if(offset!=SIZES[i])throw new IOException("Descarga incompleta. Puedes continuar más tarde.");
                    out.getFD().sync();
                }
                return;
            }finally{http.disconnect();}
        }
        throw new IOException("No se pudo resolver el enlace del modelo.");
    }
    void remove()throws IOException {
        secureDir();
        validated="";
        Files.deleteIfExists(marker.toPath());
        for(int i=0;i<2;i++){
            Files.deleteIfExists(file(i).toPath());Files.deleteIfExists(partial(i).toPath());
        }
    }
}
