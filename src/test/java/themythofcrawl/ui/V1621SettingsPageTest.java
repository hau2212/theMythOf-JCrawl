package themythofcrawl.ui;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.awt.Component;
import java.awt.Dimension;
import java.awt.Rectangle;
import java.awt.event.ActionEvent;
import java.awt.event.KeyEvent;
import java.awt.image.BufferedImage;
import java.nio.file.Path;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.Set;

import javax.swing.JComboBox;
import javax.swing.JComponent;
import javax.swing.JTextField;
import javax.swing.KeyStroke;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import themythofcrawl.Speed;
import themythofcrawl.app.Engine;
import themythofcrawl.app.Prefs;
import themythofcrawl.core.ProxyGate;
import themythofcrawl.core.ActivityLog;
import themythofcrawl.core.Config;
import themythofcrawl.core.ConfigWords;
import themythofcrawl.core.Json;
import themythofcrawl.model.ApiGroup;
import themythofcrawl.rolereq.RoleRules;
import themythofcrawl.store.Workspaces;
import themythofcrawl.ui.kit.ModernToggleSwitch;
import themythofcrawl.ui.theme.FontManager;
import themythofcrawl.ui.theme.Theme;

/** V_16.21 (S12): the page Cài đặt. Every setting is there once, is kept at once, can be taken back, and nothing is cut. */
class V1621SettingsPageTest {
    @TempDir
    Path dir;

    /** Not on the page, and where they are instead. */
    private static final Map<String, String> ELSEWHERE = Map.of("capture_enabled", "thanh trên: Bắt", "auto_send", "thanh trên: Gửi vai trò",
            "hold_action_at_proxy", "Cài đặt > Chặn > Luật riêng", "copy_stt_chosen", "không phải tùy chọn",
            "tree_row", "nút Hiển thị", "tree_indent", "nút Hiển thị", "tree_gap", "nút Hiển thị",
            "tree_api_row", "V_16.23: API không còn nằm trong danh sách nhánh");
    private static final Set<String> PACE = Set.of("send_delay_ms", "send_jitter_pct", "host_concurrency");

    @AfterEach
    void usualFont() {
        Theme.setFontScaleMultiplier(1f);
        themythofcrawl.ui.kit.ToastPane.setAnimationsEnabled(true);
        UiDisplayMode.set(UiDisplayMode.ICON_AND_TEXT);
        FontManager.setUiChoice(FontManager.UiFontChoice.BE_VIETNAM_PRO);
        FontManager.setMonoChoice(FontManager.MonoFontChoice.JETBRAINS_MONO);
        Theme.clearCache();
    }

    /** A small engine with the whole panel over it. */
    static final class World implements AutoCloseable {
        final V1621RoleTokenTest.Site site = new V1621RoleTokenTest.Site();
        final Prefs prefs;
        final Engine e;
        MainPanel ui;
        SettingsPage p;

        World(Path dir, String... paths) throws Exception {
            this(dir, Prefs.memory(), paths);
        }

        World(Path dir, Prefs prefs, String... paths) throws Exception {
            this.prefs = prefs;
            e = new Engine(site, prefs, RoleRules.INSTANCE);
            e.open(new themythofcrawl.app.MemoryStorage());
            if (paths.length > 0) {
                Config c = e.config().copy(), was = e.config().copy();
                c.captureEnabled = true;
                c.confirmNewApis = false;
                c.ignoreStatic = false;
                c.apiRegexEnabled = false;
                e.applyConfig(c);
                for (String x : paths) {
                    e.process(V70MultiRoleTeamTest.msg("GET", x, "CRAWL"), "Proxy", true, e.activeBranch().id());
                }
                e.applyConfig(was);
            }
            Workspaces ws = new Workspaces(Prefs.memory(), Prefs.memory(), dir.resolve("x.jar").toString());
            ws.setRoot(dir);
            act(() -> {
                ui = new MainPanel(e, ws, new UiSmokeTest.HeadlessHost(), "settings");
                p = ui.settings;
                ui.selectTab(p.panel);
                p.load();
            });
        }

        void act(Runnable r) throws Exception {
            FakeTracking.edt(r::run);
        }

        Map<String, Object> map() {
            return e.config().toMap();
        }

        /** Every value the page can change, those of this machine too. */
        Map<String, Object> all() {
            Map<String, Object> m = new LinkedHashMap<>(map());
            p.settings().stream().filter(Setting::holds).forEach(s -> m.put(s.key, String.valueOf(s.get.get())));
            return m;
        }

        @Override
        public void close() throws Exception {
            act(ui::dispose);
            e.close();
        }
    }

