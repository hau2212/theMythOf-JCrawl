package themythofcrawl.ui;

import java.awt.BorderLayout;
import java.awt.Component;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.awt.event.ActionEvent;
import java.awt.event.FocusAdapter;
import java.awt.event.FocusEvent;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.function.Consumer;
import java.util.stream.Collectors;

import javax.swing.AbstractAction;
import javax.swing.BorderFactory;
import javax.swing.DefaultListModel;
import javax.swing.JButton;
import javax.swing.JComboBox;
import javax.swing.JComponent;
import javax.swing.JLabel;
import javax.swing.JList;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.JTextField;
import javax.swing.KeyStroke;
import javax.swing.ListSelectionModel;
import javax.swing.SwingUtilities;

import themythofcrawl.app.Engine;
import themythofcrawl.core.ConfigWords;
import themythofcrawl.core.Text;
import themythofcrawl.excel.PathMatch;
import themythofcrawl.excel.PathTry;
import themythofcrawl.excel.PlaceholderCatalog;
import themythofcrawl.excel.PlaceholderCatalog.MatchKind;
import themythofcrawl.excel.PlaceholderCatalog.PlaceholderDef;
import themythofcrawl.excel.TargetEntry;
import themythofcrawl.model.ApiGroup;
import themythofcrawl.ui.kit.BarButton;
import themythofcrawl.ui.kit.ModernToggleSwitch;
import themythofcrawl.ui.kit.Pill;
import themythofcrawl.ui.kit.ThemedCombo;
import themythofcrawl.ui.kit.ThemedList;
import themythofcrawl.ui.kit.WrappedText;
import themythofcrawl.ui.theme.Theme;

/**
 * V_16.21 "Cách ghép path": which parts of the paths in the list change from call to call ({id}, {session}...), and what may stand there. The path at
 * the top is tried on a real one and on every API that was captured. The changing parts are kept at once, the path of a row with its button. EDT.
 */
final class PathRuleForm {
    private static final int STEPS = 50, SHOWN = 10;

    private record Step(Runnable back, String at) {
    }

    /** As high whatever is picked: the window must not jump while one goes down the list. */
    final JPanel panel = new JPanel(new BorderLayout(0, Theme.SPACE_3)) {
        private static final long serialVersionUID = 1L;

        @Override
        public Dimension getPreferredSize() {
            return new Dimension(super.getPreferredSize().width, Theme.current().scaled(566));
        }
    };
    final JTextField path = new JTextField(), real = new JTextField(), regex = new JTextField(), about = new JTextField();
    final JPanel parts = Ui.flow(FlowLayout.LEFT);
    final Pill verdict = Pill.badge("Khớp", t -> t.success);
    final JLabel said = Ui.muted(" "), found = Ui.muted(" ");
    final ModernToggleSwitch longer = new ModernToggleSwitch(false, true), ids = new ModernToggleSwitch(true, true);
    final DefaultListModel<PlaceholderDef> model = new DefaultListModel<>();
    final ThemedList<PlaceholderDef> list = new ThemedList<>(model);
    final JComboBox<MatchKind> kind = new ThemedCombo<>(MatchKind.values());
    final BarButton insert = new BarButton("Chèn {...}").opens(() -> insertMenu().menu());
    final JButton sample = Ui.secondaryBtn("Tạo path thử", t -> Icons.edit(t.fg), this::sample);
    final JButton add = Ui.secondaryBtn("Thêm chỗ thay đổi...", t -> Icons.plus(t.fg), this::add);
    final JButton undo = Ui.secondaryBtn("Hoàn tác", t -> Icons.undo(t.fg), this::undo);
    /** Null = no row was picked: the path at the top is only tried. */
    final JButton save;
    private final JLabel name = Ui.bold(" "), used = Ui.muted(" ");
    private final WrappedText takes = WrappedText.muted("", 560);
    private final JComponent regexRow;
    private final MainPanel ui;
    private final Engine engine;
    private final Consumer<String> say;
    private final Runnable changed;
    private final Deque<Step> steps = new ArrayDeque<>();
    private Map<String, Integer> rows = new HashMap<>();
    private TargetEntry row;
    private boolean filling;
    /** The one the fields are about; the list may be on the next line already. */
    private String edited;
    private int turn;

