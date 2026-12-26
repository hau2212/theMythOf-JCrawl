package themythofcrawl;

import static org.junit.jupiter.api.Assertions.*;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import themythofcrawl.app.Bridge;
import themythofcrawl.app.Engine;
import themythofcrawl.app.MemoryStorage;
import themythofcrawl.app.Prefs;
import themythofcrawl.core.ActionEngine;
import themythofcrawl.core.Config;
import themythofcrawl.core.HttpBytes;
import themythofcrawl.core.IdSwap;
import themythofcrawl.model.ApiGroup;
import themythofcrawl.model.HeaderRule;
import themythofcrawl.model.Role;
import themythofcrawl.model.RoleResult;
import themythofcrawl.model.Service;

/** V_16.21: sending with another ID, by hand or by itself, against a small shop that remembers what it has. */
public class V1621SendWithIdTest {
    public static final Service SVC = new Service("shop.test", 443, true);

    /** Collections of objects under any path; "/shops/3/products/41". Everything that arrives is written down. */
    public static final class Shop implements Bridge {
        public final Map<String, Set<String>> has = new ConcurrentHashMap<>();
        public final List<String> got = Collections.synchronizedList(new ArrayList<>());
        public final List<byte[]> raw = Collections.synchronizedList(new ArrayList<>());
        public final AtomicInteger next = new AtomicInteger(100);
        public volatile String madeAnswer = "{\"id\":%s,\"ownerId\":5}";

        public void put(String family, String... ids) {
            has.computeIfAbsent(family, k -> ConcurrentHashMap.newKeySet()).addAll(List.of(ids));
        }

        @Override
        public Sent send(Service s, byte[] req) {
            String t = new String(req, StandardCharsets.ISO_8859_1), m = t.substring(0, t.indexOf(' ')), p = t.substring(m.length() + 1, t.indexOf(" HTTP/"));
            Matcher who = Pattern.compile("X-Role: (\\w+)").matcher(t);
            got.add((who.find() ? who.group(1) : "crawl") + " " + m + " " + p);
            raw.add(req);
            if (p.indexOf('?') > 0) {
                p = p.substring(0, p.indexOf('?'));
            }
            if (m.equals("POST") && has.containsKey(p)) {
                String id = String.valueOf(next.incrementAndGet());
                has.get(p).add(id);
                return new Sent(resp(201, madeAnswer.formatted(id)), 2, null);
            }
            String family = p.substring(0, p.lastIndexOf('/')), id = p.substring(p.lastIndexOf('/') + 1);
            Set<String> there = has.getOrDefault(family, Set.of());
            boolean ok = m.equals("DELETE") ? there.remove(id) : there.contains(id);
            return new Sent(ok ? resp(200, "{\"id\":\"" + id + "\"}") : resp(404, "{}"), 2, null);
        }

        @Override public boolean inScope(String url) { return true; }
        @Override public void toRepeater(Service service, byte[] request, String tabName) { }
        @Override public void out(String line) { }
        @Override public void err(String line) { }
    }

    public static byte[] resp(int st, String body) {
        return ("HTTP/1.1 " + st + " X\r\nContent-Type: application/json\r\n\r\n" + body).getBytes(StandardCharsets.UTF_8);
    }

    private final Shop shop = new Shop();
    private Engine e;

    @BeforeEach
    void open() {
        e = new Engine(shop, Prefs.memory(), null);
        e.open(new MemoryStorage());
        mode(ActionEngine.ActionMode.NONE);
        e.roles().setAll(List.of(new Role("A", true, List.of(HeaderRule.of("X-Role", "a", "REPLACE"))), new Role("B", true, List.of(HeaderRule.of("X-Role", "b", "REPLACE")))));
        e.setDestination("Shop");
        shop.put("/shops", "3", "4");
        shop.put("/shops/3/products", "42", "43");
        shop.put("/users", "5", "6");
    }

    @AfterEach
    void close() {
        e.close();
    }

    private void mode(ActionEngine.ActionMode m) {
        Config c = e.config().copy();
        c.captureEnabled = true;
        c.apiRegex = "";
        c.autoSend = false;
        c.confirmNewApis = false;
        c.sendProfile = Config.SendProfile.CUSTOM;
        c.sendDelayMs = 0;
        c.sendJitterPct = 0;
        c.hostConcurrency = 1;
        c.maxRetries = 0;
        c.actionMode = m;
        e.applyConfig(c);
    }

