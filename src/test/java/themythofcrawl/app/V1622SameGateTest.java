package themythofcrawl.app;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.TreeMap;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import themythofcrawl.OldList;
import themythofcrawl.core.ActionEngine;
import themythofcrawl.core.Config;
import themythofcrawl.core.Json;
import themythofcrawl.core.LedgerPeek;
import themythofcrawl.core.OldRules;
import themythofcrawl.core.ProxyGate;
import themythofcrawl.model.ActionPolicy;
import themythofcrawl.model.ActionPolicy.ProxyEffect;
import themythofcrawl.model.Service;

/** One list of block rules: whatever a version before saved holds, lets pass and answers just what it did ({@link GateAsItWas}). */
final class V1622SameGateTest {
    private static final List<String> HOSTS = List.of("shop.test", "api.shop.test", "SHOP.test", "pay.other.vn", "myshop.test", "cdn.shop.test");
    private static final List<String> HOST_RULES = List.of("", "", "", "*", "shop.test", "shop", "*.shop.test", "api.*", "other", "Shop.Test", ".test");
    private static final List<String> BRANCHES = List.of("Toppage", "Toppage > Orders", "Toppage > Orders > Edit", "Users", "Toppage > Orders 2", "Đơn hàng > Sửa");
    private static final List<String> METHODS = List.of("GET", "POST", "PUT", "PATCH", "DELETE", "HEAD", "OPTIONS");
    private static final List<String> PATHS = List.of("/", "/api/orders", "/api/orders/", "/api/orders/5", "/api/orders/15/cancel", "/api/orders/export", "/api//orders/5",
            "/api/orders;v=1/5", "/api/orders/5;jsessionid=AB12", "/api/ord%65rs/5", "/api/orders/a%2Fb", "/API/Orders/7", "/api/orders/5?x=1&y=/api/users/9", "/api/orders?id=5",
            "/api/users/an", "/api/users/binh", "/api/users/3fa85f64-5717-4562-b3fc-2c963f66afa6", "/api/users/an/roles", "/health", "/assets/app.css", "/assets/app.js?v=3",
            "/api/orders/5.json", "/img/logo.png", "/api/orders/../users/an", "/api/orders/5/", "/checkout/confirm", "/checkout", "/api/%C4%91%C6%A1n/1", "/api/orders/5#x",
            "/api/orders/(5)", "/api/orders/5+6", "/api/v1/items/12/lines/34", "/deleteUser", "/logout");
    private static final List<String> PATH_RULES = List.of("", "", "*", "/api/*", "/api/orders", "/api/orders/*", "api/orders/*", "/api/orders/{id}", "/api/users/{user}", "/api/orders/5",
            "/api/orders/*/cancel", "*cancel*", "/api//orders", "/api/ord%65rs/{id}", "orders", "^/api/(orders|users)/\\d+", "[a-z", "/api/v1/items/{id}/lines/{line}", "/assets/*", "/API/ORDERS/*",
            "/api/orders/5?x=1", "*.css", "/checkout", "/", "/api/users/an", "/api/orders/{a}/*", ".", "/api/orders/(5)");

    private final Random r;

    V1622SameGateTest() {
        this.r = new Random(1);
    }

    private <T> T one(List<T> of) {
        return of.get(r.nextInt(of.size()));
    }

    private List<String> methods() {
        return switch (r.nextInt(6)) {
            case 0 -> List.of();
            case 1 -> METHODS;
            case 2 -> List.of(one(METHODS));
            case 3 -> List.of(one(METHODS), one(METHODS)).stream().distinct().toList();
            default -> List.of("POST", "PUT", "PATCH", "DELETE");
        };
    }

    private Map<String, Object> oldRule(int i) {
        return OldList.rule(r.nextInt(12) == 0 ? "" : "luat" + i, r.nextInt(6) == 0 ? "" : "Luật " + i, r.nextInt(6) > 0, one(List.of("INTERCEPT_WAIT", "BLOCK_SPOOF", "BLOCK_DROP", "ALLOW", "ALLOW")),
                r.nextInt(3) == 0 ? one(BRANCHES) : "", r.nextInt(4) > 0, one(HOST_RULES), one(List.of("WILDCARD", "WILDCARD", "TEMPLATE", "CONTAINS", "REGEX")), one(PATH_RULES), methods(),
                r.nextInt(4) == 0 ? 201 : 200, r.nextInt(3) == 0 ? "{\"cu\":" + i + "}" : "");
    }

