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
import java.awt.Point;
import java.awt.Rectangle;
import java.awt.event.MouseEvent;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.List;
import java.util.Random;

import javax.swing.JFrame;
import javax.swing.JLabel;
import javax.swing.JScrollPane;
import javax.swing.JSplitPane;
import javax.swing.JTextArea;
import javax.swing.SwingUtilities;
import javax.swing.plaf.basic.BasicSplitPaneUI;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import themythofcrawl.app.Prefs;
import themythofcrawl.core.ProxyInterceptQueue.PendingRequest;
import themythofcrawl.model.ApiGroup;
import themythofcrawl.model.BugMark;
import themythofcrawl.ui.PairLook.Show;
import themythofcrawl.ui.kit.OneRow;
import themythofcrawl.ui.theme.Theme;

/**
 * V_16.24: a request and its response can be pulled as narrow as one wants, one of them can be put away, and nothing that is typed or scrolled
 * in them is lost by it. Before that Burp's own editor asked for 500 pixels on "Đẩy lên server", and the line went back to the middle each time.
 */
class V1624PairTest {
    private static final int WIDE = 1113, HIGH = 460;

    /** Asks for as much room as Burp's editor does. */
    private static JScrollPane greedy(JTextArea t) {
        t.setLineWrap(false);
        JScrollPane s = new JScrollPane(t);
        s.setMinimumSize(new Dimension(500, 300));
        s.setPreferredSize(new Dimension(900, 700));
        return s;
    }

    private static final class Site {
        final Prefs prefs;
        final JTextArea req = new JTextArea(), resp = new JTextArea();
        final OneRow ask = new OneRow(TwoSides.ROW), answer = new OneRow(TwoSides.ROW);
        final PairLook look;
        final TwoSides two;
        boolean large;

        Site(Prefs p) {
            this(p, new PairLook(p, PairLook.CALLS));
        }

        Site(Prefs p, PairLook look) {
            prefs = p;
            this.look = look;
            ask.left(new JLabel("Request"));
            answer.left(new JLabel("Response 200"));
            two = new TwoSides(look, ask, greedy(req), answer, greedy(resp)).grows(() -> large, on -> large = on);
            ask.squeeze("tools", two.which);
            answer.squeeze("tools", two.which);
        }

        Site size(int w, int h) {
            two.setSize(w, h);
            lay(two);
            two.follow();                      // what the event about the new size does
            lay(two);
            return this;
        }

        int first() {
            Component c = two.split.getLeftComponent();
            return !c.isVisible() ? 0 : two.below() ? c.getHeight() : c.getWidth();
        }

        int second() {
            Component c = two.split.getRightComponent();
            return !c.isVisible() ? 0 : two.below() ? c.getHeight() : c.getWidth();
        }
    }

    private static void lay(Component c) {
        if (c instanceof Container k) {
            k.doLayout();
            for (Component x : k.getComponents()) {
                lay(x);
            }
        }
    }

    // ------------------------------------------------------------------ how narrow
    @Test
    void eachSideGetsAsNarrowAsOneWantsWhateverTheEditorAsksFor() throws Exception {
        TreeSite.onEdt(() -> {
            int least = Theme.current().scaled(TwoSides.LEAST), low = Theme.current().scaled(TwoSides.LOW);
            for (int w : new int[] {WIDE, 700, 1900}) {
                Site s = new Site(Prefs.memory()).size(w, HIGH);
                assertEquals(Show.BOTH, s.two.shown(), "at first");
                assertFalse(s.two.below(), "at first beside each other");
                assertEquals(s.first(), s.second(), 2, "at first each has a half");
                s.look.part(0.001);
                s.size(w, HIGH);
                assertEquals(least, s.first(), "the request");
                s.look.part(0.999);
                s.size(w, HIGH);
                assertEquals(least, s.second(), "the response");
                s.look.below(true);
                s.look.part(0.001);
                s.size(w, HIGH);
                assertEquals(low, s.first(), "the request above");
                s.look.part(0.999);
                s.size(w, HIGH);
                assertEquals(low, s.second(), "the response below");
            }
        });
    }

