package themythofcrawl.ui;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNotSame;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.awt.event.ActionEvent;
import java.awt.image.BufferedImage;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.Set;
import java.util.TreeMap;
import java.util.concurrent.atomic.AtomicReference;

import javax.swing.JCheckBox;
import javax.swing.JComponent;
import javax.swing.JTable;
import javax.swing.KeyStroke;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import themythofcrawl.Speed;
import themythofcrawl.app.Engine;
import themythofcrawl.core.AccessLook;
import themythofcrawl.core.AccessMatrix;
import themythofcrawl.core.AccessMatrix.Verdict;
import themythofcrawl.core.ExpectedAccess;
import themythofcrawl.model.ApiGroup;
import themythofcrawl.model.Blob;
import themythofcrawl.model.HeaderRule;
import themythofcrawl.model.ResultState;
import themythofcrawl.model.Role;
import themythofcrawl.model.RoleResult;

/**
 * V_16.21: Phân quyền > Ma trận. What a cell says is what the matrix found, the API stays in sight whatever is scrolled, what is picked
 * stays picked, and nothing slow runs on the EDT.
 */
class V1621MatrixPageTest {
    private static final String ADMIN = "01_Admin", STAFF = "02_NhanVien", GUEST = "03_Khach", OTHER = "04_ChiNhanhKhac";
    private static final String BIG = "{\"items\":[{\"id\":1,\"name\":\"alpha\",\"price\":100},{\"id\":2,\"name\":\"beta\",\"price\":250}],\"total\":2}";

    @TempDir
    Path dir;

    @AfterEach
    void asksAgain() {
        SiteSend.askAgain();
        SiteSend.asker = p -> SiteSend.Answer.CANCEL;
    }

    // ------------------------------------------------------------------ a small site
    private static List<Role> roles(String... names) {
        List<Role> out = new ArrayList<>();
        for (String n : names) {
            out.add(new Role(n, true, List.of(HeaderRule.of("Authorization", "Bearer " + n, "REPLACE"))));
        }
        return out;
    }

    private static ApiGroup api(Engine e, String method, String path) {
        return e.groups().stream().filter(g -> g.method().equals(method) && g.path().equals(path)).findFirst().orElseThrow(() -> new AssertionError(method + " " + path));
    }

    private static RoleResult of(ApiGroup g, String role) {
        return g.results().stream().filter(r -> role.equals(r.roleKey())).findFirst().orElseThrow(() -> new AssertionError(role));
    }

    private static void got(ApiGroup g, String role, int status, String body) {
        RoleResult r = of(g, role);
        r.setStatus(status);
        r.setState(ResultState.DONE);
        r.setResponse(Blob.of(("HTTP/1.1 " + status + " X\r\nContent-Type: application/json\r\n\r\n" + body).getBytes(StandardCharsets.UTF_8)));
        Audits.of(g);
    }

    /** The colours a group has after an answer came in. */
    private static final class Audits {
        static void of(ApiGroup g) {
            themythofcrawl.core.Audit.recalc(g);
        }
    }

    /** Four roles, one of them never used for crawling; every verdict there is stands somewhere. */
    private ListWorld world() throws Exception {
        ListWorld w = new ListWorld().open(dir);
        Engine e = w.t.engine;
        e.roles().setAll(roles(ADMIN, STAFF, GUEST, OTHER));
        for (ApiGroup g : e.groups()) {
            e.syncRoles(g);
            g.setOriginal(g.origRequest(), Blob.of(("HTTP/1.1 200 OK\r\n\r\n" + BIG).getBytes(StandardCharsets.UTF_8)));
            g.setSeenBy(g.path().contains("admin") || g.branch().equals(ListWorld.USER) ? List.of(ADMIN) : List.of(ADMIN, STAFF, GUEST));
        }
        ApiGroup stats = api(e, "GET", "/api/v1/admin/stats"), users = api(e, "GET", "/api/v1/users"), orders = api(e, "GET", "/api/v1/orders");
        got(stats, ADMIN, 200, BIG);
        got(stats, STAFF, 200, BIG);
        got(stats, GUEST, 403, "{}");
        got(stats, OTHER, 200, BIG);
        got(users, ADMIN, 200, BIG);
        got(users, STAFF, 200, "{\"error\":\"login\"}");
        got(users, GUEST, 401, "{}");
        got(users, OTHER, 500, "oops");
        got(orders, ADMIN, 200, BIG);
        got(orders, STAFF, 403, "{}");
        got(orders, GUEST, 200, BIG);
        w.act(() -> {
            w.t.ui.selectTab(w.t.ui.matrix.panel);
            w.t.ui.matrix.rebuild();
        });
        return w;
    }

    private static String cell(MatrixPage p, ApiGroup g, String role) {
        int c = p.table.model.findColumn(role);
        for (int r = 0; r < p.table.model.getRowCount(); r++) {
            if (String.valueOf(g.gid()).equals(text(p, r, 0))) {
                return text(p, r, c);
            }
        }
        throw new AssertionError("no line for API " + g.gid());
    }

