package themythofcrawl.ui;

import java.awt.BorderLayout;
import java.awt.Component;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Function;

import javax.swing.BorderFactory;
import javax.swing.JButton;
import javax.swing.JComboBox;
import javax.swing.JComponent;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.text.JTextComponent;

import themythofcrawl.core.Text;
import themythofcrawl.server.RoundStore;
import themythofcrawl.server.ServerItem;
import themythofcrawl.server.WriteLog;
import themythofcrawl.ui.ServerFacts.Kind;
import themythofcrawl.ui.ServerFacts.Row;
import themythofcrawl.ui.kit.BarButton;
import themythofcrawl.ui.kit.Pill;
import themythofcrawl.ui.kit.ThemedCombo;
import themythofcrawl.ui.kit.WrappedText;
import themythofcrawl.ui.theme.Theme;

/**
 * V_16.17: beside the table of "Server": the name, the note and the person of the picked line to type in, and what the server says now.
 * What is typed stays with its line until it is written or dropped. EDT.
 */
final class ServerSide {
    interface Does {
        /** Typed into the picked line; {@code to}: only what is another than on the server, empty = nothing any more. */
        void typed(Row r, Map<String, String> to);

        void write(Row r, Map<String, String> to);

        void owner(List<Row> of, String who);

        void nameMany(List<Row> of);

        void keepServer(Row r);

        void takeMine(Row r);

        void open(Row r);

        void compare(Row r);

        void styles();

        /** Names for the line from its branch, by the style that makes them; the usual one first. */
        Map<String, String> names(Row r);

        void undo(WriteLog.Batch b);

        void resume(WriteLog.Batch b, boolean failed);
    }

    /** What is typed for a line, over the values it was typed over. */
    record Draft(Map<String, String> from, Map<String, String> to) {
    }

    final JScrollPane panel;
    private final SidePane.Column column = new SidePane.Column();
    private final Does does;
    private Row row;
    private String shown = "";
    private boolean filling;
    /** By field; the owner's is the editor of its list. */
    final Map<String, JTextComponent> fields = new LinkedHashMap<>();
    /** For tests: the main one first. */
    List<JButton> buttons = List.of();
    private BarButton write, drop;
    private JLabel hint;
    private boolean locked;
    /** A button that cannot be used here, also when nothing is being written. */
    private static final String NEVER = "tmoc.server.never";

    ServerSide(Does does) {
        this.does = does;
        panel = MainPanel.scroll(column);
        panel.setHorizontalScrollBarPolicy(JScrollPane.HORIZONTAL_SCROLLBAR_NEVER);
        panel.setBorder(BorderFactory.createEmptyBorder());
        panel.setMinimumSize(new Dimension(Theme.current().scaled(220), 0));
        panel.setPreferredSize(new Dimension(Theme.current().scaled(350), 200));
    }

    /** While something is written nothing else is asked for. */
    void lock(boolean on) {
        locked = on;
        buttons.forEach(b -> b.setEnabled(!on && !Boolean.TRUE.equals(((JComponent) b).getClientProperty(NEVER))));
        ready();
    }

    // ------------------------------------------------------------------ what it shows
    void nothing(String words) {
        anew("-" + words, () -> column.alone(WrappedText.muted(words, 200), Theme.SPACE_4));
    }

    /** One line. {@code change}: what happened to it, null = that is not the question. */
    void show(Row r, Draft d, RoundStore.Change change, List<String> people) {
        String now = r.id() + "|" + r.kinds() + r.branch() + r.mine() + (r.item() == null ? r.api().sent() : "" + r.item()) + (r.clash() == null ? "" : r.clash().of()) + (change == null ? "" : "" + change);
        if (d != null && !d.to.equals(row != null && row.id().equals(r.id()) ? wanted() : null)) {
            now += "|" + d;
        } else if (d == null && row != null && row.id().equals(r.id()) && typed) {
            now += "|dropped";
        }
        if (now.equals(shown)) {
            return;
        }
        String into = row != null && row.id().equals(r.id()) ? focused() : null;
        int caret = into == null ? 0 : fields.get(into).getCaretPosition();
        int at = row != null && row.id().equals(r.id()) ? panel.getVerticalScrollBar().getValue() : 0;
        String key = now;
        anew(key, () -> {
            row = r;
            typed = d != null;
            head(r);
            if (change != null) {
                changed(change);
            }
            if (r.clash() != null) {
                clash(r);
            }
            if (r.item() == null) {
                missing(r);
            } else {
                edit(r, d, people);
                server(r);
            }
            here(r);
        });
        shown = r.id() + "|" + r.kinds() + r.branch() + r.mine() + (r.item() == null ? r.api().sent() : "" + r.item()) + (r.clash() == null ? "" : r.clash().of()) + (change == null ? "" : "" + change);
        if (into != null && fields.get(into) != null) {
            JTextComponent f = fields.get(into);
            f.setCaretPosition(Math.min(caret, f.getDocument().getLength()));
            f.requestFocusInWindow();
        }
        javax.swing.SwingUtilities.invokeLater(() -> panel.getVerticalScrollBar().setValue(at));
    }

