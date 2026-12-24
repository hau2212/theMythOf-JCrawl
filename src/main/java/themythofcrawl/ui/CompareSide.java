package themythofcrawl.ui;

import java.awt.BorderLayout;
import java.awt.Component;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.awt.Font;
import java.awt.Graphics;
import java.awt.GridBagConstraints;
import java.awt.GridBagLayout;
import java.awt.Insets;
import java.awt.Rectangle;
import java.util.List;
import java.util.Set;
import java.util.function.Function;

import javax.swing.BorderFactory;
import javax.swing.ButtonGroup;
import javax.swing.JButton;
import javax.swing.JComponent;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JRadioButton;
import javax.swing.JScrollPane;
import javax.swing.Scrollable;

import themythofcrawl.app.BurpHistory;
import themythofcrawl.app.Compare;
import themythofcrawl.app.Compare.Entry;
import themythofcrawl.app.Compare.Group;
import themythofcrawl.core.PushMemory;
import themythofcrawl.core.Text;
import themythofcrawl.model.Exchange;
import themythofcrawl.ui.kit.BarButton;
import themythofcrawl.ui.kit.Pill;
import themythofcrawl.ui.kit.WrappedText;
import themythofcrawl.ui.theme.Theme;

/**
 * V_16.16: what is known about the picked API in the three places, which exchange of the history is taken, where it goes, and what can be
 * done with it. EDT.
 */
final class CompareSide {
    /** What the buttons do. */
    interface Does {
        void add(Entry x);

        void push(Entry x);

        void later(Entry x);

        void ignore(Entry x);

        void back(Entry x);

        void one(Entry x);

        void several(Entry x);

        void mark(Entry x);

        void open(Entry x);

        void branch(Entry x);

        void copy(Entry x, BurpHistory.Call c);
    }

    /** What the user chose for this API so far. {@code branch} null = the suggestion. {@code excel}: there is an Excel list. */
    record Choice(BurpHistory.Call copy, String branch, boolean excel, boolean locked) {
    }

    final JScrollPane panel;
    private final Column column = new Column();
    private final Does does;
    /** The buttons at the end, for tests: the main one first. */
    List<JButton> buttons = List.of();
    private String shown = "";

    CompareSide(Does does) {
        this.does = does;
        panel = MainPanel.scroll(column);
        panel.setHorizontalScrollBarPolicy(JScrollPane.HORIZONTAL_SCROLLBAR_NEVER);
        panel.setBorder(BorderFactory.createEmptyBorder());
        panel.setMinimumSize(new Dimension(Theme.current().scaled(220), 0));
        panel.setPreferredSize(new Dimension(Theme.current().scaled(350), 200));
    }

    /** Null = nothing is picked. */
    void show(Entry x, Choice c) {
        String now = x == null ? "" : x.key() + x.group() + x.sent() + x.times() + x.remote().size() + x.branch() + x.notes() + x.listed() + c
                + (x.line() == null ? "" : x.line().branch() + x.line().gid() + x.line().origStatus());
        if (now.equals(shown) && column.getComponentCount() > 0) {
            return;                                          // what the mouse is on stays where it is
        }
        boolean same = x != null && shown.startsWith(x.key());
        int at = same ? panel.getVerticalScrollBar().getValue() : 0;
        shown = now;
        column.removeAll();
        buttons = List.of();
        if (x == null) {
            WrappedText t = WrappedText.muted("Bôi một dòng để xem bằng chứng ở ba nơi", 200);
            column.alone(t, Theme.SPACE_4);
        } else {
            head(x);
            if (x.ask() != null) {
                question(x, c);
            } else {
                places(x, c);
                copies(x, c);
                where(x, c);
                actions(x, c);
            }
        }
        column.end();
        column.revalidate();
        column.repaint();
        javax.swing.SwingUtilities.invokeLater(() -> panel.getVerticalScrollBar().setValue(at));
    }