    /** A rule of the list since V_3.4, as V_16.21 saved it. */
    private Map<String, Object> policy(int i) {
        ActionPolicy.ScopeType scope = one(List.of(ActionPolicy.ScopeType.values()));
        boolean path = scope == ActionPolicy.ScopeType.PATH_PATTERN || scope == ActionPolicy.ScopeType.API_EXACT || r.nextInt(5) == 0;
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("id", i == 0 && r.nextInt(2) == 0 ? ProxyGate.ID : r.nextInt(8) == 0 ? "luat" + r.nextInt(5) : "pol" + i);
        m.put("name", "P" + i);
        m.put("enabled", r.nextInt(6) > 0);
        m.put("priority", r.nextInt(6));
        m.put("scope_type", scope.name());
        m.put("target_branches", new ArrayList<Object>(scope == ActionPolicy.ScopeType.BRANCH || r.nextInt(8) == 0 ? List.of(one(BRANCHES)) : List.of()));
        m.put("include_sub_branches", r.nextInt(4) > 0);
        m.put("host_pattern", one(HOST_RULES));
        m.put("path_match_type", one(List.of(ActionPolicy.PathMatchType.values())).name());
        m.put("path_pattern", path ? one(PATH_RULES) : "");
        if (scope == ActionPolicy.ScopeType.API_EXACT) {
            m.put("target_api_gid", 1 + r.nextInt(4));
        }
        m.put("methods", new ArrayList<Object>(methods()));
        m.put("stage", one(List.of(ActionPolicy.Stage.values())).name());
        m.put("proxy_effect", one(List.of(ProxyEffect.values())).name());
        m.put("replay_mode", "NONE");
        m.put("spoof_status", 200 + r.nextInt(2) * 2);
        m.put("spoof_body", r.nextInt(3) == 0 ? "{\"moi\":" + i + "}" : "");
        m.put("created_at", 1000L + r.nextInt(5));
        return m;
    }

    private Config config() {
        Config c = new Config();
        c.captureEnabled = r.nextInt(3) > 0;
        c.autoSend = false;
        c.ignoreStatic = r.nextInt(4) > 0;
        c.apiRegexEnabled = r.nextInt(2) == 0;
        c.inScopeOnly = r.nextInt(5) == 0;
        c.ignoreOptionsHead = r.nextInt(2) == 0;
        if (r.nextInt(3) == 0) {
            c.gateHosts = r.nextInt(2) == 0 ? "*.shop.test" : "";
            c.gateExclude = r.nextInt(2) == 0 ? "cdn.*" : "";
            c.gatePaths = r.nextInt(3) == 0 ? "/api/*" : "";
            c.gateBurpScope = r.nextInt(3) == 0;
        }
        switch (r.nextInt(6)) {
            case 0, 1 -> c.holdActionAtProxy = true;
            case 2 -> c.actionMode = ActionEngine.ActionMode.HOLD_AT_PROXY;
            case 3 -> c.actionMode = ActionEngine.ActionMode.INTERCEPT_WAIT;     // held nothing after a new start
            default -> { }
        }
        return c;
    }

    static final Bridge BURP = new Bridge() {
        @Override
        public boolean inScope(String url) {
            return url.contains("shop");
        }

        @Override
        public Sent send(Service service, byte[] request) {
            throw new AssertionError("không gửi gì");
        }

        @Override
        public void toRepeater(Service service, byte[] request, String tabName) {
        }

        @Override
        public void out(String line) {
        }

        @Override
        public void err(String line) {
        }
    };

    private static Engine started(Prefs prefs) {
        Engine e = new Engine(BURP, prefs, null);
        e.open(new MemoryStorage());
        return e;
    }

    /** What has been crawled says that "an" is a value and "roles" is not. */
    private static void crawled(Engine e) {
        e.addPathPattern("*", "/api/users/{user}");
        for (String p : List.of("/api/users/an", "/api/users/binh", "/api/users/export", "/api/orders/5", "/api/orders/export", "/api/users/an/roles")) {
            for (String host : List.of("shop.test", "api.shop.test")) {
                e.process(new Engine.Message(new Service(host, 443, true), ("GET " + p + " HTTP/1.1\r\nHost: " + host + "\r\n\r\n").getBytes(StandardCharsets.UTF_8),
                        "HTTP/1.1 200 OK\r\nContent-Type: application/json\r\n\r\n{\"a\":1}".getBytes(StandardCharsets.UTF_8), "https://" + host + p), "Proxy", true, e.activeBranch().id());
            }
        }
    }

