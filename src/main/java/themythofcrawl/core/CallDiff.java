package themythofcrawl.core;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * V_16.23: two calls row by row, the request beside the request and the response beside the response, for the view that is read inside Burp:
 * nothing is hidden. A line stands beside the one with the same name (header, field of JSON), and inside a line only the words that differ
 * are marked. The rules for what counts are those of {@link ExchangeDiff}. Pure.
 */
public final class CallDiff {
    /** What of longer messages is shown. */
    static final int ROWS_MAX = 50_000;
    private static final int LINE_MAX = 40_000;
    private static final long WORDS_MAX = 250_000, LONG_MAX = 60_000_000;
    private static final int[] NONE = {};
    private static final Pattern FIELD = Pattern.compile("^\\s*(\"(?:[^\"\\\\]++|\\\\.)*+\")\\s*:"), HEADER = Pattern.compile("^([!#$%&'*+.^_`|~0-9A-Za-z-]+):");

    /**
     * @param left     what stands there, null = this side has nothing here
     * @param leftNo   which line of its message it is, from 1; 0 = none
     * @param leftBits the letters that differ: from, to, from, to...
     */
    public record Row(String left, String right, int leftNo, int rightNo, boolean differs, int[] leftBits, int[] rightBits) {
    }

    /**
     * @param places stretches of rows that differ, one after the other
     * @param lines  rows that differ
     * @param body   the first row of the body, or the number of rows
     * @param cut    more was there than is compared or shown
     */
    public record Message(List<Row> rows, int places, int lines, int body, boolean cut) {
    }

    public record Both(Message request, Message response, boolean two) {
        public int places() {
            return request.places + response.places;
        }

        public int lines() {
            return request.lines + response.lines;
        }

        public boolean cut() {
            return request.cut || response.cut;
        }
    }

    private CallDiff() {
    }

    /** Null messages = nothing on that side. A side without any message is not compared, the other one is just shown. */
    public static Both of(byte[] leftReq, byte[] leftResp, byte[] rightReq, byte[] rightResp) {
        boolean two = (leftReq != null || leftResp != null) && (rightReq != null || rightResp != null);
        return new Both(message(leftReq, rightReq, two), message(leftResp, rightResp, two), two);
    }

    private static Message message(byte[] left, byte[] right, boolean two) {
        ExchangeDiff.Text1 a = new ExchangeDiff.Text1(LINE_MAX), b = new ExchangeDiff.Text1(LINE_MAX);
        long[] spare = {4 * LONG_MAX};                      // for lines that are a page of their own
        ExchangeDiff.messages(left, right, a, b);
        List<ExchangeDiff.Line> x = a.lines, y = b.lines;
        Map<String, Integer> ids = new java.util.HashMap<>();
        int[] pair = ExchangeDiff.pairs(ExchangeDiff.ids(x, ids), ExchangeDiff.ids(y, ids));
        int bodyX = body(x), bodyY = body(y);
        List<Row> out = new ArrayList<>(Math.max(x.size(), y.size()));
        int i = 0, j = 0;
        while (i < x.size() || j < y.size()) {
            int k = i;
            while (k < x.size() && pair[k] < 0) {
                k++;
            }
            int to = k < x.size() ? pair[k] : y.size();
            if (k > i || to > j) {
                beside(x, i, k, y, j, to, two, spare, out);
            }
            i = k;
            j = to;
            if (i < x.size()) {
                out.add(new Row(x.get(i).shown(), y.get(j).shown(), ++i, ++j, false, NONE, NONE));
            }
        }
        int body = 0;
        while (body < out.size() && out.get(body).leftNo <= bodyX && out.get(body).rightNo <= bodyY) {
            body++;
        }
        int lines = 0, places = 0;
        for (int n = 0; n < out.size(); n++) {
            if (out.get(n).differs) {
                lines++;
                places += n == 0 || !out.get(n - 1).differs ? 1 : 0;
            }
        }
        boolean cut = a.cut || b.cut || out.size() > ROWS_MAX;
        return new Message(out.size() > ROWS_MAX ? List.copyOf(out.subList(0, ROWS_MAX)) : out, places, lines, Math.min(body, ROWS_MAX), cut);
    }

    /** How many lines are above the body: the head and the empty line after it. */
    private static int body(List<ExchangeDiff.Line> l) {
        for (int i = 1; i < l.size(); i++) {
            if (l.get(i).shown().isEmpty()) {
                return i + 1;
            }
        }
        return l.size();
    }

