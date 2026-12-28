package themythofcrawl.ui;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.awt.Component;
import java.awt.GraphicsEnvironment;
import java.awt.KeyEventDispatcher;
import java.awt.KeyboardFocusManager;
import java.awt.event.KeyEvent;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

import javax.swing.JFrame;
import javax.swing.JLabel;
import javax.swing.JMenuItem;
import javax.swing.JPopupMenu;
import javax.swing.MenuElement;
import javax.swing.MenuSelectionManager;
import javax.swing.SwingUtilities;

import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import themythofcrawl.Speed;
import themythofcrawl.app.Engine;
import themythofcrawl.model.ApiGroup;
import themythofcrawl.model.Role;

/** V_16.15 (B10): the quick search finds every export, every line of a list and every button, and its Enter sends nothing. */
class V1615FindTest {

    private static List<String> search(MainPanel ui, String words) {
        ui.spotlight.refreshResults(words);
        List<String> out = new ArrayList<>();
        for (int i = 0; i < ui.spotlight.itemCount(); i++) {
            out.add(ui.spotlight.resultList().getModel().getElementAt(i).title());
        }
        return out;
    }

    @Test
    void everyExportIsFoundByOneWordWithAndWithoutAccents(@TempDir Path dir) throws Exception {
        V1615MenuTest.withUi(dir, (ui, e) -> {
            List<String> plain = search(ui, "xuat");
            assertEquals(plain, search(ui, "Xuất"), "accents or not, the same list");
            for (String want : List.of("Xuất Excel (.xlsx)...", "Xuất báo cáo (.txt, .md)...", "Xuất ma trận vai trò (.json)...", "Xuất ma trận phân quyền ra Excel...",
                    "Xuất ma trận phân quyền ra JSON...", "Xuất danh sách lỗi ra Excel...", "Xuất danh sách lỗi ra JSON...", "Xuất hỏi đáp nội bộ...",
                    "Xuất round trên server ra Excel...", "Xuất báo cáo dự án (.xlsx)...", "Xuất Danh sách đẩy cho Logger++...", "Xuất workspace ra file...")) {
                assertEquals(1, plain.stream().filter(want::equals).count(), want + " in " + plain);
            }
            assertTrue(search(ui, "json lỗi").contains("Xuất danh sách lỗi ra JSON..."), "words in any order");
            List<String> client = search(ui, "khach hang");
            assertTrue(client.containsAll(List.of("Cập nhật file gửi khách...", "Khách hàng")), "" + client);
        });
    }

    @Test
    void everyLineOfEveryListAndEveryButtonIsFoundByItsOwnWords(@TempDir Path dir) throws Exception {
        V1615MenuTest.withUi(dir, (ui, e) -> {
            List<Commands.Command> all = ui.spotlight.commands();
            Set<String> twice = new HashSet<>();
            for (Commands.Command c : all) {
                assertFalse(c.title().isBlank());
                assertNotNull(c.run(), c.title());
                assertTrue(twice.add(c.title() + "|" + c.hint()), "twice in the search: " + c);
                assertTrue(Commands.score(c, c.title()) >= 0, c.title());
            }
            Set<String> titles = new HashSet<>();
            all.forEach(c -> titles.add(Commands.plain(c.title())));
            int lines = 0;
            for (ClusterMenu m : List.of(ui.top.menu(), ui.top.menus.project(), ui.top.menus.destination(), ui.api.menus.detail())) {
                for (Component c : m.menu().getComponents()) {
                    if (c instanceof JMenuItem i && !(c instanceof ClusterMenu.Still) && !(c instanceof javax.swing.JMenu)) {
                        assertTrue(titles.contains(Commands.plain(i.getText())), "not found: " + i.getText());
                        lines++;
                    }
                }
            }
            assertTrue(lines > 25, "lines looked at: " + lines);
            assertTrue(all.size() > 150, "commands: " + all.size());
            for (Inbox.Kind k : ui.inbox.kinds()) {
                assertTrue(search(ui, k.title()).contains(k.title()), k.title());
            }
        });
    }

    /** All of them one after the other, "Xóa nhánh đích...", "Gửi", "Đẩy" and the rest included: nothing at all may happen. */
    @Test
    void choosingALineOrAButtonOnlyShowsIt(@TempDir Path dir) throws Exception {
        V1615MenuTest.withUi(dir, (ui, e) -> {
            List<Commands.Command> found = Reachable.all(ui, new HashSet<>());
            assertTrue(found.stream().anyMatch(c -> c.title().startsWith("Xóa nhánh đích")), "the dangerous ones are among them");
            assertTrue(found.stream().anyMatch(c -> c.title().startsWith("Gửi")), "and the ones that send");
            String before = state(ui, e);
            for (Commands.Command c : found) {
                c.run().run();
                MenuSelectionManager.defaultManager().clearSelectedPath();
                assertEquals(before, state(ui, e), c.title() + ", " + c.hint());
            }
        });
    }

