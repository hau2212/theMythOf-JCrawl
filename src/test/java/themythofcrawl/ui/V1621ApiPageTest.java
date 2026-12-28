package themythofcrawl.ui;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.awt.Component;
import java.awt.event.ActionEvent;
import java.awt.image.BufferedImage;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;

import javax.swing.AbstractButton;
import javax.swing.JComponent;
import javax.swing.JMenu;
import javax.swing.JPopupMenu;
import javax.swing.JTable;
import javax.swing.KeyStroke;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import themythofcrawl.Speed;
import themythofcrawl.app.Engine;
import themythofcrawl.core.ApiLook;
import themythofcrawl.core.Config;
import themythofcrawl.core.ProxyInterceptQueue;
import themythofcrawl.model.ApiGroup;
import themythofcrawl.model.ResultState;
import themythofcrawl.model.RoleResult;
import themythofcrawl.model.Service;

/**
 * V_16.21: Thu thập > Bảng API. The tree says which branch the table shows, what is picked stays picked whatever is filtered or comes in,
 * and the part below says what every role got.
 */
class V1621ApiPageTest {
    private static final String DEEP = ListWorld.CART + " > button \"Thanh toán\"";

    @TempDir
    Path dir;

    // ------------------------------------------------------------------ reading the page
    private static List<Integer> gids(ApiTab p) {
        List<Integer> out = new ArrayList<>();
        for (int v = 0; v < p.table.getRowCount(); v++) {
            out.add(p.groupModel.at(p.table.convertRowIndexToModel(v)).gid());
        }
        return out;
    }

    private static List<String> columns(JTable t) {
        List<String> out = new ArrayList<>();
        for (int c = 0; c < t.getColumnCount(); c++) {
            out.add(t.getColumnName(c));
        }
        return out;
    }

    private static void key(JComponent on, String k) {
        Object n = on.getInputMap(JComponent.WHEN_FOCUSED).get(KeyStroke.getKeyStroke(k));
        on.getActionMap().get(n).actionPerformed(new ActionEvent(on, 1, ""));
    }

    private static List<String> items(JPopupMenu m) {
        List<String> out = new ArrayList<>();
        walk(m, out);
        return out;
    }

    private static void walk(java.awt.Container c, List<String> out) {
        for (Component x : c instanceof JMenu j ? j.getMenuComponents() : c.getComponents()) {
            if (x instanceof AbstractButton b && b.getText() != null) {
                out.add(b.getText());
            }
            if (x instanceof java.awt.Container y) {
                walk(y, out);
            }
        }
    }

    /** The lines one sees at once. */
    private static long lines(JPopupMenu m) {
        long n = 0;
        for (Component x : m.getComponents()) {
            n += x instanceof AbstractButton ? 1 : 0;
        }
        return n;
    }

    private static List<List<String>> roles(ApiPane p) {
        List<List<String>> out = new ArrayList<>();
        JTable t = p.roles.table;
        for (int r = 0; r < t.getRowCount(); r++) {
            List<String> l = new ArrayList<>();
            for (int c = 0; c < t.getColumnCount(); c++) {
                l.add(String.valueOf(t.getValueAt(r, c)));
            }
            out.add(l);
        }
        return out;
    }

    private static ApiGroup api(Engine e, String path) {
        return e.groups().stream().filter(g -> g.path().equals(path)).findFirst().orElseThrow(() -> new AssertionError(path));
    }

    private static void got(RoleResult r, int status, int length) {
        r.setStatus(status);
        r.setLength(length);
        r.setState(ResultState.DONE);
    }

    private ListWorld world() throws Exception {
        ListWorld w = new ListWorld().open(dir);
        ListWorld.cap(w.t.engine, DEEP, "POST", "/api/v1/checkout", 200);
        w.t.engine.awaitCaptures();
        w.act(() -> {
            w.t.ui.selectTab(w.t.ui.api.panel);
            w.t.ui.api.reloadAll();
            w.t.ui.api.tree.rebuild(true);          // it is only built when it is on screen
            w.t.ui.api.tree.expandFolders(true);
        });
        return w;
    }

