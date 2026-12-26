package themythofcrawl.ui;

import java.awt.BorderLayout;
import java.awt.CardLayout;
import java.awt.Dimension;
import java.awt.GridBagLayout;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.EnumMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;

import javax.swing.BorderFactory;
import javax.swing.JButton;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.Timer;

import themythofcrawl.app.Engine;
import themythofcrawl.app.GateRules;
import themythofcrawl.core.Text;
import themythofcrawl.model.ActionPolicy.ProxyEffect;
import themythofcrawl.ui.GroupTable.Column;
import themythofcrawl.ui.GroupTable.Line;
import themythofcrawl.ui.kit.BarButton;
import themythofcrawl.ui.kit.EmptyState;
import themythofcrawl.ui.kit.FilterChip;
import themythofcrawl.ui.kit.OneRow;
import themythofcrawl.ui.kit.SearchField;
import themythofcrawl.ui.theme.Theme;

/**
 * V_16.22: a table of requests with what the gate does to each: the APIs that were captured ({@link GateTryForm}) and what went through the Proxy
 * ({@link GateLogForm}). What is picked can be given a rule of its own from here, and that can be taken back. EDT.
 */
abstract class GateBoard {
    enum Kind {
        ALL("Tất cả", null), THROUGH("Đi thẳng", ProxyEffect.PASS_NONE), ASK(ProxyEffect.INTERCEPT_WAIT.label, ProxyEffect.INTERCEPT_WAIT),
        HOLD(ProxyEffect.HOLD_SPOOF.label, ProxyEffect.HOLD_SPOOF), CUT(ProxyEffect.BLOCK_DROP.label, ProxyEffect.BLOCK_DROP);

        final String label;
        final Function<Theme, Theme.Token> tone;

        Kind(String label, ProxyEffect e) {
            this.label = label;
            tone = e == null ? null : t -> GateWords.tone(t, e);
        }

        static Kind of(ProxyEffect e) {
            return switch (e) {
                case INTERCEPT_WAIT -> ASK;
                case HOLD_SPOOF -> HOLD;
                case BLOCK_DROP -> CUT;
                case ALLOW_EXPLICIT, PASS_NONE -> THROUGH;
            };
        }
    }

    /** One request; {@code words}: what the search looks in. */
    record Row(Kind kind, boolean changes, String words, Line line) {
    }

    final JPanel panel = new JPanel(new BorderLayout(0, Theme.SPACE_2));
    final OneRow bar = new OneRow(Theme.CONTROL);
    final Map<Kind, FilterChip> chips = new EnumMap<>(Kind.class);
    final FilterChip changing = new FilterChip("Chỉ request thay đổi dữ liệu", t -> t.accent);
    final SearchField search = new SearchField("Tìm API, đường dẫn, nhánh, luật", 16);
    final GroupTable table;
    final JLabel count = Ui.muted(" ");
    final BarButton now = new BarButton("Từ nay").glyph(Icons::strategyShield).opens(() -> nowMenu(ClusterMenu.popup()).menu());
    final JButton undo = Ui.secondaryBtn("Hoàn tác", t -> Icons.undo(t.fg), this::undo);
    final EmptyState empty;
    final JButton unfilter = Ui.secondaryBtn("Bỏ lọc", null, this::unfilter);
    final MainPanel ui;
    final Engine engine;
    private final CardLayout cards = new CardLayout();
    private final JPanel middle = new JPanel(cards);
    private final Deque<Runnable> steps = new ArrayDeque<>();
    private final Timer soon = new Timer(200, Ui.safe(e -> read()));
    private final Runnable heard = () -> javax.swing.SwingUtilities.invokeLater(this::later);
    private List<Row> rows = List.of();
    private Kind kind = Kind.ALL;
    private boolean only, closed;
    private final String none, noneWords;

    GateBoard(MainPanel ui, String name, String none, String noneWords, List<Column> columns) {
        this.ui = ui;
        this.engine = ui.engine;
        this.none = none;
        this.noneWords = noneWords;
        table = new GroupTable(name, this::picked).free();
        table.columns(columns);
        empty = new EmptyState(t -> Icons.strategyShield(t.muted, 28), none, noneWords);
        for (Kind k : Kind.values()) {
            FilterChip c = new FilterChip(k.label, k.tone);
            c.addActionListener(Ui.safe(e -> kind(k)));
            chips.put(k, c);
            bar.left(c);
        }
        bar.setBorder(BorderFactory.createEmptyBorder());
        changing.setToolTipText("POST, PUT, PATCH, DELETE và request có vẻ làm đổi dữ liệu");
        changing.addActionListener(Ui.safe(e -> {
            only = !only;
            fill();
        }));
        search.onChange(q -> fill());
        bar.right(changing, search);
        Ui.key(search, "DOWN", () -> table.table.requestFocusInWindow());
        soon.setRepeats(false);
        undo.setEnabled(false);
        now.setEnabled(false);
        now.setToolTipText("Luật riêng cho các dòng đang bôi, dùng từ request sau");

        JScrollPane s = MainPanel.scroll(table.table);
        s.setBorder(BorderFactory.createEmptyBorder());
        JPanel box = new JPanel(new GridBagLayout());
        box.setOpaque(false);
        JPanel stack = new JPanel(new BorderLayout(0, Theme.SPACE_2));
        stack.setOpaque(false);
        stack.add(empty, BorderLayout.CENTER);
        stack.add(Ui.flow(java.awt.FlowLayout.CENTER, unfilter), BorderLayout.SOUTH);
        box.add(stack);
        middle.setOpaque(false);
        middle.setBorder(BorderFactory.createLineBorder(Theme.current().border));
        middle.add(s, "table");
        middle.add(box, "empty");
        panel.setOpaque(false);
        panel.add(bar, BorderLayout.NORTH);
        panel.add(middle, BorderLayout.CENTER);
        panel.add(count, BorderLayout.SOUTH);
        panel.setPreferredSize(new Dimension(100, Theme.current().scaled(460)));
        panel.setMinimumSize(new Dimension(100, Theme.current().scaled(220)));
        Ui.onPopup(table.table, e -> Ui.runSafe(table.table, () -> menu().menu().show(table.table, e.getX(), e.getY())));
    }

