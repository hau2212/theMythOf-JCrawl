package themythofcrawl.app;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.charset.StandardCharsets;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;
import java.util.Random;
import java.util.Set;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.atomic.AtomicReference;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import themythofcrawl.OldList;
import themythofcrawl.core.ActionEngine;
import themythofcrawl.core.ActionPolicyLedger;
import themythofcrawl.core.Config;
import themythofcrawl.core.Json;
import themythofcrawl.core.OldRules;
import themythofcrawl.core.ProxyGate;
import themythofcrawl.model.ActionPolicy;
import themythofcrawl.model.ActionPolicy.ProxyEffect;
import themythofcrawl.model.ApiGroup;
import themythofcrawl.model.Service;

/** V_16.22: one list of rules at the Proxy ({@link GateRules}): what the menus change, what a second start keeps, what an older version left. */
final class V1622GateRulesTest {
    private static final Service SHOP = new Service("shop.test", 443, true), OTHER = new Service("other.test", 443, true);

    private static Engine engine(Prefs prefs, Storage in) {
        Engine e = new Engine(V1622SameGateTest.BURP, prefs, null);
        e.open(in);
        Config c = e.config().copy();
        c.apiRegex = "";
        c.autoSend = false;
        c.inScopeOnly = false;
        e.applyConfig(c);
        return e;
    }

    private static Engine engine(Prefs prefs) {
        return engine(prefs, new MemoryStorage());
    }

    private static ApiGroup crawl(Engine e, Service s, String method, String path) {
        e.process(new Engine.Message(s, (method + " " + path + " HTTP/1.1\r\nHost: " + s.host() + "\r\n\r\n").getBytes(StandardCharsets.UTF_8),
                "HTTP/1.1 200 OK\r\n\r\n{\"a\":1}".getBytes(StandardCharsets.UTF_8), "https://" + s.host() + path), "Proxy", true, e.activeBranch().id());
        return e.groups().stream().filter(g -> g.method().equals(method) && g.path().equals(path) && g.host().equals(s.host())).findFirst().orElseThrow();
    }

    /** /orders/5, and the user said that the number changes. */
    private static ApiGroup order(Engine e, Service s, String method) {
        crawl(e, s, method, "/orders/5");
        e.addPathPattern("*", "/orders/{id}");
        ApiGroup g = e.groups().stream().filter(x -> x.method().equals(method) && x.host().equals(s.host()) && x.path().startsWith("/orders/")).findFirst().orElseThrow();
        assertEquals("/orders/{id}", e.sameApi().template(g));
        return g;
    }

    private static ProxyEffect at(Engine e, Service s, String method, String path) {
        Engine.ProxyInterceptOutcome o = e.evaluateProxyIntercept(s, (method + " " + path + " HTTP/1.1\r\nHost: " + s.host() + "\r\n\r\n").getBytes(StandardCharsets.UTF_8), null);
        return o == null ? ProxyEffect.PASS_NONE : o.effect();
    }

    private static ProxyEffect at(Engine e, String method, String path) {
        return at(e, SHOP, method, path);
    }

    private static void hold(Engine e, String... methods) {
        e.setProxyGate(new ProxyGate.Settings(true, ProxyGate.Scope.ALL_HOSTS, "", "", "", Set.of(methods), ProxyGate.Effect.ASK));
    }