    @Test
    void theLineIsKeptAsAPartOfTheWhole() throws Exception {
        TreeSite.onEdt(() -> {
            Prefs p = Prefs.memory();
            Site s = new Site(p).size(1000, HIGH);
            s.look.part(0.3);
            for (int w : new int[] {600, 1600, 1000, 2400}) {
                s.size(w, HIGH);
                assertEquals(0.3, s.first() / (double) (s.first() + s.second()), 0.004, "at " + w);
            }
            s.look.below(true);
            s.look.part(0.7);
            Site again = new Site(p).size(1000, 800);
            assertTrue(again.two.below(), "after a restart");
            assertEquals(0.7, again.first() / (double) (again.first() + again.second()), 0.004, "above and below have their own");
            again.look.below(false);
            again.size(1000, 800);
            assertEquals(0.3, again.first() / (double) (again.first() + again.second()), 0.004, "and beside each other too");
            for (String odd : List.of("", "x", "-3", "0", "99999", "1e3")) {
                p.set(PairLook.CALLS + "wide", odd);
                assertEquals(0.5, new PairLook(p, PairLook.CALLS).part(), odd);
            }
        });
    }

    // ------------------------------------------------------------------ one, the other, both
    @Test
    void theButtonsChooseWhatIsSeenAndNothingIsLost() throws Exception {
        TreeSite.onEdt(() -> {
            Site s = new Site(Prefs.memory()).size(WIDE, HIGH);
            s.look.part(0.4);
            StringBuilder text = new StringBuilder();
            for (int i = 0; i < 400; i++) {
                text.append("X-Line-").append(i).append(": ").append("a".repeat(i % 200)).append('\n');
            }
            s.req.setText(text.toString());
            s.resp.setText(text.toString());
            s.size(WIDE, HIGH);
            s.req.insert("typed", 300);
            s.req.setCaretPosition(305);
            JScrollPane a = (JScrollPane) SwingUtilities.getAncestorOfClass(JScrollPane.class, s.req), b = (JScrollPane) SwingUtilities.getAncestorOfClass(JScrollPane.class, s.resp);
            a.getViewport().setViewPosition(new Point(40, 900));
            b.getViewport().setViewPosition(new Point(0, 1500));
            String typed = s.req.getText();
            int before = s.first();
            Random r = new Random(3);
            for (int i = 0; i < 120; i++) {
                switch (r.nextInt(5)) {
                    case 0 -> s.two.which.setSelectedIndex(r.nextInt(3), true);
                    case 1 -> s.two.next();
                    case 2 -> s.two.turn.doClick();
                    case 3 -> s.two.zoom.doClick();
                    default -> s.look.show(Show.BOTH);
                }
                s.size(WIDE, HIGH);
                Show now = s.look.show();
                assertEquals(now != Show.RESPONSE, s.two.split.getLeftComponent().isVisible());
                assertEquals(now != Show.REQUEST, s.two.split.getRightComponent().isVisible());
                assertEquals(now.ordinal(), s.two.which.selectedIndex());
                assertTrue(SwingUtilities.isDescendingFrom(s.req, s.two) && SwingUtilities.isDescendingFrom(s.resp, s.two), "never taken out of the window");
                if (now != Show.BOTH) {
                    assertEquals(s.two.below() ? HIGH : WIDE, now == Show.REQUEST ? s.first() : s.second(), "the whole room");
                }
            }
            s.look.show(Show.BOTH);
            s.look.below(false);
            s.size(WIDE, HIGH);
            assertEquals(before, s.first(), "where the line was");
            assertEquals(typed, s.req.getText());
            assertEquals(305, s.req.getCaretPosition());
            assertEquals(900, a.getViewport().getViewPosition().y);
            assertEquals(1500, b.getViewport().getViewPosition().y);
        });
    }

