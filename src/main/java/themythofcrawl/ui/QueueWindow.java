package themythofcrawl.ui;

import java.awt.Dimension;
import java.awt.event.WindowAdapter;
import java.awt.event.WindowEvent;

import javax.swing.JComponent;
import javax.swing.JDialog;
import javax.swing.KeyStroke;

import themythofcrawl.core.ProxyInterceptQueue.PendingRequest;
import themythofcrawl.core.ProxyInterceptQueue.ResolutionKind;
import themythofcrawl.core.Text;
import themythofcrawl.ui.theme.Theme;

/** V_16.22: the window of {@link QueuePane}: one for each main window. It lies beside the browser, so it can stay on top and comes by itself when that is wanted. EDT. */
final class QueueWindow {
    private static final String PIN = "tmoc.ui.queue.pin", NAME = "hang-cho";

    private final MainPanel ui;
    private JDialog dialog;
    /** Not private for tests: they have no screen for the window. */
    QueuePane pane;
    /** The last request that was seen: only one after it opens the window. */
    private long last;

    QueueWindow(MainPanel ui) {
        this.ui = ui;
        ui.engine.proxyQueue().setAutoOpenWindow(auto());
    }

    /** The queue or the rules changed. */
    void changed() {
        long newest = ui.engine.proxyQueue().pending().stream().mapToLong(PendingRequest::id).max().orElse(0);
        boolean more = newest > last;
        last = Math.max(last, newest);
        if (pane != null) {
            pane.refresh();
        } else if (more && ui.engine.proxyQueue().isAutoOpenWindow() && !java.awt.GraphicsEnvironment.isHeadless()) {
            show(false);
        }
    }

    /** It opens by itself when a request waits. */
    boolean auto() {
        return "on".equals(ui.uiPrefs.get(QueuePane.AUTO));
    }

    void auto(boolean on) {
        ui.uiPrefs.set(QueuePane.AUTO, on ? "on" : "off");
        ui.engine.proxyQueue().setAutoOpenWindow(on);
        if (pane != null) {
            pane.auto.setOn(on, false);
        }
        ui.settings.load();
    }

    void keepTyped() {
        if (pane != null) {
            pane.keepTyped();
        }
    }

    boolean open() {
        return pane != null;
    }

    void show() {
        show(true);
    }

    /** @param asked the user wants it now; false: it comes by itself and leaves the keyboard where it is */
    private void show(boolean asked) {
        if (dialog != null) {
            pane.refresh();
            dialog.toFront();
            pane.list.requestFocus();
            return;
        }
        JDialog d = new JDialog(Ui.ownerWindow(ui.root()), "Hàng chờ: " + Text.EXT_NAME, JDialog.ModalityType.MODELESS);
        d.setDefaultCloseOperation(JDialog.DISPOSE_ON_CLOSE);
        QueuePane p = new QueuePane(ui, on -> {
            top(d, on);
            ui.uiPrefs.set(PIN, on ? "on" : "off");
        });
        boolean pinned = "on".equals(ui.uiPrefs.get(PIN));
        p.pinned(pinned);
        top(d, pinned);
        d.setContentPane(p.panel);
        d.getRootPane().registerKeyboardAction(Ui.safe(e -> p.does(ResolutionKind.FORWARD)), KeyStroke.getKeyStroke("ctrl ENTER"), JComponent.WHEN_IN_FOCUSED_WINDOW);
        d.getRootPane().registerKeyboardAction(Ui.safe(e -> p.find.focusField()), KeyStroke.getKeyStroke("ctrl F"), JComponent.WHEN_IN_FOCUSED_WINDOW);
        d.setFocusTraversalPolicy(new javax.swing.LayoutFocusTraversalPolicy() {
            private static final long serialVersionUID = 1L;

            @Override
            public java.awt.Component getInitialComponent(java.awt.Window w) {
                return p.list;                                      // not the filter: what is typed there hides requests
            }
        });
        d.addWindowListener(new WindowAdapter() {
            @Override
            public void windowClosed(WindowEvent e) {
                p.running(false);
                if (dialog == d) {
                    dialog = null;
                    pane = null;
                }
            }
        });
        Theme t = Theme.current();
        d.setMinimumSize(new Dimension(t.scaled(820), t.scaled(440)));
        d.setSize(t.scaled(1180), t.scaled(640));
        d.setLocationRelativeTo(d.getOwner());
        d.setAutoRequestFocus(asked);
        Theme.track(d);
        Ui.fastScroll(d.getContentPane());
        dialog = d;
        pane = p;
        p.running(true);
        WindowHabits.show(d, NAME);
        d.setAutoRequestFocus(true);
    }

    private static void top(JDialog d, boolean on) {
        try {
            d.setAlwaysOnTop(on);
        } catch (SecurityException x) {
            // the desktop does not allow it: the window stays an ordinary one
        }
    }

    void close() {
        if (dialog != null) {
            dialog.dispose();
        }
    }

    /** For tests and pictures. */
    JDialog dialog() {
        return dialog;
    }
}
