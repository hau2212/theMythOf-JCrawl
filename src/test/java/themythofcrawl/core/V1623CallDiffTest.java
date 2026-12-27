package themythofcrawl.core;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Random;

import org.junit.jupiter.api.Test;

import themythofcrawl.Speed;
import themythofcrawl.core.CallDiff.Both;
import themythofcrawl.core.CallDiff.Message;
import themythofcrawl.core.CallDiff.Row;

/** V_16.23: what the view "So 1" shows: same names beside each other, only the words that differ marked, nothing hidden. */
class V1623CallDiffTest {
    private static byte[] b(String s) {
        return s.getBytes(StandardCharsets.UTF_8);
    }

    private static byte[] req(String path, String cookie, String... more) {
        return b("GET " + path + " HTTP/1.1\r\nHost: shop.example.test\r\n" + (cookie == null ? "" : "Cookie: " + cookie + "\r\n") + String.join("", java.util.Arrays.stream(more).map(x -> x + "\r\n").toList()) + "\r\n");
    }

    private static byte[] resp(int code, String body) {
        return b("HTTP/1.1 " + code + " X\r\nContent-Type: application/json\r\n\r\n" + body);
    }

    private static Row named(Message m, String has) {
        return m.rows().stream().filter(r -> (r.left() + "|" + r.right()).contains(has)).findFirst().orElseThrow();
    }

    private static List<String> bits(String s, int[] at) {
        List<String> out = new ArrayList<>();
        for (int i = 0; i < at.length; i += 2) {
            out.add(s.substring(at[i], at[i + 1]));
        }
        return out;
    }

    @Test
    void nothingIsHiddenAndOnlyTheWordsThatDifferAreMarked() {
        Both d = CallDiff.of(req("/orders/2071", "session=u7Qe41kd90; theme=dark"), resp(200, "{\"id\":2071,\"status\":\"dang_giao\",\"total\":420000,\"items\":3}"),
                req("/orders/2071", "session=m3Zt88pa17; theme=dark"), resp(200, "{\"id\":2071,\"status\":\"cho_lay_hang\",\"total\":380000,\"items\":3}"));
        Row c = named(d.request(), "Cookie");
        assertEquals("Cookie: session=u7Qe41kd90; theme=dark", c.left());
        assertEquals(List.of("u7Qe41kd90"), bits(c.left(), c.leftBits()));
        assertEquals(List.of("m3Zt88pa17"), bits(c.right(), c.rightBits()));
        Row s = named(d.response(), "status");
        assertEquals(List.of("dang_giao"), bits(s.left(), s.leftBits()));
        assertEquals(List.of("cho_lay_hang"), bits(s.right(), s.rightBits()));
        assertEquals(1, d.request().places());
        assertEquals(1, d.response().places(), "two fields one after the other are one place");
        assertEquals(3, d.lines());
        assertEquals("cookie, 1 chỗ trong nội dung", CallDiff.words(d));
    }

    @Test
    void aLineStandsBesideTheOneWithTheSameName() {
        Both d = CallDiff.of(req("/a", null, "X-One: 1", "X-Two: 2", "Accept: a"), resp(200, "{\"a\":1,\"b\":2,\"c\":3}"),
                req("/a", null, "X-Two: 22", "Accept: b", "X-New: 9"), resp(200, "{\"b\":20,\"c\":30,\"d\":4}"));
        Row two = named(d.request(), "X-Two");
        assertEquals("X-Two: 2", two.left());
        assertEquals("X-Two: 22", two.right());
        assertNull(named(d.request(), "X-One").right());
        assertNull(named(d.request(), "X-New").left());
        assertEquals("Accept: a", named(d.request(), "Accept").left());
        assertEquals("Accept: b", named(d.request(), "Accept").right());
        Row bb = named(d.response(), "\"b\"");
        assertTrue(bb.left().contains("2") && bb.right().contains("20"));
        assertNull(named(d.response(), "\"a\"").right());
        assertNull(named(d.response(), "\"d\"").left());
        for (Message m : List.of(d.request(), d.response())) {
            sound(m);
        }
    }

