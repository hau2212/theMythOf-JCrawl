package themythofcrawl.ui;

import java.awt.Color;
import java.awt.Container;
import java.awt.Cursor;
import java.awt.Dimension;
import java.awt.Font;
import java.awt.FontMetrics;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.LayoutManager;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;
import java.util.function.Function;

import javax.swing.BorderFactory;
import javax.swing.ButtonGroup;
import javax.swing.JPanel;
import javax.swing.JToggleButton;
import javax.swing.plaf.basic.BasicToggleButtonUI;

import themythofcrawl.app.Compare.Group;
import themythofcrawl.app.Compare.View;
import themythofcrawl.ui.kit.BarButton;
import themythofcrawl.ui.theme.Theme;

/**
 * V_16.16: the groups of "Đối chiếu" with their numbers. The four that ask for something are cards, the three that are done or put aside
 * are small. Together they are every API there is. Left and right go from one to the next.
 */
final class CompareCards extends JPanel {
    private static final long serialVersionUID = 1L;

    private record Say(String title, String more, String tip, Function<Theme, Theme.Token> colour) {
    }

    private static final Map<Group, Say> SAYS = new EnumMap<>(Map.of(
            Group.HISTORY, new Say("Có trong history", "chưa có trong extension", "Trình duyệt đã gọi mà JCrawl chưa có. Thêm vào được, không gửi lại", t -> t.accent),
            Group.PUSH, new Say("Có trong extension", "chưa lên server", "Round chưa có. Đẩy đúng bản đã lưu, không gửi lại tới site", t -> t.send),
            Group.SERVER, new Say("Có trên server", "chưa có trong extension", "Round có mà JCrawl chưa có", t -> t.teal),
            Group.UNSURE, new Say("Chưa chắc", "là một hay nhiều API", "Trả lời rồi thì các API này mới vào ba nhóm bên trái", t -> t.dup),
            Group.SAME, new Say("Khớp", "", "Không cần làm gì", t -> t.success),
            Group.LATER, new Say("Để sau", "", "Bạn đã để lại, tắt Burp mở lại vẫn còn", t -> t.info),
            Group.IGNORED, new Say("Bỏ qua", "", "Bạn đã bỏ qua kèm lý do, đưa về lại được", t -> t.neutral)));

    private final Map<Group, Card> cards = new EnumMap<>(Group.class);
    private final Consumer<Group> chosen;

    CompareCards(Consumer<Group> chosen) {
        this.chosen = chosen;
        setOpaque(false);
        setLayout(new Lay());
        setBorder(BorderFactory.createEmptyBorder(Theme.SPACE_2, Theme.SPACE_3, Theme.SPACE_2, Theme.SPACE_3));
        ButtonGroup one = new ButtonGroup();
        for (Group g : Group.values()) {
            Card c = new Card(g, SAYS.get(g));
            cards.put(g, c);
            one.add(c);
            add(c);
            c.addActionListener(Ui.safe(e -> chosen.accept(g)));
            Ui.key(c, "LEFT", () -> step(g, -1));
            Ui.key(c, "RIGHT", () -> step(g, 1));
        }
        cards.get(Group.HISTORY).setSelected(true);
        addComponentListener(new java.awt.event.ComponentAdapter() {
            @Override
            public void componentResized(java.awt.event.ComponentEvent e) {
                if (getPreferredSize().height != getHeight()) {
                    revalidate();                            // one row became two, or the other way round
                }
            }
        });
    }

    static String title(Group g) {
        Say s = SAYS.get(g);
        return s.more.isEmpty() ? s.title : s.title + ", " + s.more;
    }

    private void step(Group g, int by) {
        Group[] all = Group.values();
        Card c = cards.get(all[Math.floorMod(g.ordinal() + by, all.length)]);
        c.requestFocusInWindow();
        c.doClick(0);
    }

    void choose(Group g) {
        cards.get(g).setSelected(true);
        chosen.accept(g);
    }

    JToggleButton card(Group g) {
        return cards.get(g);
    }

    /** Null = not known yet. A place nobody could ask has no number: 0 would say that all is well. */
    void show(View v) {
        cards.forEach((g, c) -> {
            boolean known = v != null && (g != Group.HISTORY || v.history()) && (g != Group.PUSH && g != Group.SERVER || v.server());
            c.number(known ? String.valueOf(v.count(g)) : "-");
        });
        revalidate();
    }

    private static final class Card extends JToggleButton {
        private static final long serialVersionUID = 1L;
        private final transient Say say;
        private final boolean small;
        private String number = "-";

        Card(Group g, Say say) {
            this.say = say;
            small = g.compareTo(Group.UNSURE) > 0;
            setToolTipText(say.tip);
            setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
            name();
        }

        void number(String n) {
            if (!n.equals(number)) {
                number = n;
                name();
                repaint();
            }
        }

        private void name() {
            String s = say.title + (say.more.isEmpty() ? "" : ", " + say.more) + ": " + (number.equals("-") ? "chưa biết" : number);
            getAccessibleContext().setAccessibleName(s);
            putClientProperty(Reachable.NOT_LISTED, Boolean.TRUE);
        }

        @Override
        public void updateUI() {
            setUI(new BasicToggleButtonUI());
            setBorder(null);
            setOpaque(false);
            setContentAreaFilled(false);
            setFocusPainted(false);
            setRolloverEnabled(true);
        }

        private Font big(Theme t) {
            return t.headingFont.deriveFont(t.headingFont.getSize2D() * 1.25f);
        }

