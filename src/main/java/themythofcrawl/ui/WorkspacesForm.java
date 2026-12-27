package themythofcrawl.ui;

import java.awt.BorderLayout;
import java.awt.CardLayout;
import java.awt.Dimension;
import java.awt.event.MouseEvent;
import java.io.File;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import javax.swing.JButton;
import javax.swing.JFileChooser;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.SwingUtilities;

import themythofcrawl.carry.Clones;
import themythofcrawl.core.Text;
import themythofcrawl.project.ProjectStore;
import themythofcrawl.store.Workspaces;
import themythofcrawl.ui.GroupTable.Cell;
import themythofcrawl.ui.GroupTable.Column;
import themythofcrawl.ui.GroupTable.Group;
import themythofcrawl.ui.GroupTable.Line;
import themythofcrawl.ui.kit.EmptyState;
import themythofcrawl.ui.kit.OneRow;
import themythofcrawl.ui.kit.SearchField;
import themythofcrawl.ui.theme.Theme;

/**
 * V_16.21 "Mở dự án": every project and workspace JCrawl knows on this computer, those a search of the disk finds, and any folder; opens one,
 * deletes those that are not open. EDT.
 */
final class WorkspacesForm {
    /** {@code what}: "" = an ordinary workspace. */
    record Row(Path dir, Path project, String projectName, String name, String what, int apis, long saved) {
        String id() {
            return dir.toString();
        }

        /** Off the EDT; null = there is no workspace any more. */
        static Row of(Path dir) {
            Workspaces.Info i = Workspaces.info(dir);
            if (i == null) {
                return null;
            }
            Path d = dir.toAbsolutePath().normalize(), p = ProjectStore.projectDirOf(d);
            String what = Workspaces.isBackup(d) ? "bản giữ trước khi gộp" : !Workspaces.metaValue(d, Workspaces.COPY_OF).isEmpty() ? "bản chưa gộp lại" : Clones.parent(d) != null ? "bản con" : "";
            return new Row(d, p, Text.blank(i.project()) ? String.valueOf(p.getFileName()) : i.project(), i.name(), what, i.apis(), Workspaces.savedAt(d));
        }
    }

    private static final String TABLE = "table", NONE = "none", EMPTY = "empty";

    final JPanel panel = new JPanel(new BorderLayout(0, Theme.SPACE_2));
    final SearchField search = new SearchField("Tìm dự án, workspace, thư mục", 24);
    final JLabel count = Ui.muted(" ");
    final JButton scan = Ui.secondaryBtn("Tìm thêm trên máy", t -> Icons.search(t.fg), () -> scan());
    final JButton other = Ui.secondaryBtn("Chọn thư mục...", t -> Icons.folder(t.fg), () -> choose());
    final JButton where = Ui.secondaryBtn("Mở thư mục", t -> Icons.folder(t.fg), () -> folder());
    final JButton delete = Ui.dangerBtn("Xóa...", t -> Icons.trash(t.danger.text()), () -> delete());
    final JButton go = Ui.solidPrimary("Mở", null, () -> go());
    final GroupTable table = new GroupTable("Workspace trên máy này", () -> told());
    private final JPanel cards = new JPanel(new CardLayout());
    private final MainPanel ui;
    private final TeamForm.Frame frame;
    private final Path open;
    private final Map<Path, Row> rows = new LinkedHashMap<>();
    /** The search that runs; a click on "Dừng" or closing the window ends it. */
    private volatile Object search0;
    private boolean ready;

    WorkspacesForm(MainPanel ui, TeamForm.Frame frame) {
        this.ui = ui;
        this.frame = frame;
        open = Path.of(ui.engine.workspaceLocation()).toAbsolutePath().normalize();
        table.free().columns(List.of(new Column("Workspace", 270, 160, 0), new Column("Số API", 80, 74, 100), new Column("Lưu lần cuối", 150, 120, 170), new Column("Tên thư mục", 150, 100, 260)));
        table.heads(this::head);
        Ui.onDoubleClick(table.table, this::go);
        Ui.key(table.table, "ENTER", this::go);
        Ui.key(table.table, "DELETE", () -> {
            if (delete.isEnabled()) {
                delete();
            }
        });
        Ui.onPopup(table.table, this::menu);
        search.onChange(q -> fill());
        OneRow top = new OneRow(Theme.CONTROL);
        top.setBorder(javax.swing.BorderFactory.createEmptyBorder());
        top.left(search);
        count.setMinimumSize(new Dimension(60, 1));
        top.left(count);
        top.right(scan);
        top.right(other);
        cards.setOpaque(false);
        cards.add(MainPanel.scroll(table.table), TABLE);
        cards.add(new EmptyState(t -> Icons.search(t.muted, 28), "Không có workspace nào khớp", "Đổi chữ tìm, hoặc tìm thêm trên máy.", Ui.secondaryBtn("Bỏ lọc", null, () -> search.setText(""))), NONE);
        cards.add(new EmptyState(t -> Icons.folder(t.muted, 28), "Đang đọc các workspace", "Mất vài giây khi thư mục nằm trên ổ mạng."), EMPTY);
        panel.setOpaque(false);
        panel.add(top, BorderLayout.NORTH);
        panel.add(cards, BorderLayout.CENTER);
        panel.setPreferredSize(new Dimension(10, Theme.current().scaled(430)));
        ready = true;
        told();
        ((CardLayout) cards.getLayout()).show(cards, EMPTY);
        read();
    }

