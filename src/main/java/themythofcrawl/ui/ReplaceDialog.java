package themythofcrawl.ui;

import java.awt.BorderLayout;
import java.awt.Component;
import java.awt.Dimension;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.stream.Collectors;

import javax.swing.JButton;
import javax.swing.JComboBox;
import javax.swing.JPanel;
import javax.swing.JTable;
import javax.swing.ListSelectionModel;
import javax.swing.table.AbstractTableModel;
import javax.swing.table.DefaultTableCellRenderer;

import themythofcrawl.app.SameApi;
import themythofcrawl.core.ApiIndex;
import themythofcrawl.core.BranchSearch;
import themythofcrawl.core.Hierarchy;
import themythofcrawl.core.HttpBytes;
import themythofcrawl.core.Text;
import themythofcrawl.model.ApiGroup;
import themythofcrawl.model.ApiVersion;
import themythofcrawl.model.Blob;
import themythofcrawl.model.Exchange;
import themythofcrawl.model.RoleResult;
import themythofcrawl.ui.kit.SearchField;
import themythofcrawl.ui.kit.SegmentedToggle;
import themythofcrawl.ui.kit.ThemedCombo;
import themythofcrawl.ui.kit.ThemedTable;
import themythofcrawl.ui.theme.Theme;

/**
 * V_16.15 (J) "Thay cho API đang lỗi...": a request picked in Burp takes the place of what an API holds, usually its 200 instead of an
 * error. The API it belongs to comes first; another one is asked about. Nothing is sent, and the old exchange goes to "Bản cũ".
 */
final class ReplaceDialog {
    /** {@code same}: the numbers of the APIs this call belongs to; {@code near}: how far each other one is, 9 = nothing in common. */
    record Read(Exchange call, Set<Integer> same, java.util.Map<Integer, Integer> near) {
    }

    private static final String[] COLS = {"API", "STT", "Method", "Đường dẫn", "Đang có", "Nhánh"};
    private static final int FAR = 9;

    final DialogFrame frame;
    final ThemedTable table;
    final SegmentedToggle which = new SegmentedToggle(new SegmentedToggle.Option("Đang lỗi", "API đang trả 4xx, 5xx, và API của request này", t -> t.danger, null),
            new SegmentedToggle.Option("Mọi API", "Mọi API trong workspace", t -> t.info, null));
    final SearchField search = new SearchField("Số API, đường dẫn hoặc tên nhánh", 18);
    final JComboBox<Object> target = new ThemedCombo<>();
    final JButton use;
    final Rows model = new Rows();
    private final MainPanel ui;
    private final Read read;

    /** Not on the EDT. Null = there is no whole exchange. */
    static Read read(MainPanel ui, List<LoggerExportDialog.Row> past) {
        if (past.isEmpty()) {
            return null;
        }
        LoggerExportDialog.Row r = past.get(0);
        String[] rl = Text.requestLine(r.request());
        if (rl == null || r.response() == null || r.response().length == 0) {
            return null;
        }
        Exchange x = new Exchange(r.service(), rl[0], rl[1], Blob.of(r.request()), Blob.of(r.response()), HttpBytes.statusCode(r.response()),
                HttpBytes.bodyLength(r.response()), r.requestTimeMs(), null);
        SameApi same = ui.engine.sameApi();
        String key = same.key(x.method(), x.service(), x.path(), r.request());
        String host = ApiIndex.host(x.service().protocol(), x.service().host(), x.service().port());
        Set<Integer> mine = new java.util.HashSet<>();
        java.util.Map<Integer, Integer> near = new java.util.HashMap<>();
        for (ApiGroup g : ui.engine.groups()) {
            if (key.equals(g.bookKey())) {
                mine.add(g.gid());
            }
            near.put(g.gid(), far(x, host, g));
        }
        return new Read(x, mine, near);
    }

    private static int far(Exchange x, String host, ApiGroup g) {
        String[] a = Text.stripQuery(x.path()).split("/");
        String[] b = Text.stripQuery(g.path()).split("/");
        int n = x.method().equalsIgnoreCase(g.method()) ? 0 : 1;
        if (a.length != b.length || !host.equals(ApiIndex.host(g.protocol(), g.host(), g.port()))) {
            return FAR;
        }
        for (int i = 0; i < a.length; i++) {
            n += a[i].equals(b[i]) ? 0 : 1;
        }
        return Math.min(FAR, n);
    }

