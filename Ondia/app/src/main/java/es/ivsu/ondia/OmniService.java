package es.ivsu.ondia;

import android.app.Service;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.ServiceConnection;
import android.os.*;
import java.io.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicLong;

/**
 * El DJ sigue reproduciendo aunque Android recupere la memoria del proceso :voz.
 * El canal privado de Binder transporta metadatos y un descriptor, nunca el WAV.
 */
public final class OmniService extends Service {
    private static final int RUN=1, STOP=2;
    private static final AtomicLong ids=new AtomicLong(System.nanoTime());
    private static final String FAILED="OmniVoice no ha podido generar este audio. Prueba con un texto corto.";
    private final ExecutorService queue=Executors.newSingleThreadExecutor();
    private Future<?> current;
    private long active;
    private Messenger endpoint;

    static File root(Context c){return new File(c.getNoBackupFilesDir(),"omnivoice");}
    @Override public IBinder onBind(Intent intent){
        if(endpoint==null)endpoint=new Messenger(new Handler(getMainLooper(),this::accept));
        return endpoint.getBinder();
    }
    private boolean accept(Message m){
        if(m.sendingUid!=android.os.Process.myUid())return true;
        Bundle b=m.getData();
        long id=b.getLong("id");
        if(m.what==STOP && id==active && current!=null)current.cancel(true);
        if(m.what!=RUN || m.replyTo==null)return true;
        Messenger reply=m.replyTo;
        String line=b.getString("line",""),voice=b.getString("voice","");
        float pace=b.getFloat("pace",1);
        // Solo una operación a la vez. No se pisan dos cargas de 1,4 GB.
        if(current!=null)current.cancel(true);
        active=id;
        current=queue.submit(()->{
            android.os.Process.setThreadPriority(android.os.Process.THREAD_PRIORITY_BACKGROUND);
            Message done=Message.obtain();
            done.what=RUN;
            try{
                File root=root(this);
                if(!new OmniPack(root).ready())throw new IOException(FAILED);
                OmniReference ref="propia".equals(voice)?OmniReference.load(root):
                        "luna".equals(voice)?OmniReference.read(getAssets().open("voces/luna.pcm")):null;
                byte[] audio=OmniRuntime.speak(root,line,voice,pace,
                        ref==null?null:ref.samples,ref==null?null:ref.transcript);
                if(Thread.currentThread().isInterrupted())return;
                // El fichero deja de ser accesible por nombre antes de escribir.
                File file=File.createTempFile("ondia-omni-",".tmp",getCacheDir());
                try(ParcelFileDescriptor fd=ParcelFileDescriptor.open(file,ParcelFileDescriptor.MODE_READ_ONLY)){
                    try(OutputStream stream=new FileOutputStream(file)){
                        if(!file.delete())throw new IOException(FAILED);
                        stream.write(audio);
                    }
                    done.getData().putParcelable("audio",fd);
                    reply.send(done);
                } finally {file.delete();}
                return;
            }catch(IOException|RuntimeException|LinkageError|OutOfMemoryError|RemoteException ignored){}
            if(!Thread.currentThread().isInterrupted())try{reply.send(Message.obtain());}catch(RemoteException ignored){}
        });
        return true;
    }
    @Override public void onDestroy(){
        if(current!=null)current.cancel(true);
        queue.shutdownNow();
        super.onDestroy();
    }
    private static final class Connection implements ServiceConnection {
        final CountDownLatch connected=new CountDownLatch(1), done=new CountDownLatch(1);
        volatile Messenger endpoint;
        ParcelFileDescriptor fd;
        boolean closed;
        @Override public void onServiceConnected(ComponentName name,IBinder service){
            endpoint=new Messenger(service);connected.countDown();
        }
        @Override public void onServiceDisconnected(ComponentName name){lost();}
        @Override public void onBindingDied(ComponentName name){lost();}
        @Override public void onNullBinding(ComponentName name){lost();}
        private void lost(){endpoint=null;connected.countDown();done.countDown();}
        synchronized boolean received(Message result){
            ParcelFileDescriptor audio=result.getData().getParcelable("audio");
            if(!closed)fd=audio;
            else if(audio!=null)try{audio.close();}catch(IOException ignored){}
            done.countDown();
            return true;
        }
        synchronized void close(){
            closed=true;
            if(fd!=null)try{fd.close();}catch(IOException ignored){}
        }
    }
    static byte[] render(Context context,String line,String voice,float pace)throws IOException {
        Connection connection=new Connection();
        Context app=context.getApplicationContext();
        if(!app.bindService(new Intent(app,OmniService.class),connection,Context.BIND_AUTO_CREATE))
            throw new IOException("No se pudo iniciar el proceso de voz.");
        long id=ids.incrementAndGet();
        try{
            if(!connection.connected.await(12,TimeUnit.SECONDS))throw new IOException(FAILED);
            Messenger service=connection.endpoint;
            if(service==null)throw new IOException(FAILED);
            Message m=Message.obtain();
            m.what=RUN;
            m.replyTo=new Messenger(new Handler(Looper.getMainLooper(),connection::received));
            Bundle b=m.getData();b.putLong("id",id);b.putString("line",line);b.putString("voice",voice);b.putFloat("pace",pace);
            service.send(m);
            if(!connection.done.await(180,TimeUnit.SECONDS) || connection.fd==null)throw new IOException(FAILED);
            long count=connection.fd.getStatSize();
            if(count<44 || count>4*1024*1024)throw new IOException(FAILED);
            byte[] wave=new byte[(int)count];
            try(DataInputStream in=new DataInputStream(new ParcelFileDescriptor.AutoCloseInputStream(connection.fd))){
                in.readFully(wave);
            }
            return wave;
        }catch(InterruptedException stopped){
            Thread.currentThread().interrupt();throw new InterruptedIOException();
        }catch(RemoteException failure){throw new IOException(FAILED);}
        finally{
            Messenger service=connection.endpoint;
            if(service!=null && connection.done.getCount()!=0){
                Message stop=Message.obtain();stop.what=STOP;stop.getData().putLong("id",id);
                try{service.send(stop);}catch(RemoteException ignored){}
            }
            connection.close();app.unbindService(connection);
        }
    }
}
