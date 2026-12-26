package themythofcrawl;

import static org.junit.jupiter.api.Assertions.*;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import themythofcrawl.app.Engine;
import themythofcrawl.app.MemoryStorage;
import themythofcrawl.app.Prefs;
import themythofcrawl.app.Quiet;
import themythofcrawl.app.Resends;
import themythofcrawl.core.ActionEngine;
import themythofcrawl.core.ActionEngine.ActionMode;
import themythofcrawl.core.AccessMatrix;
import themythofcrawl.core.Config;
import themythofcrawl.core.Json;
import themythofcrawl.core.Resend;
import themythofcrawl.model.ActionPolicy;
import themythofcrawl.model.ApiGroup;
import themythofcrawl.model.HeaderRule;
import themythofcrawl.model.ResultState;
import themythofcrawl.model.Role;
import themythofcrawl.model.RoleResult;

/** V_16.22: "Cách gửi lại", its makers and its IDs, against a small shop; also after closing Burp, and on another workspace. */
class V1622ResendsTest {
    private final V1621SendWithIdTest.Shop shop = new V1621SendWithIdTest.Shop();
    private final Prefs prefs = Prefs.memory();
    private final MemoryStorage st = new MemoryStorage();
    private Engine e;

    @BeforeEach
    void open() {
        e = engine(prefs);
        e.open(st);
        shop.put("/orders", "78", "79", "80");
        shop.put("/users", "5", "6");
    }

    @AfterEach
    void close() {
        e.close();
    }

    private Engine engine(Prefs p) {
        Engine x = new Engine(shop, p, null);
        Config c = x.config().copy();
        c.captureEnabled = true;
        c.apiRegex = "";
        c.autoSend = false;
        c.confirmNewApis = false;
        c.inScopeOnly = false;
        c.sendProfile = Config.SendProfile.CUSTOM;
        c.sendDelayMs = 0;
        c.sendJitterPct = 0;
        c.hostConcurrency = 1;
        c.maxRetries = 0;
        x.applyConfig(c);
        x.roles().setAll(List.of(new Role("A", true, List.of(HeaderRule.of("X-Role", "a", "REPLACE"))), new Role("B", true, List.of(HeaderRule.of("X-Role", "b", "REPLACE")))));
        x.saveRoles();
        return x;
    }

    /** Burp is closed and opened again. */
    private void again() {
        Quiet.flush(e);
        e.close();
        e = new Engine(shop, prefs, null);
        e.open(st);
    }

    private void all(ActionMode m) {
        Config c = e.config().copy();
        c.actionMode = m;
        e.applyConfig(c);
    }

    private ApiGroup cap(String method, String path, String body, int status, String answer) {
        ApiGroup g = call(method, path, body, status, answer);
        assertNotNull(g, () -> method + " " + path + ": " + e.lastSkipReason());
        return g;
    }

    private ApiGroup call(String method, String path, String body, int status, String answer) {
        byte[] req = (method + " " + path + " HTTP/1.1\r\nHost: shop.test\r\n" + (body.isEmpty() ? "" : "Content-Type: application/json\r\nContent-Length: " + body.length() + "\r\n") + "\r\n" + body)
                .getBytes(StandardCharsets.UTF_8);
        return e.process(new Engine.Message(V1621SendWithIdTest.SVC, req, V1621SendWithIdTest.resp(status, answer), "https://shop.test" + path), "Proxy", true, e.activeBranch().id());
    }

    private void idle() throws InterruptedException {
        Thread.sleep(120);
        for (int i = 0; i < 400 && (e.queue().queued() + e.queue().inFlight() > 0 || e.activeSends() > 0); i++) {
            Thread.sleep(25);
        }
    }

    private ApiGroup api(String method, String path) {
        return e.groups().stream().filter(g -> g.method().equals(method) && g.path().equals(path)).findFirst().orElseThrow();
    }

    private List<String> sent() {
        List<String> l = new ArrayList<>(shop.got);
        shop.got.clear();
        return l;
    }

