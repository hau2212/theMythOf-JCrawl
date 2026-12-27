package themythofcrawl.ui;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.awt.event.ActionEvent;
import java.awt.image.BufferedImage;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.Set;

import javax.swing.JComponent;
import javax.swing.JTable;
import javax.swing.KeyStroke;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import themythofcrawl.Speed;
import themythofcrawl.app.Engine;
import themythofcrawl.app.Prefs;
import themythofcrawl.core.LoginLook;
import themythofcrawl.model.ApiGroup;
import themythofcrawl.model.BugMark;
import themythofcrawl.model.HeaderRule;
import themythofcrawl.model.Role;
import themythofcrawl.model.Roles;
import themythofcrawl.model.RuleMode;
import themythofcrawl.rolereq.RoleRules;
import themythofcrawl.store.Workspaces;

/**
 * V_16.21: Phân quyền > Vai trò. What is typed is kept without a button and can be taken back, a login is never shown, what the table says
 * about a session is what the token and the site say, and a check of the sessions sends just what it says it sends.
 */
class V1621RolesPageTest {
    @TempDir
    Path dir;

    @AfterEach
    void asksAgain() {
        SiteSend.askAgain();
        SiteSend.asker = p -> SiteSend.Answer.CANCEL;
    }

    // ------------------------------------------------------------------ a small world
    /** The page with its engine; the site answers 200 to the tokens it knows. */
    private static final class World implements AutoCloseable {
        final V1621RoleTokenTest.Site site = new V1621RoleTokenTest.Site();
        final Prefs prefs = Prefs.memory();
        final Engine e = new Engine(site, prefs, RoleRules.INSTANCE);
        MainPanel ui;
        RolesPage p;

        World(Path dir, List<Role> roles, String... paths) throws Exception {
            e.open(new themythofcrawl.app.MemoryStorage());
            themythofcrawl.core.Config c = e.config().copy();
            c.captureEnabled = true;
            c.autoSend = false;
            c.confirmNewApis = false;
            c.ignoreStatic = false;
            c.apiRegexEnabled = false;
            c.sendDelayMs = 0;
            c.sendJitterPct = 0;
            e.applyConfig(c);
            e.roles().setAll(List.of());
            for (String x : paths) {
                e.process(V70MultiRoleTeamTest.msg("GET", x, "CRAWL"), "Proxy", true, e.activeBranch().id());
            }
            e.roles().setAll(roles);
            e.saveRoles();
            Workspaces ws = new Workspaces(Prefs.memory(), Prefs.memory(), dir.resolve("x.jar").toString());
            ws.setRoot(dir);
            act(() -> {
                ui = new MainPanel(e, ws, new UiSmokeTest.HeadlessHost(), "roles");
                p = ui.roles;
                ui.selectTab(p.panel);
                p.reload();
            });
        }

        void act(Runnable r) throws Exception {
            FakeTracking.edt(r::run);
        }

        void idle() throws Exception {
            long end = System.currentTimeMillis() + 15_000;
            for (int quiet = 0; quiet < 3; Thread.sleep(3)) {
                boolean busy = e.activeSends() > 0 || Thread.getAllStackTraces().keySet().stream().anyMatch(x -> x.isAlive() && (x.getName().startsWith("JCrawl-list") || x.getName().startsWith("JCrawl-export")));
                FakeTracking.edt(() -> { });
                quiet = busy ? 0 : quiet + 1;
                assertTrue(System.currentTimeMillis() < end, "vẫn còn chạy");
            }
        }

        List<String> names() {
            return e.roles().all().stream().map(Role::name).toList();
        }

        Role role(String name) {
            return e.roles().all().stream().filter(r -> r.name().equals(name)).findFirst().orElseThrow(() -> new AssertionError(name + " in " + names()));
        }

        String cell(int row, int col) {
            return String.valueOf(p.roleTable().getValueAt(row, col));
        }

        @Override
        public void close() throws Exception {
            act(ui::dispose);
            e.close();
        }
    }

    private static HeaderRule token(String t) {
        return HeaderRule.of("Authorization", "Bearer " + t, "REPLACE");
    }

    private static Role role(String name, HeaderRule... rules) {
        return new Role(name, true, List.of(rules));
    }

    private static String jwt(String who, long minutes) {
        return jwtOf("{\"sub\":\"" + who + "\",\"roles\":[\"KHO\"],\"exp\":" + (System.currentTimeMillis() / 1000 + minutes * 60) + "}");
    }

    private static String jwtOf(String payload) {
        java.util.Base64.Encoder b = java.util.Base64.getUrlEncoder().withoutPadding();
        return b.encodeToString("{\"alg\":\"HS256\"}".getBytes(StandardCharsets.UTF_8)) + "." + b.encodeToString(payload.getBytes(StandardCharsets.UTF_8)) + ".c2lnbmF0dXJl";
    }

    private static List<Role> some() {
        return List.of(new Role("Admin", true, List.of(token(jwt("lan", 42))), Role.Tier.ADMIN), new Role("KhoHaNoi", true, List.of(token(jwt("kho", 5)), HeaderRule.of("X-Tenant-ID", "hn", "REPLACE")), Role.Tier.MANAGER),
                new Role("Support", true, List.of(HeaderRule.of("JSESSIONID", "SUPP7F2A91C04SION", "COOKIE_SET")), Role.Tier.STAFF), new Role("KhachHang", true, List.of(token(jwt("a", -30))), Role.Tier.USER),
                new Role("Moi", true, List.of(), Role.Tier.CUSTOM), new Role("Khach", false, List.of(HeaderRule.of("Authorization", "", "REMOVE"), HeaderRule.of("Cookie", "", "REMOVE")), Role.Tier.GUEST));
    }

    private static void press(JComponent c, String key) {
        Object name = c.getInputMap().get(KeyStroke.getKeyStroke(key));
        if (name == null) {
            name = c.getInputMap(JComponent.WHEN_ANCESTOR_OF_FOCUSED_COMPONENT).get(KeyStroke.getKeyStroke(key));
        }
        assertNotNull(name, key);
        c.getActionMap().get(name).actionPerformed(new ActionEvent(c, 1, ""));
    }

