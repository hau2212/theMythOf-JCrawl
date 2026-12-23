package themythofcrawl.ui;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.awt.image.BufferedImage;
import java.util.List;
import java.util.Set;
import java.util.TreeSet;

import javax.swing.JViewport;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import themythofcrawl.core.WorkScope;
import themythofcrawl.ui.theme.Theme;

/** V_16.15 "Đang làm": the branch of the picked row keeps its colours, the rest is grey; nothing moves. */
class V1615DimTest {
    @BeforeEach
    void later() {
        BranchColorPainter.now = () -> System.currentTimeMillis() + 10 * WorkScope.FRESH_MILLIS;   // nothing is "just captured"
    }

    @AfterEach
    void now() {
        BranchColorPainter.now = System::currentTimeMillis;
    }

    /** A page with only a tree and the bar. */
    private static final class Page implements WorkBar.Page {
        final TreeSite s;
        WorkBar bar;

        Page(TreeSite s) {
            this.s = s;
            bar = new WorkBar(s.e, s.bt, this);
        }

        @Override public List<String> picked() { return s.bt.selectedBranches(); }
        @Override public void colours(WorkScope w) { s.bt.setWork(w); }
        @Override public String only() { return s.bt.focusPath(); }
        @Override public boolean onlyWithSubs() { return s.bt.focusRecursive(); }
        @Override public void showOnly(String b, boolean subs) { s.bt.setFocus(b, subs); }
        @Override public void showEverything() { s.bt.clearFocus(); }

        void pick(Node... n) {
            s.pick(n);
            bar.selectionChanged();
            bar.apply();
        }

        /** Rows that are not grey, as names. */
        Set<String> lively() {
            Set<String> out = new TreeSet<>();
            for (int r = 1; r < s.tree.getRowCount(); r++) {
                Node n = s.node(r);
                if (!s.bt.look().dimmed(n)) {
                    out.add(n.kind == Node.Kind.FOLDER ? (String) n.payload : n.kind == Node.Kind.GROUP
                            ? ((themythofcrawl.model.ApiGroup) n.payload).path() : n.kind.name());
                }
            }
            return out;
        }
    }

    @Test
    void exactlyThePickedBranchAndTheWayToItKeepTheirColours() throws Exception {
        try (TreeSite s = new TreeSite().shop()) {
            TreeSite.onEdt(() -> {
                s.build();
                Page p = new Page(s);
                assertEquals(s.tree.getRowCount() - 1, p.lively().size(), "nothing picked: everything in colour");
                p.pick(s.row("Toppage > Orders > List"));
                assertEquals(new TreeSet<>(List.of("Toppage", "Toppage > Orders", "Toppage > Orders > List", "/api/orders/list",
                        "Toppage > Orders > List > Row", "/api/orders/row")), p.lively());
                p.pick(s.api("/api/users"));
                assertEquals(new TreeSet<>(List.of("Toppage", "Toppage > Users", "/api/users", "Toppage > Users > Edit", "/api/users/edit",
                        "Toppage > Users > Detail > Tab > Save", "/api/users/save")), p.lively(), "another row: its branch, by itself");
                p.pick(s.row("Admin"), s.api("/api/cart/pay"));
                assertTrue(p.lively().containsAll(List.of("Admin", "/api/admin", "/api/admin/roles", "/api/cart/pay", "Toppage")));
                assertFalse(p.lively().contains("/api/users"));
                p.pick(s.node(0));
                assertEquals(s.tree.getRowCount() - 1, p.lively().size(), "the first row = all branches");
            });
        }
    }

