package themythofcrawl.ui;

import java.awt.BorderLayout;
import java.awt.Component;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.awt.Graphics;
import java.awt.event.KeyEvent;
import java.io.File;
import java.io.IOException;
import java.nio.file.FileVisitResult;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.SimpleFileVisitor;
import java.nio.file.attribute.BasicFileAttributes;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.function.Supplier;

import javax.swing.BorderFactory;
import javax.swing.DefaultListModel;
import javax.swing.JButton;
import javax.swing.JCheckBox;
import javax.swing.JComponent;
import javax.swing.JLabel;
import javax.swing.JList;
import javax.swing.JPanel;
import javax.swing.JRadioButton;
import javax.swing.JScrollPane;
import javax.swing.KeyStroke;
import javax.swing.ListCellRenderer;
import javax.swing.ListSelectionModel;

import themythofcrawl.app.Engine;
import themythofcrawl.model.QaItem;
import themythofcrawl.project.ClientRound;
import themythofcrawl.project.CoverageStats;
import themythofcrawl.project.ProjectData;
import themythofcrawl.project.ProjectStore;
import themythofcrawl.project.ProjectWorkbook;
import themythofcrawl.project.SheetDef;
import themythofcrawl.ui.kit.BarButton;
import themythofcrawl.ui.kit.EdgeCard;
import themythofcrawl.ui.kit.ThemedTable;
import themythofcrawl.ui.theme.Theme;

/**
 * V_16.17 "Xuất file": every file JCrawl makes, by who reads it. The user sees what is in a file before pressing the button, and finds the
 * files made lately below. EDT; the folder is read in the background.
 */
final class ExportPage {
    private static final String KEY = "tmoc.export.";
    private static final int KEPT = 30, SHOWN = 12;

    /**
     * @param id    kept as the last chosen one
     * @param group who reads it
     * @param holds what is in it, one line each
     * @param now   how much there is now
     * @param no    why it cannot be made now, "" = it can
     */
    record Kind(String id, String group, String name, String what, List<String> holds, Supplier<String> now, Supplier<String> no, String button, Runnable run,
                String other, Runnable otherRun) {
    }

    /** A file that was made. */
    record Made(Path file, long at, long size) {
    }

    final JPanel panel = new JPanel(new BorderLayout());
    final BarButton folder = new BarButton("Mở thư mục báo cáo").glyph((c, s) -> Icons.folder(c, s));
    final BarButton sheets = new BarButton("Sửa sheet và cột").glyph((c, s) -> Icons.sliders(c));
    final List<Kind> kinds;
    final DefaultListModel<Object> model = new DefaultListModel<>();
    final JList<Object> list = new JList<>(model);
    final EdgeCard card = new EdgeCard("", t -> t.accent);
    final EdgeCard files = new EdgeCard("Đã xuất gần đây", t -> t.slate);
    private final CardStack stack = new CardStack();
    private final CarryDialogs.Rows rows = new CarryDialogs.Rows(List.of("File", "Lúc", "Cỡ", "Nằm ở"), List.of());
    final ThemedTable table = new ThemedTable(rows);
    private final JButton openFile = Ui.secondaryBtn("Mở file", null, () -> made(false));
    private final JButton openDir = Ui.secondaryBtn("Mở thư mục có file", null, () -> made(true));

    private final MainPanel ui;
    private final Engine engine;
    private List<Made> lately = List.of();
    private boolean reading, again, stale;

