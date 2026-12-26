package themythofcrawl.app;

import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.Set;
import java.util.TreeSet;

import themythofcrawl.core.ApiMarks;
import themythofcrawl.collab.InventoryCatalog;
import themythofcrawl.core.ActionEngine;
import themythofcrawl.core.ActionPolicyLedger;
import themythofcrawl.core.ApiIndex;
import themythofcrawl.core.ApiMatch;
import themythofcrawl.core.SiteTraffic;
import themythofcrawl.model.ActionPolicy;
import themythofcrawl.model.ApiGroup;
import themythofcrawl.model.CallSeen;
import themythofcrawl.model.Service;
import themythofcrawl.server.Reconcile;
import themythofcrawl.server.ServerItem;

import static org.junit.jupiter.api.Assertions.*;

/** V_16.14: "is this the same API?" has one answer wherever it is asked: lines, block rules, holds, server, accounts, ID pools. */
class V1614OneIdentityTest {
    private static final int FROM = Integer.getInteger("from", 1), SITES = Integer.getInteger("sites", 8);

    private static ServerItem item(SiteTraffic.Sent c, int n) {
        int q = c.path().indexOf('?');
        String path = q < 0 ? c.path() : c.path().substring(0, q), query = q < 0 ? "" : c.path().substring(q + 1);
        return new ServerItem("i" + n, "r", c.method(), "https://" + c.host() + c.path(), c.host(), 443, true, path, query, 200, "an", "", "", false, 1,
                "", n, "", "", "", List.of(), false, "", "");
    }

    @Test
    void everyPlaceGivesTheSameAnswer() {
        java.util.stream.LongStream.range(FROM, FROM + SITES).parallel().forEach(seed -> {
            for (boolean marked : new boolean[] {false, true}) {
                site(seed, marked);
            }
        });
    }

    private static void site(long seed, boolean marked) {
        List<SiteTraffic.Sent> all = new ArrayList<>(SiteTraffic.of(seed));
        Collections.shuffle(all, new Random(seed));
        Engine e = V1614LinesTest.engine(new MemoryStorage());
        String site = "trang " + seed + (marked ? ", đã đánh dấu" : "");
        try {
            all.forEach(c -> V1614LinesTest.capture(e, c));
            e.sameApi().settleNow();
            if (marked) {
                List<ApiMatch.Rule> marks = new ArrayList<>();
                e.sameApi().index().asks().stream().filter(a -> a.score() >= 60).forEach(q -> ApiMarks.join(marks, q.rule("x")));
                e.sameApi().setMarks(marks, "thử");
            }
            Map<String, ApiGroup> lineOf = new HashMap<>();
            for (ApiGroup g : e.groups()) {
                g.calls().stream().map(CallSeen::id).forEach(i -> assertNull(lineOf.put(i, g), site + ": " + i));
            }
            Service s = new Service(all.get(0).host(), 443, true);
            // lines and a request on its way
            for (SiteTraffic.Sent c : all) {
                ApiGroup g = lineOf.get(c.exact());
                assertNotNull(g, site + ": không có dòng cho " + c.exact());
                assertEquals(g.bookKey(), e.sameApi().key(c.method(), new Service(c.host(), 443, true), c.path(), c.request()), site);
                assertEquals(ApiIndex.template(g.bookKey()), e.sameApi().known(c.host(), c.path()).template(), site);
            }
            // the server
            List<ServerItem> items = new ArrayList<>();
            all.forEach(c -> items.add(item(c, items.size())));
            Reconcile.Result r = Reconcile.run("r", items, new Reconcile.Side() {
                @Override
                public List<ApiGroup> groups() {
                    return e.groups();
                }

                @Override
                public String key(String method, Service at, String path) {
                    return e.placeKey(method, at, path);
                }
            });
            for (int i = 0; i < all.size(); i++) {
                Reconcile.Link l = r.linkOf(items.get(i));
                ApiGroup want = lineOf.get(all.get(i).exact());
                if (all.get(i).op().isEmpty()) {
                    assertNotNull(l, site + ": server có " + all.get(i).path() + " mà không khớp dòng nào");
                    assertEquals(want.bookKey(), e.group(l.gid()).bookKey(), site + ": " + all.get(i).path());
                }
            }
            // accounts, the shared list, ID pools: the lines of one path give one name
            InventoryCatalog cat = e.inventoryCatalog();
            for (ApiGroup g : e.groups()) {
                String want = ActionEngine.normalizePathTemplate(ApiIndex.common(ApiIndex.template(g.bookKey())));
                assertEquals(want, e.sameApi().common(g.host(), g.path()), site);
                assertEquals(want, e.actionEngine().template(g.path()), site + ": kho ID");
                cat.recordLocalCapture(g);
                for (CallSeen c : g.calls()) {
                    assertEquals(want, e.actionEngine().template(c.path()), site + ": " + c.path());
                    assertEquals(e.actionEngine().family(g.path()), e.actionEngine().family(c.path()), site + ": " + c.path());
                }
            }
            // holds and rules: what holds one value holds every value of its API; what lets one pass lets no other API pass
            ActionEngine ae = e.actionEngine();
            ActionPolicyLedger led = ae.policyLedger();
            for (ApiGroup g : e.groups()) {
                List<String> mine = g.calls().stream().map(CallSeen::path).toList();
                e.gate().api(g, ActionPolicy.ProxyEffect.BLOCK_DROP);
                for (String p : mine) {
                    assertTrue(led.evaluateProxy("x", g.host(), g.method(), p, null).matched(), site + ": giữ " + g.path() + " mà không giữ " + p);
                }
                assertEquals(ActionPolicy.ProxyEffect.BLOCK_DROP, e.gate().of(g).proxyEffect(), site);
                e.gate().api(g, null);
                assertEquals(0, led.size(), site);

                for (ActionPolicy.ProxyEffect effect : List.of(ActionPolicy.ProxyEffect.BLOCK_DROP, ActionPolicy.ProxyEffect.ALLOW_EXPLICIT)) {
                    boolean allow = effect == ActionPolicy.ProxyEffect.ALLOW_EXPLICIT;
                    ActionPolicy p = new ActionPolicy(null, "thử", "", true, 0, ActionPolicy.ScopeType.PATH_PATTERN, List.of(), true, g.host(),
                            ActionPolicy.PathMatchType.TEMPLATE, e.sameApi().template(g), null, List.of(g.method()), ActionPolicy.Stage.PROXY_GATE,
                            effect, ActionEngine.ActionMode.NONE, 200, null, null, "", 0, 0, "", 0L, "", 0);
                    led.createAtTop(p);
                    for (SiteTraffic.Sent c : all) {
                        boolean hit = led.evaluateProxy("x", c.host(), c.method(), c.path(), null).matched();
                        boolean same = c.method().equals(g.method()) && c.host().equals(g.host())
                                && ApiIndex.template(lineOf.get(c.exact()).bookKey()).equals(ApiIndex.template(g.bookKey()));
                        if (same) {
                            assertTrue(hit, site + ": luật cho " + p.pathPattern() + " bỏ sót " + c.path());
                        } else if (allow) {
                            assertFalse(hit, site + ": luật cho qua " + p.pathPattern() + " cho luôn " + c.path());
                        }
                    }
                    led.clearScope(ActionPolicy.ScopeType.PATH_PATTERN, p.pathPattern(), null);
                    assertEquals(0, led.size(), site);
                }
            }
            assertNotNull(s);
        } finally {
            e.close();
        }
    }