    // ------------------------------------------------------------------ what the table shows
    @Test
    void nothingIsPickedUntilOnePicksIt() throws Exception {
        ListWorld w = world();
        try {
            ApiTab p = w.t.ui.api;
            assertEquals(w.t.engine.groups().size(), ListWorld.get(() -> p.table.getRowCount()));
            assertEquals(List.of(), ListWorld.get(p::selectedGroups));
            assertNull(ListWorld.get(p::currentGroup));
            assertEquals("Gửi mục chọn", ListWorld.get(p.barRow.send::getText));
            assertTrue(ListWorld.get(() -> ListWorld.texts(p.pane.panel)).contains("Bấm một API trong bảng"));
            ApiGroup more = ListWorld.cap(w.t.engine, ListWorld.USER, "GET", "/api/v1/late", 200);
            w.t.engine.awaitCaptures();
            w.act(() -> { });
            assertEquals(List.of(), ListWorld.get(p::selectedGroups), "what comes in is not picked by itself: " + more.path());
        } finally {
            w.t.close();
        }
    }

    /** V_16.24: "4 API, 1 đã test". The second half is counted in the background, see V1624FilterTest. */
    private static String count(ApiTab p) throws Exception {
        return ListWorld.get(p.head.path::after).replaceFirst(", [0-9/]+ đã test$", "");
    }

    @Test
    void aClickInTheTreeChoosesTheBranchAndTheLineAboveSaysSo() throws Exception {
        ListWorld w = world();
        try {
            ApiTab p = w.t.ui.api;
            int all = w.t.engine.groups().size();
            long cart = w.t.engine.groups().stream().filter(g -> g.branch().startsWith(ListWorld.CART)).count();
            long own = w.t.engine.groups().stream().filter(g -> g.branch().equals(ListWorld.CART)).count();
            assertTrue(own < cart, "a branch below it has an API too");
            w.act(() -> assertTrue(p.tree.selectBranchPath(ListWorld.CART)));
            assertEquals(cart, ListWorld.get(() -> p.table.getRowCount()).longValue());
            assertEquals(ListWorld.CART, ListWorld.get(p.head.path::path));
            assertEquals(cart + " API", count(p));
            assertTrue(ListWorld.get(() -> ListWorld.texts(p.head.panel)).containsAll(List.of("Xem tất cả", "Gửi cả nhánh")));
            assertEquals(true, ListWorld.get(p.head::deep), "with the branches below it");
            w.act(() -> p.head.deep.setSelectedIndex(0, true));
            assertEquals(own, ListWorld.get(() -> p.table.getRowCount()).longValue());
            assertEquals(own + " API", count(p));
            w.act(() -> p.head.deep.setSelectedIndex(1, true));
            // two branches at once
            w.act(() -> {
                p.tree.tree.setSelectionRows(new int[] {row(p, ListWorld.CART), row(p, ListWorld.USER)});
            });
            long two = cart + w.t.engine.groups().stream().filter(g -> g.branch().startsWith(ListWorld.USER)).count();
            assertEquals(two, ListWorld.get(() -> p.table.getRowCount()).longValue());
            assertTrue(count(p).endsWith(two + " API"));
            assertEquals(2, ListWorld.get(p.head::branches).size());
            w.act(() -> p.head.all.doClick(0));
            assertEquals("Tất cả nhánh", ListWorld.get(p.head.path::path));
            assertEquals(all, ListWorld.get(() -> p.table.getRowCount()));
            assertEquals(0, ListWorld.get(() -> p.tree.tree.getSelectionCount()), "the tree does not say something else than the table");
            w.act(() -> {
                p.tree.selectBranchPath(ListWorld.CART);
                key(p.tree.tree, "ESCAPE");
            });
            assertEquals(all, ListWorld.get(() -> p.table.getRowCount()));
        } finally {
            w.t.close();
        }
    }

    private static int heldRow(ApiTab p) {
        for (int r = 0; r < p.tree.tree.getRowCount(); r++) {
            if (p.tree.tree.getPathForRow(r).getLastPathComponent() instanceof Node n && BranchTree.heldOf(n) != null) {
                return r;
            }
        }
        throw new AssertionError("no held request in the tree");
    }

