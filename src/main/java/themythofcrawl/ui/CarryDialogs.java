package themythofcrawl.ui;

import java.awt.BorderLayout;
import java.awt.Component;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.EnumMap;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Consumer;

import javax.swing.BorderFactory;
import javax.swing.Box;
import javax.swing.ButtonGroup;
import javax.swing.JButton;
import javax.swing.JCheckBox;
import javax.swing.JComboBox;
import javax.swing.JComponent;
import javax.swing.JFileChooser;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JPasswordField;
import javax.swing.JRadioButton;
import javax.swing.JScrollPane;
import javax.swing.JTable;
import javax.swing.JTextField;
import javax.swing.table.AbstractTableModel;
import javax.swing.table.DefaultTableCellRenderer;

import themythofcrawl.carry.Clones;
import themythofcrawl.carry.Merge;
import themythofcrawl.carry.Pack;
import themythofcrawl.carry.Part;
import themythofcrawl.carry.Sealed;
import themythofcrawl.carry.SharedSettings;
import themythofcrawl.core.Text;
import themythofcrawl.project.ProjectStore;
import themythofcrawl.store.FileStorage;
import themythofcrawl.store.Machine;
import themythofcrawl.store.Workspaces;
import themythofcrawl.ui.kit.ThemedTable;
import themythofcrawl.ui.kit.WrappedText;
import themythofcrawl.ui.theme.Theme;

/** V_16.13 (P3 to P5): the windows of "bản cha / bản con", merging and settings per project. The work is in {@link Carry}. */
final class CarryDialogs {
    private static final DateTimeFormatter HM = DateTimeFormatter.ofPattern("HH:mm");
    private static final DateTimeFormatter DM_HM = DateTimeFormatter.ofPattern("HH:mm 'ngày' dd/MM");

    private CarryDialogs() {
    }

    static String when(long ms) {
        LocalDateTime t = LocalDateTime.ofInstant(Instant.ofEpochMilli(ms), ZoneId.systemDefault());
        LocalDate today = LocalDate.now();
        return t.toLocalDate().equals(today) ? t.format(HM) + " hôm nay"
                : t.toLocalDate().equals(today.minusDays(1)) ? t.format(HM) + " hôm qua" : t.format(DM_HM);
    }

    static String size(long bytes) {
        return bytes < 1 << 20 ? Math.max(1, bytes / 1024) + " KB" : String.format(java.util.Locale.GERMANY, "%.1f MB", bytes / 1048576.0);
    }

    // ------------------------------------------------------------------ parts of the forms
    /** A new password, typed twice. */
    static final class NewPassword {
        final JPasswordField one = new JPasswordField(24);
        final JPasswordField two = new JPasswordField(24);

        void into(DialogFrame f) {
            f.field("Mật khẩu của file", one, "Ít nhất " + Sealed.MIN_PASSWORD + " ký tự. Máy kia phải nhập đúng mật khẩu này. JCrawl không lưu lại, "
                    + "quên là không mở được file.");
            f.field("Nhập lại mật khẩu", two, "");
            JCheckBox show = new JCheckBox("Hiện mật khẩu");
            char dot = one.getEchoChar();
            show.addItemListener(e -> {
                one.setEchoChar(show.isSelected() ? 0 : dot);
                two.setEchoChar(show.isSelected() ? 0 : dot);
            });
            f.add(show);
        }

        /** Null = fine. */
        String wrong() {
            char[] a = one.getPassword();
            char[] b = two.getPassword();
            try {
                return a.length < Sealed.MIN_PASSWORD ? "Mật khẩu cần ít nhất " + Sealed.MIN_PASSWORD + " ký tự."
                        : !Arrays.equals(a, b) ? "Hai lần nhập mật khẩu không giống nhau." : null;
            } finally {
                Arrays.fill(a, '\0');
                Arrays.fill(b, '\0');
            }
        }
    }

    /** V_16.16 (R5): what of the workspace goes along. */
    static final class What {
        final JRadioButton all;
        final JRadioButton some = new JRadioButton("Chọn nhánh");
        final BranchTicks ticks;
        final JCheckBox messages = new JCheckBox("Kèm request và response", true);
        final JCheckBox excel = new JCheckBox("Kèm file Excel chuẩn", true);
        private final WrappedText light = WrappedText.muted("Gói nhẹ: chỉ có đường dẫn, mã trả lời, vị trí trong cây, nhãn, lỗi và câu hỏi. Ở máy kia chưa gửi lại "
                + "được cho tới khi mở lại trang có API đó. Nội dung lỗi và câu hỏi vẫn đi theo, kể cả chữ bạn đã dán vào.", 500);

        What(MainPanel ui) {
            all = new JRadioButton("Tất cả nhánh (" + ui.engine.groups().size() + " API)", true);
            ticks = new BranchTicks(ui.engine, () -> { });
        }

        void into(DialogFrame f) {
            JLabel l = new JLabel("Mang theo");
            l.setFont(Theme.current().boldFont);
            f.add(l, Theme.SPACE_1);
            ButtonGroup g = new ButtonGroup();
            JPanel row = Ui.flow(FlowLayout.LEFT);
            for (JRadioButton b : List.of(all, some)) {
                g.add(b);
                row.add(b);
            }
            f.add(row, Theme.SPACE_1);
            f.add(ticks, Theme.SPACE_2);
            ticks.setVisible(false);
            some.addItemListener(e -> {
                ticks.setVisible(some.isSelected());
                f.fit();
                if (some.isSelected()) {
                    (ticks.search.isVisible() ? ticks.search : ticks.list).requestFocusInWindow();
                }
            });
            f.add(messages, 2);
            f.add(light, 0);
            f.add(Box.createVerticalStrut(Theme.SPACE_1), Theme.SPACE_1);
            light.setVisible(false);
            messages.addItemListener(e -> {
                light.setVisible(!messages.isSelected());
                f.fit();
            });
        }

        /** The last of the ticks, next to those for pictures and tokens. */
        void excel(MainPanel ui, DialogFrame f) {
            if (ui.engine.targets() != null) {
                f.add(excel, 2);
            }
        }

        /** Null = fine. */
        String wrong() {
            return some.isSelected() && ticks.picked().isEmpty() && ticks.pickedOwn().isEmpty() ? "Chưa chọn nhánh nào để mang theo." : null;
        }

        Part part() {
            return new Part(some.isSelected() ? ticks.picked() : List.of(), some.isSelected() ? ticks.pickedOwn() : List.of(), messages.isSelected(),
                    excel.isSelected());
        }
    }

    /** Asked until this computer has a name of its own; null = it has one. */
    private static JTextField machineField(MainPanel ui, DialogFrame f) {
        Machine me = ui.carry.me();
        if (me.named()) {
            return null;
        }
        JTextField t = new JTextField(24);
        f.field("Gọi máy này là", t, "Ví dụ: PC công ty. Tên này hiện ở máy kia, để biết phần nào làm ở đâu.");
        return t;
    }

    private static boolean name(MainPanel ui, DialogFrame f, JTextField machine) {
        if (machine == null) {
            return true;
        }
        if (machine.getText().isBlank()) {
            f.wrong("Chưa đặt tên cho máy này.");
            machine.requestFocusInWindow();
            return false;
        }
        ui.carry.renameMachine(machine.getText());
        return true;
    }

