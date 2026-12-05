package themythofcrawl.burp;

import static org.junit.jupiter.api.Assertions.*;

import java.lang.reflect.Proxy;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.ZonedDateTime;
import java.util.List;
import java.util.Optional;

import org.junit.jupiter.api.Test;

import burp.api.montoya.core.ByteArray;
import burp.api.montoya.http.HttpService;
import burp.api.montoya.http.handler.TimingData;
import burp.api.montoya.http.message.HttpRequestResponse;
import burp.api.montoya.http.message.requests.HttpRequest;
import burp.api.montoya.http.message.responses.HttpResponse;
import themythofcrawl.ui.LoggerExportDialog;

/** V_13.9: "Đưa bản gốc sang Logger++" takes the selected history items exactly as they happened. */
class V139OriginalsTest {

    @SuppressWarnings("unchecked")
    static <T> T fake(Class<T> type, java.util.function.Function<String, Object> answer) {
        return (T) Proxy.newProxyInstance(type.getClassLoader(), new Class<?>[] {type}, (p, m, a) -> switch (m.getName()) {
            case "hashCode" -> System.identityHashCode(p);
            case "equals" -> p == a[0];
            case "toString" -> type.getSimpleName();
            default -> answer.apply(m.getName());
        });
    }

    static ByteArray bytes(String s) {
        byte[] b = s.getBytes(StandardCharsets.ISO_8859_1);
        return fake(ByteArray.class, n -> n.equals("getBytes") ? b : n.equals("length") ? b.length : null);
    }

    static HttpRequestResponse item(String req, String resp, ZonedDateTime sent) {
        HttpService svc = fake(HttpService.class, n -> switch (n) {
            case "host" -> "api.shop.test";
            case "port" -> 443;
            case "secure" -> true;
            default -> null;
        });
        HttpRequest rq = fake(HttpRequest.class, n -> n.equals("toByteArray") ? bytes(req) : null);
        HttpResponse rs = resp == null ? null : fake(HttpResponse.class, n -> n.equals("toByteArray") ? bytes(resp) : null);
        TimingData td = sent == null ? null : fake(TimingData.class, n -> switch (n) {
            case "timeRequestSent" -> sent;
            case "timeBetweenRequestSentAndEndOfResponse" -> Duration.ofMillis(1500);
            default -> Duration.ZERO;
        });
        return fake(HttpRequestResponse.class, n -> switch (n) {
            case "request" -> rq;
            case "response" -> rs;
            case "hasResponse" -> rs != null;
            case "httpService" -> svc;
            case "timingData" -> Optional.ofNullable(td);
            default -> null;
        });
    }

    @Test
    void historyItemsKeepTheirOriginalTimeAndBytes() {
        ZonedDateTime t = ZonedDateTime.parse("2026-12-04T21:54:53+07:00");
        String req = "POST /api/v1/client/auth/azure/refresh HTTP/1.1\r\nHost: api.shop.test\r\n\r\n{}";
        String ok = "HTTP/1.1 200 OK\r\nContent-Length: 2\r\n\r\n{}";
        List<LoggerExportDialog.Row> rows = CloneMenuProvider.originals(List.of(
                item(req, ok, t),
                item("GET /no-response HTTP/1.1\r\n\r\n", null, t),
                item("GET /old HTTP/1.1\r\n\r\n", "HTTP/1.1 400 Bad Request\r\n\r\n", null)), "PROXY");
        assertEquals(2, rows.size(), "an item without a response cannot be pushed");
        LoggerExportDialog.Row r = rows.get(0);
        assertEquals(req, new String(r.request(), StandardCharsets.ISO_8859_1));
        assertEquals(ok, new String(r.response(), StandardCharsets.ISO_8859_1));
        assertEquals(t.toInstant().toEpochMilli(), r.requestTimeMs());
        assertEquals(t.toInstant().toEpochMilli() + 1500, r.responseTimeMs());
        assertEquals("api.shop.test", r.service().host());
        assertEquals("PROXY", r.tool());
        assertEquals(0, rows.get(1).requestTimeMs(), "no timing data: the click time is used later");
    }
}