    ExportPage(MainPanel ui) {
        this.ui = ui;
        engine = ui.engine;
        kinds = kinds();
        String group = "";
        for (Kind k : kinds) {
            if (!k.group().equals(group)) {
                group = k.group();
                model.addElement(group);
            }
            model.addElement(k);
        }
        list.setSelectionMode(ListSelectionModel.SINGLE_SELECTION);
        list.setCellRenderer(new KindLine());
        list.getAccessibleContext().setAccessibleName("Loại file");
        list.setSelectionModel(new javax.swing.DefaultListSelectionModel() {
            private static final long serialVersionUID = 1L;

            /** A heading is not a kind of file: the next one is meant, in the direction the user goes. */
            @Override
            public void setSelectionInterval(int a, int b) {
                int i = b;
                if (i >= 0 && i < model.size() && model.get(i) instanceof String) {
                    i += i < getMinSelectionIndex() && i > 0 ? -1 : 1;
                }
                super.setSelectionInterval(i, i);
            }
        });
        list.setSelectionMode(ListSelectionModel.SINGLE_SELECTION);
        list.addListSelectionListener(e -> {
            if (!e.getValueIsAdjusting() && picked() != null) {
                ui.uiPrefs.set(KEY + "kind", picked().id());
                show();
            }
        });
        list.getInputMap().put(KeyStroke.getKeyStroke(KeyEvent.VK_ENTER, 0), "none");
        JScrollPane left = MainPanel.scroll(list);
        left.setBorder(BorderFactory.createMatteBorder(0, 0, 0, 1, Theme.current().border));
        left.setPreferredSize(new Dimension(Theme.current().scaled(250), 100));
        left.setHorizontalScrollBarPolicy(JScrollPane.HORIZONTAL_SCROLLBAR_NEVER);
        stack.add(card, CardStack.WIDE);
        stack.add(files, CardStack.WIDE);
        JScrollPane right = MainPanel.scroll(stack);
        right.setBorder(BorderFactory.createEmptyBorder());
        right.setHorizontalScrollBarPolicy(JScrollPane.HORIZONTAL_SCROLLBAR_NEVER);
        panel.add(left, BorderLayout.WEST);
        panel.add(right, BorderLayout.CENTER);
        folder.setToolTipText("Thư mục bao-cao của dự án");
        folder.addActionListener(Ui.safe(e -> {
            if (ui.project.ready()) {
                Ui.open(ui, ui.project.store().folder("bao-cao"));
            } else {
                ui.info("Workspace này chưa nằm trên đĩa nên chưa có thư mục báo cáo.");
            }
        }));
        sheets.setToolTipText("Dùng cho báo cáo dự án, file tổng và Google Sheet");
        sheets.opens(() -> {
            ClusterMenu m = ClusterMenu.popup();
            if (ui.project.ready()) {
                m.item("Chọn sheet của báo cáo...", Icons::excel, () -> ProjectDialogs.sheets(ui));
                m.item("Chọn cột, đổi tên cột...", Icons::sliders, () -> ProjectDialogs.columns(ui, this::reload));
            } else {
                m.off("Workspace này chưa nằm trên đĩa", Icons::info, "");
            }
            return m.menu();
        });
        table.setSelectionMode(ListSelectionModel.SINGLE_SELECTION);
        table.getAccessibleContext().setAccessibleName("File đã xuất gần đây");
        CarryDialogs.style(table, 330, 120, 80, 260);
        table.getSelectionModel().addListSelectionListener(e -> buttons());
        Ui.onDoubleClick(table, () -> made(false));
        Ui.key(table, "ENTER", () -> made(false));
        panel.addHierarchyListener(e -> {
            if ((e.getChangeFlags() & java.awt.event.HierarchyEvent.SHOWING_CHANGED) != 0 && panel.isShowing()) {
                reload();
            }
        });
        String last = ui.uiPrefs.get(KEY + "kind");
        pick(kinds.stream().anyMatch(k -> k.id().equals(last)) ? last : kinds.get(0).id());
        show();
        files();
    }

    Component[] tools() {
        return new Component[] {folder, sheets};
    }

