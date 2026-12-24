package themythofcrawl.ui;

import java.awt.Cursor;
import java.awt.Dimension;
import java.awt.event.KeyEvent;
import java.awt.event.MouseAdapter;
import java.util.List;

import javax.swing.JButton;
import javax.swing.JComponent;
import javax.swing.JOptionPane;
import javax.swing.KeyStroke;

import themythofcrawl.export.ExportDraft;
import themythofcrawl.export.ExportOut;
import themythofcrawl.export.ExportRunner;
import themythofcrawl.export.ExportSpec;
import themythofcrawl.project.ProjectData;
import themythofcrawl.project.ProjectStore;
import themythofcrawl.project.ProjectSync;
import themythofcrawl.ui.theme.Theme;

/**
 * V_16.18 "Duyệt trước khi xuất": the file as it will be, before there is one. Nothing done here changes the project, unless the user says so for a
 * cell. The numbers are those of when the window was opened; newer ones are taken when the user asks for them. EDT.
 */
final class ReviewDialog implements ReviewPane.Host {
    final DialogFrame f;
    final ReviewPane pane;
    final ExportDesk desk;
    final JButton go;
    private final MainPanel ui;
    private final ExportFiles files;
    private final ExportFiles.Target to;
    private final List<String> only;
    private final javax.swing.JLabel why = new javax.swing.JLabel();
    /** The rows of the project when the window last took them. */
    private ProjectData taken;
    private boolean over;

    /**
     * @param only the questions the file is about, empty = all
     * @param done the window is gone
     */
    ReviewDialog(MainPanel ui, ExportFiles files, ExportDraft.State k, List<String> only, ExportFiles.Target to, Runnable done) {
        this.ui = ui;
        this.files = files;
        this.only = only;
        this.to = to;
        desk = new ExportDesk(ui, new ExportDraft(k.spec(), k.edits()));
        f = new DialogFrame(ui, "Duyệt trước khi xuất", "Bảng bên phải là đúng những gì sẽ nằm trong file. Bỏ dòng hay sửa chữ ở đây chỉ đổi file xuất, dữ liệu dự án còn nguyên.", 1240);
        go = Ui.solidPrimary("Duyệt và xuất file", t -> Icons.download(t.accent.onSolid(), 14), this::go);
        pane = new ReviewPane(ui, files, desk, this);
        Dimension room = WindowHabits.screen(ui.root()).getSize();
        pane.panel.setPreferredSize(new Dimension(100, Math.clamp(room.height - Theme.current().scaled(190), Theme.current().scaled(300), Theme.current().scaled(640))));
        pane.panel.setMinimumSize(new Dimension(100, Theme.current().scaled(220)));
        f.shrinks().fill(pane.panel, 0);
        why.setFont(Theme.current().baseFont);
        f.left(Ui.secondaryBtn("Lưu thành mẫu", null, pane::saveAs), Ui.secondaryBtn("Về như ban đầu", null, pane::reset));
        f.beside(why);
        f.right(f.closeButton("Hủy"), go);
        f.beforeClose(() -> over || pane.leave());
        f.onClose(() -> {
            over = true;
            desk.close();
            done.run();
        });
        key("ctrl Z", pane::undo);
        key("ctrl Y", pane::redo);
        key("ctrl shift Z", pane::redo);
        key("ctrl F", () -> pane.find.requestFocusInWindow());
        ExportSpec.Sheet first = k.spec().sheets().stream().filter(s -> s.on() && !themythofcrawl.project.Columns.of(s.type()).isEmpty()).findFirst().orElse(k.spec().sheets().isEmpty() ? null : k.spec().sheets().get(0));
        if (first != null) {
            desk.show(first.id());
        }
        pane.newer(false);
        read(() -> { });
    }

    private void key(String stroke, Runnable run) {
        f.dialog.getRootPane().registerKeyboardAction(Ui.safe(e -> run.run()), KeyStroke.getKeyStroke(stroke), JComponent.WHEN_IN_FOCUSED_WINDOW);
    }

    void show() {
        f.show();
    }

