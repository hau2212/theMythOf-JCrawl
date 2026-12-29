package themythofcrawl.ui;

import java.awt.BorderLayout;
import java.awt.CardLayout;
import java.awt.Component;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.awt.GridBagLayout;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.io.File;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.EnumMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.function.Predicate;

import javax.swing.BorderFactory;
import javax.swing.JButton;
import javax.swing.JPanel;
import javax.swing.JPopupMenu;
import javax.swing.JScrollPane;
import javax.swing.Timer;

import themythofcrawl.app.Engine;
import themythofcrawl.core.Text;
import themythofcrawl.model.ApiGroup;
import themythofcrawl.model.BugMark;
import themythofcrawl.ui.GroupTable.Cell;
import themythofcrawl.ui.GroupTable.Column;
import themythofcrawl.ui.GroupTable.Line;
import themythofcrawl.ui.kit.BarButton;
import themythofcrawl.ui.kit.EmptyState;
import themythofcrawl.ui.kit.FilterChip;
import themythofcrawl.ui.kit.OneRow;
import themythofcrawl.ui.kit.SearchField;
import themythofcrawl.ui.theme.Theme;

/**
 * V_16.21 Hộp việc > Lỗi: every bug marked on an API, the worst first, and below the table what proves the one that is picked. Only levels
 * and kinds that some bug has are offered. EDT.
 */
final class BugsPage {
    private static final String KEY = "tmoc.bugs.";

    final JPanel panel = new JPanel(new BorderLayout());
    final OneRow bar = new OneRow(Theme.BAR_PAGE);
    final FilterChip all = new FilterChip("", null);
    final Map<BugMark.Severity, FilterChip> levels = new EnumMap<>(BugMark.Severity.class);
    /** The bugs of one API only, asked for from its "Lỗi" chip. */
    final FilterChip api = new FilterChip("", t -> t.accent).cross();
    final BarButton state = new BarButton("Đang mở").before("Tình trạng:");
    final BarButton type = new BarButton("Mọi loại").before("Loại:");
    final SearchField search = new SearchField("Tìm path, ghi chú, vai trò", 20);
    final BarButton below = BarButton.icon(Icons::sidebar, "Khung bằng chứng");
    final BarButton mark = new BarButton("Đánh dấu lỗi...").glyph(Icons::plus).look(BarButton.Look.SOLID, t -> t.accent);
    final BarButton export = new BarButton("Xuất").glyph(Icons::export);
    final GroupTable table = new GroupTable("Lỗi đã đánh dấu", this::picked);
    final BugSide side;
    final EmptyState empty = new EmptyState(t -> Icons.warn(t.muted, 28), " ", " ");
    final JButton emptyMain = Ui.solidPrimary("Bỏ lọc", null, () -> this.emptyRun.run());
    boolean stale = true;

    private final MainPanel ui;
    private final Engine engine;
    final SideSplit split;
    private final CardLayout cards = new CardLayout();
    private final JPanel middle = new JPanel(cards);
    private final Timer typing = new Timer(140, e -> fill());
    private Runnable emptyRun = () -> { };
    private List<Engine.BugRow> rows = List.of();
    private final Map<String, Engine.BugRow> lines = new LinkedHashMap<>();
    private BugMark.Severity level;
    private BugMark.Type kind;
    /** Null = the open ones; {@link #ANY} = all; else one status. */
    private Object status;
    private static final Object ANY = new Object();
    private ApiGroup only;