    private ApiGroup cap(String method, String path, String body, int status, String answer) {
        byte[] req = (method + " " + path + " HTTP/1.1\r\nHost: shop.test\r\n" + (body.isEmpty() ? "" : "Content-Type: application/json\r\nContent-Length: " + body.length() + "\r\n") + "\r\n" + body)
                .getBytes(StandardCharsets.UTF_8);
        ApiGroup g = e.process(new Engine.Message(SVC, req, resp(status, answer), "https://shop.test" + path), "Proxy", true, e.activeBranch().id());
        assertNotNull(g, () -> method + " " + path + ": " + e.lastSkipReason());
        return g;
    }

    private void idle() throws InterruptedException {
        Thread.sleep(120);
        for (int i = 0; i < 400 && (e.queue().queued() + e.queue().inFlight() > 0 || e.activeSends() > 0); i++) {
            Thread.sleep(25);
        }
    }

    private void lists() {
        cap("GET", "/shops", "", 200, "[{\"id\":3},{\"id\":4}]");
        cap("GET", "/shops/3/products", "", 200, "{\"products\":[{\"id\":41,\"owner\":{\"id\":5}},{\"id\":42},{\"id\":43}]}");
        cap("GET", "/users", "", 200, "[{\"id\":5},{\"id\":6}]");
    }

    private static String line(byte[] request) {
        String s = new String(request, StandardCharsets.UTF_8);
        return s.substring(0, s.indexOf(" HTTP/"));
    }

    /** In the HAR the answer of a role stands with the address that role really called, before it was always the first one. */
    @Test
    void theHarSaysWhichIdWasCalled() throws Exception {
        lists();
        ApiGroup g = cap("PUT", "/shops/3/products/41", "{\"id\":41}", 200, "{\"ok\":1}");
        assertTrue(e.replaceIdAndSend(g, null, "43", false, List.copyOf(g.results())));
        idle();
        String har = themythofcrawl.export.HarExport.build(e, List.of(g), true, true);
        Matcher m = Pattern.compile("\"url\":\"([^\"]*)\"").matcher(har.replace("\\/", "/"));
        List<String> urls = new ArrayList<>();
        while (m.find()) {
            urls.add(m.group(1));
        }
        assertEquals(List.of("https://shop.test/shops/3/products/41", "https://shop.test/shops/3/products/43", "https://shop.test/shops/3/products/43"), urls);
    }

    /** Before: with the box "Cập nhật ID mới làm trạng thái chính" off, the request with the OLD ID went out. */
    @Test
    void onceSendsTheNewIdAndLeavesTheApiAsItWas() throws Exception {
        lists();
        ApiGroup g = cap("PUT", "/shops/3/products/41", "{\"id\":41,\"shopId\":3,\"name\":\"Bún\"}", 200, "{\"ok\":1}");
        byte[] was = g.origRequest().bytes();
        IdSwap.Place p = e.actsOn(g);
        assertEquals("41", p.value());
        assertTrue(e.replaceIdAndSend(g, null, "43", false, e.defaultTargets(g, true)));
        idle();
        assertEquals(List.of("crawl PUT /shops/3/products/43", "a PUT /shops/3/products/43", "b PUT /shops/3/products/43"), shop.got.stream().sorted(java.util.Comparator.comparing(x -> x.startsWith("crawl") ? "" : x)).toList());
        for (byte[] r : shop.raw) {
            String s = new String(r, StandardCharsets.UTF_8);
            assertTrue(s.endsWith("\r\n\r\n{\"id\":43,\"shopId\":3,\"name\":\"Bún\"}"), s);
        }
        assertEquals("/shops/3/products/41", g.path());
        assertArrayEquals(was, g.origRequest().bytes());
        assertEquals(200, g.origStatus());
        for (RoleResult r : g.results()) {
            assertEquals(200, r.status());
            assertEquals("PUT /shops/3/products/43", line(e.shownRequestOf(g, r)), "the answer stands beside the request it came from");
            assertTrue(r.sentNote().contains("43"), r.sentNote());
        }
        shop.got.clear();
        e.replay(g, List.of(g.results().get(0)));
        idle();
        assertEquals(List.of("a PUT /shops/3/products/41"), shop.got, "the next send is the captured one again");
    }

