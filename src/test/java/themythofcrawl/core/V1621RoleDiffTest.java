package themythofcrawl.core;

import static org.junit.jupiter.api.Assertions.*;

import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.Set;
import java.util.zip.GZIPOutputStream;

import org.junit.jupiter.api.Test;

import themythofcrawl.Speed;
import themythofcrawl.core.ExchangeDiff.Both;
import themythofcrawl.core.ExchangeDiff.Part;
import themythofcrawl.core.ExchangeDiff.Side;

/** V_16.21 (W2): what two roles got, next to each other. Another order of the fields is no difference, and nothing of a long answer is left out. */
class V1621RoleDiffTest {
    private static byte[] b(String s) {
        return s.getBytes(StandardCharsets.UTF_8);
    }

    private static byte[] resp(String body) {
        return b("HTTP/1.1 200 OK\r\nContent-Type: application/json\r\n\r\n" + body);
    }

    private static Both body(String left, String right) {
        return ExchangeDiff.of(Part.BODY, null, resp(left), null, resp(right), Set.of());
    }

    private static List<String> marked(Side s) {
        return s.marked().stream().mapToObj(i -> s.lines().get(i).strip()).toList();
    }

    @Test
    void anotherOrderOfTheFieldsIsNoDifference() {
        assertEquals(0, body("{\"id\":88,\"ten\":\"An\",\"vai\":{\"a\":1,\"b\":[1,{\"x\":1,\"y\":2}]}}", "{ \"vai\": {\"b\":[1,{\"y\":2,\"x\":1}],\"a\":1},\n\"ten\":\"An\",\"id\":88}").different());
        assertEquals(1, body("{\"b\":1,\"a\":2}", "{\"a\":3,\"b\":1}").different());
        assertEquals(List.of("\"a\": 3,"), marked(body("{\"b\":1,\"a\":2}", "{\"a\":3,\"b\":1}").right()));
        assertTrue(body("[1,2]", "[2,1]").different() > 0, "the order of a list means something");
        Both d = body("{\"a\":1}", "{\"a\":1,\"b\":2}");
        assertEquals(1, d.different(), "one more field is one line, the comma before it is none");
        assertEquals(4, d.total());
        assertTrue(d.left().filled().get(2) && !d.right().filled().get(2));
    }

    @Test
    void numbersAndWordsAreReadAsTheyWereWritten() {
        String s = "{\"to\":12345678901234567890123,\"le\":1.10,\"mu\":1E5,\"chu\":\"\\u0041 \\\"x\\\" \\\\\",\"rong\":{},\"khong\":[],\"null\":null}";
        String t = body(s, s).left().text();
        for (String w : List.of("12345678901234567890123", "1.10", "1E5", "\"\\u0041 \\\"x\\\" \\\\\"", "{}", "[]", "null")) {
            assertTrue(t.contains(w), w + " in " + t);
        }
        assertEquals(1, body("{\"a\":1.0}", "{\"a\":1.00}").different(), "the server wrote something else");
        assertEquals(1, body("{\"a\":12345678901234567890}", "{\"a\":12345678901234567891}").different(), "ids longer than a number of the computer");
        String twice = "{\"a\":2,\"a\":1,\"A\":3}";
        assertTrue(body(twice, twice).left().text().replaceAll("\\s", "").contains("\"A\":3,\"a\":2,\"a\":1"), "a name that is there twice is not lost: " + body(twice, twice).left().text());
    }

    @Test
    void whatIsHiddenStillCounts() {
        Both d = body("{\"token\":\"bimat-1\",\"password\":\"mk1\",\"x\":1}", "{\"token\":\"bimat-2\",\"password\":\"mk1\",\"x\":1}");
        assertEquals(1, d.different());
        assertFalse((d.left().text() + d.right().text()).contains("bimat"), d.left().text());
        assertFalse((d.left().text() + d.right().text()).contains("mk1"), d.left().text());
        byte[] a = b("GET /a HTTP/1.1\r\nHost: x\r\nAuthorization: Bearer AAA\r\nCookie: s=1\r\n\r\n"), c = b("GET /a HTTP/1.1\r\nHost: x\r\nAuthorization: Bearer BBB\r\nCookie: s=1\r\n\r\n");
        Both q = ExchangeDiff.of(Part.REQUEST, a, null, c, null, Set.of());
        assertEquals(List.of("Authorization: (đang ẩn)"), marked(q.left()));
        assertFalse(q.left().text().contains("AAA"));
        byte[] e = b("GET /a HTTP/1.1\r\nX-Ma-NV: 007\r\n\r\n"), f = b("GET /a HTTP/1.1\r\nX-Ma-NV: 008\r\n\r\n");
        Both h = ExchangeDiff.of(Part.REQUEST, e, null, f, null, Set.of("x-ma-nv"));
        assertEquals(1, h.different());
        assertFalse((h.left().text() + h.right().text()).contains("00"), "the header a role is known by");
    }

