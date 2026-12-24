package themythofcrawl.ui;

import java.awt.Component;
import java.awt.event.ComponentAdapter;
import java.awt.event.ComponentEvent;

import javax.swing.BorderFactory;
import javax.swing.JComponent;
import javax.swing.JSplitPane;

import themythofcrawl.app.Prefs;
import themythofcrawl.ui.theme.Theme;

/**
 * A page and the details beside it, which can be closed. The details take a third of a narrow window and never more than they need;
 * a width the user drags to is kept, one that only comes from the size of the window is not.
 */
final class SideSplit {
    final JSplitPane split;
    private final Prefs prefs;
    private final String key;
    private final JComponent side;
    private boolean on;
    /** The width of the whole when it was divided last, and where the divider was put then. */
    private int divided, put;

    /** {@code key}: under which it is remembered whether it is open, and how wide. */
    SideSplit(Prefs prefs, String key, Component main, JComponent side) {
        this.prefs = prefs;
        this.key = key;
        this.side = side;
        on = !"off".equals(prefs.get(key + "side"));
        split = new JSplitPane(JSplitPane.HORIZONTAL_SPLIT, main, side);
        split.setResizeWeight(1);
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
                int w = side.getWidth(), at = split.getDividerLocation();
                if (on && w > 0 && split.getWidth() == divided && at != put && at + split.getDividerSize() + w == divided) {
                    put = at;
                    prefs.set(key + "side.w", String.valueOf(Math.round(w / Theme.current().scale)));
                }
            }
        });
        show();
    }

    boolean on() {
        return on;
    }

    void open(boolean open) {
        on = open;
        prefs.set(key + "side", on ? "on" : "off");
        show();
    }

    private void show() {
        side.setVisible(on);
        split.setDividerSize(on ? 6 : 0);
        divide();
        split.revalidate();
    }

    private void divide() {
        int w = split.getWidth();
        if (w <= 0 || !on) {
            return;
        }
        Theme t = Theme.current();
        String own = prefs.get(key + "side.w");
        boolean has = own != null && own.matches("\\d{1,5}");
        int width = Math.max(t.scaled(240), Math.min(t.scaled(has ? Integer.parseInt(own) : 352), w * (has ? 60 : 32) / 100));
        divided = w;
        put = w - split.getDividerSize() - width;
        split.setDividerLocation(put);
    }
}
