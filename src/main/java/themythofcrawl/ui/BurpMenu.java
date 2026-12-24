package themythofcrawl.ui;

import java.awt.Component;
import java.util.List;
import java.util.concurrent.Callable;

import themythofcrawl.app.Engine;
import themythofcrawl.core.Hierarchy;
import themythofcrawl.core.Text;
import themythofcrawl.model.ApiGroup;
import themythofcrawl.ui.theme.Theme;

/**
 * V_16.15 (J): the lines JCrawl puts into Burp's right-click menu. Burp shows them in a menu called like the extension, so no line
 * says that name again. Messages are read only after a click, on a thread of their own: a selection can be hundreds of megabytes.
 */
public final class BurpMenu {
    /** What was right-clicked. {@code answered}: how many of the {@code count} requests have a response. */
    public record Picked(int count, int answered, Callable<List<Engine.Message>> requests, Callable<List<LoggerExportDialog.Row>> past) {
    }

    private static final String NONE = "chưa có response";

    private BurpMenu() {
    }

    /** EDT. */
    public static List<Component> lines(MainPanel ui, Picked p) {
        Engine e = ui.engine;
        String to = e.activeBranch().name();
        boolean one = p.count == 1;
        boolean past = p.answered > 0;
        String some = p.answered < p.count ? p.answered + " có response" : null;
        ClusterMenu m = ClusterMenu.loose().head(p.count + " request đang chọn", "Nhánh đích: " + ClusterMenu.shortPath(Hierarchy.normalize(to), 46)).full(to);

        m.cluster(Theme.Cluster.ARRANGE);
        m.item("Thêm vào nhánh đích", Icons::plus, () -> add(ui, p, to, false)).setToolTipText("Thêm hết, kể cả request bị bộ lọc bỏ qua");
        m.item("Thêm vào nhánh đích, lọc như khi bắt", Icons::filter, () -> add(ui, p, to, true))
                .setToolTipText("Bỏ request ngoài phạm vi, file tĩnh và API đã có, như lúc đang bắt");
        m.item("Thêm vào nhánh khác...", Icons::branch, () -> {
            BranchPicker.Ask ask = new BranchPicker.Ask("Thêm request vào nhánh", p.count + " request từ Burp, không gửi lại. Nhánh đích không đổi", "Thêm " + p.count + " request");
            ask.start = Hierarchy.normalize(to);
            BranchPicker.open(ui, ask, pick -> {
                add(ui, p, pick.path(), false);
                ui.typeOfNew(pick);
            });
        });

        m.cluster(Theme.Cluster.REPLACE);
        long bad = e.groups().stream().filter(BurpMenu::failing).count();
        String why = !one ? "chọn 1 request" : !past ? NONE : null;
        m.item("Thay cho API đang lỗi...", Icons::compare, why != null ? why : bad > 0 ? bad + " API đang lỗi" : null, why == null,
                () -> ui.background("burp-replace", () -> ReplaceDialog.read(ui, p.past.call()), d -> ReplaceDialog.open(ui, d)));
        m.item("Đánh dấu {id} trong đường dẫn...", Icons::codeBraces, one ? null : "chọn 1 request", one,
                () -> ui.background("burp-mark", p.requests, ms -> {
                    if (!ms.isEmpty()) {
                        String[] rl = Text.requestLine(ms.get(0).request());
                        ui.markPath(ms.get(0).service(), rl == null ? "/" : rl[1]);
                    }
                }));

        m.cluster(Theme.Cluster.VIEW);
        m.item("Xem trong Đối chiếu", Icons::compare, one ? null : "chọn 1 request", one, () -> ui.background("burp-compare", p.requests, ms -> {
            if (!ms.isEmpty()) {
                ui.showInCompare(ms.get(0));
            }
        })).setToolTipText("API này đã có trong extension và trên server chưa");

        m.cluster(Theme.Cluster.PUSH);
        m.note("Đẩy lên server: không gửi lại request tới site");
        int have = ui.pushListSize();
        m.item("Thêm vào Danh sách đẩy", Icons::plus, !past ? NONE : some != null ? some : have > 0 ? "đang có " + have : null, past,
                () -> ui.background("burp-list", p.past, ui::addToPushList));
        m.item("Đưa sang Logger++...", Icons::export, !past ? NONE : some, past,
                () -> ui.background("burp-logger", p.past, rows -> LoggerExportDialog.open(ui, rows)));
        m.item("Đẩy lên server ngay...", Icons::upload, !past ? NONE : ui.autoPushReady() ? some : "cần cấu hình", past,
                () -> ui.background("burp-push", p.past, ui::pushToServerNow));
        return m.lines();
    }

    static boolean failing(ApiGroup g) {
        Integer st = g.origStatus();
        return !g.hidden() && st != null && st >= 400;
    }

    private static void add(MainPanel ui, Picked p, String branch, boolean filters) {
        Engine e = ui.engine;
        ui.background("burp-add", () -> {
            List<Engine.Message> ms = p.requests.call();
            int before = e.groups().size();
            e.submitManual(ms, filters, e.findOrCreateBranch(branch, false).id());
            e.awaitCaptures();
            return new int[] {ms.size(), Math.max(0, e.groups().size() - before)};
        }, n -> {
            String at = Hierarchy.leaf(Hierarchy.normalize(branch));
            ui.toastPane.showUndoToast(filters ? "Đã xét " + n[0] + " request, thêm " + n[1] + " API mới vào " + at : "Đã đưa " + n[0] + " request vào " + at,
                    "Mở nhánh", () -> ui.jumpToTreeBranchOrApi(null, Hierarchy.normalize(branch), false));
        });
    }
}
