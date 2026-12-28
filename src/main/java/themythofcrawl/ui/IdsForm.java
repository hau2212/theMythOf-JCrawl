package themythofcrawl.ui;

import java.awt.BorderLayout;
import java.awt.CardLayout;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.awt.GridBagLayout;
import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.Deque;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.function.Function;

import javax.swing.BorderFactory;
import javax.swing.JButton;
import javax.swing.JComboBox;
import javax.swing.JComponent;
import javax.swing.JFileChooser;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.JTextField;
import javax.swing.Timer;
import javax.swing.filechooser.FileNameExtensionFilter;

import themythofcrawl.app.Engine;
import themythofcrawl.core.ActionEngine;
import themythofcrawl.core.IdPool;
import themythofcrawl.core.IdSwap;
import themythofcrawl.core.Text;
import themythofcrawl.model.ApiGroup;
import themythofcrawl.ui.GroupTable.Cell;
import themythofcrawl.ui.GroupTable.Column;
import themythofcrawl.ui.GroupTable.Line;
import themythofcrawl.ui.GroupTable.Look;
import themythofcrawl.ui.kit.BarButton;
import themythofcrawl.ui.kit.EmptyState;
import themythofcrawl.ui.kit.FilterChip;
import themythofcrawl.ui.kit.OneRow;
import themythofcrawl.ui.kit.SearchField;
import themythofcrawl.ui.kit.ThemedCombo;
import themythofcrawl.ui.theme.Theme;

/**
 * V_16.22 "Kho ID": every ID JCrawl knows, of which kind it is, where it was seen and whether it still works. An ID can be put in by hand or from a
 * file, marked and taken out, and each of that can be taken back. Follows what the crawl adds. EDT.
 */
final class IdsForm {
    enum State {
        ALL("Tất cả", null), LIVE("Còn dùng được", t -> t.success), GONE("Đã dùng", t -> t.neutral);

        final String label;
        final Function<Theme, Theme.Token> tone;

        State(String label, Function<Theme, Theme.Token> tone) {
            this.label = label;
            this.tone = tone;
        }
    }

    /** {@code words}: what the search looks in. */
    record Row(IdPool.Entry e, String words, Line line) {
    }

    private record Step(String what, Runnable back) {
    }

    private record Read(List<Row> rows, Set<String> kinds, long turn) {
    }

    private static final List<Column> COLUMNS = List.of(new Column("ID", 220, 120, 0), new Column("Loại", 210, 110, 0), new Column("Tình trạng", 140, 128, 160),
            new Column("Lấy từ", 96, 84, 130), new Column("API đã thấy ID này", 230, 120, 0), new Column("Giờ", 104, 80, 130));
    private static final String UNKNOWN = "default", EVERY = "*", ANY_KIND = "Mọi loại";
    private static final int KINDS = 10, STEPS = 20;
    private static final long MOST_BYTES = 20_000_000;

    final JPanel panel = new JPanel(new BorderLayout(0, Theme.SPACE_2));
    final OneRow bar = new OneRow(Theme.CONTROL), under = new OneRow(Theme.CONTROL);
    final Map<State, FilterChip> chips = new EnumMap<>(State.class);
    final BarButton kindBox = new BarButton(ANY_KIND).glyph(Icons::filter);
    final SearchField search = new SearchField("Tìm ID, loại, API", 18);
    final GroupTable table = new GroupTable("Kho ID", this::picked).free();
    final JLabel count = Ui.muted(" ");
    final BarButton use = new BarButton("Đánh dấu đã dùng").glyph(Icons::check);
    final BarButton del = new BarButton("Xóa khỏi kho").glyph(Icons::trash);
    final JTextField ids = new JTextField();
    final JComboBox<String> kindOf = new ThemedCombo<>();
    final JButton add = Ui.secondaryBtn("Thêm ID", t -> Icons.plus(t.fg, 14), this::add);
    final JButton undo = Ui.secondaryBtn("Hoàn tác", t -> Icons.undo(t.fg), this::undo);
    final JButton unfilter = Ui.secondaryBtn("Bỏ lọc", null, this::unfilter);
    final EmptyState empty = new EmptyState(t -> Icons.idPool(t.muted, 28), "", "");
    private final MainPanel ui;
    private final Engine engine;
    private final ActionEngine action;
    private final IdPool pool;
    private final CardLayout cards = new CardLayout();
    private final JPanel middle = new JPanel(cards);
    private final Deque<Step> steps = new ArrayDeque<>();
    private final Timer tick = new Timer(1_000, Ui.safe(e -> follow()));
    private List<Row> rows = List.of();
    private State state = State.ALL;
    /** Null = every kind. */
    private String kind;
    private long shown = -1;
    private int turn;
    private boolean closed;

