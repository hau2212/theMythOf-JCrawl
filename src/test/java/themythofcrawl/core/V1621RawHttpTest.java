package themythofcrawl.core;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.Random;

import org.junit.jupiter.api.Test;

/** V_16.21: what is typed goes out as it stands. Before, "Định dạng JSON" turned Vietnamese words into "?" and a multipart form lost its line ends. */
class V1621RawHttpTest {
    private static byte[] utf(String s) {
        return s.getBytes(StandardCharsets.UTF_8);
    }

    private static String text(byte[] b) {
        return new String(b, StandardCharsets.UTF_8);
    }

    private static byte[] body(byte[] raw) {
        return Arrays.copyOfRange(raw, HttpBytes.bodyOffset(raw), raw.length);
    }

    private static int said(byte[] raw) {
        java.util.regex.Matcher m = java.util.regex.Pattern.compile("(?i)content-length: (\\d+)").matcher(new String(raw, StandardCharsets.ISO_8859_1));
        return m.find() ? Integer.parseInt(m.group(1)) : -1;
    }

    @Test
    void jsonGetsLinesAndNothingElseChanges() {
        byte[] raw = utf("POST /a HTTP/1.1\r\nHost: x\r\nContent-Length: 3\r\n\r\n{\"ten\":\"Nguyễn Văn Ánh\",\"so\":[1.0,12345678901234567890,1e5,-0],\"trong\":{},\"rong\":[ ],\"cau\":\"a\\\"b, {c}: [d]\"}");
        byte[] p = RawHttp.pretty(raw);
        assertEquals("""
                {
                  "ten": "Nguyễn Văn Ánh",
                  "so": [
                    1.0,
                    12345678901234567890,
                    1e5,
                    -0
                  ],
                  "trong": {},
                  "rong": [],
                  "cau": "a\\"b, {c}: [d]"
                }""", text(body(p)));
        assertEquals(body(p).length, said(p), "bytes, not letters");
        assertTrue(text(p).startsWith("POST /a HTTP/1.1\r\nHost: x\r\nContent-Length: "));
        assertArrayEquals(p, RawHttp.pretty(p), "a second time changes nothing");
    }

    @Test
    void whatIsNotJsonIsLeftAlone() {
        for (String b : new String[] {"", "a=1&b=2", "{abc", "[1,2", "\"chu\"", "12", "<a/>", "{\"a\":1}x", "{\"a\":1}{\"b\":2}"}) {
            assertNull(RawHttp.pretty(utf("POST /a HTTP/1.1\r\nHost: x\r\n\r\n" + b)), b);
        }
        assertNull(RawHttp.pretty(null));
        assertNull(RawHttp.pretty(new byte[0]));
        assertNull(RawHttp.pretty(utf("POST /a HTTP/1.1\r\nHost: x\r\n\r\n" + "[".repeat(200_000) + "]".repeat(200_000))), "too deep to read: left as it is, nothing breaks");
    }

    /** Random values with every kind of letter: without the spaces between the parts it is byte for byte what it was. */
    @Test
    void randomJsonStaysTheSameToTheLastByte() {
        Random r = new Random(16_21);
        for (int i = 0; i < 4000; i++) {
            StringBuilder s = new StringBuilder();
            value(s, r, 0);
            if (s.charAt(0) != '{' && s.charAt(0) != '[') {
                continue;
            }
            byte[] raw = utf("PUT /b HTTP/1.1\nHost: y\n\n" + s);
            byte[] p = RawHttp.pretty(raw);
            assertEquals(s.toString(), squeezed(text(body(p))));
            assertEquals(body(p).length, said(p));
            assertArrayEquals(p, RawHttp.pretty(p));
        }
    }

    private static void value(StringBuilder s, Random r, int depth) {
        int k = r.nextInt(depth > 5 ? 5 : 8);
        switch (k) {
            case 0 -> s.append(new String[] {"true", "false", "null"}[r.nextInt(3)]);
            case 1 -> s.append(r.nextLong());
            case 2 -> s.append(r.nextInt(1000)).append(".").append(r.nextInt(10)).append("0e").append(r.nextInt(9));
            case 3, 4 -> word(s, r);
            case 5, 6 -> {
                s.append('{');
                for (int i = 0, n = r.nextInt(5); i < n; i++) {
                    s.append(i == 0 ? "" : ",");
                    word(s, r);
                    s.append(':');
                    value(s, r, depth + 1);
                }
                s.append('}');
            }
            default -> {
                s.append('[');
                for (int i = 0, n = r.nextInt(5); i < n; i++) {
                    s.append(i == 0 ? "" : ",");
                    value(s, r, depth + 1);
                }
                s.append(']');
            }
        }
    }