    static void press(JComponent c, String key) {
        Object name = c.getInputMap().get(KeyStroke.getKeyStroke(key));
        if (name == null) {
            name = c.getInputMap(JComponent.WHEN_ANCESTOR_OF_FOCUSED_COMPONENT).get(KeyStroke.getKeyStroke(key));
        }
        assertNotNull(name, key);
        c.getActionMap().get(name).actionPerformed(new ActionEvent(c, 1, ""));
    }

    /** Values worth trying for a setting. */
    static List<Object> values(Setting s) {
        return switch (s.kind) {
            case SWITCH -> List.of(true, false);
            case CHOICE -> s.choices.stream().map(c -> (Object) c.value()).toList();
            case NUMBER -> List.of(s.least, Math.min(s.most, s.least + 7), s.most);
            case TEXT -> switch (s.key) {
                case "static_ext" -> List.of("js,css", "png");
                case "api_regex" -> List.of("", "^/api/v[0-9]+/", "(?i)/(rest|rpc)/");
                default -> List.of("{path}", "{stt} {method} {url}");
            };
            case OWN -> switch (s.key) {
                case GateLines.ON -> List.of(true, false);
                case GateLines.WHERE -> List.of(new GateLines.Where(ProxyGate.Scope.HOST, "shop.example.test", "", ""),
                        new GateLines.Where(ProxyGate.Scope.HOST_PATH, "shop.example.test", "/api/orders", ""), new GateLines.Where(ProxyGate.Scope.ALL_HOSTS, "", "", ""));
                case GateLines.METHODS -> List.of("GET", "GET, POST, DELETE", "POST, PUT, PATCH, DELETE");
                case GateLines.EFFECT -> List.of((Object[]) ProxyGate.Effect.values());
                default -> s.choices.stream().map(c -> (Object) c.value()).toList();
            };
            default -> List.of();
        };
    }

    // ------------------------------------------------------------------ easy: everything is there, once, with words
    @Test
    void everySettingIsThereOnceAndTheRestIsNamed() throws Exception {
        try (World w = new World(dir)) {
            w.act(() -> {
                Set<String> keys = new HashSet<>(), names = new HashSet<>();
                for (Setting s : w.p.settings()) {
                    assertTrue(keys.add(s.key), s.key + " twice");
                    if (s.kind != Setting.Kind.HEAD) {
                        assertTrue(names.add(Commands.plain(s.name)), s.name + " twice");
                    }
                    assertFalse(s.name.isBlank());
                    assertTrue(s.kind == Setting.Kind.HEAD || s.now() != null);
                }
                for (String k : w.map().keySet()) {
                    assertTrue(keys.contains(k) != ELSEWHERE.containsKey(k), k + " is neither on the page nor named as being elsewhere");
                }
                for (Setting.Part part : Setting.Part.values()) {
                    assertTrue(part.support() || w.p.settings().stream().anyMatch(s -> s.part == part && !s.rare), part + " is never empty");
                }
            });
        }
    }

    @Test
    void aNewMachineHasTheUsualValues() throws Exception {
        try (World w = new World(dir)) {
            w.act(() -> {
                Map<String, Object> fresh = new Config().normalized().toMap();
                for (Setting s : w.p.settings()) {
                    if (fresh.containsKey(s.key) && !PACE.contains(s.key) && s.holds()) {
                        assertEquals(String.valueOf(fresh.get(s.key)), String.valueOf(s.usual), s.key);
                    }
                    if (s.holds() && !s.key.startsWith("look:")) {
                        assertFalse(s.changed(), s.key + " " + s.get.get());
                    }
                }
                assertEquals(0, w.p.undoable());
            });
        }
    }