    BugsPage(MainPanel ui) {
        this.ui = ui;
        this.engine = ui.engine;
        typing.setRepeats(false);
        side = new BugSide(ui, new BugSide.Does() {
            @Override
            public void edit() {
                editPicked();
            }

            @Override
            public void open() {
                openPicked();
            }

            @Override
            public void status(BugMark.Status s) {
                setStatus(s);
            }

            @Override
            public void close() {
                openBelow(false);
            }
        });
        bars();
        panel.add(ListPage.framed(bar, t -> t.surface), BorderLayout.NORTH);
        JScrollPane s = MainPanel.scroll(table.table);
        s.setBorder(BorderFactory.createEmptyBorder());
        JPanel box = new JPanel(new GridBagLayout());
        box.setOpaque(false);
        JPanel stack = new JPanel(new BorderLayout(0, Theme.SPACE_2));
        stack.setOpaque(false);
        stack.add(empty, BorderLayout.CENTER);
        emptyMain.putClientProperty(Reachable.NOT_LISTED, Boolean.TRUE);
        JPanel cta = Ui.flow(FlowLayout.CENTER, emptyMain);
        cta.setOpaque(false);
        stack.add(cta, BorderLayout.SOUTH);
        box.add(stack);
        middle.add(s, "table");
        middle.add(box, "empty");
        middle.setMinimumSize(new Dimension(0, Theme.current().scaled(120)));
        split = new SideSplit(ui.uiPrefs, KEY, middle, side.panel, true).reopen("bằng chứng", "Ctrl+Alt+2", () -> openBelow(true));
        side.grows(split);
        panel.add(split.split, BorderLayout.CENTER);
        middle.addComponentListener(new java.awt.event.ComponentAdapter() {
            private boolean was = true;

            @Override
            public void componentResized(java.awt.event.ComponentEvent e) {
                if (was != wide()) {
                    was = wide();
                    fill();
                }
            }
        });
        mouse();
        fill();
    }

    private void bars() {
        all.setToolTipText("Mọi mức độ");
        all.addActionListener(Ui.safe(e -> level(null)));
        for (BugMark.Severity s : BugMark.Severity.values()) {
            FilterChip c = new FilterChip("", t -> tone(t, s));
            c.setToolTipText("Chỉ xem lỗi mức " + s.label.toLowerCase(Locale.ROOT));
            c.addActionListener(Ui.safe(e -> level(level == s ? null : s)));
            levels.put(s, c);
        }
        api.setToolTipText("Bấm để xem lại lỗi của mọi API");
        api.addActionListener(Ui.safe(e -> showFor(null)));
        state.setToolTipText("Đang mở gồm Nghi ngờ, Đã xác nhận, Đã báo");
        state.opens(this::stateMenu);
        type.setToolTipText("Chỉ xem một loại lỗi");
        type.opens(this::typeMenu);
        search.setToolTipText("Tìm trong đường dẫn, nhánh, ghi chú, vai trò (Ctrl+F)");
        search.setPreferredSize(new Dimension(Theme.current().scaled(220), Theme.current().scaled(Theme.CONTROL)));
        search.onChange(q -> typing.restart());
        Ui.key(search, "DOWN", () -> table.table.requestFocusInWindow());
        Ui.key(search, "ESCAPE", () -> search.setText(""));
        below.setToolTipText("Mở hoặc đóng khung bằng chứng của lỗi đang bôi (Ctrl+Alt+2)");
        below.addActionListener(Ui.safe(e -> openBelow(!split.on())));
        mark.setToolTipText("Chọn một API rồi ghi lỗi. Ở Thu thập và Ma trận cũng có, bấm chuột phải vào API");
        mark.addActionListener(Ui.safe(e -> markNew()));
        export.setToolTipText("Xuất danh sách lỗi");
        export.opens(() -> {
            ClusterMenu m = ClusterMenu.popup();
            exportItems(m);
            return m.menu();
        });
        bar.left(all);
        levels.values().forEach(bar::left);
        bar.left(api).right(type, state, search, below);
        bar.squeeze("words", type, state).squeeze("chips", levels.values().toArray(new Component[0]));
        List<JButton> own = new ArrayList<>(levels.values());
        own.addAll(List.of(all, api));
        own.forEach(b -> b.putClientProperty(Reachable.NOT_LISTED, Boolean.TRUE));
    }

