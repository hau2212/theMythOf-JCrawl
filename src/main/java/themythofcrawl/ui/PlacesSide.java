package themythofcrawl.ui;

import java.awt.BorderLayout;
import java.awt.event.ActionEvent;
import java.util.Collection;
import java.util.Comparator;
import java.util.List;
import java.util.function.Function;

import javax.swing.BorderFactory;
import javax.swing.JButton;
import javax.swing.JPanel;
import javax.swing.JScrollPane;

import themythofcrawl.app.Engine;
import themythofcrawl.core.ApiLook;
import themythofcrawl.core.Hierarchy;
import themythofcrawl.core.Text;
import themythofcrawl.model.ApiGroup;
import themythofcrawl.model.ApiTagCatalog;
import themythofcrawl.model.PlaceHint;
import themythofcrawl.place.PlaceAdvice;
import themythofcrawl.place.PlacementBook;
import themythofcrawl.ui.kit.BarButton;
import themythofcrawl.ui.kit.LinkButton;
import themythofcrawl.ui.kit.OneRow;
import themythofcrawl.ui.kit.Pill;
import themythofcrawl.ui.theme.Theme;

/** V_16.21: beside the tables of {@link PlacesPage}: why this API is asked about, where it was met, and the other places it can go to. EDT. */
final class PlacesSide {
    /** What the page does for it. */
    interface Does {
        void to(ApiGroup g, String branch);

        void first(ApiGroup g);

        void refresh(String key, boolean on);

        void twice(String key);

        void kept(String key);

        void log(String key);

        void close();
    }

    final JPanel panel = new JPanel(new BorderLayout());
    private final OneRow head = new OneRow(Theme.BAR_PAGE);
    private final Pill kind = Pill.badge(" ", t -> t.neutral);
    private final javax.swing.JLabel title = Ui.bold(" ");
    private final SidePane.Column column = new SidePane.Column();
    private final JScrollPane scroll = MainPanel.scroll(column);
    private final MainPanel ui;
    private final Engine engine;
    private final Does does;
    private Object of;

    PlacesSide(MainPanel ui, Does does) {
        this.ui = ui;
        this.engine = ui.engine;
        this.does = does;
        BarButton close = BarButton.icon(ListSide::x, "Đóng khung chi tiết");
        close.putClientProperty(Reachable.NOT_LISTED, Boolean.TRUE);
        close.addActionListener(Ui.safe((ActionEvent e) -> does.close()));
        head.left(kind).middle(title).right(close);
        scroll.setBorder(BorderFactory.createEmptyBorder());
        panel.add(ListPage.framed(head, t -> t.surfaceAlt), BorderLayout.NORTH);
        panel.add(scroll, BorderLayout.CENTER);
    }

    private void start(Object what, String chip, Function<Theme, Theme.Token> tone, String name) {
        boolean other = !what.equals(of);
        of = what;
        kind.setText(chip);
        kind.setToken(tone);
        title.setText(name);
        column.removeAll();
        if (other) {
            javax.swing.SwingUtilities.invokeLater(() -> scroll.getVerticalScrollBar().setValue(0));
        }
    }

    private void end() {
        column.end();
        column.revalidate();
        column.repaint();
    }

    private static JButton link(String words, String tip, Runnable run) {
        LinkButton b = new LinkButton(words, run);
        b.setToolTipText(tip);
        return b;
    }

    /** What else can be done, each in its own words. */
    private void more(List<JButton> links) {
        if (links.isEmpty()) {
            return;
        }
        SidePane.Stack s = new SidePane.Stack(Theme.SPACE_1);
        links.forEach(b -> s.add(SidePane.row(b)));
        column.section(SidePane.titled("Cách khác", s), false);
    }

    void none(String words) {
        start("", "", t -> t.neutral, "Chưa bôi dòng nào");
        column.section(SidePane.text(words, t -> t.baseFont, t -> t.neutral), true);
        end();
    }

    void many(Collection<ApiGroup> gs, String words) {
        start(gs.size(), gs.size() + " API", t -> t.accent, "Đang bôi " + gs.size() + " API");
        column.section(SidePane.text(words, t -> t.baseFont, null), true);
        end();
    }

