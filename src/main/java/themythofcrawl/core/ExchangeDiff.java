package themythofcrawl.core;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.BitSet;
import java.util.Deque;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;
import java.util.zip.GZIPInputStream;

/**
 * V_16.14: two exchanges as text next to each other, the lines that differ marked. JSON is written one value per line first, so that
 * one changed value does not mark the whole reply. Cookies, tokens and passwords are not shown, but a line whose hidden part differs is
 * marked like any other. V_16.21: the fields of JSON stand by their name, so another order is no difference; every line counts, however
 * long the answer is, up to {@link #BODY_MAX}. Pure.
 */
public final class ExchangeDiff {
    /** What of a longer body is compared: 2 MB. */
    public static final int BODY_MAX = 2 << 20;
    private static final int LINES_MAX = 4_000, LINE_MAX = 2_000;
    /** Above this many comparisons in one stretch the lines that are there only once on both sides are matched first. */
    private static final long EXACT_MAX = 6_000_000, EXACT_ALL = 60_000_000;
    private static final Pattern SECRET = Pattern.compile("(?i).*(authorization|cookie|token|secret|session|password|api-?key|x-auth).*");

    /** What of the exchanges is put next to each other. */
    public enum Part {
        BODY, HEAD, REQUEST
    }

    /**
     * One side: its lines, blank ones filled in so that both sides have the same number, which of them differ, and which are only filled in.
     */
    public record Side(List<String> lines, BitSet marked, BitSet filled) {
        public String text() {
            return String.join("\n", lines);
        }
    }

    /**
     * {@code different}: how many lines differ on the right, or on the left where the right has none. {@code total}: lines on each side.
     * {@code cut}: a body was longer than what is compared.
     */
    public record Both(Side left, Side right, int different, int total, boolean cut) {
        /** For a place that cannot show that many lines; the numbers are still those of everything. */
        public Both first(int most) {
            return total <= most ? this : new Both(first(left, most), first(right, most), different, total, cut);
        }

        private Side first(Side s, int most) {
            if (s.lines.size() <= most) {
                return s;
            }
            List<String> l = new ArrayList<>(s.lines.subList(0, most));
            l.add("(còn " + (s.lines.size() - most) + " dòng không hiện)");
            return new Side(l, s.marked.get(0, most), s.filled.get(0, most));
        }
    }

    record Line(String shown, String real) {
    }

    /** What is read out of a message. */
    static final class Text1 {
        final List<Line> lines = new ArrayList<>();
        /** Letters of a line that are kept to be shown. All of them are compared. */
        final int longest;
        boolean cut;

        Text1() {
            this(LINE_MAX);
        }

        Text1(int longest) {
            this.longest = longest;
        }
    }

    private ExchangeDiff() {
    }

    /** Null messages = nothing on that side. {@code open}: cookies and tokens are shown. */
    public static Both of(byte[] leftReq, byte[] leftResp, byte[] rightReq, byte[] rightResp, boolean open) {
        return both(lines(leftReq, leftResp, open), lines(rightReq, rightResp, open)).first(LINES_MAX);
    }

    /** One part of both exchanges, every line of it. Cookies and tokens are never shown, and neither is a header of {@code hidden} (small letters). */
    public static Both of(Part part, byte[] leftReq, byte[] leftResp, byte[] rightReq, byte[] rightResp, Set<String> hidden) {
        return both(part(part, leftReq, leftResp, hidden), part(part, rightReq, rightResp, hidden));
    }

