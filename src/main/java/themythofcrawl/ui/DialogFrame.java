package themythofcrawl.ui;

import java.awt.BorderLayout;
import java.awt.Component;
import java.awt.Cursor;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.awt.Graphics;
import java.awt.GraphicsConfiguration;
import java.awt.GridBagConstraints;
import java.awt.GridBagLayout;
import java.awt.Insets;
import java.awt.Rectangle;
import java.awt.Toolkit;
import java.awt.event.KeyEvent;
import java.awt.event.WindowAdapter;
import java.awt.event.WindowEvent;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.function.Consumer;
import java.util.function.Function;

import javax.swing.BorderFactory;
import javax.swing.Icon;
import javax.swing.JButton;
import javax.swing.JComponent;
import javax.swing.JDialog;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.KeyStroke;
import javax.swing.Scrollable;
import javax.swing.SwingUtilities;
import javax.swing.SwingWorker;

import themythofcrawl.ui.kit.WrappedText;
import themythofcrawl.ui.theme.Theme;

/**
 * V_16.13: the frame every new dialog uses: title, content that scrolls when it is too tall, one line that says what is going
 * on, the main button at the right. Esc closes it, Enter presses the main button, slow work never blocks Burp.
 */
final class DialogFrame {
    final JDialog dialog;
    final JPanel content = new Column();
    private final MainPanel ui;
    private final WrappedText line = new WrappedText("", t -> t.baseFont, t -> t.muted, 300);
    private final JPanel leftButtons = Ui.flow(FlowLayout.LEFT);
    private final JPanel rightButtons = Ui.flow(FlowLayout.RIGHT);
    private final List<JButton> buttons = new ArrayList<>();
    private final JPanel south = new JPanel(new BorderLayout(Theme.SPACE_3, Theme.SPACE_2));
    private JButton main;
    private boolean busy;
    private Runnable onClose;

    /** The open ones, so that unloading the extension leaves no window behind. EDT. */
    private static final List<DialogFrame> OPEN = new ArrayList<>();

    static void closeFor(MainPanel ui) {
        for (DialogFrame f : List.copyOf(OPEN)) {
            if (f.ui == ui) {
                f.dialog.dispose();
                OPEN.remove(f);
            }
        }
    }

    DialogFrame(MainPanel ui, String title, String subtitle, int width) {
        this.ui = ui;
        dialog = new JDialog(Ui.ownerWindow(ui.root()), title, java.awt.Dialog.ModalityType.MODELESS);
        JPanel root = new JPanel(new BorderLayout());
        root.add(Ui.dialogHeader(title, subtitle), BorderLayout.NORTH);
        content.setBorder(BorderFactory.createEmptyBorder(Theme.SPACE_1, Theme.SPACE_4, Theme.SPACE_3, Theme.SPACE_4));
        JScrollPane sp = new JScrollPane(content, JScrollPane.VERTICAL_SCROLLBAR_AS_NEEDED, JScrollPane.HORIZONTAL_SCROLLBAR_NEVER);
        sp.setBorder(BorderFactory.createEmptyBorder());
        sp.getVerticalScrollBar().setUnitIncrement(16);
        sp.getViewport().addChangeListener(e -> grown(sp.getViewport().getExtentSize().height));
        root.add(sp, BorderLayout.CENTER);
        south.setBorder(BorderFactory.createCompoundBorder(new TopLine(),
                BorderFactory.createEmptyBorder(Theme.SPACE_2, Theme.SPACE_3, Theme.SPACE_2, Theme.SPACE_3)));
        line.setVisible(false);
        south.add(line, BorderLayout.NORTH);
        JPanel left = new JPanel(new GridBagLayout());       // a line of words stands level with the buttons
        left.setOpaque(false);
        left.add(leftButtons);
        south.add(left, BorderLayout.WEST);
        south.add(rightButtons, BorderLayout.CENTER);
        root.add(south, BorderLayout.SOUTH);
        dialog.setContentPane(root);
        root.setPreferredSize(new Dimension(Theme.current().scaled(width), 10));
        dialog.setDefaultCloseOperation(JDialog.DO_NOTHING_ON_CLOSE);
        dialog.addWindowListener(new WindowAdapter() {
            @Override
            public void windowClosing(WindowEvent e) {
                close();
            }
        });
        dialog.getRootPane().registerKeyboardAction(e -> close(), KeyStroke.getKeyStroke(KeyEvent.VK_ESCAPE, 0),
                JComponent.WHEN_IN_FOCUSED_WINDOW);
    }

