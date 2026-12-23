package themythofcrawl.ui;

import java.awt.BorderLayout;
import java.awt.Component;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.awt.Graphics;
import java.awt.GridLayout;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.function.Function;

import javax.swing.BorderFactory;
import javax.swing.ButtonGroup;
import javax.swing.Icon;
import javax.swing.JButton;
import javax.swing.JCheckBox;
import javax.swing.JComboBox;
import javax.swing.JComponent;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JRadioButton;
import javax.swing.JTable;
import javax.swing.JTextField;
import javax.swing.ListSelectionModel;
import javax.swing.SwingConstants;
import javax.swing.SwingUtilities;
import javax.swing.SwingWorker;
import javax.swing.Timer;
import javax.swing.event.DocumentEvent;
import javax.swing.event.DocumentListener;
import javax.swing.table.AbstractTableModel;
import javax.swing.table.TableCellRenderer;

import themythofcrawl.app.Marking;
import themythofcrawl.app.Marking.Where;
import themythofcrawl.app.SameApi;
import themythofcrawl.core.ApiIndex;
import themythofcrawl.core.ApiMatch;
import themythofcrawl.core.MarkDraft;
import themythofcrawl.core.MarkDraft.Choice;
import themythofcrawl.core.MarkDraft.Effect;
import themythofcrawl.core.MarkDraft.Look;
import themythofcrawl.core.MarkDraft.Part;
import themythofcrawl.core.MarkDraft.Row;
import themythofcrawl.model.ApiGroup;
import themythofcrawl.ui.kit.ThemedTable;
import themythofcrawl.ui.kit.ThemedTree;
import themythofcrawl.ui.kit.WrappedText;
import themythofcrawl.ui.theme.Theme;

/**
 * V_16.14 "Đánh dấu phần thay đổi trong đường dẫn": the user highlights what changes (a session, a name, a code), sees which paths
 * become one API and why, and saves. Everything is worked out in the background; nothing is saved that was not shown.
 */
final class MarkDialog {
    private static final String TITLE = "Đánh dấu phần thay đổi trong đường dẫn";

    private final MainPanel ui;
    private final Marking marking;
    private final DialogFrame f;
    final MarkField field = new MarkField();
    private final JPanel names = new JPanel(new WrapLayout(FlowLayout.LEFT, Theme.SPACE_2, Theme.SPACE_1));
    private final MarkField.Line template = new MarkField.Line();
    final Rows same = new Rows();
    final Rows apart = new Rows();
    private final JLabel sameCount = Ui.muted("");
    private final JLabel apartCount = Ui.muted("");
    final Note note = new Note();
    private final JRadioButton asking = new JRadioButton("Tự gộp khi có bằng chứng, chưa chắc thì hỏi", true);
    final JRadioButton always = new JRadioButton("Luôn gộp");
    final JComboBox<String> scope = new JComboBox<>();
    private final WrappedText hint = WrappedText.body("", 600);
    final JButton save;
    private final JButton refuse;
    private final JButton later;

    private Where where;
    private MarkDraft draft;
    private final Map<String, Boolean> ticks = new HashMap<>();
    private Set<List<String>> chosen = Set.of();
    /** Calls that were not captured. */
    private List<ApiMatch.Call> also = List.of();
    private Look shown;
    private Choice shownFor;
    private boolean working;
    private boolean again;
    private boolean filling;
    private final Timer soon;

    /** The question that is shown, null = the dialog was opened on a path. */
    private ApiMatch.Ask ask;
    private final Set<String> skipped = new HashSet<>();

