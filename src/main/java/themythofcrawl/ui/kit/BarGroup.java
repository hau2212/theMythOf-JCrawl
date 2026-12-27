package themythofcrawl.ui.kit;

import java.awt.Color;
import java.awt.Component;
import java.awt.Container;
import java.awt.Cursor;
import java.awt.Dimension;
import java.awt.FontMetrics;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.LayoutManager;
import java.awt.RenderingHints;
import java.awt.geom.Area;
import java.awt.geom.Rectangle2D;
import java.awt.geom.RoundRectangle2D;
import java.util.function.BiFunction;
import java.util.function.Function;

import javax.accessibility.AccessibleContext;
import javax.accessibility.AccessibleRole;
import javax.swing.Icon;
import javax.swing.JButton;
import javax.swing.JComponent;
import javax.swing.JPanel;
import javax.swing.plaf.basic.BasicButtonUI;

import themythofcrawl.ui.theme.Theme;

/**
 * V_16.15: things that belong together in one box, with their name and colour at the front ("Bắt", "Gửi vai trò", "Chặn",
 * "Nhánh đích"), so a switch always says what it switches.
 */
public final class BarGroup extends JPanel implements OneRow.Elastic, OneRow.Slim {
    private static final int PAD = 10;
    private final String name;
    private final BiFunction<Color, Integer, Icon> glyph;
    private final Function<Theme, Theme.Token> colour;
    private JComponent head;
    private final Component middle;
    private int roomy, steady;
    /** Only the icon at the front, for lack of room. */
    private boolean slim;
    /** V_16.23: no box and no colour, only a grey name ahead of things that have a box of their own. */
    private boolean plain;

    /** {@code middle} takes the free width (may be null); {@code rest} stands after it. */
    public BarGroup(String name, BiFunction<Color, Integer, Icon> glyph, Function<Theme, Theme.Token> colour, Component middle,
            Component... rest) {
        this.middle = middle;
        this.name = name;
        this.glyph = glyph;
        this.colour = colour;
        head = new Name();
        setOpaque(false);
        setLayout(new Lay());
        add(head);
        if (middle != null) {
            add(middle);
        }
        for (Component c : rest) {
            add(c);
        }
    }

    /** The name opens something too: then it is a button. */
    public BarGroup onHead(Runnable click, String tip) {
        remove(head);
        Live b = new Live();
        b.addActionListener(e -> click.run());
        b.setToolTipText(tip);
        head = b;
        add(head, 0);
        return this;
    }

    /** V_16.23: a row with several of these: the names are grey, the switches count. */
    public BarGroup plain() {
        plain = true;
        return this;
    }

    /** Likes to be at least this wide when there is room, so it does not jump with every other name. */
    public BarGroup roomy(int px) {
        roomy = px;
        return this;
    }

    /** V_16.23: this wide when there is room, whatever name is in it: what stands behind it does not move when the name changes. */
    public BarGroup steady(int px) {
        steady = px;
        return this;
    }

    @Override
    public int leastWidth() {
        return around() + (middle instanceof OneRow.Elastic e ? e.leastWidth() : 0);
    }

    @Override
    public int bestWidth() {
        if (steady > 0) {
            return Math.max(leastWidth(), Theme.current().scaled(steady));
        }
        return Math.max(roomy == 0 ? 0 : Theme.current().scaled(roomy), around() + (middle instanceof OneRow.Elastic e ? e.bestWidth() : 0));
    }

    @Override
    public int fullWidth() {
        return leastWidth();
    }

    @Override
    public int slimWidth() {
        return leastWidth() - nameWidth(false) + nameWidth(true);
    }

    @Override
    public void slim(boolean on) {
        if (slim != on) {
            slim = on;
            if (head instanceof Name n) {
                n.setToolTipText(on ? name : null);
            }
            revalidate();
            repaint();
        }
    }

    /** Everything but the elastic part, with the name in words. */
    private int around() {
        int w = 0;
        for (Component c : getComponents()) {
            if (c.isVisible() && !(c == middle && c instanceof OneRow.Elastic)) {
                w += c == head ? nameWidth(false) : c.getPreferredSize().width;
            }
        }
        return w + 2;
    }

    @Override
    protected void paintComponent(Graphics g0) {
        if (plain) {
            return;
        }
        Theme t = Theme.current();
        Graphics2D g = (Graphics2D) g0.create();
        try {
            g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            int arc = 2 * t.scaled(Theme.ROUND);
            RoundRectangle2D box = new RoundRectangle2D.Double(0, 0, getWidth() - 1, getHeight() - 1, arc, arc);
            g.setColor(t.surface);
            g.fill(box);
            Theme.Token tok = colour.apply(t);
            Area front = new Area(box);
            front.intersect(new Area(new Rectangle2D.Double(0, 0, head.getX() + head.getWidth(), getHeight())));
            g.setColor(head instanceof JButton b && b.getModel().isRollover() ? tok.fillStrong() : tok.fill());
            g.fill(front);
            g.setColor(t.border);
            g.drawLine(head.getX() + head.getWidth(), 1, head.getX() + head.getWidth(), getHeight() - 2);
            g.draw(box);
        } finally {
            g.dispose();
        }
    }

