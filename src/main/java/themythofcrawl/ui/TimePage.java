package themythofcrawl.ui;

import java.awt.BorderLayout;
import java.awt.CardLayout;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.awt.GridBagLayout;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.SortedMap;

import javax.swing.BorderFactory;
import javax.swing.JButton;
import javax.swing.JPanel;
import javax.swing.JPopupMenu;
import javax.swing.JScrollPane;
import javax.swing.Timer;

import themythofcrawl.app.Engine;
import themythofcrawl.core.ApiLook;
import themythofcrawl.core.Audit;
import themythofcrawl.core.AuditLevel;
import themythofcrawl.core.Hierarchy;
import themythofcrawl.core.Text;
import themythofcrawl.core.TimeLog;
import themythofcrawl.core.WorkScope;
import themythofcrawl.model.ApiGroup;
import themythofcrawl.model.RoleResult;
import themythofcrawl.ui.GroupTable.Cell;
import themythofcrawl.ui.GroupTable.Column;
import themythofcrawl.ui.GroupTable.Line;
import themythofcrawl.ui.kit.BarButton;
import themythofcrawl.ui.kit.EmptyState;
import themythofcrawl.ui.kit.OneRow;
import themythofcrawl.ui.kit.SearchField;
import themythofcrawl.ui.theme.Theme;

/**
 * V_16.21 Thu thập > Theo thời gian: every API as a log, the last one found on top, under the branch it was found in. A branch without
 * an API takes no room, and what is picked here is what "Gửi" and "Thao tác" are about. EDT.
 */
final class TimePage {
    private static final DateTimeFormatter CLOCK = DateTimeFormatter.ofPattern("HH:mm:ss"), DAY = DateTimeFormatter.ofPattern("dd/MM"),
            LONG_AGO = DateTimeFormatter.ofPattern("dd/MM/yyyy");

    final JPanel panel = new JPanel(new BorderLayout());
    final PageRow bar;
    final OneRow filters = new OneRow(Theme.BAR_PAGE);
    final SearchField search = new SearchField("Tìm số API, path, host", 22);
    final BarButton day = new BarButton("Mọi ngày").glyph(Icons::clock);
    final ApiChips chips = new ApiChips(this::fill);
    final GroupTable table = new GroupTable("API theo thời gian", this::picked).free().heads(this::head).grey(this::faint);
    final EmptyState empty = new EmptyState(t -> Icons.clock(t.muted, 28), " ", " ");
    final JButton emptyMain = Ui.tall(Ui.solidPrimary("Bỏ lọc", null, () -> this.emptyRun.run()));
    boolean stale = true;

    private final MainPanel ui;
    private final Engine engine;
    private final CardLayout cards = new CardLayout();
    private final JPanel middle = new JPanel(cards);
    private final Timer typing = new Timer(140, e -> fill());
    private final Map<String, TimeLog.Run> runs = new HashMap<>();
    private final Map<String, ApiGroup> lines = new HashMap<>();
    private Runnable emptyRun = () -> { };
    private List<ApiGroup> all = List.of();
    private LocalDate only;
    private WorkScope work;
    private long nextOk;

