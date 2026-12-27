package themythofcrawl.ui;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.awt.BorderLayout;
import java.awt.GraphicsEnvironment;
import java.awt.Window;
import java.nio.file.Path;
import java.util.List;
import java.util.function.BooleanSupplier;

import javax.swing.JFrame;
import javax.swing.SwingUtilities;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import themythofcrawl.app.Engine;
import themythofcrawl.app.HistorySite;
import themythofcrawl.app.Prefs;
import themythofcrawl.app.V1614LinesTest;
import themythofcrawl.model.ApiGroup;
import themythofcrawl.store.Workspaces;

/** V_16.14: the tabs below an API as they are clicked: Burp's history, one of its calls in use, back again, "Bản cũ". Needs a screen. */
class V1614ApiHistoryUiTest {
    @TempDir
    Path tmp;
    private final HistorySite site = new HistorySite();
    private Engine e;
    private MainPanel ui;
    private Workspaces ws;
    private JFrame frame;

    private void open() throws Exception {
        Assumptions.assumeTrue(!GraphicsEnvironment.isHeadless(), "cần màn hình");
        ws = new Workspaces(Prefs.memory(), Prefs.memory(), null);
        ws.setRoot(tmp);
        e = V1614LinesTest.engine(site, ws.create("Shop", "admin"));
        HistoryPreview.shop(e, site);
        SwingUtilities.invokeAndWait(() -> {
            ui = new MainPanel(e, ws, new UiSmokeTest.HeadlessHost(), "p");
            frame = new JFrame();
            frame.getContentPane().add(ui.root(), BorderLayout.CENTER);
            frame.setSize(1500, 900);
            frame.setVisible(true);
        });
    }

    @AfterEach
    void close() throws Exception {
        if (ui != null) {
            SwingUtilities.invokeAndWait(() -> {
                for (Window w : Window.getWindows()) {
                    w.dispose();
                }
                ui.dispose();
            });
        }
        if (e != null) {
            assertEquals(List.of(), site.sent, "không gửi gì");
            e.close();
        }
    }

    private static void on(Runnable r) throws Exception {
        SwingUtilities.invokeAndWait(r);
    }

    private static void until(String what, BooleanSupplier b) throws Exception {
        long end = System.currentTimeMillis() + 15_000;
        boolean[] ok = new boolean[1];
        while (!ok[0] && System.currentTimeMillis() < end) {
            on(() -> ok[0] = b.getAsBoolean());
            Thread.sleep(15);
        }
        assertTrue(ok[0], what);
    }

    private ApiGroup api(String method, String path) {
        return e.groups().stream().filter(g -> g.method().equals(method) && g.path().equals(path)).findFirst().orElseThrow();
    }

    /** Opens the API tab at this API, on the history. */
    private HistoryPane history(ApiGroup g) throws Exception {
        on(() -> {
            ui.jumpToGroup(g);
            ui.api.pane.open(ApiPane.View.HISTORY);
        });
        HistoryPane p = ui.api.pane.history;
        until("đọc xong history", () -> p.model.getRowCount() > 0 && p.foot.getText().startsWith("Đã đọc"));
        return p;
    }

    @Test
    void aCallIsUsedAndTakenBackAndSeenInTheOldOnes() throws Exception {
        open();
        ApiGroup g = api("PUT", "/api/orders/1041");
        HistoryPane p = history(g);
        assertEquals(409, g.origStatus());
        on(() -> {
            assertEquals("Burp history 3", ui.api.pane.toggle.optionText(ApiPane.View.HISTORY.ordinal()));
            assertEquals("Bản cũ", ui.api.pane.toggle.optionText(ApiPane.View.OLD.ordinal()));
            assertEquals("/api/orders/{id}", themythofcrawl.core.ApiIndex.common(ui.api.pane.template.text()));
            assertEquals(3, p.model.getRowCount(), "bản đang dùng (409) hiện dù chỉ xem 2xx");
            assertTrue(p.group.optionText(0).endsWith(" 3"));
        });
        until("đọc xong bản chọn", () -> p.picked != null && !p.compare.said().isEmpty());
        on(() -> {
            assertFalse(p.selected().now());
            assertEquals(200, p.selected().call().status());
            assertTrue(p.use.isEnabled());
            assertTrue(p.push.isEnabled());
            assertTrue(p.compare.said().startsWith("Khác "), p.compare.said());
            assertTrue(p.compare.marks() > 0);
            assertTrue(p.compare.leftText().contains("409"));
            assertTrue(p.compare.rightText().contains("bi-mat"), "V_16.23: không che gì trong Burp");
            assertEquals("Quản lý", p.selected().call().who());
            assertEquals("01_Quản lý", String.valueOf(p.target.getSelectedItem()), "của vai trò nào thì thay cho vai trò đó");
            int crawl = java.util.stream.IntStream.range(0, 3).filter(i -> p.model.rows.get(i).call().path().endsWith("1042")).findFirst().orElseThrow();
            p.table.setRowSelectionInterval(crawl, crawl);
        });
        until("đọc xong bản 1042", () -> p.picked != null && p.picked.path().endsWith("1042") && p.use.isEnabled());
        on(() -> assertEquals("Bản gốc", p.target.getSelectedItem()));
        String path = "/api/orders/1042";
        on(() -> p.use.doClick());
        until("thay xong", () -> Integer.valueOf(200).equals(g.origStatus()) && p.model.rows.stream().anyMatch(l -> l.now() && l.call().path().equals(path)));
        assertEquals(path, g.path());
        until("bảng và tab theo kịp", () -> ui.api.pane.toggle.optionText(ApiPane.View.OLD.ordinal()).equals("Bản cũ 1"));
        until("một bản đang dùng", () -> p.model.rows.stream().filter(l -> l.now()).count() == 1);
        on(() -> {
            int now = java.util.stream.IntStream.range(0, p.model.getRowCount()).filter(i -> p.model.rows.get(i).now()).findFirst().orElseThrow();
            p.table.setRowSelectionInterval(now, now);
        });
        until("bản đang dùng không thay được bằng chính nó", () -> p.picked != null && !p.use.isEnabled());
        until("bên trái là bản đang dùng mới", () -> p.compare.said().equals("Hai bản giống nhau") && p.compare.leftText().contains("/1042"));

        on(() -> ui.api.pane.open(ApiPane.View.OLD));
        VersionsPane v = ui.api.pane.versions;
        until("bản cũ", () -> v.model.getRowCount() == 1 && v.picked != null);
        on(() -> {
            assertEquals(409, v.model.getValueAt(0, 2));
            assertEquals("/api/orders/1041", v.model.getValueAt(0, 1));
            assertTrue(String.valueOf(v.model.getValueAt(0, 4)).startsWith("Thay từ Burp history #"));
            v.use.doClick();
        });
        until("trả lại", () -> Integer.valueOf(409).equals(g.origStatus()) && g.path().equals("/api/orders/1041"));
        until("bản 200 giờ là bản cũ", () -> v.model.getRowCount() >= 1 && Integer.valueOf(200).equals(v.model.getValueAt(0, 2)));
    }