    // ------------------------------------------------------------------ what is shown
    @Test
    void theTableSaysWhoLogsInHowAndForHowLong() throws Exception {
        try (World w = new World(dir, some(), "/api/me")) {
            w.act(() -> {
                assertEquals(7, w.p.roleTable().getRowCount());
                List<String> with = new ArrayList<>(), until = new ArrayList<>(), on = new ArrayList<>(), who = new ArrayList<>();
                for (int r = 0; r < 7; r++) {
                    assertEquals(String.format("%02d", r), w.cell(r, 0));
                    on.add(w.cell(r, 1));
                    who.add(w.cell(r, 2));
                    with.add(w.cell(r, 3));
                    until.add(w.cell(r, 4));
                }
                assertEquals(List.of("", "Bật", "Bật", "Bật", "Bật", "Bật", "Tắt"), on, "the crawl account has nothing to switch");
                assertEquals(List.of("Tài khoản crawl dùng để so sánh", "Admin Quản trị", "KhoHaNoi Quản lý", "Support Nhân viên", "KhachHang Người dùng", "Moi Khác", "Khach Chưa đăng nhập"), who);
                assertEquals(List.of("Giữ nguyên request lúc bắt", "Token", "Token, X-Tenant-ID", "Cookie JSESSIONID", "Token", "Chưa có, gửi như tài khoản crawl", "Bỏ token và cookie"), with);
                assertTrue(until.get(1).matches("Còn 4[12] phút"), until.get(1));
                assertTrue(until.get(2).matches("Còn [45] phút"), until.get(2));
                assertEquals(List.of("", "Không rõ hạn", "Hết hạn", "", ""), List.of(until.get(0), until.get(3), until.get(4), until.get(5), until.get(6)));
                assertEquals("6 vai trò, 5 đang bật", w.p.count.getText());
                assertEquals("1 phiên không dùng được", w.p.over.getText());
                assertEquals(List.of("KhachHang"), w.p.expiredEnabledRoles());

                w.p.over.doClick(0);
                assertEquals("KhachHang", w.p.form.name.getText());
                assertEquals("Hết hạn", w.p.form.chip.getText());
                assertTrue(w.p.form.lasts.getText().contains("Dán đăng nhập mới"), w.p.form.lasts.getText());
                assertEquals(Map.of("Tài khoản", "a", "Quyền", "KHO"), RoleForm.claims(w.role("KhachHang").rules().get(0).value()));
            });
        }
    }

    @Test
    void noLoginIsEverShown() throws Exception {
        List<Role> l = some();
        try (World w = new World(dir, l, "/api/me")) {
            List<String> secrets = l.stream().flatMap(r -> r.rules().stream()).filter(r -> !r.mode().removes() && !r.name().equals("X-Tenant-ID")).map(r -> r.value().replace("Bearer ", "")).toList();
            for (int i = -1; i < l.size(); i++) {
                int at = i;
                w.act(() -> {
                    if (at < 0) {
                        w.p.selectOriginal();
                    } else {
                        w.p.selectRole(at);
                    }
                    List<String> all = ListWorld.texts(w.p.panel);
                    JTable t = w.p.roleTable();
                    for (int r = 0; r < t.getRowCount(); r++) {
                        for (int c = 0; c < t.getColumnCount(); c++) {
                            all.add(String.valueOf(t.getValueAt(r, c)));
                        }
                    }
                    for (String s : secrets) {
                        assertTrue(all.stream().noneMatch(x -> x != null && x.contains(s)), "" + all.stream().filter(x -> x != null && x.contains(s)).toList());
                    }
                });
            }
            w.act(() -> {
                w.p.selectRole(2);
                RuleRows.Row r = w.p.form.rows.rows().get(0);
                assertEquals("SUPP••••••••SION", r.value.getText());
                assertEquals("SUPP7F2A91C04SION", r.value.value());
                w.p.form.eye.doClick(0);
                assertEquals("SUPP7F2A91C04SION", r.value.getText(), "when asked it is");
                w.p.form.eye.doClick(0);
                assertEquals("SUPP••••••••SION", r.value.getText());
                assertEquals("SUPP7F2A91C04SION", w.role("Support").rules().get(0).value(), "looking changes nothing");
            });
            for (String s : secrets) {
                assertTrue(w.e.logbook().system().stream().noneMatch(x -> x.text().contains(s)) && !themythofcrawl.core.ActivityLog.jsonl(5000).contains(s), "the log has it");
            }
        }
    }

    @Test
    void everyStateHasItsWords() throws Exception {
        try (World w = new World(dir, List.of(), "/api/me")) {
            w.act(() -> {
                assertEquals("Chưa có vai trò nào", w.p.empty.title());
                assertTrue(w.p.emptyMain.isVisible() && w.p.emptyMore.isVisible());
                assertEquals("Chưa có vai trò nào", w.p.count.getText());
                w.p.emptyMore.doClick(0);
                assertEquals(10, w.e.roles().count());
                assertEquals("01_Admin", w.p.form.name.getText(), "the first one is picked");
                assertEquals("Token mẫu", w.cell(1, 4), "it is no login yet");
                assertTrue(w.p.expiredEnabledRoles().isEmpty());
                w.p.roleTable().clearSelection();
                assertEquals("Chọn một vai trò", w.p.empty.title());
                assertFalse(w.p.emptyMain.isVisible());
                w.p.roleTable().setRowSelectionInterval(2, 4);
                assertEquals("3 vai trò đang chọn", w.p.empty.title());
                assertEquals(3, w.p.pickedRoles().size());
                assertTrue(w.p.undo());
                assertEquals(0, w.e.roles().count());
                assertEquals("Chưa có vai trò nào", w.p.empty.title());
            });
        }
    }

    // ------------------------------------------------------------------ kept without a button
    @Test
    void whatIsTypedIsKept() throws Exception {
        try (World w = new World(dir, some(), "/api/me")) {
            w.act(() -> {
                w.p.selectRole(1);
                RoleForm f = w.p.form;
                f.name.setText("  Kho Hà Nội ");
                press(f.name, "ENTER");
                assertEquals("Kho Hà Nội", w.names().get(1));
                assertEquals("Kho Hà Nội", f.name.getText());
                assertEquals("Kho Hà Nội Quản lý", w.cell(2, 2));
                assertEquals(2, w.p.roleTable().getSelectedRow(), "it stays picked");
                f.tenant.setText("hn-2");
                press(f.tenant, "ENTER");
                assertEquals("hn-2", w.e.roles().get(1).rules().get(1).value());
                f.tier.setSelectedItem(Role.Tier.STAFF);
                assertEquals(Role.Tier.STAFF, w.e.roles().get(1).tier());
                f.tenant.setText("");
                press(f.tenant, "ENTER");
                assertEquals(1, w.e.roles().get(1).rules().size());
                assertTrue(w.p.saved.getText().startsWith("Đã lưu "), w.p.saved.getText());
                assertEquals(Roles.toJson(w.e.roles().all()), Roles.toJson(Roles.fromJson(w.prefs.get(Engine.PREF_ROLES))), "and it is on the disk");
            });
        }
    }

    @Test
    void aNameThatCannotBeIsSaidAndTheOldOneStays() throws Exception {
        try (World w = new World(dir, some(), "/api/me")) {
            w.act(() -> {
                w.p.selectRole(0);
                RoleForm f = w.p.form;
                for (String[] x : new String[][] {{"support", "Đã có vai trò tên Support. Tên vẫn là Admin."}, {" ", "Hãy đặt tên cho vai trò. Tên vẫn là Admin."},
                    {"tài khoản crawl", "Tên này dành cho tài khoản đang crawl. Tên vẫn là Admin."}}) {
                    f.name.setText(x[0]);
                    press(f.name, "ENTER");
                    assertTrue(f.wrongName.isVisible());
                    assertEquals(x[1], f.wrongName.getText());
                    assertEquals("Admin", w.names().get(0));
                }
                assertTrue(w.p.undo(), "what is typed goes back first");
                assertEquals("Admin", f.name.getText());
                assertFalse(f.wrongName.isVisible());
                f.name.setText("ADMIN");
                press(f.name, "ENTER");
                assertEquals("ADMIN", w.names().get(0), "only the letters are others");
                f.name.setText("support");
                w.p.selectRole(3);
                assertEquals("KhachHang", f.name.getText());
                assertFalse(f.wrongName.isVisible());
                assertEquals("ADMIN", w.names().get(0));
            });
        }
    }

