package themythofcrawl.ui.kit;

import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Component;
import java.awt.Cursor;
import java.awt.Dimension;
import java.awt.Font;
import java.awt.FontMetrics;
import java.awt.Graphics2D;
import java.awt.Graphics;
import java.awt.RenderingHints;
import java.util.function.BiFunction;
import java.util.function.Function;
import java.util.function.Supplier;

import javax.swing.Icon;
import javax.swing.JButton;
import javax.swing.JPopupMenu;
import javax.swing.SwingUtilities;
import javax.swing.plaf.basic.BasicButtonUI;

import themythofcrawl.ui.Icons;
import themythofcrawl.ui.theme.Theme;

/**
 * V_16.15: the one button of every bar. It draws itself, so it has the same height, corners and text in Burp's light and
 * dark themes and on any look and feel. Colour only says what it does: {@link Look#SOLID} is the one main action.
 */
public class BarButton extends JButton implements OneRow.Slim {
    public enum Look {
        /** White box with a border. */
        PLAIN,
        /** Filled: the main action of the row. */
        SOLID,
        /** Tinted: something waits or needs a look. */
        TINT,
        /** No box: it stands inside a {@link BarGroup}. */
        BARE
    }

    private static final int PAD = 10;
    private static final int GAP = 6;

    private Look look = Look.PLAIN;
    private Function<Theme, Theme.Token> token = t -> t.neutral;
    private BiFunction<Color, Integer, Icon> glyph;
    private String before = "";
    private boolean chevron;
    /** Only the icon is shown, for lack of room. */
    private boolean slim;
    private double progress = -1;
    private Supplier<JPopupMenu> list;
    private String[] steady = {};

    public BarButton(String text) {
        super(text);
        FocusRing.on(this);
        setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        setRolloverEnabled(true);
    }

    /** A square button; {@code name} is what a screen reader says. */
    public static BarButton icon(BiFunction<Color, Integer, Icon> glyph, String name) {
        BarButton b = new BarButton("").glyph(glyph);
        b.getAccessibleContext().setAccessibleName(name);
        return b;
    }

    public BarButton look(Look l, Function<Theme, Theme.Token> colour) {
        look = l;
        token = colour == null ? t -> t.neutral : colour;
        repaint();
        return this;
    }

    public BarButton glyph(BiFunction<Color, Integer, Icon> g) {
        glyph = g;
        revalidate();
        repaint();
        return this;
    }

    /** V_16.23: always wide enough for any of these words, so nothing beside it moves when the words change. */
    public BarButton steady(String... words) {
        steady = words.clone();
        revalidate();
        return this;
    }

    /** Text in grey ahead of the value: "Crawl bằng" + "Tự nhận diện". */
    public BarButton before(String s) {
        String next = s == null ? "" : s;
        if (!next.equals(before)) {
            before = next;
            revalidate();
            repaint();
        }
        return this;
    }

    /** The little arrow: this opens a list. */
    public BarButton opens() {
        chevron = true;
        revalidate();
        return this;
    }

    /** Opens this list; the quick search reads the list through {@link #lines()} so that every line can be found by its words. */
    public BarButton opens(Supplier<JPopupMenu> menu) {
        list = menu;
        addActionListener(e -> drop(menu.get(), this));
        return opens();
    }

    public boolean opensList() {
        return list != null;
    }

    /** The list this button opens, made now, or null. */
    public JPopupMenu lines() {
        return list == null ? null : list.get();
    }

    /** Under {@code c}; moved to the left as far as needed to stay inside the window. */
    public static void drop(JPopupMenu m, Component c) {
        Component top = SwingUtilities.getRoot(c);
        int x = top == null ? 0
                : Math.min(0, top.getWidth() - SwingUtilities.convertPoint(c, 0, 0, top).x - m.getPreferredSize().width - Theme.SPACE_2);
        m.show(c, x, c.getHeight() + 2);
    }

    /** A thin line along the bottom, 0..1; below 0 = none. */
    public void progress(double p) {
        if (Math.abs(p - progress) > 0.005) {
            progress = p;
            repaint();
        }
    }

    public Look look() {
        return look;
    }

    @Override
    public void updateUI() {
        setUI(new BasicButtonUI());
        setBorder(null);
        setOpaque(false);
        setContentAreaFilled(false);
        setFont(Theme.current().baseFont);
    }

    private Font font(Theme t) {
        return look == Look.SOLID || look == Look.TINT || !before.isEmpty() ? t.boldFont : t.baseFont;
    }

    private int glyphSize(Theme t) {
        return t.scaled(14);
    }

    @Override
    public Dimension getPreferredSize() {
        return new Dimension(slim ? slimWidth() : fullWidth(), Theme.current().scaled(Theme.CONTROL));
    }

    @Override
    public int fullWidth() {
        int w = needs();
        for (String s : steady) {
            w = Math.max(w, width(before, s));
        }
        return w;
    }

    private int needs() {
        return width(before, getText() == null ? "" : getText());
    }

    @Override
    public int slimWidth() {
        return glyph == null ? fullWidth() : width("", "");
    }

    @Override
    public void slim(boolean on) {
        if (slim != (on && glyph != null)) {
            slim = !slim;
            revalidate();
            repaint();
        }
    }

    /** The words that have no room on the button come first. */
    @Override
    public String getToolTipText() {
        String tip = super.getToolTipText();
        return !slim ? tip : tip == null ? getText() : getText() + ". " + tip;
    }