    // ------------------------------------------------------------------ every value of every setting
    @Test
    void everyValueIsKeptAtOnceAndComesBack() throws Exception {
        Prefs prefs = Prefs.memory();
        try (World w = new World(dir, prefs, "/api/a", "/api/b/7")) {
            w.act(() -> {
                w.p.rare(true);
                for (Setting s : w.p.settings()) {
                    if (!s.holds() || s.key.equals("gate_main")) {                          // the same switch as "gate" as long as there is no rule: V1622GatePageTest
                        continue;
                    }
                    w.p.open(s.part);
                    for (Object v : values(s)) {
                        Map<String, Object> before = w.all();
                        int steps = w.p.undoable();
                        assertNull(w.p.keep(s, v), s.key);
                        Map<String, Object> after = w.all();
                        assertEquals(String.valueOf(v), String.valueOf(after.get(s.key)), s.key);
                        for (String k : before.keySet()) {
                            if (!k.equals(s.key) && !Setting.same(before.get(k), after.get(k))) {
                                assertTrue(PACE.contains(s.key) && k.equals("send_profile") || s.key.equals("send_profile") && PACE.contains(k),
                                        s.key + " = " + v + " also changed " + k + ": " + before.get(k) + " to " + after.get(k));
                            }
                        }
                        if (s.get.get() != null && w.map().containsKey(s.key)) {
                            assertEquals(String.valueOf(v), String.valueOf(((Map<?, ?>) Json.parse(prefs.get(Engine.PREF_CONFIG))).get(s.key)).replaceAll("\\.0$", ""),
                                    s.key + " is written at once");
                        }
                        // the control shows it
                        SettingRow r = w.p.row(s.key);
                        String shown = s.kind == Setting.Kind.OWN ? String.valueOf(v)                  // V1622GatePageTest
                                : r.control instanceof ModernToggleSwitch t ? String.valueOf(t.isOn())
                                : r.control instanceof JComboBox<?> b ? ((ConfigWords.Choice) b.getSelectedItem()).value() : ((JTextField) r.control).getText();
                        assertEquals(String.valueOf(v), shown, s.key);
                        if (!before.equals(after)) {
                            assertEquals(Math.min(100, steps + 1), w.p.undoable(), s.key);
                            w.p.undo();
                            assertEquals(before, w.all(), s.key + " comes back");
                            w.p.keep(s, v);
                        } else {
                            assertEquals(steps, w.p.undoable(), "nothing changed, nothing to take back: " + s.key);
                        }
                    }
                    Theme.setFontScaleMultiplier(1f);
                }
            });
            assertTrue(w.site.sent.isEmpty(), "a setting never sends anything: " + w.site.sent);
        }
        // the next start has them all
        try (World w = new World(dir, prefs)) {
            w.act(() -> {
                for (Setting s : w.p.settings()) {
                    if (s.holds() && w.map().containsKey(s.key) && !PACE.contains(s.key) && !s.key.equals("send_profile")) {
                        List<Object> v = values(s);
                        assertEquals(String.valueOf(v.get(v.size() - 1)), String.valueOf(s.get.get()), s.key);
                    }
                }
            });
        }
    }

    @Test
    void theControlsThemselvesKeep() throws Exception {
        try (World w = new World(dir, "/api/a")) {
            w.act(() -> {
                w.p.rare(true);
                w.p.open(Setting.Part.CATCH);
                ((ModernToggleSwitch) w.p.row("ignore_static").control).setOn(false, true);
                assertFalse(w.e.config().ignoreStatic);
                assertFalse(w.p.row("static_ext").control.isEnabled(), "not used while files are not left out");
                assertEquals("Chỉ dùng khi đang bật Bỏ qua file tĩnh", w.p.setting("static_ext").now());
                w.p.open(Setting.Part.SEND);
                JComboBox<?> speed = (JComboBox<?>) w.p.row("send_profile").control;
                speed.setSelectedIndex(2);
                assertEquals(Config.SendProfile.FAST, w.e.config().sendProfile);
                JTextField wait = (JTextField) w.p.row("send_delay_ms").control;
                int had = w.e.config().sendDelayMs;
                wait.setText("250");
                assertEquals(had, w.e.config().sendDelayMs, "a number is kept when it is confirmed, not digit by digit");
                wait.postActionEvent();
                assertEquals(250, w.e.config().sendDelayMs);
                assertEquals(Config.SendProfile.CUSTOM, w.e.config().sendProfile, "another number is a speed of one's own");
                assertEquals("CUSTOM", ((ConfigWords.Choice) speed.getSelectedItem()).value());
                press(wait, "UP");
                wait.postActionEvent();
                assertEquals(300, w.e.config().sendDelayMs, "arrows go by 50 where the numbers are large");
                w.p.row("send_profile").back.doClick(0);
                assertEquals(Config.SendProfile.HUMAN, w.e.config().sendProfile);
                assertEquals(700, w.e.config().sendDelayMs);
                assertEquals("700", wait.getText());
                w.p.undo();
                assertEquals(300, w.e.config().sendDelayMs);
                assertEquals("300", wait.getText());
            });
        }
    }

