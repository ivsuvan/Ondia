package es.ivsu.ondia;

import java.io.Closeable;
import java.io.IOException;
import java.io.InterruptedIOException;
import java.io.OutputStream;
import java.util.Arrays;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.TimeUnit;

/** Un único reloj para ambos platos, locución y fondo. Solo se mezclan las
 * fuentes abiertas por Ondia. Las conexiones HTTP nunca leen directamente
 * los decodificadores ni se ejecutan en el hilo del reproductor. */
final class AirMixer implements CastServer.Live, Closeable {
    interface Input { void mix(float[] interleaved, int frames); }
    private static final int FRAMES=1152, RATE=44100;
    private static final long STEP=FRAMES*1_000_000_000L/RATE;
    private final CopyOnWriteArrayList<Input> inputs=new CopyOnWriteArrayList<>();
    private final byte[][] packets=new byte[48][];
    private final Runnable error;
    private long cursor,floor;
    private int clients;
    private boolean closed,running;
    private Thread encoder;
    private float ceiling=1;

    AirMixer(Runnable onFailure){error=onFailure;}
    void add(Input source){inputs.addIfAbsent(source);}
    void remove(Input source){inputs.remove(source);}

    synchronized boolean failed(){return closed;}
    synchronized void running(boolean value){
        if(running==value)return;
        running=value;
        floor=cursor;
        notifyAll();
    }

    /** Un lector de sondeo y el reproductor pueden coincidir. Cada uno tiene
     * su propio cursor. Los lentos se reincorporan sin acumular minutos. */
    @Override public void write(OutputStream out)throws IOException{
        long read;
        synchronized(this){
            if(closed)throw new IOException("Emisión cerrada");
            read=Math.max(floor,cursor-4);
            clients++;
            if(encoder==null){
                encoder=new Thread(this::emit,"Ondia · Emisión MP3");
                encoder.start();
            }
            notifyAll();
        }
        try{
            while(!Thread.currentThread().isInterrupted()){
                byte[] packet;
                synchronized(this){
                    while(!closed && Math.max(read,floor)>=cursor)wait();
                    if(closed)return;
                    read=Math.max(floor,read);
                    if(cursor-read>packets.length)read=cursor-1;
                    packet=packets[(int)(read++%packets.length)];
                }
                out.write(packet);
                out.flush();
            }
        }catch(InterruptedException stopped){
            Thread.currentThread().interrupt();
            throw new InterruptedIOException();
        }finally{
            synchronized(this){if(--clients==0)floor=cursor;notifyAll();}
        }
    }

    // Limitador estéreo enlazado, ataque anticipado un bloque y recuperación
    // progresiva. Mantiene el balance cuando coinciden voz y música.
    private void render(float[] stereo){
        Arrays.fill(stereo,0f);
        for(Input source:inputs)source.mix(stereo,FRAMES);
        if(OndiaEngine.available()){
            float next=OndiaEngine.limit(stereo,ceiling);
            if(next>=0){ceiling=next;return;}
        }
        float peak=0;
        for(float value:stereo)peak=Math.max(peak,Math.abs(value));
        float target=peak>.955f?.955f/peak:1f;
        ceiling=Math.min(target,ceiling+.055f*(1-ceiling));
        for(int i=0;i<stereo.length;i++)stereo[i]*=ceiling;
    }

    private void emit(){
        float[] stereo=new float[FRAMES*2];
        try(AirMp3 mp3=new AirMp3()){
            long next=System.nanoTime();
            while(true){
                boolean play;
                synchronized(this){
                    while(!closed && clients==0){wait();next=System.nanoTime();}
                    if(closed)return;
                    long delay=next-System.nanoTime();
                    if(delay>0){TimeUnit.NANOSECONDS.timedWait(this,delay);continue;}
                    // No acelerar para compensar suspensiones largas del proceso.
                    if(delay < -4*STEP)next=System.nanoTime();
                    play=running;
                }
                if(play)render(stereo);else Arrays.fill(stereo,0f);
                byte[] packet=mp3.encode(stereo);
                synchronized(this){
                    if(closed)return;
                    if(packet!=null && packet.length>0 && play==running){
                        packets[(int)(cursor++%packets.length)]=packet;
                        notifyAll();
                    }
                    // Durante PAUSE el receptor puede mantener el socket abierto.
                    // Enviar solo un marco de silencio ocasional sin mover los platos.
                    next+=play?STEP:1_000_000_000L;
                    if(!play){
                        if(!running)wait(1000);
                        next=System.nanoTime();
                    }
                }
            }
        }catch(InterruptedException ended){
            Thread.currentThread().interrupt();
        }catch(IOException|RuntimeException|LinkageError failure){
            synchronized(this){if(closed)return;closed=true;notifyAll();}
            error.run();
        }
    }

    @Override public synchronized void close(){
        closed=true;
        if(encoder!=null)encoder.interrupt();
        inputs.clear();
        notifyAll();
    }
}
