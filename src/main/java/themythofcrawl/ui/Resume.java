package themythofcrawl.ui;

import java.awt.BorderLayout;
import java.util.ArrayList;
import java.util.List;

import javax.swing.BorderFactory;
import javax.swing.JButton;
import javax.swing.JLabel;
import javax.swing.JPanel;

import themythofcrawl.core.Hierarchy;
import themythofcrawl.core.Text;
import themythofcrawl.model.ApiGroup;
import themythofcrawl.ui.kit.Card;
import themythofcrawl.ui.theme.Theme;

/**
 * V_16.15 (Q4) "Làm tiếp chỗ dở": where the work in this workspace stopped. Said once in a notice when the workspace is
 * opened, and always at the top of Hộp việc. It only opens things; nothing is sent or changed.
 */
final class Resume {
    /** {@code last}: the API caught last of all, null = none yet. */
    record Left(String branch, int apis, ApiGroup last, int place, List<String> expired, int push) {
        boolean nothing() {
            return last == null;
        }

        /** What else is waiting, in the order it is best done. */
        List<String> waiting() {
            List<String> out = new ArrayList<>();
            if (!expired.isEmpty()) {
                out.add(expired.size() == 1 ? "vai trò " + expired.get(0) + " hết hạn đăng nhập" : expired.size() + " vai trò hết hạn đăng nhập");
            }
            if (place > 0) {
                out.add(place + " API chờ xếp chỗ");
            }
            if (push > 0) {
                out.add(push + " mục trong Danh sách đẩy");
            }
            return out;
        }

        String notice() {
            String more = String.join(", ", waiting());
            return "Làm tiếp ở " + Text.shortPath(Hierarchy.leaf(branch), 40) + (more.isEmpty() ? "" : ". Còn " + more);
        }

        String where() {
            return "Nhánh đích " + branch + ", " + (apis == 0 ? "chưa có API nào" : apis + " API");
        }

        String when() {
            return last == null ? "" : "Lần cuối bắt " + last.method() + " " + Text.shortPath(last.path(), 70)
                    + (last.createdMillis() > 0 ? " lúc " + CarryDialogs.when(last.createdMillis()) : "")
                    + (inside() ? "" : ", ở nhánh " + last.branch());
        }

        /** The last API is in the branch that is being filled. */
        boolean inside() {
            return last != null && Hierarchy.matchesPrefix(last.branch(), branch);
        }
    }

    final JPanel panel = new JPanel(new BorderLayout());
    private final MainPanel ui;
    private final Card card = new Card(t -> t.accent, false);
    private final JLabel where = new JLabel(" ");
    private final JLabel when = Ui.muted(" ");
    private Left shown;

    Resume(MainPanel ui) {
        this.ui = ui;
        JLabel title = new JLabel("Làm tiếp chỗ dở");
        title.setFont(Theme.current().boldFont);
        JPanel text = new JPanel(new BorderLayout(0, Theme.SPACE_1));
        text.setOpaque(false);
        text.add(title, BorderLayout.NORTH);
        text.add(where, BorderLayout.CENTER);
        text.add(when, BorderLayout.SOUTH);
        JButton go = Ui.solidPrimary("Làm tiếp", null, this::go);
        go.setToolTipText("Mở cây ở đúng API bắt lần cuối trong nhánh đích");
        JPanel right = new JPanel(new java.awt.GridBagLayout());        // the button keeps its height
        right.setOpaque(false);
        right.add(go);
        JPanel body = new JPanel(new BorderLayout(Theme.SPACE_4, 0));
        body.setOpaque(false);
        body.add(text, BorderLayout.CENTER);
        body.add(right, BorderLayout.EAST);
        card.setPadding(Theme.SPACE_3, Theme.SPACE_4, Theme.SPACE_3, Theme.SPACE_4);
        card.setBody(body);
        panel.setOpaque(false);
        panel.setBorder(BorderFactory.createEmptyBorder(Theme.SPACE_2, 0, Theme.SPACE_3, 0));
        panel.add(card, BorderLayout.CENTER);
        panel.setVisible(false);
    }

    static Left read(MainPanel ui) {
        String branch = ui.engine.activeBranch().name();
        ApiGroup last = null;
        int in = 0;
        for (ApiGroup g : ui.engine.groups()) {
            if (g.hidden()) {
                continue;
            }
            in += Hierarchy.matchesPrefix(g.branch(), branch) ? 1 : 0;
            // the number decides between two of the same moment, and for the ones of old versions without a time
            if (last == null || g.createdMillis() > last.createdMillis() || g.createdMillis() == last.createdMillis() && g.gid() > last.gid()) {
                last = g;
            }
        }
        return new Left(branch, in, last, ui.engine.pendingGroups().size(), ui.roles.expiredEnabledRoles(), ui.pushListPage.count());
    }

    /** Top of Hộp việc; cheap, called with every count of the inbox. */
    void sync() {
        Left now = read(ui);
        if (now.equals(shown)) {
            return;
        }
        shown = now;
        panel.setVisible(!now.nothing());
        where.setText(now.where());
        where.setToolTipText(now.where());
        when.setText(now.nothing() ? " " : now.when());
    }

    /** Once, when a workspace has just been opened. {@code opened}: what to say about the workspace itself, "" = nothing. */
    void say(String opened) {
        Left now = read(ui);
        if (now.nothing()) {
            if (!opened.isEmpty()) {
                ui.flash(opened);
            }
            return;
        }
        ui.toastPane.showUndoToast((opened.isEmpty() ? "" : opened + ". ") + now.notice(), "Làm tiếp", this::go,
                now.waiting().isEmpty() ? null : "Mở Hộp việc", now.waiting().isEmpty() ? null : () -> ui.selectTab(ui.inbox.panel));
    }

    private void go() {
        Left now = read(ui);
        ui.jumpToTreeBranchOrApi(now.inside() ? now.last() : null, now.branch(), false);
    }
}
