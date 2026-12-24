package themythofcrawl.ui;

import java.awt.Component;
import java.awt.Container;
import java.awt.Dimension;
import java.awt.GraphicsConfiguration;
import java.awt.Insets;
import java.awt.Rectangle;
import java.awt.Toolkit;
import java.awt.event.FocusAdapter;
import java.awt.event.FocusEvent;
import java.awt.event.HierarchyEvent;
import java.awt.event.KeyEvent;
import java.awt.event.WindowAdapter;
import java.awt.event.WindowEvent;
import java.lang.ref.WeakReference;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.BiConsumer;
import java.util.function.Function;
import java.util.function.Supplier;

import javax.swing.JButton;
import javax.swing.JComponent;
import javax.swing.JDialog;
import javax.swing.JPasswordField;
import javax.swing.JRootPane;
import javax.swing.KeyStroke;
import javax.swing.text.JTextComponent;

import themythofcrawl.ui.theme.Theme;

/**
 * V_16.17: what every window of JCrawl does, whoever drew it. Esc closes it, Enter presses the one main button unless that sends
 * or deletes, the first field is ready to type in, it stays inside the screen and comes back in the size the user gave it. EDT.
 */
final class WindowHabits {
    /** Of a filled button: the {@code Function<Theme, Theme.Token>} of its colour. */
    static final String FILLED = "tmoc.filled";
    private static final String PREF = "tmoc.window.";

    private static Function<String, String> get = k -> null;
    private static BiConsumer<String, String> set = (k, v) -> { };

    /** So that unloading the extension leaves no window behind. */
    private static final List<WeakReference<JDialog>> OPEN = new ArrayList<>();

    private WindowHabits() {
    }

    static void closeAll() {
        for (WeakReference<JDialog> x : List.copyOf(OPEN)) {
            JDialog d = x.get();
            if (d != null && d.isDisplayable()) {
                d.dispose();
            }
        }
        OPEN.clear();
        DRAFTS.clear();
    }

    static void sizes(Function<String, String> read, BiConsumer<String, String> write) {
        get = read;
        set = write;
    }

    /** A window by its title: the first words, no numbers. */
    static String name(String title) {
        String[] w = Commands.fold(title).split("[^a-z]+");
        return String.join("-", java.util.Arrays.asList(w).subList(0, Math.min(4, w.length)));
    }

    /** Opens it. {@code name} is what its size is kept under, null = it keeps its size itself. */
    static void show(JDialog d, String name) {
        on(d, name);
        d.setVisible(true);
    }

    static void on(JDialog d, String name) {
        JRootPane r = d.getRootPane();
        OPEN.removeIf(x -> x.get() == null || x.get() == d);
        OPEN.add(new WeakReference<>(d));
        KeyStroke esc = KeyStroke.getKeyStroke(KeyEvent.VK_ESCAPE, 0);
        if (r.getActionForKeyStroke(esc) == null && r.getInputMap(JComponent.WHEN_IN_FOCUSED_WINDOW).get(esc) == null) {
            r.registerKeyboardAction(e -> d.dispatchEvent(new WindowEvent(d, WindowEvent.WINDOW_CLOSING)), esc, JComponent.WHEN_IN_FOCUSED_WINDOW);
        }
        if (d.getDefaultCloseOperation() == JDialog.HIDE_ON_CLOSE && d.getWindowListeners().length == 0) {
            d.setDefaultCloseOperation(JDialog.DISPOSE_ON_CLOSE);
        }
        Rectangle screen = screen(d.getOwner() != null && d.getOwner().isShowing() ? d.getOwner() : d);
        Dimension mine = name == null ? null : kept(name), now = d.getSize();
        Dimension want = within(mine == null ? now : mine, screen);
        Dimension least = d.getMinimumSize();
        if (d.isMinimumSizeSet() && (least.width > screen.width || least.height > screen.height)) {
            d.setMinimumSize(within(least, screen));
        }
        if (!want.equals(now)) {
            d.setSize(want);
            d.setLocationRelativeTo(d.getOwner());
        }
        if (r.getDefaultButton() == null) {
            JButton main = main(d.getContentPane());
            if (main != null) {
                r.setDefaultButton(main);
            }
        }
        Dimension[] given = {null};
        d.addWindowListener(new WindowAdapter() {
            @Override
            public void windowOpened(WindowEvent e) {
                given[0] = d.getSize();                      // what the desktop made of it is not the user's wish
                Component f = DialogFrame.firstField(d.getContentPane());
                if (f != null && !(d.getFocusOwner() instanceof JTextComponent)) {
                    f.requestFocusInWindow();
                }
            }
        });
        if (name != null) {
            r.addHierarchyListener(e -> {
                if ((e.getChangeFlags() & HierarchyEvent.SHOWING_CHANGED) == 0) {
                    return;
                }
                if (d.isShowing()) {
                    given[0] = d.getSize();
                } else if (given[0] != null && !given[0].equals(d.getSize())) {
                    keep(name, d.getSize());                 // the user made it so
                    given[0] = null;
                }
            });
        }
    }

