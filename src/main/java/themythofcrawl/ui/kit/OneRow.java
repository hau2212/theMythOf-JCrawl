package themythofcrawl.ui.kit;

import java.awt.Component;
import java.awt.Container;
import java.awt.Dimension;
import java.awt.Insets;
import java.awt.LayoutManager;
import java.util.ArrayList;
import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Set;

import javax.swing.BorderFactory;
import javax.swing.JPanel;

import themythofcrawl.ui.theme.Theme;

/**
 * V_16.15: one bar, always exactly one row. Things on the left, things on the right, and at most one in the middle that takes
 * the room that is left. When the window gets narrow, things go away in the order given with {@link #fold}; nothing is ever
 * put on a second row and nothing is cut in half.
 */
public final class OneRow extends JPanel {
    /** Something that can get narrower than it would like: the target branch, the picked path. */
    public interface Elastic {
        /** The least it needs to still say what it is about. */
        int leastWidth();

        /** What it takes when there is plenty. */
        int bestWidth();
    }

    /** Can do without its words on a narrow window: the icon stays, the words are in the tooltip. */
    public interface Slim {
        int fullWidth();

        int slimWidth();

        void slim(boolean on);
    }

    private record Fold(String name, List<Component> gone, List<Component> instead, List<Component> slim, List<Component> back) {
    }

    private final int height;
    private final List<Component> left = new ArrayList<>();
    private final List<Component> right = new ArrayList<>();
    private final List<Fold> folds = new ArrayList<>();
    /** What the program does not want to show now (an empty queue...), whatever the width. */
    private final Set<Component> off = Collections.newSetFromMap(new IdentityHashMap<>());
    private Component elastic;
    private int folded;

    public OneRow(int height) {
        this.height = height;
        setOpaque(false);
        setBorder(BorderFactory.createEmptyBorder(0, Theme.SPACE_3, 0, Theme.SPACE_3));
        setLayout(new Lay());
    }

    public OneRow left(Component... cs) {
        for (Component c : cs) {
            left.add(c);
            add(c);
        }
        return this;
    }

    public OneRow right(Component... cs) {
        for (Component c : cs) {
            right.add(c);
            add(c);
        }
        return this;
    }

    /** Stands after everything on the left and takes the room that is left. */
    public OneRow middle(Component c) {
        elastic = c;
        add(c);
        return this;
    }

    /** The next thing to go when there is no room. */
    public OneRow fold(String name, Component... gone) {
        folds.add(new Fold(name, List.of(gone), List.of(), List.of(), List.of()));
        return this;
    }

    /** The next thing to go; {@code instead} is shown while it is gone. */
    public OneRow foldInto(String name, Component instead, Component... gone) {
        folds.add(new Fold(name, List.of(gone), List.of(instead), List.of(), List.of()));
        return this;
    }

    /** The next to give way, by dropping only the words of these {@link Slim} things. */
    public OneRow squeeze(String name, Component... slim) {
        folds.add(new Fold(name, List.of(), List.of(), List.of(slim), List.of()));
        return this;
    }

    /** What went before comes back with the last thing that went: it made more room than was missing. */
    public OneRow again(Component... back) {
        Fold f = folds.remove(folds.size() - 1);
        folds.add(new Fold(f.name(), f.gone(), f.instead(), f.slim(), List.of(back)));
        return this;
    }

    private boolean slimmed(Component c, int n) {
        for (int i = 0; i < n; i++) {
            if (folds.get(i).slim().contains(c)) {
                return true;
            }
        }
        return false;
    }

    /** Shows or hides one thing for good; the width still decides whether there is room for it. */
    public void want(Component c, boolean on) {
        if (on ? off.remove(c) : off.add(c)) {
            revalidate();
            repaint();
        }
    }

    public boolean wanted(Component c) {
        return !off.contains(c);
    }

    /** True when {@code name} (see {@link #fold}) had to go for lack of room. */
    public boolean folded(String name) {
        for (int i = 0; i < folded; i++) {
            if (folds.get(i).name().equals(name)) {
                return true;
            }
        }
        return false;
    }