    private MarkDialog(MainPanel ui, String title) {
        this.ui = ui;
        this.marking = ui.marking;
        f = new DialogFrame(ui, title, "", 1160);
        f.add(hint, Theme.SPACE_2);
        f.add(field, Theme.SPACE_2);
        names.setOpaque(false);
        f.add(names, Theme.SPACE_1);
        JPanel tpl = new JPanel(new BorderLayout(Theme.SPACE_2, 0));
        tpl.setOpaque(false);
        tpl.add(Ui.muted("Mẫu"), BorderLayout.WEST);
        tpl.add(template, BorderLayout.CENTER);
        f.add(tpl);
        JPanel two = new JPanel(new GridLayout(1, 2, Theme.SPACE_3, 0));
        two.setOpaque(false);
        two.add(side("Là cùng một API", sameCount, same));
        two.add(side("Để riêng, đứng cùng chỗ", apartCount, apart));
        f.add(two);
        f.add(note);
        ButtonGroup g = new ButtonGroup();
        g.add(asking);
        g.add(always);
        asking.setToolTipText("Số, mã cùng dạng, giá trị đã thấy trong dữ liệu trả về thì tự vào mẫu. Chữ thường chưa thấy ở đâu thì có dòng riêng và JCrawl hỏi bạn");
        always.setToolTipText("Mọi giá trị mới đều vào mẫu, chỉ giá trị trả về khác hẳn mới để riêng. Dùng khi bạn chắc chỗ này luôn là mã hoặc session");
        scope.setToolTipText("Mẫu dùng cho site nào");
        scope.getAccessibleContext().setAccessibleName("Mẫu dùng cho site nào");
        JPanel last = new JPanel(new BorderLayout());
        last.setOpaque(false);
        last.add(Ui.flow(FlowLayout.LEFT, Ui.bold("Gặp giá trị mới"), asking, always), BorderLayout.CENTER);
        last.add(scope, BorderLayout.EAST);
        f.add(last, Theme.SPACE_2);
        f.add(Ui.muted("Tách lại được bất cứ lúc nào ở \"Các mẫu đã đánh dấu\". Không mất lượt gọi nào, không gửi gì tới site."), 0);
        asking.addActionListener(Ui.safe(e -> refresh()));
        always.addActionListener(Ui.safe(e -> refresh()));
        scope.addActionListener(Ui.safe(e -> {
            if (!filling) {
                refresh();
            }
        }));
        save = Ui.solidPrimary("Gộp thành 1 API", t -> Icons.check(t.accent.onSolid()), this::save);
        refuse = Ui.secondaryBtn("Để riêng tất cả", null, this::refuse);
        refuse.setToolTipText("Đây không phải phần thay đổi: mỗi đường dẫn có dòng riêng, không hỏi lại chỗ này");
        later = Ui.secondaryBtn("Để sau", null, this::next);
        JButton list = Ui.secondaryBtn("Các mẫu đã đánh dấu", null, () -> MarkDialogs.list(ui));
        refuse.setVisible(false);
        later.setVisible(false);
        f.left(list);
        f.right(f.closeButton("Hủy"), later, refuse, save);
        save.setEnabled(false);
        soon = new Timer(220, e -> refresh());
        soon.setRepeats(false);
        same.ticked = apart.ticked = this::tick;
    }

    // ------------------------------------------------------------------ opening
    /** For one path, or for several APIs of which the user says that they are one: the pieces that differ are highlighted already. */
    static MarkDialog open(MainPanel ui, List<ApiGroup> gs) {
        ApiGroup g = gs.get(0);
        MarkDialog d = open(ui, Where.of(g));
        if (d != null && gs.size() > 1) {
            List<String> home = ApiMatch.segments(g.path());
            Set<List<String>> paths = new HashSet<>();
            for (ApiGroup o : gs) {
                List<String> s = ApiMatch.segments(o.path());
                if (s.size() == home.size()) {
                    paths.add(s);
                }
            }
            d.chosen = paths;
        }
        return d;
    }

    /** Only paths with the same number of pieces can be the same API. */
    static boolean sameLength(String a, String b) {
        return ApiMatch.segments(a).size() == ApiMatch.segments(b).size();
    }

    /** For an API and calls of Burp's history the user says are the same API: what differs is highlighted, they are ticked. */
    static MarkDialog open(MainPanel ui, ApiGroup g, List<ApiMatch.Call> calls) {
        MarkDialog d = open(ui, Where.of(g));
        if (d != null) {
            d.also = calls;
            int n = ApiMatch.segments(g.path()).size();
            d.chosen = new HashSet<>(calls.stream().map(c -> ApiMatch.segments(c.path())).filter(p -> p.size() == n).toList());
        }
        return d;
    }

