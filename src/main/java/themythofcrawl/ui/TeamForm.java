package themythofcrawl.ui;

import java.awt.BorderLayout;
import java.awt.CardLayout;
import java.awt.Component;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.awt.GridLayout;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.Callable;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;
import java.util.function.Function;

import javax.swing.BorderFactory;
import javax.swing.ButtonGroup;
import javax.swing.DefaultListModel;
import javax.swing.Icon;
import javax.swing.JButton;
import javax.swing.JComboBox;
import javax.swing.JComponent;
import javax.swing.JFileChooser;
import javax.swing.JList;
import javax.swing.JPanel;
import javax.swing.JRadioButton;
import javax.swing.JScrollPane;
import javax.swing.JTextArea;
import javax.swing.JTextField;
import javax.swing.ListSelectionModel;
import javax.swing.SwingUtilities;

import themythofcrawl.core.Text;
import themythofcrawl.excel.TargetList;
import themythofcrawl.project.Invite;
import themythofcrawl.project.ProjectConfig;
import themythofcrawl.project.ProjectConfig.BaselineMode;
import themythofcrawl.project.ProjectConfig.Member;
import themythofcrawl.project.ProjectConfig.Role;
import themythofcrawl.project.ProjectSync;
import themythofcrawl.project.SheetHub;
import themythofcrawl.project.SyncRecord;
import themythofcrawl.ui.GroupTable.Cell;
import themythofcrawl.ui.GroupTable.Column;
import themythofcrawl.ui.GroupTable.Line;
import themythofcrawl.ui.kit.EdgeCard;
import themythofcrawl.ui.kit.ModernToggleSwitch;
import themythofcrawl.ui.kit.Pill;
import themythofcrawl.ui.kit.ThemedCombo;
import themythofcrawl.ui.kit.ThemedList;
import themythofcrawl.ui.kit.WrappedText;
import themythofcrawl.ui.theme.Theme;

/**
 * V_16.21 "Làm chung": the PIC sets the project up step by step, a member joins with an invite. What a step does stands in {@link TeamDesk};
 * here is what is shown. EDT.
 */
final class TeamForm {
    /** What the window around it does. */
    interface Frame {
        void say(String text, Function<Theme, Theme.Token> tone);

        <T> void work(String doing, Callable<T> work, Consumer<T> done);

        void close();

        static Frame of(DialogFrame f) {
            return new Frame() {
                @Override
                public void say(String text, Function<Theme, Theme.Token> tone) {
                    f.say(text, tone);
                }

                @Override
                public <T> void work(String doing, Callable<T> work, Consumer<T> done) {
                    f.work(doing, work, done);
                }

                @Override
                public void close() {
                    f.close();
                }
            };
        }
    }

    private record Step(String name, JComponent page, BooleanSupplier done) {
    }

    static final int PROJECT = 0, PLACE = 1, SHEET = 2, LIST = 3, PEOPLE = 4, INVITE = 5, DAILY = 6;
    private static final String START = "start", STEPS = "steps", JOIN = "join", IN = "in";
    final JPanel panel = new JPanel(new CardLayout());
    // the buttons below
    final JButton back = Ui.secondaryBtn("Quay lại", null, () -> back()), next = Ui.secondaryBtn("Tiếp", null, () -> next());
    final JButton save = Ui.solidPrimary("Lưu", null, () -> save()), connect = Ui.solidPrimary("Kiểm tra rồi bật", null, () -> connect());
    final JButton copy = Ui.solidPrimary("Chép mã mời", null, () -> copy()), join = Ui.solidPrimary("Tham gia", null, () -> join());
    // the steps
    final DefaultListModel<Step> model = new DefaultListModel<>();
    final ThemedList<Step> list = new ThemedList<>(model);
    final JTextField project = new JTextField(30), mine = new JTextField(30), url = new JTextField(30), pass = new JTextField(22);
    final JButton off = Ui.secondaryBtn("Tắt đồng bộ", t -> Icons.stop(t.fg), () -> disconnect());
    final JRadioButton[] modes = {new JRadioButton("Theo file Excel chuẩn"), new JRadioButton("Theo API tài khoản A đã crawl"),
        new JRadioButton("Cả hai: file chuẩn, thêm API tài khoản A có mà file không có")};
    final ModernToggleSwitch share = new ModernToggleSwitch(false);
    final GroupTable people = new GroupTable("Người trong nhóm", this::picked);
    final JTextField name = new JTextField(16), note = new JTextField(16);
    final JComboBox<Role> role = new ThemedCombo<>(Role.values());
    final TickLine accounts = new TickLine((l, on) -> give(l, on));
    final JButton add = Ui.secondaryBtn("Người mới", t -> Icons.plus(t.fg), () -> fresh());
    final JButton remove = Ui.secondaryBtn("Bỏ khỏi nhóm", t -> Icons.minus(t.fg), () -> remove());
    final JButton undo = Ui.secondaryBtn("Hoàn tác", t -> Icons.undo(t.fg), () -> undo());
    final JButton take = Ui.secondaryBtn("Nhận quyền PIC", t -> Icons.shield(t.fg, 14), () -> takeOver());
    final JButton person = Ui.secondaryBtn("Thêm người này", null, () -> person());
    final JComboBox<String> to = new ThemedCombo<>();
    final JTextArea invite = code("Mã mời"), pasted = code("Dán mã mời");
    // joining
    final JTextField folder = new JTextField(30);
    final JPanel others = Ui.flow(FlowLayout.LEFT);