    @Test
    void nothingTypedIsLostWhenAnotherRoleIsPicked() throws Exception {
        try (World w = new World(dir, some(), "/api/me")) {
            w.act(() -> {
                w.p.selectRole(1);
                RoleForm f = w.p.form;
                f.name.setText("Kho2");
                f.tenant.setText("sg");
                RuleRows.Row r = f.rows.add();
                r.name.setText("X-Debug");
                r.value.setText("1");
                r.value.put("1");
                w.p.selectRole(3);
                assertEquals("KhachHang", f.name.getText(), "the one that was picked is shown");
                assertEquals(4, w.p.roleTable().getSelectedRow());
                Role k = w.role("Kho2");
                assertEquals(3, k.rules().size());
                assertEquals("sg", k.rules().get(1).value());
                assertEquals("X-Debug", k.rules().get(2).name());
                assertEquals(6, w.e.roles().count());
                assertEquals(some().get(3).rules().get(0).mode(), w.role("KhachHang").rules().get(0).mode());
                assertEquals(1, w.role("KhachHang").rules().size(), "nothing of it went to the other one");
                for (int i = 0; i < 3; i++) {
                    assertTrue(w.p.undo());
                }
                assertEquals("KhoHaNoi", w.names().get(1));
                assertEquals("hn", w.e.roles().get(1).rules().get(1).value());
                assertEquals(2, w.e.roles().get(1).rules().size());
            });
        }
    }

    @Test
    void theLinesOfARole() throws Exception {
        try (World w = new World(dir, some(), "/api/me")) {
            w.act(() -> {
                w.p.selectRole(4);
                RoleForm f = w.p.form;
                RuleRows rows = f.rows;
                assertTrue(f.none.isVisible());
                RuleRows.Row a = rows.add();
                assertSame(a, rows.add(), "one empty line is enough");
                a.name.setText("Authorization: Bearer abcdefghijkl");
                press(a.name, "ENTER");
                assertEquals(List.of(token("abcdefghijkl")), w.role("Moi").rules());
                assertEquals("Authorization", a.name.getText());
                assertFalse(f.none.isVisible());

                RuleRows.Row b = rows.add();
                b.value.put("7");
                press(b.name, "ENTER");
                assertTrue(rows.wrong.isVisible());
                assertEquals("Dòng này chưa có tên header hoặc cookie nên chưa lưu.", rows.wrong.getText());
                b.name.setText("hai chữ");
                press(b.name, "ENTER");
                assertTrue(rows.wrong.getText().startsWith("Tên \"hai chữ\" có dấu cách"), rows.wrong.getText());
                b.name.setText("X-Branch");
                b.value.put(" 7\r\nX-Evil: 1 ");
                press(b.value, "ENTER");
                assertFalse(rows.wrong.isVisible());
                assertFalse(w.role("Moi").rules().get(1).value().contains("\n"), "one line stays one line");
                b.value.put("8");
                press(b.value, "ENTER");
                assertEquals(HeaderRule.of("X-Branch", "8", "REPLACE"), w.role("Moi").rules().get(1));
                b.value.put("");
                press(b.value, "ENTER");
                assertTrue(rows.wrong.getText().contains("chưa có giá trị"), rows.wrong.getText());
                press(b.value, "ESCAPE");
                assertEquals("8", b.value.value());
                assertFalse(rows.wrong.isVisible());

                javax.swing.JPopupMenu m = b.how.lines();
                List<javax.swing.JMenuItem> l = java.util.Arrays.stream(m.getComponents()).filter(javax.swing.JMenuItem.class::isInstance).map(javax.swing.JMenuItem.class::cast).toList();
                assertEquals(List.of("Thay header", "Thêm header", "Xóa header", "Đặt cookie", "Xóa cookie"), l.stream().map(javax.swing.JMenuItem::getText).toList());
                l.get(2).doClick(0);
                assertEquals(RuleMode.REMOVE, w.role("Moi").rules().get(1).mode());
                assertFalse(b.value.isEditable());
                l.get(3).doClick(0);
                assertEquals(HeaderRule.of("X-Branch", "8", "COOKIE_SET"), w.role("Moi").rules().get(1), "the value is still there");

                rows.add();
                b.bin.doClick(0);
                assertEquals(List.of(token("abcdefghijkl")), w.role("Moi").rules());
                assertEquals(2, rows.rows().size(), "the empty line stays");
                press(rows.rows().get(1).name, "ESCAPE");
                assertEquals(1, rows.rows().size());
                assertTrue(w.p.undo());
                assertEquals(2, w.role("Moi").rules().size());
            });
        }
    }

    @Test
    void whatIsBeingTypedStaysWhenThePageIsReadAgain() throws Exception {
        try (World w = new World(dir, some(), "/api/me")) {
            w.act(() -> {
                w.p.selectRole(1);
                RoleForm f = w.p.form;
                RuleRows.Row r = f.rows.add();
                r.name.setText("X-Nua");
                f.name.setText("Kho dang go");
                f.tenant.setText("hn-dang-go");
                f.rows.rows().get(0).value.focusGained(null);
                f.rows.rows().get(0).value.setText("Bearer dang-go");
                w.p.reload();
                w.ui.tick(true);
                assertEquals("X-Nua", f.rows.rows().get(2).name.getText());
                assertEquals("Kho dang go", f.name.getText());
                assertEquals("hn-dang-go", f.tenant.getText());
                assertEquals("Bearer dang-go", f.rows.rows().get(0).value.value());
                assertEquals(some().get(1).rules().get(1), w.e.roles().get(1).rules().get(1), "and nothing of it is kept yet");
                assertTrue(w.p.undo(), "all of it goes back at once");
                assertEquals("KhoHaNoi", f.name.getText());
                assertEquals("hn", f.tenant.getText());
                assertEquals(2, f.rows.rows().size());
                assertFalse(w.p.undo(), "nothing was changed");
            });
        }
    }

