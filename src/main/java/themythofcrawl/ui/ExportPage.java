package themythofcrawl.ui;

import java.awt.BorderLayout;
import java.awt.CardLayout;
import java.awt.Component;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.awt.Graphics;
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
import javax.swing.JLabel;
import javax.swing.JList;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.ListCellRenderer;
import javax.swing.ListSelectionModel;
import javax.swing.SwingUtilities;

import themythofcrawl.app.Engine;
import themythofcrawl.export.ExportDraft;
import themythofcrawl.export.ExportOut;
import themythofcrawl.export.ExportSet;
import themythofcrawl.export.ExportSpec;
import themythofcrawl.export.ExportStore;
import themythofcrawl.model.QaItem;
import themythofcrawl.project.ClientRound;
import themythofcrawl.project.CoverageStats;
import themythofcrawl.project.ProjectData;
import themythofcrawl.project.ProjectStore;
import themythofcrawl.project.ProjectSync;
import themythofcrawl.project.Questions;
import themythofcrawl.ui.kit.BarButton;
import themythofcrawl.ui.kit.Drawn;
import themythofcrawl.ui.kit.EdgeCard;
import themythofcrawl.ui.kit.LinkButton;
import themythofcrawl.ui.kit.OneRow;
import themythofcrawl.ui.kit.ThemedList;
import themythofcrawl.ui.theme.Theme;

/**
 * V_16.17 "Xuất file": every file JCrawl makes, by who reads it. V_16.18: what a file of the project holds is picked here, with the rows it will
 * have below, and it is looked through before it is written. The files made lately stand at the bottom. EDT; the folder is read in the background.
 */
final class ExportPage {
    private static final String KEY = "tmoc.export.";
    private static final int KEPT = 30, SHOWN = 12, LINES = 3;
    private static final String CLIENT = "Gửi khách", TEAM = "Nội bộ", SETS = "Nhiều file một lần", HERE = "Từ từng trang", TOOL = "Cho công cụ khác";

    /**
     * @param id     kept as the last chosen one
     * @param design the design of a file of the project, "" = another kind of file
     * @param group  who reads it
     * @param brief  what stands below the name in the list
     * @param holds  what is in it, one line each
     * @param now    how much there is now
     * @param no     why it cannot be made now, "" = it can
     */
    record Kind(String id, String design, String group, String name, String brief, String what, List<String> holds, Supplier<String> now, Supplier<String> no, String button,
                Runnable run, String other, Runnable otherRun) {
    }

    /** A file that was made. */
    record Made(Path file, long at, long size) {
    }

    final JPanel panel = new JPanel(new BorderLayout());
    final BarButton design = new BarButton("Mẫu").glyph((c, s) -> Icons.sliders(c));
    /** What else can be done with the file that is picked: another format, or the page it is of. */
    final BarButton also = new BarButton("");
    final BarButton quick = new BarButton("Xuất nhanh như lần trước").glyph((c, s) -> Icons.refresh(c, s));
    final BarButton web = new BarButton("Mở trên web").glyph(Icons::globe);
    final BarButton go = new BarButton("Duyệt và xuất file...").glyph((c, s) -> Icons.download(c, s)).look(BarButton.Look.SOLID, t -> t.accent);
    final ExportFiles designs;
    final ExportForm form;
    final SetForm sets;
    /** Those of JCrawl itself; the user's own designs come behind them, see {@link #all}. */
    final List<Kind> kinds;
    final DefaultListModel<Object> model = new DefaultListModel<>();
    final ThemedList<Object> list = new ThemedList<>(model);
    final EdgeCard card = new EdgeCard("", t -> t.accent);
    private final CardLayout cards = new CardLayout();
    private final JPanel right = new JPanel(cards);
    private final CardStack stack = new CardStack();
    private final SidePane.Stack files = new SidePane.Stack(0);
    private final JPanel band = new JPanel(new BorderLayout());

    private final MainPanel ui;
    private final Engine engine;
    private List<Made> lately = List.of();
    private boolean reading, again, stale, filling, writing;
    /** Only one file is looked through at a time. */
    ReviewDialog review;