    /** {@code g}: the API one comes from, its kind is there to add to; null = none. */
    static void open(MainPanel ui, ApiGroup g) {
        IdsForm f = new IdsForm(ui, g);
        DialogFrame d = new DialogFrame(ui, "Kho ID", "Các ID để thay khi gửi lại một API mà bản ghi cũ đã bị xóa hoặc đã dùng.", 1060);
        d.shrinks().fill(f.panel, 0);
        d.left(f.undo, Ui.secondaryBtn("Nhập từ file...", t -> Icons.download(t.fg, 14), f::load), Ui.secondaryBtn("Xuất ra file...", t -> Icons.export(t.fg, 14), f::save));
        d.right(d.closeButton("Đóng"));
        d.onClose(f::end);
        f.start();
        d.begin(f.search).show();
    }

    IdsForm(MainPanel ui, ApiGroup g) {
        this.ui = ui;
        this.engine = ui.engine;
        this.action = engine.actionEngine();
        this.pool = action.pool();
        for (State s : State.values()) {
            FilterChip c = new FilterChip(s.label, s.tone);
            c.addActionListener(Ui.safe(e -> {
                state = s;
                fill();
            }));
            chips.put(s, c);
            bar.left(c);
        }
        bar.right(kindBox, search);
        kindBox.opens(() -> kinds().menu());
        kindBox.getAccessibleContext().setAccessibleName("Loại của ID");
        search.onChange(q -> fill());
        Ui.key(search, "DOWN", () -> table.table.requestFocusInWindow());
        table.columns(COLUMNS);
        table.grey(id -> false);
        use.addActionListener(Ui.safe(e -> flip()));
        del.addActionListener(Ui.safe(e -> remove()));
        under.left(count);
        under.right(use, del);
        for (OneRow r : List.of(bar, under)) {
            r.setBorder(BorderFactory.createEmptyBorder());
        }
        Ui.key(table.table, "SPACE", this::flip);
        Ui.key(table.table, "DELETE", this::remove);
        Ui.key(table.table, "ctrl C", this::copy);
        Ui.onPopup(table.table, e -> Ui.runSafe(table.table, () -> menu().menu().show(table.table, e.getX(), e.getY())));

        JScrollPane s = MainPanel.scroll(table.table);
        s.setBorder(BorderFactory.createEmptyBorder());
        JPanel stack = new JPanel(new BorderLayout(0, Theme.SPACE_2));
        stack.setOpaque(false);
        stack.add(empty, BorderLayout.CENTER);
        stack.add(Ui.flow(FlowLayout.CENTER, unfilter), BorderLayout.SOUTH);
        JPanel box = new JPanel(new GridBagLayout());
        box.setOpaque(false);
        box.add(stack);
        middle.setOpaque(false);
        middle.setBorder(BorderFactory.createLineBorder(Theme.current().border));
        middle.add(s, "table");
        middle.add(box, "empty");

        SidePane.Stack low = new SidePane.Stack(Theme.SPACE_3);
        low.add(under);
        low.add(adding(g));
        panel.setOpaque(false);
        panel.add(bar, BorderLayout.NORTH);
        panel.add(middle, BorderLayout.CENTER);
        panel.add(low, BorderLayout.SOUTH);
        panel.setPreferredSize(new Dimension(100, Theme.current().scaled(500)));
        panel.setMinimumSize(new Dimension(100, Theme.current().scaled(280)));
        undo.setEnabled(false);
        fill();
    }

    private JComponent adding(ApiGroup g) {
        ids.getAccessibleContext().setAccessibleName("ID muốn thêm");
        ids.setFont(Theme.current().monoFont);
        ids.putClientProperty("JTextField.placeholderText", "Dán một hoặc nhiều ID, cách nhau bằng dấu phẩy hoặc dấu cách");
        ids.addActionListener(Ui.safe(e -> add()));
        kindOf.setEditable(true);
        kindOf.getAccessibleContext().setAccessibleName("Thuộc loại");
        IdSwap.Place p = g == null || g.bare() ? null : engine.actsOn(g);
        kindOf.setSelectedItem(p == null ? "" : p.family().isEmpty() ? p.noun() : p.family());
        JPanel right = new JPanel(new BorderLayout(Theme.SPACE_2, 0));
        right.setOpaque(false);
        right.add(Ui.muted("thuộc loại"), BorderLayout.WEST);
        right.add(Ui.sized(kindOf, d -> new Dimension(Theme.current().scaled(280), Theme.current().scaled(Theme.CONTROL))), BorderLayout.CENTER);
        right.add(add, BorderLayout.EAST);
        JPanel row = new JPanel(new BorderLayout(Theme.SPACE_2, 0));
        row.setOpaque(false);
        row.add(Ui.high(ids), BorderLayout.CENTER);
        row.add(right, BorderLayout.EAST);
        return row;
    }

