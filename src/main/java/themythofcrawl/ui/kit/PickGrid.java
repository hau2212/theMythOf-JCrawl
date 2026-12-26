package themythofcrawl.ui.kit;

import java.awt.Cursor;
import java.awt.Dimension;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.Rectangle;
import java.awt.event.ActionEvent;
import java.awt.event.FocusAdapter;
import java.awt.event.FocusEvent;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.function.Consumer;
import java.util.function.Function;

import javax.accessibility.AccessibleRole;
import javax.swing.AbstractAction;
import javax.swing.KeyStroke;
import javax.swing.SwingUtilities;
import javax.swing.ToolTipManager;

import themythofcrawl.ui.theme.FontManager;
import themythofcrawl.ui.theme.Theme;

/**
 * V_16.21: a few things to choose one of, all of them in view: kinds of branches, icons, colours. As many beside each other as there is room for;
 * the arrow keys go from one to the next. EDT.
 */
public final class PickGrid<T> extends Drawn {
    private static final long serialVersionUID = 1L;
    private static final int GAP = 4;

    /** What stands in a cell; its frame and ground are drawn already. */
    public interface Look<T> {
        void draw(Graphics2D g, Theme t, T item, Rectangle in, boolean picked);
    }

    private final String name;
    private final int wide, high;
    private final boolean stretch;
    private final transient Look<T> look;
    private final transient Function<T, String> words;
    private final transient List<T> items = new ArrayList<>();
    private transient T picked;
    private transient T under;
    private transient Consumer<T> onPick = x -> { };
    private transient Runnable onOpen = () -> { };

    /** @param stretch the cells share the whole width, {@code wide} is the least of each */
    public PickGrid(String name, int wide, int high, boolean stretch, Function<T, String> words, Look<T> look) {
        super(AccessibleRole.LIST);
        this.name = name;
        this.wide = wide;
        this.high = high;
        this.stretch = stretch;
        this.words = words;
        this.look = look;
        setFocusable(true);
        ToolTipManager.sharedInstance().registerComponent(this);
        MouseAdapter m = new MouseAdapter() {
            @Override
            public void mousePressed(MouseEvent e) {
                T at = at(e.getX(), e.getY());
                if (at != null && isEnabled() && SwingUtilities.isLeftMouseButton(e)) {
                    requestFocusInWindow();
                    choose(at);
                }
            }

            @Override
            public void mouseClicked(MouseEvent e) {
                if (e.getClickCount() == 2 && isEnabled() && at(e.getX(), e.getY()) != null) {
                    onOpen.run();
                }
            }

            @Override
            public void mouseMoved(MouseEvent e) {
                hover(at(e.getX(), e.getY()));
            }

            @Override
            public void mouseExited(MouseEvent e) {
                hover(null);
            }
        };
        addMouseListener(m);
        addMouseMotionListener(m);
        addFocusListener(new FocusAdapter() {
            @Override
            public void focusGained(FocusEvent e) {
                repaint();
            }

            @Override
            public void focusLost(FocusEvent e) {
                repaint();
            }
        });
        key("LEFT", () -> step(-1));
        key("RIGHT", () -> step(1));
        key("UP", () -> step(-columns()));
        key("DOWN", () -> step(columns()));
        key("HOME", () -> step(-items.size()));
        key("END", () -> step(items.size()));
        named();
    }

    private void key(String stroke, Runnable run) {
        getInputMap().put(KeyStroke.getKeyStroke(stroke), stroke);
        getActionMap().put(stroke, new AbstractAction() {
            private static final long serialVersionUID = 1L;

            @Override
            public void actionPerformed(ActionEvent e) {
                run.run();
            }
        });
    }

    public PickGrid<T> onPick(Consumer<T> c) {
        onPick = c;
        return this;
    }

    /** A double click: this one, and done. */
    public PickGrid<T> onOpen(Runnable r) {
        onOpen = r;
        return this;
    }

    public void items(List<T> of) {
        items.clear();
        items.addAll(of);
        under = null;
        revalidate();
        repaint();
    }

    public List<T> items() {
        return List.copyOf(items);
    }

    public T picked() {
        return picked;
    }

    /** Without telling anybody. */
    public void show(T item) {
        picked = item;
        named();
        repaint();
    }

    /** As a click does it. */
    public void choose(T item) {
        if (!Objects.equals(picked, item)) {
            show(item);
            onPick.accept(item);
        }
    }

