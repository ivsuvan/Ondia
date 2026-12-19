package es.ivsu.ondia;

import java.io.*;
import java.net.InetAddress;
import java.net.URI;
import java.net.UnknownHostException;
import java.nio.charset.StandardCharsets;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** HTTP de un solo recurso. Una petición por conexión y un único rango.
 * No se copian al cliente cabeceras ni mensajes del servidor de música. */
final class CastRequest {
    private static final int MAX_HEADER = 12288;
    private static final Pattern RANGE = Pattern.compile("bytes[ \\t]*=[ \\t]*([0-9]*)-([0-9]*)", Pattern.CASE_INSENSITIVE);
    private static final String CORS =
            "Vary: Origin\r\n" +
            "Access-Control-Allow-Methods: GET, HEAD, OPTIONS\r\n" +
            "Access-Control-Allow-Headers: Range, Content-Type, Accept-Encoding, Accept, Origin, If-Range, Cache-Control, Pragma\r\n" +
            "Access-Control-Expose-Headers: Accept-Ranges, Content-Length, Content-Range, Content-Type\r\n";
    final boolean head;
    private final String range, allowOrigin;
    long start, length;

    private CastRequest(boolean head, String range, String allowOrigin) {
        this.head = head;
        this.range = range;
        this.allowOrigin = allowOrigin;
    }

    // El receptor web puede exigir un origen explícito en OPTIONS y en el GET.
    // Nunca conceder credenciales ni copiar una lista de orígenes o rutas.
    private static String corsOrigin(String value) {
        if (value == null || value.length() > 320) return "";
        if (!"null".equals(value)) {
            try {
                URI origin = URI.create(value);
                if (!("https".equalsIgnoreCase(origin.getScheme()) || "http".equalsIgnoreCase(origin.getScheme()))
                        || origin.getHost() == null || origin.getRawUserInfo() != null || origin.getPort() > 65535
                        || origin.getRawQuery() != null || origin.getRawFragment() != null
                        || !origin.getRawPath().isEmpty()) return "";
            } catch (IllegalArgumentException invalid) { return ""; }
        }
        return "Access-Control-Allow-Origin: " + value + "\r\n";
    }

    // Un navegador normaliza [0:0:0:0:0:0:0:1] a [::1]. Solo se comparan
    // literales numéricos y se conserva la comprobación del puerto exacto.
    private static boolean sameHost(String host, String value) {
        if (host.equalsIgnoreCase(value)) return true;
        int end = host.indexOf("]:");
        if (end < 0 || !value.endsWith(host.substring(end))) return false;
        String ip = value.substring(0, value.length() - (host.length() - end));
        if (ip.length() > 40 || !ip.matches("\\[[0-9a-fA-F:]+") || !ip.contains(":")) return false;
        try {
            return InetAddress.getByName(host.substring(1, end)).equals(InetAddress.getByName(ip.substring(1)));
        } catch (UnknownHostException invalid) { return false; }
    }

    private static void reply(OutputStream out, String status, String extra, long length) throws IOException {
        String message = "HTTP/1.1 " + status + "\r\nConnection: close\r\nCache-Control: no-store\r\n" +
                "X-Content-Type-Options: nosniff\r\n" + CORS + extra +
                (length < 0 ? "" : "Content-Length: " + length + "\r\n") + "\r\n";
        out.write(message.getBytes(StandardCharsets.US_ASCII));
    }

    static CastRequest error(OutputStream out, String status) throws IOException {
        reply(out, status, "", 0);
        return null;
    }

