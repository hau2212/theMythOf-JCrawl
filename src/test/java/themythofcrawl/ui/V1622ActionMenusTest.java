package themythofcrawl.ui;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.Set;
import java.util.function.Supplier;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import javax.swing.JCheckBoxMenuItem;
import javax.swing.JMenuItem;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import themythofcrawl.V1621SendWithIdTest;
import themythofcrawl.app.Engine;
import themythofcrawl.app.MemoryStorage;
import themythofcrawl.app.Prefs;
import themythofcrawl.core.ActionEngine;
import themythofcrawl.core.ActionEngine.ActionMode;
import themythofcrawl.core.Config;
import themythofcrawl.core.Resend;
import themythofcrawl.model.ActionPolicy;
import themythofcrawl.model.ActionPolicy.ProxyEffect;
import themythofcrawl.model.ApiGroup;
import themythofcrawl.model.Blob;
import themythofcrawl.model.HeaderRule;
import themythofcrawl.model.Role;
import themythofcrawl.rolereq.RoleRules;
import themythofcrawl.store.Workspaces;

/** V_16.22: what the lists of an API, a branch and the page do about stopping and sending again. The windows they used to open are gone. */
class V1622ActionMenusTest {
    private static final String WAIT = "Chờ duyệt: dừng ở Burp, đợi bấm Gửi", HOLD = "Giữ lại: không gửi đi, trình duyệt nhận 200 giả", PASS = "Cho đi thẳng, site trả kết quả thật",
            ALL = "Giữ lại mọi API thao tác khi crawl", RESET = "Tắt mọi chặn, đặt lại từ đầu", FRESH = "Đổi trường không được trùng rồi gửi", MAKER = "Gọi API tạo trước rồi gửi",
            NEXT = "Gửi với ID kế tiếp", RAW = "Gửi y nguyên, không đổi ID";
    @TempDir
    Path dir;
    private final V1621SendWithIdTest.Shop shop = new V1621SendWithIdTest.Shop();
    private Engine e;
    private MainPanel ui;

    @BeforeEach
    void open() throws Exception {
        SiteSend.askAgain();
        SiteSend.asker = x -> SiteSend.Answer.SEND;
        e = new Engine(shop, Prefs.memory(), RoleRules.INSTANCE);
        e.open(new MemoryStorage());
        Config c = e.config().copy();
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
        c.actionMode = ActionMode.NONE;
        e.applyConfig(c);
        e.roles().setAll(List.of(role("A", "a"), role("B", "b"), role("C", "c")));
        e.saveRoles();
        Workspaces ws = new Workspaces(Prefs.memory(), Prefs.memory(), dir.resolve("x.jar").toString());
        ws.setRoot(dir);
        act(() -> ui = new MainPanel(e, ws, new UiSmokeTest.HeadlessHost(), "menus"));
        act(() -> e.setDestination("Shop > Orders"));
    }

    @AfterEach
    void close() throws Exception {
        SiteSend.askAgain();
        SiteSend.asker = x -> SiteSend.Answer.CANCEL;
        act(ui::dispose);
        e.close();
    }

    private static Role role(String name, String token) {
        return new Role(name, true, List.of(HeaderRule.of("X-Role", token, "REPLACE")));
    }

    private static void act(Runnable r) throws Exception {
        FakeTracking.edt(r::run);
    }

    private static <T> T get(Supplier<T> s) throws Exception {
        List<T> l = new ArrayList<>();
        act(() -> l.add(s.get()));
        return l.get(0);
    }

    private ApiGroup cap(String method, String path, String body, int status, String answer) {
        byte[] req = (method + " " + path + " HTTP/1.1\r\nHost: shop.test\r\n" + (body.isEmpty() ? "" : "Content-Type: application/json\r\nContent-Length: " + body.length() + "\r\n") + "\r\n" + body)
                .getBytes(StandardCharsets.UTF_8);
        ApiGroup g = e.process(new Engine.Message(V1621SendWithIdTest.SVC, req, V1621SendWithIdTest.resp(status, answer), "https://shop.test" + path), "Proxy", true, e.activeBranch().id());
        assertNotNull(g, () -> method + " " + path + ": " + e.lastSkipReason());
        return g;
    }

    private ClusterMenu api(ApiGroup g) {
        return ActionMenus.forApi(ui, g, List.of(), null);
    }

    private ClusterMenu page() {
        ClusterMenu m = ClusterMenu.popup();
        ActionMenus.general(m, ui, ui.root(), null);
        return m;
    }

