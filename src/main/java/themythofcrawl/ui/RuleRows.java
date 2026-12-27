package themythofcrawl.ui;

import java.awt.Component;
import java.awt.Container;
import java.awt.Dimension;
import java.awt.event.FocusEvent;
import java.awt.event.FocusListener;
import java.util.ArrayList;
import java.util.List;
import java.util.function.BiConsumer;
import java.util.function.Function;

import javax.swing.JPanel;
import javax.swing.JTextField;

import themythofcrawl.core.LoginLook;
import themythofcrawl.core.LoginPaste;
import themythofcrawl.model.HeaderRule;
import themythofcrawl.model.RuleMode;
import themythofcrawl.ui.kit.BarButton;
import themythofcrawl.ui.kit.WrappedText;
import themythofcrawl.ui.theme.Theme;

/**
 * V_16.21: what a role changes in a request, a line for each header or cookie. A line is kept when it is left, or with Enter; Esc puts back
 * what was there. A login is only shown in full while it is typed in. EDT.
 */
final class RuleRows extends JPanel {
    private static final long serialVersionUID = 1L;

    /** What a way of changing is called here, and what it does. */
    static String word(RuleMode m) {
        return switch (m) {
            case REPLACE -> "Thay header";
            case ADD -> "Thêm header";
            case REMOVE -> "Xóa header";
            case COOKIE_SET -> "Đặt cookie";
            case COOKIE_REMOVE -> "Xóa cookie";
        };
    }

    private static String about(RuleMode m) {
        return switch (m) {
            case REPLACE -> "chưa có thì thêm";
            case ADD -> "dòng cũ vẫn còn";
            case REMOVE -> "không gửi header này";
            case COOKIE_SET, COOKIE_REMOVE -> "giữ cookie khác";
        };
    }

    /** What to say about the last thing typed; empty = it was fine. */
    final WrappedText wrong = new WrappedText("", t -> t.baseFont, t -> t.danger.text(), 300);
    private final transient BiConsumer<List<HeaderRule>, String> kept;
    private final transient List<Row> rows = new ArrayList<>();
    /** V_16.23: nothing is hidden, unless the user asks for it while somebody looks on. */
    private boolean plain = true;
    private boolean building;

    /** @param kept the lines as they are now, and what was done to them in words */
    RuleRows(BiConsumer<List<HeaderRule>, String> kept) {
        super(null);
        this.kept = kept;
        setOpaque(false);
        wrong.setVisible(false);
        add(wrong);
        setLayout(new Lay());
    }

    /** A text field that hides a login while nobody types in it. */
    static final class Secret extends JTextField implements FocusListener {
        private static final long serialVersionUID = 1L;
        private String raw = "";
        private boolean open, always;
        private transient Function<String, String> look = LoginLook::mask;

        Secret() {
            super(6);
            addFocusListener(this);
        }

        void put(String value) {
            raw = value;
            setText(open || always ? raw : look.apply(raw));
            setCaretPosition(0);
        }

        /** What is really in it, also while it is typed in. */
        String value() {
            return open || always ? getText() : raw;
        }

        void look(boolean secret, boolean shown) {
            raw = value();
            always = shown || !secret;
            if (!open) {
                put(raw);
            }
        }

        @Override
        public void focusGained(FocusEvent e) {
            if (!open && isEditable()) {
                raw = value();
                open = true;
                setText(raw);
                selectAll();
            }
        }

        @Override
        public void focusLost(FocusEvent e) {
            if (!e.isTemporary() && open) {
                raw = getText();
                open = false;
                put(raw);
            }
        }
    }

    final class Row {
        final JTextField name = new JTextField(6);
        final Secret value = new Secret();
        final BarButton how = new BarButton("");
        final BarButton bin = BarButton.icon((c, s) -> Icons.trash(c, s), "Xóa dòng này");
        RuleMode mode;
        /** As it is kept, null = it is new. */
        HeaderRule was;

