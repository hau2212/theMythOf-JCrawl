package themythofcrawl.ui;

import java.awt.BorderLayout;
import java.nio.file.Files;
import java.nio.file.InvalidPathException;
import java.nio.file.Path;
import java.util.List;

import javax.swing.JButton;
import javax.swing.JComponent;
import javax.swing.JFileChooser;
import javax.swing.JPanel;
import javax.swing.JProgressBar;
import javax.swing.JTextField;
import javax.swing.SwingUtilities;

import themythofcrawl.core.Text;
import themythofcrawl.store.ProjectCopy;
import themythofcrawl.store.Workspaces;
import themythofcrawl.ui.kit.WrappedText;
import themythofcrawl.ui.theme.Theme;

/**
 * V_16.21 "Chuyển dự án sang thư mục khác": the whole project is copied while the work goes on, then once more only what has changed since, with
 * the captures waiting for that moment; from then on JCrawl works in the new folder. The old one stays as it is. EDT.
 */
final class MoveForm {
    final JPanel panel = new SidePane.Stack(Theme.SPACE_3);
    final JTextField root = new JTextField(36);
    final JButton pick = Ui.secondaryBtn("Chọn thư mục...", t -> Icons.folder(t.fg), () -> choose());
    final WrappedText goes = new WrappedText(" ", t -> t.baseFont, t -> this.wrong == null ? t.fg : t.warning.text(), 520);
    final WrappedText size = WrappedText.muted(" ", 520);
    final JProgressBar bar = new JProgressBar();
    final JButton go = Ui.solidPrimary("Chép rồi dùng bản mới", null, () -> start());
    final JButton stop = Ui.secondaryBtn("Dừng", t -> Icons.stop(t.fg), () -> halt());
    private final MainPanel ui;
    private final Path from, workspace;
    private final JPanel ask = new SidePane.Stack(Theme.SPACE_3);
    private String wrong = "";
    private boolean running, done;
    private volatile boolean halted;
    private Runnable changed = () -> { };
    private java.util.function.BiConsumer<String, java.util.function.Function<Theme, Theme.Token>> say = (s, t) -> { };

    MoveForm(MainPanel ui) {
        this.ui = ui;
        from = ui.project.store().dir();
        workspace = Path.of(ui.engine.workspaceLocation());
        Path one = oneDrive();
        if (one != null && !from.toAbsolutePath().startsWith(one)) {
            root.setText(one.toString());
        }
        root.getAccessibleContext().setAccessibleName("Thư mục mới");
        bar.setStringPainted(false);
        bar.getAccessibleContext().setAccessibleName("Đã chép");
        JPanel line = new JPanel(new BorderLayout(Theme.SPACE_1, 0));
        line.setOpaque(false);
        line.add(Ui.high(root), BorderLayout.CENTER);
        line.add(pick, BorderLayout.EAST);
        ask.add(field("Chuyển tới", line));
        ask.add(goes);
        panel.add(field("Đang ở", new WrappedText(from.toString(), t -> t.baseFont, t -> t.fg, 520)));
        panel.add(ask);
        panel.add(size);
        panel.add(bar);
        Ui.onType(root, this::told);
        told();
        ui.background("dialog-move-size", () -> ProjectCopy.size(from), s -> {
            if (!running && !done) {
                size.setText("Dự án có " + HistoryPane.number(s.files()) + " file, " + CarryDialogs.size(s.bytes())
                        + ". Trong lúc chép vẫn làm việc bình thường. Bản ở chỗ cũ giữ nguyên, bạn tự xóa khi đã chắc.");
                changed.run();
            }
        });
    }

    private static JComponent field(String words, JComponent c) {
        JPanel p = new JPanel(new BorderLayout(0, Theme.SPACE_1));
        p.setOpaque(false);
        p.add(Ui.bold(words), BorderLayout.NORTH);
        p.add(c, BorderLayout.CENTER);
        return p;
    }

    /** The OneDrive of this computer, null = there is none. */
    static Path oneDrive() {
        for (String env : List.of("OneDriveCommercial", "OneDrive", "OneDriveConsumer")) {
            String v = System.getenv(env);
            if (!Text.blank(v) && Files.isDirectory(Path.of(v))) {
                return Path.of(v);
            }
        }
        return null;
    }

    private void choose() {
        JFileChooser fc = Ask.fileChooser(typed() != null && Files.isDirectory(typed()) ? typed().toFile() : oneDrive() == null ? null : oneDrive().toFile());
        fc.setFileSelectionMode(JFileChooser.DIRECTORIES_ONLY);
        fc.setDialogTitle("Chọn thư mục mới của dự án");
        if (fc.showOpenDialog(SwingUtilities.getWindowAncestor(panel)) == JFileChooser.APPROVE_OPTION && fc.getSelectedFile() != null) {
            root.setText(fc.getSelectedFile().getAbsolutePath());
        }
    }

    private Path typed() {
        try {
            String s = root.getText().trim().replaceAll("^\"|\"$", "");
            return s.isEmpty() ? null : Path.of(s);
        } catch (InvalidPathException e) {
            return null;
        }
    }