    /** @param row whose path is changed, null = none */
    PathRuleForm(MainPanel ui, TargetEntry row, Consumer<String> say, Runnable changed) {
        this.ui = ui;
        this.engine = ui.engine;
        this.row = row;
        this.say = say;
        this.changed = changed;
        save = row == null ? null : Ui.solidPrimary("Lưu dòng " + row.line(), null, this::save);
        regexRow = field("Regex", Ui.high(regex));
        Theme t = Theme.current();
        for (JTextField f : List.of(path, real, regex)) {
            f.setFont(t.monoFont);
        }
        panel.setOpaque(false);
        panel.add(tryOut(), BorderLayout.NORTH);
        panel.add(catalog(), BorderLayout.CENTER);

        path.setText(row != null ? row.path() : engine.targets() == null ? "/api/orders/{id}"
                : engine.targets().entries().stream().map(TargetEntry::path).filter(PathMatch::hasPlaceholder).findFirst().orElse("/api/orders/{id}"));
        if (row != null) {
            WindowHabits.draft(path, draft(row));
        }
        sample();
        Ui.onType(path, () -> {
            parts();
            tried();
        });
        Ui.onType(real, this::tried);
        typed(regex, "Regex", this::regex);
        typed(about, "Dùng khi nào", this::explained);
        path.getAccessibleContext().setAccessibleName("Path trong file chuẩn");
        real.getAccessibleContext().setAccessibleName("Path thật để thử");
        kind.getAccessibleContext().setAccessibleName("Khớp với");
        kind.setRenderer(new javax.swing.DefaultListCellRenderer() {
            private static final long serialVersionUID = 1L;

            @Override
            public Component getListCellRendererComponent(JList<?> l, Object v, int i, boolean sel, boolean focus) {
                return super.getListCellRendererComponent(l, v instanceof MatchKind k ? k.label : v, i, sel, focus);
            }
        });
        kind.addActionListener(Ui.safe(e -> kind()));
        option(longer, "target_allow_prefix", on -> ui.update(c -> c.targetAllowPrefix = on));
        option(ids, "target_ids_as_params", on -> ui.update(c -> c.targetIdsAsParams = on));
        Ui.key(list, "DELETE", this::remove);
        Ui.key(list, "F2", kind::requestFocusInWindow);
        panel.getInputMap(JComponent.WHEN_ANCESTOR_OF_FOCUSED_COMPONENT).put(KeyStroke.getKeyStroke("ctrl Z"), "undo");
        panel.getActionMap().put("undo", new AbstractAction() {
            private static final long serialVersionUID = 1L;

            @Override
            public void actionPerformed(ActionEvent e) {
                Ui.runSafe(panel, PathRuleForm.this::undo);
            }
        });
        parts();
        String first = PathMatch.segments(path.getText()).stream().filter(PathMatch::hasPlaceholder).map(PlaceholderCatalog::sanitizeName).findFirst().orElse("id");
        fill(first);
    }

    private static String draft(TargetEntry r) {
        return "path-row:" + r.rowNo() + ":" + r.path();
    }

    // ------------------------------------------------------------------ how it is laid out
    private static JPanel stack() {
        return new SidePane.Stack(Theme.SPACE_2);
    }

    private static JComponent field(String words, JComponent c) {
        JPanel p = new JPanel(new BorderLayout(0, Theme.SPACE_1));
        p.setOpaque(false);
        p.add(Ui.bold(words), BorderLayout.NORTH);
        p.add(c, BorderLayout.CENTER);
        return p;
    }

    private static JComponent with(JComponent f, JComponent b) {
        JPanel p = new JPanel(new BorderLayout(Theme.SPACE_1, 0));
        p.setOpaque(false);
        p.add(Ui.high(f), BorderLayout.CENTER);
        p.add(b, BorderLayout.EAST);
        return p;
    }

    private JComponent tryOut() {
        insert.setToolTipText("Chèn một chỗ thay đổi vào chỗ con trỏ");
        sample.setToolTipText("Tự điền một path thật hợp với mẫu ở trên");
        parts.setOpaque(false);
        parts.setBorder(BorderFactory.createEmptyBorder(0, -4, 0, 0));
        JPanel p = stack();
        p.add(field(row == null ? "Path mẫu" : "Path của dòng " + row.line() + " trong file chuẩn", with(path, insert)));
        p.add(parts);
        p.add(field("Thử với một path thật", with(real, sample)));
        JPanel line = new JPanel(new BorderLayout(Theme.SPACE_2, 0));
        line.setOpaque(false);
        line.add(verdict, BorderLayout.WEST);
        line.add(said, BorderLayout.CENTER);
        p.add(line);
        p.add(found);
        said.setMinimumSize(new Dimension(60, 1));
        return p;
    }

