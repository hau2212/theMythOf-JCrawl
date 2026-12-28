package themythofcrawl.ui.kit;

import java.awt.Component;

import javax.swing.JList;
import javax.swing.ListCellRenderer;
import javax.swing.ListModel;
import javax.swing.SwingUtilities;

/**
 * V_16.24: a {@link JList} that keeps the extension's own renderer and row height when a theme is put on it from outside.
 * Burp does that to every page it takes ({@code applyThemeToComponent}): its renderer writes {@code toString()} of the value, so the rows
 * of Hỏi đáp and Khách hàng read {@code Item[round=null, number=3]}. {@link ThemedTree} and {@link ThemedTable} do the same for theirs.
 */
public class ThemedList<E> extends JList<E> {
    private static final long serialVersionUID = 1L;

    private final boolean ready;
    private transient ListCellRenderer<? super E> own;
    private int height = -1;

    public ThemedList() {
        super();
        ready = true;
    }

    public ThemedList(ListModel<E> model) {
        super(model);
        ready = true;
    }

    public ThemedList(E[] values) {
        super(values);
        ready = true;
    }

    /** Only a renderer of the extension is taken; any other one leaves the rows as they are. */
    @Override
    public void setCellRenderer(ListCellRenderer<? super E> x) {
        if (ready && ThemedTree.isExtensionRenderer(x)) {
            own = x;
        }
        super.setCellRenderer(own == null ? x : own);
    }

    /** The height of every row in pixels, already scaled; 0 or less = each as high as its renderer says. */
    public void rowHeight(int pixels) {
        height = pixels <= 0 ? -1 : pixels;
        super.setFixedCellHeight(height);
    }

    /** Every row is asked for its size again: the list got another width, or the letters another size. */
    public void remeasure() {
        super.setFixedCellHeight(height < 0 ? 10 : -1);
        super.setFixedCellHeight(height);
        revalidate();
        repaint();
    }

    /** What a theme calls. The extension says {@link #rowHeight}. */
    @Override
    public void setFixedCellHeight(int pixels) {
        if (!ready) {
            super.setFixedCellHeight(pixels);
        }
    }

    /** Rows are as wide as the list, whatever a theme thinks. */
    @Override
    public void setFixedCellWidth(int pixels) {
        if (!ready) {
            super.setFixedCellWidth(pixels);
        }
    }

    @Override
    public void updateUI() {
        super.updateUI();
        if (ready && own != null) {
            if (own instanceof Component c) {
                SwingUtilities.updateComponentTreeUI(c);
            }
            super.setCellRenderer(own);
        }
    }
}