    /** What stands at the right of the page row while this page is open. */
    Component[] tools() {
        return new Component[] {export, mark};
    }

    static Theme.Token tone(Theme t, BugMark.Severity s) {
        return t.tokenForColorKey(s.colorKey, null);
    }

    static Theme.Token tone(Theme t, BugMark.Status s) {
        return switch (s) {
            case SUSPECT -> t.pending;
            case CONFIRMED -> t.danger;
            case REPORTED -> t.info;
            case FIXED -> t.success;
            case IGNORED -> t.neutral;
        };
    }

    private boolean wide() {
        return middle.getWidth() <= 0 || middle.getWidth() >= Theme.current().scaled(1120);
    }

    /** Null = the lower part is closed or has nothing in it. */
    TwoSides pair() {
        return split.open() && side.shown() != null ? side.pair() : null;
    }

    void openBelow(boolean on) {
        ui.uiPrefs.set(KEY + "low", on ? "on" : "off");
        fill();
    }

    private boolean wantsBelow() {
        return !"off".equals(ui.uiPrefs.get(KEY + "low"));
    }

    private void mouse() {
        table.table.addMouseListener(new MouseAdapter() {
            @Override
            public void mousePressed(MouseEvent e) {
                popup(e);
            }

            @Override
            public void mouseReleased(MouseEvent e) {
                popup(e);
            }

            private void popup(MouseEvent e) {
                int r = table.table.rowAtPoint(e.getPoint());
                if (!e.isPopupTrigger() || r < 0) {
                    return;
                }
                if (!table.table.isRowSelected(r)) {
                    table.table.changeSelection(r, 1, false, false);
                }
                Ui.runSafe(table.table, () -> menu(marked()).menu().show(table.table, e.getX(), e.getY()));
            }
        });
        Ui.onDoubleClick(table.table, this::openPicked);
        Ui.key(table.table, "ENTER", this::openPicked);
        Ui.key(table.table, "F2", this::editPicked);
        Ui.key(table.table, "DELETE", this::removePicked);
    }

    ClusterMenu menu(List<Engine.BugRow> of) {
        ClusterMenu m = ClusterMenu.popup();
        if (of.isEmpty()) {
            return m;
        }
        Engine.BugRow b = of.get(0);
        boolean one = of.size() == 1;
        m.head(one ? b.bug().type().label : of.size() + " lỗi", one ? b.group().method() + " " + Text.shortPath(b.group().shownPath(), 54) : "đang bôi");
        m.cluster(Theme.Cluster.VIEW);
        if (one) {
            m.item("Mở API", Icons::api, "Enter", this::openPicked);
            m.item("Chỉ xem lỗi của API này", Icons::search, () -> showFor(b.group()));
        }
        m.cluster(Theme.Cluster.ARRANGE);
        if (one) {
            m.item("Sửa...", Icons::edit, "F2", this::editPicked);
        }
        ClusterMenu s = m.sub("Tình trạng", Icons::check);
        for (BugMark.Status x : BugMark.Status.values()) {
            s.pick(x.label, x.open() ? null : "không tính là đang mở", of.stream().allMatch(r -> r.bug().status() == x), () -> setStatus(x));
        }
        m.cluster(Theme.Cluster.DANGER);
        m.item(one ? "Xóa dấu lỗi" : "Xóa " + of.size() + " dấu lỗi", Icons::trash, "Delete", this::removePicked);
        return m;
    }

    // ------------------------------------------------------------------ what is shown
    /** V_11.6: from a "Lỗi" chip: only the bugs of that API, also the ones that are done when none is open; null = of every API. */
    void showFor(ApiGroup g) {
        only = g;
        if (g != null) {
            search.setText("");
            level = null;
            kind = null;
            status = g.openBugCount() > 0 ? null : ANY;
        }
        reload();
    }

    void refreshIfVisible() {
        if (stale && ui.isShowing(panel)) {
            reload();
        }
    }