    /** Every line of both messages once, in order, with its number. */
    private static void sound(Message m) {
        int l = 0, r = 0;
        for (Row x : m.rows()) {
            assertTrue(x.left() != null || x.right() != null);
            if (x.left() != null) {
                assertEquals(++l, x.leftNo());
            } else {
                assertEquals(0, x.leftNo());
            }
            if (x.right() != null) {
                assertEquals(++r, x.rightNo());
            } else {
                assertEquals(0, x.rightNo());
            }
            for (int[] at : new int[][] {x.leftBits(), x.rightBits()}) {
                String s = at == x.leftBits() ? x.left() : x.right();
                for (int i = 0; i < at.length; i++) {
                    assertTrue(at[i] >= (i == 0 ? 0 : at[i - 1]) && at[i] <= s.length());
                }
            }
            assertTrue(x.differs() || x.leftBits().length == 0 && x.rightBits().length == 0);
        }
    }

    @Test
    void whatIsMissingIsSaid() {
        Both d = CallDiff.of(req("/a", "x"), resp(200, "{}"), req("/a", "x"), null);
        assertEquals("không có response", CallDiff.words(d));
        assertEquals(1, d.places());
        assertEquals("có thêm response", CallDiff.words(CallDiff.of(req("/a", "x"), null, req("/a", "x"), resp(200, "{}"))));
        d = CallDiff.of(req("/a", "x"), resp(200, "{}"), null, null);
        assertFalse(d.two());
        assertEquals(0, d.places(), "one side alone is only shown");
        assertEquals("", CallDiff.words(d));
        assertEquals("GET /a HTTP/1.1", d.request().rows().get(0).left());
        assertNull(d.request().rows().get(0).right());
        assertEquals(0, CallDiff.of(null, null, null, null).request().rows().size());
    }

    @Test
    void theListSaysWhereACallDiffers() {
        byte[] q = req("/a?x=1", "s=1"), r = resp(200, "{\"a\":1,\"b\":2,\"c\":3,\"d\":4}");
        assertEquals("", CallDiff.words(CallDiff.of(q, r, q, r)));
        assertEquals("đường dẫn", CallDiff.words(CallDiff.of(q, r, req("/a?x=2", "s=1"), r)));
        assertEquals("không có cookie", CallDiff.words(CallDiff.of(q, r, req("/a?x=1", null), r)));
        assertEquals("cookie, mã 403, cả nội dung", CallDiff.words(CallDiff.of(q, r, req("/a?x=1", "s=2"), resp(403, "{\"loi\":\"khong co quyen\"}"))));
        assertEquals("Accept", CallDiff.words(CallDiff.of(req("/a", null, "Accept: a"), r, req("/a", null, "Accept: b"), r)));
        assertEquals("2 header gửi", CallDiff.words(CallDiff.of(req("/a", null, "Accept: a", "X-A: 1"), r, req("/a", null, "Accept: b", "X-A: 2"), r)));
        assertEquals("2 chỗ trong nội dung", CallDiff.words(CallDiff.of(q, r, q, resp(200, "{\"a\":9,\"b\":2,\"c\":9,\"d\":4}"))));
        byte[] p1 = b("POST /a HTTP/1.1\r\nHost: x\r\n\r\n{\"n\":1,\"m\":2,\"k\":3}"), p2 = b("POST /a HTTP/1.1\r\nHost: x\r\n\r\n{\"n\":1,\"m\":5,\"k\":3}");
        assertEquals("1 chỗ trong nội dung gửi", CallDiff.words(CallDiff.of(p1, r, p2, r)));
    }

    @Test
    void theClockAndTheOrderOfFieldsAreNoDifference() {
        byte[] a = b("HTTP/1.1 200 OK\r\nDate: Mon, 01 Jan 2029 00:00:00 GMT\r\n\r\n{\"b\":1,\"a\":2}"), c = b("HTTP/1.1 200 OK\r\nDate: Tue, 02 Jan 2029 00:00:00 GMT\r\n\r\n{\"a\":2,\"b\":1}");
        assertEquals(0, CallDiff.of(req("/a", null), a, req("/a", null), c).places());
    }

