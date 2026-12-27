package themythofcrawl.ui.kit;

import java.awt.Color;
import java.awt.Cursor;
import java.awt.Dimension;
import java.awt.Font;
import java.awt.FontMetrics;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.event.FocusAdapter;
import java.awt.event.FocusEvent;
import java.awt.event.KeyAdapter;
import java.awt.event.KeyEvent;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;

import javax.swing.Icon;
import javax.swing.JComponent;

import themythofcrawl.core.Hierarchy;
import themythofcrawl.ui.Icons;
import themythofcrawl.ui.theme.Theme;

/**
 * V_16.15: a branch path on one line. The last name is what matters, so it is bold and always shown in full; the branches
 * above it make room first ("Cửa hàng > ... > button "Đặt hàng" > "Thẻ quốc tế""). Only a name that is longer than the whole
 * line gets dots, and the full path is in the tooltip.
 */
public final class PathLine extends JComponent implements OneRow.Elastic {
    private static final String SEP = " > ";
    private static final String DOTS = "...";

    /** One word on the line: a branch ({@code upTo} names of the path) or the dots for the branches in between (0). */
    record Bit(String text, int upTo, boolean last, int x, int w) {
    }

    private List<String> parts = List.of();
    private String path = "";
    private String before = "";
    private String after = "";
    /** There is room for {@link #after} at this width. */
    private boolean tail;
    private boolean small;
    private boolean whole;
    private Consumer<String> onBranch;
    private Runnable onOpen;
    private int over = -1;
    private List<Bit> bits = List.of();
    private int laidFor = -1;
    private Theme laidIn;

    public PathLine() {
        setOpaque(false);
        MouseAdapter m = new MouseAdapter() {
            @Override
            public void mouseMoved(MouseEvent e) {
                hover(at(e.getX()));
            }

            @Override
            public void mouseExited(MouseEvent e) {
                hover(-1);
            }

            @Override
            public void mousePressed(MouseEvent e) {
                if (e.getButton() == MouseEvent.BUTTON1 && isEnabled()) {
                    press(at(e.getX()));
                }
            }
        };
        addMouseListener(m);
        addMouseMotionListener(m);
        addKeyListener(new KeyAdapter() {
            @Override
            public void keyPressed(KeyEvent e) {
                if (onOpen != null && (e.getKeyCode() == KeyEvent.VK_SPACE || e.getKeyCode() == KeyEvent.VK_ENTER
                        || e.getKeyCode() == KeyEvent.VK_DOWN)) {
                    e.consume();
                    onOpen.run();
                }
            }
        });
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
    }

    public PathLine path(String p) {
        String norm = p == null || p.isBlank() ? "" : Hierarchy.normalize(p);
        if (!norm.equals(path)) {
            path = norm;
            parts = norm.isEmpty() ? List.of() : List.copyOf(Hierarchy.split(norm));
            getAccessibleContext().setAccessibleName(norm);
            changed();
        }
        return this;
    }

    public String path() {
        return path;
    }

    /** Grey words ahead of the path ("Đang chọn:"). */
    public PathLine before(String s) {
        if (!s.equals(before)) {
            before = s;
            changed();
        }
        return this;
    }

    /** V_16.23: grey words behind the path ("6 API"); the first to go when there is no room. */
    public PathLine after(String s) {
        if (!s.equals(after)) {
            after = s;
            changed();
        }
        return this;
    }

    public String after() {
        return after;
    }

    /** The size of a status bar. */
    public PathLine small() {
        small = true;
        changed();
        return this;
    }

    /** The parents matter too: other things on the bar go first. */
    public PathLine whole() {
        whole = true;
        return this;
    }

    /** Clicking a branch above the last one. */
    public PathLine onBranch(Consumer<String> c) {
        onBranch = c;
        return this;
    }

    /** Clicking the last name, the dots or the arrow. */
    public PathLine onOpen(Runnable r) {
        onOpen = r;
        setFocusable(r != null);
        changed();
        return this;
    }

    private void changed() {
        laidFor = -1;
        revalidate();
        repaint();
    }