    private static JMenuItem line(ClusterMenu m, String text) {
        List<JMenuItem> l = V1615MenuTest.lines(m.menu()).stream().filter(i -> text.equals(i.getText())).toList();
        assertEquals(1, l.size(), () -> text + " in " + V1615MenuTest.lines(m.menu()).stream().map(JMenuItem::getText).toList());
        return l.get(0);
    }

    private static boolean has(ClusterMenu m, String text) {
        return V1615MenuTest.lines(m.menu()).stream().anyMatch(i -> text.equals(i.getText()));
    }

    private void press(Supplier<ClusterMenu> m, String text) throws Exception {
        act(() -> {
            JMenuItem i = line(m.get(), text);
            assertTrue(i.isEnabled(), text);
            i.doClick(0);
        });
    }

    private Set<String> on(Supplier<ClusterMenu> m) throws Exception {
        return get(() -> {
            Set<String> s = new HashSet<>();
            V1615MenuTest.lines(m.get().menu()).forEach(i -> {
                if (i instanceof JCheckBoxMenuItem c && c.isSelected()) {
                    s.add(c.getText());
                }
            });
            return s;
        });
    }

    private void back() throws Exception {
        int had = get(ui.steps::size);
        act(ui::undoLast);
        assertEquals(had - 1, get(ui.steps::size));
    }

    /** All that a rule says, in the order the rules are asked. */
    private String gate() {
        return e.actionPolicyLedger().all().stream().map(p -> p.id() + "|" + p.rawName() + "|" + p.enabled() + "|" + p.paused() + "|" + p.scopeType() + "|" + p.targetBranches() + "|"
                + p.hostPattern() + "|" + p.pathMatchType() + "|" + p.pathPattern() + "|" + p.targetApiGid() + "|" + p.methods() + "|" + p.stage() + "|" + p.proxyEffect() + "|" + p.replayMode() + "|" + p.oldWay()
                + p.afterGate() + p.captured()).toList() + " " + e.config().actionMode + " " + e.resends().own();
    }

    private ProxyEffect at(ApiGroup g, String path) {
        e.setDestination(g.branch());
        var d = e.evaluateProxyIntercept(V1621SendWithIdTest.SVC, (g.method() + " " + path + " HTTP/1.1\r\nHost: shop.test\r\nContent-Length: 0\r\n\r\n").getBytes(StandardCharsets.UTF_8),
                "https://shop.test" + path);
        return d == null ? ProxyEffect.PASS_NONE : d.effect();
    }

    private List<String> sent(int n) throws Exception {
        for (long end = System.currentTimeMillis() + 10_000; shop.got.size() < n && System.currentTimeMillis() < end; Thread.sleep(3)) {
            // on its way
        }
        V70MultiRoleTeamTest.waitSends(e);
        return List.copyOf(shop.got);
    }

    // ------------------------------------------------------------------ while crawling
    @Test
    void theThreeChoicesOfOneApi() throws Exception {
        ApiGroup g = cap("DELETE", "/orders/7", "", 200, "{}"), other = cap("DELETE", "/items/7", "", 200, "{}");
        act(() -> e.gate().turn(false));
        Supplier<ClusterMenu> m = () -> api(g);
        assertEquals(Set.of(), on(m));
        String start = gate();
        Map<String, ProxyEffect> all = new LinkedHashMap<>();
        all.put(HOLD, ProxyEffect.HOLD_SPOOF);
        all.put(PASS, ProxyEffect.ALLOW_EXPLICIT);
        all.put(WAIT, ProxyEffect.INTERCEPT_WAIT);
        for (Map.Entry<String, ProxyEffect> x : all.entrySet()) {
            String before = gate();
            Set<String> had = on(m);
            press(m, x.getKey());
            assertEquals(Set.of(x.getKey()), on(m), "one at a time");
            assertEquals(x.getValue(), e.gate().of(g).proxyEffect());
            assertEquals(1, GateList.rules(e).size());
            if (x.getValue() != ProxyEffect.ALLOW_EXPLICIT) {
                assertEquals(x.getValue(), at(g, "/orders/99"), "every order, not only 7");
                assertEquals(ProxyEffect.PASS_NONE, at(other, "/items/99"));
            }
            back();
            assertEquals(before, gate());
            assertEquals(had, on(m));
            press(m, x.getKey());
        }
        press(m, WAIT);
        assertEquals(Set.of(), on(m), "a second click takes it off");
        assertEquals(start, gate());
        assertEquals(ProxyEffect.PASS_NONE, at(g, "/orders/99"));
        back();
        assertEquals(Set.of(WAIT), on(m));
    }

