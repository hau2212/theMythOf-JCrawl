package themythofcrawl.ui;

import java.awt.BorderLayout;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.awt.FontMetrics;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.Rectangle;
import java.awt.RenderingHints;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.awt.image.BufferedImage;
import java.util.List;
import java.util.function.Function;

import javax.accessibility.AccessibleRole;
import javax.swing.BorderFactory;
import javax.swing.Icon;
import javax.swing.JButton;
import javax.swing.JComponent;
import javax.swing.JPanel;
import javax.swing.JRadioButton;

import themythofcrawl.client.ClientBook;
import themythofcrawl.ui.kit.BarButton;
import themythofcrawl.ui.kit.Drawn;
import themythofcrawl.ui.kit.OneRow;
import themythofcrawl.ui.kit.WrappedText;
import themythofcrawl.ui.theme.Theme;

/** V_16.25: the painted parts of the page Khách hàng and its dialogs. EDT. */
final class ClientParts {
    private ClientParts() {
    }

    // ------------------------------------------------------------------ a sentence with buttons
    /** What the user should know, an edge in its colour, and what can be done about it. */
    static JComponent notice(String text, Function<Theme, Theme.Token> tone, JButton... buttons) {
        JPanel p = new JPanel(new BorderLayout(Theme.SPACE_3, 0)) {
            private static final long serialVersionUID = 1L;

            @Override
            protected void paintComponent(Graphics g) {
                Theme.Token t = tone.apply(Theme.current());
                g.setColor(t.fill());
                g.fillRect(0, 0, getWidth(), getHeight());
                g.setColor(t.solidFill());
                g.fillRect(0, 0, 4, getHeight());
            }
        };
        p.setOpaque(false);
        p.setBorder(BorderFactory.createEmptyBorder(6, Theme.SPACE_3 + 4, 6, Theme.SPACE_3));
        JPanel middle = new JPanel(new java.awt.GridBagLayout());                            // level with the buttons
        middle.setOpaque(false);
        java.awt.GridBagConstraints c = new java.awt.GridBagConstraints();
        c.weightx = 1;
        c.fill = java.awt.GridBagConstraints.HORIZONTAL;
        middle.add(WrappedText.body(text, 300), c);
        p.add(middle, BorderLayout.CENTER);
        if (buttons.length > 0) {
            JPanel b = Ui.flow(FlowLayout.RIGHT, buttons);
            b.setOpaque(false);
            JPanel box = new JPanel(new java.awt.GridBagLayout());
            box.setOpaque(false);
            box.add(b);
            p.add(box, BorderLayout.EAST);
        }
        return p;
    }

    // ------------------------------------------------------------------ the file
    /** The green sign of Excel, the name of the file, below it what has happened to it. */
    static final class FileLine extends Drawn implements OneRow.Elastic {
        private static final long serialVersionUID = 1L;
        private String name = "", says = "";

        FileLine() {
            super(AccessibleRole.LABEL);
            addMouseListener(new MouseAdapter() { });                                        // for the tooltip
        }

        void set(String name, String says, String path) {
            if (!name.equals(this.name) || !says.equals(this.says)) {
                this.name = name;
                this.says = says;
                getAccessibleContext().setAccessibleName(name + ". " + says);
                revalidate();
                repaint();
            }
            setToolTipText(path.isEmpty() ? null : path);
        }

        String says() {
            return says;
        }

        String name() {
            return name;
        }

        private int text() {
            return Theme.current().scaled(48);
        }

        @Override
        public int leastWidth() {
            return Theme.current().scaled(150);
        }

        @Override
        public int bestWidth() {
            Theme t = Theme.current();
            return text() + Math.max(getFontMetrics(t.boldFont).stringWidth(name), getFontMetrics(t.smallFont).stringWidth(says)) + 4;
        }

        @Override
        public Dimension getPreferredSize() {
            return new Dimension(bestWidth(), Theme.current().scaled(44));
        }

        @Override
        public Dimension getMinimumSize() {
            return new Dimension(leastWidth(), Theme.current().scaled(44));
        }