    /** Where to write the file; null = the user changed their mind. */
    private static Path saveAs(MainPanel ui, DialogFrame f, String name) {
        JFileChooser fc = chooser(ui);
        fc.setDialogTitle("Lưu file " + Pack.EXT);
        fc.setSelectedFile(new File(fc.getCurrentDirectory(), name));
        if (fc.showSaveDialog(f.dialog) != JFileChooser.APPROVE_OPTION) {
            return null;
        }
        Path p = fc.getSelectedFile().toPath(), chosen = p;
        if (!p.getFileName().toString().toLowerCase(java.util.Locale.ROOT).endsWith(Pack.EXT)) {
            p = p.resolveSibling(p.getFileName() + Pack.EXT);
        }
        ui.uiPrefs.set(PREF_DIR, String.valueOf(p.toAbsolutePath().getParent()));
        return !p.equals(chosen) && Files.exists(p) && !ui.confirmDialog("Ghi đè " + p.getFileName() + "?\nFile này đã có, nội dung cũ sẽ mất.") ? null : p;      // the chosen name was asked about already
    }

    private static final String PREF_DIR = "tmoc.carry.dir";

    private static JFileChooser chooser(MainPanel ui) {
        String last = ui.uiPrefs.get(PREF_DIR);
        JFileChooser fc = Ask.fileChooser(Text.blank(last) ? null : new File(last));
        fc.setFileFilter(new javax.swing.filechooser.FileNameExtensionFilter("Workspace JCrawl (*" + Pack.EXT + ")", Pack.EXT.substring(1)));
        return fc;
    }

    private static String today() {
        return LocalDateTime.now().format(DateTimeFormatter.ofPattern("ddMM-HHmm"));
    }

    private static boolean blocked(MainPanel ui) {
        String no = ui.carry.notNow();
        if (no != null) {
            ui.info(no);
        }
        return no != null;
    }

    private static JComponent path(Path p) {
        JTextField t = new JTextField(p.toString());
        t.setEditable(false);
        t.setCaretPosition(0);
        return t;
    }

    // ------------------------------------------------------------------ 1. a child to take along
    static void makeChild(MainPanel ui) {
        if (blocked(ui)) {
            return;
        }
        DialogFrame f = new DialogFrame(ui, "Tạo bản con mang đi", "Workspace " + ui.engine.workspaceName() + ", " + ui.engine.groups().size() + " API", 560);
        JTextField machine = machineField(ui, f);
        JTextField to = new JTextField("Laptop", 24);
        f.field("Mang tới máy nào", to, "");
        List<JCheckBox> also = new ArrayList<>();
        List<Path> dirs = new ArrayList<>();
        JPanel accounts = new JPanel();
        accounts.setLayout(new javax.swing.BoxLayout(accounts, javax.swing.BoxLayout.Y_AXIS));
        accounts.setOpaque(false);
        What what = new What(ui);
        what.into(f);
        f.add(accounts, 0);
        NewPassword pw = new NewPassword();
        pw.into(f);
        what.excel(ui, f);
        JCheckBox images = new JCheckBox("Kèm ảnh của câu hỏi", true);
        JCheckBox tokens = new JCheckBox("Kèm token đăng nhập của các vai trò", false);
        f.add(images, 2);
        f.add(tokens);
        f.add(DialogFrame.note("Bản này vẫn làm tiếp được bình thường trong lúc bản con ở ngoài. Request đã bắt vốn có token và cookie của tài khoản crawl, "
                + "nên giữ file cẩn thận, hoặc bỏ chọn \"Kèm request và response\". Token server theo dõi và mật khẩu Elastic không bao giờ nằm trong file.",
                t -> t.info));
        JButton go = Ui.solidPrimary("Tạo file...", null);
        go.addActionListener(e -> {
            String wrong = what.wrong() != null ? what.wrong() : pw.wrong();
            if (!name(ui, f, machine)) {
                return;
            }
            if (to.getText().isBlank() || wrong != null) {
                f.wrong(to.getText().isBlank() ? "Chưa ghi mang tới máy nào." : wrong);
                return;
            }
            Path file = saveAs(ui, f, ProjectStore.safe(ui.engine.workspaceName()) + "-mang-di-" + today() + Pack.EXT);
            if (file == null) {
                return;
            }
            List<Path> list = new ArrayList<>(List.of(ui.carry.here()));
            for (int i = 0; i < also.size(); i++) {
                if (also.get(i).isSelected()) {
                    list.add(dirs.get(i));
                }
            }
            char[] p = pw.one.getPassword();
            Part part = what.part();
            f.work("Đang ghi và kiểm lại file...", () -> {
                try {
                    return ui.carry.makeChild(file, p, list, to.getText().trim(), images.isSelected(), tokens.isSelected(), part);
                } finally {
                    Arrays.fill(p, '\0');
                }
            }, m -> {
                f.close();
                ui.carry.refresh(true);
                ui.engine.log("Đã tạo bản con cho " + to.getText().trim() + ": " + m.apis() + " API, " + file, null);
                written(ui, "Đã tạo bản con", m, "Chép file này sang " + to.getText().trim() + ". Ở đó mở JCrawl, bấm Workspace, chọn \"Thêm workspace từ file...\" và "
                        + "nhập mật khẩu.", null);
            });
        });
        f.right(f.closeButton("Hủy"), go);
        f.show();
        ui.background("carry-accounts", () -> ui.carry.accounts(), l -> {
            for (Workspaces.Info i : l) {
                JCheckBox c = new JCheckBox("Mang thêm " + i.name() + " (" + i.apis() + " API)");
                also.add(c);
                dirs.add(i.dir());
                accounts.add(c);
            }
            if (!l.isEmpty() && f.dialog.isShowing()) {
                accounts.add(Box.createVerticalStrut(Theme.SPACE_2));
                f.fit();
            }
        });
    }

    private static void written(MainPanel ui, String title, Clones.Made m, String next, JButton extra) {
        DialogFrame f = new DialogFrame(ui, title, m.apis() + " API, " + size(m.size()), 560);
        f.field("File", path(m.file()), "");
        f.add(DialogFrame.note(next, t -> t.success));
        f.left(Ui.secondaryBtn("Mở thư mục", Icons::folder, () -> Ui.open(ui, m.file().toAbsolutePath().getParent())));
        if (extra != null) {
            f.left(extra);
            extra.addActionListener(e -> f.close());
        }
        f.right(f.closeButton("Xong"));
        f.show();
    }

    static void export(MainPanel ui) {
        if (blocked(ui)) {
            return;
        }
        DialogFrame f = new DialogFrame(ui, "Xuất workspace ra file", "Workspace " + ui.engine.workspaceName() + ", " + ui.engine.groups().size() + " API", 560);
        f.add(WrappedText.body("Dùng khi đưa workspace cho người khác xem hoặc gộp vào của họ. Muốn mang về nhà làm rồi gộp lại thì chọn \"Tạo bản con mang đi...\".", 500));
        JTextField machine = machineField(ui, f);
        What what = new What(ui);
        what.into(f);
        NewPassword pw = new NewPassword();
        pw.into(f);
        what.excel(ui, f);
        JCheckBox images = new JCheckBox("Kèm ảnh của câu hỏi", true);
        f.add(images);
        JButton go = Ui.solidPrimary("Tạo file...", null);
        go.addActionListener(e -> {
            String wrong = what.wrong() != null ? what.wrong() : pw.wrong();
            if (!name(ui, f, machine)) {
                return;
            }
            if (wrong != null) {
                f.wrong(wrong);
                return;
            }
            Path file = saveAs(ui, f, ProjectStore.safe(ui.engine.workspaceName()) + "-" + today() + Pack.EXT);
            if (file != null) {
                char[] p = pw.one.getPassword();
                Part part = what.part();
                f.work("Đang ghi và kiểm lại file...", () -> ui.carry.export(file, p, images.isSelected(), part), m -> {
                    f.close();
                    written(ui, "Đã xuất workspace", m, "Người nhận mở JCrawl, bấm Workspace, chọn \"Thêm workspace từ file...\" và nhập mật khẩu.", null);
                });
            }
        });
        f.right(f.closeButton("Hủy"), go);
        f.show();
    }