    @Test
    void letThroughWinsOverTheGeneralSetting() throws Exception {
        ApiGroup g = cap("POST", "/login", "{}", 200, "{}"), other = cap("POST", "/orders", "{}", 201, "{}");
        press(this::page, ALL);
        assertEquals(Set.of(ALL), on(this::page));
        assertEquals(ProxyEffect.HOLD_SPOOF, at(g, "/login"));
        press(() -> api(g), PASS);
        assertFalse(at(g, "/login").isBlock());
        assertEquals(ProxyEffect.HOLD_SPOOF, at(other, "/orders"));
        press(this::page, ALL);
        assertEquals(Set.of(), on(this::page));
        assertFalse(at(other, "/orders").isBlock());
        back();
        assertEquals(ProxyEffect.HOLD_SPOOF, at(other, "/orders"));
        assertFalse(at(g, "/login").isBlock());
    }

    @Test
    void allOffAndAllBack() throws Exception {
        ApiGroup g = cap("DELETE", "/orders/7", "", 200, "{}"), h = cap("PUT", "/orders/7", "{}", 200, "{}");
        press(this::page, RESET);
        assertTrue(ui.toastPane.lastMessage().startsWith("Đang không chặn gì"), ui.toastPane.lastMessage());
        act(() -> {
            Config c = e.config().copy();
            c.actionMode = ActionMode.AUTO_SMART;
            e.applyConfig(c);
            e.gate().turn(true);
            e.gate().api(g, ProxyEffect.BLOCK_DROP);
            e.gate().branch("Shop", ProxyEffect.HOLD_SPOOF);
            e.resends().set(List.of(h), ActionMode.LIVE_ID_POOL);
            e.resends().branch("Shop > Orders", ActionMode.PRODUCER_RECREATE);
        });
        String full = gate();
        ActionMode of = e.effectiveActionMode(h);
        assertEquals(ActionMode.LIVE_ID_POOL, of);
        assertTrue(at(g, "/orders/7").isBlock());
        press(this::page, RESET);
        assertEquals(List.of(), GateList.rules(e));
        assertEquals(ActionMode.NONE, e.config().actionMode);
        assertEquals(ActionMode.NONE, e.effectiveActionMode(h));
        assertEquals(ActionMode.NONE, e.effectiveActionMode(g));
        assertFalse(at(g, "/orders/7").isBlock());
        assertFalse(at(h, "/orders/7").isBlock());
        back();
        assertEquals(full, gate());
        assertEquals(of, e.effectiveActionMode(h));
        assertTrue(at(g, "/orders/7").isBlock());
    }

    @Test
    void theRuleOfAnApiAndOfABranch() throws Exception {
        ApiGroup g = cap("DELETE", "/orders/7", "", 200, "{}");
        List<String> done = new ArrayList<>();
        GateRuleForm f = get(() -> GateRuleForm.ofApi(ui, g, () -> done.add("api")));
        assertEquals("Thêm luật", f.ok.getText());
        act(() -> f.does.buttons.get(ProxyEffect.BLOCK_DROP).doClick(0));
        act(() -> f.ok.doClick(0));
        assertEquals(List.of("api"), done);
        assertEquals(ProxyEffect.BLOCK_DROP, at(g, "/orders/8"));
        String id = e.gate().of(g).id();

        GateRuleForm again = get(() -> GateRuleForm.ofApi(ui, g, null));
        assertEquals("Lưu luật", again.ok.getText());
        assertEquals(ProxyEffect.BLOCK_DROP, again.does.picked());
        act(() -> again.does.buttons.get(ProxyEffect.HOLD_SPOOF).doClick(0));
        act(() -> again.ok.doClick(0));
        assertEquals(1, GateList.rules(e).size(), "the same rule, changed");
        assertEquals(id, e.gate().of(g).id());
        assertEquals(ProxyEffect.HOLD_SPOOF, at(g, "/orders/8"));
        back();
        assertEquals(ProxyEffect.BLOCK_DROP, at(g, "/orders/8"));
        back();
        assertNull(e.gate().of(g));

        assertNull(e.gate().ofBranch("Shop"));
        GateRuleForm b = get(() -> GateRuleForm.ofBranch(ui, "Shop", null));
        assertEquals(List.of("Shop"), List.copyOf(b.made().onlyIn()));
        act(() -> b.ok.doClick(0));
        assertEquals(ProxyEffect.INTERCEPT_WAIT, at(g, "/orders/8"), "Shop > Orders lies in Shop");
        ActionPolicy p = e.gate().ofBranch("Shop");
        assertNotNull(p);
        assertNull(e.gate().ofBranch("Shop > Orders"), "that is the rule of the branch above");
        GateRuleForm b2 = get(() -> GateRuleForm.ofBranch(ui, "Shop", null));
        assertEquals("Lưu luật", b2.ok.getText());
        act(() -> b2.does.buttons.get(ProxyEffect.BLOCK_DROP).doClick(0));
        act(() -> b2.ok.doClick(0));
        assertEquals(1, GateList.rules(e).size());
        assertEquals(ProxyEffect.BLOCK_DROP, at(g, "/orders/8"));
        back();
        back();
        assertEquals(List.of(), GateList.rules(e));
    }