    static void open(MainPanel ui, Read d) {
        if (d == null) {
            ui.flash("Không đọc được response của request này");
            return;
        }
        if (ui.engine.groups().stream().allMatch(ApiGroup::hidden)) {
            ui.info("Chưa có API nào để thay. Thêm request này vào nhánh trước.");
            return;
        }
        new ReplaceDialog(ui, d).frame.show();
    }

    ReplaceDialog(MainPanel ui, Read read) {
        this.ui = ui;
        this.read = read;
        Exchange x = read.call;
        frame = new DialogFrame(ui, "Thay cho API đang lỗi", "Request chọn trong Burp: " + x.method() + " " + Text.shortPath(x.path(), 70) + ", trả " + x.status(), 860);
        table = new ThemedTable(model);
        Ui.style(table);
        table.setSelectionMode(ListSelectionModel.SINGLE_SELECTION);
        table.setAutoResizeMode(JTable.AUTO_RESIZE_LAST_COLUMN);
        for (int i = 0; i < COLS.length; i++) {
            table.getColumnModel().getColumn(i).setCellRenderer(new Cell());
        }
        Ui.widths(table, 64, 52, 66, 350, 70, 220);
        search.getAccessibleContext().setAccessibleName("Tìm API");
        target.getAccessibleContext().setAccessibleName("Thay cho");
        target.setToolTipText("Thay bản gốc của API, hay kết quả của một vai trò");

        JPanel bar = new JPanel(new BorderLayout(Theme.SPACE_2, 0));
        bar.setOpaque(false);
        bar.add(which, BorderLayout.WEST);
        bar.add(search, BorderLayout.CENTER);
        frame.add(bar, Theme.SPACE_2);
        javax.swing.JScrollPane sp = MainPanel.scroll(table);
        sp.setPreferredSize(new Dimension(10, Theme.current().scaled(300)));
        frame.fill(sp, Theme.SPACE_2);
        frame.add(Ui.flow(java.awt.FlowLayout.LEFT, Ui.muted("Thay cho"), target), 0);
        use = Ui.solidPrimary("Thay request", t -> Icons.check(t.accent.onSolid()), this::replace);
        frame.right(frame.closeButton("Hủy"), use);

        long bad = ui.engine.groups().stream().filter(BurpMenu::failing).count();
        which.setOptionText(0, "Đang lỗi " + bad);
        which.setSelectedIndex(bad > 0 || !read.same.isEmpty() ? 0 : 1);
        which.onChange(i -> fill());
        search.onChange(q -> fill());
        table.getSelectionModel().addListSelectionListener(e -> {
            if (!e.getValueIsAdjusting()) {
                picked();
            }
        });
        Ui.onDoubleClick(table, this::replace);
        fill();
    }

    ApiGroup selected() {
        int r = table.getSelectedRow();
        return r < 0 || r >= model.rows.size() ? null : model.rows.get(r);
    }

    boolean same(ApiGroup g) {
        return read.same.contains(g.gid());
    }

    private void fill() {
        ApiGroup was = selected();
        String[] words = BranchSearch.fold(search.getText()).trim().split("\\s+");
        List<ApiGroup> out = new ArrayList<>();
        for (ApiGroup g : ui.engine.groups()) {
            if (g.hidden() || which.selectedIndex() == 0 && !BurpMenu.failing(g) && !same(g)) {
                continue;
            }
            String in = BranchSearch.fold(g.gid() + " " + ui.engine.numbers().of(g) + " " + g.method() + " " + g.host() + g.path() + " " + g.branch()).toLowerCase(Locale.ROOT);
            if (java.util.Arrays.stream(words).allMatch(in::contains)) {
                out.add(g);
            }
        }
        out.sort(Comparator.comparing((ApiGroup g) -> !same(g)).thenComparing(g -> read.near.getOrDefault(g.gid(), FAR)).thenComparing(g -> !BurpMenu.failing(g))
                .thenComparing(ApiGroup::gid));
        model.rows = out;
        model.fireTableDataChanged();
        int at = was == null ? -1 : out.indexOf(was);
        if (at < 0 && !out.isEmpty() && (same(out.get(0)) || out.size() == 1)) {
            at = 0;                                          // only what is certain is picked for the user
        }
        if (at >= 0) {
            table.setRowSelectionInterval(at, at);
        }
        picked();
    }