    // ------------------------------------------------------------------ 3. the child gives its work back
    static void giveBack(MainPanel ui) {
        Clones.Parent parent = ui.carry.state.parent();
        if (parent == null || blocked(ui)) {
            return;
        }
        DialogFrame f = new DialogFrame(ui, "Trả về bản cha", parent.name() + ", bản cha ở " + parent.machine() + ", tách lúc " + when(parent.at()), 560);
        JPanel counts = new JPanel();
        counts.setLayout(new javax.swing.BoxLayout(counts, javax.swing.BoxLayout.Y_AXIS));
        counts.setOpaque(false);
        f.add(counts);
        JCheckBox all = new JCheckBox("Gửi lại tất cả từ lúc tách", false);
        if (!parent.returns().isEmpty()) {
            Clones.Return r = parent.returns().get(parent.returns().size() - 1);
            f.add(all, 2);
            f.add(WrappedText.muted("Đã trả " + parent.returns().size() + " lần, lần cuối " + when(r.at()) + ". Chọn ô này khi file lần trước bị mất. Bản cha "
                    + "tự bỏ qua phần đã gộp.", 500));
        }
        JTextField machine = machineField(ui, f);
        NewPassword pw = new NewPassword();
        pw.into(f);
        JCheckBox images = new JCheckBox("Kèm ảnh của câu hỏi", true);
        f.add(images);
        JButton go = Ui.solidPrimary("Lưu file trả về...", null);
        go.addActionListener(e -> {
            String wrong = pw.wrong();
            if (!name(ui, f, machine)) {
                return;
            }
            if (wrong != null) {
                f.wrong(wrong);
                return;
            }
            Path file = saveAs(ui, f, ProjectStore.safe(parent.name()) + "-tra-ve-" + today() + Pack.EXT);
            if (file == null) {
                return;
            }
            char[] p = pw.one.getPassword();
            f.work("Đang ghi và kiểm lại file...", () -> {
                try {
                    return java.util.Optional.ofNullable(ui.carry.giveBack(file, p, all.isSelected(), images.isSelected()));
                } finally {
                    Arrays.fill(p, '\0');
                }
            }, o -> {
                if (o.isEmpty()) {
                    f.say("Chưa có gì mới để trả.", null);
                    return;
                }
                f.close();
                ui.carry.refresh(true);
                ui.engine.log("Đã tạo file trả về " + parent.machine() + ": " + o.get().apis() + " API, " + file, null);
                JButton del = Ui.secondaryBtn("Xóa bản con khỏi máy này...", t -> Icons.trash(t.danger.text()), () -> deleteChild(ui));
                written(ui, "Đã tạo file trả về", o.get(), "Mang file về " + parent.machine() + ", bấm Workspace, chọn \"Thêm workspace từ file...\". JCrawl tự gộp vào bản "
                        + "cha. Ở máy này vẫn làm tiếp được, lần sau chỉ gửi phần mới.", del);
            });
        });
        f.right(f.closeButton("Hủy"), go);
        Runnable count = () -> f.look("Đang đếm phần đã làm...", () -> ui.carry.waiting(all.isSelected()), w -> {
            counts.removeAll();
            counts.add(DialogFrame.count(t -> Icons.plus(t.success.text()), "API mới", "" + w.added()));
            counts.add(DialogFrame.count(t -> Icons.refresh(t.info.text()), "API đã đổi", "" + w.changed()));
            counts.add(DialogFrame.count(t -> Icons.trash(t.danger.text()), "API đã xóa", "" + w.deleted()));
            counts.add(DialogFrame.count(Icons::folder, "Nhánh mới trên cây", "" + w.branches()));
            counts.add(DialogFrame.count(t -> Icons.save(t.info.text()), "Mẫu xuất file", w.files() ? "có thay đổi" : "không đổi"));
            counts.add(DialogFrame.count(t -> Icons.lock(t.muted, 14), "Token đăng nhập, token server", "không kèm"));
            go.setEnabled(!w.nothing());
            if (w.nothing()) {
                f.say("Chưa có gì mới để trả" + (parent.returns().isEmpty() ? "." : " từ lần trả trước."), null);
            }
            f.fit();
        });
        all.addItemListener(e -> count.run());
        f.show();
        count.run();
    }

    /** R3: the child goes from this computer; asks, and says what would be lost. */
    static void deleteChild(MainPanel ui) {
        Carry c = ui.carry;
        Path dir = c.here();
        if (dir == null || Clones.parent(dir) == null) {
            return;
        }
        DialogFrame f = new DialogFrame(ui, "Xóa bản con khỏi máy này", "Workspace " + ui.engine.workspaceName() + ", " + ui.engine.groups().size() + " API", 520);
        JLabel l = new JLabel(" ");
        f.add(l);
        JButton del = Ui.dangerBtn("Xóa bản con", t -> Icons.trash(t.danger.text()));
        del.setEnabled(false);
        del.addActionListener(e -> f.work("Đang xóa...", () -> {
            List<Workspaces.Info> others = c.workspaces().stream().map(Workspaces::info).filter(i -> i != null && !Carry.same(i.dir(), dir)).toList();
            FileStorage next = others.isEmpty() ? ui.workspaces.create("Default", "Default") : ui.workspaces.open(others.get(0).dir());
            ui.qaPage.keepTyped();
            ui.engine.open(next);
            ui.workspaces.delete(dir);
            Path p = Carry.project(dir);
            boolean left = Files.isDirectory(p) && Workspaces.inProject(p).isEmpty() && !Carry.same(p, Carry.project(next.dir()));
            return new Object[] {next, left ? p : null};
        }, r -> {
            f.close();
            FileStorage st = (FileStorage) r[0];
            ui.workspaceOpened(st);
            if (r[1] != null) {
                ui.info("Đã xóa bản con khỏi máy này. Đang mở " + st.name() + ".\nThư mục dự án vẫn còn file khác (cài đặt, sao lưu), không cần nữa thì xóa tay:\n" + r[1]);
            } else {
                ui.flash("Đã xóa bản con khỏi máy này. Đang mở " + st.name());
            }
        }));
        JButton keep = f.closeButton("Giữ lại");
        f.right(keep, del).enter(keep);
        f.show();
        f.look("Đang kiểm phần chưa trả...", () -> c.waiting(false), w -> {
            l.setVisible(false);
            del.setEnabled(true);
            f.add(w.nothing() ? DialogFrame.note("Mọi thứ đã nằm trong file trả về. Chỉ xóa khi đã gộp xong ở bản cha: xóa rồi thì không lấy lại được.", t -> t.warning)
                    : DialogFrame.note("Còn " + left(w) + " chưa trả về bản cha. Xóa bây giờ là mất phần này.", t -> t.danger));
            f.add(path(dir));
            f.fit();
        });
    }

    static String left(Clones.Waiting w) {
        return !w.apis().isEmpty() ? w.apis().size() + " API" : w.tree() ? "thay đổi trên cây" : "mẫu xuất file";
    }