    static MarkDialog open(MainPanel ui, Where w) {
        if (ui.engine.sameApi().old()) {
            MarkDialogs.upgrade(ui, () -> open(ui, w));
            return null;
        }
        MarkDialog d = new MarkDialog(ui, TITLE);
        d.f.show();
        d.load(w, null, Set.of());
        return d;
    }

    /** The open questions, one after the other. */
    static void questions(MainPanel ui) {
        if (ui.engine.sameApi().old()) {
            MarkDialogs.upgrade(ui, () -> questions(ui));
            return;
        }
        MarkDialog d = new MarkDialog(ui, "Phần này có phải là phần thay đổi không?");
        d.refuse.setVisible(true);
        d.later.setVisible(true);
        d.f.show();
        d.nextQuestion();
    }

    private void load(Where w, ApiMatch.Ask q, Set<Integer> places) {
        where = w;
        ask = q;
        ticks.clear();
        shown = null;
        save.setEnabled(false);
        note.set("Đang đọc các đường dẫn đứng cùng chỗ...", t -> t.info, null);
        ui.background("mark-read", () -> marking.draft(w, also), d -> {
            if (!f.dialog.isDisplayable() || where != w) {
                return;
            }
            draft = d;
            filling = true;
            scope.removeAllItems();
            scope.addItem("Chỉ " + d.host().substring(d.host().indexOf("://") + 3));
            scope.addItem("Mọi host của workspace");
            scope.setSelectedIndex(d.everyHost() ? 1 : 0);
            always.setSelected(d.everything());
            asking.setSelected(!d.everything());
            filling = false;
            field.set(d.pieces(), d.marked(), d.auto(), i -> d.name(field.marks(), i), this::highlighted);
            Set<Integer> first = new TreeSet<>(places);
            for (List<String> p : chosen) {
                for (int i = 0; i < p.size(); i++) {
                    if (!p.get(i).equals(d.pieces().get(i))) {
                        first.add(i);
                    }
                }
            }
            first.removeAll(field.marks().keySet());
            hint.setText(q == null ? "Bôi đen phần thay đổi (session, tên, mã, danh mục), hoặc bấm vào một đoạn để chọn cả đoạn. Bấm lại để bỏ."
                    : "JCrawl thấy chỗ tô tím có thể là phần thay đổi, không chắc nên hỏi: " + String.join(", ", q.why().subList(0, Math.min(2, q.why().size()))) + ".");
            first.forEach(field::click);
            if (first.isEmpty()) {
                highlighted();
            }
            f.fit();
        });
    }

    // ------------------------------------------------------------------ what the user does
    private void highlighted() {
        ticks.clear();
        Map<Integer, Part> m = field.marks();
        for (List<String> p : chosen) {                       // picked in the table: ticked, whatever JCrawl thinks
            ticks.put(String.join("\n", m.keySet().stream().map(p::get).toList()), true);
        }
        names.removeAll();
        names.add(Ui.muted(m.isEmpty() ? "Tên biến: chưa chọn phần nào" : "Tên biến"));
        m.forEach((i, p) -> names.add(new Name(i, p)));
        names.revalidate();
        names.repaint();
        refresh();
    }

    private void tick(Row r, boolean on) {
        if (r.follows()) {
            Ui.hint(save, "Từng phần của đường dẫn này đều đã tích ở dòng khác. Muốn để riêng thì bỏ tích các dòng đó.");
            return;
        }
        ticks.put(r.key(), on);
        refresh();
    }

    private Choice choice() {
        return new Choice(field.marks(), field.off(), Map.copyOf(ticks), scope.getSelectedIndex() == 1, always.isSelected(), false);
    }

