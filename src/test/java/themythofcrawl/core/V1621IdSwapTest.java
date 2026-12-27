package themythofcrawl.core;

import static org.junit.jupiter.api.Assertions.*;

import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Random;
import java.util.UUID;
import java.util.zip.GZIPInputStream;

import org.junit.jupiter.api.Test;

import themythofcrawl.Speed;

/** V_16.21: which ID a request acts on, where it stands, and the request with another one, byte for byte. */
class V1621IdSwapTest {
    static byte[] req(String method, String target, String type, String body) {
        byte[] b = body.getBytes(StandardCharsets.UTF_8);
        byte[] h = (method + " " + target + " HTTP/1.1\r\nHost: shop.test\r\n" + (type == null ? "" : "Content-Type: " + type + "\r\nContent-Length: " + b.length + "\r\n") + "\r\n")
                .getBytes(StandardCharsets.UTF_8);
        byte[] out = Arrays.copyOf(h, h.length + b.length);
        System.arraycopy(b, 0, out, h.length, b.length);
        return out;
    }

    static IdSwap of(String method, String target, String body) {
        return IdSwap.read(req(method, target, body.isEmpty() ? null : "application/json", body), ActionEngine::normalizePathTemplate);
    }

    static String now(IdSwap s) {
        return s.current() == null ? null : s.current().value() + " " + s.current().family() + " " + s.current().noun();
    }

    static String swapped(String method, String target, String body, String id) {
        IdSwap s = of(method, target, body);
        String t = new String(s.put(s.with(s.current()), id), StandardCharsets.UTF_8);
        return t.substring(t.indexOf(' ') + 1, t.indexOf(" HTTP/")) + (body.isEmpty() ? "" : " " + t.substring(t.indexOf("\r\n\r\n") + 4));
    }

    @Test
    void theLastIdOfThePathIsTheOneItActsOn() {
        assertEquals("78 /api/v1/orders order", now(of("DELETE", "/api/v1/orders/78", "")));
        assertEquals("41 /shops/{id}/products product", now(of("DELETE", "/shops/3/products/41", "")));
        assertEquals("15 /orders order", now(of("POST", "/orders/15/cancel", "")));
        assertEquals("15 /orders order", now(of("POST", "/orders/delete/15", "")));
        assertEquals("15 /orders order", now(of("POST", "/orders/15/items", "{\"productId\":9}")), "adding an item needs order 15");
        assertEquals("3 /orders/{id}/items item", now(of("PUT", "/orders/15/items/3", "")));
        assertEquals("15 /api/2/orders order", now(of("GET", "/api/2/orders/15", "")).replace("{id}", "2"));
        assertNull(now(of("GET", "/api/2/orders", "")), "2 is the version");
        assertEquals("5 /api api", now(of("GET", "/api/5", "")));
        String u = UUID.randomUUID().toString();
        assertEquals(u + " /users user", now(of("GET", "/users/" + u + "?tab=1", "")));
        assertEquals("78 /orders order", now(IdSwap.read("DELETE https://shop.test:8443/orders/78 HTTP/1.1\r\n\r\n".getBytes(StandardCharsets.UTF_8), ActionEngine::normalizePathTemplate)));
    }

    @Test
    void withoutOneInThePathTheNameOfTheFieldSaysIt() {
        assertEquals("78 /orders order", now(of("POST", "/orders/cancel", "{\"userId\":5,\"orderId\":78}")));
        assertEquals("78 /orders order", now(of("POST", "/orders/cancel", "{\"userId\":5,\"id\":\"78\"}")));
        assertEquals("78 /orders order", now(of("GET", "/orders?user_id=5&order_id=78", "")));
        assertEquals("5  user", now(of("GET", "/orders?user_id=5", "")));
        assertEquals("9  request", now(of("POST", "/leave/approve", "{\"requestId\":9}")));
        assertNull(now(of("POST", "/orders", "{\"productId\":5}")), "a new order: nothing is there yet that could be gone");
        assertNull(now(of("POST", "/orders", "{\"note\":\"x\"}")));
        assertNull(now(of("POST", "/coupons/apply", "{\"code\":\"SALE10\"}")));
        assertNull(now(of("PATCH", "/settings", "{\"paid\":1,\"valid\":0,\"grid\":3,\"android\":2,\"void\":1}")), "words that only end in id");
        assertNull(now(of("GET", "/search?paid=1&valid=0", "")));
        assertEquals("ORD-7 /orders order", now(of("DELETE", "/orders?filter[order_id]=ORD-7", "")));
        assertEquals("7 /order-items orderitem", now(of("POST", "/order-items/remove", "{\"itemId\":7}")));
    }

