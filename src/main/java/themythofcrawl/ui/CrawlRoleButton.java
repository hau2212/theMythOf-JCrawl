package themythofcrawl.ui;

import java.util.Objects;

import themythofcrawl.app.Engine;
import themythofcrawl.model.Role;
import themythofcrawl.ui.kit.BarButton;
import themythofcrawl.ui.theme.Theme;

/** V_16.15: which account the browser is crawling with, on the tree page and on the matrix page: guessed, or always this one. */
final class CrawlRoleButton extends BarButton {
    private static final String AUTO = "Tự nhận diện";
    private final Engine engine;
    private final transient MainPanel ui;

    CrawlRoleButton(MainPanel ui, boolean words) {
        super(AUTO);
        this.ui = ui;
        engine = ui.engine;
        if (words) {
            before("Crawl bằng");
        }
        opens(() -> menu().menu());
        ui.crawlRoles.add(this);
        sync();
    }

    void sync() {
        String now = engine.crawlRoleOverride();
        setText(now == null ? AUTO : BarButton.clip(now, getFontMetrics(Theme.current().baseFont), Theme.current().scaled(160)));
        setToolTipText("Đang crawl bằng: " + (now == null ? "tự nhận diện theo token, cookie của request" : now));
    }

    ClusterMenu menu() {
        ClusterMenu m = ClusterMenu.popup().head("Tài khoản bạn đang dùng để crawl",
                "API vai trò khác đã thấy thì ghi thêm người thấy, không tạo bản trùng");
        fill(m, ui);
        return m;
    }

    /** V_16.21: also as a part of another menu. */
    static void fill(ClusterMenu m, MainPanel ui) {
        Engine engine = ui.engine;
        m.cluster(Theme.Cluster.VIEW);
        pick(m, ui, AUTO + " theo token, cookie", null);
        m.cluster(Theme.Cluster.ROLE);
        for (Role r : engine.roles().all()) {
            pick(m, ui, r.name(), r.name());
        }
        pick(m, ui, Engine.CRAWL_ACCOUNT, Engine.CRAWL_ACCOUNT);
    }

    private static void pick(ClusterMenu m, MainPanel ui, String text, String role) {
        m.pick(text, null, Objects.equals(role, ui.engine.crawlRoleOverride()), () -> {
            ui.engine.setCrawlRoleOverride(role);
            ui.crawlRoles.forEach(CrawlRoleButton::sync);
        });
    }
}