    // ------------------------------------------------------------------ 2 and 4. one door for every file
    static void add(MainPanel ui) {
        JFileChooser fc = chooser(ui);
        fc.setDialogTitle("Chọn file " + Pack.EXT + " (bản con, file trả về hoặc workspace)");
        if (fc.showOpenDialog(ui.root()) != JFileChooser.APPROVE_OPTION) {
            return;
        }
        Path file = fc.getSelectedFile().toPath();
        ui.uiPrefs.set(PREF_DIR, String.valueOf(file.toAbsolutePath().getParent()));
        add(ui, file);
    }

    static void add(MainPanel ui, Path file) {
        DialogFrame f = new DialogFrame(ui, "Thêm workspace từ file", file.getFileName().toString(), 480);
        JPasswordField pw = new JPasswordField(24);
        f.field("Mật khẩu của file", pw, "");
        JButton go = Ui.solidPrimary("Mở file", null);
        go.addActionListener(e -> {
            char[] p = pw.getPassword();
            if (p.length == 0) {
                f.wrong("Chưa nhập mật khẩu.");
                return;
            }
            f.work("Đang mở và kiểm file...", () -> {
                try {
                    byte[] start;
                    try (java.io.InputStream i = Files.newInputStream(file)) {
                        start = i.readNBytes(64);
                    }
                    if (!Sealed.looksRight(start)) {
                        throw new IOException(file.getFileName() + " không phải file " + Pack.EXT + " của JCrawl.");
                    }
                    Pack.Opened o = ui.carry.open(file, p);
                    return new Object[] {o, ui.carry.look(o)};
                } finally {
                    Arrays.fill(p, '\0');
                }
            }, r -> {
                f.close();
                @SuppressWarnings("unchecked")
                List<Carry.Item> items = (List<Carry.Item>) r[1];
                found(ui, (Pack.Opened) r[0], items);
            });
        });
        f.right(f.closeButton("Hủy"), go);
        f.show();
        pw.requestFocusInWindow();
    }

    /** What is in the file and what can be done with it here. */
    static void found(MainPanel ui, Pack.Opened pack, List<Carry.Item> items) {
        switch (pack.kind()) {
            case CLONE -> foundChild(ui, pack, items);
            case RETURN -> foundReturn(ui, pack, items);
            default -> foundWorkspace(ui, pack, items);
        }
    }

    private static String from(Pack.Opened pack) {
        return pack.machine() + ", " + when(pack.at());
    }

    private static void foundChild(MainPanel ui, Pack.Opened pack, List<Carry.Item> items) {
        DialogFrame f = new DialogFrame(ui, "Bản con mang tới máy này", "Từ " + from(pack), 560);
        f.onClose(() -> closeQuietly(pack));
        JTextField machine = machineField(ui, f);
        List<Carry.Item> fresh = items.stream().filter(i -> i.what() != Carry.What.CHILD_HERE).toList();
        for (Carry.Item i : items) {
            f.add(DialogFrame.count(Icons::folder, i.project() + " / " + i.name(), i.what() == Carry.What.CHILD_HERE ? "đã có ở máy này" : i.apis() + " API"), 0);
        }
        f.add(Box.createVerticalStrut(Theme.SPACE_2), 0);
        if (items.stream().anyMatch(i -> i.what() == Carry.What.PARENT_HERE)) {
            f.add(DialogFrame.note("Bản cha đang ở chính máy này. File này để mang sang máy khác, thêm ở đây thì có hai bản của cùng một workspace.", t -> t.warning));
        }
        boolean older = items.stream().anyMatch(i -> !i.older().isEmpty());
        JCheckBox join = new JCheckBox("Gộp phần chưa trả của bản con cũ vào bản mới", true);
        if (older) {
            f.add(join, 2);
            f.add(WrappedText.muted("Máy này còn bản con cũ có việc chưa trả về bản cha.", 500));
        }
        if (fresh.isEmpty()) {
            Path dir = items.get(0).dir();
            f.add(DialogFrame.note("Bản con này đã được thêm ở máy này rồi. File không được dùng lại, để không ghi đè việc đang làm.", t -> t.info));
            f.right(f.closeButton("Đóng"), Ui.solidPrimary("Mở bản đang có", null, () -> f.work("Đang mở...", () -> open(ui, dir), st -> {
                f.close();
                ui.workspaceOpened(st);
            })));
        } else {
            JButton go = Ui.solidPrimary("Thêm và mở", null);
            go.addActionListener(e -> {
                if (!name(ui, f, machine)) {
                    return;
                }
                f.work("Đang thêm" + (older && join.isSelected() ? " và gộp bản cũ" : "") + "...", () -> {
                    SharedSettings set = SharedSettings.read(pack.dir().resolve(SharedSettings.FILE));
                    return new Object[] {ui.carry.add(pack, fresh, older && join.isSelected()), set};
                }, r -> {
                    f.close();
                    Path dir = ui.carry.here();
                    ui.carry.askedByHand(dir);
                    ui.workspaceOpened(ui.workspaces.open(dir));
                    ui.flash("Đã thêm bản con của " + pack.machine() + ". Làm xong thì bấm Workspace, chọn \"Trả về bản cha...\"");
                    SharedSettings set = (SharedSettings) r[1];
                    List<SharedSettings.Difference> d = set == null ? List.of() : SharedSettings.compare(set, ui.carry.settings(set.tokens()));
                    if (!d.isEmpty()) {
                        settings(ui, Carry.project(dir), d, null, null);
                    }
                });
            });
            f.right(f.closeButton("Hủy"), go);
        }
        f.show();
    }

    private static FileStorage open(MainPanel ui, Path dir) {
        FileStorage st = ui.workspaces.open(dir);
        ui.qaPage.keepTyped();
        ui.engine.open(st);
        return st;
    }

    private static void closeQuietly(Pack.Opened p) {
        ui0(() -> {
            try {
                p.close();
            } catch (RuntimeException e) {
                // cleaned up another day
            }
        });
    }

    private static void ui0(Runnable r) {
        Thread t = new Thread(r, "JCrawl-carry-clean");
        t.setDaemon(true);
        t.start();
    }