    // ------------------------------------------------------------------ the rows
    private record Read(ProjectData d, ExportRunner.Extra x, String wrong) {
    }

    private void read(Runnable then) {
        ProjectService ps = ui.project;
        ProjectStore store = ps.store();
        ProjectSync sync = ps.sync();
        ProjectData seen = ps.seen();
        ui.background("export-read", () -> {
            try {
                ProjectData d = ps.buildNow();
                return d == null ? new Read(null, null, "Workspace này chưa lưu trên đĩa.") : new Read(d, ExportFiles.extra(store, sync, only), "");
            } catch (RuntimeException | OutOfMemoryError e) {
                return new Read(null, null, DialogFrame.message(e));
            }
        }, r -> {
            if (over) {
                return;
            }
            if (!r.wrong.isEmpty()) {
                f.wrong("Không đọc được dự án: " + r.wrong);
                return;
            }
            taken = seen;
            pane.newer(false);
            desk.with(r.d, r.x);
            then.run();
        });
    }

    @Override
    public void reread(Runnable then) {
        read(then);
    }

    /** Something in the project changed. */
    void changed() {
        if (taken != null && ui.project.seen() != taken && files.here()) {
            pane.newer(true);
        }
    }

    // ------------------------------------------------------------------ the window
    @Override
    public DialogFrame frame() {
        return f;
    }

    @Override
    public int ask(String title, String body, String... options) {
        int a = Ask.showOptionDialog(f.dialog, body, title, JOptionPane.DEFAULT_OPTION, JOptionPane.QUESTION_MESSAGE, null, options, options[0]);
        return a == JOptionPane.CLOSED_OPTION ? -1 : a;
    }

    @Override
    public String name(String question, String now) {
        Object v = Ask.showInputDialog(f.dialog, question, now);
        return v == null ? null : v.toString();
    }

    @Override
    public void can(String no) {
        if (!f.busy()) {
            go.setEnabled(no.isEmpty());
        }
        why.setText(no.isEmpty() || desk.made() == null ? "" : no);
        why.setForeground(Theme.current().danger.text());
        go.setToolTipText(no.isEmpty() ? null : no);
    }

    /** The workspace is another one, or JCrawl goes: what was done is kept without a question. */
    void leaveNow() {
        if (over) {
            return;
        }
        pane.table.stopEdit();
        if (desk.draft.changed()) {
            files.keep(desk.draft.state(), false);
        }
        over = true;
        f.close();
    }

    // ------------------------------------------------------------------ the file
    private void go() {
        pane.table.stopEdit();
        ExportDraft.State s = desk.draft.state();
        ProjectData d = desk.data();
        ExportRunner.Extra x = desk.extra();
        ProjectService ps = ui.project;
        if (d == null || !files.here()) {
            f.wrong("Dự án này không còn mở, đóng cửa sổ rồi mở lại.");
            return;
        }
        ProjectStore store = ps.store();
        hold(true);
        f.work("Đang tạo file", () -> {
            try {
                return ExportFiles.write(ps, store, s, d, x, to);
            } catch (ExportOut.Refused e) {
                return e.getMessage();
            } catch (RuntimeException | OutOfMemoryError e) {
                return "Không tạo được file: " + DialogFrame.message(e);
            }
        }, r -> {
            hold(false);
            if (r instanceof ExportFiles.Done ok) {
                over = true;
                f.close();
                files.made(s, ok);
            } else {
                f.wrong(String.valueOf(r));
                pane.refresh();
            }
        });
    }

    /** What is done to the file while it is written would not be in it. */
    private void hold(boolean on) {
        java.awt.Component g = f.dialog.getGlassPane();
        if (g.getMouseListeners().length == 0) {
            g.addMouseListener(new MouseAdapter() { });
            g.addKeyListener(new java.awt.event.KeyAdapter() {
                @Override
                public void keyPressed(KeyEvent e) {
                    e.consume();
                }
            });
        }
        g.setCursor(Cursor.getPredefinedCursor(Cursor.WAIT_CURSOR));
        g.setVisible(on);
        if (on) {
            g.requestFocusInWindow();
        }
    }
}
