package themythofcrawl.ui;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.awt.Component;
import java.awt.Container;
import java.awt.Point;
import java.awt.Rectangle;
import java.awt.datatransfer.Transferable;
import java.awt.event.ActionEvent;
import java.awt.event.MouseEvent;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Random;

import javax.swing.JMenuItem;
import javax.swing.KeyStroke;
import javax.swing.TransferHandler;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.api.io.TempDir;

import themythofcrawl.NoHiddenErrors;
import themythofcrawl.app.Engine;
import themythofcrawl.core.Hierarchy;
import themythofcrawl.model.ApiGroup;
import themythofcrawl.ui.theme.Theme;

/** V_16.24: the pinned branches above the list, and the list as a strip of pictures: always the same branches, numbers and actions as in the list itself. */
@ExtendWith(NoHiddenErrors.class)
class V1624StripTest {
    private static final String SHOP = "Cửa hàng", CART = "Cửa hàng > Giỏ hàng", PAY = "Cửa hàng > Giỏ hàng > Thanh toán", ORDER = "Cửa hàng > Đơn hàng",
            USER = "Quản trị > Người dùng";

    private static void fill(MainPanel ui, Engine e) {
        int i = 0;
        for (String b : List.of(CART, CART, PAY, ORDER, ORDER, USER, "Quản trị")) {
            ListWorld.cap(e, b, "GET", "/api/n" + i++, 200);
        }
        e.setDestination(PAY);
        fresh(ui);
    }

    /** What a page does when it is on the screen; here none is. */
    private static void fresh(MainPanel ui) {
        ui.tick(true);
        ui.treeTab.side.rebuild();
        ui.api.side.rebuild();
    }

    private static List<String> names(BranchShort s) {
        List<String> l = new ArrayList<>();
        for (int i = 0; i < s.getModel().getSize(); i++) {
            BranchShort.Row r = s.getModel().getElementAt(i);
            l.add(r.kind() == BranchShort.Kind.LINE ? "-" : r.kind() == BranchShort.Kind.ALL ? "*" : r.path());
        }
        return l;
    }

    private static void sized(BranchShort s, int w) {
        s.setSize(w, Math.max(1, s.getPreferredSize().height));
        s.doLayout();
    }

    private static Point middle(BranchShort s, String path) {
        int i = names(s).indexOf(path);
        assertTrue(i >= 0, path + " is not in " + names(s));
        Rectangle b = s.getCellBounds(i, i);
        return new Point(b.x + b.width / 2, b.y + b.height / 2);
    }

    private static void click(BranchShort s, String path) {
        sized(s, 260);
        Point p = middle(s, path);
        java.awt.event.MouseListener swing = null;
        if (java.awt.GraphicsEnvironment.isHeadless()) {                    // without a screen Swing cannot say which key goes with a click, and gives up: here it is done for it
            for (java.awt.event.MouseListener l : s.getMouseListeners()) {
                swing = l.getClass().getName().contains("BasicListUI") ? l : swing;
            }
            s.removeMouseListener(swing);
            s.setSelectedIndex(names(s).indexOf(path));
        }
        for (int id : new int[] {MouseEvent.MOUSE_PRESSED, MouseEvent.MOUSE_RELEASED}) {
            s.dispatchEvent(new MouseEvent(s, id, 1, MouseEvent.BUTTON1_DOWN_MASK, p.x, p.y, 1, false, MouseEvent.BUTTON1));
        }
        if (swing != null) {
            s.addMouseListener(swing);
        }
    }

    private static void key(BranchShort s, String stroke) {
        Object k = s.getInputMap().get(KeyStroke.getKeyStroke(stroke));
        assertNotNull(k, stroke);
        s.getActionMap().get(k).actionPerformed(new ActionEvent(s, ActionEvent.ACTION_PERFORMED, stroke));
    }

