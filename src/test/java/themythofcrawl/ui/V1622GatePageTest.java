package themythofcrawl.ui;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.awt.Component;
import java.awt.Rectangle;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Deque;
import java.util.List;
import java.util.Random;
import java.util.Set;

import javax.swing.JTextField;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import themythofcrawl.app.Engine;
import themythofcrawl.core.ActionEngine;
import themythofcrawl.core.ActionPolicyLedger;
import themythofcrawl.core.ProxyGate;
import themythofcrawl.model.ActionPolicy;
import themythofcrawl.model.ActionPolicy.PathMatchType;
import themythofcrawl.model.ActionPolicy.ProxyEffect;
import themythofcrawl.model.ActionPolicy.ScopeType;
import themythofcrawl.model.ActionPolicy.Stage;
import themythofcrawl.model.ApiGroup;
import themythofcrawl.model.Service;

/** V_16.22: Cài đặt > Chặn, its list of rules, the form of a rule, and the two tables that say what is held and why. */
class V1622GatePageTest {
    @TempDir
    Path dir;
    private ListWorld w;
    private Engine e;
    private MainPanel ui;
    private SettingsPage p;

    @BeforeEach
    void open() throws Exception {
        w = new ListWorld();
        w.open(dir);
        e = w.t.engine;
        ui = w.t.ui;
        p = ui.settings;
        act(() -> {
            ui.selectTab(p.panel);
            p.rare(true);
            p.go(Setting.Part.GATE);
        });
    }

    @AfterEach
    void close() throws Exception {
        act(ui::dispose);
        e.close();
    }

    private static void act(Runnable r) throws Exception {
        FakeTracking.edt(r::run);
    }

    private <T> T part(String key, Class<T> type) {
        return type.cast(p.row(key).control);
    }

    private GateLines.Strip strip() {
        return part(GateLines.ON, GateLines.Strip.class);
    }

    private GateLines.Wheres wheres() {
        return part(GateLines.WHERE, GateLines.Wheres.class);
    }

    private GateList list() {
        return part(GateList.KEY, GateList.class);
    }

    private GateLines.Trial trial() {
        return part(GateLines.TRY, GateLines.Trial.class);
    }

    private static ActionPolicy rule(String id, ScopeType s, List<String> branches, String host, PathMatchType how, String path, List<String> methods, ProxyEffect x) {
        return new ActionPolicy(id, "", "", true, 0, s, branches, true, host, how, path, null, methods, Stage.PROXY_GATE, x, ActionEngine.ActionMode.NONE, 200, null, null, "", 0, 0,
                "Cài đặt", 0, "", 0);
    }

    private static ActionPolicy path(String id, String path, ProxyEffect x, String... methods) {
        return rule(id, ScopeType.PATH_PATTERN, List.of(), "", PathMatchType.PREFIX, path, List.of(methods), x);
    }

    private List<String> ids() {
        return GateList.rules(e).stream().map(ActionPolicy::id).toList();
    }

    private void add(ActionPolicy... of) {
        for (int i = of.length - 1; i >= 0; i--) {
            ActionPolicy x = of[i];
            e.gate().change(r -> r.moveToTop(r.place(x).id()), "thử");
        }
        p.load();
    }

    /** What the Proxy really does with a request that comes now. */
    private ProxyEffect real(String method, String host, String path) {
        Engine.ProxyInterceptOutcome o = e.evaluateProxyIntercept(new Service(host, 443, true),
                (method + " " + path + " HTTP/1.1\r\nHost: " + host + "\r\n\r\n").getBytes(StandardCharsets.UTF_8), "https://" + host + path);
        return o == null || !o.shouldBlock() ? ProxyEffect.PASS_NONE : o.effect();
    }

    // ------------------------------------------------------------------ the strip
    @Test
    void theStripTurnsAllOnAndOffAndSaysSo() throws Exception {
        act(() -> {
            assertFalse(strip().on.isOn());
            assertEquals("Chặn đang tắt, mọi request đi thẳng tới site.", strip().says.text());
            strip().on.setOn(true, true);
            assertTrue(e.gate().on());
            assertEquals("Đang chặn POST, PUT, PATCH, DELETE tới mọi host, hỏi bạn trước khi gửi.", strip().says.text());
            assertEquals(ProxyEffect.INTERCEPT_WAIT, real("DELETE", ListWorld.SHOP.host(), "/api/x"));
            add(path("a", "/api/x", ProxyEffect.BLOCK_DROP, "DELETE"));
            assertTrue(strip().says.text().endsWith(", thêm 1 luật riêng."), strip().says.text());
            var passes = path("b", "/api/login", ProxyEffect.ALLOW_EXPLICIT, "POST");
            add(passes);
            assertTrue(strip().says.text().endsWith(", thêm 2 luật riêng."), "a rule that lets pass stands in the list as well: " + strip().says.text());
            e.gate().change(r -> r.bulkDelete(List.of(passes.id()), "thử"), "thử");
            p.load();
            assertTrue(e.gate().on());
            strip().on.setOn(false, true);
            assertEquals("Chặn đang tắt, mọi request đi thẳng tới site. 2 luật vẫn còn, bật lại là dùng tiếp.", strip().says.text());
            assertEquals(ProxyEffect.PASS_NONE, real("DELETE", ListWorld.SHOP.host(), "/api/x"));
            p.undo();
            assertTrue(e.gate().on());
            assertTrue(strip().on.isOn());
            assertEquals(ProxyEffect.BLOCK_DROP, real("DELETE", ListWorld.SHOP.host(), "/api/x"));
        });
    }

