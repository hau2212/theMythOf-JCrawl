package themythofcrawl.core;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.BitSet;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Pattern;
import java.util.zip.GZIPInputStream;

/**
 * V_16.14: two exchanges as text next to each other, the lines that differ marked. JSON is written one value per line first, so that
 * one changed value does not mark the whole reply. Cookies, tokens and passwords are not shown, but a line whose hidden part differs is
 * marked like any other. Pure.
 */
public final class ExchangeDiff {
    private static final int BODY_MAX = 300_000, LINES_MAX = 4_000, LINE_MAX = 2_000;
    /** Above this many comparisons only lines that are nowhere on the other side are marked. */
    private static final long EXACT_MAX = 6_000_000;
    private static final Pattern SECRET = Pattern.compile("(?i).*(authorization|cookie|token|secret|session|password|api-?key|x-auth).*");

    /** One side: its lines, blank ones filled in so that both sides have the same number, and which of them differ. */
    public record Side(List<String> lines, BitSet marked) {
        public String text() {
            return String.join("\n", lines);
        }
    }

    /** {@code different}: how many lines differ on the right, or on the left where the right has none. */
    public record Both(Side left, Side right, int different) {
    }

    private record Line(String shown, String real) {
    }

    private ExchangeDiff() {
    }

    /** Null messages = nothing on that side. {@code open}: cookies and tokens are shown. */
    public static Both of(byte[] leftReq, byte[] leftResp, byte[] rightReq, byte[] rightResp, boolean open) {
        List<Line> a = lines(leftReq, leftResp, open), b = lines(rightReq, rightResp, open);
        if (a.isEmpty() || b.isEmpty()) {
            return new Both(side(a, List.of()), side(b, List.of()), 0);
        }
        return align(a, b);
    }

    /** One exchange as text. */
    public static String text(byte[] req, byte[] resp, boolean open) {
        return String.join("\n", lines(req, resp, open).stream().map(Line::shown).toList());
    }

    private static Side side(List<Line> l, List<Integer> marked) {
        BitSet m = new BitSet();
        marked.forEach(m::set);
        return new Side(l.stream().map(Line::shown).toList(), m);
    }

    // ------------------------------------------------------------------ text
    private static List<Line> lines(byte[] req, byte[] resp, boolean open) {
        List<Line> out = new ArrayList<>();
        message(req, open, out);
        if (req != null && resp != null) {
            out.add(new Line("", ""));
        }
        message(resp, open, out);
        if (out.size() > LINES_MAX) {
            int more = out.size() - LINES_MAX;
            out = new ArrayList<>(out.subList(0, LINES_MAX));
            out.add(new Line("(còn " + more + " dòng không hiện)", ""));
        }
        return out;
    }