    DialogFrame left(JButton... bs) {
        for (JButton b : bs) {
            buttons.add(b);
            leftButtons.add(b);
        }
        return this;
    }

    /** A line beside the buttons: how many are chosen, what the main button does to them. */
    DialogFrame beside(JComponent c) {
        leftButtons.add(c);
        return this;
    }

    /** The last one is the main button. */
    DialogFrame right(JButton... bs) {
        for (JButton b : bs) {
            buttons.add(b);
            rightButtons.add(b);
        }
        main = bs[bs.length - 1];
        dialog.getRootPane().setDefaultButton(main);
        return this;
    }

    /** Enter presses this one instead: the main button cannot be taken back. */
    DialogFrame enter(JButton b) {
        main = b;
        dialog.getRootPane().setDefaultButton(b);
        return this;
    }

    JButton closeButton(String text) {
        return Ui.secondaryBtn(text, null, this::close);
    }

    DialogFrame onClose(Runnable r) {
        onClose = r;
        return this;
    }

    /** As high as its content, never larger than the screen. */
    void show() {
        fit();
        dialog.setLocationRelativeTo(ui.root());
        OPEN.add(this);
        Component first = firstField(content);
        dialog.addWindowListener(new WindowAdapter() {
            @Override
            public void windowOpened(WindowEvent e) {
                if (first != null) {
                    first.requestFocusInWindow();
                } else {
                    focusMain();                             // not the first button of the header
                }
            }
        });
        dialog.setVisible(true);
    }

    private void focusMain() {
        for (int i = buttons.size() - 1; i >= 0 && main != null; i--) {
            JButton b = main.isEnabled() ? main : buttons.get(i);
            if (b.isEnabled()) {
                b.requestFocusInWindow();
                return;
            }
        }
    }

    private static Component firstField(java.awt.Container in) {
        for (Component c : in.getComponents()) {
            if (c instanceof javax.swing.text.JTextComponent t && t.isEditable() && t.isEnabled() && t.isFocusable()) {
                return t;
            }
            Component k = c instanceof java.awt.Container ct ? firstField(ct) : null;
            if (k != null) {
                return k;
            }
        }
        return null;
    }

    void fit() {
        JPanel root = (JPanel) dialog.getContentPane();
        int w = root.getPreferredSize().width;
        if (!dialog.isDisplayable()) {
            dialog.addNotify();                              // as pack() does: before that nothing is laid out
        }
        dialog.setSize(w, 400);
        dialog.validate();                                   // wrapped text knows its height once it has a width
        stale(content);
        dialog.validate();
        int chrome = root.getComponent(0).getPreferredSize().height + south.getPreferredSize().height;
        Insets in = dialog.getInsets();
        Rectangle screen = screen();
        int h = chrome + content.getPreferredSize().height + in.top + in.bottom + Theme.SPACE_2;
        dialog.setSize(Math.min(w + in.left + in.right, screen.width), Math.min(Math.max(h, Theme.current().scaled(200)), screen.height));
        dialog.validate();
    }

    private int need;
    private int across;

    /** V_16.16: one more row in the dialog makes it higher instead of putting a scroll bar beside it. What the user made smaller stays so. */
    private void grown(int seen) {
        int now = content.getPreferredSize().height;
        boolean more = now > need && dialog.getWidth() == across && now > seen;     // not while the user makes it narrower
        need = now;
        across = dialog.getWidth();
        if (!more || !dialog.isShowing()) {
            return;
        }
        SwingUtilities.invokeLater(() -> {
            int missing = content.getPreferredSize().height - content.getParent().getHeight();
            if (missing > 0 && dialog.isShowing()) {
                Rectangle r = screen();
                int h = Math.min(dialog.getHeight() + missing, r.height), low = r.y + r.height + 40 - h;
                dialog.setBounds(dialog.getX(), dialog.getY() > low && dialog.getY() + dialog.getHeight() <= low + h ? Math.max(r.y, low) : dialog.getY(), dialog.getWidth(), h);
                dialog.validate();
            }
        });
    }