    // ------------------------------------------------------------------ wrong input
    @Test
    void aWrongNumberIsSaidAndNotKept() throws Exception {
        try (World w = new World(dir)) {
            w.act(() -> {
                w.p.rare(true);
                for (Setting s : w.p.settings()) {
                    if (s.kind != Setting.Kind.NUMBER) {
                        continue;
                    }
                    w.p.open(s.part);
                    SettingRow r = w.p.row(s.key);
                    JTextField f = (JTextField) r.control;
                    Map<String, Object> before = w.map();
                    List<String> bad = new ArrayList<>(List.of("", "  ", "abc", "1,5", "12a", "-1", "99999999999999999999", String.valueOf((long) s.most + 1)));
                    if (s.least > 0) {
                        bad.add(String.valueOf(s.least - 1));
                    }
                    for (String x : bad) {
                        f.setText(x);
                        f.postActionEvent();
                        assertEquals(before, w.map(), s.key + " " + x);
                        assertEquals("error", f.getClientProperty("JComponent.outline"), s.key + " \"" + x + "\"");
                        assertTrue(r.words.getText().startsWith("Chưa lưu: gõ một số từ "), r.words.getText());
                        assertEquals(x, f.getText(), "what was typed stays, to be put right");
                    }
                    KeyEvent esc = new KeyEvent(f, KeyEvent.KEY_PRESSED, 1, 0, KeyEvent.VK_ESCAPE, (char) 27);
                    for (java.awt.event.KeyListener l : f.getKeyListeners()) {
                        l.keyPressed(esc);
                    }
                    assertEquals(String.valueOf(before.get(s.key)), f.getText(), "Esc brings the kept one back");
                    assertNull(f.getClientProperty("JComponent.outline"));
                    f.setText("  " + (s.least + 2) + " ");
                    f.postActionEvent();
                    assertEquals(s.least + 2, w.map().get(s.key));
                    assertEquals(String.valueOf(s.least + 2), f.getText());
                }
            });
        }
    }

    @Test
    void aWrongPatternIsNeverKept() throws Exception {
        try (World w = new World(dir, "/api/a", "/api/b", "/web/c")) {
            w.act(() -> {
                w.p.open(Setting.Part.CATCH);
                SettingRow r = w.p.row("api_regex");
                JTextField f = (JTextField) r.control;
                Map<String, Object> before = w.map();
                for (String bad : List.of("(", "/api/(v1", "[a-z", "*abc", "a{2,1}", "\\", "(?<x", ")", "x{99999999999}", "(?z)a", "[z-a]", "\\p{Khong}")) {
                    f.setText(bad);
                    assertTrue(r.words.getText().startsWith("Chưa lưu, mẫu sai: "), "said while typing: " + bad + " " + r.words.getText());
                    f.postActionEvent();
                    assertEquals(before, w.map(), bad);
                    assertFalse(r.words.getText().contains("near index"), "in Vietnamese: " + r.words.getText());
                }
                w.p.open(Setting.Part.SAME);
                assertEquals(before, w.map(), "leaving the page does not keep it either");
                w.p.open(Setting.Part.CATCH);
                assertEquals("\\p{Khong}", f.getText(), "and it is not lost");
                f.setText("^/api/");
                f.postActionEvent();
                assertEquals("^/api/", w.e.config().apiRegex);
                assertNull(f.getClientProperty("JComponent.outline"));
            });
        }
    }

    @Test
    void anOldWrongPatternCannotBeSwitchedOn() throws Exception {
        Prefs prefs = Prefs.memory();
        Config c = new Config();
        c.apiRegexEnabled = false;
        c.apiRegex = "/api/(";
        prefs.set(Engine.PREF_CONFIG, Json.write(c.toMap()));
        try (World w = new World(dir, prefs)) {
            w.act(() -> {
                w.p.open(Setting.Part.CATCH);
                ModernToggleSwitch s = (ModernToggleSwitch) w.p.row("api_regex_enabled").control;
                assertFalse(s.isOn());
                s.setOn(true, true);
                assertFalse(w.e.config().apiRegexEnabled, "it would let everything through");
                assertFalse(s.isOn(), "the switch says so");
                assertEquals(0, w.p.undoable());
            });
        }
    }

    // ------------------------------------------------------------------ typing
    @Test
    void whatIsTypedIsNotOverwrittenAndNotLost() throws Exception {
        try (World w = new World(dir)) {
            w.act(() -> {
                w.p.open(Setting.Part.EXCEL);
                JTextField f = (JTextField) w.p.row("copy_format").control;
                f.setText("{path} dang go");
                w.ui.update(c -> c.dedup = !c.dedup);
                w.p.load();
                w.ui.tick(true);
                assertEquals("{path} dang go", f.getText(), "a refresh in the background leaves it alone");
                w.p.open(Setting.Part.LOOK);
                assertEquals("{path} dang go", w.e.config().copyFormat, "another part is opened: it is kept");
                w.p.open(Setting.Part.EXCEL);
                f.setText("   ");
                f.postActionEvent();
                assertEquals("{stt}. {path}", w.e.config().copyFormat);
                assertEquals("{stt}. {path}", f.getText(), "an empty one means the usual one, and it is shown");
                f.setText("{stt} {duong}");
                f.postActionEvent();
                assertTrue(w.p.row("copy_format").words.getText().startsWith("Không có {duong}."), w.p.row("copy_format").words.getText());
            });
        }
    }

