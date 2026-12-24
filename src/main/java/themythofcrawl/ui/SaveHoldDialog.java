package themythofcrawl.ui;

import java.awt.BorderLayout;
import java.awt.FlowLayout;
import java.awt.GridBagConstraints;
import java.awt.GridBagLayout;
import java.awt.Insets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

import javax.swing.BorderFactory;
import javax.swing.JButton;
import javax.swing.JDialog;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JTextArea;
import javax.swing.SwingWorker;

import themythofcrawl.app.Engine;
import themythofcrawl.app.SaveHold;
import themythofcrawl.store.FileStorage;
import themythofcrawl.store.Workspaces;
import themythofcrawl.ui.theme.Theme;

/**
 * V_16.13 (P2): what happened when JCrawl stopped saving the workspace, and the ways out. No choice throws anything away: what
 * cannot go into the open folder goes into a workspace beside it.
 */
final class SaveHoldDialog {
    /** One way out: the button, what it does in one sentence, and the work (off the EDT) that returns the line to show. */
    record Choice(String button, String what, Work work) {
    }

    interface Work {
        String run() throws Exception;
    }

    private static JDialog open;

    private SaveHoldDialog() {
    }

    /** Short text of the red mark in the status bar; null = saving works. */
    static String mark(Engine e) {
        SaveHold h = e.saveHold();
        if (h != null) {
            return switch (h.kind()) {
                case UNREADABLE -> "Ngừng lưu: không đọc được state.json";
                case CHANGED -> "Ngừng lưu: workspace bị nơi khác ghi";
                case LOCKED -> "Ngừng lưu: đang mở ở Burp khác";
                case GONE -> "Ngừng lưu: mất thư mục workspace";
            };
        }
        if (e.saveError() != null) {
            return "Chưa lưu được, đang thử lại";
        }
        return e.savedOnDisk() ? null : "Chỉ trong bộ nhớ, chưa lưu ra đĩa";
    }

    static String title(Engine e) {
        return e.saveHold() != null ? "JCrawl đang ngừng lưu" : e.saveError() != null ? "Chưa lưu được workspace" : "Workspace chưa nằm trên đĩa";
    }

    static String happened(Engine e) {
        SaveHold h = e.saveHold();
        if (h == null) {
            return e.saveError() != null
                    ? "Ghi vào thư mục workspace bị lỗi: " + e.saveError() + "\nThường do đầy đĩa, mất quyền ghi hoặc phần mềm khác giữ file. JCrawl thử lại mỗi 2 giây."
                    : "JCrawl không mở được thư mục workspace nào lúc khởi động, nên mọi thứ chỉ nằm trong bộ nhớ.";
        }
        String safe = "\nPhần mới từ lúc đó vẫn ở trong bộ nhớ, chưa mất. File trên đĩa không bị đụng tới.";
        return switch (h.kind()) {
            case UNREADABLE -> "Không đọc được state.json và cả các bản dự phòng của nó: " + h.reason().toLowerCase(java.util.Locale.ROOT) + "\n"
                    + "Request và response của " + e.groups().size() + " API vẫn đọc được và đang hiện." + safe;
            case CHANGED -> h.reason() + "\nGhi tiếp sẽ xóa mất phần của bên kia, nên JCrawl dừng lại." + safe;
            case LOCKED -> h.reason() + "\nHai cửa sổ cùng ghi thì cửa sổ ghi sau xóa phần của cửa sổ trước." + safe;
            case GONE -> h.reason() + "\nCó thể thư mục đã bị đổi tên, bị chuyển đi, hoặc ổ đĩa đã rút." + safe;
        };
    }