    private void head(Entry x) {
        JPanel p = new JPanel(new BorderLayout(Theme.SPACE_2, Theme.SPACE_1));
        p.setOpaque(false);
        Pill m = x.method().isEmpty() ? Pill.badge(x.methods().size() + " method", t -> t.neutral) : Pill.badge(x.method(), t -> t.method(x.method()));
        JPanel left = new JPanel(new BorderLayout());
        left.setOpaque(false);
        left.add(m, BorderLayout.NORTH);
        p.add(left, BorderLayout.WEST);
        String path = x.template() + (x.op().isEmpty() ? "" : " [" + x.op() + "]");
        p.add(text(path, t -> t.monoBoldFont, null), BorderLayout.CENTER);
        p.add(text((x.service().secure() ? "" : "http, ") + x.host() + (x.ask() == null && !x.path().equals(x.template()) ? "\nVí dụ: " + Text.shortPath(x.path(), 160) : ""),
                t -> t.smallFont, t -> t.neutral), BorderLayout.SOUTH);
        column.section(p, true);
    }

    // ------------------------------------------------------------------ evidence
    private void places(Entry x, Choice c) {
        Grid g = new Grid();
        BurpHistory.Call last = x.calls().isEmpty() ? null : x.calls().get(0);
        g.line("History", last == null ? "Không thấy ở các host đang chọn" : CompareLine.past(x) + ", cuối " + CompareLine.when(last.timeMs()), null);
        boolean here = x.line() != null;
        Exchange e = here ? x.line().exchangeToPush() : null;
        g.line("Extension", here ? (x.line().hidden() ? "Đang ẩn, " : "") + x.line().branch() + (e == null ? "\nChưa có response nào" : ""): CompareLine.NONE,
                here ? null : t -> t.warning);
        boolean on = !x.remote().isEmpty();
        g.line("Server", on ? CompareLine.server(x) : x.sent() >= 0 ? pushed(x) : CompareLine.NONE, on ? null : x.sent() >= 0 ? t -> t.info : t -> t.warning);
        if (x.listed() != null) {
            g.line("Excel", "Có, dòng " + x.listed().rowNo(), null);
        } else if (c.excel) {
            g.line("Excel", "Không có trong danh sách", null);
        }
        if (x.like().startsWith("Gần giống ")) {
            g.line("Gần giống", x.like().substring("Gần giống ".length()), null);
        }
        JPanel p = titled("Ba nơi", g);
        for (String n : x.notes()) {
            p.add(row(Pill.badge(n, t -> t.warning)));
        }
        column.section(p, false);
    }

    private static String pushed(Entry x) {
        return x.sent() >= PushMemory.LONG ? "Đã đẩy, đọc lại " + x.sent() + " lần mà server chưa hiện" : "Đã đẩy, chờ server hiện";
    }

    private void copies(Entry x, Choice c) {
        if (x.copies().isEmpty()) {
            return;
        }
        boolean choose = x.line() == null && x.group() != Group.LATER && x.group() != Group.IGNORED && x.copies().size() > 1 && !c.locked;
        JPanel list = new JPanel(new GridBagLayout());
        list.setOpaque(false);
        ButtonGroup one = new ButtonGroup();
        int y = 0;
        for (BurpHistory.Call k : x.copies()) {
            boolean use = x.line() == null && k == c.copy;
            GridBagConstraints at = new GridBagConstraints();
            at.gridy = y++;
            at.anchor = GridBagConstraints.WEST;
            at.insets = new Insets(1, 0, 1, Theme.SPACE_3);
            String when = CompareLine.when(k.timeMs());
            if (choose) {
                JRadioButton r = new JRadioButton(when, use);
                r.setOpaque(false);
                r.getAccessibleContext().setAccessibleName("Bản " + when + ", " + CompareLine.code(k) + ", " + CompareLine.who(k));
                r.addActionListener(Ui.safe(e -> does.copy(x, k)));
                one.add(r);
                list.add(r, at);
            } else {
                list.add(new JLabel(when), at);
            }
            JLabel code = new JLabel(CompareLine.code(k));
            Theme t = Theme.current();
            code.setForeground(k.status() >= 400 ? t.danger.text() : k.status() == 0 ? t.muted : t.fg);
            list.add(code, at);
            list.add(new JLabel(CompareLine.who(k)), at);
            at.weightx = 1;
            at.anchor = GridBagConstraints.EAST;
            at.insets = new Insets(1, 0, 1, 0);
            list.add(use ? Pill.badge("Sẽ dùng", h -> h.accent) : new JLabel(), at);
        }
        JPanel p = titled("Bản trong history (" + x.times() + " lần gọi)", list);
        int more = x.times() - x.copies().size();
        if (more > 0) {
            p.add(text("Còn " + more + " lần nữa giống các dòng trên", t -> t.smallFont, t -> t.neutral));
        }
        column.section(p, false);
    }