    @Test
    void theHeadIsComparedByName() {
        byte[] a = b("HTTP/1.1 200 OK\r\nServer: x\r\nDate: Mon\r\nX-Id: 1\r\nSet-Cookie: s=1\r\n\r\n{}"), c = b("HTTP/1.1 200 OK\r\nx-id: 2\r\nDate: Tue\r\nSet-Cookie: s=1\r\nServer: x\r\n\r\n{\"a\":1}");
        Both d = ExchangeDiff.of(Part.HEAD, null, a, null, c, Set.of());
        assertEquals(1, d.different(), d.left().text() + "\n--\n" + d.right().text());
        assertEquals(5, d.total(), "nothing of the body");
        assertEquals("HTTP/1.1 200 OK", d.left().lines().get(0));
        assertEquals(1, ExchangeDiff.of(Part.HEAD, null, a, null, b("HTTP/1.1 403 Forbidden\r\nServer: x\r\nDate: Mon\r\nX-Id: 1\r\nSet-Cookie: s=1\r\n\r\n"), Set.of()).different());
    }

    @Test
    void nothingEmptyBrokenAndPacked() throws Exception {
        assertEquals(0, ExchangeDiff.of(Part.BODY, null, null, null, null, Set.of()).total());
        Both one = ExchangeDiff.of(Part.BODY, null, resp("{\"a\":1}"), null, null, Set.of());
        assertEquals(0, one.different(), "who never called differs in nothing");
        assertEquals(3, one.total());
        assertEquals(0, body("", "").total());
        assertEquals(1, body("{hỏng", "{hỏng 2").different());
        assertEquals(1, body("<p>a</p>", "<p>b</p>").different());
        ByteArrayOutputStream z = new ByteArrayOutputStream();
        try (GZIPOutputStream g = new GZIPOutputStream(z)) {
            g.write(b("{\"b\":1,\"a\":\"á\"}"));
        }
        byte[] head = b("HTTP/1.1 200 OK\r\nContent-Encoding: gzip\r\n\r\n"), all = java.util.Arrays.copyOf(head, head.length + z.size());
        System.arraycopy(z.toByteArray(), 0, all, head.length, z.size());
        assertEquals(0, ExchangeDiff.of(Part.BODY, null, all, null, resp("{\"a\":\"á\",\"b\":1}"), Set.of()).different(), "packed or not is not what the role sees");
        String deep = "[".repeat(200_000) + "]".repeat(200_000);
        assertEquals(0, body(deep, deep).different(), "deeper than anybody writes it");
    }

    /** Any tree of values: its fields shuffled is the same, one value changed is at least one line and not everything. */
    @Test
    void anyJsonShuffledIsTheSame() {
        for (int seed = 0; seed < 1500; seed++) {
            Random r = new Random(seed);
            Object v = value(r, 0);
            String a = write(v, new Random(seed)), c = write(v, new Random(seed + 77));
            if (!(v instanceof Map || v instanceof List)) {
                continue;
            }
            int s = seed;
            Both d = body(a, c);
            assertEquals(0, d.different(), () -> "seed " + s + "\n" + a + "\n" + c);
            assertEquals(d.left().text(), d.right().text());
            assertEquals(Json.write(sorted(Json.parse(a))), Json.write(sorted(Json.parse(d.left().text()))), () -> "seed " + s + ": still the same JSON");
        }
    }

    private static Object sorted(Object v) {
        if (v instanceof Map<?, ?> m) {
            Map<String, Object> out = new java.util.TreeMap<>();
            m.forEach((k, x) -> out.put(String.valueOf(k), sorted(x)));
            return out;
        }
        return v instanceof List<?> l ? l.stream().map(V1621RoleDiffTest::sorted).toList() : v;
    }

    private static Object value(Random r, int depth) {
        int k = r.nextInt(depth == 0 ? 2 : depth > 4 ? 6 : 8);
        if (depth == 0 || k > 5) {
            int n = r.nextInt(6);
            if (k % 2 == 0) {
                Map<String, Object> m = new LinkedHashMap<>();
                for (int i = 0; i < n; i++) {
                    m.put(List.of("id", "tên", "a b", "x\\\"y", "", "{", "ngày", "z:1").get(r.nextInt(8)), value(r, depth + 1));
                }
                return m;
            }
            List<Object> l = new ArrayList<>();
            for (int i = 0; i < n; i++) {
                l.add(value(r, depth + 1));
            }
            return l;
        }
        return switch (k) {
            case 0 -> "\"" + "chữ, có ] } : và \\\" ".substring(0, 14 + r.nextInt(4)) + "\"";
            case 1 -> "" + r.nextInt(1000);
            case 2 -> "-1.50e3";
            case 3 -> "true";
            case 4 -> "null";
            default -> "\"\"";
        };
    }

