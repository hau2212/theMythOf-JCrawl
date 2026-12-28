package themythofcrawl.ui;

import java.awt.BorderLayout;
import java.awt.Component;
import java.awt.Dimension;
import java.awt.event.ComponentAdapter;
import java.awt.event.ComponentEvent;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.util.Arrays;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;

import javax.swing.BorderFactory;
import javax.swing.JPanel;
import javax.swing.JSplitPane;
import javax.swing.SwingUtilities;
import javax.swing.plaf.basic.BasicSplitPaneUI;

import themythofcrawl.ui.PairLook.Show;
import themythofcrawl.ui.kit.BarButton;
import themythofcrawl.ui.kit.OneRow;
import themythofcrawl.ui.kit.SegmentedToggle;
import themythofcrawl.ui.theme.Theme;

/**
 * V_16.24: a request and its response with the same buttons at the same place on every page that has them: Request / Cả hai / Response, beside
 * or below each other, and the whole room for them. Each side gets as narrow as {@link #LEAST} whatever the editor in it asks for (Burp's own
 * one asks for 500 pixels and more); pulled to the edge it is put away like with the button. Nothing is ever taken out of the window, so what
 * is typed, scrolled and chosen in the editors stays.
 */
final class TwoSides extends JPanel {
    private static final long serialVersionUID = 1L;
    /** The height of the two lines with the words and the buttons. */
    static final int ROW = 34;
    /** A side is never narrower or lower than this, and one that is let go this near to the edge is put away. */
    static final int LEAST = 120, LOW = 64, EDGE = 56;
    private static final int LINE = 6;

    private final transient PairLook look;
    private final OneRow ask, answer;
    private final JPanel left, right;
    final JSplitPane split;
    final SegmentedToggle which = new SegmentedToggle(Arrays.stream(Show.values()).map(s -> SegmentedToggle.Option.of(s.label, s.tip, t -> t.accent,
            (t, on) -> Icons.sides(on ? t.accent.text() : t.muted, t.scaled(14), s != Show.RESPONSE, s != Show.REQUEST))).toArray(SegmentedToggle.Option[]::new));
    final BarButton turn = BarButton.icon(Icons::stacked, "Đổi hướng hai khung"), zoom = BarButton.icon(Icons::grow, "Phóng to khung");
    private transient BooleanSupplier large = () -> false;
    private transient Consumer<Boolean> enlarge;
    private transient Runnable seen = () -> { };
    /** There is no response to look at, whatever was chosen. */
    private boolean asking;
    private boolean placing, dragged;
    /** The size when the line was put last. */
    private int divided;
    private transient OneRow at;

    /** {@code ask}, {@code answer}: the lines above the two; the buttons come to the right of what is there. */
    TwoSides(PairLook look, OneRow ask, Component request, OneRow answer, Component response) {
        super(new BorderLayout());
        this.look = look;
        this.ask = ask;
        this.answer = answer;
        left = side(ask, request);
        right = side(answer, response);
        which.setFixedHeight(Theme.CONTROL);
        which.onChange(i -> look.show(Show.values()[i]));
        turn.addActionListener(Ui.safe(e -> look.below(!look.below())));
        zoom.addActionListener(Ui.safe(e -> grow()));
        for (BarButton b : new BarButton[] {turn, zoom}) {
            b.putClientProperty(Reachable.NOT_LISTED, Boolean.TRUE);
        }
        split = new JSplitPane(JSplitPane.HORIZONTAL_SPLIT, left, right) {
            private static final long serialVersionUID = 1L;

            @Override
            public void updateUI() {
                super.updateUI();
                hands(this);                             // a theme makes another line
            }
        };
        split.setResizeWeight(0.5);
        split.setBorder(BorderFactory.createEmptyBorder());
        split.addComponentListener(new ComponentAdapter() {
            @Override
            public void componentResized(ComponentEvent e) {
                place();
            }
        });
        split.addPropertyChangeListener(JSplitPane.DIVIDER_LOCATION_PROPERTY, e -> keys());
        add(split, BorderLayout.CENTER);
        zoom.setVisible(false);
        look.uses(this);
        follow();
    }