    private static void message(byte[] msg, boolean open, List<Line> out) {
        if (msg == null || msg.length == 0) {
            return;
        }
        int off = HttpBytes.bodyOffset(msg);
        String head = new String(msg, 0, off < 0 ? Math.min(msg.length, BODY_MAX) : off, StandardCharsets.UTF_8);
        String[] h = head.split("\r?\n");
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
            String shown = open ? h[i] : !name.isEmpty() && SECRET.matcher(name).matches() ? name + ": (đang ẩn)" : name.isEmpty() ? ActivityLog.redact(h[i]) : h[i];
            // the clock of the site differs every time and says nothing
            add(out, shown, "Date".equalsIgnoreCase(name) ? "Date" : h[i]);
        }
        if (off < 0 || off >= msg.length) {
            return;
        }
        out.add(new Line("", ""));
        byte[] body = unpack(msg, off, coding);
        if (body == null || binary(body, type)) {
            out.add(new Line("(" + Text.nz(type.isEmpty() ? "nội dung nhị phân" : type) + ", " + (msg.length - off) + " byte)",
                    java.util.Arrays.hashCode(java.util.Arrays.copyOfRange(msg, off, msg.length)) + " " + (msg.length - off)));
            return;
        }
        boolean cut = body.length > BODY_MAX;
        String text = new String(body, 0, Math.min(body.length, BODY_MAX), StandardCharsets.UTF_8);
        if (!cut && (text.trim().startsWith("{") || text.trim().startsWith("["))) {
            try {
                text = Json.pretty(Json.parse(text));
            } catch (RuntimeException notJson) {
                // shown as it came
            }
        }
        for (String l : text.split("\r?\n", -1)) {
            add(out, open ? l : ActivityLog.redact(l), l);
        }
        if (cut) {
            out.add(new Line("(cắt bớt, cả nội dung dài " + body.length + " byte)", ""));
        }
    }

    private static void add(List<Line> out, String shown, String real) {
        String s = shown.length() > LINE_MAX ? shown.substring(0, LINE_MAX) + "..." : shown;
        out.add(new Line(s.replace('\t', ' '), real));
    }

    private static byte[] unpack(byte[] msg, int off, String coding) {
        int n = msg.length - off;
        boolean gzip = n > 2 && (msg[off] & 0xff) == 0x1f && (msg[off + 1] & 0xff) == 0x8b;
        if (!gzip) {
            return coding.isEmpty() || "identity".equals(coding) || printable(msg, off) ? java.util.Arrays.copyOfRange(msg, off, msg.length) : null;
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
    private static Both align(List<Line> a, List<Line> b) {
        int from = 0, n = a.size(), m = b.size();
        while (from < n && from < m && a.get(from).real.equals(b.get(from).real)) {
            from++;
        }
        while (n > from && m > from && a.get(n - 1).real.equals(b.get(m - 1).real)) {
            n--;
            m--;
        }
        List<Line> x = new ArrayList<>(a.subList(0, from)), y = new ArrayList<>(b.subList(0, from));
        List<Integer> mx = new ArrayList<>(), my = new ArrayList<>();
        int[] pair = pairs(a, b, from, n, m);
        int different = 0, i = from, j = from;
        while (i < n || j < m) {
            int k = i;
            while (k < n && pair[k - from] < 0) {
                k++;
            }
            int to = k < n ? pair[k - from] : m;
            int left = k - i, right = to - j;
            for (int l = 0; l < Math.max(left, right); l++) {
                if (l < left) {
                    mx.add(x.size());
                }
                if (l < right) {
                    my.add(y.size());
                }
                x.add(l < left ? a.get(i + l) : new Line("", ""));
                y.add(l < right ? b.get(j + l) : new Line("", ""));
            }
            different += Math.max(left, right);
            i = k;
            j = to;
            if (i < n) {
                x.add(a.get(i++));
                y.add(b.get(j++));
            }
        }
        x.addAll(a.subList(n, a.size()));
        y.addAll(b.subList(m, b.size()));
        return new Both(side(x, mx), side(y, my), different);
    }

    /** For every line of a[from, n) its partner in b, -1 = none; partners are in order. */
    private static int[] pairs(List<Line> a, List<Line> b, int from, int n, int m) {
        int p = n - from, q = m - from;
        int[] out = new int[p];
        java.util.Arrays.fill(out, -1);
        if ((long) p * q > EXACT_MAX) {
            Map<String, List<Integer>> where = new HashMap<>();
            for (int j = from; j < m; j++) {
                where.computeIfAbsent(b.get(j).real, k -> new ArrayList<>()).add(j);
            }
            int next = from;
            for (int i = from; i < n; i++) {
                int at = next;
                Integer j = where.getOrDefault(a.get(i).real, List.of()).stream().filter(v -> v >= at).findFirst().orElse(null);
                if (j != null && j - next < 200) {
                    out[i - from] = j;
                    next = j + 1;
                }
            }
            return out;
        }
        int[][] len = new int[p + 1][q + 1];
        for (int i = p - 1; i >= 0; i--) {
            for (int j = q - 1; j >= 0; j--) {
                len[i][j] = a.get(from + i).real.equals(b.get(from + j).real) ? len[i + 1][j + 1] + 1 : Math.max(len[i + 1][j], len[i][j + 1]);
            }
        }
        for (int i = 0, j = 0; i < p && j < q;) {
            if (a.get(from + i).real.equals(b.get(from + j).real)) {
                out[i++] = from + j++;
            } else if (len[i + 1][j] >= len[i][j + 1]) {
                i++;
            } else {
                j++;
            }
        }
        return out;
    }
}