    private int nameWidth(boolean slim) {
        Theme t = Theme.current();
        if (plain) {
            return t.scaled(Theme.SPACE_2) + (slim ? t.scaled(14) : getFontMetrics(t.baseFont).stringWidth(name));
        }
        return 2 * t.scaled(PAD) + (slim ? t.scaled(14) : t.scaled(20) + getFontMetrics(t.boldFont).stringWidth(name));
    }

    private Dimension nameSize() {
        return new Dimension(nameWidth(slim), Theme.current().scaled(Theme.CONTROL));
    }

    private void paintPlain(JComponent c, Graphics g0) {
        Theme t = Theme.current();
        Graphics2D g = (Graphics2D) g0.create();
        try {
            g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
            Color ink = c instanceof JButton b && b.getModel().isRollover() ? t.accent.text() : t.muted;
            g.setColor(ink);
            g.setFont(t.baseFont);
            FontMetrics fm = g.getFontMetrics();
            int y = (c.getHeight() - fm.getHeight()) / 2 + fm.getAscent(), w = slim ? t.scaled(14) : fm.stringWidth(name);
            if (slim) {
                Icon ic = glyph.apply(ink, t.scaled(14));
                ic.paintIcon(c, g, 0, (c.getHeight() - ic.getIconHeight()) / 2);
            } else {
                g.drawString(name, 0, y);
            }
            if (FocusRing.shows(c)) {
                g.drawLine(0, y + 2, w, y + 2);
            }
        } finally {
            g.dispose();
        }
    }

    private void paintName(JComponent c, Graphics g0) {
        if (plain) {
            paintPlain(c, g0);
            return;
        }
        Theme t = Theme.current();
        Color ink = colour.apply(t).text();
        Graphics2D g = (Graphics2D) g0.create();
        try {
            g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
            Icon ic = glyph.apply(ink, t.scaled(14));
            ic.paintIcon(c, g, t.scaled(PAD), (c.getHeight() - ic.getIconHeight()) / 2);
            g.setFont(t.boldFont);
            g.setColor(ink);
            FontMetrics fm = g.getFontMetrics();
            int x = t.scaled(PAD) + t.scaled(20);
            int y = (c.getHeight() - fm.getHeight()) / 2 + fm.getAscent();
            if (!slim) {
                g.drawString(name, x, y);
            }
            if (FocusRing.shows(c)) {
                g.drawLine(slim ? t.scaled(PAD) : x, y + 2, slim ? t.scaled(PAD) + t.scaled(14) : x + fm.stringWidth(name), y + 2);
            }
        } finally {
            g.dispose();
        }
    }

    /** Only says what the switch beside it is about; it does not look or act like a button. */
    private final class Name extends JComponent {
        Name() {
            getAccessibleContext().setAccessibleName(name);
        }

        @Override
        public AccessibleContext getAccessibleContext() {
            if (accessibleContext == null) {
                accessibleContext = new AccessibleJComponent() {
                    @Override
                    public AccessibleRole getAccessibleRole() {
                        return AccessibleRole.LABEL;
                    }
                };
            }
            return accessibleContext;
        }

        @Override
        public Dimension getPreferredSize() {
            return nameSize();
        }

        @Override
        protected void paintComponent(Graphics g) {
            paintName(this, g);
        }
    }

    private final class Live extends JButton {
        Live() {
            super(name);
            FocusRing.on(this);
            setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
            addChangeListener(e -> BarGroup.this.repaint());
        }

        @Override
        public void updateUI() {
            setUI(new BasicButtonUI());
            setBorder(null);
            setOpaque(false);
            setContentAreaFilled(false);
        }

        @Override
        public Dimension getPreferredSize() {
            return nameSize();
        }

        @Override
        protected void paintComponent(Graphics g) {
            paintName(this, g);
        }
    }

    private final class Lay implements LayoutManager {
        @Override
        public void addLayoutComponent(String name, Component c) {
        }

        @Override
        public void removeLayoutComponent(Component c) {
        }

        @Override
        public Dimension preferredLayoutSize(Container p) {
            return new Dimension(bestWidth(), Theme.current().scaled(Theme.CONTROL));
        }

        @Override
        public Dimension minimumLayoutSize(Container p) {
            return new Dimension(leastWidth(), Theme.current().scaled(Theme.CONTROL));
        }

        @Override
        public void layoutContainer(Container p) {
            int x = 0;
            int free = getWidth() - around() + nameWidth(false) - nameWidth(slim);
            for (Component c : getComponents()) {
                if (!c.isVisible()) {
                    continue;
                }
                int w = c == middle && c instanceof OneRow.Elastic ? free : c.getPreferredSize().width;
                int h = Math.min(getHeight(), c.getPreferredSize().height);
                c.setBounds(x + (c == head ? 0 : 1), (getHeight() - h) / 2, w, h);
                x += w;
            }
        }
    }
}