    /** Lines without a partner: those with the same name stand beside each other, then those without a name in their order. */
    private static void beside(List<ExchangeDiff.Line> x, int i, int n, List<ExchangeDiff.Line> y, int j, int m, boolean two, long[] spare, List<Row> out) {
        String[] a = names(x, i, n), b = names(y, j, m);
        Map<String, Integer> ids = new java.util.HashMap<>();
        int[] p = ExchangeDiff.pairs(numbers(a, ids), numbers(b, ids));
        int at = 0, to = 0;
        for (int k = 0; k <= p.length; k++) {
            if (k < p.length && p[k] < 0) {
                continue;
            }
            int end = k < p.length ? p[k] : b.length;
            while (at < k || to < end) {
                boolean l = at < k, r = to < end;
                if (l && r && a[at] == null && b[to] == null) {
                    out.add(row(x, i + at++, y, j + to++, two, spare));
                } else if (l && (a[at] != null || !r)) {
                    out.add(row(x, i + at++, y, -1, two, spare));
                } else {
                    out.add(row(x, -1, y, j + to++, two, spare));
                }
            }
            if (k < p.length) {
                out.add(row(x, i + at++, y, j + to++, two, spare));
            }
        }
    }

    private static Row row(List<ExchangeDiff.Line> x, int i, List<ExchangeDiff.Line> y, int j, boolean two, long[] spare) {
        String l = i < 0 ? null : x.get(i).shown(), r = j < 0 ? null : y.get(j).shown();
        int[][] bits = !two || l == null || r == null ? new int[][] {NONE, NONE} : words(l, r, spare);
        return new Row(l, r, i + 1, j + 1, two, bits[0], bits[1]);
    }

    /** What a line is about: the first line, a header, a field with how deep it is; null = just text. */
    private static String[] names(List<ExchangeDiff.Line> l, int from, int to) {
        String[] out = new String[to - from];
        int body = body(l);
        for (int i = 0; i < out.length; i++) {
            String s = l.get(from + i).shown();
            if (from + i == 0) {
                out[i] = "";
            } else if (from + i < body) {
                Matcher m = HEADER.matcher(s);
                out[i] = m.find() ? "h " + m.group(1).toLowerCase(Locale.ROOT) : null;
            } else {
                Matcher m = FIELD.matcher(s);
                out[i] = m.find() ? m.start(1) + " " + m.group(1) : null;
            }
        }
        return out;
    }

    private static int[] numbers(String[] names, Map<String, Integer> ids) {
        int[] out = new int[names.length];
        for (int i = 0; i < out.length; i++) {
            int n = ids.size();
            out[i] = names[i] == null ? n : ids.computeIfAbsent(names[i], k -> n);
            if (names[i] == null) {
                ids.put("\0" + n, n);                   // like no other one
            }
        }
        return out;
    }

    /**
     * In which order to take {@code own} so that it reads like {@code model}: the names both have in the order of the model, and each of the
     * others behind the one it came after.
     */
    static List<Integer> order(List<String> model, List<String> own) {
        Map<String, java.util.ArrayDeque<Integer>> of = new java.util.HashMap<>();
        for (int i = 0; i < own.size(); i++) {
            of.computeIfAbsent(own.get(i), k -> new java.util.ArrayDeque<>()).add(i);
        }
        boolean[] both = new boolean[own.size()];
        List<Integer> shared = new ArrayList<>();
        for (String n : model) {
            java.util.ArrayDeque<Integer> l = of.get(n);
            if (l != null && !l.isEmpty()) {
                int i = l.poll();
                both[i] = true;
                shared.add(i);
            }
        }
        Map<Integer, List<Integer>> behind = new java.util.HashMap<>();
        for (int i = 0, last = -1; i < own.size(); i++) {
            if (both[i]) {
                last = i;
            } else {
                behind.computeIfAbsent(last, k -> new ArrayList<>()).add(i);
            }
        }
        List<Integer> out = new ArrayList<>(behind.getOrDefault(-1, List.of()));
        for (int i : shared) {
            out.add(i);
            out.addAll(behind.getOrDefault(i, List.of()));
        }
        return out;
    }

    // ------------------------------------------------------------------ inside a line
    /** The letters that differ on both sides. */
    static int[][] words(String l, String r) {
        return words(l, r, new long[] {LONG_MAX});
    }

    private static int[][] words(String l, String r, long[] spare) {
        int[] a = split(l), b = split(r);
        int n = a.length - 1, m = b.length - 1, from = 0;
        while (from < n && from < m && same(l, a, from, r, b, from)) {
            from++;
        }
        while (n > from && m > from && same(l, a, n - 1, r, b, m - 1)) {
            n--;
            m--;
        }
        boolean[] x = new boolean[a.length], y = new boolean[b.length];
        Arrays.fill(x, from, n, true);
        Arrays.fill(y, from, m, true);
        long size = Math.min((long) (n - from) * (m - from), LONG_MAX);
        if (size <= WORDS_MAX || size <= spare[0]) {
            spare[0] -= size <= WORDS_MAX ? 0 : size;
            Map<String, Integer> ids = new java.util.HashMap<>();
            int[] p = ExchangeDiff.pairs(numbers(l, a, from, n, ids), numbers(r, b, from, m, ids));
            for (int i = 0; i < p.length; i++) {
                if (p[i] >= 0) {
                    x[from + i] = false;
                    y[from + p[i]] = false;
                }
            }
        }
        int[] left = bits(l, a, x), right = bits(r, b, y);
        if (left.length == 0 && right.length == 0) {
            return new int[][] {{0, l.length()}, {0, r.length()}};
        }
        return new int[][] {left, right};
    }