    @Test
    void greyRowsAreGreyOnTheScreenAndTheirTextIsReadable() throws Exception {
        try (TreeSite s = new TreeSite().shop()) {
            TreeSite.onEdt(() -> {
                s.build();
                Page p = new Page(s);
                p.pick(s.api("/api/orders/list"));
                Theme th = s.th();
                BufferedImage img = s.paint();
                if (System.getProperty("pic") != null) {
                    javax.imageio.ImageIO.write(img, "png", new java.io.File(System.getProperty("pic")));
                }
                for (int r = 1; r < s.tree.getRowCount(); r++) {
                    Node n = s.node(r);
                    java.awt.Rectangle b = s.tree.getRowBounds(r);
                    String colour = null;
                    // the lanes of the branches above the work stay in colour down to it, so look at the content only
                    int from = n.kind == Node.Kind.FOLDER ? BranchColorPainter.laneX(s.tree, th, n.getLevel()) : b.x;
                    for (int y = b.y; y < b.y + b.height; y++) {
                        for (int x = from; x < img.getWidth(); x++) {
                            colour = saturated(img.getRGB(x, y)) ? (x - from) + " " + Integer.toHexString(img.getRGB(x, y)) : colour;
                        }
                    }
                    if (s.bt.look().dimmed(n)) {
                        assertNull(colour, "grey row with a colour in it: " + n.label);
                    } else if (n.getLevel() > 1) {   // the frame of a top branch is slate, nearly grey, on purpose
                        assertTrue(colour != null, "row in the work without colour: " + n.label);
                    }
                }
                assertTrue(Theme.contrast(s.bt.look().readable(th, th.muted, s.bt.look().tint(th, s.row("Admin"), true)),
                        s.bt.look().tint(th, s.row("Admin"), true)) >= 4.5);
            });
        }
    }

    /** More than the faint blue of the theme's own greys. */
    private static boolean saturated(int rgb) {
        int r = rgb >> 16 & 255;
        int g = rgb >> 8 & 255;
        int b = rgb & 255;
        return Math.max(r, Math.max(g, b)) - Math.min(r, Math.min(g, b)) > 48;
    }

    @Test
    void heldSendingAndFreshRowsAreNeverGrey() throws Exception {
        try (TreeSite s = new TreeSite().shop()) {
            s.e.proxyQueue().enqueue(null, "DELETE", "/api/admin/held", "https://api.example.test/api/admin/held", "Admin > Settings > Roles",
                    "", null, "DELETE /api/admin/held HTTP/1.1\r\n\r\n".getBytes());
            TreeSite.onEdt(() -> {
                s.build();
                Page p = new Page(s);
                p.pick(s.row("Toppage > Orders"));
                assertTrue(p.lively().contains("HELD_PENDING"), "a browser is waiting for it");
                assertFalse(p.lively().contains("/api/admin/roles"));
                themythofcrawl.model.ApiGroup g = (themythofcrawl.model.ApiGroup) s.api("/api/users").payload;
                themythofcrawl.model.RoleResult r = new themythofcrawl.model.RoleResult("User", "user", 1, false, false, List.of());
                r.setState(themythofcrawl.model.ResultState.SENDING);
                assertFalse(BranchColorPainter.lively(g));
                g.setResults(List.of(r));
                assertTrue(BranchColorPainter.lively(g), "being sent");
                r.setState(themythofcrawl.model.ResultState.DONE);
                assertFalse(BranchColorPainter.lively(g));
                BranchColorPainter.now = System::currentTimeMillis;
                assertTrue(p.lively().contains("/api/admin/roles"), "captured less than a minute ago");
            });
        }
    }

    @Test
    void theApiTableFollowsTheSameRuleAndColours() throws Exception {
        try (TreeSite s = new TreeSite().shop()) {
            TreeSite.onEdt(() -> {
                s.build();
                GroupTableModel m = new GroupTableModel(s.e, g -> 0);
                m.setLook(s.bt.look());
                m.setAll(s.e.groups());
                Theme th = s.th();
                javax.swing.JTable t = new javax.swing.JTable(m);
                t.setBackground(java.awt.Color.WHITE);
                t.setForeground(java.awt.Color.BLACK);
                AuditRenderer r = new AuditRenderer(m, null, null, 4, 0);
                m.setWork(WorkScope.of(List.of("Toppage > Orders")));
                int grey = 0;
                for (int row = 0; row < m.getRowCount(); row++) {
                    themythofcrawl.model.ApiGroup g = m.at(row);
                    assertEquals(!g.branch().startsWith("Toppage > Orders"), m.dimmedAt(row), g.branch());
                    assertEquals(s.bt.look().tokenOf(th, g.branch()).base(), m.stripeAt(th, row));
                    grey += m.dimmedAt(row) ? 1 : 0;
                    BufferedImage img = new BufferedImage(120, 24, BufferedImage.TYPE_INT_RGB);
                    for (int col : new int[] {0, 4}) {
                        java.awt.Component c = r.getTableCellRendererComponent(t, m.getValueAt(row, col), false, false, row, col);
                        c.setSize(120, 24);
                        java.awt.Graphics2D g2 = img.createGraphics();
                        c.paint(g2);
                        g2.dispose();
                        // the edges of small letters are tinted by the screen font; a colour is a whole patch of one tone
                        java.util.Map<Integer, Integer> tones = new java.util.HashMap<>();
                        for (int i = 0; i < 120 * 24; i++) {
                            int px = img.getRGB(i % 120, i / 120);
                            if (saturated(px)) {
                                tones.merge(px, 1, Integer::sum);
                            }
                        }
                        assertEquals(!m.dimmedAt(row), tones.values().stream().anyMatch(n -> n > 20), "cell " + col + " of " + g.path() + ": " + tones);
                    }
                }
                assertEquals(6, grey);
                m.setWork(null);
                assertFalse(m.dimmedAt(0));
            });
        }
    }