    void reload() {
        stale = false;
        rows = engine.bugRows();
        if (only != null && rows.stream().noneMatch(r -> r.group() == only)) {
            only = null;                                   // its last mark was taken away: no empty page for ever
        }
        fill();
    }

    /** A bug was marked, changed or taken away here. */
    void changed() {
        reload();
        ui.tick(true);
    }

    private static final Comparator<Engine.BugRow> WORST = Comparator.comparing((Engine.BugRow r) -> !r.bug().status().open())
            .thenComparing(r -> r.bug().severity()).thenComparing(Comparator.comparingLong((Engine.BugRow r) -> r.bug().atMs()).reversed());

    private boolean inStatus(BugMark b) {
        return status == ANY || (status == null ? b.status().open() : b.status() == status);
    }

    private static boolean says(Engine.BugRow r, String q) {
        return q.isEmpty() || Text.fold(r.group().path() + " " + r.group().shownPath() + " " + r.bug().note() + " " + r.bug().role() + " " + r.group().branch()
                + " " + r.bug().type().label + " " + r.bug().by()).contains(q);
    }

    void fill() {
        typing.stop();
        String q = Text.fold(Text.nz(search.getText()).trim());
        Predicate<Engine.BugRow> of = r -> only == null || r.group() == only;
        List<Engine.BugRow> here = rows.stream().filter(of).filter(r -> inStatus(r.bug()) && (kind == null || r.bug().type() == kind)).toList();
        all.set("Tất cả", String.valueOf(here.size()), level == null);
        for (BugMark.Severity s : BugMark.Severity.values()) {
            long n = here.stream().filter(r -> r.bug().severity() == s).count();
            levels.get(s).set(s.label, String.valueOf(n), level == s);
            bar.want(levels.get(s), n > 0 || level == s);
        }
        api.set(only == null ? "" : Text.apiLabel(only.gid()), "", true);
        bar.want(api, only != null);
        state.setText(status == null ? "Đang mở" : status == ANY ? "Tất cả" : ((BugMark.Status) status).label);
        type.setText(kind == null ? "Mọi loại" : kind.label);
        bar.want(state, status != null || rows.stream().anyMatch(r -> !r.bug().status().open()));
        bar.want(type, kind != null || rows.stream().map(r -> r.bug().type()).distinct().limit(2).count() > 1);
        boolean wide = wide();
        List<Column> cs = new ArrayList<>(List.of(new Column("Mức", 116, 90, 150), new Column("Lỗi", 380, 160, 0), new Column("API", 56, 48, 90),
                new Column("Method", 84, 70, 110), new Column("Đường dẫn", wide ? 270 : 220, 120, 0), new Column("Vai trò", 110, 70, 190), new Column("Tình trạng", 130, 110, 170)));
        if (wide) {
            cs.add(new Column("Người", 90, 60, 150));
            cs.add(new Column("Lúc", 120, 90, 150));
        }
        table.columns(cs);
        lines.clear();
        List<Line> out = new ArrayList<>();
        here.stream().filter(r -> (level == null || r.bug().severity() == level) && says(r, q)).sorted(WORST).forEach(r -> {
            lines.put(id(r), r);
            out.add(line(r, wide));
        });
        table.show(out);
        blank(out.isEmpty());
        boolean low = !out.isEmpty() && wantsBelow();
        split.filled(!out.isEmpty());
        if (split.on() != low) {
            split.open(low);
        }
        below.look(low ? BarButton.Look.TINT : BarButton.Look.PLAIN, t -> t.accent);
        picked();
    }

    private static String id(Engine.BugRow r) {
        return r.group().gid() + ":" + r.bug().id();
    }