    // ------------------------------------------------------------------ a rule made from a request
    /** "Từ nay cho đi thẳng" on a held request is for the next ones of its sort too, and goes on working when that request comes onto the tree. */
    @Test
    void aRuleOfARequestIsForAllLikeIt() {
        Engine e = engine(Prefs.memory());
        hold(e, "POST");
        e.gate().calls(List.<String[]>of(new String[] {"POST", SHOP.host(), "/orders/77/cancel?x=1"}), ProxyEffect.ALLOW_EXPLICIT);
        for (String p : List.of("/orders/77/cancel", "/orders/78/cancel?y=2", "/orders/1/cancel")) {
            assertEquals(ProxyEffect.ALLOW_EXPLICIT, at(e, "POST", p), p);
        }
        for (String p : List.of("/orders/export/cancel", "/orders/77", "/orders/77/cancel/now", "/users/77/cancel")) {
            assertEquals(ProxyEffect.INTERCEPT_WAIT, at(e, "POST", p), p);
        }
        ApiGroup g = crawl(e, SHOP, "POST", "/orders/77/cancel");
        assertEquals(ProxyEffect.ALLOW_EXPLICIT, at(e, "POST", "/orders/77/cancel"), "one number alone is not known to be a name");
        assertEquals(ProxyEffect.ALLOW_EXPLICIT, at(e, "POST", "/orders/78/cancel"));
        assertEquals(ProxyEffect.ALLOW_EXPLICIT, e.gate().of(g).proxyEffect(), "and the menu of the API shows it");
        crawl(e, SHOP, "POST", "/orders/export/cancel");
        assertEquals(ProxyEffect.ALLOW_EXPLICIT, at(e, "POST", "/orders/77/cancel"), "a word beside it changes nothing");
        assertEquals(ProxyEffect.INTERCEPT_WAIT, at(e, "POST", "/orders/export/cancel"));
        e.gate().api(g, null);
        assertEquals(ProxyEffect.INTERCEPT_WAIT, at(e, "POST", "/orders/77/cancel"));
        assertTrue(e.actionPolicyLedger().all().stream().noneMatch(p -> p.pathPattern().contains("orders")));
        e.close();
    }

    /** /step/1 and /step/2 are two functions: letting one pass says nothing about the other, also when none of them was ever seen. */
    @Test
    void aNumberThatNamesAFunctionIsNotSpread() {
        Engine e = engine(Prefs.memory());
        hold(e, "POST");
        for (String p : List.of("/wizard/step/1", "/func/1045", "/7/save")) {
            assertEquals(p, e.sameApi().spread(SHOP.host(), p));
            e.gate().calls(List.<String[]>of(new String[] {"POST", SHOP.host(), p}), ProxyEffect.ALLOW_EXPLICIT);
            assertEquals(ProxyEffect.ALLOW_EXPLICIT, at(e, "POST", p), p);
            assertEquals(ProxyEffect.INTERCEPT_WAIT, at(e, "POST", p.replaceAll("[0-9]+", "2")), p);
            crawl(e, SHOP, "POST", p);
            assertEquals(ProxyEffect.ALLOW_EXPLICIT, at(e, "POST", p), p + " on the tree");
            assertEquals(ProxyEffect.INTERCEPT_WAIT, at(e, "POST", p.replaceAll("[0-9]+", "2")), p + " on the tree");
        }
        assertEquals("/a/{id}/b/{id}/step/3", e.sameApi().spread(SHOP.host(), "/a/12345/b/550e8400-e29b-41d4-a716-446655440000/step/3?q=9"));
        assertEquals("/a/{id}", e.sameApi().spread("never.seen.test", "/a/12345"));
        assertEquals("/a/bc", e.sameApi().spread(null, "/a/bc"));
        e.close();
    }

    /** One API of several that share a rule can go another way, and leaving the rule is said for all of them. */
    @Test
    void oneOfSeveralUnderOneRule() {
        Engine e = engine(Prefs.memory());
        hold(e, "DELETE");
        e.gate().calls(List.<String[]>of(new String[] {"DELETE", SHOP.host(), "/lists/a1/items/5"}), ProxyEffect.ALLOW_EXPLICIT);
        ApiGroup g = crawl(e, SHOP, "DELETE", "/lists/a1/items/5");
        e.gate().api(g, ProxyEffect.BLOCK_DROP);
        assertEquals(ProxyEffect.BLOCK_DROP, at(e, "DELETE", "/lists/a1/items/5"), "what was said last counts");
        assertEquals(ProxyEffect.BLOCK_DROP, e.gate().of(g).proxyEffect());
        e.gate().calls(List.<String[]>of(new String[] {"DELETE", SHOP.host(), "/lists/a1/items/9"}), ProxyEffect.HOLD_SPOOF);
        assertEquals(ProxyEffect.HOLD_SPOOF, at(e, "DELETE", "/lists/a1/items/5"));
        assertEquals(1, e.actionPolicyLedger().all().stream().filter(p -> p.pathPattern().equals("/lists/a1/items/{id}")).count());
        e.gate().api(g, null);
        assertEquals(ProxyEffect.INTERCEPT_WAIT, at(e, "DELETE", "/lists/a1/items/5"));
        assertEquals(1, e.actionPolicyLedger().size(), "only the general gate is left");
        e.close();
    }

