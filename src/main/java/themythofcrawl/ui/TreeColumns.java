package themythofcrawl.ui;

import java.awt.Cursor;
import java.awt.Dimension;
import java.awt.FontMetrics;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.util.concurrent.atomic.AtomicInteger;

import javax.swing.JScrollPane;
import javax.swing.JTree;

import themythofcrawl.app.Prefs;
import themythofcrawl.ui.theme.Theme;

/**
 * The columns of the APIs under headings: API, role and held rows show the same thing at the same x, whatever they lie in.
 * A header strip ({@link Header}) shows the titles and lets the user drag column edges.
 * V_16.21: in a tree that fits its view ({@code ThemedTree.setFits}) the columns share the width that is seen.
 * V_16.23: the words and the order are those of "Bảng API"; the branch stands in the heading, so the first column is only the number.
 */
public final class TreeColumns {
    public static final String CLIENT_KEY = "tmoc.tree.columns";
    /** V_16.23: a new key: the columns have another order, old saved widths would land on the wrong ones. */
    public static final String PREF_KEY = "tmoc.ui.treeColumns.v1623";
    /** Between the edge of a column and what stands in it. */
    static final int PAD = 7;

    public enum Col {
        TREE("API", 84, 70),
        /** The number in the list of the client; only there while the project has a list. */
        EXCEL("STT", 66, 44),
        METHOD("Method", 76, 56),
        PATH("Đường dẫn", 380, 120),
        STATUS("Mã", 56, 44),
        LENGTH("Độ dài", 76, 50),
        ROLES("Từng vai trò", 180, 60),
        VERDICT("Đánh giá", 320, 80);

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
        private final boolean list;
        private final int[] from;

        private Fit(int room, int gen, int deep, int unit, boolean list, int[] wide) {
            this.list = list;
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
    private static final String LIST_KEY = "tmoc.tree.columns.list";
    private static final String DEEP_KEY = "tmoc.tree.columns.deep";
    /** Who gives way first, and down to what, when there is not room for everybody; the path keeps its letters the longest. */
    private static final Col[] GIVES = {Col.VERDICT, Col.PATH, Col.ROLES, Col.LENGTH, Col.EXCEL, Col.STATUS, Col.METHOD, Col.TREE};
    private static final int[][] DOWN_TO = {{230, 300, 146, 60, 60, 50, 66, 78}, {150, 200, 90, 60, 60, 50, 66, 78}};

    /** How many levels down the deepest API of the tree is: the first column keeps room for its name. */
    static void deepest(JTree tree, int level) {
        tree.putClientProperty(DEEP_KEY, level);
    }

    /** Whether the project has a list of APIs of the client: without one their numbers need no column. */
    static void listed(JTree tree, boolean on) {
        tree.putClientProperty(LIST_KEY, on);
    }

    private static boolean gone(JTree tree, Col c) {
        return c == Col.EXCEL && tree != null && Boolean.FALSE.equals(tree.getClientProperty(LIST_KEY));
    }

    static Fit fit(JTree tree, Theme th) {
        boolean fits = tree instanceof themythofcrawl.ui.kit.ThemedTree t && t.fits() && tree.getWidth() > 0;
        int room = fits ? tree.getWidth() : 0;
        int deep = fits && tree.getClientProperty(DEEP_KEY) instanceof Integer n ? n : 0;
        int gen = generation();
        int unit = th.scaled(100);
        Object was = tree == null ? null : tree.getClientProperty(FIT_KEY);
        if (was instanceof Fit f && f.room == room && f.gen == gen && f.deep == deep && f.unit == unit && f.list != gone(tree, Col.EXCEL)) {
            return f;
        }
        int[] wide = new int[COLS.length];
        for (int i = 0; i < wide.length; i++) {
            wide[i] = gone(tree, COLS[i]) ? 0 : th.scaled(width(COLS[i]));
        }
        if (room > 0) {
            // the dot and a number of four digits, however deep the API lies
            share(wide, room, deep == 0 ? 0 : nodeX(tree, deep) + th.scaled(50), unit);
        }
        Fit f = new Fit(room, gen, deep, unit, !gone(tree, Col.EXCEL), wide);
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
        for (int round = 0; round <= DOWN_TO.length; round++) {
            for (int i = 0; i < GIVES.length && over < 0; i++) {
                int c = GIVES[i].ordinal();
                int least = (round < DOWN_TO.length ? DOWN_TO[round][i] : GIVES[i].minWidth) * unit / 100;
                int gives = Math.min(-over, wide[c] - (c == tree ? Math.max(least, first) : least));   // a column that is not there has nothing to give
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
            if (wide[i] == 0) {
                continue;          // not shown now, it keeps the width it had
            }
            int w = Math.max(COLS[i].minWidth, (int) Math.round(wide[i] * 100.0 / unit));
            changed |= WIDTHS[i] != w;
            WIDTHS[i] = w;
        }
        if (changed) {
            GENERATION.incrementAndGet();
        }
    }

    /** Absolute x of the renderer of a node at {@code level} (= TreeNode#getLevel): the tree itself says it, for the rows and for this. */
    public static int nodeX(JTree tree, int level) {
        return tree instanceof themythofcrawl.ui.kit.ThemedTree t ? t.nodeX(level) : 0;
    }

    /** Forces the tree to recompute row widths after a column change. */
    public static void refresh(JTree tree) {
        if (tree instanceof themythofcrawl.ui.kit.ThemedTree t) {
            t.remeasure();
        }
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
                if (c != Col.VERDICT && f.width(c) > 0 && Math.abs(x - f.end(c)) <= grab) {
                    return c;
                }
            }
            return null;
        }

        @Override
        public Dimension getPreferredSize() {
            return new Dimension(1, Theme.current().scaled(28));     // the view makes it as wide as the tree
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
                g2.setFont(th.boldFont);
                FontMetrics fm = g2.getFontMetrics();
                int ty = (h - fm.getHeight()) / 2 + fm.getAscent();
                int pad = th.scaled(PAD);
                Fit f = fit(tree, th);
                for (Col c : COLS) {
                    int x = f.start(c);
                    int cw = f.width(c);
                    if (cw <= 0) {
                        continue;
                    }
                    String name = themythofcrawl.ui.kit.BarButton.clip(c.title, fm, cw - pad * 2);
                    g2.setColor(th.muted);
                    // numbers end at the right edge of their column, and so does its name
                    g2.drawString(name, c == Col.TREE || c == Col.LENGTH ? x + cw - pad - fm.stringWidth(name) : x + pad, ty);
                    if (c != Col.VERDICT) {
                        g2.setColor(th.grid);
                        g2.drawLine(x + cw - 1, th.scaled(6), x + cw - 1, h - th.scaled(7));
                    }
                }
            } finally {
                g2.dispose();
            }
        }
    }
}