    private String said() {
        List<String> l = new ArrayList<>();
        e.groups().forEach(g -> e.logbook().of(g.gid()).forEach(x -> l.add(x.text())));
        e.logbook().system().forEach(x -> l.add(x.text()));
        return String.join("\n", l);
    }

    // ------------------------------------------------------------------ kept
    @Test
    void whatWasChosenIsThereAfterBurpWasClosed() {
        ApiGroup make = cap("POST", "/checkout", "{\"sku\":\"A\"}", 201, "{\"id\":7,\"ma\":\"78\"}");
        cap("GET", "/orders", "", 200, "[{\"id\":79},{\"id\":80}]");
        ApiGroup del = cap("DELETE", "/orders/78", "", 200, "{}"), other = cap("PUT", "/orders/79", "{\"n\":1}", 200, "{}");
        e.resends().set(List.of(del), ActionMode.PRODUCER_RECREATE);
        e.resends().choose(del, make);
        e.resends().toldAt(make, " $.ma ");
        assertTrue(e.actionEngine().isConsumed("78"));
        again();
        del = api("DELETE", "/orders/78");
        assertEquals(ActionMode.PRODUCER_RECREATE, e.effectiveActionMode(del));
        assertEquals(ActionMode.NONE, e.effectiveActionMode(api("PUT", "/orders/79")));
        assertEquals("/checkout", e.resends().maker(del).path());
        assertEquals("$.ma", e.resends().maker(del).newIdAt());
        assertEquals(List.of("80", "79"), e.actionEngine().live(e.actsOn(del)), "the pool too, the newest first");
        assertTrue(e.actionEngine().isConsumed("78"));
        e.resends().set(List.of(del), null);
        e.resends().choose(del, null);
        e.resends().toldAt(api("POST", "/checkout"), null);
        again();
        del = api("DELETE", "/orders/78");
        assertNull(del.actionModeOverride());
        assertEquals("", del.maker());
        assertEquals("", api("POST", "/checkout").newIdAt());
    }

    @Test
    void anIdThatOnlyChangedInThePoolIsSavedToo() {
        cap("GET", "/orders", "", 200, "[{\"id\":79},{\"id\":80}]");
        Quiet.flush(e);
        e.actionEngine().markConsumed("80");
        again();
        assertTrue(e.actionEngine().isConsumed("80"));
    }

    /** Before: the IDs and the makers of one workspace were used in the next one, with numbers of APIs that are others there. */
    @Test
    void anotherWorkspaceHasItsOwn() throws Exception {
        cap("POST", "/orders", "{\"sku\":\"A\"}", 201, "{\"id\":78}");
        cap("GET", "/users", "", 200, "[{\"id\":5},{\"id\":6}]");
        Quiet.flush(e);
        e.open(new MemoryStorage());
        assertEquals(List.of(), e.actionEngine().pool().entries());
        cap("GET", "/news", "", 200, "[]");                                       // API 1 here is no maker of orders
        ApiGroup del = cap("DELETE", "/orders/79", "", 200, "{}");
        assertNull(e.resends().maker(del));
        e.resends().set(List.of(del), ActionMode.AUTO_SMART);
        e.replay(del, List.of(del.results().get(0)));
        idle();
        assertTrue(shop.got.stream().noneMatch(x -> x.contains("/news") || x.contains("POST")), shop.got.toString());
        e.open(st);
        assertEquals(List.of("6", "5"), e.actionEngine().pool().live("/users", null));
        assertEquals(List.of("78"), e.actionEngine().pool().live("/orders", null));
    }