    @Test
    void theColumnTheOtherGroupsAndTheSearch() throws Exception {
        open();
        ApiGroup g = api("GET", "/api/orders/1041");
        HistoryPane p = history(g);
        on(() -> {
            int row = ui.api.groupModel.rowOf(g);
            assertEquals(ui.burpHistory.times(g), ui.api.groupModel.getValueAt(row, GroupTableModel.TIMES_COL));
            assertEquals("/api/orders/{id}", themythofcrawl.core.ApiIndex.common(String.valueOf(ui.api.groupModel.getValueAt(row, GroupTableModel.URL_COL))));
            p.group.setSelectedIndex(1, true);
        });
        on(() -> {
            assertTrue(p.model.rows.stream().allMatch(l -> l.kind() == themythofcrawl.app.BurpHistory.Kind.METHOD));
            assertTrue(p.model.rows.stream().anyMatch(l -> l.call().method().equals("PUT") && l.gid() == api("PUT", "/api/orders/1041").gid()));
            assertTrue(p.open.isVisible() || p.add.isVisible());
            assertFalse(p.use.isVisible());
        });
        // one that JCrawl does not have
        on(() -> {
            int del = java.util.stream.IntStream.range(0, p.model.getRowCount()).filter(i -> p.model.rows.get(i).call().method().equals("DELETE")).findFirst().orElseThrow();
            p.table.setRowSelectionInterval(del, del);
        });
        until("đọc xong", () -> p.picked != null && p.add.isVisible() && p.add.isEnabled());
        int before = e.groups().size();
        on(() -> p.add.doClick());
        until("thêm dòng", () -> e.groups().size() == before + 1);
        until("giờ mở được", () -> p.open.isVisible() && !p.add.isVisible());
        on(() -> p.search.setText("search 200"));
        until("tìm", () -> p.model.getRowCount() == 1 && p.model.rows.get(0).call().path().startsWith("/api/orders/search"));
        on(() -> p.search.setText("khong-co-dau"));
        until("không thấy", () -> p.model.getRowCount() == 0);
        on(() -> p.search.setText(""));
        until("về lại", () -> p.model.getRowCount() > 0);
        on(() -> p.only.doClick());
        on(() -> p.group.setSelectedIndex(0, true));
        int all = p.model.getRowCount();
        on(() -> p.only.doClick());
        assertTrue(p.model.getRowCount() < all, "tích lại thì bớt dòng lỗi");
    }

    @Test
    void theTreeHasTheSameTabsAndAHeldRequestHasNone() throws Exception {
        open();
        ApiGroup g = api("PUT", "/api/orders/1041");
        on(() -> ui.jumpToTreeBranchOrApi(g, g.branch(), false));
        until("chọn trong cây", () -> ui.treeTab.callTabs.shown() == g);
        on(() -> ui.treeTab.callTabs.open(CallTabs.HISTORY));
        HistoryPane p = ui.treeTab.callTabs.history;
        until("có dòng", () -> p.model.getRowCount() == 3);
        on(() -> ui.treeTab.callTabs.show(null));
        on(() -> {
            assertFalse(p.isShowing());
            assertEquals(CallTabs.MESSAGES, ui.treeTab.callTabs.toggle.selectedIndex());
        });
        site.none = true;
        on(() -> {
            ui.treeTab.callTabs.show(g);
            ui.treeTab.callTabs.open(CallTabs.HISTORY);
            ui.burpHistory.again();
        });
        until("nói rõ là không có history", () -> p.foot.getText().contains("Không đọc được history ở đây") && p.model.getRowCount() == 1);
        on(() -> assertTrue(p.selected().now() && !p.use.isEnabled(), "bản đang dùng vẫn hiện"));
    }

    @Test
    void anotherWorkspaceShowsNothingOfTheLastOne() throws Exception {
        open();
        ApiGroup g = api("PUT", "/api/orders/1041");
        HistoryPane p = history(g);
        themythofcrawl.store.FileStorage other = ws.create("Khác", "admin");
        on(() -> ui.openWorkspaceAt(other.dir()));
        until("không còn API của workspace trước", () -> ui.api.pane.shown() == null && ui.treeTab.callTabs.shown() == null);
        on(() -> assertEquals(0, ui.api.groupModel.getRowCount()));
        assertTrue(e.groups().isEmpty());
        until("bảng history cũng trống", () -> !p.isShowing());
    }
}