    /** Every part works out its size again: a panel keeps the one it had before its text knew its width. */
    private static void stale(java.awt.Container in) {
        for (Component c : in.getComponents()) {
            if (c instanceof java.awt.Container k) {
                stale(k);
            }
        }
        in.invalidate();
    }

    private Rectangle screen() {
        GraphicsConfiguration g = ui.root().getGraphicsConfiguration();
        if (g == null) {
            return new Rectangle(0, 0, 1366, 728);
        }
        Insets i = Toolkit.getDefaultToolkit().getScreenInsets(g);
        Rectangle r = g.getBounds();
        return new Rectangle(r.x, r.y, r.width - i.left - i.right - 40, r.height - i.top - i.bottom - 40);
    }

    void close() {
        if (busy) {
            return;                                          // the work would go on unseen
        }
        dialog.dispose();
        OPEN.remove(this);
        if (onClose != null) {
            onClose.run();
        }
    }

    boolean busy() {
        return busy;
    }

    /** What is wrong, or what to do next, above the buttons; "" = nothing. */
    void say(String text, Function<Theme, Theme.Token> token) {
        line.setText(text);
        line.setVisible(!text.isEmpty());
        line.setForeground(token == null ? Theme.current().muted : token.apply(Theme.current()).text());
        if (dialog.isShowing()) {
            fit();
        }
    }

    void wrong(String text) {
        say(text, t -> t.danger);
    }

    /** Runs {@code work} off the EDT; the buttons wait. {@code done} on the EDT. A failure is said here and the dialog stays. */
    <T> void work(String doing, Callable<T> work, Consumer<T> done) {
        if (busy) {
            return;
        }
        busy = true;
        List<JButton> off = buttons.stream().filter(JButton::isEnabled).toList();
        off.forEach(b -> b.setEnabled(false));
        dialog.getRootPane().setCursor(Cursor.getPredefinedCursor(Cursor.WAIT_CURSOR));
        say(doing, null);
        new SwingWorker<T, Void>() {
            @Override
            protected T doInBackground() throws Exception {
                return work.call();
            }

            @Override
            protected void done() {
                busy = false;
                off.forEach(b -> b.setEnabled(true));
                dialog.getRootPane().setCursor(Cursor.getDefaultCursor());
                T v;
                try {
                    v = get();
                } catch (Exception e) {
                    wrong(message(e));
                    ui.engine.log(dialog.getTitle() + ": " + message(e), null);
                    return;
                }
                say("", null);
                done.accept(v);
                Component f = dialog.getFocusOwner();
                if (dialog.isShowing() && !(f instanceof javax.swing.text.JTextComponent)) {
                    focusMain();
                }
            }
        }.execute();
    }

    /** The sentence for the user inside whatever it was wrapped in. */
    static String message(Throwable e) {
        Throwable t = e;
        while ((t instanceof java.util.concurrent.ExecutionException || t instanceof java.io.UncheckedIOException || t instanceof IllegalStateException)
                && t.getCause() != null) {
            t = t.getCause();
        }
        if (t instanceof OutOfMemoryError) {
            return "Không đủ bộ nhớ cho Burp.";
        }
        if (t instanceof java.nio.file.NoSuchFileException) {
            return "Không thấy file " + t.getMessage() + ".";
        }
        if (t instanceof java.nio.file.AccessDeniedException) {
            return "Không có quyền đọc hoặc ghi " + t.getMessage() + ".";
        }
        return t.getMessage() == null || t.getMessage().isBlank() ? t.toString() : t.getMessage();
    }

    // ------------------------------------------------------------------ content
    void add(Component c) {
        add(c, Theme.SPACE_3);
    }

    void add(Component c, int below) {
        GridBagConstraints g = new GridBagConstraints();
        g.gridx = 0;
        g.gridy = GridBagConstraints.RELATIVE;
        g.weightx = 1;
        g.fill = GridBagConstraints.HORIZONTAL;
        g.anchor = GridBagConstraints.NORTHWEST;
        g.insets = new Insets(0, 0, below, 0);
        content.add(c, g);
    }

