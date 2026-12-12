package themythofcrawl.ui;

import java.awt.BorderLayout;
import java.awt.FlowLayout;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;

import javax.swing.BorderFactory;
import javax.swing.JButton;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JSplitPane;
import javax.swing.JTable;
import javax.swing.ListSelectionModel;
import javax.swing.SwingUtilities;
import javax.swing.SwingWorker;
import javax.swing.Timer;
import javax.swing.table.AbstractTableModel;

import themythofcrawl.core.PushList;
import themythofcrawl.core.Text;
import themythofcrawl.ui.theme.Theme;

/**
 * V_15.12 Hộp việc > "Danh sách đẩy": exchanges picked from Burp history (right-click "Thêm vào Danh sách đẩy"),
 * gathered over time, edited here (order, note, remove, duplicates) and only then exported for Logger++ or pushed to
 * the server. Nothing is ever sent again to the tested web site. The list lives in the workspace
 * ({@value #FILE}), written off the EDT.
 */
final class PushListPage {
    static final String FILE = "push-list.json";
    private static final DateTimeFormatter SHOW = DateTimeFormatter.ofPattern("dd/MM HH:mm:ss");
    private static final String[] COLS = {"#", "Method", "Host", "Path", "Status", "Độ dài", "Giờ gốc", "Nguồn", "Ghi chú"};

    final JPanel panel = new JPanel(new BorderLayout(0, Theme.SPACE_1));
    private final MainPanel ui;
    private final PushList list;
    private final Model model = new Model();
    private final JTable table = new JTable(model);
    private final JLabel status = new JLabel(" ");
    private final javax.swing.JTextArea empty = new javax.swing.JTextArea();
    private final UiHost.Viewer reqView;
    private final UiHost.Viewer respView;
    private final Timer saveLater;
    private List<PushList.Item> rows = List.of();
    private boolean loaded;