    // ------------------------------------------------------------------ on and off
    /** "Chặn" off in the top bar was the end of every rule. Now they rest, also over a new start, and come back as they were. */
    @Test
    void offAndOnLosesNothing() {
        Prefs prefs = Prefs.memory();
        Engine e = engine(prefs);
        ApiGroup g = crawl(e, SHOP, "DELETE", "/orders/5");
        ApiGroup free = crawl(e, SHOP, "POST", "/search");
        hold(e, "POST", "DELETE");
        e.gate().api(g, ProxyEffect.BLOCK_DROP);
        e.gate().api(free, ProxyEffect.ALLOW_EXPLICIT);
        e.gate().branch("Users", ProxyEffect.HOLD_SPOOF);
        e.actionPolicyLedger().setEnabled(e.actionPolicyLedger().all().stream().filter(p -> p.proxyEffect() == ProxyEffect.HOLD_SPOOF).findFirst().orElseThrow().id(), false);
        String was = e.actionPolicyLedger().toJson();
        assertTrue(e.gate().on());

        e.gate().turn(false);
        assertFalse(e.gate().on());
        assertEquals("Chặn: Tắt", e.proxyGateHeaderLabel());
        for (String m : List.of("POST", "DELETE", "GET")) {
            assertFalse(at(e, m, "/orders/5").isBlock(), m);
        }
        assertEquals(4, e.actionPolicyLedger().size());
        e.gate().turn(false);        // twice is the same as once
        e.close();

        e = engine(prefs);
        assertFalse(e.gate().on());
        e.gate().turn(true);
        assertEquals(ProxyEffect.BLOCK_DROP, at(e, "DELETE", "/orders/9"));
        assertEquals(ProxyEffect.INTERCEPT_WAIT, at(e, "DELETE", "/orders"));
        assertEquals(ProxyEffect.ALLOW_EXPLICIT, at(e, "POST", "/search"));
        e.setDestination("Users");
        assertEquals(ProxyEffect.INTERCEPT_WAIT, at(e, "POST", "/x"), "a rule switched off by hand stays off");
        assertEquals(plain(was), plain(e.actionPolicyLedger().toJson()));
        e.close();
    }

    private static String plain(String json) {
        return json.replaceAll("(?m)^ *\"(updated_at|last_hit_at|last_hit_summary|hit_count|created_at)\".*\n", "").replaceAll(",(\\s*[}\\]])", "$1");
    }

    /** Whoever switches a resting rule on or off by hand has said what it is to do from then on. */
    @Test
    void aRuleSwitchedByHandWhileAllRestIsNotTurnedOnAgain() {
        Engine e = engine(Prefs.memory());
        ApiGroup g = crawl(e, SHOP, "DELETE", "/orders/5");
        hold(e, "POST");
        e.gate().api(g, ProxyEffect.BLOCK_DROP);
        String id = e.gate().of(g).id();
        e.gate().turn(false);
        e.actionPolicyLedger().setEnabled(id, true);
        assertEquals(ProxyEffect.BLOCK_DROP, at(e, "DELETE", "/orders/5"));
        e.actionPolicyLedger().setEnabled(id, false);
        e.gate().turn(true);
        assertFalse(e.gate().of(g).enabled());
        assertEquals(ProxyEffect.INTERCEPT_WAIT, at(e, "POST", "/x"));
        e.close();
    }

    @Test
    void onWithNoRuleIsTheGeneralGate() {
        Engine e = engine(Prefs.memory());
        assertFalse(e.gate().on());
        e.gate().turn(true);
        assertTrue(e.gate().on());
        assertTrue(e.proxyGate().on());
        assertEquals(ProxyEffect.INTERCEPT_WAIT, at(e, "POST", "/x"));
        assertEquals(ProxyEffect.PASS_NONE, at(e, "GET", "/x"));
        e.close();
    }