    /** A page in one line (minified HTML, a long token): the few letters that differ are found however far to the right they stand. */
    @Test
    void aVeryLongLineIsShownAndComparedWhole() {
        StringBuilder s = new StringBuilder();
        java.util.Random r = new java.util.Random(5);
        while (s.length() < 30_000) {
            s.append("<li class=\"r").append(r.nextInt(9999)).append("\">").append(Integer.toString(r.nextInt(1 << 30), 36)).append("</li>");
        }
        String a = "<b>AAA1</b>" + s + "<i>nonce-one</i>", b = "<b>BBB2</b>" + s + "<i>nonce-two</i>";
        Both d = CallDiff.of(req("/a", null), resp(200, a), req("/a", null), resp(200, b));
        Row row = d.response().rows().stream().filter(Row::differs).findFirst().orElseThrow();
        assertEquals(1, d.response().lines());
        assertEquals(a, row.left());
        assertEquals(b, row.right());
        assertEquals(List.of("AAA1", "one"), marked(row.left(), row.leftBits()));
        assertEquals(List.of("BBB2", "two"), marked(row.right(), row.rightBits()));
        // beyond any screen: said, and still compared
        String many = "x".repeat(50_000);
        d = CallDiff.of(req("/a", null), resp(200, many + "1"), req("/a", null), resp(200, many + "2"));
        assertEquals(1, d.response().lines());
        assertTrue(d.response().rows().get(d.response().rows().size() - 1).left().endsWith("... (còn 10001 ký tự không hiện)"));
        // a long text with quotes in it, as a JSON value: no regex may give up on it
        String json = "{\"v\":\"" + "a\\\"b".repeat(12_000) + "\"}";
        assertEquals(0, CallDiff.of(req("/a", null), resp(200, json), req("/a", null), resp(200, json)).places());
        assertEquals(1, CallDiff.of(req("/a", null), resp(200, json), req("/a", null), resp(200, "{\"v\":\"1\"}")).response().places());
        assertEquals(1, CallDiff.of(req("/a", null), resp(200, "[" + json.substring(5) .replace("}", "]")), req("/a", null), resp(200, "[1]")).response().places());
    }

    private static List<String> marked(String s, int[] bits) {
        List<String> l = new java.util.ArrayList<>();
        for (int i = 0; i < bits.length; i += 2) {
            l.add(s.substring(bits[i], bits[i + 1]));
        }
        return l;
    }

    /** What is in use reads as it came; the other one has the same fields in the same places. */
    @Test
    void theOrderIsThatOfTheLeftOne() {
        byte[] a = resp(200, "{\"z\":1,\"list\":[{\"b\":1,\"a\":2}],\"m\":3}"), c = resp(200, "{\"m\":3,\"n\":8,\"list\":[{\"a\":2,\"b\":5},{\"a\":7,\"b\":6}],\"z\":1}");
        Both d = CallDiff.of(req("/a", null, "X-A: 1", "X-B: 2"), a, req("/a", null, "X-New: 0", "X-B: 2", "X-A: 1"), c);
        List<String> l = d.response().rows().stream().map(Row::left).filter(java.util.Objects::nonNull).skip(3).toList();
        assertEquals(List.of("{", "  \"z\": 1,", "  \"list\": [", "    {", "      \"b\": 1,", "      \"a\": 2", "    }", "  ],", "  \"m\": 3", "}"), l);
        List<String> r = d.response().rows().stream().map(Row::right).filter(java.util.Objects::nonNull).skip(3).toList();
        assertEquals(List.of("{", "  \"z\": 1,", "  \"list\": [", "    {", "      \"b\": 5,", "      \"a\": 2", "    },", "    {", "      \"b\": 6,", "      \"a\": 7", "    }", "  ],", "  \"m\": 3,",
                "  \"n\": 8", "}"), r);
        assertEquals(List.of("GET /a HTTP/1.1", "Host: shop.example.test", "X-New: 0", "X-A: 1", "X-B: 2"), d.request().rows().stream().map(Row::right).toList());
        assertEquals(1, d.request().lines(), "another order of headers is no difference");
        assertEquals(List.of(2, 0, 1), CallDiff.order(List.of("a", "b"), List.of("b", "x", "a")));
        assertEquals(List.of(0, 1, 2), CallDiff.order(List.of(), List.of("b", "x", "a")));
        assertEquals(List.of(1, 2, 3, 0), CallDiff.order(List.of("b", "b", "a"), List.of("a", "b", "y", "b")), "y stays behind the b it came after");
    }

