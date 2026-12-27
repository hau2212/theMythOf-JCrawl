package themythofcrawl.ui.kit;

import java.awt.Component;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.Rectangle;

import javax.swing.JComponent;
import javax.swing.JTree;
import javax.swing.SwingUtilities;
import javax.swing.tree.TreeCellRenderer;
import javax.swing.tree.TreeModel;
import javax.swing.tree.TreePath;

/**
 * {@link JTree} that retains the extension's cell renderer, row height and interaction settings when
 * Burp (or a Swing Look &amp; Feel pass such as {@code applyThemeToComponent} / {@code updateUI})
 * attempts to replace them with a default renderer.
 *
 * <p>V_16.23: a tree with {@link Lanes} has one source for where its rows are: {@link #nodeX} and the renderer. It keeps a
 * UI delegate of its own ({@link LaneUI}); another delegate, row height or indentation put on it from outside changes nothing.
 * Before that, a fixed row height set by Burp's theme left the lanes where they were and cut the rows (V_16.15 to V_16.22).
 */
public class ThemedTree extends JTree {
    /** Marker interface for custom tree/table renderers owned by this extension. */
    public interface ExtensionRenderer {
    }

    /**
     * V_12.8: paints behind the rows (full tree width, under the indentation and the cells), e.g. branch colours.
     * Called for the visible rows only, on the EDT, before the tree paints its lines and cells.
     */
    public interface RowDecorator {
        void paintRow(Graphics2D g, ThemedTree tree, int row, TreePath path, Rectangle rowBounds);

        /** V_16.21: how wide the cell of a row may be drawn; less than it wants when something stands at the right edge of the row. */
        default int room(ThemedTree tree, TreePath path, Rectangle rowBounds) {
            return rowBounds.width;
        }

        /** Called once before the visible rows of a paint. */
        default void beginPaint(ThemedTree tree) {
        }
    }

    /**
     * V_16.15: the measures of a tree that lays its rows out itself. Pixels, already scaled.
     *
     * @param first       x of the cells of the root and of the first level
     * @param step        how far each level is pushed in after that
     * @param arrowToCell the middle of the arrow is so far before the cell
     * @param arrowWidth  the area where a click opens or closes a row
     * @param flat        so many levels below the first one are not pushed in
     */
    public record Lanes(int first, int step, int arrowToCell, int arrowWidth, int flat) {
        int x(int level) {
            return first + step * Math.max(0, level - 1 - flat);
        }
    }

    private java.util.function.Supplier<Lanes> lanes;
    private javax.swing.CellRendererPane cells;
    private static final int MOST_WIDE = 900;
    private boolean fits;

    /**
     * Turns this on. The tree then paints its rows itself (decoration, then the cells), so a theme's lines, arrows and
     * selection can never sit on top of them; rows may differ in height (the renderer says how tall).
     */
    public void setLanes(java.util.function.Supplier<Lanes> measures) {
        lanes = measures;
        setUI(new LaneUI());
        if (cells == null) {
            cells = new javax.swing.CellRendererPane();
            add(cells);
            addMouseListener(new WideRows());
            // the theme repaints only the cell of a row that changed; the band of a picked row is as wide as the tree
            addTreeSelectionListener(e -> {
                TreePath[] changed = e.getPaths();
                if (changed.length > 40) {
                    repaint();
                    return;
                }
                for (TreePath p : changed) {
                    repaintRow(p);
                }
            });
            addPropertyChangeListener("dropLocation", e -> repaint());
        }
        putClientProperty("JTree.paintLines", Boolean.FALSE);
        putClientProperty("JTree.lineStyle", "None");
        super.setRowHeight(0);
        applyLanes();
    }

    /** V_16.21: never wider than what is seen of it: nothing to scroll sideways, long names are cut. */
    public void setFits(boolean on) {
        fits = on;
        revalidate();
    }

    public boolean fits() {
        return fits;
    }

    /** Its rows reach to the right edge wherever that is: they say nothing about how wide it wants to be. */
    @Override
    public java.awt.Dimension getPreferredSize() {
        java.awt.Dimension d = super.getPreferredSize();
        return fits && !isPreferredSizeSet() && d.width > MOST_WIDE ? new java.awt.Dimension(MOST_WIDE, d.height) : d;
    }

    @Override
    public boolean getScrollableTracksViewportWidth() {
        return fits || super.getScrollableTracksViewportWidth();
    }