    private static boolean same(String l, int[] a, int i, String r, int[] b, int j) {
        int n = a[i + 1] - a[i];
        return n == b[j + 1] - b[j] && l.regionMatches(a[i], r, b[j], n);
    }

    private static int[] numbers(String s, int[] at, int from, int to, Map<String, Integer> ids) {
        int[] out = new int[to - from];
        for (int i = 0; i < out.length; i++) {
            out[i] = ids.computeIfAbsent(s.substring(at[from + i], at[from + i + 1]), k -> ids.size());
        }
        return out;
    }

    /** Where words, gaps and single signs begin; the last one is the end. */
    private static int[] split(String s) {
        int[] out = new int[s.length() + 1];
        int n = 0, was = -1;
        for (int i = 0; i < s.length();) {
            int c = s.codePointAt(i);
            int kind = Character.isLetterOrDigit(c) || c == '_' || Character.getType(c) == Character.NON_SPACING_MARK ? 1 : Character.isWhitespace(c) ? 2 : 3;
            if (kind != was || kind == 3) {
                out[n++] = i;
            }
            was = kind;
            i += Character.charCount(c);
        }
        out[n++] = s.length();
        return Arrays.copyOf(out, n);
    }

    /** One piece after another; a single sign or gap between two that differ belongs to them. */
    private static int[] bits(String s, int[] at, boolean[] differs) {
        List<int[]> out = new ArrayList<>();
        for (int i = 0; i + 1 < at.length; i++) {
            if (!differs[i]) {
                continue;
            }
            int[] last = out.isEmpty() ? null : out.get(out.size() - 1);
            if (last != null && at[i] - last[1] <= 1) {
                last[1] = at[i + 1];
            } else {
                out.add(new int[] {at[i], at[i + 1]});
            }
        }
        int[] flat = new int[out.size() * 2];
        for (int i = 0; i < out.size(); i++) {
            flat[2 * i] = out.get(i)[0];
            flat[2 * i + 1] = out.get(i)[1];
        }
        return flat;
    }

    // ------------------------------------------------------------------ in words
    /** Where they differ, for a list of calls: "cookie, mã 403, cả nội dung"; empty = they are the same. */
    public static String words(Both d) {
        if (!d.two || d.lines() == 0) {
            return "";
        }
        Set<String> out = new LinkedHashSet<>();
        about(d.request, true, out);
        about(d.response, false, out);
        return String.join(", ", out);
    }

    private static void about(Message m, boolean request, Set<String> out) {
        if (m.lines == 0) {
            return;
        }
        if (m.rows.stream().allMatch(r -> r.right == null) || m.rows.stream().allMatch(r -> r.left == null)) {
            out.add((m.rows.get(0).right == null ? "không có " : "có thêm ") + (request ? "request" : "response"));
            return;
        }
        Set<String> heads = new LinkedHashSet<>();
        int places = 0, lines = 0;
        for (int i = 0; i < m.rows.size(); i++) {
            Row r = m.rows.get(i);
            if (!r.differs) {
                continue;
            }
            if (i >= m.body) {
                lines++;
                places += i == m.body || !m.rows.get(i - 1).differs ? 1 : 0;
            } else if (r.leftNo == 1 || r.rightNo == 1) {
                if (request) {
                    out.add("đường dẫn");
                } else if (r.right != null) {
                    String[] w = r.right.split(" ");
                    out.add("mã " + (w.length > 1 ? w[1] : w[0]));
                }
            } else {
                Matcher h = HEADER.matcher(r.left == null ? r.right : r.left);
                String name = h.find() ? h.group(1) : "";
                if (name.toLowerCase(Locale.ROOT).endsWith("cookie")) {
                    out.add(r.right == null ? "không có cookie" : "cookie");
                } else if (!name.isEmpty()) {
                    heads.add(name);
                }
            }
        }
        if (lines > 0) {
            heads.removeIf("content-length"::equalsIgnoreCase);                  // that follows from the body
        }
        if (heads.size() == 1) {
            out.add(heads.iterator().next());
        } else if (!heads.isEmpty()) {
            out.add(heads.size() + " header" + (request ? " gửi" : " trả về"));
        }
        if (lines > 0) {
            long all = m.rows.subList(m.body, m.rows.size()).stream().filter(r -> r.differs || r.left.chars().anyMatch(Character::isLetterOrDigit)).count();  // brackets say nothing
            out.add(lines > 2 && lines * 10 >= all * 8 ? "cả nội dung" + (request ? " gửi" : "") : places + " chỗ trong nội dung" + (request ? " gửi" : ""));
        }
    }
}
