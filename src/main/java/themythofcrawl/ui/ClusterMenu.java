package themythofcrawl.ui;

import java.awt.Color;
import java.awt.Component;
import java.awt.Dimension;
import java.awt.FontMetrics;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.util.List;
import java.util.function.BiFunction;
import java.util.function.Consumer;

import javax.swing.BorderFactory;
import javax.swing.Icon;
import javax.swing.JCheckBoxMenuItem;
import javax.swing.JComponent;
import javax.swing.JMenu;
import javax.swing.JMenuItem;
import javax.swing.JPopupMenu;
import javax.swing.plaf.basic.BasicCheckBoxMenuItemUI;
import javax.swing.plaf.basic.BasicMenuItemUI;
import javax.swing.plaf.basic.BasicMenuUI;

import themythofcrawl.ui.kit.BarButton;
import themythofcrawl.ui.theme.Theme;

/**
 * V_16.15: the one look of JCrawl's menus. What the menu is about stands once, at the top. Lines about the same kind of work
 * stand together with the colour of that work ({@link Theme.Cluster}) on their left edge and icon; the words stay plain, so
 * nothing depends on telling colours apart. The grey text on the right says how many, which key, or why a line can not be used.
 */
final class ClusterMenu {
    private static final int LINE = 28;
    private static final int BAR = 4;
    private static final int TEXT_AT = 38;
    static final int WIDEST = 360;
    /** The grey words on the right get at most this much. */
    private static final int HINT = 150;

    private final JComponent to;
    private Theme.Cluster colour = Theme.Cluster.MINOR;
    private boolean any;

    private ClusterMenu(JComponent to) {
        this.to = to;
    }

    static ClusterMenu popup() {
        return new ClusterMenu(new Pop());
    }

    /** For a menu that lives in somebody else's popup (Burp's), or that somebody else made. */
    static ClusterMenu in(JComponent m) {
        return new ClusterMenu(m);
    }

    /** Lines for a menu that somebody else builds (Burp): see {@link #lines}. */
    static ClusterMenu loose() {
        return new ClusterMenu(new javax.swing.JPanel());
    }

    /** Every part as a menu item: whoever puts them into a menu may know nothing else. */
    List<Component> lines() {
        List<Component> out = new java.util.ArrayList<>();
        for (Component c : to.getComponents()) {
            out.add(c instanceof JMenuItem ? c : new Still((JComponent) c));
        }
        return out;
    }

    /** One JMenu that looks like the lines of these menus; add to it through {@link #in}. */
    static JMenu parent(String text, BiFunction<Color, Integer, Icon> glyph, Theme.Cluster c) {
        return new Sub(text, glyph, c);
    }

    ClusterMenu head(String title, String... lines) {
        to.add(new Head(title, List.of(lines)));
        to.add(new Rule(true));
        return this;
    }

    /** The whole words behind a shortened head, in its tooltip. */
    ClusterMenu full(String text) {
        if (text != null && !text.isBlank()) {
            for (Component c : to instanceof JMenu m ? m.getMenuComponents() : to.getComponents()) {
                if (c instanceof Head h) {
                    h.setToolTipText(text.replace("\n", ", "));
                }
            }
        }
        return this;
    }

    /** Lines from here on are about {@code c}; a thin rule separates them from what is above. */
    ClusterMenu cluster(Theme.Cluster c) {
        if (any) {
            to.add(new Rule(false));
        }
        any = false;
        colour = c;
        return this;
    }

    /** Another colour without a rule, for one small thing at the end of a cluster. */
    ClusterMenu also(Theme.Cluster c) {
        colour = c;
        return this;
    }

    JMenuItem item(String text, BiFunction<Color, Integer, Icon> glyph, Runnable run) {
        return item(text, glyph, null, run);
    }

    JMenuItem item(String text, BiFunction<Color, Integer, Icon> glyph, String hint, Runnable run) {
        Line l = new Line(text, glyph, colour, hint);
        l.addActionListener(e -> Ui.runSafe(e.getSource(), run));
        return put(l);
    }

    /** A line that can not be used now, with the reason on the right. */
    JMenuItem off(String text, BiFunction<Color, Integer, Icon> glyph, String why) {
        JMenuItem i = item(text, glyph, why, () -> { });
        i.setEnabled(false);
        return i;
    }