    private static Line line(Engine.BugRow r, boolean wide) {
        BugMark b = r.bug();
        ApiGroup g = r.group();
        String first = b.note().lines().map(String::strip).filter(s -> !s.isEmpty()).findFirst().orElse("");
        List<Cell> c = new ArrayList<>();
        c.add(Cell.chip(b.severity().label, t -> tone(t, b.severity()), null).by(b.severity().ordinal()));
        c.add(first.isEmpty() ? Cell.of(b.type().label) : new Cell(first, null, GroupTable.Look.PLAIN, b.type().label, null, b.type().label + "\n" + b.note()));
        c.add(Cell.api(g.gid()));
        c.add(Cell.method(g.method()));
        c.add(Cell.path(g.shownPath()));
        c.add(Cell.of(b.role()));
        c.add(Cell.chip(b.status().label, t -> tone(t, b.status()), null).by(b.status().ordinal()));
        if (wide) {
            c.add(Cell.of(b.by()));
            c.add(Cell.in(CarryDialogs.when(b.atMs()), t -> t.neutral).by(-b.atMs()));
        }
        return new Line(id(r), "", c, null, t -> b.status().open() ? tone(t, b.severity()) : tone(t, b.status()));
    }

    // ------------------------------------------------------------------ filters
    void level(BugMark.Severity s) {
        level = s;
        fill();
    }

    void status(Object s) {
        status = s;
        fill();
    }

    void everyStatus() {
        status(ANY);
    }

    void kind(BugMark.Type t) {
        kind = t;
        fill();
    }

    private long count(Predicate<BugMark> of) {
        return rows.stream().filter(r -> only == null || r.group() == only).map(Engine.BugRow::bug).filter(of).count();
    }

    private JPopupMenu stateMenu() {
        ClusterMenu m = ClusterMenu.popup();
        m.pick("Đang mở", count(b -> b.status().open()) + " lỗi", status == null, () -> status(null));
        m.pick("Tất cả", count(b -> true) + " lỗi", status == ANY, this::everyStatus);
        m.cluster(Theme.Cluster.VIEW);
        for (BugMark.Status s : BugMark.Status.values()) {
            long n = count(b -> b.status() == s);
            if (n > 0) {
                m.pick(s.label, n + " lỗi", status == s, () -> status(s));
            }
        }
        return m.menu();
    }

    private JPopupMenu typeMenu() {
        ClusterMenu m = ClusterMenu.popup();
        m.pick("Mọi loại", count(this::inStatus) + " lỗi", kind == null, () -> kind(null));
        for (BugMark.Type t : BugMark.Type.values()) {
            long n = count(b -> b.type() == t && inStatus(b));
            if (n > 0 || kind == t) {
                m.pick(t.label, n + " lỗi", kind == t, () -> kind(t));
            }
        }
        return m.menu();
    }

    void clear() {
        only = null;
        level = null;
        kind = null;
        status = null;
        search.setText("");
        fill();
    }

    private void blank(boolean none) {
        cards.show(middle, none ? "empty" : "table");
        bar.want(below, !none);
        if (!none) {
            return;
        }
        long open = rows.stream().filter(r -> r.bug().status().open()).count();
        if (rows.isEmpty()) {
            empty.setMessage("Chưa đánh dấu lỗi nào", "Thấy API nào sai thì bấm chuột phải vào nó ở Thu thập hoặc Ma trận, chọn Đánh dấu lỗi.");
            act("Đánh dấu lỗi...", this::markNew);
        } else if (open == 0 && status == null) {
            empty.setMessage("Không còn lỗi nào đang mở", rows.size() + " lỗi đã sửa hoặc bỏ qua.");
            act("Xem " + rows.size() + " lỗi đó", () -> {
                clear();
                everyStatus();
            });
        } else {
            empty.setMessage("Không có lỗi nào khớp", "Đang có " + rows.size() + " lỗi, " + open + " lỗi đang mở.");
            act("Bỏ lọc", this::clear);
        }
    }

    private void act(String text, Runnable run) {
        emptyMain.setText(text);
        emptyRun = run;
    }