    @Test
    void theKeyGoesRound() throws Exception {
        TreeSite.onEdt(() -> {
            Site s = new Site(Prefs.memory()).size(WIDE, HIGH);
            for (Show want : new Show[] {Show.RESPONSE, Show.REQUEST, Show.BOTH, Show.RESPONSE}) {
                s.two.next();
                assertEquals(want, s.two.shown());
            }
        });
    }

    @Test
    void whatWaitsToBeSentShowsItsRequest() throws Exception {
        TreeSite.onEdt(() -> {
            Site s = new Site(Prefs.memory()).size(WIDE, HIGH);
            s.look.show(Show.RESPONSE);
            s.two.asking(true);
            assertEquals(Show.REQUEST, s.two.shown(), "there is no response yet");
            assertTrue(s.two.split.getLeftComponent().isVisible());
            s.two.asking(false);
            assertEquals(Show.RESPONSE, s.two.shown(), "the choice of the user is as it was");
        });
    }

    @Test
    void pagesThatShareAChoiceFollowEachOther() throws Exception {
        TreeSite.onEdt(() -> {
            Prefs p = Prefs.memory();
            PairLook one = new PairLook(p, PairLook.CALLS);
            Site a = new Site(p, one).size(WIDE, HIGH), b = new Site(p, one).size(800, HIGH), other = new Site(p, new PairLook(p, PairLook.BUGS)).size(WIDE, HIGH);
            a.two.which.setSelectedIndex(Show.REQUEST.ordinal(), true);
            assertEquals(Show.REQUEST, b.two.shown());
            assertFalse(b.two.split.getRightComponent().isVisible());
            assertEquals(Show.BOTH, other.two.shown());
            b.two.which.setSelectedIndex(Show.BOTH.ordinal(), true);
            b.look.part(0.25);
            a.size(WIDE, HIGH);
            assertEquals(0.25, a.first() / (double) (a.first() + a.second()), 0.004);
            assertEquals(other.first(), other.second(), 2);
        });
    }

    // ------------------------------------------------------------------ the buttons
    /** They are at the top right in every size, whole, and none of them lies on another. */
    @Test
    void theButtonsAreNeverCutOffOrHidden() throws Exception {
        TreeSite.onEdt(() -> {
            Site s = new Site(Prefs.memory());
            for (int w = 430; w <= 1900; w += 31) {
                for (Show show : Show.values()) {
                    for (boolean below : new boolean[] {false, true}) {
                        for (double part : new double[] {0.01, 0.35, 0.5, 0.8, 0.99}) {
                            s.look.show(show);
                            s.look.below(below);
                            s.look.part(part);
                            s.size(w, HIGH);
                            String at = w + " " + show + (below ? " below " : " beside ") + part;
                            Rectangle last = null;
                            for (Component c : new Component[] {s.two.which, s.two.turn, s.two.zoom}) {
                                assertTrue(c.isVisible() && c.getParent().getParent().getParent().isVisible(), at);
                                Rectangle r = SwingUtilities.convertRectangle(c.getParent(), c.getBounds(), s.two);
                                assertTrue(r.width >= c.getPreferredSize().width && r.x >= 0 && r.x + r.width <= w, at + ": " + r + " wants " + c.getPreferredSize());
                                assertTrue(r.y < TwoSides.ROW * Theme.current().scale, at + " at the top: " + r);
                                assertTrue(last == null || last.x + last.width <= r.x, at + ": " + last + " " + r);
                                last = r;
                            }
                        }
                    }
                }
            }
        });
    }