    /** Works out what the user would get, off the EDT; one at a time, the last wish wins. */
    void refresh() {
        soon.stop();
        if (draft == null) {
            return;
        }
        if (working) {
            again = true;
            return;
        }
        working = true;
        again = false;
        save.setEnabled(false);
        Choice c = choice();
        MarkDraft d = draft;
        new SwingWorker<Effect, Look>() {
            @Override
            protected Effect doInBackground() {
                Look l = d.look(c);
                publish(l);
                return again || c.marks().isEmpty() && c.off().isEmpty() ? null : marking.effect(l);
            }

            @Override
            protected void process(List<Look> l) {
                if (d == draft) {
                    show(l.get(l.size() - 1));
                }
            }

            @Override
            protected void done() {
                working = false;
                Effect e;
                try {
                    e = get();
                } catch (Exception x) {
                    f.wrong("Không tính được: " + DialogFrame.message(x));
                    ui.engine.log("Đánh dấu phần thay đổi: " + x, null);
                    return;
                }
                if (again || d != draft) {
                    refresh();
                    return;
                }
                shownFor = c;
                result(c, e);
            }
        }.execute();
    }

    private void show(Look l) {
        shown = l;
        template.template(l.template());
        same.set(l.rows().stream().filter(Row::proposed).toList(), draft.pieces());
        apart.set(l.rows().stream().filter(r -> !r.proposed()).toList(), draft.pieces());
        long in = same.rows.stream().filter(r -> r.ticked() || r.follows()).count(), out = apart.rows.stream().filter(r -> r.ticked() || r.follows()).count();
        sameCount.setText(same.rows.isEmpty() ? "" : (in < same.rows.size() ? in + "/" : "") + same.rows.size() + " đường dẫn");
        apartCount.setText(apart.rows.isEmpty() ? "" : apart.rows.size() + " đường dẫn" + (out > 0 ? ", đã tích " + out : ""));
    }

    private void result(Choice c, Effect e) {
        if (e == null) {
            boolean auto = !draft.auto().isEmpty();
            note.set(auto ? "JCrawl đã tự nhận phần có khung nét đứt. Bấm vào đó để xem các giá trị, hoặc bôi thêm phần khác."
                    : "Chưa chọn phần nào.", t -> t.info, null);
            save.setText("Gộp thành 1 API");
            return;
        }
        long risky = shown.rows().stream().filter(r -> r.ticked() && r.risky()).count();
        long left = shown.rows().stream().filter(r -> !r.ticked() && !r.follows()).count();
        StringBuilder s = new StringBuilder();
        if (e.before() > 0) {
            s.append(e.before()).append(" dòng thành ").append(e.after()).append(" API, áp dụng cho mọi method. ");
        }
        if (e.split() > 0) {
            s.append(e.split()).append(" dòng tách ra, mỗi đường dẫn để riêng có dòng của nó. ");
        }
        if (s.isEmpty()) {
            s.append(e.renamed() > 0 ? "Số dòng giữ nguyên, " + e.renamed() + " dòng đổi tên theo mẫu. " : "Danh sách API giữ nguyên. ");
            if (!c.marks().isEmpty()) {
                s.append("Mẫu dùng cho các đường dẫn gặp sau này. ");
            }
        }
        if (left > 0 && e.before() > 0) {
            s.append(left).append(" đường dẫn cùng chỗ vẫn có dòng riêng.");
        }
        long own = shown.rows().stream().filter(r -> r.ticked() && !r.proposed() && !r.risky()).count();
        if (own > 0) {
            s.append(s.charAt(s.length() - 1) == ' ' ? "" : " ").append(own).append(" đường dẫn do bạn tích, JCrawl chưa thấy bằng chứng.");
        }
        if (risky > 0) {
            note.set("Bạn đang gộp " + risky + " đường dẫn mà JCrawl thấy là chức năng khác. Gộp nhầm thì API đó sẽ không còn dòng riêng. " + s.toString().trim(),
                    t -> t.warning, t -> Icons.warn(t.warning.text()));
        } else {
            note.set(s.toString().trim(), t -> e.before() > 0 ? t.success : t.info, e.before() > 0 ? t -> Icons.check(t.success.text()) : null);
        }
        save.setText(e.before() > 0 ? "Gộp thành " + e.after() + " API" : e.split() > 0 ? "Tách thành dòng riêng" : "Lưu mẫu");
        save.setEnabled(true);
    }