    private static GateAsItWas.Outcome now(Engine e, Service s, String method, String path) {
        Engine.ProxyInterceptOutcome o = e.evaluateProxyIntercept(s, (method + " " + path + " HTTP/1.1\r\nHost: " + s.host() + "\r\n\r\n").getBytes(StandardCharsets.UTF_8),
                "https://" + s.host() + path);
        if (o == null || !o.shouldBlock()) {
            return GateAsItWas.Outcome.PASS;
        }
        return GateAsItWas.seen(o.effect(), o.spoofResponse());
    }

    /** Thousands of made-up lists of rules, each asked about many requests, in every branch, before and after a second start. */
    @ParameterizedTest
    @ValueSource(ints = {1, 2, 3, 4})
    void whateverWasSavedHoldsWhatItHeld(int seed) {
        Map<ProxyEffect, Integer> met = new TreeMap<>();
        manyLists(seed, met);
        for (int more = 0, n = Integer.getInteger("seeds", 0); more < n; more++) {
            manyLists(1000 * seed + Integer.getInteger("from", 0) + more, met);
        }
        for (ProxyEffect x : List.of(ProxyEffect.PASS_NONE, ProxyEffect.HOLD_SPOOF, ProxyEffect.BLOCK_DROP, ProxyEffect.INTERCEPT_WAIT)) {
            assertTrue(met.getOrDefault(x, 0) > 500, "gặp quá ít: " + met);
        }
    }

    private void manyLists(int seed, Map<ProxyEffect, Integer> met) {
        r.setSeed(seed);
        for (int round = 0; round < 260; round++) {
            Prefs prefs = Prefs.memory();
            Config c = config();
            String policies = "", rules = "";
            if (r.nextInt(4) > 0) {
                List<Object> list = new ArrayList<>();
                for (int i = 0, n = r.nextInt(6); i < n; i++) {
                    list.add(policy(i));
                }
                policies = Json.write(list);
            }
            if (r.nextInt(5) > 0) {
                List<Map<String, Object>> list = new ArrayList<>();
                for (int i = 0, n = r.nextInt(5); i < n; i++) {
                    list.add(oldRule(i));
                }
                rules = OldList.json(list);
            }
            prefs.set(Engine.PREF_CONFIG, Json.write(c.toMap()));
            prefs.set(Engine.PREF_ACTION_POLICIES, policies);
            prefs.set(Engine.PREF_INTERCEPT_RULES, rules);
            boolean hold = c.holdActionAtProxy || c.actionMode == ActionEngine.ActionMode.HOLD_AT_PROXY;
            Engine e = started(prefs);
            GateAsItWas was = new GateAsItWas(e, policies, rules, hold);
            boolean known = r.nextInt(3) == 0;
            if (known) {
                crawled(e);
                assertTrue(!c.captureEnabled || !e.groups().isEmpty());
            }
            String asked = e.actionPolicyLedger().toJson();
            String list = "vòng " + seed + "/" + round + "\n" + policies + "\n" + rules + "\n" + e.actionPolicyLedger().toJson() + "\n" + Json.write(c.toMap()) + "\n";
            ask(e, was, 90, list, met);
            assertEquals(ActionEngine.ActionMode.NONE, e.config().actionMode);
            assertFalse(e.config().holdActionAtProxy);
            e.close();
            Engine next = started(prefs);
            assertEquals(asked, next.actionPolicyLedger().toJson(), "mở lại lần nữa không đổi gì");
            if (known) {
                crawled(next);
            }
            ask(next, was.with(next), 30, list, met);
            next.close();
        }
    }

    private void ask(Engine e, GateAsItWas was, int times, String list, Map<ProxyEffect, Integer> met) {
        for (int i = 0; i < times; i++) {
            e.setDestination(one(BRANCHES));
            Service s = new Service(one(HOSTS), 443, true);
            String method = one(METHODS), path = one(PATHS), url = "https://" + s.host() + path;
            GateAsItWas.Outcome want = was.decide(s, method, path, url, known(e, s.host(), path)), got = now(e, s, method, path);
            assertEquals(want, got, () -> method + " " + url + " ở " + e.activeBranch().name() + ", đúng ra " + want + "\n" + e.gate().explain(method, s.host(), path, null) + "\n" + list);
            met.merge(want.effect(), 1, Integer::sum);
        }
    }

