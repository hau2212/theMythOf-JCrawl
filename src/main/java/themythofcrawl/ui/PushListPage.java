package themythofcrawl.ui;

import java.awt.BorderLayout;
import java.awt.CardLayout;
import java.awt.Component;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.awt.GridBagLayout;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import java.util.function.Function;

import javax.swing.BorderFactory;
import javax.swing.JButton;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JPopupMenu;
import javax.swing.JScrollPane;
import javax.swing.JSplitPane;
import javax.swing.SwingUtilities;
import javax.swing.Timer;

import themythofcrawl.core.PushList;
import themythofcrawl.core.Text;
import themythofcrawl.export.ExportSpec;
import themythofcrawl.model.ApiGroup;
import themythofcrawl.server.ElasticPush;
import themythofcrawl.ui.TickTable.Cell;
import themythofcrawl.ui.kit.BarButton;
import themythofcrawl.ui.kit.EmptyState;
import themythofcrawl.ui.kit.OneRow;
import themythofcrawl.ui.kit.SegmentedToggle;
import themythofcrawl.ui.theme.Theme;

/**
 * V_15.12 Dự án > Đẩy lên server > "Danh sách đẩy": exchanges picked from Burp history (right-click "Thêm vào Danh sách đẩy"), gathered over
 * time, edited here (order, note, remove, duplicates) and only then pushed to the server or written to a file for Logger++. Nothing is ever sent
 * again to the tested web site. The list lives in the workspace ({@value #FILE}), written off the EDT.
 * <p>V_16.15: the ticks say what is pushed, picking a row only shows it.
 * <p>V_16.21: first the way, then one button; every line says what the round already has of it.
 */
final class PushListPage {
    static final String FILE = "push-list.json";
    private static final String KEY = "tmoc.push.";
    private static final DateTimeFormatter SHOW = DateTimeFormatter.ofPattern("dd/MM HH:mm:ss");
    private static final DateTimeFormatter PUSHED = DateTimeFormatter.ofPattern("dd/MM HH:mm");
    private static final String[] COLS = {"Dòng", "STT", "Method", "Đường dẫn", "Mã", "Độ dài", "Giờ", "Tình trạng", "Ghi chú"};
    private static final int STATE = 7, NOTE = 8;

    /** What was found out about one request, off the EDT. */
    private record Known(PushLook.Kind kind, int gid, String number) {
    }

    final JPanel panel = new JPanel(new BorderLayout());
    final OneRow bar = new OneRow(Theme.BAR_PAGE);
    final SegmentedToggle way = PushForm.ways();
    /** Where it goes that way, or what is missing for it. */
    final JLabel says = new JLabel();
    final BarButton more = new BarButton("Thao tác");
    final BarButton below = BarButton.icon(Icons::sidebar, "Khung request, response");
    /** The one main button of the page: pushes, writes the file, or connects first. */
    final BarButton push = new BarButton("Đẩy lên server").look(BarButton.Look.SOLID, t -> t.accent);
    final BarButton take = new BarButton("Bỏ khỏi danh sách").glyph(Icons::trash);
    final TickTable<Long> table = new TickTable<>("Danh sách đẩy", COLS, new int[] {46, 62, 74, 400, 44, 76, 116, 220, 200}, () -> flipped());
    final EmptyState empty = new EmptyState(t -> Icons.upload(t.muted, 28), "Danh sách đẩy đang trống", "Trong Burp, bấm chuột phải vào request, chọn Extensions > "
            + Text.EXT_NAME + " > Thêm vào Danh sách đẩy");
    final OneRow foot = new OneRow(Theme.BAR_STATUS);
    final JLabel count = Ui.muted(" ");
    final JLabel which = Ui.bold(" "), about = Ui.muted(" ");
    private final MainPanel ui;
    private final PushList list;
    private final UiHost.Viewer reqView;
    private final UiHost.Viewer respView;
    private final SideSplit split;
    private final CardLayout cards = new CardLayout();
    private final JPanel middle = new JPanel(cards);
    private final Timer saveLater;
    private final Timer lookLater;
    private List<PushList.Item> rows = List.of();
    private final Map<Long, Known> known = new ConcurrentHashMap<>();
    /** What a request and its response are never changes: read once. */
    private final Map<Long, String> prints = new ConcurrentHashMap<>();
    private int looks;
    private long shown = -1;
    private boolean filling;
    private boolean loaded;
    /** Whose list this is; null = the workspace is only in memory. */
    private Path home;
    /** The list as the file has it, or is about to have it; null = the file is older than the list. */
    private List<PushList.Item> onDisk = List.of();
    private int loads;
    private final ThreadPoolExecutor disk = new ThreadPoolExecutor(1, 1, 20, TimeUnit.SECONDS, new LinkedBlockingQueue<>(), r -> {
        Thread t = new Thread(r, "JCrawl-push-list");
        t.setDaemon(true);
        return t;
    });