    @Test
    void onlyTheSameObjectChanges() {
        assertEquals("/users/5/orders/9", swapped("DELETE", "/users/5/orders/5", "", "9"), "user 5 stays");
        assertEquals("/orders/9 {\"id\":9,\"userId\":5,\"orderId\":\"9\",\"qty\":5}", swapped("PUT", "/orders/5", "{\"id\":5,\"userId\":5,\"orderId\":\"5\",\"qty\":5}", "9"));
        assertEquals("/orders/9?order_id=9&user_id=5&page=5", swapped("GET", "/orders/5?order_id=5&user_id=5&page=5", "", "9"));
        assertEquals("/orders/99999 {\"id\":99999,\"parentId\":99999}", swapped("PUT", "/orders/1234567", "{\"id\":1234567,\"parentId\":1234567}", "99999"), "not by chance");
        assertEquals("/orders/9 {\"items\":[{\"id\":51},{\"id\":15}],\"total\":5.5,\"id\" : 9}", swapped("PUT", "/orders/5", "{\"items\":[{\"id\":51},{\"id\":15}],\"total\":5.5,\"id\" : 5}", "9"));
        String a = UUID.randomUUID().toString(), b = UUID.randomUUID().toString();
        assertEquals("/users/" + b + "/avatar?owner_id=" + b + " {\"userUuid\":\"" + b + "\"}", swapped("PUT", "/users/" + a + "/avatar?owner_id=" + a, "{\"userUuid\":\"" + a + "\"}", b));
    }

    @Test
    void theNewIdIsWrittenTheWayItsPlaceNeedsIt() {
        String u = "0f8fad5b-d9cb-469f-a165-70867728950e";
        assertEquals("/orders/" + u + " {\"id\":\"" + u + "\"}", swapped("PUT", "/orders/5", "{\"id\":5}", u), "a number becomes a string, else it is no JSON");
        assertEquals("/orders/7 {\"id\":\"7\"}", swapped("PUT", "/orders/5", "{\"id\":\"5\"}", "7"), "a string stays one");
        assertEquals("/orders/007 {\"id\":\"007\"}", swapped("PUT", "/orders/5", "{\"id\":5}", "007"), "no number starts with 0");
        assertEquals("/orders/a%2Fb%20c%3F%231?id=a%2Fb%20c%3F%231 {\"id\":\"a/b c?#1\"}", swapped("PUT", "/orders/5?id=5", "{\"id\":5}", "a/b c?#1"));
        assertEquals("/orders/a%2Fb {\"id\":\"a%2Fb\"}", swapped("PUT", "/orders/5", "{\"id\":5}", "a%2Fb"), "already written that way");
        assertEquals("/orders/%C4%91%C6%A1n {\"id\":\"đơn\\\"\\\\\"}".replace("%C6%A1n ", "%C6%A1n%22%5C "), swapped("PUT", "/orders/5", "{\"id\":5}", "đơn\"\\"));
        byte[] form = req("POST", "/orders/update", "application/x-www-form-urlencoded", "order_id=5&user_id=5&note=x");
        IdSwap f = IdSwap.read(form, ActionEngine::normalizePathTemplate);
        String out = new String(f.put(f.with(f.current()), "a&b=c"), StandardCharsets.UTF_8);
        assertTrue(out.endsWith("\r\n\r\norder_id=a%26b%3Dc&user_id=5&note=x"), out);
        assertTrue(out.contains("Content-Length: " + "order_id=a%26b%3Dc&user_id=5&note=x".length()), out);
        byte[] xml = req("POST", "/soap/cancel", "text/xml", "<s:Body><m:OrderId>5</m:OrderId></s:Body>");
        IdSwap x = IdSwap.read(xml, ActionEngine::normalizePathTemplate);
        assertTrue(new String(x.put(x.with(x.current()), "a<b"), StandardCharsets.UTF_8).endsWith("<m:OrderId>a&lt;b</m:OrderId></s:Body>"));
    }