    // ------------------------------------------------------------------ what there is
    private List<Kind> kinds() {
        String client = "Gửi khách", team = "Nội bộ", tool = "Cho công cụ khác";
        Supplier<String> yes = () -> "", disk = () -> ui.project.ready() ? "" : "Workspace này chưa nằm trên đĩa.";
        List<Kind> l = new ArrayList<>();
        l.add(new Kind("qa-client", client, "Câu hỏi cho khách", "Khách trả lời ngay trong file rồi gửi lại, JCrawl đọc câu trả lời vào đúng câu.",
                List.of("Các câu bạn chọn, kèm ảnh", "Cột để khách ghi câu trả lời", "Không có lời nội bộ và ghi chú của nhóm"),
                () -> number(q -> q.kind() == QaItem.Kind.QA && q.status() == QaItem.Status.OPEN) + " câu mới, chưa gửi", disk, "Chọn câu và tạo file...", () -> {
                    ui.selectTab(ui.clientPage.panel);
                    ui.clientPage.prepare();
                }, null, null));
        l.add(new Kind("client", client, "Báo cáo cho khách", "Báo cáo của dự án bản dành cho khách. File vào một vòng gửi khách để nhận lại phản hồi.",
                List.of("Các tài khoản và sheet bạn chọn", "Câu hỏi và câu trả lời", "Không có nhật ký và ghi chú của nhóm"), this::project, disk,
                "Chọn nội dung và tạo file...", () -> ProjectDialogs.sendClient(ui), null, null));
        l.add(new Kind("project", team, "Báo cáo dự án", "Mọi tài khoản web, theo người, theo tài khoản. Gộp một file hoặc mỗi tài khoản một file.",
                List.of("Tổng quan, danh sách API, từng tài khoản", "Câu hỏi có ảnh, lỗi, nhật ký", "Sheet và cột sửa ở nút Sửa sheet và cột"), this::project, disk,
                "Chọn nội dung và xuất...", () -> ProjectDialogs.export(ui), null, null));
        l.add(new Kind("total", team, "File tổng của nhóm", "Một file Excel JCrawl tự cập nhật mỗi khi dự án thay đổi, mở lúc nào cũng mới.",
                List.of("Cùng sheet và cột với báo cáo dự án", "Nằm trong thư mục excel của dự án"), this::project, disk, "Mở file tổng", this::total, null, null));
        l.add(new Kind("file", team, "API và file chuẩn", "Các API của tài khoản đang mở, từng dòng file chuẩn đã gặp ở đâu, mấy lần.",
                List.of("Danh sách API kèm kết quả từng vai trò", "Từng dòng của file chuẩn, đã gặp hay chưa", "Các lần gặp, thống kê theo nhánh"),
                () -> engine.groups().size() + " API, " + (engine.targets() == null ? "chưa có file chuẩn" : ui.project.metText() + " đã gặp"), yes, "Xuất file Excel...", ui::exportExcel, null, null));
        l.add(new Kind("access", team, "Phân quyền", "Vai trò nào gọi được API nào, và các chỗ cần kiểm tra lại.",
                List.of("Các chỗ nghi sai quyền, mỗi chỗ một dòng", "Bảng vai trò với API"), () -> engine.groups().size() + " API, " + engine.roles().count() + " vai trò",
                yes, "Xuất file Excel...", () -> ui.matrix.exportExcel(), "Xuất JSON...", () -> ui.matrix.exportJson()));
        l.add(new Kind("bugs", team, "Lỗi đã đánh dấu", "Danh sách lỗi kèm mức độ, trạng thái, ai đánh dấu.", List.of("Mỗi lỗi một dòng: API, loại, mức độ, ghi chú"),
                () -> engine.bugRows().size() + " lỗi", () -> engine.bugRows().isEmpty() ? "Chưa đánh dấu lỗi nào." : "", "Xuất file Excel...", () -> ui.bugs.exportExcel(),
                "Xuất JSON...", () -> ui.bugs.exportJson()));
        l.add(new Kind("qa", team, "Hỏi đáp nội bộ", "Câu hỏi, câu trả lời và ghi chú cho nhóm đọc, có cả lời nội bộ.", List.of("Mỗi câu một dòng, ảnh đính kèm", "Chi tiết từng câu, nếu chọn"),
                () -> number(q -> true) + " câu và ghi chú", disk, "Chọn nội dung và xuất...", this::questions, null, null));
        l.add(new Kind("round", team, "Round trên server", "Những gì đang có trên server theo dõi của round đang mở, so với JCrawl.",
                List.of("Mỗi dòng của round: tên, người làm, ghi chú", "Chỗ khác với JCrawl, thay đổi gần đây"), () -> ui.tracking.items().size() + " dòng",
                () -> ui.tracking.items().isEmpty() ? "Chưa lấy round nào từ server." : "", "Xuất file Excel...", () -> ui.server.exportExcel(), "Mở trang Server", () -> ui.selectTab(ui.server.panel)));
        l.add(new Kind("text", team, "Báo cáo dạng chữ", "Nhánh và API theo thứ tự, mở bằng trình soạn thảo nào cũng được.", List.of("Từng nhánh, các API trong nhánh, kết quả"),
                () -> engine.groups().size() + " API", yes, "Xuất file chữ...", ui::exportHistory, null, null));
        l.add(new Kind("logger", tool, "File cho Logger++", "Nạp vào Logger++ để có lại đúng các lần gọi đã lưu. Không gửi lại gì lên trang web.",
                List.of("Request và response đã lưu của từng API", "Chọn được từng dòng trước khi xuất"), () -> engine.groups().size() + " API",
                () -> engine.groups().isEmpty() ? "Chưa có API nào." : "", "Chọn API và xuất...", () -> LoggerExportDialog.openGroups(ui, new ArrayList<>(engine.groups())),
                "Mở Danh sách đẩy", ui::openPushList));
        l.add(new Kind("json", tool, "JSON kết quả vai trò", "Kết quả của từng vai trò với từng API, cho script hay công cụ khác đọc.", List.of("Mỗi API một mục: method, path, nhánh, mã trả về theo vai trò"),
                () -> engine.groups().size() + " API", yes, "Xuất JSON...", ui::exportMatrix, null, null));
        return List.copyOf(l);
    }

