package themythofcrawl.ui;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.awt.Component;
import java.awt.Dimension;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import javax.swing.JMenu;
import javax.swing.JMenuItem;
import javax.swing.JPopupMenu;
import javax.swing.SwingUtilities;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import themythofcrawl.app.Engine;
import themythofcrawl.app.Prefs;
import themythofcrawl.model.ApiGroup;
import themythofcrawl.model.Role;
import themythofcrawl.model.RoleResult;
import themythofcrawl.store.Workspaces;
import themythofcrawl.ui.theme.Theme;

/** V_16.15 (H): what a menu is about stands once at its top; no line repeats a branch, and nothing the old menus did is gone. */
public class V1615MenuTest {
    static final String LONG = "Cửa hàng > icon \"Giỏ hàng\" > button \"Thanh toán\" > switch \"Giao hàng nhanh trong ngày\" > button \"Đặt hàng và thanh toán ngay\""
            + " > menu \"Thẻ quốc tế phát hành ở nước ngoài\"";
    static final String LEAF = "Thẻ quốc tế phát hành ở nước ngoài";

    public interface Body {
        void run(MainPanel ui, Engine e) throws Exception;
    }

    public static void withUi(Path dir, Body body) throws Exception {
        Engine e = V70MultiRoleTeamTest.engine(new V70MultiRoleTeamTest.Server(), "A");
        Prefs prefs = Prefs.memory();
        try {
            e.setDestination(LONG);
            e.process(V70MultiRoleTeamTest.msg("GET", "/api/orders", "ADMIN_TOKEN"), "Proxy", true, e.activeBranch().id());
            e.process(V70MultiRoleTeamTest.msg("DELETE", "/api/orders/7", "ADMIN_TOKEN"), "Proxy", true, e.activeBranch().id());
            e.setDestination("Trang chủ");
            e.process(V70MultiRoleTeamTest.msg("GET", "/api/home", "ADMIN_TOKEN"), "Proxy", true, e.activeBranch().id());
            ApiGroup gone = e.groups().get(2);
            e.process(V70MultiRoleTeamTest.msg("GET", "/api/news", "ADMIN_TOKEN"), "Proxy", true, e.activeBranch().id());
            e.process(V70MultiRoleTeamTest.msg("GET", "/api/faq", "ADMIN_TOKEN"), "Proxy", true, e.activeBranch().id());
            e.remove(List.of(gone), "thử");
            assertNotNull(e.createCluster(e.activeBranch().name(), "Tin tức", "blue", List.of(e.groups().get(e.groups().size() - 2), e.groups().get(e.groups().size() - 1))));
            for (int i = 0; i < 2; i++) {
                e.proxyQueue().enqueue(new themythofcrawl.model.Service("api.shop.test", 443, true), "POST", "/api/pay/" + i, "https://api.shop.test/api/pay/" + i,
                        LONG, "Luật chờ duyệt", null, ("POST /api/pay/" + i + " HTTP/1.1\r\nHost: api.shop.test\r\n\r\n").getBytes());
            }
            Workspaces ws = new Workspaces(prefs, Prefs.memory(), dir.resolve("x.jar").toString());
            ws.setRoot(dir);
            Throwable[] t = {null};
            SwingUtilities.invokeAndWait(() -> {
                MainPanel ui = new MainPanel(e, ws, new UiSmokeTest.HeadlessHost(), "menus");
                try {
                    ui.tick(true);
                    ui.treeTab.tree.rebuild(true);     // built only when on screen; here nothing is
                    ui.treeTab.side.rebuild();
                    ui.history.reload();
                    body.run(ui, e);
                } catch (Throwable x) {
                    t[0] = x;
                } finally {
                    ui.dispose();
                }
            });
            if (t[0] != null) {
                throw new AssertionError(t[0].getMessage(), t[0]);
            }
        } finally {
            e.close();
        }
    }