    // ------------------------------------------------------------------ taking back
    @Test
    void whatWasChangedElsewhereSinceThenStays() throws Exception {
        try (World w = new World(dir)) {
            w.act(() -> {
                w.p.rare(true);
                w.p.open(Setting.Part.SEND);
                w.p.keep(w.p.setting("send_profile"), "FAST");
                w.ui.update(c -> c.sendDelayMs = c.sendDelayMs);
                w.p.keep(w.p.setting("max_retries"), 7);
                w.ui.update(c -> c.maxRetries = 2);
                w.p.undo();
                assertEquals(2, w.e.config().maxRetries, "changed by somebody else in between");
                assertTrue(w.p.saved.getText().contains("giữ nguyên"), w.p.saved.getText());
                w.p.undo();
                assertEquals(Config.SendProfile.HUMAN, w.e.config().sendProfile);
                w.p.undo();
                assertEquals(0, w.p.undoable());
            });
        }
    }

    @Test
    void backToTheUsualValuesIsOneStep() throws Exception {
        try (World w = new World(dir)) {
            w.act(() -> {
                Map<String, Object> fresh = w.all();
                for (Setting s : w.p.settings()) {
                    if (s.holds() && !s.key.equals("gate_main")) {
                        w.p.keep(s, values(s).get(values(s).size() - 1));
                    }
                }
                Map<String, Object> mine = w.all();
                int steps = w.p.undoable();
                w.p.usual(Setting.Part.SAME);
                for (Setting s : w.p.settings()) {
                    assertTrue(!s.holds() || s.part != Setting.Part.SAME || !s.changed(), s.key);
                    assertTrue(!s.holds() || s.part == Setting.Part.SAME || Setting.same(mine.get(s.key), s.get.get()), s.key + " belongs to another part");
                }
                w.p.usual(null);
                w.p.settings().forEach(s -> assertFalse(s.changed(), s.key));
                fresh.put("send_delay_ms", w.map().get("send_delay_ms"));
                assertEquals(fresh.get("send_profile"), w.map().get("send_profile"));
                assertEquals(700, w.e.config().sendDelayMs);
                assertEquals(steps + 2, w.p.undoable());
                w.p.usual(null);
                assertEquals(steps + 2, w.p.undoable(), "nothing left to change");
                w.p.undo();
                w.p.undo();
                assertEquals(mine, w.all());
            });
        }
    }

    /** Hard: any order of changes, going back any number of steps, always lands on what was there at that moment. */
    @Test
    void anyOrderOfChangesCanBeWalkedBack() throws Exception {
        for (int seed = 0; seed < Integer.getInteger("seeds", 6); seed++) {
            Random rnd = new Random(seed);
            try (World w = new World(dir.resolve("s" + seed), "/api/a", "/api/b/3")) {
                int no = seed;
                w.act(() -> {
                    Deque<Map<String, Object>> was = new ArrayDeque<>();
                    List<Setting> all = w.p.settings().stream().filter(s -> s.holds() && !s.key.equals("gate_main") && !s.key.startsWith("look:font") && !s.key.startsWith("look:mono")).toList();
                    for (int i = 0; i < 160; i++) {
                        Map<String, Object> before = w.all();
                        int steps = w.p.undoable();
                        String what;
                        if (rnd.nextInt(5) == 0 && !was.isEmpty()) {
                            Map<String, Object> want = was.pop();
                            w.p.undo();
                            int at = i;
                            w.all().forEach((k, v) -> assertEquals(want.get(k), v, "seed " + no + ", step " + at + ", " + k));
                            continue;
                        } else if (rnd.nextInt(25) == 0) {
                            what = "usual";
                            w.p.usual(rnd.nextBoolean() ? null : Setting.Part.values()[rnd.nextInt(8)]);
                        } else {
                            Setting s = all.get(rnd.nextInt(all.size()));
                            List<Object> v = values(s);
                            Object to = s.kind == Setting.Kind.NUMBER ? (Object) (s.least + rnd.nextInt(Math.min(s.most - s.least, 500) + 1)) : v.get(rnd.nextInt(v.size()));
                            what = s.key + " = " + to;
                            if (rnd.nextBoolean()) {
                                w.p.open(s.part);
                            }
                            assertNull(w.p.keep(s, to), what);
                        }
                        if (w.p.undoable() > steps) {
                            was.push(before);
                        } else {
                            assertEquals(before, w.all(), what);
                        }
                        assertEquals(new LinkedHashMap<>(w.map()), Config.fromMap(w.map()).toMap(), "what is kept reads back as the same");
                    }
                    while (!was.isEmpty() && w.p.undoable() > 0) {
                        w.p.undo();
                        Map<String, Object> want = was.pop(), here = w.all();
                        here.forEach((k, v) -> assertEquals(want.get(k), v, "seed " + no + ", " + k + ", " + was.size() + " left, " + w.p.saved.getText()));
                    }
                });
            }
        }
    }

