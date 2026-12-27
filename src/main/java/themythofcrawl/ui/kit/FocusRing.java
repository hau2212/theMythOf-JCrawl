package themythofcrawl.ui.kit;

import java.awt.Component;
import java.awt.Dialog;
import java.awt.event.FocusEvent;
import java.awt.event.FocusListener;

import javax.swing.JComponent;
import javax.swing.SwingUtilities;

/**
 * V_16.23: whether a button says that the keyboard is on it: when it was reached with the keyboard (Tab), and always in a dialog, where
 * Enter and Space decide something. Not when it was clicked, and not when the window opens and its first button happens to get the focus.
 */
public final class FocusRing implements FocusListener {
    private static final String KEY = "jcrawl.focus.keys";
    private static final FocusRing LISTENER = new FocusRing();

    private FocusRing() {
    }

    static void on(JComponent c) {
        c.addFocusListener(LISTENER);
    }

    public static boolean shows(JComponent c) {
        return c.isFocusOwner() && (Boolean.TRUE.equals(c.getClientProperty(KEY)) || SwingUtilities.getWindowAncestor(c) instanceof Dialog);
    }

    @Override
    public void focusGained(FocusEvent e) {
        FocusEvent.Cause why = e.getCause();
        if (why == FocusEvent.Cause.ACTIVATION) {
            return;                                 // the window came back: as it was
        }
        ((JComponent) e.getComponent()).putClientProperty(KEY, why == FocusEvent.Cause.TRAVERSAL || why == FocusEvent.Cause.TRAVERSAL_FORWARD
                || why == FocusEvent.Cause.TRAVERSAL_BACKWARD || why == FocusEvent.Cause.TRAVERSAL_UP || why == FocusEvent.Cause.TRAVERSAL_DOWN);
        e.getComponent().repaint();
    }

    @Override
    public void focusLost(FocusEvent e) {
        Component c = e.getComponent();
        if (!e.isTemporary()) {
            ((JComponent) c).putClientProperty(KEY, null);
        }
        c.repaint();
    }
}