    private JComponent catalog() {
        list.setSelectionMode(ListSelectionModel.SINGLE_SELECTION);
        list.getAccessibleContext().setAccessibleName("Các chỗ thay đổi");
        SideLine line = new SideLine().mono();
        list.setCellRenderer((l, d, i, on, focus) -> line.show(null, d.token(), rows.getOrDefault(d.name().toLowerCase(Locale.ROOT), 0), "dòng đang dùng", on, false,
                d.token() + ": " + d.kind().label));
        list.addListSelectionListener(e -> {
            if (!e.getValueIsAdjusting() && !filling && list.getSelectedValue() != null) {
                String to = list.getSelectedValue().name();
                int n = steps.size();
                finish();
                if (steps.size() > n) {
                    fill(to);
                } else {
                    shown();
                }
            }
        });
        JScrollPane s = new JScrollPane(list, JScrollPane.VERTICAL_SCROLLBAR_AS_NEEDED, JScrollPane.HORIZONTAL_SCROLLBAR_NEVER);
        s.setBorder(BorderFactory.createLineBorder(Theme.current().border));
        s.setPreferredSize(new Dimension(Theme.current().scaled(230), 10));
        name.setFont(Theme.current().monoBoldFont);
        JPanel head = Ui.flow(FlowLayout.LEFT, name, used);
        head.setOpaque(false);
        head.setBorder(BorderFactory.createEmptyBorder(0, -4, 0, 0));
        JPanel right = stack();
        right.add(head);
        right.add(field("Khớp với", Ui.high(kind)));
        right.add(regexRow);
        right.add(takes);
        right.add(field("Dùng khi nào", Ui.high(about)));
        JPanel up = new JPanel(new BorderLayout());
        up.setOpaque(false);
        up.add(right, BorderLayout.NORTH);
        JPanel both = new JPanel(new BorderLayout(Theme.SPACE_4, 0));
        both.setOpaque(false);
        both.add(s, BorderLayout.WEST);
        both.add(up, BorderLayout.CENTER);
        JPanel turns = Ui.flow(FlowLayout.LEFT, longer, Ui.muted(ConfigWords.name("target_allow_prefix")), ids, Ui.muted(ConfigWords.name("target_ids_as_params")));
        turns.setOpaque(false);
        turns.setBorder(BorderFactory.createEmptyBorder(0, -9, 0, 0));
        JPanel p = new JPanel(new BorderLayout(0, Theme.SPACE_2));
        p.setOpaque(false);
        p.add(Ui.bold("Các chỗ thay đổi, dùng chung cho cả file chuẩn"), BorderLayout.NORTH);
        p.add(both, BorderLayout.CENTER);
        p.add(turns, BorderLayout.SOUTH);
        return p;
    }

    private static void typed(JTextField f, String says, Runnable whole) {
        f.getAccessibleContext().setAccessibleName(says);
        f.addActionListener(Ui.safe(e -> whole.run()));
        f.addFocusListener(new FocusAdapter() {
            @Override
            public void focusLost(FocusEvent e) {
                Ui.runSafe(f, whole);
            }
        });
    }

    private void option(ModernToggleSwitch s, String key, Consumer<Boolean> put) {
        s.getAccessibleContext().setAccessibleName(ConfigWords.name(key));
        s.setToolTipText(ConfigWords.of(key).hint());
        s.onChange(on -> {
            if (!filling) {
                step(() -> put.accept(!on));
                put.accept(on);
                after(edited);
            }
        });
    }

