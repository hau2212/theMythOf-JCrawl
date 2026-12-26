package themythofcrawl.ui;

import java.util.HashSet;
import java.util.Set;

import javax.swing.JButton;

import themythofcrawl.app.BranchEdits;
import themythofcrawl.app.Engine;
import themythofcrawl.core.Hierarchy;
import themythofcrawl.core.Text;
import themythofcrawl.ui.kit.WrappedText;
import themythofcrawl.ui.theme.Theme;

/**
 * V_16.21: deleting a branch. An empty one goes at once; else what happens to its APIs is asked. Both ways can be taken back. EDT.
 */
final class BranchDelete {
    /**
     * What is in a branch. {@code there}: it is a branch and not only the remembered place of deleted APIs; {@code aside}: captures that are hidden or
     * folded into another line, they go the same way.
     */
    record In(boolean there, int below, int apis, int aside) {
        static In of(Engine e, String path) {
            Set<String> all = new HashSet<>();
            e.branches().forEach(b -> Hierarchy.levels(b.name()).forEach(p -> all.add(Hierarchy.key(p))));
            e.groups().forEach(g -> Hierarchy.levels(g.branch()).forEach(p -> all.add(Hierarchy.key(p))));
            String me = Hierarchy.key(path);
            return new In(all.contains(me), (int) all.stream().filter(p -> Hierarchy.matchesPrefix(p, me) && !p.equals(me)).count(), e.groupsUnder(path).size(),
                    (int) e.hiddenGroups().stream().filter(g -> Hierarchy.matchesPrefix(g.branch(), path)).count());
        }

        boolean empty() {
            return apis + aside == 0;
        }

        String said() {
            return "Bên trong có " + (below > 0 ? below + " nhánh con, " : "") + apis + " API" + (aside > 0 ? " và " + aside + " lần bắt đang ẩn" : "") + ".";
        }
    }

    private BranchDelete() {
    }

    /** Where the APIs of a deleted branch go. */
    static String above(String path) {
        return Hierarchy.depth(path) > 1 ? Hierarchy.parent(path) : Hierarchy.ROOT;
    }

    /** The uppermost branch is always there: without its APIs or branches below there is nothing to delete in it. */
    static boolean nothing(String path, In in, boolean withApis) {
        return Hierarchy.same(path, Hierarchy.ROOT) && in.below() == 0 && (!withApis || in.empty());
    }

    static void ask(MainPanel ui, String branch) {
        String path = Hierarchy.normalize(branch), leaf = Text.cut(Hierarchy.leaf(path), 60);
        In in = In.of(ui.engine, path);
        if (in.empty()) {
            run(ui, path, false);
            return;
        }
        boolean top = Hierarchy.same(path, Hierarchy.ROOT);
        String up = Text.cut(Hierarchy.leaf(above(path)), 40);
        boolean keep = !nothing(path, in, false);
        DialogFrame d = new DialogFrame(ui, keep ? "Xóa nhánh" : "Xóa API trong nhánh", leaf + ". " + in.said(), 600);
        if (keep) {
            d.add(Ui.bold("Giữ lại API"), Theme.SPACE_1);
            d.add(WrappedText.body(top ? "Các nhánh con mất đi, mọi API nằm thẳng trong " + up + "." : "API chuyển lên nhánh " + up + ", kết quả và nhận xét giữ nguyên.", 500));
        }
        d.add(Ui.bold("Xóa cả API"), Theme.SPACE_1);
        d.add(WrappedText.body("Request, kết quả và nhận xét của các API này cũng mất. Lấy lại được trong hai phút.", 500), 0);
        JButton close = d.closeButton("Hủy");
        JButton all = Ui.dangerBtn("Xóa cả API", t -> Icons.trash(t.danger.text()), () -> {
            d.close();
            run(ui, path, true);
        });
        if (keep) {
            d.right(close, all, Ui.solidPrimary("Xóa nhánh, giữ API", null, () -> {
                d.close();
                run(ui, path, false);
            }));
        } else {
            d.right(close, all);
        }
        d.enter(close);
        d.show();
    }

    static void run(MainPanel ui, String branch, boolean withApis) {
        Engine e = ui.engine;
        String path = Hierarchy.normalize(branch), leaf = Text.cut(Hierarchy.leaf(path), 50);
        In in = In.of(e, path);
        if (nothing(path, in, withApis)) {
            ui.flash("Nhánh " + leaf + " luôn cần có, bên trong không có gì để xóa");
            return;
        }
        if (!in.there() && in.empty()) {
            ui.flash("Nhánh " + leaf + " chỉ còn giữ chỗ cho API đã xóa, không có gì để xóa thêm");
            return;
        }
        int apis = in.apis();
        BranchEdits.Done d = e.edits().delete(path, withApis);
        ui.branchGone(path);
        ui.syncHeader();
        ui.tick(true);
        String more = apis == 0 ? "" : withApis ? " và " + apis + " API" : ", " + apis + " API chuyển lên " + Text.cut(Hierarchy.leaf(d.to), 40);
        ui.undoable("Đã xóa nhánh " + leaf + more, () -> {
            boolean all = e.edits().undo(d);
            ui.syncHeader();
            ui.tick(true);
            ui.flash(all ? "Đã lấy lại nhánh " + leaf : "Đã lấy lại nhánh " + leaf + ", còn API đã xóa quá hai phút nên không lấy lại được");
        });
    }
}