    /** A switch: a box, ticked when on. */
    JMenuItem check(String text, boolean on, Consumer<Boolean> change) {
        return check(text, null, on, change);
    }

    JMenuItem check(String text, String hint, boolean on, Consumer<Boolean> change) {
        return tick(text, hint, on, false, change);
    }

    /** One choice out of the lines around it: only the chosen one has a tick. */
    JMenuItem pick(String text, String hint, boolean on, Runnable choose) {
        return tick(text, hint, on, true, v -> choose.run());
    }

    /** V_16.21: the menu stays open when this box is clicked: several can be ticked one after the other. */
    static JMenuItem stays(JMenuItem box) {
        box.putClientProperty("CheckBoxMenuItem.doNotCloseOnMouseClick", Boolean.TRUE);
        return box;
    }

    private JMenuItem tick(String text, String hint, boolean on, boolean single, Consumer<Boolean> change) {
        Tick l = new Tick(text, hint, on, single, colour);
        l.addActionListener(e -> Ui.runSafe(e.getSource(), () -> change.accept(l.isSelected())));
        return put(l);
    }

    /** Grey words that explain the lines below them. */
    ClusterMenu note(String text) {
        to.add(new Note(text));
        return this;
    }

    ClusterMenu sub(String text, BiFunction<Color, Integer, Icon> glyph) {
        Sub s = new Sub(text, glyph, colour);
        put(s);
        ClusterMenu m = new ClusterMenu(s);
        m.colour = colour;
        return m;
    }

    /** A line that can be used only when there is something to use it on. */
    JMenuItem item(String text, BiFunction<Color, Integer, Icon> glyph, String hint, boolean usable, Runnable run) {
        JMenuItem i = item(text, glyph, hint, run);
        i.setEnabled(usable);
        return i;
    }

    boolean empty() {
        return to instanceof JMenu m ? m.getItemCount() == 0 : to.getComponentCount() == 0;
    }

    private <T extends JMenuItem> T put(T i) {
        to.add(i);
        any = true;
        return i;
    }

    JPopupMenu menu() {
        return (JPopupMenu) to;
    }

    /** Under {@code c}. */
    void below(Component c) {
        BarButton.drop(menu(), c);
    }

    /** A branch path for the head of a menu: at most {@code max} letters, the first names give way ("... > Giỏ hàng > Thẻ"). */
    static String shortPath(String path, int max) {
        java.util.List<String> parts = themythofcrawl.core.Hierarchy.split(path);
        int from = 0;
        String s = path;
        while (s.length() > max && from < parts.size() - 1) {
            from++;
            s = "... > " + String.join(" > ", parts.subList(from, parts.size()));
        }
        return s.length() > max ? s.substring(0, Math.max(1, max - 3)) + "..." : s;
    }

    /** The line's words without the grey ones; used by the tests and by the quick search. */
    static String hintOf(JMenuItem i) {
        String h = i instanceof Line l ? l.hint : i instanceof Tick t ? t.hint : null;
        return h == null ? "" : h;
    }

    // ------------------------------------------------------------------ the parts

    private static final class Pop extends JPopupMenu {
        @Override
        public void updateUI() {
            super.updateUI();
            Theme t = Theme.current();
            setBackground(t.surface);
            setBorder(BorderFactory.createCompoundBorder(BorderFactory.createLineBorder(t.border),
                    BorderFactory.createEmptyBorder(4, 0, 4, 0)));
        }
    }

    private static Dimension lineSize(JMenuItem i, String hint, boolean opens) {
        Theme t = Theme.current();
        FontMetrics fm = i.getFontMetrics(t.baseFont);
        int w = t.scaled(TEXT_AT) + fm.stringWidth(i.getText()) + t.scaled(18);
        if (hint != null && !hint.isEmpty()) {
            w += t.scaled(20) + Math.min(t.scaled(HINT), i.getFontMetrics(t.smallFont).stringWidth(hint));
        }
        if (opens) {
            w += t.scaled(20);
        }
        return new Dimension(Math.max(t.scaled(220), Math.min(t.scaled(WIDEST + 40), w)), t.scaled(LINE));
    }