    /** The user typed something here that is not written yet. */
    private boolean typed;

    private void anew(String key, Runnable fill) {
        if (key.equals(shown)) {
            return;
        }
        shown = key;
        filling = true;
        try {
            row = null;
            typed = false;
            write = null;
            drop = null;
            hint = null;
            fields.clear();
            buttons = List.of();
            column.removeAll();
            fill.run();
            column.end();
        } finally {
            filling = false;
        }
        ready();
        column.revalidate();
        column.repaint();
    }

    private String focused() {
        for (Map.Entry<String, JTextComponent> f : fields.entrySet()) {
            if (f.getValue().isFocusOwner()) {
                return f.getKey();
            }
        }
        return null;
    }

    private void head(Row r) {
        JPanel p = new JPanel(new BorderLayout(Theme.SPACE_2, Theme.SPACE_1));
        p.setOpaque(false);
        JPanel left = new JPanel(new BorderLayout());
        left.setOpaque(false);
        left.add(Pill.badge(r.method(), t -> t.method(r.method())), BorderLayout.NORTH);
        p.add(left, BorderLayout.WEST);
        p.add(SidePane.text(r.path(), t -> t.monoBoldFont, null), BorderLayout.CENTER);
        String host = r.item() == null ? r.host() : (r.item().secure() ? "" : "http, ") + r.host() + (r.item().port() == 443 || r.item().port() == 80 ? "" : ":" + r.item().port());
        p.add(SidePane.text(host, t -> t.smallFont, t -> t.neutral), BorderLayout.SOUTH);
        column.section(p, true);
    }

    // ------------------------------------------------------------------ typing
    private void edit(Row r, Draft d, List<String> people) {
        ServerItem i = r.item();
        Map<String, String> names = does.names(r);
        String proposal = i.nameEmpty() && !names.isEmpty() ? names.values().iterator().next() : "";
        boolean moved = d != null && d.from.entrySet().stream().anyMatch(e -> !WriteLog.field(i, e.getKey()).equals(e.getValue()));
        SidePane.Area name = new SidePane.Area(1);
        name.setText(value(d, i, "name", proposal));
        JPanel n = SidePane.titled("Tên trên server", name.box());
        if (!names.isEmpty()) {
            BarButton take = new BarButton("Tên theo nhánh").glyph(Icons::branch).opens(() -> nameMenu(r));
            take.setToolTipText("Lấy tên từ nhánh của API này trong extension");
            take.putClientProperty(Reachable.NOT_LISTED, Boolean.TRUE);
            n.add(SidePane.row(take));
        }
        SidePane.Area note = new SidePane.Area(3);
        note.setText(value(d, i, "note", ""));
        JComboBox<String> owner = who(people);
        owner.setSelectedItem(value(d, i, "owner", ""));
        fields.put("name", name);
        fields.put("note", note);
        fields.put("owner", (JTextComponent) owner.getEditor().getEditorComponent());
        name.getAccessibleContext().setAccessibleName("Tên trên server");
        note.getAccessibleContext().setAccessibleName("Ghi chú trên server");
        JPanel all = new SidePane.Stack(Theme.SPACE_3);
        if (moved) {
            all.add(DialogFrame.note("Dòng này trên server đã đổi sau khi bạn bắt đầu sửa. Xem lại phần dưới rồi hãy ghi.", t -> t.warning));
        }
        all.add(n);
        all.add(SidePane.titled("Ghi chú", note.box()));
        all.add(SidePane.titled("Người làm", owner));
        write = new BarButton("Ghi lên server").look(BarButton.Look.SOLID, t -> t.send).glyph((c, s) -> Icons.arrowUp(c, s));
        write.setToolTipText("Hỏi lại trước khi ghi (Ctrl+Enter)");
        write.addActionListener(Ui.safe(e -> does.write(r, wanted())));
        drop = new BarButton("Bỏ thay đổi");
        drop.setToolTipText("Lấy lại đúng những gì trên server đang có");
        drop.addActionListener(Ui.safe(e -> does.typed(r, Map.of())));
        for (BarButton b : new BarButton[] {write, drop}) {
            b.putClientProperty(Reachable.NOT_LISTED, Boolean.TRUE);
        }
        buttons = List.of(write, drop);
        all.add(line(write, drop));
        hint = Ui.muted(" ");
        all.add(hint);
        column.section(all, false);
        fields.values().forEach(f -> {
            Ui.onType(f, this::typing);
            Ui.key(f, "ctrl ENTER", () -> {
                if (write != null && write.isEnabled()) {
                    write.doClick(0);
                }
            });
        });
        Ui.key(name, "ENTER", () -> note.requestFocusInWindow());                // a name is one line
    }

