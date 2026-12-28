package themythofcrawl.ui;

import java.awt.Component;
import java.awt.Dimension;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.event.FocusAdapter;
import java.awt.event.FocusEvent;
import java.awt.event.KeyAdapter;
import java.awt.event.KeyEvent;
import java.util.List;
import java.util.function.BiFunction;

import javax.swing.DefaultListCellRenderer;
import javax.swing.JComboBox;
import javax.swing.JComponent;
import javax.swing.JLabel;
import javax.swing.JList;
import javax.swing.JPanel;
import javax.swing.JTextField;

import themythofcrawl.core.ConfigWords;
import themythofcrawl.ui.kit.BarButton;
import themythofcrawl.ui.kit.ModernToggleSwitch;
import themythofcrawl.ui.kit.ThemedCombo;
import themythofcrawl.ui.kit.WrappedText;
import themythofcrawl.ui.theme.Theme;

/**
 * V_16.21: one line of Cài đặt. The name at the left, the control in a column of its own, what it does at the right; on a narrow window the words go
 * below, never away. What is typed is kept with Enter or when the field is left; a wrong value is said and not kept. EDT.
 */
final class SettingRow extends JPanel {
    private static final long serialVersionUID = 1L;
    private static final int PAD = Theme.SPACE_4, GAP = Theme.SPACE_3, BACK = 26;

    /** Keeps a value; says why it cannot, or null. */
    interface Keep {
        String keep(Setting s, Object value);
    }

    final transient Setting of;
    final JLabel name = new JLabel();
    final WrappedText words;
    final JComponent control;
    final JLabel unit = Ui.muted("");
    final BarButton back = BarButton.icon(Icons::undo, "Về mặc định");
    private final transient Keep keep;
    private boolean filling, lit;
    private String wrong = "";
    /** What the field said when it was filled last. */
    private String was = "";

    SettingRow(Setting of, Keep keep) {
        super(null);
        this.of = of;
        this.keep = keep;
        setOpaque(false);
        name.setText(of.name);
        words = new WrappedText("", t -> t.smallFont, t -> wrong.isEmpty() ? t.muted : t.danger.text(), 300);
        control = switch (of.kind) {
            case SWITCH -> flip();
            case CHOICE -> pick();
            case NUMBER, TEXT -> field();
            case DO -> button();
            case INFO -> new JLabel(" ");
            case OWN -> of.own.get();
            case HEAD -> null;
        };
        add(name);
        if (control != null) {
            control.getAccessibleContext().setAccessibleName(of.name);
            if (of.kind != Setting.Kind.OWN) {
                name.setLabelFor(control);
            }
            name.setVisible(!of.whole);
            add(control);
            add(words);
        }
        unit.setText(of.kind == Setting.Kind.NUMBER ? of.unit : "");
        add(unit);
        back.addActionListener(Ui.safe(e -> put(of.usual)));
        for (JComponent c : new JComponent[] {back, control}) {
            if (c != null) {
                c.putClientProperty(Reachable.NOT_LISTED, Boolean.TRUE);           // the quick search has every line by its name
            }
        }
        if (of.holds()) {
            add(back);
        }
        fonts();
    }

    private JComponent flip() {
        ModernToggleSwitch s = new ModernToggleSwitch(false);
        s.onChange(on -> {
            if (!filling) {
                Ui.runSafe(s, () -> put(on));
            }
        });
        return s;
    }

    private JComponent pick() {
        JComboBox<ConfigWords.Choice> b = new ThemedCombo<>(of.choices.toArray(new ConfigWords.Choice[0]));
        b.setMaximumRowCount(12);
        b.setRenderer(new DefaultListCellRenderer() {
            private static final long serialVersionUID = 1L;

            @Override
            public Component getListCellRendererComponent(JList<?> l, Object v, int i, boolean sel, boolean focus) {
                ConfigWords.Choice c = (ConfigWords.Choice) v;
                super.getListCellRendererComponent(l, c == null ? " " : c.label(), i, sel, focus);
                setToolTipText(c == null || c.say().isEmpty() ? null : c.say());
                return this;
            }
        });
        b.addActionListener(Ui.safe(e -> {
            if (!filling && b.getSelectedItem() instanceof ConfigWords.Choice c) {
                put(c.value());
            }
        }));
        return b;
    }