    private static String text(MatrixPage p, int row, int column) {
        return String.valueOf(p.table.model.getValueAt(row, column));
    }

    private static List<String> heads(JTable t) {
        List<String> out = new ArrayList<>();
        for (int c = 0; c < t.getColumnCount(); c++) {
            out.add(t.getColumnName(c));
        }
        return out;
    }

    private static void key(JComponent on, String k) {
        Object n = on.getInputMap(JComponent.WHEN_FOCUSED).get(KeyStroke.getKeyStroke(k));
        n = n != null ? n : on.getInputMap(JComponent.WHEN_ANCESTOR_OF_FOCUSED_COMPONENT).get(KeyStroke.getKeyStroke(k));
        on.getActionMap().get(n).actionPerformed(new ActionEvent(on, 1, ""));
    }

    // ------------------------------------------------------------------ the words
    @Test
    void everyVerdictHasOneWordAndSaysWhyAndNothingElseThanTheMatrix() throws Exception {
        ListWorld w = world();
        try {
            MatrixPage p = w.t.ui.matrix;
            Engine e = w.t.engine;
            ApiGroup stats = api(e, "GET", "/api/v1/admin/stats"), users = api(e, "GET", "/api/v1/users"), orders = api(e, "GET", "/api/v1/orders");
            assertEquals(List.of("Đúng 200", "Cần xem 200", "Bị chặn 403", "Chưa rõ 200"), List.of(cell(p, stats, ADMIN), cell(p, stats, STAFF), cell(p, stats, GUEST), cell(p, stats, OTHER)));
            assertEquals(List.of("Đúng 200", "Khác 200", "Bị chặn 401", "Lỗi 500"), List.of(cell(p, users, ADMIN), cell(p, users, STAFF), cell(p, users, GUEST), cell(p, users, OTHER)));
            assertEquals(List.of("Đúng 200", "Mất quyền 403", "Đúng 200", "Chưa gửi"), List.of(cell(p, orders, ADMIN), cell(p, orders, STAFF), cell(p, orders, GUEST), cell(p, orders, OTHER)));
            AccessMatrix m = e.accessMatrix(e.groups());
            for (AccessMatrix.Row r : m.rows()) {
                for (String role : m.roles()) {
                    assertEquals(AccessLook.said(r.cells().get(role)), cell(p, r.group(), role), r.group().path() + " " + role);
                }
            }
            for (Verdict v : Verdict.values()) {
                AccessMatrix.Cell c = new AccessMatrix.Cell(ADMIN, v, 200, 0.98);
                for (boolean ruled : new boolean[] {false, true}) {
                    String why = AccessLook.why(c, ruled);
                    assertTrue(why.endsWith(".") && !why.contains("  ") && !why.contains("BAC") && !why.contains(" · "), v + ": " + why);
                }
                assertFalse(AccessLook.word(c).isBlank());
                assertEquals(v.finding, AccessLook.word(c).equals("Cần xem") || AccessLook.word(c).equals("Vi phạm"), v.name());
            }
            assertEquals(Verdict.values().length, java.util.Arrays.stream(Verdict.values()).map(v -> AccessLook.word(new AccessMatrix.Cell("", v, 200, -1))).distinct().count());
        } finally {
            w.t.close();
        }
    }

    @Test
    void aRoleThatIsOffForAnApiSaysSo() throws Exception {
        ListWorld w = world();
        try {
            ApiGroup orders = api(w.t.engine, "GET", "/api/v1/orders");
            w.t.engine.applyRoleScope(List.of(GUEST), false, themythofcrawl.model.RoleScopes.Scope.API, List.of(orders), true);
            w.act(w.t.ui.matrix::rebuild);
            assertEquals("Đang tắt", cell(w.t.ui.matrix, orders, GUEST));
            w.act(() -> w.t.ui.matrix.pick(orders, GUEST));
            assertTrue(ListWorld.get(() -> w.t.ui.matrix.foot.why.getText()).startsWith("Vai trò này đang tắt ở API này"));
            assertFalse(ListWorld.get(() -> w.t.ui.matrix.foot.send.isVisible() && w.t.ui.matrix.foot.send.isEnabled() && w.t.ui.matrix.foot.send.getText().contains(GUEST)
                    && shows(w.t.ui.matrix)), "nothing is sent as a role that is off");
        } finally {
            w.t.close();
        }
    }

    private static boolean shows(MatrixPage p) {
        return ((themythofcrawl.ui.kit.OneRow) p.foot.send.getParent()).wanted(p.foot.send);
    }