    private ProjectData counted;
    private String count = "";

    private String project() {
        ProjectData d = ui.project.seen();
        if (d == null) {
            return "";
        }
        if (d != counted) {                                  // asked for on every tick
            counted = d;
            count = CoverageStats.of(d).rows() + " API, " + d.letters().size() + " tài khoản web, " + d.allQa().size() + " câu hỏi và ghi chú";
        }
        return count;
    }

    private int number(java.util.function.Predicate<QaItem> which) {
        ProjectData d = ui.project.seen();
        return d == null ? (int) engine.groups().stream().flatMap(g -> g.qa().stream()).filter(which).count()
                : (int) d.allQa().stream().map(ProjectData.QaRef::item).filter(which).count();
    }

    // ------------------------------------------------------------------ the one that is picked
    Kind picked() {
        return list.getSelectedValue() instanceof Kind k ? k : null;
    }

    /** Opens the page at this kind of file: for the export buttons elsewhere. */
    void open(String id) {
        ui.selectTab(panel);
        pick(id);
    }

    void pick(String id) {
        for (int i = 0; i < model.size(); i++) {
            if (model.get(i) instanceof Kind k && k.id().equals(id)) {
                list.setSelectedIndex(i);
                list.ensureIndexIsVisible(i);
            }
        }
    }

    private String said = "";

    /** What is in the file, and the button. */
    void show() {
        Kind k = picked();
        if (k == null) {
            return;
        }
        String no = k.no().get(), now = k.now().get(), all = k.id() + "|" + no + "|" + now + "|" + Theme.current().dark;
        if (all.equals(said)) {
            return;
        }
        said = all;
        SidePane.Stack s = new SidePane.Stack();
        JLabel name = new JLabel(k.name());
        name.setFont(Theme.current().boldFont.deriveFont(Theme.current().boldFont.getSize2D() + 1.5f));
        s.add(name);
        s.add(SidePane.text(k.what(), t -> t.baseFont, null));
        for (String h : k.holds()) {
            JLabel l = new JLabel(h);
            l.setIcon(Icons.themed(t -> Icons.check(t.success.text(), 13)));
            l.setIconTextGap(Theme.SPACE_2);
            s.add(l);
        }
        if (!no.isEmpty() || !now.isEmpty()) {
            s.add(SidePane.text(no.isEmpty() ? "Hiện có " + now + "." : no, t -> t.baseFont, no.isEmpty() ? t -> t.neutral : t -> t.warning));
        }
        JButton go = Ui.solidPrimary(k.button(), null, () -> {
            k.run().run();
            reload();
        });
        go.setEnabled(no.isEmpty());
        go.putClientProperty(Reachable.NOT_LISTED, Boolean.TRUE);        // each kind has its own line in Ctrl+K
        JPanel does = new JPanel(new FlowLayout(FlowLayout.LEFT, 0, 0));
        does.setOpaque(false);
        does.setBorder(BorderFactory.createEmptyBorder(Theme.SPACE_2, 0, 0, 0));
        does.add(go);
        if (k.other() != null) {
            JButton other = Ui.secondaryBtn(k.other(), null, k.otherRun());
            other.setEnabled(no.isEmpty() || k.id().equals("round"));
            JPanel gap = new JPanel(new BorderLayout());
            gap.setOpaque(false);
            gap.setBorder(BorderFactory.createEmptyBorder(0, Theme.SPACE_2, 0, 0));
            gap.add(other);
            does.add(gap);
        }
        s.add(does);
        card.name(k.group());
        card.put(s);
        stack.revalidate();
        stack.repaint();
    }