    // ------------------------------------------------------------------ the path at the top
    /** One button for each part of the path. */
    private void parts() {
        parts.removeAll();
        List<String> l = PathMatch.segments(path.getText());
        for (int i = 0; i < l.size(); i++) {
            int no = i;
            String s = l.get(i);
            boolean changes = PathMatch.hasPlaceholder(s) || s.startsWith(":") && s.length() > 1;
            BarButton b = new BarButton(Text.cut(s, 40)).look(changes ? BarButton.Look.TINT : BarButton.Look.PLAIN, t -> changes ? t.dup : t.neutral);
            b.setToolTipText(changes ? "Phần thay đổi. Bấm để đổi tên hoặc ghi chữ cố định" : "Chữ cố định. Bấm để đổi thành phần thay đổi");
            b.opens(() -> partMenu(no, s).menu());
            parts.add(b);
        }
        if (l.isEmpty()) {
            parts.add(Ui.muted("Gõ path bắt đầu bằng dấu / để thấy từng đoạn"));
        }
        parts.revalidate();
        parts.repaint();
        if (save != null) {
            String s = path.getText().trim();
            save.setEnabled(!l.isEmpty() && !s.equals(row.path()));
            save.setToolTipText(l.isEmpty() ? "Path còn trống" : save.isEnabled() ? "Các API đã bắt được ghép lại theo path này" : "Path chưa đổi gì");
        }
    }

    ClusterMenu partMenu(int no, String is) {
        ClusterMenu m = ClusterMenu.popup();
        m.cluster(Theme.Cluster.REPLACE);
        choices(m, token -> part(no, token));
        m.cluster(Theme.Cluster.MINOR);
        m.item("Đặt tên khác...", Icons::plus, () -> {
            String n = named(ui.ask("Tên cho chỗ thay đổi này, ví dụ session, orderCode", ""));
            if (n != null) {
                part(no, "{" + n + "}");
            }
        });
        m.item("Ghi chữ cố định...", Icons::edit, () -> {
            String s = ui.ask("Chữ cố định của đoạn thứ " + (no + 1), PathMatch.hasPlaceholder(is) ? "" : is);
            if (!Text.blank(s)) {
                part(no, s.trim().replace("/", ""));
            }
        });
        return m;
    }

    ClusterMenu insertMenu() {
        ClusterMenu m = ClusterMenu.popup();
        m.cluster(Theme.Cluster.REPLACE);
        choices(m, token -> {
            path.replaceSelection(token);
            path.requestFocusInWindow();
        });
        return m;
    }

    /** Those the file uses most come first. */
    private void choices(ClusterMenu m, Consumer<String> then) {
        List<PlaceholderDef> l = new ArrayList<>(engine.placeholders().all());
        l.sort(java.util.Comparator.comparingInt(d -> -rows.getOrDefault(d.name().toLowerCase(Locale.ROOT), 0)));
        ClusterMenu in = m;
        for (int i = 0; i < l.size(); i++) {
            PlaceholderDef d = l.get(i);
            in = i == SHOWN && l.size() > SHOWN + 1 ? m.sub("Chỗ thay đổi khác", Icons::menu) : in;
            in.item(d.token(), Icons::codeBraces, d.kind().label, () -> then.accept(d.token()));
        }
    }

    void part(int no, String with) {
        path.setText(PathTry.replaced(path.getText(), no, with));
    }

    void sample() {
        String s = PathTry.sample(path.getText(), engine.placeholders());
        real.setText(s == null ? "" : s);
        if (s == null) {
            say.accept("Regex riêng nên không tự điền được, gõ một path thật vào ô để thử.");
            real.requestFocusInWindow();
        }
        tried();
    }

    private void tried() {
        String p = path.getText().trim(), r = real.getText().trim();
        boolean both = !PathMatch.segments(p).isEmpty() && !PathMatch.segments(r).isEmpty(), more = engine.config().targetAllowPrefix, num = engine.config().targetIdsAsParams;
        PathMatch.MatchVerification v = both ? PathMatch.verifyMatch(p, r, more, num, engine.placeholders()) : null;
        verdict.setVisible(both);
        if (v == null) {
            told(PathMatch.segments(p).isEmpty() ? "Cần có path mẫu thì mới thử được" : "Gõ một path thật để thử");
        } else if (v.matched()) {
            verdict.setText(v.exact() ? "Khớp" : "Khớp, dài hơn ở đầu");
            verdict.setToken(t -> v.exact() ? t.success : t.info);
            told(v.capturedValues().isEmpty() ? "Mẫu này không có chỗ thay đổi" : v.capturedValues().entrySet().stream().map(e -> e.getKey() + " là " + e.getValue()).collect(Collectors.joining(", ")));
        } else {
            verdict.setText("Không khớp");
            verdict.setToken(t -> t.danger);
            told(PathTry.why(p, r, more, num, engine.placeholders()));
        }
        among(p, more, num);
    }