    PushListPage(MainPanel ui, PushList list) {
        this.ui = ui;
        this.list = list;
        reqView = ui.host.requestViewer(false);
        respView = ui.host.responseViewer();
        bars();
        panel.add(ListPage.framed(bar, t -> t.surface), BorderLayout.NORTH);
        table.types(NOTE, (id, words) -> list.setNote(id, words)).page(this::showPicked);
        table.table.getColumnModel().getColumn(NOTE + 1).setMaxWidth(Integer.MAX_VALUE);
        Ui.key(table.table, "DELETE", this::removePicked);
        Ui.key(table.table, "alt UP", () -> move(-1));
        Ui.key(table.table, "alt DOWN", () -> move(1));
        Ui.onPopup(table.table, e -> {
            int r = table.table.rowAtPoint(e.getPoint());
            if (r >= 0 && !table.table.isRowSelected(r)) {
                table.table.setRowSelectionInterval(r, r);
            }
            if (!table.picked().isEmpty()) {
                rowMenu().show(table.table, e.getX(), e.getY());
            }
        });
        JScrollPane s = MainPanel.scroll(table.table);
        s.setBorder(BorderFactory.createEmptyBorder());
        JButton compare = Ui.tall(Ui.solidPrimary("Mở Đối chiếu", null, () -> ui.selectTab(ui.comparePage.panel)));
        compare.setToolTipText("Xem API nào chưa có trên server");
        compare.putClientProperty(Reachable.NOT_LISTED, Boolean.TRUE);
        JPanel stack = new JPanel(new BorderLayout(0, Theme.SPACE_2));
        stack.setOpaque(false);
        stack.add(empty, BorderLayout.CENTER);
        stack.add(Ui.flow(FlowLayout.CENTER, compare), BorderLayout.SOUTH);
        JPanel box = new JPanel(new GridBagLayout());
        box.setOpaque(false);
        box.add(stack);
        middle.add(s, "table");
        middle.add(box, "empty");
        middle.setMinimumSize(new Dimension(0, Theme.current().scaled(120)));
        split = new SideSplit(ui.uiPrefs, KEY, middle, detail(), true);
        panel.add(split.split, BorderLayout.CENTER);
        foot.left(count);
        panel.add(foot, BorderLayout.SOUTH);

        disk.allowCoreThreadTimeOut(true);
        saveLater = new Timer(700, e -> save());
        saveLater.setRepeats(false);
        lookLater = new Timer(120, Ui.safe(e -> look()));
        lookLater.setRepeats(false);
        list.addListener(() -> SwingUtilities.invokeLater(() -> {
            reload();
            if (loaded && !list.items().equals(onDisk)) {
                saveLater.restart();
            }
        }));
        ui.autoPush.addListener(this::serverChanged);
        reload();
        home = here();
        load();
    }

    private void bars() {
        way.setSelectedIndex(PushLook.direct(ui) ? 0 : 1, false);
        way.onChange(i -> {
            PushLook.direct(ui, i == 0);
            say();
        });
        says.setMinimumSize(new Dimension(60, 1));
        more.setToolTipText("Chọn, đổi thứ tự, bỏ trùng, làm trống, xuất ra Excel");
        more.opens(this::menu);
        below.setToolTipText("Mở hoặc đóng khung request, response của dòng đang bôi");
        below.addActionListener(Ui.safe(e -> openBelow(!split.on())));
        JLabel name = new JLabel("Đường đi");
        bar.left(name, way).middle(says).right(more, below).fold("name", name);
        push.addActionListener(Ui.safe(e -> go()));
        take.setToolTipText("Bỏ các dòng đang bôi khỏi danh sách (Delete). Burp history và server giữ nguyên");
        take.addActionListener(Ui.safe(e -> removePicked()));
    }