    // ------------------------------------------------------------------ narrowing
    @Test
    void theChipsCountWhatTheyShowAndGoTogetherWithTheSearch() throws Exception {
        ListWorld w = world();
        try {
            MatrixPage p = w.t.ui.matrix;
            int all = w.t.engine.groups().size();
            assertEquals(all, ListWorld.get(() -> p.table.ids().size()));
            assertEquals(String.valueOf(all), p.all.count());
            assertEquals("1", p.parts.get(AccessLook.Part.LOOK).count(), "one API has a cell to look at");
            w.act(() -> p.parts.get(AccessLook.Part.LOOK).doClick(0));
            assertEquals(List.of(String.valueOf(api(w.t.engine, "GET", "/api/v1/admin/stats").gid())), ListWorld.get(p.table::ids));
            assertTrue(ListWorld.get(() -> p.foot.total.getText()).startsWith("Đang xem 1 trong " + all + " API"), p.foot.total.getText());
            w.act(() -> p.parts.get(AccessLook.Part.UNSENT).doClick(0));
            assertEquals(all - 2, ListWorld.get(() -> p.table.ids().size()));
            w.act(() -> {
                p.search.setText("orders");
                p.fill();
            });
            long orders = w.t.engine.groups().stream().filter(g -> g.path().contains("orders")).count();
            assertEquals(orders, ListWorld.get(() -> p.table.ids().size()).longValue());
            w.act(() -> p.parts.get(AccessLook.Part.UNSENT).doClick(0));
            assertNull(p.only(), "a second click takes the filter off");
            w.act(() -> {
                p.search.setText("không có đâu");
                p.fill();
            });
            assertEquals("Không có API nào khớp", ListWorld.get(p.empty::title));
            assertEquals("Bỏ lọc", p.emptyMain.getText());
            w.act(() -> p.emptyMain.doClick(0));
            assertEquals(all, ListWorld.get(() -> p.table.ids().size()));
        } finally {
            w.t.close();
        }
    }

    // ------------------------------------------------------------------ the two parts
    @Test
    void theApiStaysInSightAndBothPartsAreOneTable() throws Exception {
        ListWorld w = world();
        try {
            MatrixPage p = w.t.ui.matrix;
            w.act(() -> lay(p, 700, 260));
            assertEquals(List.of("API", "Method", "Đường dẫn"), ListWorld.get(() -> heads(p.table.still())));
            assertEquals(List.of(ADMIN, STAFF, GUEST, OTHER), ListWorld.get(() -> heads(p.table.table)));
            javax.swing.JScrollPane s = (javax.swing.JScrollPane) javax.swing.SwingUtilities.getAncestorOfClass(javax.swing.JScrollPane.class, p.table.table);
            assertTrue(ListWorld.get(() -> s.getHorizontalScrollBar().getMaximum() > s.getHorizontalScrollBar().getVisibleAmount()), "the roles do not all fit in 700 px");
            w.act(() -> s.getViewport().setViewPosition(new java.awt.Point(120, 60)));
            assertEquals(60, ListWorld.get(() -> s.getRowHeader().getViewPosition().y), "down: both");
            assertEquals(0, ListWorld.get(() -> s.getRowHeader().getViewPosition().x), "sideways: only the roles");
            w.act(() -> s.getRowHeader().setViewPosition(new java.awt.Point(0, 30)));                  // the wheel over the part that stays
            assertEquals(new java.awt.Point(120, 30), ListWorld.get(() -> s.getViewport().getViewPosition()));
            assertSame(p.table.table.getSelectionModel(), p.table.still().getSelectionModel());
            assertEquals(p.table.table.getRowHeight(), p.table.still().getRowHeight());
            assertEquals(ListWorld.get(() -> p.table.table.getTableHeader().getHeight()), ListWorld.get(() -> p.table.still().getTableHeader().getHeight()));
            // sorting by a column of either part sorts both
            w.act(() -> p.table.sort(p.table.model.findColumn(STAFF)));
            assertEquals(String.valueOf(api(w.t.engine, "GET", "/api/v1/admin/stats").gid()), ListWorld.get(() -> p.table.ids().get(0)), "what is to be looked at stands first");
            assertEquals("Cần xem 200", ListWorld.get(() -> cell(p, api(w.t.engine, "GET", "/api/v1/admin/stats"), STAFF)));
            w.act(() -> p.table.sort(0));
            List<String> ids = ListWorld.get(p.table::ids);
            assertEquals(ids.stream().sorted(java.util.Comparator.comparingInt(Integer::parseInt)).toList(), ids);
        } finally {
            w.t.close();
        }
    }

    /** As the window would, without one. */
    private static void lay(MatrixPage p, int width, int height) {
        java.awt.Component root = p.panel;
        while (root.getParent() != null) {
            root = root.getParent();
        }
        p.panel.setSize(width, height);
        for (int i = 0; i < 3; i++) {
            deep(p.panel);
        }
        BufferedImage to = new BufferedImage(width, height, BufferedImage.TYPE_INT_RGB);
        p.panel.printAll(to.createGraphics());
    }