    private final MainPanel ui;
    private final Frame frame;
    private TeamDesk desk;
    private final CardLayout pages = new CardLayout();
    private final JPanel page = new JPanel(pages);
    private final WrappedText names = SidePane.text(" ", t -> t.baseFont, null), where = SidePane.text(" ", t -> t.baseFont, null), listed = WrappedText.muted(" ", 560);
    /** What was pasted is no invite. */
    private boolean bad;
    private final WrappedText roleSays = WrappedText.muted(" ", 400), status = SidePane.text(" ", t -> t.baseFont, null), reads = new WrappedText(" ", t -> t.baseFont, t -> badCode() ? t.warning.text() : t.fg, 150), joined = SidePane.text(" ", t -> t.boldFont, null);
    private final Pill placed = Pill.badge(" ", t -> t.neutral), wired = Pill.badge(" ", t -> t.neutral);
    private final JPanel whyNot = Ui.flow(FlowLayout.LEFT);
    private String shows = START;
    private boolean filling, ready;
    /** Who the fields below the list are about, null = somebody new. */
    private String edited;
    private List<String> given = List.of();
    private Runnable takeBack;
    private Invite code;
    /** The buttons below are other ones now. */
    Runnable changed = () -> { };

    TeamForm(MainPanel ui, Frame frame) {
        this.ui = ui;
        this.frame = frame;
        desk = new TeamDesk(ui);
        steps();
        JPanel steps = new JPanel(new BorderLayout(Theme.SPACE_4, 0));
        steps.setOpaque(false);
        JScrollPane s = new JScrollPane(list, JScrollPane.VERTICAL_SCROLLBAR_AS_NEEDED, JScrollPane.HORIZONTAL_SCROLLBAR_NEVER);
        s.setBorder(BorderFactory.createLineBorder(Theme.current().border));
        s.setPreferredSize(new Dimension(Theme.current().scaled(200), 10));
        steps.add(s, BorderLayout.WEST);
        page.setOpaque(false);
        steps.add(page, BorderLayout.CENTER);
        panel.setOpaque(false);
        panel.add(start(), START);
        panel.add(steps, STEPS);
        panel.add(scroll(joining()), JOIN);
        panel.add(scroll(in()), IN);
        panel.setPreferredSize(new Dimension(10, Theme.current().scaled(440)));
        wire();
        ready = true;
        if (!ui.project.ready()) {
            show(START);
        } else if (ui.project.config().sheetUrl.isBlank()) {
            show(START);
        } else if (ui.project.canManage()) {
            fill();
            show(STEPS);
            list.setSelectedIndex(first());
        } else {
            show(IN);
        }
    }

    static JTextArea code(String name) {
        JTextArea a = new JTextArea(5, 40);
        a.setLineWrap(true);
        a.setFont(Theme.current().monoSmallFont);
        a.setMargin(new java.awt.Insets(Theme.SPACE_2, Theme.SPACE_2, Theme.SPACE_2, Theme.SPACE_2));
        a.getAccessibleContext().setAccessibleName(name);
        return a;
    }

    /** One subject below the other, at the top of the room there is. */
    static JScrollPane scroll(JComponent c) {
        SidePane.Column l = new SidePane.Column();
        l.setOpaque(false);
        l.alone(c, 0);
        l.end();
        JScrollPane s = MainPanel.scroll(l);
        s.setBorder(BorderFactory.createEmptyBorder());
        s.setOpaque(false);
        s.getViewport().setOpaque(false);
        return s;
    }

    static JPanel stack(int gap, JComponent... cs) {
        JPanel p = new SidePane.Stack(gap);
        for (JComponent c : cs) {
            p.add(c);
        }
        return p;
    }

    static JComponent field(String words, JComponent c, String hint) {
        JPanel p = stack(Theme.SPACE_1, Ui.bold(words), c instanceof JTextField || c instanceof JComboBox ? Ui.high(c) : c);
        if (!hint.isEmpty()) {
            p.add(WrappedText.muted(hint, 560));
        }
        c.getAccessibleContext().setAccessibleName(words);
        return p;
    }

    static JPanel flow(JComponent... cs) {
        JPanel p = Ui.flow(FlowLayout.LEFT, cs);
        p.setBorder(BorderFactory.createEmptyBorder(0, -4, 0, 0));
        return p;
    }

    static JComponent beside(JComponent wide, JComponent end) {
        JPanel p = new JPanel(new BorderLayout(Theme.SPACE_3, 0));
        p.setOpaque(false);
        p.add(wide, BorderLayout.CENTER);
        JPanel e = new JPanel(new BorderLayout());
        e.setOpaque(false);
        e.add(end, BorderLayout.NORTH);
        p.add(e, BorderLayout.EAST);
        return p;
    }

    static JComponent framed(JTextArea a) {
        JScrollPane s = MainPanel.scroll(a);
        s.setBorder(BorderFactory.createLineBorder(Theme.current().border));
        s.setPreferredSize(new Dimension(10, Theme.current().scaled(130)));
        return s;
    }

    private boolean badCode() {
        return bad;
    }

