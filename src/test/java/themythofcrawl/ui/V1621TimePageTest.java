package themythofcrawl.ui;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.awt.event.ActionEvent;
import java.awt.image.BufferedImage;
import java.nio.file.Path;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;

import javax.swing.AbstractButton;
import javax.swing.JMenu;
import javax.swing.JPopupMenu;
import javax.swing.KeyStroke;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import themythofcrawl.Speed;
import themythofcrawl.app.Engine;
import themythofcrawl.core.ApiLook;
import themythofcrawl.core.Config;
import themythofcrawl.model.ApiGroup;

/** V_16.21: Thu thập > Theo thời gian is a log: the newest on top, a branch without an API takes no room, and nothing the old page did is gone. */
class V1621TimePageTest {
    @TempDir
    Path dir;

    private static List<String> words(TimePage p) {
        List<String> out = new ArrayList<>();
        for (int r = 0; r < p.table.table.getRowCount(); r++) {
            List<String> l = new ArrayList<>();
            for (int c = 0; c < p.table.table.getColumnCount(); c++) {
                String s = String.valueOf(p.table.table.getValueAt(r, c));
                if (!s.isEmpty() && !(c == 0 && !p.table.head(r))) {        // the clock is not the same on every run
                    l.add(s);
                }
            }
            out.add(p.table.head(r) ? "# " + l.get(0).replaceAll(", \\d\\d:\\d\\d:\\d\\d", "") : String.join(" | ", l));
        }
        return out;
    }

    private static void key(TimePage p, String k) {
        Object n = p.table.table.getInputMap(javax.swing.JComponent.WHEN_FOCUSED).get(KeyStroke.getKeyStroke(k));
        p.table.table.getActionMap().get(n).actionPerformed(new ActionEvent(p.table.table, 1, ""));
    }

    private static List<String> items(JPopupMenu m) {
        List<String> out = new ArrayList<>();
        walk(m, out);
        return out;
    }

    private static void walk(java.awt.Container c, List<String> out) {
        for (java.awt.Component x : c instanceof JMenu j ? j.getMenuComponents() : c.getComponents()) {
            if (x instanceof AbstractButton b && b.getText() != null) {
                out.add(b.getText());
            }
            if (x instanceof java.awt.Container y) {
                walk(y, out);
            }
        }
    }

    private ListWorld world() throws Exception {
        ListWorld w = new ListWorld().open(dir);
        w.act(() -> w.t.ui.history.reload());
        return w;
    }

    @Test
    void theLogReadsFromTheLastOneFound() throws Exception {
        ListWorld w = world();
        try {
            TimePage p = w.t.ui.history;
            List<String> l = ListWorld.get(() -> words(p));
            int n = w.t.engine.groups().size();
            assertEquals(n, l.stream().filter(s -> !s.startsWith("# ")).count());
            assertTrue(l.get(0).startsWith("# ") && l.get(0).contains(ListWorld.ORDER.substring(ListWorld.ORDER.lastIndexOf('>') + 2)) && l.get(0).contains("1 API"), l.get(0));
            assertTrue(l.get(1).contains("/api/v1/orders/88/invoice"), l.get(1));
            // the last branch was gone to twice, so it is there twice
            assertEquals(2, l.stream().filter(s -> s.startsWith("# ") && s.contains(ListWorld.ORDER.substring(ListWorld.ORDER.lastIndexOf('>') + 2))).count());
            assertTrue(l.stream().filter(s -> s.startsWith("# ")).allMatch(s -> !s.contains("0 API,") && !s.contains("/")), l.toString());
            assertEquals(List.of(), ListWorld.get(p::pickedApis), "nothing is picked that the user did not pick");
            assertEquals("Gửi mục chọn", ListWorld.get(p.bar.send::getText), "so the button names no number");
        } finally {
            w.t.close();
        }
    }

    @Test
    void aHostHasAColumnOnlyWhenThereAreTwo() throws Exception {
        ListWorld w = world();
        try {
            TimePage p = w.t.ui.history;
            assertFalse(ListWorld.get(() -> columns(p)).contains("Host"));
            String req = "GET /ping HTTP/1.1\r\nHost: other.test\r\n\r\n";
            w.t.engine.process(new Engine.Message(new themythofcrawl.model.Service("other.test", 443, true), req.getBytes(), "HTTP/1.1 200 OK\r\n\r\n{}".getBytes(),
                    "https://other.test/ping"), "Proxy", true, w.t.engine.findOrCreateBranch("Khác", false).id());
            w.t.engine.awaitCaptures();
            w.act(p::reload);
            assertEquals(List.of("Giờ", "API", "Method", "Host", "Đường dẫn", "Mã", "Đánh giá"), ListWorld.get(() -> columns(p)));
        } finally {
            w.t.close();
        }
    }

    private static List<String> columns(TimePage p) {
        List<String> out = new ArrayList<>();
        for (int c = 0; c < p.table.table.getColumnCount(); c++) {
            out.add(p.table.table.getColumnName(c));
        }
        return out;
    }