        Row(HeaderRule r) {
            was = r;
            mode = r == null ? RuleMode.REPLACE : r.mode();
            name.setText(r == null ? "" : r.name());
            value.put(r == null ? "" : r.value());
            name.getAccessibleContext().setAccessibleName("Tên header hoặc cookie");
            how.opens(() -> {
                ClusterMenu m = ClusterMenu.popup();
                for (RuleMode x : RuleMode.values()) {
                    m.pick(word(x), about(x), x == mode, () -> {
                        mode = x;
                        look();
                        if (!name.getText().isBlank() || was != null) {
                            keep(this, true);
                        }
                    });
                }
                return m.menu();
            });
            how.putClientProperty(Reachable.NOT_LISTED, Boolean.TRUE);
            bin.putClientProperty(Reachable.NOT_LISTED, Boolean.TRUE);
            bin.look(BarButton.Look.PLAIN, t -> t.danger);
            bin.addActionListener(Ui.safe(e -> remove(this)));
            for (JTextField f : List.of(name, value)) {
                Ui.key(f, "ENTER", () -> keep(this, true));
                Ui.key(f, "ESCAPE", this::back);
                f.addFocusListener(new java.awt.event.FocusAdapter() {
                    @Override
                    public void focusLost(FocusEvent e) {
                        Component to = e.getOppositeComponent();
                        if (!e.isTemporary() && to != name && to != value && to != how && to != bin) {
                            Ui.runSafe(f, () -> keep(Row.this, false));
                        }
                    }
                });
            }
            for (Component c : parts()) {
                RuleRows.this.add(c);
            }
            look();
        }

        List<Component> parts() {
            return List.of(name, value, how, bin);
        }

        /** Whether something is typed in the line that is not kept. */
        boolean open() {
            return was == null ? !(name.getText().isBlank() && value.value().isBlank()) : !(name.getText().equals(was.name()) && value.value().equals(was.value()));
        }

        /** What was typed is dropped. */
        void back() {
            if (was == null) {
                remove(this);
                return;
            }
            name.setText(was.name());
            value.open = false;
            value.put(was.value());
            if (value.isFocusOwner()) {
                value.focusGained(null);
            }
            say("");
        }

        void look() {
            boolean off = mode.removes();
            how.setText(word(mode));
            again();
            value.setEditable(!off);
            value.setFocusable(!off);
            value.setToolTipText(off ? "Xóa thì không cần giá trị" : null);
            value.look(mode.cookie() || LoginLook.login(name.getText()), plain);
            value.getAccessibleContext().setAccessibleName("Giá trị của " + name.getText());
            name.setToolTipText(name.getText().length() > 14 ? name.getText() : null);
        }
    }

    List<Row> rows() {
        return rows;
    }

    /** The lines that are kept, in their order. */
    List<HeaderRule> now() {
        return rows.stream().map(r -> r.was).filter(java.util.Objects::nonNull).toList();
    }

    /** {@code fresh}: of another role: what was typed and not kept goes. */
    void show(List<HeaderRule> rules, boolean fresh) {
        if (!fresh && rules.equals(now())) {
            return;                                                 // what is being typed stays
        }
        building = true;
        try {
            for (Row r : rows) {
                r.parts().forEach(this::remove);
            }
            rows.clear();
            rules.forEach(r -> rows.add(new Row(r)));
        } finally {
            building = false;
        }
        say("");
        again();
    }

    /** What is typed and not kept is dropped; false = there was nothing. */
    boolean back() {
        List<Row> l = rows.stream().filter(Row::open).toList();
        l.forEach(Row::back);
        return !l.isEmpty();
    }

    boolean plain() {
        return plain;
    }

    void plain(boolean on) {
        plain = on;
        rows.forEach(Row::look);
    }

    /** An empty line at the end to type in. */
    Row add() {
        Row r = rows.isEmpty() || rows.get(rows.size() - 1).was != null || !rows.get(rows.size() - 1).name.getText().isBlank() ? new Row(null) : rows.get(rows.size() - 1);
        if (!rows.contains(r)) {
            rows.add(r);
        }
        again();
        r.name.requestFocusInWindow();
        scrollRectToVisible(r.name.getBounds());
        return r;
    }

    /** Before another role is shown or the page is left. */
    void keep() {
        List.copyOf(rows).forEach(r -> keep(r, false));
    }

    private void remove(Row r) {
        rows.remove(r);
        building = true;                                            // a field that goes loses the focus: nothing to keep any more
        try {
            r.parts().forEach(this::remove);
        } finally {
            building = false;
        }
        say("");
        again();
        if (r.was != null) {
            kept.accept(now(), "Đã xóa dòng " + r.was.name());
        }
    }