    private static List<String> lines(Container m) {
        List<String> l = new ArrayList<>();
        for (Component c : m.getComponents()) {
            if (c instanceof JMenuItem i) {
                l.add(i.getText());
            }
        }
        return l;
    }

    private static JMenuItem line(Container m, String text) {
        for (Component c : m.getComponents()) {
            if (c instanceof JMenuItem i && text.equals(i.getText())) {
                return i;
            }
        }
        throw new AssertionError(text + " is not in " + lines(m));
    }

    @Test
    void aPinIsAnotherWayToTheBranchOnBothPages(@TempDir Path dir) throws Exception {
        V1615MenuTest.withUi(dir, (ui, e) -> {
            fill(ui, e);
            BranchSide a = ui.treeTab.side, b = ui.api.side;
            assertFalse(a.pins.getParent().getParent().getParent().isVisible(), "no heading over nothing");
            ui.pin(CART, true);
            fresh(ui);
            ui.pin(USER, true);
            fresh(ui);
            for (BranchSide s : List.of(a, b)) {
                assertEquals(List.of(CART, USER), names(s.pins));
                assertTrue(s.pins.getParent().getParent().getParent().isVisible());
                assertNull(s.pins.getSelectedValue(), "neither is what the page shows");
            }
            click(a.pins, USER);
            assertEquals(List.of(USER), ui.treeTab.side.chosen());
            assertEquals(USER, a.tree.selectedNode().branch(), "the row in the list as well");
            assertEquals(USER, a.pins.getSelectedValue().path());
            click(a.pins, CART);
            assertEquals(List.of(CART), a.chosen());
            a.tree.selectBranchPath(ORDER);
            assertNull(a.pins.getSelectedValue(), "another branch was picked in the list");
            ui.showView(MainPanel.VIEW_API);
            click(b.pins, CART);
            assertEquals(List.of(CART), b.chosen());
            key(b.pins, "ESCAPE");
            assertEquals(List.of(), b.chosen());
            // while a branch is looked for, only what was found is there
            a.find("don hang");
            assertFalse(a.pins.getParent().getParent().getParent().isVisible());
            a.find("");
            assertTrue(a.pins.getParent().getParent().getParent().isVisible());
        });
    }

    @Test
    void pinnedInTheMenuPutInOrderAndTakenBack(@TempDir Path dir) throws Exception {
        V1615MenuTest.withUi(dir, (ui, e) -> {
            fill(ui, e);
            BranchSide s = ui.treeTab.side;
            s.tree.selectBranchPath(CART);
            line(TreeMenus.menu(ui, s.tree, s.tree.tree, 1, 1).menu(), "Ghim lên đầu").doClick();
            fresh(ui);
            assertEquals(List.of(CART), names(s.pins));
            assertFalse(lines(TreeMenus.menu(ui, s.tree, s.tree.tree, 1, 1).menu()).contains("Đưa lên trên"), "that is about the pins");
            ui.pin(ORDER, true);
            fresh(ui);
            ui.pin(USER, true);
            fresh(ui);
            click(s.pins, USER);
            Container m = TreeMenus.menu(ui, s.tree, s.pins, 1, 1, s.pins).menu();
            assertTrue(line(m, "Đưa lên trên").isEnabled() && line(m, "Bỏ ghim").isEnabled());
            assertFalse(line(m, "Đưa xuống dưới").isEnabled(), "it is the last one");
            line(m, "Đưa lên trên").doClick();
            fresh(ui);
            assertEquals(List.of(CART, USER, ORDER), names(s.pins));
            assertEquals(List.of(CART, USER, ORDER), names(ui.api.side.pins), "the same on the other page");
            key(s.pins, "alt UP");
            fresh(ui);
            assertEquals(List.of(USER, CART, ORDER), names(s.pins));
            key(s.pins, "alt UP");
            fresh(ui);
            assertEquals(List.of(USER, CART, ORDER), names(s.pins), "there is nothing above it");
            key(s.pins, "alt DOWN");
            fresh(ui);
            key(s.pins, "alt DOWN");
            fresh(ui);
            assertEquals(List.of(CART, ORDER, USER), names(s.pins));
            assertEquals(USER, s.pins.getSelectedValue().path(), "still the one that is moved");
            ui.pin(ORDER, false);
            fresh(ui);
            assertEquals(List.of(CART, USER), names(s.pins));
            ui.undoLast();
            fresh(ui);
            assertEquals(List.of(CART, ORDER, USER), names(s.pins));
            // the branch gets another name, and goes: the pin with it
            e.edits().rename(CART, SHOP + " > Giỏ");
            fresh(ui);
            assertEquals(List.of(SHOP + " > Giỏ", ORDER, USER), names(s.pins));
            e.edits().delete(ORDER, true);
            fresh(ui);
            assertEquals(List.of(SHOP + " > Giỏ", USER), names(s.pins));
        });
    }