    private void where(Entry x, Choice c) {
        if (x.line() != null || x.group() == Group.IGNORED || x.group() == Group.LATER) {
            return;
        }
        boolean guess = c.branch == null && x.branch().equals(Compare.NOWHERE);
        BarButton b = new BarButton(c.branch == null ? x.branch() : c.branch).glyph(Icons::branch).opens();
        b.putClientProperty(Reachable.NOT_LISTED, Boolean.TRUE);
        b.setToolTipText("Chọn nhánh khác cho API này");
        b.setEnabled(!c.locked);
        b.addActionListener(Ui.safe(e -> does.branch(x)));
        JPanel p = titled("Đưa vào nhánh", b);
        p.add(text(c.branch != null ? "Bạn đã chọn nhánh này" : guess ? "Không có API gần giống để gợi ý" : x.like().startsWith("Gần giống") ? "Gợi ý theo API gần giống" : x.like(),
                t -> t.smallFont, t -> t.neutral));
        column.section(p, false);
    }

    // ------------------------------------------------------------------ what can be done
    private void actions(Entry x, Choice c) {
        String note = "";
        JButton main = null;
        switch (x.group()) {
            case HISTORY -> {
                note = "Chép bản có sẵn, không gửi gì tới site.";
                main = solid(t -> t.accent, "Thêm vào extension", Icons::plus, () -> does.add(x));
            }
            case SERVER -> {
                boolean has = x.best() != null;
                note = has ? "Chép bản có sẵn, không gửi gì tới site." : "Server không giữ request, nên chỉ tạo được dòng trống để bạn duyệt tới sau.";
                main = solid(t -> t.accent, has ? "Lấy từ history" : "Tạo dòng chưa gọi", Icons::plus, () -> does.add(x));
            }
            case PUSH -> {
                boolean can = x.line() != null && x.line().exchangeToPush() != null;
                note = !can ? "API này chưa có response nào nên chưa có gì để đẩy. Nếu request đang bị giữ thì cho đi ở trang Chặn, hoặc bỏ qua."
                        : x.sent() >= PushMemory.LONG ? "Có thể server không nhận, hoặc round trên server đã đổi. Đẩy lại sẽ thêm một dòng nữa nếu bản trước vẫn vào."
                        : x.sent() >= 0 ? "Round được đọc lại vài lần, thấy thật thì API này sang nhóm Khớp." : "Đẩy đúng request và response đã lưu, không gửi lại tới site.";
                if (can && (x.sent() < 0 || x.sent() >= PushMemory.LONG)) {
                    main = solid(t -> t.send, x.sent() < 0 ? "Đẩy lên server" : "Đẩy lại lên server", Icons::upload, () -> does.push(x));
                }
            }
            case LATER -> main = solid(t -> t.accent, "Đưa về cần làm", (k, n) -> Icons.undo(k, n), () -> does.back(x));
            case IGNORED -> {
                String dir = x.byDir() ? x.decided().iterator().next() : null;
                boolean hidden = Compare.HIDDEN.equals(x.why());
                note = hidden ? "API này đang ẩn trong extension, server chưa có." : "Lý do: " + x.why() + (dir == null ? "" : ". Bỏ qua cả " + dir.substring(dir.indexOf(' ') + 1) + "*, mọi method");
                main = solid(t -> t.accent, hidden ? "Hiện lại API này" : dir == null ? "Thôi bỏ qua" : "Thôi bỏ qua cả thư mục", (k, n) -> Icons.undo(k, n), () -> does.back(x));
            }
            default -> note = x.line() != null ? "Extension và server đều có API này. Không cần làm gì." : "";
        }
        java.util.ArrayList<JButton> more = new java.util.ArrayList<>();
        if (x.todo()) {
            more.add(plain("Để sau", () -> does.later(x)));
            more.add(plain("Bỏ qua...", () -> does.ignore(x)));
        }
        if (x.line() != null && !x.line().hidden()) {
            more.add(plain("Xem trong Cây", () -> does.open(x)));
        }
        finish(note, main, more, c.locked);
    }

    private static JButton solid(Function<Theme, Theme.Token> tone, String text, java.util.function.BiFunction<java.awt.Color, Integer, javax.swing.Icon> glyph, Runnable run) {
        return pressed(new BarButton(text).look(BarButton.Look.SOLID, tone).glyph(glyph), run);
    }