    private void picked() {
        ApiGroup g = selected();
        Object was = target.getSelectedItem();
        target.removeAllItems();
        use.setEnabled(g != null);
        target.setEnabled(g != null);
        if (g == null) {
            frame.say(model.rows.isEmpty() ? "Không có API nào khớp. Chọn \"Mọi API\" hoặc xóa chữ tìm kiếm." : "Chọn API cần thay.", null);
            return;
        }
        target.addItem("Bản gốc");
        if (same(g)) {
            g.results().forEach(r -> target.addItem(new HistoryPane.Target(r)));
        }
        for (int i = 0; i < target.getItemCount(); i++) {
            if (String.valueOf(target.getItemAt(i)).equals(String.valueOf(was))) {
                target.setSelectedIndex(i);
            }
        }
        Integer st = read.call.status();
        boolean ok = st != null && st >= 200 && st < 300;
        String then = " Bản cũ vào tab \"Bản cũ\", không gửi gì tới site.";
        if (!same(g)) {
            frame.say("Request này là API khác với " + Text.apiLabel(g.gid()) + ", sẽ hỏi lại trước khi thay." + then, t -> t.warning);
        } else if (!ok) {
            frame.say("Request này trả " + st + ", không phải bản thành công." + then, t -> t.warning);
        } else {
            frame.say(Text.apiLabel(g.gid()) + " đang " + (g.origStatus() == null ? "chưa có kết quả" : "trả " + g.origStatus()) + ", sẽ dùng bản " + st + "." + then, null);
        }
    }

    void replace() {
        ApiGroup g = selected();
        if (g == null || ui.engine.group(g.gid()) != g || !same(g) && !HistoryPane.sureOther(ui, frame.dialog, g, read.call.method(), read.call.path())) {
            return;
        }
        RoleResult row = target.getSelectedItem() instanceof HistoryPane.Target t ? t.row() : null;
        Integer was = row == null ? g.origStatus() : row.status();
        Set<Integer> before = g.versions().stream().map(ApiVersion::id).collect(Collectors.toSet());
        frame.close();
        ui.background("burp-use", () -> ui.burpHistory.use(g, row, read.call), ok -> {
            if (ok) {
                HistoryPane.replaced(ui, g, "Đã dùng bản " + read.call.status() + " từ Burp cho " + (row == null ? Text.apiLabel(g.gid()) : row.roleName())
                        + ", không gửi gì" + HistoryPane.bugs(g, was, read.call), before);
            } else {
                ui.flash("Không thay được: request hoặc response này trống");
            }
        });
    }

    final class Rows extends AbstractTableModel {
        private static final long serialVersionUID = 1L;
        transient List<ApiGroup> rows = List.of();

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
        public Object getValueAt(int r, int c) {
            ApiGroup g = rows.get(r);
            return switch (c) {
                case 0 -> String.valueOf(g.gid());
                case 1 -> ui.engine.numbers().of(g);
                case 2 -> g.method();
                case 3 -> g.shownPath();
                case 4 -> g.origStatus() == null ? "chưa có" : String.valueOf(g.origStatus());
                default -> Hierarchy.leaf(g.branch());
            };
        }
    }

    private final class Cell extends DefaultTableCellRenderer {
        private static final long serialVersionUID = 1L;

        @Override
        public Component getTableCellRendererComponent(JTable t, Object v, boolean sel, boolean focus, int r, int c) {
            super.getTableCellRendererComponent(t, v, sel, false, r, c);
            Theme th = Theme.current();
            ApiGroup g = model.rows.get(r);
            setFont(same(g) ? th.boldFont : th.baseFont);
            setForeground(sel ? t.getSelectionForeground() : c == 4 && BurpMenu.failing(g) ? th.danger.text() : th.fg);
            setToolTipText(c == 5 ? g.branch() : c == 3 ? g.host() + g.path() : same(g) ? "Cùng API với request đang chọn" : null);
            return this;
        }
    }
}