    private JPanel detail() {
        OneRow top = new OneRow(Theme.BAR_PAGE);
        which.setMinimumSize(new Dimension(60, 1));
        BarButton close = BarButton.icon(ListSide::x, "Đóng khung request, response");
        close.setToolTipText("Đóng khung này. Mở lại bằng nút ở góc phải thanh trên");
        close.addActionListener(Ui.safe(e -> openBelow(false)));
        close.putClientProperty(Reachable.NOT_LISTED, Boolean.TRUE);
        top.middle(which).right(about, close).fold("about", about);
        JSplitPane viewers = new JSplitPane(JSplitPane.HORIZONTAL_SPLIT, reqView.component(), respView.component());
        viewers.setResizeWeight(0.5);
        viewers.setBorder(BorderFactory.createEmptyBorder());
        viewers.setMinimumSize(new Dimension(0, Theme.current().scaled(110)));   // still readable in a low window
        JPanel p = new JPanel(new BorderLayout());
        p.add(ListPage.framed(top, t -> t.surface), BorderLayout.NORTH);
        p.add(viewers, BorderLayout.CENTER);
        return p;
    }

    /** At the right of the row of pages. */
    Component[] tools() {
        return new Component[] {take, push};
    }

    private void openBelow(boolean on) {
        split.open(on);
        showPicked();
    }

    // ------------------------------------------------------------------ what is in it
    /** What is still to be pushed: the ticked ones. */
    int count() {
        return (int) rows.stream().filter(PushList.Item::included).count();
    }

    private void reload() {
        rows = list.items();
        Set<Long> now = new HashSet<>();
        rows.forEach(i -> now.add(i.id()));
        known.keySet().retainAll(now);
        prints.keySet().retainAll(now);
        if (!known.keySet().containsAll(now)) {
            lookLater.restart();
        }
        fill();
    }

    private void fill() {
        String round = ui.autoPush.index();
        Map<Long, Long> twins = list.twins();
        Map<Long, Integer> places = new HashMap<>();
        for (int r = 0; r < rows.size(); r++) {
            places.put(rows.get(r).id(), r + 1);
        }
        boolean hosts = rows.stream().map(PushList.Item::host).distinct().count() > 1;
        List<TickTable.Row<Long>> l = new ArrayList<>();
        for (PushList.Item i : rows) {
            Known k = known.get(i.id());
            Cell state = state(i, round, places.get(twins.get(i.id())), k == null ? PushLook.Kind.NO_ROUND : k.kind());
            int st = i.status();
            Function<Theme, Theme.Token> edge = i.included() ? t -> t.teal : twins.containsKey(i.id()) ? t -> t.dup : null;
            l.add(new TickTable.Row<>(i.id(), true, List.of(Cell.of(String.valueOf(places.get(i.id()))), Cell.of(k == null ? "" : k.number()),
                    Cell.chip(i.method(), t -> t.method(i.method())), Cell.mono((hosts ? i.host() : "") + i.pathQuery()),
                    st == 0 ? Cell.of("") : Cell.in(String.valueOf(st), i.ok() ? t -> t.success : t -> t.danger), Cell.of(HistoryPane.number(i.response().length)),
                    Cell.of(i.timeMs() > 0 ? at(SHOW, i.timeMs()) : "không rõ"), state, Cell.of(i.note())), edge));
        }
        filling = true;
        table.show(l);
        table.tick(rows.stream().filter(PushList.Item::included).map(PushList.Item::id).toList());
        filling = false;
        cards.show(middle, rows.isEmpty() ? "empty" : "table");
        split.filled(!rows.isEmpty());
        say();
        showPicked();
    }