    // ------------------------------------------------------------------ one API
    @Test
    void oneApiIsOneMethodOfOneHost() {
        Engine e = engine(Prefs.memory());
        hold(e, "GET", "POST", "PUT", "DELETE");
        ApiGroup del = order(e, SHOP, "DELETE"), put = order(e, SHOP, "PUT"), other = order(e, OTHER, "DELETE");
        e.gate().api(put, ProxyEffect.BLOCK_DROP);
        e.gate().api(del, ProxyEffect.ALLOW_EXPLICIT);
        assertEquals(ProxyEffect.ALLOW_EXPLICIT, at(e, "DELETE", "/orders/77"), "every number of it");
        assertEquals(ProxyEffect.BLOCK_DROP, at(e, "PUT", "/orders/77"), "the other method keeps its rule");
        assertEquals(ProxyEffect.INTERCEPT_WAIT, at(e, OTHER, "DELETE", "/orders/77"));
        assertEquals(ProxyEffect.INTERCEPT_WAIT, at(e, "DELETE", "/orders/all"));
        assertNull(e.gate().of(other));

        // one more word replaces the one before, and none leaves no trace
        e.gate().api(del, ProxyEffect.HOLD_SPOOF);
        assertEquals(3, e.actionPolicyLedger().size());
        assertEquals(ProxyEffect.HOLD_SPOOF, e.gate().of(del).proxyEffect());
        e.gate().api(del, null);
        e.gate().api(del, null);
        assertNull(e.gate().of(del));
        assertEquals(ProxyEffect.INTERCEPT_WAIT, at(e, "DELETE", "/orders/77"));
        assertEquals(ProxyEffect.BLOCK_DROP, e.gate().of(put).proxyEffect());
        e.gate().api(null, ProxyEffect.BLOCK_DROP);
        assertEquals(2, e.actionPolicyLedger().size());
        e.close();
    }

    /** Number 1 of another workspace is another API: it had the rule of the first one. */
    @Test
    void aRuleOfAnApiIsNotForTheSameNumberInAnotherWorkspace() {
        Prefs prefs = Prefs.memory();
        MemoryStorage first = new MemoryStorage(), second = new MemoryStorage();
        Engine e = engine(prefs, first);
        ApiGroup g = crawl(e, SHOP, "DELETE", "/orders/5");
        e.gate().api(g, ProxyEffect.BLOCK_DROP);
        e.flush();
        e.open(second);
        ApiGroup h = crawl(e, OTHER, "DELETE", "/carts/5");
        assertEquals(g.gid(), h.gid());
        assertNull(e.gate().of(h));
        assertEquals(ProxyEffect.PASS_NONE, at(e, OTHER, "DELETE", "/carts/5"));
        e.gate().api(h, ProxyEffect.INTERCEPT_WAIT);
        assertEquals(2, e.actionPolicyLedger().size());
        e.open(first);
        ApiGroup again = e.groups().get(0);
        assertEquals(ProxyEffect.BLOCK_DROP, e.gate().of(again).proxyEffect());
        assertEquals(ProxyEffect.BLOCK_DROP, at(e, "DELETE", "/orders/6"));
        e.close();
    }

    /** API before path before branch before the rest, however they were made. */
    @Test
    void whatIsSaidMoreCloselyGoesFirst() {
        Engine e = engine(Prefs.memory());
        hold(e, "POST", "DELETE");
        e.setDestination("Orders > Edit");
        ApiGroup g = order(e, SHOP, "DELETE");
        e.gate().api(g, ProxyEffect.ALLOW_EXPLICIT);
        e.gate().branch("Orders", ProxyEffect.HOLD_SPOOF);
        assertEquals(ProxyEffect.ALLOW_EXPLICIT, at(e, "DELETE", "/orders/6"));
        assertEquals(ProxyEffect.HOLD_SPOOF, at(e, "DELETE", "/carts/6"));
        e.gate().branch("Orders > Edit", ProxyEffect.BLOCK_DROP);
        assertEquals(ProxyEffect.BLOCK_DROP, at(e, "DELETE", "/carts/6"), "the branch inside goes before the one around it");
        assertEquals(ProxyEffect.PASS_NONE, at(e, "GET", "/carts/6"));
        e.gate().branch("orders", null);
        assertNull(e.gate().branch("Orders"));
        assertEquals(ProxyEffect.BLOCK_DROP, e.gate().branch("ORDERS > edit"));
        e.setDestination("Orders");
        assertEquals(ProxyEffect.INTERCEPT_WAIT, at(e, "DELETE", "/carts/6"));
        List<ActionPolicy> all = e.actionPolicyLedger().all();
        assertEquals(ProxyGate.ID, all.get(all.size() - 1).id());
        e.close();
    }

