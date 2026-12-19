package es.ivsu.ondia;
import java.io.OutputStream;
import java.io.IOException;
import java.nio.ByteBuffer;

// Prueba el audio exacto a la entrada de Jump3r. En test-cast-integration se
// comprueba la codificación MP3 con la biblioteca real y un receptor local.
final class AirMp3 implements AutoCloseable {
    byte[] encode(float[] stereo) throws IOException{
        ByteBuffer b=ByteBuffer.allocate(stereo.length*4);
        b.asFloatBuffer().put(stereo);
        return b.array();
    }
    @Override public void close(){}
}
final class CastServer {
    interface Live {void write(OutputStream out)throws IOException;}
}
final class AmpSettings {boolean on; int[] bands; static final int[] HZ={};}
final class Sound {static int gain(String preset,int hz){return 0;}}