    private static Transferable dragged(List<ApiGroup> apis) {
        return new Transferable() {
            @Override
            public java.awt.datatransfer.DataFlavor[] getTransferDataFlavors() {
                return new java.awt.datatransfer.DataFlavor[] {BranchTree.DragPayload.FLAVOR};
            }

            @Override
            public boolean isDataFlavorSupported(java.awt.datatransfer.DataFlavor f) {
                return BranchTree.DragPayload.FLAVOR.equals(f);
            }

            @Override
            public Object getTransferData(java.awt.datatransfer.DataFlavor f) {
                return new BranchTree.DragPayload(apis);
            }
        };
    }

    /** Dropped on the branch that is picked. */
    private static boolean drop(BranchShort s, Transferable t) {
        return s.getTransferHandler().importData(new TransferHandler.TransferSupport(s, t));
    }

    @Test
    void apisAreDroppedOnAPinLikeOnTheBranch(@TempDir Path dir) throws Exception {
        V1615MenuTest.withUi(dir, (ui, e) -> {
            fill(ui, e);
            ui.pin(CART, true);
            fresh(ui);
            ui.pin(USER, true);
            fresh(ui);
            BranchShort s = ui.treeTab.side.pins;
            click(s, USER);
            List<ApiGroup> two = e.groupsUnder(ORDER);
            assertEquals(2, two.size());
            assertTrue(drop(s, dragged(two)));
            assertEquals(0, e.groupsUnder(ORDER).size());
            assertTrue(two.stream().allMatch(g -> g.branch().equals(USER)));
            fresh(ui);
            assertFalse(drop(s, dragged(two)), "they are there already");
            assertFalse(drop(s, new java.awt.datatransfer.StringSelection("x")), "words are no APIs");
        });
    }

    /** One of 1, 0 or 40 pins: the strip has "Tất cả nhánh", the pins, where new requests go, and the branches beside the one that is shown. */
    @Test
    void theStripHasTheBranchesAtHand(@TempDir Path dir) throws Exception {
        V1615MenuTest.withUi(dir, (ui, e) -> {
            fill(ui, e);
            BranchSide a = ui.treeTab.side, b = ui.api.side;
            ui.branchLook(BranchSide.Look.STRIP);
            assertTrue(a.narrow() && b.narrow() && a.shown() && b.shown(), "both pages at once");
            List<String> top = a.tree.beside("");
            List<String> want = new ArrayList<>(List.of("*", "-", PAY, "-"));
            want.addAll(top);
            assertEquals(want, names(a.strip));
            assertEquals("*", names(a.strip).get(a.strip.getSelectedIndex()));
            ui.pin(USER, true);
            fresh(ui);
            click(a.strip, SHOP);
            assertEquals(List.of(SHOP), a.chosen());
            a.tree.selectBranchPath(CART);
            want = new ArrayList<>(List.of("*", "-", USER, "-", PAY, "-"));
            want.addAll(a.tree.beside(CART));
            assertTrue(want.containsAll(List.of(CART, ORDER)));
            assertEquals(want, names(a.strip));
            assertEquals(CART, a.strip.getSelectedValue().path());
            e.setDestination(ORDER);
            ui.syncHeader();
            assertFalse(names(a.strip).contains(PAY), "the one with the red dot is among the others now: " + names(a.strip));
            assertEquals(1, names(a.strip).stream().filter(ORDER::equals).count());
            click(a.strip, USER);
            assertEquals(List.of(USER), a.chosen());
            assertEquals(1, names(a.strip).stream().filter(USER::equals).count(), "pinned and beside itself: once");
            click(a.strip, "*");
            assertEquals(List.of(), a.chosen());
            for (int i = 0; i < 40; i++) {
                ListWorld.cap(e, "Dài > N" + i, "GET", "/api/dai/" + i, 200);
                e.pins().pin("Dài > N" + i);
            }
            fresh(ui);
            assertEquals(41, names(a.strip).stream().filter(e.pins()::has).count());
            // the arrows tell that there are more than fit
            a.stripBox.setSize(48, 300);
            lay(a.stripBox);
            assertTrue(a.strip.getHeight() > 1200, "every row has its height: " + a.strip.getHeight());
        });
    }