    /** Every list of the crawl pages and the top bar. */
    static Map<String, JPopupMenu> all(MainPanel ui, Engine e) {
        Map<String, JPopupMenu> out = new LinkedHashMap<>();
        for (BranchTree tree : List.of(ui.treeTab.side.tree, ui.treeTab.tree)) {
            String of = tree == ui.treeTab.tree ? "Cây: " : "Cây, danh sách nhánh: ";
            ui.treeTab.look(List.of(), true);            // a row that was picked in the list shows only its branch beside it
            tree.expandFolders(true);
            for (int r = 0; r < tree.tree.getRowCount(); r++) {
                tree.tree.expandRow(r);
                tree.tree.setSelectionRow(r);
                ClusterMenu m = TreeMenus.menu(ui, tree, tree.tree, 0, 0);
                if (m != null) {
                    out.put(of + "dòng " + r + " " + tree.selectedNode().kind, m.menu());
                }
            }
        }
        ApiGroup del = e.groups().stream().filter(g -> "DELETE".equals(g.method())).findFirst().orElseThrow();
        ui.api.select(del, null);
        List<RoleResult> rows = del.entries();
        ApiMenus.At at = new ApiMenus.At(ui.root(), 0, 0, List.of(), null);
        out.put("1 API", ApiMenus.forApis(ui, List.of(del), at).menu());
        out.put("3 API", ApiMenus.forApis(ui, e.groups(), at).menu());
        out.put("1 vai trò", ApiMenus.forApis(ui, List.of(del), new ApiMenus.At(ui.root(), 0, 0, rows.subList(0, 1), null)).menu());
        out.put("nhiều vai trò", ApiMenus.forApis(ui, List.of(del), new ApiMenus.At(ui.root(), 0, 0, rows, null)).menu());
        out.put("Màu", TreeMenus.colours(ui, LONG).menu());
        ApiTabMenus t = ui.api.menus;
        out.put("Bảng API có chọn", t.page());
        out.put("Bảng API cả trang", t.whole());
        ui.api.setFocusBranch(LONG, true);
        out.put("Bảng API một nhánh", t.whole());
        ui.api.showAll();
        ui.showView(MainPanel.VIEW_API);
            ui.updateResponsiveChrome(760);
        ui.api.setPaneVisible(ApiTab.Pane.TOOLBAR, false);
        out.put("Bảng API hẹp", t.whole());
        out.put("Bảng API hẹp có chọn", t.page());
        ui.api.setPaneVisible(ApiTab.Pane.TOOLBAR, true);
        ui.updateResponsiveChrome(1600);
        out.put("Xuất", t.export());
        out.put("Bố cục", t.layout());
        out.put("Cột", t.columns());
        out.put("Lọc", t.filter());
        out.put("Chi tiết", t.detail().menu());
        out.put("Chặn API", ActionMenus.forApi(ui, del, null, null).menu());
        out.put("Đang dùng tài khoản", new CrawlRoleButton(ui, true).menu().menu());
        TopMenus top = ui.top.menus;
        out.put("Nhánh đích", top.destination().menu());
        out.put("Trạng thái", top.status().menu());
        out.put("Việc", top.todo().menu());
        out.put("Dự án", top.project().menu());
        for (String kind : List.of("ROOT", "FOLDER", "GROUP", "ORIG", "ROLE", "CLUSTER", "HELD_PENDING", "GHOSTS", "GHOST")) {
            assertTrue(out.keySet().stream().anyMatch(k -> k.startsWith("Cây") && k.endsWith(" " + kind)), kind + " has no row: " + out.keySet().stream().filter(k -> k.startsWith("Cây")).toList());
        }
        return out;
    }

    /** All lines, with the lines of the lists they open. */
    static List<JMenuItem> lines(JPopupMenu m) {
        List<JMenuItem> out = new ArrayList<>();
        for (Component c : m.getComponents()) {
            if (c instanceof JMenu k) {
                out.add(k);
                out.addAll(lines(k.getPopupMenu()));
            } else if (c instanceof JMenuItem i) {
                out.add(i);
            }
        }
        return out;
    }

    static List<String> words(JPopupMenu m) {
        return lines(m).stream().map(JMenuItem::getText).toList();
    }

    @Test
    void noLineRepeatsTheBranchAndNoLineIsLong(@TempDir Path dir) throws Exception {
        withUi(dir, (ui, e) -> {
            Theme t = Theme.current();
            all(ui, e).forEach((name, m) -> {
                assertFalse(lines(m).isEmpty(), name + " is empty");
                boolean listsBranches = List.of("Nhánh đích", "Trạng thái").contains(name);      // their lines ARE branches
                for (JMenuItem i : lines(m)) {
                    String at = name + " | " + i.getText();
                    assertFalse(i.getText().contains(" > "), at + ": a branch path in a line");
                    assertFalse(i.getText().contains("\"\""), at + ": doubled quotes");
                    if (!listsBranches) {
                        assertFalse(i.getText().contains(LEAF), at + ": the branch name again");
                    }
                    assertTrue(i.getText().length() <= 60, at + ": too long");
                    assertEquals(i.getText().strip().replaceAll("\\s+", " "), i.getText(), at);
                    assertTrue(listsBranches || Character.isUpperCase(i.getText().charAt(0)) || Character.isDigit(i.getText().charAt(0)) || "\"/{".indexOf(i.getText().charAt(0)) >= 0,
                            at + ": starts with a small letter");
                }
                for (JPopupMenu p : popups(m)) {
                    int w = p.getPreferredSize().width;
                    assertTrue(w <= t.scaled(430), name + ": " + w + " px wide");
                }
            });
        });
    }

