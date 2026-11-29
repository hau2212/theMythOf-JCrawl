package themythofcrawl.core;

import java.nio.charset.StandardCharsets;
import java.util.Locale;

/** Minimal reading of raw HTTP messages: status code, body offset, one header. */
public final class HttpBytes {
    private HttpBytes() {
    }

    /** Index of the first body byte (after the blank line), or the message length. */
    public static int bodyOffset(byte[] msg) {
        if (msg == null) {
            return 0;
        }
        for (int i = 0; i + 1 < msg.length; i++) {
            if (msg[i] == '\n') {
                if (msg[i + 1] == '\n') {
                    return i + 2;
                }
                if (msg[i + 1] == '\r' && i + 2 < msg.length && msg[i + 2] == '\n') {
                    return i + 3;
                }
            }
        }
        return msg.length;
    }

    public static Integer statusCode(byte[] resp) {
        if (resp == null || resp.length < 12) {
            return null;
        }
        int end = 0;
        while (end < resp.length && end < 512 && resp[end] != '\r' && resp[end] != '\n') {
            end++;
        }
        String[] parts = new String(resp, 0, end, StandardCharsets.ISO_8859_1).split(" ");
        if (parts.length < 2 || !parts[0].startsWith("HTTP/")) {
            return null;
        }
        try {
            return Integer.parseInt(parts[1].trim());
        } catch (NumberFormatException e) {
            return null;
        }
    }

    public static int bodyLength(byte[] msg) {
        return msg == null ? 0 : msg.length - bodyOffset(msg);
    }

    /** Value of the first header with this name (case-insensitive), or null. */
    public static String header(byte[] msg, String name) {
        if (msg == null) {
            return null;
        }
        String head = new String(msg, 0, bodyOffset(msg), StandardCharsets.ISO_8859_1);
        String want = name.toLowerCase(Locale.ROOT) + ":";
        for (String line : head.split("\r?\n")) {
            if (line.toLowerCase(Locale.ROOT).startsWith(want)) {
                return line.substring(want.length()).trim();
            }
        }
        return null;
    }

    /** V_11.7: the message with a header added (or replaced) right after the request / status line. */
    public static byte[] withHeader(byte[] msg, String name, String value) {
        byte[] clean = withoutHeader(msg, name);
        int eol = -1;
        for (int i = 0; i + 1 < clean.length; i++) {
            if (clean[i] == '\r' && clean[i + 1] == '\n') {
                eol = i;
                break;
            }
        }
        if (eol < 0) {
            return clean;
        }
        byte[] h = ("\r\n" + name + ": " + value).getBytes(java.nio.charset.StandardCharsets.ISO_8859_1);
        byte[] out = new byte[clean.length + h.length];
        System.arraycopy(clean, 0, out, 0, eol);
        System.arraycopy(h, 0, out, eol, h.length);
        System.arraycopy(clean, eol, out, eol + h.length, clean.length - eol);
        return out;
    }

    /** V_11.7: the message without any header of that name (head only; the body is untouched). */
    public static byte[] withoutHeader(byte[] msg, String name) {
        if (msg == null) {
            return null;
        }
        int body = bodyOffset(msg);
        int headEnd = body > 0 ? body : msg.length;
        String head = new String(msg, 0, headEnd, java.nio.charset.StandardCharsets.ISO_8859_1);
        String lower = "\r\n" + name.toLowerCase(java.util.Locale.ROOT) + ":";
        if (!head.toLowerCase(java.util.Locale.ROOT).contains(lower)) {
            return msg;
        }
        StringBuilder sb = new StringBuilder();
        String[] lines = head.split("\r\n", -1);
        for (int i = 0; i < lines.length; i++) {
            if (i > 0 && lines[i].toLowerCase(java.util.Locale.ROOT).startsWith(name.toLowerCase(java.util.Locale.ROOT) + ":")) {
                continue;
            }
            if (sb.length() > 0) {
                sb.append("\r\n");
            }
            sb.append(lines[i]);
        }
        byte[] h = sb.toString().getBytes(java.nio.charset.StandardCharsets.ISO_8859_1);
        byte[] out = new byte[h.length + msg.length - headEnd];
        System.arraycopy(h, 0, out, 0, h.length);
        System.arraycopy(msg, headEnd, out, h.length, msg.length - headEnd);
        return out;
    }
}