    static List<Choice> choices(MainPanel ui) {
        Engine e = ui.engine;
        SaveHold h = e.saveHold();
        List<Choice> out = new ArrayList<>();
        if (h == null) {
            out.add(new Choice("Lưu ra thư mục khác", "Ghi toàn bộ ra một workspace mới rồi làm tiếp ở đó.", () -> own(ui, "bản riêng")));
            return out;
        }
        Path dir = Path.of(e.workspaceLocation());
        switch (h.kind()) {
            case UNREADABLE -> {
                out.add(new Choice("Thử đọc lại", "Dùng khi vừa chép lại file hoặc phần mềm đồng bộ vừa tải xong.", () -> {
                    e.open(ui.workspaces.open(dir));
                    return e.saveHold() == null ? "Đã đọc lại được workspace" : "Vẫn chưa đọc được state.json";
                }));
                out.add(new Choice("Dựng lại từ " + e.groups().size() + " API", "Có lại nhánh, vị trí và tag. Mất màu nhánh, nhóm, danh sách Excel chuẩn "
                        + "và lượt gặp. File hỏng vẫn được giữ bên cạnh.", () -> e.resumeSaving() ? "Đã dựng lại và lưu bình thường" : "Chưa lưu được"));
            }
            case CHANGED -> {
                out.add(new Choice("Mở bản trên đĩa", "Phần chưa lưu của bạn thành một workspace riêng bên cạnh, gộp lại sau được.", () -> {
                    e.open(ui.workspaces.open(dir));
                    return "Đã mở bản trên đĩa. Phần của bạn nằm ở workspace riêng bên cạnh";
                }));
                out.add(new Choice("Làm tiếp bản của tôi", "Ghi toàn bộ bản đang thấy ra một workspace riêng rồi làm tiếp ở đó. Bản trên đĩa giữ nguyên.",
                        () -> own(ui, "bản của tôi")));
            }
            case LOCKED -> {
                out.add(new Choice("Thử lại", "Dùng khi đã đóng cửa sổ Burp kia.", () -> e.resumeSaving() ? "Đã lưu lại bình thường"
                        : "Cửa sổ Burp kia vẫn đang mở workspace này"));
                out.add(new Choice("Làm ở bản riêng", "Chép toàn bộ ra một workspace riêng rồi làm tiếp ở đó, gộp lại sau được.", () -> own(ui, "bản riêng")));
            }
            case GONE -> {
                out.add(new Choice("Thử lại", "Dùng khi đã cắm lại ổ đĩa hoặc trả thư mục về chỗ cũ.", () -> e.resumeSaving()
                        ? "Đã lưu lại bình thường" : "Vẫn chưa thấy thư mục workspace"));
                out.add(new Choice("Lưu ra thư mục mới", "Ghi những gì còn trong bộ nhớ ra một workspace mới. Request, response cũ nằm trong thư mục đã mất "
                        + "thì không chép được.", () -> own(ui, "lưu lại")));
            }
        }
        return out;
    }

    private static String own(MainPanel ui, String label) {
        Engine e = ui.engine;
        boolean disk = e.savedOnDisk();
        FileStorage st = ui.workspaces.copyBeside(disk ? Path.of(e.workspaceLocation()) : null, e.workspaceName(), label);
        e.moveTo(st);
        return "Đang làm ở workspace " + st.name();
    }

    static void open(MainPanel ui) {
        if (open != null && open.isVisible()) {
            open.toFront();
            return;
        }
        Engine e = ui.engine;
        if (mark(e) == null) {
            return;
        }
        Theme t = Theme.current();
        JPanel body = new JPanel(new BorderLayout(0, Theme.SPACE_3));
        JTextArea what = text(happened(e));
        body.add(what, BorderLayout.NORTH);
        JPanel rows = new JPanel(new GridBagLayout());
        JLabel busy = Ui.muted(" ");
        List<JButton> buttons = new ArrayList<>();
        GridBagConstraints c = new GridBagConstraints();
        c.gridy = 0;
        c.anchor = GridBagConstraints.NORTHWEST;
        JDialog[] dlg = new JDialog[1];
        for (Choice ch : choices(ui)) {
            JButton b = buttons.isEmpty() ? Ui.solidPrimary(ch.button(), null) : Ui.secondaryBtn(ch.button(), null);
            b.addActionListener(x -> {
                buttons.forEach(o -> o.setEnabled(false));
                busy.setText("Đang làm...");
                run(ui, ch, dlg[0], busy, buttons);
            });
            buttons.add(b);
            c.gridx = 0;
            c.weightx = 0;
            c.fill = GridBagConstraints.HORIZONTAL;
            c.insets = new Insets(0, 0, Theme.SPACE_3, Theme.SPACE_3);
            rows.add(b, c);
            c.gridx = 1;
            c.weightx = 1;
            c.insets = new Insets(3, 0, Theme.SPACE_3, 0);
            rows.add(text(ch.what()), c);
            c.gridy++;
        }
        c.gridx = 0;
        c.weighty = 1;
        rows.add(new JLabel(), c);
        body.add(rows, BorderLayout.CENTER);
        JPanel south = new JPanel(new BorderLayout());
        south.add(busy, BorderLayout.CENTER);
        south.add(Ui.flow(FlowLayout.RIGHT, Ui.secondaryBtn("Để sau", null, () -> dlg[0].dispose())), BorderLayout.EAST);
        body.add(south, BorderLayout.SOUTH);
        body.setBorder(BorderFactory.createEmptyBorder(Theme.SPACE_1, Theme.SPACE_1, 0, Theme.SPACE_1));
        dlg[0] = ProjectDialogs.dialog(ui, title(e), "Workspace " + e.workspaceName() + (e.savedOnDisk() ? "   ·   " + e.workspaceLocation() : ""),
                body, 680, 330);
        open = dlg[0];
        dlg[0].getRootPane().setDefaultButton(buttons.get(0));
        dlg[0].setVisible(true);
    }

