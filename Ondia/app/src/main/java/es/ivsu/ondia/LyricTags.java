package es.ivsu.ondia;

import java.io.ByteArrayOutputStream;
import java.io.DataInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.ByteBuffer;
import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Locale;

/** Etiquetas de texto al principio del audio. No se decodifica ni se modifica la música. */
final class LyricTags {
    private static final int MAX_TAG = 12 * 1024 * 1024;
    private static final int MAX_COMMENT = 2 * 1024 * 1024;
    private String best = "";
    private boolean timed;

    static String read(InputStream input) {
        LyricTags tags = new LyricTags();
        try {
            DataInputStream in = new DataInputStream(input);
            int header = in.readInt();
            if ((header >>> 8) == 0x494433) tags.id3(in, header & 255);
            else if (header == 0x664c6143) tags.flac(in);
            else if (header == 0x4f676753) tags.ogg(in);
            else if (header >= 8 && header <= 4096 && in.readInt() == 0x66747970) {
                skip(in, header - 8);
                tags.mp4(in, MAX_TAG - header, 0);
            }
        } catch (IOException | RuntimeException ignored) {
            // Si el resto de la etiqueta está truncado, conservar los campos válidos.
        }
        return tags.best;
    }

    private void offer(String text) {
        try {
            String clean = Lyrics.clean(text);
            if (best.isEmpty() || (!timed && Lyrics.timed(clean))) {
                best = clean;
                timed = Lyrics.timed(clean);
            }
        } catch (IllegalArgumentException ignored) {}
    }

    private static boolean key(String label) {
        switch (label.trim().replace("_", "").replace(" ", "").toUpperCase(Locale.ROOT)) {
            case "LYRICS":case "SYNCEDLYRICS":case "UNSYNCEDLYRICS":case "SYNCLYRICS":
            case "SYNCHRONIZEDLYRICS":case "UNSYNCHRONIZEDLYRICS":case "LRC": return true;
            default:return false;
        }
    }

    private static int uint(byte[] b, int i, int length, boolean safe) throws IOException {
        int n = 0;
        for (int j = 0; j < length; j++) {
            int v = b[i+j] & 255;
            if (safe && v > 127) throw new IOException();
            n = (n << (safe ? 7 : 8)) | v;
        }
        if (n < 0) throw new IOException();
        return n;
    }

    private static int little(byte[] b, int i) throws IOException {
        if (i < 0 || i > b.length - 4 || b[i+3] != 0) throw new IOException();
        return (b[i] & 255) | ((b[i+1] & 255) << 8) | ((b[i+2] & 255) << 16);
    }

    private static void skip(DataInputStream input, int bytes) throws IOException {
        if (bytes < 0 || input.skipBytes(bytes) != bytes) throw new IOException();
    }

    private void id3(DataInputStream in, int version) throws IOException {
        if (version < 2 || version > 4) return;
        in.readUnsignedByte();
        int flags = in.readUnsignedByte();
        byte[] h = new byte[version == 2 ? 6 : 10];
        in.readFully(h, 0, 4);
        int left = uint(h, 0, 4, true);
        if (left > MAX_TAG) return;
        if ((flags & 64) != 0) {
            if (version == 2 || left < 4) return;
            in.readFully(h, 0, 4);
            int size = uint(h, 0, 4, version == 4) + (version == 3 ? 4 : 0);
            if (size < 4 || size > left) return;
            skip(in, size - 4);
            left -= size;
        }
        int width = version == 2 ? 3 : 4;
        for (int i = 0; i < 2048 && left >= h.length && !timed; i++) {
            in.readFully(h);
            if (h[0] == 0) return;
            left -= h.length;
            String name = new String(h, 0, width, StandardCharsets.US_ASCII);
            int size = uint(h, width, width, version == 4);
            if (size > left) return;
            left -= size;
            int format = version == 2 ? 0 : h[9] & 255;
            boolean lyric = "USLT".equals(name) || "SYLT".equals(name) || "TXXX".equals(name)
                    || "ULT".equals(name) || "SLT".equals(name) || "TXX".equals(name);
            if (!lyric || size > Lyrics.LIMIT || size < 2 || (format & (version == 4 ? 0x4c : 0xe0)) != 0) {
                skip(in, size);
                continue;
            }
            byte[] data = new byte[size];
            in.readFully(data);
            if ((flags & 128) != 0 || (version == 4 && (format & 2) != 0)) {
                int n = 0;
                for (int k = 0; k < data.length; k++) {
                    data[n++] = data[k];
                    if (data[k] == -1 && k+1 < data.length && data[k+1] == 0) k++;
                }
                data = Arrays.copyOf(data, n);
            }
            int start = version == 4 && (format & 1) != 0 ? 4 : 0;
            if (start < data.length) frame(data, start, name.charAt(0));
        }
    }