    // ------------------------------------------------------------------ saving
    private void save() {
        if (shown == null || shownFor == null || working) {
            return;
        }
        Map<String, Boolean> all = new HashMap<>();
        shown.rows().forEach(r -> all.put(r.key(), r.ticked()));
        Choice c = new Choice(shownFor.marks(), shownFor.off(), all, shownFor.everyHost(), shownFor.all(), true);
        String what = shown.template();
        f.work("Đang gộp...", () -> marking.save(where, c, also), e -> {
            MarkDialogs.said(ui, (e.folded() > 0 ? "Đã gộp " + e.folded() + " dòng vào " : "Đã lưu mẫu ") + what, e);
            next();
        });
    }

    private void refuse() {
        ApiMatch.Ask q = ask;
        if (q != null) {
            f.work("Đang lưu...", () -> marking.refuse(q), e -> {
                MarkDialogs.said(ui, "Để riêng các giá trị ở " + (q.prefix().isEmpty() ? "/" : q.prefix()), e);
                next();
            });
        }
    }

    private void next() {
        if (ask == null) {
            f.close();
            return;
        }
        skipped.add(place(ask));
        nextQuestion();
    }

    private static String place(ApiMatch.Ask q) {
        return q.host() + " " + q.prefix() + " " + q.pieces() + q.values();
    }

    private void nextQuestion() {
        record Next(ApiMatch.Ask ask, ApiIndex.Question at, int left) {
        }
        ui.background("mark-ask", () -> {
            List<ApiMatch.Ask> open = marking.asks().stream().filter(q -> !skipped.contains(place(q))).toList();
            for (ApiMatch.Ask q : open) {
                ApiIndex.Question o = marking.open(q);
                if (o != null) {
                    return new Next(q, o, open.size());
                }
            }
            return new Next(null, null, 0);
        }, n -> {
            if (!f.dialog.isDisplayable()) {
                return;
            }
            if (n.ask() == null) {
                f.close();
                ui.flash(skipped.isEmpty() ? "Không có câu hỏi nào" : "Hết câu hỏi. Câu để sau vẫn nằm ở dòng nhắc trên bảng");
                return;
            }
            f.dialog.setTitle("Phần này có phải là phần thay đổi không? Còn " + n.left() + " câu");
            load(new Where(n.at().host(), n.at().path()), n.ask(), n.at().places());
        });
    }

    // ------------------------------------------------------------------ parts
    private JPanel side(String title, JLabel count, Rows rows) {
        JPanel p = new JPanel(new BorderLayout(0, Theme.SPACE_1));
        p.setOpaque(false);
        JPanel head = new JPanel(new BorderLayout());
        head.setOpaque(false);
        head.add(Ui.flow(FlowLayout.LEFT, Ui.bold(title), count), BorderLayout.CENTER);
        JPanel both = new JPanel(new FlowLayout(FlowLayout.RIGHT, Theme.SPACE_1, 0));
        both.setOpaque(false);
        both.add(Ui.compact(Ui.button("Tích hết", () -> all(rows, true))));
        both.add(Ui.compact(Ui.button("Bỏ hết", () -> all(rows, false))));
        head.add(both, BorderLayout.EAST);
        p.add(head, BorderLayout.NORTH);
        javax.swing.JScrollPane sp = MainPanel.scroll(rows.table);
        sp.setPreferredSize(new Dimension(200, Theme.current().scaled(Theme.ROW_TABLE) * 8 + 4));
        p.add(sp, BorderLayout.CENTER);
        return p;
    }

    private void all(Rows rows, boolean on) {
        rows.rows.stream().filter(Row::choice).forEach(r -> ticks.put(r.key(), on));
        refresh();
    }

    /** "kx72ab > [session] x". */
    private final class Name extends JPanel {
        private static final long serialVersionUID = 1L;