    @Test
    void whatIsPickedStaysPickedWhileMoreComesIn() throws Exception {
        ListWorld w = world();
        try {
            TimePage p = w.t.ui.history;
            List<ApiGroup> two = w.t.engine.groups().stream().filter(g -> g.branch().equals(ListWorld.CART)).limit(2).toList();
            w.act(() -> p.pick(two));
            assertEquals(2, ListWorld.get(p::pickedApis).size());
            assertEquals("Gửi 2 mục chọn", ListWorld.get(p.bar.send::getText));
            for (int i = 0; i < 30; i++) {
                ListWorld.cap(w.t.engine, ListWorld.USER, "GET", "/api/v1/more/" + ListWorld.word(i), 200);
            }
            w.t.engine.awaitCaptures();
            w.act(p::reload);
            assertEquals(java.util.Set.copyOf(two), java.util.Set.copyOf(ListWorld.get(p::pickedApis)));
            w.act(() -> key(p, "ESCAPE"));
            assertEquals(0, ListWorld.get(p::pickedApis).size());
        } finally {
            w.t.close();
        }
    }

    /** The keys of the page and the status line mean what is picked here, not what was picked in the tree before. */
    @Test
    void sendingAndDeletingMeanWhatIsPickedHere() throws Exception {
        ListWorld w = world();
        try {
            MainPanel ui = w.t.ui;
            List<ApiGroup> all = w.t.engine.groups();
            w.act(() -> {
                ui.selectTab(ui.treeTab.panel);
                ui.treeTab.tree.rebuild(true);
                ui.treeTab.tree.selectGroup(all.get(0));
                ui.selectTab(ui.history.panel);
            });
            assertEquals(List.of(), ListWorld.get(ui::shortcutTargetGroups));
            w.act(() -> ui.history.pick(List.of(all.get(3))));
            assertEquals(List.of(all.get(3)), ListWorld.get(ui::shortcutTargetGroups));
            assertEquals(List.of(all.get(3)), ListWorld.get(() -> ui.scope().groups()));
            assertEquals(all.get(3).branch(), ListWorld.get(ui::selectedBranch));
            w.act(() -> ui.history.pick(List.of(all.get(0), all.get(3))));
            assertNull(ListWorld.get(ui::selectedBranch), "two branches are not one");
            assertEquals(2, ListWorld.get(() -> ui.scope().groups()).size());
        } finally {
            w.t.close();
        }
    }

    @Test
    void enterOpensTheApi() throws Exception {
        ListWorld w = world();
        try {
            MainPanel ui = w.t.ui;
            ApiGroup g = w.t.engine.groups().get(4);
            w.act(() -> {
                ui.selectTab(ui.history.panel);
                ui.history.pick(List.of(g));
                key(ui.history, "ENTER");
            });
            assertTrue(ListWorld.get(() -> ui.selectedTab() == ui.api.panel));
            assertEquals(List.of(g), ListWorld.get(ui.api::selectedGroups));
        } finally {
            w.t.close();
        }
    }

    @Test
    void chipsSearchAndDayNarrowTheListAndCanBeTakenAway() throws Exception {
        ListWorld w = world();
        try {
            TimePage p = w.t.ui.history;
            List<ApiGroup> all = w.t.engine.groups();
            for (ApiLook l : ApiLook.values()) {
                long n = all.stream().filter(l::is).count();
                w.act(() -> p.chips.choose(l));
                assertEquals(n, ListWorld.get(() -> words(p)).stream().filter(s -> !s.startsWith("# ")).count(), l.label);
                assertTrue(ListWorld.get(() -> p.filters.wanted(p.chips.of.get(l))), "what is chosen can be taken away: " + l.label);
            }
            w.act(() -> p.chips.choose(null));
            for (ApiLook l : ApiLook.values()) {
                assertEquals(all.stream().anyMatch(l::is), ListWorld.get(() -> p.filters.wanted(p.chips.of.get(l))), l.label);
            }
            w.act(() -> {
                p.search.setText("invoice");
                p.fill();
            });
            assertEquals(2, ListWorld.get(() -> words(p)).size());
            w.act(() -> {
                p.search.setText("khong co dau");
                p.fill();
            });
            assertEquals("Bỏ lọc", ListWorld.get(p.emptyMain::getText));
            w.act(() -> p.emptyMain.doClick(0));
            assertEquals(all.size(), ListWorld.get(() -> words(p)).stream().filter(s -> !s.startsWith("# ")).count());
            assertFalse(ListWorld.get(() -> p.filters.wanted(p.day)), "one day only: there is no day to choose");
            w.act(() -> p.only(LocalDate.now()));
            assertEquals("Hôm nay", ListWorld.get(p.day::getText));
            assertEquals(all.size(), ListWorld.get(() -> words(p)).stream().filter(s -> !s.startsWith("# ")).count());
            w.act(() -> p.only(LocalDate.now().minusDays(9)));
            assertEquals(0, ListWorld.get(() -> p.table.table.getRowCount()));
            w.act(p::reload);
            assertNull(ListWorld.get(p::only), "a day that has nothing any more is not kept");
        } finally {
            w.t.close();
        }
    }