    private static Cell state(PushList.Item i, String round, Integer twin, PushLook.Kind k) {
        if (i.pushedInto(round)) {
            return Cell.chip("Đã đẩy " + at(PUSHED, i.pushedMs()), t -> t.success);
        }
        if (k == PushLook.Kind.HERE) {
            return Cell.chip(PushLook.words(k), t -> t.success);
        }
        if (twin != null) {
            return Cell.chip("Trùng dòng " + twin, t -> t.dup);
        }
        if (k == PushLook.Kind.API_PUSHED || k == PushLook.Kind.API_THERE) {
            return Cell.chip(PushLook.words(k), PushLook.tone(k));
        }
        if (i.pushedMs() > 0) {
            return Cell.in("Đã đẩy " + at(PUSHED, i.pushedMs()) + (i.pushedTo().isEmpty() ? "" : ", round " + i.pushedTo()), t -> t.neutral);
        }
        return Cell.in(PushLook.words(k), t -> t.neutral);
    }

    /** What the round has of each of them and which API it is: looked up off the EDT, for each needs its whole request. */
    private void look() {
        List<PushList.Item> now = rows;
        if (now.isEmpty()) {
            return;
        }
        int turn = ++looks;
        ui.background("push-look", () -> {
            PushLook look = new PushLook(ui);
            List<LoggerExportDialog.Row> as = toRows(now);
            Map<Long, Known> m = new HashMap<>();
            for (int k = 0; k < now.size(); k++) {
                PushList.Item i = now.get(k);
                String print = prints.computeIfAbsent(i.id(), x -> ElasticPush.fingerprint(i.service(), i.request(), i.response()));
                ApiGroup g = ui.engine.originOf(ui.engine.sameApi().key(i.method(), i.service(), i.pathQuery(), i.request()));
                m.put(i.id(), new Known(look.of(as.get(k), print, g), g == null ? 0 : g.gid(), ui.engine.numbers().of(g)));
            }
            return m;
        }, m -> {
            if (turn == looks) {
                known.putAll(m);
                reloadKnown();
            }
        });
    }

    private void reloadKnown() {
        Set<Long> now = new HashSet<>();
        rows.forEach(i -> now.add(i.id()));
        known.keySet().retainAll(now);
        fill();
    }

    /** V_16.16: APIs came or got other numbers. */
    void numbersChanged() {
        if (!rows.isEmpty()) {
            lookLater.restart();
        }
    }

    /** Another round, another way in, or the round was read again. */
    void serverChanged() {
        if (!PushLook.chosen(ui) && way.selectedIndex() != (PushLook.direct(ui) ? 0 : 1)) {
            way.setSelectedIndex(PushLook.direct(ui) ? 0 : 1, false);
        }
        fill();
        numbersChanged();
    }

    private static String at(DateTimeFormatter f, long ms) {
        return f.format(Instant.ofEpochMilli(ms).atZone(ZoneId.systemDefault()));
    }

    private boolean direct() {
        return way.selectedIndex() == 0;
    }

    private void say() {
        int n = rows.size(), on = count();
        boolean direct = direct(), ready = ui.autoPush.ready();
        String what = on == 0 ? "" : " " + HistoryPane.number(on) + " request";
        if (!direct) {
            push.setText("Tạo file" + (on == 0 ? " cho Logger++" : what));
            push.glyph(Icons::save).setToolTipText("Tạo file từ các dòng đang chọn để nhập vào Logger++. Không gửi gì tới site");
        } else if (!ready) {
            push.setText("Nối với server...");
            push.glyph(Icons::key).setToolTipText("Nhập địa chỉ và mật khẩu để JCrawl ghi được vào round");
        } else {
            push.setText(on == 0 ? "Đẩy lên server" : "Đẩy" + what + "...");
            push.glyph(Icons::upload).setToolTipText("Xem lại các dòng đang chọn rồi ghi vào round đang mở. Không gửi lại tới site");
        }
        push.setEnabled(on > 0 || direct && !ready);
        says.setText(!direct ? PushLook.FILE_WAY : ready ? PushLook.into(ui) : PushLook.notReady(ui));
        says.setForeground(direct && !ready ? Theme.current().warning.text() : Theme.current().muted);
        says.setToolTipText(says.getText());
        long there = rows.stream().filter(i -> i.pushedMs() > 0).count();
        int twins = list.twins().size();
        count.setText(n == 0 ? "" : HistoryPane.number(n) + " request, chọn " + HistoryPane.number(on) + (twins > 0 ? ", " + twins + " dòng trùng" : "")
                + (there > 0 ? ", " + there + " đã đẩy" : "") + (n >= PushList.MAX * 9 / 10 ? ", tối đa " + PushList.MAX : ""));
        if (ui.shell != null) {
            ui.shell.tool(push, n > 0 || direct && !ready);
            ui.shell.tool(take, n > 0);
        }
        take.setEnabled(!table.picked().isEmpty());
        bar.want(below, n > 0);
        foot.setVisible(n > 0);
        bar.revalidate();
    }