    static List<JPopupMenu> popups(JPopupMenu m) {
        List<JPopupMenu> out = new ArrayList<>(List.of(m));
        for (Component c : m.getComponents()) {
            if (c instanceof JMenu k) {
                out.addAll(popups(k.getPopupMenu()));
            }
        }
        return out;
    }

    /** A list inside a list inside a list is easy to lose with the mouse. */
    @Test
    void onlyOneLevelBelowAMenu(@TempDir Path dir) throws Exception {
        withUi(dir, (ui, e) -> all(ui, e).forEach((name, m) -> {
            for (Component c : m.getComponents()) {
                if (c instanceof JMenu k) {
                    assertTrue(k.getItemCount() > 0, name + " | " + k.getText() + " opens nothing");
                    for (Component below : k.getMenuComponents()) {
                        assertFalse(below instanceof JMenu, name + " | " + k.getText() + " | a second level");
                    }
                }
            }
        }));
    }

    @Test
    void everyLineDoesSomethingAndAllLinesOfAListAreEquallyHigh(@TempDir Path dir) throws Exception {
        withUi(dir, (ui, e) -> all(ui, e).forEach((name, m) -> {
            Integer h = null;
            for (JMenuItem i : lines(m)) {
                assertTrue(i instanceof JMenu || i.getActionListeners().length > 0 || !i.isEnabled(), name + " | " + i.getText() + " does nothing");
                Dimension d = i.getPreferredSize();
                h = h == null ? d.height : h;
                assertEquals(h, d.height, name + " | " + i.getText());
            }
        }));
    }

    /** The 18 things the menu of a branch could do before V_16.15, and where they are now. */
    @Test
    void theBranchMenuKeepsAllItsEighteenFunctionsInTenLines(@TempDir Path dir) throws Exception {
        withUi(dir, (ui, e) -> {
            BranchTree tree = ui.treeTab.tree;
            tree.expandFolders(true);
            assertTrue(tree.selectBranchPath(LONG));
            JPopupMenu m = TreeMenus.menu(ui, tree, tree.tree, 0, 0).menu();
            List<String> outer = java.util.Arrays.stream(m.getComponents()).filter(c -> c instanceof JMenuItem).map(c -> ((JMenuItem) c).getText()).toList();
            assertTrue(outer.size() <= 10, outer.toString());
            List<String> all = words(m);
            for (String want : List.of("Chỉ xem nhánh này", "Đặt làm nhánh đích", "Gửi cả nhánh", "Chọn vai trò...", "Mở trong Repeater",
                    "Thêm mục con...", "Đổi tên, chuyển chỗ...", "Đổi loại và icon...", "Đổi màu...", "Chuyển API sang nhánh khác...", "Đưa API về vị trí trước",
                    "Bật, tắt vai trò...", "Chờ duyệt: request vào nhánh này phải đợi bấm Gửi", "Luật cho nhánh này...", "Đường dẫn nhánh",
                    "STT và đường dẫn của các API", "Xóa nhánh...")) {
                assertTrue(all.contains(want), want + " is gone: " + all);
            }
            for (ApiGroup g : e.groups()) {     // the 18th shows only when there is something to confirm
                g.setPending(true);
            }
            assertTrue(words(TreeMenus.menu(ui, tree, tree.tree, 0, 0).menu()).contains("Xác nhận vị trí"));
        });
    }