    private JComponent field() {
        JTextField f = new JTextField();
        if (!of.place.isEmpty()) {
            f.putClientProperty("JTextField.placeholderText", of.place);
        }
        f.addActionListener(Ui.safe(e -> keepTyped()));
        f.addFocusListener(new FocusAdapter() {
            @Override
            public void focusLost(FocusEvent e) {
                if (!e.isTemporary()) {
                    Ui.runSafe(f, SettingRow.this::keepTyped);
                }
            }
        });
        Ui.onType(f, () -> {
            if (!filling) {
                say(typedWrong());
            }
        });
        f.addKeyListener(new KeyAdapter() {
            @Override
            public void keyPressed(KeyEvent e) {
                if (e.getKeyCode() == KeyEvent.VK_ESCAPE && edited()) {
                    fill();
                    e.consume();
                }
            }
        });
        if (of.kind == Setting.Kind.NUMBER) {
            f.setHorizontalAlignment(JTextField.RIGHT);
            Ui.key(f, "UP", () -> step(1));
            Ui.key(f, "DOWN", () -> step(-1));
        }
        return f;
    }

    private JComponent button() {
        return Ui.secondaryBtn(of.button, null, () -> of.run.run());
    }

    /** One up or down: by 1, by 50 where the numbers are large. */
    private void step(int way) {
        if (control instanceof JTextField f) {
            try {
                int by = of.most - of.least > 1000 && of.most < Integer.MAX_VALUE ? 50 : 1;
                int v = Math.max(of.least, Math.min(of.most, Integer.parseInt(f.getText().trim()) + way * by));
                f.setText(String.valueOf(v));
            } catch (NumberFormatException e) {
                // what is typed is not a number, and that is said already
            }
        }
    }

    private void fonts() {
        Theme t = Theme.current();
        name.setFont(of.kind == Setting.Kind.HEAD ? t.boldFont : t.baseFont);
        name.setForeground(t.fg);
        if (control instanceof JTextField f) {
            f.setFont(of.wide ? t.monoFont : t.baseFont);
        }
    }

    @Override
    public void updateUI() {
        super.updateUI();
        if (name != null) {
            fonts();
        }
    }

    // ------------------------------------------------------------------ the value
    /** Shows what is stored. What somebody is typing just now stays. */
    void fill() {
        filling = true;
        try {
            Object v = of.get.get();
            if (control instanceof ModernToggleSwitch s) {
                s.setSelected(Boolean.TRUE.equals(v));
            } else if (control instanceof JComboBox<?> b) {
                b.setSelectedItem(of.choice(v));
            } else if (control instanceof JLabel l) {
                l.setText(String.valueOf(v));
            } else if (control instanceof JTextField f) {
                was = String.valueOf(v);
                if (!f.getText().equals(was)) {
                    f.setText(was);
                    f.setCaretPosition(0);                                    // a long value shows its beginning
                }
                f.putClientProperty("JComponent.outline", null);
                wrong = "";
            } else if (control instanceof Setting.Own o) {
                o.fill();
            }
        } finally {
            filling = false;
        }
        look();
    }

    /** {@link #fill} unless there is something typed that is not kept yet. */
    void refill(boolean typing) {
        if (typing && edited()) {
            look();
        } else {
            fill();
        }
    }