    private void applyLanes() {
        if (ui instanceof LaneUI u) {
            u.measure();
        }
    }

    /**
     * x of the cell of a node at {@code level} ({@code TreeNode#getLevel}): what the rows are laid out with, and what everything that
     * is painted beside or behind them must ask.
     */
    public int nodeX(int level) {
        java.awt.Insets in = getInsets();
        int left = in == null ? 0 : in.left;
        if (lanes != null) {
            return left + lanes.get().x(level);
        }
        int offset = isRootVisible() ? getShowsRootHandles() ? 1 : 0 : getShowsRootHandles() ? 0 : -1;
        return left + (ui instanceof javax.swing.plaf.basic.BasicTreeUI b ? b.getLeftChildIndent() + b.getRightChildIndent() : 20) * (level + offset);
    }

    /** With lanes the delegate is always the extension's own: a theme changes colours, never where the rows are. */
    @Override
    public void setUI(javax.swing.plaf.TreeUI other) {
        super.setUI(lanes == null || other == null || other instanceof LaneUI ? other : new LaneUI());
    }

    /**
     * Lays the rows out by {@link Lanes} and by the sizes the renderer gives. What a theme sets on a delegate (indentation, icons,
     * row height) has no effect here, whoever sets it and whenever.
     */
    private final class LaneUI extends javax.swing.plaf.basic.BasicTreeUI {
        /** Every row is asked for its size again. */
        void measure() {
            if (treeState != null) {
                treeState.invalidateSizes();
                updateSize();
            }
        }

        @Override
        protected int getRowX(int row, int depth) {
            java.awt.Insets in = ThemedTree.this.getInsets();
            return nodeX(depth) - (in == null ? 0 : in.left);
        }

        @Override
        public int getLeftChildIndent() {
            return Math.max(0, lanes.get().step() - lanes.get().arrowToCell());
        }

        @Override
        public int getRightChildIndent() {
            return lanes.get().arrowToCell();
        }

        @Override
        public javax.swing.Icon getExpandedIcon() {
            // never painted; its width is the area where a click opens or closes a branch
            return new HitArea(lanes.get().arrowWidth());
        }

        @Override
        public javax.swing.Icon getCollapsedIcon() {
            return getExpandedIcon();
        }

        @Override
        protected void setRowHeight(int height) {
            super.setRowHeight(0);
        }

        @Override
        protected int getRowHeight() {
            return 0;
        }

        @Override
        protected void setLargeModel(boolean large) {
            super.setLargeModel(false);
        }

        @Override
        protected boolean isLargeModel() {
            return false;
        }
    }

    /** Asks every row for its size again (a column was resized, the spacing or the text size changed). */
    public void remeasure() {
        if (lanes != null) {
            applyLanes();
        } else if (getRowHeight() > 0) {
            int h = getRowHeight();
            super.setRowHeight(h + 1);
            super.setRowHeight(h);
        }
        revalidate();
        repaint();
    }

    public void repaintRow(TreePath p) {
        Rectangle b = p == null ? null : getPathBounds(p);
        if (b != null) {
            repaint(0, b.y, getWidth(), b.height);
        }
    }

    private record HitArea(int width) implements javax.swing.Icon {
        @Override
        public void paintIcon(Component c, Graphics g, int x, int y) {
            // painted by the row decorator
        }

        @Override
        public int getIconWidth() {
            return width;
        }

        @Override
        public int getIconHeight() {
            return width;
        }
    }

    /** The whole width of a row can be clicked, like the band that shows it is picked; the theme only takes clicks on the cell. */
    private final class WideRows extends java.awt.event.MouseAdapter {
        @Override
        public void mousePressed(java.awt.event.MouseEvent e) {
            if (e.isConsumed() || !SwingUtilities.isLeftMouseButton(e) || !isEnabled()) {
                return;
            }
            int row = outsideCell(e);
            if (row < 0) {
                return;
            }
            requestFocusInWindow();
            TreePath path = getPathForRow(row);
            int lead = getLeadSelectionRow();
            if (e.isShiftDown() && lead >= 0 && getSelectionModel().getSelectionMode()
                    != javax.swing.tree.TreeSelectionModel.SINGLE_TREE_SELECTION) {
                TreePath anchor = getAnchorSelectionPath();
                int from = anchor == null ? lead : getRowForPath(anchor);
                setSelectionInterval(from < 0 ? lead : from, row);
                if (anchor != null) {
                    setAnchorSelectionPath(anchor);
                }
                setLeadSelectionPath(path);
            } else if (e.isControlDown() || e.isMetaDown()) {
                if (isPathSelected(path)) {
                    removeSelectionPath(path);
                } else {
                    addSelectionPath(path);
                }
            } else {
                setSelectionPath(path);
                if (e.getClickCount() == getToggleClickCount() && getModel() != null
                        && !getModel().isLeaf(path.getLastPathComponent())) {
                    if (isExpanded(path)) {
                        collapsePath(path);
                    } else {
                        expandPath(path);
                    }
                }
            }
        }