    // ------------------------------------------------------------------ the kept 200
    /** Before: the answer of the crawl account was copied into the rows of the roles, and the matrix said that they can call it. */
    @Test
    void theKept200IsNoAnswerOfAnotherRole() throws Exception {
        ApiGroup del = cap("DELETE", "/orders/78", "", 200, "{\"gone\":1}");
        all(ActionMode.LOCK_2XX);
        e.replay(del, e.defaultTargets(del, true));
        idle();
        assertEquals(List.of(), sent());
        for (RoleResult r : del.results()) {
            assertEquals(ResultState.NOT_SENT, r.state());
            assertNull(r.status());
            assertNull(r.responseBlob());
        }
        assertEquals(200, del.origResult().status());
        AccessMatrix.build(e, e.groups());
        assertTrue(del.results().stream().noneMatch(r -> String.valueOf(r.auditBadge()).contains("Gọi được")), del.results().toString());
        assertTrue(said().contains("2 vai trò giữ nguyên kết quả đang có"), said());
        // no 200 yet: there is nothing to show instead
        ApiGroup put = cap("PUT", "/orders/79", "{\"n\":1}", 400, "{}");
        e.replay(put, List.of(put.origResult()));
        idle();
        assertEquals(List.of("crawl PUT /orders/79"), sent());
        // one that was asked for by hand goes out all the same
        e.forceRawReplay(del, List.of(del.results().get(0)));
        idle();
        assertEquals(List.of("a DELETE /orders/78"), sent());
        assertEquals(200, del.results().get(0).status());
    }

    @Test
    void aCopyOfAVersionBeforeIsReadAsNotSent() {
        ApiGroup del = cap("DELETE", "/orders/78", "", 200, "{\"gone\":1}");
        RoleResult a = del.results().get(0), b = del.results().get(1);
        for (RoleResult r : List.of(a, b)) {
            r.setStatus(200);
            r.setLength(10);
            r.setState(ResultState.DONE);
        }
        a.setSentNote("Chép bản 200 của tài khoản crawl, không gửi");
        b.setSentNote("ID 78, đường thường");
        e.setApiTag(List.of(del), "NEW", true);
        again();
        del = api("DELETE", "/orders/78");
        assertEquals(ResultState.NOT_SENT, del.results().get(0).state());
        assertNull(del.results().get(0).status());
        assertEquals("", del.results().get(0).sentNote());
        assertEquals(200, del.results().get(1).status(), "really sent");
        assertEquals(200, del.origStatus());
    }

    // ------------------------------------------------------------------ what makes a new one
    /** POST /checkout makes an order. Its answer names two objects. */
    @Test
    void aMakerOfAnotherKind() throws Exception {
        shop.has.put("/checkout", java.util.concurrent.ConcurrentHashMap.newKeySet());
        shop.madeAnswer = "{\"id\":5,\"orderId\":%s}";
        ApiGroup make = cap("POST", "/checkout", "{\"sku\":\"A\"}", 201, "{\"id\":4,\"orderId\":77}");
        ApiGroup del = cap("DELETE", "/orders/78", "", 200, "{}");
        assertNull(e.resends().maker(del), "nothing says that a checkout is an order");
        assertTrue(e.resends().makers(del).contains(make));
        e.resends().choose(del, make);
        assertSame(make, e.resends().maker(del));
        assertEquals("77", e.resends().newId(del, make, make.origResponse().bytes()));
        e.resends().set(List.of(del), ActionMode.PRODUCER_RECREATE);
        shop.put("/orders", "101");
        e.replay(del, List.of(del.results().get(0)));
        idle();
        assertEquals(List.of("crawl POST /checkout", "a DELETE /orders/101"), sent());
        assertEquals(200, del.results().get(0).status());
        // told by hand
        e.resends().toldAt(make, "$.id");
        assertEquals("4", e.resends().newId(del, make, make.origResponse().bytes()));
        e.replay(del, List.of(del.results().get(0)));
        idle();
        assertEquals(List.of("crawl POST /checkout", "a DELETE /orders/5"), sent().subList(0, 2));
        // a place where nothing is: nothing is swapped, and it is said
        e.resends().toldAt(make, "$.nope.id");
        e.resends().set(List.of(del), ActionMode.AUTO_SMART);
        shop.put("/orders", "78");
        assertNull(e.resends().newId(del, make, make.origResponse().bytes()));
        e.sendWithProducer(del, null, List.of(del.results().get(1)));
        idle();
        assertEquals(List.of("crawl POST /checkout", "b DELETE /orders/78"), sent().subList(0, 2));
        assertTrue(said().contains("response không có ID ở $.nope.id"), said());
    }