    private static void deep(java.awt.Container c) {
        c.doLayout();
        for (java.awt.Component x : c.getComponents()) {
            if (x instanceof java.awt.Container y) {
                deep(y);
            }
        }
    }

    @Test
    void theKeyboardGoesFromCellToCellAndKeepsTheRowAsAWhole() throws Exception {
        ListWorld w = world();
        try {
            MatrixPage p = w.t.ui.matrix;
            List<String> ids = ListWorld.get(p.table::ids);
            w.act(() -> p.table.pick(ids.get(1), -1));
            assertNull(ListWorld.get(p::pickedRole));
            w.act(() -> key(p.table.table, "DOWN"));
            assertEquals(List.of(ids.get(2)), ListWorld.get(p.table::pickedIds));
            assertNull(ListWorld.get(p::pickedRole), "down keeps the row as a whole");
            w.act(() -> key(p.table.table, "RIGHT"));
            assertEquals(ADMIN, ListWorld.get(p::pickedRole));
            w.act(() -> key(p.table.table, "RIGHT"));
            w.act(() -> key(p.table.table, "UP"));
            assertEquals(STAFF, ListWorld.get(p::pickedRole));
            assertEquals(List.of(ids.get(1)), ListWorld.get(p.table::pickedIds));
            w.act(() -> key(p.table.table, "LEFT"));
            assertEquals(ADMIN, ListWorld.get(p::pickedRole));
            w.act(() -> key(p.table.table, "LEFT"));
            assertNull(ListWorld.get(p::pickedRole), "left of the first role: the row");
            assertEquals(List.of(ids.get(1)), ListWorld.get(p.table::pickedIds));
            w.act(() -> key(p.table.table, "ESCAPE"));
            assertEquals(List.of(), ListWorld.get(p.table::pickedIds));
            assertFalse(ListWorld.get(p.foot::shown));
        } finally {
            w.t.close();
        }
    }

    @Test
    void whatIsPickedStaysPickedWhenAnswersComeIn() throws Exception {
        ListWorld w = world();
        try {
            MatrixPage p = w.t.ui.matrix;
            ApiGroup orders = api(w.t.engine, "GET", "/api/v1/orders");
            w.act(() -> p.pick(orders, OTHER));
            assertEquals("Chưa gửi", ListWorld.get(p.foot.chip::getText));
            assertEquals("Gửi bằng " + OTHER, ListWorld.get(p.foot.send::getText));
            got(orders, OTHER, 403, "{}");
            w.act(p::rebuild);
            assertEquals(OTHER, ListWorld.get(p::pickedRole));
            assertEquals(List.of(orders), ListWorld.get(p::pickedApis));
            assertEquals("Bị chặn 403", ListWorld.get(p.foot.chip::getText), "the strip says what the cell says now");
            // a role less: the picked one keeps being the picked one
            w.t.engine.roles().setAll(roles(ADMIN, GUEST, OTHER));
            w.t.engine.groups().forEach(w.t.engine::syncRoles);
            w.act(p::rebuild);
            assertEquals(List.of(orders), ListWorld.get(p::pickedApis));
            assertEquals(OTHER, ListWorld.get(p::pickedRole), "the same role, not the same place");
        } finally {
            w.t.close();
        }
    }

    // ------------------------------------------------------------------ the strip below
    @Test
    void theStripSaysWhyAndDoesWhatFits() throws Exception {
        ListWorld w = world();
        try {
            MatrixPage p = w.t.ui.matrix;
            Engine e = w.t.engine;
            ApiGroup stats = api(e, "GET", "/api/v1/admin/stats");
            w.act(() -> p.pick(stats, STAFF));
            assertEquals("Cần xem 200", ListWorld.get(p.foot.chip::getText));
            assertEquals(STAFF, ListWorld.get(p.foot.who::getText));
            assertEquals("Vai trò này không thấy chức năng khi crawl nhưng vẫn gọi được, nội dung giống lúc crawl 100%. Nghi lỗi phân quyền. Thấy khi crawl bằng: " + ADMIN + ".",
                    ListWorld.get(p.foot.why::getText));
            assertEquals("So với lúc crawl", p.foot.open.getText());
            w.act(() -> p.foot.open.doClick(0));
            assertSame(w.t.ui.api.panel, ListWorld.get(w.t.ui::selectedTab));
            assertSame(stats, ListWorld.get(w.t.ui.api::currentGroup));
            assertEquals(ApiPane.View.DIFF, ListWorld.get(w.t.ui.api.pane::view));
            assertEquals(List.of(of(stats, STAFF)), ListWorld.get(w.t.ui.api.pane::pickedRoles));

            w.act(() -> {
                w.t.ui.selectTab(p.panel);
                p.pick(stats, null);
            });
            assertEquals("Mở API", p.foot.open.getText());
            assertTrue(ListWorld.get(p.foot.why::getText).endsWith("Thấy khi crawl bằng: " + ADMIN + "."), p.foot.why.getText());
            w.act(() -> p.table.table.selectAll());
            assertEquals("Đang chọn " + e.groups().size() + " API", ListWorld.get(p.foot.who::getText));
        } finally {
            w.t.close();
        }
    }