    private static Text1 part(Part part, byte[] req, byte[] resp, Set<String> hidden) {
        Text1 out = new Text1();
        byte[] msg = part == Part.REQUEST ? req : resp;
        if (msg != null && msg.length > 0) {
            if (part == Part.REQUEST) {
                message(msg, false, hidden, out);
            } else {
                Text1 top = new Text1();
                String[] about = head(msg, false, hidden, top);
                List<Line> head = top.lines;
                if (part == Part.BODY) {
                    body(msg, about, false, out);
                } else if (!head.isEmpty()) {
                    out.lines.add(head.remove(0));
                    head.sort(java.util.Comparator.comparing(l -> l.shown.substring(0, Math.max(0, l.shown.indexOf(':'))).toLowerCase(Locale.ROOT)));
                    out.lines.addAll(head);                  // where a header stands says nothing
                }
            }
        }
        return out;
    }

    private static Both both(Text1 a, Text1 b) {
        if (a.lines.isEmpty() || b.lines.isEmpty()) {
            return new Both(side(a.lines, List.of(), List.of()), side(b.lines, List.of(), List.of()), 0, Math.max(a.lines.size(), b.lines.size()), a.cut || b.cut);
        }
        return align(a.lines, b.lines, a.cut || b.cut);
    }

    /** One exchange as text. */
    public static String text(byte[] req, byte[] resp, boolean open) {
        List<String> l = lines(req, resp, open).lines.stream().map(Line::shown).toList();
        return String.join("\n", l.size() <= LINES_MAX ? l : l.subList(0, LINES_MAX)) + (l.size() <= LINES_MAX ? "" : "\n(còn " + (l.size() - LINES_MAX) + " dòng không hiện)");
    }

    private static Side side(List<Line> l, List<Integer> marked, List<Integer> filled) {
        BitSet m = new BitSet(), f = new BitSet();
        marked.forEach(m::set);
        filled.forEach(f::set);
        return new Side(l.stream().map(Line::shown).toList(), m, f);
    }

    // ------------------------------------------------------------------ text
    private static Text1 lines(byte[] req, byte[] resp, boolean open) {
        Text1 out = new Text1();
        message(req, open, Set.of(), out);
        if (req != null && resp != null) {
            out.lines.add(new Line("", ""));
        }
        message(resp, open, Set.of(), out);
        return out;
    }

    private static void message(byte[] msg, boolean open, Set<String> hidden, Text1 out) {
        if (msg == null || msg.length == 0) {
            return;
        }
        String[] about = head(msg, open, hidden, out);
        int off = HttpBytes.bodyOffset(msg);
        if (off >= 0 && off < msg.length) {
            out.lines.add(new Line("", ""));
            body(msg, about, open, out);
        }
    }

    /**
     * V_16.23: two messages in full, to be read beside each other: the second one has its headers and the fields of its JSON in the order of the
     * first, for where they stand says nothing.
     */
    static void messages(byte[] left, byte[] right, Text1 a, Text1 b) {
        String[] x = left == null || left.length == 0 ? null : head(left, true, Set.of(), a), y = right == null || right.length == 0 ? null : head(right, true, Set.of(), b);
        if (!a.lines.isEmpty() && b.lines.size() > 1) {
            List<Line> own = new ArrayList<>(b.lines);
            List<Integer> to = CallDiff.order(a.lines.stream().skip(1).map(ExchangeDiff::name).toList(), own.stream().skip(1).map(ExchangeDiff::name).toList());
            for (int i = 0; i < to.size(); i++) {
                b.lines.set(i + 1, own.get(to.get(i) + 1));
            }
        }
        byte[] p = x == null ? null : content(left, x, a), q = y == null ? null : content(right, y, b);
        boolean cutP = p != null && p.length > BODY_MAX, cutQ = q != null && q.length > BODY_MAX;
        byte[][] json = RawHttp.beside(cutP ? Arrays.copyOf(p, BODY_MAX) : p, cutP, cutQ ? Arrays.copyOf(q, BODY_MAX) : q, cutQ);
        if (p != null) {
            text(p, json[0], true, a);
        }
        if (q != null) {
            text(q, json[1], true, b);
        }
    }

    private static String name(Line l) {
        int colon = l.shown.indexOf(':');
        return colon < 0 ? l.shown : l.shown.substring(0, colon).trim().toLowerCase(Locale.ROOT);
    }

