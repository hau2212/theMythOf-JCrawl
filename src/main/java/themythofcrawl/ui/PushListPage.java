package themythofcrawl.ui;

import java.awt.BorderLayout;
import java.awt.Component;
import java.awt.Dimension;
import java.awt.event.MouseEvent;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;

import javax.swing.BorderFactory;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JSplitPane;
import javax.swing.JTable;
import javax.swing.ListSelectionModel;
import javax.swing.SwingUtilities;
import javax.swing.Timer;
import javax.swing.table.AbstractTableModel;

import themythofcrawl.core.PushList;
import themythofcrawl.core.Text;
import themythofcrawl.ui.kit.BarButton;
import themythofcrawl.ui.kit.OneRow;
import themythofcrawl.ui.kit.ThemedTable;
import themythofcrawl.ui.kit.WrappedText;
import themythofcrawl.ui.theme.Theme;

/**
 * V_15.12 Dự án > Đẩy lên server > "Danh sách đẩy": exchanges picked from Burp history (right-click "Thêm vào Danh sách đẩy"),
 * gathered over time, edited here (order, note, remove, duplicates) and only then exported for Logger++ or pushed to
 * the server. Nothing is ever sent again to the tested web site. The list lives in the workspace
 * ({@value #FILE}), written off the EDT.
 * <p>V_16.15: the ticks say what is pushed and exported, the buttons say how many; picking a row only shows it.
 */
final class PushListPage {
    static final String FILE = "push-list.json";
    private static final DateTimeFormatter SHOW = DateTimeFormatter.ofPattern("dd/MM HH:mm:ss");
    private static final DateTimeFormatter PUSHED = DateTimeFormatter.ofPattern("dd/MM HH:mm");
    private static final String[] COLS = {"Chọn", "#", "STT", "Method", "Host", "Đường dẫn", "Mã", "Độ dài", "Giờ gốc", "Nguồn", "Trên server", "Ghi chú"};
    private static final int TICK = 0;
    private static final int NOTE = COLS.length - 1;

    final JPanel panel = new JPanel(new BorderLayout(0, Theme.SPACE_1));
    final OneRow bar = new OneRow(Theme.BAR_PAGE);
    final BarButton push = new BarButton("Đẩy lên server").look(BarButton.Look.SOLID, t -> t.accent).glyph(Icons::upload);
    final BarButton export = new BarButton("Xuất cho Logger++").glyph(Icons::save);
    final BarButton all = new BarButton("Chọn hết");
    final BarButton none = new BarButton("Bỏ hết");
    final JTable table;
    private final MainPanel ui;
    private final PushList list;
    private final Model model = new Model();
    /** "5 là 2xx, 2 đã đẩy", beside the title. */
    final JLabel status = Ui.muted("");
    private final WrappedText empty = WrappedText.body("Danh sách đang trống. Trong Burp (Proxy > HTTP history, Logger, Repeater...), chọn request đã xảy ra, chuột phải >"
            + " Extensions > " + Text.EXT_NAME + " > Thêm vào Danh sách đẩy. Gom dần, sửa ở đây rồi đẩy hoặc xuất một lần.", 600);
    private final JPanel emptyBox;
    private final UiHost.Viewer reqView;
    private final UiHost.Viewer respView;
    private final Timer saveLater;
    private List<PushList.Item> rows = List.of();
    private final java.util.Map<Long, String> stt = new java.util.HashMap<>();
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
        table = new ThemedTable(model) {
            private static final long serialVersionUID = 1L;

            @Override
            public String getToolTipText(MouseEvent e) {
                int r = rowAtPoint(e.getPoint());
                int c = columnAtPoint(e.getPoint());
                Object v = r < 0 || c < 0 || convertColumnIndexToModel(c) == TICK ? null : getValueAt(r, c);
                if (v == null || v.toString().isEmpty()) {
                    return null;
                }
                Component cell = prepareRenderer(getCellRenderer(r, c), r, c);
                return cell.getPreferredSize().width > getCellRect(r, c, false).width ? v.toString() : null;   // cut off: say it whole
            }
        };

