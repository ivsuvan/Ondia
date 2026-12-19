package es.ivsu.ondia;

import java.io.File;
import java.io.IOException;
import java.io.InterruptedIOException;
import java.util.Arrays;
import java.util.Random;
import javax.sound.sampled.AudioFormat;
import javax.sound.sampled.AudioInputStream;
import javax.sound.sampled.AudioSystem;

/** Pruebas en el ordenador, sin dispositivo, red ni pesos de OmniVoice. */
public final class TestSlice {
    private static final int RATE = 24000;
    private static int checks;

    private static void expect(boolean good, String reason) {
        if (!good) throw new AssertionError(reason);
        checks++;
    }

    private static void reject(float[] samples, String message) throws Exception {
        try {
            OmniSlice.pick(samples, RATE);
            throw new AssertionError("Aceptó una entrada inválida");
        } catch (IOException expected) {
            expect(expected.getMessage().contains(message), expected.getMessage());
        }
    }

    // Frecuencia fundamental variable, armónicos y pulsos silábicos.
    private static void phrase(float[] data, int rate, int from, int to, double gain) {
        double phase = 0;
        for (int i = from; i < to; i++) {
            double t = (i - from) / (double) rate;
            phase += 2 * Math.PI * (152 + 23 * Math.sin(4 * t)) / rate;
            double envelope = .54 + .46 * Math.sin(28 * t);
            double voice = Math.sin(phase) + .32 * Math.sin(phase * 2) + .22 * Math.sin(phase * 3);
            data[i] = (float) Math.min(1, Math.max(-1, voice * envelope * gain));
        }
    }

    private static void noise(float[] data, int from, int to) {
        Random random = new Random(137);
        for (int i = from; i < to; i++) data[i] = random.nextFloat() - .5f;
    }

    private static OmniSlice.Slice[] select(float[] data, int rate) throws Exception {
        int hash = Arrays.hashCode(data);
        OmniSlice.Slice[] result = OmniSlice.options(data, rate);
        expect(hash == Arrays.hashCode(data), "Modificó la entrada");
        expect(result.length >= 1 && result.length <= 5, "Cantidad de opciones");
        for (int i = 0; i < result.length; i++) {
            OmniSlice.Slice s = result[i];
            int length = s.end - s.start;
            expect(s.start >= 0 && s.end <= data.length, "Índices fuera del audio");
            expect(length >= 3 * rate && length <= 10 * rate, "Duración incompatible con el motor");
            for (int k = 0; k < i; k++)
                expect(s.end <= result[k].start || result[k].end <= s.start, "Solapa alternativas");
        }
        return result;
    }

    private static void limits() throws Exception {
        reject(new float[3 * RATE - 1], "3 segundos");
        reject(new float[120 * RATE + 1], "2 minutos");
        float[] silent = new float[8 * RATE];
        reject(silent, "voz");
        Arrays.fill(silent, .4f);
        reject(silent, "voz");
        silent[RATE] = .9f;
        reject(silent, "voz");
        silent[10] = Float.NaN;
        reject(silent, "dañadas");
        silent[10] = Float.POSITIVE_INFINITY;
        reject(silent, "dañadas");
        for (int n : new int[]{3 * RATE, 6 * RATE + 7, 10 * RATE}) {
            float[] sample = new float[n];
            phrase(sample, RATE, 0, n, .24);
            OmniSlice.Slice[] result = select(sample, RATE);
            expect(result.length == 1 && result[0].start == 0 && result[0].end == n,
                    "Recortó una muestra breve sin necesidad");
            float[] reserved = Arrays.copyOf(sample, 120 * RATE + 1);
            reserved[n] = Float.NaN;
            result = OmniSlice.options(reserved, RATE, n);
            expect(result.length == 1 && result[0].end == n, "Leyó más allá del audio decodificado");
            try {
                OmniSlice.options(sample, RATE, n + 1);
                throw new AssertionError("Aceptó más muestras de las disponibles");
            } catch (IOException expected) {
                expect(expected.getMessage().contains("audio"), "Tamaño inválido");
            }
        }
        for (int rate : new int[]{8000, 22050, RATE, 44100, 48000}) {
            float[] sample = new float[10 * rate + 1];
            phrase(sample, rate, 0, sample.length, .24);
            OmniSlice.Slice s = select(sample, rate)[0];
            expect(s.end - s.start >= 7 * rate, "Referencia demasiado corta");
        }
        float[] sample = new float[120 * RATE];
        phrase(sample, RATE, 111 * RATE, 119 * RATE, .2);
        OmniSlice.Slice last = select(sample, RATE)[0];
        expect(last.start >= 110.75 * RATE && last.start < 111 * RATE, "No encontró la última frase");
        expect(last.end > 119 * RATE && last.end <= 119.25 * RATE, "Final de frase incorrecto");
        Thread.currentThread().interrupt();
        try {
            OmniSlice.options(sample, RATE);
            throw new AssertionError("Ignoró la cancelación");
        } catch (InterruptedIOException expected) {
            expect(Thread.interrupted(), "Se perdió la señal de cancelación");
        }
    }