    /** What is in the body after the empty line, null = there is none or it was said what it is. */
    private static byte[] content(byte[] msg, String[] about, Text1 out) {
        int off = HttpBytes.bodyOffset(msg);
        if (off < 0 || off >= msg.length) {
            return null;
        }
        out.lines.add(new Line("", ""));
        return unpacked(msg, off, about, out);
    }

    /** @return the type of the body and how it is packed, both in small letters */
    private static String[] head(byte[] msg, boolean open, Set<String> hidden, Text1 out) {
        int off = HttpBytes.bodyOffset(msg);
        String[] h = new String(msg, 0, off < 0 ? Math.min(msg.length, BODY_MAX) : off, StandardCharsets.UTF_8).split("\r?\n");
        String type = "", coding = "";
        for (int i = 0; i < h.length; i++) {
            if (h[i].isEmpty()) {
                continue;
            }
            int colon = h[i].indexOf(':');
            String name = i == 0 || colon < 0 ? "" : h[i].substring(0, colon).trim();
            if ("Content-Type".equalsIgnoreCase(name)) {
                type = h[i].substring(colon + 1).trim().toLowerCase(Locale.ROOT);
            } else if ("Content-Encoding".equalsIgnoreCase(name)) {
                coding = h[i].substring(colon + 1).trim().toLowerCase(Locale.ROOT);
            }
            String shown = open ? h[i] : !name.isEmpty() && (SECRET.matcher(name).matches() || hidden.contains(name.toLowerCase(Locale.ROOT))) ? name + ": (đang ẩn)" : name.isEmpty() ? ActivityLog.redact(h[i]) : h[i];
            // the clock of the site differs every time and says nothing
            add(out, shown, "Date".equalsIgnoreCase(name) ? "Date" : h[i]);
        }
        return new String[] {type, coding};
    }

    private static void body(byte[] msg, String[] about, boolean open, Text1 out) {
        int off = HttpBytes.bodyOffset(msg);
        if (off < 0 || off >= msg.length) {
            return;
        }
        byte[] body = unpacked(msg, off, about, out);
        if (body != null) {
            text(body, RawHttp.sorted(body, 0, Math.min(body.length, BODY_MAX), body.length > BODY_MAX), open, out);
        }
    }

    /** The body as text, null = it is none, and that is said. */
    private static byte[] unpacked(byte[] msg, int off, String[] about, Text1 out) {
        byte[] body = unpack(msg, off, about[1]);
        if (body == null || binary(body, about[0])) {
            out.lines.add(new Line("(" + (about[0].isEmpty() ? "nội dung nhị phân" : about[0]) + ", " + (msg.length - off) + " byte)",
                    Arrays.hashCode(Arrays.copyOfRange(msg, off, msg.length)) + " " + (msg.length - off)));
            return null;
        }
        return body;
    }

    /** {@code json}: the same in lines, null = it is something else. */
    private static void text(byte[] body, byte[] json, boolean open, Text1 out) {
        boolean cut = body.length > BODY_MAX;
        int end = Math.min(body.length, BODY_MAX);
        String text = json != null ? new String(json, StandardCharsets.UTF_8) : new String(body, 0, end, StandardCharsets.UTF_8);
        for (String l : text.split("\r?\n", -1)) {
            // the comma only says that another field follows
            add(out, open ? l : ActivityLog.redact(l), json != null && l.endsWith(",") ? l.substring(0, l.length() - 1) : l);
        }
        if (cut) {
            out.cut = true;
            out.lines.add(new Line("(chỉ so " + BODY_MAX / (1 << 20) + " MB đầu, cả nội dung dài " + (body.length > BODY_MAX + 1 ? body.length + " byte" : "hơn") + ")", ""));
        }
    }