    /** Any order of clicks: each one can be taken back, and what the list shows is what happens to the request. */
    @ParameterizedTest
    @ValueSource(ints = {1, 2, 3, 4})
    void anyMixOfClicksGoesBackStepByStep(int part) throws Exception {
        List<ApiGroup> of = List.of(cap("DELETE", "/orders/7", "", 200, "{}"), cap("PUT", "/orders/7", "{}", 200, "{}"), cap("POST", "/orders", "{}", 201, "{\"id\":9}"));
        Random r = new Random(1622L * part);
        for (int round = 0; round < 12; round++) {
            List<String> was = new ArrayList<>();
            int steps = 1 + r.nextInt(6);
            for (int i = 0; i < steps; i++) {
                String before = gate();
                ApiGroup g = of.get(r.nextInt(3));
                switch (r.nextInt(5)) {
                    case 0 -> press(() -> api(g), WAIT);
                    case 1 -> press(() -> api(g), HOLD);
                    case 2 -> press(() -> api(g), PASS);
                    case 3 -> press(this::page, ALL);
                    default -> press(this::page, RESET);
                }
                if (!before.equals(gate())) {
                    was.add(before);
                }
                for (ApiGroup x : of) {
                    Set<String> on = on(() -> api(x));
                    ProxyEffect now = at(x, x.path());
                    assertTrue(on.size() <= 1, on::toString);
                    assertEquals(on.contains(WAIT) ? ProxyEffect.INTERCEPT_WAIT : on.contains(HOLD) ? ProxyEffect.HOLD_SPOOF : on.contains(PASS) ? ProxyEffect.PASS_NONE
                            : on(this::page).contains(ALL) ? ProxyEffect.HOLD_SPOOF : ProxyEffect.PASS_NONE, now == ProxyEffect.ALLOW_EXPLICIT ? ProxyEffect.PASS_NONE : now);
                }
            }
            for (int i = was.size() - 1; i >= 0; i--) {
                act(ui::undoLast);
                assertEquals(was.get(i), gate(), "step " + i + " of round " + round);
            }
        }
    }

    // ------------------------------------------------------------------ sending again
    @Test
    void anObjectOfItsOwnForEveryAccount() throws Exception {
        shop.put("/orders", "7");
        cap("POST", "/orders", "{\"item\":1}", 201, "{\"id\":7}");
        ApiGroup g = cap("DELETE", "/orders/7", "", 200, "{}");
        byte[] stored = Blob.bytesOf(g.origRequest());
        press(() -> api(g), MAKER);
        List<String> got = sent(8);
        assertEquals(4, got.stream().filter(s -> s.endsWith("POST /orders")).count(), got::toString);
        List<String> gone = got.stream().filter(s -> s.contains("DELETE")).toList();
        assertEquals(4, gone.size(), got::toString);
        assertEquals(4, gone.stream().map(s -> s.substring(s.lastIndexOf('/'))).distinct().count(), got::toString);
        assertEquals(Set.of("crawl", "a", "b", "c"), Set.copyOf(gone.stream().map(s -> s.substring(0, s.indexOf(' '))).toList()));
        assertTrue(g.results().stream().allMatch(x -> x.status() != null && x.status() == 200), "each had an order to delete");
        assertEquals("/orders/7", g.path());
        assertArrayEquals(stored, Blob.bytesOf(g.origRequest()), "the API keeps its request");
    }