    private static ActionPolicy.Known known(Engine e, String host, String path) {
        return LedgerPeek.known(e.actionPolicyLedger(), host, path);
    }

    /** The settings of another computer with an older version say the same here. */
    @ParameterizedTest
    @ValueSource(ints = {11, 12})
    void whatAnOlderComputerSendsMeansTheSame(int seed) {
        r.setSeed(seed);
        for (int round = 0; round < 200; round++) {
            List<Object> policies = new ArrayList<>();
            for (int i = 0, n = r.nextInt(5); i < n; i++) {
                policies.add(policy(i));
            }
            List<Map<String, Object>> rules = new ArrayList<>();
            for (int i = 0, n = r.nextInt(4); i < n; i++) {
                rules.add(oldRule(i));
            }
            Map<String, Object> data = new LinkedHashMap<>();
            boolean hold = r.nextInt(2) == 0;
            data.put("policies", policies);
            data.put("rules", new ArrayList<Object>(rules));
            data.put("action_mode", hold && r.nextInt(2) == 0 ? "HOLD_AT_PROXY" : "NONE");
            data.put("hold_action_at_proxy", hold);
            String before = Json.write(data);
            Map<String, Object> up = OldRules.upgraded(data);
            assertEquals(before, Json.write(data), "bản gốc không bị sửa");
            assertFalse(up.containsKey("rules") || up.containsKey("hold_action_at_proxy"));
            assertEquals("NONE", up.get("action_mode"));
            assertEquals(Json.write(up), Json.write(OldRules.upgraded(up)), "đã đổi rồi thì thôi");

            Prefs prefs = Prefs.memory();
            prefs.set(Engine.PREF_ACTION_POLICIES, Json.write(up.get("policies")));
            Engine e = started(prefs);
            GateAsItWas was = new GateAsItWas(e, Json.write(policies), OldList.json(rules), hold);
            for (int i = 0; i < 60; i++) {
                e.setDestination(one(BRANCHES));
                Service s = new Service(one(HOSTS), 443, true);
                String method = one(METHODS), path = one(PATHS), url = "https://" + s.host() + path;
                assertEquals(was.decide(s, method, path, url, known(e, s.host(), path)), now(e, s, method, path), () -> before + "\n" + method + " " + url);
            }
            e.close();
        }
    }

    /** "Thử" says what the Proxy does, of every request, and changes nothing. */
    @Test
    void whatIsTriedIsWhatHappens() {
        r.setSeed(21);
        for (int round = 0; round < 200; round++) {
            Prefs prefs = Prefs.memory();
            List<Object> list = new ArrayList<>();
            for (int i = 0; i < 4; i++) {
                list.add(policy(i));
            }
            prefs.set(Engine.PREF_CONFIG, Json.write(config().toMap()));
            prefs.set(Engine.PREF_ACTION_POLICIES, Json.write(list));
            Engine e = started(prefs);
            for (int i = 0; i < 40; i++) {
                e.setDestination(one(BRANCHES));
                Service s = new Service(one(HOSTS), 443, true);
                String method = one(METHODS), path = one(PATHS), rules = e.actionPolicyLedger().toJson();
                GateRules.Look l = e.gate().look(method, s.host(), path, null);
                String says = e.gate().explain(method, s.host(), path, null);
                assertEquals(rules, e.actionPolicyLedger().toJson());
                assertEquals(0, e.actionGateAuditLog().size());
                GateAsItWas.Outcome o = now(e, s, method, path);
                assertEquals(o.effect(), l.stops() ? l.effect() : ProxyEffect.PASS_NONE, method + " " + s.host() + path);
                assertTrue(says.startsWith(switch (o.effect()) {
                    case INTERCEPT_WAIT -> "Sẽ hỏi trước khi gửi, vì khớp ";
                    case HOLD_SPOOF -> "Sẽ giữ lại, trình duyệt nhận 200 giả, vì khớp ";
                    case BLOCK_DROP -> "Sẽ chặn hẳn, vì khớp ";
                    default -> "Sẽ đi thẳng tới site";
                }), says);
                e.actionGateAuditLog().clear();
            }
            e.close();
        }
    }
}