    /** One rule switched on by hand while all rest: the strip says that the others do not work. */
    @Test
    void someRestSomeWork() throws Exception {
        act(() -> {
            e.gate().turn(true);
            add(path("a", "/api/x", ProxyEffect.BLOCK_DROP, "DELETE"), path("b", "/api/y", ProxyEffect.HOLD_SPOOF, "DELETE"));
            e.gate().turn(false);
            p.load();
            list().table.pick("b");
            list().turn(list().picks(), true);
            assertTrue(e.gate().on());
            assertEquals("Đang chặn theo 1 luật riêng, thiết lập chung đang tắt. 2 luật vẫn đang nghỉ từ lúc tắt Chặn, bật từng luật ở dưới nếu cần.", strip().says.text());
            assertEquals(Boolean.FALSE, p.setting("gate_main").get.get());
            assertEquals(ProxyEffect.PASS_NONE, real("DELETE", ListWorld.SHOP.host(), "/api/x"));
            assertEquals(ProxyEffect.HOLD_SPOOF, real("DELETE", ListWorld.SHOP.host(), "/api/y"));
            p.keep(p.setting("gate_main"), true);
            assertEquals(ProxyEffect.INTERCEPT_WAIT, real("DELETE", ListWorld.SHOP.host(), "/api/x"), "the general setting works again, rule a rests");
            p.undo();
            p.undo();
            assertFalse(e.gate().on());
        });
    }

    @Test
    void theGeneralSettingCanRestWhileRulesWork() throws Exception {
        act(() -> {
            Setting main = p.setting("gate_main");
            assertEquals(Boolean.TRUE, main.get.get(), "with no rule it is the same switch");
            assertFalse(main.can.getAsBoolean());
            e.gate().turn(true);
            add(path("a", "/api/x", ProxyEffect.BLOCK_DROP, "DELETE"));
            assertTrue(main.can.getAsBoolean());
            p.keep(main, false);
            assertTrue(e.gate().on());
            assertEquals(ProxyEffect.PASS_NONE, real("POST", ListWorld.SHOP.host(), "/api/z"));
            assertEquals(ProxyEffect.BLOCK_DROP, real("DELETE", ListWorld.SHOP.host(), "/api/x"));
            e.gate().turn(false);
            assertEquals(Boolean.FALSE, main.get.get(), "stays as it was set");
            p.keep(main, true);
            assertFalse(e.gate().on(), "the gate stays off");
            e.gate().turn(true);
            assertEquals(ProxyEffect.INTERCEPT_WAIT, real("POST", ListWorld.SHOP.host(), "/api/z"));
        });
    }

    // ------------------------------------------------------------------ which requests
    @Test
    void aHostAndAPath() throws Exception {
        act(() -> {
            e.gate().turn(true);
            GateLines.Wheres x = wheres();
            x.scope.setSelectedItem(ProxyGate.Scope.HOST_PATH);
            assertTrue(x.missing().startsWith("Chưa lưu: "), x.missing());
            assertEquals(ProxyGate.Scope.ALL_HOSTS, e.proxyGate().scope(), "nothing is kept half done");
            ((JTextField) x.host.getEditor().getEditorComponent()).setText("https://Shop.Example.test:443/api/v1/orders?x=1");
            x.commit();
            assertEquals("", x.missing());
            assertEquals("shop.example.test", e.proxyGate().host());
            assertEquals("/api/v1/orders", e.proxyGate().path());
            assertEquals("/api/v1/orders", x.path.getText());
            assertEquals(ProxyEffect.INTERCEPT_WAIT, real("POST", "shop.example.test", "/api/v1/orders/5"));
            assertEquals(ProxyEffect.PASS_NONE, real("POST", "shop.example.test", "/api/v1/cart"));
            assertEquals(ProxyEffect.PASS_NONE, real("POST", "other.test", "/api/v1/orders/5"));
            x.path.setText("api/v1/cart");
            x.path.postActionEvent();
            assertEquals("/api/v1/cart", e.proxyGate().path());
            p.undo();
            assertEquals("/api/v1/orders", e.proxyGate().path());
            assertEquals("/api/v1/orders", x.path.getText());
            p.undo();
            assertEquals(ProxyGate.Scope.ALL_HOSTS, e.proxyGate().scope());
            assertEquals(ProxyGate.Scope.ALL_HOSTS, x.scope.getSelectedItem());
        });
    }

