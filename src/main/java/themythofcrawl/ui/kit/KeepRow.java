package themythofcrawl.ui.kit;

import java.awt.Rectangle;
import java.util.function.Supplier;

import javax.swing.JComponent;
import javax.swing.JViewport;
import javax.swing.SwingUtilities;
import javax.swing.event.ChangeEvent;
import javax.swing.event.ChangeListener;

/**
 * V_16.23: the row that is picked stays in sight when the place of the list gets lower: the part below it opens, a bar gets a second line, a
 * notice comes. A list the user has scrolled away from the row stays where it is.
 */
final class KeepRow implements ChangeListener {
    private static final String KEY = "jcrawl.keep.row";
    private final JViewport port;
    private final JComponent view;
    private final Supplier<Rectangle> picked;
    private Rectangle seen = new Rectangle();
    private boolean coming;

    private KeepRow(JViewport port, JComponent view, Supplier<Rectangle> picked) {
        this.port = port;
        this.view = view;
        this.picked = picked;
    }

    /** @param picked where the row that is picked is, null = none */
    static void on(JComponent view, Supplier<Rectangle> picked) {
        if (!(view.getParent() instanceof JViewport port) || view.getClientProperty(KEY) == port) {
            return;
        }
        view.putClientProperty(KEY, port);
        port.addChangeListener(new KeepRow(port, view, picked));
    }

    @Override
    public void stateChanged(ChangeEvent e) {
        if (port.getView() != view) {
            return;
        }
        Rectangle now = port.getViewRect(), was = seen;
        seen = now;
        if (now.height >= was.height || now.height <= 0 || coming) {
            return;
        }
        Rectangle row = picked.get();
        if (row == null || !row.intersects(0, was.y, Integer.MAX_VALUE, was.height) || row.y >= now.y && row.y + row.height <= now.y + now.height) {
            return;
        }
        coming = true;
        SwingUtilities.invokeLater(() -> {
            coming = false;
            Rectangle r = port.getView() == view ? picked.get() : null;
            if (r != null) {
                view.scrollRectToVisible(new Rectangle(port.getViewPosition().x, r.y, 1, r.height));
            }
        });
    }
}