    /** Before, the whole body was read as UTF-8 and written again: a picture in it was destroyed. */
    @Test
    void aFormWithAPictureStaysAsItIs() {
        byte[] file = new byte[4000];
        new Random(7).nextBytes(file);
        String head = "--X\r\nContent-Disposition: form-data; name=\"order_id\"\r\n\r\n5\r\n--X\r\nContent-Disposition: form-data; name=\"note\"\r\n\r\nGiao đến Đà Nẵng, id=5\r\n--X\r\n"
                + "Content-Disposition: form-data; name=\"file_id\"; filename=\"5.png\"\r\nContent-Type: image/png\r\n\r\n";
        byte[] a = head.getBytes(StandardCharsets.UTF_8), z = "\r\n--X--\r\n".getBytes(StandardCharsets.UTF_8), body = new byte[a.length + file.length + z.length];
        System.arraycopy(a, 0, body, 0, a.length);
        System.arraycopy(file, 0, body, a.length, file.length);
        System.arraycopy(z, 0, body, a.length + file.length, z.length);
        byte[] h = ("POST /orders/5/photo HTTP/1.1\r\nHost: shop.test\r\nX-Name: Đơn\r\nContent-Type: multipart/form-data; boundary=X\r\nContent-Length: " + body.length + "\r\n\r\n")
                .getBytes(StandardCharsets.UTF_8);
        byte[] all = Arrays.copyOf(h, h.length + body.length);
        System.arraycopy(body, 0, all, h.length, body.length);
        byte[] out = ActionEngine.replaceIdInRequest(all, "5", "12345");
        String l = new String(all, StandardCharsets.ISO_8859_1), want = l.replace("/orders/5/photo", "/orders/12345/photo").replace("name=\"order_id\"\r\n\r\n5\r\n", "name=\"order_id\"\r\n\r\n12345\r\n")
                .replace("Content-Length: " + body.length, "Content-Length: " + (body.length + 4));
        assertEquals(want, new String(out, StandardCharsets.ISO_8859_1));
        assertSame(all, ActionEngine.replaceIdInRequest(all, "77", "78"), "an ID that is not in it: nothing is touched");
    }

    @Test
    void anotherRolesOwnRequestChangesAtTheSamePlace() {
        IdSwap mine = of("PUT", "/orders/5", "{\"id\":5,\"userId\":5}"), other = of("PUT", "/orders/8", "{\"id\":8,\"userId\":8}");
        List<String> keys = mine.with(mine.current()).stream().map(IdSwap.Place::key).toList();
        assertTrue(new String(other.put(other.like(mine.current(), keys), "9"), StandardCharsets.UTF_8).contains("PUT /orders/9 "));
        assertTrue(new String(other.put(other.like(mine.current(), keys), "9"), StandardCharsets.UTF_8).endsWith("{\"id\":9,\"userId\":8}"));
        assertTrue(of("GET", "/other", "").like(mine.current(), keys).isEmpty());
    }