    @Test
    void whatIsNotCompleteIsForgottenWithTheWayOut() throws Exception {
        act(() -> {
            GateLines.Wheres x = wheres();
            x.scope.setSelectedItem(ProxyGate.Scope.BRANCH);
            assertTrue(x.missing().startsWith("Chưa lưu"), x.missing());
            p.go(Setting.Part.SEND);
            p.go(Setting.Part.GATE);
            assertEquals(ProxyGate.Scope.ALL_HOSTS, wheres().scope.getSelectedItem());
            assertEquals("", wheres().missing());
            assertEquals(0, p.undoable());
            assertEquals(0, e.actionPolicyLedger().size());
        });
    }

    /** The line was filled, then the gate was set elsewhere: leaving the page must not put the old host back. */
    @Test
    void leavingThePageNeverWritesWhatWasOnlyShown() throws Exception {
        act(() -> {
            p.keep(p.setting(GateLines.WHERE), new GateLines.Where(ProxyGate.Scope.HOST, "shop.example.test", "", ""));
            p.go(Setting.Part.SEND);
            e.setProxyGate(ProxyGate.Settings.defaults());
            p.go(Setting.Part.CATCH);
            assertEquals(ProxyGate.Scope.ALL_HOSTS, e.proxyGate().scope());
            p.go(Setting.Part.GATE);
            e.setProxyGate(new ProxyGate.Settings(true, ProxyGate.Scope.HOST, "other.test", "", "", Set.of("POST"), ProxyGate.Effect.DROP));
            wheres().commit();
            assertEquals("other.test", e.proxyGate().host());
            assertEquals("other.test", ((JTextField) wheres().host.getEditor().getEditorComponent()).getText());
        });
    }

    // ------------------------------------------------------------------ methods and what becomes of them
    @Test
    void methods() throws Exception {
        act(() -> {
            e.gate().turn(true);
            GateLines.Ticks t = part(GateLines.METHODS, GateLines.Methods.class).ticks;
            assertEquals(List.of("POST", "PUT", "PATCH", "DELETE"), t.picked());
            t.boxes.get("GET").doClick();
            assertEquals(ProxyEffect.INTERCEPT_WAIT, real("GET", ListWorld.SHOP.host(), "/api/a"));
            assertTrue(p.row(GateLines.METHODS).words.getText().startsWith("GET cũng bị giữ"), p.row(GateLines.METHODS).words.getText());
            t.changing.doClick();
            assertEquals(ProxyEffect.PASS_NONE, real("GET", ListWorld.SHOP.host(), "/api/a"));
            for (String m : List.of("POST", "PUT", "PATCH")) {
                t.boxes.get(m).doClick();
            }
            assertEquals(Set.of("DELETE"), Set.copyOf(e.proxyGate().methods()));
            t.boxes.get("DELETE").doClick();
            assertEquals(List.of("DELETE"), t.picked(), "none at all would be read as every one");
            assertEquals(Set.of("DELETE"), Set.copyOf(e.proxyGate().methods()));
            t.every.doClick();
            assertEquals(ProxyEffect.INTERCEPT_WAIT, real("OPTIONS", ListWorld.SHOP.host(), "/api/a"));
            while (p.undoable() > 0) {
                p.undo();
            }
            assertEquals(List.of("POST", "PUT", "PATCH", "DELETE"), t.picked());
        });
    }

    @Test
    void whatBecomesOfThem() throws Exception {
        act(() -> {
            e.gate().turn(true);
            var a = part(GateLines.EFFECT, GateLines.Effects.class).answers;
            for (ProxyGate.Effect x : List.of(ProxyGate.Effect.DROP, ProxyGate.Effect.FAKE_200, ProxyGate.Effect.ASK)) {
                a.buttons.get(x).doClick();
                assertEquals(x.effect, real("POST", ListWorld.SHOP.host(), "/api/a"));
                assertEquals(x, a.picked());
            }
            p.undo();
            assertEquals(ProxyGate.Effect.FAKE_200, a.picked());
        });
    }

    // ------------------------------------------------------------------ the rules
    @Test
    void theListInItsOrder() throws Exception {
        act(() -> {
            e.gate().turn(true);
            add(path("a", "/a", ProxyEffect.ALLOW_EXPLICIT, "POST"), path("b", "/b", ProxyEffect.HOLD_SPOOF, "POST"), path("c", "/c", ProxyEffect.BLOCK_DROP, "POST"));
            assertEquals(List.of("a", "b", "c"), list().table.ids());
            GateList l = list();
            l.table.pick("a");
            l.move(1);
            assertEquals(List.of("b", "a", "c"), ids());
            assertEquals(List.of("a"), l.table.pickedIds(), "what was picked stays picked");
            l.move(1);
            l.move(1);
            assertEquals(List.of("b", "c", "a"), ids(), "the end is the end");
            l.move(-1);
            assertEquals(List.of("b", "a", "c"), ids());
            l.put(List.of("c"), "b");
            assertEquals(List.of("c", "b", "a"), ids());
            l.put(List.of("c", "b"), null);
            assertEquals(List.of("a", "c", "b"), ids());
            l.put(List.of("a"), "a");
            assertEquals(List.of("a", "c", "b"), ids(), "before itself is where it is");
            int n = p.undoable();
            l.put(List.of("a"), "c");
            assertEquals(n, p.undoable(), "nothing moved, nothing to take back");
            while (p.undoable() > 0) {
                p.undo();
            }
            assertEquals(List.of("a", "b", "c"), ids());
        });
    }