    private int width(String before, String text) {
        Theme t = Theme.current();
        if (text.isEmpty() && before.isEmpty() && !chevron) {
            return t.scaled(Theme.CONTROL);
        }
        int w = 2 * t.scaled(PAD);
        if (glyph != null) {
            w += glyphSize(t) + (text.isEmpty() ? 0 : t.scaled(GAP));
        }
        if (!before.isEmpty()) {
            w += getFontMetrics(t.baseFont).stringWidth(before) + t.scaled(GAP);
        }
        w += getFontMetrics(font(t)).stringWidth(text);
        if (chevron) {
            w += t.scaled(GAP) + t.scaled(10);
        }
        return w;
    }

    @Override
    public Dimension getMinimumSize() {
        return getPreferredSize();
    }

    @Override
    public Dimension getMaximumSize() {
        return getPreferredSize();
    }

    @Override
    protected void paintComponent(Graphics g0) {
        Theme t = Theme.current();
        Theme.Token tok = token.apply(t);
        boolean over = isEnabled() && getModel().isRollover();
        boolean down = isEnabled() && getModel().isArmed() && getModel().isPressed();
        Color fill = null;
        Color edge = null;
        Color ink = t.fg;
        switch (look) {
            case PLAIN -> {
                fill = down ? t.neutral.solidFill() : over ? t.hover : t.surface;
                edge = t.border;
            }
            case TINT -> {
                fill = over || down ? tok.fillStrong() : tok.fill();
                edge = tok.border();
                ink = tok.text();
            }
            case SOLID -> {
                fill = over || down ? Theme.mix(tok.solidFill(), t.fg, down ? 0.22 : 0.12) : tok.solidFill();
                ink = tok.onSolid();
            }
            case BARE -> {
                fill = over || down ? t.hover : null;
                ink = tok == t.neutral ? t.fg : tok.text();
            }
        }
        if (!isEnabled()) {
            fill = look == Look.BARE ? null : t.surfaceAlt;
            edge = look == Look.BARE ? null : t.border;
            ink = t.muted;
        }
        Graphics2D g = (Graphics2D) g0.create();
        try {
            g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
            int w = getWidth();
            int h = getHeight();
            int arc = 2 * t.scaled(Theme.ROUND);
            if (fill != null) {
                g.setColor(fill);
                g.fillRoundRect(0, 0, w - 1, h - 1, arc, arc);
            }
            if (progress >= 0) {
                int lane = w - 2 * t.scaled(PAD);
                g.setColor(tok.border());
                g.fillRect(t.scaled(PAD), h - t.scaled(4), lane, t.scaled(2));
                g.setColor(tok.solidFill());
                g.fillRect(t.scaled(PAD), h - t.scaled(4), (int) Math.round(lane * Math.min(1, progress)), t.scaled(2));
            }
            if (edge != null) {
                g.setColor(edge);
                g.drawRoundRect(0, 0, w - 1, h - 1, arc, arc);
            }
            if (FocusRing.shows(this)) {
                g.setColor(look == Look.SOLID ? tok.onSolid() : t.info.base());
                g.setStroke(new BasicStroke(t.scaled(2)));
                int in = t.scaled(look == Look.SOLID ? 3 : 1);
                g.drawRoundRect(in, in, w - 1 - 2 * in, h - 1 - 2 * in, arc, arc);
            }
            paintContent(g, t, w, h, ink);
        } finally {
            g.dispose();
        }
    }

    private void paintContent(Graphics2D g, Theme t, int w, int h, Color ink) {
        String text = slim || getText() == null ? "" : getText();
        String before = slim ? "" : this.before;
        int x = t.scaled(PAD) + (chevron || slim ? 0 : Math.max(0, w - needs()) / 2);    // wider than it needs: in the middle; a list: at the left
        if (glyph != null) {
            Icon ic = glyph.apply(ink, glyphSize(t));
            if (text.isEmpty() && before.isEmpty() && !chevron) {
                x = (w - ic.getIconWidth()) / 2;
            }
            ic.paintIcon(this, g, x, (h - ic.getIconHeight()) / 2);
            x += glyphSize(t) + t.scaled(GAP);
        }
        int end = w - t.scaled(PAD);
        if (chevron) {
            int s = t.scaled(10);
            Icon ic = Icons.chevronDown(look == Look.SOLID ? ink : isEnabled() ? t.muted : ink, s);
            ic.paintIcon(this, g, end - s, (h - ic.getIconHeight()) / 2);
            end -= s + t.scaled(GAP);
        }
        if (!before.isEmpty()) {
            g.setFont(t.baseFont);
            g.setColor(look == Look.SOLID ? ink : t.muted);
            FontMetrics fm = g.getFontMetrics();
            g.drawString(before, x, (h - fm.getHeight()) / 2 + fm.getAscent());
            x += fm.stringWidth(before) + t.scaled(GAP);
        }
        if (text.isEmpty()) {
            return;
        }
        g.setFont(font(t));
        g.setColor(ink);
        FontMetrics fm = g.getFontMetrics();
        g.drawString(clip(text, fm, end - x + 1), x, (h - fm.getHeight()) / 2 + fm.getAscent());
    }

    /** {@code s}, or as much of it as fits followed by dots. */
    public static String clip(String s, FontMetrics fm, int room) {
        if (fm.stringWidth(s) <= room) {
            return s;
        }
        int dots = fm.stringWidth("...");
        int n = s.length();
        while (n > 0 && fm.stringWidth(s.substring(0, n)) + dots > room) {
            n--;
        }
        return s.substring(0, n).stripTrailing() + "...";
    }
}