    /** True when {@code c} is on the bar now. */
    public boolean has(Component c) {
        return shows(c, folded);
    }

    private boolean shows(Component c, int n) {
        if (off.contains(c)) {
            return false;
        }
        boolean stands = false;
        boolean isStandIn = false;
        boolean gone = false;
        for (int i = 0; i < folds.size(); i++) {
            Fold f = folds.get(i);
            if (i < n) {
                gone = (gone || f.gone().contains(c)) && !f.back().contains(c);
            }
            if (f.instead().contains(c)) {
                isStandIn = true;
                stands |= i < n;
            }
        }
        return !gone && (!isStandIn || stands);
    }

    private int widthOf(int n) {
        int gap = Theme.current().scaled(Theme.SPACE_2);
        int w = 0;
        int count = 0;
        for (Component c : getComponents()) {
            if (shows(c, n)) {
                w += least(c, n);
                count++;
            }
        }
        Insets in = getInsets();
        return w + Math.max(0, count - 1) * gap + in.left + in.right;
    }

    /** What {@code c} needs once the first {@code n} things have gone; does not depend on how it looks now. */
    private int least(Component c, int n) {
        if (c instanceof Slim s && slimmed(c, n)) {
            return s.slimWidth();
        }
        return c instanceof Elastic e ? e.leastWidth() : c instanceof Slim s ? s.fullWidth() : c == elastic ? c.getMinimumSize().width : c.getPreferredSize().width;
    }

    private int best(Component c, int n) {
        return c instanceof Elastic e ? least(c, n) + e.bestWidth() - e.leastWidth() : c == elastic ? c.getPreferredSize().width : least(c, n);
    }

    /** Decides what goes away at this width. Called by the layout; also usable before the bar is on screen. */
    public void fit(int width) {
        int n = 0;
        while (n < folds.size() && widthOf(n) > width) {
            n++;
        }
        folded = n;
        for (Component c : getComponents()) {
            boolean show = shows(c, n);
            if (c instanceof Slim x) {
                x.slim(slimmed(c, n));
            }
            if (c.isVisible() != show) {
                c.setVisible(show);
            }
        }
    }

    private final class Lay implements LayoutManager {
        @Override
        public void addLayoutComponent(String name, Component c) {
        }

        @Override
        public void removeLayoutComponent(Component c) {
            left.remove(c);
            right.remove(c);
        }

        /** As narrow as it gets: a bar never makes the window wider. */
        @Override
        public Dimension preferredLayoutSize(Container p) {
            return new Dimension(widthOf(folds.size()), Theme.current().scaled(height));
        }

        @Override
        public Dimension minimumLayoutSize(Container p) {
            return new Dimension(0, Theme.current().scaled(height));
        }

        @Override
        public void layoutContainer(Container p) {
            fit(getWidth());
            Insets in = getInsets();
            int gap = Theme.current().scaled(Theme.SPACE_2);
            int end = getWidth() - in.right;
            int spare = Math.max(0, getWidth() - widthOf(folded));
            for (int i = right.size() - 1; i >= 0; i--) {
                Component c = right.get(i);
                if (c.isVisible()) {
                    int w = grown(c, spare);
                    spare -= w - least(c, folded);
                    put(c, end - w, w);
                    end -= w + gap;
                }
            }
            int x = in.left;
            for (Component c : left) {
                if (c.isVisible()) {
                    int w = grown(c, spare);
                    spare -= w - least(c, folded);
                    put(c, x, w);
                    x += w + gap;
                }
            }
            if (elastic != null && elastic.isVisible()) {
                put(elastic, x, Math.max(0, Math.min(end - x, best(elastic, folded))));
            }
        }

        private int grown(Component c, int spare) {
            return Math.min(best(c, folded), least(c, folded) + spare);
        }

        private void put(Component c, int x, int w) {
            int h = Math.min(getHeight(), c.getPreferredSize().height);
            c.setBounds(x, (getHeight() - h) / 2, w, h);
        }
    }
}
