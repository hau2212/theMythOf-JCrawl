package themythofcrawl.ui;

import java.awt.BorderLayout;
import java.awt.Component;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.awt.Font;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.GridBagConstraints;
import java.awt.GridBagLayout;
import java.awt.Insets;
import java.awt.event.FocusAdapter;
import java.awt.event.FocusEvent;
import java.util.ArrayList;
import java.util.List;

import javax.swing.BorderFactory;
import javax.swing.JButton;
import javax.swing.JComponent;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.JTextArea;
import javax.swing.JTextField;
import javax.swing.SwingUtilities;
import javax.swing.text.JTextComponent;

import themythofcrawl.core.Text;
import themythofcrawl.excel.ListCheck;
import themythofcrawl.excel.TargetEntry;
import themythofcrawl.model.QaItem;
import themythofcrawl.project.Columns;
import themythofcrawl.project.ProjectData;
import themythofcrawl.project.ProjectData.Row;
import themythofcrawl.ui.kit.BarButton;
import themythofcrawl.ui.kit.Pill;
import themythofcrawl.ui.kit.WrappedText;
import themythofcrawl.ui.theme.Theme;

/** V_16.17: everything about the picked row: accounts, where it was met, questions, bugs, name and note. Of several rows: what can be done to all. */
final class ListSide {
    interface Does {
        void close();

        void status(String letter, Component on);

        void who(Component on);

        void openTree(int gid);

        void openOthers(Row r);

        void question(Row r, ProjectData.QaRef q);

        void openBugs(Row r);

        void write(Row r, String col, String text);

        void fix(Row r, ListCheck.Problem p, ListCheck.Fix f);

        /** The buttons for several rows. */
        List<JButton> many();
    }

    final JScrollPane panel;
    private final SidePane.Column column = new SidePane.Column();
    private final Does does;
    private final List<Text1> texts = new ArrayList<>();
    private String shown = "";

    ListSide(Does does) {
        this.does = does;
        panel = MainPanel.scroll(column);
        panel.setHorizontalScrollBarPolicy(JScrollPane.HORIZONTAL_SCROLLBAR_NEVER);
        panel.setBorder(BorderFactory.createEmptyBorder());
        panel.setMinimumSize(new Dimension(Theme.current().scaled(240), 0));
        panel.setPreferredSize(new Dimension(Theme.current().scaled(352), 200));
    }

    /** One of the two texts of a row, saved when it is left. */
    private final class Text1 extends FocusAdapter {
        final Row row;
        final String col;
        final JTextComponent in;
        String saved;

        Text1(Row r, String col, JTextComponent c, String now) {
            row = r;
            this.col = col;
            in = c;
            saved = now;
            c.setText(now);
            c.setCaretPosition(0);
            c.addFocusListener(this);
        }

        boolean changed() {
            return !in.getText().strip().equals(saved.strip());
        }

        void save() {
            if (changed()) {
                saved = in.getText().strip();
                does.write(row, col, saved);
            }
        }

        @Override
        public void focusLost(FocusEvent e) {
            if (!e.isTemporary()) {
                Ui.runSafe(in, this::save);
            }
        }
    }

    /** Before another row is shown, or the page is left: what was typed is not lost. */
    void save() {
        List.copyOf(texts).forEach(Text1::save);
    }

    private static String sign(List<Row> rows, ListFacts f, boolean manage) {
        StringBuilder sb = new StringBuilder().append(rows.size()).append(manage);
        if (rows.size() != 1) {
            return sb.toString();
        }
        Row r = rows.get(0);
        sb.append(r.id).append('|').append(r.stt).append(r.path).append(r.method).append(r.branch).append(r.places).append(r.bac).append(r.note).append(r.name).append(r.who)
                .append(f.met(r)).append(f.list.wrong(r)).append(f.near(r)).append(r.excluded);
        for (String l : f.data.letters()) {
            ProjectData.Cell c = r.cell(l);
            sb.append(ListCells.said(r, l).word()).append(ListCells.said(r, l).detail()).append(c.at).append(c.manual).append(c.note).append(c.bugs).append(c.conflict).append(c.by);
        }
        for (ProjectData.QaRef q : r.qa) {
            sb.append(q.item().id()).append(q.item().status()).append(q.item().question()).append(q.item().due()).append(q.item().severity());
        }
        return sb.toString();
    }

