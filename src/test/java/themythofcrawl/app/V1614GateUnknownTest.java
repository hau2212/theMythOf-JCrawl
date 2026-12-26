package themythofcrawl.app;

import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Set;

import themythofcrawl.OldList;
import themythofcrawl.core.ActionEngine;
import themythofcrawl.core.ActionPolicyLedger;
import themythofcrawl.core.OldRules;
import themythofcrawl.core.ProxyInterceptQueue;
import themythofcrawl.model.ActionPolicy;
import themythofcrawl.model.ApiGroup;
import themythofcrawl.model.Service;

import static org.junit.jupiter.api.Assertions.*;

/** V_16.14: a request nobody can place yet counts as a new API at the gate: it is held, never let through on a guess. */
class V1614GateUnknownTest {
    private static final Service S = new Service("shop.test", 443, true);
    private static final String ORDER = "{\"order\":%s,\"total\":10,\"note\":\"x\",\"state\":\"y\"}";

    private static Engine shop() {
        Engine e = V1614LinesTest.engine(new MemoryStorage());
        for (int id = 1001; id < 1006; id++) {
            V1614LinesTest.capture(e, V1614ExcelRowTest.call("POST", "/api/orders/" + id, ORDER.formatted(id)));
        }
        V1614LinesTest.capture(e, V1614ExcelRowTest.call("POST", "/api/orders/import", "{\"rows\":3,\"file\":\"a\"}"));
        V1614LinesTest.capture(e, V1614ExcelRowTest.call("POST", "/api/orders/9000", "{\"report\":\"year\",\"pages\":[1,2]}"));
        for (String u : List.of("an", "binh", "chi")) {
            V1614LinesTest.capture(e, V1614ExcelRowTest.call("POST", "/api/users/" + u, "{\"name\":\"" + u + "\",\"mail\":\"m\",\"role\":\"r\"}"));
        }
        e.sameApi().settleNow();
        return e;
    }

    private static boolean held(Engine e, String path) {
        Engine.ProxyInterceptOutcome o = e.evaluateProxyIntercept(S, ("POST " + path + " HTTP/1.1\r\nHost: shop.test\r\n\r\n{}").getBytes(), "https://shop.test" + path);
        return o != null && o.shouldBlock();
    }

    private static String what(Engine e, String path) {
        return e.classifyHeld(new ProxyInterceptQueue().enqueue(S, "POST", path, null, "", "", null, ("POST " + path + " HTTP/1.1\r\n\r\n{}").getBytes()));
    }

    private static void holdEverything(Engine e) {
        e.actionEngine().policyLedger().createAtTop(new ActionPolicy(null, "giữ hết", "", true, 100, ActionPolicy.ScopeType.GLOBAL, List.of(), true, "",
                ActionPolicy.PathMatchType.WILDCARD, "*", null, List.of("POST"), ActionPolicy.Stage.PROXY_GATE, ActionPolicy.ProxyEffect.INTERCEPT_WAIT,
                ActionEngine.ActionMode.NONE, 200, null, null, "", 0, 0, "", 0L, "", 0));
    }

    private static ApiGroup line(Engine e, String path) {
        return e.groups().stream().filter(g -> g.calls().stream().anyMatch(c -> c.path().equals(path))).findFirst().orElseThrow();
    }

    @Test
    void lettingOneApiPassLetsNoOtherOnePass() {
        Engine e = shop();
        try {
            holdEverything(e);
            assertEquals(6, e.groups().size(), () -> String.valueOf(e.groups().stream().map(ApiGroup::path).toList()));
            e.gate().api(line(e, "/api/orders/1001"), ActionPolicy.ProxyEffect.ALLOW_EXPLICIT);
            for (int id = 1001; id < 1006; id++) {
                assertFalse(held(e, "/api/orders/" + id), "đơn " + id);
            }
            assertFalse(held(e, "/api/orders/1777?x=1"), "đơn mới, cùng là số");
            assertTrue(held(e, "/api/orders/import"), "chức năng đã biết");
            assertTrue(held(e, "/api/orders/9000"), "số này là một API khác, đã biết");
            assertTrue(held(e, "/api/orders/export"), "chức năng chưa gặp bao giờ");
            assertTrue(held(e, "/api/orders/tong-ket"), "từ lạ chưa biết là gì");
            assertTrue(held(e, "/api/orders/1001/cancel"));
            assertTrue(held(e, "/api/orders"));

            // a line whose value is a word: only that one, until it is known what the word is
            e.gate().api(line(e, "/api/users/an"), ActionPolicy.ProxyEffect.ALLOW_EXPLICIT);
            assertFalse(held(e, "/api/users/an"));
            assertEquals("Trùng", what(e, "/api/users/an").split(" ")[0]);
            assertTrue(held(e, "/api/users/dung"));
            assertEquals("API mới", what(e, "/api/users/dung"));
            assertEquals("API mới", what(e, "/api/users/export"));
        } finally {
            e.close();
        }
    }

    /** The user said which part changes: what is known passes, a stranger is asked about. */
    @Test
    void afterAMarkTheKnownValuesPassAndStrangersAreHeld() {
        Engine e = shop();
        try {
            holdEverything(e);
            e.addPathPattern("*", "/api/users/{user}");
            ApiGroup users = line(e, "/api/users/an");
            assertSame(users, line(e, "/api/users/binh"));
            e.gate().api(users, ActionPolicy.ProxyEffect.ALLOW_EXPLICIT);
            assertEquals("/api/users/{user}", e.actionEngine().policyLedger().all().get(0).pathPattern());
            for (String u : List.of("an", "binh", "chi")) {
                assertFalse(held(e, "/api/users/" + u), u);
            }
            assertTrue(held(e, "/api/users/export"));
            assertTrue(held(e, "/api/users/dung"), "chưa thấy bao giờ, không ai nói chắc được");
            // asked about in the queue, captured, and its reply is the one of a user
            V1614LinesTest.capture(e, V1614ExcelRowTest.call("POST", "/api/users/dung", "{\"name\":\"dung\",\"mail\":\"m\",\"role\":\"r\"}"));
            e.sameApi().settleNow();
            assertSame(users, line(e, "/api/users/dung"));
            assertFalse(held(e, "/api/users/dung"));
        } finally {
            e.close();
        }
    }

    /** Old rules of the Proxy page and the scope "only APIs of the Excel list" hold more rather than less. */
    @Test
    void oldRulesAndTheExcelScope() {
        Engine e = shop();
        try {
            ActionPolicy r = old("ALLOW");
            assertFalse(r.matches("", "shop.test", "POST", "/api/users/export", null), "không biết thì không cho qua");
            assertTrue(r.matches("", "shop.test", "POST", "/api/users/15", null));
            assertTrue(old("INTERCEPT_WAIT").matches("", "shop.test", "POST", "/api/users/export", null), "luật giữ thì giữ cả thứ chưa biết");
        } finally {
            e.close();
        }
    }

    private static ActionPolicy old(String effect) {
        ActionPolicyLedger l = new ActionPolicyLedger();
        OldRules.load(l, "[]", OldList.json(OldList.rule("r", "người dùng", true, effect, "", true, "", "TEMPLATE", "/api/users/{user}", Set.of("POST"), 200, null)), false);
        return l.all().get(0);
    }
}
