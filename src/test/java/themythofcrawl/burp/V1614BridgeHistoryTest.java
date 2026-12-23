package themythofcrawl.burp;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.lang.reflect.Proxy;
import java.nio.charset.StandardCharsets;
import java.time.ZonedDateTime;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Function;

import org.junit.jupiter.api.Test;

import burp.api.montoya.MontoyaApi;
import burp.api.montoya.core.ByteArray;
import burp.api.montoya.http.HttpService;
import burp.api.montoya.http.message.MimeType;
import burp.api.montoya.http.message.requests.HttpRequest;
import burp.api.montoya.http.message.responses.HttpResponse;
import burp.api.montoya.proxy.ProxyHistoryFilter;
import burp.api.montoya.proxy.ProxyHttpRequestResponse;
import themythofcrawl.app.Bridge;
import themythofcrawl.core.HttpBytes;

/** V_16.14: how Burp's Proxy history is read, with a stand-in for Burp. Any call that is not expected fails the test. */
class V1614BridgeHistoryTest {
    private final List<ProxyHttpRequestResponse> rows = new ArrayList<>();
    private final List<String> asked = new ArrayList<>();

    @SuppressWarnings("unchecked")
    private static <T> T fake(Class<T> c, Map<String, Function<Object[], Object>> how) {
        return (T) Proxy.newProxyInstance(c.getClassLoader(), new Class<?>[] {c}, (p, m, a) -> {
            Function<Object[], Object> f = how.get(m.getName());
            if (f == null) {
                throw new AssertionError("không được gọi " + c.getSimpleName() + "." + m.getName());
            }
            return f.apply(a);
        });
    }

    private static ByteArray bytes(byte[] b) {
        return fake(ByteArray.class, Map.of("getBytes", a -> b, "length", a -> b.length,
                "subArray", a -> bytes(Arrays.copyOfRange(b, (int) a[0], (int) a[1]))));
    }

    private void row(int id, ZonedDateTime at, String request, String response) {
        byte[] q = request.getBytes(StandardCharsets.UTF_8);
        String[] l = request.split(" ");
        HttpRequest req = fake(HttpRequest.class, Map.of("toByteArray", a -> bytes(q), "method", a -> l[0], "path", a -> l[1]));
        HttpService s = fake(HttpService.class, Map.of("host", a -> "a.test", "port", a -> 443, "secure", a -> true));
        Map<String, Function<Object[], Object>> how = new HashMap<>(Map.of("id", a -> id, "time", a -> at, "finalRequest", a -> req, "request", a -> req,
                "httpService", a -> s, "hasResponse", a -> response != null));
        if (response != null) {
            byte[] b = response.getBytes(StandardCharsets.UTF_8);
            HttpResponse r = fake(HttpResponse.class, Map.of("toByteArray", a -> {
                asked.add("trả lời " + id);
                return bytes(b);
            }, "headerValue", a -> HttpBytes.header(b, (String) a[0]), "statusCode", a -> (short) (int) HttpBytes.statusCode(b),
                    "bodyOffset", a -> HttpBytes.bodyOffset(b), "mimeType", a -> MimeType.JSON));
            how.put("response", a -> r);
        }
        rows.add(fake(ProxyHttpRequestResponse.class, how));
    }

    private MontoyaBridge bridge() {
        burp.api.montoya.proxy.Proxy proxy = fake(burp.api.montoya.proxy.Proxy.class, Map.of("history", a -> {
            List<ProxyHttpRequestResponse> out = new ArrayList<>();
            for (ProxyHttpRequestResponse r : rows) {
                if (((ProxyHistoryFilter) a[0]).matches(r)) {
                    out.add(r);
                }
            }
            return out;
        }));
        return new MontoyaBridge(fake(MontoyaApi.class, Map.of("proxy", a -> proxy)));
    }

    @Test
    void rowsAreReadOnlyWhenWantedAndNothingElseOfBurpIsTouched() {
        ZonedDateTime at = ZonedDateTime.now();
        row(1, at, "GET /a?x=1 HTTP/1.1\r\nHost: a.test\r\n\r\n", "HTTP/1.1 200 OK\r\nContent-Type: application/json\r\n\r\n{\"a\":1}");
        row(2, at, "POST /b HTTP/1.1\r\nHost: a.test\r\n\r\n" + "x".repeat(400_000), "HTTP/1.1 200 OK\r\nX-JCrawl-Held: true\r\n\r\n{}");
        row(3, null, "PUT /c HTTP/1.1\r\nHost: a.test\r\n\r\n{}", "HTTP/1.1 201 OK\r\nX-JCrawl-Sent: 1\r\n\r\n{}");
        row(4, at, "PUT /d HTTP/1.1\r\nHost: a.test\r\n\r\n{}", null);
        rows.add(fake(ProxyHttpRequestResponse.class, Map.of("id", a -> 5, "finalRequest", a -> {
            throw new IllegalStateException("dòng hỏng");
        })));
        row(6, at, "GET /e HTTP/1.1\r\nHost: a.test\r\n\r\n", "HTTP/1.1 404 OK\r\n\r\n");
        MontoyaBridge b = bridge();
        Map<Integer, Bridge.Past> got = new HashMap<>();
        List<Integer> seen = new ArrayList<>();
        assertTrue(b.readHistory(new Bridge.HistoryReader() {
            @Override
            public boolean want(int id) {
                seen.add(id);
                return id != 6;
            }

            @Override
            public void row(Bridge.Past p) {
                got.put(p.id(), p);
            }
        }));
        assertEquals(List.of(1, 2, 3, 4, 5, 6), seen);
        assertEquals(java.util.Set.of(1, 2, 3, 4), got.keySet(), "dòng hỏng không chặn các dòng sau");
        Bridge.Past one = got.get(1);
        assertEquals("GET /a?x=1", one.method() + " " + one.path());
        assertEquals(200, one.status());
        assertEquals(7, one.length());
        assertEquals(at.toInstant().toEpochMilli(), one.timeMs());
        assertEquals("{\"a\":1}", new String(one.reply().get()).split("\r\n\r\n")[1]);
        assertTrue(got.get(2).held());
        assertEquals(0, got.get(2).status());
        assertNull(got.get(2).reply().get(), "trả lời của JCrawl không phải của site");
        assertEquals(256 * 1024, got.get(2).request().length);
        assertTrue(got.get(3).relayed());
        assertEquals(0, got.get(3).timeMs());
        assertEquals(0, got.get(4).status());
        assertNull(got.get(4).reply().get());
        assertTrue(asked.stream().noneMatch(x -> x.endsWith("6")), "dòng đã biết thì không đọc");

        Bridge.Whole w = b.historyRow(2);
        assertEquals(400_000, w.request().length - "POST /b HTTP/1.1\r\nHost: a.test\r\n\r\n".length());
        assertArrayEquals("HTTP/1.1 404 OK\r\n\r\n".getBytes(), b.historyRow(6).response());
        assertNull(b.historyRow(4).response());
        assertNull(b.historyRow(99));
    }
}