    @Test
    void keptItIsTheRequestOfEveryRole() throws Exception {
        lists();
        ApiGroup g = cap("GET", "/shops/3/products/41?product_id=41&shop_id=3", "", 200, "{\"id\":41}");
        RoleResult b = g.results().get(1);
        e.setCustomRequest(g, b, "GET /shops/4/products/77?product_id=77&debug=1 HTTP/1.1\r\nHost: shop.test\r\nX-Role: b\r\n\r\n".getBytes(StandardCharsets.UTF_8));
        assertTrue(e.replaceIdAndSend(g, "41", " 43 ", true, List.of(g.origResult(), b)));
        idle();
        assertEquals("/shops/3/products/43?product_id=43&shop_id=3", g.path());
        assertTrue(shop.got.contains("crawl GET /shops/3/products/43?product_id=43&shop_id=3"), shop.got.toString());
        assertTrue(shop.got.contains("b GET /shops/4/products/43?product_id=43&debug=1"), "its own request, with the new ID at the same place: " + shop.got);
        assertEquals(200, g.origStatus());
    }

    @Test
    void anIdThatIsNotThereSendsNothing() throws Exception {
        lists();
        ApiGroup g = cap("GET", "/shops/3/products/41", "", 200, "{\"id\":41}"), list = cap("GET", "/news", "", 200, "[]");
        assertFalse(e.replaceIdAndSend(g, "999", "43", false, null));
        assertFalse(e.replaceIdAndSend(g, null, " ", false, null));
        assertFalse(e.replaceIdAndSend(list, null, "43", true, null));
        assertFalse(e.sendWithNextLiveId(list, null));
        idle();
        assertEquals(List.of(), shop.got);
        assertEquals("/shops/3/products/41", g.path());
    }

    /** Before: shop 3 was replaced by the ID of a product. */
    @Test
    void theNextIdIsOneOfTheSameKindAtTheRightPlace() throws Exception {
        lists();
        ApiGroup g = cap("DELETE", "/shops/3/products/41", "", 200, "{}");
        assertEquals(List.of("43", "42"), e.actionEngine().live(e.actsOn(g)));
        assertTrue(e.sendWithNextLiveId(g, List.of(g.origResult())));
        idle();
        assertEquals(List.of("crawl DELETE /shops/3/products/43"), shop.got);
        assertEquals("/shops/3/products/43", g.path());
        assertEquals(List.of("42"), e.actionEngine().live(e.actsOn(g)));
    }

    @Test
    void whenTheObjectIsGoneItselfTheModeTakesAnotherOfItsKind() throws Exception {
        mode(ActionEngine.ActionMode.AUTO_SMART);
        lists();
        cap("DELETE", "/shops/3/products/5", "", 200, "{}");                   // product 5 is gone, user 5 is not
        ApiGroup g = cap("DELETE", "/shops/3/products/41", "", 200, "{}"), u = cap("PUT", "/users/5", "{\"id\":5}", 200, "{}");
        e.replay(u, List.of(u.results().get(0)));
        idle();
        assertEquals(List.of("a PUT /users/5"), shop.got, "user 5 is alive");
        shop.got.clear();
        e.replay(g, List.of(g.results().get(0)));
        idle();
        assertEquals(List.of("a DELETE /shops/3/products/43"), shop.got);
    }