    // ------------------------------------------------------------------ taken back
    @Test
    void anyRowOfChangesCanBeTakenBack() throws Exception {
        for (int seed = 0; seed < Integer.getInteger("seeds", 12); seed++) {
            Random x = new Random(seed);
            try (World w = new World(Files.createDirectory(dir.resolve("s" + seed)), some(), "/api/me", "/api/b")) {
                int s = seed;
                w.ui.setConfirmHook(q -> true);
                w.act(() -> w.e.applyRoleScope(w.names(), true, themythofcrawl.model.RoleScopes.Scope.GLOBAL, List.of(), true));
                w.act(() -> {
                    Deque<String> was = new ArrayDeque<>();
                    StringBuilder did = new StringBuilder("seed " + s);
                    for (int i = 0; i < 60; i++) {
                        String now = state(w);
                        int n = w.e.roles().count(), at = n == 0 ? -1 : x.nextInt(n);
                        w.p.selectRole(at);
                        int k = x.nextInt(12);
                        did.append(' ').append(k).append(':').append(at);
                        switch (k) {
                            case 0 -> w.p.addRole(role("Them_" + i, token("t" + i)), false);
                            case 1 -> w.p.removePicked();
                            case 2 -> {
                                w.p.form.name.setText("Ten_" + x.nextInt(6));
                                w.p.form.keepName();
                            }
                            case 3 -> w.p.toggle(1 + Math.max(0, at) >= w.p.roleTable().getRowCount() ? 0 : 1 + Math.max(0, at));
                            case 4 -> w.p.form.tier.setSelectedItem(Role.Tier.values()[x.nextInt(6)]);
                            case 5 -> w.p.move(x.nextBoolean() ? 1 : -1);
                            case 6 -> w.p.copyPicked();
                            case 7 -> w.p.strip();
                            case 8 -> {
                                w.p.selectOriginal();
                                w.p.setRules(w.p.form.shown(), List.of(token("crawl" + x.nextInt(3))), "Đã đổi");
                            }
                            case 9 -> {
                                w.p.selectOriginal();
                                w.p.flipCrawl();
                            }
                            case 10 -> RoleDialogs.take(w.ui, w.p, List.of(role("Admin", token("file" + i)), role("File_" + i % 3)), x.nextInt(5) == 0);
                            default -> {
                                w.p.form.tenant.setText("t" + x.nextInt(3));
                                w.p.form.keepTenant();
                            }
                        }
                        w.p.form.back();
                        if (!state(w).equals(now)) {
                            was.push(now);
                        }
                        assertTrue(w.p.roleTable().getRowCount() == w.e.roles().count() + 1, did.toString());
                    }
                    int n = 0;
                    while (!was.isEmpty() && n++ < 50) {
                        assertTrue(w.p.undo(), did + " at " + n);
                        assertEquals(was.pop(), state(w), did + " at " + n);
                    }
                    if (was.isEmpty()) {
                        assertFalse(w.p.undo());
                    }
                });
            }
        }
    }

    /** Everything a change may touch: the roles, the crawl account, and the rows of the captured APIs. */
    private static String state(World w) {
        StringBuilder b = new StringBuilder(Roles.toJson(w.e.roles().all())).append(w.e.originalProfile());
        for (ApiGroup g : w.e.groups()) {
            b.append(g.results().stream().map(r -> r.roleKey()).toList());
        }
        return b.toString();
    }

    @Test
    void aChangeFromElsewhereIsNotUndoneByMistake() throws Exception {
        try (World w = new World(dir, some(), "/api/me")) {
            w.act(() -> {
                w.p.selectRole(0);
                w.p.removePicked();
                assertEquals("Đã xóa Admin", w.ui.toastPane.lastMessage());
                List<Role> other = new ArrayList<>(w.e.roles().all());
                other.add(role("TuMayKhac"));
                w.e.roles().setAll(other);
                assertFalse(w.p.undo());
                assertEquals("TuMayKhac", w.names().get(5));
                assertEquals(6, w.e.roles().count(), "it stays as the other place left it");
            });
        }
    }

    @Test
    void theButtonOfAMessageTakesBackThatChangeOnly() throws Exception {
        try (World w = new World(dir, some(), "/api/me")) {
            w.act(() -> {
                w.p.selectRole(0);
                w.p.removePicked();
                w.p.selectRole(0);
                w.p.form.tier.setSelectedItem(Role.Tier.GUEST);
                List<Role> now = w.e.roles().all();
                w.ui.toastPane.triggerAction();
                assertEquals(now, w.e.roles().all(), "something was changed after it");
                assertTrue(w.p.undo() && w.p.undo());
                assertEquals(6, w.e.roles().count());
                w.p.selectRole(0);
                w.p.removePicked();
                w.ui.toastPane.triggerAction();
                assertEquals(some().stream().map(Role::name).toList(), w.names());
            });
        }
    }

    @Test
    void aRoleThatGetsAnotherNameTakesItsResultsAlongAndBack() throws Exception {
        try (World w = new World(dir, some(), "/api/me", "/api/b")) {
            w.act(() -> {
                w.e.applyRoleScope(List.of("Admin"), true, themythofcrawl.model.RoleScopes.Scope.GLOBAL, List.of(), true);
                ApiGroup g = w.e.groups().get(0);
                w.e.putBug(g, BugMark.create(BugMark.Type.IDOR, BugMark.Severity.HIGH, BugMark.Status.SUSPECT, "Admin", "", "An"));
                w.e.setCrawlRoleOverride("Admin");
                w.p.selectRole(0);
                w.p.form.name.setText("QuanTri");
                w.p.form.keepName();
                assertTrue(g.results().stream().anyMatch(r -> "QuanTri".equals(r.roleKey())) && g.results().stream().noneMatch(r -> "Admin".equals(r.roleKey())));
                assertEquals("QuanTri", g.bugs().get(0).role());
                assertEquals("QuanTri", w.e.crawlRoleOverride());
                assertTrue(w.p.undo());
                assertTrue(g.results().stream().anyMatch(r -> "Admin".equals(r.roleKey())) && g.results().stream().noneMatch(r -> "QuanTri".equals(r.roleKey())));
                assertEquals("Admin", g.bugs().get(0).role());
                assertEquals("Admin", w.e.crawlRoleOverride());
                assertEquals("Admin", w.p.form.name.getText());
            });
        }
    }

    @Test
    void theResultsOfADeletedRoleNeverMixWithThoseOfAnother() throws Exception {
        try (World w = new World(dir, some(), "/api/me", "/api/b")) {
            w.act(() -> {
                w.e.applyRoleScope(List.of("Admin", "Support"), true, themythofcrawl.model.RoleScopes.Scope.GLOBAL, List.of(), true);
                ApiGroup g = w.e.groups().get(0);
                w.e.putBug(g, BugMark.create(BugMark.Type.IDOR, BugMark.Severity.HIGH, BugMark.Status.SUSPECT, "Admin", "", "An"));
                List<String> was = g.results().stream().map(r -> r.roleKey()).toList();
                w.p.selectRole(0);
                w.p.removePicked();
                w.p.selectRole(1);
                assertEquals("Support", w.p.form.name.getText());
                w.p.form.name.setText("Admin");
                w.p.form.keepName();
                List<String> now = g.results().stream().map(r -> r.roleKey()).toList();
                assertEquals(1, now.stream().filter("Admin"::equals).count(), now.toString());
                assertTrue(now.contains("Admin (cũ)"), now.toString());
                assertEquals("Admin (cũ)", g.bugs().get(0).role(), "the bug was found with the other account");
                assertTrue(w.p.undo() && w.p.undo());
                assertEquals(was, g.results().stream().map(r -> r.roleKey()).toList());
                assertEquals("Admin", g.bugs().get(0).role());
            });
        }
    }