    @Test
    void anythingAtAllIsSoundAndTheSameBothWays() {
        Random r = new Random(1623);
        int[] letters = "abc 019 {}[]\",:/-_=\n\n ắễộ đ \t 漢 😀".codePoints().toArray();
        for (int k = 0; k < 400; k++) {
            byte[][] m = new byte[4][];
            for (int i = 0; i < 4; i++) {
                StringBuilder s = new StringBuilder(i % 2 == 0 ? "GET /" + r.nextInt(3) + " HTTP/1.1\r\n" : "HTTP/1.1 " + (200 + r.nextInt(3)) + " OK\r\n");
                for (int h = r.nextInt(5); h > 0; h--) {
                    s.append("X-").append((char) ('A' + r.nextInt(5))).append(": ").append(r.nextInt(3)).append("\r\n");
                }
                s.append("\r\n");
                if (r.nextBoolean()) {
                    s.append("{\"k").append(r.nextInt(3)).append("\":").append(r.nextInt(3)).append(",\"k5\":[1,").append(r.nextInt(3)).append("]}");
                } else {
                    for (int n = r.nextInt(80); n > 0; n--) {
                        s.appendCodePoint(letters[r.nextInt(letters.length)]);
                    }
                }
                m[i] = r.nextInt(12) == 0 ? null : b(s.toString());
            }
            Both d = CallDiff.of(m[0], m[1], m[2], m[3]), back = CallDiff.of(m[2], m[3], m[0], m[1]);
            sound(d.request());
            sound(d.response());
            assertEquals(d.lines() == 0, back.lines() == 0, "run " + k);
            if (d.two()) {
                assertEquals(d.lines() == 0, CallDiff.words(d).isEmpty(), "run " + k + ": " + CallDiff.words(d));
            }
            assertEquals(0, CallDiff.of(m[0], m[1], m[0], m[1]).lines());
        }
    }

    @Test
    void lettersOfTwoPartsAreNotCutInHalf() {
        int[][] w = CallDiff.words("a 😀 b", "a 😁 b");
        assertArrayEquals(new int[] {2, 4}, w[0]);
        assertNotNull(w[1]);
        w = CallDiff.words("Nguyễn Văn An", "Nguyễn Văn Bình");
        assertEquals(List.of("An"), bits("Nguyễn Văn An", w[0]));
        assertEquals(List.of("Bình"), bits("Nguyễn Văn Bình", w[1]));
        assertEquals(List.of("07:34"), bits("Date 06:07:34 GMT", CallDiff.words("Date 06:07:34 GMT", "Date 06:06:01 GMT")[0]), "one sign between two belongs to them");
    }

    @Test
    @Speed
    void aBigAnswerTakesLittle() {
        StringBuilder a = new StringBuilder("{"), c = new StringBuilder("{");
        for (int i = 0; i < 40_000; i++) {
            a.append(i == 0 ? "" : ",").append("\"name").append(i).append("\":\"Nguyễn Văn An ").append(i).append('"');
            c.append(i == 0 ? "" : ",").append("\"name").append(i + i / 7).append("\":\"Trần Thị Bình ").append(i % 5 == 0 ? i : 7).append('"');
        }
        long t = System.nanoTime();
        Both d = CallDiff.of(req("/a", null), resp(200, a + "}"), req("/a", null), resp(200, c + "}"));
        long ms = (System.nanoTime() - t) / 1_000_000;
        assertTrue(d.lines() > 1000);
        sound(d.response());
        assertTrue(ms < 5_000, ms + " ms");
    }
}
