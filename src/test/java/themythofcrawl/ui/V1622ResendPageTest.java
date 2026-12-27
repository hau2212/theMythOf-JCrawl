package themythofcrawl.ui;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.awt.Component;
import java.awt.Rectangle;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.TreeMap;
import java.util.function.Supplier;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

import themythofcrawl.Speed;
import themythofcrawl.V1621SendWithIdTest;
import themythofcrawl.app.Engine;
import themythofcrawl.app.MemoryStorage;
import themythofcrawl.app.Prefs;
import themythofcrawl.rolereq.RoleRules;
import themythofcrawl.core.ActionEngine.ActionMode;
import themythofcrawl.core.Config;
import themythofcrawl.core.IdPool;
import themythofcrawl.core.Resend;
import themythofcrawl.model.ActionPolicy;
import themythofcrawl.model.ApiGroup;
import themythofcrawl.model.HeaderRule;
import themythofcrawl.model.Role;
import themythofcrawl.model.RoleResult;
import themythofcrawl.store.Workspaces;

/** V_16.22: Cài đặt > Gửi request > Gửi lại API thao tác, the form of one API and "Kho ID": what they say is what is sent. */
class V1622ResendPageTest {
    @TempDir
    Path dir;
    private final V1621SendWithIdTest.Shop shop = new V1621SendWithIdTest.Shop();
    private Engine e;
    private MainPanel ui;
    private SettingsPage p;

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
        e.applyConfig(c);
        e.roles().setAll(List.of(role("A", "a"), role("B", "b")));
        e.saveRoles();
        Workspaces ws = new Workspaces(Prefs.memory(), Prefs.memory(), dir.resolve("x.jar").toString());
        ws.setRoot(dir);
        act(() -> {
            ui = new MainPanel(e, ws, new UiSmokeTest.HeadlessHost(), "resend");
            p = ui.settings;
            ui.selectTab(p.panel);
            p.go(Setting.Part.SEND);
        });
    }

    @AfterEach
    void close() throws Exception {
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

    /** What reads in the background has said what it read. */
    private static void idle() throws Exception {
        new ListWorld().idle();
    }

    private ApiGroup cap(String method, String path, String body, int status, String answer) {
        byte[] req = (method + " " + path + " HTTP/1.1\r\nHost: shop.test\r\n" + (body.isEmpty() ? "" : "Content-Type: application/json\r\nContent-Length: " + body.length() + "\r\n") + "\r\n" + body)
                .getBytes(StandardCharsets.UTF_8);
        ApiGroup g = e.process(new Engine.Message(V1621SendWithIdTest.SVC, req, V1621SendWithIdTest.resp(status, answer), "https://shop.test" + path), "Proxy", true, e.activeBranch().id());
        assertNotNull(g, () -> method + " " + path + ": " + e.lastSkipReason());
        return g;
    }

    private ResendList list() {
        return (ResendList) p.row(ResendList.KEY).control;
    }

    private ResendList.Ways ways() {
        return (ResendList.Ways) p.row("action_mode").control;
    }

    private ResendForm form(ApiGroup g, List<RoleResult> rows, List<Runnable> back) throws Exception {
        ResendForm f = get(() -> new ResendForm(ui, g, rows, back == null ? null : back::add));
        idle();
        return f;
    }

    private static void pick(ResendForm f, ResendForm.Own o) throws Exception {
        act(() -> f.ways.buttons.get(o).doClick(0));
        idle();
    }

    private IdsForm ids(ApiGroup g) throws Exception {
        IdsForm f = get(() -> new IdsForm(ui, g));
        read(f);
        return f;
    }

    private static void read(IdsForm f) throws Exception {
        act(f::read);
        idle();
    }

    // ------------------------------------------------------------------ the way of all
    @Test
    void theWayOfEveryApi() throws Exception {
        ResendList.Ways w = ways();
        assertEquals(List.of(Resend.values()), List.copyOf(w.answers.buttons.keySet()));
        assertEquals(Resend.of(e.config().actionMode), w.answers.picked());
        for (Resend r : Resend.values()) {
            act(() -> w.answers.buttons.get(r).doClick(0));
            assertEquals(r.mode, e.config().actionMode);
            assertEquals(r, w.answers.picked());
        }
        for (int i = Resend.values().length - 2; i >= 0; i--) {
            Resend r = Resend.values()[i];
            act(p::undo);
            assertEquals(r.mode, e.config().actionMode, "back to " + r);
            assertEquals(r, w.answers.picked());
        }
        act(() -> w.answers.buttons.get(Resend.AUTO).doClick(0));
        assertTrue(get(() -> p.setting("action_mode").changed()));
        act(() -> p.usual(Setting.Part.SEND));
        assertEquals(new Config().actionMode, e.config().actionMode);
        assertEquals(Resend.of(new Config().actionMode), w.answers.picked());
    }

    @Test
    void aWayHeldInAVersionBeforeIsSentAsItIs() throws Exception {
        Config c = e.config().copy();
        c.actionMode = ActionMode.HOLD_AT_PROXY;
        e.applyConfig(c);
        act(p::load);
        assertEquals(Resend.RAW, ways().answers.picked());
    }

    @Test
    void theLineOfThePoolCounts() throws Exception {
        assertEquals("Chưa có ID nào", get(() -> p.setting("ids").says.get()));
        cap("GET", "/orders", "", 200, "[{\"id\":78},{\"id\":79}]");
        cap("DELETE", "/orders/78", "", 200, "{}");
        cap("POST", "/users", "{\"name\":\"x\"}", 201, "{\"id\":5}");
        assertEquals("3 ID thuộc 2 loại, 1 ID đã dùng", get(() -> p.setting("ids").says.get()));
    }

    // ------------------------------------------------------------------ the list
    private Map<String, String> state() {
        Map<String, String> m = new TreeMap<>();
        for (ApiGroup g : e.groups()) {
            m.put(g.method() + " " + g.path(), g.actionModeOverride() + "|" + g.maker() + "|" + g.newIdAt());
        }
        List<ActionPolicy> l = e.actionPolicyLedger().all();
        for (int i = 0; i < l.size(); i++) {
            m.put("~" + i, l.get(i).id() + " " + l.get(i).stage() + " " + l.get(i).replayMode() + " " + l.get(i).targetSummary() + " " + l.get(i).methods() + " " + l.get(i).proxyEffect() + l.get(i).enabled());
        }
        return m;
    }

    private List<String> shown() throws Exception {
        return get(() -> {
            List<String> l = new ArrayList<>();
            for (String id : list().table.ids()) {
                l.add(id);
            }
            return l;
        });
    }

    @Test
    void anApiABranchAndARule() throws Exception {
        ApiGroup del = cap("DELETE", "/orders/78", "", 200, "{}"), post = cap("POST", "/orders", "{}", 201, "{\"id\":80}");
        ResendList l = list();
        act(p::load);
        assertTrue(l.about.getText().startsWith("Chưa có, mọi API"), l.about.getText());
        assertFalse(l.more.isEnabled());
        Map<String, String> none = state();

        e.resends().set(List.of(del), ActionMode.AUTO_SMART);
        act(p::load);
        assertEquals(List.of("api:" + del.gid()), shown());
        act(() -> l.branch(e.activeBranch().name(), Resend.LIVE_ID));
        assertEquals(2, shown().size());
        assertEquals(ActionMode.AUTO_SMART, e.effectiveActionMode(del), "its own way goes first");
        assertEquals(ActionMode.LIVE_ID_POOL, e.effectiveActionMode(post));
        assertEquals(1, get(l::pickedRules).size(), "what was added is picked");

        act(() -> l.turn(Resend.RECREATE));
        assertEquals(ActionMode.PRODUCER_RECREATE, e.effectiveActionMode(post));
        assertEquals(ActionMode.AUTO_SMART, e.effectiveActionMode(del));
        act(p::undo);
        assertEquals(ActionMode.LIVE_ID_POOL, e.effectiveActionMode(post));

        act(() -> l.table.pickAll(l.table.ids()));
        act(l::remove);
        assertEquals(List.of(), shown());
        assertEquals(e.config().actionMode, e.effectiveActionMode(post));
        act(p::undo);
        assertEquals(2, shown().size());
        act(l::clear);
        assertEquals(none, state());
        act(p::undo);
        assertEquals(ActionMode.AUTO_SMART, e.effectiveActionMode(del));
        assertEquals(ActionMode.LIVE_ID_POOL, e.effectiveActionMode(post));
        act(p::undo);
        act(() -> l.table.pickAll(l.table.ids()));
        assertEquals(1, get(l::pickedApis).size());
        assertEquals(1, shown().size());
    }

    @Test
    void aRuleThatAlsoHoldsKeepsHolding() throws Exception {
        ApiGroup del = cap("DELETE", "/orders/78", "", 200, "{}");
        e.gate().change(r -> r.place(new ActionPolicy(null, "Xóa đơn", "", true, 0, ActionPolicy.ScopeType.PATH_PATTERN, List.of(), true, "shop.test", ActionPolicy.PathMatchType.PREFIX,
                "/orders", null, List.of("DELETE"), ActionPolicy.Stage.BOTH, ActionPolicy.ProxyEffect.INTERCEPT_WAIT, ActionMode.LIVE_ID_POOL, 200, null, null, "", 0, 0, "Cài đặt", 0, "", 0)), "x");
        act(p::load);
        assertEquals(1, shown().size());
        assertEquals(ActionMode.LIVE_ID_POOL, e.effectiveActionMode(del));
        act(() -> list().table.pickAll(list().table.ids()));
        act(() -> list().remove());
        assertEquals(List.of(), shown());
        assertEquals(e.config().actionMode, e.effectiveActionMode(del));
        assertEquals(1, GateList.rules(e).size(), "it still holds");
        assertEquals(ActionPolicy.ProxyEffect.INTERCEPT_WAIT, GateList.rules(e).get(0).proxyEffect());
        act(p::undo);
        assertEquals(ActionMode.LIVE_ID_POOL, e.effectiveActionMode(del));
    }

    @Test
    void manyShowTenAndAllOfThemCanBeFound() throws Exception {
        List<ApiGroup> gs = new ArrayList<>();
        for (int i = 0; i < 26; i++) {
            gs.add(cap("DELETE", "/" + (char) ('a' + i) + "things", "", 200, "{}"));
        }
        e.resends().set(gs, ActionMode.LIVE_ID_POOL);
        act(p::load);
        assertEquals(10, shown().size());
        assertTrue(list().search.isVisible() && list().rest.isVisible());
        act(() -> list().search.setText("qthings"));
        assertEquals(1, shown().size());
        act(() -> list().search.setText("doi id"));
        assertEquals(26, shown().size());
        act(() -> list().search.setText("nowhere"));
        assertEquals(0, shown().size());
        assertTrue(list().about.getText().contains("Không có dòng nào khớp"), list().about.getText());
        act(() -> list().search.setText(""));
        act(() -> list().rest.doClick(0));
        assertEquals(26, shown().size());
        act(() -> list().rest.doClick(0));
        act(() -> list().pick("api:" + gs.get(25).gid()));
        assertEquals(List.of(gs.get(25)), get(() -> list().pickedApis()));
    }

    /** Hundreds of changes of every kind, then all of them back: exactly what there was. */
    @ParameterizedTest
    @ValueSource(ints = {1, 2, 3, 4, 5, 6})
    void anyMixAndAllTheWayBack(int seed) throws Exception {
        Random r = new Random(seed);
        List<ApiGroup> gs = new ArrayList<>();
        for (String x : List.of("orders", "users", "carts", "notes")) {
            gs.add(cap("POST", "/" + x, "{\"a\":1}", 201, "{\"id\":" + (100 + gs.size()) + "}"));
            gs.add(cap("DELETE", "/" + x + "/7", "", 200, "{}"));
            gs.add(cap("PUT", "/" + x + "/8/state", "{\"a\":1}", 200, "{}"));
        }
        List<String> branches = List.of(e.activeBranch().name(), "Kho", "Kho > Nhập", "Kho > Xuất");
        for (String b : branches) {
            e.findOrCreateBranch(b, false);
        }
        act(p::load);
        Deque<Map<String, String>> was = new ArrayDeque<>();
        for (int i = 0; i < 60; i++) {
            Map<String, String> before = state();
            Resend way = Resend.values()[r.nextInt(Resend.values().length)];
            switch (r.nextInt(6)) {
                case 0 -> act(() -> list().branch(branches.get(r.nextInt(branches.size())), way));
                case 1, 2 -> {
                    ApiGroup g = gs.get(r.nextInt(gs.size())), m = gs.get(r.nextInt(gs.size()));
                    ResendForm f = get(() -> new ResendForm(ui, g, null, back -> p.did("x", back)));
                    act(() -> {
                        f.ways.buttons.get(ResendForm.Own.values()[r.nextInt(6)]).doClick(0);
                        f.choose(r.nextBoolean() || m == g ? null : m);
                        if (r.nextBoolean()) {
                            f.at.setText(r.nextBoolean() ? "$.id" : "");
                        }
                        f.save(false);
                    });
                }
                case 3 -> act(() -> {
                    some(r);
                    list().turn(way);
                });
                case 4 -> act(() -> {
                    some(r);
                    list().remove();
                });
                default -> {
                    if (r.nextInt(6) == 0) {
                        act(() -> list().clear());
                    }
                }
            }
            if (!before.equals(state())) {
                was.push(before);
            }
            if (r.nextInt(5) == 0 && !was.isEmpty()) {
                act(p::undo);
                assertEquals(was.pop(), state(), "step " + i);
            }
            while (was.size() > 20) {
                was.removeLast();
            }
            List<String> all = get(() -> {
                list().fill();
                return List.of(String.valueOf(ResendList.apis(e).size() + e.resends().rules().size()));
            });
            assertEquals(Math.min(10, Integer.parseInt(all.get(0))), shown().size());
        }
        while (!was.isEmpty()) {
            act(p::undo);
            assertEquals(was.pop(), state());
        }
    }

    private void some(Random r) {
        GroupTable t = list().table;
        t.table.clearSelection();
        t.pickAll(t.ids().stream().filter(x -> r.nextInt(3) == 0).toList());
    }

    // ------------------------------------------------------------------ the form of one API
    /**
     * Every way, one account or three, the ID used up or not, with and without a maker, an empty, a short and a full pool: the request the form shows
     * is the one the site gets.
     */
    @ParameterizedTest
    @CsvSource({"false,false,0", "false,false,1", "false,false,5", "false,true,0", "false,true,5", "true,false,0", "true,false,1", "true,false,5", "true,true,0", "true,true,5"})
    void whatIsShownIsWhatIsSent(boolean gone, boolean maker, int pool) throws Exception {
        ApiGroup g = cap("PUT", "/orders/78", "{\"id\":78,\"note\":\"x\"}", 200, "{\"id\":78}"), other = cap("DELETE", "/orders/78", "", 200, "{}");
        if (maker) {
            cap("POST", "/orders", "{\"note\":\"x\",\"code\":\"AB12\"}", 201, "{\"id\":60}");
            e.actionEngine().markConsumed("/orders", "60");
        }
        for (String id : e.actionEngine().pool().live("/orders", "")) {
            e.actionEngine().removeLiveId("/orders", id);
        }
        for (int i = 0; i < pool; i++) {
            e.actionEngine().addLiveId("/orders", String.valueOf(200 + i));
        }
        for (ApiGroup x : List.of(g, other)) {
            for (int n : new int[] {1, 3}) {
                for (ResendForm.Own o : ResendForm.Own.values()) {
                    IdPool.Moment before = e.actionEngine().pool().moment();
                    if (gone) {
                        e.actionEngine().markConsumed("/orders", "78");
                    } else {
                        e.actionEngine().restoreConsumed("78");
                    }
                    shop.has.clear();
                    shop.put("/orders", "78", "200", "201", "202", "203", "204");
                    shop.got.clear();
                    String at = x.method() + ", " + n + " accounts, " + o + ", gone " + gone + ", maker " + maker + ", pool " + pool;
                    List<RoleResult> rows = n == 1 ? List.of(x.origResult()) : List.copyOf(e.defaultTargets(x, true));
                    assertEquals(n, rows.size());
                    String had = x.path();
                    ResendForm f = form(x, rows, new ArrayList<>());
                    pick(f, o);
                    String[] said = f.out.getText().split("\n");
                    assertEquals(!f.out.getText().equals("Không gửi gì"), f.send.isEnabled(), at);
                    boolean makes = said.length == 2, sends = !said[0].equals("Không gửi gì");
                    act(() -> f.save(true));
                    if (!sends) {
                        e.replay(x, rows);                                        // the button says nothing would go out: nothing does
                    }
                    V70MultiRoleTeamTest.waitSends(e);
                    List<String> made = shop.got.stream().filter(s -> s.contains(" POST ")).toList(), got = shop.got.stream().filter(s -> !s.contains(" POST ")).toList();
                    if (!sends) {
                        assertEquals(List.of(), shop.got, at);
                    } else {
                        assertEquals(n, got.size(), at + shop.got);
                        assertEquals(makes ? n : 0, made.size(), at + shop.got);
                        if (makes) {
                            assertEquals("POST /orders", said[0], at);
                            assertTrue(made.stream().allMatch(s -> s.equals("crawl POST /orders")), at);
                            assertEquals(n, got.stream().map(s -> s.substring(s.indexOf(' '))).distinct().count(), at + ": each its own " + got);
                            assertTrue(got.stream().noneMatch(s -> s.endsWith("/78")), at + got);
                            assertTrue(said[1].startsWith(x.method() + " /orders/"), at);
                        } else {
                            assertEquals(said[0], got.get(0).substring(got.get(0).indexOf(' ') + 1), at + got);
                            boolean own = n > 1 && !said[0].endsWith("/78");
                            assertEquals(own ? Math.min(n, pool + 1) : 1, got.stream().map(s -> s.substring(s.indexOf(' '))).distinct().count(), at + got);
                            assertEquals(own && !f.ways.buttons.isEmpty() && pool + 1 < n, own && words(f, o).contains("Chỉ đủ cho " + (pool + 1) + " tài khoản"), at + words(f, o));
                        }
                    }
                    assertEquals(had, x.path(), at + ": the request that was captured stays");
                    e.actionEngine().pool().undo(before, e.actionEngine().pool().moment());
                    for (String id : e.actionEngine().pool().live("/orders", "")) {
                        if (!id.matches("20[0-4]") || Integer.parseInt(id) >= 200 + pool) {
                            e.actionEngine().removeLiveId("/orders", id);
                        }
                    }
                    for (int i = 0; i < pool; i++) {
                        e.actionEngine().addLiveId("/orders", String.valueOf(200 + i));
                    }
                }
            }
        }
    }

    /** The sentence beside a way; "as every API" tells which one that is. */
    private String words(ResendForm f, ResendForm.Own o) {
        try {
            return get(() -> {
                ResendForm.Own is = o.way == null ? ResendForm.Own.of(f.way()) : o;
                List<Component> l = List.of(f.ways.getComponents());
                int i = l.indexOf(f.ways.buttons.get(is));
                return ((themythofcrawl.ui.kit.WrappedText) l.get(i + 1)).getText();
            });
        } catch (Exception x) {
            throw new AssertionError(x);
        }
    }

    @Test
    void theMakerAndWhereItsAnswerNamesTheNewOne() throws Exception {
        shop.madeAnswer = "{\"state\":\"ok\",\"result\":{\"ref\":\"%s\"}}";
        shop.put("/orders", "78");
        ApiGroup del = cap("DELETE", "/orders/78", "", 200, "{}");
        ApiGroup pay = cap("POST", "/checkout", "{\"cart\":3}", 201, "{\"state\":\"ok\",\"result\":{\"ref\":\"91\",\"cart\":3}}");
        List<Runnable> back = new ArrayList<>();
        ResendForm f = form(del, List.of(del.origResult()), back);
        pick(f, ResendForm.Own.RECREATE);
        assertNull(f.used());
        assertTrue(words(f, ResendForm.Own.RECREATE).startsWith("Chưa có API tạo nào"), words(f, ResendForm.Own.RECREATE));
        assertFalse(f.at.getParent().getParent().isVisible(), "nothing to read from");
        act(() -> f.choose(pay));
        idle();
        assertTrue(f.at.getParent().getParent().isVisible());
        assertTrue(f.find.isVisible());
        assertTrue(f.read.getText().contains("không nói rõ ID mới"), f.read.getText());
        assertTrue(f.out.getText().endsWith("DELETE /orders/ID-MOI"), f.out.getText());

        List<String> says = get(() -> f.offers.stream().map(o -> o.expr() + "=" + o.value()).toList());
        assertTrue(says.contains("$.result.ref=91"), says.toString());
        act(() -> f.at.setText("$.result["));
        assertFalse(f.ok.isEnabled());
        assertFalse(f.send.isEnabled());
        act(() -> f.save(false));
        assertEquals("", pay.newIdAt(), "not with a mistake in it");
        act(() -> f.at.setText("$.result.none"));
        Thread.sleep(260);
        idle();
        assertTrue(f.ok.isEnabled());
        assertTrue(f.read.getText().contains("không có ID nào ở chỗ này"), f.read.getText());
        act(() -> f.at.setText("$.result.ref"));
        Thread.sleep(260);
        idle();
        assertEquals("Response đang lưu của API " + pay.gid() + " có ID mới là 91.", f.read.getText());
        assertEquals("POST /checkout\nDELETE /orders/91", f.out.getText());
        shop.put("/checkout");
        act(() -> f.save(false));
        assertEquals(1, back.size());
        assertEquals(pay, e.resends().maker(del));
        assertEquals("$.result.ref", pay.newIdAt());

        shop.has.get("/orders").add("101");
        e.replay(del, List.of(del.origResult()));
        V70MultiRoleTeamTest.waitSends(e);
        assertEquals(List.of("crawl POST /checkout", "crawl DELETE /orders/101"), shop.got);

        act(back.get(0));
        assertNull(e.resends().maker(del));
        assertEquals("", pay.newIdAt());
        assertNull(del.actionModeOverride());
    }

    @Test
    void theFormShowsWhatWasSaved() throws Exception {
        ApiGroup del = cap("DELETE", "/orders/78", "", 200, "{}"), post = cap("POST", "/orders", "{}", 201, "{\"id\":80}"), pay = cap("POST", "/checkout", "{}", 201, "{\"orderId\":91}");
        List<Runnable> back = new ArrayList<>();
        ResendForm f = form(del, null, back);
        assertEquals(ResendForm.Own.SAME, f.ways.picked());
        assertEquals(post, f.used(), "found by itself");
        assertFalse(f.find.isVisible());
        act(() -> f.save(false));
        assertEquals(List.of(), back, "nothing was changed");

        pick(f, ResendForm.Own.RECREATE);
        act(() -> f.choose(post));
        assertFalse(f.find.isVisible(), "the one it finds is not chosen by hand");
        act(() -> f.choose(pay));
        idle();
        assertEquals("Response đang lưu của API " + pay.gid() + " có ID mới là 91.", f.read.getText(), "of the kind that is needed");
        act(() -> f.save(false));
        ResendForm again = form(del, null, back);
        assertEquals(ResendForm.Own.RECREATE, again.ways.picked());
        assertEquals(pay, again.used());
        assertTrue(again.find.isVisible());
        act(() -> again.find.doClick(0));
        idle();
        assertEquals(post, again.used());
        assertEquals("Response đang lưu của API " + post.gid() + " có ID mới là 80.", again.read.getText());
        act(() -> again.save(false));
        assertEquals("", del.maker());
        act(back.get(1));
        assertEquals(pay, e.resends().chosen(del));
        act(back.get(0));
        assertNull(del.actionModeOverride());
    }

    @Test
    void anApiThatIsGoneMeanwhileIsNotWrittenTo() throws Exception {
        ApiGroup del = cap("DELETE", "/orders/78", "", 200, "{}");
        List<Runnable> back = new ArrayList<>();
        ResendForm f = form(del, null, back);
        pick(f, ResendForm.Own.AUTO);
        act(() -> e.removeSmart(List.of(del), ""));
        act(() -> f.save(true));
        V70MultiRoleTeamTest.waitSends(e);
        assertEquals(List.of(), back);
        assertEquals(List.of(), shop.got);
        assertEquals("API này không còn trên cây", ui.toastPane.lastMessage());
    }

    @Test
    void readingRequestsHaveNoWays() throws Exception {
        ApiGroup g = cap("GET", "/orders/78", "", 200, "{\"id\":78}");
        ResendForm f = form(g, null, null);
        assertTrue(words(f, ResendForm.Own.SAME).contains("luôn được gửi y nguyên") || f.ways.getComponent(1) instanceof themythofcrawl.ui.kit.WrappedText t && t.getText().contains("luôn được gửi y nguyên"));
        for (ResendForm.Own o : ResendForm.Own.values()) {
            pick(f, o);
            assertEquals("GET /orders/78", f.out.getText(), o.toString());
        }
    }

    // ------------------------------------------------------------------ the pool
    private List<String> rows(IdsForm f) throws Exception {
        return get(() -> f.table.ids().stream().map(x -> x.replace("\n", " ")).toList());
    }

    @Test
    void whatIsInThePool() throws Exception {
        cap("GET", "/orders", "", 200, "[{\"id\":78},{\"id\":79}]");
        ApiGroup del = cap("DELETE", "/orders/78", "", 200, "{}");
        cap("POST", "/users", "{\"name\":\"x\"}", 201, "{\"id\":5}");
        IdsForm f = ids(del);
        assertEquals(List.of("/orders 79", "/orders 78", "/users 5"), rows(f));
        assertEquals("/orders", f.kindOf.getEditor().getItem());
        assertEquals("3 ID", f.count.getText());
        act(() -> f.chips.get(IdsForm.State.GONE).doClick(0));
        assertEquals(List.of("/orders 78"), rows(f));
        assertEquals("1 trong 3 ID", f.count.getText());
        act(() -> f.chips.get(IdsForm.State.LIVE).doClick(0));
        assertEquals(List.of("/orders 79", "/users 5"), rows(f));
        act(() -> f.search.setText("tao moi"));
        assertEquals(List.of("/users 5"), rows(f));
        act(() -> f.search.setText("nowhere"));
        assertTrue(f.empty.isShowing() || f.empty.getParent().getParent().isVisible());
        act(f::unfilter);
        act(() -> f.kind("/users"));
        assertEquals(List.of("/users 5"), rows(f));
        assertEquals("/users", f.kindOf.getEditor().getItem());
        act(f::unfilter);
        assertEquals(3, rows(f).size());
        act(f::end);
    }

    @Test
    void marksAddsDeletesAndTakesEachBack() throws Exception {
        ApiGroup del = cap("DELETE", "/orders/78", "", 200, "{}");
        cap("GET", "/orders", "", 200, "[{\"id\":79},{\"id\":80}]");
        IdPool pool = e.actionEngine().pool();
        List<IdPool.Entry> was = pool.entries();
        IdsForm f = ids(del);
        act(() -> f.table.pick("/orders\n80"));
        assertEquals("Đánh dấu đã dùng", f.use.getText());
        act(() -> f.use.doClick(0));
        idle();
        assertTrue(e.actionEngine().isConsumed("/orders", "80"));
        assertEquals(List.of("79"), pool.live("/orders", null));
        assertEquals("Đánh dấu còn dùng được", f.use.getText(), "it is still picked");
        act(() -> f.use.doClick(0));
        idle();
        assertEquals(List.of("80", "79"), pool.live("/orders", null));

        act(() -> {
            f.ids.setText(" 90, 91;92  90 ");
            f.add();
        });
        idle();
        assertEquals(5, pool.count().ids(), "78 was only known as gone");
        assertEquals("", f.ids.getText());
        act(() -> {
            f.table.table.clearSelection();
            f.table.pickAll(List.of("/orders\n90", "/orders\n78"));
        });
        act(f::remove);
        idle();
        assertFalse(e.actionEngine().isConsumed("78"));
        assertEquals(List.of("92", "91", "80", "79"), pool.live("/orders", null));
        for (int i = 0; i < 4; i++) {
            assertTrue(f.undo.isEnabled());
            act(() -> f.undo.doClick(0));
            idle();
        }
        assertEquals(was, pool.entries());
        assertFalse(f.undo.isEnabled());
        act(f::end);
        act(f::undo);
    }

    @Test
    void whatIsMissingIsSaid() throws Exception {
        IdsForm f = ids(null);
        assertEquals("", f.kindOf.getEditor().getItem());
        act(f::add);
        assertTrue(f.count.getText().startsWith("Gõ hoặc dán ID"), f.count.getText());
        act(() -> {
            f.ids.setText("5");
            f.add();
        });
        assertTrue(f.count.getText().startsWith("Cho biết ID thuộc loại nào"), f.count.getText());
        assertEquals("5", f.ids.getText());
        act(() -> {
            f.kindOf.setSelectedItem("orders");
            f.add();
        });
        idle();
        assertEquals(List.of("orders 5"), rows(f));
        cap("DELETE", "/api/orders/4", "", 200, "{}");
        assertEquals(List.of("5"), e.actionEngine().live(e.actsOn(e.groups().get(0))), "a kind typed by hand is found for the path");
        act(f::end);
    }

    /** What the crawl adds comes by itself, with what is typed, picked and looked for left alone. */
    @Test
    void itFollowsTheCrawl() throws Exception {
        cap("GET", "/orders", "", 200, "[{\"id\":78},{\"id\":79}]");
        IdsForm f = ids(null);
        act(() -> {
            f.ids.setText("half ty");
            f.kindOf.getEditor().setItem("/ord");
            f.table.pick("/orders\n78");
        });
        cap("POST", "/users", "{\"a\":1}", 201, "{\"id\":5}");
        read(f);
        assertEquals(3, rows(f).size());
        assertEquals("half ty", f.ids.getText());
        assertEquals("/ord", f.kindOf.getEditor().getItem());
        assertEquals("/orders\n78", f.table.current());
        act(f::end);
    }

    /** A change here, then the crawl learns more, then back: only the change goes. */
    @Test
    void backLeavesWhatTheCrawlFoundSince() throws Exception {
        cap("GET", "/orders", "", 200, "[{\"id\":78},{\"id\":79}]");
        IdsForm f = ids(null);
        act(() -> f.table.pickAll(f.table.ids()));
        act(f::remove);
        idle();
        assertEquals(0, e.actionEngine().pool().count().ids());
        cap("POST", "/users", "{\"a\":1}", 201, "{\"id\":5}");
        act(f::end);
        assertEquals("Kho ID: đã xóa 2 ID", ui.toastPane.lastMessage());
        act(() -> ui.toastPane.triggerAction());
        assertEquals(3, e.actionEngine().pool().count().ids());
    }

    @Test
    void outAndInAgain() throws Exception {
        cap("GET", "/orders", "", 200, "[{\"id\":78},{\"id\":\"a,b\"},{\"id\":\"=1+1\"}]");
        cap("DELETE", "/orders/78", "", 200, "{}");
        IdPool pool = e.actionEngine().pool();
        IdsForm f = ids(null);
        String all = get(f::csv);
        act(() -> f.chips.get(IdsForm.State.GONE).doClick(0));
        assertEquals("resource,id,status\n/orders,78,consumed\n", get(f::csv), "what is shown");
        act(f::unfilter);
        act(() -> f.table.pickAll(f.table.ids()));
        act(f::remove);
        idle();
        assertEquals(new IdPool.Count(0, 0, 0), pool.count());
        act(() -> f.take(IdPool.read(all), "kho.csv"));
        idle();
        assertEquals(all, get(f::csv));
        act(() -> f.undo.doClick(0));
        idle();
        assertEquals(new IdPool.Count(0, 0, 0), pool.count());
        act(f::end);
    }

    @Test
    @Speed
    void fortyThousand() throws Exception {
        for (int i = 0; i < 40_000; i++) {
            e.actionEngine().addLiveId("/k" + i % 60, "id-" + i, IdPool.LISTED, "GET /k" + i % 60, 200);
        }
        IdsForm f = get(() -> new IdsForm(ui, null));
        long t = System.nanoTime();
        read(f);
        assertEquals(40_000, rows(f).size());
        act(() -> f.search.setText("id-399"));
        assertEquals(111, rows(f).size());
        act(() -> f.table.pickAll(f.table.ids()));
        act(f::flip);
        idle();
        act(f::unfilter);
        assertEquals("111", f.chips.get(IdsForm.State.GONE).count());
        assertTrue(System.nanoTime() - t < 12_000_000_000L, "took " + (System.nanoTime() - t) / 1_000_000 + " ms");
        assertTrue(get(() -> f.kinds().menu().getComponentCount()) < 16);
        act(f::end);
    }

    // ------------------------------------------------------------------ how it looks
    @Test
    void nothingLiesOverAnythingAtAnyWidth() throws Exception {
        ApiGroup del = cap("DELETE", "/orders/with/a/long/path/that/goes/on/78", "", 200, "{}");
        e.resends().set(List.of(del), ActionMode.AUTO_SMART);
        act(() -> list().branch(e.activeBranch().name(), Resend.LIVE_ID));
        for (int width : new int[] {420, 520, 640, 780, 960, 1200, 1600, 1920}) {
            for (int k = 0; k < 2; k++) {
                act(() -> {
                    p.panel.setSize(width, 900);
                    for (int i = 0; i < 4; i++) {
                        lay(p.panel);
                    }
                });
            }
            act(() -> {
                for (SettingRow r : p.rows()) {
                    if (r.of.kind == Setting.Kind.OWN && r.of.part == Setting.Part.SEND) {
                        apart(r.control, width + " px, " + r.of.name);
                    }
                }
            });
        }
    }

    private static void lay(java.awt.Container c) {
        c.invalidate();
        c.doLayout();
        for (Component x : c.getComponents()) {
            if (x instanceof java.awt.Container k) {
                lay(k);
            }
        }
    }

    private static void apart(java.awt.Container c, String at) {
        List<Component> on = new ArrayList<>();
        for (Component x : c.getComponents()) {
            if (x.isVisible()) {
                on.add(x);
                Rectangle b = x.getBounds();
                assertTrue(b.width > 0 && b.height > 0 && b.x >= -4 && b.y >= 0 && b.x + b.width <= c.getWidth() + 4 && b.y + b.height <= c.getHeight() + 1,
                        at + ": " + x.getClass().getSimpleName() + b + " outside " + c.getSize());
            }
        }
        for (Component x : on) {
            for (Component y : on) {
                assertTrue(x == y || !x.getBounds().intersects(y.getBounds()), at + ": " + x.getClass().getSimpleName() + x.getBounds() + " over " + y.getClass().getSimpleName() + y.getBounds());
            }
            if (x instanceof GateLines.Answers<?>) {
                apart((java.awt.Container) x, at);
            }
        }
    }
}