    TimePage(MainPanel ui) {
        this.ui = ui;
        this.engine = ui.engine;
        typing.setRepeats(false);
        bar = new PageRow(ui, () -> ui.send(pickedApis()), "Gửi tới site các API đang chọn, bằng mọi vai trò đang bật", this::menu);
        BarButton open = PageRow.tool(Icons::chevronsDown, "Mở hết", "mở mọi nhóm", () -> table.foldAll(false));
        BarButton close = PageRow.tool(Icons::chevronsUp, "Thu hết", "thu gọn mọi nhóm", () -> table.foldAll(true));
        BarButton export = new BarButton("Xuất").glyph(Icons::export).opens(() -> {
            ClusterMenu m = ClusterMenu.popup();
            exportItems(m);
            return m.menu();
        });
        export.setToolTipText("Xuất Excel, báo cáo hoặc ma trận");
        bar.row.left(open, close).right(export, bar.send, bar.more).fold("export", export).fold("open", open, close);

        search.setToolTipText("Tìm số API, đường dẫn, nhánh, STT, nhãn (Ctrl+F)");
        search.setPreferredSize(new Dimension(Theme.current().scaled(230), Theme.current().scaled(Theme.CONTROL)));
        search.onChange(q -> typing.restart());
        Ui.key(search, "DOWN", () -> table.table.requestFocusInWindow());
        Ui.key(search, "ESCAPE", () -> search.setText(""));
        day.setToolTipText("Xem API bắt được trong một ngày");
        day.opens(this::dayMenu);
        filters.left(search, day);
        chips.put(filters);

        JPanel north = new JPanel(new BorderLayout());
        north.setOpaque(false);
        north.add(bar.panel, BorderLayout.NORTH);
        north.add(ListPage.framed(filters, t -> t.surface), BorderLayout.SOUTH);
        panel.add(north, BorderLayout.NORTH);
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
        panel.add(middle, BorderLayout.CENTER);
        mouse();
        fill();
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
                if (!table.head(r) && !table.table.isRowSelected(r)) {
                    table.table.changeSelection(r, 1, false, false);
                }
                Ui.runSafe(table.table, () -> {
                    ClusterMenu m = table.head(r) ? runMenu(runAt(r)) : ApiMenus.forApis(ui, pickedApis(),
                            new ApiMenus.At(table.table, e.getX(), e.getY(), List.of(), this::again));
                    m.menu().show(table.table, e.getX(), e.getY());
                });
            }