    /** What the menus of an API could do before, whichever page they were on. */
    @Test
    void theMenuOfAnApiKeepsItsFunctions(@TempDir Path dir) throws Exception {
        withUi(dir, (ui, e) -> {
            ApiGroup del = e.groups().stream().filter(g -> "DELETE".equals(g.method())).findFirst().orElseThrow();
            RoleResult r = del.entries().stream().filter(x -> !x.original()).findFirst().orElseThrow();
            List<String> all = words(ApiMenus.forApis(ui, List.of(del), new ApiMenus.At(ui.root(), 0, 0, List.of(r), null)).menu());
            for (String want : List.of("Gửi bằng mọi vai trò", "Gửi lại vai trò đang chọn", "Chỉ vai trò", "Chỉ tài khoản crawl", "Chỉ dòng lỗi hoặc nghi BAC",
                    "Mỗi vai trò 1 bản ghi riêng", "Gửi riêng, không qua Burp", "Soạn request...", "Gửi với ID kế tiếp", "Đổi ID rồi gửi...", "Gọi API tạo trước rồi gửi", "Gửi y nguyên, không đổi ID", "Cách gửi lại...",
                    "Mở vai trò đang chọn trong Repeater", "Mở trong Repeater", "Xem trong Bảng API", "Hỏi đáp...", "Các lần bắt...",
                    "Vì sao là API mới hoặc trùng", "Lịch sử vị trí", "Chuyển sang nhánh khác...", "Gom vào nhóm mới...", "Đánh dấu {id} trong đường dẫn...",
                    "Tạo lại các dòng vai trò", "Đẩy lên server bản đã lưu...", "Bật, tắt vai trò...", "Luật của API này...", "Nhãn mới...",
                    "Đánh dấu lỗi...", "Chép STT và đường dẫn", "Xóa...")) {
                assertTrue(all.contains(want), want + " is gone: " + all);
            }
        });
    }

    /** V_16.21: what the nine lists above the API table held is in "Thao tác", with and without a picked API, and what has no room comes along. */
    @Test
    void theListOfTheApiPageHoldsWhatItsNineListsHeld(@TempDir Path dir) throws Exception {
        withUi(dir, (ui, e) -> {
            ApiTabMenus t = ui.api.menus;
            ui.api.showGroup(null);
            List<String> whole = words(t.page());
            assertEquals(whole, words(t.whole()));
            for (String want : List.of("Gửi các request chưa gửi", "Gửi mọi API đã bắt", "Hủy hàng đợi gửi", "Chọn vai trò rồi mở...",
                    "Thiết lập chặn...", "Hàng chờ...", "Luật riêng...", "Nhật ký chặn...", "Thử luật chặn...", "Cách gửi lại...", "Giữ lại mọi API thao tác khi crawl",
                    "Tắt mọi chặn, đặt lại từ đầu", "Kho ID...", "Hướng dẫn chặn và gửi lại...",
                    "Chỉ xem nhánh này", "Thêm mục con...", "Thêm mục cùng cấp với nhánh đích...", "Đổi tên, chuyển chỗ...", "Đổi loại và icon...", "Chờ duyệt: request vào nhánh này phải đợi bấm Gửi", "Xóa nhánh...", "Cho phép bắt lại API đã bắt", "Nhãn và API tải lại...",
                    "Loại nhánh và icon...", "Các mẫu đã đánh dấu...", "Hướng dẫn chép và chọn nhiều...", "Xóa toàn bộ API và nhánh...")) {
                assertTrue(whole.contains(want), want + " is gone: " + whole);
            }
            for (String mode : MainPanel.REPEATER_MODES) {
                assertTrue(whole.contains(mode), mode);
            }
            assertEquals(List.of("Xuất Excel (.xlsx)...", "Xuất báo cáo (.txt, .md)...", "Xuất ma trận vai trò (.json)..."), words(t.export()));
            ui.api.setFocusBranch(LONG, true);
            assertTrue(words(t.whole()).containsAll(List.of("Xem lại mọi nhánh", "Đặt làm nhánh đích", "Gửi các API đang hiện")), words(t.whole()).toString());
            ui.api.showAll();
            ui.api.select(e.groups().get(0), null);
            List<String> picked = words(t.page());
            assertTrue(picked.containsAll(List.of("Gửi bằng mọi vai trò", "Cả trang", "Gửi mọi API đã bắt", "Xóa toàn bộ API và nhánh...")), picked.toString());
            assertFalse(picked.contains("Xuất Excel (.xlsx)..."), "that has a button of its own");
            ui.showView(MainPanel.VIEW_API);
            ui.updateResponsiveChrome(760);
            ui.api.setPaneVisible(ApiTab.Pane.TOOLBAR, false);
            List<String> narrow = words(t.page());
            assertTrue(narrow.containsAll(words(t.export())), narrow.toString());
            assertTrue(narrow.containsAll(words(t.layout())), "the bar with Bố cục is hidden, so it is here: " + narrow);
        });
    }