        /** The row under the mouse when the click is on neither its cell nor its arrow; -1 otherwise. */
        private int outsideCell(java.awt.event.MouseEvent e) {
            int row = getClosestRowForLocation(e.getX(), e.getY());
            Rectangle b = row < 0 ? null : getRowBounds(row);
            if (b == null || e.getY() < b.y || e.getY() >= b.y + b.height
                    || e.getX() >= b.x && e.getX() < b.x + b.width) {
                return -1;
            }
            Lanes l = lanes.get();
            int arrow = b.x - l.arrowToCell() + 1;
            boolean onArrow = Math.abs(e.getX() - arrow) <= l.arrowWidth() / 2 + 1;
            return onArrow && !getModel().isLeaf(getPathForRow(row).getLastPathComponent()) ? -1 : row;
        }
    }

    /** Picking a row never scrolls the tree sideways (the branch names would slide out of view). */
    @Override
    public void scrollRectToVisible(Rectangle r) {
        if (lanes != null && r != null) {
            Rectangle seen = getVisibleRect();
            super.scrollRectToVisible(new Rectangle(seen.x, r.y, Math.max(1, Math.min(seen.width, r.width)), r.height));
            return;
        }
        super.scrollRectToVisible(r);
    }

    private void paintLaneRows(Graphics2D g2) {
        if (isOpaque()) {
            g2.setColor(getBackground());
            g2.fillRect(0, 0, getWidth(), getHeight());
        }
        Rectangle clip = g2.getClipBounds() != null ? g2.getClipBounds() : new Rectangle(0, 0, getWidth(), getHeight());
        int first = getClosestRowForLocation(0, clip.y);
        if (first < 0) {
            return;
        }
        RowDecorator d = rowDecorator;
        if (d != null) {
            d.beginPaint(this);
        }
        JTree.DropLocation drop = getDropLocation();
        int leadRow = isFocusOwner() ? getLeadSelectionRow() : -1;
        for (int r = first, n = getRowCount(); r < n; r++) {
            Rectangle b = getRowBounds(r);
            TreePath p = getPathForRow(r);
            if (b == null || p == null) {
                continue;
            }
            if (b.y >= clip.y + clip.height) {
                break;
            }
            if (d != null) {
                try {
                    d.paintRow(g2, this, r, p, b);
                } catch (RuntimeException ignored) {
                    // decoration must never break the tree
                }
            }
            TreeCellRenderer cr = getCellRenderer();
            if (cr != null) {
                Object node = p.getLastPathComponent();
                boolean on = isRowSelected(r) || drop != null && drop.getChildIndex() == -1 && p.equals(drop.getPath());
                Component c = cr.getTreeCellRendererComponent(this, node, on, isExpanded(r), getModel().isLeaf(node), r, r == leadRow);
                cells.paintComponent(g2, c, this, b.x, b.y, d == null ? b.width : Math.max(0, d.room(this, p, b)), b.height, true);
            }
        }
        cells.removeAll();
    }

    private RowDecorator rowDecorator;

    public void setRowDecorator(RowDecorator d) {
        this.rowDecorator = d;
        repaint();
    }