    private static int row(ApiTab p, String path) {
        for (int r = 0; r < p.tree.tree.getRowCount(); r++) {
            if (p.tree.tree.getPathForRow(r).getLastPathComponent() instanceof Node n && path.equals(n.payload)) {
                return r;
            }
        }
        throw new AssertionError(path);
    }

    @Test
    void whatIsPickedStaysPickedWhateverIsFilteredOrComesIn() throws Exception {
        ListWorld w = world();
        try {
            ApiTab p = w.t.ui.api;
            Engine e = w.t.engine;
            ApiGroup a = api(e, "/api/v1/cart"), b = api(e, "/api/v1/cart/items"), c = api(e, "/api/v1/users");
            w.act(() -> {
                p.select(a, null);
                int v = p.table.convertRowIndexToView(p.groupModel.rowOf(b));
                p.table.addRowSelectionInterval(v, v);
            });
            assertEquals(Set.of(a, b), Set.copyOf(ListWorld.get(p::selectedGroups)));
            assertSame(b, ListWorld.get(p::currentGroup), "below is the one picked last");
            assertEquals("Gửi 2 mục", ListWorld.get(p.barRow.send::getText));
            w.act(() -> p.find("cart"));
            assertEquals(Set.of(a, b), Set.copyOf(ListWorld.get(p::selectedGroups)));
            w.act(() -> p.find("items"));
            assertEquals(List.of(b), ListWorld.get(p::selectedGroups), "what is filtered away is no longer picked: nothing unseen gets sent");
            assertEquals("Gửi 1 mục", ListWorld.get(p.barRow.send::getText));
            w.act(() -> p.find(""));
            assertEquals(List.of(b), ListWorld.get(p::selectedGroups));
            for (int i = 0; i < 25; i++) {
                ListWorld.cap(e, ListWorld.PROD, "GET", "/api/v1/more/" + ListWorld.word(i), 200);
            }
            e.awaitCaptures();
            w.act(p::reloadAll);
            assertEquals(List.of(b), ListWorld.get(p::selectedGroups));
            w.act(() -> p.table.getRowSorter().toggleSortOrder(GroupTableModel.URL_COL));
            assertEquals(List.of(b), ListWorld.get(p::selectedGroups));
            w.act(() -> p.showGroup(c));
            assertEquals(List.of(c), ListWorld.get(p::selectedGroups));
            w.act(() -> key(p.table, "ESCAPE"));
            assertEquals(List.of(), ListWorld.get(p::selectedGroups));
            assertNull(ListWorld.get(p::currentGroup));
        } finally {
            w.t.close();
        }
    }

    @Test
    void chipsAndWordsAgreeWithTheOtherPages() throws Exception {
        ListWorld w = world();
        try {
            MainPanel ui = w.t.ui;
            ApiTab p = ui.api;
            List<ApiGroup> all = w.t.engine.groups();
            for (ApiLook l : ApiLook.values()) {
                List<Integer> want = all.stream().filter(l::is).map(ApiGroup::gid).toList();
                w.act(() -> p.setKind(l));
                assertEquals(want, ListWorld.get(() -> gids(p)), l.label);
            }
            // the words of an empty list say every filter, and one button takes them all away
            w.act(() -> {
                p.setKind(ApiLook.FINE);
                p.find("khong co");
                p.tree.selectBranchPath(ListWorld.CART);
            });
            assertEquals(0, ListWorld.get(() -> p.table.getRowCount()));
            assertEquals("Không có API nào khớp", ListWorld.get(p.blank.empty::title));
            String said = String.join(" ", ListWorld.get(() -> ListWorld.texts(p.blank.empty)));
            assertTrue(said.contains("Đúng hết") && said.contains("\"khong co\"") && said.contains("nhánh"), said);
            w.act(() -> p.blank.main.doClick(0));
            assertEquals(all.size(), ListWorld.get(() -> p.table.getRowCount()));
            assertEquals("", ListWorld.get(p.search::getText));
            assertNull(ListWorld.get(p.chips::on));
            // to look at an API that a filter hides takes the filter away
            w.act(() -> {
                p.find("users");
                ui.jumpToGroup(api(w.t.engine, "/api/v1/cart"));
            });
            assertEquals("/api/v1/cart", ListWorld.get(p::currentGroup).path());
            assertEquals(all.size(), ListWorld.get(() -> p.table.getRowCount()));
        } finally {
            w.t.close();
        }
    }