    // ------------------------------------------------------------------ the first page
    private JComponent start() {
        EdgeCard pic = new EdgeCard("Tôi là PIC, người quản lý", t -> t.accent), member = new EdgeCard("Tôi là thành viên", t -> t.dup);
        pic.put(way(List.of("Đặt tên dự án, tạo Google Sheet chung một lần.", "Chọn danh sách API chuẩn.", "Thêm từng người, giao tài khoản, gửi mã mời.",
                "Xem tiến độ, gửi báo cáo cho khách."), "Vừa quản lý vừa crawl thì cũng chọn ô này, rồi giao tài khoản cho mình.", Ui.solidPrimary("Bắt đầu với vai PIC", null, () -> {
                    if (!ui.project.ready()) {
                        frame.say("Workspace này chưa lưu trên đĩa nên chưa có dự án. Tạo dự án trước ở Dự án > Tổng quan.", t -> t.warning);
                        return;
                    }
                    if (!desk.here()) {
                        desk = new TeamDesk(ui);                   // the user has joined another project from here
                    }
                    fill();
                    show(STEPS);
                    list.setSelectedIndex(first());
                })));
        member.put(way(List.of("Nhận mã mời từ PIC.", "Dán mã, chọn thư mục lưu.", "Đăng nhập trình duyệt bằng tài khoản được giao rồi crawl."),
                "JCrawl tạo workspace cho tài khoản đó, lấy danh sách chuẩn và tự đồng bộ.", Ui.secondaryBtn("Nhập mã mời", null, () -> show(JOIN))));
        JPanel two = new JPanel(new GridLayout(1, 2, Theme.SPACE_3, 0));
        two.setOpaque(false);
        two.add(pic);
        two.add(member);
        return scroll(stack(Theme.SPACE_3, WrappedText.body("Mỗi người crawl trong workspace của mình. Google Sheet chỉ là nơi các máy trao đổi, nên máy nào cũng có đủ kết quả của cả nhóm.", 800), two));
    }

    private static JComponent way(List<String> steps, String word, JButton go) {
        JPanel s = new SidePane.Stack(Theme.SPACE_2);
        for (int i = 0; i < steps.size(); i++) {
            s.add(SidePane.text((i + 1) + ". " + steps.get(i), t -> t.baseFont, null));
        }
        s.add(WrappedText.muted(word, 360));
        s.add(flow(go));
        return s;
    }

    // ------------------------------------------------------------------ the steps
    private void steps() {
        step("Dự án", names(), () -> cfg().member(ui.project.me()) != null);
        step("Nơi lưu", place(), () -> synced(ui.project.store().dir()) != null);
        step("Google Sheet", sheet(), () -> cfg().syncOn && !cfg().sheetUrl.isBlank());
        step("Danh sách chuẩn", list(), () -> ui.engine.targets() != null || cfg().baseline == BaselineMode.FROM_A);
        step("Thành viên", people(), () -> cfg().members.size() > 1 && cfg().members.stream().allMatch(m -> m.role() != Role.MEMBER || !m.accounts().isEmpty()));
        step("Mã mời", inviting(), () -> cfg().members.size() > 1 && cfg().members.stream().allMatch(this::in));
        step("Hằng ngày", daily(), () -> false);
        list.setSelectionMode(ListSelectionModel.SINGLE_SELECTION);
        list.getAccessibleContext().setAccessibleName("Các bước");
        SideLine line = new SideLine();
        list.setCellRenderer((l, s, i, on, focus) -> {
            Theme t = Theme.current();
            boolean ok = desk.here() && s.done.getAsBoolean();
            Icon sign = ok ? Icons.check(t.success.text()) : i == DAILY ? null : Icons.dot(t.dotNone, false);
            return line.show(sign == null ? Icons.clock(t.muted, 14) : sign, (i + 1) + ". " + s.name, i == DAILY ? "xem khi cần" : ok ? "đã xong" : "chưa xong", on);
        });
        list.addListSelectionListener(e -> {
            if (!e.getValueIsAdjusting() && list.getSelectedIndex() >= 0) {
                pages.show(page, String.valueOf(list.getSelectedIndex()));
                Ui.runSafe(list, this::entered);
            }
        });
    }

    private void step(String name, JComponent c, BooleanSupplier done) {
        page.add(scroll(c), String.valueOf(model.size()));
        model.addElement(new Step(name, c, done));
    }

    private ProjectConfig cfg() {
        return ui.project.config();
    }

    /** The first step that is not done yet. */
    private int first() {
        for (int i = 0; i < DAILY; i++) {
            if (i != PLACE && i != INVITE && !model.get(i).done.getAsBoolean()) {
                return i;
            }
        }
        return DAILY;
    }

    private JComponent names() {
        return stack(Theme.SPACE_3, field("Tên dự án", project, ""), field("Tên của bạn", mine, "Hiện ở cột Người làm. Máy khác trong nhóm tự đổi theo."),
                field("Tài khoản web", names, "Tài khoản đăng nhập vào trang web, mỗi tài khoản một cột. Nhiều người dùng chung một tài khoản được."),
                flow(Ui.secondaryBtn("Tài khoản web...", t -> Icons.users(t.fg, 14), () -> AccountDialogs.list(ui, null))));
    }

    private JComponent place() {
        return stack(Theme.SPACE_3, WrappedText.body("Dữ liệu của bạn nên nằm trong OneDrive của chính bạn: mất máy vẫn còn, có lịch sử phiên bản. Workspace không cần chia sẻ cho ai.", 560),
                field("Dự án đang ở", where, ""), flow(placed),
                flow(Ui.secondaryBtn("Chuyển sang thư mục khác...", t -> Icons.move(t.fg), () -> MoveForm.open(ui)), Ui.secondaryBtn("Mở thư mục", t -> Icons.folder(t.fg), () -> Ui.open(ui, ui.project.store().dir()))));
    }