    PushListPage(MainPanel ui, PushList list) {
        this.ui = ui;
        this.list = list;
        reqView = ui.host.requestViewer(false);
        respView = ui.host.responseViewer();

        JButton export = Ui.accent("Xuất file cho Logger++", t -> Icons.send(t.accent.onSolid(), 13), t -> t.accent,
                this::exportFile);
        export.setToolTipText("File Import Json (1 dòng) của các dòng đang chọn, hoặc cả danh sách khi không chọn dòng nào."
                + " Logger++ > Options > Import Json, rồi Re Push.");
        JButton push = Ui.secondaryBtn("Đẩy lên server ngay", t -> Icons.upload(t.fg, 13), this::pushNow);
        push.setToolTipText("Ghi thẳng vào index của round (hỏi trước), không gửi lại tới web");
        JButton up = Ui.button("Lên", t -> Icons.chevronUp(t.fg, 11), "Đưa các dòng đang chọn lên 1 bậc", () -> move(-1));
        JButton down = Ui.button("Xuống", t -> Icons.chevronDown(t.fg, 11), "Đưa các dòng đang chọn xuống 1 bậc", () -> move(1));
        JButton dedupe = Ui.button("Bỏ trùng", t -> Icons.dup(t.dup.text(), 13),
                "Giữ dòng đầu của mỗi lần gọi giống nhau (cùng method + host + path + body)", this::dedupe);
        JButton remove = Ui.button("Xóa dòng chọn", t -> Icons.trash(t.danger.text(), 13), "Bỏ các dòng đang chọn khỏi danh sách",
                this::removeSelected);
        JButton clear = Ui.button("Xóa hết", t -> Icons.trash(t.muted, 13), "Làm trống danh sách (hỏi trước)", this::clearAll);

        JPanel bar = new JPanel(new BorderLayout(Theme.SPACE_2, 0));
        bar.setOpaque(false);
        bar.add(Ui.flow(FlowLayout.LEFT, export, push), BorderLayout.WEST);
        bar.add(Ui.flow(FlowLayout.RIGHT, up, down, dedupe, remove, clear), BorderLayout.EAST);

        status.setBorder(BorderFactory.createEmptyBorder(0, Theme.SPACE_2, 0, Theme.SPACE_2));
        empty.setBorder(BorderFactory.createEmptyBorder(Theme.SPACE_2, Theme.SPACE_2, Theme.SPACE_2, Theme.SPACE_2));
        empty.setEditable(false);
        empty.setOpaque(false);
        empty.setLineWrap(true);
        empty.setWrapStyleWord(true);
        empty.setFocusable(false);
        empty.setText("Danh sách đang trống. Trong Burp (Proxy > HTTP history, Logger, Repeater...), chọn request đã xảy ra,"
                + " chuột phải > JCrawl: Thêm vào Danh sách đẩy. Bấm nhiều lần để gom dần, sửa ở đây, rồi Xuất file cho Logger++.");
        JPanel top = new JPanel(new BorderLayout(0, 2));
        top.setOpaque(false);
        top.add(bar, BorderLayout.NORTH);
        top.add(status, BorderLayout.CENTER);
        top.add(empty, BorderLayout.SOUTH);

        table.setSelectionMode(ListSelectionModel.MULTIPLE_INTERVAL_SELECTION);
        table.setFillsViewportHeight(true);
        Ui.widths(table, 40, 64, 180, 420, 56, 70, 120, 140, 260);
        table.getSelectionModel().addListSelectionListener(e -> {
            if (!e.getValueIsAdjusting()) {
                showSelected();
            }
        });
        Ui.key(table, "DELETE", this::removeSelected);
        Ui.key(table, "alt UP", () -> move(-1));
        Ui.key(table, "alt DOWN", () -> move(1));

        JSplitPane viewers = new JSplitPane(JSplitPane.HORIZONTAL_SPLIT, reqView.component(), respView.component());
        viewers.setResizeWeight(0.5);
        JSplitPane split = new JSplitPane(JSplitPane.VERTICAL_SPLIT, MainPanel.scroll(table), viewers);
        split.setResizeWeight(0.55);
        panel.add(top, BorderLayout.NORTH);
        panel.add(split, BorderLayout.CENTER);

        saveLater = new Timer(700, e -> save());
        saveLater.setRepeats(false);
        list.addListener(() -> SwingUtilities.invokeLater(() -> {
            reload();
            if (loaded) {
                saveLater.restart();
            }
        }));
        reload();
        load();
    }

    int count() {
        return list.size();
    }

    // ------------------------------------------------------------------ table
    private final class Model extends AbstractTableModel {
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
        public boolean isCellEditable(int r, int c) {
            return c == COLS.length - 1;
        }

        @Override
        public void setValueAt(Object v, int r, int c) {
            if (r >= 0 && r < rows.size()) {
                list.setNote(rows.get(r).id(), v == null ? "" : v.toString());
            }
        }

        @Override
        public Object getValueAt(int r, int c) {
            PushList.Item i = rows.get(r);
            return switch (c) {
                case 0 -> r + 1;
                case 1 -> i.method();
                case 2 -> i.host();
                case 3 -> i.pathQuery();
                case 4 -> i.status() == 0 ? "-" : String.valueOf(i.status());
                case 5 -> i.response().length;
                case 6 -> i.timeMs() > 0 ? SHOW.format(Instant.ofEpochMilli(i.timeMs()).atZone(ZoneId.systemDefault())) : "(không rõ)";
                case 7 -> i.source();
                default -> i.note();
            };
        }
    }