        @Override
        protected void paintComponent(Graphics g0) {
            Graphics2D g = (Graphics2D) g0.create();
            CompareTable.quality(g);
            Theme t = Theme.current();
            int s = t.scaled(36), y = (getHeight() - s) / 2, i = t.scaled(20);
            g.setColor(t.success.solidFill());
            g.fillRoundRect(0, y, s, s, 8, 8);
            Icon x = Icons.excel(t.success.onSolid(), i);
            x.paintIcon(this, g, (s - x.getIconWidth()) / 2, y + (s - x.getIconHeight()) / 2);
            int room = getWidth() - text();
            FontMetrics b = g.getFontMetrics(t.boldFont), m = g.getFontMetrics(t.smallFont);
            int top = (getHeight() - b.getHeight() - m.getHeight()) / 2;
            g.setFont(t.boldFont);
            g.setColor(t.fg);
            g.drawString(BarButton.clip(name, b, room), text(), top + b.getAscent());
            g.setFont(t.smallFont);
            g.setColor(t.muted);
            g.drawString(BarButton.clip(says, m, room), text(), top + b.getHeight() + m.getAscent());
            g.dispose();
        }
    }

    // ------------------------------------------------------------------ what the client has said
    /** Words of the client in a box with an edge in the colour of what they are. */
    static JComponent said(String text, Function<Theme, Theme.Token> tone) {
        JPanel p = new JPanel(new BorderLayout()) {
            private static final long serialVersionUID = 1L;

            @Override
            protected void paintComponent(Graphics g0) {
                Graphics2D g = (Graphics2D) g0.create();
                g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
                Theme t = Theme.current();
                Theme.Token c = tone.apply(t);
                g.setColor(t.bg);
                g.fillRoundRect(0, 0, getWidth() - 1, getHeight() - 1, 8, 8);
                g.setColor(c.border());
                g.drawRoundRect(0, 0, getWidth() - 1, getHeight() - 1, 8, 8);
                g.setClip(new Rectangle(0, 0, 4, getHeight()));
                g.setColor(c.solidFill());
                g.fillRoundRect(0, 0, 12, getHeight(), 8, 8);
                g.dispose();
            }
        };
        p.setOpaque(false);
        p.setBorder(BorderFactory.createEmptyBorder(Theme.SPACE_2 + 2, Theme.SPACE_4, Theme.SPACE_2 + 2, Theme.SPACE_3));
        WrappedText w = SidePane.text(text, t -> t.baseFont, null);
        w.setFocusable(true);                                                                // can be marked and copied
        w.setHighlighter(new javax.swing.text.DefaultHighlighter());
        w.getAccessibleContext().setAccessibleName("Lời khách");
        p.add(w);
        return p;
    }

    // ------------------------------------------------------------------ a picture
    /** A picture as wide as there is room, never larger than it is; a click shows all of it. */
    static final class Shot extends Drawn {
        private static final long serialVersionUID = 1L;
        private static final int MOST = 420;
        private transient BufferedImage image;
        private boolean reading = true;

        Shot(String name, Runnable open) {
            super(AccessibleRole.ICON);
            getAccessibleContext().setAccessibleName(name);
            setToolTipText("Bấm để xem lớn");
            setCursor(java.awt.Cursor.getPredefinedCursor(java.awt.Cursor.HAND_CURSOR));
            addMouseListener(new MouseAdapter() {
                @Override
                public void mouseClicked(MouseEvent e) {
                    if (image != null) {
                        Ui.runSafe(Shot.this, open);
                    }
                }
            });
        }

        void put(BufferedImage i) {
            image = i;
            reading = false;
            revalidate();
            repaint();
        }

        boolean there() {
            return image != null;
        }

        private int high(int w) {
            Theme t = Theme.current();
            return image == null ? t.scaled(60) : Math.min(t.scaled(MOST), Math.max(1, (int) Math.round(image.getHeight() * scale(w))));
        }

        private double scale(int w) {
            Theme t = Theme.current();
            return Math.min(t.scale, w / (double) image.getWidth());
        }

        @Override
        public Dimension getPreferredSize() {
            int w = getWidth() > 0 ? getWidth() : 300;
            return new Dimension(200, high(w));
        }