    /** Again from the disk; what a search has found stays. */
    private void read() {
        List<Path> had = List.copyOf(rows.keySet());
        ui.background("dialog-workspaces", () -> {
            Map<Path, Row> l = new LinkedHashMap<>();
            for (List<Path> some : List.of(ui.carry.workspaces(), had)) {
                for (Path p : some) {
                    Row r = l.containsKey(p) ? null : Row.of(p);
                    if (r != null) {
                        l.put(r.dir(), r);
                    }
                }
            }
            return l;
        }, l -> {
            boolean first = rows.isEmpty();
            rows.clear();
            rows.putAll(l);
            fill();
            if (first && table.current() == null) {
                table.pick(open.toString());
            }
        });
    }

    // ------------------------------------------------------------------ the list
    private Group head(String project) {
        Row r = rows.values().stream().filter(x -> x.project().toString().equals(project)).findFirst().orElse(null);
        return new Group("", r == null ? project : r.projectName(), project, "", project.equals(ProjectStore.projectDirOf(open).toString()) ? Theme.current().accent : Theme.current().neutral, null, false);
    }

    private void fill() {
        if (!ready) {
            return;
        }
        String q = Text.fold(search.getText().trim());
        List<Row> l = rows.values().stream().filter(r -> q.isEmpty() || Text.fold(r.name() + "\n" + r.projectName() + "\n" + r.dir() + "\n" + r.what()).contains(q)).toList();
        Path mine = ProjectStore.projectDirOf(open);
        Map<Path, Long> last = new LinkedHashMap<>();
        l.forEach(r -> last.merge(r.project(), r.project().equals(mine) ? Long.MAX_VALUE : r.saved(), Math::max));
        List<Row> in = new ArrayList<>(l);                   // the open project, then the one worked on last
        in.sort(java.util.Comparator.comparing((Row r) -> last.get(r.project())).reversed().thenComparing(r -> r.project().toString()).thenComparing(r -> !r.what().isEmpty()).thenComparing(r -> Text.fold(r.name())));
        table.show(in.stream().map(this::line).toList());
        count.setText(l.size() == rows.size() ? HistoryPane.number(l.size()) + " workspace" : HistoryPane.number(l.size()) + " trên " + HistoryPane.number(rows.size()) + " workspace");
        ((CardLayout) cards.getLayout()).show(cards, l.isEmpty() ? rows.isEmpty() ? EMPTY : NONE : TABLE);
        told();
    }

    private Line line(Row r) {
        String more = r.dir().equals(open) ? r.what().isEmpty() ? "đang mở" : r.what() + ", đang mở" : r.what();
        return new Line(r.id(), r.project().toString(), List.of(Cell.bold(r.name(), more).by(Text.fold(r.name())), Cell.number(HistoryPane.number(r.apis()), r.apis()),
                Cell.of(r.saved() == 0 ? "Chưa lưu" : OverviewPage.when(r.saved())).by(-r.saved()), Cell.of(r.dir().getFileName().toString().equals(Workspaces.safe(r.name())) ? "" : r.dir().getFileName().toString())), r.dir().toString());
    }

    List<Row> picked() {
        return table.pickedIds().stream().map(Path::of).map(rows::get).filter(java.util.Objects::nonNull).toList();
    }

    private void told() {
        if (!ready) {
            return;
        }
        List<Row> l = picked();
        boolean one = l.size() == 1, mine = l.stream().anyMatch(r -> r.dir().equals(open));
        go.setEnabled(one && !mine);
        go.setToolTipText(one && mine ? "Đang mở workspace này" : null);
        where.setEnabled(one);
        delete.setEnabled(!l.isEmpty() && !mine);
        delete.setToolTipText(mine ? "Không xóa được workspace đang mở" : null);
        delete.setText(l.size() > 1 ? "Xóa " + l.size() + " workspace..." : "Xóa...");
    }