    private void told(String s) {
        said.setText(s);
        said.setToolTipText(s);
    }

    /** Which of the captured APIs the path takes. A Regex of one's own may be slow: never on the EDT. */
    private void among(String p, boolean more, boolean num) {
        int mine = ++turn;
        if (PathMatch.segments(p).isEmpty()) {
            found.setText(" ");
            return;
        }
        List<ApiGroup> all = engine.groups();
        TargetEntry of = row;
        PlaceholderCatalog c = engine.placeholders();
        Thread t = new Thread(() -> {
            PathMatch.Template x = PathMatch.template(p, num, c);
            String host = PathMatch.hostAndQuery(p).host();
            Set<String> fit = new LinkedHashSet<>();
            int n = 0;
            for (ApiGroup g : all) {
                if (mine != turn) {
                    return;
                }
                String norm = PathMatch.normalize(g.path());
                if ((of == null || of.acceptsMethod(g.method())) && (host == null || host.equals(PathMatch.bareHost(g.host())))
                        && (x.is(norm) || more && x.prefixed().matcher(norm).matches())) {
                    n++;
                    if (fit.size() < 20) {
                        fit.add(g.method() + " " + Text.shortPath(g.path(), 90));
                    }
                }
            }
            String words = all.isEmpty() ? "Chưa bắt API nào để so." : n == 0 ? "Không có API nào trong " + HistoryPane.number(all.size()) + " API đã bắt khớp với path này."
                    : "Khớp " + HistoryPane.number(n) + " trong " + HistoryPane.number(all.size()) + " API đã bắt: " + String.join(", ", fit);
            SwingUtilities.invokeLater(() -> {
                if (mine == turn) {
                    found.setText(words);
                    found.setToolTipText(fit.isEmpty() ? null : String.join("\n", fit));
                }
            });
        }, "JCrawl-dialog-paths");
        t.setDaemon(true);
        t.start();
    }

    /** The row gets the path at the top. */
    void save() {
        String p = path.getText().trim(), was = row.path();
        int no = row.rowNo();
        if (!save.isEnabled() || !engine.updateTargetRowPath(no, p)) {
            return;
        }
        WindowHabits.saved(draft(row));
        step(() -> put(no, was));
        row = engine.targets().row(no);
        TargetEntry same = engine.targets().entries().stream().filter(e -> e.rowNo() != no && e.norm().equalsIgnoreCase(row.norm()) && e.methods().equals(row.methods())
                && java.util.Objects.equals(e.host(), row.host())).findFirst().orElse(null);
        after(edited);
        say.accept("Dòng " + row.line() + " đã đổi path" + (same == null ? "" : ", giờ trùng với dòng " + same.line()) + ". Bấm Hoàn tác để lấy lại.");
    }

    private void put(int no, String was) {
        if (engine.updateTargetRowPath(no, was)) {
            row = engine.targets().row(no);
            path.setText(was);
        }
    }

    // ------------------------------------------------------------------ the changing parts
    /** Everything as it is now, {@code at} picked. */
    void fill(String at) {
        Map<String, Integer> n = new HashMap<>();
        if (engine.targets() != null) {
            for (TargetEntry e : engine.targets().entries()) {
                Set<String> in = new LinkedHashSet<>();
                e.segments().stream().filter(s -> PathMatch.hasPlaceholder(s) || s.startsWith(":")).forEach(s -> in.addAll(PathTry.names(s)));
                in.forEach(x -> n.merge(x.toLowerCase(Locale.ROOT), 1, Integer::sum));
            }
        }
        rows = n;
        filling = true;
        try {
            model.clear();
            int to = 0;
            for (PlaceholderDef d : engine.placeholders().all()) {
                to = d.name().equalsIgnoreCase(at) ? model.size() : to;
                model.addElement(d);
            }
            list.setSelectedIndex(to);
            list.ensureIndexIsVisible(to);
        } finally {
            filling = false;
        }
        undo.setEnabled(!steps.isEmpty());
        shown();
        parts();
        tried();
    }