    // ------------------------------------------------------------------ what is shown
    /** Reads what there is again, in the background when it takes time, and ends in {@link #show}. */
    abstract void read();

    /** Words below the table about what is picked or read. */
    abstract String says(int shown, int all);

    /** Gives what is picked this rule; null = none of its own. */
    abstract GateRules.Change now(ProxyEffect e);

    /** Above "Từ nay" in the menu of a row. */
    abstract void lines(ClusterMenu m);

    void show(List<Row> now) {
        rows = now;
        fill();
    }

    void kind(Kind k) {
        kind = k;
        fill();
    }

    void fill() {
        String[] q = Text.fold(search.getText()).toLowerCase(Locale.ROOT).trim().split("\\s+");
        Map<Kind, Integer> many = new EnumMap<>(Kind.class);
        List<Line> out = new ArrayList<>();
        for (Row r : rows) {
            if (only && !r.changes() || !search.getText().isBlank() && !java.util.Arrays.stream(q).allMatch(r.words()::contains)) {
                continue;
            }
            many.merge(Kind.ALL, 1, Integer::sum);
            many.merge(r.kind(), 1, Integer::sum);
            if (kind == Kind.ALL || kind == r.kind()) {
                out.add(r.line());
            }
        }
        chips.forEach((k, c) -> {
            c.set(k.label, HistoryPane.number(many.getOrDefault(k, 0)), k == kind);
            bar.want(c, k == Kind.ALL || k == kind || many.getOrDefault(k, 0) > 0);
        });
        changing.set("Chỉ request thay đổi dữ liệu", "", only);
        table.show(out);
        empty.setMessage(rows.isEmpty() ? none : "Không có dòng nào khớp với bộ lọc", rows.isEmpty() ? noneWords : "Bỏ lọc để xem lại cả " + HistoryPane.number(rows.size()) + " dòng.");
        unfilter.setVisible(!rows.isEmpty());
        cards.show(middle, out.isEmpty() ? "empty" : "table");
        picked();
    }

    void unfilter() {
        kind = Kind.ALL;
        only = false;
        search.setText("");
        fill();
    }

    private void picked() {
        if (table == null) {
            return;
        }
        int n = table.pickedIds().size();
        now.setEnabled(n > 0);
        now.setText(n > 1 ? "Từ nay (" + n + ")" : "Từ nay");
        count.setText(says(table.ids().size(), rows.size()));
    }

    // ------------------------------------------------------------------ what can be done
    ClusterMenu menu() {
        ClusterMenu m = ClusterMenu.popup();
        if (table.pickedIds().isEmpty()) {
            return m.head("Chưa bôi dòng nào", "");
        }
        lines(m);
        return nowMenu(m);
    }

    ClusterMenu nowMenu(ClusterMenu m) {
        m.cluster(Theme.Cluster.DANGER);
        m.note("Từ nay");
        for (ProxyEffect e : List.of(ProxyEffect.INTERCEPT_WAIT, ProxyEffect.HOLD_SPOOF, ProxyEffect.BLOCK_DROP, ProxyEffect.ALLOW_EXPLICIT)) {
            m.item(e.label, e == ProxyEffect.ALLOW_EXPLICIT ? Icons::check : Icons::strategyShield, () -> apply(e));
        }
        m.item("Theo thiết lập chung", Icons::undo, () -> apply(null));
        return m;
    }

    void apply(ProxyEffect e) {
        if (table.pickedIds().isEmpty()) {
            return;
        }
        int n = table.pickedIds().size();
        GateRules.Change c = now(e);
        if (c.none()) {
            count.setText(e == null ? "Không có luật riêng nào để bỏ" : "Đã là \"" + e.label + "\" từ trước");
            return;
        }
        String what = (e == null ? "bỏ luật riêng của " : "\"" + e.label + "\" cho ") + (n == 1 ? "1 request" : n + " request");
        steps.push(ui.settings.did(what, c::back));
        undo.setEnabled(true);
        read();
        count.setText("Đã lưu: " + what + ".");
    }

    void undo() {
        Runnable r = steps.poll();
        if (r != null) {
            r.run();
            read();
        }
        undo.setEnabled(!steps.isEmpty());
    }

    // ------------------------------------------------------------------ in its window
    private void later() {
        if (!closed) {
            soon.restart();
        }
    }

    /** Reads again when the rules change, until {@link #end}. */
    void follow() {
        engine.actionPolicyLedger().addListener(heard);
        engine.actionGateAuditLog().addListener(heard);
        read();
    }

    void end() {
        closed = true;
        soon.stop();
        engine.actionPolicyLedger().removeListener(heard);
        engine.actionGateAuditLog().removeListener(heard);
    }

    boolean over() {
        return closed;
    }

    DialogFrame frame(String title, String about) {
        DialogFrame d = new DialogFrame(ui, title, about, 1060);
        d.shrinks().fill(panel, 0);
        d.left(now, undo);
        d.right(d.closeButton("Đóng"));
        d.onClose(this::end);
        d.begin(search);
        return d;
    }

    static Set<String> ids(GroupTable t) {
        return new HashSet<>(t.pickedIds());
    }
}