    @Test
    void onlyAfterAYesOneRoleIsSentAndOnlyThatRole() throws Exception {
        ListWorld w = world();
        try {
            MatrixPage p = w.t.ui.matrix;
            ApiGroup orders = api(w.t.engine, "POST", "/api/v1/cart/items");
            AtomicReference<SiteSend.Plan> asked = new AtomicReference<>();
            SiteSend.asker = p1 -> {
                asked.set(p1);
                return SiteSend.Answer.CANCEL;
            };
            w.act(() -> {
                p.pick(orders, OTHER);
                p.foot.send.doClick(0);
            });
            assertEquals(1, asked.get().requests());
            assertEquals(List.of(orders), List.copyOf(asked.get().rows().keySet()));
            assertEquals(List.of(of(orders, OTHER)), asked.get().rows().get(orders));
            assertEquals(0, of(orders, OTHER).sentCount());
            SiteSend.asker = p1 -> SiteSend.Answer.SEND;
            Map<String, Integer> was = sent(w.t.engine);
            w.act(() -> p.foot.send.doClick(0));
            themythofcrawl.ui.V70MultiRoleTeamTest.waitSends(w.t.engine);
            for (int i = 0; i < 200 && of(orders, OTHER).sentCount() == 0; i++) {
                Thread.sleep(10);
            }
            Map<String, Integer> now = sent(w.t.engine);
            was.merge(orders.gid() + OTHER, 1, Integer::sum);
            assertEquals(was, now, "one request, of one role");
        } finally {
            w.t.close();
        }
    }

    private static Map<String, Integer> sent(Engine e) {
        Map<String, Integer> out = new TreeMap<>();
        e.groups().forEach(g -> g.results().forEach(r -> out.put(g.gid() + r.roleKey(), r.sentCount())));
        return out;
    }

    @Test
    void theHeadOfAColumnSaysWhatWasCrawledAndEditsTheRole() throws Exception {
        ListWorld w = world();
        try {
            MatrixPage p = w.t.ui.matrix;
            long seen = w.t.engine.groups().stream().filter(g -> g.seenBy(STAFF)).count();
            assertEquals(List.of("Thấy " + seen + " API khi crawl"), ListWorld.get(() -> head(p.roleMenu(STAFF).menu())));
            assertEquals(List.of("Chưa crawl bằng vai trò này"), ListWorld.get(() -> head(p.roleMenu(OTHER).menu())));
            w.act(() -> press(p.roleMenu(STAFF).menu(), "Đang crawl bằng vai trò này"));
            assertEquals(STAFF, w.t.engine.crawlRoleOverride());
            w.act(() -> press(p.roleMenu(STAFF).menu(), "Đang crawl bằng vai trò này"));
            assertTrue(w.t.engine.crawlRoleOverride() == null || w.t.engine.crawlRoleOverride().isEmpty());
            w.act(() -> press(p.roleMenu(GUEST).menu(), "Sửa vai trò này"));
            assertSame(w.t.ui.roles.panel, ListWorld.get(w.t.ui::selectedTab));
        } finally {
            w.t.close();
        }
    }

    private static List<String> head(java.awt.Container m) {
        for (java.awt.Component c : m.getComponents()) {
            if (c instanceof ClusterMenu.Head h) {
                return h.lines();
            }
        }
        throw new AssertionError("no head");
    }

    private static void press(java.awt.Container m, String text) {
        for (java.awt.Component c : m.getComponents()) {
            if (c instanceof javax.swing.AbstractButton b && text.equals(b.getText())) {
                b.doClick(0);
                return;
            }
        }
        throw new AssertionError(text + " in " + ListWorld.texts(m));
    }

    // ------------------------------------------------------------------ rules
    /** V_16.24: the matrix that is being worked out when a rule changes does not know it, and used to be the last word for up to five seconds. */
    @Test
    void aRuleThatChangesMeanwhileCountsToo() throws Exception {
        ListWorld w = world();
        try {
            Engine e = w.t.engine;
            MatrixPage p = w.t.ui.matrix;
            w.act(p::rebuild);
            ApiGroup stats = api(e, "GET", "/api/v1/admin/stats");
            for (int i = 0; i < 12; i++) {
                boolean on = i % 2 == 0;
                w.act(() -> {
                    p.rules();                                     // begins with the rules as they are now
                    if (on) {
                        e.expectedAccess().put(new ExpectedAccess.Rule(stats.branch(), Set.of(ADMIN), ""));
                    } else {
                        e.expectedAccess().remove(stats.branch());
                    }
                    p.rules();                                     // before that one is ready
                });
                assertFalse(ListWorld.get(() -> p.stale), "nothing is left to be done when the page is opened");
                assertEquals(on ? "Vi phạm 200" : "Cần xem 200", ListWorld.get(() -> cell(p, stats, STAFF)), "time " + i);
            }
        } finally {
            w.close();
        }
    }

