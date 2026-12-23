package themythofcrawl.ui;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;

import javax.swing.JButton;

import themythofcrawl.app.Engine;
import themythofcrawl.core.Text;
import themythofcrawl.model.ApiGroup;
import themythofcrawl.model.ApiVersion;
import themythofcrawl.model.Exchange;

/** V_16.14 "Bản cũ": every exchange that was replaced, and the way back. Sends nothing. */
final class VersionsPane extends CallPane<ApiVersion> {
    private static final long serialVersionUID = 1L;
    private static final String[] COLS = {"Thay lúc", "Đường dẫn", "Mã", "Tài khoản", "Vì sao thay"};

    final JButton use;
    private final JButton push;
    private final JButton repeater;

    VersionsPane(MainPanel ui) {
        super(ui, "Bản cũ", COLS, 1, new int[] {92, 270, 44, 100, 260});
        empty.setMessage("Chưa có bản cũ nào", "Mỗi khi một bản bị thay, bản trước nằm ở đây và dùng lại được");
        use = Ui.solidPrimary("Dùng lại", t -> Icons.undo(t.accent.onSolid()), this::use);
        use.setToolTipText("Đưa bản này về làm bản đang dùng. Bản đang dùng vào danh sách này. Không gửi gì tới site");
        push = Ui.secondaryBtn("Đẩy bản này", t -> Icons.arrowUp(t.fg), () -> HistoryPane.push(ui, picked, "Bản cũ"));
        repeater = Ui.secondaryBtn("Repeater", t -> Icons.repeater(t.fg), () -> HistoryPane.repeater(ui, api, picked));
        repeater.setToolTipText("Mở trong Burp Repeater, chưa gửi gì");
        actions.add(use);
        actions.add(push);
        actions.add(repeater);
        foot.setText("Trang này không gửi gì tới site đang test");
        Ui.onDoubleClick(table, () -> {
            if (use.isEnabled()) {
                use.doClick();
            }
        });
        act(null);
    }

    /** What was replaced, newest first; a call with another value is not an old version. */
    static List<ApiVersion> old(ApiGroup g) {
        List<ApiVersion> out = new ArrayList<>(g == null ? List.of() : g.versions().stream().filter(v -> !v.call()).toList());
        java.util.Collections.reverse(out);
        return out;
    }

    void show(ApiGroup g) {
        if (g != api) {
            picked = null;
            model.rows = List.of();
        }
        api = g;
        rows(old(g));
    }

    private void use() {
        ApiVersion v = selected();
        ApiGroup g = api;
        if (v == null || g == null) {
            return;
        }
        ui.background("restore-version", () -> ui.engine.useVersion(g, v.id()), ok -> {
            ui.flash(ok ? "Đã dùng lại bản " + v.exchange().status() + ", không gửi gì" : "Không dùng lại được bản này, vai trò của nó không còn trong API");
            ui.shownAgain(g);
        });
    }

    @Override
    Object value(ApiVersion v, int c) {
        return switch (c) {
            case 0 -> time(v.replacedMs());
            case 2 -> v.exchange().status() == null ? "" : v.exchange().status();
            case 3 -> v.row() == null ? Engine.CRAWL_ACCOUNT : v.row();
            default -> v.why();
        };
    }

    @Override
    String path(ApiVersion v) {
        return Text.nz(v.exchange().path());
    }

    @Override
    Set<Integer> marked(ApiVersion v) {
        return Set.of();
    }

    @Override
    Object id(ApiVersion v) {
        return v.id();
    }

    @Override
    boolean bad(ApiVersion v, int c) {
        return c == 2 && v.exchange().status() != null && v.exchange().status() >= 400;
    }

    @Override
    Exchange read(ApiVersion v) {
        return v.exchange();
    }

    @Override
    String when(ApiVersion v) {
        return (v.exchange().timeMs() > 0 ? time(v.exchange().timeMs()) + ", " : "") + (v.row() == null ? Engine.CRAWL_ACCOUNT : v.row());
    }

    @Override
    void act(ApiVersion v) {
        if (use == null) {
            return;     // while the base class is built
        }
        use.setEnabled(v != null);
        push.setEnabled(picked != null && picked.ok());
        push.setToolTipText(picked != null && !picked.ok() ? "Bản này là " + picked.status() + ", chỉ đẩy bản 2xx" : "Đẩy đúng bản này lên server theo dõi, không gửi gì tới site");
        repeater.setEnabled(picked != null);
    }
}
