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
    }

    private RowDecorator rowDecorator;

    public void setRowDecorator(RowDecorator d) {
        this.rowDecorator = d;
        repaint();
    }

    public RowDecorator rowDecorator() {
        return rowDecorator;
    }

    @Override
    protected void paintComponent(Graphics g) {
        RowDecorator d = rowDecorator;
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
        putClientProperty("JTree.paintLines", Boolean.TRUE);
        putClientProperty("JTree.wideSelection", Boolean.FALSE);
        putClientProperty("JTree.lineStyle", "Angled");
    }

    public static boolean isExtensionRenderer(Object r) {
        if (r == null) {
            return false;
        }
        return r instanceof ExtensionRenderer || r.getClass().getPackageName().startsWith("themythofcrawl.");
    }

    public final TreeCellRenderer extensionRenderer() {
        return extensionRenderer;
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

    @Override
    public void setRowHeight(int rowHeight) {
        if (ready) {
            this.desiredRowHeight = rowHeight;
        }
        super.setRowHeight(rowHeight);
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
            if (desiredRowHeight > 0) {
                super.setRowHeight(desiredRowHeight);
            }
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
