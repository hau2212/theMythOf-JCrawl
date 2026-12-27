package themythofcrawl.core;

import static org.junit.jupiter.api.Assertions.*;

import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;

import org.junit.jupiter.api.Test;

import themythofcrawl.Speed;

/** V_16.22: "ID mới nằm ở" reads what it says, never something else, and never hangs. */
class V1622ValueAtTest {
    private static byte[] resp(String head, String body) {
        return ("HTTP/1.1 201 Created\r\n" + head + "\r\n" + body).getBytes(StandardCharsets.UTF_8);
    }

    private static byte[] json(String body) {
        return resp("Content-Type: application/json\r\n", body);
    }

    @Test
    void placesInJson() {
        byte[] r = json("{\"id\":5,\"data\":{\"order\":{\"id\":91,\"mã đơn\":\"D-91\"},\"rows\":[{\"id\":\"a1\"},{\"id\":\"b2\"}],\"grid\":[[1,2],[3,4]]},\"a.b\":{\"c]d\":\"x7\"},\"big\":12345678901234567890,\"ok\":true,\"none\":null}");
        assertEquals("5", ValueAt.read(r, "$.id"));
        assertEquals("5", ValueAt.read(r, " id "));
        assertEquals("91", ValueAt.read(r, "$.data.order.id"));
        assertEquals("D-91", ValueAt.read(r, "$.data.order.mã đơn"));
        assertEquals("b2", ValueAt.read(r, "$.data.rows[1].id"));
        assertEquals("3", ValueAt.read(r, "data.grid[1][0]"));
        assertEquals("x7", ValueAt.read(r, "$[\"a.b\"]['c]d']"));
        assertEquals("12345678901234567890", ValueAt.id(r, "$.big"));
        for (String none : new String[] {"$.data", "$.data.rows", "$.data.rows[2].id", "$.data.order[0]", "$.id.id", "$.none", "$.nope", "$.ID"}) {
            assertNull(ValueAt.read(r, none), none);
        }
        assertEquals("true", ValueAt.read(r, "$.ok"));
        assertNull(ValueAt.id(r, "$.ok"), "no ID");
        assertEquals("7", ValueAt.read(json("[{\"id\":7}]"), "$[0].id"));
        assertEquals("7", ValueAt.read(json("[{\"id\":7}]"), "[0].id"));
        assertNull(ValueAt.read(json("<html>"), "$.id"));
        assertNull(ValueAt.read(json(""), "$.id"));
        assertNull(ValueAt.read(new byte[0], "$.id"));
        assertNull(ValueAt.read(null, "$.id"));
        assertNull(ValueAt.read(r, null));
    }

    @Test
    void headersAndPatterns() {
        for (String[] x : new String[][] {{"/api/orders/91", "91"}, {"https://shop.test/api/orders/91?from=7#x", "91"}, {"https://shop.test:8443/api/orders/summer-sale/", "summer-sale"},
                {"/api/v2/orders/91/", "91"}, {"91", "91"}, {" D-12 ", "D-12"}}) {
            assertEquals(x[1], ValueAt.id(resp("Location: " + x[0] + "\r\n", ""), "header:location"), x[0]);
        }
        assertEquals("A77", ValueAt.id(resp("X-New-Id: A77\r\n", "{}"), "Header: X-New-Id"));
        assertNull(ValueAt.id(resp("", "{}"), "header:Location"));
        byte[] xml = resp("Content-Type: text/xml\r\n", "<order>\n <no>D-5</no></order>");
        assertEquals("D-5", ValueAt.id(xml, "regex:<no>([^<]+)</no>"));
        assertEquals("D-5", ValueAt.id(xml, "regex:D-\\d"));
        assertNull(ValueAt.id(xml, "regex:<id>(.*?)</id>"));
        assertNull(ValueAt.id(xml, "regex:<order>|(zzz)"), "the group took no part");
        assertNull(ValueAt.id(xml, "regex:("));
    }

    @Test
    @Speed
    void aPatternNeverHangs() {
        byte[] r = resp("", "a".repeat(60_000) + "!");
        assertTimeoutPreemptively(Duration.ofSeconds(8), () -> {
            assertNull(ValueAt.read(r, "regex:(a+)+b"));
            assertNull(ValueAt.read(r, "regex:(?:(a|aa)+)+$"));
        });
    }

