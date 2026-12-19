package es.ivsu.ondia;

import de.sciss.jump3r.mp3.BitStream;
import de.sciss.jump3r.mp3.GainAnalysis;
import de.sciss.jump3r.mp3.ID3Tag;
import de.sciss.jump3r.mp3.Lame;
import de.sciss.jump3r.mp3.LameGlobalFlags;
import de.sciss.jump3r.mp3.MPEGMode;
import de.sciss.jump3r.mp3.Presets;
import de.sciss.jump3r.mp3.Quantize;
import de.sciss.jump3r.mp3.QuantizePVT;
import de.sciss.jump3r.mp3.Reservoir;
import de.sciss.jump3r.mp3.Takehiro;
import de.sciss.jump3r.mp3.VBRTag;
import de.sciss.jump3r.mp3.VbrMode;
import de.sciss.jump3r.mp3.Version;
import de.sciss.jump3r.mpg.Common;
import de.sciss.jump3r.mpg.Interface;
import de.sciss.jump3r.mpg.MPGLib;
import java.io.Closeable;
import java.io.IOException;
import java.util.Arrays;

/** Una instancia por emisión, en el hilo de mezcla. El núcleo de Jump3r
 * funciona en Android sin la envoltura de escritorio de Java Sound. */
final class AirMp3 implements Closeable {
    private static final int FRAMES = 1152;
    private static final byte[] EMPTY = new byte[0];
    private final Lame lame = new Lame();
    private final LameGlobalFlags format;
    private final int[] left = new int[FRAMES], right = new int[FRAMES];
    private final byte[] output = new byte[7200 + FRAMES * 5 / 4];
    private boolean closed;

    AirMp3() throws IOException {
        GainAnalysis gain = new GainAnalysis();
        BitStream bits = new BitStream();
        Presets presets = new Presets();
        QuantizePVT params = new QuantizePVT();
        Quantize quantizer = new Quantize();
        VBRTag vbr = new VBRTag();
        Version version = new Version();
        ID3Tag tags = new ID3Tag();
        Reservoir reservoir = new Reservoir();
        Takehiro tables = new Takehiro();
        MPGLib mpg = new MPGLib();
        Interface decoder = new Interface();
        Common common = new Common();

        lame.setModules(gain, bits, presets, params, quantizer, vbr, version, tags, mpg);
        bits.setModules(gain, mpg, version, vbr);
        tags.setModules(bits, version);
        presets.setModules(lame);
        quantizer.setModules(bits, reservoir, params, tables);
        params.setModules(tables, reservoir, lame.enc.psy);
        reservoir.setModules(bits);
        tables.setModules(params);
        vbr.setModules(lame, bits, version);
        mpg.setModules(decoder, common);
        decoder.setModules(vbr, common);

        format = lame.lame_init();
        format.num_channels = 2;
        format.in_samplerate = format.out_samplerate = 44100;
        format.mode = MPEGMode.JOINT_STEREO;
        format.VBR = VbrMode.vbr_off;
        format.brate = 192;
        format.quality = 5;
        // Cada trama debe ser legible sin recibir el inicio de la emisión.
        format.disable_reservoir = true;
        format.write_id3tag_automatic = false;
        format.bWriteVbrTag = false;
        format.findReplayGain = false;
        if (lame.lame_init_params(format) < 0 || format.framesize != FRAMES) {
            close();
            throw new IOException("No se pudo iniciar el codificador de radio.");
        }
    }

    byte[] encode(float[] stereo) throws IOException {
        if (closed) throw new IOException("Emisión cerrada.");
        if (stereo.length != FRAMES * 2) throw new IllegalArgumentException("Se necesitan 1152 muestras estéreo.");
        for (int i = 0; i < FRAMES; i++) {
            // El cast de Java satura los extremos y convierte NaN a cero.
            left[i] = (int) (stereo[2 * i] * 2147483648f);
            right[i] = (int) (stereo[2 * i + 1] * 2147483648f);
        }
        int count = lame.lame_encode_buffer_int(format, left, right, FRAMES, output, 0, output.length);
        if (count < 0) throw new IOException("No se pudo codificar la mezcla.");
        return count == 0 ? EMPTY : Arrays.copyOf(output, count);
    }

    @Override public void close() {
        if (!closed) {
            closed = true;
            lame.lame_close(format);
        }
    }
}