    @Test
    void whatCannotBeDoneIsGreyAndSaysWhy() throws Exception {
        ApiGroup g = cap("DELETE", "/orders/7", "", 200, "{}"), none = cap("POST", "/logout", "", 200, "{}"), read = cap("GET", "/orders/7", "", 200, "{\"id\":7}");
        act(() -> {
            assertFalse(line(api(g), MAKER).isEnabled());
            assertFalse(line(api(g), NEXT).isEnabled());
            assertTrue(line(api(g), RAW).isEnabled());
            assertFalse(line(api(none), NEXT).isEnabled());
            assertFalse(has(api(none), FRESH));
            assertFalse(has(api(read), RAW), "a read is sent as it is anyway");
            assertFalse(has(api(read), "Cách gửi lại..."));
        });
        e.actionEngine().addLiveId(e.actionEngine().family("/orders/7"), "55");
        press(() -> api(g), NEXT);
        assertTrue(sent(4).stream().anyMatch(s -> s.endsWith("DELETE /orders/55")), () -> shop.got.toString());
    }

    @Test
    void asItIsEvenWithAUsedId() throws Exception {
        ApiGroup g = cap("DELETE", "/orders/7", "", 200, "{}");
        act(() -> e.resends().set(List.of(g), ActionMode.LOCK_2XX));
        press(() -> api(g), RAW);
        assertEquals(List.of("a DELETE /orders/7", "b DELETE /orders/7", "c DELETE /orders/7", "crawl DELETE /orders/7"), sent(4).stream().sorted().toList());
        assertEquals(Resend.REUSE_200, Resend.of(e.effectiveActionMode(g)));
    }

    private static final Pattern MAIL = Pattern.compile("\"email\":\"([^\"]+)\"");

    @Test
    void otherMailsForEveryAccountAndNeverTheSameAgain() throws Exception {
        String body = "{\"email\":\"an@shop.test\",\"username\":\"an\",\"age\":30,\"note\":\"an@shop.test\"}";
        ApiGroup g = cap("POST", "/users", body, 201, "{\"id\":1}");
        byte[] stored = Blob.bytesOf(g.origRequest());
        press(() -> api(g), FRESH);
        sent(4);
        press(() -> api(g), FRESH);
        sent(8);
        Set<String> mails = new HashSet<>();
        for (byte[] b : List.copyOf(shop.raw)) {
            String t = new String(b, StandardCharsets.UTF_8);
            Matcher m = MAIL.matcher(t);
            assertTrue(m.find(), t);
            assertTrue(m.group(1).matches("an\\+\\d+@shop\\.test"), m.group(1));
            mails.add(m.group(1));
            assertTrue(t.contains("\"note\":\"an@shop.test\"") && t.contains("\"age\":30"), t);
            Matcher n = Pattern.compile("Content-Length: (\\d+)").matcher(t);
            assertTrue(n.find());
            assertEquals(Integer.parseInt(n.group(1)), t.length() - t.indexOf("\r\n\r\n") - 4);
        }
        assertEquals(8, mails.size(), mails::toString);
        assertArrayEquals(stored, Blob.bytesOf(g.origRequest()), "only this one time");
        // Burp was closed and opened again
        ActionEngine later = new ActionEngine();
        String next = new String(later.refreshUniqueFields(stored), StandardCharsets.UTF_8);
        Matcher m = MAIL.matcher(next);
        assertTrue(m.find());
        assertFalse(next.contains("an+100@") || next.contains("an+101@"), "not from the start again");
    }

    @Test
    void theGuideNamesWhatIsThere() throws Exception {
        ApiGroup g = cap("DELETE", "/orders/7", "", 200, "{}");
        act(() -> {
            ClusterMenu m = ClusterMenu.popup();
            ApiMenus.fill(m, ui, List.of(g), new ApiMenus.At(ui.root(), 0, 0, List.of(), null));
            assertTrue(has(m, "Vai trò, chặn, đổi ID"));
            assertTrue(Help.GATE.contains("Vai trò, chặn, đổi ID"));
            assertTrue(has(m, "Mỗi vai trò 1 bản ghi riêng") && has(m, "Gửi cách khác"));
            assertTrue(has(page(), RESET) && Help.GATE.contains(RESET));
            for (Resend r : Resend.values()) {
                if (r != Resend.RAW && r != Resend.AUTO) {
                    assertTrue(Help.GATE.contains(r.label), r.label);
                }
            }
        });
    }
}