    /** The service that keeps this folder also elsewhere, null = none that is known. */
    static String synced(Path dir) {
        for (Path p = dir.toAbsolutePath(); p != null && p.getFileName() != null; p = p.getParent()) {
            String n = p.getFileName().toString().toLowerCase(Locale.ROOT);
            String s = n.startsWith("onedrive") ? "OneDrive" : n.startsWith("dropbox") ? "Dropbox" : n.matches("google ?drive.*") ? "Google Drive" : n.startsWith("iclouddrive") || n.startsWith("icloud drive") ? "iCloud" : null;
            if (s != null) {
                return s;
            }
        }
        Path one = MoveForm.oneDrive();
        return one != null && dir.toAbsolutePath().startsWith(one.toAbsolutePath()) ? "OneDrive" : null;
    }

    private JComponent sheet() {
        JComponent make = SidePane.text("1. Mở Google Sheets, tạo bảng tính trống, đặt tên theo dự án.", t -> t.baseFont, null);
        JComponent script = SidePane.text("2. Trong Sheet chọn Tiện ích mở rộng > Apps Script, xóa mã mẫu, dán mã của JCrawl rồi lưu.", t -> t.baseFont, null);
        return stack(Theme.SPACE_2, beside(make, Ui.secondaryBtn("Mở Google Sheets", t -> Icons.globe(t.fg), this::google)), beside(script, Ui.secondaryBtn("Chép mã Apps Script", t -> Icons.copy(t.fg), () -> {
            Ui.copyToClipboard(SheetHub.script());
            frame.say("Đã chép mã, dán vào Apps Script.", t -> t.success);
        })), SidePane.text("3. Triển khai > Triển khai mới, loại Ứng dụng web. Thực thi với tư cách Tôi, người có quyền truy cập là Bất kỳ ai. Cho phép khi Google hỏi.", t -> t.baseFont, null),
                field("Địa chỉ ứng dụng web", url, ""), field("Mã dự án", pass, "Mật khẩu của Sheet: lần nối đầu tiên khóa Sheet bằng mã này. Sheet cũ thì gõ mã cũ."), flow(wired, off));
    }

    private void google() {
        String at = "https://sheets.new";
        ui.background("dialog-browse", () -> {
            try {
                java.awt.Desktop.getDesktop().browse(java.net.URI.create(at));
                return true;
            } catch (Exception | LinkageError e) {
                return false;
            }
        }, ok -> {
            if (!ok) {
                Ui.copyToClipboard(at);
                frame.say("Không mở được trình duyệt. Đã chép địa chỉ " + at + ", dán vào trình duyệt.", t -> t.warning);
            }
        });
    }

    private JComponent list() {
        ButtonGroup g = new ButtonGroup();
        JPanel ways = new SidePane.Stack(Theme.SPACE_1);
        for (JRadioButton m : modes) {
            m.setOpaque(false);
            g.add(m);
            ways.add(SidePane.row(m));
        }
        JPanel on = Ui.flow(FlowLayout.LEFT, share, new javax.swing.JLabel("Chia sẻ request và response cho cả nhóm"));
        on.setBorder(BorderFactory.createEmptyBorder(0, -9, 0, 0));
        share.getAccessibleContext().setAccessibleName("Chia sẻ request và response cho cả nhóm");
        return stack(Theme.SPACE_3, WrappedText.body("Mọi tài khoản được đối chiếu với danh sách này: API chưa gọi ghi Chưa gọi, API ngoài danh sách chờ PIC duyệt.", 560), field("Lấy danh sách từ đâu", ways, ""), listed,
                flow(Ui.secondaryBtn("Nạp file chuẩn...", t -> Icons.excel(t.fg), () -> {
                    ui.listPage.loadFile();
                    refresh();
                }), Ui.secondaryBtn("Sheet và cột của báo cáo...", t -> Icons.sliders(t.fg, 14), () -> ui.exportPage.openReview("project"))), on,
                WrappedText.muted("Token, cookie, mật khẩu được che, nhưng nội dung vẫn có thể có dữ liệu thật của khách như email, tên. Chỉ bật khi được phép. Phần này không bao giờ vào file gửi khách.", 560));
    }

    private JComponent people() {
        people.free().columns(List.of(new Column("Người làm", 150, 110, 0), new Column("Vai trò", 96, 86, 130), new Column("Tài khoản", 150, 90, 0), new Column("Tình trạng", 100, 92, 140), new Column("Ghi chú", 120, 70, 0)));
        JScrollPane s = MainPanel.scroll(people.table);
        s.setBorder(BorderFactory.createLineBorder(Theme.current().border));
        s.setPreferredSize(new Dimension(10, Theme.current().scaled(152)));
        role.setRenderer(new javax.swing.DefaultListCellRenderer() {
            private static final long serialVersionUID = 1L;

            @Override
            public Component getListCellRendererComponent(JList<?> l, Object v, int i, boolean on, boolean focus) {
                return super.getListCellRendererComponent(l, v instanceof Role r ? r.label : v, i, on, focus);
            }
        });
        JPanel one = new JPanel(new GridLayout(1, 3, Theme.SPACE_3, 0));
        one.setOpaque(false);
        one.add(field("Tên", name, ""));
        one.add(field("Vai trò", role, ""));
        one.add(field("Ghi chú", note, ""));
        accounts.getAccessibleContext().setAccessibleName("Tài khoản được giao");
        return stack(Theme.SPACE_2, s, flow(add, remove, undo, take), one, roleSays, field("Tài khoản được giao", accounts, ""), flow(person));
    }