        /** With all its words. */
        int full() {
            Theme t = Theme.current();
            if (small) {
                return 42 + getFontMetrics(t.baseFont).stringWidth(say.title) + getFontMetrics(t.boldFont).stringWidth(number);
            }
            return 44 + getFontMetrics(big(t)).stringWidth(number)
                    + Math.max(getFontMetrics(t.boldFont).stringWidth(say.title), getFontMetrics(t.smallFont).stringWidth(say.more));
        }

        @Override
        public Dimension getPreferredSize() {
            Theme t = Theme.current();
            return new Dimension(full(), small ? t.scaled(Theme.CONTROL) : getFontMetrics(t.boldFont).getHeight() + getFontMetrics(t.smallFont).getHeight() + 14);
        }

        @Override
        protected void paintComponent(Graphics g0) {
            Graphics2D g = (Graphics2D) g0.create();
            CompareTable.quality(g);
            Theme t = Theme.current();
            Theme.Token k = say.colour.apply(t);
            int w = getWidth(), h = getHeight(), round = small ? h : Theme.ROUND * 2;
            boolean on = isSelected();
            g.setColor(on ? k.fill() : getModel().isRollover() ? t.hover : t.surface);
            g.fillRoundRect(0, 0, w - 1, h - 1, round, round);
            Color edge = on || isFocusOwner() ? k.solidFill() : t.border;
            g.setColor(edge);
            g.drawRoundRect(0, 0, w - 1, h - 1, round, round);
            if (isFocusOwner()) {
                g.drawRoundRect(1, 1, w - 3, h - 3, round - 1, round - 1);
            }
            if (small) {
                g.setColor(k.solidFill());
                g.fillOval(11, h / 2 - 3, 7, 7);
                int x = 24;
                x = text(g, t.baseFont, t.fg, say.title, x, h, w - x) + 6;
                text(g, t.boldFont, t.fg, number, x, h, w - x);
            } else {
                java.awt.Shape clip = g.getClip();
                g.clipRect(0, 0, 5, h);
                g.setColor(k.solidFill());
                g.fillRoundRect(0, 0, w - 1, h, round, round);
                g.setClip(clip);
                Font big = big(t);
                int x = text(g, big, t.fg, number, 16, h, w - 16) + 12;
                FontMetrics a = g.getFontMetrics(t.boldFont), b = g.getFontMetrics(t.smallFont);
                int y = (h - a.getHeight() - b.getHeight()) / 2;
                g.setFont(t.boldFont);
                g.setColor(t.fg);
                g.drawString(BarButton.clip(say.title, a, w - x - 8), x, y + a.getAscent());
                g.setFont(t.smallFont);
                g.setColor(t.muted);
                g.drawString(BarButton.clip(say.more, b, w - x - 8), x, y + a.getHeight() + b.getAscent());
            }
            g.dispose();
        }

        private static int text(Graphics2D g, Font f, Color c, String s, int x, int h, int room) {
            FontMetrics fm = g.getFontMetrics(f);
            String say = BarButton.clip(s, fm, Math.max(10, room));
            g.setFont(f);
            g.setColor(c);
            g.drawString(say, x, (h - fm.getHeight()) / 2 + fm.getAscent());
            return x + fm.stringWidth(say);
        }
    }

    /** One row; on a narrow window the small ones go below. The cards share what there is. */
    private final class Lay implements LayoutManager {
        @Override
        public void addLayoutComponent(String name, java.awt.Component c) {
            // by group
        }

        @Override
        public void removeLayoutComponent(java.awt.Component c) {
            // by group
        }

        private List<Card> of(boolean small) {
            List<Card> l = new ArrayList<>(cards.values());
            l.removeIf(c -> c.small != small);
            return l;
        }

        private int width(boolean small) {
            return of(small).stream().mapToInt(c -> c.getPreferredSize().width + Theme.SPACE_2).sum() - Theme.SPACE_2;
        }

        private boolean two(int w) {
            return w > 0 && w < width(false) * 3 / 4 + width(true) + Theme.SPACE_6;
        }

        private int inner(Container p) {
            return p.getWidth() - p.getInsets().left - p.getInsets().right;
        }

        @Override
        public Dimension preferredLayoutSize(Container p) {
            java.awt.Insets in = p.getInsets();
            int h = cards.get(Group.HISTORY).getPreferredSize().height;
            if (two(inner(p))) {
                h += Theme.SPACE_2 + cards.get(Group.SAME).getPreferredSize().height;
            }
            return new Dimension(width(false) + Theme.SPACE_6 + width(true) + in.left + in.right, h + in.top + in.bottom);
        }

        @Override
        public Dimension minimumLayoutSize(Container p) {
            return new Dimension(0, preferredLayoutSize(p).height);
        }

        @Override
        public void layoutContainer(Container p) {
            java.awt.Insets in = p.getInsets();
            int w = inner(p), h = cards.get(Group.HISTORY).getPreferredSize().height, low = cards.get(Group.SAME).getPreferredSize().height;
            boolean two = two(w);
            int room = two ? w : w - width(true) - Theme.SPACE_6, need = width(false), x = in.left;
            for (Card c : of(false)) {
                int cw = need <= room ? c.getPreferredSize().width : (int) (c.getPreferredSize().width * (long) (room - 3 * Theme.SPACE_2) / Math.max(1, need - 3 * Theme.SPACE_2));
                c.setBounds(x, in.top, cw, h);
                x += cw + Theme.SPACE_2;
            }
            x = two ? in.left : in.left + w - width(true);
            for (Card c : of(true)) {
                int cw = c.getPreferredSize().width;
                c.setBounds(x, two ? in.top + h + Theme.SPACE_2 : in.top + (h - low) / 2, cw, low);
                x += cw + Theme.SPACE_2;
            }
        }
    }
}