        push.setToolTipText("Ghi các mục được chọn vào round đang mở (hỏi trước). Không gửi lại tới site.");
        push.addActionListener(Ui.safe(e -> pushNow()));
        export.setToolTipText("Tạo file từ các mục được chọn. Trong Logger++: Options > Import Json, rồi Re Push.");
        export.putClientProperty(Reachable.NOT_LISTED, Boolean.TRUE);
        export.addActionListener(Ui.safe(e -> exportFile()));
        all.setToolTipText("Chọn mọi mục để đẩy hoặc xuất. Phím cách: chọn hoặc bỏ chọn các dòng đang bôi.");
        all.addActionListener(Ui.safe(e -> list.includeAll(true)));
        none.setToolTipText("Bỏ chọn mọi mục, danh sách vẫn giữ nguyên");
        none.addActionListener(Ui.safe(e -> list.includeAll(false)));
        BarButton up = PageRow.tool(Icons::arrowUp, "Lên", "đưa các dòng đang bôi lên 1 bậc (Alt+Lên)", () -> move(-1));
        BarButton down = PageRow.tool(Icons::arrowDown, "Xuống", "đưa các dòng đang bôi xuống 1 bậc (Alt+Xuống)", () -> move(1));
        BarButton dedupe = new BarButton("Bỏ trùng").glyph(Icons::dup);
        dedupe.setToolTipText("Mỗi lần gọi giống hệt nhau (cùng method, host, đường dẫn và body) chỉ giữ 1 mục, ưu tiên mục đang chọn");
        dedupe.addActionListener(Ui.safe(e -> dedupe()));
        BarButton remove = new BarButton("Xóa dòng đang bôi").glyph(Icons::trash);
        remove.setToolTipText("Bỏ các dòng đang bôi khỏi danh sách (Delete). Burp history và server giữ nguyên.");
        remove.addActionListener(Ui.safe(e -> removeSelected()));
        BarButton clear = new BarButton("Xóa hết");
        clear.setToolTipText("Làm trống danh sách (hỏi trước)");
        clear.addActionListener(Ui.safe(e -> clearAll()));
        bar.left(push, export, all, none).right(up, down, dedupe, remove, clear);
        bar.squeeze("words right", dedupe, remove).squeeze("words left", export).fold("order", up, down).fold("all", clear);

        JPanel first = new JPanel(new BorderLayout());
        first.setOpaque(false);
        first.setBorder(BorderFactory.createEmptyBorder(Theme.SPACE_2, Theme.SPACE_3, Theme.SPACE_2, Theme.SPACE_3));
        first.add(empty, BorderLayout.CENTER);
        emptyBox = first;
        JPanel top = new JPanel(new BorderLayout(0, 2));
        top.setOpaque(false);
        top.add(bar, BorderLayout.NORTH);
        top.add(first, BorderLayout.SOUTH);

        table.setSelectionMode(ListSelectionModel.MULTIPLE_INTERVAL_SELECTION);
        table.setFillsViewportHeight(true);
        table.getAccessibleContext().setAccessibleName("Danh sách đẩy");
        table.putClientProperty("terminateEditOnFocusLost", Boolean.TRUE);   // a note being typed is kept when a button is pressed
        Ui.widths(table, 52, 40, 48, 70, 180, 380, 50, 70, 120, 120, 200, 220);
        int[] least = {48, 30, 36, 66, 60, 120, 40, 44, 60, 50, 90, 80};
        for (int c = 0; c < least.length; c++) {
            table.getColumnModel().getColumn(c).setMinWidth(Theme.current().scaled(least[c]));
        }
        table.getSelectionModel().addListSelectionListener(e -> {
            if (!e.getValueIsAdjusting()) {
                showSelected();
            }
        });
        Ui.key(table, "SPACE", this::toggle);
        Ui.key(table, "DELETE", this::removeSelected);
        Ui.key(table, "alt UP", () -> move(-1));
        Ui.key(table, "alt DOWN", () -> move(1));

        JSplitPane viewers = new JSplitPane(JSplitPane.HORIZONTAL_SPLIT, reqView.component(), respView.component());
        viewers.setResizeWeight(0.5);
        viewers.setMinimumSize(new Dimension(0, Theme.current().scaled(110)));   // still readable in a low window
        JSplitPane split = new JSplitPane(JSplitPane.VERTICAL_SPLIT, MainPanel.scroll(table), viewers);
        split.setResizeWeight(0.55);
        panel.add(top, BorderLayout.NORTH);
        panel.add(split, BorderLayout.CENTER);