    /** What the answer of the maker is told to say goes into the pool, not another number of it. */
    @Test
    void thePoolReadsWhereItWasTold() {
        ApiGroup make = cap("POST", "/orders", "{\"sku\":\"A\"}", 201, "{\"id\":1,\"data\":{\"so\":\"D-9\"}}");
        assertEquals(List.of("1"), e.actionEngine().pool().live("/orders", null));
        e.resends().toldAt(make, "$.data.so");
        call("POST", "/orders", "{\"sku\":\"B\"}", 201, "{\"id\":2,\"data\":{\"so\":\"D-10\"}}");
        assertEquals("D-10", e.actionEngine().pool().live("/orders", null).get(0));
        assertFalse(e.actionEngine().pool().live("/orders", null).contains("2"));
    }

    /** Before: only the first call of an API told its IDs; a list that was opened again, or a second DELETE, told nothing. */
    @Test
    void anApiThatIsThereTellsItsIdsToo() {
        cap("GET", "/orders", "", 200, "[{\"id\":78}]");
        assertNull(call("GET", "/orders", "", 200, "[{\"id\":79},{\"id\":78}]"));
        assertEquals(List.of("79", "78"), e.actionEngine().pool().live("/orders", null));
        cap("DELETE", "/orders/78", "", 200, "{}");
        call("DELETE", "/orders/79", "", 200, "{}");
        assertTrue(e.actionEngine().isConsumed("79"));
        assertNull(call("GET", "/orders", "", 500, "[{\"id\":99}]"));
        assertEquals(List.of(), e.actionEngine().pool().live("/orders", null));
        // a page that asks every few seconds does not make the workspace be written again and again
        assertNull(call("GET", "/orders", "", 200, "[{\"id\":80}]"));
        Quiet.flush(e);
        assertFalse(e.actionEngine().pool().dirty());
        assertNull(call("GET", "/orders", "", 200, "[{\"id\":80}]"));
        assertFalse(e.actionEngine().pool().dirty());
        // what JCrawl answered itself is no answer of the site
        byte[] req = "POST /orders HTTP/1.1\r\nHost: shop.test\r\n\r\n{}".getBytes(StandardCharsets.UTF_8);
        e.process(new Engine.Message(V1621SendWithIdTest.SVC, req, "HTTP/1.1 200 OK\r\nX-JCrawl-Held: true\r\n\r\n{\"id\":4040}".getBytes(StandardCharsets.UTF_8), "https://shop.test/orders"), "Proxy", true, e.activeBranch().id());
        e.process(new Engine.Message(V1621SendWithIdTest.SVC, req, "HTTP/1.1 200 OK\r\nX-JCrawl-Held: true\r\n\r\n{\"id\":4041}".getBytes(StandardCharsets.UTF_8), "https://shop.test/orders"), "Proxy", true, e.activeBranch().id());
        assertEquals(List.of("80"), e.actionEngine().pool().live("/orders", null));
    }

    @Test
    void theChosenMakerIsFoundAgainOrGone() {
        ApiGroup make = cap("POST", "/shops/3/orders", "{\"sku\":\"A\"}", 201, "{\"id\":78}"), mine = cap("POST", "/orders", "{\"sku\":\"A\"}", 201, "{\"id\":78}");
        ApiGroup del = cap("DELETE", "/orders/78", "", 200, "{}");
        e.resends().choose(del, make);
        assertEquals("POST shop.test /shops/3/orders", del.maker());
        assertSame(make, e.resends().maker(del));
        assertSame(mine, e.resends().found(del));
        del.setMaker("POST shop.test /shops/9/orders");                           // the other computer captured it with shop 9
        cap("GET", "/shops/9", "", 200, "{\"id\":9}");
        assertSame(make, e.resends().maker(del));
        del.setMaker("POST other.test /shops/3/orders");
        assertSame(mine, e.resends().maker(del), "never one of another host");
        e.resends().choose(del, make);
        e.remove(List.of(make), "");
        assertSame(mine, e.resends().maker(del), "gone: found by itself again");
        e.resends().choose(del, del);
        assertEquals("", del.maker(), "it does not make what it uses up");
        for (String odd : new String[] {"", "x", "POST", "POST shop.test", "  "}) {
            del.setMaker(odd);
            assertNull(e.resends().chosen(del), odd);
        }
    }