    @Test
    void offCopyDeleteAndBack() throws Exception {
        act(() -> {
            e.gate().turn(true);
            add(path("a", "/a", ProxyEffect.HOLD_SPOOF, "POST"), path("b", "/b", ProxyEffect.HOLD_SPOOF, "POST"));
            GateList l = list();
            l.table.pickAll(List.of("a", "b"));
            l.turn(l.picks(), false);
            assertEquals(ProxyEffect.INTERCEPT_WAIT, real("POST", ListWorld.SHOP.host(), "/a"));
            l.turn(l.picks(), true);
            assertEquals(ProxyEffect.HOLD_SPOOF, real("POST", ListWorld.SHOP.host(), "/a"));
            l.table.table.clearSelection();
            l.table.pick("a");
            l.copy();
            assertEquals(3, ids().size());
            assertEquals(1, l.table.pickedIds().size());
            assertNotEquals("a", l.table.pickedIds().get(0));
            l.remove();
            assertEquals(List.of("a", "b"), ids());
            l.table.pick("a");
            l.table.pickAll(List.of("a", "b"));
            l.remove();
            assertEquals(List.of(), ids());
            assertFalse(l.table.table.getParent().getParent().isVisible(), "an empty table is no table");
            p.undo();
            assertEquals(List.of("a", "b"), ids());
            assertEquals(ProxyEffect.HOLD_SPOOF, real("POST", ListWorld.SHOP.host(), "/b"));
        });
    }

    @Test
    void manyRulesShowTenAndAllOfThemCanBeFound() throws Exception {
        act(() -> {
            ActionPolicy[] l = new ActionPolicy[37];
            for (int i = 0; i < l.length; i++) {
                l[i] = path("r" + i, "/api/dat-hang/" + i + "/x", ProxyEffect.HOLD_SPOOF, "POST");
            }
            add(l);
            assertEquals(10, list().table.ids().size());
            assertEquals("Hiện cả 37 luật", list().rest.getText());
            list().search.setText("DAT-HANG/3");
            assertEquals(List.of("r3", "r30", "r31", "r32", "r33", "r34", "r35", "r36"), list().table.ids());
            list().search.setText("không có gì");
            assertEquals(List.of(), list().table.ids());
            assertEquals("Không có luật nào khớp với chữ đang tìm.", list().about.getText());
            list().search.setText("");
            assertEquals(10, list().table.ids().size());
            list().pick("r25");
            assertEquals(37, list().table.ids().size());
            assertEquals(List.of("r25"), list().table.pickedIds());
            assertEquals(26, GateList.number(e, "r25"));
        });
    }

    @Test
    void readyRulesTwiceAreThereOnce() throws Exception {
        act(() -> {
            for (int round = 0; round < 2; round++) {
                for (ActionPolicyLedger.Preset x : ActionPolicyLedger.Preset.values()) {
                    list().change("mẫu", r -> r.applyPreset(x));
                }
            }
            assertEquals(4, ids().size());
            assertEquals(ProxyEffect.PASS_NONE, real("POST", ListWorld.SHOP.host(), "/api/auth/login"));
            assertEquals(ProxyEffect.PASS_NONE, real("GET", ListWorld.SHOP.host(), "/api/a"));
            assertEquals(ProxyEffect.HOLD_SPOOF, real("DELETE", ListWorld.SHOP.host(), "/api/a/5"));
            assertEquals(ProxyEffect.INTERCEPT_WAIT, real("POST", ListWorld.SHOP.host(), "/api/a"));
        });
    }

    @Test
    void rulesFromAFile() throws Exception {
        act(() -> {
            e.gate().turn(true);
            add(path("a", "/a", ProxyEffect.HOLD_SPOOF, "POST"), path("b", "/b", ProxyEffect.HOLD_SPOOF, "POST"));
            String file = e.actionPolicyLedger().exportJson(List.of());
            list().change("xóa", r -> r.bulkDelete(List.of("a"), ""));
            e.setProxyGate(new ProxyGate.Settings(true, ProxyGate.Scope.HOST, "mine.test", "", "", Set.of("POST"), ProxyGate.Effect.DROP));
            add(path("c", "/c", ProxyEffect.BLOCK_DROP, "POST"));
            List<ActionPolicy> got = ActionPolicy.listFromJson(file);
            assertEquals(3, got.size());
            list().take(got, false);
            assertEquals(Set.of("a", "b", "c"), Set.copyOf(ids()));
            assertEquals("mine.test", e.proxyGate().host(), "the general setting is mine");
            p.undo();
            assertEquals(Set.of("b", "c"), Set.copyOf(ids()));
            list().take(got, true);
            assertEquals(List.of("a", "b"), ids());
            assertEquals(ProxyGate.Scope.ALL_HOSTS, e.proxyGate().scope(), "all of it is as in the file");
            p.undo();
            assertEquals(Set.of("b", "c"), Set.copyOf(ids()));
            assertEquals("mine.test", e.proxyGate().host());
        });
    }