    // ------------------------------------------------------------------ finding
    @Test
    void theSearchFindsEverySettingByAnyOfItsWords() throws Exception {
        try (World w = new World(dir)) {
            w.act(() -> {
                for (Setting s : w.p.settings()) {
                    if (s.kind == Setting.Kind.HEAD) {
                        continue;
                    }
                    Set<String> asked = new LinkedHashSet<>(List.of(s.name, s.name.toUpperCase(java.util.Locale.ROOT), Commands.fold(s.name)));
                    for (String x : s.old.split(" ")) {
                        if (!x.isBlank()) {
                            asked.add(x);
                        }
                    }
                    for (String q : asked) {
                        w.p.search.setText(q);
                        assertNotNull(w.p.row(s.key), s.key + " by \"" + q + "\"");
                        long n = w.p.rows().stream().filter(r -> r.control != null).count();
                        assertEquals(n + " cài đặt khớp", w.p.title.getText());
                        int sum = 0;
                        for (Setting.Part part : Setting.Part.values()) {
                            sum += w.p.list.hits(part);
                        }
                        assertEquals(n, sum, "the list at the left counts the same");
                    }
                }
                w.p.search.setText("không có gì như vậy đâu");
                assertTrue(w.p.rows().isEmpty());
                press(w.p.search, "ESCAPE");
                assertEquals("", w.p.search.getText());
                assertFalse(w.p.rows().isEmpty());
                w.p.search.setText("server");
                w.p.list.setSelectedValue(Setting.Part.LOOK, false);
                assertEquals("", w.p.search.getText(), "picking a part ends the search");
                assertSame(Setting.Part.LOOK, w.p.part());
                assertNotNull(w.p.row("tree_spacing"));
            });
        }
    }

    @Test
    void theQuickSearchLeadsToEveryLine() throws Exception {
        try (World w = new World(dir)) {
            w.act(() -> {
                Map<String, Integer> times = new HashMap<>();
                Map<String, Commands.Command> by = new HashMap<>();
                for (Commands.Command c : Commands.all(w.ui)) {
                    times.merge(Commands.plain(c.title()), 1, Integer::sum);
                    by.putIfAbsent(Commands.plain(c.title()), c);
                }
                w.p.rare(false);
                for (Setting s : w.p.settings()) {
                    if (s.kind == Setting.Kind.HEAD) {
                        continue;
                    }
                    assertEquals(1, times.get(Commands.plain(s.name)), s.name);
                    Commands.Command c = by.get(Commands.plain(s.name));
                    if (!("Cài đặt > " + s.part.title).equals(c.hint())) {
                        continue;                                            // an older command of the same name that does the same
                    }
                    Map<String, Object> before = w.all();
                    w.ui.selectTab(w.ui.overviewPage.panel);
                    c.run().run();
                    assertSame(w.p.panel, w.ui.selectedTab(), s.name);
                    assertSame(s.part, w.p.part());
                    assertEquals(before, w.all(), "only shown, not changed: " + s.name);
                    if (!s.sought) {
                        assertTrue(w.p.row(s.key).lit(), s.name);
                        assertEquals(1, w.p.rows().stream().filter(SettingRow::lit).count());
                    }
                }
            });
        }
    }

    // ------------------------------------------------------------------ nothing is cut
    @Test
    void nothingIsCutAtAnyWidthAndSizeOfLetters() throws Exception {
        try (World w = new World(dir, "/api/a")) {
            for (int scale : UiPrefs.FONT_SCALE_CHOICES) {
                w.act(() -> {
                    w.p.keep(w.p.setting("look:scale"), String.valueOf(scale));
                    w.p.rare(true);
                });
                for (int width : new int[] {420, 560, 700, 900, 1100, 1440, 1920}) {
                    w.act(() -> {
                        w.p.panel.setSize(width, 700);
                        for (int again = 0; again < 2; again++) {
                            lay(w.p.panel);
                        }
                    });
                    w.act(() -> {
                        for (Setting.Part part : Setting.Part.values()) {
                            if (part.support()) {
                                continue;
                            }
                            w.p.open(part);
                            lay2(w.p.panel);
                            check(w.p, scale + "% " + width + " px " + part);
                        }
                        w.p.search.setText("n");
                        lay2(w.p.panel);
                        check(w.p, scale + "% " + width + " px search");
                        w.p.search.setText("");
                    });
                }
            }
        }
    }