    // ------------------------------------------------------------------ what is shown
    private void start() {
        read();
        tick.start();
    }

    private void follow() {
        if (pool.turn() != shown && !closed) {
            read();
        }
    }

    void end() {
        closed = true;
        tick.stop();
        if (!steps.isEmpty()) {
            List<Step> all = List.copyOf(steps);
            steps.clear();
            ui.undoable(all.size() == 1 ? "Kho ID: đã " + all.get(0).what : "Kho ID: đã đổi " + all.size() + " lần", () -> all.forEach(s -> s.back.run()));
        }
    }

    /** Reads the pool in the background: it may be large. */
    void read() {
        int mine = ++turn;
        ui.background("dialog-ids", this::look, r -> {
            if (mine == turn && !closed) {
                show(r);
            }
        });
    }

    /** Not on the EDT. */
    private Read look() {
        long now = pool.turn();
        List<Row> l = new ArrayList<>();
        Set<String> known = new TreeSet<>(pool.kindsKnown());
        for (IdPool.Entry e : pool.entries()) {
            l.add(row(e));
        }
        for (ApiGroup g : engine.groups()) {
            String f = ActionEngine.isActionMethod(g.method()) ? action.family(g.path()) : null;
            if (!Text.blank(f)) {
                known.add(f);
            }
        }
        known.remove(UNKNOWN);
        return new Read(l, known, now);
    }

    private static Row row(IdPool.Entry e) {
        String of = named(e.family()), how = e.how().isEmpty() ? e.gone() && e.atMs() == 0 ? "" : IdPool.TYPED : e.how();
        Cell sort = e.family().startsWith("/") ? Cell.path(e.family()) : Cell.of(of);
        return new Row(e, Text.fold(e.id() + " " + of + " " + how + " " + e.api()).toLowerCase(Locale.ROOT),
                new Line(key(e), "", List.of(Cell.mono(e.id()), sort, Cell.dot(e.gone() ? State.GONE.label : State.LIVE.label, e.gone() ? State.GONE.tone : State.LIVE.tone, ""),
                        Cell.of(how), new Cell(e.api(), null, Look.PATH, "", null, e.api()), Cell.of(e.atMs() == 0 ? "" : CompareLine.when(e.atMs())).by(e.atMs())),
                        e.status() == 0 ? null : "Site trả " + e.status(), null));
    }

    private static String key(IdPool.Entry e) {
        return e.family() + "\n" + e.id();
    }

    static String named(String kind) {
        return EVERY.equals(kind) ? ANY_KIND : UNKNOWN.equals(kind) ? "Chưa rõ loại" : kind;
    }

    private void show(Read r) {
        rows = r.rows;
        shown = r.turn;
        String was = String.valueOf(kindOf.getEditor().getItem());
        if (kindOf.getItemCount() != r.kinds.size() || !new HashSet<>(items()).equals(r.kinds)) {
            kindOf.removeAllItems();
            r.kinds.forEach(kindOf::addItem);
            kindOf.setSelectedItem(was);
        }
        fill();
    }

    private List<String> items() {
        List<String> l = new ArrayList<>();
        for (int i = 0; i < kindOf.getItemCount(); i++) {
            l.add(kindOf.getItemAt(i));
        }
        return l;
    }

