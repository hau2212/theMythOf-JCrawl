package themythofcrawl.ui;

import java.awt.BorderLayout;
import java.awt.Dimension;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.Stream;

import javax.swing.BorderFactory;
import javax.swing.JDialog;
import javax.swing.JFileChooser;
import javax.swing.JPanel;
import javax.swing.SwingWorker;

import themythofcrawl.model.ApiGroup;
import themythofcrawl.model.QaItem;
import themythofcrawl.project.ProjectConfig;
import themythofcrawl.ui.theme.Theme;

/** V_11.4 project tools: columns, workbook sheets, reports, client rounds, backups / conflicts, moving the project. */
final class ProjectDialogs {
    private static final DateTimeFormatter STAMP = DateTimeFormatter.ofPattern("yyyyMMdd-HHmm");

    private ProjectDialogs() {
    }

    static JDialog dialog(MainPanel ui, String title, String subtitle, JPanel body, int w, int h) {
        JDialog dlg = new JDialog(Ui.ownerWindow(ui.root()), title, java.awt.Dialog.ModalityType.MODELESS);
        JPanel root = new JPanel(new BorderLayout(0, Theme.SPACE_2));
        root.setBorder(BorderFactory.createEmptyBorder(Theme.SPACE_2, Theme.SPACE_2, Theme.SPACE_2, Theme.SPACE_2));
        root.add(Ui.dialogHeader(title, subtitle), BorderLayout.NORTH);
        root.add(body, BorderLayout.CENTER);
        dlg.setContentPane(root);
        dlg.setSize(new Dimension(Theme.current().scaled(w), Theme.current().scaled(h)));
        dlg.setLocationRelativeTo(ui.root());
        if (body.getLayout() instanceof BorderLayout b && b.getLayoutComponent(BorderLayout.SOUTH) instanceof JPanel buttons) {
            buttons.setBorder(BorderFactory.createCompoundBorder(new DialogFrame.TopLine(), BorderFactory.createEmptyBorder(Theme.SPACE_2, 0, 0, 0)));
        }
        WindowHabits.on(dlg, WindowHabits.name(title));
        return dlg;
    }

    static String rootMessage(Throwable e) {
        Throwable t = e;
        while (t.getCause() != null) {
            t = t.getCause();
        }
        return t.getMessage() == null ? t.toString() : t.getMessage();
    }

    /** A screenshot the client pasted next to a Q&A of the open workspace: added to that Q&A as "Ảnh khách hàng". */
    static boolean attachClientImage(MainPanel ui, String qaId, byte[] img) {
        for (ApiGroup g : ui.engine.groups()) {
            for (QaItem q : g.qa()) {
                if (q.id().equals(qaId)) {
                    String name = ui.engine.addQaImage(g, img);
                    if (name == null) {
                        return false;
                    }
                    List<QaItem.QaImage> ims = new ArrayList<>(q.imgs());
                    ims.add(new QaItem.QaImage(name, QaItem.QaImage.Role.CUSTOMER, 0, "Ảnh khách hàng gửi", "", ""));
                    ui.engine.putQa(g, q.withImages(ims));
                    return true;
                }
            }
        }
        return false;
    }

    /** An existing web account with a similar name / other name, or null. */
    static ProjectConfig.Account similarTo(ProjectConfig cfg, String name) {
        for (ProjectConfig.Account a : cfg.activeAccounts()) {
            if (ProjectConfig.similar(a.name(), name) || a.aliases().stream().anyMatch(x -> ProjectConfig.similar(x, name))) {
                return a;
            }
        }
        return null;
    }

    // ================================================================== chuyển dự án
    static void moveProject(MainPanel ui) {
        ProjectService ps = ui.project;
        Path from = ps.store().dir();
        JFileChooser fc = Ask.fileChooser(suggestOneDrive());
        fc.setFileSelectionMode(JFileChooser.DIRECTORIES_ONLY);
        fc.setDialogTitle("Chọn thư mục OneDrive (hoặc thư mục khác) để chuyển dự án tới");
        if (fc.showOpenDialog(Ui.ownerWindow(ui.root())) != JFileChooser.APPROVE_OPTION || fc.getSelectedFile() == null) {
            return;
        }
        Path root = fc.getSelectedFile().toPath();
        Path to = root.resolve(themythofcrawl.store.Workspaces.FOLDER).resolve(from.getFileName().toString());
        if (Files.exists(to)) {
            ui.info("Đã có thư mục " + to + ". Chọn chỗ khác hoặc xóa thư mục đó trước.");
            return;
        }
        if (!ui.confirmDialog("Chép dự án '" + from.getFileName() + "' (mọi workspace tài khoản, báo cáo, sao lưu) sang:\n" + to
                + "\n\nSau đó JCrawl dùng bản mới; bản cũ giữ nguyên (xóa tay khi chắc chắn).")) {
            return;
        }
        String wsName = Path.of(ui.engine.workspaceLocation()).getFileName().toString();
        ui.engine.flush();
        ps.close();
        ui.flash("Đang chép dự án...");
        new SwingWorker<Void, Void>() {
            @Override
            protected Void doInBackground() throws Exception {
                try (Stream<Path> s = Files.walk(from)) {
                    for (Path p : (Iterable<Path>) s::iterator) {
                        Path dst = to.resolve(from.relativize(p).toString());
                        if (Files.isDirectory(p)) {
                            Files.createDirectories(dst);
                        } else if (!p.getFileName().toString().endsWith(".tmp")) {
                            Files.createDirectories(dst.getParent());
                            Files.copy(p, dst);
                        }
                    }
                }
                return null;
            }

            @Override
            protected void done() {
                try {
                    get();
                    ui.workspaces.setRoot(root);
                    ui.openWorkspaceAt(to.resolve(wsName));
                    ui.info("Đã chuyển dự án sang " + to + ".\nTừ giờ mọi thứ (workspace, Excel của tôi, báo cáo, sao lưu, ảnh) nằm trong OneDrive."
                            + "\nBản cũ vẫn ở " + from + " (xóa khi chắc chắn).");
                } catch (Exception e) {
                    ps.workspaceChanged();
                    ui.info("Không chép được: " + rootMessage(e));
                }
            }
        }.execute();
    }

    static java.io.File suggestOneDrive() {
        for (String env : List.of("OneDriveCommercial", "OneDrive", "OneDriveConsumer")) {
            String v = System.getenv(env);
            if (v != null && !v.isBlank() && Files.isDirectory(Path.of(v))) {
                return new java.io.File(v);
            }
        }
        return new java.io.File(System.getProperty("user.home"));
    }
}
