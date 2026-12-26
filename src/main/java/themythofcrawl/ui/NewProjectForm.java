package themythofcrawl.ui;

import java.awt.BorderLayout;
import java.io.IOException;
import java.nio.file.DirectoryStream;
import java.nio.file.Files;
import java.nio.file.InvalidPathException;
import java.nio.file.Path;

import javax.swing.JButton;
import javax.swing.JFileChooser;
import javax.swing.JPanel;
import javax.swing.JTextField;
import javax.swing.SwingUtilities;

import themythofcrawl.core.Text;
import themythofcrawl.store.FileStorage;
import themythofcrawl.store.Workspaces;
import themythofcrawl.ui.kit.WrappedText;
import themythofcrawl.ui.theme.Theme;

/** V_16.21 "Dự án mới": its name, the first web account and the folder in one form; the folder follows the name until another one is chosen. EDT. */
final class NewProjectForm {
    final JPanel panel = new SidePane.Stack(Theme.SPACE_3);
    final JTextField name = new JTextField(30), account = new JTextField("system", 30), folder = new JTextField(36);
    final WrappedText goes = new WrappedText(" ", t -> t.baseFont, t -> this.wrong == null ? t.fg : t.warning.text(), 540);
    final JButton go = Ui.solidPrimary("Tạo dự án", null, () -> create());
    private final MainPanel ui;
    private final TeamForm.Frame frame;
    private final Path open;
    private String wrong = "";
    /** The folder still follows the name. */
    private boolean follows = true, setting;
    private Runnable changed = () -> { };

    NewProjectForm(MainPanel ui, TeamForm.Frame frame) {
        this.ui = ui;
        this.frame = frame;
        open = Path.of(ui.engine.workspaceLocation());
        JButton pick = Ui.secondaryBtn("Chọn thư mục...", t -> Icons.folder(t.fg), this::choose);
        JPanel line = new JPanel(new BorderLayout(Theme.SPACE_1, 0));
        line.setOpaque(false);
        line.add(Ui.high(folder), BorderLayout.CENTER);
        line.add(pick, BorderLayout.EAST);
        folder.getAccessibleContext().setAccessibleName("Thư mục");
        panel.add(TeamForm.field("Tên dự án", Ui.high(name), ""));
        panel.add(TeamForm.field("Tài khoản web đầu tiên", Ui.high(account), "Tài khoản bạn đăng nhập vào trang web để crawl. Thêm tài khoản khác sau được."));
        panel.add(TeamForm.field("Thư mục", line, ""));
        panel.add(goes);
        Ui.onType(name, () -> {
            follow();
            told();
        });
        Ui.onType(account, this::told);
        Ui.onType(folder, () -> {
            if (!setting) {
                follows = folder.getText().isBlank();
                told();
            }
        });
        follow();
        told();
    }

    private void follow() {
        if (follows) {
            setting = true;
            folder.setText(name.getText().isBlank() ? ui.workspaces.base().toString() : ui.workspaces.base().resolve(Workspaces.safe(name.getText().trim())).toString());
            folder.setCaretPosition(folder.getText().length());
            setting = false;
        }
    }

    private Path typed() {
        try {
            String s = folder.getText().trim().replaceAll("^\"|\"$", "");
            return s.isEmpty() ? null : Path.of(s);
        } catch (InvalidPathException e) {
            return null;
        }
    }

    /** An empty or new folder becomes the project; in one with other things in it the project gets a folder of its own. Null = not possible yet. */
    Path target() {
        Path d = typed();
        if (d == null || !d.isAbsolute() || name.getText().isBlank()) {
            return null;
        }
        return Files.isDirectory(d) && !empty(d) && MainPanel.newProjectProblem(d, open) == null ? d.resolve(Workspaces.safe(name.getText().trim())) : d;
    }

    private static boolean empty(Path d) {
        try (DirectoryStream<Path> l = Files.newDirectoryStream(d)) {
            return !l.iterator().hasNext();
        } catch (IOException e) {
            return true;
        }
    }

    private void told() {
        Path at = target(), typed = typed();
        wrong = name.getText().isBlank() ? "Đặt tên cho dự án." : account.getText().isBlank() ? "Ghi tài khoản web đầu tiên." : typed == null ? "Chọn thư mục cho dự án."
                : at == null ? "Gõ đường dẫn đầy đủ, hoặc bấm Chọn thư mục." : MainPanel.newProjectProblem(at, open);
        goes.setText(wrong != null ? wrong : "Dự án sẽ nằm ở " + at + ". Dự án đang mở không đổi.");
        go.setEnabled(wrong == null);
        changed.run();
    }

    private void choose() {
        Path d = typed();
        while (d != null && !Files.isDirectory(d)) {
            d = d.getParent();
        }
        JFileChooser fc = Ask.fileChooser((d == null ? ui.workspaces.root() : d).toFile());
        fc.setDialogTitle("Chọn thư mục cho dự án mới");
        fc.setFileSelectionMode(JFileChooser.DIRECTORIES_ONLY);
        if (fc.showOpenDialog(SwingUtilities.getWindowAncestor(panel)) == JFileChooser.APPROVE_OPTION && fc.getSelectedFile() != null) {
            folder.setText(fc.getSelectedFile().getAbsolutePath());
            if (name.getText().isBlank()) {
                name.setText(fc.getSelectedFile().getName());
            }
        }
    }

    void create() {
        if (wrong != null) {
            return;
        }
        Path dir = target();
        String n = name.getText().trim(), acc = account.getText().trim();
        frame.work("Đang tạo dự án...", () -> {
            try {
                return ui.workspaces.createIn(dir, n, acc);
            } catch (RuntimeException e) {
                throw new IOException("Không ghi được vào " + dir + ". Chọn thư mục khác. (" + DialogFrame.message(e) + ")", e);
            }
        }, (FileStorage st) -> {
            frame.close();
            ui.openWorkspace(st);
            if (ui.project.ready()) {
                ui.project.config().name = n;
                ui.project.saveConfig("Tạo dự án " + n);
            }
            ui.workspaces.rememberProject(dir);
            ui.selectTab(ui.overviewPage.panel);
            ui.flash("Đã tạo dự án " + n + " ở " + Text.shortPath(dir.toString(), 90));
        });
    }

    // ------------------------------------------------------------------ the window
    static NewProjectForm open(MainPanel ui) {
        DialogFrame f = new DialogFrame(ui, "Dự án mới", "Tách hẳn với dự án đang mở: cây, danh sách, báo cáo riêng", 640);
        NewProjectForm n = new NewProjectForm(ui, TeamForm.Frame.of(f));
        f.fill(n.panel, 0);
        f.right(f.closeButton("Hủy"), n.go);
        n.changed = f::fit;
        f.begin(n.name).show();
        return n;
    }
}