            private void again() {
                stale = true;
            }
        });
        Ui.onDoubleClick(table.table, this::open);
        Ui.key(table.table, "ENTER", this::open);
        Ui.key(table.table, "ESCAPE", () -> table.table.clearSelection());
        Ui.key(table.table, "ctrl shift C", () -> ui.copy(pickedApis()));
    }

    /** The API of the row that leads, in the API table, where its roles, request and response are. */
    private void open() {
        ApiGroup g = lines.get(Text.nz(table.current()));
        if (g != null) {
            ui.jumpToGroup(g);
        }
    }

    // ------------------------------------------------------------------ what is shown
    /** Worked out when shown and something changed; a big project is spaced out by its own cost. */
    void refreshIfVisible() {
        if (!stale || !ui.isShowing(panel) || !table.table.isShowing() && !middle.isShowing() || System.currentTimeMillis() < nextOk) {
            return;
        }
        reload();
    }

    void reload() {
        stale = false;
        long t0 = System.nanoTime();
        all = engine.groups();
        if (only != null && !TimeLog.days(all, zone()).containsKey(only)) {       // that day has nothing any more: not an empty page for ever
            only = null;
        }
        fill();
        nextOk = System.currentTimeMillis() + Math.min(5000, (System.nanoTime() - t0) / 1_000_000 * 8);
    }

    private static ZoneId zone() {
        return ZoneId.systemDefault();
    }

    void fill() {
        typing.stop();
        String q = Text.nz(search.getText()).trim().toLowerCase(Locale.ROOT);
        List<ApiGroup> ofDay = only == null ? all : all.stream().filter(g -> only.equals(TimeLog.day(g.createdMillis(), zone()))).toList();
        day.setText(only == null ? "Mọi ngày" : name(only));
        filters.want(day, only != null || all.stream().map(g -> TimeLog.day(g.createdMillis(), zone())).distinct().limit(2).count() > 1);
        chips.show(filters, ofDay);
        List<ApiGroup> gs = ofDay.stream().filter(g -> chips.lets(g) && (q.isEmpty() || GroupTableModel.matchesText(engine, g, q))).toList();
        boolean hosts = gs.stream().map(g -> g.service().hostLabel()).distinct().limit(2).count() > 1;
        List<Column> cs = new ArrayList<>(List.of(new Column("Giờ", 92, 78, 120), new Column("API", 56, 48, 90), new Column("Method", 84, 70, 110)));
        if (hosts) {
            cs.add(new Column("Host", 170, 90, 320));
        }
        cs.add(new Column("Đường dẫn", 420, 160, 0));
        cs.add(new Column("Mã", 58, 48, 80));
        cs.add(new Column("Đánh giá", 220, 120, 340));
        table.columns(cs);
        runs.clear();
        lines.clear();
        List<Line> out = new ArrayList<>(gs.size());
        for (TimeLog.Run r : TimeLog.runs(gs, zone())) {
            runs.put(r.id(), r);
            for (ApiGroup g : r.apis()) {
                lines.put(id(g), g);
                out.add(line(r, g, hosts));
            }
        }
        table.show(out);
        blank(out.isEmpty());
    }

    private static String id(ApiGroup g) {
        return String.valueOf(g.gid());
    }

    private Line line(TimeLog.Run r, ApiGroup g, boolean hosts) {
        List<Cell> c = new ArrayList<>();
        c.add(Cell.of(g.createdMillis() > 0 ? CLOCK.format(at(g.createdMillis())) : Text.nz(g.created())).by(g.createdMillis()));
        c.add(Cell.of(id(g)).by(g.gid()));
        c.add(Cell.method(g.method()));
        if (hosts) {
            c.add(Cell.in(g.service().hostLabel(), t -> t.neutral));
        }
        c.add(Cell.path(g.shownPath()));
        Integer st = g.origStatus();
        c.add(st == null ? Cell.of("") : Cell.in(String.valueOf(st), st >= 200 && st < 300 ? t -> t.success : st < 400 ? t -> t.info : t -> t.danger).by(st));
        c.add(Cell.chip(ApiLook.words(g), t -> Audit.level(g) == AuditLevel.NONE ? t.neutral : t.audit(Audit.level(g)), roles(g)));
        return new Line(id(g), r.id(), c, null, t -> tone(t, r.branch()));
    }

    /** One line for each role, as the tooltip of what is said about the API. */
    private static String roles(ApiGroup g) {
        StringBuilder sb = new StringBuilder(Text.apiLabel(g.gid())).append(' ').append(g.method()).append(' ').append(Text.shortPath(g.path(), 70));
        int n = 0;
        for (RoleResult r : g.results()) {
            if (n++ == 14) {
                sb.append("\nvà ").append(g.results().size() - 14).append(" vai trò nữa");
                break;
            }
            sb.append('\n').append(ApiLook.roleWords(g, r));
        }
        return sb.toString();
    }

    private static LocalDateTime at(long ms) {
        return LocalDateTime.ofInstant(Instant.ofEpochMilli(ms), zone());
    }

    private static String name(LocalDate d) {
        LocalDate today = LocalDate.now();
        return d.equals(today) ? "Hôm nay" : d.equals(today.minusDays(1)) ? "Hôm qua" : (d.getYear() == today.getYear() ? DAY : LONG_AGO).format(d);
    }

    // ------------------------------------------------------------------ the branch rows
    private Theme.Token tone(Theme t, String branch) {
        Theme.Token k = ui.treeTab.tree.look() == null ? null : ui.treeTab.tree.look().tokenOf(t, branch);
        return k == null ? t.slate : k;
    }

    private GroupTable.Group head(String id) {
        TimeLog.Run r = runs.get(id);
        if (r == null) {
            return null;
        }
        Theme t = Theme.current();
        List<String> parts = Hierarchy.split(r.branch());
        String above = parts.size() < 2 ? "" : String.join(" > ", parts.subList(0, parts.size() - 1)) + " > ";
        LocalDate d = r.day(zone());
        String when = d == null ? "Không rõ ngày" : (d.equals(LocalDate.now()) ? "" : name(d) + " ") + CLOCK.format(at(r.to()));
        long look = r.apis().stream().filter(ApiLook.LOOK::is).count();
        Theme.Token k = tone(t, r.branch());
        return new GroupTable.Group(above, parts.isEmpty() ? r.branch() : parts.get(parts.size() - 1), when + ", " + r.apis().size() + " API",
                look == 0 ? "" : look + " cần xem", k, size -> Icons.nodeIcon(engine.nodeTypeOf(Hierarchy.normalize(r.branch())), t, size, k),
                work != null && !work.contains(r.branch()));
    }

    /** Like in the tree: while something is picked, the other branches step back. What came just now or is being sent does not. */
    boolean faint(String id) {
        ApiGroup g = work == null ? null : lines.get(id);
        return g != null && !work.contains(g.branch()) && !BranchColorPainter.lively(g);
    }

    TimeLog.Run runAt(int row) {
        return runs.get(Text.nz(table.groupAt(row)));
    }

    ClusterMenu runMenu(TimeLog.Run r) {
        ClusterMenu m = ClusterMenu.popup();
        String b = r.branch();
        List<ApiGroup> gs = r.apis();
        m.head(Hierarchy.leaf(b), ClusterMenu.shortPath(b, 54), gs.size() + " API trong lượt này").full(b);
        m.cluster(Theme.Cluster.SEND);
        m.item("Gửi " + gs.size() + " API này bằng mọi vai trò", Icons::send, () -> ui.send(gs));
        m.cluster(Theme.Cluster.VIEW);
        m.item("Chọn " + gs.size() + " API này", Icons::check, () -> pick(gs));
        m.item("Xem nhánh trong cây", Icons::branch, () -> {
            ui.selectTab(ui.treeTab.panel);
            ui.treeTab.tree.selectBranchPath(b);
        });
        m.item(table.folded(r.id()) ? "Mở nhóm này" : "Thu gọn nhóm này", Icons::chevronsUp, () -> table.fold(r.id()));
        m.cluster(Theme.Cluster.ARRANGE);
        m.item("Đặt làm nhánh đích", Icons::folder, () -> ui.setDestination(b));
        return m;
    }

    // ------------------------------------------------------------------ what is picked
    void pick(List<ApiGroup> gs) {
        table.table.clearSelection();
        List<String> ids = gs.stream().map(TimePage::id).toList();
        if (!ids.isEmpty()) {
            table.pick(ids.get(0));
            table.pickAll(ids);
        }
        table.table.requestFocusInWindow();
    }

    /** From the top down. */
    List<ApiGroup> pickedApis() {
        return table.pickedIds().stream().map(lines::get).filter(java.util.Objects::nonNull).toList();
    }

    private void picked() {
        if (bar == null) {
            return;
        }
        ui.useSource(table.table);
        List<ApiGroup> gs = pickedApis();
        bar.count(gs.size());
        boolean on = WorkScope.Mode.of(engine.config().treeWorkMode) != WorkScope.Mode.NONE;
        work = on && !gs.isEmpty() ? WorkScope.of(gs.stream().map(ApiGroup::branch).distinct().toList()) : null;
        table.table.repaint();
        ui.syncPicked();
    }

    // ------------------------------------------------------------------ days
    void only(LocalDate d) {
        only = d;
        fill();
    }

    LocalDate only() {
        return only;
    }

    /** The last days that have something; the older ones from a month. */
    private JPopupMenu dayMenu() {
        SortedMap<LocalDate, Integer> days = TimeLog.days(all, zone());
        ClusterMenu m = ClusterMenu.popup();
        m.pick("Mọi ngày", all.size() + " API", only == null, () -> only(null));
        Map<LocalDate, Integer> last = new LinkedHashMap<>();
        days.entrySet().stream().limit(9).forEach(e -> last.put(e.getKey(), e.getValue()));
        last.forEach((d, n) -> m.pick(name(d), n + " API", d.equals(only), () -> only(d)));
        if (days.size() > last.size()) {
            m.item("Ngày khác...", Icons::clock, () -> DayPicker.among(day, only, LocalDate.now(), days.keySet(), this::only));
        }
        return m.menu();
    }

    // ------------------------------------------------------------------ nothing to show
    private void blank(boolean none) {
        cards.show(middle, none ? "empty" : "table");
        if (!none) {
            return;
        }
        boolean filtered = !all.isEmpty();
        if (filtered) {
            empty.setMessage("Không có API nào khớp", "Đang lọc: " + String.join(", ", filtersOn()) + ".");
            act("Bỏ lọc", this::clear);
        } else if (!engine.config().captureEnabled) {
            empty.setMessage("Chưa bắt API nào", "Bật bắt rồi duyệt web trong trình duyệt của Burp. API vừa bắt nằm ở đầu trang này.");
            act("Bật bắt request", () -> ui.update(c -> c.captureEnabled = true));
        } else {
            empty.setMessage("Đang bắt, chưa có API nào", "Duyệt web trong trình duyệt của Burp. Nếu vẫn trống, xem host đã nằm trong Target > Scope chưa.");
            act("Chọn nhánh đích...", ui::pickDestination);
        }
    }

    private List<String> filtersOn() {
        List<String> on = new ArrayList<>();
        if (chips.on() != null) {
            on.add(chips.on().label);
        }
        if (only != null) {
            on.add(name(only));
        }
        if (!Text.blank(search.getText())) {
            on.add("chữ \"" + Text.cut(search.getText().trim(), 40) + "\"");
        }
        return on;
    }

    private void act(String text, Runnable run) {
        emptyMain.setText(text);
        emptyRun = run;
    }

    /** Everything is shown again. */
    void clear() {
        search.setText("");
        only = null;
        chips.choose(null);
    }

    // ------------------------------------------------------------------ menus
    /** "Thao tác": what can be done with what is picked, then what is about the whole page. */
    JPopupMenu menu() {
        ui.useSource(table.table);
        List<ApiGroup> gs = pickedApis();
        ClusterMenu m = gs.isEmpty() ? ClusterMenu.popup() : ApiMenus.forApis(ui, gs, new ApiMenus.At(bar.more, 16, 16, List.of(), () -> stale = true));
        if (bar.row.folded("export")) {
            exportItems(m.cluster(Theme.Cluster.PUSH).sub("Xuất", Icons::export));
        }
        m.cluster(Theme.Cluster.VIEW);
        ClusterMenu page = m.sub("Cả trang", Icons::clock);
        page.item("Mở hết", Icons::chevronsDown, () -> table.foldAll(false));
        page.item("Thu hết", Icons::chevronsUp, () -> table.foldAll(true));
        page.item("Chép báo cáo dạng chữ", Icons::document, all.size() + " API", this::copyReport);
        page.cluster(Theme.Cluster.ROLE);
        ActionMenus.general(page, panel, engine, gs.isEmpty() ? null : gs.get(0), () -> stale = true);
        page.cluster(Theme.Cluster.MINOR);
        page.item("Hướng dẫn chọn nhiều...", Icons::info, () -> Ui.popover(bar.more, "Chọn nhiều", Help.SELECT));
        return m.menu();
    }

    private void copyReport() {
        List<themythofcrawl.model.Branch> branches = engine.branches();
        List<ApiGroup> gs = engine.groups();
        ui.background("report-text", () -> themythofcrawl.export.Reports.history(branches, gs), s -> {
            Ui.copyToClipboard(s);
            ui.flash("Đã chép báo cáo của " + gs.size() + " API");
        });
    }

    void exportItems(ClusterMenu m) {
        m.cluster(Theme.Cluster.PUSH);
        m.item("Xuất Excel (.xlsx)...", Icons::excel, ui::exportExcel);
        m.item("Xuất báo cáo (.txt, .md)...", Icons::document, ui::exportHistory);
        m.item("Xuất ma trận vai trò (.json)...", Icons::codeBraces, ui::exportMatrix);
    }
}
