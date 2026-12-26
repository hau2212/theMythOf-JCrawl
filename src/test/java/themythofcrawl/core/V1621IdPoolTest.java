package themythofcrawl.core;

import static org.junit.jupiter.api.Assertions.*;

import java.nio.charset.StandardCharsets;
import java.util.List;

import org.junit.jupiter.api.Test;

/** V_16.21: the pool of IDs never offers the ID of another kind of object, and an ID that is gone is gone for its own kind only. */
class V1621IdPoolTest {
    private final ActionEngine a = new ActionEngine();

    private static byte[] ok(String json) {
        return ("HTTP/1.1 200 OK\r\nContent-Type: application/json\r\n\r\n" + json).getBytes(StandardCharsets.UTF_8);
    }

    private void list(String path, String json) {
        a.harvest("GET", path, null, ok(json), 200, 1);
    }

    private List<String> live(String path) {
        return a.live(a.ids(path, null).current());
    }

    private static List<String> own(String family, String json) {
        return OwnIds.listed(json.getBytes(StandardCharsets.UTF_8), family);
    }

    private static String made(String family, String json) {
        return OwnIds.made(json.getBytes(StandardCharsets.UTF_8), family);
    }

    @Test
    void aListGivesItsOwnObjectsOnly() {
        String nested = "[{\"id\":78,\"customer\":{\"id\":5},\"lines\":[{\"id\":901}],\"userId\":6},{\"id\":79,\"customer\":{\"id\":5}}]";
        for (String around : List.of("%s", "{\"data\":%s}", "{\"id\":\"req-1\",\"data\":{\"items\":%s,\"total\":2}}", "{\"orders\":%s,\"users\":[{\"id\":5}]}", "{\"users\":[{\"id\":5}],\"data\":{\"orders\":%s}}",
                "{\"_embedded\":{\"orderList\":%s}}", "{\"value\":%s,\"filters\":[{\"id\":1}]}", "{\"danhSach\":%s,\"total\":2}", ")]}',\n{\"results\":%s}")) {
            assertEquals(List.of("78", "79"), own("/api/orders", around.formatted(nested)), around);
        }
        assertEquals(List.of("78"), own("/orders", "{\"data\":{\"orders\":{\"edges\":[{\"node\":{\"id\":78,\"user\":{\"id\":5}}}]}}}"));
        assertEquals(List.of("a1", "b2"), own("/orders", "[{\"_id\":{\"$oid\":\"a1\"}},{\"order_id\":\"b2\",\"user_id\":7}]"));
        assertEquals(List.of("78"), own("/orders", "{\"order\":{\"id\":78}}"));
        assertEquals(List.of(), own("/orders", "{\"filters\":[{\"id\":1}],\"total\":0}"));
        assertEquals(List.of(), own("/orders", "{\"orders\":[],\"users\":[{\"id\":5}]}"));
        assertEquals(List.of(), own("/orders", "{\"a\":[{\"id\":1}],\"b\":[{\"id\":2}]}"), "which one is it");
        assertEquals(List.of(), own("/orders", "[{\"userId\":5},{\"id\":0},{\"id\":null},{\"id\":\"\"},{\"id\":1.5}]"));
        assertEquals(List.of("99999999999999999999"), own("/orders", "[{\"id\":99999999999999999999}]"));
        for (String s : List.of("", "x", "{", "[[[[", "\"a\"", "5", "null", "[1,2]", "{\"data\":null}", "<html>")) {
            assertEquals(List.of(), own("/orders", s), s);
            assertNull(made("/orders", s), s);
        }
        assertEquals(List.of(), OwnIds.listed(null, "/orders"));
    }