    private static void paintLine(Graphics g0, JMenuItem i, BiFunction<Color, Integer, Icon> glyph, Theme.Cluster c, String hint, boolean opens) {
        Theme t = Theme.current();
        Theme.Token tok = t.cluster(c);
        boolean on = i.isEnabled() && (i.isArmed() || i instanceof JMenu m && m.isSelected());
        Graphics2D g = (Graphics2D) g0.create();
        try {
            g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
            int w = i.getWidth();
            int h = i.getHeight();
            g.setColor(on ? t.info.fillStrong() : t.surface);
            g.fillRect(0, 0, w, h);
            g.setColor(tok.base());
            g.fillRect(0, 0, t.scaled(BAR), h);
            if (glyph != null) {
                Icon ic = glyph.apply(i.isEnabled() ? tok.text() : t.off, t.scaled(14));
                ic.paintIcon(i, g, t.scaled(14), (h - ic.getIconHeight()) / 2);
            }
            g.setFont(t.baseFont);
            g.setColor(!i.isEnabled() ? t.off : c == Theme.Cluster.DANGER ? tok.text() : t.fg);
            FontMetrics fm = g.getFontMetrics();
            int right = w - t.scaled(14);
            if (opens) {
                Icon ic = Icons.chevronRight(t.muted, t.scaled(10));
                ic.paintIcon(i, g, right - ic.getIconWidth(), (h - ic.getIconHeight()) / 2);
                right -= t.scaled(20);
            }
            int end = right;
            String grey = hint == null ? "" : BarButton.clip(hint, g.getFontMetrics(t.smallFont), t.scaled(HINT));
            if (!grey.isEmpty()) {
                end = right - g.getFontMetrics(t.smallFont).stringWidth(grey) - t.scaled(10);
            }
            int x = t.scaled(TEXT_AT);
            g.drawString(BarButton.clip(i.getText(), fm, end - x + 1), x, (h - fm.getHeight()) / 2 + fm.getAscent());
            if (!grey.isEmpty()) {
                g.setFont(t.smallFont);
                g.setColor(t.muted);
                FontMetrics sm = g.getFontMetrics();
                g.drawString(grey, right - sm.stringWidth(grey), (h - sm.getHeight()) / 2 + sm.getAscent());
            }
        } finally {
            g.dispose();
        }
    }

    private static final class Line extends JMenuItem {
        private final BiFunction<Color, Integer, Icon> glyph;
        private final Theme.Cluster colour;
        private final String hint;

        Line(String text, BiFunction<Color, Integer, Icon> glyph, Theme.Cluster colour, String hint) {
            super(text);
            this.glyph = glyph;
            this.colour = colour;
            this.hint = hint;
        }

        @Override
        public void updateUI() {
            setUI(new BasicMenuItemUI());
            setBorder(null);
        }

        @Override
        public Dimension getPreferredSize() {
            return lineSize(this, hint, false);
        }

        @Override
        protected void paintComponent(Graphics g) {
            paintLine(g, this, glyph, colour, hint, false);
        }
    }

    private static final class Tick extends JCheckBoxMenuItem {
        private final String hint;
        private final boolean single;
        private final Theme.Cluster colour;

        Tick(String text, String hint, boolean on, boolean single, Theme.Cluster colour) {
            super(text, on);
            this.hint = hint;
            this.single = single;
            this.colour = colour;
        }

        @Override
        public void updateUI() {
            setUI(new BasicCheckBoxMenuItemUI());
            setBorder(null);
        }

        @Override
        public Dimension getPreferredSize() {
            return lineSize(this, hint, false);
        }

        @Override
        protected void paintComponent(Graphics g) {
            paintLine(g, this, isSelected() || !single ? (k, z) -> Icons.tick(k, z, isSelected(), !single) : null, colour, hint, false);
        }
    }

    private static final class Sub extends JMenu {
        private final BiFunction<Color, Integer, Icon> glyph;
        private final Theme.Cluster colour;

        Sub(String text, BiFunction<Color, Integer, Icon> glyph, Theme.Cluster colour) {
            super(text);
            this.glyph = glyph;
            this.colour = colour;
            Theme t = Theme.current();
            getPopupMenu().setBackground(t.surface);
            getPopupMenu().setBorder(BorderFactory.createCompoundBorder(BorderFactory.createLineBorder(t.border),
                    BorderFactory.createEmptyBorder(4, 0, 4, 0)));
        }

        @Override
        public void updateUI() {
            setUI(new BasicMenuUI());
            setBorder(null);
        }