    @Test
    void whatIsWrongIsSaid() {
        for (String good : new String[] {"", " ", null, "$.id", "id", "$[0]", "$.a[0].b", "$[\"a b\"].c", "header:Location", "HEADER: X-Id", "regex:id=(\\d+)", "$.đơn.mã"}) {
            assertNull(ValueAt.wrong(good), good);
        }
        for (String bad : new String[] {"$", "$.", "$..id", "$.a.", "$.a[", "$.a[]", "$.a[x]", "$.a[-1]", "$.a[1", "$.a[1]b", "$[\"a]", ".", "[", "header:", "header:a b", "regex:", "regex:(", "regex: [a"}) {
            String says = ValueAt.wrong(bad);
            assertNotNull(says, bad);
            assertFalse(says.isBlank(), bad);
            assertNull(ValueAt.read(json("{\"a\":[1]}"), bad), bad);
        }
    }

    @Test
    void whatIsOfferedReadsAsItSays() {
        byte[] r = resp("Location: /orders/91\r\nContent-Type: application/json\r\n",
                "{\"status\":\"ok\",\"message\":\"Đã tạo xong\",\"data\":{\"order_id\":91,\"items\":[{\"id\":\"sku_77\",\"name\":\"Bún\"}],\"a.b\":{\"ownerId\":5}},\"kho\":[\"x1\",\"x2\"]}");
        List<ValueAt.Offer> l = ValueAt.offers(r);
        assertEquals(List.of("header:Location", "$.data.order_id", "$.data.items[0].id", "$.data[\"a.b\"].ownerId"), l.stream().filter(ValueAt.Offer::id).map(ValueAt.Offer::expr).toList());
        assertTrue(l.stream().anyMatch(o -> o.expr().equals("$.kho[0]") && o.value().equals("x1")), l.toString());
        assertTrue(l.stream().noneMatch(o -> o.value().contains(" ")), "a sentence is no ID");
        l.forEach(o -> assertEquals(o.value(), ValueAt.read(r, o.expr()), o.expr()));
        assertEquals(List.of(), ValueAt.offers(json("<p>")));
        assertEquals(List.of(), ValueAt.offers(null));
    }

    /** Whatever the answer looks like: every offer reads back the value it shows. */
    @Test
    void madeUpAnswers() {
        for (int seed = 0; seed < 400; seed++) {
            Random x = new Random(seed);
            byte[] r = json(Json.write(node(x, 0)));
            List<ValueAt.Offer> l = ValueAt.offers(r);
            assertTrue(l.size() <= 32);
            for (ValueAt.Offer o : l) {
                assertNull(ValueAt.wrong(o.expr()), o.expr());
                assertEquals(o.value(), ValueAt.read(r, o.expr()), "seed " + seed + " " + o.expr());
            }
        }
    }

    private static final String[] NAMES = {"id", "order_id", "a.b", "x[0]", "", " ", "tên", "o'k", "q\"t", "$", "data", "Id", "]", "a b", "itemNo", "uuid"};

    private static Object node(Random x, int depth) {
        int k = x.nextInt(depth > 4 ? 3 : 6);
        if (k == 0) {
            return x.nextLong();
        }
        if (k == 1) {
            return Integer.toString(x.nextInt(100_000), 36);
        }
        if (k == 2) {
            return x.nextBoolean() ? null : x.nextBoolean() ? "hai chữ" : Boolean.TRUE;
        }
        if (k == 3) {
            List<Object> l = new ArrayList<>();
            for (int i = x.nextInt(3); i >= 0; i--) {
                l.add(node(x, depth + 1));
            }
            return l;
        }
        Map<String, Object> m = new LinkedHashMap<>();
        for (int i = x.nextInt(5); i >= 0; i--) {
            m.put(NAMES[x.nextInt(NAMES.length)], node(x, depth + 1));
        }
        return m;
    }

    /** The answer of an API of another kind: only what is named as an order is an order. */
    @Test
    void theObjectOfTheRightKind() {
        assertEquals("91", ActionEngine.namedId(json("{\"id\":5,\"orderId\":91}"), "/orders"));
        assertEquals("91", ActionEngine.namedId(json("{\"id\":5,\"order\":{\"id\":91,\"userId\":3}}"), "/orders"));
        assertEquals("91", ActionEngine.namedId(json("{\"data\":{\"id\":5,\"orders\":[{\"id\":91},{\"id\":92}]}}"), "/api/orders"));
        assertNull(ActionEngine.namedId(json("{\"id\":5,\"user\":{\"id\":3}}"), "/orders"));
        assertNull(ActionEngine.namedId(json("[]"), "/orders"));
        assertNull(ActionEngine.namedId(null, "/orders"));
    }
}