    private JComponent inviting() {
        invite.setEditable(false);
        whyNot.setBorder(BorderFactory.createEmptyBorder(0, -4, 0, 0));
        return stack(Theme.SPACE_3, field("Mời ai", to, ""), whyNot, framed(invite),
                WrappedText.muted("Mã có địa chỉ và mật khẩu của Sheet, tài khoản được giao và danh sách chuẩn. Gửi riêng cho từng người, không đăng nơi công khai. Muốn thu hồi thì tạo Sheet mới ở bước 3 rồi mời lại.", 560));
    }

    private JComponent daily() {
        return stack(Theme.SPACE_3, field("Đồng bộ", status, ""), flow(Ui.secondaryBtn("Đồng bộ ngay", t -> Icons.refresh(t.fg), this::sync), Ui.secondaryBtn("Mở file tổng", t -> Icons.excel(t.fg), () -> ui.exportPage.total()),
                Ui.secondaryBtn("Bản lưu...", t -> Icons.save(t.fg), () -> SavesDialog.open(ui)), Ui.secondaryBtn("Chỗ ghi khác nhau...", t -> Icons.compare(t.fg, 14), () -> OddDialog.open(ui))),
                field("Xem ở trang Dự án", SidePane.text("Tổng quan: tiến độ từng tài khoản, ai đang làm gì.\nHỏi đáp: câu chờ trả lời.\nKhách hàng: gửi file cho khách, nhận file khách trả lời.\nXuất file: báo cáo, file tổng tự cập nhật.", t -> t.baseFont, null), ""));
    }

    private void sync() {
        ui.project.syncSoon();
        frame.say("Đang đồng bộ, kết quả hiện ở dòng Đồng bộ.", null);
    }

    // ------------------------------------------------------------------ joining
    private JComponent joining() {
        Path one = MoveForm.oneDrive();
        folder.setText((one != null ? one : Path.of(System.getProperty("user.home", "."))).resolve("JCrawl").toString());
        return stack(Theme.SPACE_3, field("Mã mời", framed(pasted), "PIC gửi cho bạn, bắt đầu bằng " + Invite.PREFIX + " Dán cả mã vào đây."), reads,
                field("Lưu ở thư mục", beside(Ui.high(folder), Ui.secondaryBtn("Chọn thư mục...", t -> Icons.folder(t.fg), this::choose)), "Nên chọn trong OneDrive của bạn, không phải thư mục PIC chia sẻ. JCrawl tạo workspace riêng của bạn ở đó."));
    }

    private JComponent in() {
        others.setBorder(BorderFactory.createEmptyBorder(0, -4, 0, 0));
        return stack(Theme.SPACE_3, joined, SidePane.text("Đăng nhập trình duyệt (qua Burp) bằng tài khoản được giao rồi crawl như bình thường.\nDự án > Danh sách API: mọi API của dự án, dòng bạn chưa gọi ghi Chưa gọi."
                + "\nHỏi đáp: bấm chuột phải vào API để hỏi, ảnh và câu trả lời tự đồng bộ.\nTrước khi tắt Burp bấm Đồng bộ ngay để gửi nốt.", t -> t.baseFont, null), others,
                flow(Ui.secondaryBtn("Đồng bộ ngay", t -> Icons.refresh(t.fg), this::sync), Ui.secondaryBtn("Mở file tổng", t -> Icons.excel(t.fg), () -> ui.exportPage.total()), Ui.secondaryBtn("Nhập mã mời khác", null, () -> show(JOIN))));
    }

    private void choose() {
        Path now = Path.of(folder.getText().isBlank() ? "." : folder.getText().trim());
        while (now != null && !Files.isDirectory(now)) {
            now = now.getParent();
        }
        JFileChooser fc = Ask.fileChooser(now == null ? null : now.toFile());
        fc.setFileSelectionMode(JFileChooser.DIRECTORIES_ONLY);
        fc.setDialogTitle("Chọn thư mục lưu dự án");
        if (fc.showOpenDialog(SwingUtilities.getWindowAncestor(panel)) == JFileChooser.APPROVE_OPTION && fc.getSelectedFile() != null) {
            folder.setText(fc.getSelectedFile().getAbsolutePath());
        }
    }

    // ------------------------------------------------------------------ what is shown
    private void wire() {
        for (JTextField f : List.of(project, mine, url, pass, name, note, folder)) {
            Ui.onType(f, this::told);
        }
        Ui.onType(pasted, () -> {
            code = null;
            bad = false;
            String t = pasted.getText().trim();
            try {
                code = t.isEmpty() ? null : TeamDesk.read(t);
                reads.setText(code == null ? " " : "Dự án " + code.projectName() + ". Bạn là " + code.member() + ", vai " + code.role().label
                        + (code.accounts().isEmpty() ? "" : ", tài khoản " + String.join(", ", code.accounts())) + (code.targetsJson() == null ? "" : ". Có sẵn danh sách chuẩn") + ".");
            } catch (IllegalArgumentException e) {
                bad = true;
                reads.setText(e.getMessage() + ".");
            }
            told();
        });
        for (JRadioButton m : modes) {
            m.addActionListener(e -> told());
        }
        share.onChange(v -> told());
        role.addActionListener(e -> told());
        to.addActionListener(Ui.safe(e -> {
            if (!filling) {
                code();
            }
        }));
        Ui.key(people.table, "DELETE", this::remove);
        Ui.key(people.table, "F2", name::requestFocusInWindow);
    }