    /** The part that takes the free height when the window is made larger. */
    void fill(Component c, int below) {
        GridBagConstraints g = new GridBagConstraints();
        g.gridx = 0;
        g.gridy = GridBagConstraints.RELATIVE;
        g.weightx = 1;
        g.weighty = 1;
        g.fill = GridBagConstraints.BOTH;
        g.insets = new Insets(0, 0, below, 0);
        content.add(c, g);
    }

    /** One field: its name above it, a hint below ("" = none). */
    void field(String name, JComponent c, String hint) {
        JLabel l = new JLabel(name);
        l.setFont(Theme.current().boldFont);
        l.setLabelFor(c);
        add(l, Theme.SPACE_1);
        add(c, hint.isEmpty() ? Theme.SPACE_3 : 2);
        if (!hint.isEmpty()) {
            add(WrappedText.muted(hint, 400));
        }
    }

    /** A sentence with a coloured edge: what the user should know before going on. */
    static JComponent note(String text, Function<Theme, Theme.Token> token) {
        JPanel p = new JPanel(new BorderLayout()) {
            @Override
            protected void paintComponent(Graphics g) {
                Theme.Token t = token.apply(Theme.current());
                g.setColor(t.fill());
                g.fillRect(0, 0, getWidth(), getHeight());
                g.setColor(t.solidFill());
                g.fillRect(0, 0, 4, getHeight());
            }
        };
        p.setOpaque(false);
        p.setBorder(BorderFactory.createEmptyBorder(Theme.SPACE_2, Theme.SPACE_3 + 4, Theme.SPACE_2, Theme.SPACE_3));
        p.add(WrappedText.body(text, 400), BorderLayout.CENTER);
        return p;
    }

    /** One line of a result: icon, what, how many. */
    static JComponent count(Function<Theme, Icon> icon, String what, String value) {
        JPanel p = new JPanel(new BorderLayout(Theme.SPACE_3, 0));
        p.setOpaque(false);
        p.setBorder(BorderFactory.createCompoundBorder(new BottomLine(), BorderFactory.createEmptyBorder(6, 0, 6, Theme.SPACE_1)));
        JLabel i = new JLabel(Icons.themed(icon));
        p.add(i, BorderLayout.WEST);
        p.add(new JLabel(what), BorderLayout.CENTER);
        JLabel v = new JLabel(value);
        v.setFont(Theme.current().boldFont);
        p.add(v, BorderLayout.EAST);
        return p;
    }

    private static final class TopLine extends javax.swing.border.AbstractBorder {
        private static final long serialVersionUID = 1L;

        @Override
        public void paintBorder(Component c, Graphics g, int x, int y, int w, int h) {
            g.setColor(Theme.current().border);
            g.drawLine(x, y, x + w, y);
        }
    }

    private static final class BottomLine extends javax.swing.border.AbstractBorder {
        private static final long serialVersionUID = 1L;

        @Override
        public void paintBorder(Component c, Graphics g, int x, int y, int w, int h) {
            g.setColor(Theme.current().border);
            g.drawLine(x, y + h - 1, x + w, y + h - 1);
        }
    }

    /** As wide as the dialog, so text wraps instead of being cut. */
    private static final class Column extends JPanel implements Scrollable {
        private static final long serialVersionUID = 1L;

        Column() {
            super(new GridBagLayout());
        }

        @Override
        public Dimension getPreferredScrollableViewportSize() {
            return getPreferredSize();
        }

        @Override
        public int getScrollableUnitIncrement(Rectangle r, int o, int d) {
            return 16;
        }

        @Override
        public int getScrollableBlockIncrement(Rectangle r, int o, int d) {
            return Math.max(16, r.height - 32);
        }

        @Override
        public boolean getScrollableTracksViewportWidth() {
            return true;
        }

        @Override
        public boolean getScrollableTracksViewportHeight() {
            return getParent() != null && getParent().getHeight() > getPreferredSize().height;
        }
    }
}
