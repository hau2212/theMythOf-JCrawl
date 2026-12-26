package themythofcrawl.ui.kit;

import java.awt.Component;
import java.awt.Dimension;
import java.awt.FontMetrics;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.Insets;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Function;

import javax.swing.Icon;
import javax.swing.JButton;
import javax.swing.JLabel;
import javax.swing.JPanel;

import themythofcrawl.ui.Icons;
import themythofcrawl.ui.theme.FontManager;
import themythofcrawl.ui.theme.Theme;

/**
 * Centered empty-state placeholder with faded Java2D icon, bold heading, muted guidance line and
 * optional action button. Adapts dynamically to theme changes. V_16.21: laid out by hand, so that the sentence is as wide as the page
 * lets it be right now and goes on in the next line only when the page is narrower than it.
 */
public class EmptyState extends JPanel {
    private static final int LEAST = 160;
    private final JLabel iconLabel = new JLabel();
    private final JLabel titleLabel = new JLabel();
    private final Hint hintLabel = new Hint();
    private final JButton cta;
    private Function<Theme, Icon> iconFn;

    public EmptyState(Function<Theme, Icon> iconFn, String title, String guidance) {
        this(iconFn, title, guidance, null);
    }

    public EmptyState(Function<Theme, Icon> iconFn, String title, String guidance, JButton cta) {
        super(null);
        this.iconFn = iconFn != null ? iconFn : t -> Icons.folder(t.muted, 32);
        this.cta = cta;
        setOpaque(false);
        titleLabel.setHorizontalAlignment(JLabel.CENTER);
        add(iconLabel);
        add(titleLabel);
        add(hintLabel);
        if (cta != null) {
            Dimension d = cta.getPreferredSize();
            cta.setPreferredSize(new Dimension(d.width + 2 * Theme.SPACE_2, Theme.current().scaled(Theme.CONTROL)));
            add(cta);
        }
        setMessage(title, guidance);
        applyThemeStyles();
    }

    public String title() {
        return titleLabel.getText();
    }

    public EmptyState setMessage(String title, String guidance) {
        titleLabel.setText(title == null ? "" : title);
        hintLabel.setText(guidance == null ? "" : guidance);
        hintLabel.setVisible(guidance != null && !guidance.isEmpty());
        return this;
    }

    /** What stands below one another, with the gap above each. */
    private List<Component> parts() {
        List<Component> out = new ArrayList<>(List.of(iconLabel, titleLabel));
        if (hintLabel.isVisible()) {
            out.add(hintLabel);
        }
        if (cta != null && cta.isVisible()) {
            out.add(cta);
        }
        return out;
    }

    private int above(Component c) {
        return c == iconLabel ? 0 : c == titleLabel ? Theme.SPACE_2 : c == hintLabel ? Theme.SPACE_1 : Theme.SPACE_3;
    }

    /** What the sentence may have across when the whole thing is {@code width} wide. */
    private int room(int width) {
        Insets in = getInsets();
        return Math.max(LEAST, width - in.left - in.right - 2 * Theme.SPACE_4);
    }

    private int high(int room) {
        Insets in = getInsets();
        int h = in.top + in.bottom + 2 * Theme.SPACE_4;
        for (Component c : parts()) {
            h += above(c) + (c == hintLabel ? hintLabel.high(room) : c.getPreferredSize().height);
        }
        return h;
    }

    /** In one line when there is room for it, as high as it is at the width it has now. */
    @Override
    public Dimension getPreferredSize() {
        if (isPreferredSizeSet() || hintLabel == null) {
            return super.getPreferredSize();
        }
        Insets in = getInsets();
        int w = 0;
        for (Component c : parts()) {
            w = Math.max(w, c.getPreferredSize().width);
        }
        return new Dimension(w + in.left + in.right + 2 * Theme.SPACE_4, high(getWidth() <= 0 ? Integer.MAX_VALUE : room(getWidth())));
    }

    @Override
    public Dimension getMinimumSize() {
        if (isMinimumSizeSet() || hintLabel == null) {
            return super.getMinimumSize();
        }
        Dimension d = getPreferredSize();
        return new Dimension(Math.min(d.width, room(0) + 2 * Theme.SPACE_4), d.height);
    }

    @Override
    public void doLayout() {
        int room = room(getWidth()), y = Math.max(0, (getHeight() - high(room)) / 2) + getInsets().top + Theme.SPACE_4;
        for (Component c : parts()) {
            Dimension d = c.getPreferredSize();
            int w = Math.min(d.width, room), h = c == hintLabel ? hintLabel.high(room) : d.height;
            y += above(c);
            c.setBounds((getWidth() - w) / 2, y, w, h);
            y += h;
        }
    }

    /** It is higher when the page gets narrower: whoever holds it has to ask again. */
    @Override
    public void setBounds(int x, int y, int width, int height) {
        boolean other = width != getWidth() && hintLabel != null && getWidth() > 0 && high(room(width)) != high(room(getWidth()));
        super.setBounds(x, y, width, height);
        if (other) {
            revalidate();
        }
    }

    /** A sentence in as many lines as it needs. */
    private static final class Hint extends JLabel {
        private static final long serialVersionUID = 1L;

        private List<String> lines(int room) {
            FontMetrics fm = getFontMetrics(getFont());
            List<String> out = new ArrayList<>();
            StringBuilder line = new StringBuilder();
            for (String word : getText().split(" ")) {
                if (line.length() > 0 && fm.stringWidth(line + " " + word) + 1 > room) {
                    out.add(line.toString());
                    line.setLength(0);
                }
                line.append(line.length() > 0 ? " " : "").append(word);
            }
            out.add(line.toString());
            return out;
        }

        int high(int room) {
            FontMetrics fm = getFontMetrics(getFont());
            return (fm.stringWidth(getText()) + 1 <= room ? 1 : lines(room).size()) * fm.getHeight();
        }

        @Override
        public Dimension getPreferredSize() {
            FontMetrics fm = getFontMetrics(getFont());
            return new Dimension(fm.stringWidth(getText()) + 1, fm.getHeight());
        }

        @Override
        protected void paintComponent(Graphics g) {
            Graphics2D g2 = (Graphics2D) g.create();
            FontManager.applyTextHints(g2);
            g2.setFont(getFont());
            g2.setColor(getForeground());
            FontMetrics fm = g2.getFontMetrics();
            int y = fm.getAscent();
            for (String line : lines(getWidth())) {
                g2.drawString(line, (getWidth() - fm.stringWidth(line)) / 2, y);
                y += fm.getHeight();
            }
            g2.dispose();
        }
    }

    @Override
    public void updateUI() {
        super.updateUI();
        if (titleLabel != null) {
            applyThemeStyles();
        }
    }

    private void applyThemeStyles() {
        Theme t = Theme.current();
        if (iconFn != null) {
            iconLabel.setIcon(iconFn.apply(t));
        }
        titleLabel.setFont(t.boldFont);
        titleLabel.setForeground(t.fg);
        hintLabel.setFont(t.smallFont);
        hintLabel.setForeground(t.muted);
    }
}