    private static void foundReturn(MainPanel ui, Pack.Opened pack, List<Carry.Item> items) {
        List<Carry.Item> known = items.stream().filter(i -> i.what() == Carry.What.RETURN).toList();
        if (known.isEmpty()) {
            DialogFrame f = new DialogFrame(ui, "Không thấy bản cha ở máy này", "File trả về từ " + from(pack), 560);
            f.onClose(() -> closeQuietly(pack));
            f.add(WrappedText.body("File này trả về cho workspace " + themythofcrawl.core.Json.str(items.get(0).item(), "parent_name", "?") + " của dự án "
                    + themythofcrawl.core.Json.str(items.get(0).item(), "parent_project", "?") + ", mà máy này không có workspace đó.", 500));
            f.add(DialogFrame.note("Bản cha nằm ở thư mục khác thì mở nó một lần (Workspace, \"Mở dự án...\") rồi thêm lại file. Còn không, mở workspace muốn nhận "
                    + "rồi bấm \"Gộp vào workspace đang mở\": JCrawl cho xem trước rồi mới gộp.", t -> t.info));
            f.right(f.closeButton("Đóng"), Ui.solidPrimary("Gộp vào workspace đang mở...", null, () -> {
                f.onClose(null);
                f.close();
                Carry.Item i = items.get(0);
                preview(ui, new Clones.Source(pack.itemDir(i.item()), pack.machine(), pack.machineId()), () -> closeQuietly(pack));
            }));
            f.show();
            return;
        }
        DialogFrame f = new DialogFrame(ui, "Gộp file trả về vào bản cha", "Từ " + from(pack), 560);
        f.onClose(() -> closeQuietly(pack));
        for (Carry.Item i : items) {
            f.add(DialogFrame.count(Icons::folder, i.project() + " / " + i.name(), i.what() == Carry.What.RETURN ? i.apis() + " API" : "không có bản cha ở máy này"), 0);
        }
        f.add(Box.createVerticalStrut(Theme.SPACE_2), 0);
        f.add(WrappedText.body("JCrawl sao lưu trước khi gộp. Số API của bản cha giữ nguyên. Chỗ nào hai máy đổi khác nhau thì lấy bản mới hơn, bản kia vẫn "
                + "nằm trong Bản cũ, và báo lại để bạn xem.", 500));
        f.right(f.closeButton("Hủy"), Ui.solidPrimary("Gộp vào bản cha", null, () -> f.work("Đang sao lưu và gộp...", () -> {
            List<Clones.Outcome> out = new ArrayList<>();
            Long already = null;
            for (Carry.Item i : known) {
                try {
                    out.add(ui.carry.merge(pack, i));
                } catch (RuntimeException e) {
                    if (cause(e) instanceof Clones.Already a) {
                        already = a.at;
                    } else {
                        throw e;
                    }
                }
            }
            return new Object[] {out, already, ui.carry.settingsOf(pack, known.get(known.size() - 1).dir())};
        }, r -> {
            @SuppressWarnings("unchecked")
            List<Clones.Outcome> out = (List<Clones.Outcome>) r[0];
            @SuppressWarnings("unchecked")
            List<SharedSettings.Difference> set = (List<SharedSettings.Difference>) r[2];
            f.close();
            ui.workspaceOpened(ui.workspaces.open(ui.carry.here()));
            if (out.isEmpty()) {
                ui.info("File này đã gộp lúc " + when((Long) r[1]) + ". Không gộp lần nữa, bản cha không đổi.");
                return;
            }
            merged(ui, out, set);
        })));
        f.show();
    }

    static Throwable cause(Throwable e) {
        Throwable t = e;
        while (t.getCause() != null && !(t instanceof Clones.Already)) {
            t = t.getCause();
        }
        return t;
    }

    private static void foundWorkspace(MainPanel ui, Pack.Opened pack, List<Carry.Item> items) {
        Carry.Item i = items.get(0);
        DialogFrame f = new DialogFrame(ui, "Thêm workspace từ file", "Từ " + from(pack), 560);
        f.onClose(() -> closeQuietly(pack));
        f.add(DialogFrame.count(Icons::folder, i.project() + " / " + i.name(), i.apis() + " API"));
        f.left(f.closeButton("Hủy"));
        f.right(Ui.secondaryBtn("Gộp vào workspace đang mở...", null, () -> {
            f.onClose(null);
            f.close();
            preview(ui, new Clones.Source(pack.itemDir(i.item()), i.name() + " (" + pack.machine() + ")", pack.machineId()), () -> closeQuietly(pack));
        }), Ui.solidPrimary("Thêm thành workspace riêng", null, () -> f.work("Đang thêm...", () -> ui.carry.add(pack, items, false), l -> {
            f.close();
            ui.workspaceOpened(ui.workspaces.open(l.get(0)));
        })));
        f.show();
    }

    // ------------------------------------------------------------------ what a merge did
    static void merged(MainPanel ui, List<Clones.Outcome> out, List<SharedSettings.Difference> set) {
        Clones.Outcome last = out.get(out.size() - 1);
        DialogFrame f = new DialogFrame(ui, "Đã gộp từ " + last.from(), "Workspace " + ui.engine.workspaceName() + ". Đã sao lưu bản trước khi gộp", 560);
        int added = 0;
        int updated = 0;
        int deleted = 0;
        int kept = 0;
        List<Merge.Conflict> diff = new ArrayList<>();
        List<String> notes = new ArrayList<>();
        List<Merge.Added> moved = new ArrayList<>();
        for (Clones.Outcome o : out) {
            Merge.Result r = o.result();
            added += r.newLines();
            updated += r.updated.size();
            deleted += r.delete.size();
            kept += r.kept.size();
            diff.addAll(r.conflicts);
            notes.addAll(r.notes);
            r.added.stream().filter(a -> a.from() != a.gid()).forEach(moved::add);
        }
        java.util.function.Function<Theme, javax.swing.Icon> ok = t -> Icons.check(t.success.text());
        f.add(DialogFrame.count(ok, "Thêm API mới", "" + added), 0);
        f.add(DialogFrame.count(ok, "Cập nhật API đã có", "" + updated), 0);
        if (deleted > 0) {
            f.add(DialogFrame.count(ok, "Xóa API mà bên kia đã xóa", "" + deleted), 0);
        }
        if (kept > 0) {
            f.add(DialogFrame.count(t -> Icons.edit(t.warning.text()), "Một bên xóa, bên kia có làm thêm: giữ lại", "" + kept), 0);
        }
        long apis = diff.stream().map(Merge.Conflict::gid).distinct().count();
        f.add(DialogFrame.count(diff.isEmpty() ? ok : t -> Icons.edit(t.warning.text()), "Hai bên đổi khác nhau: lấy bản mới hơn", diff.isEmpty() ? "0" : apis + " API"), 0);
        f.add(Box.createVerticalStrut(Theme.SPACE_2), 0);
        if (!moved.isEmpty()) {
            StringBuilder sb = new StringBuilder("Số API có sẵn giữ nguyên. API mới trùng số thì lấy số kế tiếp: ");
            for (Merge.Added a : moved.subList(0, Math.min(6, moved.size()))) {
                sb.append(a.from()).append(" thành ").append(a.gid()).append(", ");
            }
            sb.setLength(sb.length() - 2);
            f.add(DialogFrame.note(sb + (moved.size() > 6 ? " và " + (moved.size() - 6) + " API nữa." : "."), t -> t.warning));
        }
        if (!notes.isEmpty()) {
            f.add(WrappedText.muted("Ngoài các API: " + String.join(" ", notes), 500));
        }
        if (set != null && !set.isEmpty()) {
            f.add(DialogFrame.note("Cài đặt ở máy kia cũng đã đổi: " + String.join(", ", set.stream().map(d -> d.part().title.toLowerCase(java.util.Locale.ROOT)).toList())
                    + ". Bấm \"So cài đặt\" để chọn.", t -> t.info));
        }
        if (out.size() == 1) {
            f.left(Ui.secondaryBtn("Hoàn tác", t -> Icons.undo(t.fg), () -> {
                f.close();
                undo(ui);
            }));
        }
        List<JButton> right = new ArrayList<>();
        if (set != null && !set.isEmpty()) {
            right.add(Ui.secondaryBtn("So cài đặt...", null, () -> settings(ui, Carry.project(ui.carry.here()), set, last.result().gids, null)));
        }
        if (!diff.isEmpty()) {
            right.add(Ui.secondaryBtn("Xem " + apis + " API khác nhau", null, () -> differences(ui)));
        }
        right.add(f.closeButton("Xong"));
        f.right(right.toArray(JButton[]::new));
        f.show();
    }