    private static String state(MainPanel ui, Engine e) {
        StringBuilder sb = new StringBuilder();
        for (ApiGroup g : e.groups()) {
            sb.append(g.gid()).append(g.branch()).append(g.pending()).append(g.origStatus()).append(g.results().size()).append(';');
        }
        themythofcrawl.send.SendDispatcher.Snapshot q = e.queue();
        return sb.append(e.branches().size()).append('|').append(e.hiddenGroups().size()).append('|').append(q.queued() + q.inFlight()).append('|').append(e.activeBranch().name())
                .append('|').append(e.proxyQueue().pendingCount()).append('|').append(e.config().captureEnabled).append(e.config().inScopeOnly)
                .append(e.roles().enabledCount()).append('|').append(ui.shell.railCollapsed()).toString();
    }

    @Test
    void branchesRolesAndApisWithoutAccentsAndInAnyOrder(@TempDir Path dir) throws Exception {
        V1615MenuTest.withUi(dir, (ui, e) -> {
            assertTrue(search(ui, "trang chu").contains("Trang chủ"));
            assertTrue(search(ui, "dat hang thanh toan").stream().anyMatch(t -> t.startsWith("Cửa hàng")), "every word somewhere in the path");
            assertTrue(search(ui, "THE QUOC TE").contains(V1615MenuTest.LONG));
            Role r = e.roles().all().get(0);
            assertTrue(search(ui, r.name().toUpperCase(java.util.Locale.ROOT)).contains(r.name()));
            assertTrue(search(ui, "tai khoan crawl").contains("Tài khoản crawl"));
            List<String> two = search(ui, "orders delete");
            assertEquals(1, two.stream().filter(t -> t.contains(" /api/")).count(), "one DELETE under orders: " + two);
            assertTrue(two.get(0).contains("DELETE /api/orders/7"));
            ui.spotlight.refreshResults("trang chu");
            for (int i = 0; i < ui.spotlight.itemCount(); i++) {
                SpotlightDialog.Match m = ui.spotlight.resultList().getModel().getElementAt(i);
                assertFalse(m.subtitle().toLowerCase(java.util.Locale.ROOT).contains("nhánh nhánh"), m.subtitle());
            }
        });
    }

    @Test
    void nothingFoundSaysSoAndKeepsWhatWasTypedHarmless(@TempDir Path dir) throws Exception {
        V1615MenuTest.withUi(dir, (ui, e) -> {
            assertTrue(search(ui, "zzz <b>khong co</b> & gi het").isEmpty());
            assertEquals("Không thấy \"zzz <b>khong co</b> & gi het\"", ui.spotlight.said(), "as typed: no label here reads HTML");
            assertFalse(ui.spotlight.executeSelected());
            assertFalse(search(ui, "xuat").isEmpty());
            assertEquals("", ui.spotlight.said());
        });
    }

    /** The list is read again each time: a role that was added, a rail that was folded, a branch that is the target now. */
    @Test
    void theListIsNewEachTimeTheSearchOpens(@TempDir Path dir) throws Exception {
        V1615MenuTest.withUi(dir, (ui, e) -> {
            ui.spotlight.open();
            List<Commands.Command> first = ui.spotlight.commands();
            assertSame(first, ui.spotlight.commands(), "not at every key");
            ui.spotlight.close();
            e.setDestination("Trang khác hẳn");
            ui.spotlight.open();
            assertFalse(first == ui.spotlight.commands());
            ui.spotlight.close();
        });
    }

    @Test
    void thePathStopsWhereTheListHasChanged() throws Exception {
        SwingUtilities.invokeAndWait(() -> {
            ClusterMenu m = ClusterMenu.popup().head("Thử");
            JMenuItem[] hit = new JMenuItem[2];
            m.cluster(themythofcrawl.ui.theme.Theme.Cluster.VIEW);
            m.item("Một", Icons::plus, () -> { });
            ClusterMenu sub = m.sub("Hai", Icons::gear);
            hit[0] = sub.item("Ba", Icons::plus, () -> { });
            hit[1] = sub.item("Bốn", Icons::plus, null, false, () -> { });
            JPopupMenu p = m.menu();
            MenuElement[] way = Reachable.path(p, List.of("Hai", "Ba"));
            assertEquals(4, way.length);
            assertSame(p, way[0]);
            assertSame(hit[0], way[3]);
            assertEquals(3, Reachable.path(p, List.of("Hai", "Bốn")).length, "a line that can not be used now is not picked");
            assertEquals(1, Reachable.path(p, List.of("Không còn", "Ba")).length);
        });
    }