    /** Somebody of the round, or a name that is typed. */
    private static JComboBox<String> who(List<String> people) {
        JComboBox<String> b = new ThemedCombo<>(people.toArray(new String[0]));
        b.setEditable(true);
        b.setMaximumRowCount(14);
        b.setPreferredSize(new Dimension(10, Theme.current().scaled(Theme.CONTROL)));
        b.getAccessibleContext().setAccessibleName("Người làm");
        return b;
    }

    private static String value(Draft d, ServerItem i, String field, String otherwise) {
        String now = WriteLog.field(i, field);
        return d != null && d.to.containsKey(field) ? d.to.get(field) : now.isEmpty() && d == null ? otherwise : now;
    }

    private javax.swing.JPopupMenu nameMenu(Row r) {
        ClusterMenu m = ClusterMenu.popup();
        does.names(r).forEach((style, name) -> m.item(name, Icons::branch, style, () -> {
            JTextComponent f = fields.get("name");
            if (row != null && row.id().equals(r.id()) && f != null) {
                f.setText(name);
                f.requestFocusInWindow();
            }
        }));
        m.cluster(Theme.Cluster.MINOR);
        m.item("Thêm kiểu tên...", Icons::sliders, does::styles);
        return m.menu();
    }

    /** What the fields say and the server does not. */
    Map<String, String> wanted() {
        Map<String, String> out = new HashMap<>();
        if (row != null && row.item() != null) {
            fields.forEach((k, f) -> {
                String v = "note".equals(k) ? f.getText().strip() : f.getText().replaceAll("\\s*\\R\\s*", " ").trim();
                if (!v.equals(WriteLog.field(row.item(), k)) && !v.equals(WriteLog.field(row.item(), k).trim())) {
                    out.put(k, v);
                }
            });
        }
        return out;
    }

    private void typing() {
        if (filling || row == null) {
            return;
        }
        typed = true;
        ready();
        Map<String, String> to = wanted();
        typed = !to.isEmpty();
        does.typed(row, to);
    }

    private void ready() {
        if (write == null) {
            return;
        }
        boolean any = !wanted().isEmpty();
        write.setEnabled(any && !locked);
        drop.setEnabled(typed && !locked);
        hint.setText(locked && any ? "Đợi lần ghi đang chạy xong đã" : !any ? "Giống bản trên server" : typed ? "Chưa ghi lên server" : "Tên này là gợi ý theo nhánh, chưa ghi");
    }

    /** The first field, ready to type in (F2). */
    void focus() {
        JTextComponent f = fields.get("name");
        if (f != null) {
            f.requestFocusInWindow();
            f.selectAll();
        }
    }