    private static int end(byte[] d, int start, int step) {
        for (int i = start; i <= d.length - step; i += step)
            if (d[i] == 0 && (step == 1 || d[i+1] == 0)) return i;
        return -1;
    }

    private static String text(byte[] d, int i, int length, Charset enc) {
        String value = new String(d, i, length, enc);
        return value.startsWith("\ufeff") ? value.substring(1) : value;
    }

    private void frame(byte[] d, int start, char kind) {
        int enc = d[start];
        if (enc < 0 || enc > 3) return;
        Charset charset = new Charset[]{StandardCharsets.ISO_8859_1, StandardCharsets.UTF_16,
                StandardCharsets.UTF_16BE, StandardCharsets.UTF_8}[enc];
        int step = enc == 1 || enc == 2 ? 2 : 1;
        int from = start + (kind == 'T' ? 1 : kind == 'U' ? 4 : 6);
        int zero = end(d, from, step);
        if (zero < 0) return;
        if (kind == 'T' && !key(text(d, from, zero-from, charset))) return;
        if (enc == 1 && zero >= from+2 && d[from] == -1 && d[from+1] == -2) charset = StandardCharsets.UTF_16LE;
        int i = zero + step;
        if (kind != 'S') {
            int last = d.length;
            while (last >= i + step && d[last-1] == 0 && (step == 1 || d[last-2] == 0)) last -= step;
            if (last > i) offer(text(d, i, last-i, charset).replace('\0', '\n'));
            return;
        }
        // El formato 1 usa fotogramas MPEG. Solo el formato 2 proporciona milisegundos.
        if (d[start+4] != 2 || (d[start+5] != 1 && d[start+5] != 0)) return;
        ArrayList<String> words = new ArrayList<>();
        ArrayList<Integer> times = new ArrayList<>();
        boolean lines = false;
        while (i < d.length) {
            if (words.size() >= 8192) return;
            int z = end(d, i, step);
            if (z < 0 || z + step > d.length - 4) return;
            String value = text(d, i, z-i, charset).replace("\r\n","\n").replace('\r','\n');
            i = z + step;
            int ms;
            try { ms = uint(d, i, 4, false); } catch (IOException malformed) { return; }
            i += 4;
            if (ms > 24 * 3600000 || (!times.isEmpty() && ms < times.get(times.size()-1))) return;
            lines |= value.indexOf('\n') >= 0;
            words.add(value); times.add(ms);
        }
        StringBuilder out = new StringBuilder();
        boolean newLine = true;
        String firstStamp = null;
        int lineStart = 0;
        for (int k = 0; k < words.size(); k++) {
            int ms = times.get(k);
            String stamp = String.format(Locale.ROOT, "%02d:%02d.%03d", ms/60000, ms/1000%60, ms%1000);
            String[] parts = words.get(k).split("\n", -1);
            for (int p = 0; p < parts.length; p++) {
                if (p > 0) newLine = true;
                String part = parts[p];
                if (part.isEmpty()) continue;
                if (newLine || !lines) {
                    if (out.length() > 0) out.append('\n');
                    out.append('[').append(stamp).append(']');
                    firstStamp = stamp;
                    lineStart = out.length();
                } else {
                    if (firstStamp != null) {
                        out.insert(lineStart, "<"+firstStamp+">");
                        firstStamp = null;
                    }
                    out.append('<').append(stamp).append('>');
                }
                out.append(part);
                newLine = false;
                if (out.length() > Lyrics.LIMIT) return;
            }
        }
        offer(out.toString());
    }

