package themythofcrawl.ui;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.awt.Component;
import java.awt.Container;
import java.awt.Dimension;
import java.awt.Rectangle;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;

import javax.swing.AbstractButton;
import javax.swing.JComponent;
import javax.swing.KeyStroke;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import themythofcrawl.core.ProxyInterceptQueue.PendingRequest;
import themythofcrawl.core.ProxyInterceptQueue.ResolutionKind;
import themythofcrawl.model.ApiGroup;
import themythofcrawl.model.RoleResult;
import themythofcrawl.ui.kit.OneRow;
import themythofcrawl.ui.theme.Theme;

/**
 * V_16.23: the bar at the top is one line, the buttons about a call are one button: both rows open when they are asked for, stay as the user
 * left them, are the same on every page, and nothing that was there before is lost.
 */
class V1623BarsTest {
    private static void lay(Component c) {
        if (c instanceof Container k) {
            k.doLayout();
            for (Component x : k.getComponents()) {
                lay(x);
            }
        }
    }

    private static List<String> words(Container c) {
        return ListWorld.texts(c).stream().filter(x -> x != null && !x.isBlank()).toList();
    }

    private static List<String> words(OneRow row, int width) {
        row.setSize(width, row.getPreferredSize().height);
        lay(row);
        return words(row);
    }

    private static void press(MainPanel ui, String keys) {
        JComponent r = ui.root();
        Object name = r.getInputMap(JComponent.WHEN_ANCESTOR_OF_FOCUSED_COMPONENT).get(KeyStroke.getKeyStroke(keys));
        if (name == null) {
            name = r.getInputMap(JComponent.WHEN_IN_FOCUSED_WINDOW).get(KeyStroke.getKeyStroke(keys));
        }
        assertNotNull(name, keys);
        r.getActionMap().get(name).actionPerformed(new java.awt.event.ActionEvent(r, 1, keys));
    }

    // =================================================================== the bar at the top
    @Test
    void theRowOfTheTopBarOpensClosesAndIsRemembered(@TempDir Path dir) throws Exception {
        V1615MenuTest.withUi(dir, (ui, e) -> {
            TopBar b = ui.top;
            assertFalse(b.open(), "closed until it is asked for");
            assertFalse(b.full.getParent().isVisible());
            assertEquals(Theme.current().scaled(Theme.BAR_TOP), b.row.getPreferredSize().height, "one line of 40");
            press(ui, "ctrl alt B");
            assertTrue(b.open() && b.full.getParent().isVisible());
            assertTrue(UiPrefs.topOpen(ui.uiPrefs), "remembered");
            for (int v : new int[] {MainPanel.VIEW_TIME, MainPanel.VIEW_API, MainPanel.VIEW_BRANCH}) {
                ui.showView(v);
                assertTrue(b.open(), "the same on every page");
            }
            b.arrow.doClick();
            assertFalse(b.open());
            assertFalse(UiPrefs.topOpen(ui.uiPrefs));
        });
    }

    @Test
    void whatTheClosedRowSaysStandsAtTheBottomAndOneClickOpensIt(@TempDir Path dir) throws Exception {
        V1615MenuTest.withUi(dir, (ui, e) -> {
            List<String> bottom = words(ui.shell.statusBar);
            assertTrue(bottom.contains(e.config().autoSend ? "Tự gửi vai trò" : "Không tự gửi vai trò"), bottom.toString());
            assertTrue(bottom.stream().anyMatch(s -> s.startsWith("Chặn")), bottom.toString());
            assertFalse(bottom.contains("Hiện thanh trên"), "only when there is none: " + bottom);
            ui.setHeaderVisible(false);
            assertTrue(words(ui.shell.statusBar).contains("Hiện thanh trên"), "the way back");
            ui.setHeaderVisible(true);
            ui.update(c -> c.autoSend = !c.autoSend);
            ui.syncHeader();
            assertTrue(words(ui.shell.statusBar).contains(e.config().autoSend ? "Tự gửi vai trò" : "Không tự gửi vai trò"), "follows the switch");
        });
    }

