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

    /**
     * The same in lines, and the fields of every object by their name, so that two answers that only write them in another order read the same.
     * No number or word is written another way; fields of the same name stay as they came. {@code cut}: the end is missing, what is there is
     * written as far as it goes. null = it is not an object or a list, or it is broken.
     */
    static byte[] sorted(byte[] b, int from, int end, boolean cut) {
        Tree t = tree(b, from, end, cut, true);
        return t == null ? null : t.lines(t.all);
    }

    /**
     * V_16.23: the same for two answers that are read beside each other. The first one keeps the order it came in, the second one has the
     * fields of the first in that order and its own ones behind the field they came after. null = that one is no object or list.
     */
    static byte[][] beside(byte[] a, boolean cutA, byte[] b, boolean cutB) {
        Tree x = a == null ? null : tree(a, 0, a.length, cutA, false), y = b == null ? null : tree(b, 0, b.length, cutB, false);
        Part like = y == null ? null : y.all;
        if (x != null && y != null) {
            try {
                like = y.like(x, x.all, y.all);
            } catch (StackOverflowError e) {
                like = y.all;                                  // too deep to be put in order: as it came
            }
        }
        return new byte[][] {x == null ? null : x.lines(x.all), y == null ? null : y.lines(like)};
    }

    /** An object or a list, and the letters it was read from. */
    private record Tree(byte[] b, Part all, Sorter s) {
        byte[] lines(Part p) {
            ByteArrayOutputStream out = new ByteArrayOutputStream(b.length * 5 / 4);
            s.write(p, 0, out);
            return out.toByteArray();
        }

        private String name(Field f) {
            return latin(b, f.from, f.to);
        }

        Part like(Tree other, Part model, Part own) {
            if (own.open == 0 || model.open != own.open || own.in.isEmpty() || model.in.isEmpty()) {
                return own;
            }
            java.util.List<Field> in = new java.util.ArrayList<>(own.in.size());
            if (own.open == '[') {
                for (int i = 0; i < own.in.size(); i++) {
                    Field f = own.in.get(i);
                    in.add(new Field(f.from, f.to, like(other, model.in.get(Math.min(i, model.in.size() - 1)).value, f.value)));
                }
                return new Part(own.open, own.from, own.to, in);
            }
            java.util.Map<String, Part> at = new java.util.HashMap<>();
            java.util.List<String> names = new java.util.ArrayList<>();
            for (Field f : model.in) {
                String n = other.name(f);
                names.add(n);
                at.putIfAbsent(n, f.value);
            }
            for (int i : CallDiff.order(names, own.in.stream().map(this::name).toList())) {
                Field f = own.in.get(i);
                Part m = at.get(name(f));
                in.add(m == null ? f : new Field(f.from, f.to, like(other, m, f.value)));
            }
            return new Part(own.open, own.from, own.to, in);
        }
    }

    private static Tree tree(byte[] b, int from, int end, boolean cut, boolean byName) {
        int i = from;
        while (i < end && space(b[i])) {
            i++;
        }
        while (!cut && end > i && space(b[end - 1])) {
            end--;
        }
        if (i >= end || b[i] != '{' && b[i] != '[') {
            return null;
        }
        try {
            if (!cut) {
                Json.parse(new String(b, i, end - i, StandardCharsets.UTF_8));
            }
            Sorter s = new Sorter(b, i, end, byName);
            Part all = s.part();
            if (!cut && s.at != end) {
                return null;
            }
            Tree t = new Tree(b, all, s);
            t.lines(all);                                        // too deep to be written is too deep
            return t;
        } catch (RuntimeException | StackOverflowError e) {
            return null;
        }
    }

    /** {@code open} 0 = a word or a number from..to; else its parts, each with the name before it when it is an object. */
    private record Part(byte open, int from, int to, java.util.List<Field> in) {
    }

    private record Field(int from, int to, Part value) {
    }

    private static final class Sorter {
        private final byte[] b;
        private final int end;
        private final boolean byName;
        private int at;

        Sorter(byte[] b, int from, int end, boolean byName) {
            this.b = b;
            this.byName = byName;
            this.end = end;
            at = from;
        }

        private void skip() {
            while (at < end && space(b[at])) {
                at++;
            }
        }

        private void words() {
            at++;
            while (at < end && b[at] != '"') {
                at += b[at] == '\\' ? 2 : 1;
            }
            at = Math.min(end, at + 1);
        }

        Part part() {
            skip();
            int from = at;
            if (at >= end) {
                return new Part((byte) 0, from, from, null);
            }
            byte c = b[at];
            if (c != '{' && c != '[') {
                if (c == '"') {
                    words();
                } else {
                    while (at < end && !space(b[at]) && b[at] != ',' && b[at] != '}' && b[at] != ']') {
                        at++;
                    }
                }
                return new Part((byte) 0, from, at, null);
            }
            at++;
            java.util.List<Field> in = new java.util.ArrayList<>();
            for (skip(); at < end && b[at] != '}' && b[at] != ']'; skip()) {
                int name = at, to = at;
                if (c == '{') {
                    if (b[at] != '"') {
                        throw new IllegalArgumentException("no name");
                    }
                    words();
                    to = at;
                    skip();
                    if (at < end && b[at++] != ':') {
                        throw new IllegalArgumentException("no value");
                    }
                }
                in.add(new Field(name, to, part()));
                skip();
                if (at < end && b[at] == ',') {
                    at++;
                }
            }
            at = Math.min(end, at + 1);
            if (c == '{' && byName) {
                in.sort((x, y) -> java.util.Arrays.compareUnsigned(b, x.from, x.to, b, y.from, y.to));
            }
            return new Part(c, from, at, in);
        }

        void write(Part p, int depth, ByteArrayOutputStream out) {
            if (p.open == 0) {
                out.write(b, p.from, p.to - p.from);
                return;
            }
            out.write(p.open);
            for (int i = 0; i < p.in.size(); i++) {
                Field f = p.in.get(i);
                line(out, depth + 1);
                if (f.to > f.from) {
                    out.write(b, f.from, f.to - f.from);
                    out.write(':');
                    out.write(' ');
                }
                write(f.value, depth + 1, out);
                if (i + 1 < p.in.size()) {
                    out.write(',');
                }
            }
            if (!p.in.isEmpty()) {
                line(out, depth);
            }
            out.write(p.open == '{' ? '}' : ']');
        }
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