    private static JButton plain(String text, Runnable run) {
        return pressed(new BarButton(text), run);
    }

    private static JButton pressed(JButton b, Runnable run) {
        b.addActionListener(Ui.safe(e -> run.run()));
        return b;
    }

    private void finish(String note, JButton main, List<JButton> more, boolean locked) {
        JPanel p = new Stack();
        if (!note.isEmpty()) {
            p.add(text(note, t -> t.smallFont, t -> t.neutral));
        }
        java.util.ArrayList<JButton> all = new java.util.ArrayList<>();
        if (main != null) {
            p.add(main);
            all.add(main);
        }
        if (!more.isEmpty()) {
            JPanel r = new JPanel(new WrapLayout(FlowLayout.LEFT, Theme.SPACE_2, Theme.SPACE_1));
            r.setOpaque(false);
            r.setBorder(BorderFactory.createEmptyBorder(0, -Theme.SPACE_2, 0, 0));
            more.forEach(r::add);
            p.add(r);
            all.addAll(more);
        }
        for (JButton b : all) {
            b.setEnabled(!locked);
            b.putClientProperty(Reachable.NOT_LISTED, Boolean.TRUE);
        }
        buttons = List.copyOf(all);
        if (p.getComponentCount() > 0) {
            column.section(p, false);
        }
    }

    // ------------------------------------------------------------------ one API or several
    private void question(Entry x, Choice c) {
        List<Compare.Seen> values = Compare.values(x);
        List<String> forms = x.forms();
        StringBuilder why = new StringBuilder((forms.size() == 1 ? "Cùng method, cùng host" : "Cùng host") + ", chỉ khác một chỗ trong đường dẫn.");
        for (String w : x.ask().why()) {
            why.append("\n").append(Character.toUpperCase(w.charAt(0))).append(w.substring(1));
        }
        JPanel p = titled("Vì sao nghi là một API", text(why.toString(), t -> t.baseFont, null));
        column.section(p, false);
        if (forms.size() > 1) {
            JPanel f = titled(forms.size() + " API dùng chỗ này", text(String.join("\n", forms.stream().limit(12).toList()), t -> t.monoFont, null));
            if (forms.size() > 12) {
                f.add(text("Còn " + (forms.size() - 12) + " API nữa", t -> t.smallFont, t -> t.neutral));
            }
            column.section(f, false);
        }
        JPanel list = new Stack();
        for (Compare.Seen s : values.subList(0, Math.min(40, values.size()))) {
            JPanel r = new JPanel(new BorderLayout(Theme.SPACE_2, 0));
            r.setOpaque(false);
            r.add(text(s.value(), t -> t.monoFont, null), BorderLayout.CENTER);
            JPanel in = new JPanel(new FlowLayout(FlowLayout.RIGHT, Theme.SPACE_1, 0));
            in.setOpaque(false);
            in.setBorder(BorderFactory.createEmptyBorder(0, 0, 0, -Theme.SPACE_1));
            for (Object[] w : new Object[][] {{s.history(), "history"}, {s.here(), "extension"}, {s.server(), "server"}}) {
                if ((Boolean) w[0]) {
                    in.add(Pill.badge((String) w[1], t -> t.success));
                }
            }
            r.add(in, BorderLayout.EAST);
            list.add(r);
        }
        JPanel q = titled(values.size() + " giá trị đã thấy", list);
        if (values.size() > 40) {
            q.add(text("Còn " + (values.size() - 40) + " giá trị nữa", t -> t.smallFont, t -> t.neutral));
        }
        Set<String> others = new java.util.TreeSet<>(x.ask().others());
        others.addAll(x.ask().apart().keySet());
        if (!others.isEmpty()) {
            q.add(text("Vẫn để riêng: " + String.join(", ", others.stream().limit(12).toList()) + (others.size() > 12 ? "..." : ""), t -> t.smallFont, t -> t.neutral));
        }
        column.section(q, false);
        String n = String.valueOf(values.size());
        finish("Nhớ cho cả lần đối chiếu sau. Đổi lại được ở Cài đặt > Các mẫu đã đánh dấu.",
                solid(t -> t.accent, "Gộp thành một API", Icons::check, () -> does.one(x)),
                List.of(plain("Là " + n + " API khác nhau", () -> does.several(x)), plain("Đánh dấu chỗ khác...", () -> does.mark(x))), c.locked);
    }