        @Override
        public Dimension getPreferredSize() {
            return lineSize(this, null, true);
        }

        @Override
        protected void paintComponent(Graphics g) {
            paintLine(g, this, glyph, colour, null, true);
        }
    }

    /** A title, a rule or a note where only menu items are expected: shown, never picked. */
    static final class Still extends JMenuItem {
        private final JComponent shown;

        Still(JComponent shown) {
            this.shown = shown;
            setEnabled(false);
            setToolTipText(shown.getToolTipText());
            getAccessibleContext().setAccessibleName(shown.getAccessibleContext() == null ? null : shown.getAccessibleContext().getAccessibleName());
        }

        JComponent shown() {
            return shown;
        }

        @Override
        public void updateUI() {
            setUI(new BasicMenuItemUI());
            setBorder(null);
        }

        @Override
        public Dimension getPreferredSize() {
            return shown == null ? super.getPreferredSize() : shown.getPreferredSize();
        }

        @Override
        protected void paintComponent(Graphics g) {
            shown.setSize(getSize());
            shown.paint(g);
        }
    }

    /** {@code full} = across the whole menu (under the title), else a rule between two clusters. */
    private static final class Rule extends JComponent {
        private final boolean full;

        Rule(boolean full) {
            this.full = full;
        }

        @Override
        public Dimension getPreferredSize() {
            return new Dimension(1, Theme.current().scaled(full ? 5 : 9));
        }

        @Override
        protected void paintComponent(Graphics g) {
            g.setColor(Theme.current().surface);
            g.fillRect(0, 0, getWidth(), getHeight());
            g.setColor(Theme.current().border);
            int y = full ? 0 : getHeight() / 2;
            g.fillRect(0, y, getWidth(), 1);
        }
    }

    private static final class Note extends JComponent {
        private final String text;

        Note(String text) {
            this.text = text;
            getAccessibleContext().setAccessibleName(text);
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
            return new Dimension(getFontMetrics(t.smallFont).stringWidth(text) + t.scaled(28), t.scaled(20));
        }

        @Override
        protected void paintComponent(Graphics g0) {
            Theme t = Theme.current();
            Graphics2D g = (Graphics2D) g0;
            g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
            g.setColor(t.surface);
            g.fillRect(0, 0, getWidth(), getHeight());
            g.setFont(t.smallFont);
            g.setColor(t.muted);
            FontMetrics fm = g.getFontMetrics();
            g.drawString(text, t.scaled(14), (getHeight() - fm.getHeight()) / 2 + fm.getAscent());
        }
    }

    /** What the menu is about. A name too long for the menu gets dots here; it is on the row that was clicked anyway. */
    static final class Head extends JComponent {
        private final String title;
        private final List<String> lines;

        Head(String title, List<String> lines) {
            this.title = title;
            this.lines = lines.stream().filter(s -> s != null && !s.isEmpty()).toList();
            getAccessibleContext().setAccessibleName(title);
            setToolTipText(title);
        }

        String title() {
            return title;
        }

        List<String> lines() {
            return lines;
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
            int w = getFontMetrics(t.boldFont).stringWidth(title);
            for (String s : lines) {
                w = Math.max(w, getFontMetrics(t.smallFont).stringWidth(s));
            }
            return new Dimension(Math.min(t.scaled(WIDEST), w + t.scaled(28)),
                    t.scaled(14) + t.scaled(18) + lines.size() * t.scaled(16));
        }

        @Override
        protected void paintComponent(Graphics g0) {
            Theme t = Theme.current();
            Graphics2D g = (Graphics2D) g0;
            g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
            g.setColor(t.surfaceAlt);
            g.fillRect(0, 0, getWidth(), getHeight());
            int room = getWidth() - t.scaled(28);
            int x = t.scaled(14);
            g.setFont(t.boldFont);
            g.setColor(t.fg);
            int y = t.scaled(6) + g.getFontMetrics().getAscent();
            g.drawString(BarButton.clip(title, g.getFontMetrics(), room), x, y);
            g.setFont(t.smallFont);
            g.setColor(t.muted);
            y += t.scaled(2);
            for (String s : lines) {
                y += t.scaled(16);
                g.drawString(BarButton.clip(s, g.getFontMetrics(), room), x, y);
            }
        }
    }
}