    @Test
    void brokenRequestsDoNoHarm() {
        for (String s : List.of("", " ", "GET", "GET ", "GET /", "GET / HTTP/1.1", "\r\n\r\n", "GET /a/5", "GET /a/5 HTTP/1.1\n\n{\"id\":5", "POST /a HTTP/1.1\r\n\r\n--", "GET ?id=5 HTTP/1.1\r\n\r\n",
                "GET http://x HTTP/1.1\r\n\r\n", "CONNECT x:443 HTTP/1.1\r\n\r\n", "GET //a//5/ HTTP/2\r\n\r\n")) {
            byte[] b = s.getBytes(StandardCharsets.UTF_8);
            IdSwap w = IdSwap.read(b, ActionEngine::normalizePathTemplate);
            w.places().forEach(p -> assertEquals(p.value(), new String(b, p.from(), p.to() - p.from(), StandardCharsets.UTF_8), s));
            assertArrayEquals(b, w.put(List.of(), "9"), s);
        }
        assertArrayEquals("GET //a//9/ HTTP/2\r\n\r\n".getBytes(StandardCharsets.UTF_8), ActionEngine.replaceIdInRequest("GET //a//5/ HTTP/2\r\n\r\n".getBytes(StandardCharsets.UTF_8), "5", "9"));
        assertNull(ActionEngine.replaceIdInRequest(null, "5", "9"));
        new ActionEngine().detectIds(null, null);
    }

    /** Swapping an ID away and back gives the very same bytes, whatever the request looks like. */
    @Test
    void thereAndBackIsTheSameRequest() {
        for (long seed = 0; seed < Integer.getInteger("seeds", 3000); seed++) {
            Random r = new Random(seed);
            StringBuilder path = new StringBuilder(), body = new StringBuilder("{\"x\":0");
            String[] nouns = {"orders", "users", "categories", "boxes", "order-items", "đơn-hàng", "news"};
            for (int i = 0, n = 1 + r.nextInt(4); i < n; i++) {
                path.append('/').append(nouns[r.nextInt(nouns.length)]);
                if (r.nextInt(4) > 0) {
                    path.append('/').append(id(r));
                }
            }
            if (r.nextBoolean()) {
                path.append("?user_id=").append(id(r)).append("&page=").append(r.nextInt(9)).append("&orderId=").append(id(r));
            }
            for (int i = 0, n = r.nextInt(6); i < n; i++) {
                String v = id(r);
                body.append(",").append(new String[] {"\"id\":", "\"userId\" : ", "\"order_id\":", "\"note\":", "\"nested\":{\"id\":1},\"boxUuid\":"}[r.nextInt(5)])
                        .append(v.matches("[1-9]\\d*") && r.nextBoolean() ? v : "\"" + v + "\"");
            }
            byte[] all = req(new String[] {"GET", "POST", "PUT", "DELETE"}[r.nextInt(4)], path.toString(), "application/json", body.append(",\"tên\":\"Bình\"}").toString());
            IdSwap s = IdSwap.read(all, ActionEngine::normalizePathTemplate);
            for (IdSwap.Place p : s.places()) {
                String fresh = p.how() == IdSwap.As.NUMBER ? "987654321" : "zz-" + seed;
                byte[] there = s.put(List.of(p), fresh);
                IdSwap t = IdSwap.read(there, ActionEngine::normalizePathTemplate);
                IdSwap.Place q = t.places().stream().filter(x -> x.value().equals(fresh)).findFirst().orElse(null);
                if (p.in() == IdSwap.In.PATH && p.how() != IdSwap.As.NUMBER && q == null) {
                    continue;                                                // "zz-1" in a path is a word for whoever does not know this API
                }
                assertNotNull(q, new String(there, StandardCharsets.UTF_8));
                assertArrayEquals(all, t.put(List.of(q), p.value()), "seed " + seed + " " + p);
            }
            if (s.current() != null) {
                List<IdSwap.Place> with = s.with(s.current());
                assertTrue(with.contains(s.current()));
                assertTrue(with.stream().allMatch(x -> x.value().equals(s.current().value())));
                byte[] out = s.put(with, "987654321");
                assertEquals(HttpBytes.bodyLength(out), Integer.parseInt(HttpBytes.header(out, "Content-Length")), "seed " + seed);
                Json.parse(new String(out, HttpBytes.bodyOffset(out), HttpBytes.bodyLength(out), StandardCharsets.UTF_8));
            }
        }
    }