    @Test
    void everyButtonOfTheClosedRowsIsFoundByTheSearchAndOpensItsRow(@TempDir Path dir) throws Exception {
        V1615MenuTest.withUi(dir, (ui, e) -> {
            ApiGroup g = e.groups().get(0);
            ui.treeTab.jumpTo(g, null, false);
            List<Commands.Command> all = Reachable.all(ui, new HashSet<>());
            for (String s : List.of("Gửi ngay", "Lưu request", "Định dạng JSON", "Khôi phục", "Đánh dấu {id}", "Soạn request")) {
                List<Commands.Command> found = all.stream().filter(c -> c.title().equals(s)).toList();
                assertEquals(1, found.size(), s + ": once, not once for every place");
                ui.treeTab.callTabs.bar.open(false);
                found.get(0).run().run();
                assertTrue(ui.treeTab.callTabs.bar.open(), s + ": its row is open now");
            }
            assertTrue(all.stream().anyMatch(c -> c.title().contains("Chờ duyệt") || c.hint().contains("Chặn & gửi lại")), "the lines of the lists too");
        });
    }

    // =================================================================== the line above a call
    @Test
    void theLineAboveACallIsTheSameInBothPlacesAndItsRowOpensInBoth(@TempDir Path dir) throws Exception {
        V1615MenuTest.withUi(dir, (ui, e) -> {
            ApiGroup g = e.groups().get(0);
            CallBar tree = ui.treeTab.callTabs.bar, table = ui.api.pane.bar;
            assertFalse(words(tree.line, 1300).contains("Thao tác"), "nothing is picked: nothing to do with it");
            assertTrue(words(tree.line).contains("Chưa chọn API"));
            ui.treeTab.jumpTo(g, null, false);
            ui.api.showGroup(g);
            for (CallBar b : List.of(tree, table)) {
                List<String> w = words(b.line, 1300);
                assertTrue(w.contains("Thao tác") && w.contains(themythofcrawl.core.Text.apiLabel(g.gid())), w.toString());
                assertFalse(b.row.getParent().isVisible(), "closed until it is asked for");
            }
            assertEquals(tree.line.getPreferredSize().height, table.line.getPreferredSize().height);
            tree.actions.doClick();
            assertTrue(tree.row.getParent().isVisible() && table.row.getParent().isVisible(), "open in both");
            assertEquals("1", ui.uiPrefs.get(CallBar.KEY));
            ui.api.pane.open(ApiPane.View.MESSAGES);
            List<String> a = words(tree.row, 1300), c = words(table.row, 1300);
            assertEquals(a.subList(1, a.size()), c.subList(1, c.size()), "the same buttons in the same order; only how much is sent is another");
            assertEquals(List.of("Lưu request", "Định dạng JSON", "Khôi phục", "Đánh dấu {id}", "Chặn & gửi lại", "Soạn request", "Khác"), a.subList(1, a.size()));
            table.actions.doClick();
            assertFalse(tree.row.getParent().isVisible() || table.row.getParent().isVisible(), "closed in both");
            tree.open(true);
            ui.treeTab.callTabs.open(CallTabs.HISTORY);
            assertFalse(tree.row.has(tree.save) || tree.row.has(tree.json) || tree.row.has(tree.back), "nothing is typed there");
            assertTrue(tree.row.has(tree.mark) && tree.row.has(tree.compose));
        });
    }