    private void told() {
        Path r = typed();
        wrong = r == null ? root.getText().isBlank() ? "Chọn thư mục mới, ví dụ thư mục OneDrive của bạn." : "Không đọc được đường dẫn này."
                : !r.isAbsolute() ? "Gõ đường dẫn đầy đủ, hoặc bấm Chọn thư mục." : ProjectCopy.wrong(from, r);
        goes.setText(wrong != null ? wrong : "Dự án sẽ nằm ở " + ProjectCopy.target(from, r));
        go.setEnabled(wrong == null && !running);
        go.setVisible(!running && !done);
        stop.setVisible(running);
        bar.setVisible(running);
        root.setEnabled(!running);
        pick.setEnabled(!running);
        changed.run();
    }

    boolean running() {
        return running;
    }

    private void halt() {
        halted = true;
        stop.setEnabled(false);
        size.setText("Đang dừng...");
    }

    private void start() {
        if (running || done || wrong != null) {
            return;
        }
        Path r = typed().toAbsolutePath().normalize();
        ProjectCopy c = new ProjectCopy(from, r);
        running = true;
        halted = false;
        stop.setEnabled(true);
        say.accept("", null);
        size.setText("Đang chép...");
        ui.qaPage.keepTyped();
        told();
        ui.background("dialog-move", () -> move(c), why -> {
            running = false;
            if (why == null) {
                done = true;
                Path root = r.endsWith(Workspaces.FOLDER) ? r.getParent() : r;
                ui.workspaces.setRoot(root);
                ui.workspaceOpened(ui.workspaces.open(Path.of(ui.engine.workspaceLocation())));
                ui.engine.log("Đã chuyển dự án sang " + c.to(), null);
                ask.setVisible(false);
                size.setText("Từ giờ workspace, Excel của tôi, báo cáo, bản lưu và ảnh nằm ở " + c.to() + ". Bản cũ vẫn còn ở chỗ trên, xóa khi đã chắc.");
                say.accept("Đã chuyển xong, đang dùng bản mới.", t -> t.success);
            } else {
                ui.project.workspaceChanged();
                size.setText(why instanceof ProjectCopy.Stopped ? "" : "Dự án vẫn ở chỗ cũ, chưa mất gì.");
                say.accept(DialogFrame.message(why), why instanceof ProjectCopy.Stopped ? null : t -> t.danger);
            }
            told();
        });
    }

    /** Off the EDT. What went wrong, null = the new folder is in use. */
    private Exception move(ProjectCopy c) {
        try {
            List<String> open = ProjectCopy.openElsewhere(from, workspace);
            if (!open.isEmpty()) {
                throw new IllegalStateException("Workspace " + String.join(", ", open) + " đang mở ở Burp khác. Đóng ở đó trước rồi chuyển.");
            }
            c.take(steps("Đang chép "));
            ui.project.close();
            ui.engine.whileStill(() -> {
                c.take(steps("Đang chép nốt phần mới "));
                c.finish();
                return Boolean.TRUE;
            }, () -> ui.workspaces.open(c.to().resolve(from.toAbsolutePath().normalize().relativize(workspace.toAbsolutePath().normalize()).toString())));
            return null;
        } catch (Exception e) {
            c.drop();
            return e;
        }
    }

    private ProjectCopy.Steps steps(String words) {
        long[] last = {0};
        return new ProjectCopy.Steps() {
            @Override
            public void at(int n, int of) {
                long now = System.nanoTime();
                if (n < of && now - last[0] < 80_000_000L) {
                    return;
                }
                last[0] = now;
                SwingUtilities.invokeLater(() -> {
                    if (running && !halted) {
                        bar.setMaximum(of);
                        bar.setValue(n);
                        size.setText(words + HistoryPane.number(n) + " trên " + HistoryPane.number(of) + " file");
                    }
                });
            }

            @Override
            public boolean stopped() {
                return halted;
            }
        };
    }

    // ------------------------------------------------------------------ the window
    static MoveForm open(MainPanel ui) {
        if (!ui.project.ready() || !ui.engine.savedOnDisk()) {
            ui.info("Workspace này chưa nằm trên đĩa nên chưa có dự án để chuyển.");
            return null;
        }
        MoveForm m = new MoveForm(ui);
        DialogFrame f = new DialogFrame(ui, "Chuyển dự án sang thư mục khác", from(ui), 640);
        f.fill(m.panel, 0);
        JButton close = f.closeButton("Đóng"), where = Ui.secondaryBtn("Mở thư mục dự án", t -> Icons.folder(t.fg), () -> Ui.open(ui, ui.project.store().dir()));
        f.left(where).right(close, m.stop, m.go);
        f.beforeClose(() -> {
            if (m.running()) {
                f.say("Đang chép. Bấm Dừng trước nếu không muốn chuyển nữa.", t -> t.warning);
                return false;
            }
            return true;
        });
        m.say = f::say;
        m.changed = () -> {
            where.setEnabled(!m.running());
            f.enter(m.go.isVisible() ? m.go : close);
            f.fit();
        };
        m.told();
        f.begin(m.root).show();
        return m;
    }

    private static String from(MainPanel ui) {
        return "Dự án " + ui.project.config().name + ", ví dụ để đưa vào OneDrive";
    }
}