    /** The words at the right, the way back to the usual value, and whether it can be changed at all. */
    void look() {
        boolean can = of.can.getAsBoolean();
        if (control != null) {
            control.setEnabled(can);
            if (control instanceof Setting.Own o) {
                wrong = o.missing();
            }
            words.setText(wrong.isEmpty() ? of.now() : wrong);
            words.setForeground(wrong.isEmpty() ? Theme.current().muted : Theme.current().danger.text());
        }
        name.setEnabled(can);
        boolean other = can && of.changed();
        back.setVisible(other);
        back.setToolTipText(other ? "Về mặc định: " + of.shown(of.usual) : null);
    }

    boolean edited() {
        return control instanceof JTextField f && !f.getText().equals(was);
    }

    /** Why what is typed cannot be kept; empty when it can. */
    private String typedWrong() {
        String s = ((JTextField) control).getText().trim();
        if (of.kind == Setting.Kind.NUMBER) {
            try {
                long v = Long.parseLong(s);
                if (v >= of.least && v <= of.most) {
                    return "";
                }
            } catch (NumberFormatException e) {
                // said below
            }
            return "Chưa lưu: gõ một số từ " + HistoryPane.number(of.least) + " đến " + HistoryPane.number(of.most);
        }
        if ("api_regex".equals(of.key)) {
            String w = ConfigWords.wrongPattern(s);
            return w == null ? "" : "Chưa lưu, mẫu sai: " + w;
        }
        return "";
    }

    private void say(String w) {
        ((JTextField) control).putClientProperty("JComponent.outline", w.isEmpty() ? null : "error");
        if (!wrong.equals(w)) {
            wrong = w;
            look();
            revalidate();
            repaint();
        }
    }

    /** Keeps what is typed; false when it is wrong, then it stays in the field with the reason. */
    boolean keepTyped() {
        if (control instanceof Setting.Own o) {
            o.leave();
        }
        if (!edited()) {
            return true;
        }
        String w = typedWrong();
        say(w);
        if (!w.isEmpty()) {
            return false;
        }
        String s = ((JTextField) control).getText().trim();
        put(of.kind == Setting.Kind.NUMBER ? (Object) Integer.parseInt(s) : s);
        return true;
    }

    private void put(Object v) {
        String no = keep.keep(of, v);
        if (no != null) {
            if (control instanceof JTextField) {
                say("Chưa lưu: " + no);
                return;
            }
        }
        fill();                                                       // what is stored may be written a little differently
    }

    // ------------------------------------------------------------------ where things stand
    static int nameWidth(List<SettingRow> rows) {
        int w = 0;
        for (SettingRow r : rows) {
            w = Math.max(w, r.control == null || r.of.whole ? 0 : r.name.getPreferredSize().width);
        }
        return w + 2;
    }