    // ------------------------------------------------------------------ more than one, keys, order
    @Test
    void severalAtOnceAndTheKeys() throws Exception {
        try (World w = new World(dir, some(), "/api/me")) {
            w.act(() -> {
                JTable t = w.p.roleTable();
                t.setRowSelectionInterval(1, 3);
                press(t, "SPACE");
                assertEquals(List.of(false, false, false, true, true, false), w.e.roles().all().stream().map(Role::enabled).toList());
                press(t, "SPACE");
                assertEquals(List.of(true, true, true, true, true, false), w.e.roles().all().stream().map(Role::enabled).toList());
                w.p.selectRole(1);
                press(t, "alt UP");
                assertEquals(List.of("KhoHaNoi", "Admin", "Support", "KhachHang", "Moi", "Khach"), w.names());
                assertEquals(1, t.getSelectedRow(), "it goes along");
                press(t, "alt UP");
                assertEquals("KhoHaNoi", w.names().get(0));
                press(t, "alt DOWN");
                assertEquals("Admin", w.names().get(0));
                t.setRowSelectionInterval(0, 2);
                press(t, "DELETE");
                assertEquals(List.of("Support", "KhachHang", "Moi", "Khach"), w.names(), "the crawl account cannot go");
                press(w.p.panel, "ctrl Z");
                assertEquals(6, w.e.roles().count());
                t.setRowSelectionInterval(0, 0);
                press(t, "DELETE");
                assertEquals(6, w.e.roles().count());
                w.p.table.sort(2);
                w.p.selectRole(5);
                List<String> was = w.names();
                press(t, "alt UP");
                assertEquals(was, w.names(), "another order on screen than in the list");
            });
        }
    }

    @Test
    void twoRolesOfOneNameAreTwoRoles() throws Exception {
        try (World w = new World(dir, List.of(role("A", token("1")), role("A", token("2")), role("B")), "/api/me")) {
            w.act(() -> {
                assertEquals(4, w.p.roleTable().getRowCount());
                w.p.selectRole(1);
                assertEquals("Bearer 2", w.p.form.rows.rows().get(0).value.value());
                w.p.form.tier.setSelectedItem(Role.Tier.ADMIN);
                assertEquals(Role.Tier.ADMIN, w.e.roles().get(1).tier());
                assertFalse(w.e.roles().get(0).tier() == Role.Tier.ADMIN);
                w.p.form.name.setText("A2");
                w.p.form.keepName();
                assertEquals(List.of("A", "A2", "B"), w.names());
                assertEquals("Bearer 2", w.e.roles().get(1).rules().get(0).value());
                assertTrue(w.p.undo());
                w.p.selectRole(0);
                w.p.removePicked();
                assertEquals(List.of("A", "B"), w.names());
                assertEquals("Bearer 2", w.e.roles().get(0).rules().get(0).value());
            });
        }
    }

    // ------------------------------------------------------------------ the APIs that were captured before
    @Test
    void aNewRoleIsOfferedToWhatWasCaptured() throws Exception {
        try (World w = new World(dir, List.of(role("A", token("1"))), "/api/me", "/api/b", "/api/c")) {
            w.act(() -> w.p.addRole(role("Moi", token("2")), false));
            assertTrue(w.ui.toastPane.lastMessage().startsWith("Đã thêm Moi. 3 API đã bắt chưa có vai trò này"), w.ui.toastPane.lastMessage());
            assertTrue(w.e.groups().stream().noneMatch(g -> g.results().stream().anyMatch(r -> "Moi".equals(r.roleKey()))));
            w.act(() -> w.p.addToCaptured(List.of("Moi")));
            w.idle();
            assertTrue(w.e.groups().stream().allMatch(g -> g.results().stream().anyMatch(r -> "Moi".equals(r.roleKey()))));
            w.act(() -> w.p.addRole(role("Ba", token("3")), true));
            w.idle();
            assertTrue(w.e.groups().stream().allMatch(g -> g.results().stream().anyMatch(r -> "Ba".equals(r.roleKey()))));
            assertTrue(w.site.sent.isEmpty(), "nothing was sent");
            w.act(() -> {
                w.p.selectRole(2);
                assertEquals("Ba", w.p.form.name.getText());
            });
        }
    }

    @Test
    void theCrawlAccount() throws Exception {
        try (World w = new World(dir, some(), "/api/me", "/api/b")) {
            w.act(() -> {
                w.p.selectOriginal();
                RoleForm f = w.p.form;
                assertFalse(f.name.isEditable());
                assertFalse(f.tier.isVisible());
                assertFalse(f.tenant.isVisible());
                assertTrue(f.none.getText().contains("gửi đúng như lúc bắt"));
                RuleRows.Row r = f.rows.add();
                r.name.setText("Authorization");
                r.value.put("Bearer NEWCRAWLTOKEN");
                press(r.name, "ENTER");
                assertEquals(List.of(token("NEWCRAWLTOKEN")), w.e.originalProfile().rules());
                assertTrue(w.e.originalProfile().enabled());
                assertEquals("Bật", w.cell(0, 1));
                assertEquals("Token", w.cell(0, 3));
                assertTrue(f.beforeWords.getText().startsWith("2 API đã bắt vẫn gửi như cũ"), f.beforeWords.getText());
                w.p.toggle(0);
                assertFalse(w.e.originalProfile().enabled());
                assertEquals("Giữ nguyên request lúc bắt", w.cell(0, 3));
                w.p.toggle(0);
                f.before.doClick(0);
            });
            w.idle();
            w.act(() -> {
                assertTrue(w.e.groups().stream().allMatch(g -> new String(w.e.requestOf(g, g.origResult()), StandardCharsets.ISO_8859_1).contains("NEWCRAWLTOKEN")));
                assertFalse(w.p.form.before.getParent().getParent().getParent().getParent().isVisible() && w.p.form.shown().before() > 0);
                assertEquals(0, w.p.form.shown().before());
                w.p.form.rows.rows().get(0).bin.doClick(0);
                assertTrue(w.e.originalProfile().rules().isEmpty());
                assertEquals("", w.cell(0, 1));
                w.p.copyPicked();
                assertEquals("Tài khoản crawl_2", w.names().get(0).isEmpty() ? "" : w.names().stream().filter(n -> n.startsWith("Tài khoản")).findFirst().orElse(""));
            });
        }
    }

    @Test
    void whatOfTheCrawlAccountGoesAlongIsSaid() throws Exception {
        try (World w = new World(dir, List.of(role("B", HeaderRule.of("X-Tenant-ID", "b", "REPLACE")), role("C", token("c")), role("Moi")), "/api/me")) {
            String req = "GET /api/x HTTP/1.1\r\nHost: shop.test\r\nAuthorization: Bearer CRAWL\r\nX-Org-Tenant: hn\r\nCookie: JSESSIONID=abc; _ga=1; theme=dark\r\n\r\n";
            w.e.process(new Engine.Message(V70MultiRoleTeamTest.SVC, req.getBytes(StandardCharsets.ISO_8859_1), "HTTP/1.1 200 OK\r\n\r\n{}".getBytes(StandardCharsets.ISO_8859_1), "https://shop.test/api/x"), "Proxy", true,
                    w.e.activeBranch().id());
            w.act(w.p::read);
            w.idle();
            w.act(() -> {
                w.p.selectRole(0);
                RoleForm f = w.p.form;
                assertEquals("Request vẫn mang Authorization và cookie JSESSIONID của tài khoản crawl, nên server có thể trả lời như với tài khoản đó.", f.leftWords.getText());
                f.dropLeft();
                assertEquals(3, w.role("B").rules().size());
                assertEquals("", f.leftWords.getText());
                w.p.selectRole(1);
                assertTrue(f.leftWords.getText().startsWith("Request vẫn mang cookie JSESSIONID của"), f.leftWords.getText());
                w.p.selectRole(2);
                assertTrue(f.none.isVisible());
                f.tenant.setText("sg");
                f.keepTenant();
                assertEquals("X-Org-Tenant", w.role("Moi").rules().get(0).name(), "the header this site uses");
            });
        }
    }