    @Test
    void aRuleCountsAtOnceAndCanBeTakenBack() throws Exception {
        ListWorld w = world();
        try {
            MatrixPage p = w.t.ui.matrix;
            Engine e = w.t.engine;
            ApiGroup stats = api(e, "GET", "/api/v1/admin/stats");
            List<String> said = new ArrayList<>();
            ExpectedForm f = ListWorld.get(() -> new ExpectedForm(w.t.ui, said::add));
            assertFalse(ListWorld.get(f.undo::isEnabled));
            w.act(() -> f.add(ListWorld.USER));
            assertEquals(Set.of(ADMIN), e.expectedAccess().match(stats.branch()).allowedRoles(), "it begins with who saw something there");
            assertEquals("Vi phạm 200", ListWorld.get(() -> cell(p, stats, STAFF)), "the matrix was worked out again by itself");
            assertEquals("Vi phạm 200", ListWorld.get(() -> cell(p, stats, OTHER)), "also for a role that never crawled");
            assertTrue(p.expected.getText().contains("(1)"), p.expected.getText());

            w.act(() -> tick(f.roles, STAFF));
            assertEquals(Set.of(ADMIN, STAFF), e.expectedAccess().match(stats.branch()).allowedRoles());
            assertEquals("Đúng 200", ListWorld.get(() -> cell(p, stats, STAFF)));
            w.act(() -> {
                tick(f.roles, STAFF);
                tick(f.roles, ADMIN);
            });
            assertEquals(Set.of(ADMIN), e.expectedAccess().match(stats.branch()).allowedRoles(), "the last one stays");
            assertTrue(said.get(said.size() - 1).startsWith("Cần ít nhất một vai trò"), said.toString());
            assertTrue(ListWorld.get(() -> box(f.roles, ADMIN).isSelected()));

            w.act(() -> f.add(ListWorld.CART));
            assertEquals(2, e.expectedAccess().rules().size());
            w.act(() -> f.add(" " + ListWorld.CART + " "));
            assertEquals(2, e.expectedAccess().rules().size(), "one branch has one rule");
            assertEquals(ListWorld.CART, ListWorld.get(f::current).branchPrefix());
            w.act(f::remove);
            assertEquals(1, e.expectedAccess().rules().size());
            w.act(f::undo);
            assertEquals(2, e.expectedAccess().rules().size());
            for (int i = 0; i < 20 && ListWorld.get(f.undo::isEnabled); i++) {
                w.act(f::undo);
            }
            assertEquals(List.of(), e.expectedAccess().rules(), "step by step back to the beginning");
            assertEquals("Cần xem 200", ListWorld.get(() -> cell(p, stats, STAFF)));
            // written down: another start knows them
            w.act(() -> f.add(ListWorld.USER));
            ExpectedAccess again = new ExpectedAccess();
            again.loadJson(e.expectedAccess().toJson());
            assertEquals(e.expectedAccess().rules(), again.rules());
        } finally {
            w.t.close();
        }
    }

    @Test
    void aRuleKeepsARoleThatIsNoLongerThereUntilItIsTakenOff() throws Exception {
        ListWorld w = world();
        try {
            Engine e = w.t.engine;
            e.expectedAccess().put(new ExpectedAccess.Rule("Nhánh đã xóa", Set.of("99_CuRich", ADMIN), "ghi chú"));
            ExpectedForm f = ListWorld.get(() -> new ExpectedForm(w.t.ui, s -> { }));
            assertTrue(ListWorld.get(() -> f.table.model.getValueAt(0, 0).toString()).contains("Nhánh đã xóa"));
            assertTrue(ListWorld.get(() -> f.table.pick(f.table.ids().get(0))));
            assertTrue(ListWorld.get(() -> box(f.roles, "99_CuRich").isSelected()));
            w.act(() -> tick(f.roles, "99_CuRich"));
            assertEquals(Set.of(ADMIN), e.expectedAccess().rules().get(0).allowedRoles());
            assertEquals("ghi chú", e.expectedAccess().rules().get(0).note());
        } finally {
            w.t.close();
        }
    }

    private static JCheckBox box(java.awt.Container in, String name) {
        for (java.awt.Component c : in.getComponents()) {
            if (c instanceof JCheckBox b && name.equals(b.getText())) {
                return b;
            }
        }
        throw new AssertionError(name + " in " + ListWorld.texts(in));
    }

    private static void tick(java.awt.Container in, String name) {
        box(in, name).doClick(0);
    }