    // ------------------------------------------------------------------ what is picked
    /** Also from another page: the bug is shown whatever the filters say. */
    void pick(ApiGroup g, String bug) {
        String id = g.gid() + ":" + bug;
        if (!lines.containsKey(id)) {
            clear();
            everyStatus();
        }
        table.pick(id);
    }

    List<Engine.BugRow> marked() {
        return table.pickedIds().stream().map(lines::get).filter(java.util.Objects::nonNull).toList();
    }

    private Engine.BugRow current() {
        Engine.BugRow r = lines.get(Text.nz(table.current()));
        List<Engine.BugRow> l = marked();
        return r != null && l.contains(r) ? r : l.isEmpty() ? null : l.get(0);
    }

    private void picked() {
        if (side != null && split != null && split.on()) {
            Engine.BugRow r = current();
            if (r != null) {
                side.show(r);
            }
        }
    }

    private void openPicked() {
        Engine.BugRow r = current();
        if (r != null) {
            ui.jumpToGroup(r.group());
        }
    }

    private void editPicked() {
        Engine.BugRow r = current();
        if (r != null) {
            BugForm.edit(ui, r.group(), r.bug());
        }
    }

    private void markNew() {
        List<ApiGroup> on = ui.treeTab.tree.selectedGroups();
        ApiChoose.open(ui, "Đánh dấu lỗi ở API nào", "Lỗi nào cũng gắn với một API, để lúc báo cáo có request và response làm bằng chứng.", "Đánh dấu lỗi API này",
                only != null ? only : on.size() == 1 ? on.get(0) : null, g -> BugForm.mark(ui, g, null, "", ""));
    }

    /** All that are picked, taken back in one go. */
    void setStatus(BugMark.Status s) {
        List<Engine.BugRow> of = marked().stream().filter(r -> r.bug().status() != s).toList();
        if (of.isEmpty()) {
            return;
        }
        of.forEach(r -> engine.putBug(r.group(), with(r.bug(), s)));
        changed();
        ui.toastPane.showUndoToast(of.size() == 1 ? "Lỗi ở " + Text.apiLabel(of.get(0).group().gid()) + ": " + s.label.toLowerCase(Locale.ROOT)
                : of.size() + " lỗi: " + s.label.toLowerCase(Locale.ROOT), "Hoàn tác", () -> back(of));
    }

    private static BugMark with(BugMark b, BugMark.Status s) {
        return b.with(b.type(), b.severity(), s, b.role(), b.note());
    }

    void removePicked() {
        List<Engine.BugRow> of = marked();
        if (of.isEmpty()) {
            return;
        }
        of.forEach(r -> engine.removeBug(r.group(), r.bug().id()));
        engine.log("Xóa " + of.size() + " dấu lỗi", of.get(0).group().gid());
        changed();
        ui.toastPane.showUndoToast("Đã xóa " + (of.size() == 1 ? "dấu lỗi ở " + Text.apiLabel(of.get(0).group().gid()) : of.size() + " dấu lỗi"), "Hoàn tác", () -> back(of));
    }

    private void back(List<Engine.BugRow> of) {
        of.forEach(r -> engine.putBug(r.group(), r.bug()));
        changed();
        ui.flash("Đã hoàn tác");
    }

    // ------------------------------------------------------------------ files
    private void exportItems(ClusterMenu m) {
        m.cluster(Theme.Cluster.PUSH);
        m.item("Xuất Excel (.xlsx)...", Icons::excel, this::exportExcel);
        m.item("Xuất JSON...", Icons::save, "cho server quản lý lỗi", this::exportJson);
    }

    void exportExcel() {
        ui.exportPage.export(themythofcrawl.export.ExportSpec.BUGS);
    }

    void exportJson() {
        File f = ui.save("JCrawl_loi.json", "JSON", "json");
        if (f != null) {
            ui.put(f, () -> engine.bugsJson().getBytes(StandardCharsets.UTF_8), "danh sách lỗi ra " + f.getName());
        }
    }
}