    // ------------------------------------------------------------------ one that waits
    void waiting(ApiGroup g, PlaceAdvice.Advice a) {
        PlaceHint h = g.placeHint();
        start(g, PlacesPage.kindOf(g, a).label, PlacesPage.kindOf(g, a).tone, Text.apiLabel(g.gid()));
        column.section(SidePane.text(why(g, a, h), t -> t.baseFont, null), true);
        SidePane.Grid l = new SidePane.Grid();
        l.line("API", g.method() + " " + g.shownPath(), null);
        l.line("Đang ở", Hierarchy.normalize(g.branch()), null);
        if (h != null && !Hierarchy.same(h.found(), g.branch())) {
            l.line("Đích lúc bắt", Hierarchy.normalize(h.found()), null);
        }
        l.line("Bắt lúc", CarryDialogs.when(g.createdMillis()), null);
        if (!Text.blank(g.triggeredByAction())) {
            l.line("Ngay sau", g.triggeredByAction(), null);
        }
        l.line("Kết quả", ApiLook.words(g), null);
        column.section(l, false);
        if (g.dupPending()) {
            copies(g);
        }
        java.util.ArrayList<JButton> more = new java.util.ArrayList<>();
        if (h != null && !Hierarchy.same(h.found(), g.branch())) {
            more.add(link("Chuyển sang " + Hierarchy.leaf(h.found()), "Nhánh đích lúc bắt được API này: " + Hierarchy.normalize(h.found()), () -> does.to(g, h.found())));
        }
        if (g.dupPending()) {
            more.add(link("Đặt lần này làm bản gốc", "Các lần khác thành bản trùng của lần này", () -> does.first(g)));
        }
        if (g.dupPending() || g.suspectedRefresh()) {
            more.add(tag(g.bookKey(), g.hasTag(ApiTagCatalog.TAG_REFRESH)));
        }
        more(more);
        end();
    }

    private static String why(ApiGroup g, PlaceAdvice.Advice a, PlaceHint h) {
        String again = g.suspectedRefresh() ? " Có thể trang tự tải lại dữ liệu sau một thao tác." : "";
        return switch (a.what()) {
            case TWICE -> a.first() == null ? "API này đã bắt được trước đó, bản trước đã bị xóa." + again
                    : Text.apiLabel(a.first().gid()) + " cũng là API này, đang ở " + Hierarchy.normalize(a.first().branch()) + ". Giữ thêm lần này nếu bạn muốn thấy nó ở cả hai nhánh." + again;
            case MOVE -> a.like() + " API cùng " + a.prefix() + " đang ở " + a.to() + ", nhánh hiện tại chưa có API nào như vậy." + again;
            case STAY -> h == null ? "API mới, đang nằm ở nhánh đích lúc bắt được nó." + again
                    : h.oldMissing() ? "API này từng ở đây rồi bị xóa cùng nhánh. JCrawl đã tạo lại nhánh để đưa nó về chỗ cũ."
                            : "API này từng ở đây rồi bị xóa. Lần này JCrawl đưa nó về chỗ cũ.";
        };
    }

    private JButton tag(String key, boolean has) {
        return link(has ? "Gỡ nhãn Tải lại" : "Gắn nhãn Tải lại", "Nhãn này cho JCrawl biết API được trang tự gọi lại. Cách xử lý chọn ở Nhãn và API tải lại", () -> does.refresh(key, !has));
    }

    private void copies(ApiGroup g) {
        List<ApiGroup> l = engine.copiesOf(g.bookKey()).stream().sorted(Comparator.comparingInt(ApiGroup::dupNo)).toList();
        SidePane.Grid c = new SidePane.Grid();
        for (ApiGroup x : l) {
            c.line(PlacesPage.which(engine, x), Text.apiLabel(x.gid()) + ", " + Hierarchy.normalize(x.branch()) + (x.hidden() ? ", đang ẩn" : ""),
                    x == g ? t -> t.accent : x.hidden() ? t -> t.neutral : null);
        }
        column.section(SidePane.titled(l.size() + " lần bắt", c), false);
    }

    // ------------------------------------------------------------------ one that was found twice
    /** What one capture of an API is, in one sentence. */
    static String about(Engine engine, ApiGroup g) {
        return switch (PlacesPage.seen(g)) {
            case CHOOSE -> "Lần này gặp ở nhánh khác với bản gốc. Giữ lại hay chỉ để bản gốc là do bạn chọn.";
            case HIDDEN -> "Đang ẩn khỏi Thu thập. Mọi thứ của nó vẫn lưu trong workspace.";
            case SHOWN -> engine.isOrigin(g) ? "Bản gốc: các lần sau so với bản này." : "Được giữ thêm bên cạnh bản gốc.";
        };
    }