    /** A rule or a hold made for "an" while nobody knew that it is a value goes on for the whole API once it is known. */
    @Test
    void whatWasHeldStaysHeldWhenAWordTurnsOutToBeAValue() {
        Engine e = V1614LinesTest.engine(new MemoryStorage());
        try {
            for (String shop : List.of("an", "binh", "chi")) {
                V1614LinesTest.capture(e, SiteTraffic.sent("POST", "shop.test", "/api/shops/" + shop + "/orders", 200, "application/json",
                        "{\"order\":1,\"total\":2,\"note\":\"x\"}", "{}", Map.of(), ""));
            }
            ActionEngine ae = e.actionEngine();
            ApiGroup an = e.groups().stream().filter(g -> g.path().equals("/api/shops/an/orders")).findFirst().orElseThrow();
            e.gate().api(an, ActionPolicy.ProxyEffect.BLOCK_DROP);
            ae.policyLedger().createAtTop(new ActionPolicy(null, "chặn an", "", true, 0, ActionPolicy.ScopeType.API_EXACT, List.of(), true, "shop.test",
                    ActionPolicy.PathMatchType.TEMPLATE, "/api/shops/an/orders", null, List.of("POST"), ActionPolicy.Stage.PROXY_GATE,
                    ActionPolicy.ProxyEffect.HOLD_SPOOF, ActionEngine.ActionMode.NONE, 200, null, null, "", 0, 0, "", 0L, "", 0));
            assertFalse(ae.policyLedger().evaluateProxy("x", "shop.test", "POST", "/api/shops/binh/orders", null).matched(), "chưa biết thì là API khác");
            assertEquals(3, e.groups().size());
            e.addPathPattern("*", "/api/shops/{shop}/orders");
            assertEquals(1, e.groups().size());
            for (String shop : List.of("an", "binh", "chi")) {
                String p = "/api/shops/" + shop + "/orders";
                assertEquals(2, ae.policyLedger().evaluateProxy("x", "shop.test", "POST", p, null).allMatched().size(), p);
            }
            assertFalse(ae.policyLedger().evaluateProxy("x", "shop.test", "POST", "/api/shops/export/orders", null).matched());
            e.gate().api(e.groups().get(0), null);
            assertEquals(0, ae.policyLedger().size(), "bỏ giữ là bỏ cho cả API");
        } finally {
            e.close();
        }
    }

    /** The accounts of a project are compared by the API, whatever value each of them was given. */
    @Test
    void accountsAreComparedByApi() {
        assertEquals(Engine.endpointKey("get", "/api/users/{user}/orders/{order}"), Engine.endpointKey("GET", "/api/users/{id}/orders/12"));
        assertNotEquals(Engine.endpointKey("GET", "/api/users/export"), Engine.endpointKey("GET", "/api/users/{user}"));
        Set<String> k = new HashSet<>(new TreeSet<>(List.of(Engine.endpointKey("GET", "/a/{x}"), Engine.endpointKey("GET", "/a/{y}"))));
        assertEquals(1, k.size());
    }
}
