package es.ivsu.ondia;

import android.content.Context;
import java.io.DataInputStream;
import java.io.IOException;

/** Se carga una sola vez, desde el paquete de la aplicación y fuera del
 * hilo de reproducción. El modelo no retiene señal ni datos de la canción. */
final class VocalCue {
    private static VocalNet detector;
    private VocalCue(){}
    private static synchronized VocalNet model(Context context) throws IOException {
        if(detector==null){
            byte[] data=new byte[VocalNet.BYTES];
            try(DataInputStream in=new DataInputStream(context.getAssets().open("vocal.bin"))){
                in.readFully(data);
                if(in.read()!=-1)throw new IOException("Tamaño de modelo de canto no válido");
            }
            detector=new VocalNet(data);
        }
        return detector;
    }
    static int detect(Context context,float[] pcm) throws IOException {
        return VocalNet.onset(model(context).predict(pcm));
    }
}