    // ------------------------------------------------------------------ columns
    @Test
    void columnsComeByThemselvesOnlyWhenTheySaySomething() throws Exception {
        ListWorld w = new ListWorld().bare(dir);
        try {
            ApiTab p = w.t.ui.api;
            w.act(p::reloadAll);
            assertEquals(List.of("API", "Method", "Đường dẫn", "Mã", "Độ dài", "Giờ", "Đánh giá"), ListWorld.get(() -> columns(p.table)));
            w.t.engine.process(new Engine.Message(new Service("other.test", 443, true), "GET /ping HTTP/1.1\r\nHost: other.test\r\n\r\n".getBytes(),
                    "HTTP/1.1 200 OK\r\n\r\n{}".getBytes(), "https://other.test/ping"), "Proxy", true, w.t.engine.findOrCreateBranch("Khác", false).id());
            w.t.engine.awaitCaptures();
            w.act(p::reloadAll);
            assertTrue(ListWorld.get(() -> columns(p.table)).contains("Host"), "two hosts: which one matters");
            // what the user chose wins over what comes by itself
            w.act(() -> p.memory().setColumnVisible(GroupTableModel.HOST_COL, false));
            w.act(p::reloadAll);
            assertFalse(ListWorld.get(() -> columns(p.table)).contains("Host"));
            w.act(() -> p.memory().setColumnVisible(GroupTableModel.DUP_COL, true));
            assertTrue(ListWorld.get(() -> columns(p.table)).contains("Trùng"));
            w.act(() -> p.memory().resetDefaults());
            assertTrue(ListWorld.get(() -> columns(p.table)).contains("Host"));
            assertFalse(ListWorld.get(() -> columns(p.table)).contains("Trùng"));
            List<String> menu = ListWorld.get(() -> items(p.menus.columns()));
            for (String c : GroupTableModel.COLS) {
                assertTrue(menu.contains(c), "every column can be had: " + c + " in " + menu);
            }
        } finally {
            w.t.close();
        }
    }

    // ------------------------------------------------------------------ the part below
    @Test
    void belowStandsWhatEveryRoleGot() throws Exception {
        ListWorld w = world();
        try {
            ApiTab p = w.t.ui.api;
            ApiGroup g = api(w.t.engine, "/api/v1/users");
            List<RoleResult> rs = g.results();
            assertTrue(rs.size() >= 3, "roles " + rs.size());
            got(rs.get(0), 200, 90);
            got(rs.get(1), 500, 12);
            w.act(() -> {
                themythofcrawl.core.Audit.recalc(g);
                p.showGroup(g);
                p.pane.changed();
            });
            List<List<String>> said = ListWorld.get(() -> roles(p.pane));
            assertEquals(rs.size() + 1, said.size());
            assertEquals("Lúc crawl", said.get(0).get(0));
            assertEquals(List.of(rs.get(0).roleName(), "200"), List.of(said.get(1).get(0), said.get(1).get(2)));
            assertEquals("Lỗi server", said.get(2).get(1));
            assertEquals("Chưa gửi", said.get(3).get(1));
            assertEquals("Gửi lại mọi vai trò", ListWorld.get(p.pane.send::getText));
            w.act(() -> p.pane.pick(rs.get(1)));
            assertEquals("Gửi lại bằng " + rs.get(1).roleName(), ListWorld.get(p.pane.send::getText));
            // another API: nobody is picked there
            w.act(() -> p.showGroup(api(w.t.engine, "/api/v1/cart")));
            assertEquals(List.of(), ListWorld.get(p.pane::pickedRoles));
            assertEquals("Gửi lại mọi vai trò", ListWorld.get(p.pane.send::getText));
        } finally {
            w.t.close();
        }
    }