    /** Without room a button is its icon alone, never a piece of its word. */
    @Test
    void withoutRoomAButtonIsItsIconAlone() throws Exception {
        TreeSite.onEdt(() -> {
            Site s = new Site(Prefs.memory()).size(1900, HIGH);
            for (boolean slim : new boolean[] {false, true}) {
                s.two.which.slim(slim);
                s.two.which.setSize(s.two.which.getPreferredSize());
                lay(s.two.which);
                for (Component b : s.two.which.getComponents()) {
                    java.awt.image.BufferedImage im = new java.awt.image.BufferedImage(b.getWidth() + 200, b.getHeight(), java.awt.image.BufferedImage.TYPE_INT_ARGB);
                    java.awt.Graphics2D g = im.createGraphics();           // not cut at its edge, as the screen does
                    b.paint(g);
                    g.dispose();
                    int last = 0;
                    for (int x = 0; x < im.getWidth(); x++) {
                        for (int y = 0; y < im.getHeight(); y++) {
                            last = im.getRGB(x, y) != 0 ? x : last;
                        }
                    }
                    assertTrue(last > 5 && last < b.getWidth(), (slim ? "slim " : "full ") + last + " of " + b.getWidth());
                }
            }
            for (int i = 0; i < 3; i++) {
                String tip = ((javax.swing.JComponent) s.two.which.getComponent(i)).getToolTipText();
                assertTrue(tip.startsWith(Show.values()[i].label + ". "), tip);
            }
        });
    }

    // ------------------------------------------------------------------ the mouse
    private static void mouse(Component c, int id, int x, int y, int clicks) {
        c.dispatchEvent(new MouseEvent(c, id, System.currentTimeMillis(), id == MouseEvent.MOUSE_RELEASED || id == MouseEvent.MOUSE_CLICKED ? 0 : MouseEvent.BUTTON1_DOWN_MASK,
                x, y, clicks, false, id == MouseEvent.MOUSE_DRAGGED ? 0 : MouseEvent.BUTTON1));
    }

    private static void drag(Site s, int to) throws Exception {
        TreeSite.onEdt(() -> {
            Component line = ((BasicSplitPaneUI) s.two.split.getUI()).getDivider();
            boolean below = s.two.below();
            int from = below ? line.getY() : line.getX(), steps = 6;
            mouse(line, MouseEvent.MOUSE_PRESSED, 2, 2, 1);
            for (int i = 1; i <= steps; i++) {
                int p = from + (to - from) * i / steps - (below ? line.getY() : line.getX());        // seen from the line, which moves along
                mouse(line, MouseEvent.MOUSE_DRAGGED, below ? 2 : p, below ? p : 2, 1);
            }
            int p = to - (below ? line.getY() : line.getX());
            mouse(line, MouseEvent.MOUSE_RELEASED, below ? 2 : p, below ? p : 2, 1);
        });
        TreeSite.onEdt(() -> { });
        TreeSite.onEdt(() -> { });
    }

