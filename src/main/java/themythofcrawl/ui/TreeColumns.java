package themythofcrawl.ui;

import java.awt.Cursor;
import java.awt.Dimension;
import java.awt.FontMetrics;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.Insets;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.util.concurrent.atomic.AtomicInteger;

import javax.swing.JScrollPane;
import javax.swing.JTree;
import javax.swing.plaf.basic.BasicTreeUI;

import themythofcrawl.app.Prefs;
import themythofcrawl.ui.theme.Theme;

/**
 * V_7.0 tree-table grid: API, role and held rows of a branch tree paint Method / Path / Status /
 * Length / Kết quả Role at the same x whatever their depth, so every API row of the Cây tab lines up
 * like Burp's HTTP history while the branch hierarchy keeps its indentation in the first column.
 * A header strip ({@link Header}) shows the titles and lets the user drag column edges.
 * V_16.21: in a tree that fits its view ({@code ThemedTree.setFits}) the columns share the width that is seen.
 */
public final class TreeColumns {
    public static final String CLIENT_KEY = "tmoc.tree.columns";
    /** V_15.12: new key (the Excel column changed the order, old saved widths would land on the wrong columns). */
    public static final String PREF_KEY = "tmoc.ui.treeColumns.v1512";

    public enum Col {
        TREE("Nhánh / API", 300, 140),
        METHOD("Method", 74, 50),
        PATH("Path", 380, 120),
        STATUS("Status", 60, 44),
        LENGTH("Length", 70, 44),
        /** V_16.16: the number (STT) of the API; that of an Excel row has the icon, a click opens the row. */
        EXCEL("STT", 66, 44),
        ROLES("Kết quả vai trò", 150, 60),
        VERDICT("Đánh giá · Nhãn", 260, 80);

        public final String title;
        final int defaultWidth;
        final int minWidth;

        Col(String title, int defaultWidth, int minWidth) {
            this.title = title;
            this.defaultWidth = defaultWidth;
            this.minWidth = minWidth;
        }
    }

    private static final Col[] COLS = Col.values();
    private static final int[] WIDTHS = new int[COLS.length];
    private static final AtomicInteger GENERATION = new AtomicInteger(1);
    private static volatile Prefs prefs;

    static {
        reset();
    }

    private TreeColumns() {
    }

    /** Marks {@code tree} as a tree-table: its API / role rows are painted on the column grid. */
    public static void enable(JTree tree) {
        tree.putClientProperty(CLIENT_KEY, Boolean.TRUE);
    }

    public static boolean enabled(JTree tree) {
        return tree != null && Boolean.TRUE.equals(tree.getClientProperty(CLIENT_KEY));
    }

    /** Bumped whenever a width changes; renderers re-layout cached rows when it moves. */
    public static int generation() {
        return GENERATION.get();
    }

    public static synchronized void reset() {
        for (int i = 0; i < COLS.length; i++) {
            WIDTHS[i] = COLS[i].defaultWidth;
        }
        GENERATION.incrementAndGet();
    }

    /** Loads saved widths (unscaled px) from {@code p} and remembers it for saving. */
    public static synchronized void load(Prefs p) {
        prefs = p;
        if (p == null) {
            return;
        }
        String raw = p.get(PREF_KEY);
        if (raw == null || raw.isBlank()) {
            return;
        }
        String[] parts = raw.split(",");
        for (int i = 0; i < COLS.length && i < parts.length; i++) {
            try {
                WIDTHS[i] = Math.max(COLS[i].minWidth, Integer.parseInt(parts[i].trim()));
            } catch (NumberFormatException ignored) {
                // keep default
            }
        }
        GENERATION.incrementAndGet();
    }

