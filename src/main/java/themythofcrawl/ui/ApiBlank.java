package themythofcrawl.ui;

import java.awt.BorderLayout;
import java.awt.FlowLayout;
import java.awt.GridBagLayout;

import javax.swing.JButton;
import javax.swing.JPanel;

import themythofcrawl.ui.kit.EmptyState;
import themythofcrawl.ui.theme.Theme;

/** V_16.23: what "Theo nhánh" and "Bảng API" show while there is no API to show: why, and the one thing to do about it. The same words on both. */
final class ApiBlank {
    final JPanel panel = new JPanel(new GridBagLayout());
    final EmptyState empty = new EmptyState(t -> Icons.api(t.muted, 28), " ", " ");
    final JButton main = Ui.solidPrimary("Bỏ lọc", null, () -> this.run.run());
    private final MainPanel ui;
    private Runnable run = () -> { };

    ApiBlank(MainPanel ui) {
        this.ui = ui;
        JPanel stack = new JPanel(new BorderLayout(0, Theme.SPACE_2));
        stack.setOpaque(false);
        stack.add(empty, BorderLayout.CENTER);
        main.putClientProperty(Reachable.NOT_LISTED, Boolean.TRUE);
        JPanel cta = Ui.flow(FlowLayout.CENTER, main);
        cta.setOpaque(false);
        stack.add(cta, BorderLayout.SOUTH);
        panel.add(stack);
    }

    void say(String title, String about, String button, Runnable does) {
        empty.setMessage(title, about);
        main.setText(button);
        run = does;
    }

    /** Nothing was captured yet. */
    void nothing() {
        if (!ui.engine.config().captureEnabled) {
            say("Chưa bắt API nào", "Bật bắt rồi duyệt web trong trình duyệt của Burp. API bắt được nằm ở đây.", "Bật bắt request", () -> ui.update(c -> c.captureEnabled = true));
        } else {
            say("Đang bắt, chưa có API nào", "Duyệt web trong trình duyệt của Burp. Nếu vẫn trống, xem host đã nằm trong Target > Scope chưa.", "Chọn nhánh đích...",
                    ui::pickDestination);
        }
    }

    /** Something is filtered and none of the APIs is it. {@code by}: what the filters are called. */
    void filtered(java.util.List<String> by, java.util.List<String> of, Runnable clear) {
        say("Không có API nào khớp", "Đang lọc: " + String.join(", ", by) + (of.isEmpty() ? "" : of.size() == 1 ? ", nhánh " + themythofcrawl.core.Hierarchy.leaf(of.get(0))
                : ", " + of.size() + " nhánh") + ".", "Bỏ lọc", clear);
    }

    /** @param below the branches below have some, and are not counted now */
    void branch(int branches, boolean below, int all, Runnable showAll) {
        say(branches == 1 ? "Nhánh này chưa có API" : "Các nhánh này chưa có API", below ? "Các nhánh con có API, đang không hiện vì đang xem Chỉ nhánh này."
                : "API bắt được khi nhánh này là nhánh đích sẽ nằm ở đây.", "Xem cả " + all + " API", showAll);
    }
}