    private void menu(MouseEvent e) {
        List<Row> l = picked();
        if (l.isEmpty()) {
            return;
        }
        ClusterMenu m = ClusterMenu.popup().head(l.size() == 1 ? l.get(0).name() : l.size() + " workspace");
        m.cluster(Theme.Cluster.VIEW);
        m.item("Mở", Icons::folder, null, go.isEnabled(), this::go);
        m.item("Mở thư mục", Icons::folder, null, l.size() == 1, this::folder);
        m.item("Chép đường dẫn", (c, s) -> Icons.copy(c), () -> Ui.copyToClipboard(String.join("\n", l.stream().map(Row::id).toList())));
        m.cluster(Theme.Cluster.DANGER);
        m.item(delete.getText(), Icons::trash, null, delete.isEnabled(), this::delete);
        m.menu().show(e.getComponent(), e.getX(), e.getY());
    }

    // ------------------------------------------------------------------ what is done
    void go() {
        List<Row> l = picked();
        if (l.size() != 1 || l.get(0).dir().equals(open)) {
            return;
        }
        open(l.get(0).dir());
    }

    private void open(Path dir) {
        frame.work("Đang mở...", () -> {
            if (Workspaces.info(dir) == null) {
                throw new IllegalStateException("Không còn workspace ở " + dir);
            }
            return dir;
        }, d -> {
            frame.close();
            ui.openWorkspaceAt(d);
            ui.workspaces.rememberProject(ProjectStore.projectDirOf(d));
        });
    }

    private void folder() {
        List<Row> l = picked();
        if (l.size() == 1) {
            Ui.open(ui, l.get(0).dir());
        }
    }

    void delete() {
        List<Row> l = picked();
        if (l.isEmpty() || l.stream().anyMatch(r -> r.dir().equals(open))) {
            return;
        }
        StringBuilder s = new StringBuilder();
        for (Row r : l.subList(0, Math.min(8, l.size()))) {
            s.append(r.projectName()).append(" / ").append(r.name()).append(", ").append(HistoryPane.number(r.apis())).append(" API\n").append(r.dir()).append('\n');
        }
        String all = s + (l.size() > 8 ? "và " + (l.size() - 8) + " workspace nữa\n" : "") + "\nRequest, response, nhánh và nhãn trong đó mất hẳn, không lấy lại được.";
        if (!ui.confirmDialog("Xóa vĩnh viễn " + (l.size() == 1 ? "workspace " + l.get(0).name() : l.size() + " workspace") + "?\n" + all)) {
            return;
        }
        frame.work("Đang xóa...", () -> {
            List<Path> gone = new ArrayList<>();
            List<String> left = new ArrayList<>();
            for (Row r : l) {
                try {
                    if (Files.isDirectory(open) && Files.isSameFile(open, r.dir())) {
                        throw new IllegalStateException("đây là workspace đang mở, qua một đường dẫn khác.");
                    }
                    ui.workspaces.delete(r.dir());
                    gone.add(r.dir());
                } catch (java.io.IOException | RuntimeException e) {
                    left.add(r.name() + ": " + e.getMessage());
                    if (!Files.isDirectory(r.dir())) {
                        gone.add(r.dir());
                    }
                }
            }
            return Map.entry(gone, left);
        }, r -> {
            r.getKey().forEach(rows::remove);
            fill();
            String done = r.getKey().isEmpty() ? "" : "Đã xóa " + (r.getKey().size() == 1 ? "1 workspace." : r.getKey().size() + " workspace.");
            if (!done.isEmpty()) {
                ui.engine.log(done.substring(0, done.length() - 1) + ": " + String.join(", ", l.stream().filter(x -> r.getKey().contains(x.dir())).map(Row::name).toList()), null);
            }
            frame.say((done + " " + String.join(" ", r.getValue())).strip(), r.getValue().isEmpty() ? t -> t.success : t -> t.warning);
        });
    }

    /** A folder of the user's own choice: a workspace, a project, or a folder with several projects. */
    private void choose() {
        JFileChooser fc = Ask.fileChooser(ui.workspaces.root().toFile());
        fc.setDialogTitle("Chọn thư mục của dự án hoặc workspace");
        fc.setFileSelectionMode(JFileChooser.DIRECTORIES_ONLY);
        if (fc.showOpenDialog(SwingUtilities.getWindowAncestor(panel)) == JFileChooser.APPROVE_OPTION && fc.getSelectedFile() != null) {
            folder(fc.getSelectedFile().toPath());
        }
    }