    /** Very hard: any mix of what the list can do; the order that is shown is the order that is asked, and every step can be taken back. */
    @ParameterizedTest
    @ValueSource(ints = {1, 2, 3, 4})
    void anyMixOfWhatTheListCanDo(int part) throws Exception {
        for (int seed = part * 100; seed < part * 100 + Integer.getInteger("seeds", 12); seed++) {
            Random r = new Random(seed);
            int no = seed;
            act(() -> {
                p.load();
                int bottom = p.undoable();
                String first = said();
                Deque<String> was = new ArrayDeque<>();
                for (int i = 0; i < 40; i++) {
                    List<String> ids = new ArrayList<>(ids());
                    String before = said();
                    int steps = p.undoable();
                    list().table.table.clearSelection();
                    Collections.shuffle(ids, r);
                    List<String> some = ids.subList(0, Math.min(ids.size(), r.nextInt(3)));
                    list().table.pickAll(some);
                    switch (r.nextInt(9)) {
                        case 0, 1, 2 -> {
                            ActionPolicy x = path("k" + r.nextInt(9), "/p" + r.nextInt(4), ProxyEffect.values()[r.nextInt(5)], r.nextBoolean() ? "POST" : "DELETE");
                            list().change("thêm", l -> l.place(x));
                        }
                        case 3 -> list().turn(list().picks(), r.nextBoolean());
                        case 4 -> list().remove();
                        case 5 -> list().move(r.nextBoolean() ? 1 : -1);
                        case 6 -> list().put(some, ids.isEmpty() || r.nextInt(3) == 0 ? null : ids.get(r.nextInt(ids.size())));
                        case 7 -> p.keep(p.setting(GateLines.ON), r.nextBoolean());
                        default -> {
                            if (some.size() == 1) {
                                list().edited(some.get(0), path(r.nextBoolean() ? some.get(0) : "k" + r.nextInt(9), "/q", ProxyEffect.HOLD_SPOOF, "POST"));
                            }
                        }
                    }
                    assertEquals(ids(), list().table.ids(), "seed " + no);
                    assertEquals(new java.util.HashSet<>(ids()).size(), ids().size(), "a number is there once, seed " + no);
                    if (p.undoable() > steps) {
                        was.push(before);
                    } else {
                        assertEquals(before, said(), "changed without a step back, seed " + no + ", " + i);
                    }
                    if (r.nextInt(5) == 0 && !was.isEmpty()) {
                        p.undo();
                        assertEquals(was.pop(), said(), "seed " + no + ", " + i);
                    }
                }
                while (p.undoable() > bottom) {
                    p.undo();
                    assertEquals(was.pop(), said(), "seed " + no);
                }
                assertEquals(first, said());
            });
        }
    }

    private String said() {
        StringBuilder b = new StringBuilder();
        e.actionPolicyLedger().all().forEach(x -> b.append(x.id()).append(x.enabled()).append(x.paused()).append(x.pathPattern()).append(x.methods()).append(x.proxyEffect()).append('\n'));
        return b.toString();
    }

    // ------------------------------------------------------------------ the form of a rule
    private GateRuleForm form(ActionPolicy was, ActionPolicy[] got) {
        return new GateRuleForm(ui, was, x -> got[0] = x);
    }

    @Test
    void aNewRuleOfEveryKind() throws Exception {
        act(() -> {
            ActionPolicy[] got = {null};
            GateRuleForm f = form(null, got);
            f.save();
            assertEquals(ScopeType.METHOD_MATRIX, got[0].scopeType());
            assertEquals(ProxyEffect.INTERCEPT_WAIT, got[0].proxyEffect());
            f = form(null, got);
            f.methods.every.doClick();
            f.save();
            assertEquals(ScopeType.GLOBAL, got[0].scopeType());
            assertEquals(Set.of(), got[0].methods());

            f = form(null, got);
            f.where.setSelectedIndex(GateRuleForm.BRANCH, true);
            f.save();
            assertEquals(Set.of(e.activeBranch().name()), got[0].targetBranches(), "the branch being crawled is the likely one");
            f.addBranch(ListWorld.CART);
            f.addBranch(ListWorld.CART);
            f.save();
            assertEquals(2, got[0].targetBranches().size());

            f = form(null, got);
            f.where.setSelectedIndex(GateRuleForm.PATH, true);
            assertEquals("Nhập host hoặc đường dẫn, hoặc chọn Mọi request", f.missing());
            assertFalse(f.ok.isEnabled());
            got[0] = null;
            f.save();
            assertEquals(null, got[0]);
            f.path.setText("https://shop.example.test/api/v1/orders/{id}/pay");
            f.how.setSelectedItem(PathMatchType.TEMPLATE);
            f.save();
            assertEquals("/api/v1/orders/{id}/pay", got[0].pathPattern());
            assertEquals(Set.of(), got[0].targetBranches(), "the guessed branch does not come along");
            f.how.setSelectedItem(PathMatchType.REGEX);
            f.path.setText("(");
            assertTrue(f.missing().startsWith("Regex "), f.missing());
            f.path.setText("");
            ((JTextField) f.host.getEditor().getEditorComponent()).setText("a b");
            assertEquals("Host không có dấu cách", f.missing());

            f = form(null, got);
            f.where.setSelectedIndex(GateRuleForm.API, true);
            assertEquals("Chọn API cho luật", f.missing());
            ApiGroup g = e.groups().get(3);
            f.choose(g);
            f.does.buttons.get(ProxyEffect.HOLD_SPOOF).doClick();
            f.save();
            ActionPolicy one = got[0];
            list().change("thêm", r -> r.place(one));
            assertEquals(ProxyEffect.HOLD_SPOOF, real(g.method(), g.host(), g.path()));
            assertEquals(one.id(), e.gate().of(g).id(), "the menu of the API knows it");
            e.gate().api(g, ProxyEffect.BLOCK_DROP);
            assertEquals(1, ids().size(), "and changes it, no second one");
        });
    }