    static void undo(MainPanel ui) {
        if (blocked(ui)) {
            return;
        }
        Path ws = ui.carry.here();
        ui.background("carry-last", () -> java.util.Optional.ofNullable(Clones.last(ws)), d -> d.ifPresentOrElse(x -> undo(ui, x),
                () -> ui.info("Không có lần gộp nào để hoàn tác.")));
    }

    private static void undo(MainPanel ui, themythofcrawl.store.FolderChange.Done d) {
        Map<String, Object> i = d.info();
        DialogFrame f = new DialogFrame(ui, "Hoàn tác lần gộp", "Từ " + themythofcrawl.core.Json.str(i, "from", "?") + ", gộp lúc "
                + when(themythofcrawl.core.Json.num(i, "at", 0)), 520);
        f.add(WrappedText.body("Bỏ " + themythofcrawl.core.Json.num(i, "added", 0) + " API đã thêm, trả " + themythofcrawl.core.Json.num(i, "updated", 0)
                + " API đã cập nhật về như trước. Việc bạn làm sau khi gộp vẫn giữ.", 460));
        f.right(f.closeButton("Không hoàn tác"), Ui.solidPrimary("Hoàn tác", null, () -> f.work("Đang hoàn tác...", () -> ui.carry.undo(), u -> {
            f.close();
            ui.workspaceOpened(ui.workspaces.open(ui.carry.here()));
            if (u != null && !u.kept().isEmpty()) {
                ui.info("Đã hoàn tác. " + u.kept().size() + " API có làm thêm sau khi gộp nên được giữ nguyên: số "
                        + String.join(", ", u.kept().stream().limit(20).map(String::valueOf).toList()) + (u.kept().size() > 20 ? "..." : ""));
            } else {
                ui.flash("Đã hoàn tác lần gộp");
            }
        })));
        f.show();
    }

    // ------------------------------------------------------------------ P5: another workspace into this one
    static void mergeOther(MainPanel ui) {
        if (blocked(ui)) {
            return;
        }
        DialogFrame f = new DialogFrame(ui, "Gộp một workspace khác vào đây", "Vào " + ui.engine.workspaceName() + " (" + ui.engine.groups().size() + " API)", 620);
        f.add(WrappedText.body("Workspace đang mở là bản chính: giữ mọi API và số API. Workspace được chọn không bị đổi.", 560));
        JPanel list = new JPanel(new BorderLayout());
        list.setOpaque(false);
        f.add(list);
        JButton go = Ui.solidPrimary("Xem trước...", null);
        go.setEnabled(false);
        f.right(f.closeButton("Hủy"), go);
        f.show();
        Path here = ui.carry.here();
        f.look("Đang tìm workspace trên máy...", () -> ui.carry.workspaces().stream().filter(p -> !Carry.same(p, here)).map(Workspaces::info)
                .filter(java.util.Objects::nonNull).toList(), found -> {
            if (found.isEmpty()) {
                f.say("Máy này không có workspace nào khác. Có file " + Pack.EXT + " thì dùng \"Thêm workspace từ file...\".", null);
                return;
            }
            List<Workspaces.Info> sorted = new ArrayList<>(found);
            sorted.sort(java.util.Comparator.comparingInt(i -> Carry.same(Carry.project(i.dir()), Carry.project(here)) ? 0 : 1));
            ThemedTable t = new ThemedTable(new Rows(List.of("Dự án", "Workspace", "API", "Thư mục"),
                    sorted.stream().map(i -> List.of((Object) i.project(), i.name(), i.apis(), i.dir().toString())).toList()));
            style(t, 120, 200, 50, 220);
            t.setSelectionMode(javax.swing.ListSelectionModel.SINGLE_SELECTION);
            t.getSelectionModel().addListSelectionListener(e -> go.setEnabled(t.getSelectedRow() >= 0));
            JScrollPane sp = new JScrollPane(t);
            sp.setPreferredSize(new Dimension(100, Theme.current().scaled(Math.min(320, 40 + 26 * sorted.size()))));
            list.add(sp);
            go.addActionListener(e -> {
                Workspaces.Info i = sorted.get(t.convertRowIndexToModel(t.getSelectedRow()));
                f.close();
                preview(ui, new Clones.Source(i.dir(), i.name(), ""), null);
            });
            f.fit();
        });
    }

    /** What would happen, and a choice for everything that differs; nothing is written before "Gộp". */
    static void preview(MainPanel ui, Clones.Source from, Runnable after) {
        if (blocked(ui)) {
            if (after != null) {
                after.run();
            }
            return;
        }
        DialogFrame f = new DialogFrame(ui, "Xem trước khi gộp", from.name() + " vào " + ui.engine.workspaceName(), 860);
        f.onClose(after);
        JPanel in = new JPanel(new BorderLayout(0, Theme.SPACE_3));
        in.setOpaque(false);
        f.add(in);
        JButton go = Ui.solidPrimary("Gộp", null);
        go.setEnabled(false);
        f.right(f.closeButton("Hủy"), go);
        f.show();
        f.look("Đang so hai workspace...", () -> ui.carry.preview(from), o -> {
            Merge.Result r = o.result();
            JPanel top = new JPanel();
            top.setLayout(new javax.swing.BoxLayout(top, javax.swing.BoxLayout.Y_AXIS));
            top.setOpaque(false);
            top.add(DialogFrame.count(t -> Icons.plus(t.success.text()), "API chỉ có ở " + from.name() + ", sẽ thêm", "" + r.newLines()));
            top.add(DialogFrame.count(t -> Icons.refresh(t.info.text()), "API có ở cả hai, nhận thêm từ bên kia", "" + r.updated.size()));
            top.add(DialogFrame.count(t -> Icons.edit(t.warning.text()), "Chỗ khác nhau, chọn ở dưới", "" + r.conflicts.size()));
            in.add(top, BorderLayout.NORTH);
            Map<String, Merge.Take> choice = new HashMap<>();
            r.conflicts.forEach(c -> choice.put(c.id(), c.taken()));
            if (!r.conflicts.isEmpty()) {
                in.add(conflicts(r.conflicts, choice, from.name()), BorderLayout.CENTER);
            }
            if (r.nothing()) {
                f.say("Workspace kia không có gì mới.", null);
                f.fit();
                return;
            }
            go.setEnabled(true);
            go.addActionListener(e -> f.work("Đang sao lưu và gộp...",
                    () -> ui.carry.mergeOther(from, c -> choice.getOrDefault(c.id(), c.taken())), done -> {
                        f.close();
                        ui.workspaceOpened(ui.workspaces.open(ui.carry.here()));
                        merged(ui, List.of(done), null);
                    }));
            f.fit();
        });
    }