    ExportPage(MainPanel ui) {
        this.ui = ui;
        engine = ui.engine;
        designs = new ExportFiles(ui);
        kinds = kinds();
        form = new ExportForm(ui, designs, this::buttons);
        sets = new SetForm(ui, this);
        fillKinds();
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
            if (!e.getValueIsAdjusting() && picked() != null && !filling) {
                ui.uiPrefs.set(KEY + "kind", picked().id());
                show();
            }
        });
        list.addMouseListener(new java.awt.event.MouseAdapter() {
            @Override
            public void mousePressed(java.awt.event.MouseEvent e) {
                menu(e);
            }

            @Override
            public void mouseReleased(java.awt.event.MouseEvent e) {
                menu(e);
            }

            private void menu(java.awt.event.MouseEvent e) {
                int i = e.isPopupTrigger() ? list.locationToIndex(e.getPoint()) : -1;
                if (i >= 0 && model.get(i) instanceof Kind k && (!k.design().isEmpty() || k.group().equals(SETS)) && designs.here()) {
                    list.setSelectedIndex(i);
                    designMenu().show(list, e.getX(), e.getY());
                }
            }
        });
        Ui.key(list, "ENTER", () -> {
            if (go.isVisible() && go.isEnabled()) {
                go.doClick(0);
            }
        });
        JScrollPane left = MainPanel.scroll(list);
        left.setBorder(BorderFactory.createMatteBorder(0, 0, 0, 1, Theme.current().border));
        left.setPreferredSize(new Dimension(Theme.current().scaled(268), 100));
        left.setHorizontalScrollBarPolicy(JScrollPane.HORIZONTAL_SCROLLBAR_NEVER);
        stack.add(card, CardStack.WIDE);
        JScrollPane other = MainPanel.scroll(stack);
        other.setBorder(BorderFactory.createEmptyBorder());
        other.setHorizontalScrollBarPolicy(JScrollPane.HORIZONTAL_SCROLLBAR_NEVER);
        right.add(form.panel, "form");
        right.add(sets.panel, "sets");
        right.add(other, "other");
        band.add(files);
        JPanel main = new JPanel(new BorderLayout());
        main.add(right, BorderLayout.CENTER);
        main.add(band, BorderLayout.SOUTH);
        panel.add(left, BorderLayout.WEST);
        panel.add(main, BorderLayout.CENTER);
        looks();
        design.setToolTipText("Lưu thành mẫu mới, dùng cho cả dự án, về như có sẵn");
        design.opens(this::designMenu);
        design.putClientProperty(Reachable.NOT_LISTED, Boolean.TRUE);
        also.putClientProperty(Reachable.NOT_LISTED, Boolean.TRUE);
        also.addActionListener(Ui.safe(e -> picked().otherRun().run()));
        quick.addActionListener(Ui.safe(e -> quick()));
        go.addActionListener(Ui.safe(e -> review()));
        web.setToolTipText("Sửa bảng của file này trong trình duyệt, chỉ mở được trên máy này");
        web.addActionListener(Ui.safe(e -> ui.web.openSheet(picked().design())));
        designs.onChange(this::follows);
        ui.tracking.addListener(this::elsewhere);
        ui.compare.onChange(this::elsewhere);
        ui.pushList.addListener(() -> SwingUtilities.invokeLater(this::elsewhere));
        ui.project.addListener(() -> {
            elsewhere();
            designs.again();
            if (panel.isShowing()) {
                form.read(false);
                if (picked() != null && (picked().id().equals("total") || picked().group().equals(SETS))) {
                    show();
                }
            }
        });
        panel.addHierarchyListener(e -> {
            if ((e.getChangeFlags() & java.awt.event.HierarchyEvent.SHOWING_CHANGED) != 0 && panel.isShowing()) {
                reload();
            }
        });
        String last = ui.uiPrefs.get(KEY + "kind");
        pick(last != null && all().stream().anyMatch(k -> k.id().equals(last)) ? last : kinds.get(0).id());
        show();
        files();
    }

    /** Something a file that is open may be made from has changed. */
    void elsewhere() {
        if (review != null) {
            review.changed();
        }
        ui.web.sheets.changed();
    }

    private void looks() {
        Theme t = Theme.current();
        band.setBackground(t.surfaceAlt);
        band.setBorder(BorderFactory.createCompoundBorder(BorderFactory.createMatteBorder(1, 0, 0, 0, t.border), BorderFactory.createEmptyBorder(6, Theme.SPACE_4, 8, Theme.SPACE_4)));
    }

    Component[] tools() {
        return new Component[] {also, design, web, quick, go};
    }

    // ------------------------------------------------------------------ the kinds in the list
    /** Every kind in its place: the user's own designs stand behind those of the same reader. */
    List<Kind> all() {
        List<Kind> l = new ArrayList<>();
        for (String g : List.of(CLIENT, TEAM, SETS, HERE, TOOL)) {
            if (g.equals(SETS)) {
                (designs.sets().isEmpty() ? ExportSet.usual() : designs.sets()).forEach(s -> l.add(several(s)));
            }
            kinds.stream().filter(k -> k.group().equals(g)).forEach(l::add);
            for (ExportStore.Kept k : designs.kept()) {
                ExportSpec s = k.spec();
                if (g.equals(s.client() ? CLIENT : TEAM) && designs.more(k)) {
                    l.add(own(k));
                }
            }
        }
        return l;
    }

    private Kind several(ExportSet s) {
        long n = s.designs().stream().filter(d -> ExportStore.usual(d, ExportFiles.config(ui)) != null || designs.get(d) != null).count();
        return new Kind("set:" + s.id(), "", SETS, s.name(), (n == 0 ? "Chưa chọn file nào" : n + " file") + (s.lang().isEmpty() ? "" : s.lang().equals("en") ? ", English" : ", tiếng Việt"),
                "Bấm một lần ra mọi file bạn chọn, vào cùng một thư mục.", List.of("Số liệu của các file lấy cùng một lúc nên khớp nhau", "File gửi khách vẫn mở cửa sổ duyệt trước khi ra file"),
                () -> "", () -> ui.project.ready() ? "" : "Workspace này chưa nằm trên đĩa.", "Xuất...", this::several, null, null);
    }

    /** The set that is picked, null = something else. */
    private ExportSet set() {
        Kind k = picked();
        return k == null || !k.group().equals(SETS) ? null : designs.set(k.id().substring(4));
    }

    private void several() {
        if (set() != null) {
            sets.run();
        }
    }

    private Kind own(ExportStore.Kept k0) {
        ExportSpec s = k0.spec();
        String whose = designs.whose(k0);
        Kind from = kinds.stream().filter(k -> k.design().equals(ExportFiles.nearest(s))).findFirst().orElseThrow();
        return new Kind(s.id(), s.id(), s.client() ? CLIENT : TEAM, s.name(), (whose.startsWith("của") ? "Mẫu " + whose.replace(", bạn đã sửa", "") : "Mẫu của bạn") + ", " + from.name().toLowerCase(Locale.ROOT), from.what(), from.holds(), from.now(), from.no(), from.button(), from.run(), null, null);
    }

    private void fillKinds() {
        List<Object> l = new ArrayList<>();
        String group = "";
        for (Kind k : all()) {
            if (!k.group().equals(group)) {
                group = k.group();
                l.add(group);
            }
            l.add(k);
        }
        boolean same = l.size() == model.size();
        for (int i = 0; same && i < l.size(); i++) {
            same = l.get(i) instanceof Kind k ? model.get(i) instanceof Kind m && k.id().equals(m.id()) && k.name().equals(m.name()) && k.brief().equals(m.brief()) : l.get(i).equals(model.get(i));
        }
        if (same) {
            return;
        }
        Kind was = picked();
        filling = true;
        try {
            model.clear();
            l.forEach(model::addElement);
            if (was != null) {
                pick(was.id());
            }
        } finally {
            filling = false;
        }
    }

    /** The designs were read, or one of them was changed, made or deleted. */
    private void follows() {
        fillKinds();
        String last = ui.uiPrefs.get(KEY + "kind");
        if (picked() == null || last != null && !picked().id().equals(last) && all().stream().anyMatch(k -> k.id().equals(last))) {
            pick(last != null && all().stream().anyMatch(k -> k.id().equals(last)) ? last : kinds.get(0).id());      // the one of before was a design that had to be read first
        }
        said = "";
        show();
    }

    // ------------------------------------------------------------------ what there is
    private List<Kind> kinds() {
        Supplier<String> yes = () -> "", disk = () -> ui.project.ready() ? "" : "Workspace này chưa nằm trên đĩa.";
        Runnable open = this::review;
        String look = "Duyệt và xuất file...";
        List<Kind> l = new ArrayList<>();
        l.add(new Kind("qa-client", ExportSpec.ASK, CLIENT, "Hỏi đáp", "Câu hỏi kèm ảnh, chỗ cho khách trả lời", "Khách trả lời ngay trong file rồi gửi lại, JCrawl đọc câu trả lời vào đúng câu.",
                List.of("Các câu chưa gửi, kèm ảnh", "Cột để khách ghi câu trả lời", "Không có lời nội bộ và ghi chú của nhóm"),
                () -> ui.clientPage.candidates().size() + " câu mới, chưa gửi", disk, look, open, null, null));
        l.add(new Kind("client", ExportSpec.REPORT, CLIENT, "Báo cáo cho khách", "Tổng quan, API đã test, hỏi đáp", "Báo cáo của dự án bản dành cho khách. File vào một vòng gửi khách để nhận lại phản hồi.",
                List.of("Các tài khoản và sheet bạn chọn", "Câu hỏi và câu trả lời", "Không có nhật ký và ghi chú của nhóm"), this::project, disk, look, open, null, null));
        l.add(new Kind("fill", "", CLIENT, "Điền vào file của khách", "Kết quả vào đúng cột file khách đưa", "Khách đưa file Excel và muốn nhận lại đúng file đó: JCrawl điền kết quả vào cột bạn chọn, trong một bản sao.",
                List.of("Màu, công thức, sheet khác và ô đã có chữ giữ nguyên", "Xem trước từng dòng rồi mới xuất, lần sau tự nhớ cột nào điền gì", "Không có cột nội bộ, trừ khi bạn tự chọn"),
                () -> engine.targets() == null ? "" : "file chuẩn " + engine.targets().source(), disk, "Chọn cột và xuất...", () -> FillDialog.open(ui), null, null));
        l.add(new Kind("project", ExportSpec.TEAM, TEAM, "Báo cáo dự án", "Mọi tài khoản, chênh lệch, hỏi đáp", "Mọi tài khoản web, theo người, theo tài khoản. Gộp một file hoặc mỗi tài khoản một file.",
                List.of("Tổng quan, danh sách API, từng tài khoản", "Câu hỏi có ảnh, lỗi, nhật ký"), this::project, disk, look, open, null, null));
        l.add(new Kind("day", ExportSpec.DAY, TEAM, "Báo cáo cuối ngày", "Hôm nay làm gì, còn gì chờ", "Những gì đã làm trong một ngày, khỏi tự tổng hợp: API mới, kết quả đổi, câu hỏi, việc còn chờ.",
                List.of("Số liệu của ngày và từng tài khoản", "API mới, kết quả nào đổi từ gì sang gì", "Câu mới hỏi, câu vừa có trả lời, việc còn chờ"), this::project, disk, look, open, null, null));
        l.add(new Kind("qa", ExportSpec.TEAM_ASK, TEAM, "Hỏi đáp nội bộ", "Có cả lời nội bộ, đừng gửi khách", "Câu hỏi, câu trả lời và ghi chú cho nhóm đọc, có cả lời nội bộ.",
                List.of("Mỗi câu một dòng, ảnh đính kèm", "Chi tiết từng câu, nếu chọn"), () -> number(q -> true) + " câu và ghi chú", disk, look, open, null, null));
        l.add(new Kind("total", "", TEAM, "File tổng của nhóm", "Tự cập nhật khi dự án thay đổi", "Một file Excel JCrawl tự cập nhật mỗi khi dự án thay đổi, mở lúc nào cũng mới.",
                List.of("Sheet và cột chung của dự án, đổi ở Báo cáo dự án, nút Mẫu", "Gõ thẳng vào file được: trạng thái, ghi chú, câu trả lời. JCrawl hỏi rồi mới lấy vào dự án",
                        "Nằm trong thư mục excel của dự án"), this::whole, disk, "Mở file tổng", this::total, "Xem chỗ sửa tay...", () -> HandDialog.open(ui)));
        l.add(new Kind("all", ExportSpec.ALL, TEAM, "Tất cả báo cáo", "Một file, mỗi báo cáo một sheet", "Gom mọi báo cáo vào một file, mỗi báo cáo một sheet, theo thứ tự bạn xếp. Sheet đầu là mục lục, bấm vào tên là tới sheet đó.",
                List.of("Báo cáo dự án, phân quyền, lỗi, độ phủ, round trên server", "Báo cáo nào chưa có số liệu thì không có sheet"), this::project, disk, look, open, null, null));
        l.add(here("file", ExportSpec.FILES, "API và file chuẩn", "Dòng nào đã gặp, dòng nào chưa", "Các API của tài khoản đang mở, từng dòng file chuẩn đã gặp ở đâu, mấy lần.",
                List.of("Danh sách API kèm kết quả từng vai trò", "Từng dòng của file chuẩn, đã gặp hay chưa", "Các lần gặp, chỗ của từng API trên cây"),
                () -> engine.groups().size() + " API, " + (engine.targets() == null ? "chưa có file chuẩn" : ui.project.metText() + " đã gặp"), yes, null, null));
        l.add(here("listed", ExportSpec.LISTED, "Danh sách API đang xem", "Đúng dòng và cột trên trang đó", "Bảng của trang Danh sách API như đang mở: góc nhìn, bộ lọc, cột và thứ tự.",
                List.of("Đúng các dòng đang thấy, theo thứ tự đang thấy", "Đúng các cột đang mở"), () -> ui.listPage.asShown() == null ? "" : ui.listPage.asShown().rows().size() + " dòng",
                () -> ui.listPage.asShown() == null ? "Mở trang Danh sách API một lần để có bảng này." : "", "Mở Danh sách API", () -> ui.selectTab(ui.listPage.panel)));
        l.add(here("access", ExportSpec.ACCESS, "Phân quyền", "Vai trò nào gọi được API nào", "Vai trò nào gọi được API nào, và các chỗ cần kiểm tra lại.",
                List.of("Các chỗ nghi sai quyền, mỗi chỗ một dòng", "Bảng vai trò với API"), () -> engine.groups().size() + " API, " + engine.roles().count() + " vai trò",
                yes, "Xuất JSON...", () -> ui.matrix.exportJson()));
        l.add(here("bugs", ExportSpec.BUGS, "Lỗi đã đánh dấu", "Theo mức độ, ai đánh dấu", "Danh sách lỗi kèm mức độ, trạng thái, ai đánh dấu.", List.of("Mỗi lỗi một dòng: API, loại, mức độ, ghi chú"),
                () -> engine.bugRows().size() + " lỗi", () -> engine.bugRows().isEmpty() ? "Chưa đánh dấu lỗi nào." : "", "Xuất JSON...", () -> ui.bugs.exportJson()));
        l.add(here("round", ExportSpec.ROUND, "Round trên server", "API đã lên, chưa lên", "Những gì đang có trên server theo dõi của round đang mở, so với JCrawl.",
                List.of("Mỗi dòng của round: tên, người làm, ghi chú", "Chỗ khác với JCrawl, thay đổi gần đây"), () -> ui.tracking.items().size() + " dòng",
                () -> ui.tracking.items().isEmpty() ? "Chưa lấy round nào từ server." : "", "Mở trang Server", () -> ui.selectTab(ui.server.panel)));
        l.add(here("compare", ExportSpec.COMPARE, "Đối chiếu", "Burp history, extension, server", "Chỗ khác nhau giữa Burp history, extension và server, mỗi API một dòng.",
                List.of("Nhóm nào, đã gọi mấy lần, đang ở nhánh nào", "Tên và người đẩy trên server"), () -> ui.compare.view() == null ? "" : ui.compare.view().apis() + " API, " + ui.compare.todo() + " việc",
                () -> ui.compare.view() == null ? "Mở trang Đối chiếu một lần để có số liệu." : "", "Mở Đối chiếu", () -> ui.selectTab(ui.comparePage.panel)));
        l.add(here("push", ExportSpec.PUSH, "Danh sách đẩy", "Các request đang chờ đẩy", "Các request đã gom vào Danh sách đẩy, để xem lại hoặc gửi người khác xem.",
                List.of("Mỗi request một dòng: API, mã, giờ gốc, ghi chú", "Cái nào đã đẩy, lúc nào"), () -> ui.pushList.size() + " request",
                () -> ui.pushList.size() == 0 ? "Danh sách đẩy đang trống." : "", "Mở Danh sách đẩy", ui::openPushList));
        l.add(new Kind("text", "", HERE, "Báo cáo dạng chữ", "Nhánh và API theo thứ tự", "Nhánh và API theo thứ tự, mở bằng trình soạn thảo nào cũng được.", List.of("Từng nhánh, các API trong nhánh, kết quả"),
                () -> engine.groups().size() + " API", yes, "Xuất file chữ...", ui::exportHistory, null, null));
        l.add(new Kind("logger", "", TOOL, "File cho Logger++", "Có lại đúng các lần gọi đã lưu", "Nạp vào Logger++ để có lại đúng các lần gọi đã lưu. Không gửi lại gì lên trang web.",
                List.of("Request và response đã lưu của từng API", "Chọn được từng dòng trước khi xuất"), () -> engine.groups().size() + " API",
                () -> engine.groups().isEmpty() ? "Chưa có API nào." : "", "Chọn API và xuất...", () -> LoggerExportDialog.openGroups(ui, new ArrayList<>(engine.groups())),
                "Mở Danh sách đẩy", ui::openPushList));
        l.add(new Kind("har", "", TOOL, "File HAR", "Request, response cho công cụ khác", "File HAR để mở bằng trình duyệt hay công cụ HTTP khác. Không gửi lại gì lên trang web.",
                List.of("Request và response đã lưu, kèm kết quả từng vai trò nếu chọn", "Nhánh, vai trò, đánh giá của JCrawl ở từng mục"), () -> engine.groups().size() + " API",
                () -> engine.groups().isEmpty() ? "Chưa có API nào." : "", "Xuất HAR...", () -> HarForm.open(ui), null, null));
        l.add(new Kind("json", "", TOOL, "JSON kết quả vai trò", "Mã trả về của từng vai trò", "Kết quả của từng vai trò với từng API, cho script hay công cụ khác đọc.",
                List.of("Mỗi API một mục: method, path, nhánh, mã trả về theo vai trò"), () -> engine.groups().size() + " API", yes, "Xuất JSON...", ui::exportMatrix, null, null));
        return List.copyOf(l);
    }

    /** V_16.20: a file of what is open here; it can also be made of a workspace that is only in memory, then without looking through it. */
    private Kind here(String id, String design, String name, String brief, String what, List<String> holds, Supplier<String> now, Supplier<String> no, String other, Runnable otherRun) {
        return new Kind(id, design, HERE, name, brief, what, holds, now, no, "Duyệt và xuất file...", () -> export(design), other, otherRun);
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

    /** The file of the project: how much is in it, and whether JCrawl waits with it. */
    private String whole() {
        int n = ui.project.hand().size();
        String at = ui.project.ready() ? ui.project.sync().myExcel().note() : "";
        return project() + (n > 0 ? ". " + n + " chỗ bạn sửa tay đang chờ bạn chọn" : at.isEmpty() ? "" : ". " + at);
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
        boolean mine = !k.design().isEmpty() && no.isEmpty() && designs.here();
        ExportSet set = designs.here() ? set() : null;
        cards.show(right, mine ? "form" : set != null ? "sets" : "other");
        if (set != null) {
            sets.open(set);
        }
        if (mine) {
            about(k);
            form.open(k.design());
            if (panel.isShowing()) {
                form.read(false);
            }
        }
        buttons();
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
            if (k.design().isEmpty() || !designs.here()) {
                reload();
            }
        });
        Ui.tall(go).setEnabled(no.isEmpty() && (k.design().isEmpty() || designs.here() || k.group().equals(HERE)));
        go.putClientProperty(Reachable.NOT_LISTED, Boolean.TRUE);        // each kind has its own line in Ctrl+K
        JPanel does = new JPanel(new FlowLayout(FlowLayout.LEFT, 0, 0));
        does.setOpaque(false);
        does.setBorder(BorderFactory.createEmptyBorder(Theme.SPACE_2, 0, 0, 0));
        does.add(go);
        if (k.other() != null) {
            JButton other = Ui.secondaryBtn(k.other(), null, k.otherRun());
            Ui.tall(other).setEnabled(no.isEmpty() || !k.other().startsWith("Xuất"));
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

    // ------------------------------------------------------------------ a file of the project
    /** Whose questions it is about: what goes to the client are the ones that have not gone yet. */
    private void about(Kind k) {
        ExportSpec s = designs.state(k.design()).spec();
        if (s != null && s.client() && ExportFiles.nearest(s).equals(ExportSpec.ASK)) {
            if (!ui.clientPage.ready()) {
                ui.clientPage.wake();
            }
            form.about(ui.clientPage.candidates().stream().map(a -> a.item().id()).toList());
        } else {
            form.about(null);
        }
    }

    /** The questions a file of this design is about, null = it is not known yet what has gone out before. */
    List<String> about(String design) {
        ExportSpec s = designs.state(design).spec();
        if (s == null || !s.client() || !ExportFiles.nearest(s).equals(ExportSpec.ASK)) {
            return List.of();
        }
        if (!ui.clientPage.ready()) {
            ui.clientPage.wake();
            return null;
        }
        List<String> l = ui.clientPage.candidates().stream().map(a -> a.item().id()).toList();
        return l.isEmpty() ? ExportForm.NOBODY : l;
    }

    /** How many questions and notes there are. */
    int asks() {
        return number(q -> true);
    }

    /** What went out before is known now, or a question was written. */
    void asked() {
        if (panel.isShowing()) {
            show();
        }
    }

    /** What the buttons of the page can do for the file that is picked. */
    void buttons() {
        Kind k = picked();
        if (k == null || form == null || ui.shell == null) {
            return;
        }
        boolean mine = !k.design().isEmpty() && designs.here();
        if (designs.here() && set() != null) {
            for (Component c : new Component[] {also, web, quick}) {
                ui.shell.tool(c, false);
            }
            ui.shell.tool(design, true);
            ui.shell.tool(go, true);
            design.setText("Bộ này");
            design.setEnabled(!writing);
            go.setText(sets.button());
            go.setEnabled(review == null && !writing && !sets.can().isEmpty());
            go.setToolTipText(sets.can().isEmpty() ? "Chưa có file nào xuất được" : null);
            return;
        }
        design.setText("Mẫu");
        go.setText("Duyệt và xuất file...");
        ExportStore.Kept d = mine ? designs.get(k.design()) : null;
        boolean busy = review != null || writing, client = d == null || d.spec().client();
        ui.shell.tool(also, mine && k.other() != null);
        if (k.other() != null) {
            also.setText(k.other());
        }
        ui.shell.tool(design, mine);
        ui.shell.tool(web, mine);
        ui.shell.tool(quick, mine && !client);
        ui.shell.tool(go, mine);
        form.enable(!busy);
        design.setEnabled(!busy);
        String none = form.desk.wrong().isEmpty() ? form.only().size() == 1 && form.only().get(0).equals("-") ? "Không còn câu nào chưa gửi" : "" : form.desk.wrong();
        go.setEnabled(mine && !writing && none.isEmpty());
        web.setEnabled(mine && none.isEmpty());
        go.setToolTipText(none.isEmpty() ? review != null ? "Đang duyệt, bấm để tới cửa sổ đó" : "Xem và sửa từng ô, từng cột, rồi mới ra file" : none);
        quick.setEnabled(mine && !busy && d != null && d.used() > 0 && none.isEmpty());
        quick.setToolTipText(d == null || d.used() == 0 ? "Chưa xuất loại này lần nào" : "Lần trước: " + OverviewPage.when(d.used()).toLowerCase(Locale.ROOT) + ". Số liệu lấy lúc này, sheet và cột như lần đó.");
        quick.setText(writing ? "Đang xuất" : "Xuất nhanh như lần trước");
    }

    javax.swing.JPopupMenu designMenu() {
        ClusterMenu m = ClusterMenu.popup();
        if (designs.here() && set() != null) {
            return setMenu(m, set());
        }
        if (picked() == null || picked().design().isEmpty() || !designs.here()) {
            m.off("Workspace này chưa nằm trên đĩa", Icons::info, "");
            return m.menu();
        }
        ExportDraft d = form.desk.draft;
        designs.items(m, d, form);
        ExportDraft.State usual = designs.begins(d.spec());
        if (!usual.equals(d.state())) {
            m.cluster(Theme.Cluster.REPLACE);
            boolean team = designs.shared().now(d.spec().id()) != null;
            String back = team ? "như bản của nhóm" : "như có sẵn";
            m.item("Về " + back + "...", Icons::undo, () -> {
                if (form.ask("Đưa mẫu " + d.spec().name() + " về " + back + "?", "Sheet, cột, ngôn ngữ, dòng đã bỏ và ô đã sửa của " + (team ? "riêng bạn" : "mẫu này") + " mất hết.", "Đưa về " + back, "Hủy") == 0) {
                    d.set(usual);
                }
            });
        }
        return m.menu();
    }

    private javax.swing.JPopupMenu setMenu(ClusterMenu m, ExportSet s) {
        m.cluster(Theme.Cluster.ARRANGE);
        m.item("Lưu thành bộ mới...", Icons::save, () -> {
            String n = form.name("Tên bộ mới:", s.name() + " của tôi");
            if (n != null && !n.isBlank()) {
                ExportSet now = s.copy(designs.freeSet(n.strip(), ""));
                designs.keep(now);
                pick("set:" + now.id());
            }
        });
        if (s.own()) {
            m.item("Đổi tên bộ này...", Icons::edit, () -> {
                String n = form.name("Tên mới của bộ này:", s.name());
                if (n != null && !n.isBlank() && !n.strip().equals(s.name())) {
                    designs.keep(s.named(designs.freeSet(n.strip(), s.id())));
                }
            });
            m.cluster(Theme.Cluster.DANGER);
            m.item("Xóa bộ này...", Icons::trash, () -> {
                if (form.ask("Xóa bộ " + s.name() + "?", "Các mẫu và các file đã xuất còn nguyên.", "Xóa", "Hủy") == 0) {
                    pick("set:" + ExportSet.INSIDE);
                    designs.remove(s);
                }
            });
        } else if (!s.equals(ExportSet.usual(s.id()))) {
            m.cluster(Theme.Cluster.REPLACE);
            m.item("Về như có sẵn", Icons::undo, () -> designs.keep(ExportSet.usual(s.id())));
        }
        return m.menu();
    }

    /** The file is looked through before there is one. */
    void review() {
        if (designs.here() && set() != null) {
            several();
            return;
        }
        Kind k = picked();
        if (k == null || k.design().isEmpty() || !designs.here()) {
            return;
        }
        ExportSpec s = designs.state(k.design()).spec();
        review(k.design(), s.client() && ExportFiles.nearest(s).equals(ExportSpec.ASK) ? form.only() : List.of(), List.of());
    }

    /**
     * @param only  the questions it is about, empty = all
     * @param whose the accounts they are of, which the file has then in any case
     */
    private void review(String design, List<String> only, List<String> whose) {
        review(design, only, whose, form.kept(design), "", made -> { });
    }

    /** One file of several. {@code as}: the language of all of them, "" = its own; {@code then} hears whether there is a file now. */
    void review(String design, String as, java.nio.file.Path dir, java.util.function.Consumer<Boolean> then) {
        List<String> l = about(design);
        review(design, l == null ? List.of() : l, List.of(), new ExportFiles.Target("", dir, false), as, then);
    }

    private void review(String design, List<String> only, List<String> whose, ExportFiles.Target to, String as, java.util.function.Consumer<Boolean> then) {
        if (review != null) {
            review.f.dialog.toFront();
            return;
        }
        if (!designs.here()) {
            ui.info("Workspace này chưa nằm trên đĩa.");
            return;
        }
        ExportDraft.State s = designs.state(design);
        ExportSpec sp = s.spec();
        if (!sp.letters().isEmpty() && !sp.letters().containsAll(whose)) {
            sp = sp.letters(java.util.stream.Stream.concat(sp.letters().stream(), whose.stream()).distinct().toList());
        }
        String own = sp.lang();
        ExportDraft.State now = new ExportDraft.State(as.isEmpty() ? sp : sp.lang(as), s.edits());
        review = new ReviewDialog(ui, designs, ui.web.sheets.join(now, only), only, to, () -> {
            boolean made = review.made;
            review = null;
            said = "";
            ui.listPage.exported();
            show();
            javax.swing.SwingUtilities.invokeLater(() -> {
                ExportDraft.State after = designs.state(design);
                if (!as.isEmpty() && !as.equals(own) && after.spec().lang().equals(as)) {
                    designs.keep(new ExportDraft.State(after.spec().lang(own), after.edits()), false);      // the language of the set is not the one of the design
                }
                then.accept(made);
            });
        });
        buttons();
        review.show();
    }

    /** The questions the user picked on the page "Khách hàng", whoever's account they are of. */
    void ask(List<Questions.Ask> l) {
        List<String> ids = l.stream().map(a -> a.item().id()).toList(), whose = l.stream().map(Questions.Ask::letter).distinct().toList();
        ready(() -> review(ExportSpec.ASK, ids, whose));
    }

    /** V_16.20: for the export buttons of the other pages: the review of their file; without a project on disk the file at once. */
    void export(String design) {
        Kind k = kinds.stream().filter(x -> x.design().equals(design)).findFirst().orElseThrow();
        String no = k.no().get();
        if (!no.isEmpty()) {
            ui.info(no);
        } else if (ui.project.ready()) {
            openReview(k.id());
        } else {
            File f = ui.save(ExportOut.name(designs.state(design).spec(), ExportFiles.config(ui), 0, ui.tracking.config().round()) + ".xlsx", "Excel (.xlsx)", "xlsx");
            if (f != null) {
                export(design, f);
            }
        }
    }

    /** Makes the file of this design as things are now, however long the writing takes. */
    void export(String design, File f) {
        ExportDraft.State s = designs.state(design);
        HereSheets here = new HereSheets(ui);
        ui.put(f, () -> ExportFiles.ofMemory(s, here), f.getName());
    }

    /** V_16.20: the day the report of a day is about, null = today, whatever day that is. */
    private java.time.LocalDate day;

    java.time.LocalDate day() {
        java.time.LocalDate now = java.time.LocalDate.now();
        return day == null || day.isAfter(now) ? now : day;
    }

    void day(java.time.LocalDate of) {
        day = of == null || of.equals(java.time.LocalDate.now()) ? null : of;
        form.read(false);
        form.dayChanged();
    }

    /** For the export buttons elsewhere: the page at this file, and its review on top. */
    void openReview(String id) {
        open(id);
        ready(() -> {
            pick(id);
            review();
        });
    }

    private void ready(Runnable then) {
        if (designs.here() && !designs.kept().isEmpty()) {
            then.run();
        } else {
            designs.read(then);
        }
    }

    /** The same file again with the numbers of now. Never for the client: that one is always looked through. */
    void quick() {
        ExportDraft.State s = form.desk.draft.state();
        if (!designs.here() || writing || s.spec().client()) {
            return;
        }
        ProjectService ps = ui.project;
        ProjectStore store = ps.store();
        ProjectSync sync = ps.sync();
        ExportFiles.Target to = form.target();
        HereSheets here = new HereSheets(ui);
        writing = true;
        buttons();
        ui.background("export-file", () -> {
            try {
                ProjectData d = ps.buildNow();
                return ExportFiles.tryWrite(ps, store, s, d, ExportFiles.extra(store, sync, List.of(), here), to);
            } catch (RuntimeException | OutOfMemoryError e) {
                return "Không đọc được dự án: " + DialogFrame.message(e);
            }
        }, r -> {
            writing = false;
            if (r instanceof ExportFiles.Done ok) {
                designs.made(s, ok);
            } else {
                ui.error(String.valueOf(r));
            }
            buttons();
        });
    }

    // ------------------------------------------------------------------ files made
    /** A file was written at a place the user chose. */
    void wrote(File f) {
        wrote(f, "");
    }

    /** @param design what it was made with, "" = something else */
    void wrote(File f, String design) {
        if (form != null && design.equals(form.id())) {
            form.desk.later();                                                 // there is one more to compare with
        }
        List<String> all = new ArrayList<>();
        all.add(f.getAbsolutePath() + (design.isEmpty() ? "" : "\t" + design));
        chosen().stream().filter(x -> !path(x).equals(f.getAbsolutePath())).forEach(all::add);
        ui.uiPrefs.set(KEY + "files", String.join("\n", all.stream().limit(KEPT).toList()));
    }

    private static String path(String line) {
        return line.contains("\t") ? line.substring(0, line.indexOf('\t')) : line;
    }

    private List<String> chosen() {
        String s = ui.uiPrefs.get(KEY + "files");
        return s == null || s.isBlank() ? List.of() : List.of(s.split("\n"));
    }

    /** Another workspace: its folder of files, its numbers. What was being looked through is kept for the project it is of. */
    void follow() {
        if (review != null) {
            review.leaveNow();
        }
        ui.web.sheets.leave();
        lately = List.of();
        files();
        form.forget();
        sets.leave();
        stale = true;
        designs.read(() -> refreshIfVisible());
        said = "";
        show();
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
        if (!designs.here()) {
            designs.read(this::show);
        }
        show();
        if (reading) {
            again = true;
            return;
        }
        reading = true;
        Path reports = ui.project.ready() ? ui.project.store().dir().resolve("bao-cao") : null;
        List<String> own = chosen().stream().map(ExportPage::path).toList();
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
                        if (a.isRegularFile() && !n.startsWith("~$") && (n.endsWith(".xlsx") || n.endsWith(".xlsm") || n.endsWith(".md") || n.endsWith(".txt") || n.endsWith(".csv") || n.endsWith(".jsonl"))) {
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

    /** What stands at the bottom, newest first. */
    List<Made> recent() {
        return lately;
    }

    private void files() {
        files.removeAll();
        JLabel head = Ui.plain("Đã xuất gần đây");
        head.setFont(Theme.current().boldFont);
        OneRow top = new OneRow(28).left(head).right(new LinkButton("Mở thư mục báo cáo", this::folder));
        top.setBorder(BorderFactory.createEmptyBorder());
        files.add(top);
        if (lately.isEmpty()) {
            files.add(SidePane.text("Chưa có file nào. File xuất ra sẽ nằm ở đây để mở lại.", t -> t.baseFont, t -> t.neutral));
        }
        java.util.Map<String, String> with = new java.util.HashMap<>();
        chosen().stream().filter(x -> x.contains("\t")).forEach(x -> with.put(path(x), x.substring(x.indexOf('\t') + 1)));
        for (Made m : lately.stream().limit(LINES).toList()) {
            files.add(line(m, with.getOrDefault(m.file().toString(), "")));
        }
        if (lately.size() > LINES) {
            BarButton more = new BarButton("Thêm " + (lately.size() - LINES) + " file");
            more.opens(() -> {
                ClusterMenu m = ClusterMenu.popup();
                lately.stream().skip(LINES).forEach(x -> m.item(x.file().getFileName().toString(), Icons::excel, OverviewPage.when(x.at()), () -> Ui.open(ui, x.file())));
                return m.menu();
            });
            more.putClientProperty(Reachable.NOT_LISTED, Boolean.TRUE);
            top.left(more);
        }
        band.revalidate();
        band.repaint();
        ui.shell.words(panel, lately.isEmpty() ? "" : lately.size() + " file gần đây");
    }

    private Component line(Made m, String design) {
        ExportStore.Kept k = design.isEmpty() ? null : designs.get(design);
        JLabel by = new JLabel((k == null ? from(m.file()) : k.spec().name() + ", ") + OverviewPage.when(m.at()).toLowerCase(Locale.ROOT) + ", " + CarryDialogs.size(m.size()));
        by.setForeground(Theme.current().muted);
        JLabel file = Ui.plain(m.file().getFileName().toString());
        file.setIcon(Icons.themed(t -> Icons.excel(t.success.text(), 14)));
        file.setToolTipText(m.file().toString());
        OneRow r = new OneRow(26).left(file, by);
        r.setBorder(BorderFactory.createEmptyBorder());
        if (k != null && !k.spec().client()) {
            LinkButton again = new LinkButton("Xuất lại", () -> {
                pick(design);
                quick();
            });
            again.setToolTipText("Cùng mẫu với số liệu lúc này, ra một file mới");
            r.right(again);
        }
        r.right(new LinkButton("Mở file", () -> Ui.open(ui, m.file())), new LinkButton("Mở thư mục", () -> Ui.open(ui, m.file().getParent())));
        return r.fold("by", by);
    }

    private String from(Path f) {
        Path in = ui.project.ready() ? ui.project.store().dir().toAbsolutePath().normalize().resolve("bao-cao").resolve("khach-hang") : null;
        return in != null && f.startsWith(in) ? "Gửi khách, " : "";
    }

    private void folder() {
        if (ui.project.ready()) {
            Ui.open(ui, ui.project.store().folder("bao-cao"));
        } else {
            ui.info("Workspace này chưa nằm trên đĩa nên chưa có thư mục báo cáo.");
        }
    }

    /** Written once more when the project has changed, then opened. */
    void total() {
        Path f = ui.project.store().mirrorFile();
        themythofcrawl.project.ProjectSync s = ui.project.sync();
        ui.flash("Đang cập nhật " + f.getFileName());
        ui.background("export-total", () -> {
            s.writeExcel();
            return Files.isRegularFile(f);
        }, there -> {
            show();
            if (there) {
                Ui.open(ui, f);
            } else {
                ui.project.syncSoon();
                ui.flash("Chưa tạo được " + f.getFileName() + ". " + s.myExcel().note());
            }
        });
    }

    /** V_16.20: several files are there. */
    void done(Path dir, int n) {
        engine.log("Đã xuất " + n + " file vào " + dir, null);
        ui.toastPane.showUndoToast("Đã xuất " + n + " file vào " + dir.getFileName(), "Mở thư mục", () -> Ui.open(ui, dir));
        reload();
    }

    /** Files are being written: nothing else is begun meanwhile. */
    void writing(boolean on) {
        writing = on;
        buttons();
    }

    /** After a file was written: the file can be opened from the message. */
    void done(File f, String what) {
        engine.log("Đã xuất " + f.getAbsolutePath(), null);
        ui.toastPane.showUndoToast("Đã xuất " + what, "Mở file", () -> Ui.open(ui, f.toPath()));
        reload();
    }

    // ------------------------------------------------------------------ the list at the left
    static Theme.Token edge(Theme t, String group) {
        return group.equals(CLIENT) ? t.accent : group.equals(TEAM) ? t.teal : group.equals(SETS) ? t.emerald : group.equals(HERE) ? t.slate : t.indigo;
    }

    /** A heading, or a name with what it is about below; the colour at the edge says who reads it. */
    private static final class KindLine extends Drawn implements ListCellRenderer<Object> {
        private static final long serialVersionUID = 1L;
        private static final int EDGE = 4;
        private transient Object v;
        private boolean on, focused;

        KindLine() {
            super(javax.accessibility.AccessibleRole.LABEL);
        }

        @Override
        public Component getListCellRendererComponent(JList<?> l, Object v, int i, boolean sel, boolean focus) {
            this.v = v;
            on = sel;
            focused = focus && l.isFocusOwner();
            setPreferredSize(new Dimension(100, Theme.current().scaled(v instanceof String ? 28 : 46)));
            getAccessibleContext().setAccessibleName(v instanceof Kind k ? k.name() + ", " + k.brief() : String.valueOf(v));
            return this;
        }

        @Override
        protected void paintComponent(Graphics g0) {
            java.awt.Graphics2D g = (java.awt.Graphics2D) g0.create();
            CompareTable.quality(g);
            Theme t = Theme.current();
            int w = getWidth(), h = getHeight(), x = t.scaled(EDGE) + Theme.SPACE_3;
            if (v instanceof Kind k) {
                g.setColor(on ? t.rowPick : t.surface);
                g.fillRect(0, 0, w, h);
                g.setColor(edge(t, k.group()).base());
                g.fillRect(0, 0, t.scaled(EDGE), h - 1);
                java.awt.FontMetrics a = g.getFontMetrics(t.boldFont), b = g.getFontMetrics(t.smallFont);
                int y = (h - a.getHeight() - b.getHeight()) / 2;
                g.setFont(t.boldFont);
                g.setColor(t.fg);
                g.drawString(BarButton.clip(k.name(), a, w - x - Theme.SPACE_2), x, y + a.getAscent());
                g.setFont(t.smallFont);
                g.setColor(t.muted);
                g.drawString(BarButton.clip(k.brief(), b, w - x - Theme.SPACE_2), x, y + a.getHeight() + b.getAscent());
            } else {
                g.setColor(t.surfaceAlt);
                g.fillRect(0, 0, w, h);
                g.setFont(t.smallBoldFont);
                g.setColor(t.muted);
                java.awt.FontMetrics a = g.getFontMetrics();
                g.drawString(String.valueOf(v), Theme.SPACE_3, (h - a.getHeight()) / 2 + a.getAscent());
            }
            g.setColor(t.grid);
            g.drawLine(0, h - 1, w, h - 1);
            if (focused && v instanceof Kind) {
                g.setColor(t.rowPickEdge);
                g.drawRect(t.scaled(EDGE), 0, w - t.scaled(EDGE) - 1, h - 2);
            }
            g.dispose();
        }
    }
}