    static CastRequest read(InputStream input, OutputStream out, String host, String path) throws IOException {
        byte[] bytes = new byte[MAX_HEADER];
        int n = 0;
        headers: while (true) {
            if (n == bytes.length) return error(out, "431 Request Header Fields Too Large");
            int count = input.read(bytes, n, bytes.length - n);
            if (count < 0) throw new EOFException();
            int previous = n;
            n += count;
            for (int i = Math.max(3, previous); i<n; i++) {
                if (bytes[i-3]=='\r' && bytes[i-2]=='\n' && bytes[i-1]=='\r' && bytes[i]=='\n') {
                    if (i != n-1) return error(out, "400 Bad Request");
                    break headers;
                }
            }
        }
        String[] lines = new String(bytes, 0, n, StandardCharsets.ISO_8859_1).split("\r\n");
        if (lines.length == 0 || lines.length > 65) return error(out, "400 Bad Request");
        String[] line = lines[0].split(" ", -1);
        if (line.length != 3 || !("HTTP/1.1".equals(line[2]) || "HTTP/1.0".equals(line[2])))
            return error(out, "400 Bad Request");
        if (!line[1].equals(path)) return error(out, "404 Not Found");
        String range = null, origin = null;
        boolean hasHost = false;
        for (int i=1; i<lines.length; i++) {
            String s = lines[i];
            int colon = s.indexOf(':');
            if (colon <= 0 || s.indexOf('\n') >= 0 || s.indexOf('\r') >= 0 || s.charAt(0) <= ' ')
                return error(out, "400 Bad Request");
            String field = s.substring(0, colon);
            String value = s.substring(colon+1).trim();
            if ("Host".equalsIgnoreCase(field)) {
                if (hasHost || !sameHost(host, value)) return error(out, "400 Bad Request");
                hasHost = true;
            } else if ("Origin".equalsIgnoreCase(field)) {
                if (origin != null) return error(out, "400 Bad Request");
                origin = value;
            } else if ("Range".equalsIgnoreCase(field)) {
                if (range != null) return error(out, "400 Bad Request");
                range = value;
            } else if ("Transfer-Encoding".equalsIgnoreCase(field) ||
                    ("Content-Length".equalsIgnoreCase(field) && !"0".equals(value))) {
                return error(out, "400 Bad Request");
            }
        }
        if (!hasHost && "HTTP/1.1".equals(line[2])) return error(out, "400 Bad Request");
        String allowOrigin = corsOrigin(origin);
        switch (line[0]) {
            case "GET": case "HEAD": return new CastRequest("HEAD".equals(line[0]), range, allowOrigin);
            case "OPTIONS":
                reply(out, "204 No Content", allowOrigin + "Access-Control-Allow-Private-Network: true\r\n", -1);
                return null;
            default:
                reply(out, "405 Method Not Allowed", "Allow: GET, HEAD, OPTIONS\r\n", 0);
                return null;
        }
    }

    /** Si el origen no comunica el tamaño, se ignora Range y se transmite
     * hasta EOF. Evita inventar un total o anunciar búsquedas imposibles. */
    boolean begin(OutputStream out, String type, long size) throws IOException {
        String headers = allowOrigin + "Content-Type: " + type + "\r\nAccept-Ranges: " + (size < 0 ? "none" : "bytes") + "\r\n";
        if (range == null || size < 0) {
            length = size;
            reply(out, "200 OK", headers, length);
        } else {
            if (!select(size)) {
                reply(out, "416 Range Not Satisfiable", allowOrigin + "Content-Range: bytes */" + size + "\r\n", 0);
                return false;
            }
            reply(out, "206 Partial Content", headers + "Content-Range: bytes " + start + "-" +
                    (start + length - 1) + "/" + size + "\r\n", length);
        }
        return !head;
    }

    private boolean select(long size) {
        Matcher m = RANGE.matcher(range);
        if (!m.matches() || size <= 0) return false;
        long last = size - 1;
        try {
            if (m.group(1).isEmpty()) {
                start = Math.max(0, size - Long.parseLong(m.group(2)));
            } else {
                start = Long.parseLong(m.group(1));
                if (!m.group(2).isEmpty()) last = Math.min(last, Long.parseLong(m.group(2)));
            }
        } catch (NumberFormatException invalid) { return false; }
        if (start > last) return false;
        length = last - start + 1;
        return true;
    }
}