    private static void word(StringBuilder s, Random r) {
        String[] parts = {"a", " ", "ễ", "Đ", "\\\"", "\\\\", "\\n", "\\u0041", "{", "}", "[", "]", ",", ":", "\uD83D\uDE00", "  ", "漢", "\u00a0", "é", "/"};
        s.append('"');
        for (int i = 0, n = r.nextInt(7); i < n; i++) {
            s.append(parts[r.nextInt(parts.length)]);
        }
        s.append('"');
    }

    /** Without what stands between the parts. */
    private static String squeezed(String json) {
        StringBuilder s = new StringBuilder();
        boolean in = false;
        for (int i = 0; i < json.length(); i++) {
            char c = json.charAt(i);
            if (in && c == '\\') {
                s.append(c).append(json.charAt(++i));
                continue;
            }
            in ^= c == '"';
            if (in || c != ' ' && c != '\n') {
                s.append(c);
            }
        }
        return s.toString();
    }

    @Test
    void aMultipartFormAndAPictureKeepEveryByte() {
        byte[] picture = new byte[512];
        new Random(5).nextBytes(picture);
        byte[] top = utf("POST /anh HTTP/1.1\nHost: x\nContent-Type: multipart/form-data; boundary=b\nContent-Length: 1\n\n--b\r\nContent-Disposition: form-data; name=\"f\"\r\n\r\n");
        byte[] raw = Arrays.copyOf(top, top.length + picture.length);
        System.arraycopy(picture, 0, raw, top.length, picture.length);
        for (byte[] out : new byte[][] {RawHttp.wire(raw), RawHttp.length(raw)}) {
            assertArrayEquals(body(raw), body(out));
            assertEquals(body(raw).length, said(out));
        }
        String head = new String(RawHttp.wire(raw), StandardCharsets.ISO_8859_1);
        assertTrue(head.startsWith("POST /anh HTTP/1.1\r\nHost: x\r\nContent-Type: multipart/form-data; boundary=b\r\nContent-Length: " + body(raw).length + "\r\n\r\n--b\r\n"), head.substring(0, 160));
    }

    @Test
    void headersArePutRight() {
        assertEquals("GET /a HTTP/1.1\r\nHost: x\r\n\r\n", text(RawHttp.wire(utf("GET /a HTTP/1.1\nHost: x"))), "the empty line at the end is not forgotten");
        assertEquals("GET /a HTTP/1.1\r\nHost: x\r\n\r\n", text(RawHttp.wire(utf("GET /a HTTP/1.1\r\nHost: x\r\n\r\n"))));
        assertEquals("GET /a HTTP/1.1\r\nHost: x\r\n\r\n", text(RawHttp.wire(utf("GET /a HTTP/1.1\nHost: x\r\n\n"))), "mixed line ends");
        assertEquals("POST /a HTTP/1.1\r\ncontent-length: 4\r\n\r\nễ\n", text(RawHttp.wire(utf("POST /a HTTP/1.1\r\ncontent-length:99\r\n\r\nễ\n"))));
        assertEquals("POST /a HTTP/1.1\nHost: x\nContent-Length: 2\n\nab", text(RawHttp.length(utf("POST /a HTTP/1.1\nHost: x\n\nab"))));
        String chunked = "POST /a HTTP/1.1\r\nTransfer-Encoding: gzip, chunked\r\n\r\n2\r\nab\r\n0\r\n\r\n";
        assertEquals(chunked, text(RawHttp.length(utf(chunked))), "a chunked body never gets a length as well");
        assertEquals("DELETE /a HTTP/1.1\r\nHost: x\r\n\r\n", text(RawHttp.length(utf("DELETE /a HTTP/1.1\r\nHost: x\r\n\r\n"))), "no body, no header");
        assertEquals("POST /a HTTP/1.1\r\nContent-Length: 0\r\n\r\n", text(RawHttp.length(utf("POST /a HTTP/1.1\r\nContent-Length: 7\r\n\r\n"))));
        assertEquals("GET /a HTTP/1.1\r\nX-Content-Length: 5\r\n\r\n", text(RawHttp.length(utf("GET /a HTTP/1.1\r\nX-Content-Length: 5\r\n\r\n"))), "another header with a like name");
        assertEquals(0, RawHttp.wire(null).length);
        assertEquals(0, RawHttp.length(new byte[0]).length);
    }
}