    /** "Chờ duyệt" for a branch waits there and nowhere else; it used to wait for every request that changes data. */
    @Test
    void aBranchAloneIsABranchAlone() {
        Engine e = engine(Prefs.memory());
        e.gate().branch("Orders", ProxyEffect.INTERCEPT_WAIT);
        e.setDestination("Users");
        assertEquals(ProxyEffect.PASS_NONE, at(e, "POST", "/x"));
        e.setDestination("Orders 2");
        assertEquals(ProxyEffect.PASS_NONE, at(e, "POST", "/x"));
        e.setDestination("Orders > Edit");
        assertEquals(ProxyEffect.INTERCEPT_WAIT, at(e, "POST", "/x"));
        e.close();
    }

    @Test
    void aBranchThatIsRenamedTakesItsRuleAlong() {
        Engine e = engine(Prefs.memory());
        e.setDestination("Orders > Edit");
        crawl(e, SHOP, "GET", "/orders");
        e.gate().branch("Orders > Edit", ProxyEffect.BLOCK_DROP);
        e.edits().rename("Orders > Edit", "Orders > Sửa đơn");
        assertEquals(ProxyEffect.BLOCK_DROP, e.gate().branch(e.activeBranch().name()), e.activeBranch().name());
        assertEquals(ProxyEffect.BLOCK_DROP, at(e, "POST", "/x"));
        e.close();
    }

    // ------------------------------------------------------------------ the whole list
    @Test
    void aChangeCanBeTakenBack() {
        Prefs prefs = Prefs.memory();
        Engine e = engine(prefs);
        hold(e, "POST");
        ApiGroup g = crawl(e, SHOP, "POST", "/a");
        e.gate().api(g, ProxyEffect.BLOCK_DROP);
        GateRules.Change was = e.gate().change(ActionPolicyLedger::resetAllToNone, "bỏ hết");
        assertEquals(0, e.actionPolicyLedger().size());
        assertEquals(ProxyEffect.PASS_NONE, at(e, "POST", "/a"));
        assertTrue(was.back());
        assertEquals(ProxyEffect.BLOCK_DROP, at(e, "POST", "/a"));
        assertEquals(ProxyEffect.INTERCEPT_WAIT, at(e, "POST", "/b"));
        e.close();
        e = engine(prefs);
        assertEquals(ProxyEffect.BLOCK_DROP, at(e, "POST", "/a"), "kept");
        e.close();
    }

    /** What is thrown away for good is one step from being back. */
    @Test
    void removedRulesAreInTheBin() {
        Engine e = engine(Prefs.memory());
        ApiGroup g = crawl(e, SHOP, "POST", "/a");
        e.gate().api(g, ProxyEffect.BLOCK_DROP);
        e.gate().api(g, null);
        assertEquals(1, e.actionPolicyLedger().trashSize());
        assertNotNull(e.actionPolicyLedger().restoreFromTrash(e.actionPolicyLedger().trash().get(0).policy().id()));
        assertEquals(ProxyEffect.BLOCK_DROP, e.gate().of(g).proxyEffect());
        e.close();
    }