    private void show(String card) {
        shows = card;
        frame.say("", null);
        ((CardLayout) panel.getLayout()).show(panel, card);
        if (card.equals(IN)) {
            welcome(null);
        }
        told();
    }

    String showing() {
        return shows;
    }

    /** Everything as the project has it now. What is being typed is not overwritten by {@link #refresh}. */
    private void fill() {
        filling = true;
        ProjectConfig c = cfg();
        project.setText(c.name);
        mine.setText(ui.project.me());
        url.setText(c.sheetUrl);
        pass.setText(c.sheetPass.isEmpty() ? TeamDesk.password() : c.sheetPass);
        modes[c.baseline.ordinal()].setSelected(true);
        share.setSelected(c.shareDetails);
        filling = false;
        refresh();
        fresh();
    }

    /** What others have changed, or another window. */
    void refresh() {
        if (!ready || !desk.here()) {
            if (ready && shows.equals(STEPS) && ui.project.ready()) {
                frame.close();                                    // another project is open: these are not its fields
            }
            return;
        }
        ProjectConfig c = cfg();
        names.setText(c.activeAccounts().isEmpty() ? "Chưa có." : String.join("\n", c.activeAccounts().stream().map(ProjectConfig.Account::display).toList()));
        Path dir = ui.project.store().dir();
        String s = synced(dir);
        where.setText(dir.toString());
        placed.setText(s == null ? "Chưa thấy nằm trong OneDrive" : "Đang nằm trong " + s);
        placed.setToken(s == null ? t -> t.warning : t -> t.success);
        TargetList l = ui.engine.targets();
        listed.setText(l == null ? "Workspace này chưa nạp file Excel chuẩn." : "File đang dùng: " + l.source() + ", " + HistoryPane.number(l.size()) + " dòng.");
        members(edited);
        whom();
        ProjectSync y = ui.project.sync();
        ProjectSync.Status st = y == null ? null : y.status();
        status.setText(st == null || !c.syncOn ? "Đang tắt. Bật ở bước 3." : st.text().isBlank() ? st.state().label : st.text());
        list.repaint();
        told();
    }

    private void members(String pick) {
        ProjectConfig c = cfg();
        List<Line> l = new ArrayList<>();
        for (Member m : c.members) {
            boolean me = m.name().equalsIgnoreCase(ui.project.me()), in = in(m);
            l.add(new Line(m.name(), "", List.of(Cell.bold(m.name(), me ? "bạn" : ""), Cell.of(m.role().label), m.accounts().isEmpty() ? Cell.in("Chưa giao", t -> m.role() == Role.MEMBER ? t.warning : t.neutral)
                    : Cell.of(String.join(", ", m.accounts().stream().map(c::accountDisplay).toList())), Cell.in(in ? "Đã vào" : "Chưa vào", t -> in ? t.success : t.neutral), Cell.of(m.note())), null));
        }
        people.show(l);
        if (pick != null) {
            people.pick(pick);
        }
    }

    /** This person's computer has sent something, or it is the user. */
    private boolean in(Member m) {
        return m.name().equalsIgnoreCase(ui.project.me()) || ui.project.store().records().values().stream()
                .anyMatch(r -> m.name().equalsIgnoreCase(r.owner()) && !SyncRecord.RENAME.equals(r.type()));
    }

    private void picked() {
        if (!ready || filling || !desk.here()) {
            return;
        }
        String id = people.current();
        Member m = id == null ? null : cfg().member(id);
        if (m == null || m.name().equals(edited)) {
            told();
            return;
        }
        put(m);
    }

    private void put(Member m) {
        filling = true;
        edited = m == null ? null : m.name();
        name.setText(m == null ? "" : m.name());
        role.setSelectedItem(m == null ? Role.MEMBER : m.role());
        note.setText(m == null ? "" : m.note());
        given = m == null ? List.of() : List.copyOf(m.accounts());
        filling = false;
        told();
    }

    private void fresh() {
        people.table.clearSelection();
        put(null);
        name.requestFocusInWindow();
    }

    private void give(String letter, boolean on) {
        List<String> l = new ArrayList<>(given);
        l.remove(letter);
        if (on) {
            l.add(letter);
        }
        given = l.stream().sorted().toList();
        told();
    }

    private boolean personChanged() {
        Member m = edited == null ? null : cfg().member(edited);
        return m == null ? !name.getText().isBlank() : !m.name().equals(name.getText().trim()) || m.role() != role.getSelectedItem() || !m.note().equals(note.getText().trim()) || !m.accounts().equals(given);
    }

    private void whom() {
        String was = (String) to.getSelectedItem();
        List<String> l = cfg().members.stream().filter(m -> !m.name().equalsIgnoreCase(ui.project.me())).sorted((a, b) -> Boolean.compare(in(a), in(b))).map(Member::name).toList();
        List<String> now = new ArrayList<>();
        for (int i = 0; i < to.getItemCount(); i++) {
            now.add(to.getItemAt(i));
        }
        filling = true;
        if (!now.equals(l)) {
            to.removeAllItems();
            l.forEach(to::addItem);
            if (l.contains(was)) {
                to.setSelectedItem(was);
            }
        }
        filling = false;
        code();
    }

