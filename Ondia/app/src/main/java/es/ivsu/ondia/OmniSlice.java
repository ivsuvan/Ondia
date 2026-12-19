package es.ivsu.ondia;

import java.io.IOException;
import java.io.InterruptedIOException;
import java.util.Arrays;

/** Selección local y determinista de la referencia. No altera ni copia la grabación. */
final class OmniSlice {
    private static final int FPS = 50; // Ventanas de 20 ms.
    private static final int MIN = 3 * FPS, MAX = 10 * FPS;
    static final String NO_AUDIO = "Apenas se oye la voz. Elige una grabación con voz clara.";

    static final class Slice {
        final int start, end; // Muestras de PCM mono, fin excluido.
        Slice(int start, int end) { this.start = start; this.end = end; }
    }

    static Slice pick(float[] mono, int rate) throws IOException {
        return options(mono, rate)[0];
    }

    /** Primera opción y hasta cuatro alternativas en otros momentos de la grabación. */
    static Slice[] options(float[] mono, int rate) throws IOException {
        return options(mono, rate, mono == null ? 0 : mono.length);
    }

    /** El decodificador puede reservar espacio de más al desconocer la duración. */
    static Slice[] options(float[] mono, int rate, int sampleCount) throws IOException {
        if (mono == null || sampleCount < 0 || sampleCount > mono.length || rate < 8000 || rate > 192000)
            throw new IOException("No se pudo leer el audio de referencia.");
        if (sampleCount < 3 * rate)
            throw new IOException("OmniVoice necesita al menos 3 segundos de audio.");
        if (sampleCount > 120 * rate)
            throw new IOException("La grabación supera el máximo de 2 minutos.");

        int count = (sampleCount * FPS + rate - 1) / rate;
        double[] level = new double[count], quality = new double[count];
        int[] crossings = new int[count];
        int step = Math.max(1, rate / 4000);
        double[] signal = new double[(rate / FPS + 1) / step + 1];
        for (int i = 0; i < count; i++) {
            if (Thread.currentThread().isInterrupted())
                throw new InterruptedIOException("Selección de voz cancelada.");
            int from = i * rate / FPS, to = Math.min(sampleCount, (i + 1) * rate / FPS);
            double sum = 0, power = 0;
            int clipped = 0;
            for (int j = from; j < to; j++) {
                double x = mono[j];
                if (!Double.isFinite(x)) throw new IOException("El audio contiene muestras dañadas.");
                sum += x;
                power += x * x;
                if (Math.abs(x) >= .995) clipped++;
                if (j > from && (x < 0) != (mono[j - 1] < 0)) crossings[i]++;
            }
            int size = to - from;
            double mean = sum / size;
            level[i] = Math.sqrt(Math.max(0, power / size - mean * mean));
            if (level[i] < .0005) continue;
            // Una voz puede tener consonantes sin tono. Se puntúa el conjunto de la frase.
            double pitched = periodicity(mono, from, to, mean, signal, step, rate);
            quality[i] = .25 + .85 * pitched
                    - .65 * Math.min(1, crossings[i] / 110.0)
                    - 1.6 * Math.min(1, 25.0 * clipped / size);
        }

        // Una señal fuerte al principio no debe ocultar una voz posterior más baja.
        double[] sorted = level.clone();
        Arrays.sort(sorted);
        double gate = Math.max(.0005, Math.min(.002, sorted[count * 4 / 5] * .035));
        int[] next = new int[count + 1], previous = new int[count + 1];
        next[count] = count;
        previous[0] = -1;
        for (int i = count - 1; i >= 0; i--)
            next[i] = level[i] >= gate ? i : next[i + 1];
        for (int i = 0; i < count; i++)
            previous[i + 1] = level[i] >= gate ? i : previous[i];

        // Sumas acumuladas para comparar todas las duraciones sin recorrer el PCM de nuevo.
        double[] score = new double[count + 1];
        int[] audible = new int[count + 1];
        for (int i = 0; i < count; i++) {
            double value;
            boolean active = level[i] >= gate;
            if (active) {
                // Entre consonantes y vocales suelen variar la energía y los cruces por cero.
                // Una nota sostenida puede cambiar de volumen sin variar apenas de timbre.
                double low = level[i], high = level[i];
                int few = crossings[i], many = crossings[i];
                for (int j = Math.max(0, i - 12); j <= Math.min(count - 1, i + 12); j++) {
                    low = Math.min(low, level[j]);
                    high = Math.max(high, level[j]);
                    few = Math.min(few, crossings[j]);
                    many = Math.max(many, crossings[j]);
                }
                value = quality[i] - .50 * Math.max(0, 2 * low / high - 1)
                        - .6 * Math.max(0, (few + 1.0) / (many + 1.0) - .25);
            } else {
                value = next[i] - previous[i] > 20 ? -.85 : -.10;
            }
            score[i + 1] = score[i] + value;
            audible[i + 1] = audible[i] + (active ? 1 : 0);
        }
        if (audible[count] < FPS / 2) throw new IOException(NO_AUDIO);
        if (count <= MAX && next[0] <= 20 && count - 1 - previous[count] <= 20)
            return new Slice[]{new Slice(0, sampleCount)};

        // Buscar pausas con unos 100 ms de margen a ambos lados de la frase.
        double[] left = new double[count + 1], right = new double[count + 1];
        for (int i = 0; i <= count; i++) {
            int pause = next[i] - previous[i] - 1;
            left[i] = boundary(next[i] - i, pause, i == 0);
            right[i] = boundary(i - 1 - previous[i], pause, i == count);
        }
        double[] best = new double[count];
        Arrays.fill(best, Double.NEGATIVE_INFINITY);
        int[] ends = new int[count];
        for (int a = 0; a <= count - MIN; a++) {
            for (int b = a + MIN; b <= Math.min(count, a + MAX); b++) {
                if (audible[b] - audible[a] < FPS / 2) continue;
                if (b == count && sampleCount - a * rate / FPS < 3 * rate) continue;
                int length = b - a;
                double rank = (score[b] - score[a]) / length
                        + left[a] + right[b] - .055 * Math.abs(length / (double) FPS - 8.4);
                if (rank > best[a]) {
                    best[a] = rank;
                    ends[a] = b;
                }
            }
        }
        Slice[] result = new Slice[5];
        int used = 0;
        double minimum = Double.NEGATIVE_INFINITY;
        while (used < result.length) {
            int winner = -1;
            for (int a = 0; a < count; a++)
                if (best[a] > minimum && (winner < 0 || best[a] > best[winner])) winner = a;
            if (winner < 0) break;
            if (used == 0) minimum = best[winner] - .42;
            int end = ends[winner];
            result[used++] = new Slice(winner * rate / FPS, Math.min(sampleCount, end * rate / FPS));
            for (int a = 0; a < end; a++)
                if (ends[a] > winner) best[a] = Double.NEGATIVE_INFINITY;
        }
        if (used == 0) throw new IOException(NO_AUDIO);
        return Arrays.copyOf(result, used);
    }

    private static double boundary(int quiet, int pause, boolean edge) {
        // Dar preferencia al límite de una frase sobre una breve pausa entre sílabas.
        if (edge && quiet <= 5) return .16;
        if (quiet == 0) return -.12;
        return .09 + Math.min(pause, 20) * .007 - Math.abs(quiet - 5) * .007;
    }

    /** Autocorrelación normalizada entre 75 y 380 Hz sobre una señal reducida a unos 4 kHz. */
    private static double periodicity(float[] pcm, int a, int b, double mean,
                                      double[] signal, int step, int rate) {
        int n = 0;
        for (int j = a; j + step <= b; j += step) {
            double sum = 0;
            for (int k = 0; k < step; k++) sum += pcm[j + k];
            signal[n++] = sum / step - mean;
        }
        double best = 0;
        for (int lag = rate / step / 380; lag <= rate / step / 75 && lag <= n * 2 / 3; lag++) {
            double cross = 0, energy = 0;
            for (int i = lag; i < n; i++) {
                double x = signal[i], y = signal[i - lag];
                cross += x * y;
                energy += x * x + y * y;
            }
            if (energy > 0) best = Math.max(best, 2 * cross / energy);
        }
        return best;
    }
}
