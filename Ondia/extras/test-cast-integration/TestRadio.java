package es.ivsu.ondia;

import java.io.*;
import java.nio.*;
import java.nio.file.*;
import java.util.concurrent.TimeUnit;

/** Tres entradas de la mesa real. FFmpeg sustituye al decodificador del
 * teléfono y, en el extremo opuesto, al decodificador del receptor Cast. */
final class TestRadio implements CastIntegration.Program {
    private static final int RATE = AirPcm.RATE;
    private static final class Layer implements AirMixer.Input {
        final AirPcm deck = new AirPcm();
        final float[] reference = new float[8*RATE], block = new float[4096];
        final FloatBuffer source;
        final int index;
        int offset;

        Layer(String name, int index) throws IOException {
            this.index = index;
            source = ByteBuffer.wrap(Files.readAllBytes(Path.of(name + ".pcm")))
                    .order(ByteOrder.LITTLE_ENDIAN).asFloatBuffer();
        }

        public void mix(float[] stereo, int frames) {
            while (deck.space() >= block.length/2 && source.hasRemaining()) {
                int n = Math.min(block.length, source.remaining());
                source.get(block, 0, n);
                deck.append(block, n/2);
            }
            float fade = Math.max(0, Math.min(1, (offset/(float)RATE - 3)/2));
            float gain = index==2 ? .65f : .33f*(index==0 ? 1-fade : fade);
            float[] before = stereo.clone();
            int mixed = deck.mix(stereo, frames, gain, gain, index==1 ? 1.04f : 1f, !source.hasRemaining());
            if (mixed != frames) throw new IllegalStateException("Entrada incompleta");
            for (int i=0; i<frames && offset+i<reference.length; i++)
                reference[offset+i] = (stereo[2*i]-before[2*i]+stereo[2*i+1]-before[2*i+1])*.5f;
            offset+=frames;
        }
    }

    private final AirMixer mixer = new AirMixer(() -> { throw new AssertionError("El codificador se detuvo"); });
    private final Layer[] layers;

    TestRadio() throws IOException {
        layers = new Layer[]{new Layer("demo",0), new Layer("2",1), new Layer("voice",2)};
        for (Layer layer:layers) mixer.add(layer);
    }

    public void close() { mixer.close(); }

    public void write(OutputStream receiver) throws IOException {
        mixer.running(true);
        mixer.write(new OutputStream() {
            int bytes;
            @Override public void write(int b) throws IOException { throw new IOException("Trama incompleta"); }
            @Override public void write(byte[] packet, int offset, int length) throws IOException {
                receiver.write(packet,offset,length);
                bytes+=length;
                // Aproximadamente ocho segundos a 192 kbit/s.
                if (bytes>=192000) mixer.close();
            }
            @Override public void flush() throws IOException { receiver.flush(); }
        });
    }

    public void verify(byte[] encoded) throws Exception {
        Files.write(Path.of("listen.mp3"),encoded);
        Process p = new ProcessBuilder("ffmpeg","-v","error","-nostdin","-xerror","-i","listen.mp3",
                "-ar","44100","-af","pan=mono|c0=.5*c0+.5*c1","-f","f32le","listen.pcm")
                .redirectError(ProcessBuilder.Redirect.INHERIT).start();
        try { if (!p.waitFor(5,TimeUnit.SECONDS) || p.exitValue()!=0) throw new AssertionError(); }
        finally { if (p.isAlive()) p.destroyForcibly(); }
        FloatBuffer received = ByteBuffer.wrap(Files.readAllBytes(Path.of("listen.pcm")))
                .order(ByteOrder.LITTLE_ENDIAN).asFloatBuffer();
        assert received.remaining() > 7.9*RATE;
        assert layers[1].deck.positionMs() > layers[0].deck.positionMs()+250;

        // Alinear la latencia MP3 con la suma de las tres referencias.
        float[] sum = new float[8*RATE];
        for (Layer layer:layers) for (int i=0;i<sum.length;i++) sum[i]+=layer.reference[i];
        double best=Double.POSITIVE_INFINITY;
        int delay=0;
        for (int d=0; d<2*1152; d++) {
            double cost=0;
            for (int i=RATE; i<7*RATE; i+=137) {
                double diff=received.get(i+d)-sum[i];
                cost+=diff*diff;
            }
            if (cost<best) { best=cost; delay=d; }
        }
        // En pleno fundido, si se pierde cualquier capa su energía aparecerá
        // en el error de reconstrucción. Exigir margen frente al ruido MP3.
        double error=0;
        double[] energy = new double[layers.length];
        for (int i=3*RATE+RATE/4; i<5*RATE-RATE/4; i++) {
            double diff = received.get(i+delay)-sum[i];
            error+=diff*diff;
            for (int k=0; k<layers.length; k++) {
                double sample=layers[k].reference[i];
                energy[k]+=sample*sample;
            }
        }
        for (int k=0;k<layers.length;k++) {
            double snr = 10*Math.log10(energy[k]/error);
            System.out.printf("Capa %d en el fundido, %.1f dB sobre el error de la suma decodificada%n",k+1,snr);
            assert energy[k]>1 && snr>6 : "Falta la capa "+(k+1);
        }
    }

    public static void main(String[] args) throws Exception {
        try (TestRadio radio = new TestRadio()) { CastIntegration.run(radio); }
    }
}