    /** The invite of the one chosen, or why there is none and the way there. */
    private void code() {
        whyNot.removeAll();
        try {
            String c = desk.invite((String) to.getSelectedItem());
            if (!c.equals(invite.getText())) {
                invite.setText(c);
                invite.setCaretPosition(0);
            }
        } catch (IllegalArgumentException e) {
            invite.setText("");
            whyNot.add(Ui.muted(e.getMessage()));
            int at = cfg().sheetUrl.isBlank() && to.getItemCount() > 0 ? SHEET : PEOPLE;
            whyNot.add(Ui.secondaryBtn("Tới bước " + model.get(at).name, null, () -> list.setSelectedIndex(at)));
        }
        whyNot.setVisible(whyNot.getComponentCount() > 0);
        copy.setEnabled(!invite.getText().isEmpty());
        whyNot.revalidate();
    }

    private void entered() {
        frame.say("", null);
        refresh();
        int i = list.getSelectedIndex();
        JComponent f = i == PROJECT ? project : i == SHEET ? url : i == PEOPLE ? name : null;
        if (f != null) {
            f.requestFocusInWindow();
        }
    }

    private BaselineMode mode() {
        for (int i = 0; i < modes.length; i++) {
            if (modes[i].isSelected()) {
                return BaselineMode.values()[i];
            }
        }
        return BaselineMode.BOTH;
    }

    /** Something of the step in sight is typed and not saved. */
    boolean unsaved() {
        if (!shows.equals(STEPS) || !desk.here()) {
            return false;
        }
        return switch (list.getSelectedIndex()) {
            case PROJECT -> !project.getText().trim().equals(cfg().name) || !mine.getText().trim().equals(ui.project.me());
            case SHEET -> !url.getText().trim().equals(cfg().sheetUrl) || !cfg().sheetPass.isEmpty() && !pass.getText().trim().equals(cfg().sheetPass);
            case LIST -> mode() != cfg().baseline || share.isOn() != cfg().shareDetails;
            case PEOPLE -> personChanged();
            default -> false;
        };
    }

    /** Which buttons there are, and which can be pressed. */
    private void told() {
        if (!ready || filling) {
            return;
        }
        boolean steps = shows.equals(STEPS), can = desk.here() && ui.project.canManage();
        int i = steps ? list.getSelectedIndex() : -1;
        back.setVisible(steps || shows.equals(JOIN));
        next.setVisible(steps && i < DAILY);
        save.setVisible(i == PROJECT || i == LIST);
        save.setEnabled(unsaved() || i == PROJECT && desk.here() && cfg().member(ui.project.me()) == null);
        connect.setVisible(i == SHEET);
        copy.setVisible(i == INVITE);
        join.setVisible(shows.equals(JOIN));
        join.setEnabled(code != null && !folder.getText().isBlank());
        project.setEnabled(can);
        if (desk.here()) {
            ProjectConfig c = cfg();
            boolean on = c.syncOn && !c.sheetUrl.isBlank();
            wired.setText(on ? "Đang đồng bộ" : c.sheetUrl.isBlank() ? "Chưa nối" : "Đang tắt");
            wired.setToken(on ? t -> t.success : t -> t.neutral);
            off.setVisible(on);
            connect.setEnabled(can && (!on || unsaved()));
            connect.setToolTipText(can ? on && !unsaved() ? "Đang nối đúng Sheet này" : null : "Chỉ PIC và PIC phụ nối Sheet");
            for (JRadioButton m : modes) {
                m.setEnabled(can);
            }
            share.setEnabled(can);
            Role r = (Role) role.getSelectedItem();
            roleSays.setText(r == Role.PIC ? "Toàn quyền. Mỗi dự án một PIC, PIC đang có thành PIC phụ." : r == Role.DEPUTY ? "Như PIC, nhưng không giao được vai PIC và PIC phụ." : "Crawl tài khoản được giao, đặt câu hỏi.");
            accounts.show(c.activeAccounts().stream().map(a -> new TickLine.Item(a.letter(), a.display(), "", given.contains(a.letter()))).toList());
            Member m = edited == null ? null : c.member(edited);
            person.setText(m == null ? "Thêm người này" : "Lưu " + Text.cut(m.name(), 24));
            person.setEnabled(personChanged() && !name.getText().isBlank());
            remove.setEnabled(m != null && m.role() != Role.PIC && desk.hands(m, Role.MEMBER) == null);
            remove.setToolTipText(m == null ? "Bôi một người trong bảng" : m.role() == Role.PIC ? "Giao vai PIC cho người khác trước" : "Kết quả người này đã làm vẫn giữ");
            undo.setEnabled(takeBack != null);
            Member me = c.member(ui.project.me());
            take.setVisible(me != null && me.role() == Role.DEPUTY);
        }
        changed.run();
    }

    /** What Enter presses: the button that brings the user on. */
    JButton main() {
        for (JButton b : List.of(join, connect, copy, save)) {
            if (b.isVisible() && b.isEnabled()) {
                return b;
            }
        }
        return next.isVisible() ? next : null;
    }

    // ------------------------------------------------------------------ what is done
    /** Does it, or says why not. */
    private boolean tried(Runnable r) {
        try {
            r.run();
            return true;
        } catch (IllegalArgumentException e) {
            frame.say(e.getMessage(), t -> t.danger);
            return false;
        }
    }

    private void back() {
        if (shows.equals(STEPS) && list.getSelectedIndex() > 0) {
            list.setSelectedIndex(list.getSelectedIndex() - 1);
        } else {
            show(START);
        }
    }

    private void next() {
        int i = list.getSelectedIndex();
        if (i >= DAILY || (i == PROJECT || i == LIST) && unsaved() && !save()) {
            return;
        }
        if (i == PEOPLE && unsaved() && !person()) {
            return;
        }
        list.setSelectedIndex(i + 1);
    }