    // ------------------------------------------------------------------ what is known
    private void server(Row r) {
        ServerItem i = r.item();
        SidePane.Grid g = new SidePane.Grid();
        g.line("Tên", i.nameEmpty() ? "Chưa đặt" : i.name(), i.nameEmpty() ? t -> t.neutral : null);
        if (!Text.blank(i.note())) {
            g.line("Ghi chú", i.note(), null);
        }
        g.line("Người làm", Text.blank(i.owner()) ? "Chưa có" : i.owner(), Text.blank(i.owner()) ? t -> t.neutral : null);
        g.line("Đẩy lên", join(ServerFacts.when(i.time()), i.user(), i.esCount() > 1 ? i.esCount() + " lần" : ""), null);
        if (!Text.blank(i.updatedAt()) || !Text.blank(i.updatedBy())) {
            g.line("Sửa lần cuối", join(ServerFacts.when(i.updatedAt()), i.updatedBy()), null);
        }
        g.line("Mã trả về", i.statusCode() == 0 ? "Không rõ" : String.valueOf(i.statusCode()), r.is(Kind.CODE) ? t -> t.danger : null);
        if (!Text.blank(i.status())) {
            g.line("Tiến độ", i.status(), null);
        }
        if (i.vulnerable()) {
            g.line("Lỗ hổng", "Đã đánh dấu có lỗ hổng", t -> t.danger);
        }
        JPanel p = SidePane.titled("Trên server đang là", g);
        BarButton copy = plain("Chép tên", () -> Ui.copyToClipboard(i.name()));
        copy.setEnabled(!i.nameEmpty());
        p.add(line(copy, plain("Chép URL", () -> Ui.copyToClipboard(i.url()))));
        column.section(p, false);
        if (!i.history().isEmpty()) {
            JPanel h = new SidePane.Stack();
            int from = Math.max(0, i.history().size() - 12);
            for (int k = i.history().size() - 1; k >= from; k--) {
                h.add(SidePane.text(past(i.history().get(k)), t -> t.baseFont, null));
            }
            if (from > 0) {
                h.add(SidePane.text("Còn " + from + " lần cũ hơn", t -> t.smallFont, t -> t.neutral));
            }
            column.section(SidePane.titled("Lịch sử trên server (" + i.history().size() + ")", h), false);
        }
    }

    /** One entry of the server's own history, whatever it writes there. */
    static String past(Map<String, Object> m) {
        List<String> out = new ArrayList<>();
        m.forEach((k, v) -> {
            String s = v == null ? "" : String.valueOf(v).trim();
            if (!s.isEmpty()) {
                out.add(k + ": " + Text.cut(s, 200));
            }
        });
        return String.join(", ", out);
    }

    private static String join(String... of) {
        List<String> l = java.util.Arrays.stream(of).filter(s -> !Text.blank(s)).toList();
        return l.isEmpty() ? "Không rõ" : String.join(", ", l);
    }

    private void here(Row r) {
        SidePane.Grid g = new SidePane.Grid();
        JPanel p = SidePane.titled("Trong extension", g);
        if (r.gid() == 0) {
            g.line("Nhánh", "Extension chưa có API này", t -> t.neutral);
            p.add(line(plain("Xem ở trang Đối chiếu", () -> does.compare(r))));
        } else {
            g.line("Nhánh", Text.blank(r.branch()) ? "Chưa vào nhánh nào" : r.branch(), null);
            g.line("Mã trả về", r.mine() == null ? "Chưa có" : String.valueOf(r.mine()), r.is(Kind.CODE) ? t -> t.danger : null);
            if (r.is(Kind.VULN)) {
                p.add(SidePane.text("Extension chưa đánh dấu lỗi nào cho API này.", t -> t.baseFont, t -> t.danger));
            }
            p.add(line(plain("Xem trong Cây", () -> does.open(r))));
        }
        column.section(p, false);
    }

    private void missing(Row r) {
        boolean sent = r.api().sent() >= 0;
        JPanel p = new SidePane.Stack();
        p.add(SidePane.text(sent ? "Đã đẩy, round được đọc lại vài lần để xem đã vào chưa." : "Round chưa có API này nên chưa được tính.", t -> t.baseFont, null));
        p.add(SidePane.text("Đẩy ở trang Đối chiếu: đúng request và response đã lưu, không gửi lại tới site.", t -> t.smallFont, t -> t.neutral));
        BarButton b = new BarButton("Mở trang Đối chiếu").look(BarButton.Look.TINT, t -> t.accent).glyph((c, s) -> Icons.compare(c, s));
        b.addActionListener(Ui.safe(e -> does.compare(r)));
        b.putClientProperty(Reachable.NOT_LISTED, Boolean.TRUE);
        buttons = List.of(b);
        p.add(b);
        column.section(p, false);
    }