    /** V_16.21: a list one can read at a glance. */
    @Test
    void theListOfAnApiIsShort(@TempDir Path dir) throws Exception {
        withUi(dir, (ui, e) -> {
            ApiGroup del = e.groups().stream().filter(g -> "DELETE".equals(g.method())).findFirst().orElseThrow();
            for (List<ApiGroup> gs : List.of(List.of(del), e.groups())) {
                List<String> outer = outer(ApiMenus.forApis(ui, gs, new ApiMenus.At(ui.root(), 0, 0, List.of(), null)).menu());
                assertTrue(outer.size() <= 13, outer.size() + ": " + outer);
            }
            ui.api.showGroup(null);
            List<String> page = outer(ui.api.menus.whole());
            assertTrue(page.size() <= 12, page.size() + ": " + page);
        });
    }

    private static List<String> outer(JPopupMenu m) {
        return java.util.Arrays.stream(m.getComponents()).filter(c -> c instanceof JMenuItem && !(c instanceof ClusterMenu.Still)).map(c -> ((JMenuItem) c).getText()).toList();
    }

    /** "Thao tác" of a page is its right-click menu and what is about the whole tree. */
    @Test
    void thePagesButtonShowsTheSameMenuAsARightClick(@TempDir Path dir) throws Exception {
        withUi(dir, (ui, e) -> {
            BranchTree tree = ui.treeTab.tree;
            tree.expandFolders(true);
            tree.selectBranchPath("Trang chủ");
            List<String> right = words(TreeMenus.menu(ui, tree, tree.tree, 0, 0).menu());
            JPopupMenu button = ui.treeTab.bar.more.lines();
            assertNotNull(button);
            List<String> all = words(button);
            assertEquals(right, all.subList(0, right.size()));
            assertTrue(all.containsAll(List.of("Cả trang", "Mở hết", "Thu hết", "Danh sách nhánh bên trái", "Khung chi tiết")), all.toString());
        });
    }

    /** A line that can not be used says so by its ink, and stays readable. */
    @Test
    void aLineThatCanNotBeUsedIsFainterButReadable() {
        for (java.awt.Color[] look : new java.awt.Color[][] {{java.awt.Color.WHITE, new java.awt.Color(30, 30, 30)},
                {new java.awt.Color(70, 73, 75), new java.awt.Color(187, 187, 187)}, {new java.awt.Color(43, 45, 48), new java.awt.Color(223, 225, 229)}}) {
            Theme t = Theme.of(look[0], look[1]);
            assertTrue(Theme.contrast(t.off, t.surface) >= 3.0, "off " + Theme.contrast(t.off, t.surface));
            assertTrue(Theme.contrast(t.off, t.surface) + 0.8 <= Theme.contrast(t.muted, t.surface), "off is as strong as the grey hints");
        }
    }

    /** A role is one choice of a list; a switch has its own box. */
    @Test
    void switchesAndChoicesLookDifferent(@TempDir Path dir) throws Exception {
        withUi(dir, (ui, e) -> {
            Role any = e.roles().all().get(0);
            assertTrue(words(new CrawlRoleButton(ui, true).menu().menu()).contains(any.name()));
            assertFalse(sameInk(Icons.tick(java.awt.Color.BLACK, 14, false, true), null), "an empty box is drawn");
            assertFalse(sameInk(Icons.tick(java.awt.Color.BLACK, 14, true, true), Icons.tick(java.awt.Color.BLACK, 14, false, true)));
            assertFalse(sameInk(Icons.tick(java.awt.Color.BLACK, 14, true, false), Icons.tick(java.awt.Color.BLACK, 14, true, true)));
        });
    }

    private static boolean sameInk(javax.swing.Icon a, javax.swing.Icon b) {
        return java.util.Arrays.equals(ink(a), ink(b));
    }

    private static int[] ink(javax.swing.Icon i) {
        java.awt.image.BufferedImage im = new java.awt.image.BufferedImage(20, 20, java.awt.image.BufferedImage.TYPE_INT_ARGB);
        if (i != null) {
            i.paintIcon(null, im.createGraphics(), 2, 2);
        }
        return im.getRGB(0, 0, 20, 20, null, 0, 20);
    }
}