        disk.allowCoreThreadTimeOut(true);
        saveLater = new Timer(700, e -> save());
        saveLater.setRepeats(false);
        list.addListener(() -> SwingUtilities.invokeLater(() -> {
            reload();
            if (loaded && !list.items().equals(onDisk)) {
                saveLater.restart();
            }
        }));
        reload();
        home = here();
        load();
    }

    /** What is still to be pushed or exported: the ticked ones. */
    int count() {
        return included().size();
    }

    /** "Danh sách đẩy (12, chọn 10)". */
    String title() {
        int n = rows.size();
        int on = count();
        return n == 0 ? "Danh sách đẩy" : "Danh sách đẩy (" + n + (on == n ? "" : ", chọn " + on) + ")";
    }

    private List<PushList.Item> included() {
        return rows.stream().filter(PushList.Item::included).toList();
    }

    // ------------------------------------------------------------------ table
    private final class Model extends AbstractTableModel {
        private static final long serialVersionUID = 1L;

        @Override
        public int getRowCount() {
            return rows.size();
        }

        @Override
        public int getColumnCount() {
            return COLS.length;
        }

        @Override
        public String getColumnName(int c) {
            return COLS[c];
        }

        @Override
        public Class<?> getColumnClass(int c) {
            return c == TICK ? Boolean.class : Object.class;
        }

        @Override
        public boolean isCellEditable(int r, int c) {
            return c == TICK || c == NOTE;
        }

        @Override
        public void setValueAt(Object v, int r, int c) {
            if (r < 0 || r >= rows.size()) {
                return;
            }
            if (c == TICK) {
                list.include(List.of(rows.get(r).id()), Boolean.TRUE.equals(v));
            } else {
                list.setNote(rows.get(r).id(), v == null ? "" : v.toString());
            }
        }

        @Override
        public Object getValueAt(int r, int c) {
            PushList.Item i = rows.get(r);
            return switch (c) {
                case TICK -> i.included();
                case 1 -> r + 1;
                case 2 -> stt.computeIfAbsent(i.id(), k -> number(i));
                case 3 -> i.method();
                case 4 -> i.host();
                case 5 -> i.pathQuery();
                case 6 -> i.status() == 0 ? "" : String.valueOf(i.status());
                case 7 -> i.response().length;
                case 8 -> i.timeMs() > 0 ? at(SHOW, i.timeMs()) : "không rõ";
                case 9 -> i.source();
                case 10 -> i.pushedMs() == 0 ? "" : "Đã đẩy " + at(PUSHED, i.pushedMs())
                        + (i.pushedInto(ui.autoPush.index()) || i.pushedTo().isEmpty() ? "" : ", round " + i.pushedTo());
                default -> i.note();
            };
        }
    }

    /** The number of the API this request belongs to, "" = the extension does not have it. */
    private String number(PushList.Item i) {
        return ui.engine.numbers().of(ui.engine.originOf(ui.engine.sameApi().key(i.method(), i.service(), i.pathQuery(), i.request())));
    }

    /** V_16.16: APIs came or got other numbers. */
    void numbersChanged() {
        stt.clear();
        if (!rows.isEmpty() && panel.isShowing()) {
            model.fireTableRowsUpdated(0, rows.size() - 1);
        }
    }

    private static String at(DateTimeFormatter f, long ms) {
        return f.format(Instant.ofEpochMilli(ms).atZone(ZoneId.systemDefault()));
    }

    private void reload() {
        List<PushList.Item> now = list.items();
        stt.clear();
        boolean sameRows = now.size() == rows.size() && java.util.stream.IntStream.range(0, now.size()).allMatch(k -> now.get(k).id() == rows.get(k).id());
        if (sameRows) {
            rows = now;
            if (!now.isEmpty()) {
                model.fireTableRowsUpdated(0, now.size() - 1);   // what is picked, shown and being typed stays
            }
        } else {
            if (table.isEditing() && !table.getCellEditor().stopCellEditing()) {   // the note goes to the row it was typed in
                table.getCellEditor().cancelCellEditing();
            }
            Set<Long> keep = new HashSet<>(selectedIds());
            rows = list.items();
            model.fireTableDataChanged();
            for (int r = 0; r < rows.size(); r++) {
                if (keep.contains(rows.get(r).id())) {
                    table.addRowSelectionInterval(r, r);
                }
            }
        }
        say();
    }

    private void say() {
        int n = rows.size();
        int on = count();
        push.setText(on == 0 ? "Đẩy lên server" : "Đẩy " + on + " mục lên server");
        export.setText(on == 0 ? "Xuất cho Logger++" : "Xuất " + on + " mục cho Logger++");
        push.setEnabled(on > 0);
        export.setEnabled(on > 0);
        all.setEnabled(on < n);
        none.setEnabled(on > 0);
        long ok = rows.stream().filter(i -> i.status() >= 200 && i.status() < 300).count();
        long there = rows.stream().filter(i -> i.pushedMs() > 0).count();
        status.setText(n == 0 ? "" : ok + " là 2xx" + (there > 0 ? ", " + there + " đã đẩy" : "")
                + (n >= PushList.MAX * 9 / 10 ? ", tối đa " + PushList.MAX : ""));
        emptyBox.setVisible(n == 0);
        bar.revalidate();
    }

    private List<Long> selectedIds() {
        List<Long> out = new ArrayList<>();
        for (int v : table.getSelectedRows()) {
            int m = table.convertRowIndexToModel(v);
            if (m >= 0 && m < rows.size()) {
                out.add(rows.get(m).id());
            }
        }
        return out;
    }

    private void showSelected() {
        int v = table.getSelectedRow();
        int m = v < 0 ? -1 : table.convertRowIndexToModel(v);
        if (m < 0 || m >= rows.size()) {
            reqView.show(null, new byte[0]);
            respView.show(null, new byte[0]);
            return;
        }
        PushList.Item i = rows.get(m);
        reqView.show(i.service(), i.request());
        respView.show(i.service(), i.response());
    }

    // ------------------------------------------------------------------ actions
    /** Space: ticks the picked rows; when all of them are ticked already, unticks them. */
    void toggle() {
        List<Long> ids = selectedIds();
        if (ids.isEmpty()) {
            Ui.hint(table, "Bôi dòng trước, rồi bấm phím cách để chọn hoặc bỏ chọn");
            return;
        }
        boolean on = ids.stream().map(list::byId).anyMatch(i -> i != null && !i.included());
        list.include(ids, on);
    }

    private void move(int delta) {
        List<Long> ids = selectedIds();
        if (ids.isEmpty()) {
            Ui.hint(table, "Bôi dòng cần đổi chỗ trước");
            return;
        }
        list.move(ids, delta);
    }

    private void dedupe() {
        int n = list.dedupe();
        ui.flash(n == 0 ? "Không có mục nào trùng" : "Đã bỏ " + n + " mục trùng");
    }

    private void removeSelected() {
        List<Long> ids = selectedIds();
        if (ids.isEmpty()) {
            Ui.hint(table, "Bôi dòng cần xóa trước");
            return;
        }
        List<PushList.Item> before = list.items();
        int n = list.remove(ids);
        ui.toastPane.showUndoToast("Đã bỏ " + n + " mục khỏi Danh sách đẩy", "Hoàn tác", () -> list.restore(before));
    }

    private void clearAll() {
        if (list.size() == 0) {
            return;
        }
        List<PushList.Item> before = list.items();
        if (ui.confirmDialog("Xóa hết " + before.size() + " mục trong Danh sách đẩy? Burp history và server giữ nguyên.")) {
            list.clear();
            ui.toastPane.showUndoToast("Đã làm trống Danh sách đẩy", "Hoàn tác", () -> list.restore(before));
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

    void exportFile() {
        List<PushList.Item> chosen = list.included();
        if (chosen.isEmpty()) {
            Ui.hint(table, list.size() == 0 ? "Danh sách đang trống" : "Chọn ít nhất 1 mục ở cột đầu");
            return;
        }
        LoggerExportDialog.write(ui, toRows(chosen));
    }

    void pushNow() {
        List<PushList.Item> chosen = list.included();
        if (chosen.isEmpty()) {
            Ui.hint(table, list.size() == 0 ? "Danh sách đang trống" : "Chọn ít nhất 1 mục ở cột đầu");
            return;
        }
        List<LoggerExportDialog.Row> go = toRows(chosen);
        Map<LoggerExportDialog.Row, PushList.Item> of = new IdentityHashMap<>();
        for (int k = 0; k < go.size(); k++) {
            of.put(go.get(k), chosen.get(k));
        }
        String round = ui.autoPush.index();
        AutoPushDialog.pushNow(ui, go, r -> of.get(r).pushedInto(round) || ui.autoPush.has(r), (r, to) -> list.pushed(of.get(r).id(), to, System.currentTimeMillis()));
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
