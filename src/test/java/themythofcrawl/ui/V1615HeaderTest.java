package themythofcrawl.ui;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.awt.Component;
import java.awt.Container;
import java.awt.Font;
import java.awt.Rectangle;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

import javax.swing.AbstractButton;
import javax.swing.JComponent;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import themythofcrawl.core.Hierarchy;
import themythofcrawl.ui.kit.BarAccess;
import themythofcrawl.ui.kit.OneRow;
import themythofcrawl.ui.theme.Theme;

/** V_16.15 (I): two bars, one height; a narrow window hides whole things, never wraps, never cuts one in half. */
class V1615HeaderTest {
    private static final String[] TARGETS = {
        "Trang chủ",
        "Cửa hàng > Đơn hàng > Chi tiết",
        "Cửa hàng > icon \"Giỏ hàng\" > button \"Thanh toán\" > switch \"Giao hàng nhanh trong ngày\" > button \"Đặt hàng\"",
        V1615MenuTest.LONG,
        "Trang chủ > Tên nhánh rất dài mà không ai viết ra trong thực tế nhưng vẫn có thể có, dài hơn cả thanh trên của cửa sổ rộng nhất đang có hiện nay, "
                + "nên phải rút gọn và cho xem đầy đủ khi trỏ chuột vào, chứ không được đẩy mọi thứ khác ra khỏi thanh"};

    private static void lay(Component c) {
        if (c instanceof Container k) {
            k.doLayout();
            for (Component x : k.getComponents()) {
                lay(x);
            }
        }
    }

    private static List<Component> shown(OneRow row) {
        List<Component> out = new ArrayList<>();
        for (Component c : row.getComponents()) {
            if (c.isVisible()) {
                out.add(c);
            }
        }
        return out;
    }

    /** Laid out at this width: inside, side by side, one height, in the middle of the bar. */
    private static void oneRow(OneRow row, int width, int bar, String about) {
        Theme t = Theme.current();
        row.setSize(width, t.scaled(bar));
        lay(row);
        assertEquals(t.scaled(bar), row.getPreferredSize().height, about);
        List<Component> cs = shown(row);
        assertTrue(cs.size() >= 3, about + ": " + cs.size() + " things on the bar");
        for (Component c : cs) {
            assertTrue(c.getX() >= 0 && c.getX() + c.getWidth() <= width, about + ": out of the bar, " + who(c) + " " + c.getBounds());
            if (!(c instanceof javax.swing.JLabel)) {
                assertEquals(t.scaled(Theme.CONTROL), c.getHeight(), about + ": " + who(c));
            }
            assertEquals((t.scaled(bar) - c.getHeight()) / 2.0, c.getY(), 1, about + ": " + who(c));
            if (!(c instanceof OneRow.Elastic)) {
                assertTrue(c.getWidth() >= c.getPreferredSize().width, about + ": cut in half, " + who(c));
            }
            for (Component d : cs) {
                assertTrue(c == d || !new Rectangle(c.getBounds()).intersects(d.getBounds()), about + ": " + who(c) + " over " + who(d));
            }
        }
    }

    private static String who(Component c) {
        String n = c instanceof AbstractButton b ? b.getText() : "";
        return n.isEmpty() ? c.getAccessibleContext() != null ? c.getAccessibleContext().getAccessibleName() + " " + c.getClass().getSimpleName() : c.toString() : n;
    }

    /** Everything on at once: capture, sending, the gate with requests that wait, a queue, a round, a child copy, Gửi riêng. */
    private static void crowded(MainPanel ui, boolean on) {
        TopBar b = ui.top;
        for (Component c : new Component[] {b.queue, b.carry, b.round, b.quiet}) {
            b.row.want(c, on);
        }
        b.queue.setText(on ? "Chờ gửi 1234 (12 giây)" : "");
        b.round.setText(on ? "Round 4903: 1280/1300 API" : "");
        b.apis.setText(on ? "12345 API" : "3 API");
        b.todo.setText(on ? "1234 cần xử lý" : "0 cần xử lý");
        b.todoShort.setText(on ? "1234" : "0");
    }

    @Test
    void theTopBarIsOneRowAtEveryWidthAndTheTargetIsReadable(@TempDir Path dir) throws Exception {
        V1615MenuTest.withUi(dir, (ui, e) -> {
            TopBar b = ui.top;
            for (boolean busy : new boolean[] {false, true}) {
                crowded(ui, busy);
                for (String branch : TARGETS) {
                    b.target.path(branch);
                    String leaf = Hierarchy.leaf(Hierarchy.normalize(branch));
                    for (int w = 620; w <= 2600; w += 20) {
                        String about = (busy ? "busy, " : "") + w + " px, " + branch;
                        oneRow(b.row, w, Theme.BAR_TOP, about);
                        for (Component always : new Component[] {b.capture, b.sendMode, b.gateSwitch, b.menu}) {
                            assertTrue(always.isVisible() && always.getWidth() > 0, about + ": " + who(always));
                        }
                        if (w >= 1000 && (!busy || w >= 1280)) {
                            assertTrue(b.row.has(b.targetGroup), about + ": the target branch is on the bar");
                        }
                        if (!b.row.has(b.targetGroup)) {
                            continue;
                        }
                        List<String> words = BarAccess.words(b.target);
                        String last = words.get(words.size() - 1);
                        assertTrue(BarAccess.inside(b.target), about + ": " + words);
                        if (b.target.getFontMetrics(Theme.current().boldFont).stringWidth(leaf) <= Theme.current().scaled(240)) {
                            assertEquals(leaf, last, about + ": the name in full");
                        } else {
                            String head = last.replace("...", "");
                            assertTrue(last.equals(leaf) || last.contains("...") && leaf.startsWith(head.substring(0, Math.min(6, head.length()))), about + ": " + last);
                            assertTrue(head.length() >= 8, about + ": something of the name is left, " + last);
                        }
                    }
                }
            }
        });
    }