    private static void add(Text1 out, String shown, String real) {
        String s = shown;
        if (s.length() > out.longest) {
            int end = Character.isHighSurrogate(s.charAt(out.longest - 1)) ? out.longest - 1 : out.longest;
            s = s.substring(0, end) + (out.longest > LINE_MAX ? "... (còn " + (s.length() - end) + " ký tự không hiện)" : "...");
        }
        out.lines.add(new Line(s.replace('\t', ' '), real));
    }

    private static byte[] unpack(byte[] msg, int off, String coding) {
        int n = msg.length - off;
        boolean gzip = n > 2 && (msg[off] & 0xff) == 0x1f && (msg[off + 1] & 0xff) == 0x8b;
        if (!gzip) {
            return coding.isEmpty() || "identity".equals(coding) || printable(msg, off) ? Arrays.copyOfRange(msg, off, msg.length) : null;
        }
        try (GZIPInputStream in = new GZIPInputStream(new ByteArrayInputStream(msg, off, n))) {
            return in.readNBytes(BODY_MAX + 1);
        } catch (IOException broken) {
            return null;
        }
    }

    private static boolean binary(byte[] b, String type) {
        return type.startsWith("image/") && !type.contains("svg") || type.startsWith("font/") || type.startsWith("audio/") || type.startsWith("video/")
                || !printable(b, 0);
    }

    private static boolean printable(byte[] b, int off) {
        int odd = 0, n = Math.min(b.length, off + 2_000);
        for (int i = off; i < n; i++) {
            int c = b[i] & 0xff;
            if (c == 0) {
                return false;
            }
            if (c < 9 || c > 13 && c < 32) {
                odd++;
            }
        }
        return odd * 20 <= n - off;
    }

    // ------------------------------------------------------------------ comparing
    private static Both align(List<Line> a, List<Line> b, boolean cut) {
        int n = a.size(), m = b.size();
        Map<String, Integer> ids = new HashMap<>();
        int[] pair = pairs(ids(a, ids), ids(b, ids));
        List<Line> x = new ArrayList<>(Math.max(n, m)), y = new ArrayList<>(Math.max(n, m));
        List<Integer> mx = new ArrayList<>(), my = new ArrayList<>(), fx = new ArrayList<>(), fy = new ArrayList<>();
        Line none = new Line("", "");
        int different = 0, i = 0, j = 0;
        while (i < n || j < m) {
            int k = i;
            while (k < n && pair[k] < 0) {
                k++;
            }
            int to = k < n ? pair[k] : m;
            int left = k - i, right = to - j;
            for (int l = 0; l < Math.max(left, right); l++) {
                (l < left ? mx : fx).add(x.size());
                (l < right ? my : fy).add(y.size());
                x.add(l < left ? a.get(i + l) : none);
                y.add(l < right ? b.get(j + l) : none);
            }
            different += Math.max(left, right);
            i = k;
            j = to;
            if (i < n) {
                x.add(a.get(i++));
                y.add(b.get(j++));
            }
        }
        return new Both(side(x, mx, fx), side(y, my, fy), different, x.size(), cut);
    }

    static int[] ids(List<Line> l, Map<String, Integer> ids) {
        int[] out = new int[l.size()];
        for (int i = 0; i < out.length; i++) {
            out[i] = ids.computeIfAbsent(l.get(i).real, k -> ids.size());
        }
        return out;
    }