    private void clash(Row r) {
        WriteLog.Line l = r.clash().of();
        SidePane.Grid g = new SidePane.Grid();
        l.want().to().forEach((k, v) -> {
            String f = ServerEditor.FIELD_LABEL.get(k);
            g.line(f + " bạn định ghi", v.isEmpty() ? "Để trống" : v, null);
            String now = WriteLog.field(r.item(), k);
            g.line(f + " đang là", now.isEmpty() ? "Để trống" : now, t -> t.orange);
        });
        g.line("Người sửa", join(ServerFacts.when(r.item().updatedAt()), r.item().updatedBy()), null);
        JPanel p = SidePane.titled("Người khác vừa sửa dòng này", g);
        p.add(SidePane.text("Lần ghi của bạn đã bỏ qua dòng này để không đè lên.", t -> t.smallFont, t -> t.neutral));
        BarButton keep = plain("Giữ bản trên server", () -> does.keepServer(r)), mine = plain("Ghi bản của tôi...", () -> does.takeMine(r));
        p.add(line(keep, mine));
        keep.setEnabled(!locked);
        mine.setEnabled(!locked);
        column.section(p, false);
    }

    private void changed(RoundStore.Change c) {
        SidePane.Grid g = new SidePane.Grid();
        if (!c.before().isEmpty() || !c.after().isEmpty()) {
            g.line("Trước", c.before().isEmpty() ? "Để trống" : c.before(), null);
            g.line("Sau", c.after().isEmpty() ? "Để trống" : c.after(), null);
        }
        g.line("Ai", Text.blank(c.by()) ? "Không rõ" : c.by(), null);
        g.line("Lúc", ServerFacts.when(c), null);
        column.section(SidePane.titled(c.kind().label, g), false);
    }

    /** A line that is not on the server any more. */
    void gone(RoundStore.Change c) {
        anew("gone" + c, () -> {
            ServerItem i = c.item();
            head(new Row("", i, null, 0, i.method(), i.host(), i.pathWithQuery(), "", null, java.util.Set.of(), null, ""));
            changed(c);
            column.alone(WrappedText.muted("Dòng này không còn trên server.", 200), Theme.SPACE_4);
        });
    }

    // ------------------------------------------------------------------ several lines
    void several(List<Row> of, List<String> people) {
        StringBuilder key = new StringBuilder("n");
        of.forEach(r -> key.append('|').append(r.id()));
        anew(key.toString(), () -> {
            JPanel h = new SidePane.Stack();
            h.add(SidePane.text("Đang bôi " + of.size() + " dòng", t -> t.boldFont, null));
            List<Row> on = of.stream().filter(r -> r.item() != null).toList();
            if (on.size() < of.size()) {
                h.add(SidePane.text(of.size() - on.size() + " dòng chưa có trên server nên chưa ghi được gì", t -> t.smallFont, t -> t.neutral));
            }
            column.section(h, true);
            if (on.isEmpty()) {
                return;
            }
            long known = on.stream().filter(r -> r.gid() != 0).count();
            BarButton names = new BarButton("Đặt tên theo nhánh...").look(BarButton.Look.SOLID, t -> t.accent).glyph(Icons::branch);
            names.setToolTipText("Xem và sửa từng tên trước khi ghi");
            names.addActionListener(Ui.safe(e -> does.nameMany(on)));
            names.setEnabled(known > 0);
            names.putClientProperty(NEVER, known == 0);
            column.section(SidePane.titled("Tên trên server", part(names, known == 0 ? "Extension chưa có API nào trong số này" : known < on.size() ? known + " dòng có nhánh trong extension" : "")), false);
            JComboBox<String> who = who(people);
            who.setSelectedItem("");
            BarButton set = new BarButton("Ghi người làm cho " + on.size() + " dòng...");
            set.addActionListener(Ui.safe(e -> does.owner(on, String.valueOf(who.getEditor().getItem()).trim())));
            JPanel p = SidePane.titled("Người làm", who);
            p.add(SidePane.row(set));
            column.section(p, false);
            for (BarButton b : new BarButton[] {names, set}) {
                b.putClientProperty(Reachable.NOT_LISTED, Boolean.TRUE);
                b.setEnabled(b.isEnabled() && !locked);
            }
            buttons = List.of(names, set);
        });
    }

