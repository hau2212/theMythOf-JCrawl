package themythofcrawl.core;

import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * V_16.21: a request that was typed in, made fit to be sent. Works on bytes: a body with Vietnamese words, a picture or the lines of a
 * multipart form goes out exactly as it stood, only the headers are put right.
 */
public final class RawHttp {
    private static final Pattern LENGTH = Pattern.compile("(?im)^(Content-Length)[ \\t]*:[^\\r\\n]*");
    private static final Pattern CHUNKED = Pattern.compile("(?im)^Transfer-Encoding[ \\t]*:[^\\r\\n]*chunked");

    private RawHttp() {
    }

    /** Headers with CRLF, the empty line after them, a Content-Length (when there is one) that is the length of the body. The body is not touched. */
    public static byte[] wire(byte[] raw) {
        if (raw == null || raw.length == 0) {
            return new byte[0];
        }
        int body = HttpBytes.bodyOffset(raw);
        String head = latin(raw, 0, body).replace("\r\n", "\n").replace('\r', '\n');
        head = head.stripTrailing();
        Matcher m = LENGTH.matcher(head);
        if (m.find()) {
            head = m.replaceFirst(Matcher.quoteReplacement(m.group(1) + ": " + (raw.length - body)));
        }
        return join((head.replace("\n", "\r\n") + "\r\n\r\n").getBytes(StandardCharsets.ISO_8859_1), raw, body);
    }

    /** The same request with the Content-Length its body has; one that has a body and says nothing about its length gets the header. */
    public static byte[] length(byte[] raw) {
        if (raw == null || raw.length == 0) {
            return new byte[0];
        }
        int body = HttpBytes.bodyOffset(raw);
        if (body == raw.length && !blankLineAtTheEnd(raw)) {
            return raw;                                                  // headers only, not finished
        }
        String head = latin(raw, 0, body);
        int n = raw.length - body;
        Matcher m = LENGTH.matcher(head);
        if (m.find()) {
            head = m.replaceFirst(Matcher.quoteReplacement(m.group(1) + ": " + n));
        } else if (n > 0 && !CHUNKED.matcher(head).find()) {
            String nl = head.contains("\r\n") ? "\r\n" : "\n";
            head = head.stripTrailing() + nl + "Content-Length: " + n + nl + nl;
        }
        return join(head.getBytes(StandardCharsets.ISO_8859_1), raw, body);
    }

    private static boolean blankLineAtTheEnd(byte[] raw) {
        String end = latin(raw, Math.max(0, raw.length - 4), raw.length).replace("\r", "");
        return end.endsWith("\n\n");
    }

    /**
     * The JSON body in lines, two spaces for each level, with the right Content-Length; null when the body is not JSON. Only spaces between
     * the parts change: no number is written another way, no letter is lost, nothing is left out.
     */
    public static byte[] pretty(byte[] raw) {
        if (raw == null || raw.length == 0) {
            return null;
        }
        int at = HttpBytes.bodyOffset(raw);
        byte[] body = indent(raw, at);
        if (body == null) {
            return null;
        }
        ByteArrayOutputStream out = new ByteArrayOutputStream(at + body.length);
        out.write(raw, 0, at);
        out.writeBytes(body);
        return length(out.toByteArray());
    }

    /** null = it is not an object or a list. */
    static byte[] indent(byte[] b, int from) {
        int i = from, end = b.length;
        while (i < end && space(b[i])) {
            i++;
        }
        while (end > i && space(b[end - 1])) {
            end--;
        }
        if (i >= end || b[i] != '{' && b[i] != '[') {
            return null;
        }
        try {
            Json.parse(new String(b, i, end - i, StandardCharsets.UTF_8));
        } catch (RuntimeException | StackOverflowError e) {
            return null;
        }
        ByteArrayOutputStream out = new ByteArrayOutputStream((end - i) * 5 / 4);
        int depth = 0;
        boolean words = false, fresh = false;                            // inside "...", and right after { or [
        for (; i < end; i++) {
            byte c = b[i];
            if (words) {
                out.write(c);
                if (c == '\\' && i + 1 < end) {
                    out.write(b[++i]);
                } else if (c == '"') {
                    words = false;
                }
                continue;
            }
            if (space(c)) {
                continue;
            }
            if (c == '}' || c == ']') {
                depth--;
                if (!fresh) {
                    line(out, depth);
                }
                fresh = false;
                out.write(c);
                continue;
            }
            if (fresh) {
                line(out, depth);
                fresh = false;
            }
            out.write(c);
            switch (c) {
                case '"' -> words = true;
                case '{', '[' -> {
                    depth++;
                    fresh = true;
                }
                case ',' -> line(out, depth);
                case ':' -> out.write(' ');
                default -> { }
            }
        }
        return out.toByteArray();
    }

    private static void line(ByteArrayOutputStream out, int depth) {
        out.write('\n');
        for (int i = 0; i < depth * 2; i++) {
            out.write(' ');
        }
    }

    private static boolean space(byte c) {
        return c == ' ' || c == '\t' || c == '\n' || c == '\r';
    }

    private static String latin(byte[] b, int from, int to) {
        return new String(b, from, to - from, StandardCharsets.ISO_8859_1);
    }

    private static byte[] join(byte[] head, byte[] raw, int body) {
        byte[] out = java.util.Arrays.copyOf(head, head.length + raw.length - body);
        System.arraycopy(raw, body, out, head.length, raw.length - body);
        return out;
    }
}