    // ------------------------------------------------------------------ files made
    /** A file was written at a place the user chose. */
    void wrote(File f) {
        Set<String> all = new LinkedHashSet<>();
        all.add(f.getAbsolutePath());
        all.addAll(chosen());
        ui.uiPrefs.set(KEY + "files", String.join("\n", all.stream().limit(KEPT).toList()));
    }

    private List<String> chosen() {
        String s = ui.uiPrefs.get(KEY + "files");
        return s == null || s.isBlank() ? List.of() : List.of(s.split("\n"));
    }

    /** Another workspace: its folder of files, its numbers. */
    void follow() {
        lately = List.of();
        files();
        stale = true;
        refreshIfVisible();
    }

    void refreshIfVisible() {
        if (panel.isShowing()) {
            if (stale) {
                reload();
            } else {
                show();
            }
        }
    }

    void reload() {
        stale = false;
        show();
        if (reading) {
            again = true;
            return;
        }
        reading = true;
        Path reports = ui.project.ready() ? ui.project.store().dir().resolve("bao-cao") : null;
        List<String> own = chosen();
        ui.background("export-files", () -> made(reports, own), l -> {
            reading = false;
            lately = l;
            files();
            show();
            if (again) {
                again = false;
                reload();
            }
        });
    }

    /** Newest first. Not for the EDT. */
    static List<Made> made(Path reports, List<String> own) {
        Set<Path> all = new LinkedHashSet<>();
        own.forEach(x -> {
            try {
                all.add(Path.of(x).toAbsolutePath().normalize());
            } catch (java.nio.file.InvalidPathException e) {
                // from another system
            }
        });
        if (reports != null && Files.isDirectory(reports)) {
            try {
                Files.walkFileTree(reports, Set.of(), 5, new SimpleFileVisitor<>() {
                    @Override
                    public FileVisitResult preVisitDirectory(Path d, BasicFileAttributes a) {
                        String n = String.valueOf(d.getFileName());
                        return n.equals(ClientRound.ORIGINAL) ? FileVisitResult.SKIP_SUBTREE : FileVisitResult.CONTINUE;       // what was sent, kept to compare with
                    }

                    @Override
                    public FileVisitResult visitFile(Path f, BasicFileAttributes a) {
                        String n = f.getFileName().toString().toLowerCase(Locale.ROOT);
                        if (a.isRegularFile() && !n.startsWith("~$") && (n.endsWith(".xlsx") || n.endsWith(".md") || n.endsWith(".txt") || n.endsWith(".csv") || n.endsWith(".jsonl"))) {
                            all.add(f.toAbsolutePath().normalize());
                        }
                        return FileVisitResult.CONTINUE;
                    }

                    @Override
                    public FileVisitResult visitFileFailed(Path f, IOException e) {
                        return FileVisitResult.CONTINUE;
                    }
                });
            } catch (IOException e) {
                // what was found so far
            }
        }
        List<Made> out = new ArrayList<>();
        for (Path p : all) {
            try {
                BasicFileAttributes a = Files.readAttributes(p, BasicFileAttributes.class);
                if (a.isRegularFile()) {
                    out.add(new Made(p, a.lastModifiedTime().toMillis(), a.size()));
                }
            } catch (IOException e) {
                // moved or deleted
            }
        }
        out.sort(Comparator.comparingLong(Made::at).reversed());
        return out.stream().limit(SHOWN).toList();
    }