    /** The Proxy asks while rules change: always one whole list, never an exception. */
    @Test
    void rulesChangeWhileRequestsCome() throws Exception {
        Engine e = engine(Prefs.memory());
        hold(e, "POST");
        ApiGroup g = crawl(e, SHOP, "POST", "/a");
        AtomicReference<Throwable> wrong = new AtomicReference<>();
        CountDownLatch end = new CountDownLatch(3);
        for (int t = 0; t < 3; t++) {
            Thread.ofPlatform().name("JCrawl-test-gate").start(() -> {
                try {
                    for (int i = 0; i < 4000; i++) {
                        ProxyEffect x = at(e, "POST", "/a");
                        if (!x.isBlock()) {
                            throw new AssertionError("lọt: " + x);
                        }
                    }
                } catch (Throwable x) {
                    wrong.set(x);
                } finally {
                    end.countDown();
                }
            });
        }
        for (int i = 0; end.getCount() > 0; i++) {
            e.gate().api(g, i % 2 == 0 ? ProxyEffect.BLOCK_DROP : ProxyEffect.HOLD_SPOOF);
        }
        end.await();
        assertNull(wrong.get(), String.valueOf(wrong.get()));
        e.close();
    }

    // ------------------------------------------------------------------ what older versions left
    private static final String OLD = OldList.json(
            OldList.rule("cho-qua", "Cho qua", true, "ALLOW", "", true, "", "TEMPLATE", "*", List.of("PUT"), 200, ""),
            OldList.rule("r1", "Giữ xóa", true, "BLOCK_DROP", "", true, "shop", "WILDCARD", "/api/*", List.of("DELETE"), 200, ""));

    private static Prefs older(String policies) {
        Prefs p = Prefs.memory();
        Config c = new Config();
        c.holdActionAtProxy = true;
        c.apiRegexEnabled = false;
        c.inScopeOnly = false;
        p.set(Engine.PREF_CONFIG, Json.write(c.toMap()));
        p.set(Engine.PREF_ACTION_POLICIES, policies);
        p.set(Engine.PREF_INTERCEPT_RULES, OLD);
        return p;
    }

    private static void asBefore(Engine e, String when) {
        assertEquals(ProxyEffect.BLOCK_DROP, at(e, new Service("myshop.test", 443, true), "DELETE", "/api//x;v=1/2"), when);
        assertEquals(ProxyEffect.HOLD_SPOOF, at(e, OTHER, "DELETE", "/api/x"), when);
        assertEquals(ProxyEffect.ALLOW_EXPLICIT, at(e, "PUT", "/api/words/of-any-kind"), when);
        assertEquals(ProxyEffect.PASS_NONE, at(e, "GET", "/api/x"), when);
        assertTrue(e.gate().holdsActions(), when);
        assertFalse(e.config().holdActionAtProxy, when);
    }

    /** Read once: the lists are one afterwards, and a third start finds nothing more to do. */
    @Test
    void theOldListIsReadOnce() {
        Prefs p = older("[]");
        Engine e = engine(p);
        asBefore(e, "lần đầu");
        String list = e.actionPolicyLedger().exportJson(null);
        e.close();
        assertEquals("", p.get(Engine.PREF_INTERCEPT_RULES));
        assertFalse(p.get(Engine.PREF_CONFIG).contains("\"hold_action_at_proxy\":true"));
        e = engine(p);
        asBefore(e, "lần hai");
        assertEquals(plain(list), plain(e.actionPolicyLedger().exportJson(null)));
        e.gate().holdActions(false);
        e.close();
        e = engine(p);
        assertFalse(e.gate().holdsActions(), "off is off");
        assertEquals(ProxyEffect.PASS_NONE, at(e, OTHER, "DELETE", "/api/x"));
        e.close();
    }

    /** Burp ends between any two things written: the next start still holds everything that was held, once. */
    @Test
    void stoppedInBetweenNothingIsLost() {
        for (int stop = 0; stop <= 3; stop++) {
            Prefs real = older("[]");
            int[] left = {stop};
            boolean[] cut = {false};
            Prefs dies = new Prefs() {
                @Override
                public String get(String key) {
                    return real.get(key);
                }

                @Override
                public void set(String key, String value) {
                    if (left[0]-- > 0) {
                        real.set(key, value);
                    } else {
                        cut[0] = true;
                    }
                }
            };
            new Engine(V1622SameGateTest.BURP, dies, null);       // never closed: Burp is gone
            assertEquals(stop < 3, cut[0]);
            Engine e = engine(real);
            asBefore(e, "dừng sau " + stop + " lần ghi");
            List<String> ids = e.actionPolicyLedger().all().stream().map(ActionPolicy::id).toList();
            assertEquals(List.of("cu-cho-qua", "cu-r1", OldRules.HOLD_ID), ids);
            e.close();
        }
    }