    /** Hard: opened and kept without a change, a rule is what it was, whatever it is. */
    @Test
    void aRuleThatIsOnlyLookedAtStaysAsItIs() throws Exception {
        Random r = new Random(3);
        act(() -> {
            ActionPolicy[] got = {null};
            for (int i = 0; i < 400; i++) {
                ScopeType s = ScopeType.values()[r.nextInt(ScopeType.values().length)];
                ProxyEffect x = ProxyEffect.values()[r.nextInt(5)];
                List<String> ms = r.nextInt(4) == 0 ? List.of() : r.nextBoolean() ? List.of("POST") : List.of("DELETE", "PUT");
                String host = r.nextInt(3) == 0 ? "" : r.nextBoolean() ? "shop.example.test" : "*.shop.test", at = r.nextInt(4) == 0 && s != ScopeType.API_EXACT ? "" : "/api/v1/orders/{id}";
                List<String> br = s == ScopeType.BRANCH || r.nextInt(5) == 0 ? List.of(ListWorld.CART) : List.of();
                PathMatchType how = PathMatchType.values()[r.nextInt(6)];
                at = how == PathMatchType.REGEX && !at.isEmpty() ? "/api/v1/orders/[^/]+" : at;
                ActionPolicy was = new ActionPolicy("x" + i, r.nextBoolean() ? "" : "Tên " + i, "ghi chú", r.nextBoolean(), 0, s, br, r.nextBoolean(), host, how, at,
                        s == ScopeType.API_EXACT ? 3 : null, ms, r.nextBoolean() ? Stage.PROXY_GATE : Stage.BOTH, x, ActionEngine.ActionMode.values()[r.nextInt(3)], 202, "{}", null, "", 5, 6, "Menu", 7, "hit", 8);
                form(was, got).save();
                ActionPolicy now = got[0];
                for (String m : List.of("GET", "POST", "DELETE")) {
                    for (String h : List.of("shop.example.test", "a.shop.test")) {
                        for (String u : List.of("/api/v1/orders/5", "/api/v1/orders", "/x")) {
                            for (String b : List.of(ListWorld.CART, ListWorld.ORDER)) {
                                ActionPolicy.Known k = e.actionPolicyLedger().known(h, u);
                                assertEquals(was.matches(b, h, m, u, null, k), now.matches(b, h, m, u, null, k), () -> was.toMap() + "\n" + now.toMap());
                            }
                        }
                    }
                }
                assertEquals(was.proxyEffect().isBlock(), now.proxyEffect().isBlock());
                assertEquals(was.replayMode(), now.replayMode());
                assertEquals(was.stage(), now.stage());
                assertEquals(was.enabled(), now.enabled());
                assertEquals(was.rawName(), now.rawName());
                assertEquals(was.spoofStatus(), now.spoofStatus());
                assertEquals(was.id(), now.id());
            }
        });
    }

    /** The rule of an API made into one for a path must not be overwritten by the menu of that API later. */
    @Test
    void aRuleThatBecomesSomethingElseGetsAnotherNumber() throws Exception {
        act(() -> {
            ApiGroup g = e.groups().get(3);
            e.gate().api(g, ProxyEffect.HOLD_SPOOF);
            String was = ids().get(0);
            ActionPolicy[] got = {null};
            GateRuleForm f = form(GateList.rules(e).get(0), got);
            f.where.setSelectedIndex(GateRuleForm.PATH, true);
            f.save();
            assertNotEquals(was, got[0].id());
            list().edited(was, got[0]);
            assertEquals(1, ids().size());
            e.gate().api(g, ProxyEffect.ALLOW_EXPLICIT);
            assertEquals(2, ids().size());
            for (ActionPolicyLedger.Preset x : ActionPolicyLedger.Preset.values()) {
                ActionPolicy[] made = {null};
                list().change("mẫu", r -> made[0] = r.applyPreset(x));
                f = form(e.actionPolicyLedger().findById(x.id), got);
                f.save();
                assertEquals(x.id, got[0].id(), "only looked at");
                f.name.setText("Của tôi");
                f.does.buttons.get(ProxyEffect.BLOCK_DROP).doClick();
                f.save();
                assertNotEquals(x.id, got[0].id());
            }
        });
    }