    @Test
    void theNewObjectIsFoundOrNothingIs() {
        assertEquals("905", made("/orders", "{\"status\":\"ok\",\"data\":{\"order_id\":905,\"items\":[{\"id\":\"sku_77\"}]}}"));
        assertEquals("905", made("/orders", "{\"ownerId\":5,\"id\":905}"));
        assertEquals("905", made("/orders", "{\"insertId\":905,\"affectedRows\":1}"));
        assertEquals("905", made("/orders", "{\"customer\":{\"id\":5},\"order\":{\"id\":905}}"));
        assertNull(made("/orders", "{\"ownerId\":5,\"code\":\"OK\"}"), "before: 5, and the DELETE went to 5");
        assertNull(made("/orders", "{\"customer\":{\"id\":5},\"ok\":true}"));
        String fam = "/orders";
        assertEquals("906", a.extractCreatedIdForFamily("HTTP/1.1 201 Created\r\nLocation: https://shop.test/api/orders/906\r\n\r\n{}".getBytes(StandardCharsets.UTF_8), fam));
        assertEquals("907", a.extractCreatedIdForFamily("HTTP/1.1 201 Created\r\nLocation: /users/5/dashboard\r\n\r\n{\"id\":907}".getBytes(StandardCharsets.UTF_8), fam));
        assertNull(a.extractCreatedIdForFamily("HTTP/1.1 201 Created\r\nLocation: /users/5\r\n\r\n".getBytes(StandardCharsets.UTF_8), fam));
    }

    @Test
    void theProductOfAShopIsNotReplacedByAShop() {
        list("/shops", "[{\"id\":3},{\"id\":4}]");
        list("/shops/3/products", "[{\"id\":41},{\"id\":42},{\"id\":43}]");
        a.harvest("POST", "/shops/3/products", null, ok("{\"id\":44,\"shopId\":3}"), 201, 12);
        assertEquals(List.of("44", "43", "42"), live("/shops/3/products/41"));
        assertEquals(List.of("44", "43", "42"), live("/shops/9/products/41"));
        assertEquals(List.of("4"), live("/shops/3"));
        assertEquals(List.of("4"), live("/shops/3/products"), "a list or a new product needs a shop");
        assertEquals(12, a.producer(a.ids("/shops/9/products/41", null).current()));
        assertNull(a.producer(a.ids("/shops/9", null).current()));
        a.harvest("DELETE", "/shops/3/products/44", null, ok("{}"), 200, 13);
        assertEquals(List.of("43", "42"), live("/shops/3/products/41"));
        assertEquals(List.of("3"), live("/shops/4"), "the shop is still there after one of its products is gone");
        assertTrue(a.isConsumed("44"));
        assertFalse(a.isConsumed("3"));
    }

    @Test
    void whatIsGoneIsGoneForItsOwnKind() {
        list("/orders", "[{\"id\":5},{\"id\":6}]");
        list("/users", "[{\"id\":5},{\"id\":7}]");
        a.harvest("DELETE", "/orders/5", null, ok(""), 204, 1);
        assertTrue(a.isConsumed(a.ids("/orders/5", null).current()));
        assertFalse(a.isConsumed(a.ids("/users/5", null).current()), "before, user 5 was swapped for user 7 on the next PUT");
        assertEquals(List.of("5"), live("/users/7"));
        assertEquals(List.of(), live("/orders/6"));
        list("/orders", "[{\"id\":5}]");
        assertEquals(List.of(), live("/orders/6"), "an old list does not bring it back");
        a.addLiveId("/orders", "5", "nhập tay", "", 0);
        assertEquals(List.of("5"), live("/orders/6"), "told by hand");
        a.markConsumed("5");
        assertTrue(a.isConsumed("/users", "5") && a.isConsumed("/orders", "5"), "marked by hand: whatever it is");
        a.restoreConsumed("5");
        assertFalse(a.isConsumed("5"));
        a.harvest("GET", "/cancellations", null, ok("[{\"id\":1},{\"id\":2}]"), 200, 1);
        assertEquals(List.of("2"), live("/cancellations/1"), "a list of cancellations cancels nothing");
        a.harvest("POST", "/orders/bulk-delete", "POST /orders/bulk-delete HTTP/1.1\r\n\r\n{\"userId\":9,\"orderId\":6}".getBytes(StandardCharsets.UTF_8), ok("{}"), 200, 1);
        assertTrue(a.isConsumed("6"));
        assertFalse(a.isConsumed("9"));
    }

