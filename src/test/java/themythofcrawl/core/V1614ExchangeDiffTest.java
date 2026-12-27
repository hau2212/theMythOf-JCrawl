package themythofcrawl.core;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Random;
import java.util.zip.GZIPOutputStream;

import org.junit.jupiter.api.Test;

import themythofcrawl.Speed;
import themythofcrawl.core.ExchangeDiff.Both;
import themythofcrawl.core.ExchangeDiff.Side;

/** V_16.14: two exchanges next to each other. */
class V1614ExchangeDiffTest {
    private static byte[] b(String s) {
        return s.getBytes(StandardCharsets.UTF_8);
    }

    private static byte[] req(String path, String token) {
        return b("GET " + path + " HTTP/1.1\r\nHost: a.test\r\nAuthorization: Bearer " + token + "\r\nCookie: sid=" + token + "\r\n\r\n");
    }

    private static byte[] resp(int status, String date, String body) {
        return b("HTTP/1.1 " + status + " OK\r\nDate: " + date + "\r\nContent-Type: application/json\r\nSet-Cookie: sid=moi\r\n\r\n" + body);
    }

    private static List<String> marked(Side s) {
        return s.marked().stream().mapToObj(i -> s.lines().get(i)).toList();
    }

    private static void sound(Both d) {
        assertEquals(d.left().lines().size(), d.right().lines().size());
        for (int i = 0; i < d.left().lines().size(); i++) {
            if (!d.left().marked().get(i) && !d.right().marked().get(i)) {
                assertEquals(d.left().lines().get(i).replaceFirst("^Date: .*|,$", ""), d.right().lines().get(i).replaceFirst("^Date: .*|,$", ""), "dòng không đánh dấu phải giống nhau");
            }
        }
    }

    @Test
    void onlyTheChangedValuesAreMarked() {
        Both d = ExchangeDiff.of(req("/u/1", "A"), resp(200, "Mon", "{\"id\":1,\"ten\":\"An\",\"mail\":\"a\"}"),
                req("/u/2", "A"), resp(200, "Tue", "{\"id\":2,\"ten\":\"An\",\"mail\":\"a\",\"them\":[1,2]}"), false);
        sound(d);
        assertTrue(marked(d.left()).contains("GET /u/1 HTTP/1.1"));
        assertTrue(marked(d.right()).contains("GET /u/2 HTTP/1.1"));
        assertTrue(marked(d.right()).stream().anyMatch(l -> l.contains("\"id\": 2")), marked(d.right()).toString());
        assertTrue(marked(d.left()).stream().noneMatch(l -> l.contains("An") || l.startsWith("Date") || l.startsWith("Host")), marked(d.left()).toString());
        assertTrue(d.right().text().contains("\"them\""));
        assertEquals(0, ExchangeDiff.of(req("/u/1", "A"), resp(200, "Mon", "{}"), req("/u/1", "A"), resp(200, "Tue", "{}"), false).different());
    }

    @Test
    void cookiesAndTokensAreHiddenButTheirDifferenceIsSeen() {
        byte[] a = req("/u/1?access_token=bimat1", "BIMAT-A"), c = req("/u/1?access_token=bimat1", "BIMAT-B");
        Both d = ExchangeDiff.of(a, resp(200, "x", "{\"password\":\"matkhau\"}"), c, resp(200, "x", "{\"password\":\"matkhau\"}"), false);
        for (Side s : List.of(d.left(), d.right())) {
            assertFalse(s.text().contains("BIMAT"), s.text());
            assertFalse(s.text().contains("bimat1"), s.text());
            assertFalse(s.text().contains("matkhau"), s.text());
            assertFalse(s.text().contains("sid=moi"), s.text());
        }
        assertEquals(List.of("Authorization: (đang ẩn)", "Cookie: (đang ẩn)"), marked(d.left()));
        Both open = ExchangeDiff.of(a, null, c, null, true);
        assertTrue(open.right().text().contains("BIMAT-B"));
        assertFalse(ExchangeDiff.text(a, null, false).contains("BIMAT"));
    }