    void show(List<Row> rows, ListFacts f, boolean manage) {
        String now = rows.isEmpty() || f == null ? "none" : sign(rows, f, manage);
        if (now.equals(shown) && column.getComponentCount() > 0) {
            return;                                    // what is typed or pointed at stays
        }
        boolean same = rows.size() == 1 && !texts.isEmpty() && texts.get(0).row.id.equals(rows.get(0).id);
        Text1 typing = same ? texts.stream().filter(t -> t.in.isFocusOwner()).findFirst().orElse(null) : null;
        if (!same) {
            save();
        }
        int at = same ? panel.getVerticalScrollBar().getValue() : 0;
        shown = now;
        column.removeAll();
        texts.clear();
        if (now.equals("none")) {
            column.alone(WrappedText.muted("Bôi một dòng để xem từng tài khoản, các lần gặp, câu hỏi và ghi chú", 200), Theme.SPACE_4);
        } else if (rows.size() > 1) {
            many(rows);
        } else {
            one(rows.get(0), f, manage);
        }
        column.end();
        if (typing != null) {                          // the row changed under the hands of the user: go on typing
            for (Text1 t : texts) {
                if (t.col.equals(typing.col)) {
                    boolean mine = typing.changed();
                    int dot = typing.in.getCaretPosition();
                    if (mine) {
                        t.in.setText(typing.in.getText());
                    }
                    t.in.setCaretPosition(Math.min(dot, t.in.getText().length()));
                    t.in.requestFocusInWindow();
                }
            }
        }
        column.revalidate();
        column.repaint();
        SwingUtilities.invokeLater(() -> panel.getVerticalScrollBar().setValue(at));
    }

    // ------------------------------------------------------------------ several rows
    private void many(List<Row> rows) {
        JPanel head = new JPanel(new BorderLayout(Theme.SPACE_2, 0));
        head.setOpaque(false);
        JLabel l = new JLabel(rows.size() + " API đang chọn");
        l.setFont(Theme.current().boldFont);
        head.add(l, BorderLayout.CENTER);
        head.add(cross(), BorderLayout.EAST);
        column.section(head, true);
        SidePane.Stack s = new SidePane.Stack();
        does.many().forEach(b -> {
            b.putClientProperty(Reachable.NOT_LISTED, Boolean.TRUE);
            s.add(b);
        });
        s.add(SidePane.text("Làm cho cả " + rows.size() + " API cùng lúc, Ctrl+Z để hoàn tác.", t -> t.smallFont, t -> t.neutral));
        column.section(s, false);
    }

    private JButton cross() {
        BarButton b = BarButton.icon(ListSide::x, "Đóng khung chi tiết").look(BarButton.Look.BARE, null);
        b.setToolTipText("Đóng khung chi tiết");
        b.putClientProperty(Reachable.NOT_LISTED, Boolean.TRUE);
        b.addActionListener(Ui.safe(e -> does.close()));
        return b;
    }

    static javax.swing.Icon x(java.awt.Color c, int size) {
        return new javax.swing.Icon() {
            @Override
            public void paintIcon(Component on, Graphics g0, int x, int y) {
                Graphics2D g = (Graphics2D) g0.create();
                CompareTable.quality(g);
                g.setColor(c);
                g.setStroke(new java.awt.BasicStroke(1.6f, java.awt.BasicStroke.CAP_ROUND, java.awt.BasicStroke.JOIN_ROUND));
                int in = Math.max(2, size / 6);
                g.drawLine(x + in, y + in, x + size - in, y + size - in);
                g.drawLine(x + size - in, y + in, x + in, y + size - in);
                g.dispose();
            }

            @Override
            public int getIconWidth() {
                return size;
            }

            @Override
            public int getIconHeight() {
                return size;
            }
        };
    }