    private void fill() {
        String[] q = Text.fold(search.getText()).toLowerCase(Locale.ROOT).trim().split("\\s+");
        boolean seeks = !search.getText().isBlank();
        int[] many = new int[State.values().length];
        List<Line> out = new ArrayList<>();
        for (Row r : rows) {
            if (kind != null && !kind.equals(r.e.family()) || seeks && !Arrays.stream(q).allMatch(r.words::contains)) {
                continue;
            }
            State s = r.e.gone() ? State.GONE : State.LIVE;
            many[State.ALL.ordinal()]++;
            many[s.ordinal()]++;
            if (state == State.ALL || state == s) {
                out.add(r.line);
            }
        }
        chips.forEach((s, c) -> c.set(s.label, HistoryPane.number(many[s.ordinal()]), s == state));
        kindBox.setText(kind == null ? ANY_KIND : Text.cut(named(kind), 40));
        table.show(out);
        boolean none = rows.isEmpty();
        empty.setMessage(none ? "Chưa có ID nào" : "Không có ID nào khớp với bộ lọc", !none ? "Bỏ lọc để xem lại cả " + HistoryPane.number(rows.size()) + " ID."
                : engine.config().harvestIds ? "JCrawl tự lấy ID từ API tạo và API danh sách khi bạn crawl. Bạn cũng có thể dán ID vào ô ở dưới."
                : "Đang tắt \"Tự lấy ID vào Kho ID\" ở Cài đặt > Gửi request. Dán ID vào ô ở dưới, hoặc bật lại.");
        unfilter.setVisible(!none);
        cards.show(middle, out.isEmpty() ? "empty" : "table");
        picked();
    }

    void unfilter() {
        state = State.ALL;
        kind = null;
        search.setText("");
        fill();
    }

    void kind(String k) {
        kind = k;
        if (k != null && !EVERY.equals(k) && !UNKNOWN.equals(k)) {
            kindOf.setSelectedItem(k);
        }
        fill();
    }

    ClusterMenu kinds() {
        ClusterMenu m = ClusterMenu.popup();
        Map<String, Integer> of = new HashMap<>();
        rows.forEach(r -> of.merge(r.e.family(), 1, Integer::sum));
        m.pick(ANY_KIND, null, kind == null, () -> kind(null));
        of.entrySet().stream().sorted(Map.Entry.<String, Integer>comparingByValue().reversed().thenComparing(Map.Entry.comparingByKey())).limit(KINDS)
                .forEach(e -> m.pick(EVERY.equals(e.getKey()) ? "Đã dùng, không rõ loại" : Text.cut(named(e.getKey()), 60), HistoryPane.number(e.getValue()), e.getKey().equals(kind), () -> kind(e.getKey())));
        if (of.size() > KINDS) {
            m.note("Còn " + (of.size() - KINDS) + " loại, gõ tên vào ô Tìm");
        }
        return m;
    }

    private void picked() {
        if (table == null || count == null || use == null || del == null) {
            return;
        }
        List<IdPool.Entry> l = picks();
        int n = l.size(), there = table.ids().size();
        use.setEnabled(n > 0);
        del.setEnabled(n > 0);
        use.setText(n > 0 && l.stream().allMatch(IdPool.Entry::gone) ? "Đánh dấu còn dùng được" : "Đánh dấu đã dùng");
        count.setText(n > 1 ? "Đang bôi " + HistoryPane.number(n) + " ID" : there == rows.size() ? HistoryPane.number(there) + " ID" : HistoryPane.number(there) + " trong " + HistoryPane.number(rows.size()) + " ID");
        under.revalidate();
        under.repaint();
    }

    List<IdPool.Entry> picks() {
        Set<String> on = new HashSet<>(table.pickedIds());
        return on.isEmpty() ? List.of() : rows.stream().filter(r -> on.contains(r.line.id())).map(Row::e).toList();
    }

    // ------------------------------------------------------------------ what can be done
    /** One change that can be taken back; false = there was nothing to change. */
    private boolean change(String what, Runnable how) {
        long was = pool.turn();
        IdPool.Moment before = pool.moment();
        how.run();
        if (pool.turn() == was) {
            return false;
        }
        IdPool.Moment after = pool.moment();
        steps.push(new Step(what, () -> pool.undo(before, after)));
        while (steps.size() > STEPS) {
            steps.removeLast();
        }
        undo.setEnabled(true);
        undo.setToolTipText("Hoàn tác: " + what);
        engine.log("Kho ID: " + what + ".", null);
        read();
        return true;
    }

    void undo() {
        Step s = steps.poll();
        if (s != null) {
            s.back.run();
            engine.log("Kho ID: hoàn tác \"" + s.what + "\".", null);
            read();
        }
        undo.setEnabled(!steps.isEmpty());
        undo.setToolTipText(steps.isEmpty() ? null : "Hoàn tác: " + steps.peek().what);
    }

    private static String some(Collection<?> l) {
        return HistoryPane.number(l.size()) + " ID";
    }

