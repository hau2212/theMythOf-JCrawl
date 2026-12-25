package themythofcrawl.ui;

import java.awt.Color;
import java.awt.Component;
import java.awt.Cursor;
import java.awt.Dimension;
import java.awt.Font;
import java.awt.FontMetrics;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.util.function.BiFunction;
import java.util.function.Function;

import javax.swing.Icon;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.SwingUtilities;

import themythofcrawl.ui.kit.BarButton;
import themythofcrawl.ui.kit.WrappedText;
import themythofcrawl.ui.theme.Theme;

/**
 * V_16.21 one kind of work on the page "Đang chờ": a coloured edge, how much there is of it, what it is, and one button. A click anywhere in the row
 * does what the button does. EDT.
 */
final class InboxRow extends JPanel {
    private static final long serialVersionUID = 1L;
    private static final int EDGE = 5, NUMBER = 64, LEAST = 60;

    final JLabel title = new JLabel();
    final WrappedText words = WrappedText.muted("", 400);
    final BarButton go;
    private final transient Function<Theme, Theme.Token> tone;
    private final transient BiFunction<Color, Integer, Icon> glyph;
    private String number = "";
    private boolean over;
    /** No room beside the words: the button is under them. */
    private boolean below;

    /** {@code glyph}: instead of a number, null = a number. */
    InboxRow(Function<Theme, Theme.Token> tone, BiFunction<Color, Integer, Icon> glyph, String title, String button, Runnable run) {
        super(null);
        this.tone = tone;
        this.glyph = glyph;
        this.title.setText(title);
        go = new BarButton(button);
        go.addActionListener(Ui.safe(e -> run.run()));
        go.getAccessibleContext().setAccessibleDescription(title);
        Ui.key(go, "ENTER", () -> go.doClick(0));
        add(this.title);
        add(words);
        add(go);
        MouseAdapter m = new MouseAdapter() {
            @Override
            public void mouseEntered(MouseEvent e) {
                over(true);
            }

            @Override
            public void mouseExited(MouseEvent e) {
                over(e.getComponent() != InboxRow.this || contains(e.getPoint()));
            }

            @Override
            public void mouseClicked(MouseEvent e) {
                if (SwingUtilities.isLeftMouseButton(e)) {
                    go.doClick(0);
                }
            }
        };
        addMouseListener(m);
        words.addMouseListener(m);
        words.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        look();
    }

    private void over(boolean on) {
        if (over != on) {
            over = on;
            repaint();
        }
    }

    /** The first one that waits has the main button of the page. */
    void main(boolean on) {
        go.look(on ? BarButton.Look.SOLID : BarButton.Look.PLAIN, on ? t -> t.accent : null);
    }

    void show(String count, String says) {
        if (glyph == null && !number.equals(count)) {
            number = count;
            go.getAccessibleContext().setAccessibleDescription(title.getText() + ", " + count);
            revalidate();
            repaint();
        }
        if (!words.getText().equals(says)) {
            words.setText(says);
            revalidate();
            repaint();
        }
    }

    String count() {
        return number;
    }

    private void look() {
        Theme t = Theme.current();
        title.setFont(t.boldFont);
        title.setForeground(t.fg);
    }

    @Override
    public void updateUI() {
        super.updateUI();
        if (title != null) {
            look();
        }
    }

    @Override
    protected void paintComponent(Graphics g) {
        Theme t = Theme.current();
        g.setColor(over ? t.hover : t.surface);
        g.fillRect(0, 0, getWidth(), getHeight());
        g.setColor(tone.apply(t).base());
        g.fillRect(0, 0, t.scaled(EDGE), getHeight() - 1);
        g.setColor(t.grid);
        g.fillRect(0, getHeight() - 1, getWidth(), 1);
        Graphics2D d = (Graphics2D) g.create();
        d.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
        d.setColor(tone.apply(t).text());
        Font f = big(t);
        FontMetrics fm = getFontMetrics(f);
        int x = t.scaled(EDGE), w = title.getX() - x, mid = below ? (words.getY() + words.getHeight() + title.getY()) / 2 : (getHeight() - 1) / 2;
        if (glyph == null) {
            d.setFont(f);
            d.drawString(number, x + (w - fm.stringWidth(number)) / 2, mid + (fm.getAscent() - fm.getDescent()) / 2);
        } else {
            Icon i = glyph.apply(tone.apply(t).text(), t.scaled(20));
            i.paintIcon(this, d, x + (w - i.getIconWidth()) / 2, mid - i.getIconHeight() / 2);
        }
        d.dispose();
    }

    private static Font big(Theme t) {
        return t.headingFont.deriveFont(t.headingFont.getSize2D() * 1.35f);
    }

    /** The height it needs at this width; {@code place}: puts everything there. */
    private int arrange(int width, boolean place) {
        Theme t = Theme.current();
        int nw = Math.max(t.scaled(NUMBER), getFontMetrics(big(t)).stringWidth(number) + 2 * t.scaled(Theme.SPACE_2)), pad = t.scaled(Theme.SPACE_4), v = t.scaled(10);
        Dimension b = go.getPreferredSize();
        int x = t.scaled(EDGE) + nw, bh = t.scaled(Theme.CONTROL), th = title.getPreferredSize().height;
        below = width - x - b.width - 2 * pad < t.scaled(200);              // very narrow: the button goes under the words
        int w = Math.max(t.scaled(80), below ? width - x - pad : width - x - b.width - 2 * pad);
        int wh = words.heightAt(w), text = th + t.scaled(2) + wh;
        int h = Math.max(t.scaled(LEAST), below ? text + v + bh + 2 * v : text + 2 * v);
        if (place) {
            int top = below ? v : (h - text) / 2;
            title.setBounds(x, top, w, th);
            words.setBounds(x, top + th + t.scaled(2), w, wh);
            go.setBounds(below ? x : width - pad - b.width, below ? h - v - bh : (h - bh) / 2, b.width, bh);
        }
        return h;
    }

    int heightAt(int width) {
        return arrange(width, false);
    }

    @Override
    public void doLayout() {
        arrange(getWidth(), true);
    }

    @Override
    public Dimension getPreferredSize() {
        Component p = getParent();
        int w = getWidth() > 0 ? getWidth() : p != null && p.getWidth() > 0 ? p.getWidth() : Theme.current().scaled(600);
        return new Dimension(w, heightAt(w));
    }
}