    @Override
    protected void paintComponent(Graphics g) {
        RowDecorator d = rowDecorator;
        if (lanes != null) {
            Graphics2D g2 = (Graphics2D) g.create();
            try {
                paintLaneRows(g2);
            } finally {
                g2.dispose();
            }
            return;
        }
        if (d == null || ui == null) {
            super.paintComponent(g);
            return;
        }
        Graphics2D g2 = (Graphics2D) g.create();
        try {
            if (isOpaque()) {
                g2.setColor(getBackground());
                g2.fillRect(0, 0, getWidth(), getHeight());
            }
            Rectangle clip = g2.getClipBounds() != null ? g2.getClipBounds() : new Rectangle(0, 0, getWidth(), getHeight());
            int first = getClosestRowForLocation(0, clip.y);
            int last = getClosestRowForLocation(0, clip.y + clip.height);
            if (first >= 0 && last >= first) {
                for (int r = first; r <= last; r++) {
                    Rectangle b = getRowBounds(r);
                    TreePath p = getPathForRow(r);
                    if (b != null && p != null) {
                        try {
                            d.paintRow(g2, this, r, p, b);
                        } catch (RuntimeException ignored) {
                            // decoration must never break the tree
                        }
                    }
                }
            }
            // the tree itself without its own background fill (that would hide the decoration)
            ui.paint(g2, this);
        } finally {
            g2.dispose();
        }
    }

    private final boolean ready;
    private TreeCellRenderer extensionRenderer;
    private int desiredRowHeight = -1;
    private boolean hasDesiredLargeModel;
    private boolean desiredLargeModel;
    private int desiredToggleClickCount = -1;
    private boolean updatingUi;

    public ThemedTree() {
        super();
        ready = true;
        applyTreeClientProperties();
    }

    public ThemedTree(TreeModel model) {
        super(model);
        ready = true;
        applyTreeClientProperties();
    }

    public ThemedTree(TreeModel model, TreeCellRenderer renderer) {
        super(model);
        ready = true;
        applyTreeClientProperties();
        if (renderer != null) {
            setCellRenderer(renderer);
        }
    }

    private void applyTreeClientProperties() {
        boolean lines = lanes == null;
        putClientProperty("JTree.paintLines", lines);
        putClientProperty("JTree.wideSelection", Boolean.FALSE);
        putClientProperty("JTree.lineStyle", lines ? "Angled" : "None");
    }

    public static boolean isExtensionRenderer(Object r) {
        if (r == null) {
            return false;
        }
        return r instanceof ExtensionRenderer || r.getClass().getPackageName().startsWith("themythofcrawl.");
    }

    @Override
    public void setCellRenderer(TreeCellRenderer x) {
        if (!ready) {
            super.setCellRenderer(x);
            return;
        }
        if (isExtensionRenderer(x)) {
            this.extensionRenderer = x;
            super.setCellRenderer(x);
        } else if (this.extensionRenderer != null) {
            super.setCellRenderer(this.extensionRenderer);
        } else {
            super.setCellRenderer(x);
        }
    }

    /** The height of the rows of a tree without lanes. {@link #setRowHeight} is what a theme calls: it is ignored once this is set. */
    public void rowHeight(int height) {
        desiredRowHeight = height;
        super.setRowHeight(lanes == null ? height : 0);
    }

    @Override
    public void setRowHeight(int rowHeight) {
        if (!ready || lanes == null && desiredRowHeight < 0) {
            super.setRowHeight(rowHeight);
        }
    }

    @Override
    public void setLargeModel(boolean newValue) {
        if (ready) {
            this.hasDesiredLargeModel = true;
            this.desiredLargeModel = newValue;
        }
        super.setLargeModel(newValue);
    }

    @Override
    public void setToggleClickCount(int clickCount) {
        if (ready) {
            this.desiredToggleClickCount = clickCount;
        }
        super.setToggleClickCount(clickCount);
    }

    @Override
    public void addNotify() {
        super.addNotify();
        KeepRow.on(this, () -> {
            int r = getLeadSelectionRow();
            return r >= 0 && isRowSelected(r) ? getRowBounds(r) : null;
        });
    }

    @Override
    public void updateUI() {
        super.updateUI();
        if (!ready || updatingUi) {
            return;
        }
        updatingUi = true;
        try {
            applyTreeClientProperties();
            if (extensionRenderer != null) {
                if (extensionRenderer instanceof JComponent jc) {
                    jc.updateUI();
                } else if (extensionRenderer instanceof Component comp) {
                    SwingUtilities.updateComponentTreeUI(comp);
                }
                super.setCellRenderer(extensionRenderer);
            }
            if (desiredRowHeight > 0 || lanes != null) {
                super.setRowHeight(lanes != null ? 0 : desiredRowHeight);
            }
            applyLanes();
            if (hasDesiredLargeModel) {
                super.setLargeModel(desiredLargeModel);
            }
            if (desiredToggleClickCount >= 0) {
                super.setToggleClickCount(desiredToggleClickCount);
            }
        } finally {
            updatingUi = false;
        }
    }
}