    void copy(ApiGroup g) {
        PlacesPage.Seen s = PlacesPage.seen(g);
        start(g, s.label, s.tone, PlacesPage.which(engine, g) + ", " + Text.apiLabel(g.gid()));
        column.section(SidePane.text(about(engine, g), t -> t.baseFont, null), true);
        SidePane.Grid l = new SidePane.Grid();
        l.line("API", g.method() + " " + g.shownPath(), null);
        l.line("Nhánh", Hierarchy.normalize(g.branch()), null);
        l.line("Bắt lúc", CarryDialogs.when(g.createdMillis()), null);
        if (!Text.blank(g.triggeredByAction())) {
            l.line("Ngay sau", g.triggeredByAction(), null);
        }
        l.line("Kết quả", ApiLook.words(g), null);
        column.section(l, false);
        copies(g);
        java.util.ArrayList<JButton> more = new java.util.ArrayList<>();
        ApiGroup o = engine.originOf(g.bookKey());
        if (o != null && o != g && !Hierarchy.same(o.branch(), g.branch()) && !g.hidden()) {
            more.add(link("Đưa về cạnh bản gốc", "Chuyển sang " + Hierarchy.normalize(o.branch()), () -> does.to(g, o.branch())));
        }
        more.add(tag(g.bookKey(), g.hasTag(ApiTagCatalog.TAG_REFRESH) || engine.book().hasTag(g.bookKey(), ApiTagCatalog.TAG_REFRESH)));
        more.add(link("Xem chỗ đang giữ", "Mở API này ở mục Giữ chỗ", () -> does.kept(g.bookKey())));
        more(more);
        end();
    }

    // ------------------------------------------------------------------ one remembered place
    void place(PlacementBook.Record r) {
        PlacesPage.Kept k = PlacesPage.Kept.of(r.state());
        start(r.key, k.label, k.tone, r.gid == null ? "Chỗ đang giữ" : Text.apiLabel(r.gid));
        column.section(SidePane.text(r.place == null ? "Chưa có chỗ. Lần sau bắt được, API này vào nhánh đích lúc đó."
                : "Lần sau bắt được, API này vào " + Hierarchy.normalize(r.place) + ", dù nhánh đích lúc đó là nhánh nào.", t -> t.baseFont, null), true);
        SidePane.Grid l = new SidePane.Grid();
        l.line("API", Text.nz(r.method) + " " + Text.nz(r.path), null);
        l.line("Host", Text.nz(r.host), null);
        if (r.originBranch != null && !Hierarchy.same(r.originBranch, Text.nz(r.place))) {
            l.line("Bản gốc ở", Hierarchy.normalize(r.originBranch), null);
        }
        l.line("Đã gặp", r.seen + " lần" + (r.skipped > 0 ? ", " + r.skipped + " lần bỏ qua vì trùng" : "") + (r.refreshCount > 0 ? ", " + r.refreshCount + " lần tự tải lại" : ""), null);
        if (r.lastSeen != null) {
            l.line("Gặp lần cuối", PlacesPage.time(r.lastSeen) + (Text.blank(r.lastFoundAt) ? "" : ", lúc đích là " + Hierarchy.normalize(r.lastFoundAt)), null);
        }
        if (r.deleted > 0) {
            l.line("Đã xóa", r.deleted + " lần" + (r.deletedAt == null ? "" : ", lần cuối " + PlacesPage.time(r.deletedAt)), null);
        }
        if (!r.triggeredByActions.isEmpty()) {
            l.line("Ngay sau", String.join(", ", r.triggeredByActions), null);
        }
        column.section(l, false);
        if (r.history.size() > 1) {
            SidePane.Grid h = new SidePane.Grid();
            for (int i = r.history.size() - 1; i >= 0; i--) {
                h.line(PlacesPage.time(r.history.get(i)[0]), Hierarchy.normalize(r.history.get(i)[1]), i == r.history.size() - 1 ? null : t -> t.neutral);
            }
            column.section(SidePane.titled("Các chỗ đã giữ", h), false);
        }
        java.util.ArrayList<JButton> more = new java.util.ArrayList<>();
        if (engine.copiesOf(r.key).size() > 1) {
            more.add(link("Xem các lần bắt", "Mở API này ở mục Bắt trùng", () -> does.twice(r.key)));
        }
        more.add(link("Xem lịch sử chỗ", "Chỉ những thay đổi của API này", () -> does.log(r.key)));
        more.add(tag(r.key, r.tags.contains(ApiTagCatalog.TAG_REFRESH)));
        more(more);
        end();
    }
}