    private void files() {
        Made was = one();
        Path root = ui.project.ready() ? ui.project.store().dir().toAbsolutePath().normalize() : null;
        rows.set(lately.stream().map(m -> List.<Object>of(m.file().getFileName().toString(), OverviewPage.when(m.at()), CarryDialogs.size(m.size()),
                root != null && m.file().startsWith(root) ? root.relativize(m.file().getParent()).toString().replace('\\', '/') : String.valueOf(m.file().getParent()))).toList());
        if (lately.isEmpty()) {
            files.put(SidePane.text("Chưa có file nào. File xuất ra sẽ nằm ở đây để mở lại.", t -> t.baseFont, t -> t.neutral));
        } else {
            JPanel p = new JPanel(new BorderLayout(0, Theme.SPACE_2));
            p.setOpaque(false);
            JPanel t = new JPanel(new BorderLayout());
            t.add(table.getTableHeader(), BorderLayout.NORTH);
            t.add(table, BorderLayout.CENTER);
            t.setBorder(BorderFactory.createLineBorder(Theme.current().border));
            p.add(t, BorderLayout.CENTER);
            JPanel does = Ui.flow(FlowLayout.LEFT, openFile, openDir);
            does.setOpaque(false);
            p.add(does, BorderLayout.SOUTH);
            files.put(p);
            for (int i = 0; i < lately.size(); i++) {
                if (was != null && lately.get(i).file().equals(was.file())) {
                    table.setRowSelectionInterval(i, i);
                }
            }
        }
        buttons();
        stack.revalidate();
        stack.repaint();
        ui.shell.words(panel, lately.isEmpty() ? "" : lately.size() + " file gần đây");
    }

    private Made one() {
        int i = table.getSelectedRow();
        return i < 0 || table.convertRowIndexToModel(i) >= lately.size() ? null : lately.get(table.convertRowIndexToModel(i));
    }

    private void buttons() {
        openFile.setEnabled(one() != null);
        openDir.setEnabled(one() != null);
    }

    private void made(boolean dir) {
        Made m = one();
        if (m == null) {
            Ui.hint(table, "Bôi một file trước");
        } else {
            Ui.open(ui, dir ? m.file().getParent() : m.file());
        }
    }

    private void total() {
        Path f = ui.project.store().mirrorFile();
        if (Files.isRegularFile(f)) {
            Ui.open(ui, f);
        } else {
            ui.project.syncSoon();
            ui.flash("Đang tạo " + f.getFileName() + ", bấm lại sau vài giây");
        }
    }