    private static JPanel part(JComponent c, String more) {
        JPanel p = new SidePane.Stack();
        p.add(SidePane.row(c));
        if (!more.isEmpty()) {
            p.add(SidePane.text(more, t -> t.smallFont, t -> t.neutral));
        }
        return p;
    }

    // ------------------------------------------------------------------ one write
    void batch(WriteLog.Batch b, WriteLog log, boolean here) {
        int back = b.of().isEmpty() && here ? log.back(b).size() : 0;
        anew("b" + b.id() + b.lines().hashCode() + back + here, () -> {
            JPanel h = new SidePane.Stack();
            h.add(SidePane.text(b.what(), t -> t.boldFont, null));
            h.add(SidePane.text(join(themythofcrawl.project.ProjectStore.time(b.at()), b.by(), "round " + b.round()), t -> t.smallFont, t -> t.neutral));
            column.section(h, true);
            SidePane.Grid g = new SidePane.Grid();
            for (WriteLog.State s : WriteLog.State.values()) {
                if (b.count(s) > 0) {
                    g.line(s.label, b.count(s) + " dòng", ServerPage.tone(s));
                }
            }
            JPanel p = new SidePane.Stack();
            p.add(g);
            List<JButton> bs = new ArrayList<>();
            int rest = b.rest().size(), failed = b.failed().size();
            if (here && rest > 0) {
                bs.add(plain("Ghi tiếp " + rest + " dòng", () -> does.resume(b, false)));
            }
            if (here && failed > 0) {
                bs.add(plain("Thử lại " + failed + " dòng không được", () -> does.resume(b, true)));
            }
            if (back > 0) {
                bs.add(plain("Hoàn tác " + back + " dòng...", () -> does.undo(b)));
            }
            if (!bs.isEmpty()) {
                p.add(line(bs.toArray(new JButton[0])));
                bs.forEach(x -> x.setEnabled(!locked));
                buttons = List.copyOf(bs);
            }
            if (!here) {
                p.add(SidePane.text("Lần ghi này ở server khác. Chọn lại server đó mới ghi tiếp hay hoàn tác được.", t -> t.smallFont, t -> t.neutral));
            }
            column.section(p, false);
            JPanel l = new SidePane.Stack();
            for (WriteLog.Line x : b.lines().subList(0, Math.min(200, b.lines().size()))) {
                l.add(one(x));
            }
            if (b.lines().size() > 200) {
                l.add(SidePane.text("Còn " + (b.lines().size() - 200) + " dòng nữa", t -> t.smallFont, t -> t.neutral));
            }
            column.section(l, false);
        });
    }

    private static Component one(WriteLog.Line x) {
        JPanel p = new SidePane.Stack();
        p.add(SidePane.text(x.want().method() + " " + x.want().path(), t -> t.monoFont, null));
        x.want().to().forEach((k, v) -> p.add(SidePane.text(ServerEditor.FIELD_LABEL.get(k) + ": từ " + said(x.want().from().get(k)) + " thành " + said(x.now().getOrDefault(k, v).equals(v) || !x.state().there() ? v : x.now().get(k)),
                t -> t.baseFont, null)));
        Function<Theme, Theme.Token> tone = ServerPage.tone(x.state());
        p.add(SidePane.text(x.state().label + (x.who().isEmpty() || x.state() != WriteLog.State.CLASH ? "" : ", " + x.who()) + (x.why().isEmpty() ? "" : ": " + x.why()), t -> t.smallFont, tone));
        p.setBorder(BorderFactory.createEmptyBorder(0, 0, Theme.SPACE_2, 0));
        return p;
    }

    static String said(String v) {
        return Text.blank(v) ? "trống" : "\"" + v + "\"";
    }

    // ------------------------------------------------------------------ parts
    private static JPanel line(JButton... bs) {
        JPanel r = new JPanel(new WrapLayout(FlowLayout.LEFT, Theme.SPACE_2, Theme.SPACE_1));
        r.setOpaque(false);
        r.setBorder(BorderFactory.createEmptyBorder(0, -Theme.SPACE_2, 0, 0));
        for (JButton b : bs) {
            r.add(b);
        }
        return r;
    }

    private static BarButton plain(String text, Runnable run) {
        BarButton b = new BarButton(text);
        b.addActionListener(Ui.safe(e -> run.run()));
        b.putClientProperty(Reachable.NOT_LISTED, Boolean.TRUE);
        return b;
    }
}