    // ------------------------------------------------------------------ one row
    private void one(Row r, ListFacts f, boolean manage) {
        head(r, f);
        file(r, f, manage);
        accounts(r, f);
        met(r, f);
        questions(r);
        bugs(r);
        notes(r);
    }

    private void head(Row r, ListFacts f) {
        JPanel p = new JPanel(new BorderLayout(Theme.SPACE_2, Theme.SPACE_1));
        p.setOpaque(false);
        JPanel left = new JPanel(new BorderLayout());
        left.setOpaque(false);
        left.add(Pill.badge(r.method.isEmpty() ? "mọi" : r.method, t -> r.method.contains(",") || r.method.isEmpty() ? t.neutral : t.method(r.method)), BorderLayout.NORTH);
        JPanel right = new JPanel(new BorderLayout());
        right.setOpaque(false);
        right.add(cross(), BorderLayout.NORTH);
        p.add(left, BorderLayout.WEST);
        p.add(SidePane.text(r.path, t -> t.monoBoldFont, null), BorderLayout.CENTER);
        p.add(right, BorderLayout.EAST);
        List<String> about = new ArrayList<>();
        if (!r.stt.isEmpty()) {
            about.add("STT " + r.stt);
        }
        if (!r.branch.isEmpty()) {
            about.add(f.list.shortBranch(r.branch));
        }
        p.add(SidePane.text(String.join(", ", about) + (r.host.isEmpty() ? "" : "\n" + (r.hosts.size() > 1 ? String.join(", ", r.hosts) : r.host)),
                t -> t.smallFont, t -> t.neutral), BorderLayout.SOUTH);
        column.section(p, true);
    }

    /** Where the row is in the file, and what is wrong with it. */
    private void file(Row r, ListFacts f, boolean manage) {
        TargetEntry e = f.entry(r);
        List<ListCheck.Problem> wrong = f.list.wrong(r);
        if (e == null || wrong.isEmpty() && Text.nz(e.position()).isBlank() && f.near(r).isEmpty()) {
            return;
        }
        SidePane.Stack s = new SidePane.Stack();
        s.add(SidePane.text("Dòng " + e.line() + (Text.nz(e.position()).isBlank() ? "" : ", " + e.position()), t -> t.baseFont, null));
        if (!f.near(r).isEmpty()) {
            s.add(SidePane.text("Chưa gặp. API gần giống: " + f.near(r), t -> t.baseFont, t -> t.neutral));
        }
        for (ListCheck.Problem p : wrong) {
            s.add(SidePane.row(Pill.badge(p.text(), t -> t.danger)));
            JPanel b = buttons();
            for (ListCheck.Fix x : p.fixes()) {
                b.add(button(x.label(), () -> does.fix(r, p, x)));
            }
            s.add(b);
        }
        if (!wrong.isEmpty()) {
            s.add(SidePane.text("Chỉ sửa trong JCrawl, file gốc giữ nguyên.", t -> t.smallFont, t -> t.neutral));
        }
        column.section(SidePane.titled("Trong file chuẩn", s), false);
    }

    private void accounts(Row r, ListFacts f) {
        JPanel g = new JPanel(new GridBagLayout());
        g.setOpaque(false);
        int y = 0;
        for (String l : f.data.letters()) {
            Said b = new Said(ListCells.said(r, l), r.cell(l));
            b.getAccessibleContext().setAccessibleName("Trạng thái của " + f.data.config().accountDisplay(l));
            b.setToolTipText(ListCells.tip(r, l, f.data.config().accountDisplay(l)));
            b.addActionListener(Ui.safe(e -> does.status(l, b)));
            line(g, y++, f.data.config().accountDisplay(l), b);
        }
        BarButton who = new BarButton(r.who.isEmpty() ? "Chưa giao" : r.who).glyph((c, n) -> Icons.users(c, n)).opens();
        who.setToolTipText("Người được giao làm API này");
        who.addActionListener(Ui.safe(e -> does.who(who)));
        who.putClientProperty(Reachable.NOT_LISTED, Boolean.TRUE);
        line(g, y, "Giao cho", who);
        SidePane.Stack s = new SidePane.Stack();
        s.add(g);
        if (!r.bac.isEmpty()) {
            s.add(SidePane.text(r.bac, t -> t.baseFont, t -> t.danger));
        }
        for (String l : f.data.letters()) {
            ProjectData.Cell c = r.cell(l);
            if (c.conflict || !c.note.isEmpty()) {
                s.add(SidePane.text(ListCells.tip(r, l, f.data.config().accountDisplay(l)), t -> t.smallFont, t -> c.conflict ? t.warning : t.neutral));
            }
        }
        column.section(s, false);
    }

