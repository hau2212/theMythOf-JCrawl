package themythofcrawl.ui;

import java.awt.KeyEventDispatcher;
import java.awt.KeyboardFocusManager;
import java.awt.event.KeyEvent;

import javax.swing.Timer;

/**
 * V_16.15: one press of Enter does one thing. What the Enter of the search opens (a list, a question with a button) does not get
 * the same press again while the key is held down: every further Enter is dropped until the key has been quiet for a moment.
 */
final class OneEnter implements KeyEventDispatcher {
    static final int QUIET_MS = 400;
    private static OneEnter now;

    private final Timer quiet = new Timer(QUIET_MS, e -> stop());

    private OneEnter() {
        quiet.setRepeats(false);
    }

    /** On the EDT, right when Enter was pressed. */
    static void taken() {
        if (now == null) {
            now = new OneEnter();
            KeyboardFocusManager.getCurrentKeyboardFocusManager().addKeyEventDispatcher(now);
        }
        now.quiet.restart();
    }

    static void stop() {
        if (now != null) {
            now.quiet.stop();
            KeyboardFocusManager.getCurrentKeyboardFocusManager().removeKeyEventDispatcher(now);
            now = null;
        }
    }

    static boolean waiting() {
        return now != null;
    }

    @Override
    public boolean dispatchKeyEvent(KeyEvent e) {
        boolean enter = e.getKeyCode() == KeyEvent.VK_ENTER || e.getID() == KeyEvent.KEY_TYPED && (e.getKeyChar() == '\n' || e.getKeyChar() == '\r');
        if (enter) {
            quiet.restart();
        }
        return enter;
    }
}