    // ------------------------------------------------------------------ a login put in
    @Test
    void aLoginIsPastedAndUsed() throws Exception {
        try (World w = new World(dir, some(), "/api/me")) {
            String t = jwt("an.nguyen", 90);
            w.act(() -> {
                LoginForm f = new LoginForm(() -> { });
                assertTrue(f.rules().isEmpty());
                assertFalse(f.unknown());
                f.area.setText("xin chào");
                assertTrue(f.unknown());
                assertTrue(f.said.getText().startsWith("Chưa nhận ra token hay cookie nào."), f.said.getText());
                f.area.setText(t);
                assertEquals(List.of(token(t)), f.rules());
                assertTrue(f.said.getText().startsWith("Nhận ra Token của an.nguyen, dùng được đến "), f.said.getText());
                assertFalse(f.only.isVisible());
                f.area.setText("curl 'https://shop.test/api' -H 'Authorization: Bearer " + jwt("x", -5) + "' -H 'Cookie: SESSION=abcdef123456; _ga=GA1' -H 'Accept: */*'");
                assertTrue(f.said.getText().contains("đã hết hạn lúc"), f.said.getText());
                assertTrue(f.only.isVisible());
                List<HeaderRule> only = f.rules();
                assertTrue(only.stream().anyMatch(r -> r.name().equals("Cookie") && r.mode() == RuleMode.REPLACE && r.value().equals("SESSION=abcdef123456")), only.toString());
                f.only.setSelected(false);
                assertTrue(f.rules().stream().anyMatch(r -> r.name().equals("SESSION") && r.mode() == RuleMode.COOKIE_SET));
                f.found.tick(List.of());
                assertTrue(f.rules().isEmpty());
                assertTrue(f.said.getText().endsWith("Chọn ít nhất một dòng."), f.said.getText());
                for (String s : ListWorld.texts(f.panel)) {
                    assertFalse(s.contains("abcdef123456") && !s.startsWith("curl"), s);
                }

                RoleDialogs.Add a = new RoleDialogs.Add(7, 3);
                assertEquals("07_", a.name.getText());
                assertTrue(a.wrong(w.e).startsWith("Hãy gõ tên vai trò"), a.wrong(w.e));
                a.name.setText("07_admin2");
                assertEquals(Role.Tier.ADMIN, a.tier.getSelectedItem());
                a.name.setText("07_khach");
                assertEquals(Role.Tier.GUEST, a.tier.getSelectedItem());
                assertTrue(a.bare.isVisible());
                assertEquals(2, a.value().rules().size());
                assertNull(a.wrong(w.e));
                a.tier.setSelectedItem(Role.Tier.STAFF);
                a.name.setText("Admin");
                assertEquals(Role.Tier.STAFF, a.tier.getSelectedItem(), "chosen is chosen");
                assertEquals("Đã có vai trò tên Admin.", a.wrong(w.e));
                a.name.setText("08_x");
                a.login.area.setText("hmm");
                assertTrue(a.wrong(w.e).startsWith("Chưa nhận ra đăng nhập"));
                a.login.area.setText(t);
                assertNull(a.wrong(w.e));
                assertEquals(List.of(token(t)), a.value().rules());
            });
        }
    }

    @Test
    void theLoginsInWhatWasCaptured() throws Exception {
        try (World w = new World(dir, List.of(), "/api/me", "/api/b")) {
            String mine = jwt("lan", 20), other = jwt("minh", 60);
            String[][] msgs = {
                {"POST /api/login HTTP/1.1\r\nHost: shop.test\r\nContent-Type: application/json\r\n\r\n{\"u\":\"minh\"}",
                    "HTTP/1.1 200 OK\r\nSet-Cookie: SESSION=s-9f8e7d6c5b; Path=/; HttpOnly\r\nContent-Type: application/json\r\n\r\n{\"accessToken\":\"" + other + "\"}"},
                {"GET /api/orders HTTP/1.1\r\nHost: shop.test\r\nAuthorization: Bearer " + mine + "\r\nCookie: _ga=1; JSESSIONID=AAAA1111BBBB\r\nX-Csrf-Token: zzz\r\n\r\n", "HTTP/1.1 200 OK\r\n\r\n{}"},
                {"GET /api/orders/2 HTTP/1.1\r\nHost: shop.test\r\nAuthorization: Bearer " + mine + "\r\n\r\n", "HTTP/1.1 200 OK\r\n\r\n{}"}};
            for (String[] m : msgs) {
                w.e.process(new Engine.Message(V70MultiRoleTeamTest.SVC, m[0].getBytes(StandardCharsets.ISO_8859_1), m[1].getBytes(StandardCharsets.ISO_8859_1), "https://shop.test" + m[0].split(" ")[1]), "Proxy", true,
                        w.e.activeBranch().id());
            }
            List<LoginScan.Found> l = LoginScan.of(w.e.groups());
            List<String> values = l.stream().map(x -> x.rule().value()).toList();
            assertEquals(Set.of("Bearer " + mine, "Bearer " + other, "AAAA1111BBBB", "zzz", "s-9f8e7d6c5b", "Bearer CRAWL"), Set.copyOf(values), "what only counts visitors is left out");
            assertEquals(6, l.size(), "each once");
            assertEquals("Bearer " + mine, values.get(0), "the newest first");
            assertTrue(l.get(0).from().startsWith("Gửi ở API ") && l.get(0).from().endsWith("GET /api/orders/2"), l.get(0).from());
            assertTrue(l.stream().filter(x -> x.rule().value().endsWith(other)).findFirst().orElseThrow().from().startsWith("Trả về ở "));
            w.act(() -> {
                TickTable.Row<HeaderRule> r = RoleDialogs.row(l.get(0));
                assertEquals("lan", r.cells().get(3).text());
                assertTrue(r.cells().get(4).text().startsWith("Còn "));
                assertTrue(r.cells().stream().noneMatch(c -> c.text().contains(mine)));
            });
        }
    }

    // ------------------------------------------------------------------ is it still logged in
    private static RoleCheck check(World w, String... only) throws Exception {
        return ListWorld.get(() -> new RoleCheck(w.ui, w.p, only.length == 0 ? null : List.of(only)));
    }

    private static void run(World w, RoleCheck c) throws Exception {
        w.act(c::start);
        for (int i = 0; i < 500 && ListWorld.get(c::running); i++) {
            Thread.sleep(5);
        }
        assertFalse(ListWorld.get(c::running));
    }