    /** A list that was never opened by V_3.4 or later has its rules twice at the most where the two ways of reading differ. */
    @Test
    void fromBeforeTheNewListBothWaysOfReadingCount() {
        Engine e = engine(older(""));
        asBefore(e, "chưa có danh sách mới");
        assertEquals(List.of("cho-qua", "r1", "cu-cho-qua", "cu-r1", OldRules.HOLD_ID), e.actionPolicyLedger().all().stream().map(ActionPolicy::id).toList());
        e.close();
    }

    /** A made-up answer of an old rule stays what the browser got, status and all. */
    @Test
    void theAnswerForTheBrowserStaysTheSame() {
        Prefs p = Prefs.memory();
        p.set(Engine.PREF_ACTION_POLICIES, "[]");
        p.set(Engine.PREF_INTERCEPT_RULES, OldList.json(OldList.rule("r", "Có \"ngoặc\"", true, "BLOCK_SPOOF", "", true, "", "WILDCARD", "", List.of(), 201, "{\"đã\":\"giữ\"}")));
        Engine e = engine(p);
        Engine.ProxyInterceptOutcome o = e.evaluateProxyIntercept(SHOP, "POST /a HTTP/1.1\r\n\r\n".getBytes(StandardCharsets.UTF_8), null);
        assertTrue(o.spoofResponse().startsWith("HTTP/1.1 201 Created\r\n"), o.spoofResponse());
        assertTrue(o.spoofResponse().endsWith("\r\n\r\n{\"đã\":\"giữ\"}"), o.spoofResponse());
        assertTrue(o.spoofResponse().contains("Content-Length: " + "{\"đã\":\"giữ\"}".getBytes(StandardCharsets.UTF_8).length + "\r\n"), o.spoofResponse());
        assertTrue(e.gate().explain("POST", "shop.test", "/a", null).endsWith("vì khớp luật \"Có \"ngoặc\"\""));
        e.close();
    }

    @Test
    void whatCannotBeReadIsAnEmptyList() {
        for (String broken : List.of("{", "null", "[]", "{\"rules\":5}", "{\"rules\":[7,null,\"x\"]}")) {
            Prefs p = Prefs.memory();
            p.set(Engine.PREF_ACTION_POLICIES, "{broken");
            p.set(Engine.PREF_INTERCEPT_RULES, broken);
            Engine e = engine(p);
            assertEquals(0, e.actionPolicyLedger().size(), broken);
            assertEquals(ProxyEffect.PASS_NONE, at(e, "POST", "/a"));
            e.close();
        }
    }

    /** An old rule moved above the general gate goes before it from then on. */
    @Test
    void anOldRuleCanBeMovedUp() {
        Engine e = engine(older("[]"));
        hold(e, "DELETE", "PUT");
        assertEquals(ProxyEffect.INTERCEPT_WAIT, at(e, "DELETE", "/api/x"), "the gate was asked first, and still is");
        e.actionPolicyLedger().moveToTop("cu-r1");
        assertEquals(ProxyEffect.BLOCK_DROP, at(e, "DELETE", "/api/x"));
        assertEquals("cu-r1", e.actionPolicyLedger().all().get(0).id());
        assertNotEquals(ProxyEffect.BLOCK_DROP, at(e, "PUT", "/api/x"));
        e.close();
    }

    /** "Giữ lại mọi API thao tác" as another computer with an older version sends it: the rule, and only one. */
    @Test
    void anOlderSettingBecomesTheRuleItMeans() {
        Engine e = engine(Prefs.memory());
        for (int i = 0; i < 2; i++) {
            Config c = e.config().copy();
            c.holdActionAtProxy = true;
            e.applyConfig(c);
            assertEquals(1, e.actionPolicyLedger().size());
            assertTrue(e.gate().holdsActions());
            assertFalse(e.config().holdActionAtProxy);
        }
        assertEquals(ProxyEffect.HOLD_SPOOF, at(e, "PATCH", "/api/a"));
        assertEquals(ProxyEffect.PASS_NONE, at(e, "PATCH", "/a.css"), "only what goes on the tree");
        e.close();
    }