    @Test
    void aMakerThatFailsIsSaid() throws Exception {
        ApiGroup make = cap("POST", "/orders-old", "{\"sku\":\"A\"}", 201, "{\"id\":78}"), del = cap("DELETE", "/orders/78", "", 200, "{}");
        e.resends().choose(del, make);
        e.sendWithProducer(del, null, List.of(del.results().get(0)));
        idle();
        assertTrue(said().contains("không được, site trả 404"), said());
        assertEquals("a DELETE /orders/78", sent().get(1), "sent as it is");
    }

    // ------------------------------------------------------------------ only from the pool
    @Test
    void anotherIdNeverMakesOne() throws Exception {
        cap("POST", "/orders", "{\"sku\":\"A\"}", 201, "{\"id\":81}");
        shop.put("/orders", "81");
        cap("GET", "/orders", "", 200, "[{\"id\":79},{\"id\":80}]");
        ApiGroup del = cap("DELETE", "/orders/77", "", 200, "{}");
        e.resends().set(List.of(del), ActionMode.LIVE_ID_POOL);
        e.replay(del, List.copyOf(del.results()));
        idle();
        List<String> got = sent();
        assertEquals(2, got.size(), got.toString());
        assertEquals(2, got.stream().map(x -> x.substring(x.lastIndexOf('/'))).distinct().count(), "one each: " + got);
        assertTrue(got.stream().noneMatch(x -> x.contains("POST")), got.toString());
        e.replay(del, List.copyOf(del.results()));                                // one ID left for two
        idle();
        e.replay(del, List.copyOf(del.results()));                                // none
        idle();
        assertTrue(sent().stream().noneMatch(x -> x.contains("POST")), "nothing is ever made");
        e.resends().set(List.of(del), ActionMode.AUTO_SMART);
        e.replay(del, List.copyOf(del.results()));
        idle();
        assertEquals(2, sent().stream().filter(x -> x.equals("crawl POST /orders")).count(), "Tự động makes one for each");
    }

    /** 404 to a role may mean "not yours": the object is still there. */
    @Test
    void a404ToARoleDoesNotUseAnIdUp() throws Exception {
        cap("GET", "/users", "", 200, "[{\"id\":5},{\"id\":6}]");
        ApiGroup put = cap("PUT", "/users/9", "{\"n\":1}", 200, "{}");             // not in the shop: 404 for everybody
        e.resends().set(List.of(put), ActionMode.LIVE_ID_POOL);
        e.replay(put, List.of(put.results().get(0)));
        idle();
        assertFalse(e.actionEngine().isConsumed("9"));
        sent();
        e.replay(put, List.of(put.origResult()));
        idle();
        assertTrue(e.actionEngine().isConsumed("9"), "the account it belongs to gets 404: it is gone");
    }

    // ------------------------------------------------------------------ the switch of the pool
    @Test
    void noIdIsTakenWhenThatIsOff() {
        Config c = e.config().copy();
        assertTrue(c.harvestIds);
        c.harvestIds = false;
        e.applyConfig(c);
        cap("GET", "/orders", "", 200, "[{\"id\":79}]");
        cap("DELETE", "/orders/78", "", 200, "{}");
        assertEquals(List.of(), e.actionEngine().pool().entries());
        again();
        assertFalse(e.config().harvestIds);
        cap("POST", "/orders", "{}", 201, "{\"id\":81}");
        assertEquals(List.of(), e.actionEngine().pool().entries());
        c = e.config().copy();
        c.harvestIds = true;
        e.applyConfig(c);
        cap("GET", "/users", "", 200, "[{\"id\":5}]");
        assertEquals(List.of("5"), e.actionEngine().pool().live("/users", null));
    }