    private Font plain(Theme t) {
        return small ? t.smallFont : t.baseFont;
    }

    private Font bold(Theme t) {
        return small ? t.smallBoldFont : t.boldFont;
    }

    private int pad(Theme t) {
        return small ? 0 : t.scaled(10);
    }

    private int arrow(Theme t) {
        return onOpen == null ? 0 : t.scaled(6) + t.scaled(10);
    }

    private int afterWidth(Theme t) {
        return after.isEmpty() ? 0 : t.scaled(parts.isEmpty() ? 0 : 10) + getFontMetrics(plain(t)).stringWidth(after);
    }

    private int widthOf(Theme t, List<Integer> shown) {
        FontMetrics p = getFontMetrics(plain(t));
        int w = 2 * pad(t) + arrow(t) + (before.isEmpty() ? 0 : p.stringWidth(before + " "));
        int sep = p.stringWidth(SEP);
        for (int i = 0; i < shown.size(); i++) {
            int n = shown.get(i);
            w += (i > 0 ? sep : 0) + (n == 0 ? p.stringWidth(DOTS)
                    : (n == parts.size() ? getFontMetrics(bold(t)) : p).stringWidth(parts.get(n - 1)));
        }
        return w;
    }

    /** From the whole path down to the last name alone: each is a list of "how many names deep", 0 = the dots. */
    private List<List<Integer>> ways() {
        int n = parts.size();
        List<List<Integer>> out = new ArrayList<>();
        for (int skip = 0; skip <= Math.max(0, n - 2); skip++) {      // the first name stays, those after it go
            List<Integer> way = new ArrayList<>(List.of(1));
            if (skip > 0) {
                way.add(0);
            }
            for (int i = 2 + skip; i <= n; i++) {
                way.add(i);
            }
            out.add(way);
        }
        if (n > 1) {
            out.add(List.of(0, n));
            out.add(List.of(n));
        }
        return out;
    }

    /** The most names that fit in this width; null when not even the last one does. */
    private List<Integer> widest(Theme t, int width) {
        for (List<Integer> w : ways()) {
            if (widthOf(t, w) <= width) {
                return w;
            }
        }
        return null;
    }

    @Override
    public int leastWidth() {
        Theme t = Theme.current();
        int n = parts.size();
        if (n == 0 || whole) {
            return Math.min(bestWidth(), t.scaled(n == 0 && !after.isEmpty() ? 120 : 900));
        }
        int name = widthOf(t, List.of(n));
        return Math.min(name, t.scaled(300));      // a longer name than this may get dots, the other things stay
    }

    @Override
    public int bestWidth() {
        Theme t = Theme.current();
        return widthOf(t, parts.isEmpty() ? List.of() : ways().get(0)) + afterWidth(t);
    }

    @Override
    public javax.accessibility.AccessibleContext getAccessibleContext() {
        if (accessibleContext == null) {
            accessibleContext = new AccessibleJComponent() {
                @Override
                public javax.accessibility.AccessibleRole getAccessibleRole() {
                    return javax.accessibility.AccessibleRole.LABEL;
                }
            };
        }
        return accessibleContext;
    }

    @Override
    public Dimension getPreferredSize() {
        Theme t = Theme.current();
        return new Dimension(bestWidth(), t.scaled(small ? 20 : Theme.CONTROL));
    }

    @Override
    public Dimension getMinimumSize() {
        return new Dimension(leastWidth(), getPreferredSize().height);
    }