    private static void line(JPanel g, int y, String name, JComponent c) {
        GridBagConstraints at = new GridBagConstraints();
        at.gridy = y;
        at.anchor = GridBagConstraints.WEST;
        at.insets = new Insets(y == 0 ? 0 : 6, 0, 0, Theme.SPACE_3);
        JLabel l = new JLabel(BarButton.clip(name, new JLabel().getFontMetrics(Theme.current().baseFont), Theme.current().scaled(120)));
        l.setToolTipText(name);
        g.add(l, at);
        at.weightx = 1;
        at.fill = GridBagConstraints.HORIZONTAL;
        at.insets = new Insets(y == 0 ? 0 : 6, 0, 0, 0);
        g.add(c, at);
    }

    private static String at(ListFacts.Met m) {
        return m.atMs() > 0 ? CompareLine.when(m.atMs()) : m.time();
    }

    private static java.awt.FontMetrics metrics(java.awt.Font f) {
        return new JLabel().getFontMetrics(f);
    }

    private void met(Row r, ListFacts f) {
        int n = f.met(r);
        List<ListFacts.Met> last = f.last(r, 6);
        boolean others = f.data.letters().stream().anyMatch(l -> !l.equals(f.mine) && r.cell(l).apis > 0);
        if (n == 0 && last.isEmpty() && !others) {
            return;
        }
        SidePane.Stack s = new SidePane.Stack();
        java.awt.FontMetrics fm = metrics(Theme.current().smallFont);
        int wide = last.stream().mapToInt(m -> fm.stringWidth(at(m))).max().orElse(0) + Theme.current().scaled(Theme.SPACE_2);
        for (ListFacts.Met m : last) {
            JPanel p = new JPanel(new BorderLayout(Theme.SPACE_2, 0));
            p.setOpaque(false);
            p.add(SidePane.text(at(m), t -> t.smallFont, t -> t.neutral), BorderLayout.WEST);
            ((JComponent) p.getComponent(0)).setPreferredSize(new Dimension(wide, p.getComponent(0).getPreferredSize().height));
            p.add(SidePane.text(Text.shortPath(m.path(), 160) + (m.times() > 1 ? "  (" + m.times() + " lần)" : ""), t -> t.monoSmallFont, null), BorderLayout.CENTER);
            s.add(p);
        }
        if (r.places.size() > 1) {
            s.add(SidePane.text("Ở " + r.places.size() + " nhánh: " + String.join(", ", r.places.stream().map(f.list::shortBranch).toList()), t -> t.smallFont, t -> t.neutral));
        }
        JPanel b = buttons();
        if (!f.apis(r).isEmpty()) {
            b.add(button("Mở trên cây", () -> does.openTree(f.apis(r).get(0).gid())));
        }
        if (others && f.data.config().shareDetails) {
            b.add(button("Xem của người khác", () -> does.openOthers(r)));
        }
        if (b.getComponentCount() > 0) {
            s.add(b);
        }
        column.section(SidePane.titled(n == 0 ? "Bạn chưa gặp API này" : "Đã gặp " + n + " lần", s), false);
    }