    // ------------------------------------------------------------------ settings of versions before
    @Test
    void theSecondQuestionOfTheOldDialog() {
        for (String[] x : new String[][] {{"INHERIT_200", "LOCK_2XX"}, {"REAL_SEND_FRESH_ID", "AUTO_SMART"}, {"FORCE_RAW_SEND", "NONE"}}) {
            Map<String, Object> m = new LinkedHashMap<>(new Config().toMap());
            m.remove("harvest_ids");
            m.put("action_mode", "LOCK_2XX");
            m.put("lock_2xx_strategy", x[0]);
            Prefs p = Prefs.memory();
            p.set(Engine.PREF_CONFIG, Json.write(m));
            ActionPolicy rule = new ActionPolicy("r1", "Đơn", "", true, 0, ActionPolicy.ScopeType.BRANCH, List.of("Đơn"), true, "", ActionPolicy.PathMatchType.WILDCARD, "", null, List.of("DELETE"),
                    ActionPolicy.Stage.REPLAY_EXEC, ActionPolicy.ProxyEffect.PASS_NONE, ActionMode.LOCK_2XX, 200, null, null, "", 0, 0, "", 0, "", 0);
            p.set(Engine.PREF_ACTION_POLICIES, ActionPolicy.listToJson(List.of(rule)));
            for (int turn = 0; turn < 2; turn++) {                                 // read, written, read again
                Engine o = new Engine(shop, p, null);
                try {
                    assertEquals(x[1], o.config().actionMode.name(), x[0] + " " + turn);
                    assertEquals(x[1], o.actionPolicyLedger().findById("r1").replayMode().name(), x[0] + " " + turn);
                    assertTrue(o.config().harvestIds);
                    o.applyConfig(o.config().copy());
                    o.saveActionPolicies();
                    assertFalse(p.get(Engine.PREF_CONFIG).contains("lock_2xx"), "asked no more");
                } finally {
                    o.close();
                }
            }
        }
        assertEquals(ActionMode.LOCK_2XX, Resend.meant(ActionMode.LOCK_2XX, null));
        assertEquals(ActionMode.NONE, Resend.meant(ActionMode.NONE, "INHERIT_200"));
        assertEquals(Resend.RAW, Resend.of(ActionMode.HOLD_AT_PROXY));
        assertNull(Resends.mode("HOLD_AT_PROXY"));
        assertNull(Resends.mode("nope"));
    }

    // ------------------------------------------------------------------ choosing, and taking it back
    @Test
    void oneAfterTheOther() {
        e.setDestination("Đơn > Xóa");
        ApiGroup a = cap("DELETE", "/orders/78", "", 200, "{}"), b = cap("PUT", "/orders/79", "{\"n\":1}", 200, "{}");
        e.setDestination("Khách");
        ApiGroup c = cap("PUT", "/users/5", "{\"n\":1}", 200, "{}");
        all(ActionMode.AUTO_SMART);
        Resends.Change branch = e.resends().branch("Đơn", ActionMode.LOCK_2XX);
        assertEquals(List.of(ActionMode.LOCK_2XX, ActionMode.LOCK_2XX, ActionMode.AUTO_SMART), List.of(e.effectiveActionMode(a), e.effectiveActionMode(b), e.effectiveActionMode(c)));
        assertEquals("Đơn", Resends.branchOf(e.resends().rules().get(0)));
        Resends.Change own = e.resends().set(List.of(a, c), ActionMode.NONE);
        assertEquals(List.of(ActionMode.NONE, ActionMode.LOCK_2XX, ActionMode.NONE), List.of(e.effectiveActionMode(a), e.effectiveActionMode(b), e.effectiveActionMode(c)));
        assertEquals(List.of(a, c), e.resends().own());
        assertEquals(ActionMode.LOCK_2XX, e.resends().others(a), "what would count without its own");
        assertTrue(e.resends().set(List.of(a), ActionMode.NONE).none(), "the same again changes nothing");
        assertTrue(e.resends().set(List.of(), ActionMode.NONE).none());
        // taking back in any order; what changed again since stays
        e.resends().set(List.of(c), ActionMode.LIVE_ID_POOL);
        assertFalse(own.back());
        assertNull(a.actionModeOverride());
        assertEquals(ActionMode.LIVE_ID_POOL, c.actionModeOverride());
        assertTrue(branch.back());
        assertEquals(List.of(), e.resends().rules());
        assertEquals(ActionMode.AUTO_SMART, e.effectiveActionMode(b));
        // the way of a branch is asked once: a new one takes the place of the old one
        e.resends().branch("Đơn", ActionMode.NONE);
        e.resends().branch("Đơn", ActionMode.LIVE_ID_POOL);
        assertEquals(1, e.resends().rules().size());
        e.resends().turn(e.resends().rules(), ActionMode.PRODUCER_RECREATE);
        assertEquals(ActionMode.PRODUCER_RECREATE, e.effectiveActionMode(b));
        Resends.Change gone = e.resends().remove(e.resends().own(), e.resends().rules());
        assertEquals(List.of(), e.resends().own());
        assertEquals(List.of(), e.resends().rules());
        assertTrue(gone.back());
        assertEquals(ActionMode.PRODUCER_RECREATE, e.effectiveActionMode(b));
        assertEquals(ActionMode.LIVE_ID_POOL, c.actionModeOverride());
        assertTrue(e.resends().branch("Kho", null).none());
    }

