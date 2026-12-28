package themythofcrawl.app;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import themythofcrawl.V1613KeepOkTest;
import themythofcrawl.core.Config;
import themythofcrawl.app.Prefs;
import themythofcrawl.model.ApiGroup;
import themythofcrawl.model.Service;

/** V_16.24: the lists are told what the browser calls right now, new or not, and nothing that came another way. */
class V1624MetTest {
    private static final Service SITE = new Service("api.shop.test", 443, true);
    private static final String CART = "Giỏ hàng", ORDER = "Đơn hàng";
    private Engine e;

    @BeforeEach
    void open() {
        e = new Engine(new V1613KeepOkTest.Site(), Prefs.memory(), null);
        e.open(new MemoryStorage());
        Config c = e.config().copy();
        c.captureEnabled = true;
        c.autoSend = false;
        c.apiRegexEnabled = false;
        c.confirmNewApis = false;
        e.applyConfig(c);
        e.changes().drain();
    }

    @AfterEach
    void close() {
        e.close();
    }

    static Engine.Message msg(String method, String path, Integer status) {
        byte[] req = (method + " " + path + " HTTP/1.1\r\nHost: api.shop.test\r\n\r\n").getBytes(StandardCharsets.ISO_8859_1);
        byte[] resp = status == null ? null : ("HTTP/1.1 " + status + " X\r\nContent-Type: application/json\r\nContent-Length: 2\r\n\r\n{}").getBytes(StandardCharsets.ISO_8859_1);
        return new Engine.Message(SITE, req, resp, "https://api.shop.test" + path);
    }

    private List<Changes.Met> browse(String branch, String path) {
        e.setDestination(branch);
        e.onProxyMessage(msg("GET", path, 200));
        e.awaitCaptures();
        return e.changes().drain().met();
    }

    @Test
    void newOnesAndOldOnes() {
        List<Changes.Met> met = browse(CART, "/api/cart");
        assertEquals(1, met.size());
        assertTrue(met.get(0).fresh());
        ApiGroup g = met.get(0).api();
        assertEquals(CART, g.branch());
        met = browse(CART, "/api/cart");
        assertEquals(List.of(new Changes.Met(g, false)), met, "called again");
        assertEquals(List.of(), e.changes().drain().met(), "said once");
        assertEquals(1, e.groups().size());
    }

    @Test
    void theCopyOfTheBranchItWasCalledIn() {
        ApiGroup first = browse(CART, "/api/me").get(0).api();
        List<Changes.Met> met = browse(ORDER, "/api/me");
        assertTrue(met.get(0).fresh(), "another place: a copy of its own");
        ApiGroup copy = met.get(0).api();
        assertEquals(ORDER, copy.branch());
        assertSame(copy, browse(ORDER, "/api/me").get(0).api());
        assertSame(first, browse(CART, "/api/me").get(0).api());
    }

    @Test
    void whatIsNotTheBrowserSaysNothing() {
        e.setDestination(CART);
        e.submitManual(List.of(msg("GET", "/api/by-hand", 200)), false, e.activeBranch().id());
        e.awaitCaptures();
        assertNotNull(e.process(msg("GET", "/api/called", 200), "Proxy", true, e.activeBranch().id()), "a line made by another part of JCrawl");
        assertEquals(2, e.groups().size());
        assertEquals(List.of(), e.changes().drain().met());
        assertEquals(List.of(), browse(CART, "/logo.png"), "a request that is not kept");
        Config c = e.config().copy();
        c.captureEnabled = false;
        e.applyConfig(c);
        assertEquals(List.of(), browse(CART, "/api/while-off"));
    }

    @Test
    void whatIsHeldAndThenGoesThrough() {
        e.setDestination(ORDER);
        Engine.Message m = msg("POST", "/api/orders", 201);
        e.onProxyHeldRequest(m.service(), m.request(), m.url(), null, "Proxy-Held");
        e.awaitCaptures();
        List<Changes.Met> met = e.changes().drain().met();
        assertEquals(1, met.size());
        assertTrue(met.get(0).fresh() && met.get(0).api().heldAtProxy());
        e.onProxyMessage(m);
        e.awaitCaptures();
        assertEquals(List.of(new Changes.Met(met.get(0).api(), false)), e.changes().drain().met());
        assertFalse(met.get(0).api().heldAtProxy());
        assertEquals(1, e.groups().size());
    }

    @Test
    void manyOnesAreOnlyTheLastOnes() {
        Changes c = new Changes();
        List<ApiGroup> all = new ArrayList<>();
        for (int i = 0; i < Changes.MOST_MET + 40; i++) {
            all.add(e.process(msg("GET", "/api/m" + i, 200), "Proxy", true, e.activeBranch().id()));
            c.met(all.get(i), true);
        }
        c.met(all.get(100), false);
        List<Changes.Met> met = c.drain().met();
        assertEquals(Changes.MOST_MET, met.size());
        assertEquals(new Changes.Met(all.get(100), true), met.get(met.size() - 1), "called again it is the last one, and still new");
        assertSame(all.get(40), met.get(0).api());
        assertTrue(c.drain().empty());
        c.met(all.get(0), false);
        assertFalse(c.drain().empty());
    }
}