        Name(int i, Part p) {
            super(new FlowLayout(FlowLayout.LEFT, Theme.SPACE_1, 2));
            Theme t = Theme.current();
            setBackground(t.dup.fill());
            setBorder(BorderFactory.createLineBorder(t.dup.border()));
            String v = draft.pieces().get(i);
            String in = v.substring(p.before().length(), v.length() - p.after().length());
            JLabel l = new JLabel(in.length() > 26 ? in.substring(0, 24) + "..." : in);
            l.setFont(t.monoFont);
            l.setToolTipText(in);
            l.setIcon(null);
            add(l);
            add(new JLabel(Icons.themed(x -> Icons.chevronRight(x.dup.text()))));
            JTextField name = new JTextField(p.name(), 10);
            name.setFont(t.monoFont);
            name.getAccessibleContext().setAccessibleName("Tên biến của " + in);
            name.getDocument().addDocumentListener(new DocumentListener() {
                private void now() {
                    field.rename(i, MarkDraft.cleanName(name.getText()));
                    save.setEnabled(false);
                    soon.restart();
                }

                @Override
                public void insertUpdate(DocumentEvent e) {
                    now();
                }

                @Override
                public void removeUpdate(DocumentEvent e) {
                    now();
                }

                @Override
                public void changedUpdate(DocumentEvent e) {
                    now();
                }
            });
            add(name);
            JButton x = new JButton(Icons.themed(k -> Icons.error(k.dup.text(), 12)));
            x.setMargin(new java.awt.Insets(0, 2, 0, 2));
            x.setToolTipText("Bỏ phần này");
            x.getAccessibleContext().setAccessibleName("Bỏ phần " + in);
            x.addActionListener(Ui.safe(e -> field.click(i)));
            add(x);
        }
    }

    /** What saving does, in one sentence. */
    static final class Note extends JPanel {
        private static final long serialVersionUID = 1L;
        private final WrappedText text = WrappedText.body("", 700);
        private final JLabel icon = new JLabel();
        private transient Function<Theme, Theme.Token> token = t -> t.info;

        Note() {
            super(new BorderLayout(Theme.SPACE_2, 0));
            setOpaque(false);
            setBorder(BorderFactory.createEmptyBorder(Theme.SPACE_2, Theme.SPACE_3 + 4, Theme.SPACE_2, Theme.SPACE_3));
            icon.setVerticalAlignment(SwingConstants.TOP);
            add(icon, BorderLayout.WEST);
            add(text, BorderLayout.CENTER);
        }

        void set(String s, Function<Theme, Theme.Token> token, Function<Theme, Icon> icon) {
            this.token = token;
            text.setText(s);
            this.icon.setIcon(icon == null ? null : Icons.themed(icon));
            revalidate();
            repaint();
        }

        String text() {
            return text.getText();
        }

        @Override
        protected void paintComponent(Graphics g) {
            Theme.Token t = token.apply(Theme.current());
            g.setColor(t.fill());
            g.fillRect(0, 0, getWidth(), getHeight());
            g.setColor(t.solidFill());
            g.fillRect(0, 0, 4, getHeight());
        }
    }

    /** One of the two lists: tick, path, reason. */
    static final class Rows {
        interface Ticked {
            void tick(Row r, boolean on);
        }

        List<Row> rows = List.of();
        Ticked ticked = (r, on) -> { };
        final ThemedTable table;
        private final Model model = new Model();

        Rows() {
            table = new ThemedTable(model);
            Ui.style(table);
            table.setTableHeader(null);
            table.setSelectionMode(ListSelectionModel.SINGLE_SELECTION);
            table.setAutoResizeMode(JTable.AUTO_RESIZE_LAST_COLUMN);
            AuditRenderer.installHover(table);
            Theme t = Theme.current();
            table.getColumnModel().getColumn(0).setMinWidth(t.scaled(30));
            table.getColumnModel().getColumn(0).setMaxWidth(t.scaled(30));
            table.getColumnModel().getColumn(1).setPreferredWidth(t.scaled(330));
            table.getColumnModel().getColumn(2).setPreferredWidth(t.scaled(200));
            table.getColumnModel().getColumn(0).setCellRenderer(new Tick());
            table.getColumnModel().getColumn(1).setCellRenderer(new PathCell());
            table.getColumnModel().getColumn(2).setCellRenderer(new AuditRenderer(null, null, null, null).tooltip(r -> r < rows.size() ? rows.get(r).why() : null));
            table.addMouseListener(new MouseAdapter() {
                @Override
                public void mousePressed(MouseEvent e) {
                    int r = table.rowAtPoint(e.getPoint());
                    if (r >= 0 && SwingUtilities.isLeftMouseButton(e) && table.columnAtPoint(e.getPoint()) == 0) {
                        turn(r);
                    }
                }
            });
            Ui.onDoubleClick(table, () -> turn(table.getSelectedRow()));
            Ui.key(table, "SPACE", () -> turn(table.getSelectedRow()));
        }