    private void shown() {
        PlaceholderDef d = list.getSelectedValue();
        if (d == null) {
            return;
        }
        filling = true;
        try {
            edited = d.name();
            int n = rows.getOrDefault(d.name().toLowerCase(Locale.ROOT), 0);
            name.setText(d.token());
            used.setText(engine.targets() == null ? "" : n == 0 ? "Chưa dòng nào trong file chuẩn dùng" : n + " dòng trong file chuẩn đang dùng");
            kind.setSelectedItem(d.kind());
            regexRow.setVisible(d.kind() == MatchKind.CUSTOM_REGEX);
            regex.setText(d.customRegex());
            about.setText(d.description());
            takes(d);
            longer.setOn(engine.config().targetAllowPrefix, false);
            ids.setOn(engine.config().targetIdsAsParams, false);
        } finally {
            filling = false;
        }
        panel.revalidate();
        panel.repaint();
    }

    private void takes(PlaceholderDef d) {
        List<String> yes = PathTry.EXAMPLES.stream().filter(d::fits).toList(), no = PathTry.EXAMPLES.stream().filter(v -> !d.fits(v)).toList();
        takes.setText(no.isEmpty() ? "Ví dụ khớp: " + words(yes) : yes.isEmpty() ? "Ví dụ không khớp: " + words(no) : "Ví dụ khớp: " + words(yes) + ". Không khớp: " + words(no));
        takes.setForeground(Theme.current().muted);
    }

    private static String words(List<String> l) {
        return l.stream().filter(v -> v.length() < 20).limit(4).collect(Collectors.joining(", "));
    }

    private PlaceholderDef edited() {
        return edited == null ? null : engine.placeholders().byName(edited);
    }

    private void step(Runnable back) {
        steps.push(new Step(back, edited == null ? "id" : edited));
        while (steps.size() > STEPS) {
            steps.removeLast();
        }
        say.accept("");
    }

    int steps() {
        return steps.size();
    }

    private void after(String at) {
        fill(at);
        changed.run();
    }

    void undo() {
        if (!steps.isEmpty()) {
            Step s = steps.pop();
            s.back.run();
            edited = null;                                   // what is typed was about what is gone
            after(s.at);
            say.accept("");
        }
    }

    private void set(List<PlaceholderDef> all) {
        engine.placeholders().set(all);
        engine.savePlaceholders();
    }

    private void put(PlaceholderDef d) {
        List<PlaceholderDef> was = engine.placeholders().all();
        String at = list.getSelectedValue() == null ? d.name() : list.getSelectedValue().name();
        step(() -> set(was));
        engine.placeholders().upsert(d.name(), d.kind(), d.customRegex(), d.description());
        engine.savePlaceholders();
        after(at);
    }

    private void kind() {
        PlaceholderDef d = edited();
        MatchKind k = (MatchKind) kind.getSelectedItem();
        if (d == null || filling || k == null || k == d.kind()) {
            return;
        }
        // one's own begins as what it was: at once a Regex that can be used
        String rx = k != MatchKind.CUSTOM_REGEX ? "" : Text.blank(d.customRegex()) ? d.kind().defaultRegex : d.customRegex();
        put(new PlaceholderDef(d.name(), k, rx, d.description(), d.builtIn()));
    }

    private void regex() {
        PlaceholderDef d = edited();
        String s = regex.getText().trim();
        if (d == null || filling || d.kind() != MatchKind.CUSTOM_REGEX || s.equals(d.customRegex())) {
            return;
        }
        String wrong = PathTry.wrong(s);
        if (wrong != null) {
            takes.setText("Regex này " + wrong + ". Cách khớp cũ vẫn giữ nguyên.");
            takes.setForeground(Theme.current().danger.text());
            return;
        }
        put(new PlaceholderDef(d.name(), d.kind(), s, d.description(), d.builtIn()));
    }

    private void explained() {
        PlaceholderDef d = edited();
        String s = about.getText().trim();
        if (d != null && !filling && !s.equals(d.description())) {
            put(new PlaceholderDef(d.name(), d.kind(), d.customRegex(), s, d.builtIn()));
        }
    }

    /** What was typed and not left yet. */
    boolean finish() {
        regex();
        explained();
        return true;
    }

