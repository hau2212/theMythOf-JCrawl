package themythofcrawl.ui.kit;

import java.awt.Color;
import java.awt.Cursor;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.awt.Font;
import java.awt.FontMetrics;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.Insets;
import java.awt.RenderingHints;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.util.ArrayList;
import java.util.List;
import java.util.function.BiFunction;
import java.util.function.Function;
import java.util.function.IntConsumer;

import javax.swing.BorderFactory;
import javax.swing.Icon;
import javax.swing.JComponent;
import javax.swing.JPanel;

import themythofcrawl.ui.theme.Theme;

/**
 * Compact segmented switch for 2–4 mutually exclusive options (e.g. CHỈ CRAWL | GỬI, Thẻ | Ma trận | Văn bản).
 * Each segment can specify an active semantic {@link Theme.Token} and dynamic Java2D icon.
 */
public class SegmentedToggle extends JPanel implements OneRow.Slim {
    public static final class Option {
        final String label;
        final String tooltip;
        final Function<Theme, Theme.Token> activeToken;
        final BiFunction<Theme, Boolean, Icon> stateIconFn;

        public Option(String label, String tooltip, Function<Theme, Theme.Token> activeToken, Function<Theme, Icon> iconFn) {
            this(iconFn == null ? null : (t, sel) -> iconFn.apply(t), label, tooltip, activeToken);
        }

        /** With an icon that looks different while it is the chosen one. */
        public static Option of(String label, String tooltip, Function<Theme, Theme.Token> activeToken,
                                BiFunction<Theme, Boolean, Icon> stateIconFn) {
            return new Option(stateIconFn, label, tooltip, activeToken);
        }

        private Option(BiFunction<Theme, Boolean, Icon> stateIconFn, String label, String tooltip,
                       Function<Theme, Theme.Token> activeToken) {
            this.label = label;
            this.tooltip = tooltip;
            this.activeToken = activeToken != null ? activeToken : t -> t.accent;
            this.stateIconFn = stateIconFn;
        }
    }

    private final List<SegmentButton> buttons = new ArrayList<>();
    private final List<Option> options = new ArrayList<>();
    private int selectedIndex;
    private IntConsumer onChange;
    private boolean suppressEvents;
    private int fixedHeight = -1;
    /** V_16.15: it stands inside a {@link BarGroup}, which has the box. */
    private boolean inGroup;
    /** V_16.24: only the icons, for lack of room. */
    private boolean slim;

    public SegmentedToggle(Option... opts) {
        super(new FlowLayout(FlowLayout.LEFT, 2, 2));
        setOpaque(false);
        for (Option opt : opts) {
            addOption(opt);
        }
        applyThemeBorder();
    }

    public SegmentedToggle(String... labels) {
        this(toOptions(labels));
    }

    private static Option[] toOptions(String... labels) {
        Option[] arr = new Option[labels.length];
        for (int i = 0; i < labels.length; i++) {
            arr[i] = new Option(labels[i], null, null, (Function<Theme, Icon>) null);
        }
        return arr;
    }

    public SegmentedToggle addOption(Option opt) {
        int idx = options.size();
        options.add(opt);
        SegmentButton b = new SegmentButton(idx, opt);
        buttons.add(b);
        add(b);
        if (idx == 0) {
            b.setSelected(true);
        }
        return this;
    }

    public SegmentedToggle onChange(IntConsumer listener) {
        this.onChange = listener;
        return this;
    }

    public int selectedIndex() {
        return selectedIndex;
    }

    public void setSelectedIndex(int idx) {
        setSelectedIndex(idx, false);
    }

    public void setSelectedIndex(int idx, boolean fireEvent) {
        if (idx < 0 || idx >= buttons.size()) {
            return;
        }
        boolean changed = selectedIndex != idx;
        selectedIndex = idx;
        for (int i = 0; i < buttons.size(); i++) {
            buttons.get(i).setSelected(i == idx);
        }
        repaint();
        if (fireEvent && changed && !suppressEvents && onChange != null) {
            onChange.accept(idx);
        }
    }