    @Test
    void theFormReadsTheRuleBack() throws Exception {
        GateRuleForm[] f = {null};
        act(() -> {
            f[0] = form(null, new ActionPolicy[1]);
            f[0].where.setSelectedIndex(GateRuleForm.PATH, true);
            f[0].path.setText("/api/v1/cart");
            f[0].how.setSelectedItem(PathMatchType.PREFIX);
        });
        for (int i = 0; i < 100 && !f[0].reads.text().contains("Khớp"); i++) {
            Thread.sleep(20);
            w.idle();
        }
        act(() -> assertEquals("POST, PUT, PATCH, DELETE tới /api/v1/cart/...: hỏi tôi trước. Khớp 2 API đã bắt.", f[0].reads.text()));
    }

    // ------------------------------------------------------------------ trying
    @Test
    void oneRequestIsTriedInWords() throws Exception {
        act(() -> {
            GateLines.Trial t = trial();
            t.method.setSelectedItem("DELETE");
            t.path.setText("/api/v1/cart/items/9");
            t.look();
            assertEquals("Sẽ đi thẳng tới site vì Chặn đang tắt.", t.says.text());
            e.gate().turn(true);
            t.look();
            assertEquals("Sẽ đứng lại hỏi bạn trước vì khớp thiết lập chung.", t.says.text());
            add(rule("a", ScopeType.BRANCH, List.of(ListWorld.CART), "", PathMatchType.WILDCARD, "", List.of("DELETE"), ProxyEffect.HOLD_SPOOF));
            t.at(ListWorld.CART);
            assertEquals("Sẽ bị giữ lại, trình duyệt nhận 200 giả vì khớp luật 1.", t.says.text());
            t.at(ListWorld.ORDER);
            assertEquals("Sẽ đứng lại hỏi bạn trước vì khớp thiết lập chung.", t.says.text());
            t.method.setSelectedItem("GET");
            assertEquals("Sẽ đi thẳng tới site, không luật nào khớp.", t.says.text());
            t.path.setText("https://a.test/x?y=1");
            assertEquals(List.of("a.test", "/x?y=1"), List.of(GateLines.Trial.parts(t.path.getText(), e)));
            assertEquals(List.of("a.test", "/"), List.of(GateLines.Trial.parts("a.test", e)));
            assertEquals(List.of("shop.example.test", "/x"), List.of(GateLines.Trial.parts(" /x ", e)));
        });
    }

    /** Hard: what the page and the table say is what the Proxy does, for any rules and any narrowing. */
    @ParameterizedTest
    @ValueSource(ints = {1, 2, 3})
    void whatIsSaidIsWhatIsDone(int part) throws Exception {
        Random r = new Random(part);
        int[] held = {0};
        act(() -> {
            GateTryForm f = new GateTryForm(ui);
            for (int round = 0; round < 60; round++) {
                e.gate().change(l -> l.put(List.of()), "x");
                e.setProxyGate(new ProxyGate.Settings(r.nextInt(4) > 0, ProxyGate.Scope.ALL_HOSTS, "", "", "", Set.of("POST", "DELETE", r.nextBoolean() ? "GET" : "PUT"),
                        ProxyGate.Effect.values()[r.nextInt(3)]));
                for (int i = r.nextInt(5); i > 0; i--) {
                    ActionPolicy x = r.nextBoolean() ? path("p" + i, List.of("/api/v1/cart", "/api/v1/orders", "/api").get(r.nextInt(3)), ProxyEffect.values()[r.nextInt(5)], "GET", "DELETE")
                            : rule("b" + i, ScopeType.BRANCH, List.of(List.of(ListWorld.CART, ListWorld.ORDER, "Cửa hàng").get(r.nextInt(3))), "", PathMatchType.WILDCARD, "", List.of(), ProxyEffect.values()[r.nextInt(5)]);
                    e.gate().change(l -> l.place(x), "x");
                }
                String exclude = List.of("", "", "/api/v1/cart", "shop.example.test/api/v1/orders", "*.test").get(r.nextInt(5));
                ui.update(c -> c.gateExclude = exclude);
                List<ApiGroup> all = e.groups();
                List<GateBoard.Row> rows = f.look(all);
                assertEquals(all.size(), rows.size());
                for (int i = 0; i < all.size(); i++) {
                    ApiGroup g = all.get(i);
                    e.setDestination(g.branch());
                    ProxyEffect does = real(g.method(), g.host(), g.path());
                    assertEquals(GateBoard.Kind.of(does), rows.get(i).kind(), g.method() + g.path() + " trừ " + exclude + "\n" + said());
                    trial().method.setSelectedItem(g.method());
                    trial().path.setText(g.host() + g.path());
                    trial().at(null);
                    String says = trial().says.text();
                    assertTrue(says.startsWith(switch (does) {
                        case INTERCEPT_WAIT -> "Sẽ đứng lại hỏi";
                        case HOLD_SPOOF -> "Sẽ bị giữ lại";
                        case BLOCK_DROP -> "Sẽ bị cắt kết nối";
                        default -> "Sẽ đi thẳng tới site";
                    }), says + " " + does);
                    held[0] += does.isBlock() ? 1 : 0;
                }
            }
        });
        assertTrue(held[0] > 100, "the test means something: " + held[0]);
    }