    /** {@code asked}: with Enter, so it also says what is missing. */
    void keep(Row r, boolean asked) {
        if (building || !rows.contains(r)) {
            return;
        }
        String n = r.name.getText().strip(), v = HeaderRule.cleanValue(r.value.value());
        if (n.isEmpty() && v.isEmpty() && r.was == null) {
            return;
        }
        if (n.indexOf(':') > 0 && (v.isEmpty() || r.was != null && v.equals(r.was.value()))) {          // a whole line put into the first field
            List<LoginPaste.Item> l = LoginPaste.read(n).items();
            if (l.size() == 1) {
                r.name.setText(l.get(0).rule().name());
                r.value.open = false;
                r.value.put(l.get(0).rule().value());
                r.mode = l.get(0).rule().mode();
                keep(r, asked);
                return;
            }
        }
        if (HeaderRule.cleanName(n).isEmpty()) {
            say(n.isEmpty() ? "Dòng này chưa có tên header hoặc cookie nên chưa lưu." : "Tên \"" + n + "\" có dấu cách hoặc dấu hai chấm nên chưa lưu.");
            return;
        }
        if (v.isEmpty() && !r.mode.removes() && (r.was == null || !r.was.value().isEmpty())) {
            say(n + " chưa có giá trị nên chưa lưu.");
            return;
        }
        HeaderRule now = v.equalsIgnoreCase(RuleMode.REMOVE_TOKEN) || !r.mode.removes() ? HeaderRule.of(n, v, r.mode.name()) : new HeaderRule(n, r.was == null ? "" : r.was.value(), r.mode);
        say("");
        if (now.equals(r.was)) {
            r.look();
            return;
        }
        String what = r.was == null ? "Đã thêm dòng " + n : "Đã sửa dòng " + n;
        r.was = now;
        r.mode = now.mode();
        r.name.setText(now.name());
        r.look();
        kept.accept(now(), what);
    }

    private void say(String s) {
        if (!s.equals(wrong.getText()) || wrong.isVisible() == s.isEmpty()) {
            wrong.setText(s);
            wrong.setVisible(!s.isEmpty());
            again();
        }
    }

    private void again() {
        revalidate();
        repaint();
    }

    /** Side by side; in a narrow pane the value stands below the name. */
    private final class Lay implements java.awt.LayoutManager {
        private int put(int width, boolean set) {
            Theme t = Theme.current();
            int gap = Theme.SPACE_1, h = t.scaled(Theme.CONTROL), y = 0;
            boolean two = width < t.scaled(400);
            int bin = h, how = t.scaled(116);
            for (Row r : rows) {
                int x = r.bin.isVisible() ? width - bin : width;
                if (set) {
                    r.bin.setBounds(x, y, bin, h);
                }
                x -= gap + how;
                if (set) {
                    r.how.setBounds(x, y, how, h);
                }
                int left = Math.max(40, x - gap);
                int name = two ? left : left * 38 / 100;
                if (set) {
                    r.name.setBounds(0, y, name, h);
                }
                boolean below = two && !r.mode.removes();               // what is taken out has no value to show
                if (below) {
                    y += h + 2;
                }
                if (set) {
                    r.value.setVisible(below || !two);
                    r.value.setBounds(two ? 0 : name + gap, y, two ? width : left - name - gap, h);
                }
                y += h + (two ? Theme.SPACE_2 : gap);
            }
            if (wrong.isVisible()) {
                wrong.setSize(Math.max(80, width), Short.MAX_VALUE);
                int high = wrong.getPreferredSize().height;
                if (set) {
                    wrong.setBounds(0, y, width, high);
                }
                y += high + gap;
            }
            return Math.max(0, y - gap);
        }

        @Override
        public Dimension preferredLayoutSize(Container p) {
            int w = getWidth() > 0 ? getWidth() : getParent() != null && getParent().getWidth() > 0 ? getParent().getWidth() : Theme.current().scaled(440);
            return new Dimension(Theme.current().scaled(200), put(w, false));
        }

        @Override
        public Dimension minimumLayoutSize(Container p) {
            return preferredLayoutSize(p);
        }

        @Override
        public void layoutContainer(Container p) {
            put(getWidth(), true);
        }

        @Override
        public void addLayoutComponent(String s, Component c) {
            // none has a place of its own
        }

        @Override
        public void removeLayoutComponent(Component c) {
            // none has a place of its own
        }
    }

    /** Another width has other lines. */
    @Override
    public void setBounds(int x, int y, int w, int h) {
        boolean other = w != getWidth();
        super.setBounds(x, y, w, h);
        if (other) {
            javax.swing.SwingUtilities.invokeLater(this::revalidate);
        }
    }
}