    private static void lay(Container c) {
        c.doLayout();
        for (Component x : c.getComponents()) {
            if (x instanceof Container k) {
                lay(k);
            }
        }
    }

    @Test
    void ctrlAlt1GoesBetweenTheListAndTheStrip(@TempDir Path dir) throws Exception {
        V1615MenuTest.withUi(dir, (ui, e) -> {
            fill(ui, e);
            BranchSide a = ui.treeTab.side, b = ui.api.side;
            String wide = ui.uiPrefs.get(BranchSide.KEY_WIDTH);
            a.split.setSize(1200, 700);
            a.find("don");
            ui.nextBranchLook();
            assertEquals(BranchSide.Look.STRIP, ui.branchLook());
            assertEquals(Theme.current().scaled(BranchShort.STRIP), a.split.getDividerLocation());
            assertEquals(0, a.split.getDividerSize(), "a strip is not made wider");
            assertFalse(a.tree.wants(), "nothing says any more why branches are missing");
            assertEquals(wide, ui.uiPrefs.get(BranchSide.KEY_WIDTH), "the width of the list is kept for the list");
            ui.nextBranchLook();
            assertEquals(BranchSide.Look.FULL, ui.branchLook());
            assertTrue(a.split.getDividerLocation() > 200 && a.split.getDividerSize() > 0);
            ui.nextBranchLook();
            ui.branchLook(BranchSide.Look.HIDDEN);
            assertFalse(a.shown() || b.shown());
            assertEquals(BranchSide.Look.HIDDEN, ui.branchLook());
            ui.nextBranchLook();
            assertEquals(BranchSide.Look.STRIP, ui.branchLook(), "hidden it comes back as it was");
            assertEquals("1", ui.uiPrefs.get(BranchSide.KEY_NARROW));
            // "Hiển thị" says the same
            LookPanel l = new LookPanel(ui);
            assertEquals(BranchSide.Look.STRIP.ordinal(), l.branches.selectedIndex());
            l.branches.setSelectedIndex(BranchSide.Look.FULL.ordinal(), true);
            assertEquals(BranchSide.Look.FULL, ui.branchLook());
            assertEquals(BranchSide.Look.FULL.ordinal(), new LookPanel(ui).branches.selectedIndex());
            assertEquals("0", ui.uiPrefs.get(BranchSide.KEY_NARROW));
        });
    }