    @Test
    void oneEnterDoesOneThing() throws Exception {
        JLabel at = new JLabel();
        KeyboardFocusManager k = KeyboardFocusManager.getCurrentKeyboardFocusManager();
        List<Integer> passed = new ArrayList<>();
        KeyEventDispatcher after = ev -> passed.add(ev.getKeyCode());
        try {
            SwingUtilities.invokeAndWait(() -> {
                OneEnter.stop();
                press(k, at, KeyEvent.VK_ENTER);        // nothing was opened by an Enter: every key goes its way
                OneEnter.taken();
                OneEnter.taken();
                k.addKeyEventDispatcher(after);
            });
            // the key held down: a press every 30 ms for longer than the quiet time
            for (int i = 0; i < 20; i++) {
                Thread.sleep(30);
                SwingUtilities.invokeAndWait(() -> press(k, at, KeyEvent.VK_ENTER));
            }
            SwingUtilities.invokeAndWait(() -> {
                assertTrue(passed.isEmpty(), "600 ms of a held key: " + passed);
                press(k, at, KeyEvent.VK_DOWN);
                assertEquals(List.of(KeyEvent.VK_DOWN), passed, "other keys are not held back");
            });
            for (int i = 0; i < 60 && OneEnter.waiting(); i++) {
                Thread.sleep(50);
            }
            SwingUtilities.invokeAndWait(() -> {
                press(k, at, KeyEvent.VK_ENTER);
                assertEquals(List.of(KeyEvent.VK_DOWN, KeyEvent.VK_ENTER), passed, "free again once the key was quiet");
            });
        } finally {
            k.removeKeyEventDispatcher(after);
        }
    }

    private static void press(KeyboardFocusManager k, Component at, int key) {
        k.dispatchEvent(new KeyEvent(at, KeyEvent.KEY_PRESSED, System.currentTimeMillis(), 0, key, KeyEvent.CHAR_UNDEFINED));
    }

    @Test
    @Speed
    void fastWithManyApis(@TempDir Path dir) throws Exception {
        V1615MenuTest.withUi(dir, (ui, e) -> {
            for (int i = 0; i < 3000; i++) {
                e.process(V70MultiRoleTeamTest.msg("GET", "/api/kho" + i / 40 + "/muc" + i % 40 + "/chi-tiet", "ADMIN_TOKEN"), "Proxy", true, e.activeBranch().id());
            }
            for (int i = 0; i < 600; i++) {
                e.setDestination("Kho hàng " + i / 20 + " > Mục \"Đơn số " + i + "\"");
            }
            assertTrue(e.groups().size() > 2500, "" + e.groups().size());
            ui.spotlight.commands();
            long[] took = new long[24];
            String[] words = {"d", "do", "don", "don h", "kho", "kho12", "chi tiet", "xuat", "get muc3", "zzzz", "#12", "đơn số 5"};
            for (int i = 0; i < took.length; i++) {
                long t0 = System.nanoTime();
                ui.spotlight.refreshResults(words[i % words.length]);
                took[i] = System.nanoTime() - t0;
            }
            java.util.Arrays.sort(took);
            long middle = took[took.length / 2] / 1_000_000;
            assertTrue(middle < 60, "one key: " + middle + " ms");
        });
    }

    @Test
    void onAScreenTheListOpensOnTheLineThatWasFound(@TempDir Path dir) throws Exception {
        Assumptions.assumeFalse(GraphicsEnvironment.isHeadless());
        V1615MenuTest.withUi(dir, (ui, e) -> {
            JFrame f = new JFrame();
            f.setContentPane((java.awt.Container) ui.root());
            f.setSize(1400, 860);
            f.setVisible(true);
            try {
                int shown = 0;
                for (Commands.Command c : Reachable.all(ui, new HashSet<>())) {
                    if (c.hint().startsWith("Nút ở trang")) {
                        continue;
                    }
                    c.run().run();
                    MenuElement[] way = MenuSelectionManager.defaultManager().getSelectedPath();
                    assertTrue(way.length > 0, c.title() + ", " + c.hint());
                    if (way[way.length - 1] instanceof JMenuItem i) {
                        assertEquals(c.title(), i.getText(), c.hint());
                        shown++;
                    }
                    MenuSelectionManager.defaultManager().clearSelectedPath();
                }
                assertTrue(shown > 60, "" + shown);
            } finally {
                f.dispose();
            }
        });
    }
}