    private void named() {
        String now = picked == null ? "" : words.apply(picked);
        getAccessibleContext().setAccessibleName(now.isEmpty() ? name : name + ": " + now);
    }

    private void step(int by) {
        if (items.isEmpty() || !isEnabled()) {
            return;
        }
        int i = items.indexOf(picked);
        T to = items.get(i < 0 ? 0 : Math.max(0, Math.min(items.size() - 1, i + by)));
        choose(to);
        scrollRectToVisible(cell(items.indexOf(to)));
    }

    private void hover(T now) {
        if (!Objects.equals(now, under)) {
            under = now;
            setCursor(Cursor.getPredefinedCursor(now == null || !isEnabled() ? Cursor.DEFAULT_CURSOR : Cursor.HAND_CURSOR));
            repaint();
        }
    }

    @Override
    public String getToolTipText(MouseEvent e) {
        T at = at(e.getX(), e.getY());
        return at == null ? null : words.apply(at);
    }

    // ------------------------------------------------------------------ where the cells are
    private int least() {
        return Theme.current().scaled(wide);
    }

    private int height() {
        return Theme.current().scaled(high);
    }

    private int columns(int width) {
        return Math.max(1, (width + GAP) / (least() + GAP));
    }

    private int columns() {
        return columns(getWidth());
    }

    private Rectangle cell(int i) {
        int n = columns(), w = least(), h = height(), c = i % n;
        int from = c * (w + GAP), to = from + w;
        if (stretch) {
            from = c * (getWidth() + GAP) / n;
            to = (c + 1) * (getWidth() + GAP) / n - GAP;
        }
        return new Rectangle(from, i / n * (h + GAP), to - from, h);
    }

    private T at(int x, int y) {
        for (int i = 0; i < items.size(); i++) {
            if (cell(i).contains(x, y)) {
                return items.get(i);
            }
        }
        return null;
    }

    /** Where {@code item} is drawn, null = it is not there. */
    public Rectangle whereIs(T item) {
        int i = items.indexOf(item);
        return i < 0 ? null : cell(i);
    }

    @Override
    public void setBounds(int x, int y, int width, int height) {
        boolean other = columns(width) != columns();
        super.setBounds(x, y, width, height);
        if (other) {
            SwingUtilities.invokeLater(this::revalidate);        // more or fewer rows now
        }
    }

    private int heightAt(int width) {
        int rows = Math.max(1, (items.size() + columns(width) - 1) / columns(width));
        return rows * (height() + GAP) - GAP;
    }

    @Override
    public Dimension getPreferredSize() {
        int w = getWidth() > 0 ? getWidth() : getParent() != null && getParent().getWidth() > least()
                ? getParent().getWidth() - getParent().getInsets().left - getParent().getInsets().right : 4 * (least() + GAP) - GAP;
        return new Dimension(w, heightAt(w));
    }

    @Override
    public Dimension getMinimumSize() {
        return new Dimension(least(), getPreferredSize().height);
    }

    @Override
    protected void paintComponent(Graphics g0) {
        Theme t = Theme.current();
        Graphics2D g = (Graphics2D) g0.create();
        try {
            FontManager.applyTextHints(g);
            for (int i = 0; i < items.size(); i++) {
                T item = items.get(i);
                Rectangle r = cell(i);
                if (!g.hitClip(r.x, r.y, r.width, r.height)) {
                    continue;
                }
                boolean on = item.equals(picked);
                g.setColor(on ? t.info.fillStrong() : item.equals(under) && isEnabled() ? t.hover : t.surface);
                g.fillRect(r.x, r.y, r.width, r.height);
                g.setColor(on ? t.info.solidFill() : t.border);
                g.drawRect(r.x, r.y, r.width - 1, r.height - 1);
                if (on) {
                    g.drawRect(r.x + 1, r.y + 1, r.width - 3, r.height - 3);
                    if (isFocusOwner()) {
                        g.setColor(t.fg);
                        g.drawRect(r.x, r.y, r.width - 1, r.height - 1);
                    }
                }
                Graphics2D in = (Graphics2D) g.create(r.x, r.y, r.width, r.height);
                try {
                    look.draw(in, t, item, new Rectangle(0, 0, r.width, r.height), on);
                } finally {
                    in.dispose();
                }
            }
        } finally {
            g.dispose();
        }
    }
}
