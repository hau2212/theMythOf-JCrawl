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

    CrawlRoleButton(MainPanel ui, boolean words) {
        super(AUTO);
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
        m.cluster(Theme.Cluster.VIEW);
        pick(m, AUTO + " theo token, cookie", null);
        m.cluster(Theme.Cluster.ROLE);
        for (Role r : engine.roles().all()) {
            pick(m, r.name(), r.name());
        }
        pick(m, Engine.CRAWL_ACCOUNT, Engine.CRAWL_ACCOUNT);
        return m;
    }

    private void pick(ClusterMenu m, String text, String role) {
        m.pick(text, null, Objects.equals(role, engine.crawlRoleOverride()), () -> {
            engine.setCrawlRoleOverride(role);
            sync();
        });
    }
}