    @Test
    void theViewsKeepTheRoleAndSurviveAnApiThatNobodySent() throws Exception {
        ListWorld w = world();
        try {
            ApiTab p = w.t.ui.api;
            ApiGroup g = api(w.t.engine, "/api/v1/users"), never = api(w.t.engine, "/api/v1/cart");
            RoleResult r = g.results().get(1);
            got(r, 403, 12);
            w.act(() -> {
                p.showGroup(g);
                p.pane.pick(r);
                p.pane.open(ApiPane.View.MESSAGES);
            });
            assertEquals(List.of(r), ListWorld.get(p.pane::pickedRoles));
            w.act(() -> p.pane.open(ApiPane.View.DIFF));
            assertEquals(List.of(r), ListWorld.get(p.pane::pickedRoles));
            // nobody was sent: the comparison says so and does not go round in circles
            w.act(() -> p.showGroup(never));
            assertEquals(ApiPane.View.DIFF, ListWorld.get(p.pane::view));
            assertTrue(String.join(" ", ListWorld.get(() -> ListWorld.texts(p.pane.diff))).contains("chưa có vai trò nào được gửi để so"));
            w.act(() -> p.pane.open(ApiPane.View.MESSAGES));
            assertEquals("Gửi lại request gốc", ListWorld.get(p.pane.send::getText));
            for (ApiPane.View v : ApiPane.View.values()) {
                w.act(() -> p.pane.open(v));
                assertEquals(v, ListWorld.get(p.pane::view));
            }
            w.act(() -> p.showGroup(null));
            assertTrue(ListWorld.get(() -> ListWorld.texts(p.pane.panel)).contains("Bấm một API trong bảng"), "whatever was looked at last");
        } finally {
            w.t.close();
        }
    }

    @Test
    void aHeldRequestStandsBelowUntilItIsDecided() throws Exception {
        ListWorld w = world();
        try {
            ApiTab p = w.t.ui.api;
            w.act(() -> p.showGroup(api(w.t.engine, "/api/v1/cart")));
            byte[] wire = "DELETE /api/v1/cart/items/9 HTTP/1.1\r\nHost: shop.example.test\r\n\r\n".getBytes(StandardCharsets.ISO_8859_1);
            ProxyInterceptQueue.PendingRequest pr = w.t.engine.proxyQueue().enqueue(new Service("shop.example.test", 443, true), "DELETE", "/api/v1/cart/items/9",
                    "https://shop.example.test/api/v1/cart/items/9", ListWorld.CART, "Chờ duyệt", "HTTP/1.1 200 OK\r\n\r\n", wire);
            w.act(() -> {
                p.tree.rebuild(true);
                p.tree.revealHeldNode(pr.id());
                p.tree.tree.setSelectionRow(heldRow(p));
            });
            assertEquals(pr.id(), ListWorld.get(p.pane::held).id());
            w.act(() -> w.t.ui.tick(true));
            assertEquals(pr.id(), ListWorld.get(p.pane::held).id(), "what comes in meanwhile does not take it away");
            List<String> said = ListWorld.get(() -> ListWorld.texts(p.pane.panel));
            for (String s : List.of("Chờ duyệt, chưa gửi", "Gửi tới site", "Giữ trên cây", "Hủy request", "Hàng chờ...")) {
                assertTrue(said.contains(s), s + " in " + said);
            }
            assertFalse(said.contains("Gửi lại mọi vai trò"), "one row of buttons at a time");
            // decided elsewhere: it goes from here by itself
            w.act(() -> w.t.engine.releaseHeld(pr, ProxyInterceptQueue.ResolutionKind.DROP, wire));
            w.act(() -> p.onProxyQueueChanged(true));
            assertNull(ListWorld.get(p.pane::held));
            w.act(() -> p.showGroup(api(w.t.engine, "/api/v1/cart")));
            assertEquals("/api/v1/cart", ListWorld.get(p::currentGroup).path());
            assertFalse(ListWorld.get(() -> ListWorld.texts(p.pane.panel)).contains("Gửi lại mọi vai trò"), "V_16.23: the row is closed until it is asked for");
            w.act(() -> p.pane.bar.open(true));
            assertTrue(ListWorld.get(() -> ListWorld.texts(p.pane.panel)).contains("Gửi lại mọi vai trò"));
        } finally {
            w.t.close();
        }
    }

