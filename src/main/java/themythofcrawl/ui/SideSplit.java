package themythofcrawl.ui;

import java.awt.BorderLayout;
import java.awt.Component;
import java.awt.Dimension;
import java.awt.event.ComponentAdapter;
import java.awt.event.ComponentEvent;

import javax.swing.BorderFactory;
import javax.swing.JComponent;
import javax.swing.JPanel;
import javax.swing.JSplitPane;

import themythofcrawl.app.Prefs;
import themythofcrawl.ui.kit.BarButton;
import themythofcrawl.ui.theme.Theme;

/**
 * A page and the details beside it (or below it), which can be closed. The details take a third of a narrow window and never more than
 * they need; a size the user drags to is kept, one that only comes from the size of the window is not.
 */
final class SideSplit {
    final JSplitPane split;
    private final Prefs prefs;
    private final String key;
    private final JComponent side;
    private final boolean below;
    private Component main;
    /** V_16.25: a thin line in the place of the details while the user has them closed; null = the page has another way to open them. */
    private JComponent closed;
    BarButton again;
    private boolean on;
    private boolean filled = true;
    /** V_16.24: the details have the whole room for now. */
    private boolean grown;
    /** The size of the whole when it was divided last, and where the divider was put then. */
    private int divided, put;
    private int usual = 352, share = 32;

    /** {@code key}: under which it is remembered whether it is open, and how large. */
    SideSplit(Prefs prefs, String key, Component main, JComponent side) {
        this(prefs, key, main, side, false);
    }

    /** V_16.21 {@code below}: the details stand under the page, a bit less than half of it high. */
    SideSplit(Prefs prefs, String key, Component main, JComponent side, boolean below) {
        this.prefs = prefs;
        this.key = key;
        this.main = main;
        this.side = side;
        this.below = below;
        on = !"off".equals(prefs.get(key + "side"));
        split = new JSplitPane(below ? JSplitPane.VERTICAL_SPLIT : JSplitPane.HORIZONTAL_SPLIT, main, side);
        split.setResizeWeight(below ? 0.5 : 1);
        split.setBorder(BorderFactory.createEmptyBorder());
        split.addComponentListener(new ComponentAdapter() {
            @Override
            public void componentResized(ComponentEvent e) {
                divide();
            }
        });
        side.addComponentListener(new ComponentAdapter() {
            @Override
            public void componentResized(ComponentEvent e) {
                int w = size(side), at = split.getDividerLocation();
                if (open() && !grown && w > 0 && size(split) == divided && at != put && at + split.getDividerSize() + w == divided) {
                    put = at;
                    prefs.set(key + "side.w", String.valueOf(Math.round(w / Theme.current().scale)));
                }
            }
        });
        show();
    }

    /** V_16.21: the side is what is worked in: as wide as this, and up to this part of the whole in a narrow window. */
    SideSplit wide(int usual, int share) {
        this.usual = usual;
        this.share = share;
        divide();
        return this;
    }

    /**
     * V_16.25: details that were closed leave a line behind, right where they were. A click on it opens them.
     *
     * @param what how the user calls them, e.g. "Request / Response"
     */
    SideSplit reopen(String what, String key, Runnable open) {
        again = new BarButton("Mở khung " + what).glyph(Icons::chevronUp).look(BarButton.Look.BARE, t -> t.neutral);
        again.setToolTipText("Khung này đang đóng, bấm để mở lại" + (key.isEmpty() ? "" : " (" + key + ")"));
        again.putClientProperty(Reachable.NOT_LISTED, Boolean.TRUE);
        again.addActionListener(Ui.safe(e -> open.run()));
        closed = new JPanel(new BorderLayout()) {
            private static final long serialVersionUID = 1L;

            @Override
            public void updateUI() {
                super.updateUI();
                Theme t = Theme.current();
                setBackground(t.surfaceAlt);
                setBorder(BorderFactory.createMatteBorder(1, 0, 0, 0, t.border));
            }

            @Override
            public Dimension getPreferredSize() {
                return new Dimension(super.getPreferredSize().width, Theme.current().scaled(Theme.CONTROL) + 1);
            }
        };
        closed.add(again);
        JPanel both = new JPanel(new BorderLayout());
        both.setOpaque(false);
        split.setTopComponent(both);
        both.add(main, BorderLayout.CENTER);
        both.add(closed, BorderLayout.SOUTH);
        main = both;
        show();
        return this;
    }

    private int size(Component c) {
        return below ? c.getHeight() : c.getWidth();
    }

    boolean on() {
        return on;
    }

    /** V_16.21: whether there is anything to show in it. Without that it takes no room, and it comes back by itself. */
    void filled(boolean something) {
        if (filled != something) {
            filled = something;
            grown &= something;
            show();
        }
    }

    /** It is switched on, and there is something to show in it. */
    boolean open() {
        return on && filled;
    }

    void open(boolean open) {
        on = open;
        grown &= open;
        prefs.set(key + "side", on ? "on" : "off");
        show();
    }

    boolean grown() {
        return grown;
    }

    /** V_16.24: the details take the room of the page as well, until this is taken back, they are closed or there is nothing in them. */
    void grow(boolean all) {
        boolean g = all && open();
        if (grown != g) {
            grown = g;
            show();
        }
    }

    private void show() {
        side.setVisible(open());
        main.setVisible(!grown);
        if (closed != null) {
            closed.setVisible(!on && filled);
        }
        split.setDividerSize(open() && !grown ? 6 : 0);
        divide();
        split.revalidate();
    }

    private void divide() {
        int w = size(split);
        if (w <= 0 || !open() || grown) {
            return;
        }
        Theme t = Theme.current();
        String own = prefs.get(key + "side.w");
        boolean has = own != null && own.matches("\\d{1,5}");
        int least = t.scaled(below ? 160 : 240), std = below ? w * 48 / 100 : t.scaled(usual);
        int size = Math.max(least, Math.min(has ? t.scaled(Integer.parseInt(own)) : std, w * (has ? below ? 75 : Math.max(60, share) : below ? 48 : share) / 100));
        divided = w;
        put = w - split.getDividerSize() - size;
        split.setDividerLocation(put);
    }
}