    @Test
    void packedBinaryBrokenAndMissingMessages() throws Exception {
        ByteArrayOutputStream z = new ByteArrayOutputStream();
        try (GZIPOutputStream g = new GZIPOutputStream(z)) {
            g.write(b("{\"nen\":1}"));
        }
        byte[] head = b("HTTP/1.1 200 OK\r\nContent-Encoding: gzip\r\n\r\n");
        byte[] all = java.util.Arrays.copyOf(head, head.length + z.size());
        System.arraycopy(z.toByteArray(), 0, all, head.length, z.size());
        assertTrue(ExchangeDiff.text(null, all, false).contains("\"nen\": 1"), ExchangeDiff.text(null, all, false));
        byte[] bad = java.util.Arrays.copyOf(all, all.length - 6);
        assertTrue(ExchangeDiff.text(null, bad, false).contains("byte)"));
        byte[] img = b("HTTP/1.1 200 OK\r\nContent-Type: image/png\r\n\r\n\u0000\u0001\u0002");
        assertTrue(ExchangeDiff.text(null, img, false).contains("(image/png, 3 byte)"));
        Both none = ExchangeDiff.of(req("/a", "x"), null, null, null, false);
        assertEquals(0, none.different());
        assertEquals("", none.right().text());
        assertEquals("", ExchangeDiff.of(null, null, null, null, false).left().text());
        assertTrue(ExchangeDiff.text(b("không phải http"), new byte[0], false).contains("không phải http"));
        assertTrue(ExchangeDiff.text(null, resp(200, "x", "{hỏng"), false).contains("{hỏng"));
    }

    /** Random edits of a text: both sides keep all their lines in order, and what is not marked is the same. */
    @Test
    void randomEditsStayInOrder() {
        Random r = new Random(3);
        for (int round = 0; round < 300; round++) {
            List<String> a = new ArrayList<>(), c = new ArrayList<>();
            for (int i = 0, n = r.nextInt(60); i < n; i++) {
                String l = "x" + r.nextInt(12);
                if (r.nextInt(6) != 0) {
                    a.add(l);
                }
                if (r.nextInt(6) != 0) {
                    c.add(r.nextInt(8) == 0 ? "y" + i : l);
                }
            }
            String h = "HTTP/1.1 200 OK\r\n\r\n", x = String.join("\n", a), y = String.join("\n", c);
            Both d = ExchangeDiff.of(null, b(h + x), null, b(h + y), true);
            sound(d);
            assertEquals(a, body(d.left()));
            assertEquals(c, body(d.right()));
        }
    }

    private static List<String> body(Side s) {
        return s.lines().stream().skip(1).filter(l -> !l.isEmpty()).toList();
    }

    @Test
    @Speed
    void hugeAnswersStayQuick() {
        StringBuilder a = new StringBuilder("["), c = new StringBuilder("[");
        for (int i = 0; i < 60_000; i++) {
            a.append(i == 0 ? "" : ",").append("{\"i\":").append(i).append("}");
            c.append(i == 0 ? "" : ",").append("{\"i\":").append(i * 7 % 60_000).append("}");
        }
        String h = "HTTP/1.1 200 OK\r\nContent-Type: application/json\r\n\r\n";
        long t = System.nanoTime();
        Both d = ExchangeDiff.of(null, b(h + a + "]"), null, b(h + c + "]"), false);
        long ms = (System.nanoTime() - t) / 1_000_000;
        assertTrue(ms < 5_000, ms + " ms");
        assertEquals(d.left().lines().size(), d.right().lines().size());
        assertTrue(d.left().lines().size() < 9_000);
        StringBuilder l1 = new StringBuilder(h), l2 = new StringBuilder(h);
        for (int i = 0; i < 3_900; i++) {
            l1.append("dong ").append(i).append('\n');
            l2.append("dong ").append(i % 3 == 0 ? -i : i).append('\n');
        }
        t = System.nanoTime();
        sound(ExchangeDiff.of(null, b(l1.toString()), null, b(l2.toString()), false));
        ms = (System.nanoTime() - t) / 1_000_000;
        assertTrue(ms < 5_000, ms + " ms");
    }
}