    /** Opens the project of the folder at the workspace used last; several projects are only listed. */
    void folder(Path in) {
        Path d = in.toAbsolutePath().normalize();
        String last = ui.uiPrefs == null ? null : ui.uiPrefs.get("tmoc.project.last." + d);
        frame.work("Đang đọc thư mục...", () -> {
            List<Row> l = new ArrayList<>();
            if (Workspaces.info(d) != null) {
                l.add(Row.of(d));
            } else {
                Workspaces.inProject(d).forEach(i -> l.add(Row.of(i.dir())));
                if (l.isEmpty()) {
                    Workspaces.search(List.of(d), 2, () -> false, i -> l.add(Row.of(i.dir())), n -> { });
                }
            }
            l.removeIf(java.util.Objects::isNull);
            if (l.isEmpty()) {
                throw new IllegalStateException("Không có workspace nào trong " + d + ". Muốn tạo dự án ở đây thì dùng Dự án mới.");
            }
            return l;
        }, l -> {
            l.forEach(r -> rows.put(r.dir(), r));
            search.setText("");
            fill();
            Row at = l.stream().filter(r -> r.id().equals(last)).findFirst().orElse(l.get(0));
            table.pick(at.id());
            if (l.stream().map(Row::project).distinct().count() == 1 && !at.dir().equals(open)) {
                open(at.dir());
            } else {
                frame.say("Có " + l.size() + " workspace trong thư mục này. Chọn một dòng rồi bấm Mở.", null);
            }
        });
    }

    // ------------------------------------------------------------------ the search of the disk
    /** The usual places first, then every drive. */
    private List<Path> places() {
        List<Path> l = new ArrayList<>(List.of(ui.workspaces.root()));
        for (Path p : ui.workspaces.recentProjects()) {
            if (p.getParent() != null && p.getParent().getParent() != null) {
                l.add(p.getParent().getParent());
            }
        }
        Path home = Path.of(System.getProperty("user.home"));
        l.add(home);
        l.add(home.resolve("Library").resolve("CloudStorage"));
        File[] drives = File.listRoots();
        for (File f : drives == null ? new File[0] : drives) {
            l.add(f.toPath());
        }
        return l;
    }

    void scan() {
        scan(places());
    }

    void scan(List<Path> roots) {
        if (search0 != null) {
            search0 = null;
            scan.setEnabled(false);
            scan.setText("Đang dừng...");
            return;
        }
        Object me = new Object();
        search0 = me;
        scan.setText("Dừng tìm");
        int before = rows.size();
        long[] at = {System.nanoTime()};
        List<Row> fresh = new ArrayList<>();
        ui.background("dialog-workspaces-search", () -> {
            int[] n = {0};
            try {
                Workspaces.search(roots, 5, () -> search0 != me, i -> {
                    Row r = Row.of(i.dir());
                    if (r != null) {
                        synchronized (fresh) {
                            fresh.add(r);
                        }
                    }
                }, k -> {
                    n[0] = k;
                    if (System.nanoTime() - at[0] > 200_000_000L) {
                        at[0] = System.nanoTime();
                        SwingUtilities.invokeLater(() -> {
                            if (search0 == me) {
                                take(fresh);
                                frame.say("Đã xem " + HistoryPane.number(k) + " thư mục, thấy thêm " + (rows.size() - before) + " workspace.", null);
                            }
                        });
                    }
                });
            } catch (RuntimeException e) {
                return e;
            }
            return n[0];
        }, r -> {
            boolean stopped = search0 != me;
            search0 = null;
            scan.setEnabled(true);
            scan.setText("Tìm thêm trên máy");
            take(fresh);
            int more = rows.size() - before;
            frame.say(r instanceof RuntimeException e ? "Không tìm được: " + DialogFrame.message(e)
                    : (stopped ? "Đã dừng. " : "Đã xem " + HistoryPane.number((Integer) r) + " thư mục. ") + (more > 0 ? "Thấy thêm " + more + " workspace." : "Không thấy thêm workspace nào."),
                    r instanceof RuntimeException ? t -> t.danger : more > 0 ? t -> t.success : null);
        });
    }

    private void take(List<Row> fresh) {
        List<Row> l;
        synchronized (fresh) {
            l = List.copyOf(fresh);
            fresh.clear();
        }
        boolean more = false;
        for (Row r : l) {
            more |= rows.putIfAbsent(r.dir(), r) == null;
        }
        if (more) {
            fill();
        }
    }

    boolean searching() {
        return search0 != null;
    }

    void close() {
        search0 = null;
    }

    // ------------------------------------------------------------------ the window
    static WorkspacesForm open(MainPanel ui) {
        DialogFrame f = new DialogFrame(ui, "Mở dự án", "Đang mở " + ui.engine.workspaceName(), 860);
        WorkspacesForm w = new WorkspacesForm(ui, TeamForm.Frame.of(f));
        f.fill(w.panel, 0);
        f.left(w.where, w.delete).right(f.closeButton("Đóng"), w.go);
        f.onClose(w::close);
        f.begin(w.search).show();
        return w;
    }
}