    // ------------------------------------------------------------------ keys, layout, menus
    @Test
    void enterOpensThePartBelowAndTheLayoutIsRemembered() throws Exception {
        ListWorld w = world();
        try {
            ApiTab p = w.t.ui.api;
            w.act(() -> {
                p.setPaneVisible(ApiTab.Pane.DETAIL, false);
                p.setPaneVisible(ApiTab.Pane.TREE, false);
                p.showGroup(api(w.t.engine, "/api/v1/cart"));
            });
            assertFalse(ListWorld.get(() -> p.paneVisible(ApiTab.Pane.DETAIL)), "closed stays closed while one walks through the table");
            w.act(() -> key(p.table, "ENTER"));
            assertTrue(ListWorld.get(() -> p.paneVisible(ApiTab.Pane.DETAIL)));
            w.act(p::toggleMaximized);
            assertTrue(ListWorld.get(p::maximized));
            w.act(p::toggleMaximized);
            assertTrue(ListWorld.get(() -> p.paneVisible(ApiTab.Pane.TREE) && p.paneVisible(ApiTab.Pane.TOOLBAR)));
            // with the bar hidden its menus are in Thao tác
            w.act(() -> p.setPaneVisible(ApiTab.Pane.TOOLBAR, false));
            assertTrue(ListWorld.get(() -> items(p.menus.page())).contains("Bố cục"));
        } finally {
            w.t.close();
        }
    }

    /** The nine lists of buttons above the old table: every entry that is not on the page itself is in one list now. */
    @Test
    void nothingTheOldPageDidIsGone() throws Exception {
        ListWorld w = world();
        try {
            ApiTab p = w.t.ui.api;
            List<String> whole = ListWorld.get(() -> items(p.menus.page()));
            for (String s : List.of("Gửi các request chưa gửi", "Gửi mọi API đã bắt", "Hủy hàng đợi gửi", "Chọn vai trò rồi mở...", "Chỉ xem nhánh này", "Thêm mục con...",
                    "Thêm mục cùng cấp với nhánh đích...", "Đổi tên, chuyển chỗ...", "Đổi loại và icon...", "Xóa nhánh...", "Chặn và gửi lại",
                    "Các mẫu đã đánh dấu...", "Nhãn và API tải lại...", "Loại nhánh và icon...", "Cho phép bắt lại API đã bắt", "Hướng dẫn chép và chọn nhiều...",
                    "Xóa toàn bộ API và nhánh...")) {
                assertTrue(whole.contains(s), s + " in " + whole);
            }
            w.act(() -> p.showGroup(api(w.t.engine, "/api/v1/users/12")));
            List<String> one = ListWorld.get(() -> items(p.menus.page()));
            for (String s : List.of("Gửi bằng mọi vai trò", "Mở trong Repeater", "Xem request của tài khoản crawl", "Tạo lại các dòng vai trò", "Chuyển sang nhánh khác...",
                    "Đánh dấu {id} trong đường dẫn...", "Đẩy lên server bản đã lưu...", "Đánh dấu lỗi...", "Các lần bắt...", "Chép STT và đường dẫn", "Xóa...", "Gửi mọi API đã bắt")) {
                assertTrue(one.contains(s), s + " in " + one);
            }
            assertTrue(ListWorld.get(() -> lines(p.menus.page())) <= 13);
            assertTrue(ListWorld.get(() -> lines(p.menus.detail().menu())) <= 12);
        } finally {
            w.t.close();
        }
    }

    /** One tree says one thing: with the APIs shown in it, a row is one line, and the roles stand below the table. */
    @Test
    void theTreeCanShowEveryApiOnOneLine() throws Exception {
        ListWorld w = world();
        try {
            ApiTab p = w.t.ui.api;
            ApiGroup g = api(w.t.engine, "/api/v1/cart");
            w.act(() -> {
                p.setTreeShowsApis(true);
                p.tree.expandFolders(true);
                p.tree.selectGroup(g);
                p.side.split.setSize(1200, 700);
                p.side.split.doLayout();
                p.side.panel.doLayout();
            });
            assertSame(g, ListWorld.get(p::currentGroup));
            Node n = ListWorld.get(() -> p.tree.selectedNode());
            assertEquals(0, n.getChildCount());
            assertEquals(true, ListWorld.get(() -> p.tree.tree.getScrollableTracksViewportWidth()), "nothing to scroll sideways");
            assertEquals(true, ListWorld.get(() -> p.tree.tree.getPreferredSize().height > 20 * p.tree.tree.getRowCount()), "one line for each");
            w.act(() -> p.setTreeShowsApis(false));
            assertFalse(ListWorld.get(() -> p.tree.showApis()));
        } finally {
            w.t.close();
        }
    }

