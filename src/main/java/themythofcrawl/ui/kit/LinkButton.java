package themythofcrawl.ui.kit;

import java.awt.Cursor;
import java.awt.Dimension;
import java.awt.FontMetrics;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.util.function.Function;

import javax.swing.BorderFactory;
import javax.swing.JButton;

import themythofcrawl.ui.theme.Theme;

/** V_16.17: words inside a line that do something ("Đổi tên"). A button for the keyboard and for the quick search, without a box. */
public final class LinkButton extends JButton {
    private static final long serialVersionUID = 1L;
    private static final int PAD = 3;
    private final transient Function<Theme, Theme.Token> token;

    public LinkButton(String words, Runnable run) {
        this(words, t -> t.accent, run);
    }

    public LinkButton(String words, Function<Theme, Theme.Token> token, Runnable run) {
        super(words);
        this.token = token;
        FocusRing.on(this);
        setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        setRolloverEnabled(true);
        addActionListener(e -> run.run());
    }

    @Override
    public void updateUI() {
        super.updateUI();
        setOpaque(false);
        setContentAreaFilled(false);
        setBorderPainted(false);
        setBorder(BorderFactory.createEmptyBorder());
        setFont(Theme.current().baseFont);
    }

    @Override
    public Dimension getPreferredSize() {
        FontMetrics fm = getFontMetrics(getFont());
        return new Dimension(fm.stringWidth(getText()) + 2 * PAD, fm.getHeight() + 2 * PAD);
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
    protected void paintComponent(Graphics g) {
        Theme t = Theme.current();
        Graphics2D g2 = (Graphics2D) g.create();
        try {
            java.util.Map<?, ?> hints = (java.util.Map<?, ?>) java.awt.Toolkit.getDefaultToolkit().getDesktopProperty("awt.font.desktophints");
            if (hints != null) {
                g2.addRenderingHints(hints);
            } else {
                g2.setRenderingHint(java.awt.RenderingHints.KEY_TEXT_ANTIALIASING, java.awt.RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
            }
            FontMetrics fm = g2.getFontMetrics(getFont());
            g2.setFont(getFont());
            g2.setColor(isEnabled() ? token.apply(t).text() : t.off);
            String s = BarButton.clip(getText(), fm, getWidth() - 2 * PAD);
            int y = (getHeight() - fm.getHeight()) / 2 + fm.getAscent();
            g2.drawString(s, PAD, y);
            if (isEnabled() && (getModel().isRollover() || FocusRing.shows(this))) {
                g2.drawLine(PAD, y + 2, PAD + fm.stringWidth(s), y + 2);
            }
            if (FocusRing.shows(this)) {
                g2.drawRect(0, 0, getWidth() - 1, getHeight() - 1);
            }
        } finally {
            g2.dispose();
        }
    }
}