    // ------------------------------------------------------------------ taking back
    /** What the rules are, without what they took and when. */
    private static String said(Engine e) {
        StringBuilder b = new StringBuilder(e.gate().on() ? "bật" : "tắt");
        for (ActionPolicy p : e.actionPolicyLedger().all()) {
            b.append("\n").append(p.id()).append(' ').append(p.enabled()).append(p.paused() ? " nghỉ " : " ").append(p.scopeType()).append(' ').append(p.hostPattern())
                    .append(p.pathPattern()).append(' ').append(p.methods()).append(' ').append(p.proxyEffect());
        }
        return b.toString();
    }

    /** Hard: any mix of what the page Chặn can do; back step by step, each time to exactly what was there. */
    @ParameterizedTest
    @ValueSource(ints = {0, 1, 2, 3, 4, 5, 6, 7})
    void anyMixOfChangesIsTakenBackStepByStep(int part) {
        for (int seed = part * 1000; seed < part * 1000 + Integer.getInteger("seeds", 60); seed++) {
            Random r = new Random(seed);
            Engine e = engine(Prefs.memory());
            Deque<GateRules.Change> steps = new ArrayDeque<>();
            Deque<String> was = new ArrayDeque<>();
            List<String> did = new ArrayList<>();
            for (int i = 0; i < 25; i++) {
                String before = said(e);
                GateRules.Change c = anyChange(e, r, did);
                assertEquals(before.equals(said(e)), c.none(), () -> did + "\n" + before);
                if (!c.none()) {
                    steps.push(c);
                    was.push(before);
                }
                if (r.nextInt(6) == 0 && !steps.isEmpty()) {
                    did.add("hoàn tác");
                    assertTrue(steps.pop().back(), did::toString);
                    assertEquals(was.pop(), said(e), did::toString);
                }
            }
            while (!steps.isEmpty()) {
                assertTrue(steps.pop().back(), did::toString);
                assertEquals(was.pop(), said(e), () -> did + ", còn " + steps.size());
            }
            assertEquals(0, e.actionPolicyLedger().size());
            e.close();
        }
    }

    private static GateRules.Change anyChange(Engine e, Random r, List<String> did) {
        ProxyGate.Settings s = e.proxyGate();
        boolean v = r.nextBoolean();
        String id = "x" + r.nextInt(4);
        switch (r.nextInt(7)) {
            case 0:
                did.add("cổng " + v);
                return e.gate().turn(v);
            case 1:
                did.add("chung " + v);
                return e.gate().mainOn(v);
            case 2:
                String host = v ? "h" + r.nextInt(3) : "";
                did.add("host " + host);
                return e.setProxyGate(new ProxyGate.Settings(s.on(), v ? ProxyGate.Scope.HOST : ProxyGate.Scope.ALL_HOSTS, host, "", "", s.methods(), s.effect()));
            case 3:
                ProxyGate.Effect f = ProxyGate.Effect.values()[r.nextInt(3)];
                did.add("cách " + f);
                return e.setProxyGate(new ProxyGate.Settings(s.on(), s.scope(), s.host(), s.path(), s.branch(), s.methods(), f));
            case 4:
                did.add("bật tắt " + id);
                return e.gate().change(l -> {
                    if (l.findById(id) != null) {
                        l.setEnabled(id, v);
                    }
                }, "x");
            case 5:
                did.add("xóa " + id);
                return e.gate().change(l -> l.delete(id, ""), "x");
            default:
                ProxyEffect x = ProxyEffect.values()[r.nextInt(ProxyEffect.values().length)];
                did.add("luật " + id + " " + x);
                return e.gate().change(l -> l.place(new ActionPolicy(id, id, "", true, 0, ActionPolicy.ScopeType.PATH_PATTERN, List.of(), true, "h", ActionPolicy.PathMatchType.PREFIX,
                        "/" + id, null, List.of("POST"), ActionPolicy.Stage.PROXY_GATE, x, ActionEngine.ActionMode.NONE, 200, null, null, "", 0, 0, "", 0, "", 0)), "x");
        }
    }
}