    /** What the cards, the matrix and the text of the old page could do is in a menu here or on a page of its own. */
    @Test
    void nothingTheOldPageDidIsGone() throws Exception {
        ListWorld w = world();
        try {
            MainPanel ui = w.t.ui;
            TimePage p = ui.history;
            w.act(() -> p.pick(List.of(w.t.engine.groups().get(0))));
            List<String> more = ListWorld.get(() -> items(p.menu()));
            for (String s : List.of("Mở hết", "Thu hết", "Chép báo cáo dạng chữ", "Hướng dẫn chọn nhiều...")) {
                assertTrue(more.contains(s), s + " in " + more);
            }
            List<String> out = ListWorld.get(() -> {
                ClusterMenu m = ClusterMenu.popup();
                p.exportItems(m);
                return items(m.menu());
            });
            assertEquals(List.of("Xuất Excel (.xlsx)...", "Xuất báo cáo (.txt, .md)...", "Xuất ma trận vai trò (.json)..."), out.stream().filter(s -> s.startsWith("Xuất")).toList());
            List<String> head = ListWorld.get(() -> items(p.runMenu(p.runAt(0)).menu()));
            assertTrue(head.stream().anyMatch(s -> s.startsWith("Gửi 1 API")) && head.contains("Đặt làm nhánh đích") && head.contains("Xem nhánh trong cây") && head.contains("Thu gọn nhóm này"), head.toString());
        } finally {
            w.t.close();
        }
    }

    @Test
    void theOtherBranchesStepBackWhileOneIsWorkedOn() throws Exception {
        ListWorld w = world();
        try {
            TimePage p = w.t.ui.history;
            ApiGroup in = w.t.engine.groups().stream().filter(g -> g.branch().equals(ListWorld.CART)).findFirst().orElseThrow();
            ApiGroup out = w.t.engine.groups().stream().filter(g -> g.branch().equals(ListWorld.PROD)).findFirst().orElseThrow();
            BranchColorPainter.now = () -> System.currentTimeMillis() + 3_600_000;           // an hour later: none of them has just come in
            assertFalse(ListWorld.get(() -> p.faint(String.valueOf(out.gid()))));
            w.act(() -> p.pick(List.of(in)));
            assertTrue(ListWorld.get(() -> p.faint(String.valueOf(out.gid()))));
            assertFalse(ListWorld.get(() -> p.faint(String.valueOf(in.gid()))));
            Config c = w.t.engine.config().copy();
            c.treeWorkMode = themythofcrawl.core.WorkScope.Mode.NONE.name();
            w.t.engine.applyConfig(c);
            w.act(() -> p.pick(List.of(in)));
            assertFalse(ListWorld.get(() -> p.faint(String.valueOf(out.gid()))), "switched off in the tree: also here");
        } finally {
            BranchColorPainter.now = System::currentTimeMillis;
            w.t.close();
        }
    }

    /** 3,000 APIs in 40 branches: filled, drawn and scrolled without a wait. */
    @Test
    @Speed
    void threeThousandApis() throws Exception {
        ListWorld w = new ListWorld().large(dir, 9000, 1);
        try {
            TimePage p = w.t.ui.history;
            assertEquals(3000, w.t.engine.groups().size());
            w.act(p::reload);
            long[] ms = new long[2];
            w.act(() -> {
                long a = System.nanoTime();
                p.reload();
                ms[0] = (System.nanoTime() - a) / 1_000_000;
                p.table.table.setSize(1200, 700);
                p.table.table.doLayout();
                BufferedImage i = new BufferedImage(1200, 700, BufferedImage.TYPE_INT_RGB);
                var g = i.createGraphics();
                ms[1] = Long.MAX_VALUE;                                   // the quickest of ten: the other test processes take their share of the machine
                for (int k = 0; k < 10; k++) {
                    a = System.nanoTime();
                    g.setClip(0, 0, 1200, 700);
                    p.table.table.paint(g);
                    ms[1] = Math.min(ms[1], (System.nanoTime() - a) / 1_000_000);
                }
            });
            assertTrue(ms[0] < 700, "fill " + ms[0] + " ms");
            assertTrue(ms[1] < 60, "paint " + ms[1] + " ms");
        } finally {
            w.t.close();
        }
    }

    @Test
    void anEmptyProjectSaysWhatToDo() throws Exception {
        FakeTracking t = new FakeTracking();
        try {
            t.open(dir, "3");
            TimePage p = t.ui.history;
            for (boolean on : new boolean[] {false, true}) {
                Config c = t.engine.config().copy();
                c.captureEnabled = on;
                t.engine.applyConfig(c);
                FakeTracking.edt(p::reload);
                assertEquals(on ? "Chọn nhánh đích..." : "Bật bắt request", ListWorld.get(p.emptyMain::getText));
            }
            Config c = t.engine.config().copy();
            c.captureEnabled = false;
            t.engine.applyConfig(c);
            FakeTracking.edt(() -> {
                p.reload();
                p.emptyMain.doClick(0);
            });
            assertTrue(t.engine.config().captureEnabled);
        } finally {
            t.close();
        }
    }
}