    /** The name as it is kept; made when there is none. Null = nothing was given, or it cannot be a name. */
    private String named(String raw) {
        if (Text.blank(raw)) {
            return null;
        }
        String s = raw.trim(), n = PlaceholderCatalog.sanitizeName(s);
        if (n.isEmpty() || !n.equals(s.replaceAll("^[{\\[<:]+|[}\\]>]+$", ""))) {
            say.accept("Tên chỉ gồm chữ không dấu, chữ số, dấu _ và dấu -.");
            return null;
        }
        PlaceholderDef d = engine.placeholders().byName(n);
        if (d != null) {
            return d.name();
        }
        List<PlaceholderDef> was = engine.placeholders().all();
        step(() -> set(was));
        engine.placeholders().upsert(n, MatchKind.ANY_SEGMENT, "", "");
        engine.savePlaceholders();
        after(n);
        return n;
    }

    void add() {
        finish();
        add(ui.ask("Tên chỗ thay đổi, ví dụ session, orderCode", ""));
    }

    void add(String raw) {
        int n = steps.size();
        String s = named(raw);
        if (s != null) {
            if (steps.size() == n) {
                fill(s);
                say.accept("{" + s + "} đã có sẵn.");
            }
            kind.requestFocusInWindow();
        }
    }

    void remove() {
        PlaceholderDef d = list.getSelectedValue();
        if (d == null) {
            return;
        }
        if (d.builtIn()) {
            say.accept("Không xóa được " + d.token() + ", đây là tên có sẵn. Đổi cách khớp thì được.");
            return;
        }
        edited = null;                                       // what is typed goes with it
        int i = list.getSelectedIndex(), n = rows.getOrDefault(d.name().toLowerCase(Locale.ROOT), 0);
        String next = model.get(i + 1 < model.size() ? i + 1 : i - 1).name();
        List<PlaceholderDef> was = engine.placeholders().all();
        steps.push(new Step(() -> set(was), d.name()));
        engine.placeholders().remove(d.name());
        engine.savePlaceholders();
        after(next);
        say.accept("Đã xóa " + d.token() + (n == 0 ? "" : ", " + n + " dòng đang dùng giờ khớp với giá trị nào cũng được") + ". Bấm Hoàn tác để lấy lại.");
    }

    /** The built in ones as they were at first; those somebody made stay. */
    void asAtFirst() {
        List<PlaceholderDef> was = engine.placeholders().all(), now = new ArrayList<>(new PlaceholderCatalog().all());
        was.stream().filter(d -> !d.builtIn()).forEach(now::add);
        if (now.equals(was)) {
            say.accept("Các chỗ thay đổi có sẵn vẫn như ban đầu, không đổi gì.");
            return;
        }
        step(() -> set(was));
        String at = edited;
        edited = null;
        set(now);
        after(at);
        say.accept("Các chỗ thay đổi có sẵn đã về ban đầu. Bấm Hoàn tác để lấy lại.");
    }

    ClusterMenu menu() {
        ClusterMenu m = ClusterMenu.popup();
        PlaceholderDef d = list.getSelectedValue();
        boolean own = d != null && !d.builtIn();
        m.cluster(Theme.Cluster.MINOR);
        m.item("Đưa chỗ thay đổi có sẵn về ban đầu", Icons::undo, this::asAtFirst);
        m.cluster(Theme.Cluster.DANGER);
        m.item(own ? "Xóa " + d.token() : "Xóa", Icons::trash, own ? "Delete" : "tên có sẵn không xóa được", own, this::remove);
        return m;
    }

    // ------------------------------------------------------------------ the dialog
    /** @param row whose path is changed, null = only the changing parts */
    static PathRuleForm open(MainPanel ui, TargetEntry row, Runnable changed) {
        DialogFrame d = new DialogFrame(ui, "Cách ghép path", row == null ? "Chỗ nào trong path thay đổi theo từng lần gọi, và chỗ đó nhận giá trị nào."
                : "Dòng " + row.line() + " của file chuẩn, " + row.methodLabel() + ". Bấm một đoạn để đổi thành chỗ thay đổi.", 940);
        PathRuleForm f = new PathRuleForm(ui, row, s -> d.say(s, null), changed);
        d.fill(f.panel, Theme.SPACE_2);
        JButton act = Ui.secondaryBtn("Thao tác", t -> Icons.menu(t.fg, 14));
        act.addActionListener(Ui.safe(e -> f.menu().below(act)));
        d.left(f.add, act, f.undo);
        if (f.save == null) {
            d.right(d.closeButton("Đóng"));
        } else {
            d.right(d.closeButton("Đóng"), f.save);
        }
        d.begin(row == null ? f.list : f.path);
        d.beforeClose(f::finish);
        d.show();
        return f;
    }
}