    private void flac(DataInputStream in) throws IOException {
        int left = MAX_TAG;
        for (int n = 0; n < 128 && left >= 4; n++) {
            int header = in.readInt();
            int type = header >>> 24 & 127;
            int size = header & 0x00ffffff;
            left -= size + 4;
            if (left < 0) return;
            if (type == 4 && size <= MAX_COMMENT) {
                byte[] data = new byte[size];
                in.readFully(data);
                comments(data, 0);
                return;
            }
            if (header < 0 || type == 127) return;
            skip(in, size);
        }
    }

    private void ogg(DataInputStream in) throws IOException {
        // El segundo paquete de audio contiene los comentarios de Opus o Vorbis.
        ByteArrayOutputStream packet = new ByteArrayOutputStream(2048);
        byte[] h = new byte[23], lacing = new byte[255], chunk = new byte[255];
        int packets = 0, serial = 0;
        for (int page = 0; page < 64; page++) {
            if (page > 0 && in.readInt() != 0x4f676753) return;
            in.readFully(h);
            if (h[0] != 0) return;
            int id = ByteBuffer.wrap(h).getInt(10);
            if (page == 0) serial = id;
            if (serial != id) return;
            int count = h[22] & 255;
            in.readFully(lacing, 0, count);
            for (int j = 0; j < count; j++) {
                int n = lacing[j] & 255;
                if (packet.size()+n > MAX_COMMENT) return;
                in.readFully(chunk, 0, n);
                packet.write(chunk, 0, n);
                if (n == 255) continue;
                if (++packets == 2) {
                    byte[] data = packet.toByteArray();
                    if (data.length >= 8 && "OpusTags".equals(new String(data,0,8,StandardCharsets.US_ASCII))) comments(data,8);
                    else if (data.length >= 7 && data[0] == 3 && "vorbis".equals(new String(data,1,6,StandardCharsets.US_ASCII))) comments(data,7);
                    return;
                }
                packet.reset();
            }
        }
    }

    // M4A. Seguir únicamente la rama de metadatos de iTunes.
    // Profundidades 0–5: moov → udta (opcional) → meta → ilst → ©lyr → data.
    // No atravesar el archivo entero cuando los metadatos están muy al final.
    private void mp4(DataInputStream in, int left, int depth) throws IOException {
        for (int i = 0; i < 2048 && left >= 8 && !timed; i++) {
            long size = in.readInt() & 0xffffffffL;
            int type = in.readInt();
            int header = 8;
            if (size == 1) {
                if (left < 16) throw new IOException();
                size = in.readLong();
                header = 16;
            }
            if (size < header || size > left) throw new IOException();
            left -= (int)size;
            int payload = (int)size - header;
            if (depth == 5 && type == 0x64617461 && payload > 8 && payload-8 <= Lyrics.LIMIT) {
                int encoding = in.readInt();
                in.readInt();
                byte[] data = new byte[payload-8];
                in.readFully(data);
                if (encoding == 1) offer(new String(data, StandardCharsets.UTF_8));
                if (encoding == 2) offer(new String(data, StandardCharsets.UTF_16));
            } else if (depth == 0 && type == 0x6d6f6f76 || depth == 1 && type == 0x75647461 ||
                       depth == 3 && type == 0x696c7374 || depth == 4 && type == 0xa96c7972) {
                mp4(in, payload, depth + 1);
            } else if ((depth == 1 || depth == 2) && type == 0x6d657461 && payload >= 4) {
                skip(in, 4);
                mp4(in, payload - 4, 3);
            } else skip(in, payload);
        }
        if (!timed && depth > 0) skip(in, left);
    }

    private void comments(byte[] d, int i) throws IOException {
        int vendor = little(d, i);
        i += 4 + vendor;
        int count = Math.min(16384, little(d, i));
        i += 4;
        for (int n = 0; n < count && !timed; n++) {
            int length = little(d, i);
            i += 4;
            if (length > d.length-i) return;
            int end = i+length;
            if (length <= Lyrics.LIMIT) {
                int eq = i;
                while (eq < end && eq-i < 48 && d[eq] != '=') eq++;
                if (eq < end && d[eq] == '=' && key(new String(d, i, eq-i, StandardCharsets.US_ASCII)))
                    offer(new String(d, eq+1, end-eq-1, StandardCharsets.UTF_8));
            }
            i = end;
        }
    }
}