    /** A rule of a version before that does both: what it does at the Proxy stays. */
    @Test
    void aRuleThatStopsAndResends() {
        ApiGroup a = cap("DELETE", "/orders/78", "", 200, "{}");
        ActionPolicy p = new ActionPolicy("r1", "Đơn", "", true, 0, ActionPolicy.ScopeType.API_EXACT, List.of(), true, "shop.test", ActionPolicy.PathMatchType.TEMPLATE, "/orders/{id}", a.gid(), List.of("DELETE"),
                ActionPolicy.Stage.BOTH, ActionPolicy.ProxyEffect.INTERCEPT_WAIT, ActionMode.LIVE_ID_POOL, 200, null, null, "", 0, 0, "", 0, "", 0);
        e.actionPolicyLedger().upsert(p);
        assertEquals(ActionMode.LIVE_ID_POOL, e.effectiveActionMode(a));
        Resends.Change c = e.resends().set(List.of(a), ActionMode.AUTO_SMART);
        assertEquals(ActionPolicy.ProxyEffect.INTERCEPT_WAIT, e.gate().look("DELETE", "shop.test", "/orders/78", "").effect(), "still asks first");
        assertEquals(List.of(), e.resends().rules());
        assertTrue(c.back());
        assertEquals(ActionMode.LIVE_ID_POOL, e.effectiveActionMode(a));
        assertEquals(1, e.resends().rules().size());
        c = e.resends().remove(List.of(), e.resends().rules());
        assertEquals(ActionMode.NONE, e.effectiveActionMode(a));
        assertEquals(ActionPolicy.ProxyEffect.INTERCEPT_WAIT, e.gate().look("DELETE", "shop.test", "/orders/78", "").effect());
        assertTrue(c.back());
        assertEquals(ActionMode.LIVE_ID_POOL, e.effectiveActionMode(a));
    }

    /** Nothing of JCrawl's own is ever in what the site gets. */
    @Test
    void theSiteSeesPlainRequests() throws Exception {
        ApiGroup make = cap("POST", "/orders", "{\"sku\":\"A\"}", 201, "{\"id\":81}"), del = cap("DELETE", "/orders/78", "", 200, "{}");
        e.resends().choose(del, make);
        for (Resend r : Resend.values()) {
            e.resends().set(List.of(del), r.mode);
            e.replay(del, e.defaultTargets(del, true));
            idle();
        }
        assertFalse(shop.raw.isEmpty());
        Pattern odd = Pattern.compile("(?i)jcrawl|new_id_at|maker");
        for (byte[] r : shop.raw) {
            Matcher m = odd.matcher(new String(r, StandardCharsets.UTF_8));
            assertFalse(m.find(), () -> new String(r, StandardCharsets.UTF_8));
        }
        assertTrue(ActionEngine.isActionMethod("DELETE"));
    }
}
