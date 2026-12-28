package themythofcrawl.ui;

import java.awt.Component;
import java.util.List;

import javax.swing.JButton;
import javax.swing.JComboBox;

import themythofcrawl.core.ActivityLog;
import themythofcrawl.ui.kit.ThemedCombo;

/**
 * V_10.4, V_16.21 "Báo lỗi": the user writes what went wrong in their own words; it is kept in the Nhật ký with the place it came from and the last
 * steps, so the cause can be found later. On the page Báo lỗi, and in a window from anywhere (Ctrl+Alt+E). What is typed and not kept is there
 * again the next time.
 */
final class IssueForm {
    static final List<String> KINDS = List.of("Lỗi, sai", "Chậm", "Khó hiểu", "Thiếu tính năng", "Đề xuất");
    private static final String DRAFT = "report";
    private static final int STEPS = 15;

    final SidePane.Stack panel = new SidePane.Stack(10);
    final JComboBox<String> kind = new ThemedCombo<>(KINDS.toArray(new String[0]));
    final SidePane.Area text = new SidePane.Area(5);

    /** {@code draft}: what is typed and not kept is there again in the next one. */
    IssueForm(boolean draft) {
        kind.getAccessibleContext().setAccessibleName("Loại vấn đề");
        text.getAccessibleContext().setAccessibleName("Bạn gặp gì");
        text.putClientProperty("JTextField.placeholderText", "Bạn bấm gì, mong đợi gì, thấy gì");
        if (draft) {
            WindowHabits.draft(text, DRAFT);
        }
        panel.add(SidePane.titled("Loại vấn đề", SidePane.row(Ui.high(kind))));
        panel.add(SidePane.titled("Bạn bấm gì, mong đợi gì, thấy gì", text.box()));
    }

    /** Null when it is kept, else what is missing. */
    String keep(String where) {
        String s = text.getText().trim();
        if (s.isEmpty()) {
            return "Viết vài chữ mô tả vấn đề đã";
        }
        StringBuilder at = new StringBuilder("Nơi: ").append(where).append("\nThao tác vừa làm:\n");
        for (ActivityLog.Event e : ActivityLog.recent(STEPS)) {
            at.append(LogReport.line(e)).append('\n');
        }
        ActivityLog.add(ActivityLog.Kind.REPORT, "[" + kind.getSelectedItem() + "] " + s, at.toString());
        text.setText("");
        WindowHabits.saved(DRAFT);
        return null;
    }

    /** {@code owner}: a window it belongs to, or anything in the page. */
    static void open(MainPanel ui, Component owner, String where) {
        IssueForm form = new IssueForm(true);
        DialogFrame f = new DialogFrame(ui, null, Ui.ownerWindow(owner), "Báo lỗi", "Ghi vào nhật ký trên máy này, kèm nơi xảy ra (" + where + ") và " + STEPS + " bước vừa làm. Không gửi đi đâu.", 620);
        f.fill(form.panel, 0);
        JButton save = Ui.solidPrimary("Lưu vào nhật ký", null, () -> {
            String no = form.keep(where);
            if (no != null) {
                f.say(no, t -> t.warning);
                form.text.requestFocusInWindow();
                return;
            }
            f.close();
            ui.flash("Đã lưu vào nhật ký. Làm báo cáo để gửi: Cài đặt, Báo lỗi");
        });
        Ui.key(form.text, "ctrl ENTER", save::doClick);
        f.right(f.closeButton("Đóng"), save);
        f.show();
    }
}
