package themythofcrawl.ui;

import java.util.ArrayList;
import java.util.List;


import themythofcrawl.core.Hierarchy;
import themythofcrawl.core.Text;
import themythofcrawl.model.ApiGroup;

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

    final InboxRow panel;
    private final MainPanel ui;
    private Left shown;

    Resume(MainPanel ui) {
        this.ui = ui;
        panel = new InboxRow(t -> t.accent, Icons::branch, "Làm tiếp chỗ dở", "Làm tiếp", this::go);
        panel.go.setToolTipText("Mở cây ở đúng API bắt lần cuối trong nhánh đích");
        panel.setVisible(false);
    }

    /** Nothing else waits: this is what to do now. */
    void main(boolean on) {
        panel.main(on);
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

    /** Top of Hộp việc; cheap, called with every count of the inbox. True = it came or went. */
    boolean sync() {
        Left now = read(ui);
        if (now.equals(shown)) {
            return false;
        }
        shown = now;
        boolean was = panel.isVisible();
        panel.setVisible(!now.nothing());
        panel.show("", now.nothing() ? "" : now.where() + ". " + now.when());
        return was != panel.isVisible();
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