    /** Whatever happened before: the numbers beside a pin are those of the row in the list, and both have the red dot. */
    @Test
    void theNumbersAreThoseOfTheList(@TempDir Path dir) throws Exception {
        V1615MenuTest.withUi(dir, (ui, e) -> {
            fill(ui, e);
            BranchSide s = ui.treeTab.side;
            Random r = new Random(24);
            List<String> every = new ArrayList<>(BranchTree.allBranches(e, e.groups()));
            every.forEach(b -> e.pins().pin(b));
            for (int i = 0; i < 40; i++) {
                ListWorld.cap(e, every.get(r.nextInt(every.size())), "GET", "/api/them/" + i, r.nextBoolean() ? 200 : 403);
                e.setDestination(every.get(r.nextInt(every.size())));
                fresh(ui);
                ui.syncHeader();
                assertEquals(every.size(), names(s.pins).size());
                sized(s.pins, 300);
                for (String b : every) {
                    Node n = s.tree.rowOfBranch(Hierarchy.key(b));
                    BranchColorPainter.End end = s.tree.look().endOf(n, false);
                    Point p = middle(s.pins, b);
                    String left = s.pins.getToolTipText(new MouseEvent(s.pins, MouseEvent.MOUSE_MOVED, 1, 0, 20, p.y, 0, false));
                    assertEquals(b, left);
                    String right = s.pins.getToolTipText(new MouseEvent(s.pins, MouseEvent.MOUSE_MOVED, 1, 0, 285, p.y, 0, false));
                    assertEquals(end.far().total() > 0 ? end.far().says() : b, right);
                }
            }
        });
    }

    /** Small and large letters: every row has room for its words, and every branch leaves something to see. */
    @Test
    void everyRowIsDrawnInEverySize(@TempDir Path dir) throws Exception {
        V1615MenuTest.withUi(dir, (ui, e) -> {
            fill(ui, e);
            List.of(CART, PAY, ORDER, USER).forEach(e.pins()::pin);
            e.setPathNodeType(USER, "icon");
            ui.branchLook(BranchSide.Look.STRIP);
            fresh(ui);
            java.awt.Font was = javax.swing.UIManager.getFont("Label.font");
            try {
                for (float size : new float[] {10, 13, 16, 20, 24}) {
                    javax.swing.UIManager.put("Label.font", was.deriveFont(size));
                    for (BranchShort s : List.of(ui.treeTab.side.pins, ui.treeTab.side.strip)) {
                        javax.swing.SwingUtilities.updateComponentTreeUI(s);
                        sized(s, s == ui.treeTab.side.strip ? 48 : 260);
                        java.awt.image.BufferedImage img = new java.awt.image.BufferedImage(s.getWidth(), s.getHeight(), java.awt.image.BufferedImage.TYPE_INT_RGB);
                        java.awt.Graphics2D g = img.createGraphics();
                        s.paint(g);
                        g.dispose();
                        List<String> names = names(s);
                        for (int i = 0; i < names.size(); i++) {
                            Rectangle b = s.getCellBounds(i, i);
                            java.util.Set<Integer> colours = new java.util.HashSet<>();
                            for (int y = b.y; y < b.y + b.height; y++) {
                                for (int x = 0; x < s.getWidth(); x++) {
                                    colours.add(img.getRGB(x, y));
                                }
                            }
                            assertTrue(colours.size() > 1, size + " " + names.get(i));
                            assertTrue(names.get(i).equals("-") || b.height >= s.getFontMetrics(Theme.current().baseFont).getHeight(), size + " " + names.get(i));
                        }
                    }
                }
            } finally {
                javax.swing.UIManager.put("Label.font", was);
            }
        });
    }

    @Test
    void lettersOfAName() {
        assertEquals("GH", BranchShort.letters("Giỏ hàng"));
        assertEquals("To", BranchShort.letters("Toppage"));
        assertEquals("TK", BranchShort.letters("button \"Tìm kiếm\""));
        assertEquals("ĐN", BranchShort.letters("  (đăng) nhập > x"));
        assertEquals("A", BranchShort.letters("a"));
        assertEquals("", BranchShort.letters("..."));
        assertEquals("12", BranchShort.letters("123"));
        assertNotEquals("", BranchShort.letters("\"\" x"));
    }
}