    /** V_16.23: on another machine the letters are wider: a list to choose from is as wide as its longest word, below the name when it does not fit beside it. */
    @Test
    void aListIsAsWideAsItsLongestWordWithAnyFont() throws Exception {
        try (World w = new World(dir, "/api/a")) {
            w.act(() -> w.p.rare(true));
            for (float more : new float[] {0, 3, 6}) {
                for (int width : new int[] {620, 700, 800, 900, 1100, 1440}) {
                    w.act(() -> {
                        w.p.panel.setSize(width, 700);
                        for (Setting.Part part : Setting.Part.values()) {
                            if (part.support()) {
                                continue;
                            }
                            w.p.open(part);
                            for (SettingRow r : w.p.rows()) {
                                if (r.control instanceof JComboBox<?> b) {
                                    b.setFont(Theme.current().baseFont.deriveFont(Theme.current().baseFont.getSize2D() + more));
                                }
                            }
                            lay(w.p.panel);
                            lay(w.p.panel);
                            check(w.p, "+" + more + " " + width + " px " + part);
                        }
                    });
                }
            }
        }
    }

    private static void lay(java.awt.Container c) {
        c.invalidate();
        for (Component x : c.getComponents()) {
            if (x instanceof java.awt.Container k) {
                lay(k);
            }
        }
        c.doLayout();
        for (Component x : c.getComponents()) {
            if (x instanceof java.awt.Container k) {
                lay2(k);
            }
        }
    }

    private static void lay2(java.awt.Container c) {
        c.doLayout();
        for (Component x : c.getComponents()) {
            if (x instanceof java.awt.Container k) {
                lay2(k);
            }
        }
    }

    private static void check(SettingsPage p, String at) {
        int y = 0;
        assertFalse(p.rows().isEmpty(), at);
        for (SettingRow r : p.rows()) {
            String here = at + ": " + r.of.name;
            assertTrue(r.getY() >= y, here + " lies over the one above it");
            y = r.getY() + r.getHeight();
            List<Component> on = new ArrayList<>();
            for (Component c : r.getComponents()) {
                if (c.isVisible() && c.getWidth() > 0 && !(c == r.words && r.words.getText().isBlank()) && !(c instanceof javax.swing.JLabel l && l.getText().isBlank())) {
                    on.add(c);
                }
            }
            for (Component c : on) {
                assertTrue(new Rectangle(0, 0, r.getWidth(), r.getHeight()).contains(c.getBounds()), here + " outside: " + c.getBounds() + " in " + r.getSize());
                for (Component d : on) {
                    assertTrue(c == d || !c.getBounds().intersects(d.getBounds()), here + ": " + c.getClass().getSimpleName() + c.getBounds() + " over " + d.getClass().getSimpleName() + d.getBounds());
                }
            }
            if (r.control == null) {
                continue;
            }
            Dimension name = r.name.getPreferredSize(), control = r.control.getPreferredSize();
            assertTrue(r.of.whole || r.name.getWidth() >= name.width, here + " name cut: " + r.name.getWidth() + " of " + name.width);
            if (!(r.control instanceof JTextField)) {
                assertTrue(r.control.getWidth() >= Math.min(control.width, r.getWidth() - 40), here + " control cut: " + r.control.getWidth() + " of " + control.width);
            }
            if (!r.words.getText().isBlank()) {
                assertTrue(r.words.getHeight() >= r.words.heightAt(r.words.getWidth()), here + " hint cut: " + r.words.getHeight() + " of " + r.words.heightAt(r.words.getWidth()));
            }
        }
    }

    // ------------------------------------------------------------------ keyboard, other things that live here
    @Test
    void theKeyboardGoesPastTheCaption() throws Exception {
        try (World w = new World(dir)) {
            w.act(() -> {
                w.p.open(Setting.Part.WORKSPACE);
                press(w.p.list, "DOWN");
                assertSame(Setting.Part.CHECK, w.p.part(), "the caption Hỗ trợ is no page");
                press(w.p.list, "UP");
                assertSame(Setting.Part.WORKSPACE, w.p.part());
                press(w.p.list, "HOME");
                assertSame(Setting.Part.CATCH, w.p.part());
                press(w.p.list, "END");
                assertSame(Setting.Part.REPORT, w.p.part());
                w.p.open(Setting.Part.CATCH);
                w.p.keep(w.p.setting("dedup"), false);
                press(w.p.panel, "ctrl Z");
                assertTrue(w.e.config().dedup);
            });
        }
    }