    private void questions(Row r) {
        SidePane.Stack s = new SidePane.Stack();
        for (ProjectData.QaRef q : r.qa) {
            QaItem i = q.item();
            boolean open = ListCells.open(i), note = i.kind() != QaItem.Kind.QA;
            JPanel p = new JPanel(new BorderLayout(Theme.SPACE_2, 0));
            p.setOpaque(false);
            JLabel icon = new JLabel(note ? Icons.document(Theme.current().muted, 14) : Icons.chat((open ? Theme.current().warning : Theme.current().success).text(), 14));
            icon.setVerticalAlignment(JLabel.TOP);
            p.add(icon, BorderLayout.WEST);
            SidePane.Stack w = new SidePane.Stack();
            w.add(SidePane.text(Text.blank(i.question()) ? "(chưa viết câu hỏi)" : Text.cut(i.question().strip(), 400), t -> t.baseFont, null));
            if (!note && !Text.blank(i.answer())) {
                w.add(SidePane.text("Trả lời: " + Text.cut(i.answer().strip(), 300), t -> t.baseFont, t -> t.success));
            }
            w.add(SidePane.text(about(q, note), t -> t.smallFont, t -> t.neutral));
            p.add(w, BorderLayout.CENTER);
            s.add(p);
            JPanel b = buttons();
            b.add(button(note ? "Mở ghi chú" : "Mở câu hỏi", () -> does.question(r, q)));
            s.add(b);
        }
        JPanel b = buttons();
        b.add(button(r.qa.isEmpty() ? "Đặt câu hỏi" : "Hỏi thêm", () -> does.question(r, null)));
        s.add(b);
        column.section(SidePane.titled("Hỏi đáp", s), false);
    }

    private static String about(ProjectData.QaRef q, boolean note) {
        QaItem i = q.item();
        List<String> w = new ArrayList<>();
        if (note) {
            w.add("Nội bộ");
        } else {
            w.add("Mức " + i.severity().label.toLowerCase(java.util.Locale.ROOT));
            if (!Text.blank(i.due())) {
                w.add("hạn " + i.due());
            }
            w.add(switch (i.status()) {
                case OPEN -> "chưa gửi khách";
                case SENT -> "chờ khách trả lời";
                case ANSWERED -> "đã trả lời";
                case CLOSED -> "đã xong";
            });
        }
        w.add(q.letter() + (Text.blank(q.member()) ? "" : ", " + q.member()));
        return String.join(", ", w);
    }

    private void bugs(Row r) {
        SidePane.Stack s = new SidePane.Stack();
        r.cells.forEach((l, c) -> c.bugs.forEach(b -> {
            JPanel p = new JPanel(new BorderLayout(Theme.SPACE_2, 0));
            p.setOpaque(false);
            JLabel icon = new JLabel(Icons.warn(Theme.current().danger.text(), 14));
            icon.setVerticalAlignment(JLabel.TOP);
            p.add(icon, BorderLayout.WEST);
            p.add(SidePane.text(b + " (" + l + ")", t -> t.baseFont, null), BorderLayout.CENTER);
            s.add(p);
        }));
        if (s.getComponentCount() == 0) {
            return;
        }
        JPanel b = buttons();
        b.add(button("Mở trang Lỗi", () -> does.openBugs(r)));
        s.add(b);
        column.section(SidePane.titled("Lỗi", s), false);
    }

    private void notes(Row r) {
        JTextField name = new JTextField();
        name.getAccessibleContext().setAccessibleName("Tên chức năng");
        texts.add(new Text1(r, Columns.FN, name, r.name));
        name.addActionListener(Ui.safe(e -> save()));
        column.section(SidePane.titled("Tên chức năng", name), false);
        JTextArea note = new JTextArea(3, 10);
        note.setLineWrap(true);
        note.setWrapStyleWord(true);
        note.setFont(Theme.current().baseFont);
        note.getAccessibleContext().setAccessibleName("Ghi chú");
        note.setFocusTraversalKeys(java.awt.KeyboardFocusManager.FORWARD_TRAVERSAL_KEYS, null);
        note.setFocusTraversalKeys(java.awt.KeyboardFocusManager.BACKWARD_TRAVERSAL_KEYS, null);
        Ui.key(note, "ctrl ENTER", this::save);
        texts.add(new Text1(r, Columns.NOTE, note, r.note));
        SidePane.Stack s = new SidePane.Stack();
        s.add(MainPanel.scroll(note));
        s.add(SidePane.text("Tự lưu khi rời ô. Cả nhóm cùng thấy.", t -> t.smallFont, t -> t.neutral));
        column.section(SidePane.titled("Ghi chú", s), false);
    }