    /** For every line of a its partner in b, -1 = none; partners are in order. */
    static int[] pairs(int[] a, int[] b) {
        int[] out = new int[a.length];
        Arrays.fill(out, -1);
        Deque<int[]> todo = new ArrayDeque<>();
        todo.push(new int[] {0, a.length, 0, b.length});
        long left = EXACT_ALL;
        while (!todo.isEmpty()) {
            int[] s = todo.pop();
            int i = s[0], n = s[1], j = s[2], m = s[3];
            while (i < n && j < m && a[i] == b[j]) {
                out[i++] = j++;
            }
            while (n > i && m > j && a[n - 1] == b[m - 1]) {
                out[--n] = --m;
            }
            long size = (long) (n - i) * (m - j);
            if (size == 0) {
                continue;
            }
            if (size <= Math.min(EXACT_MAX, left)) {
                left -= size;
                exact(a, i, n, b, j, m, out);
                continue;
            }
            List<int[]> sure = once(a, i, n, b, j, m);
            if (sure.isEmpty()) {
                near(a, i, n, b, j, m, out);
                continue;
            }
            for (int[] p : sure) {
                out[p[0]] = p[1];
                todo.push(new int[] {i, p[0], j, p[1]});
                i = p[0] + 1;
                j = p[1] + 1;
            }
            todo.push(new int[] {i, n, j, m});
        }
        return out;
    }

    /** As many partners as there can be. */
    private static void exact(int[] a, int from, int n, int[] b, int at, int m, int[] out) {
        int p = n - from, q = m - at;
        int[][] len = new int[p + 1][q + 1];
        for (int i = p - 1; i >= 0; i--) {
            for (int j = q - 1; j >= 0; j--) {
                len[i][j] = a[from + i] == b[at + j] ? len[i + 1][j + 1] + 1 : Math.max(len[i + 1][j], len[i][j + 1]);
            }
        }
        for (int i = 0, j = 0; i < p && j < q;) {
            if (a[from + i] == b[at + j]) {
                out[from + i++] = at + j++;
            } else if (len[i + 1][j] >= len[i][j + 1]) {
                i++;
            } else {
                j++;
            }
        }
    }

    /** Lines that are there exactly once on both sides, as many of them as stand in the same order. */
    private static List<int[]> once(int[] a, int from, int n, int[] b, int at, int m) {
        Map<Integer, int[]> seen = new HashMap<>();                        // times in a, times in b, where in b
        for (int i = from; i < n; i++) {
            seen.computeIfAbsent(a[i], k -> new int[3])[0]++;
        }
        for (int j = at; j < m; j++) {
            int[] c = seen.get(b[j]);
            if (c != null) {
                c[1]++;
                c[2] = j;
            }
        }
        List<int[]> all = new ArrayList<>();
        for (int i = from; i < n; i++) {
            int[] c = seen.get(a[i]);
            if (c[0] == 1 && c[1] == 1) {
                all.add(new int[] {i, c[2]});
            }
        }
        int[] last = new int[all.size()], before = new int[all.size()];    // the end of the best row of each length
        int size = 0;
        for (int i = 0; i < before.length; i++) {
            int lo = 0, hi = size;
            while (lo < hi) {
                int mid = (lo + hi) >>> 1;
                if (all.get(last[mid])[1] < all.get(i)[1]) {
                    lo = mid + 1;
                } else {
                    hi = mid;
                }
            }
            before[i] = lo == 0 ? -1 : last[lo - 1];
            last[lo] = i;
            size = Math.max(size, lo + 1);
        }
        int[][] out = new int[size][];
        for (int i = size == 0 ? -1 : last[size - 1], k = size - 1; k >= 0; i = before[i], k--) {
            out[k] = all.get(i);
        }
        return Arrays.asList(out);
    }

    /** A long stretch of lines that come again and again: the next one that is not far away. */
    private static void near(int[] a, int from, int n, int[] b, int at, int m, int[] out) {
        Map<Integer, List<Integer>> where = new HashMap<>();
        for (int j = at; j < m; j++) {
            where.computeIfAbsent(b[j], k -> new ArrayList<>()).add(j);
        }
        int next = at;
        for (int i = from; i < n; i++) {
            List<Integer> l = where.get(a[i]);
            int k = l == null ? -1 : java.util.Collections.binarySearch(l, next);
            k = k < 0 && l != null ? -k - 1 : k;
            if (l != null && k < l.size() && l.get(k) - next < 200) {
                out[i] = l.get(k);
                next = l.get(k) + 1;
            }
        }
    }
}