    /** Puts everything in its place for this width when {@code place}; the height it needs. */
    int arrange(int width, int nameW, boolean place) {
        Theme t = Theme.current();
        int pad = t.scaled(PAD), gap = t.scaled(GAP), v = t.scaled(7), ch = t.scaled(Theme.CONTROL), bw = t.scaled(BACK), ctl = t.scaled(240);
        BiFunction<JComponent, int[], Integer> at = (c, r) -> {
            if (place) {
                c.setBounds(r[0], r[1], r[2], r[3]);
            }
            return r[1] + r[3];
        };
        int nh = name.getPreferredSize().height;
        if (control == null) {
            int top = t.scaled(Theme.SPACE_4);
            at.apply(name, new int[] {pad, top, Math.max(1, width - 2 * pad), nh});
            return top + nh + t.scaled(Theme.SPACE_2);
        }
        if (of.whole) {
            int high = ((Setting.Own) control).high(width, false);
            at.apply(control, new int[] {0, 0, width, high});
            if (place) {
                ((Setting.Own) control).high(width, true);
            }
            return high + 1;
        }
        int right = width - pad - bw - gap;                       // the button back to the usual value stands beyond it
        Dimension best = control.getPreferredSize();
        int list = of.kind == Setting.Kind.CHOICE ? Math.max(ctl, best.width) : ctl;       // V_16.23: as wide as its longest word, whatever the font
        boolean slim = right < pad + nameW + gap + list;
        int x = slim ? pad : pad + nameW + gap, y = v;
        if (slim) {
            y = at.apply(name, new int[] {pad, v, Math.max(1, right - pad), nh}) + t.scaled(Theme.SPACE_1);
        } else {
            at.apply(name, new int[] {pad, v + (ch - nh) / 2, nameW, nh});
        }
        int room = Math.max(t.scaled(80), right - x);
        int cw = switch (of.kind) {
            case SWITCH -> best.width;
            case NUMBER -> t.scaled(90);
            case DO -> Math.min(room, Math.max(best.width, 1));
            case OWN -> room;
            default -> of.wide ? Math.min(room, t.scaled(620)) : Math.min(room, list);
        };
        int h = of.kind == Setting.Kind.SWITCH ? best.height : ch;
        if (control instanceof Setting.Own o) {
            h = o.high(cw, false);
            int first = v + (slim ? nh + t.scaled(Theme.SPACE_1) : 0), wh = words.getText().isEmpty() ? 0 : words.heightAt(room);
            int end = at.apply(control, new int[] {x, first, cw, h});
            if (place) {
                o.high(cw, true);
            }
            end = at.apply(words, new int[] {x, end + (wh == 0 ? 0 : t.scaled(3)), room, wh});
            if (of.holds()) {
                at.apply(back, new int[] {width - pad - bw, first + (ch - bw) / 2, bw, bw});
            }
            return end + v + 1;
        }
        int side = right - (x + Math.max(ctl, cw) + gap);
        boolean below = slim || of.wide || side < t.scaled(170);
        int ww = below ? room : side;
        int wh = words.getText().isEmpty() ? 0 : words.heightAt(ww);
        int line = below ? ch : Math.max(ch, wh);
        int in = of.kind == Setting.Kind.SWITCH ? t.scaled(5) : 0;                  // the switch is drawn that far inside its own room
        int bottom = at.apply(control, new int[] {x - in, y + (line - h) / 2, cw, h});
        bottom = Math.max(bottom, y + line);
        int uw = unit.getPreferredSize().width;
        if (!unit.getText().isEmpty()) {
            int uh = unit.getPreferredSize().height;
            at.apply(unit, new int[] {x + cw + t.scaled(Theme.SPACE_2), y + (line - uh) / 2, uw, uh});
        }
        if (!slim && line > ch) {
            at.apply(name, new int[] {pad, y + (line - nh) / 2, nameW, nh});
        }
        if (below) {
            int wy = y + line + (wh == 0 ? 0 : t.scaled(3));
            bottom = Math.max(bottom, at.apply(words, new int[] {x, wy, ww, wh}));
        } else {
            at.apply(words, new int[] {right - side, y + (line - wh) / 2, side, wh});
        }
        if (of.holds()) {
            at.apply(back, new int[] {width - pad - bw, y + (line - bw) / 2, bw, bw});
        }
        return bottom + v + 1;
    }

    /** The one the search led to. */
    void light(boolean on) {
        if (lit != on) {
            lit = on;
            repaint();
        }
    }

    boolean lit() {
        return lit;
    }

    @Override
    protected void paintComponent(Graphics g) {
        Theme t = Theme.current();
        Graphics2D g2 = (Graphics2D) g.create();
        try {
            if (lit) {
                g2.setColor(t.rowPick);
                g2.fillRect(0, 0, getWidth(), getHeight());
                g2.setColor(t.rowPickEdge);
                g2.fillRect(0, 0, t.scaled(3), getHeight());
            }
            g2.setColor(t.border);
            g2.drawLine(0, getHeight() - 1, getWidth(), getHeight() - 1);
        } finally {
            g2.dispose();
        }
    }
}