    boolean save() {
        boolean ok = list.getSelectedIndex() == PROJECT ? tried(() -> desk.names(project.getText(), mine.getText())) : saveList();
        if (ok) {
            refresh();
            frame.say("Đã lưu.", t -> t.success);
        }
        return ok;
    }

    private boolean saveList() {
        boolean on = share.isOn();
        if (on && desk.here() && !cfg().shareDetails && !ui.confirmDialog("Chia sẻ request và response của mọi người cho cả nhóm?\nNội dung đã che token, cookie, mật khẩu, lưu trong Google Drive của dự án và trên máy từng người.")) {
            return false;
        }
        return tried(() -> desk.list(mode(), on));
    }

    void connect() {
        String u = url.getText(), p = pass.getText();
        frame.work("Đang hỏi Google Sheet...", () -> desk.connect(u, p), said -> {
            url.setText(cfg().sheetUrl);
            pass.setText(cfg().sheetPass);
            refresh();
            frame.say(said, t -> t.success);
        });
    }

    void disconnect() {
        frame.work("Đang tắt...", () -> {
            desk.disconnect();
            return true;
        }, x -> {
            refresh();
            frame.say("Đã tắt đồng bộ. Kết quả mới chỉ nằm trên máy này cho tới khi bật lại.", null);
        });
    }

    boolean person() {
        String old = edited, n = name.getText().trim();
        boolean ok = tried(() -> takeBack = desk.person(old, n, (Role) role.getSelectedItem(), given, note.getText().trim()));
        if (ok) {
            edited = n;
            refresh();
            if (old == null) {
                fresh();                                          // the next one can be typed at once
            }
            frame.say(old == null ? "Đã thêm " + n + "." : "Đã lưu " + n + ".", t -> t.success);
        }
        return ok;
    }

    void remove() {
        String who = edited;
        if (who != null && remove.isEnabled() && tried(() -> takeBack = desk.remove(who))) {
            fresh();
            refresh();
            frame.say("Đã bỏ " + who + " khỏi nhóm. Kết quả đã làm vẫn giữ. Người này còn mã mời cũ thì vẫn ghi được vào Sheet.", null);
        }
    }

    void undo() {
        if (takeBack != null && tried(takeBack)) {
            takeBack = null;
            fresh();
            refresh();
            frame.say("Đã hoàn tác.", null);
        }
    }

    private void takeOver() {
        if (tried(desk::takeOver)) {
            refresh();
            frame.say("Bạn là PIC của dự án.", t -> t.success);
        }
    }

    private void copy() {
        if (!invite.getText().isEmpty()) {
            Ui.copyToClipboard(invite.getText());
            frame.say("Đã chép mã mời của " + to.getSelectedItem() + ". Gửi riêng cho người đó.", t -> t.success);
        }
    }

    void join() {
        Invite i = code;
        if (i == null) {
            return;
        }
        String at = folder.getText();
        frame.work("Đang chuẩn bị workspace...", () -> TeamDesk.prepare(ui.workspaces, i, at), j -> {
            TeamDesk.enter(ui, j, i);
            desk = new TeamDesk(ui);
            pasted.setText("");
            show(IN);
            welcome(i);
            frame.say(j.again() ? "Bạn đã tham gia từ trước, mở lại workspace đó." : "Đã tham gia. Đồng bộ đang bật.", t -> t.success);
        });
    }

    /** {@code i} null = joined earlier. */
    private void welcome(Invite i) {
        ProjectConfig c = cfg();
        String my = ui.project.myLetter();
        joined.setText("Bạn đang ở dự án " + c.name + ", tài khoản " + c.accountDisplay(my) + ".");
        others.removeAll();
        Member m = c.member(ui.project.me());
        List<String> all = i != null ? i.accounts() : m == null ? List.of() : m.accounts();
        for (String l : all) {
            if (!l.equalsIgnoreCase(my)) {
                others.add(Ui.secondaryBtn("Mở workspace cho tài khoản " + Text.cut(c.accountDisplay(l), 30) + "...", t -> Icons.plus(t.fg), () -> AccountDialogs.next(ui, l)));
            }
        }
        others.setVisible(others.getComponentCount() > 0);
        others.revalidate();
    }

    // ------------------------------------------------------------------ the window
    static TeamForm open(MainPanel ui) {
        if (!ui.project.ready()) {
            ui.project.workspaceChanged();
        }
        DialogFrame f = new DialogFrame(ui, "Làm chung", ui.project.ready() ? "Dự án " + ui.project.config().name : "Workspace này chưa có dự án", 880);
        TeamForm t = new TeamForm(ui, Frame.of(f));
        f.fill(t.panel, 0);
        JButton close = f.closeButton("Đóng");
        f.left(t.back).right(close, t.next, t.save, t.connect, t.copy, t.join);
        t.changed = () -> f.enter(t.main() == null ? close : t.main());
        boolean[] told = {false};
        f.beforeClose(() -> {
            if (!t.unsaved() || told[0]) {
                return true;
            }
            told[0] = true;
            f.say("Phần vừa gõ chưa lưu. Bấm Đóng lần nữa để bỏ.", x -> x.warning);
            return false;
        });
        Runnable came = t::refresh;
        ui.project.addListener(came);
        f.onClose(() -> ui.project.removeListener(came));
        t.changed.run();
        f.show();
        return t;
    }
}