    private static synchronized void save() {
        Prefs p = prefs;
        if (p == null) {
            return;
        }
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < WIDTHS.length; i++) {
            if (i > 0) {
                sb.append(',');
            }
            sb.append(WIDTHS[i]);
        }
        p.set(PREF_KEY, sb.toString());
    }

    /** Unscaled width of a column. */
    public static synchronized int width(Col c) {
        return WIDTHS[c.ordinal()];
    }

    public static synchronized void setWidth(Col c, int unscaled) {
        int w = Math.max(c.minWidth, unscaled);
        if (WIDTHS[c.ordinal()] != w) {
            WIDTHS[c.ordinal()] = w;
            GENERATION.incrementAndGet();
            save();
        }
    }

    /** Absolute x (tree coordinates, scaled) where column {@code c} starts at the chosen widths. */
    public static int start(Theme th, Col c) {
        int x = 0;
        for (int i = 0; i < c.ordinal(); i++) {
            x += th.scaled(width(COLS[i]));
        }
        return x;
    }

    /** The columns as one tree shows them; the same object as long as nothing about them changes. */
    static final class Fit {
        /** What the tree has across; 0 = as much as the columns want. */
        final int room;
        private final int gen;
        private final int deep;
        private final int unit;
        private final int[] from;

        private Fit(int room, int gen, int deep, int unit, int[] wide) {
            this.room = room;
            this.gen = gen;
            this.deep = deep;
            this.unit = unit;
            from = new int[COLS.length + 1];
            for (int i = 0; i < COLS.length; i++) {
                from[i + 1] = from[i] + wide[i];
            }
        }

        int start(Col c) {
            return from[c.ordinal()];
        }

        int end(Col c) {
            return from[c.ordinal() + 1];
        }

        int width(Col c) {
            return end(c) - start(c);
        }
    }

    private static final String FIT_KEY = "tmoc.tree.columns.fit";
    private static final String DEEP_KEY = "tmoc.tree.columns.deep";
    /** Who gives way first, and down to what, when there is not room for everybody; then all of them down to the least. */
    private static final Col[] GIVES = {Col.PATH, Col.VERDICT, Col.TREE, Col.ROLES, Col.LENGTH, Col.EXCEL, Col.STATUS, Col.METHOD};
    private static final int[] FIRST = {200, 160, 220, 110, 60, 60, 56, 66};

    /** How many levels down the deepest API of the tree is: the first column keeps room for its name. */
    static void deepest(JTree tree, int level) {
        tree.putClientProperty(DEEP_KEY, level);
    }

    static Fit fit(JTree tree, Theme th) {
        boolean fits = tree instanceof themythofcrawl.ui.kit.ThemedTree t && t.fits() && tree.getWidth() > 0;
        int room = fits ? tree.getWidth() : 0;
        int deep = fits && tree.getClientProperty(DEEP_KEY) instanceof Integer n ? n : 0;
        int gen = generation();
        int unit = th.scaled(100);
        Object was = tree == null ? null : tree.getClientProperty(FIT_KEY);
        if (was instanceof Fit f && f.room == room && f.gen == gen && f.deep == deep && f.unit == unit) {
            return f;
        }
        int[] wide = new int[COLS.length];
        for (int i = 0; i < wide.length; i++) {
            wide[i] = th.scaled(width(COLS[i]));
        }
        if (room > 0) {
            int need = deep == 0 ? 0 : nodeX(tree, deep) + th.scaled(110);
            int others = 0;
            for (Col c : COLS) {
                others += c == Col.TREE ? 0 : c.minWidth * unit / 100;
            }
            // deep names give way before the last column leaves the page
            share(wide, room, Math.min(need, Math.min(room * 45 / 100, Math.max(Col.TREE.minWidth * unit / 100, room - others))), unit);
        }
        Fit f = new Fit(room, gen, deep, unit, wide);
        if (tree != null) {
            tree.putClientProperty(FIT_KEY, f);
        }
        return f;
    }

    /**
     * Makes the widths add up to {@code room}: what is over goes to the path and to the last column, what is missing is
     * taken where it hurts least. {@code first}: the least of the first column. Below the least of all columns the right end is cut.
     */
    static void share(int[] wide, int room, int first, int unit) {
        int tree = Col.TREE.ordinal(), path = Col.PATH.ordinal(), last = Col.VERDICT.ordinal();
        wide[tree] = Math.max(wide[tree], first);
        int over = room;
        for (int w : wide) {
            over -= w;
        }
        if (over >= 0) {
            wide[path] += over - over / 2;
            wide[last] += over / 2;
            return;
        }
        for (int round = 0; round < 2; round++) {
            for (int i = 0; i < GIVES.length && over < 0; i++) {
                int c = GIVES[i].ordinal();
                int least = (round == 0 ? FIRST[i] : GIVES[i].minWidth) * unit / 100;
                int gives = Math.min(-over, wide[c] - (c == tree ? Math.max(least, first) : least));
                if (gives > 0) {
                    wide[c] -= gives;
                    over += gives;
                }
            }
        }
    }

    /**
     * The right edge of a column is pulled by {@code by}: the edge follows the mouse, every other edge that can stay stays. What it
     * gains is lost by the path (columns before it) or by the last column (the path and what follows).
     */
    static void pull(int[] wide, Col c, int by, int unit) {
        Col other = c.ordinal() < Col.PATH.ordinal() ? Col.PATH : Col.VERDICT;
        if (c == other) {
            return;
        }
        int least = c.minWidth * unit / 100, leastOther = other.minWidth * unit / 100;
        int d = Math.max(Math.min(least - wide[c.ordinal()], 0), Math.min(by, Math.max(0, wide[other.ordinal()] - leastOther)));
        wide[c.ordinal()] += d;
        wide[other.ordinal()] -= d;
    }

    /** The widths as they are shown now are the chosen ones from now on. */
    static synchronized void keep(int[] wide, int unit) {
        boolean changed = false;
        for (int i = 0; i < wide.length; i++) {
            int w = Math.max(COLS[i].minWidth, (int) Math.round(wide[i] * 100.0 / unit));
            changed |= WIDTHS[i] != w;
            WIDTHS[i] = w;
        }
        if (changed) {
            GENERATION.incrementAndGet();
        }
    }

    /**
     * Absolute x of the renderer of a node at {@code level} (= TreeNode#getLevel), mirroring
     * {@code BasicTreeUI.getRowX}: insets + totalChildIndent * (depth + depthOffset).
     */
    public static int nodeX(JTree tree, int level) {
        if (tree == null) {
            return 0;
        }
        int total = 20;
        if (tree.getUI() instanceof BasicTreeUI ui) {
            total = ui.getLeftChildIndent() + ui.getRightChildIndent();
        }
        int offset;
        if (tree.isRootVisible()) {
            offset = tree.getShowsRootHandles() ? 1 : 0;
        } else {
            offset = tree.getShowsRootHandles() ? 0 : -1;
        }
        Insets in = tree.getInsets();
        return (in != null ? in.left : 0) + total * (level + offset);
    }

    /** Forces the tree to recompute row widths after a column change. */
    public static void refresh(JTree tree) {
        if (tree == null) {
            return;
        }
        if (tree instanceof themythofcrawl.ui.kit.ThemedTree t) {
            t.remeasure();
            return;
        }
        int h = tree.getRowHeight();
        if (h > 0) {
            tree.setRowHeight(h + 1);
            tree.setRowHeight(h);
        }
        tree.revalidate();
        tree.repaint();
    }

    /** Installs the column header strip above {@code tree} inside {@code scroll}. */
    public static Header installHeader(JTree tree, JScrollPane scroll) {
        Header h = new Header(tree);
        scroll.setColumnHeaderView(h);
        return h;
    }

    /** Column titles above the tree; drag a column's right edge to resize it. */
    public static final class Header extends themythofcrawl.ui.kit.Drawn {
        private final JTree tree;
        private Col dragging;
        private int dragStartX;
        private int[] dragStart;

        Header(JTree tree) {
            super(javax.accessibility.AccessibleRole.PANEL);
            this.tree = tree;
            setOpaque(true);
            getAccessibleContext().setAccessibleName("Tên các cột của cây");
            setToolTipText("Kéo mép phải của tên cột để đổi độ rộng, bấm hai lần ở mép để về mặc định");
            MouseAdapter m = new MouseAdapter() {
                @Override
                public void mouseMoved(MouseEvent e) {
                    setCursor(Cursor.getPredefinedCursor(edgeAt(e.getX()) != null ? Cursor.E_RESIZE_CURSOR
                            : Cursor.DEFAULT_CURSOR));
                }

                @Override
                public void mousePressed(MouseEvent e) {
                    dragging = edgeAt(e.getX());
                    if (dragging != null) {
                        dragStartX = e.getX();
                        Fit f = fit(tree, Theme.current());
                        dragStart = new int[COLS.length];
                        for (Col c : COLS) {
                            dragStart[c.ordinal()] = f.width(c);
                        }
                    }
                }

                @Override
                public void mouseDragged(MouseEvent e) {
                    if (dragging == null) {
                        return;
                    }
                    int unit = Theme.current().scaled(100);
                    int[] wide = dragStart.clone();
                    pull(wide, dragging, e.getX() - dragStartX, unit);
                    keep(wide, unit);
                    repaint();
                    tree.repaint();
                }

                @Override
                public void mouseReleased(MouseEvent e) {
                    if (dragging != null) {
                        dragging = null;
                        save();
                        refresh(tree);
                    }
                }

                @Override
                public void mouseClicked(MouseEvent e) {
                    if (e.getClickCount() == 2 && edgeAt(e.getX()) != null) {
                        reset();
                        save();
                        refresh(tree);
                        repaint();
                    }
                }
            };
            addMouseListener(m);
            addMouseMotionListener(m);
        }

        /** The column whose right edge is here; the last one ends where the view ends. */
        private Col edgeAt(int x) {
            Theme th = Theme.current();
            Fit f = fit(tree, th);
            int grab = th.scaled(4);
            for (Col c : COLS) {
                if (c != Col.VERDICT && Math.abs(x - f.end(c)) <= grab) {
                    return c;
                }
            }
            return null;
        }

        @Override
        public Dimension getPreferredSize() {
            return new Dimension(1, Theme.current().scaled(24));     // the view makes it as wide as the tree
        }

        @Override
        protected void paintComponent(Graphics g) {
            Theme th = Theme.current();
            Graphics2D g2 = (Graphics2D) g.create();
            try {
                themythofcrawl.ui.theme.FontManager.applyTextHints(g2);
                int w = getWidth();
                int h = getHeight();
                g2.setColor(th.surfaceAlt);
                g2.fillRect(0, 0, w, h);
                g2.setColor(th.border);
                g2.drawLine(0, h - 1, w, h - 1);
                g2.setFont(th.smallBoldFont);
                FontMetrics fm = g2.getFontMetrics();
                int ty = (h - fm.getHeight()) / 2 + fm.getAscent();
                int pad = th.scaled(7);
                Fit f = fit(tree, th);
                for (Col c : COLS) {
                    int x = f.start(c);
                    int cw = f.width(c);
                    g2.setColor(th.fg);
                    g2.drawString(themythofcrawl.ui.kit.BarButton.clip(c.title, fm, cw - pad * 2), x + pad, ty);
                    g2.setColor(th.border);
                    if (c != Col.VERDICT) {
                        g2.drawLine(x + cw - 1, th.scaled(4), x + cw - 1, h - th.scaled(4));
                    }
                }
            } finally {
                g2.dispose();
            }
        }
    }
}