    @Test
    void aCheckSendsOneRequestForEachTickedRole() throws Exception {
        List<Role> l = List.of(role("A", token("good")), role("B", token("dead")), new Role("Tat", false, List.of(token("off"))), role("KhongDangNhap", HeaderRule.of("Authorization", "", "REMOVE")));
        try (World w = new World(dir, l, "/api/orders", "/api/me")) {
            w.site.good.add("good");
            RoleCheck c = check(w);
            w.act(() -> {
                assertEquals("/api/me", c.sample().path(), "what tells who is logged in");
                assertEquals(Set.of(RoleCheck.NOBODY, "A", "B"), c.table.ticked(), "the ones that are on and have a login");
                assertEquals("Gửi 3 request", c.go.getText());
            });
            run(w, c);
            assertEquals(3, w.site.sent.size());
            assertFalse(w.site.sent.get(0).contains("Authorization"), "the first one goes without a login: " + w.site.sent.get(0));
            assertTrue(w.site.sent.get(1).contains("Bearer good") && w.site.sent.get(2).contains("Bearer dead"));
            w.act(() -> {
                assertEquals("B cần đăng nhập lại. Mở vai trò rồi bấm Dán đăng nhập.", c.words());
                assertEquals("Dùng được", w.cell(1, 4));
                assertEquals("Hết hạn", w.cell(2, 4));
                assertEquals(List.of("B"), w.p.expiredEnabledRoles());
                w.p.selectRole(1);
                assertTrue(w.p.form.lasts.getText().contains("Hết hạn, mã 401 lúc "), w.p.form.lasts.getText());
                w.p.setRules(w.p.form.shown(), List.of(token("good2")), "Đã đổi đăng nhập");
                assertEquals("Không rõ hạn", w.cell(2, 4), "the answer was about the old login");
                assertTrue(w.p.expiredEnabledRoles().isEmpty());
                assertTrue(w.p.undo());
                assertEquals("Hết hạn", w.cell(2, 4));
            });
            assertTrue(w.e.groups().stream().allMatch(g -> g.results().stream().noneMatch(r -> r.status() != null)), "it is no result of an API");
        }
    }

    @Test
    void anApiEverybodyCanCallSaysNothing() throws Exception {
        try (World w = new World(dir, List.of(role("A", token("good"))), "/api/me")) {
            w.site.good.addAll(Set.of("good", ""));
            RoleCheck c = check(w);
            run(w, c);
            assertTrue(c.words().startsWith("API này trả lời cả khi không đăng nhập"), c.words());
        }
    }

    @Test
    void aCheckCanBeStoppedAndASiteThatIsNotThereIsNoDeadSession() throws Exception {
        List<Role> l = new ArrayList<>();
        for (int i = 0; i < 40; i++) {
            l.add(role("R" + i, token("t" + i)));
        }
        try (World w = new World(dir, l, "/api/me")) {
            RoleCheck c = check(w);
            java.util.concurrent.atomic.AtomicInteger n = new java.util.concurrent.atomic.AtomicInteger();
            w.site.during = () -> {
                if (n.incrementAndGet() == 5) {
                    javax.swing.SwingUtilities.invokeLater(c::stop);
                    try {
                        Thread.sleep(60);
                    } catch (InterruptedException ex) {
                        Thread.currentThread().interrupt();
                    }
                }
            };
            run(w, c);
            assertEquals(5, w.site.sent.size(), "the one on its way comes in, no other is sent");
            w.site.during = () -> {
                throw new IllegalStateException("không có mạng");
            };
            RoleCheck d = check(w, "R30");
            run(w, d);
            assertTrue(d.words().contains("request không tới được site"), d.words());
            w.act(() -> {
                assertFalse(w.p.expiredEnabledRoles().contains("R30"));
                assertEquals("Lỗi kết nối", RoleDialogs.said(new Engine.ProbeResult("x", null, 0, "không có mạng")));
            });
        }
    }

    @Test
    void theApiForACheck() throws Exception {
        try (World w = new World(dir, List.of(), "/app/me.js", "/api/v1/orders/7/items", "/api/news")) {
            assertEquals("/api/news", RoleCheck.best(w.e.groups()).path());
            w.e.process(V70MultiRoleTeamTest.msg("GET", "/api/v2/users/current?x=1", "CRAWL"), "Proxy", true, w.e.activeBranch().id());
            assertEquals("/api/v2/users/current?x=1", RoleCheck.best(w.e.groups()).path());
            assertNull(RoleCheck.best(List.of()));
            RoleCheck c = check(w);
            w.act(() -> assertTrue(c.go.isEnabled()));
        }
        try (World w = new World(Files.createDirectory(dir.resolve("b")), List.of(role("A", token("1"))))) {
            RoleCheck c = check(w);
            w.act(() -> {
                assertFalse(c.go.isEnabled(), "nothing to send");
                assertEquals("Chưa có API GET nào trả về 200", c.api.getText());
                c.start();
            });
            assertTrue(w.site.sent.isEmpty());
        }
    }

    // ------------------------------------------------------------------ files, two side by side
    @Test
    void rolesFromAFile() throws Exception {
        try (World w = new World(dir, some(), "/api/me")) {
            Path f = dir.resolve("r.json");
            Files.writeString(f, Roles.toJson(List.of(role("ADMIN", token("tu-file")), role("Tài khoản crawl", token("x")), role(" "), role("Moi2"))));
            RoleDialogs.FileRead r = RoleDialogs.read(f.toFile());
            assertNull(r.wrong());
            w.act(() -> {
                RoleDialogs.take(w.ui, w.p, r.roles(), false);
                assertEquals("Admin", w.names().get(0), "the results stay with the name that is there");
                assertEquals("Bearer tu-file", w.e.roles().get(0).rules().get(0).value());
                assertEquals(9, w.e.roles().count());
                assertTrue(w.names().stream().allMatch(n -> w.e.wrongRoleName(n, n) == null), w.names().toString());
                assertTrue(w.p.undo());
                assertEquals(some().size(), w.e.roles().count());
                RoleDialogs.take(w.ui, w.p, r.roles(), true);
                assertEquals(4, w.e.roles().count());
            });
            for (String bad : new String[] {"", "{", "[]", "{\"roles\":{}}", "{\"a\":1}", "\u0000\u0001", "<html>"}) {
                Files.writeString(f, bad);
                assertNotNull(RoleDialogs.read(f.toFile()).wrong(), bad);
            }
            Files.write(f, new byte[] {(byte) 0xff, (byte) 0xfe, 1, 2});
            assertEquals("file không phải chữ UTF-8.", RoleDialogs.read(f.toFile()).wrong());
            assertTrue(RoleDialogs.read(dir.resolve("khong-co.json").toFile()).wrong().startsWith("Không thấy file"));
        }
    }