    /** Marks what is picked as used, or as working again when all of it is used. */
    void flip() {
        List<IdPool.Entry> l = picks();
        if (!l.isEmpty()) {
            boolean works = l.stream().allMatch(IdPool.Entry::gone);
            change("đánh dấu " + some(l) + (works ? " còn dùng được" : " đã dùng"), () -> pool.turn(l, works));
        }
    }

    void remove() {
        List<IdPool.Entry> l = picks();
        if (!l.isEmpty()) {
            change("xóa " + some(l), () -> pool.forget(l));
        }
    }

    void copy() {
        List<IdPool.Entry> l = picks();
        if (!l.isEmpty()) {
            Ui.copyToClipboard(String.join("\n", l.stream().map(IdPool.Entry::id).toList()));
            count.setText("Đã chép " + some(l) + ".");
        }
    }

    void add() {
        Set<String> all = new LinkedHashSet<>(Arrays.stream(ids.getText().split("[,;\\s]+")).filter(s -> !s.isBlank()).toList());
        String of = String.valueOf(kindOf.getEditor().getItem()).trim();
        if (all.isEmpty()) {
            count.setText("Gõ hoặc dán ID vào ô ở dưới trước.");
            ids.requestFocusInWindow();
            return;
        }
        if (of.isEmpty() || "null".equals(of)) {
            count.setText("Cho biết ID thuộc loại nào, ví dụ /api/v1/orders hoặc orders.");
            kindOf.requestFocusInWindow();
            return;
        }
        change("thêm " + some(all) + " loại " + Text.cut(of, 60), () -> all.forEach(id -> action.addLiveId(of, id, IdPool.TYPED, "", 0)));
        ids.setText("");
        ids.requestFocusInWindow();
    }

    ClusterMenu menu() {
        ClusterMenu m = ClusterMenu.popup();
        List<IdPool.Entry> l = picks();
        if (l.isEmpty()) {
            return m.head("Chưa bôi ID nào", "");
        }
        boolean gone = l.stream().allMatch(IdPool.Entry::gone);
        m.head(l.size() == 1 ? Text.cut(l.get(0).id(), 50) : some(l), l.size() == 1 ? Text.cut(named(l.get(0).family()), 60) : "đang bôi");
        m.cluster(Theme.Cluster.ARRANGE);
        m.item(gone ? "Đánh dấu còn dùng được" : "Đánh dấu đã dùng", Icons::check, "Space", this::flip);
        if (l.size() == 1 && kind == null) {
            m.item("Chỉ xem loại này", Icons::filter, () -> kind(l.get(0).family()));
        }
        m.cluster(Theme.Cluster.MINOR);
        m.item("Chép ID", Icons::document, "Ctrl+C", this::copy);
        m.cluster(Theme.Cluster.DANGER);
        m.item("Xóa khỏi kho", Icons::trash, "Delete", this::remove);
        return m;
    }

    // ------------------------------------------------------------------ files
    private void save() {
        File f = ui.save("tmoc-live-id-pool.csv", "Kho ID (*.csv)", "csv");
        if (f != null) {
            byte[] out = csv().getBytes(StandardCharsets.UTF_8);
            ui.put(f, () -> out, HistoryPane.number(table.ids().size()) + " ID trong Kho ID");
        }
    }

    /** What is shown now. */
    String csv() {
        Set<String> here = new HashSet<>(table.ids());
        return pool.csv(e -> here.contains(key(e)));
    }

    private void load() {
        JFileChooser fc = Ask.fileChooser();
        fc.setFileFilter(new FileNameExtensionFilter("Kho ID (*.csv)", "csv"));
        if (fc.showOpenDialog(panel) != JFileChooser.APPROVE_OPTION) {
            return;
        }
        File f = fc.getSelectedFile();
        ui.background("dialog-ids-file", () -> f.length() > MOST_BYTES ? List.<IdPool.Entry>of() : IdPool.read(Files.readString(f.toPath(), StandardCharsets.UTF_8)), l -> take(l, f.getName()));
    }

    void take(List<IdPool.Entry> l, String name) {
        if (l.isEmpty()) {
            ui.error("File " + name + " không có ID nào. Cần file .csv có ba cột resource, id, status như file do nút Xuất ra file tạo.");
            return;
        }
        if (!change("nhập " + some(l) + " từ file " + name, () -> action.importPool(l))) {
            count.setText("Các ID trong file đều đã có sẵn.");
        }
    }
}