    // ------------------------------------------------------------------ copying
    @Test
    void theCopyGoesIntoASheet() throws Exception {
        ListWorld w = world();
        try {
            AccessMatrix m = ListWorld.get(w.t.ui.matrix::matrix);
            String s = AccessLook.table(m.roles(), m.rows().subList(0, 2));
            String[] l = s.split("\n");
            assertEquals(3, l.length);
            assertEquals("API\tMethod\tĐường dẫn\tNhánh\t" + String.join("\t", m.roles()), l[0]);
            for (String x : l) {
                assertEquals(l[0].split("\t", -1).length, x.split("\t", -1).length, x);
            }
        } finally {
            w.t.close();
        }
    }

    // ------------------------------------------------------------------ when there is nothing
    @Test
    void whatToDoWhenThereIsNothingToShow() throws Exception {
        ListWorld w = new ListWorld().open(dir);
        try {
            MatrixPage p = w.t.ui.matrix;
            assertEquals("Đang tính ma trận", ListWorld.get(p.empty::title));
            w.t.engine.roles().setAll(List.of());
            w.t.engine.groups().forEach(g -> g.setResults(List.of()));
            w.act(p::rebuild);
            assertEquals("Chưa bật vai trò nào", ListWorld.get(p.empty::title));
            assertEquals("Mở Vai trò", p.emptyMain.getText());
            w.act(() -> p.emptyMain.doClick(0));
            assertSame(w.t.ui.roles.panel, ListWorld.get(w.t.ui::selectedTab));
            w.act(() -> {
                w.t.engine.remove(w.t.engine.groups(), "xóa hết");
                p.rebuild();
            });
            assertEquals("Chưa có API nào", ListWorld.get(p.empty::title));
            assertFalse(p.send.isEnabled());
        } finally {
            w.t.close();
        }
    }

    // ------------------------------------------------------------------ how wide
    @Test
    void theColumnsFillTheRoomOrMoveSidewaysAndNoNameIsLost() throws Exception {
        ListWorld w = world();
        try {
            MatrixPage p = w.t.ui.matrix;
            for (int width : new int[] {600, 700, 900, 1100, 1350, 1900, 2560, 620}) {
                w.act(() -> lay(p, width, 500));
                w.act(() -> lay(p, width, 500));                 // the page hears about its new width a moment later
                int[] sum = ListWorld.get(() -> new int[] {p.table.still().getWidth() + p.table.table.getWidth(), p.table.still().getWidth()});
                assertTrue(sum[0] >= width - 20, width + ": the table fills the page: " + sum[0]);
                assertTrue(sum[1] <= width * 6 / 10 || sum[0] <= width + 20, width + ": there is room for the roles beside " + sum[1]);
                for (JTable t : List.of(p.table.still(), p.table.table)) {
                    int[] narrow = ListWorld.get(() -> java.util.stream.IntStream.range(0, t.getColumnCount()).map(c -> t.getColumnModel().getColumn(c).getWidth()).toArray());
                    for (int c : narrow) {
                        assertTrue(c >= 44, width + ": " + java.util.Arrays.toString(narrow));
                    }
                }
            }
            w.act(() -> lay(p, 1900, 500));
            w.act(() -> lay(p, 1900, 500));
            assertTrue(ListWorld.get(() -> heads(p.table.still())).contains("Nhánh"), "with much room the branch has a column");
            w.act(() -> lay(p, 900, 500));
            assertFalse(ListWorld.get(() -> heads(p.table.still())).contains("Nhánh"));
        } finally {
            w.t.close();
        }
    }

    @Test
    void manyRolesWithLongNamesAndTwoHosts() throws Exception {
        ListWorld w = world();
        try {
            MatrixPage p = w.t.ui.matrix;
            Engine e = w.t.engine;
            List<String> names = new ArrayList<>();
            for (int i = 0; i < 24; i++) {
                names.add(String.format("%02d_%s", i + 1, i % 3 == 0 ? "Quan_ly_chi_nhanh_mien_Bac_va_mien_Trung" : i % 3 == 1 ? "KH" : "NhânViênKhoHàngCaĐêm"));
            }
            e.roles().setAll(roles(names.toArray(new String[0])));
            e.groups().forEach(e::syncRoles);
            e.process(new Engine.Message(new themythofcrawl.model.Service("api2.example.test", 443, true),
                    "GET /v2/x HTTP/1.1\r\nHost: api2.example.test\r\n\r\n".getBytes(StandardCharsets.ISO_8859_1),
                    "HTTP/1.1 200 OK\r\n\r\n{}".getBytes(StandardCharsets.ISO_8859_1), "https://api2.example.test/v2/x"), "Proxy", true, e.findOrCreateBranch("Khác", false).id());
            e.awaitCaptures();
            w.act(() -> {
                p.rebuild();
                lay(p, 1100, 500);
            });
            assertEquals(List.of("API", "Method", "Host", "Đường dẫn"), ListWorld.get(() -> heads(p.table.still())), "two hosts: which one is said");
            assertEquals(names, ListWorld.get(() -> heads(p.table.table)));
            ApiGroup g = api(e, "GET", "/v2/x");
            w.act(() -> p.pick(g, names.get(23)));
            assertEquals(names.get(23), ListWorld.get(p::pickedRole));
            // one host again: the column goes, what is picked stays
            w.act(() -> {
                p.search.setText("orders");
                p.fill();
            });
            assertEquals(List.of("API", "Method", "Đường dẫn"), ListWorld.get(() -> heads(p.table.still())));
        } finally {
            w.t.close();
        }
    }