    // ------------------------------------------------------------------ building blocks
    private static JPanel buttons() {
        JPanel p = new JPanel(new WrapLayout(FlowLayout.LEFT, Theme.SPACE_2, Theme.SPACE_1));
        p.setOpaque(false);
        p.setBorder(BorderFactory.createEmptyBorder(0, -Theme.SPACE_2, 0, 0));
        return p;
    }

    private static JButton button(String text, Runnable run) {
        BarButton b = new BarButton(text);
        b.putClientProperty(Reachable.NOT_LISTED, Boolean.TRUE);
        b.addActionListener(Ui.safe(e -> run.run()));
        return b;
    }

    /** The result of one account: the same dot and word as in the table; opens the list to set it by hand. */
    static final class Said extends JButton {
        private static final long serialVersionUID = 1L;
        private final transient ListCells.Said said;
        private final transient ProjectData.Cell cell;

        Said(ListCells.Said s, ProjectData.Cell c) {
            super(s.word());
            said = s;
            cell = c;
            setCursor(java.awt.Cursor.getPredefinedCursor(java.awt.Cursor.HAND_CURSOR));
            putClientProperty(Reachable.NOT_LISTED, Boolean.TRUE);
        }

        @Override
        public void updateUI() {
            setUI(new javax.swing.plaf.basic.BasicButtonUI());
            setBorder(null);
            setOpaque(false);
            setContentAreaFilled(false);
            setRolloverEnabled(true);
        }

        @Override
        public Dimension getPreferredSize() {
            return new Dimension(Theme.current().scaled(150), Theme.current().scaled(Theme.CONTROL));
        }

        @Override
        public Dimension getMinimumSize() {
            return new Dimension(80, Theme.current().scaled(Theme.CONTROL));
        }

        @Override
        protected void paintComponent(Graphics g0) {
            Graphics2D g = (Graphics2D) g0.create();
            CompareTable.quality(g);
            Theme t = Theme.current();
            int w = getWidth(), h = getHeight(), arc = 2 * t.scaled(Theme.ROUND), d = t.scaled(9), x = 10;
            g.setColor(getModel().isRollover() ? t.hover : t.surface);
            g.fillRoundRect(0, 0, w - 1, h - 1, arc, arc);
            g.setColor(isFocusOwner() ? t.info.base() : t.border);
            g.drawRoundRect(0, 0, w - 1, h - 1, arc, arc);
            Theme.Token k = said.tone().apply(t);
            g.setColor(said.ring() ? t.muted : k.base());
            if (said.ring()) {
                g.drawOval(x, (h - d) / 2, d - 1, d - 1);
            } else {
                g.fillOval(x, (h - d) / 2, d, d);
            }
            Font f = t.baseFont;
            int end = w - 26;
            x = ListPaint.words(g, said.loud() ? k.text() : said.ring() ? t.muted : t.fg, f, said.word(), x + d + 7, h, end - x - d - 7);
            List<String> more = new ArrayList<>();
            if (!said.detail().isEmpty()) {
                more.add(said.detail());
            }
            if (cell.manual) {
                more.add("đặt tay");
            } else if (cell.at > 0 && !said.ring()) {
                more.add(CompareLine.when(cell.at));
            }
            ListPaint.words(g, t.muted, f, String.join(", ", more), x + 6, h, end - x - 6);
            javax.swing.Icon c = Icons.chevronDown(t.muted, t.scaled(10));
            c.paintIcon(this, g, w - 10 - c.getIconWidth(), (h - c.getIconHeight()) / 2);
            g.dispose();
        }
    }
}