    /** V_16.23: none of them is the chosen one (it is something that has no button here). */
    public void none() {
        selectedIndex = -1;
        for (SegmentButton b : buttons) {
            b.setSelected(false);
        }
        repaint();
    }

    public void setOptionText(int idx, String text) {
        if (idx >= 0 && idx < buttons.size()) {
            buttons.get(idx).setLabelText(text);
        }
    }

    public String optionText(int idx) {
        return idx >= 0 && idx < buttons.size() ? buttons.get(idx).label : "";
    }

    public void setOptionTooltip(int idx, String tip) {
        if (idx >= 0 && idx < buttons.size()) {
            buttons.get(idx).setToolTipText(tip);
        }
    }

    public SegmentedToggle setFixedHeight(int px) {
        this.fixedHeight = px;
        for (SegmentButton b : buttons) {
            b.refreshMetrics();
        }
        revalidate();
        repaint();
        return this;
    }

    public SegmentedToggle inGroup() {
        inGroup = true;
        return setFixedHeight(Theme.CONTROL);
    }

    /** A full-height control has the text size of the buttons beside it. */
    private boolean big() {
        return fixedHeight >= Theme.CONTROL;
    }

    private Font plain(Theme t) {
        return big() ? t.baseFont : t.smallFont;
    }

    private Font bold(Theme t) {
        return big() ? t.boldFont : t.smallBoldFont;
    }

    private int pad(Theme t) {
        return t.scaled(big() ? 9 : 6);
    }

    @Override
    public Dimension getPreferredSize() {
        Dimension d = super.getPreferredSize();
        if (fixedHeight > 0) {
            d.height = Theme.current().scaled(fixedHeight);
        }
        return d;
    }

    // ------------------------------------------------------------------ V_16.24: without its words
    private boolean canSlim() {
        return options.stream().allMatch(o -> o.stateIconFn != null);
    }

    private int width(boolean slim) {
        FlowLayout l = (FlowLayout) getLayout();
        Insets in = getInsets();
        int w = in.left + in.right + l.getHgap();
        for (SegmentButton b : buttons) {
            w += b.size(slim).width + l.getHgap();
        }
        return w;
    }

    @Override
    public int fullWidth() {
        return width(false);
    }

    @Override
    public int slimWidth() {
        return width(canSlim());
    }

    @Override
    public void slim(boolean on) {
        if (slim != (on && canSlim())) {
            slim = !slim;
            buttons.forEach(SegmentButton::refreshMetrics);
            revalidate();
            repaint();
        }
    }

    @Override
    public void updateUI() {
        super.updateUI();
        if (buttons != null) {
            applyThemeBorder();
            for (SegmentButton b : buttons) {
                b.refreshMetrics();
            }
        }
    }

    private void applyThemeBorder() {
        setBorder(BorderFactory.createEmptyBorder(1, 1, 1, 1));
    }

    @Override
    protected void paintComponent(Graphics g) {
        super.paintComponent(g);
        if (inGroup) {
            return;
        }
        Theme t = Theme.current();
        Graphics2D g2 = (Graphics2D) g.create();
        try {
            g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            int w = getWidth();
            int h = getHeight();
            int arc = 2 * t.scaled(Theme.ROUND);
            g2.setColor(t.surface);
            g2.fillRoundRect(0, 0, w - 1, h - 1, arc, arc);
            g2.setColor(t.border);
            g2.drawRoundRect(0, 0, w - 1, h - 1, arc, arc);
        } finally {
            g2.dispose();
        }
    }

    private final class SegmentButton extends JComponent {
        private final Option opt;
        private String label;
        private boolean selected;
        private boolean hovered;
        private Dimension pref;