    private static String write(Object v, Random r) {
        String gap = List.of("", " ", "\n  ", "\t").get(r.nextInt(4));
        if (v instanceof Map<?, ?> m) {
            List<Object> keys = new ArrayList<>(m.keySet());
            Collections.shuffle(keys, r);
            return "{" + gap + String.join("," + gap, keys.stream().map(k -> "\"" + k + "\"" + gap + ":" + write(m.get(k), r)).toList()) + gap + "}";
        }
        return v instanceof List<?> l ? "[" + String.join(gap + ",", l.stream().map(x -> write(x, r)).toList()) + gap + "]" : String.valueOf(v);
    }

    /** Partners stand in order, are the same, and there are never fewer of them than the best that is possible allows. */
    @Test
    void partnersAreAsManyAsPossibleAndInOrder() {
        for (int seed = 0; seed < 400; seed++) {
            Random r = new Random(seed);
            int kinds = 1 + r.nextInt(40);
            int[] a = r.ints(r.nextInt(120), 0, kinds).toArray(), c = r.ints(r.nextInt(120), 0, kinds).toArray();
            int[] p = ExchangeDiff.pairs(a, c);
            assertEquals(best(a, c), sound(a, c, p), "seed " + seed);
        }
    }

    private static int sound(int[] a, int[] c, int[] p) {
        int n = 0, last = -1;
        for (int i = 0; i < a.length; i++) {
            if (p[i] >= 0) {
                assertTrue(p[i] > last && a[i] == c[p[i]]);
                last = p[i];
                n++;
            }
        }
        return n;
    }

    private static int best(int[] a, int[] c) {
        int[][] t = new int[a.length + 1][c.length + 1];
        for (int i = 1; i <= a.length; i++) {
            for (int j = 1; j <= c.length; j++) {
                t[i][j] = a[i - 1] == c[j - 1] ? t[i - 1][j - 1] + 1 : Math.max(t[i - 1][j], t[i][j - 1]);
            }
        }
        return t[a.length][c.length];
    }

    @Test
    @Speed
    void aHundredThousandLinesWithAFewChangesAreFoundExactly() {
        Random r = new Random(5);
        int[] a = new int[120_000];
        for (int i = 0; i < a.length; i++) {
            a[i] = i % 4 == 0 ? -1 : i % 4 == 3 ? -2 : i;                  // braces between values that are there once
        }
        List<Integer> l = new ArrayList<>();
        int gone = 0, more = 0;
        for (int i = 0; i < a.length; i++) {
            if (i % 4 == 1 && r.nextInt(300) == 0) {
                gone++;
                continue;
            }
            if (i % 4 == 2 && r.nextInt(300) == 0) {
                l.add(1_000_000 + i);
                more++;
            }
            l.add(a[i]);
        }
        int[] c = l.stream().mapToInt(Integer::intValue).toArray();
        long t = System.nanoTime();
        int[] p = ExchangeDiff.pairs(a, c);
        long ms = (System.nanoTime() - t) / 1_000_000;
        assertEquals(a.length - gone, sound(a, c, p));
        assertEquals(c.length - more, sound(a, c, p));
        assertTrue(ms < 3_000, ms + " ms");
    }

    @Test
    @Speed
    void aVeryLongAnswerIsComparedUpToTwoMegabytesAndSaysSo() {
        StringBuilder a = new StringBuilder("{\"list\":["), c = new StringBuilder("{\"list\":[");
        for (int i = 0; i < 40_000; i++) {
            a.append(i == 0 ? "" : ",").append("{\"id\":").append(i).append(",\"ten\":\"Khách hàng thứ ").append(i).append("\",\"tien\":").append(i * 3L).append('}');
            c.append(i == 0 ? "" : ",").append("{\"tien\":").append(i % 5000 == 7 ? -1 : i * 3L).append(",\"ten\":\"Khách hàng thứ ").append(i).append("\",\"id\":").append(i).append('}');
        }
        String same = a + "]}", other = c + "]}";
        assertTrue(b(same).length > ExchangeDiff.BODY_MAX, "" + b(same).length);
        long t = System.nanoTime();
        Both d = body(same, other);
        long ms = (System.nanoTime() - t) / 1_000_000;
        assertTrue(d.cut());
        assertTrue(d.left().lines().get(d.left().lines().size() - 1).startsWith("(chỉ so 2 MB đầu"), d.left().lines().get(d.left().lines().size() - 1));
        assertTrue(d.different() >= 7 && d.different() <= 14, "only what was changed, and the piece at the end where it was cut: " + d.different());
        assertTrue(d.total() > 150_000, "every line: " + d.total());
        assertTrue(ms < 6_000, ms + " ms");
        assertEquals(4_001, d.first(4_000).left().lines().size());
        assertEquals(d.different(), d.first(4_000).different());
    }
}