    @Test
    void idsTypedByHandCountForTheirNoun() {
        a.addBulkLiveIds("orders", "101, 102");
        assertEquals(List.of("101", "102"), live("/api/v1/orders/78"));
        assertEquals(List.of(), live("/api/v1/orders/78/items/5"));
        a.addBulkLiveIds("/api/v1/orders/{id}/items", "7");
        assertEquals(List.of("7"), live("/api/v1/orders/78/items/5"));
    }

    @Test
    void anObjectOnlyNamedInTheBodyIsFoundWhenThereIsOneSuchCollection() {
        list("/api/carts", "[{\"id\":7},{\"id\":8}]");
        byte[] r = "POST /checkout/cancel HTTP/1.1\r\n\r\n{\"cartId\":7}".getBytes(StandardCharsets.UTF_8);
        assertEquals(List.of("8"), a.live(a.ids("/checkout/cancel", r).current()));
        list("/admin/carts", "[{\"id\":9}]");
        assertEquals(List.of(), a.live(a.ids("/checkout/cancel", r).current()), "one of two: not guessed");
    }

    @Test
    void onlyWhatCreatesIsACreator() {
        assertTrue(a.creates("/orders", "/orders"));
        assertTrue(a.creates("/orders/create", "/orders"));
        assertFalse(a.creates("/orders/78/cancel", "/orders"));
        assertFalse(a.creates("/orders/export", "/orders"));
        a.harvest("POST", "/orders/78/cancel", null, ok("{\"id\":78}"), 200, 5);
        assertNull(a.findProducerGid("/orders/78"));
        a.harvest("POST", "/orders/create", null, ok("{\"id\":79}"), 200, 6);
        assertEquals(6, a.findProducerGid("/orders/78"));
    }

    /** Before: the whole body went through UTF-8, so a file in it was destroyed; a phone number became "0912345678_5". */
    @Test
    void anotherEmailAndEverythingElseByteForByte() {
        ActionEngine a = new ActionEngine();
        byte[] file = new byte[5000];
        new java.util.Random(9).nextBytes(file);
        String json = "{\"email\": \"an+3@x.vn\", \"username\":\"Bún \\\"Chả\\\"\",\"phone\":\"0912349999\",\"code\" : \"K_7\",\"name\":\"email\"}";
        byte[] head = ("POST /u HTTP/1.1\nHost: x\nContent-Length: 1\n\n" + json).getBytes(java.nio.charset.StandardCharsets.UTF_8);
        byte[] raw = java.util.Arrays.copyOf(head, head.length + file.length);
        System.arraycopy(file, 0, raw, head.length, file.length);
        byte[] now = a.refreshUniqueFields(raw);
        String s = new String(now, 0, now.length - file.length, java.nio.charset.StandardCharsets.UTF_8);
        assertArrayEquals(file, java.util.Arrays.copyOfRange(now, now.length - file.length, now.length));
        java.util.regex.Matcher m = java.util.regex.Pattern.compile("an\\+(\\d+)@").matcher(s);
        assertTrue(m.find(), s);
        int n = Integer.parseInt(m.group(1));
        String want = json.replace("an+3@", "an+" + n + "@").replace("Chả\\\"", "Chả\\\"_" + n).replace("9999", String.format("%04d", (9999 + n) % 10_000)).replace("K_7", "K_" + n);
        assertEquals("POST /u HTTP/1.1\nHost: x\nContent-Length: " + (want.getBytes(java.nio.charset.StandardCharsets.UTF_8).length + file.length) + "\n\n" + want, s);
        byte[] none = "POST /u HTTP/1.1\r\n\r\n{\"a\":1}".getBytes();
        assertSame(none, a.refreshUniqueFields(none));
        byte[] big = ("POST /u HTTP/1.1\r\n\r\n{\"code\":\"" + "\\n".repeat(400_000) + "\"}").getBytes();
        assertTrue(a.refreshUniqueFields(big).length > big.length, "no stack overflow");
    }
}