    /** The first of the picked rows, below the table. The viewers are not touched while it stays the same: they may be scrolled. */
    private void showPicked() {
        List<Long> ids = table.picked();
        take.setEnabled(!ids.isEmpty());
        PushList.Item i = ids.isEmpty() || !split.open() ? null : list.byId(ids.get(0));
        if (i == null) {
            which.setText("Bôi một dòng để xem request và response");
            which.setToolTipText(null);
            about.setText("");
            if (shown != -1) {
                shown = -1;
                reqView.show(null, new byte[0]);
                respView.show(null, new byte[0]);
            }
            return;
        }
        which.setText(i.method() + " " + i.pathQuery());
        which.setToolTipText(i.host() + i.pathQuery());
        about.setText(i.host() + ", lấy từ " + (Text.blank(i.source()) ? "Burp" : i.source()) + ", response " + HistoryPane.number(i.response().length) + " byte");
        if (shown != i.id()) {
            shown = i.id();
            reqView.show(i.service(), i.request());
            respView.show(i.service(), i.response());
        }
    }

    // ------------------------------------------------------------------ actions
    JPopupMenu menu() {
        int n = rows.size(), on = count(), twins = list.twins().size();
        boolean some = !table.picked().isEmpty();
        ClusterMenu m = ClusterMenu.popup();
        m.cluster(Theme.Cluster.ARRANGE);
        m.item("Chọn hết", Icons::check, n == 0 ? null : n + " dòng", on < n, () -> list.includeAll(true));
        m.item("Bỏ chọn hết", Icons::minus, on == 0 ? "chưa chọn dòng nào" : null, on > 0, () -> list.includeAll(false));
        m.item("Đưa lên một dòng", Icons::arrowUp, some ? "Alt+Lên" : "bôi dòng trước", some, () -> move(-1));
        m.item("Đưa xuống một dòng", Icons::arrowDown, some ? "Alt+Xuống" : "bôi dòng trước", some, () -> move(1));
        m.item("Bỏ dòng trùng", Icons::dup, twins == 0 ? "không có" : twins + " dòng", twins > 0, this::dedupe);
        m.item("Làm trống danh sách", Icons::trash, n == 0 ? "đang trống" : null, n > 0, this::clearAll);
        m.cluster(Theme.Cluster.PUSH);
        m.item("Xuất ra Excel...", Icons::excel, null, n > 0, () -> ui.exportPage.export(ExportSpec.PUSH));
        m.item("Thiết lập tự đẩy...", Icons::sliders, () -> AutoPushDialog.open(ui));
        return m.menu();
    }

    private JPopupMenu rowMenu() {
        List<Long> ids = table.picked();
        List<PushList.Item> l = ids.stream().map(list::byId).filter(Objects::nonNull).toList();
        boolean off = l.stream().anyMatch(i -> !i.included());
        ClusterMenu m = ClusterMenu.popup();
        m.item(off ? "Chọn để đẩy" : "Bỏ chọn", off ? Icons::check : Icons::minus, ids.size() > 1 ? ids.size() + " dòng" : "Phím cách", this::toggle);
        m.item("Sửa ghi chú", Icons::edit, ids.size() == 1 ? "F2" : "bôi 1 dòng", ids.size() == 1, this::editNote);
        Known k = ids.size() == 1 ? known.get(ids.get(0)) : null;
        ApiGroup g = k == null || k.gid() == 0 ? null : ui.engine.group(k.gid());
        m.item("Mở API", Icons::api, g != null ? Text.apiLabel(g.gid()) : ids.size() == 1 ? "JCrawl chưa có API này" : "bôi 1 dòng", g != null, () -> ui.jumpToGroup(g));
        m.item("Đưa lên một dòng", Icons::arrowUp, "Alt+Lên", () -> move(-1));
        m.item("Đưa xuống một dòng", Icons::arrowDown, "Alt+Xuống", () -> move(1));
        m.item("Bỏ khỏi danh sách", Icons::trash, "Delete", this::removePicked);
        return m.menu();
    }