    @Test
    void pulledWithTheMouse() throws Exception {
        org.junit.jupiter.api.Assumptions.assumeFalse(java.awt.GraphicsEnvironment.isHeadless(), "needs a window");
        for (String laf : new String[] {"javax.swing.plaf.metal.MetalLookAndFeel", "com.formdev.flatlaf.FlatDarkLaf"}) {
            javax.swing.LookAndFeel was = javax.swing.UIManager.getLookAndFeel();
            JFrame[] f = new JFrame[1];
            Site[] at = new Site[1];
            try {
                TreeSite.onEdt(() -> {
                    javax.swing.UIManager.setLookAndFeel(laf);
                    at[0] = new Site(Prefs.memory());
                    f[0] = new JFrame();
                    f[0].setContentPane(at[0].two);
                    f[0].setSize(1100, 600);
                    f[0].setVisible(true);
                });
                Thread.sleep(150);
                TreeSite.onEdt(() -> SwingUtilities.updateComponentTreeUI(f[0]));           // the line is another one after that
                TreeSite.onEdt(() -> { });
                Site s = at[0];
                for (boolean below : new boolean[] {false, true}) {
                    TreeSite.onEdt(() -> s.look.below(below));
                    TreeSite.onEdt(() -> { });
                    int all = ListWorld.get(() -> below ? s.two.getHeight() : s.two.getWidth());
                    drag(s, all * 30 / 100);
                    double kept = s.look.part();
                    assertEquals(0.30, kept, 0.02, laf);
                    drag(s, 5);
                    assertEquals(Show.RESPONSE, s.two.shown(), laf + ": pulled to the first edge the request is put away");
                    TreeSite.onEdt(() -> s.look.show(Show.BOTH));
                    TreeSite.onEdt(() -> { });
                    assertEquals(kept, s.look.part(), 0.001, "and comes back as it was");
                    drag(s, all - 5);
                    assertEquals(Show.REQUEST, s.two.shown(), laf + ": pulled to the other edge the response is put away");
                    TreeSite.onEdt(() -> s.look.show(Show.BOTH));
                    TreeSite.onEdt(() -> { });
                    TreeSite.onEdt(() -> {
                        Component line = ((BasicSplitPaneUI) s.two.split.getUI()).getDivider();
                        mouse(line, MouseEvent.MOUSE_CLICKED, 2, 2, 2);
                    });
                    assertEquals(0.5, s.look.part(), laf + ": clicked twice");
                }
            } finally {
                TreeSite.onEdt(() -> {
                    f[0].dispose();
                    javax.swing.UIManager.setLookAndFeel(was);
                });
            }
        }
    }

    /** Only the user moves the line: a window that gets another size, or is built, changes nothing that is kept. */
    @Test
    void nothingIsKeptThatTheUserDidNotDo() throws Exception {
        TreeSite.onEdt(() -> {
            Prefs p = Prefs.memory();
            Site s = new Site(p);
            for (int w : new int[] {100, 0, 1000, 240, 300, 1500}) {
                s.size(w, HIGH);
                s.size(w, 90);
            }
            for (String k : List.of("wide", "high", "show", "below")) {
                assertNull(p.get(PairLook.CALLS + k), k);
            }
        });
    }

    // ------------------------------------------------------------------ the pages
    @Test
    void theFivePagesHaveIt(@TempDir Path dir) throws Exception {
        V1615MenuTest.withUi(dir, (ui, e) -> {
            ui.root().setSize(1500, 950);
            lay(ui.root());
            ApiGroup g = e.groups().get(0);
            TreeTab t = ui.treeTab;
            ui.selectTab(t.panel);
            t.jumpTo(g, null, false);
            TwoSides first = ui.pair();
            assertNotNull(first, "Theo nhánh");
            ui.pairLook(PairLook.CALLS).show(Show.RESPONSE);
            assertEquals(Show.RESPONSE, first.shown());
            assertFalse(first.split.getLeftComponent().isVisible());

            PendingRequest held = e.proxyQueue().pending().get(0);
            t.look(List.of(), true);
            t.tree.selectHeld(held.id());
            assertEquals(Show.REQUEST, first.shown(), "a request that waits is read, whatever is chosen");
            t.jumpTo(g, null, false);
            assertEquals(Show.RESPONSE, first.shown());

            ui.pairLook(PairLook.CALLS).show(Show.REQUEST);
            assertNotNull(g.origResult().status());
            lay(ui.root());
            List<String> said = ListWorld.texts(t.callTabs);
            assertTrue(said.stream().anyMatch(x -> x.matches("Response \\d{3}")), "the code is said above the request: " + said);
            ui.pairLook(PairLook.CALLS).show(Show.BOTH);
            lay(ui.root());
            said = ListWorld.texts(t.callTabs);
            assertFalse(said.stream().anyMatch(x -> x.matches("Response \\d{3}")), "once is enough: " + said);

            // the whole room, and back again when it would be in the way
            first.grow();
            assertTrue(first.grown());
            assertFalse(t.tree.tree.getParent().getParent().getParent().getParent().isVisible() && t.tree.tree.getParent().getParent().getParent().isVisible(), "the APIs give way");
            t.callTabs.open(CallTabs.HISTORY);
            assertFalse(first.grown(), "there is no button to go back with on the other parts");
            assertNull(ui.pair());
            t.callTabs.open(CallTabs.MESSAGES);
            first.grow();
            t.setDetailVisible(false);
            assertFalse(first.grown());
            t.setDetailVisible(true);
            assertFalse(first.grown(), "it comes back as a part of the page");
        });
    }