    @Test
    void whatIsNotOnTheBarIsInTheMenu(@TempDir Path dir) throws Exception {
        V1615MenuTest.withUi(dir, (ui, e) -> {
            TopBar b = ui.top;
            crowded(ui, true);
            for (int w : new int[] {620, 700, 860, 1000, 1200, 1400, 1700, 2200}) {
                oneRow(b.row, w, Theme.BAR_TOP, w + " px");
                List<String> lines = new ArrayList<>();
                for (Component c : b.menu().menu().getComponents()) {
                    if (c instanceof javax.swing.JMenuItem i) {
                        lines.add(i.getText());
                    }
                }
                assertEquals(!b.row.has(b.targetGroup), lines.stream().anyMatch(s -> s.startsWith("Nhánh đích: ")), w + " px: " + lines);
                assertEquals(!b.row.has(b.apis), lines.contains(b.apis.getText()), w + " px: " + lines);
                assertEquals(!b.row.has(b.todo) && !b.row.has(b.todoShort), lines.contains(b.todo.getText()), w + " px: " + lines);
                assertEquals(!b.row.has(b.find), lines.contains("Tìm nhanh"), w + " px: " + lines);
                assertTrue(lines.contains("Dự án và workspace..."));
                assertFalse(b.row.has(b.todo) && b.row.has(b.todoShort), "the same number twice");
                assertEquals(b.row.folded("names"), b.capture.getParent().getComponent(0).getPreferredSize().width < 40, w + " px: the names of the switches");
            }
        });
    }

    @Test
    void theFullPathIsInTheTooltip(@TempDir Path dir) throws Exception {
        V1615MenuTest.withUi(dir, (ui, e) -> {
            for (String branch : TARGETS) {
                e.setDestination(branch);
                ui.syncHeader();
                assertTrue(ui.top.target.getToolTipText().contains(Hierarchy.normalize(branch)), branch);
                assertEquals(Hierarchy.normalize(branch), ui.top.target.getAccessibleContext().getAccessibleName());
            }
        });
    }

    /** The bars of the three pages with a tree: the same height, whatever is on them, down to a small window. */
    @Test
    void everyPageHasTheSameBar(@TempDir Path dir) throws Exception {
        V1615MenuTest.withUi(dir, (ui, e) -> {
            for (PageRow bar : List.of(ui.treeTab.bar, ui.history.bar, ui.api.barRow)) {
                for (int n : new int[] {0, 7, 1234}) {
                    bar.count(n);
                    for (int w = 760; w <= 2000; w += 40) {
                        oneRow(bar.row, w, Theme.BAR_PAGE, bar.send.getText() + " at " + w + " px");
                        assertTrue(bar.send.isVisible(), "Gửi stays at " + w + " px");
                        assertEquals(bar != ui.api.barRow || bar.row.folded("tools"), bar.more.isVisible(), "Thao tác, or on the wide API page its lists one by one, at " + w + " px");
                    }
                }
            }
        });
    }

    /** Big letters in Burp make everything bigger in the same way, and the bar still is one row. */
    @Test
    void biggerLettersKeepTheBarsWhole(@TempDir Path dir) throws Exception {
        Font before = javax.swing.UIManager.getFont("Label.font");
        try {
            for (float size : new float[] {10f, 16f, 22f}) {
                javax.swing.SwingUtilities.invokeAndWait(() -> {
                    javax.swing.UIManager.put("Label.font", before.deriveFont(size));
                    Theme.onThemeChanged();
                });
                V1615MenuTest.withUi(dir.resolve("co" + (int) size), (ui, e) -> {
                    crowded(ui, true);
                    ui.top.target.path(TARGETS[2]);
                    for (int w = Theme.current().scaled(620); w <= 3000; w += 60) {
                        oneRow(ui.top.row, w, Theme.BAR_TOP, size + " pt, " + w + " px");
                        oneRow(ui.treeTab.bar.row, Math.max(w, Theme.current().scaled(700)), Theme.BAR_PAGE, size + " pt, " + w + " px");
                    }
                });
            }
        } finally {
            javax.swing.SwingUtilities.invokeAndWait(() -> {
                javax.swing.UIManager.put("Label.font", null);
                Theme.onThemeChanged();
            });
        }
    }

    @Test
    void everyButtonSaysWhatItDoes(@TempDir Path dir) throws Exception {
        V1615MenuTest.withUi(dir, (ui, e) -> {
            crowded(ui, true);
            for (OneRow row : List.of(ui.top.row, ui.treeTab.bar.row, ui.history.bar.row, ui.api.barRow.row)) {
                for (Component c : row.getComponents()) {
                    if (c instanceof AbstractButton b) {
                        String name = b.getAccessibleContext().getAccessibleName();
                        assertTrue(name != null && !name.isBlank(), "a button without a name: " + b);
                        assertTrue(((JComponent) c).getToolTipText() != null || !b.getText().isBlank(), name);
                    }
                }
            }
        });
    }
}