    @Test
    void aFileWithoutLoginsHasNone() {
        String t = jwt("x", 5);
        Role r = new Role("A", true, List.of(token(t), HeaderRule.of("SESSION", "abcdef", "COOKIE_SET"), HeaderRule.of("X-Tenant-ID", "hn", "REPLACE"), HeaderRule.of("X-User", t, "REPLACE"), HeaderRule.of("Cookie", "", "REMOVE")));
        String json = Roles.toJson(List.of(RoleDialogs.open(r)));
        assertFalse(json.contains(t) || json.contains("abcdef"), json);
        assertTrue(json.contains("X-Tenant-ID") && json.contains("hn") && json.contains("Cookie"), json);
    }

    @Test
    void twoRolesSideBySide() {
        Role a = role("A", token("one"), HeaderRule.of("X-Tenant-ID", "hn", "REPLACE"), HeaderRule.of("S", "1", "COOKIE_SET"), HeaderRule.of("X-Only", "a", "REPLACE")),
                b = role("B", HeaderRule.of("authorization", "Bearer two", "REPLACE"), HeaderRule.of("x-tenant-id", "hn", "REPLACE"), HeaderRule.of("S", "", "COOKIE_REMOVE"), HeaderRule.of("S", "1", "REPLACE"));
        assertEquals(List.of("Authorization: Khác giá trị", "X-Tenant-ID: Giống nhau", "S: Khác cách", "X-Only: Chỉ A", "S: Chỉ B"),
                RoleDialogs.pairs(a, b).stream().map(p -> p.name() + ": " + p.said("A", "B")).toList());
        assertTrue(RoleDialogs.pairs(role("A"), role("B")).isEmpty());
        assertTrue(RoleDialogs.pairs(a, a).stream().allMatch(RoleDialogs.Pair::same));
    }

    // ------------------------------------------------------------------ large, narrow, dark
    @Test
    @Speed
    void manyRolesAndLongNames() throws Exception {
        List<Role> l = new ArrayList<>();
        for (int i = 0; i < 400; i++) {
            l.add(new Role("Vai_tro_co_ten_rat_dai_cua_chi_nhanh_mien_Trung_va_Tay_Nguyen_" + i, i % 3 > 0, List.of(token(jwt("u" + i, i - 100)), HeaderRule.of("X-Tenant-ID", "t" + i, "REPLACE"))));
        }
        try (World w = new World(dir, l, "/api/me")) {
            w.act(() -> {
                long best = Long.MAX_VALUE;
                for (int i = 0; i < 10; i++) {
                    long t = System.nanoTime();
                    w.p.reload();
                    best = Math.min(best, System.nanoTime() - t);
                }
                assertTrue(best < 60_000_000, "reading 400 roles took " + best / 1_000_000 + " ms");
                w.p.selectRole(399);
                w.p.table.sort(4);
                assertEquals("Hết hạn", w.cell(0, 4).isEmpty() ? w.cell(1, 4) : w.cell(0, 4), "what needs something first");
                assertEquals(l.get(399).name(), w.p.form.name.getText(), "it stays picked");
                for (int[] s : new int[][] {{1200, 700}, {760, 500}, {420, 300}, {1200, 60}}) {
                    w.p.panel.setSize(s[0], s[1]);
                    lay(w.p.panel);
                    BufferedImage img = new BufferedImage(s[0], s[1], BufferedImage.TYPE_INT_RGB);
                    w.p.panel.paint(img.getGraphics());
                }
            });
        }
    }

    private static void lay(java.awt.Container c) {
        c.doLayout();
        for (java.awt.Component k : c.getComponents()) {
            if (k instanceof java.awt.Container x) {
                lay(x);
            }
        }
    }

    @Test
    void theLinesOfARoleFitInAnyWidth() throws Exception {
        try (World w = new World(dir, some(), "/api/me")) {
            w.act(() -> {
                w.p.selectRole(5);
                RuleRows rows = w.p.form.rows;
                rows.add();
                for (int width = 240; width <= 900; width += 20) {
                    rows.setSize(width, 2000);
                    rows.doLayout();
                    int high = rows.getPreferredSize().height;
                    List<java.awt.Rectangle> all = new ArrayList<>();
                    for (java.awt.Component c : rows.getComponents()) {
                        if (c.isVisible()) {
                            java.awt.Rectangle b = c.getBounds();
                            assertTrue(b.x >= 0 && b.x + b.width <= width && b.y + b.height <= high, width + ": " + b);
                            assertTrue(all.stream().noneMatch(b::intersects), width + ": " + b);
                            all.add(b);
                        }
                    }
                    assertTrue(all.size() >= 10, width + ": " + all.size());
                }
            });
        }
    }

    @Test
    void theMenusSayWhatCanBeDone() throws Exception {
        try (World w = new World(dir, some(), "/api/me")) {
            w.act(() -> {
                w.p.selectRole(0);
                List<String> one = words(w.p.roleMenu());
                assertTrue(one.containsAll(List.of("Dán đăng nhập...", "Lấy từ API đã bắt...", "Bỏ token và cookie", "Kiểm tra phiên...", "Tắt", "Bật hoặc tắt ở một số nhánh, API...", "Sửa tên", "Nhân bản", "Đưa lên", "Đưa xuống",
                        "So sánh với vai trò khác...", "Xóa")), one.toString());
                assertTrue(one.stream().filter(x -> !x.isEmpty()).count() <= 12, one.toString());
                w.p.selectOriginal();
                assertFalse(words(w.p.roleMenu()).contains("Xóa"));
                w.p.roleTable().setRowSelectionInterval(1, 3);
                assertTrue(words(w.p.roleMenu()).contains("Xóa 3 vai trò"));
                assertTrue(words(w.p.pageMenu()).containsAll(List.of("Bật tất cả", "Tắt tất cả", "So sánh hai vai trò...", "Nạp 10 vai trò mẫu", "Nạp từ file JSON...", "Xuất ra file JSON...")));
                w.p.removePicked();
                assertTrue(words(w.p.pageMenu()).contains("Hoàn tác: Đã xóa 3 vai trò"), words(w.p.pageMenu()).toString());
            });
        }
    }

    private static List<String> words(ClusterMenu m) {
        return m.lines().stream().filter(javax.swing.JMenuItem.class::isInstance).map(c -> ((javax.swing.JMenuItem) c).getText()).toList();
    }

    @Test
    void theStateOfASessionInWords() {
        assertEquals(LoginLook.State.SAMPLE, LoginLook.session(Roles.template().get(0).rules(), 0).state());
        assertEquals(LoginLook.State.NONE, LoginLook.session(Roles.template().get(9).rules(), 0).state());
        assertEquals(LoginLook.State.UNKNOWN, LoginLook.session(List.of(token("MOT_TOKEN_THAT_123")), 0).state());
        for (Role r : Roles.template()) {
            assertNotNull(RolesPage.tone(r.tier()));
        }
        for (LoginLook.State s : LoginLook.State.values()) {
            assertNotNull(RolesPage.tone(s));
        }
        assertEquals("Bị chặn, mã 403", RoleDialogs.said(new Engine.ProbeResult("x", 403, 1, null)));
        assertEquals("Mã 500", RoleDialogs.said(new Engine.ProbeResult("x", 500, 1, null)));
        assertFalse(RolesPage.gone(new Engine.ProbeResult("x", null, 1, "mạng")));
    }
}