    // ------------------------------------------------------------------ in the background
    @Test
    @Speed
    void threeThousandApisDoNotHoldUpTheWindow() throws Exception {
        ListWorld w = new ListWorld().large(dir, 9000, 1);
        try {
            MatrixPage p = w.t.ui.matrix;
            Engine e = w.t.engine;
            e.roles().setAll(roles(ADMIN, STAFF, GUEST, OTHER));
            Random any = new Random(5);
            StringBuilder body = new StringBuilder();
            for (int i = 0; i < 400; i++) {
                body.append("\"k").append(i).append("\":\"v").append(any.nextInt(1000)).append("\",");
            }
            for (ApiGroup g : e.groups()) {
                e.syncRoles(g);
                g.setOriginal(g.origRequest(), Blob.of(("HTTP/1.1 200 OK\r\n\r\n{" + body + "\"n\":" + g.gid() + "}").getBytes(StandardCharsets.UTF_8)));
                g.setSeenBy(any.nextBoolean() ? List.of(ADMIN) : List.of(ADMIN, STAFF));
                for (String r : List.of(ADMIN, STAFF, GUEST)) {
                    got(g, r, any.nextInt(3) == 0 ? 403 : 200, "{" + body + "\"n\":" + g.gid() + "}");
                }
            }
            assertTrue(e.groups().size() >= 2900, "" + e.groups().size());
            w.act(() -> w.t.ui.selectTab(p.panel));
            // the clock of the EDT goes on while it is worked out
            long[] worst = {0};
            Thread watch = new Thread(() -> {
                try {
                    while (!Thread.currentThread().isInterrupted()) {
                        long t0 = System.nanoTime();
                        FakeTracking.edt(() -> { });
                        worst[0] = Math.max(worst[0], (System.nanoTime() - t0) / 1_000_000);
                        Thread.sleep(5);
                    }
                } catch (Exception stop) {
                    Thread.currentThread().interrupt();
                }
            }, "JCrawl-test-watch");
            watch.start();
            long t0 = System.nanoTime();
            FakeTracking.edt(p::rules);
            w.idle();
            long first = (System.nanoTime() - t0) / 1_000_000;
            watch.interrupt();
            watch.join(2000);
            assertEquals(e.groups().size(), ListWorld.get(() -> p.table.ids().size()));
            assertTrue(worst[0] < 900, "the window waited " + worst[0] + " ms");
            // one more answer: only that one is compared again
            ApiGroup one = e.groups().get(100);
            got(one, OTHER, 200, "{}");
            long t1 = System.nanoTime();
            FakeTracking.edt(p::rules);
            w.idle();
            long second = (System.nanoTime() - t1) / 1_000_000;
            assertEquals("Chưa rõ 200", ListWorld.get(() -> cell(p, one, OTHER)));
            assertTrue(second < Math.max(1500, first), first + " ms, then " + second + " ms");
            long t2 = System.nanoTime();
            w.act(() -> {
                p.search.setText("kho");
                p.fill();
                p.search.setText("");
                p.fill();
            });
            assertTrue((System.nanoTime() - t2) / 1_000_000 < 2500, "typing: " + (System.nanoTime() - t2) / 1_000_000 + " ms");
        } finally {
            w.t.close();
        }
    }

    @Test
    void anotherWorkspaceLeavesNothingOfTheOldOneToBeClicked() throws Exception {
        ListWorld w = world();
        try {
            MatrixPage p = w.t.ui.matrix;
            ApiGroup old = api(w.t.engine, "GET", "/api/v1/orders");
            w.act(() -> p.pick(old, ADMIN));
            w.t.engine.open(new themythofcrawl.app.MemoryStorage());
            ListWorld.ready(w.t.engine);
            w.act(() -> w.t.ui.tick(true));
            assertEquals(List.of(), ListWorld.get(p::pickedApis));
            assertEquals(List.of(), ListWorld.get(p.table::ids));
            assertFalse(ListWorld.get(p.foot::shown));
            AccessMatrix was = ListWorld.get(p::matrix);
            ListWorld.cap(w.t.engine, "Mới", "GET", "/api/v9/new", 200);
            w.t.engine.awaitCaptures();
            w.act(p::rules);
            assertNotSame(was, ListWorld.get(p::matrix));
            assertEquals(1, ListWorld.get(() -> p.table.ids().size()));
        } finally {
            w.t.close();
        }
    }
}