    @Test
    void theLinesAboveACallAreWholeAtEveryWidth(@TempDir Path dir) throws Exception {
        V1615MenuTest.withUi(dir, (ui, e) -> {
            ApiGroup g = e.groups().get(0);
            ui.treeTab.jumpTo(g, null, false);
            ui.api.showGroup(g);
            ui.api.pane.open(ApiPane.View.MESSAGES);
            ui.api.pane.bar.open(true);
            for (CallBar b : List.of(ui.treeTab.callTabs.bar, ui.api.pane.bar)) {
                b.count((b == ui.api.pane.bar ? 5 : 3) - 2, 1234);
                b.count((b == ui.api.pane.bar ? 5 : 3) - 1, 56);
                for (int w = 250; w <= 2200; w += 10) {
                    for (OneRow row : List.of(b.line, b.row)) {
                        whole(row, w);
                    }
                    assertTrue(b.line.has(b.toggle) != b.line.has(b.see), w + " px: one way to change what is seen");
                    assertTrue(b.line.has(b.actions) && b.line.has(b.x) && b.row.has(b.send) && b.row.has(b.more), w + " px");
                }
            }
        });
    }

    /** Nothing in the line is cut, over something else or out of sight. */
    static void whole(OneRow row, int w) {
        row.setSize(w, row.getPreferredSize().height);
        lay(row);
        List<Component> on = new ArrayList<>();
        for (Component c : row.getComponents()) {
            if (c.isVisible() && c.getWidth() > 0) {
                on.add(c);
            }
        }
        for (Component c : on) {
            String what = w + " px, " + (c instanceof AbstractButton b ? b.getText() : c.getClass().getSimpleName()) + " " + c.getBounds();
            assertTrue(c.getX() >= 0 && c.getX() + c.getWidth() <= w, what + ": out of the line");
            if (!(c instanceof OneRow.Elastic)) {
                assertTrue(c.getWidth() >= c.getPreferredSize().width, what + ": cut");
            }
            for (Component d : on) {
                assertTrue(c == d || !c.getBounds().intersects(d.getBounds()), what + " over " + d.getBounds());
            }
        }
    }

    // =================================================================== a request that is held
    @Test
    void aHeldRequestAlwaysShowsItsButtonsAndLeavesNothingBehind(@TempDir Path dir) throws Exception {
        V1615MenuTest.withUi(dir, (ui, e) -> {
            TreeTab t = ui.treeTab;
            CallTabs tabs = t.callTabs;
            assertFalse(tabs.bar.open());
            PendingRequest p = e.proxyQueue().pending().get(0);
            t.look(List.of(), true);
            t.tree.selectHeld(p.id());
            assertSame(p, t.shownHeld());
            assertTrue(tabs.heldBar.panel.isVisible() && !tabs.bar.panel.isVisible(), "one line at a time");
            tabs.heldBar.panel.setSize(1300, 38);
            lay(tabs.heldBar.panel);
            List<String> w = words(tabs.heldBar.panel);
            for (String s : List.of("Chờ duyệt, chưa gửi", "Gửi tới site", "Giữ trên cây", "Hủy request", "Hàng chờ...", "Định dạng JSON")) {
                assertTrue(w.contains(s), s + " in " + w);
            }
            // decided somewhere else: no bytes of it stay where they could be sent for another API
            e.releaseHeld(p, ResolutionKind.DROP, null);
            t.onProxyQueueChanged(true);
            assertNull(t.shownHeld());
            assertNull(tabs.shown());
            assertTrue(tabs.bar.panel.isVisible() && !tabs.heldBar.panel.isVisible());
            assertTrue(words(tabs.bar.line).contains("Chưa chọn API"));
            // and an API after it has its own messages and its own buttons
            ApiGroup g = e.groups().get(0);
            t.jumpTo(g, null, false);
            assertSame(g, tabs.shown());
            assertFalse(tabs.heldBar.panel.isVisible());
            assertTrue(words(t.callTabs).stream().anyMatch(s -> s.contains("lúc crawl, sửa ở đây được")), words(t.callTabs).toString());
        });
    }

