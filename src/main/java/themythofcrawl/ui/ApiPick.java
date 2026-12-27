package themythofcrawl.ui;

import java.awt.Component;
import java.awt.Dimension;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.function.Consumer;

import javax.swing.JButton;
import javax.swing.JScrollPane;
import javax.swing.JTable;
import javax.swing.ListSelectionModel;
import javax.swing.table.AbstractTableModel;

import themythofcrawl.core.BranchSearch;
import themythofcrawl.core.Text;
import themythofcrawl.project.ProjectData;
import themythofcrawl.ui.kit.SearchField;
import themythofcrawl.ui.kit.ThemedTable;
import themythofcrawl.ui.theme.Theme;

/** V_16.16: picks one API of the project for a method and a path that match none; the nearest ones come first. */
final class ApiPick {
    private static final String[] COLS = {"STT", "Method", "Đường dẫn", "Nhánh"};
    final DialogFrame frame;
    final ThemedTable table;
    final SearchField search = new SearchField("Đường dẫn, tên nhánh hoặc STT", 18);
    final JButton use;
    private final List<ProjectData.Row> all;
    private List<ProjectData.Row> shown = List.of();
    private final Consumer<ProjectData.Row> done;
    private final Model model = new Model();

    /** @param none the button for "none of them", {@code done} then gets null; closing it calls nothing */
    static void open(MainPanel ui, Component over, String title, String about, List<ProjectData.Row> rows, String method, String path, String none,
                     Consumer<ProjectData.Row> done) {
        new ApiPick(ui, over, title, about, rows, method, path, none, done).frame.show();
    }

    ApiPick(MainPanel ui, Component over, String title, String about, List<ProjectData.Row> rows, String method, String path, String none, Consumer<ProjectData.Row> done) {
        this.done = done;
        all = new ArrayList<>(rows);
        all.sort(Comparator.comparingInt((ProjectData.Row r) -> far(method, path, r)).thenComparing(r -> r.path).thenComparing(r -> r.method));
        frame = new DialogFrame(ui, title, Text.shortPath(about, 100), 720);
        table = new ThemedTable(model);
        Ui.style(table);
        table.setSelectionMode(ListSelectionModel.SINGLE_SELECTION);
        table.setAutoResizeMode(JTable.AUTO_RESIZE_LAST_COLUMN);
        Ui.widths(table, 60, 70, 360, 180);
        search.getAccessibleContext().setAccessibleName("Tìm API");
        table.getAccessibleContext().setAccessibleName("API của dự án");
        frame.add(search, Theme.SPACE_2);
        JScrollPane sp = MainPanel.scroll(table);
        sp.setPreferredSize(new Dimension(10, Theme.current().scaled(280)));
        frame.fill(sp, 0);
        use = Ui.solidPrimary("Dùng API này", t -> Icons.check(t.accent.onSolid()), this::use);
        frame.left(Ui.secondaryBtn(none, null, () -> finish(null)));
        frame.right(frame.closeButton("Hủy"), use);
        search.onChange(q -> fill());
        table.getSelectionModel().addListSelectionListener(e -> use.setEnabled(table.getSelectedRow() >= 0));
        Ui.onDoubleClick(table, this::use);
        fill();
    }

    /** How many parts are not the same; another method counts one, another length much more. */
    static int far(String method, String path, ProjectData.Row r) {
        String[] a = Text.stripQuery(Text.nz(path)).split("/"), b = Text.stripQuery(r.path).split("/");
        int n = method.isEmpty() || method.equalsIgnoreCase(r.method) ? 0 : 1;
        for (int i = 0; i < Math.min(a.length, b.length); i++) {
            n += a[i].equalsIgnoreCase(b[i]) || a[i].startsWith("{") && b[i].startsWith("{") ? 0 : 1;
        }
        return n + 3 * Math.abs(a.length - b.length);
    }

    private void fill() {
        String[] words = BranchSearch.fold(search.getText()).trim().split("\\s+");
        shown = all.stream().filter(r -> {
            String in = BranchSearch.fold(r.stt + " " + r.method + " " + r.host + r.path + " " + r.branch).toLowerCase(Locale.ROOT);
            return Arrays.stream(words).allMatch(in::contains);
        }).toList();
        model.fireTableDataChanged();
        if (!shown.isEmpty()) {
            table.setRowSelectionInterval(0, 0);
        }
        use.setEnabled(!shown.isEmpty());
        frame.say(shown.isEmpty() ? "Không có API nào khớp." : "", null);
    }

    private void use() {
        int r = table.getSelectedRow();
        if (r >= 0 && r < shown.size()) {
            finish(shown.get(r));
        }
    }

    private void finish(ProjectData.Row r) {
        frame.close();
        done.accept(r);
    }

    private final class Model extends AbstractTableModel {
        private static final long serialVersionUID = 1L;

        @Override
        public int getRowCount() {
            return shown == null ? 0 : shown.size();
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
            ProjectData.Row x = shown.get(r);
            return switch (c) {
                case 0 -> x.stt;
                case 1 -> x.method;
                case 2 -> x.path;
                default -> x.branch;
            };
        }
    }
}
