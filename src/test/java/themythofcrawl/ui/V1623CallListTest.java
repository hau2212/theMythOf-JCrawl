package themythofcrawl.ui;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.awt.BorderLayout;
import java.awt.GraphicsEnvironment;
import java.awt.Rectangle;
import java.awt.Window;
import java.awt.image.BufferedImage;
import java.nio.file.Path;
import java.util.List;
import java.util.function.BooleanSupplier;

import javax.swing.JFrame;
import javax.swing.JSplitPane;
import javax.swing.SwingUtilities;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import themythofcrawl.app.BurpHistory;
import themythofcrawl.app.Engine;
import themythofcrawl.app.HistorySite;
import themythofcrawl.app.Prefs;
import themythofcrawl.app.V1614LinesTest;
import themythofcrawl.model.ApiGroup;
import themythofcrawl.store.Workspaces;

/** V_16.23: the narrow list of the calls of an API: each says where it differs from the one in use. Needs a screen. Made-up data. */
class V1623CallListTest {
    @TempDir
    Path tmp;
    private final HistorySite site = new HistorySite();
    private Engine e;
    private MainPanel ui;
    private JFrame frame;

    private void open() throws Exception {
        Assumptions.assumeTrue(!GraphicsEnvironment.isHeadless(), "cần màn hình");
        Workspaces ws = new Workspaces(Prefs.memory(), Prefs.memory(), null);
        ws.setRoot(tmp);
        e = V1614LinesTest.engine(site, ws.create("Shop", "admin"));
        HistoryPreview.shop(e, site);
        on(() -> {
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
            on(() -> {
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
        try {
            SwingUtilities.invokeAndWait(r);
        } catch (java.lang.reflect.InvocationTargetException x) {
            if (x.getCause() instanceof Error y) {
                throw y;
            }
            throw x;
        }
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

    private ApiGroup put() {
        return e.groups().stream().filter(g -> g.method().equals("PUT")).findFirst().orElseThrow();
    }

    private HistoryPane history() throws Exception {
        on(() -> {
            ui.jumpToGroup(put());
            ui.api.pane.open(ApiPane.View.HISTORY);
        });
        HistoryPane p = ui.api.pane.history;
        until("đọc xong history", () -> p.model.getRowCount() > 0 && p.foot.getText().startsWith("Đã đọc"));
        return p;
    }

    private static BurpHistory.Line at(HistoryPane p, String end) {
        return p.model.rows.stream().filter(l -> l.call().path().endsWith(end)).findFirst().orElseThrow();
    }

    @Test
    void everyCallSaysWhereItDiffersFromTheOneInUse() throws Exception {
        open();
        HistoryPane p = history();
        assertEquals(3, p.model.getRowCount());
        until("từng dòng nói khác chỗ nào", () -> p.differs(at(p, "1042")).startsWith("Khác ") && p.differs(at(p, "1043")).startsWith("Khác "));
        on(() -> {
            assertTrue(p.differs(at(p, "1042")).contains("mã 200"), p.differs(at(p, "1042")));
            assertTrue(p.differs(at(p, "1042")).startsWith("Khác đường dẫn, "), p.differs(at(p, "1042")));
            assertEquals("", p.differs(at(p, "1041")), "the one in use is not compared with itself");
            assertEquals(1, p.table.getColumnCount(), "one cell draws the whole call");
            assertEquals(null, p.table.getTableHeader());
        });
        // another one is in use: what was said before was about the other one
        on(() -> p.table.setRowSelectionInterval(p.model.rows.indexOf(at(p, "1042")), p.model.rows.indexOf(at(p, "1042"))));
        until("đọc xong bản 1042", () -> p.picked != null && p.picked.path().endsWith("1042") && p.use.isEnabled());
        on(() -> p.use.doClick());
        until("bản 1042 đang dùng", () -> p.model.rows.stream().anyMatch(l -> l.now() && l.call().path().endsWith("1042")));
        until("so lại với bản mới", () -> p.differs(at(p, "1043")).startsWith("Khác đường dẫn, ") && !p.differs(at(p, "1043")).contains("mã "));
        on(() -> ui.api.pane.open(ApiPane.View.OLD));
        VersionsPane v = ui.api.pane.versions;
        until("Bản cũ cũng nói", () -> v.model.getRowCount() == 1 && v.differs(v.model.rows.get(0)).contains("mã 409"));
    }

    /** Whatever is asked of it while it reads: it never says something about another API, and it ends. */
    @Test
    void jumpingAroundWhileItReads() throws Exception {
        open();
        HistoryPane p = history();
        for (int i = 0; i < 25; i++) {
            int k = i;
            on(() -> {
                ui.jumpToGroup(e.groups().get(k % e.groups().size()));
                p.group.setSelectedIndex(k % 3, true);
                p.search.setText(k % 7 == 3 ? "orders" : "");
            });
            Thread.sleep(k % 4 * 7);
        }
        on(() -> {
            p.search.setText("");
            p.group.setSelectedIndex(0, true);
            ui.jumpToGroup(put());
        });
        until("vẫn đúng API", () -> p.model.getRowCount() == 3 && p.api == put() && p.differs(at(p, "1043")).startsWith("Khác "));
    }

    @Test
    void theWidthIsKeptAndTheMessagesHaveTheRoom() throws Exception {
        open();
        HistoryPane p = history();
        JSplitPane s = (JSplitPane) p.getComponent(0);
        on(() -> {
            int left = s.getLeftComponent().getWidth(), right = s.getRightComponent().getWidth();
            assertTrue(right > left * 3 / 2, left + " and " + right);
        });
        on(() -> s.setDividerLocation(300));
        until("nhớ độ rộng", () -> "300".equals(ui.uiPrefs.get("tmoc.ui.calls.w")));
        on(() -> {
            ui.jumpToTreeBranchOrApi(put(), null, false);
            ui.treeTab.callTabs.open(CallTabs.HISTORY);
        });
        HistoryPane t = ui.treeTab.callTabs.history;
        until("trang kia cũng vậy", () -> t.isShowing() && ((JSplitPane) t.getComponent(0)).getDividerLocation() == 300);
        on(() -> frame.setSize(760, 700));
        until("cửa sổ hẹp vẫn còn chỗ cho hai bản", () -> t.compare.getWidth() > 0 && ((JSplitPane) t.getComponent(0)).getDividerLocation() <= t.getWidth() * 60 / 100 + 1);
        on(() -> frame.setSize(1500, 900));
        until("rộng ra thì về như cũ", () -> ((JSplitPane) t.getComponent(0)).getDividerLocation() == 300);
    }

    @Test
    void theLinesOfButtonsFitAtAnyWidth() throws Exception {
        open();
        HistoryPane p = history();
        on(() -> {
            for (int w = 1000; w >= 170; w -= 13) {
                V1623BarsTest.whole(p.top, w);
                assertTrue(w < 215 || p.top.has(p.search), "the search is there at " + w);
            }
            for (int w = 1000; w >= 300; w -= 17) {
                V1623BarsTest.whole(p.compare.bar, w);
                V1623BarsTest.whole(p.actions, w);
            }
        });
    }

    /** Painted at any width and row height, in the light and the dark look. */
    @Test
    void theRowsArePaintedAtAnySize() throws Exception {
        open();
        HistoryPane p = history();
        until("đọc xong", () -> p.differs(at(p, "1043")).startsWith("Khác "));
        on(() -> {
            for (int w : new int[] {20, 90, 160, 240, 350, 700}) {
                for (int h : new int[] {30, 44, 48, 60, 90}) {
                    for (int r = 0; r < p.model.getRowCount(); r++) {
                        var c = (javax.swing.JComponent) p.table.getCellRenderer(r, 0).getTableCellRendererComponent(p.table, p.table.getValueAt(r, 0), r == 1, false, r, 0);
                        c.setBounds(new Rectangle(w, h));
                        BufferedImage im = new BufferedImage(w, h, BufferedImage.TYPE_INT_RGB);
                        c.paint(im.createGraphics());
                        assertFalse(c.getToolTipText().contains("<html"), c.getToolTipText());
                        assertTrue(c.getAccessibleContext().getAccessibleName().contains(p.model.rows.get(r).call().path()));
                    }
                }
            }
            int h = p.table.getRowHeight();
            assertEquals(RowSize.row() * 2 - themythofcrawl.ui.theme.Theme.current().scaled(4), h, "as high as two rows of any other list");
        });
    }
}