    // ------------------------------------------------------------------ questions for the team
    void questions() {
        if (!ui.project.ready()) {
            ui.info("Workspace này chưa nằm trên đĩa.");
            return;
        }
        ProjectService ps = ui.project;
        DialogFrame f = new DialogFrame(ui, "Xuất hỏi đáp nội bộ", "File này có cả lời nội bộ, đừng gửi cho khách. Gửi khách thì dùng loại Câu hỏi cho khách.", 560);
        JCheckBox qa = box("Câu hỏi", true), info = box("Ghi chú", true), detail = box("Chi tiết từng câu, mỗi câu một khối có ảnh", true), report = box("Thêm sheet Tổng quan và Tổng hợp", false);
        JRadioButton every = new JRadioButton("Mọi tài khoản của dự án", true), mine = new JRadioButton("Chỉ tài khoản đang mở, " + ps.config().accountDisplay(ps.myLetter()));
        javax.swing.ButtonGroup g = new javax.swing.ButtonGroup();
        for (JRadioButton b : List.of(every, mine)) {
            b.setOpaque(false);
            g.add(b);
        }
        f.add(titled("Trong file có", qa, info, detail, report), Theme.SPACE_3);
        f.add(titled("Lấy từ", every, mine), Theme.SPACE_2);
        JButton go = Ui.solidPrimary("Chọn chỗ lưu và xuất...", null, () -> {
            List<SheetDef> sheets = new ArrayList<>();
            if (report.isSelected()) {
                sheets.add(SheetDef.of(SheetDef.Type.OVERVIEW));
                sheets.add(SheetDef.of(SheetDef.Type.SUMMARY));
            }
            if (qa.isSelected()) {
                sheets.add(SheetDef.of(SheetDef.Type.QA));
            }
            if (info.isSelected()) {
                sheets.add(SheetDef.of(SheetDef.Type.INFO));
            }
            if (detail.isSelected()) {
                sheets.add(SheetDef.of(SheetDef.Type.QA_DETAIL));
            }
            if (sheets.isEmpty()) {
                f.wrong("Chọn ít nhất một thứ để xuất.");
                return;
            }
            File to = ui.save(ps.store().reportsDir("qa").resolve("HoiDap_" + ProjectStore.safe(ps.config().name) + ".xlsx").toString(), "Excel (.xlsx)", "xlsx");
            if (to == null) {
                return;
            }
            boolean one = mine.isSelected();
            f.work("Đang xuất", () -> {
                ProjectData d = ps.buildNow();
                var sync = ps.sync();
                ProjectWorkbook.Options o = new ProjectWorkbook.Options(one ? List.of(ps.myLetter()) : d.letters(), "Q&A", true, 320, false, List.of(),
                        sync == null ? null : sync::remoteImage, ps.config().name);
                Files.write(to.toPath(), ProjectWorkbook.xlsx(d, sheets, o));
                return to;
            }, x -> {
                f.close();
                wrote(x);
                done(x, x.getName());
            });
        });
        f.right(f.closeButton("Hủy"), go);
        f.show();
    }

    /** After a file was written: the file can be opened from the message. */
    void done(File f, String what) {
        engine.log("Đã xuất " + f.getAbsolutePath(), null);
        ui.toastPane.showUndoToast("Đã xuất " + what, "Mở file", () -> Ui.open(ui, f.toPath()));
        reload();
    }

    private static JCheckBox box(String s, boolean on) {
        JCheckBox b = new JCheckBox(s, on);
        b.setOpaque(false);
        return b;
    }

    private static JComponent titled(String name, JComponent... cs) {
        SidePane.Stack s = new SidePane.Stack();
        s.add(Ui.bold(name));
        for (JComponent c : cs) {
            s.add(c);
        }
        return s;
    }

    // ------------------------------------------------------------------ the list at the left
    private static final class KindLine extends JLabel implements ListCellRenderer<Object> {
        private static final long serialVersionUID = 1L;
        private boolean on, head;

        @Override
        public Component getListCellRendererComponent(JList<?> l, Object v, int i, boolean sel, boolean focus) {
            Theme t = Theme.current();
            head = v instanceof String;
            on = sel && !head;
            setText(v instanceof Kind k ? k.name() : String.valueOf(v));
            setFont(head ? t.smallFont : on ? t.boldFont : t.baseFont);
            setForeground(head ? t.muted : on ? t.accent.text() : t.fg);
            setBorder(BorderFactory.createEmptyBorder(head && i > 0 ? Theme.SPACE_3 : 0, Theme.SPACE_4, 0, Theme.SPACE_2));
            setVerticalAlignment(head ? BOTTOM : CENTER);
            setPreferredSize(new Dimension(100, t.scaled(head ? i > 0 ? 38 : 28 : 32)));
            getAccessibleContext().setAccessibleName(getText());
            return this;
        }

        @Override
        protected void paintComponent(Graphics g) {
            Theme t = Theme.current();
            g.setColor(on ? t.rowPick : t.surface);
            g.fillRect(0, 0, getWidth(), getHeight());
            if (on) {
                g.setColor(t.accent.base());
                g.fillRect(0, 0, t.scaled(3), getHeight());
            }
            super.paintComponent(g);
        }
    }
}
