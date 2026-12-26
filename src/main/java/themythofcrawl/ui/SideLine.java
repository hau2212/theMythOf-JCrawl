package themythofcrawl.ui;

import java.awt.Dimension;
import java.awt.Font;
import java.awt.FontMetrics;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.Rectangle;

import javax.swing.Icon;

import themythofcrawl.ui.kit.Drawn;
import themythofcrawl.ui.theme.FontManager;
import themythofcrawl.ui.theme.Theme;

/** One line of the list at the left of a dialog: a sign, a name, how many there are of it. */
final class SideLine extends Drawn {
    private static final long serialVersionUID = 1L;
    private transient Icon icon;
    private String name = "";
    private int count;
    private boolean on, last, mono;

    SideLine() {
        super(javax.accessibility.AccessibleRole.LABEL);
    }

    /** The name in the letters of a path. */
    SideLine mono() {
        mono = true;
        return this;
    }

    /**
     * @param what of what there are {@code count}, for who hears the line; 0 is not shown
     * @param last a line is drawn under it: another kind of lines begins
     */
    SideLine show(Icon sign, String text, int n, String what, boolean picked, boolean end, String tip) {
        icon = sign;
        name = text;
        count = n;
        on = picked;
        last = end;
        setToolTipText(tip);
        getAccessibleContext().setAccessibleName(text + ", " + n + " " + what);
        return this;
    }

    /** A line without a number; {@code said}: what the sign means, for who hears the line. */
    SideLine show(Icon sign, String text, String said, boolean picked) {
        show(sign, text, 0, "", picked, false, text + ", " + said);
        getAccessibleContext().setAccessibleName(text + ", " + said);
        return this;
    }

    @Override
    public Dimension getPreferredSize() {
        return new Dimension(10, Theme.current().scaled(Theme.ROW_TABLE));
    }

    @Override
    protected void paintComponent(Graphics g0) {
        Theme t = Theme.current();
        Graphics2D g = (Graphics2D) g0.create();
        try {
            FontManager.applyTextHints(g);
            g.setColor(on ? t.rowPick : t.surface);
            g.fillRect(0, 0, getWidth(), getHeight());
            if (last) {
                g.setColor(t.border);
                g.fillRect(0, getHeight() - 1, getWidth(), 1);
            }
            if (on) {
                g.setColor(t.rowPickEdge);
                g.fillRect(0, 0, t.scaled(3), getHeight());
            }
            String end = count == 0 ? "" : HistoryPane.number(count);
            g.setFont(t.smallFont);
            FontMetrics fm = g.getFontMetrics();
            int right = getWidth() - t.scaled(10) - fm.stringWidth(end), x = t.scaled(12);
            g.setColor(t.muted);
            g.drawString(end, right, (getHeight() - fm.getHeight()) / 2 + fm.getAscent());
            if (icon != null) {
                icon.paintIcon(this, g, x, (getHeight() - icon.getIconHeight()) / 2);
                x += t.scaled(22);
            }
            Font f = mono ? on ? t.monoBoldFont : t.monoFont : on ? t.boldFont : t.baseFont;
            BranchForm.words(g, name, x, new Rectangle(0, 0, right - t.scaled(4), getHeight()), f, t);
        } finally {
            g.dispose();
        }
    }
}
