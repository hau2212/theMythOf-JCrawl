package themythofcrawl.ui;

import static org.junit.jupiter.api.Assertions.*;

import java.nio.charset.StandardCharsets;
import java.util.List;

import org.junit.jupiter.api.Test;

import themythofcrawl.app.Engine;
import themythofcrawl.app.MemoryStorage;
import themythofcrawl.core.Config;
import themythofcrawl.excel.TargetList;
import themythofcrawl.model.ApiGroup;
import themythofcrawl.model.Service;

/** V_11.6: every request that falls on the same Excel row of the same host is ONE API. */
class V116DedupTest {
    private static TargetList excel(String... paths) {
        List<List<Object>> rows = new java.util.ArrayList<>();
        rows.add(List.of("STT", "PROTOCOL", "PATH"));
        int i = 1;
        for (String p : paths) {
            rows.add(List.of(String.valueOf(i++), "GET", p));
        }
        return TargetList.fromRows(rows, "t.xlsx", "S");
    }

    private static Engine.Message msg(String host, int port, String path) {
        String req = "GET " + path + " HTTP/1.1\r\nHost: " + host + "\r\n\r\n";
        return new Engine.Message(new Service(host, port, true), req.getBytes(StandardCharsets.ISO_8859_1),
                "HTTP/1.1 200 OK\r\n\r\n{}".getBytes(StandardCharsets.ISO_8859_1), "https://" + host + path);
    }

    private static ApiGroup cap(Engine e, String host, String path) {
        return e.process(msg(host, 443, path), "Proxy", true, e.activeBranch().id());
    }

    private static Engine engine() {
        Engine e = V70MultiRoleTeamTest.engine(new V70MultiRoleTeamTest.Server(), "A");
        e.open(new MemoryStorage());
        Config c = e.config().copy();
        c.targetAllowPrefix = true;
        c.targetQueryMode = Config.QueryModeOption.VALUES;
        e.applyConfig(c);
        return e;
    }

    @Test
    void twoIdsSameRowSameHostIsOneApi() {
        Engine e = engine();
        e.setTargets(excel("/api/a/{id}/c/{id}", "/api/list?type=1"));
        ApiGroup first = cap(e, "shop.vn", "/api/a/1/c/2");
        assertNotNull(first);
        for (String p : List.of("/api/a/9/c/7", "/api/a/abc/c/xyz", "/api/a/1/c/2?x=1", "/api/a/1/c/2/",
                "/api/a/550e8400-e29b-41d4-a716-446655440000/c/a-b_c", "/v2/api/a/5/c/6", "/tenant/55/api/a/5/c/6")) {
            assertNull(cap(e, "shop.vn", p), p + " is the same Excel row: not a new API");
        }
        assertTrue(e.explainSameApi(first).contains("Khớp dòng Excel 2"), e.explainSameApi(first));

        assertNotNull(cap(e, "admin.shop.vn", "/api/a/1/c/2"), "another host stays its own API");
        assertNotNull(cap(e, "shop.vn", "/api/list?type=1"));
        assertNull(cap(e, "shop.vn", "/api/list?type=2"), "query only chooses the row: same API");
        assertNull(cap(e, "shop.vn", "/api/list"));
        e.close();
    }

    @Test
    void excelLoadedLaterMergesAndUnloadSplits() {
        Engine e = engine();
        ApiGroup a = cap(e, "shop.vn", "/api/a/x1/c/y1");
        ApiGroup b = cap(e, "shop.vn", "/api/a/x2/c/y2");
        ApiGroup other = cap(e, "admin.shop.vn", "/api/a/x3/c/y3");
        assertTrue(e.isOrigin(b), "word IDs without Excel: two APIs");
        e.setTargets(excel("/API/A/{ID}/C/{ID}"));
        assertTrue(e.isOrigin(a));
        assertFalse(e.isOrigin(b), "Excel loaded later: merged");
        assertTrue(e.isOrigin(other), "other host untouched");
        e.setTargets(null);
        assertTrue(e.isOrigin(b), "no Excel any more: split back");
        e.close();
    }

    @Test
    void explainWithoutMatch() {
        Engine e = engine();
        ApiGroup g = cap(e, "shop.vn", "/api/z/1");
        assertTrue(e.explainSameApi(g).contains("Chưa tải file Excel"));
        e.setTargets(excel("/api/a/{id}"));
        assertTrue(e.explainSameApi(g).contains("Không khớp dòng Excel"));
        e.close();
    }
}