    // ------------------------------------------------------------------ building blocks
    static WrappedText text(String s, Function<Theme, Font> font, Function<Theme, Theme.Token> tone) {
        return new WrappedText(s, font, tone == null ? null : t -> tone.apply(t) == t.neutral ? t.muted : tone.apply(t).text(), 150);
    }

    private static JComponent row(Component c) {
        JPanel r = new JPanel(new BorderLayout());
        r.setOpaque(false);
        r.add(c, BorderLayout.WEST);
        return r;
    }

    private static JPanel titled(String title, Component c) {
        JPanel p = new Stack();
        JLabel l = new JLabel(title);
        l.setFont(Theme.current().boldFont);
        p.add(l);
        p.add(c);
        return p;
    }

    /** Things below each other, as wide as there is room. */
    private static final class Stack extends JPanel {
        private static final long serialVersionUID = 1L;
        private int n;

        Stack() {
            super(new GridBagLayout());
            setOpaque(false);
        }

        @Override
        public Component add(Component c) {
            GridBagConstraints g = new GridBagConstraints();
            g.gridx = 0;
            g.gridy = n++;
            g.weightx = 1;
            g.fill = GridBagConstraints.HORIZONTAL;
            g.insets = new Insets(n == 1 ? 0 : 5, 0, 0, 0);
            add(c, g);
            return c;
        }
    }

    /** "History   2 lần, 200, cuối 14:01". */
    private static final class Grid extends JPanel {
        private static final long serialVersionUID = 1L;
        private int n;

        Grid() {
            super(new GridBagLayout());
            setOpaque(false);
        }

        void line(String name, String value, Function<Theme, Theme.Token> tone) {
            GridBagConstraints g = new GridBagConstraints();
            g.gridy = n++;
            g.anchor = GridBagConstraints.NORTHWEST;
            g.insets = new Insets(2, 0, 2, Theme.SPACE_3);
            JLabel l = Ui.muted(name);
            l.setPreferredSize(new Dimension(Math.max(l.getPreferredSize().width, Theme.current().scaled(66)), l.getPreferredSize().height));
            add(l, g);
            g.weightx = 1;
            g.fill = GridBagConstraints.HORIZONTAL;
            g.insets = new Insets(2, 0, 2, 0);
            add(text(value, t -> t.baseFont, tone), g);
        }
    }

    /** The sections, a line between them; never wider than the pane. */
    private static final class Column extends JPanel implements Scrollable {
        private static final long serialVersionUID = 1L;
        private int n;

        Column() {
            super(new GridBagLayout());
        }

        @Override
        public void updateUI() {
            super.updateUI();
            setBackground(Theme.current().surface);
        }

        @Override
        public void removeAll() {
            super.removeAll();
            n = 0;
        }

        void alone(Component c, int around) {
            JPanel p = new JPanel(new BorderLayout());
            p.setOpaque(false);
            p.setBorder(BorderFactory.createEmptyBorder(around, around, around, around));
            p.add(c);
            put(p);
        }

        void section(Component c, boolean first) {
            JPanel p = new JPanel(new BorderLayout()) {
                private static final long serialVersionUID = 1L;

                @Override
                protected void paintComponent(Graphics g) {
                    Theme t = Theme.current();
                    if (first) {
                        g.setColor(t.surfaceAlt);
                        g.fillRect(0, 0, getWidth(), getHeight());
                    }
                    g.setColor(t.border);
                    g.drawLine(0, first ? getHeight() - 1 : 0, getWidth(), first ? getHeight() - 1 : 0);
                }
            };
            p.setOpaque(false);
            p.setBorder(BorderFactory.createEmptyBorder(Theme.SPACE_3, Theme.SPACE_4, Theme.SPACE_3, Theme.SPACE_4));
            p.add(c);
            put(p);
        }

        private void put(Component c) {
            GridBagConstraints g = new GridBagConstraints();
            g.gridx = 0;
            g.gridy = n++;
            g.weightx = 1;
            g.fill = GridBagConstraints.HORIZONTAL;
            g.anchor = GridBagConstraints.NORTH;
            super.add(c, g);
        }

        void end() {
            GridBagConstraints g = new GridBagConstraints();
            g.gridx = 0;
            g.gridy = n++;
            g.weighty = 1;
            super.add(javax.swing.Box.createGlue(), g);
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
    }
}