    /** {@code now}: whether they have the whole room of the page; {@code set}: gives it to them, or takes it back. */
    TwoSides grows(BooleanSupplier now, Consumer<Boolean> set) {
        large = now;
        enlarge = set;
        follow();
        return this;
    }

    /** {@code r} runs whenever another side is seen. */
    void onSeen(Runnable r) {
        seen = r;
    }

    private static JPanel side(OneRow bar, Component viewer) {
        JPanel p = new JPanel(new BorderLayout());
        p.add(ListPage.framed(bar, t -> t.surface), BorderLayout.NORTH);
        p.add(viewer, BorderLayout.CENTER);
        p.setMinimumSize(new Dimension(Theme.current().scaled(LEAST), Theme.current().scaled(LOW)));
        p.setPreferredSize(new Dimension(Theme.current().scaled(300), Theme.current().scaled(LOW)));
        return p;
    }

    // ------------------------------------------------------------------ what is shown
    /** What stands there now: what was chosen, except that a request that was not sent yet has no response to show. */
    Show shown() {
        return asking && look.show() == Show.RESPONSE ? Show.REQUEST : look.show();
    }

    boolean below() {
        return look.below();
    }

    /** {@code on}: this request has no response, it waits to be let go. */
    void asking(boolean on) {
        if (asking != on) {
            asking = on;
            follow();
        }
    }

    /** Request, both, response, request... */
    void next() {
        Show[] all = Show.values();
        look.show(all[(shown().ordinal() + 1) % all.length]);
    }

    boolean grown() {
        return large.getAsBoolean();
    }

    void grow() {
        if (enlarge != null) {
            enlarge.accept(!large.getAsBoolean());
            follow();
        }
    }

    /** In a window of its own nobody else listens to the two keys. */
    void keys(javax.swing.JComponent window) {
        key(window, KEY_NEXT, this::next);
        key(window, KEY_GROW, this::grow);
    }

    static final String KEY_NEXT = "ctrl alt R", KEY_GROW = "ctrl alt 4";

    private static void key(javax.swing.JComponent c, String stroke, Runnable r) {
        c.getInputMap(WHEN_ANCESTOR_OF_FOCUSED_COMPONENT).put(javax.swing.KeyStroke.getKeyStroke(stroke), stroke);
        c.getActionMap().put(stroke, new javax.swing.AbstractAction() {
            private static final long serialVersionUID = 1L;

            @Override
            public void actionPerformed(java.awt.event.ActionEvent e) {
                r.run();
            }
        });
    }

    /** The choice changed, here or on the page that shares it. */
    void follow() {
        Show s = shown();
        boolean below = look.below(), big = large.getAsBoolean();
        which.setSelectedIndex(s.ordinal(), false);
        turn.glyph(below ? Icons::beside : Icons::stacked);
        turn.setToolTipText(below ? "Đặt cạnh nhau" : "Đặt request ở trên, response ở dưới: mỗi bên được hết bề ngang");
        turn.setEnabled(s == Show.BOTH);
        zoom.setVisible(enlarge != null);
        ask.want(zoom, enlarge != null);
        answer.want(zoom, enlarge != null);
        zoom.glyph(big ? Icons::shrink : Icons::grow);
        zoom.look(big ? BarButton.Look.TINT : BarButton.Look.PLAIN, big ? t -> t.accent : null);
        zoom.setToolTipText(big ? "Thu khung về như cũ (Ctrl+Alt+4)" : "Phóng to: khung này chiếm cả phần bảng ở trên (Ctrl+Alt+4)");
        placing = true;
        try {
            left.setVisible(s != Show.RESPONSE);
            right.setVisible(s != Show.REQUEST);
            split.setDividerSize(s == Show.BOTH ? Theme.current().scaled(LINE) : 0);
            int way = below ? JSplitPane.VERTICAL_SPLIT : JSplitPane.HORIZONTAL_SPLIT;
            if (split.getOrientation() != way) {
                split.setOrientation(way);
            }
        } finally {
            placing = false;
        }
        place();
        seen.run();
        split.revalidate();
        split.repaint();
    }