    @Test
    void pinShowAllAndModes() throws Exception {
        try (TreeSite s = new TreeSite().shop()) {
            TreeSite.onEdt(() -> {
                s.build();
                Page p = new Page(s);
                assertTrue(p.bar.panel.isVisible());
                p.pick(s.row("Toppage > Users"));
                button(p, "Ghim").doClick();
                p.pick(s.row("Admin"));
                assertTrue(p.lively().contains("/api/users"), "pinned: stays");
                assertFalse(p.lively().contains("/api/admin"));
                button(p, "Bỏ ghim").doClick();
                assertTrue(p.lively().contains("/api/admin"), "follows the picked row again");
                assertFalse(p.lively().contains("/api/users"));
                p.bar.showAll();
                assertEquals(s.tree.getRowCount() - 1, p.lively().size());
                s.bt.rebuild(false);
                assertEquals(s.tree.getRowCount() - 1, p.lively().size(), "a rebuild does not bring the grey back");
                p.pick(s.row("Toppage > Orders"));
                assertFalse(p.lively().contains("/api/users"), "the next picked row does");

                // hide instead of grey
                s.set(c -> c.treeWorkMode = "HIDE");
                p.pick(s.api("/api/cart/pay"));
                assertEquals("Toppage > Cart > Button > Pay", s.bt.focusPath());
                assertNull(s.bt.look().work(), "hidden, so nothing left to grey out");
                p.bar.showAll();
                assertNull(s.bt.focusPath());
                s.set(c -> c.treeWorkMode = "NONE");
                p.pick(s.row("Toppage > Users"));
                assertFalse(p.bar.panel.isVisible());
                assertEquals(s.tree.getRowCount() - 1, p.lively().size());
            });
        }
    }

    private static javax.swing.JButton button(Page p, String text) {
        return find(p.bar.panel, text);
    }

    private static javax.swing.JButton find(java.awt.Container in, String text) {
        for (java.awt.Component c : in.getComponents()) {
            if (c instanceof javax.swing.JButton b && text.equals(b.getText())) {
                return b;
            }
            javax.swing.JButton found = c instanceof java.awt.Container k ? find(k, text) : null;
            if (found != null) {
                return found;
            }
        }
        return null;
    }

    @Test
    void nothingIsRebuiltOrMovedAndADeletedBranchDoesNotLeaveEverythingGrey() throws Exception {
        try (TreeSite s = new TreeSite().shop()) {
            TreeSite.onEdt(() -> {
                s.build();
                Page p = new Page(s);
                JViewport v = new JViewport();
                v.setView(s.tree);
                v.setSize(500, 120);
                v.setViewPosition(new java.awt.Point(40, 90));
                Object root = s.bt.model.getRoot();
                int rows = s.tree.getRowCount();
                for (Node n : new Node[] {s.row("Toppage > Users"), s.api("/api/admin"), s.row("Toppage > Orders")}) {
                    p.pick(n);
                    assertSame(root, s.bt.model.getRoot(), "no rebuild");
                    assertEquals(rows, s.tree.getRowCount(), "nothing opened or closed");
                    assertEquals(new java.awt.Point(40, 90), v.getViewPosition(), "no scrolling");
                }
                p.pick(s.row("Admin"));
                button(p, "Ghim").doClick();
            });
            s.e.renamePrefix("Admin", "Quản trị");
            TreeSite.onEdt(() -> {
                s.bt.rebuild(false);
                Set<String> names = new TreeSet<>();
                for (int r = 1; r < s.tree.getRowCount(); r++) {
                    names.add(s.node(r).label);
                    assertFalse(s.bt.look().dimmed(s.node(r)), "the pinned branch has another name now: nothing stays grey");
                }
                assertTrue(names.stream().anyMatch(x -> x.startsWith("Quản trị")), names.toString());
            });
        }
    }
}
