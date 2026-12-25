package themythofcrawl.ui.kit;

import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Cursor;
import java.awt.Dimension;
import java.awt.FontMetrics;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.util.function.Function;

import javax.swing.JButton;
import javax.swing.plaf.basic.BasicButtonUI;

import themythofcrawl.ui.theme.Theme;

/**
 * V_16.17: one filter above a table: a dot in its colour, what it shows and how many there are. A click turns it on, another one off;
 * the one that is on is blue. Without room only the dot and the number stay.
 */
public final class FilterChip extends JButton implements OneRow.Slim {
    private static final long serialVersionUID = 1L;
    private static final int PAD = 11, GAP = 6, DOT = 8;

    private transient Function<Theme, Theme.Token> tone;
    private String count = "";
    private boolean on, slim, cross;

    /** {@code tone} null = no dot. */
    public FilterChip(String text, Function<Theme, Theme.Token> tone) {
        super(text);
        this.tone = tone;
        setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        setRolloverEnabled(true);
        said();
    }

    /** A filter that is not one of the usual ones: a click takes it away. */
    public FilterChip cross() {
        cross = true;
        return this;
    }

    public FilterChip set(String text, String count, boolean on) {
        if (!text.equals(getText()) || !count.equals(this.count) || on != this.on) {
            setText(text);
            this.count = count;
            this.on = on;
            said();
            revalidate();
            repaint();
        }
        return this;
    }

    private void said() {
        getAccessibleContext().setAccessibleName(getText() + (count == null || count.isEmpty() ? "" : " " + count) + (on ? ", đang chọn" : ""));
    }

    public boolean on() {
        return on;
    }

    public String count() {
        return count;
    }

    @Override
    public void updateUI() {
        setUI(new BasicButtonUI());
        setBorder(null);
        setOpaque(false);
        setContentAreaFilled(false);
        setFont(Theme.current().baseFont);
    }

    private int width(String text) {
        Theme t = Theme.current();
        int w = 2 * t.scaled(PAD) + (tone == null ? 0 : t.scaled(DOT) + t.scaled(GAP));
        if (!text.isEmpty()) {
            w += getFontMetrics(t.baseFont).stringWidth(text) + (count.isEmpty() ? 0 : t.scaled(GAP));
        }
        return w + (count.isEmpty() ? 0 : getFontMetrics(t.boldFont).stringWidth(count)) + (cross ? t.scaled(GAP + 8) : 0);
    }

    @Override
    public int fullWidth() {
        return width(getText());
    }

    @Override
    public int slimWidth() {
        return tone == null || count.isEmpty() ? fullWidth() : width("");
    }

    @Override
    public void slim(boolean s) {
        boolean now = s && tone != null && !count.isEmpty();
        if (now != slim) {
            slim = now;
            revalidate();
            repaint();
        }
    }

    @Override
    public String getToolTipText() {
        String tip = super.getToolTipText();
        return !slim ? tip : tip == null ? getText() : getText() + ". " + tip;
    }

    @Override
    public Dimension getPreferredSize() {
        return new Dimension(slim ? slimWidth() : fullWidth(), Theme.current().scaled(Theme.CONTROL));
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
        boolean over = isEnabled() && getModel().isRollover();
        Graphics2D g = (Graphics2D) g0.create();
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
        int w = getWidth(), h = getHeight();
        g.setColor(on ? over ? t.accent.fillStrong() : t.accent.fill() : over ? t.hover : t.surface);
        g.fillRoundRect(0, 0, w - 1, h - 1, h, h);
        g.setColor(on ? t.accent.border() : t.border);
        g.drawRoundRect(0, 0, w - 1, h - 1, h, h);
        if (isFocusOwner()) {
            g.setColor(t.info.base());
            g.setStroke(new BasicStroke(t.scaled(2)));
            g.drawRoundRect(1, 1, w - 3, h - 3, h - 2, h - 2);
        }
        int x = t.scaled(PAD);
        if (tone != null) {
            int d = t.scaled(DOT);
            g.setColor(tone.apply(t).base());
            g.fillOval(x, (h - d) / 2, d, d);
            x += d + t.scaled(GAP);
        }
        Color ink = !isEnabled() ? t.muted : on ? t.accent.text() : t.fg;
        g.setColor(ink);
        if (!slim) {
            FontMetrics fm = g.getFontMetrics(t.baseFont);
            g.setFont(t.baseFont);
            g.drawString(getText(), x, (h - fm.getHeight()) / 2 + fm.getAscent());
            x += fm.stringWidth(getText()) + t.scaled(GAP);
        }
        FontMetrics fm = g.getFontMetrics(t.boldFont);
        g.setFont(t.boldFont);
        g.drawString(count, x, (h - fm.getHeight()) / 2 + fm.getAscent());
        if (cross) {
            int s = t.scaled(7), cx = w - t.scaled(PAD) - s, cy = (h - s) / 2;
            g.setStroke(new BasicStroke(1.5f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
            g.drawLine(cx, cy, cx + s, cy + s);
            g.drawLine(cx + s, cy, cx, cy + s);
        }
        g.dispose();
    }
}