    private static JComponent conflicts(List<Merge.Conflict> all, Map<String, Merge.Take> choice, String other) {
        String mine = "Bản chính";
        JPanel p = new JPanel(new BorderLayout(0, Theme.SPACE_2));
        p.setOpaque(false);
        AbstractTableModel m = new AbstractTableModel() {
            private static final long serialVersionUID = 1L;
            private final String[] names = {"API", "Khác nhau ở", mine, "Bên kia", "Lấy"};

            @Override
            public int getRowCount() {
                return all.size();
            }

            @Override
            public int getColumnCount() {
                return names.length;
            }

            @Override
            public String getColumnName(int c) {
                return names[c];
            }

            @Override
            public boolean isCellEditable(int r, int c) {
                return c == 4;
            }

            @Override
            public Object getValueAt(int r, int c) {
                Merge.Conflict x = all.get(r);
                return switch (c) {
                    case 0 -> x.api();
                    case 1 -> x.part().equals(themythofcrawl.carry.Prints.ROLES) ? "Vai trò " + x.key() : part(x.part());
                    case 2 -> x.mainText();
                    case 3 -> x.otherText();
                    default -> choice.get(x.id()) == Merge.Take.MAIN ? mine : "Bên kia";
                };
            }

            @Override
            public void setValueAt(Object v, int r, int c) {
                choice.put(all.get(r).id(), mine.equals(v) ? Merge.Take.MAIN : Merge.Take.OTHER);
                fireTableRowsUpdated(r, r);
            }
        };
        ThemedTable t = new ThemedTable(m);
        style(t, 210, 130, 200, 200, 90);
        t.getColumnModel().getColumn(4).setCellEditor(new javax.swing.DefaultCellEditor(new JComboBox<>(new String[] {mine, "Bên kia"})));
        t.putClientProperty("terminateEditOnFocusLost", Boolean.TRUE);
        JScrollPane sp = new JScrollPane(t);
        sp.setPreferredSize(new Dimension(100, Theme.current().scaled(Math.min(340, 40 + 26 * all.size()))));
        Consumer<Merge.Take> set = k -> {
            if (t.isEditing()) {
                t.getCellEditor().cancelCellEditing();
            }
            all.forEach(c -> choice.put(c.id(), k));
            m.fireTableRowsUpdated(0, all.size() - 1);
        };
        p.add(Ui.flow(FlowLayout.LEFT, Ui.secondaryBtn("Lấy hết của bản chính", null, () -> set.accept(Merge.Take.MAIN)),
                Ui.secondaryBtn("Lấy hết của " + Text.shortPath(other, 28), null, () -> set.accept(Merge.Take.OTHER))), BorderLayout.NORTH);
        p.add(sp, BorderLayout.CENTER);
        return p;
    }

    /** Names of {@link themythofcrawl.carry.Prints}'s parts. */
    static String part(String key) {
        return switch (key) {
            case themythofcrawl.carry.Prints.MSG -> "Request, response";
            case themythofcrawl.carry.Prints.ROLES -> "Kết quả vai trò";
            case themythofcrawl.carry.Prints.PLACE -> "Nhánh";
            case themythofcrawl.carry.Prints.BUGS -> "Lỗi đã ghi";
            case themythofcrawl.carry.Prints.QA -> "Câu hỏi";
            default -> "Phần khác";
        };
    }

    // ------------------------------------------------------------------ R1, R2: children that are out
    static void children(MainPanel ui) {
        Path here = ui.carry.here();
        if (here == null) {
            return;
        }
        DialogFrame f = new DialogFrame(ui, "Bản con đang ở ngoài", "Workspace " + ui.engine.workspaceName() + " ở " + ui.carry.me().name(), 720);
        List<Clones.Child> all = new ArrayList<>(ui.carry.state.children());
        java.util.function.Supplier<List<List<Object>>> rows = () -> all.stream().map(c -> List.of((Object) c.machine(), when(c.at()), took(c),
                c.merged().isEmpty() ? "chưa trả lần nào" : when(c.heard()), c.merged().size(),
                c.dropped() ? "đã bỏ" : late(c) ? "lâu chưa trả" : "đang ở ngoài")).toList();
        Rows m = new Rows(List.of("Máy", "Tạo lúc", "Mang theo", "Trả lần cuối", "Số lần trả", "Trạng thái"), rows.get());
        ThemedTable t = new ThemedTable(m);
        style(t, 120, 130, 170, 130, 80, 110);
        t.setSelectionMode(javax.swing.ListSelectionModel.SINGLE_SELECTION);
        if (all.isEmpty()) {
            f.add(WrappedText.body("Chưa có bản con nào. Bấm \"Tạo bản con mang đi...\" để có một file mang sang máy khác làm tiếp.", 600));
        } else {
            JScrollPane sp = new JScrollPane(t);
            sp.setPreferredSize(new Dimension(100, Theme.current().scaled(Math.min(300, 40 + 26 * all.size()))));
            f.add(sp);
            f.add(WrappedText.muted("Bỏ một bản con thì bản cha không đổi gì. Sau này file trả về của nó vẫn gộp được.", 600));
        }
        JButton drop = Ui.secondaryBtn("Bỏ bản con này", null);
        drop.setEnabled(false);
        t.getSelectionModel().addListSelectionListener(e -> drop.setEnabled(t.getSelectedRow() >= 0 && !all.get(t.getSelectedRow()).dropped()));
        drop.addActionListener(e -> {
            String id = all.get(t.getSelectedRow()).id();
            f.work("Đang ghi...", () -> {
                Clones.drop(here, id);
                return Clones.children(here);
            }, l -> {
                all.clear();
                all.addAll(l);
                m.set(rows.get());
                ui.carry.refresh(true);
            });
        });
        f.left(drop, Ui.secondaryBtn("Đổi tên máy này...", null, () -> renameMachine(ui)));
        f.right(f.closeButton("Đóng"), Ui.solidPrimary("Tạo bản con mang đi...", null, () -> {
            f.close();
            makeChild(ui);
        }));
        f.show();
    }

    private static String took(Clones.Child c) {
        String b = c.part().isEmpty() ? "tất cả nhánh" : c.part().size() == 1 ? c.part().get(0) : c.part().size() + " nhánh";
        return c.light() ? b + ", gói nhẹ" : b;
    }

    static boolean late(Clones.Child c) {
        return !c.dropped() && System.currentTimeMillis() - c.heard() > Carry.LATE_MS;
    }

    static void renameMachine(MainPanel ui) {
        Machine me = ui.carry.me();
        String n = ui.ask("Gọi máy này là (ví dụ PC công ty):", me.named() ? me.name() : "");
        if (n != null && !n.isBlank()) {
            ui.carry.renameMachine(n);
            ui.flash("Máy này giờ gọi là " + n.trim());
        }
    }

    // ------------------------------------------------------------------ the two sides differed: look again
    static void differences(MainPanel ui) {
        DialogFrame f = new DialogFrame(ui, "Khác nhau khi gộp", "Hai máy cùng đổi một chỗ. JCrawl đã lấy bản mới hơn, bản kia nằm trong Bản cũ của API", 860);
        List<themythofcrawl.model.ApiGroup> gs = new ArrayList<>(ui.engine.groups().stream().filter(g -> !g.mergeNotes().isEmpty()).toList());
        java.util.function.Supplier<List<List<Object>>> rows = () -> gs.stream().map(g -> List.of((Object) g.gid(), g.method() + " " + g.path(),
                String.join(". ", g.mergeNotes().stream().map(themythofcrawl.model.MergeNote::text).toList()),
                g.mergeNotes().get(0).from() + ", " + when(g.mergeNotes().get(0).atMs()))).toList();
        Rows m = new Rows(List.of("Số", "API", "Khác nhau ở", "Từ"), rows.get());
        ThemedTable t = new ThemedTable(m);
        style(t, 40, 200, 450, 150);
        JScrollPane sp = new JScrollPane(t);
        sp.setPreferredSize(new Dimension(100, Theme.current().scaled(Math.max(120, Math.min(420, 40 + 26 * gs.size())))));
        f.add(sp);
        JButton open = Ui.secondaryBtn("Mở API", null, () -> {
            if (t.getSelectedRow() >= 0) {
                ui.jumpToGroup(gs.get(t.getSelectedRow()));
            }
        });
        JButton seen = Ui.secondaryBtn("Đã xem", null);
        seen.addActionListener(e -> {
            int[] sel = t.getSelectedRows();
            for (int i = sel.length - 1; i >= 0; i--) {
                seen(ui, gs.remove(sel[i]));
            }
            m.set(rows.get());
        });
        t.getSelectionModel().addListSelectionListener(e -> {
            open.setEnabled(t.getSelectedRowCount() == 1);
            seen.setEnabled(t.getSelectedRowCount() > 0);
        });
        open.setEnabled(false);
        seen.setEnabled(false);
        f.left(open, seen);
        f.right(Ui.secondaryBtn("Đã xem hết", null, () -> {
            gs.forEach(g -> seen(ui, g));
            f.close();
        }), f.closeButton("Đóng"));
        f.show();
    }