    private static void selection() throws Exception {
        float[] sample = new float[50 * RATE];
        noise(sample, 0, 10 * RATE);
        phrase(sample, RATE, 11 * RATE, 21 * RATE, 5);
        for (int i = 22 * RATE; i < 32 * RATE; i++)
            sample[i] = (float) (.7 * Math.sin(2 * Math.PI * 220 * i / RATE));
        phrase(sample, RATE, 34 * RATE, 38 * RATE, .07);
        phrase(sample, RATE, 38 * RATE + RATE / 5, 42 * RATE, .09);
        OmniSlice.Slice best = select(sample, RATE)[0];
        expect(best.start >= 33.75 * RATE && best.start < 34 * RATE, "No escogió el inicio limpio");
        expect(best.end > 42 * RATE && best.end <= 42.25 * RATE, "Interrumpió la frase");
        OmniSlice.Slice repeat = OmniSlice.pick(sample, RATE);
        expect(repeat.start == best.start && repeat.end == best.end, "Selección inestable");

        sample = new float[10 * RATE];
        phrase(sample, RATE, 4 * RATE, 8 * RATE, .3);
        best = select(sample, RATE)[0];
        expect(best.start > 3.75 * RATE && best.end < 8.25 * RATE, "Conservó silencios excesivos");

        sample = new float[60 * RATE];
        for (int i = 0; i < 6; i++)
            phrase(sample, RATE, (10 * i + 1) * RATE, (10 * i + 9) * RATE, .15);
        expect(select(sample, RATE).length == 5, "Faltan alternativas disjuntas");
    }

    private static void recordedPhrase(File wav) throws Exception {
        try (AudioInputStream input = AudioSystem.getAudioInputStream(wav)) {
            AudioFormat format = input.getFormat();
            expect(format.getSampleRate() == RATE && format.getSampleSizeInBits() == 16 &&
                    format.getChannels() == 1 && !format.isBigEndian(), "Se esperaba WAV mono a 24 kHz");
            byte[] raw = new byte[(int)input.getFrameLength() * 2];
            int n = 0;
            while (n < raw.length) {
                int read = input.read(raw, n, raw.length - n);
                if (read < 0) throw new AssertionError("WAV incompleto");
                n += read;
            }
            float[] spoken = new float[raw.length / 2];
            for (int j = 0; j < spoken.length; j++)
                spoken[j] = ((raw[2 * j] & 255) | raw[2 * j + 1] << 8) / 32768f;
            float[] track = new float[45 * RATE];
            noise(track, 0, 12 * RATE);
            // Una voz breve debe ganar incluso frente a un acorde largo con pulsos de volumen.
            for (int i = 32 * RATE; i < 40 * RATE; i++) {
                double rad = 2 * Math.PI * i / RATE;
                track[i] = (float) ((.18 * Math.sin(rad * 220) + .16 * Math.sin(rad * 277)
                        + .14 * Math.sin(rad * 330)) * (1 + .7 * Math.sin(2 * rad)));
            }
            System.arraycopy(spoken, 0, track, 18 * RATE, spoken.length);
            OmniSlice.Slice single = select(track, RATE)[0];
            expect(single.start > 17 * RATE && single.end < 24 * RATE, "Prefirió música a voz");
            System.arraycopy(spoken, 0, track, 18 * RATE + spoken.length, spoken.length);
            OmniSlice.Slice result = select(track, RATE)[0];
            expect(result.start > 17 * RATE && result.end < 29 * RATE, "No encontró la voz del WAV");
            expect(result.end - result.start >= 7 * RATE, "Interrumpió la grabación del WAV");
        }
    }

    public static void main(String[] args) throws Exception {
        limits();
        selection();
        for (String arg : args) recordedPhrase(new File(arg));
        System.out.println("OmniSlice · " + checks + " comprobaciones correctas.");
    }
}