    private void reload() {
        List<Long> keep = selectedIds();
        rows = list.items();
        model.fireTableDataChanged();
        for (int r = 0; r < rows.size(); r++) {
            if (keep.contains(rows.get(r).id())) {
                table.addRowSelectionInterval(r, r);
            }
        }
        int n = rows.size();
        long ok = rows.stream().filter(i -> i.status() >= 200 && i.status() < 300).count();
        status.setText(n == 0 ? " " : n + " request trong danh sách · " + ok + " là 2xx"
                + (n - ok > 0 ? " · " + (n - ok) + " không phải 2xx" : "") + " · tối đa " + PushList.MAX);
        empty.setVisible(n == 0);
        if (ui.shell != null && ui.tabs.indexOfComponent(panel) >= 0) {
            ui.shell.sync();   // the page title shows the count
        }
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

    private List<PushList.Item> selectedOrAll() {
        List<Long> ids = selectedIds();
        if (ids.isEmpty()) {
            return rows;
        }
        return rows.stream().filter(i -> ids.contains(i.id())).toList();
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
    private void move(int delta) {
        List<Long> ids = selectedIds();
        if (ids.isEmpty()) {
            Ui.hint(table, "Chọn dòng cần đổi chỗ trước");
            return;
        }
        list.move(ids, delta);
    }

    private void dedupe() {
        int n = list.dedupe();
        ui.flash(n == 0 ? "Không có dòng nào trùng" : "Đã bỏ " + n + " dòng trùng (giữ dòng đầu)");
    }

    private void removeSelected() {
        List<Long> ids = selectedIds();
        if (ids.isEmpty()) {
            Ui.hint(table, "Chọn dòng cần xóa trước");
            return;
        }
        int n = list.remove(ids);
        ui.flash("Đã bỏ " + n + " dòng khỏi Danh sách đẩy");
    }

    private void clearAll() {
        if (list.size() == 0) {
            return;
        }
        if (ui.confirmDialog("Xóa hết " + list.size() + " request trong Danh sách đẩy? (không ảnh hưởng Burp history hay server)")) {
            list.clear();
            ui.flash("Đã làm trống Danh sách đẩy");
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

    private void exportFile() {
        List<PushList.Item> chosen = selectedOrAll();
        if (chosen.isEmpty()) {
            Ui.hint(table, "Danh sách đang trống");
            return;
        }
        LoggerExportDialog.write(ui, toRows(chosen));
    }

    private void pushNow() {
        List<PushList.Item> chosen = selectedOrAll();
        if (chosen.isEmpty()) {
            Ui.hint(table, "Danh sách đang trống");
            return;
        }
        ui.pushToServerNow(toRows(chosen));
    }

    // ------------------------------------------------------------------ disk (off the EDT)
    private Path file() {
        try {
            return Path.of(ui.engine.workspaceLocation()).resolve(FILE);
        } catch (RuntimeException e) {
            return null;
        }
    }

    private void load() {
        Path f = file();
        new SwingWorker<String, Void>() {
            @Override
            protected String doInBackground() throws Exception {
                return f != null && Files.isRegularFile(f) ? Files.readString(f, StandardCharsets.UTF_8) : null;
            }

            @Override
            protected void done() {
                try {
                    String json = get();
                    if (json != null) {
                        list.loadJson(json);
                    }
                } catch (Exception e) {
                    ui.engine.log("Danh sách đẩy: không đọc được " + FILE + " (" + e.getMessage() + "), bắt đầu danh sách trống.", null);
                } finally {
                    loaded = true;
                }
            }
        }.execute();
    }

    private void save() {
        Path f = file();
        if (f == null) {
            return;
        }
        String json = list.toJson();
        new SwingWorker<Void, Void>() {
            @Override
            protected Void doInBackground() throws Exception {
                Files.createDirectories(f.getParent());
                Path tmp = f.resolveSibling(FILE + ".tmp");
                Files.writeString(tmp, json, StandardCharsets.UTF_8);
                Files.move(tmp, f, java.nio.file.StandardCopyOption.REPLACE_EXISTING);
                return null;
            }

            @Override
            protected void done() {
                try {
                    get();
                } catch (Exception e) {
                    ui.engine.log("Danh sách đẩy: không lưu được " + FILE + " (" + e.getMessage() + ").", null);
                }
            }
        }.execute();
    }

    /** Writes now (unload): the last change is not lost when Burp closes within the save delay. */
    void flush() {
        if (saveLater.isRunning()) {
            saveLater.stop();
            Path f = file();
            if (f != null) {
                try {
                    Files.createDirectories(f.getParent());
                    Files.writeString(f, list.toJson(), StandardCharsets.UTF_8);
                } catch (Exception ignored) {
                    // best effort on unload
                }
            }
        }
    }
}