        SegmentButton(int idx, Option opt) {
            this.opt = opt;
            this.label = opt.label == null ? "" : opt.label;
            setToolTipText(opt.tooltip);
            setOpaque(false);
            setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
            addMouseListener(new MouseAdapter() {
                @Override
                public void mouseEntered(MouseEvent e) {
                    if (isEnabled() && SegmentedToggle.this.isEnabled()) {
                        hovered = true;
                        repaint();
                    }
                }

                @Override
                public void mouseExited(MouseEvent e) {
                    hovered = false;
                    repaint();
                }

                @Override
                public void mouseClicked(MouseEvent e) {
                    if (e.getButton() == MouseEvent.BUTTON1 && isEnabled() && SegmentedToggle.this.isEnabled()) {
                        setSelectedIndex(idx, true);
                    }
                }
            });
            refreshMetrics();
        }

        void setSelected(boolean s) {
            if (this.selected != s) {
                this.selected = s;
                pref = null;
                repaint();
            }
        }

        void setLabelText(String text) {
            String next = text == null ? "" : text;
            if (!next.equals(label)) {
                label = next;
                pref = null;
                revalidate();
                repaint();
            }
        }

        void refreshMetrics() {
            pref = null;
            revalidate();
            repaint();
        }

        /** The words that have no room on the button come first. */
        @Override
        public String getToolTipText() {
            String tip = super.getToolTipText();
            return !slim || label.isEmpty() ? tip : tip == null ? label : label + ". " + tip;
        }

        @Override
        public Dimension getPreferredSize() {
            if (pref == null) {
                pref = size(slim);
            }
            return new Dimension(pref);
        }

        Dimension size(boolean slim) {
            String label = slim ? "" : this.label;
            Theme t = Theme.current();
            // as wide as when it is chosen, so that nothing is cut off and nothing jumps when another one is
            FontMetrics fm = getFontMetrics(bold(t)), plain = getFontMetrics(plain(t));
            Icon ic = opt.stateIconFn != null ? opt.stateIconFn.apply(t, selected) : null;
            int iw = ic != null ? ic.getIconWidth() + (label.isEmpty() ? 0 : Theme.SPACE_1) : 0;
            int ih = ic != null ? ic.getIconHeight() : 0;
            Insets pad = new Insets(Math.round(2 * t.scale), pad(t), Math.round(2 * t.scale), pad(t));
            int w = iw + (label.isEmpty() ? 0 : Math.max(fm.stringWidth(label), plain.stringWidth(label))) + pad.left + pad.right;
            int h = fixedHeight > 0
                    ? Math.max(16, t.scaled(fixedHeight) - 6)
                    : Math.max(20, Math.max(ih, fm.getHeight()) + pad.top + pad.bottom);
            return new Dimension(Math.max(22, w), h);
        }

        @Override
        public Dimension getMinimumSize() {
            return getPreferredSize();
        }

        @Override
        protected void paintComponent(Graphics g) {
            Theme t = Theme.current();
            Theme.Token tok = opt.activeToken.apply(t);
            // V_16.15: what is chosen is tinted, never filled: a filled colour is only for the one main button of a row
            Color fill = selected ? tok.fillStrong() : (hovered ? t.hover : null);
            Color fg = selected ? tok.text() : (hovered ? t.fg : t.muted);
            Graphics2D g2 = (Graphics2D) g.create();
            try {
                g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
                g2.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
                int w = getWidth();
                int h = getHeight();
                if (fill != null) {
                    int arc = 2 * t.scaled(Theme.ROUND_CHIP);
                    g2.setColor(fill);
                    g2.fillRoundRect(0, 0, w, h, arc, arc);
                }
                int x = pad(t);                                      // the icon alone stands where it does beside its word
                Icon ic = opt.stateIconFn != null ? opt.stateIconFn.apply(t, selected) : null;
                if (ic != null) {
                    ic.paintIcon(this, g2, x, (h - ic.getIconHeight()) / 2);
                    x += ic.getIconWidth() + Theme.SPACE_1;
                }
                if (!label.isEmpty() && !slim) {
                    Font f = selected ? bold(t) : plain(t);
                    g2.setFont(f);
                    g2.setColor(fg);
                    FontMetrics fm = g2.getFontMetrics();
                    g2.drawString(label, x, (h - fm.getHeight()) / 2 + fm.getAscent());
                }
            } finally {
                g2.dispose();
            }
        }
    }
}