    // ------------------------------------------------------------------ where the line is
    private int length() {
        return look.below() ? split.getHeight() : split.getWidth();
    }

    private int least() {
        return Theme.current().scaled(look.below() ? LOW : LEAST);
    }

    /** Puts the line where it belongs at this size, and the buttons on the line that is at the top right. */
    private void place() {
        int all = length() - split.getDividerSize(), first = all;
        if (shown() == Show.BOTH && all > 0) {
            first = all <= 2 * least() ? all / 2 : Math.max(least(), Math.min(all - least(), (int) Math.round(all * look.part())));
            placing = true;
            try {
                divided = length();
                split.setDividerLocation(first);
            } finally {
                placing = false;
            }
        }
        int rest = all - first;
        buttons(shown() == Show.REQUEST || shown() == Show.BOTH && (look.below() || all > 0 && rest < room() && rest < first) ? ask : answer);
    }

    /** What the buttons need when they have only their icons, and a few words beside them. */
    private int room() {
        Theme t = Theme.current();
        return which.slimWidth() + turn.getPreferredSize().width + (enlarge == null ? 0 : zoom.getPreferredSize().width) + t.scaled(110);
    }

    private void buttons(OneRow to) {
        if (at == to) {
            return;
        }
        if (at != null) {
            at.remove(which);
            at.remove(turn);
            at.remove(zoom);
            at.revalidate();
            at.repaint();
        }
        at = to;
        to.right(which, turn, zoom);
        to.revalidate();
        to.repaint();
    }

    /** The line itself: pulled, let go at the edge, clicked twice. */
    private void hands(JSplitPane split) {
        if (!(split.getUI() instanceof BasicSplitPaneUI ui) || ui.getDivider() == null) {
            return;
        }
        MouseAdapter hand = new MouseAdapter() {
            @Override
            public void mousePressed(MouseEvent e) {
                dragged = false;
            }

            @Override
            public void mouseDragged(MouseEvent e) {
                dragged = true;
            }

            @Override
            public void mouseReleased(MouseEvent e) {
                if (dragged && SwingUtilities.isLeftMouseButton(e)) {
                    dragged = false;
                    java.awt.Point p = SwingUtilities.convertPoint(e.getComponent(), e.getPoint(), split);
                    SwingUtilities.invokeLater(() -> letGo(look.below() ? p.y : p.x));       // after the line itself has been put there
                }
            }

            @Override
            public void mouseClicked(MouseEvent e) {
                if (e.getClickCount() == 2 && SwingUtilities.isLeftMouseButton(e)) {
                    look.part(0.5);
                }
            }
        };
        ui.getDivider().addMouseListener(hand);
        ui.getDivider().addMouseMotionListener(hand);
    }

    /** The mouse let go of the line at {@code hand}. */
    void letGo(int hand) {
        int edge = Theme.current().scaled(EDGE);
        if (shown() != Show.BOTH) {
            return;
        }
        if (hand < edge) {
            look.show(Show.RESPONSE);
        } else if (hand > length() - edge) {
            look.show(Show.REQUEST);
        } else {
            keep();
        }
    }

    /** Moved with the arrow keys: the window has the same size and nobody pulls. */
    private void keys() {
        if (!placing && !dragged && split.isFocusOwner() && shown() == Show.BOTH && length() == divided) {
            keep();
        }
    }

    private void keep() {
        int all = length() - split.getDividerSize();
        if (all > 0) {
            look.part(split.getDividerLocation() / (double) all);
        }
    }
}