        @Override
        public Dimension getMinimumSize() {
            return new Dimension(10, getPreferredSize().height);
        }

        @Override
        public void setBounds(int x, int y, int w, int h) {
            boolean other = w != getWidth();
            super.setBounds(x, y, w, h);
            if (other) {
                javax.swing.SwingUtilities.invokeLater(this::revalidate);                    // its height follows its width
            }
        }

        @Override
        protected void paintComponent(Graphics g0) {
            Graphics2D g = (Graphics2D) g0.create();
            CompareTable.quality(g);
            g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BICUBIC);
            Theme t = Theme.current();
            int w = getWidth(), h = getHeight();
            if (image == null) {
                g.setColor(t.surfaceAlt);
                g.fillRect(0, 0, w, h);
                g.setColor(t.muted);
                g.setFont(t.smallFont);
                g.drawString(reading ? "Đang đọc ảnh" : "Không đọc được ảnh này", Theme.SPACE_3, h / 2 + 4);
            } else {
                double f = scale(w);
                int iw = (int) Math.round(image.getWidth() * f), ih = (int) Math.round(image.getHeight() * f);
                g.clipRect(0, 0, w, h);
                g.drawImage(image, 0, 0, iw, ih, null);
                g.setColor(t.border);
                g.drawRect(0, 0, Math.min(w, iw) - 1, Math.min(h, ih) - 1);
                if (ih > h) {                                                                // there is more of it
                    String more = "Còn nữa, bấm để xem hết";
                    g.setFont(t.smallFont);
                    FontMetrics m = g.getFontMetrics();
                    int bh = m.getHeight() + 8;
                    g.setColor(t.surface);
                    g.fillRect(0, h - bh, w, bh);
                    g.setColor(t.border);
                    g.drawLine(0, h - bh, w, h - bh);
                    g.setColor(t.muted);
                    g.drawString(BarButton.clip(more, m, w - 2 * Theme.SPACE_2), Theme.SPACE_2, h - bh + 4 + m.getAscent());
                }
            }
            g.dispose();
        }
    }

    // ------------------------------------------------------------------ how the file is arranged
    /** One way to arrange the file: a small drawing of it, its name, what is good about it. */
    static final class LayoutCard extends JRadioButton {
        private static final long serialVersionUID = 1L;
        private static final int PAD = 10, SKETCH = 72;
        private final transient ClientBook.Layout layout;
        private final String about;

        LayoutCard(ClientBook.Layout layout, String about) {
            super(layout.label);
            this.layout = layout;
            this.about = about;
            setOpaque(false);
            setRolloverEnabled(true);
            setCursor(java.awt.Cursor.getPredefinedCursor(java.awt.Cursor.HAND_CURSOR));
            getAccessibleContext().setAccessibleDescription(about);
        }

        ClientBook.Layout way() {
            return layout;
        }

        private int[] heights(int w) {
            Theme t = Theme.current();
            FontMetrics b = getFontMetrics(t.boldFont), m = getFontMetrics(t.smallFont);
            int lines = TickTable.lines(about, m, Math.max(40, w - 2 * PAD), 3).size();
            return new int[] {t.scaled(SKETCH), b.getHeight(), lines * m.getHeight()};
        }

        @Override
        public Dimension getPreferredSize() {
            int[] h = heights(getWidth() > 0 ? getWidth() : Theme.current().scaled(210));
            return new Dimension(Theme.current().scaled(180), 2 * PAD + h[0] + Theme.SPACE_2 + h[1] + 4 + h[2]);
        }

        @Override
        public Dimension getMinimumSize() {
            return new Dimension(Theme.current().scaled(110), getPreferredSize().height);
        }

        @Override
        protected void paintComponent(Graphics g0) {
            Graphics2D g = (Graphics2D) g0.create();
            CompareTable.quality(g);
            Theme t = Theme.current();
            int w = getWidth(), h = getHeight();
            boolean on = isSelected();
            g.setColor(on ? t.accent.fill() : getModel().isRollover() ? t.hover : t.surface);
            g.fillRoundRect(1, 1, w - 3, h - 3, 10, 10);
            g.setColor(on || isFocusOwner() ? t.accent.solidFill() : t.border);
            g.setStroke(new java.awt.BasicStroke(on ? 2f : 1f));
            g.drawRoundRect(1, 1, w - 3, h - 3, 10, 10);
            int[] hs = heights(w);
            sketch((Graphics2D) g.create(PAD, PAD, w - 2 * PAD, hs[0]), w - 2 * PAD, hs[0]);
            FontMetrics b = g.getFontMetrics(t.boldFont), m = g.getFontMetrics(t.smallFont);
            int y = PAD + hs[0] + Theme.SPACE_2;
            g.setFont(t.boldFont);
            g.setColor(t.fg);
            g.drawString(BarButton.clip(getText(), b, w - 2 * PAD), PAD, y + b.getAscent());
            y += b.getHeight() + 4;
            g.setFont(t.smallFont);
            g.setColor(on ? t.fg : t.muted);
            for (String s : TickTable.lines(about, m, w - 2 * PAD, 3)) {
                g.drawString(s, PAD, y + m.getAscent());
                y += m.getHeight();
            }
            g.dispose();
        }

        /** Paper is white and the cell to write in is yellow, in the dark theme too: that is what the client gets. */
        private void sketch(Graphics2D g, int w, int h) {
            java.awt.Color paper = ClientBook.colour("paper"), ink = ClientBook.colour("ink"), grey = ClientBook.colour("line"), soft = ClientBook.colour("soft"), yellow = ClientBook.colour("answer");
            g.setColor(paper);
            g.fillRoundRect(0, 0, w, h, 4, 4);
            int p = Math.max(3, h / 14), in = w - 2 * p;
            int right = w - p, third = in * 2 / 5;
            switch (layout) {
                case PAGES -> {
                    card(g, p, p, in, third, ink, grey, yellow, h / 5);
                    g.setColor(soft);
                    g.fillRect(p, p + h / 5 + 3, in, h * 11 / 20);
                    for (int i = 0; i < 4; i++) {
                        g.setColor(i == 1 ? ink : grey);
                        g.fillRect(p + i * (in / 10 + 3), h - p - h / 12, in / 10, h / 12);
                    }
                }
                case ONE -> {
                    for (int i = 0; i < 2; i++) {
                        int y = p + i * (h - p) / 2;
                        card(g, p, y, in, third, ink, grey, yellow, h / 5);
                        g.setColor(soft);
                        g.fillRect(p, y + h / 5 + 3, in, h / 6);
                    }
                }
                default -> {
                    g.setColor(ink);
                    g.fillRect(p, p, in, h / 10);
                    int rh = (h - 2 * p - h / 10) / 3;
                    for (int i = 0; i < 3; i++) {
                        int y = p + h / 10 + 3 + i * rh;
                        g.setColor(grey);
                        g.fillRect(p, y, in / 8, rh - 3);
                        g.fillRect(p + in / 8 + 3, y, in / 4, rh - 3);
                        g.setColor(soft);
                        g.fillRect(p + in / 8 + in / 4 + 6, y, in / 4, rh - 3);
                        g.setColor(yellow);
                        g.fillRect(p + in / 8 + in / 2 + 9, y, right - (p + in / 8 + in / 2 + 9), rh - 3);
                    }
                }
            }
            g.dispose();
        }

        private static void card(Graphics2D g, int x, int y, int w, int third, java.awt.Color ink, java.awt.Color grey, java.awt.Color yellow, int h) {
            g.setColor(ink);
            g.fillRect(x, y, w - third - 6, Math.max(2, h / 4));
            g.setColor(grey);
            g.fillRect(x, y + h / 2, (w - third) * 3 / 4, Math.max(2, h / 4));
            g.setColor(yellow);
            g.fillRect(x + w - third, y, third, h);
        }
    }

    /** The three ways beside each other. */
    static JComponent cards(List<LayoutCard> l) {
        JPanel p = new JPanel(new java.awt.GridLayout(1, l.size(), Theme.SPACE_2, 0));
        p.setOpaque(false);
        javax.swing.ButtonGroup g = new javax.swing.ButtonGroup();
        l.forEach(c -> {
            g.add(c);
            p.add(c);
        });
        return p;
    }
}