    private static void seen(MainPanel ui, themythofcrawl.model.ApiGroup g) {
        g.setMergeNotes(List.of());
        ui.engine.touch(g);
    }

    // ------------------------------------------------------------------ P4: settings of the project
    /** From the menu: compares again, also what was decided before. */
    static void settingsAgain(MainPanel ui) {
        Path ws = ui.carry.here();
        if (ws == null) {
            ui.info("Workspace này chỉ có trong bộ nhớ, chưa có thư mục dự án.");
            return;
        }
        SharedSettings mine = ui.carry.settings(false);
        ui.background("carry-settings", () -> {
            SharedSettings there = SharedSettings.read(Carry.project(ws).resolve(SharedSettings.FILE));
            return there == null ? List.<SharedSettings.Difference>of() : SharedSettings.compare(there, mine);
        }, d -> {
            if (d.isEmpty()) {
                ui.info("Cài đặt của máy này giống cài đặt lưu trong dự án.");
            } else {
                settings(ui, Carry.project(ws), d, null, null);
            }
        });
    }

    static void settings(MainPanel ui, Path project, List<SharedSettings.Difference> all, Map<Integer, Integer> gids, Runnable after) {
        String other = all.get(0).there().machine();
        DialogFrame f = new DialogFrame(ui, "Cài đặt của dự án khác máy này", "Dự án dùng cài đặt lưu từ " + other + ", " + when(all.get(0).there().at()), 860);
        f.onClose(after);
        f.add(WrappedText.body("Chọn cho từng mục. Cài đặt riêng của máy này không bị xóa: vai trò chỉ có ở đây được giữ nhưng tắt gửi, nhãn, loại nhánh và luật chặn vẫn còn.", 800));
        Map<SharedSettings.Part, JRadioButton> take = new EnumMap<>(SharedSettings.Part.class);
        List<JRadioButton> mine = new ArrayList<>();
        for (SharedSettings.Difference d : all) {
            JPanel row = new JPanel(new BorderLayout(Theme.SPACE_3, 0));
            row.setOpaque(false);
            JLabel name = new JLabel(d.part().title + " (" + d.lines().size() + ")");
            name.setFont(Theme.current().boldFont);
            row.add(name, BorderLayout.WEST);
            JRadioButton a = new JRadioButton("Dùng của dự án", true);
            JRadioButton b = new JRadioButton("Giữ của máy này");
            a.setOpaque(false);
            b.setOpaque(false);
            ButtonGroup g = new ButtonGroup();
            g.add(a);
            g.add(b);
            take.put(d.part(), a);
            mine.add(b);
            row.add(Ui.flow(FlowLayout.RIGHT, a, b), BorderLayout.CENTER);
            f.add(row, 2);
            ThemedTable t = new ThemedTable(new Rows(List.of("Mục", "Của dự án", "Của máy này"), d.lines().stream().map(l -> List.of((Object) l.what(),
                    l.there().isEmpty() ? "không có" : l.there(), l.here().isEmpty() ? "không có" : l.here())).toList()));
            style(t, 240, 280, 280);
            JPanel table = new JPanel(new BorderLayout());
            table.setBorder(BorderFactory.createLineBorder(Theme.current().border));
            if (d.lines().size() > 8) {
                JScrollPane sp = new JScrollPane(t);
                sp.setBorder(BorderFactory.createEmptyBorder());
                sp.setPreferredSize(new Dimension(100, Theme.current().scaled(240)));
                table.add(sp);
            } else {
                table.add(t.getTableHeader(), BorderLayout.NORTH);
                table.add(t, BorderLayout.CENTER);
            }
            f.add(table);
        }
        f.left(Ui.secondaryBtn("Dùng hết của dự án", null, () -> take.values().forEach(r -> r.setSelected(true))),
                Ui.secondaryBtn("Giữ hết của máy này", null, () -> mine.forEach(r -> r.setSelected(true))));
        f.right(f.closeButton("Để sau"), Ui.solidPrimary("Áp dụng", null, () -> {
            Set<SharedSettings.Part> which = EnumSet.noneOf(SharedSettings.Part.class);
            take.forEach((p, r) -> {
                if (r.isSelected()) {
                    which.add(p);
                }
            });
            SharedSettings.Applied a = ui.carry.decide(project, all, which, gids);
            f.close();
            ui.settings.load();
            ui.syncHeader();
            ui.carry.refresh(true);
            if (!a.login().isEmpty()) {
                ui.info("Đã nhận cài đặt. " + a.login().size() + " vai trò chưa có token đăng nhập ở máy này nên đang tắt gửi: " + String.join(", ", a.login())
                        + ".\nDán token ở trang Vai trò rồi bật lại.");
            } else {
                ui.flash(a.parts().isEmpty() ? "Giữ cài đặt của máy này" : "Đã dùng cài đặt của dự án: "
                        + String.join(", ", a.parts().stream().map(p -> p.title.toLowerCase(java.util.Locale.ROOT)).toList()));
            }
        }));
        f.show();
    }

    // ------------------------------------------------------------------ tables
    /** A table of plain values. */
    static final class Rows extends AbstractTableModel {
        private static final long serialVersionUID = 1L;
        private final List<String> names;
        private transient List<List<Object>> rows;

        Rows(List<String> names, List<List<Object>> rows) {
            this.names = names;
            this.rows = rows;
        }

        void set(List<List<Object>> next) {
            rows = next;
            fireTableDataChanged();
        }

        @Override
        public int getRowCount() {
            return rows.size();
        }

        @Override
        public int getColumnCount() {
            return names.size();
        }

        @Override
        public String getColumnName(int c) {
            return names.get(c);
        }

        @Override
        public Object getValueAt(int r, int c) {
            return rows.get(r).get(c);
        }
    }

    static void style(ThemedTable t, int... widths) {
        t.setRowHeight(Theme.current().scaled(26));
        t.setShowVerticalLines(false);
        t.getTableHeader().setReorderingAllowed(false);
        DefaultTableCellRenderer r = new DefaultTableCellRenderer() {
            private static final long serialVersionUID = 1L;

            @Override
            public Component getTableCellRendererComponent(JTable table, Object v, boolean sel, boolean focus, int row, int col) {
                super.getTableCellRendererComponent(table, v, sel, false, row, col);
                setBorder(BorderFactory.createEmptyBorder(0, 6, 0, 6));
                setToolTipText(v == null || String.valueOf(v).length() < 24 ? null : String.valueOf(v));
                return this;
            }
        };
        t.setAllRenderers(r);
        t.setExtensionHeaderRenderer(new AuditRenderer.HeaderRenderer());         // the names stand over the words, at the left
        for (int i = 0; i < widths.length; i++) {
            t.getColumnModel().getColumn(i).setPreferredWidth(Theme.current().scaled(widths[i]));
        }
    }
}
