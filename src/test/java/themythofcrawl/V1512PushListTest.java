package themythofcrawl;

import static org.junit.jupiter.api.Assertions.*;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;

import org.junit.jupiter.api.Test;

import themythofcrawl.core.PushList;
import themythofcrawl.model.Service;

/** V_15.12 "Danh sách đẩy": gather past exchanges, edit the list, keep it on disk byte for byte. */
class V1512PushListTest {
    private static final Service S = new Service("api.example.test", 443, true);

    private static PushList.Item item(String method, String path, String body, int status) {
        byte[] req = (method + " " + path + " HTTP/1.1\r\nHost: api.example.test\r\nContent-Length: " + body.length() + "\r\n\r\n" + body)
                .getBytes(StandardCharsets.ISO_8859_1);
        byte[] resp = ("HTTP/1.1 " + status + " X\r\nContent-Length: 2\r\n\r\n{}").getBytes(StandardCharsets.ISO_8859_1);
        return new PushList.Item(0, S, req, resp, 1_700_000_000_000L, "PROXY", "Burp proxy", "", 1L);
    }

    private static List<String> paths(PushList l) {
        return l.items().stream().map(PushList.Item::pathQuery).toList();
    }

    private static List<Long> ids(PushList l, String... pathsWanted) {
        List<Long> out = new ArrayList<>();
        for (PushList.Item i : l.items()) {
            for (String p : pathsWanted) {
                if (i.pathQuery().equals(p)) {
                    out.add(i.id());
                }
            }
        }
        return out;
    }

    @Test
    void addSkipsTheVerySameExchange() {
        PushList l = new PushList();
        AtomicInteger fired = new AtomicInteger();
        l.addListener(fired::incrementAndGet);
        PushList.Added a = l.add(List.of(item("GET", "/a", "", 200), item("DELETE", "/b/1", "", 204)));
        assertEquals(2, a.added());
        PushList.Added again = l.add(List.of(item("GET", "/a", "", 200), item("GET", "/c", "", 200)));
        assertEquals(1, again.added());
        assertEquals(1, again.duplicates());
        assertEquals(List.of("/a", "/b/1", "/c"), paths(l), "kept in click order");
        assertEquals(2, fired.get());
        PushList.Item later = new PushList.Item(0, S, l.items().get(0).request(), l.items().get(0).response(), 1_700_000_999_000L,
                "PROXY", "Burp proxy", "", 1L);
        assertEquals(1, l.add(List.of(later)).added(), "the same call made again later is another history entry");
        assertEquals("DELETE", l.items().get(1).method());
        assertEquals(204, l.items().get(1).status());
    }

    @Test
    void moveRemoveNoteDedupe() {
        PushList l = new PushList();
        l.add(List.of(item("GET", "/1", "", 200), item("GET", "/2", "", 200), item("GET", "/3", "", 200),
                item("POST", "/4", "{\"a\":1}", 200), item("POST", "/4", "{\"a\":1}", 500), item("POST", "/4", "{\"a\":2}", 200)));
        assertTrue(l.move(ids(l, "/3"), -1));
        assertEquals(List.of("/1", "/3", "/2", "/4", "/4", "/4"), paths(l));
        assertFalse(l.move(ids(l, "/1"), -1), "already at the top");
        assertTrue(l.move(ids(l, "/1", "/3"), 1), "a block moves together");
        assertEquals(List.of("/2", "/1", "/3", "/4", "/4", "/4"), paths(l));

        long first = l.items().get(0).id();
        assertTrue(l.setNote(first, "  xóa tài khoản  "));
        assertEquals("xóa tài khoản", l.byId(first).note());

        assertEquals(1, l.dedupe(), "same method + host + path + body: the second /4 {a:1} goes");
        assertEquals(5, l.size());
        assertEquals(200, l.items().get(3).status(), "the first one is kept");

        assertEquals(2, l.remove(ids(l, "/1", "/2")));
        assertEquals(List.of("/3", "/4", "/4"), paths(l));
        l.clear();
        assertEquals(0, l.size());
    }

    @Test
    void limit() {
        PushList l = new PushList();
        List<PushList.Item> many = new ArrayList<>();
        for (int i = 0; i < PushList.MAX + 7; i++) {
            many.add(item("GET", "/n/" + i, "", 200));
        }
        PushList.Added a = l.add(many);
        assertEquals(PushList.MAX, a.added());
        assertEquals(7, a.overLimit());
        assertEquals(PushList.MAX, l.size());
    }

    @Test
    void jsonKeepsBytesOrderAndNotes() {
        PushList l = new PushList();
        PushList.Item bin = new PushList.Item(0, new Service("h.test", 8443, false),
                "PUT /x HTTP/1.1\r\nHost: h.test\r\n\r\nÿ\u0000é".getBytes(StandardCharsets.ISO_8859_1),
                "HTTP/1.1 200 OK\r\n\r\nđã".getBytes(StandardCharsets.UTF_8), 5L, "REPEATER", "Burp repeater", "", 9L);
        l.add(List.of(item("GET", "/a", "", 200), bin));
        l.setNote(l.items().get(1).id(), "ghi chú");
        String json = l.toJson();

        PushList back = new PushList();
        back.loadJson(json);
        assertEquals(2, back.size());
        PushList.Item b = back.items().get(1);
        assertArrayEquals(bin.request(), b.request());
        assertArrayEquals(bin.response(), b.response());
        assertEquals(8443, b.service().port());
        assertFalse(b.service().secure());
        assertEquals("ghi chú", b.note());
        assertEquals("REPEATER", b.tool());
        assertEquals(5L, b.timeMs());

        back.loadJson("{\"items\":[{\"host\":\"x\",\"request\":\"%%%\"},{\"host\":\"\",\"request\":\"\"}]}");
        assertEquals(1, back.size(), "a broken entry is skipped, the rest loads");
        back.loadJson(null);
        assertEquals(0, back.size());
    }
}