    /** The two keys act on the page that is on the screen, whichever of the five it is. */
    @Test
    void theKeysReachEveryPage(@TempDir Path dir) throws Exception {
        V1615MenuTest.withUi(dir, (ui, e) -> {
            ApiGroup g = e.groups().get(0);
            e.putBug(g, new BugMark("b1", BugMark.Type.IDOR, BugMark.Severity.values()[1], BugMark.Status.values()[0], "", "thử", "An", 77));
            ui.addToPushList(LoggerExportDialog.fromGroups(e.groups()));
            Runnable[] open = {() -> {
                ui.selectTab(ui.treeTab.panel);
                ui.treeTab.jumpTo(g, null, false);
            }, () -> {
                ui.selectTab(ui.api.panel);
                ui.api.select(g, null);
                ui.api.pane.open(ApiPane.View.MESSAGES);
            }, () -> {
                ui.selectTab(ui.bugs.panel);
                ui.bugs.pick(g, e.bugRows().get(0).bug().id());
            }, () -> {
                ui.openPushList();
                ui.pushListPage.reload();
            }};
            String[] name = {"Theo nhánh", "Bảng API", "Lỗi", "Đẩy lên server"};
            for (int i = 0; i < open.length; i++) {
                open[i].run();
                TwoSides p = ui.pair();
                assertNotNull(p, name[i]);
                Show was = p.shown();
                key(ui, "tmoc.pair.next");
                assertTrue(was != p.shown(), name[i]);
                key(ui, "tmoc.pair.grow");
                assertTrue(p.grown(), name[i]);
                key(ui, "tmoc.pair.grow");
                assertFalse(p.grown(), name[i]);
            }
            ui.selectTab(ui.history.panel);
            assertNull(ui.pair(), "Theo thời gian has none");
            key(ui, "tmoc.pair.next");
            key(ui, "tmoc.pair.grow");
        });
    }

    private static void key(MainPanel ui, String name) {
        ui.root().getActionMap().get(name).actionPerformed(new java.awt.event.ActionEvent(ui.root(), 1, name));
    }

    @Test
    void theOtherPagesRememberTheirOwn(@TempDir Path dir) throws Exception {
        V1615MenuTest.withUi(dir, (ui, e) -> {
            for (String k : List.of(PairLook.CALLS, PairLook.BUGS, PairLook.PUSH, PairLook.COMPOSER)) {
                assertSame(ui.pairLook(k), ui.pairLook(k));
            }
            ui.pairLook(PairLook.PUSH).show(Show.REQUEST);
            assertEquals(Show.BOTH, ui.pairLook(PairLook.BUGS).show());
            assertEquals(Show.BOTH, ui.pairLook(PairLook.CALLS).show());
            assertEquals(Show.BOTH, ui.pairLook(PairLook.COMPOSER).show());
            ComposerForm c = new ComposerForm(ui, e.groups().get(0), null);
            c.panel.setSize(1100, 700);
            lay(c.panel);
            assertFalse(c.pair.grown());
            c.pair.grow();
            assertTrue(c.pair.grown());
            assertFalse(c.sends.table.isShowing());
            c.pair.grow();
            assertFalse(c.pair.grown());
            JSplitPane all = (JSplitPane) SwingUtilities.getAncestorOfClass(JSplitPane.class, c.pair);
            assertTrue(all.getDividerSize() > 0 && all.getBottomComponent().isVisible(), "the list of what was sent is back");
        });
    }
}