    private static JTextArea text(String s) {
        JTextArea a = new JTextArea(s);
        a.setEditable(false);
        a.setFocusable(false);
        a.setLineWrap(true);
        a.setWrapStyleWord(true);
        a.setOpaque(false);
        a.setBorder(null);
        a.setFont(Theme.current().baseFont);
        a.setForeground(Theme.current().fg);
        return a;
    }

    private static void run(MainPanel ui, Choice ch, JDialog dlg, JLabel busy, List<JButton> buttons) {
        String before = ui.engine.workspaceLocation();
        new SwingWorker<String, Void>() {
            @Override
            protected String doInBackground() throws Exception {
                return ch.work().run();
            }

            @Override
            protected void done() {
                String line;
                try {
                    line = get();
                } catch (Exception ex) {
                    Throwable why = ex.getCause() != null ? ex.getCause() : ex;
                    line = "Không làm được: " + (why.getMessage() == null ? why.toString() : why.getMessage());
                }
                ui.engine.log("Ngừng lưu: chọn \"" + ch.button() + "\". " + line, null);
                Path now = ui.engine.savedOnDisk() ? Path.of(ui.engine.workspaceLocation()) : null;
                if (!ui.engine.workspaceLocation().equals(before)) {
                    ui.pushListPage.movedTo();
                }
                if (now != null && Files.isDirectory(now) && (!ui.engine.workspaceLocation().equals(before) || ui.engine.saveHold() == null)) {
                    ui.workspaceOpened(ui.workspaces.open(now));
                }
                ui.syncHeader();
                if (mark(ui.engine) == null) {
                    dlg.dispose();
                    ui.flash(line);
                } else {
                    busy.setText(line);
                    buttons.forEach(b -> b.setEnabled(true));
                }
            }
        }.execute();
    }

    /** What {@link Engine#openNotes()} says plus the copies waiting beside the workspace; empty = nothing. */
    static List<String> notes(MainPanel ui) {
        List<String> out = new ArrayList<>(ui.engine.openNotes());
        if (ui.engine.savedOnDisk()) {
            for (Workspaces.Info i : ui.unmergedCopies) {
                if (out.stream().anyMatch(n -> n.contains(i.dir().toString()))) {
                    continue;                                // just said when it was made
                }
                out.add("Có bản chưa gộp bên cạnh: " + i.name() + " (" + i.apis() + " API). Mở ở menu Dự án, mục Workspace của dự án này.");
            }
        }
        return out;
    }

    static void openNotes(MainPanel ui) {
        List<String> all = notes(ui);
        if (all.isEmpty()) {
            return;
        }
        JPanel body = new JPanel(new BorderLayout(0, Theme.SPACE_2));
        JTextArea a = text(String.join("\n\n", all));
        a.setFocusable(true);
        body.add(new javax.swing.JScrollPane(a), BorderLayout.CENTER);
        JDialog[] dlg = new JDialog[1];
        body.add(Ui.flow(FlowLayout.RIGHT, Ui.secondaryBtn("Mở thư mục", Icons::folder, () -> ProjectTab.open(Path.of(ui.engine.workspaceLocation()))),
                Ui.solidPrimary("Đã hiểu", null, () -> {
                    ui.notesSeen = all;
                    ui.syncStatusBar();
                    dlg[0].dispose();
                })), BorderLayout.SOUTH);
        dlg[0] = ProjectDialogs.dialog(ui, "Lưu ý khi mở workspace", "Workspace " + ui.engine.workspaceName(), body, 680, 340);
        dlg[0].setVisible(true);
    }
}