        void turn(int r) {
            if (r >= 0 && r < rows.size() && rows.get(r).choice()) {
                ticked.tick(rows.get(r), !rows.get(r).ticked());
            }
        }

        void set(List<Row> now, List<String> home) {
            int sel = table.getSelectedRow();
            boolean samePlace = now.stream().map(Row::key).toList().equals(rows.stream().map(Row::key).toList());
            rows = now;
            if (samePlace && !now.isEmpty()) {
                model.fireTableRowsUpdated(0, now.size() - 1);
            } else {
                model.fireTableDataChanged();
            }
            if (samePlace && sel >= 0) {
                table.setRowSelectionInterval(sel, sel);
            }
        }

        private final class Model extends AbstractTableModel {
            private static final long serialVersionUID = 1L;

            @Override
            public int getRowCount() {
                return rows.size();
            }

            @Override
            public int getColumnCount() {
                return 3;
            }

            @Override
            public Object getValueAt(int r, int c) {
                Row x = rows.get(r);
                return c == 0 ? x.ticked() || x.follows() : c == 1 ? x.path() : x.why();
            }
        }

        private final class Tick extends JCheckBox implements TableCellRenderer, ThemedTree.ExtensionRenderer {
            private static final long serialVersionUID = 1L;
            private final JLabel none = new JLabel();

            Tick() {
                setHorizontalAlignment(SwingConstants.CENTER);
                setOpaque(true);
                none.setOpaque(true);
            }

            @Override
            public Component getTableCellRendererComponent(JTable t, Object v, boolean sel, boolean focused, int r, int c) {
                Row x = rows.get(r);
                JComponent out = x.choice() || x.ticked() ? this : none;
                setSelected(Boolean.TRUE.equals(v));
                setEnabled(x.choice() && !x.follows());
                MarkDialog.paint(out, t, sel, r);
                return out;
            }
        }

        private final class PathCell implements TableCellRenderer, ThemedTree.ExtensionRenderer {
            private final MarkField.Line line = new MarkField.Line();

            @Override
            public Component getTableCellRendererComponent(JTable t, Object v, boolean sel, boolean focused, int r, int c) {
                Row x = rows.get(r);
                line.show(x.pieces(), x.marked()).selected(sel).setToolTipText(x.path());
                line.setOpaque(true);
                MarkDialog.paint(line, t, sel, r);
                return line;
            }
        }
    }

    static void paint(JComponent c, JTable t, boolean sel, int r) {
        Theme th = Theme.of(t.getBackground(), t.getForeground());
        c.setBackground(sel ? th.selectionBg : AuditRenderer.isHovered(t, r) ? th.hover : th.zebra[r & 1]);
    }

    // ------------------------------------------------------------------ for tests
    DialogFrame frame() {
        return f;
    }

    Look look() {
        return shown;
    }

    boolean ready() {
        return !working && !soon.isRunning() && shownFor != null;
    }

    Map<Integer, String> variables() {
        Map<Integer, String> m = new TreeMap<>();
        field.marks().forEach((i, p) -> m.put(i, p.name()));
        return m;
    }

    static List<Component> parts(java.awt.Container in) {
        List<Component> l = new ArrayList<>();
        for (Component c : in.getComponents()) {
            l.add(c);
            if (c instanceof java.awt.Container k) {
                l.addAll(parts(k));
            }
        }
        return l;
    }
}
