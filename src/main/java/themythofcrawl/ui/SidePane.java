package themythofcrawl.ui;

import java.awt.BorderLayout;
import java.awt.Component;
import java.awt.Dimension;
import java.awt.Font;
import java.awt.Graphics;
import java.awt.GridBagConstraints;
import java.awt.GridBagLayout;
import java.awt.Insets;
import java.awt.Rectangle;
import java.util.function.Function;

import javax.swing.BorderFactory;
import javax.swing.JComponent;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JTextArea;
import javax.swing.Scrollable;

import themythofcrawl.ui.kit.WrappedText;
import themythofcrawl.ui.theme.Theme;

/** V_16.17: the building blocks of a pane beside a table: sections below each other, as wide as there is room. EDT. */
final class SidePane {
    private SidePane() {
    }

    static WrappedText text(String s, Function<Theme, Font> font, Function<Theme, Theme.Token> tone) {
        return new WrappedText(s, font, tone == null ? null : t -> tone.apply(t) == t.neutral ? t.muted : tone.apply(t).text(), 150);
    }

    static JComponent row(Component c) {
        JPanel r = new JPanel(new BorderLayout());
        r.setOpaque(false);
        r.add(c, BorderLayout.WEST);
        return r;
    }

    /** A line on a coloured ground, as wide as there is room. */
    static JPanel bar(Component c, Function<Theme, java.awt.Color> ground) {
        JPanel p = new JPanel(new BorderLayout()) {
            private static final long serialVersionUID = 1L;

            @Override
            protected void paintComponent(Graphics g) {
                g.setColor(ground.apply(Theme.current()));
                g.fillRect(0, 0, getWidth(), getHeight());
            }
        };
        p.setOpaque(false);
        p.setBorder(BorderFactory.createEmptyBorder(Theme.SPACE_2, Theme.SPACE_3, Theme.SPACE_2, Theme.SPACE_3));
        p.add(c);
        return p;
    }

    static JPanel titled(String title, Component c) {
        JPanel p = new Stack();
        JLabel l = new JLabel(title);
        l.setFont(Theme.current().boldFont);
        p.add(l);
        p.add(c);
        return p;
    }

    /** Several lines to type in; as high as what is typed, the page around it scrolls. */
    static final class Area extends JTextArea {
        private static final long serialVersionUID = 1L;
        private final int least;

        Area(int leastLines) {
            least = leastLines;
            setLineWrap(true);
            setWrapStyleWord(true);
            setFocusTraversalKeys(java.awt.KeyboardFocusManager.FORWARD_TRAVERSAL_KEYS, null);
            setFocusTraversalKeys(java.awt.KeyboardFocusManager.BACKWARD_TRAVERSAL_KEYS, null);
        }

        @Override
        public void updateUI() {
            super.updateUI();
            setFont(Theme.current().baseFont);
            int g = Theme.current().scaled(5);
            setMargin(new Insets(g, g + 1, g, g + 1));                // one line is as high as a button
        }

        @Override
        public Dimension getPreferredSize() {
            Dimension d = super.getPreferredSize();
            Insets in = getInsets();
            return new Dimension(10, Math.max(d.height, least * getRowHeight() + in.top + in.bottom));
        }

        @Override
        public Dimension getPreferredScrollableViewportSize() {
            return getPreferredSize();
        }

        /** Another width has other lines. */
        @Override
        public void setBounds(int x, int y, int w, int h) {
            boolean other = w != getWidth();
            super.setBounds(x, y, w, h);
            if (other) {
                javax.swing.SwingUtilities.invokeLater(this::revalidate);
            }
        }

        /** The frame of a text field around it; the wheel goes on to the page. */
        javax.swing.JScrollPane box() {
            javax.swing.JScrollPane s = new javax.swing.JScrollPane(this, javax.swing.JScrollPane.VERTICAL_SCROLLBAR_NEVER,
                    javax.swing.JScrollPane.HORIZONTAL_SCROLLBAR_NEVER);
            s.addMouseWheelListener(e -> {
                Component up = javax.swing.SwingUtilities.getAncestorOfClass(javax.swing.JScrollPane.class, s);
                if (up != null) {
                    up.dispatchEvent(javax.swing.SwingUtilities.convertMouseEvent(s, e, up));
                }
            });
            return s;
        }
    }

    /** Things below each other, as wide as there is room. */
    static final class Stack extends JPanel {
        private static final long serialVersionUID = 1L;
        private final int gap;
        private int n;

