package themythofcrawl.ui.kit;

import java.awt.Dimension;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.Rectangle;
import java.awt.RenderingHints;
import java.awt.event.MouseEvent;

import javax.swing.JSlider;
import javax.swing.SwingUtilities;
import javax.swing.plaf.basic.BasicSliderUI;

import themythofcrawl.ui.theme.Theme;

/**
 * V_16.23: a number picked by dragging. Drawn here, so that it looks the same under every theme of Burp; a click on the line takes the
 * knob there, the arrows move it by one. EDT.
 */
public final class Slide extends JSlider {
    private static final int KNOB = 14;

    public Slide(String name, int least, int most, int value) {
        super(least, most, Math.max(least, Math.min(most, value)));
        setOpaque(false);
        getAccessibleContext().setAccessibleName(name);
    }

    @Override
    public void updateUI() {
        setUI(new Look(this));
        setOpaque(false);
    }

    @Override
    public Dimension getPreferredSize() {
        Theme t = Theme.current();
        return isPreferredSizeSet() ? super.getPreferredSize() : new Dimension(t.scaled(170), t.scaled(24));
    }

    private static final class Look extends BasicSliderUI {
        Look(JSlider s) {
            super(s);
        }

        @Override
        protected Dimension getThumbSize() {
            int d = Theme.current().scaled(KNOB);
            return new Dimension(d, d);
        }

        @Override
        protected TrackListener createTrackListener(JSlider s) {
            return new TrackListener() {
                @Override
                public void mousePressed(MouseEvent e) {
                    if (s.isEnabled() && SwingUtilities.isLeftMouseButton(e) && !thumbRect.contains(e.getPoint())) {
                        s.requestFocusInWindow();
                        s.setValue(valueForXPosition(e.getX()));
                        calculateThumbLocation();
                    }
                    super.mousePressed(e);
                }
            };
        }

        @Override
        public void paintTrack(Graphics g0) {
            Theme t = Theme.of(slider.getBackground(), slider.getForeground());
            Graphics2D g = smooth(g0);
            Rectangle r = trackRect;
            int h = t.scaled(4), y = r.y + (r.height - h) / 2, at = thumbRect.x + thumbRect.width / 2;
            g.setColor(t.border);
            g.fillRoundRect(r.x, y, r.width, h, h, h);
            g.setColor(slider.isEnabled() ? t.accent.solidFill() : t.off);
            g.fillRoundRect(r.x, y, Math.max(0, at - r.x), h, h, h);
            g.dispose();
        }

        @Override
        public void paintThumb(Graphics g0) {
            Theme t = Theme.of(slider.getBackground(), slider.getForeground());
            Graphics2D g = smooth(g0);
            Rectangle r = thumbRect;
            g.setColor(slider.isEnabled() ? t.accent.solidFill() : t.off);
            g.fillOval(r.x, r.y, r.width - 1, r.height - 1);
            if (slider.isFocusOwner()) {
                g.setColor(t.accent.onSolid());
                int in = t.scaled(4);
                g.fillOval(r.x + in, r.y + in, r.width - 1 - 2 * in, r.height - 1 - 2 * in);
            }
            g.dispose();
        }

        @Override
        public void paintFocus(Graphics g) {
            // a dot in the knob says so
        }

        private static Graphics2D smooth(Graphics g0) {
            Graphics2D g = (Graphics2D) g0.create();
            g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            return g;
        }
    }
}