    // ------------------------------------------------------------------ hard ones
    @Test
    void anEmptyProjectSaysWhatToDo() throws Exception {
        FakeTracking t = new FakeTracking();
        try {
            t.open(dir, "3");
            ApiTab p = t.ui.api;
            for (boolean on : new boolean[] {false, true}) {
                Config c = t.engine.config().copy();
                c.captureEnabled = on;
                t.engine.applyConfig(c);
                FakeTracking.edt(p::reloadAll);
                assertEquals(on ? "Chọn nhánh đích..." : "Bật bắt request", ListWorld.get(p.blank.main::getText));
            }
        } finally {
            t.close();
        }
    }

    @Test
    void aBranchWithoutAnApiAndOneThatWasDeleted() throws Exception {
        ListWorld w = world();
        try {
            ApiTab p = w.t.ui.api;
            String none = ListWorld.CART + " > Trống";
            w.t.engine.findOrCreateBranch(none, false);
            w.act(() -> {
                p.reloadAll();
                p.setFocusBranch(none, true);
            });
            assertEquals("Nhánh này chưa có API", ListWorld.get(p.blank.empty::title));
            assertEquals("Xem cả " + w.t.engine.groups().size() + " API", ListWorld.get(p.blank.main::getText));
            w.act(() -> {
                w.t.engine.deletePrefix(none, false);
                p.reloadAll();
            });
            assertEquals(List.of(), ListWorld.get(p::branches), "a branch that is gone cannot be looked at any more");
            assertEquals(w.t.engine.groups().size(), ListWorld.get(() -> p.table.getRowCount()));
        } finally {
            w.t.close();
        }
    }

    /** 3,000 APIs: shown, filtered, searched and drawn without a wait. */
    @Test
    @Speed
    void threeThousandApis() throws Exception {
        ListWorld w = new ListWorld().large(dir, 9000, 1);
        try {
            ApiTab p = w.t.ui.api;
            assertEquals(3000, w.t.engine.groups().size());
            w.act(() -> {
                w.t.ui.selectTab(p.panel);
                p.reloadAll();
            });
            ApiGroup far = w.t.engine.groups().get(2900);
            long[] ms = new long[5];
            w.act(() -> {
                ms[0] = time(p::reloadAll);
                ms[1] = time(() -> p.find("kho"));
                ms[2] = time(() -> p.find(""));
                ms[3] = time(() -> p.showGroup(far));
                p.table.setSize(1300, 700);
                p.table.doLayout();
                BufferedImage i = new BufferedImage(1300, 700, BufferedImage.TYPE_INT_RGB);
                var g = i.createGraphics();
                g.setClip(0, 0, 1300, 700);
                p.table.paint(g);
                ms[4] = Long.MAX_VALUE;                                   // the quickest of ten: the other test processes take their share of the machine
                for (int k = 0; k < 10; k++) {
                    ms[4] = Math.min(ms[4], time(() -> p.table.paint(g)));
                }
            });
            assertSame(far, ListWorld.get(p::currentGroup));
            String all = java.util.Arrays.toString(ms);
            assertTrue(ms[0] < 1200, "all again " + all);
            assertTrue(ms[1] < 500 && ms[2] < 500, "search " + all);
            assertTrue(ms[3] < 300, "pick " + all);
            assertTrue(ms[4] < 60, "paint " + all);
        } finally {
            w.t.close();
        }
    }

    private static long time(Runnable r) {
        long a = System.nanoTime();
        r.run();
        return (System.nanoTime() - a) / 1_000_000;
    }
}