    @Test
    void whatIsTypedIntoAHeldRequestIsKeptWhenItIsClosed(@TempDir Path dir) throws Exception {
        V1615MenuTest.withUi(dir, (ui, e) -> {
            TreeTab t = ui.treeTab;
            PendingRequest p = e.proxyQueue().pending().get(1);
            t.look(List.of(), true);
            p.draft("POST /api/pay/1 HTTP/1.1\r\nHost: api.shop.test\r\nX-Typed: 1\r\n\r\n".getBytes(StandardCharsets.ISO_8859_1));
            t.tree.selectHeld(p.id());
            AbstractButton x = (AbstractButton) named(t.callTabs.heldBar.panel, "Đóng, request vẫn chờ duyệt");
            x.doClick();
            assertNull(t.shownHeld());
            assertEquals(2, e.proxyQueue().pendingCount(), "it still waits");
            assertTrue(new String(p.payload(), StandardCharsets.ISO_8859_1).contains("X-Typed"), "what was typed is still there");
        });
    }

    private static Component named(Container in, String name) {
        for (Component c : in.getComponents()) {
            if (c instanceof AbstractButton b && name.equals(b.getAccessibleContext().getAccessibleName())) {
                return c;
            }
            Component x = c instanceof Container k ? named(k, name) : null;
            if (x != null) {
                return x;
            }
        }
        return null;
    }

    // =================================================================== what each message says
    @Test
    void bothPlacesSayTheSameAboutTheMessagesOfARole(@TempDir Path dir) throws Exception {
        V1615MenuTest.withUi(dir, (ui, e) -> {
            ApiGroup g = e.groups().get(0);
            for (RoleResult r : g.entries()) {
                MessagePair a = new MessagePair(ui, PairLook.CALLS), b = new MessagePair(ui, PairLook.BUGS);
                a.about(g, r);
                b.about(g, r);
                assertEquals(a.said(), b.said());
                assertTrue(r.status() == null || a.said().startsWith(r.status() + " " + themythofcrawl.core.ApiLook.verdict(g, r)), a.said());
                List<String> w = words(a.panel);
                assertTrue(w.contains("Request") && w.contains("Response"), w.toString());
                assertTrue(w.stream().anyMatch(s -> s.contains(r.original() ? "lúc crawl" : r.roleName())), w.toString());
                a.clear();
                assertFalse(words(a.panel).stream().anyMatch(s -> s.contains("byte")), "nothing is left of it");
            }
        });
    }

    // =================================================================== the picked row stays in sight
    @Test
    void thePickedRowStaysInSightWhenThePlaceGetsLower(@TempDir Path dir) throws Exception {
        java.util.concurrent.atomic.AtomicReference<javax.swing.JScrollPane> pane = new java.util.concurrent.atomic.AtomicReference<>();
        themythofcrawl.ui.kit.ThemedTable t = ListWorld.get(() -> {
            themythofcrawl.ui.kit.ThemedTable x = new themythofcrawl.ui.kit.ThemedTable(new javax.swing.table.DefaultTableModel(200, 2));
            x.rowHeight(20);
            pane.set(new javax.swing.JScrollPane(x));
            x.addNotify();
            size(pane.get(), 600);
            x.setRowSelectionInterval(25, 25);
            return x;
        });
        FakeTracking.edt(() -> size(pane.get(), 200));
        FakeTracking.edt(() -> {
            Rectangle v = t.getVisibleRect();
            assertTrue(v.contains(t.getCellRect(25, 0, true).getLocation()) && v.contains(10, t.getCellRect(25, 0, true).y + 19), "row 25 in " + v);
            size(pane.get(), 600);
            t.scrollRectToVisible(t.getCellRect(150, 0, true));                      // the user looks somewhere else
        });
        FakeTracking.edt(() -> size(pane.get(), 200));
        FakeTracking.edt(() -> assertFalse(t.getVisibleRect().intersects(t.getCellRect(25, 0, true)), "nobody is taken away from where they look"));
    }

    private static void size(javax.swing.JScrollPane p, int h) {
        p.setSize(new Dimension(400, h));
        p.doLayout();
        p.getViewport().doLayout();
    }
}