    @Test
    void countingAgainCanBeTakenBack() throws Exception {
        try (World w = new World(dir, "/api/a", "/api/b", "/api/c")) {
            w.act(() -> {
                w.p.rare(true);
                w.p.open(Setting.Part.EXCEL);
                assertFalse(w.p.row("copy_counter").control.isEnabled());
                w.p.keep(w.p.setting("copy_stt_fallback"), "counter");
                assertTrue(w.p.row("copy_counter").control.isEnabled());
                List<ApiGroup> gs = w.e.groups();
                assertEquals("1. ", w.e.copyLabel(gs.get(0), true).substring(0, 3));
                w.e.copyLabel(gs.get(1), true);
                assertEquals(3, w.e.config().copyCounter);
                assertEquals("Lần chép tới là số 3", w.p.setting("copy_counter").now());
                w.p.countAgain();
                assertEquals(1, w.e.config().copyCounter);
                assertNull(gs.get(1).copyStt());
                w.p.undo();
                assertEquals(3, w.e.config().copyCounter);
                assertEquals(2, gs.get(1).copyStt());
                assertEquals(1, gs.get(0).copyStt());
            });
        }
    }

    @Test
    void theSkippedOnesAreCountedWithTheReason() throws Exception {
        try (World w = new World(dir)) {
            w.act(() -> w.ui.update(c -> {
                c.captureEnabled = true;
                c.ignoreStatic = true;
                c.inScopeOnly = false;
            }));
            w.act(() -> {
                w.p.show("skipped");
                assertEquals("Chưa bỏ request nào", w.p.setting("skipped").now());
                w.e.process(V70MultiRoleTeamTest.msg("GET", "/logo.png", "CRAWL"), "Proxy", true, w.e.activeBranch().id());
                w.p.load();
                assertEquals("1", ((javax.swing.JLabel) w.p.row("skipped").control).getText());
                assertEquals("Lần gần nhất: file tĩnh", w.p.setting("skipped").now());
            });
        }
    }

    /** What a pattern lets through is counted off the EDT; one that never ends is stopped and said. */
    @Test
    @Speed
    void aPatternThatNeverEndsDoesNotHoldTheWindow() throws Exception {
        String[] paths = new String[60];
        for (int i = 0; i < paths.length; i++) {
            paths[i] = i % 3 == 0 ? "/web/trang" + (char) ('a' + i / 3) : "/api/" + "a".repeat(30) + i;
        }
        try (World w = new World(dir, paths)) {
            w.act(() -> {
                w.p.open(Setting.Part.CATCH);
                JTextField f = (JTextField) w.p.row("api_regex").control;
                f.setText("^/api/");
            });
            until(w, "Khớp 40 trong 60 API đang có");
            long[] worst = {0};
            w.act(() -> ((JTextField) w.p.row("api_regex").control).setText("^/api/(a+)+\\1x$"));
            long end = System.currentTimeMillis() + 6_000;
            while (!w.p.patternSays().startsWith("Mẫu này chạy rất chậm") && System.currentTimeMillis() < end) {
                long t = System.nanoTime();
                w.act(() -> { });
                worst[0] = Math.max(worst[0], (System.nanoTime() - t) / 1_000_000);
                Thread.sleep(10);
            }
            assertTrue(w.p.patternSays().startsWith("Mẫu này chạy rất chậm"), w.p.patternSays());
            assertTrue(worst[0] < 400, "the window waited " + worst[0] + " ms");
        }
    }

    private static void until(World w, String says) throws Exception {
        long end = System.currentTimeMillis() + 10_000;
        while (!says.equals(w.p.patternSays())) {
            assertTrue(System.currentTimeMillis() < end, "\"" + w.p.patternSays() + "\"");
            Thread.sleep(10);
        }
        w.act(() -> assertEquals(says, w.p.setting("api_regex").now()));
    }

    /** What is changed is written into the log in the words of the page, and the page is drawn in both looks. */
    @Test
    void theLogUsesTheSameWords() throws Exception {
        try (World w = new World(dir)) {
            w.act(() -> {
                w.p.keep(w.p.setting("tree_spacing"), "WIDE");
                ActivityLog.Event last = ActivityLog.recent(20).stream().filter(e -> e.kind() == ActivityLog.Kind.CONFIG).reduce((a, b) -> b).orElseThrow();
                assertEquals("Đổi cài đặt: Khoảng cách dòng: Vừa thành Thoáng", last.text());
                w.p.keep(w.p.setting("look:buttons"), UiDisplayMode.ICON_ONLY.id);
                last = ActivityLog.recent(20).stream().filter(e -> e.kind() == ActivityLog.Kind.CONFIG).reduce((a, b) -> b).orElseThrow();
                assertEquals("Đổi cài đặt: Nút hiện thế nào thành Chỉ icon", last.text());
                w.p.panel.setSize(1200, 800);
                BufferedImage im = new BufferedImage(1200, 800, BufferedImage.TYPE_INT_RGB);
                java.awt.Graphics2D g = im.createGraphics();
                for (Setting.Part part : Setting.Part.values()) {
                    w.p.open(part);
                    lay2(w.p.panel);
                    w.p.panel.printAll(g);
                }
                g.dispose();
            });
        }
    }
}