    private static String id(Random r) {
        return switch (r.nextInt(5)) {
            case 0 -> String.valueOf(1 + r.nextInt(6));
            case 1 -> String.valueOf(1 + r.nextInt(1_000_000));
            case 2 -> new UUID(r.nextLong(), r.nextLong()).toString();
            case 3 -> String.format("%024x", new java.math.BigInteger(90, r));
            default -> "5";
        };
    }

    /** 16 real APIs: of every path with an ID it is the last one that changes, and only that one. */
    @Test
    void realApis() throws Exception {
        int seen = 0;
        try (BufferedReader in = new BufferedReader(new InputStreamReader(new GZIPInputStream(getClass().getResourceAsStream("/nhan_dien_that.tsv.gz")), StandardCharsets.UTF_8))) {
            for (String line; (line = in.readLine()) != null; ) {
                String[] c = line.split("\t", -1);
                if (c.length < 5 || !c[4].startsWith("/")) {
                    continue;
                }
                List<String> ids = ActionEngine.extractPathIds(c[4]);
                IdSwap s = IdSwap.ofPath(c[4], ActionEngine::normalizePathTemplate);
                if (ids.isEmpty()) {
                    continue;
                }
                if (s.current() == null) {
                    assertTrue(c[4].matches(".*/(api|v|rest|version)/\\d{1,2}/.*"), c[4]);
                    continue;
                }
                seen++;
                assertEquals(ids.get(ids.size() - 1), s.current().value(), c[4]);
                String out = s.to(s.current(), List.of(), "NEW"), path = Text.stripQuery(c[4]);
                int at = path.lastIndexOf("/" + s.current().value());
                assertEquals(path.substring(0, at) + "/NEW" + path.substring(at + 1 + s.current().value().length()), Text.stripQuery(out));
            }
        }
        assertTrue(seen > 500, seen + " paths");
    }

    @Test
    @Speed
    void aLargeBodyIsReadQuickly() {
        StringBuilder b = new StringBuilder("{\"orderId\":78,\"rows\":[");
        for (int i = 0; b.length() < 3_000_000; i++) {
            b.append(i == 0 ? "" : ",").append("{\"id\":").append(i).append(",\"name\":\"").append("x".repeat(40)).append("\"}");
        }
        String s = b.append("]}").toString();
        long best = Long.MAX_VALUE;
        for (int i = 0; i < 5; i++) {
            long t = System.nanoTime();
            IdSwap w = of("POST", "/orders/update", s);
            assertEquals("78", w.current().value());
            best = Math.min(best, System.nanoTime() - t);
        }
        assertTrue(best < 1_500_000_000L, best / 1_000_000 + " ms");
        for (String bad : List.of("\"".repeat(200_000), "a".repeat(1_000_000) + "=", "<".repeat(200_000), "--" + "Content-Disposition: x name=\"".repeat(20_000), "{\"" + "id".repeat(500_000))) {
            long t = System.nanoTime();
            of("POST", "/orders/update", bad);
            of("POST", "/orders/update", "{" + bad);
            assertTrue(System.nanoTime() - t < 3_000_000_000L, bad.substring(0, 5));
        }
    }

    @Test
    void namesOfObjects() {
        List<String> got = new ArrayList<>();
        for (String s : List.of("/api/orders", "/categories", "/boxes", "/addresses", "/news", "/status", "/order-items", "/shops/{id}/products", "/")) {
            got.add(IdSwap.noun(s));
        }
        assertEquals(List.of("order", "category", "box", "address", "new", "status", "orderitem", "product", ""), got);
        assertEquals("order", IdSwap.stem("Order_ID"));
        assertEquals("", IdSwap.stem("_id"));
        assertEquals("user", IdSwap.stem("uid"));
        assertNull(IdSwap.stem("prepaid"));
        assertNull(IdSwap.stem("name"));
    }
}