    // ------------------------------------------------------------------ Enter
    /** The one filled button that does not send, write or delete; null when there is none or more than one. */
    static JButton main(Container in) {
        List<JButton> found = new ArrayList<>();
        collect(in, found);
        return found.size() == 1 ? found.get(0) : null;
    }

    private static void collect(Container in, List<JButton> out) {
        for (Component c : in.getComponents()) {
            if (c instanceof JButton b && b.isVisible() && b.getClientProperty(FILLED) instanceof Function<?, ?> f) {
                @SuppressWarnings("unchecked")
                Theme.Token t = ((Function<Theme, Theme.Token>) f).apply(Theme.current());
                if (t == Theme.current().accent && !sends(b.getText())) {
                    out.add(b);
                }
            } else if (c instanceof Container k) {
                collect(k, out);
            }
        }
    }

    /** The label names something that can not be taken back, wherever in it: "Lưu và gửi" as well. "Chưa ghi" does nothing. */
    static boolean sends(String label) {
        String s = " " + Commands.fold(label).replace("...", "") + " ";
        if (s.startsWith(" chua ") || s.startsWith(" khong ")) {
            return false;
        }
        for (String w : new String[] {"gui", "day", "xoa", "ghi", "khoi phuc", "quen"}) {
            if (s.contains(" " + w + " ")) {
                return true;
            }
        }
        return false;
    }

    /** {@code b} answers Enter while it has the focus, {@code otherwise} when it has not. */
    static void follow(JButton b, Supplier<JButton> otherwise) {
        b.addFocusListener(new FocusAdapter() {
            @Override
            public void focusGained(FocusEvent e) {
                JRootPane r = b.getRootPane();
                if (r != null) {
                    r.setDefaultButton(b);
                }
            }

            @Override
            public void focusLost(FocusEvent e) {
                JRootPane r = b.getRootPane();
                if (r != null && !e.isTemporary()) {
                    r.setDefaultButton(otherwise.get());
                }
            }
        });
    }

    // ------------------------------------------------------------------ size
    static Rectangle screen(Component near) {
        GraphicsConfiguration g = near.getGraphicsConfiguration();
        if (g == null) {
            return new Rectangle(0, 0, 1366, 728);
        }
        Insets i = Toolkit.getDefaultToolkit().getScreenInsets(g);
        Rectangle r = g.getBounds();
        return new Rectangle(r.x, r.y, r.width - i.left - i.right - 40, r.height - i.top - i.bottom - 40);
    }

    static Dimension within(Dimension d, Rectangle screen) {
        return new Dimension(Math.min(d.width, screen.width), Math.min(d.height, screen.height));
    }

    /** What the user made of it last time, or null. */
    static Dimension kept(String name) {
        String s = get.apply(PREF + name);
        String[] p = s == null ? new String[0] : s.split("x");
        try {
            Dimension d = p.length == 2 ? new Dimension(Integer.parseInt(p[0]), Integer.parseInt(p[1])) : null;
            return d == null || d.width < 240 || d.height < 120 ? null : d;
        } catch (NumberFormatException e) {
            return null;
        }
    }

    static void keep(String name, Dimension d) {
        set.accept(PREF + name, d.width + "x" + d.height);
    }

    // ------------------------------------------------------------------ what was typed and not saved
    private static final Map<String, String> DRAFTS = new HashMap<>();
    private static final int MOST = 50;

    /**
     * Closing the window keeps what is half typed: the next one for the same {@code key} shows it again. {@link #saved} forgets it.
     * Never for a password. Only in memory.
     *
     * @return true = the field holds a draft now, not what is stored
     */
    static boolean draft(JTextComponent c, String key) {
        if (c instanceof JPasswordField) {
            return false;
        }
        String was = c.getText(), kept = DRAFTS.get(key);
        boolean back = kept != null && !kept.equals(was);
        if (back) {
            c.setText(kept);
        }
        c.getDocument().addDocumentListener(new javax.swing.event.DocumentListener() {
            private void typed() {
                if (c.getText().equals(was)) {
                    DRAFTS.remove(key);
                } else if (DRAFTS.size() < MOST || DRAFTS.containsKey(key)) {
                    DRAFTS.put(key, c.getText());
                }
            }

            @Override
            public void insertUpdate(javax.swing.event.DocumentEvent e) {
                typed();
            }

            @Override
            public void removeUpdate(javax.swing.event.DocumentEvent e) {
                typed();
            }

            @Override
            public void changedUpdate(javax.swing.event.DocumentEvent e) {
                typed();
            }
        });
        return back;
    }

    /** It is stored, or thrown away on purpose: every draft whose key begins so is gone. */
    static void saved(String key) {
        DRAFTS.keySet().removeIf(k -> k.startsWith(key));
    }
}