    @Test
    void everyRoleGetsItsOwnProductOfTheSameShop() throws Exception {
        lists();
        ApiGroup maker = cap("POST", "/shops/3/products", "{\"name\":\"x\",\"shopId\":3}", 201, "{\"id\":44,\"ownerId\":5}");
        ApiGroup g = cap("DELETE", "/shops/3/products/41", "", 200, "{}");
        Engine.PerRolePlan plan = e.perRolePlan(g, 3);
        assertEquals("41", plan.currentId());
        assertSame(maker, plan.producer());
        assertTrue(plan.sentence().contains("API " + maker.gid()), plan.sentence());
        e.sendEachRoleOwnObject(g, e.defaultTargets(g, true));
        idle();
        assertEquals(List.of("crawl DELETE /shops/3/products/103", "a DELETE /shops/3/products/101", "b DELETE /shops/3/products/102"),
                shop.got.stream().filter(x -> x.contains("DELETE")).sorted(java.util.Comparator.comparing(x -> x.startsWith("crawl") ? "" : x)).toList());
        g.entries().forEach(r -> assertEquals(200, r.status(), r.roleName()));
        Map<String, String> notes = new TreeMap<>();
        g.results().forEach(r -> notes.put(r.roleKey(), r.sentNote()));
        assertTrue(notes.get("A").startsWith("ID 101") && notes.get("A").contains("API " + maker.gid()), notes.toString());
    }

    /** Before: "ownerId" of the answer was taken for the new object, and the DELETE went to it. */
    @Test
    void anAnswerThatDoesNotNameTheNewObjectChangesNothing() throws Exception {
        shop.madeAnswer = "{\"ownerId\":5,\"code\":\"OK\",\"x\":\"%s\"}";
        ApiGroup maker = cap("POST", "/users", "{\"name\":\"x\"}", 201, "{\"ownerId\":5}");
        ApiGroup g = cap("PUT", "/users/6", "{\"id\":6}", 200, "{}");
        e.resends().choose(g, maker);
        e.sendEachRoleOwnObject(g, List.of(g.origResult()));
        idle();
        assertEquals(List.of("crawl POST /users", "crawl PUT /users/6"), shop.got);
        assertEquals("/users/6", g.path());
    }

    @Test
    void aNewOrderNamesAProductAndThatIsNoObjectToReplace() throws Exception {
        mode(ActionEngine.ActionMode.PRODUCER_RECREATE);
        lists();
        shop.put("/orders");
        cap("POST", "/orders", "{\"productId\":41}", 201, "{\"id\":900}");
        e.setDestination("Khac");
        ApiGroup g = cap("POST", "/orders", "{\"productId\":42}", 201, "{\"id\":901}");
        ApiGroup use = g != null ? g : e.groups().stream().filter(x -> x.path().equals("/orders")).findFirst().orElseThrow();
        assertFalse(e.perRolePlan(use, 3).hasId());
        e.replay(use, List.of(use.results().get(0)));
        idle();
        assertEquals(1, shop.raw.size(), shop.got.toString());
        String sent = new String(shop.raw.get(0), StandardCharsets.UTF_8);
        assertTrue(sent.matches("(?s).*\\{\"productId\":4[12]\\}"), "before, the product became the number of an order: " + sent);
    }

    @Test
    void aCancelIsNeverUsedToCreate() {
        ApiGroup cancel = cap("POST", "/orders/78/cancel", "", 200, "{\"id\":78}"), g = cap("DELETE", "/orders/79", "", 200, "{}");
        assertNotNull(cancel);
        assertNull(e.perRolePlan(g, 3).producer(), "the POST of one order makes no order");
    }

    @Test
    void aBinaryBodyArrivesAsItWas() throws Exception {
        byte[] file = new byte[3000];
        new java.util.Random(3).nextBytes(file);
        byte[] head = ("PUT /users/5/avatar HTTP/1.1\r\nHost: shop.test\r\nContent-Type: application/octet-stream\r\nContent-Length: 3000\r\n\r\n").getBytes(StandardCharsets.UTF_8);
        byte[] req = java.util.Arrays.copyOf(head, head.length + file.length);
        System.arraycopy(file, 0, req, head.length, file.length);
        ApiGroup g = e.process(new Engine.Message(SVC, req, resp(200, "{}"), "https://shop.test/users/5/avatar"), "Proxy", true, e.activeBranch().id());
        assertTrue(e.replaceIdAndSend(g, "5", "6", false, List.of(g.origResult())));
        idle();
        byte[] sent = shop.raw.get(0);
        assertEquals("PUT /users/6/avatar", line(sent));
        assertArrayEquals(file, java.util.Arrays.copyOfRange(sent, HttpBytes.bodyOffset(sent), sent.length));
    }
}