    /** What is on the line at this width; the tests read it too. */
    List<Bit> bits(int width) {
        Theme t = Theme.current();
        if (laidFor == width && laidIn == t) {
            return bits;
        }
        List<Integer> way = parts.isEmpty() ? List.of() : widest(t, width - afterWidth(t));
        tail = way != null;
        if (way == null) {
            way = widest(t, width);                          // the names count more than what is said about them
        }
        if (way == null) {
            way = List.of(parts.size());
        }
        List<Bit> out = new ArrayList<>();
        if (!parts.isEmpty()) {
            FontMetrics p = getFontMetrics(plain(t));
            int x = pad(t) + (before.isEmpty() ? 0 : p.stringWidth(before + " "));
            int end = width - pad(t) - arrow(t);
            for (int i = 0; i < way.size(); i++) {
                int n = way.get(i);
                if (i > 0) {
                    x += p.stringWidth(SEP);
                }
                boolean last = n == parts.size();
                FontMetrics fm = last ? getFontMetrics(bold(t)) : p;
                String s = n == 0 ? DOTS : parts.get(n - 1);
                if (last) {
                    s = BarButton.clip(s, fm, Math.max(fm.stringWidth(DOTS), end - x + 1));
                }
                out.add(new Bit(s, n, last, x, fm.stringWidth(s)));
                x += fm.stringWidth(s);
            }
        }
        bits = List.copyOf(out);
        laidFor = width;
        laidIn = t;
        return bits;
    }

    private int at(int x) {
        List<Bit> bs = bits(getWidth());
        for (int i = 0; i < bs.size(); i++) {
            if (x >= bs.get(i).x() && x < bs.get(i).x() + bs.get(i).w()) {
                return i;
            }
        }
        return -1;
    }

    private boolean toBranch(int i) {
        return i >= 0 && onBranch != null && bits(getWidth()).get(i).upTo() > 0 && !bits(getWidth()).get(i).last();
    }

    private void hover(int i) {
        if (i != over) {
            over = i;
            setCursor(Cursor.getPredefinedCursor(onOpen != null || toBranch(i) ? Cursor.HAND_CURSOR : Cursor.DEFAULT_CURSOR));
            repaint();
        }
    }

    private void press(int i) {
        if (toBranch(i)) {
            onBranch.accept(Hierarchy.join(parts.subList(0, bits(getWidth()).get(i).upTo())));
        } else if (onOpen != null) {
            onOpen.run();
        }
    }

    @Override
    protected void paintComponent(Graphics g0) {
        Theme t = Theme.current();
        Graphics2D g = (Graphics2D) g0.create();
        try {
            g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
            int h = getHeight();
            FontMetrics p = g.getFontMetrics(plain(t));
            int y = (h - p.getHeight()) / 2 + p.getAscent();
            g.setFont(plain(t));
            g.setColor(t.muted);
            if (!before.isEmpty()) {
                g.drawString(before, pad(t), y);
            }
            List<Bit> bs = bits(getWidth());
            int end = pad(t);
            for (int i = 0; i < bs.size(); i++) {
                Bit b = bs.get(i);
                if (i > 0) {
                    g.setFont(plain(t));
                    g.setColor(t.muted);
                    g.drawString(SEP, bs.get(i - 1).x() + bs.get(i - 1).w(), y);
                }
                Color ink = b.last() ? t.fg : t.muted;
                g.setFont(b.last() ? bold(t) : plain(t));
                g.setColor(i == over && (toBranch(i) || onOpen != null) ? t.info.text() : ink);
                g.drawString(b.text(), b.x(), y);
                if (i == over && toBranch(i)) {
                    g.drawLine(b.x(), y + 2, b.x() + b.w(), y + 2);
                }
                end = b.x() + b.w();
            }
            if (tail && !after.isEmpty()) {
                g.setFont(plain(t));
                g.setColor(t.muted);
                int x = bs.isEmpty() ? pad(t) + (before.isEmpty() ? 0 : p.stringWidth(before + " ")) : end + t.scaled(10);
                g.drawString(BarButton.clip(after, p, Math.max(0, getWidth() - pad(t) - x)), x, y);
            }
            if (onOpen != null) {
                Icon ic = Icons.chevronDown(t.muted, t.scaled(10));
                ic.paintIcon(this, g, end + t.scaled(6), (h - ic.getIconHeight()) / 2);
            }
            if (isFocusOwner()) {
                g.setColor(t.info.base());
                g.drawRoundRect(2, 2, getWidth() - 5, h - 5, t.scaled(6), t.scaled(6));
            }
        } finally {
            g.dispose();
        }
    }
}
