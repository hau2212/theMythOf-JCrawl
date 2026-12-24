package themythofcrawl.ui;

import java.awt.Component;
import java.awt.Container;
import java.awt.Dimension;
import java.awt.Insets;
import java.awt.LayoutManager2;
import java.awt.Rectangle;
import java.util.IdentityHashMap;
import java.util.Map;

import javax.swing.BorderFactory;
import javax.swing.JPanel;
import javax.swing.Scrollable;

import themythofcrawl.ui.theme.Theme;

/**
 * V_16.17: cards of a page: two beside each other with the same height while there is room, else below each other. {@link #WIDE} ones take the
 * whole width. Never wider than the window; the text in them wraps.
 */
final class CardStack extends JPanel implements Scrollable {
    private static final long serialVersionUID = 1L;
    static final Object WIDE = "wide";
    private static final int TWO = 900;

    CardStack() {
        super(new Lay());
        setBorder(BorderFactory.createEmptyBorder(Theme.SPACE_4, Theme.SPACE_4, Theme.SPACE_4, Theme.SPACE_4));
    }

    @Override
    public void updateUI() {
        super.updateUI();
        setBackground(Theme.current().bg);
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

    private static final class Lay implements LayoutManager2 {
        private final Map<Component, Boolean> wide = new IdentityHashMap<>();

        @Override
        public void addLayoutComponent(Component c, Object how) {
            wide.put(c, how == WIDE);
        }

        @Override
        public void addLayoutComponent(String name, Component c) {
            wide.put(c, false);
        }

        @Override
        public void removeLayoutComponent(Component c) {
            wide.remove(c);
        }

        /** Puts everything in place for this width; returns the height it takes. */
        private int place(Container p, int width) {
            Theme t = Theme.current();
            Insets in = p.getInsets();
            int gap = Theme.SPACE_4, room = Math.max(200, width - in.left - in.right), y = in.top;
            boolean two = room >= t.scaled(TWO);
            Component left = null;
            for (int i = 0; i < p.getComponentCount(); i++) {
                Component c = p.getComponent(i);
                if (!c.isVisible()) {
                    continue;
                }
                boolean alone = !two || wide.getOrDefault(c, false);
                if (left != null && alone) {                     // its neighbour is a wide one: it has the row to itself
                    y += size(left, in.left, y, room) + gap;
                    left = null;
                }
                if (alone) {
                    y += size(c, in.left, y, room) + gap;
                } else if (left == null) {
                    left = c;
                } else {
                    int w = (room - gap) / 2, h = Math.max(size(left, in.left, y, w), size(c, in.left + room - w, y, w));
                    left.setSize(w, h);
                    c.setSize(w, h);
                    y += h + gap;
                    left = null;
                }
            }
            if (left != null) {
                y += size(left, in.left, y, room) + gap;
            }
            return y - gap + in.bottom;
        }

        private static int size(Component c, int x, int y, int w) {
            if (c.getWidth() != w || !c.isValid()) {
                c.setBounds(x, y, w, Math.max(c.getHeight(), 400));
                c.validate();                                    // wrapped text knows its height once it has a width
                if (c instanceof Container k) {
                    DialogFrame.stale(k);
                }
                c.validate();
            }
            int h = c.getPreferredSize().height;
            c.setBounds(x, y, w, h);
            return h;
        }

        @Override
        public void layoutContainer(Container p) {
            place(p, p.getWidth());
        }

        @Override
        public Dimension preferredLayoutSize(Container p) {
            int w = p.getParent() instanceof javax.swing.JViewport v && v.getWidth() > 0 ? v.getWidth() : p.getWidth() > 0 ? p.getWidth() : Theme.current().scaled(1000);
            return new Dimension(Theme.current().scaled(400), place(p, w));
        }

        @Override
        public Dimension minimumLayoutSize(Container p) {
            return new Dimension(Theme.current().scaled(300), 100);
        }

        @Override
        public Dimension maximumLayoutSize(Container p) {
            return new Dimension(Integer.MAX_VALUE, Integer.MAX_VALUE);
        }

        @Override
        public float getLayoutAlignmentX(Container p) {
            return 0;
        }

        @Override
        public float getLayoutAlignmentY(Container p) {
            return 0;
        }

        @Override
        public void invalidateLayout(Container p) {
            // nothing is kept
        }
    }
}
