package themythofcrawl.ui;

import java.awt.Color;
import java.awt.Cursor;
import java.awt.Dimension;
import java.awt.Font;
import java.awt.FontMetrics;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.Point;
import java.awt.RenderingHints;
import java.awt.event.ActionEvent;
import java.awt.event.FocusAdapter;
import java.awt.event.FocusEvent;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.function.IntFunction;

import javax.swing.AbstractAction;
import javax.swing.BorderFactory;
import javax.swing.JComponent;
import javax.swing.KeyStroke;

import themythofcrawl.core.MarkDraft.Part;
import themythofcrawl.ui.theme.Theme;

/**
 * V_16.14: a path whose changing parts are highlighted: drag over a part, or click a piece to take all of it, click again to take it
 * off. Keyboard: arrows go from piece to piece, Space does what a click does. Wraps when it is too long.
 */
final class MarkField extends JComponent {
    private static final long serialVersionUID = 1L;
    private static final int PAD = 14;

    private transient List<String> pieces = List.of();
    private transient Map<Integer, Part> marks = new TreeMap<>(), auto = Map.of();
    private final Set<Integer> off = new TreeSet<>();
    private transient Set<Integer> was = Set.of();
    private transient IntFunction<String> names = i -> "id";
    private transient Runnable changed = () -> { };
    private transient List<Point> at = List.of();
    private int at0 = -1;
    private int focus;
    private transient int[] from;
    private transient int[] to;