        Stack() {
            this(5);
        }

        Stack(int gap) {
            super(new GridBagLayout() {
                private static final long serialVersionUID = 1L;

                /** A line that would like to be wider than there is room must not make every line as low as it can get. */
                @Override
                protected java.awt.GridBagLayoutInfo getLayoutInfo(java.awt.Container parent, int size) {
                    return super.getLayoutInfo(parent, PREFERREDSIZE);
                }
            });
            this.gap = gap;
            setOpaque(false);
        }

        @Override
        public Component add(Component c) {
            GridBagConstraints g = new GridBagConstraints();
            g.gridx = 0;
            g.gridy = n++;
            g.weightx = 1;
            g.fill = GridBagConstraints.HORIZONTAL;
            g.insets = new Insets(n == 1 ? 0 : gap, 0, 0, 0);
            add(c, g);
            return c;
        }
    }

    /** "History   2 lần, 200, cuối 14:01". */
    static final class Grid extends JPanel {
        private static final long serialVersionUID = 1L;
        private int n;

        Grid() {
            super(new GridBagLayout());
            setOpaque(false);
        }

        void line(String name, String value, Function<Theme, Theme.Token> tone) {
            GridBagConstraints g = new GridBagConstraints();
            g.gridy = n++;
            g.anchor = GridBagConstraints.NORTHWEST;
            g.insets = new Insets(2, 0, 2, Theme.SPACE_3);
            JLabel l = Ui.muted(name);
            Ui.sized(l, d -> new Dimension(Math.max(d.width, Theme.current().scaled(66)), d.height));
            add(l, g);
            g.weightx = 1;
            g.fill = GridBagConstraints.HORIZONTAL;
            g.insets = new Insets(2, 0, 2, 0);
            add(text(value, t -> t.baseFont, tone), g);
        }
    }

    /** The sections, a line between them; never wider than the pane. */
    static final class Column extends JPanel implements Scrollable {
        private static final long serialVersionUID = 1L;
        private int n;

        Column() {
            super(new GridBagLayout());
        }

        @Override
        public void updateUI() {
            super.updateUI();
            setBackground(Theme.current().surface);
        }

        @Override
        public void removeAll() {
            super.removeAll();
            n = 0;
        }

        void alone(Component c, int around) {
            JPanel p = new JPanel(new BorderLayout());
            p.setOpaque(false);
            p.setBorder(BorderFactory.createEmptyBorder(around, around, around, around));
            p.add(c);
            put(p);
        }

        void section(Component c, boolean first) {
            JPanel p = new JPanel(new BorderLayout()) {
                private static final long serialVersionUID = 1L;

                @Override
                protected void paintComponent(Graphics g) {
                    Theme t = Theme.current();
                    if (first) {
                        g.setColor(t.surfaceAlt);
                        g.fillRect(0, 0, getWidth(), getHeight());
                    }
                    g.setColor(t.border);
                    g.drawLine(0, first ? getHeight() - 1 : 0, getWidth(), first ? getHeight() - 1 : 0);
                }
            };
            p.setOpaque(false);
            p.setBorder(BorderFactory.createEmptyBorder(Theme.SPACE_3, Theme.SPACE_4, Theme.SPACE_3, Theme.SPACE_4));
            p.add(c);
            put(p);
        }

        private void put(Component c) {
            GridBagConstraints g = new GridBagConstraints();
            g.gridx = 0;
            g.gridy = n++;
            g.weightx = 1;
            g.fill = GridBagConstraints.HORIZONTAL;
            g.anchor = GridBagConstraints.NORTH;
            super.add(c, g);
        }

        void end() {
            GridBagConstraints g = new GridBagConstraints();
            g.gridx = 0;
            g.gridy = n++;
            g.weighty = 1;
            super.add(javax.swing.Box.createGlue(), g);
        }

        @Override
        public Dimension getPreferredScrollableViewportSize() {
            return getPreferredSize();
        }

        @Override
        public int getScrollableUnitIncrement(Rectangle r, int o, int d) {
            return 16;
        }

        @Override
        public int getScrollableBlockIncrement(Rectangle r, int o, int d) {
            return Math.max(16, r.height - 32);
        }

        @Override
        public boolean getScrollableTracksViewportWidth() {
            return true;
        }

        @Override
        public boolean getScrollableTracksViewportHeight() {
            return getParent() != null && getParent().getHeight() > getPreferredSize().height;
        }
    }
}