    private void editNote() {
        int r = table.table.getSelectedRow();
        if (r >= 0 && table.table.editCellAt(r, NOTE + 1)) {
            table.table.getEditorComponent().requestFocusInWindow();
        }
    }

    /** The user ticked or unticked some rows. */
    private void flipped() {
        if (table == null || filling) {
            return;
        }
        Set<Long> on = table.ticked();
        Collection<Long> yes = new ArrayList<>(), no = new ArrayList<>();
        for (PushList.Item i : list.items()) {
            if (on.contains(i.id()) != i.included()) {
                (i.included() ? no : yes).add(i.id());
            }
        }
        list.include(yes, true);
        list.include(no, false);
    }

    /** Space: ticks the picked rows; when all of them are ticked already, unticks them. */
    void toggle() {
        List<Long> ids = table.picked();
        if (ids.isEmpty()) {
            Ui.hint(table.table, "Bôi dòng trước, rồi bấm phím cách để chọn hoặc bỏ chọn");
            return;
        }
        boolean on = ids.stream().map(list::byId).anyMatch(i -> i != null && !i.included());
        list.include(ids, on);
    }

    private void move(int delta) {
        List<Long> ids = table.picked();
        if (ids.isEmpty()) {
            Ui.hint(table.table, "Bôi dòng cần đổi chỗ trước");
            return;
        }
        list.move(ids, delta);
    }

    private void undoable(String said, Runnable act) {
        List<PushList.Item> before = list.items();
        act.run();
        ui.toastPane.showUndoToast(said, "Hoàn tác", () -> list.restore(before));
    }

    private void dedupe() {
        int n = list.twins().size();
        if (n == 0) {
            ui.flash("Không có dòng nào trùng");
            return;
        }
        undoable("Đã bỏ " + n + " dòng trùng, mỗi lần gọi còn 1 dòng", list::dedupe);
    }

    void removePicked() {
        List<Long> ids = table.picked();
        if (ids.isEmpty()) {
            Ui.hint(table.table, "Bôi dòng cần bỏ trước");
            return;
        }
        undoable("Đã bỏ " + ids.size() + " request khỏi Danh sách đẩy", () -> list.remove(ids));
    }

    void clearAll() {
        if (list.size() > 0) {
            undoable("Đã làm trống Danh sách đẩy, " + list.size() + " request", list::clear);
        }
    }

    static List<LoggerExportDialog.Row> toRows(List<PushList.Item> items) {
        List<LoggerExportDialog.Row> out = new ArrayList<>();
        for (PushList.Item i : items) {
            out.add(new LoggerExportDialog.Row(i.service(), i.request(), i.response(), i.timeMs(), i.timeMs(),
                    Text.blank(i.tool()) ? "PROXY" : i.tool(), i.source()));
        }
        return out;
    }

    /** The main button. */
    void go() {
        table.done();
        if (!direct()) {
            exportFile();
        } else if (!ui.autoPush.ready()) {
            AutoPushDialog.open(ui);
        } else {
            pushNow();
        }
    }

    private boolean nothing(List<PushList.Item> chosen) {
        if (chosen.isEmpty()) {
            Ui.hint(table.table, list.size() == 0 ? "Danh sách đang trống" : "Chọn ít nhất 1 dòng ở ô đầu dòng");
        }
        return chosen.isEmpty();
    }

    void exportFile() {
        List<PushList.Item> chosen = list.included();
        if (!nothing(chosen)) {
            LoggerExportDialog.write(ui, toRows(chosen));
        }
    }

    void pushNow() {
        List<PushList.Item> chosen = list.included();
        if (nothing(chosen)) {
            return;
        }
        List<LoggerExportDialog.Row> go = toRows(chosen);
        Map<LoggerExportDialog.Row, PushList.Item> of = new IdentityHashMap<>();
        for (int k = 0; k < go.size(); k++) {
            of.put(go.get(k), chosen.get(k));
        }
        String round = ui.autoPush.index();
        PushForm.open(ui, go, new PushForm.Want(true, r -> true, r -> of.get(r).pushedInto(round),
                (r, to) -> list.pushed(of.get(r).id(), to, System.currentTimeMillis())));
    }