    @Test
    void aRuleForWhatIsPickedInTheTable() throws Exception {
        GateTryForm[] f = {null};
        act(() -> {
            e.gate().turn(true);
            f[0] = new GateTryForm(ui);
            f[0].follow();
        });
        w.idle();
        act(() -> {
            assertEquals(11, f[0].table.ids().size());
            assertEquals("11 API", f[0].count.getText());
            f[0].table.pickAll(List.of("4", "5"));
            assertEquals("Từ nay (2)", f[0].now.getText());
            f[0].apply(ProxyEffect.BLOCK_DROP);
        });
        w.idle();
        act(() -> {
            assertEquals(2, ids().size());
            ApiGroup g = e.group(5);
            assertEquals(ProxyEffect.BLOCK_DROP, real(g.method(), g.host(), g.path()));
            f[0].kind(GateBoard.Kind.CUT);
            assertEquals(List.of("4", "5"), f[0].table.ids());
            f[0].search.setText("cart/items/7");
            assertEquals(List.of("5"), f[0].table.ids());
            f[0].search.setText("không có");
            assertTrue(f[0].unfilter.isVisible());
            f[0].unfilter();
            assertEquals(11, f[0].table.ids().size());
            f[0].undo();
            assertEquals(0, ids().size());
            assertFalse(f[0].undo.isEnabled());
            f[0].table.table.clearSelection();
            assertFalse(f[0].now.isEnabled());
            f[0].in(ListWorld.CART);
        });
        w.idle();
        act(() -> {
            assertEquals(List.of("3", "4", "5"), f[0].table.ids());
            f[0].end();
        });
    }

    @Test
    void theLog() throws Exception {
        act(() -> {
            GateLogForm f = new GateLogForm(ui);
            f.read();
            assertFalse(f.clear.isEnabled());
            e.gate().turn(true);
            e.setProxyGate(new ProxyGate.Settings(true, ProxyGate.Scope.ALL_HOSTS, "", "", "", Set.of("DELETE"), ProxyGate.Effect.DROP));
            real("DELETE", ListWorld.SHOP.host(), "/api/v1/cart/items/5");
            real("POST", ListWorld.SHOP.host(), "/api/v1/cart/items");
            f.read();
            assertEquals(2, f.table.ids().size(), "what changes data is noted even when it goes through");
            f.kind(GateBoard.Kind.CUT);
            assertEquals(1, f.table.ids().size());
            f.table.pickAll(f.table.ids());
            f.apply(ProxyEffect.ALLOW_EXPLICIT);
            assertEquals(ProxyEffect.PASS_NONE, real("DELETE", ListWorld.SHOP.host(), "/api/v1/cart/items/7777"), "every item, not only number 5");
            assertEquals(ProxyEffect.BLOCK_DROP, real("DELETE", ListWorld.SHOP.host(), "/api/v1/cart"));
            f.undo();
            assertEquals(ProxyEffect.BLOCK_DROP, real("DELETE", ListWorld.SHOP.host(), "/api/v1/cart/items/7777"));
            f.clear.doClick();
            assertEquals(0, f.table.ids().size());
        });
    }

    // ------------------------------------------------------------------ how it looks
    @Test
    void nothingLiesOverAnythingAtAnyWidth() throws Exception {
        act(() -> {
            e.gate().turn(true);
            add(path("a", "/api/v1/orders/with/a/long/path/that/goes/on", ProxyEffect.BLOCK_DROP, "POST", "PUT", "PATCH", "DELETE"));
            wheres().scope.setSelectedItem(ProxyGate.Scope.HOST_PATH);
        });
        for (int width : new int[] {420, 520, 640, 780, 960, 1200, 1600, 1920}) {
            act(() -> {
                p.panel.setSize(width, 900);
                for (int i = 0; i < 4; i++) {
                    lay(p.panel);
                }
            });
            act(() -> {
                for (int i = 0; i < 2; i++) {
                    lay(p.panel);
                }
                for (SettingRow r : p.rows()) {
                    if (r.of.kind == Setting.Kind.OWN) {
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
                assertNotNull(b);
                assertTrue(b.width > 0 && b.height > 0 && b.x >= -4 && b.y >= 0 && b.x + b.width <= c.getWidth() + 4 && b.y + b.height <= c.getHeight() + 1,
                        at + ": " + x.getClass().getSimpleName() + b + " outside " + c.getSize());
            }
        }
        for (Component x : on) {
            for (Component y : on) {
                assertTrue(x == y || !x.getBounds().intersects(y.getBounds()), at + ": " + x.getClass().getSimpleName() + x.getBounds() + " over " + y.getClass().getSimpleName() + y.getBounds());
            }
            if (x instanceof GateLines.Ticks || x instanceof GateLines.Answers<?>) {
                apart((java.awt.Container) x, at);
            }
        }
    }
}