    MarkField() {
        setFocusable(true);
        setOpaque(true);
        setCursor(Cursor.getPredefinedCursor(Cursor.TEXT_CURSOR));
        MouseAdapter m = new MouseAdapter() {
            @Override
            public void mousePressed(MouseEvent e) {
                requestFocusInWindow();
                from = javax.swing.SwingUtilities.isLeftMouseButton(e) ? hit(e.getPoint(), false) : null;
                to = null;
            }

            @Override
            public void mouseDragged(MouseEvent e) {
                if (from != null) {
                    int[] h = hit(e.getPoint(), true);
                    to = h[0] == from[0] && h[1] == from[1] && to == null ? null : h;
                    repaint();
                }
            }

            @Override
            public void mouseReleased(MouseEvent e) {
                int[] a = from, b = to;
                from = null;
                to = null;
                if (a != null) {
                    if (b == null) {
                        click(a[0]);
                    } else {
                        select(a, b);
                    }
                }
                repaint();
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
        key("LEFT", () -> focus = Math.max(0, focus - 1));
        key("RIGHT", () -> focus = Math.min(pieces.size() - 1, focus + 1));
        key("SPACE", () -> click(focus));
        setToolTipText("");
    }

    /** Read aloud: the path and the piece the arrows are on. */
    @Override
    public javax.accessibility.AccessibleContext getAccessibleContext() {
        if (accessibleContext == null) {
            accessibleContext = new AccessibleJComponent() {
                private static final long serialVersionUID = 1L;

                @Override
                public javax.accessibility.AccessibleRole getAccessibleRole() {
                    return javax.accessibility.AccessibleRole.LIST;
                }

                @Override
                public String getAccessibleName() {
                    return "Đường dẫn /" + String.join("/", pieces) + (focus < pieces.size() ? ", đang ở đoạn " + pieces.get(focus)
                            + (marks.containsKey(focus) ? ", đã chọn" : "") : "");
                }
            };
        }
        return accessibleContext;
    }

    private void key(String stroke, Runnable r) {
        getInputMap().put(KeyStroke.getKeyStroke(stroke), stroke);
        getActionMap().put(stroke, new AbstractAction() {
            private static final long serialVersionUID = 1L;

            @Override
            public void actionPerformed(ActionEvent e) {
                r.run();
                repaint();
            }
        });
    }

    /** @param auto parts JCrawl found out by itself, {@code names}: a name for a piece that is highlighted */
    void set(List<String> path, Map<Integer, Part> marked, Map<Integer, Part> auto, IntFunction<String> names, Runnable changed) {
        this.pieces = List.copyOf(path);
        this.marks = new TreeMap<>(marked);
        this.was = new TreeSet<>(marked.keySet());
        this.was.addAll(auto.keySet());
        this.auto = new TreeMap<>(auto);
        this.names = names;
        this.changed = changed;
        off.clear();
        focus = Math.min(focus, Math.max(0, pieces.size() - 1));
        at0 = -1;
        revalidate();
        repaint();
    }

    Map<Integer, Part> marks() {
        return new TreeMap<>(marks);
    }

    /** Pieces that were a variable and are not any more. */
    Set<Integer> off() {
        return new TreeSet<>(off);
    }

    void rename(int i, String name) {
        Part p = marks.get(i);
        if (p != null && !p.name().equals(name)) {
            marks.put(i, new Part(p.before(), p.after(), name));
            repaint();
        }
    }

    /** What a click on a piece does. */
    void click(int i) {
        if (i < 0 || i >= pieces.size()) {
            return;
        }
        focus = i;
        if (marks.remove(i) != null) {
            if (was.contains(i)) {               // picked by mistake and taken back: as if nothing had happened
                off.add(i);
            }
        } else if (auto.containsKey(i) && !off.contains(i)) {
            marks.put(i, auto.get(i));
        } else {
            off.remove(i);
            Part p = auto.get(i);
            marks.put(i, p != null ? p : Part.whole(names.apply(i)));
        }
        changed.run();
        repaint();
    }

    /** What dragging from one letter to another does: a part of one piece, or every piece that was touched. */
    void select(int[] a, int[] b) {
        boolean turn = a[0] > b[0] || a[0] == b[0] && a[1] > b[1];
        int[] x = turn ? b : a, y = turn ? a : b;
        focus = x[0];
        for (int i = x[0]; i <= y[0]; i++) {
            String v = pieces.get(i);
            int s = x[0] == y[0] ? Math.min(x[1], v.length()) : 0, z = x[0] == y[0] ? Math.min(y[1] + 1, v.length()) : v.length();
            if (z <= s) {
                continue;
            }
            Part had = marks.get(i);
            marks.put(i, new Part(v.substring(0, s), v.substring(z), had != null ? had.name() : names.apply(i)));
            off.remove(i);
        }
        changed.run();
        repaint();
    }

    // ------------------------------------------------------------------ where everything is
    private Font big() {
        Font f = Theme.current().monoFont;
        return f.deriveFont(f.getSize2D() + 4f);
    }

    private int line() {
        return getFontMetrics(big()).getHeight() + 14;
    }

    private void lay(int width) {
        if (at0 == width) {
            return;
        }
        FontMetrics fm = getFontMetrics(big());
        List<Point> l = new ArrayList<>();
        int x = PAD, y = PAD - 4, slash = fm.charWidth('/') + 8;
        for (String p : pieces) {
            int w = fm.stringWidth(p) + slash;
            if (x > PAD && x + w > width - PAD) {
                x = PAD;
                y += line();
            }
            l.add(new Point(x + slash, y));
            x += w;
        }
        at = l;
        at0 = width;
    }

    @Override
    public Dimension getPreferredSize() {
        int w = getWidth() > 0 ? getWidth() : 600;
        lay(w);
        int y = at.isEmpty() ? PAD : at.get(at.size() - 1).y;
        return new Dimension(200, y + line() + PAD - 4);
    }

    @Override
    public void setBounds(int x, int y, int w, int h) {
        boolean other = w != getWidth();
        super.setBounds(x, y, w, h);
        if (other) {
            revalidate();
        }
    }

    /** Piece and letter under the mouse; {@code near}: the closest one, for dragging. */
    private int[] hit(Point p, boolean near) {
        lay(getWidth());
        FontMetrics fm = getFontMetrics(big());
        int[] best = null;
        long far = Long.MAX_VALUE;
        for (int i = 0; i < pieces.size(); i++) {
            Point o = at.get(i);
            int w = fm.stringWidth(pieces.get(i));
            long dx = Math.max(0, Math.max(o.x - 3 - p.x, p.x - o.x - w - 3)), dy = Math.max(0, Math.max(o.y - p.y, p.y - o.y - line()));
            if (!near && (dx > 0 || dy > 0)) {
                continue;
            }
            long d = dy * 1000 + dx;
            if (d < far) {
                far = d;
                int c = 0;
                String v = pieces.get(i);
                while (c < v.length() - 1 && p.x > o.x + fm.stringWidth(v.substring(0, c + 1))) {
                    c++;
                }
                best = new int[] {i, c};
            }
        }
        return best;
    }

    @Override
    public String getToolTipText(MouseEvent e) {
        int[] h = hit(e.getPoint(), false);
        if (h == null) {
            return null;
        }
        return marks.containsKey(h[0]) ? "Bấm để bỏ: mỗi giá trị ở đây là một API riêng"
                : auto.containsKey(h[0]) && !off.contains(h[0]) ? "JCrawl đã tự nhận phần này. Bấm để xem và chọn lại các giá trị"
                : "Bấm để chọn cả đoạn, kéo để chọn một phần";
    }

    // ------------------------------------------------------------------ painting
    @Override
    protected void paintComponent(Graphics g0) {
        Theme t = Theme.current();
        Graphics2D g = (Graphics2D) g0.create();
        try {
            smooth(g);
            g.setColor(t.surface);
            g.fillRect(0, 0, getWidth(), getHeight());
            g.setColor(isFocusOwner() ? t.accent.text() : t.border);
            g.drawRect(0, 0, getWidth() - 1, getHeight() - 1);
            lay(getWidth());
            Font f = big();
            g.setFont(f);
            FontMetrics fm = g.getFontMetrics();
            for (int i = 0; i < pieces.size(); i++) {
                Point p = at.get(i);
                String v = pieces.get(i);
                int base = p.y + (line() - fm.getHeight()) / 2 + fm.getAscent(), top = p.y + 3, h = line() - 6;
                g.setColor(t.muted);
                g.drawString("/", p.x - fm.charWidth('/') - 4, base);
                Part m = marks.get(i);
                boolean lite = m == null && auto.containsKey(i) && !off.contains(i);
                Part s = m != null ? m : lite ? auto.get(i) : null;
                if (s != null && s.before().length() + s.after().length() < v.length()) {
                    int a = fm.stringWidth(s.before()), w = fm.stringWidth(v.substring(s.before().length(), v.length() - s.after().length()));
                    if (m != null) {
                        g.setColor(t.dup.fill());
                        g.fillRect(p.x + a - 3, top, w + 6, h);
                    }
                    g.setColor(t.dup.border());
                    if (lite) {
                        g.setStroke(new java.awt.BasicStroke(1f, java.awt.BasicStroke.CAP_BUTT, java.awt.BasicStroke.JOIN_MITER, 10f, new float[] {3f, 3f}, 0f));
                    }
                    g.drawRect(p.x + a - 3, top, w + 5, h - 1);
                    g.setStroke(new java.awt.BasicStroke(1f));
                    text(g, fm, v, s, p.x, base, t.fg, t.dup.text());
                } else {
                    g.setColor(t.fg);
                    g.drawString(v, p.x, base);
                }
                if (from != null && to != null) {
                    drag(g, fm, t, i, p, top, h);
                }
                if (isFocusOwner() && i == focus && from == null) {
                    g.setColor(t.accent.text());
                    g.fillRect(p.x, top + h + 1, fm.stringWidth(v), 2);
                }
            }
        } finally {
            g.dispose();
        }
    }

    private void drag(Graphics2D g, FontMetrics fm, Theme t, int i, Point p, int top, int h) {
        boolean turn = from[0] > to[0] || from[0] == to[0] && from[1] > to[1];
        int[] x = turn ? to : from, y = turn ? from : to;
        if (i < x[0] || i > y[0]) {
            return;
        }
        String v = pieces.get(i);
        int s = x[0] == y[0] ? x[1] : 0, z = x[0] == y[0] ? Math.min(y[1] + 1, v.length()) : v.length();
        g.setColor(t.selectionBg);
        int a = fm.stringWidth(v.substring(0, s));
        g.fillRect(p.x + a, top, fm.stringWidth(v.substring(s, z)), h);
        g.setColor(t.selectionFg);
        g.drawString(v.substring(s, z), p.x + a, p.y + (line() - fm.getHeight()) / 2 + fm.getAscent());
    }

    private static void text(Graphics2D g, FontMetrics fm, String v, Part s, int x, int base, Color plain, Color marked) {
        String a = s.before(), z = s.after(), in = v.substring(a.length(), v.length() - z.length());
        g.setColor(plain);
        g.drawString(a, x, base);
        g.drawString(z, x + fm.stringWidth(a) + fm.stringWidth(in), base);
        g.setColor(marked);
        g.drawString(in, x + fm.stringWidth(a), base);
    }

    static void smooth(Graphics2D g) {
        Object hint = java.awt.Toolkit.getDefaultToolkit().getDesktopProperty("awt.font.desktophints");
        if (hint instanceof Map<?, ?> m) {
            g.addRenderingHints(m);
        } else {
            g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
        }
    }

    // ------------------------------------------------------------------ one line of a path, for lists
    /** One line of a path with some of its pieces marked. Cut at the left when it is too long: the end tells paths apart. */
    static final class Line extends JComponent {
        private static final long serialVersionUID = 1L;
        private transient List<String> path = List.of();
        private transient Set<Integer> at = Set.of();
        private boolean braces;
        private String tail = "";
        private boolean selected;
        private boolean strong;

        /** The pieces at {@code at} are marked. */
        Line show(List<String> path, Set<Integer> at) {
            this.path = path;
            this.at = at;
            this.braces = false;
            return this;
        }

        /** A template: every {name} is marked. */
        Line template(String t) {
            this.path = t.length() < 2 ? List.of() : List.of(t.substring(1).split("/", -1));
            this.at = Set.of();
            this.braces = true;
            repaint();
            return this;
        }

        Line selected(boolean s) {
            selected = s;
            return this;
        }

        /** Goes behind the path as it is: a query. */
        Line tail(String t) {
            tail = t;
            return this;
        }

        Line strong(boolean s) {
            strong = s;
            return this;
        }

        String text() {
            return "/" + String.join("/", path) + tail;
        }

        private Font font() {
            Theme t = Theme.current();
            return strong ? t.monoBoldFont : t.monoFont;
        }

        @Override
        public Dimension getPreferredSize() {
            FontMetrics fm = getFontMetrics(font());
            return new Dimension(fm.stringWidth(text()) + 16 + 6 * path.size(), fm.getHeight() + 8);
        }

        /** Text and whether it is marked, in order. */
        private List<Object[]> runs(int first) {
            List<Object[]> l = new ArrayList<>();
            if (first > 0) {
                l.add(new Object[] {"...", false});
            }
            for (int i = first; i < path.size(); i++) {
                l.add(new Object[] {"/", false});
                String v = path.get(i);
                if (!braces) {
                    l.add(new Object[] {v, at.contains(i)});
                    continue;
                }
                int p = 0;
                for (int a = v.indexOf('{'); a >= 0; a = v.indexOf('{', p)) {
                    int z = v.indexOf('}', a);
                    if (z < 0) {
                        break;
                    }
                    if (a > p) {
                        l.add(new Object[] {v.substring(p, a), false});
                    }
                    l.add(new Object[] {v.substring(a, z + 1), true});
                    p = z + 1;
                }
                if (p < v.length()) {
                    l.add(new Object[] {v.substring(p), false});
                }
            }
            if (path.isEmpty()) {
                l.add(new Object[] {"/", false});
            }
            if (!tail.isEmpty()) {
                l.add(new Object[] {tail, false});
            }
            return l;
        }

        private static int width(FontMetrics fm, List<Object[]> l) {
            int w = 0;
            for (Object[] r : l) {
                w += fm.stringWidth((String) r[0]) + ((boolean) r[1] ? 6 : 0);
            }
            return w;
        }

        @Override
        protected void paintComponent(Graphics g0) {
            Theme t = Theme.current();
            Graphics2D g = (Graphics2D) g0.create();
            try {
                smooth(g);
                if (isOpaque()) {
                    g.setColor(getBackground());
                    g.fillRect(0, 0, getWidth(), getHeight());
                }
                g.setFont(font());
                FontMetrics fm = g.getFontMetrics();
                int room = getWidth() - 12, first = 0;
                List<Object[]> l = runs(0);
                while (width(fm, l) > room && first < path.size() - 1) {
                    l = runs(++first);
                }
                int x = 6, base = (getHeight() - fm.getHeight()) / 2 + fm.getAscent();
                for (Object[] r : l) {
                    String s = (String) r[0];
                    int w = fm.stringWidth(s);
                    if ((boolean) r[1]) {
                        if (!selected) {
                            g.setColor(t.dup.fill());
                            g.fillRect(x, base - fm.getAscent() - 1, w + 6, fm.getHeight() + 2);
                        }
                        g.setColor(selected ? t.selectionFg : t.dup.text());
                        g.drawString(s, x + 3, base);
                        x += w + 6;
                    } else {
                        g.setColor(selected ? t.selectionFg : t.fg);
                        g.drawString(s, x, base);
                        x += w;
                    }
                }
            } finally {
                g.dispose();
            }
        }

        {
            setBorder(BorderFactory.createEmptyBorder());
        }
    }
}