    // ------------------------------------------------------------------ disk (off the EDT, one thing after the other)
    /** The folder of the open workspace; null = it is only in memory, so there is nowhere to write. */
    private Path here() {
        return ui.engine.savedOnDisk() ? Path.of(ui.engine.workspaceLocation()) : null;
    }

    /**
     * The list belongs to one workspace. When another one is open now, the old list is written where it belongs and the one of
     * the new workspace is read. Before V_16.15 the list stayed on screen and was written over the list of the new workspace.
     */
    void follow() {
        Path now = here();
        if (Objects.equals(now, home)) {
            return;
        }
        save();
        home = now;
        list.clear();
        load();
    }

    /** The same work goes on in another folder: the list goes with it. */
    void movedTo() {
        home = here();
        onDisk = null;
        saveLater.restart();
    }

    private void load() {
        Path from = home;
        int turn = ++loads;
        loaded = false;
        onDisk = List.of();
        disk.execute(() -> {
            List<PushList.Item> stored = List.of();
            String wrong = null;
            try {
                stored = from == null ? List.of() : read(from);
            } catch (Exception e) {
                wrong = e.getMessage();
            }
            List<PushList.Item> got = stored;
            String why = wrong;
            SwingUtilities.invokeLater(() -> {
                if (turn != loads) {
                    return;                                  // another workspace was opened meanwhile
                }
                if (why != null) {
                    ui.engine.log("Danh sách đẩy: không đọc được " + FILE + " (" + why + "), bắt đầu danh sách trống.", null);
                }
                boolean early = list.size() > 0;             // added while the file was being read
                if (!got.isEmpty()) {
                    list.putFirst(got);
                }
                loaded = true;
                onDisk = early ? null : list.items();
                if (early) {
                    saveLater.restart();
                }
            });
        });
    }

    /**
     * Writes the list as it is now, if the file has something else. Also right when the file has not been read yet: then what was
     * added meanwhile goes behind what the file holds.
     */
    private void save() {
        saveLater.stop();
        List<PushList.Item> mine = list.items();
        Path to = home;
        if (to == null || (loaded ? mine.equals(onDisk) : mine.isEmpty())) {
            return;
        }
        boolean whole = loaded;
        onDisk = whole ? mine : onDisk;
        disk.execute(() -> {
            try {
                if (whole) {
                    write(to, mine);
                } else {
                    PushList all = new PushList();
                    all.add(mine);
                    all.putFirst(read(to));
                    write(to, all.items());
                }
            } catch (Exception e) {
                ui.engine.log("Danh sách đẩy: không lưu được " + FILE + " (" + e.getMessage() + ").", null);
            }
        });
    }

    /** Throws when the file is not one of ours; it is kept aside first, for the next save writes over it. */
    private static List<PushList.Item> read(Path from) throws IOException {
        Path f = from.resolve(FILE);
        if (!Files.isRegularFile(f)) {
            return List.of();
        }
        try {
            return PushList.parse(Files.readString(f, StandardCharsets.UTF_8));
        } catch (IOException | RuntimeException e) {
            Path aside = from.resolve("push-list.hong-" + System.currentTimeMillis() + ".json");
            Files.copy(f, aside);
            throw new IOException(e.getMessage() + "; đã giữ bản hỏng ở " + aside.getFileName(), e);
        }
    }

    /** A folder that is gone is not made again. */
    private static void write(Path to, List<PushList.Item> now) throws IOException {
        if (Files.isDirectory(to)) {
            Path tmp = to.resolve(FILE + ".tmp");
            Files.writeString(tmp, PushList.toJson(now), StandardCharsets.UTF_8);
            Files.move(tmp, to.resolve(FILE), StandardCopyOption.REPLACE_EXISTING);
        }
    }

    /** Unload: the last change is written before this returns, and the thread ends. */
    void close() {
        save();
        disk.shutdown();
        try {
            disk.awaitTermination(5, TimeUnit.SECONDS);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }
}
