package themythofcrawl.ui;

import java.awt.BorderLayout;
import java.awt.CardLayout;
import java.awt.Dimension;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Function;

import javax.swing.BorderFactory;
import javax.swing.JPanel;
import javax.swing.JPopupMenu;
import javax.swing.JSplitPane;

import themythofcrawl.app.Engine;
import themythofcrawl.core.ApiLook;
import themythofcrawl.core.Audit;
import themythofcrawl.core.AuditLevel;
import themythofcrawl.core.ProxyInterceptQueue.PendingRequest;
import themythofcrawl.core.ProxyInterceptQueue.ResolutionKind;
import themythofcrawl.core.RawHttp;
import themythofcrawl.core.Text;
import themythofcrawl.model.ApiGroup;
import themythofcrawl.model.Blob;
import themythofcrawl.model.Exchange;
import themythofcrawl.model.RoleResult;
import themythofcrawl.ui.GroupTable.Cell;
import themythofcrawl.ui.GroupTable.Column;
import themythofcrawl.ui.GroupTable.Line;
import themythofcrawl.ui.kit.BarButton;
import themythofcrawl.ui.kit.SegmentedToggle;
import themythofcrawl.ui.theme.Theme;

/**
 * V_16.21: under the API table, what is known about the API that is picked: how each role fared, what it sent and got back, how that is
 * different from the crawl, its calls in Burp's history and the versions that were replaced. A request that is held at the Proxy is shown
 * in the same place. EDT.
 */
final class ApiPane {
    enum View {
        ROLES("Theo vai trò", "Mỗi vai trò gọi được hay bị chặn"),
        MESSAGES(CallBar.MESSAGES),
        DIFF("Khác với lúc crawl", "So request, response của vai trò đang chọn với lúc crawl"),
        HISTORY(CallBar.HISTORY),
        OLD(CallBar.OLD);

        final CallBar.Part part;

        View(String label, String tip) {
            this(new CallBar.Part(label, tip));
        }

        View(CallBar.Part part) {
            this.part = part;
        }
    }

    private static final String KEY_VIEW = "tmoc.ui.api.pane.view", KEY_ROLES = "tmoc.ui.api.pane.roles.w";
    private static final List<Column> WIDE = List.of(new Column("Vai trò", 200, 110, 340), new Column("Kết quả", 150, 118, 220), new Column("Mã", 58, 48, 80),
            new Column("Độ dài", 76, 66, 110), new Column("Thời gian", 88, 80, 120), new Column("Lần gửi", 72, 66, 100), new Column("Nhận xét", 420, 150, 0));
    private static final List<Column> SLIM = List.of(new Column("Vai trò", 150, 80, 0), new Column("Mã", 58, 48, 80));

    final JPanel panel = new JPanel(new BorderLayout());
    final CallBar bar;
    final SegmentedToggle toggle;
    final BarButton send;
    final ApiPathLine template;
    final GroupTable roles = new GroupTable("Kết quả của từng vai trò", this::picked).free();
    final ComparePane diff;
    HistoryPane history;
    VersionsPane versions;

    private final MainPanel ui;
    private final Engine engine;
    private final HeldBar heldBar;
    private final MessagePair pair;
    private final CardLayout cards = new CardLayout(), rightCards = new CardLayout();
    private final JPanel body = new JPanel(cards), right = new JPanel(rightCards);
    private final JSplitPane beside;
    private final TypedViewer req;
    private final UiHost.Viewer resp;
    private final Map<String, RoleResult> lines = new HashMap<>();
    private ApiGroup api;
    private PendingRequest held;
    private View view = View.ROLES;
    /** The role whose messages are shown. */
    private RoleResult shown;
    /** What stands in the two viewers now, so that what comes in does not throw away what is typed or scroll it. */
    private List<Object> asked = List.of(), answered = List.of(), compared = List.of();
    /** Something was put into the viewers since they were emptied. */
    private boolean written;

    ApiPane(MainPanel ui, Runnable close) {
        this.ui = ui;
        this.engine = ui.engine;
        diff = new ComparePane(ui.uiPrefs, "Lúc crawl", "Vai trò");
        pair = new MessagePair(ui, PairLook.CALLS);
        req = pair.req;
        resp = pair.resp;
        bar = new CallBar(ui, new Acts(close), i -> open(View.values()[i]), java.util.Arrays.stream(View.values()).map(v -> v.part).toArray(CallBar.Part[]::new)).unlisted();
        toggle = bar.toggle;
        send = bar.send;
        template = bar.path;
        heldBar = new HeldBar(ui, this::resolve, this::pretty, () -> held(null));
        JPanel north = new JPanel(new BorderLayout());
        north.setOpaque(false);
        north.add(bar.panel, BorderLayout.NORTH);
        north.add(heldBar.panel, BorderLayout.SOUTH);
        panel.add(north, BorderLayout.NORTH);
        right.add(pair.panel, View.MESSAGES.name());
        right.add(diff, View.DIFF.name());

        JPanel left = new JPanel(new BorderLayout());
        left.setMinimumSize(new Dimension(Theme.current().scaled(130), 0));
        var scroll = MainPanel.scroll(roles.table);
        scroll.setBorder(BorderFactory.createEmptyBorder());
        left.add(scroll);
        right.setMinimumSize(new Dimension(Theme.current().scaled(200), 0));
        beside = new JSplitPane(JSplitPane.HORIZONTAL_SPLIT, left, right);
        beside.setBorder(BorderFactory.createEmptyBorder());
        beside.addPropertyChangeListener(JSplitPane.DIVIDER_LOCATION_PROPERTY, e -> {
            if (right.isVisible() && left.isVisible() && beside.getDividerSize() > 0 && beside.getWidth() > 0 && !placing) {
                ui.uiPrefs.set(KEY_ROLES, String.valueOf(Math.round(beside.getDividerLocation() / Theme.current().scale)));
            }
        });
        beside.addComponentListener(new java.awt.event.ComponentAdapter() {
            @Override
            public void componentResized(java.awt.event.ComponentEvent e) {
                divide();
            }
        });
        body.add(beside, "main");
        JPanel none = new JPanel(new java.awt.GridBagLayout());
        none.add(new themythofcrawl.ui.kit.EmptyState(t -> Icons.api(t.muted, 26), "Bấm một API trong bảng",
                "Ở đây hiện từng vai trò gọi được hay bị chặn, request và response, chỗ khác với lúc crawl."));
        body.add(none, "none");
        panel.add(body, BorderLayout.CENTER);
        keys();
        String was = ui.uiPrefs.get(KEY_VIEW);
        for (View v : List.of(View.ROLES, View.MESSAGES, View.DIFF)) {
            view = v.name().equals(was) ? v : view;
        }
        bar.look(view.ordinal());
        show(null);
    }

    /** The buttons above the messages. */
    private final class Acts implements CallBar.Acts {
        private final Runnable close;

        Acts(Runnable close) {
            this.close = close;
        }

        @Override
        public void send() {
            ApiPane.this.send();
        }

        @Override
        public void save() {
            keep();
        }

        @Override
        public void json() {
            pretty();
        }

        @Override
        public void restore() {
            ApiPane.this.restore();
        }

        /** The one whose messages are shown first, then the others that are picked. */
        @Override
        public List<RoleResult> roles() {
            List<RoleResult> out = new ArrayList<>(pickedRoles());
            if (view == View.MESSAGES || view == View.DIFF) {
                if (shown != null) {
                    out.remove(shown);
                    out.add(0, shown);
                }
            }
            return out;
        }

        @Override
        public void after() {
            asked = List.of();
            changed();
            ui.syncHeader();
        }

        @Override
        public JPopupMenu all() {
            return ui.api.menus.detail().menu();
        }

        @Override
        public void close() {
            close.run();
        }
    }

    private void keys() {
        Ui.onPopup(roles.table, e -> menu(e.getX(), e.getY()).menu().show(roles.table, e.getX(), e.getY()));
        Ui.onDoubleClick(roles.table, () -> open(View.MESSAGES));
        Ui.key(roles.table, "ENTER", () -> open(View.MESSAGES));
        Ui.key(roles.table, "ESCAPE", () -> {
            if (roles.table.getSelectedRowCount() == 0) {
                ui.api.table.requestFocusInWindow();
            }
            roles.table.clearSelection();
        });
    }

    /** This API with the roles that are picked. */
    ClusterMenu menu(int x, int y) {
        return ApiMenus.forApis(ui, ApiTab.listOf(api), new ApiMenus.At(roles.table, x, y, pickedRoles(), this::changed));
    }

    // ------------------------------------------------------------------ what is shown
    /** Null = nothing is picked. */
    void show(ApiGroup g) {
        boolean other = g != api;
        api = g;
        if (g == null) {
            lines.clear();
            shown = null;
            roles.show(List.of());
            asked = List.of();
            answered = List.of();
            compared = List.of();
            if (written) {
                written = false;
                pair.clear();
            }
        } else if (other) {
            roles.table.clearSelection();
            shown = null;
        }
        bar.show(g);
        lists();
        counts();
        arrange();
    }

    ApiGroup shown() {
        return api;
    }

    PendingRequest held() {
        return held;
    }

    View view() {
        return view;
    }

    /** The API got other results, or Burp's history was read again. */
    void changed() {
        if (api == null) {
            return;
        }
        counts();
        template.changed();
        fill();
        if (history != null) {
            history.changed();
        }
        if (versions != null && versions.isShowing()) {
            versions.show(api);
        }
    }

    private void lists() {
        if (api != null && history != null) {
            history.show(api);
        }
        if (api != null && versions != null) {
            versions.show(api);
        }
    }

    private void counts() {
        bar.count(View.HISTORY.ordinal(), api == null ? -1 : ui.burpHistory.times(api));
        bar.count(View.OLD.ordinal(), api == null ? 0 : VersionsPane.old(api).size());
    }

    void open(View v) {
        view = v;
        if (v != View.HISTORY && v != View.OLD) {                   // the two lists are looked at now and then, not for every API
            ui.uiPrefs.set(KEY_VIEW, v.name());
        }
        if (v == View.HISTORY && history == null) {
            history = new HistoryPane(ui);
            body.add(history, v.name());
            lists();
        } else if (v == View.OLD && versions == null) {
            versions = new VersionsPane(ui);
            body.add(versions, v.name());
            lists();
        }
        counts();
        bar.look(v.ordinal());
        arrange();
        ui.burpHistory.poke();
    }

    /** V_16.24: the request and response of this page, for the keys; null = something else is looked at. */
    TwoSides pair() {
        return held != null || api != null && view == View.MESSAGES ? pair.panel : null;
    }

    /** {@code page}: what the messages can take the room of. */
    void grows(SideSplit page) {
        lower = page;
        pair.panel.grows(page::grown, page::grow);
    }

    /** Without the messages there is no button to take the room back with. */
    void shrink() {
        if (lower != null && lower.grown()) {
            lower.grow(false);
            pair.panel.follow();
        }
    }

    private SideSplit lower;

    private void arrange() {
        if (pair() == null) {
            shrink();
        }
        pair.panel.asking(held != null);
        boolean lone = held != null, two = lone || view == View.MESSAGES || view == View.DIFF;
        bar.panel.setVisible(!lone);
        heldBar.panel.setVisible(lone);
        cards.show(body, !lone && api == null ? "none" : !lone && (view == View.HISTORY || view == View.OLD) ? view.name() : "main");
        rightCards.show(right, !lone && view == View.DIFF ? View.DIFF.name() : View.MESSAGES.name());
        beside.getLeftComponent().setVisible(!lone);
        right.setVisible(two);
        beside.setDividerSize(two && !lone ? 6 : 0);
        roles.columns(two ? SLIM : WIDE);
        fill();
        divide();
        panel.revalidate();
        panel.repaint();
    }

    private boolean placing;

    private void divide() {
        int w = beside.getWidth();
        if (w <= 0 || !right.isVisible() || !beside.getLeftComponent().isVisible()) {
            return;
        }
        Theme t = Theme.current();
        String own = ui.uiPrefs.get(KEY_ROLES);
        int wish = t.scaled(own != null && own.matches("\\d{1,4}") ? Integer.parseInt(own) : 230);
        placing = true;
        try {
            beside.setDividerLocation(Math.max(t.scaled(130), Math.min(wish, w * 40 / 100)));
        } finally {
            placing = false;
        }
    }

    // ------------------------------------------------------------------ the roles
    static String id(RoleResult r) {
        return r.original() ? "crawl" : "r" + r.id();
    }

    static String name(RoleResult r) {
        return r.original() ? "Lúc crawl" : r.roleName();
    }

    private void fill() {
        if (api == null) {
            return;
        }
        ApiGroup g = api;
        Collection<String> crawled = engine.crawledRoles();
        boolean slim = view == View.MESSAGES || view == View.DIFF;
        lines.clear();
        List<Line> out = new ArrayList<>();
        for (RoleResult r : g.entries()) {
            lines.put(id(r), r);
            List<Cell> c = new ArrayList<>();
            Function<Theme, Theme.Token> tone = tone(g, r);
            c.add(new Cell(name(r), null, GroupTable.Look.PLAIN, "", null, slim || Text.blank(r.tabName()) ? null : name(r) + "\nTab trong Repeater: " + r.tabName()));
            if (slim) {
                c.add(Cell.status(r.status(), tone));
                out.add(new Line(id(r), "", c, name(r) + ": " + ApiLook.verdict(g, r) + dot(ApiLook.why(g, r, crawled)), tone));
                continue;
            }
            c.add(Cell.dot(ApiLook.verdict(g, r), tone, ""));
            c.add(Cell.status(r.status(), tone));
            c.add(Cell.length(r.length()));
            c.add(r.elapsedMs() == null || r.elapsedMs() <= 0 ? Cell.of("") : Cell.number(r.elapsedMs() + " ms", r.elapsedMs()));
            c.add(r.sentCount() == 0 ? Cell.of("") : new Cell(String.valueOf(r.sentCount()), null, GroupTable.Look.NUMBER, "", r.sentCount(),
                    Text.blank(r.sentNote()) ? null : r.sentNote()));
            String why = ApiLook.why(g, r, crawled);
            boolean look = Audit.level(g, r) == AuditLevel.WARN || ApiLook.broken(r);
            c.add(new Cell(why, look ? null : t -> t.neutral, GroupTable.Look.PLAIN, "", null));
            out.add(new Line(id(r), "", c, null, tone));
        }
        roles.show(out);
    }

    private static String dot(String why) {
        return why.isEmpty() ? "" : ". " + why;
    }

    private static Function<Theme, Theme.Token> tone(ApiGroup g, RoleResult r) {
        if (r.original()) {
            return t -> t.accent;
        }
        Integer st = r.status();
        if (Audit.level(g, r) == AuditLevel.WARN || ApiLook.broken(r)) {
            return t -> t.danger;
        }
        return st == null ? t -> t.neutral : st >= 200 && st < 300 ? t -> t.success : st == 401 || st == 403 ? t -> t.slate : st < 400 ? t -> t.info : t -> t.warning;
    }

    /** From the top down. */
    List<RoleResult> pickedRoles() {
        return roles.pickedIds().stream().map(lines::get).filter(java.util.Objects::nonNull).toList();
    }

    /** The one that leads among the picked ones, null = none is picked. */
    RoleResult role() {
        return lines.get(Text.nz(roles.current()));
    }

    /** Shows this role; it stays picked. */
    void pick(RoleResult r) {
        if (r != null && lines.containsKey(id(r))) {
            roles.pick(id(r));
        }
    }

    private void picked() {
        if (ui == null || beside == null) {
            return;
        }
        if (api != null && held == null && (view == View.MESSAGES || view == View.DIFF)) {
            RoleResult r = role();
            if (r == null || view == View.DIFF && r.original()) {
                RoleResult u = usual();
                shown = u;
                if (u != r) {
                    roles.pick(id(u));
                }
                r = u;
            }
            shown = r;
            if (view == View.DIFF) {
                compare(r);
            } else {
                messages(r);
            }
        }
        sendWords();
    }

    /** The role one wants to see first: the crawl itself; to compare, the first one that has got something else than it. */
    private RoleResult usual() {
        if (shown != null && api.entries().contains(shown) && (view != View.DIFF || !shown.original())) {
            return shown;
        }
        if (view == View.DIFF) {
            for (AuditLevel l : new AuditLevel[] {AuditLevel.WARN, null}) {
                for (RoleResult r : api.results()) {
                    if (r.status() != null && (l == null || Audit.level(api, r) == l)) {
                        return r;
                    }
                }
            }
        }
        return api.origResult();
    }

    // ------------------------------------------------------------------ the messages
    private void messages(RoleResult r) {
        if (held != null) {
            return;
        }
        ApiGroup g = api;
        List<Object> now = signs(g, r, r.customRequest(), r.sentRequest(), r.original() ? g.origRequest() : null, r.responseBlob() == null,
                r.responseBlob() == null ? engine.rulesNow(r) : r.rules());
        boolean typed = !asked.isEmpty() && asked.get(0) == g && asked.get(1) == r && req.edited() != null;
        if (!same(now, asked) && !typed) {
            asked = now;
            written = true;
            req.show(g.service(), engine.editedRequestOf(g, r));
        }
        now = signs(g, r, r.responseBlob(), r.original() ? g.origResponse() : null, r.status(), r.at());
        if (!same(now, answered)) {
            answered = now;
            resp.show(g.service(), engine.responseOf(g, r));
        }
        pair.about(g, r);
    }

    private static List<Object> signs(Object... of) {
        return java.util.Arrays.asList(of);
    }

    /** The same things, not only equal ones: asking a message for its bytes would read a file. */
    private static boolean same(List<Object> a, List<Object> b) {
        if (a.size() != b.size()) {
            return false;
        }
        for (int i = 0; i < a.size(); i++) {
            Object x = a.get(i), y = b.get(i);
            if (x != y && !(x instanceof Number && x.equals(y)) && !(x instanceof Boolean && x.equals(y))) {
                return false;
            }
        }
        return true;
    }

    private void compare(RoleResult r) {
        ApiGroup g = api;
        List<Object> now = signs(g, r, r.customRequest(), r.sentRequest(), r.responseBlob(), g.origRequest(), g.origResponse(), r.status());
        if (same(now, compared)) {
            return;
        }
        compared = now;
        RoleResult o = g.origResult();
        diff.right(name(r));
        boolean none = r.original() || r.status() == null;
        diff.show(g.exchange(), words(g, o), none ? null : new Exchange(g.service(), g.method(), g.path(),
                r.sentRequest() != null ? r.sentRequest() : Blob.of(engine.shownRequestOf(g, r)), r.responseBlob(), r.status(), r.length(), r.at(), r.roleName()),
                r.original() ? "chưa có vai trò nào được gửi để so" : r.status() == null ? "chưa gửi nên chưa có gì để so" : words(g, r));
    }

    private static String words(ApiGroup g, RoleResult r) {
        return ApiLook.verdict(g, r) + (r.status() == null ? "" : ", " + r.status()) + (r.length() == null ? "" : ", " + r.length() + " byte");
    }

    private byte[] typed() {
        byte[] b = req.edited();
        return b == null || b.length == 0 ? null : RawHttp.wire(b);
    }

    /** Something in the request is not sent or saved yet. */
    boolean typing() {
        return req.edited() != null;
    }

    private void keep() {
        byte[] wire = typed();
        if (wire == null) {
            ui.flash("Request chưa sửa gì");
            return;
        }
        engine.setCustomRequest(api, shown, wire);
        req.show(api.service(), wire);
        changed();
        ui.flash("Đã giữ request vừa sửa của " + name(shown) + ", " + Text.apiLabel(api.gid()) + ". Chưa gửi");
    }

    /** The request of the role on screen is what it was at first. */
    void restore() {
        ApiGroup g = api;
        RoleResult r = shown != null ? shown : role();
        if (g == null || r == null) {
            ui.flash("Chọn một vai trò trước");
            return;
        }
        if (r.original() && g.originalEdited()) {
            if (!ui.confirmDialog("Khôi phục request lúc bắt cho " + Text.apiLabel(g.gid()) + "?\nBản đã sửa của tài khoản crawl sẽ bị thay bằng bản lúc bắt.")) {
                return;
            }
            engine.restoreCapturedRequest(g);
        } else {
            engine.setCustomRequest(g, r, null);
        }
        asked = List.of();
        changed();
        ui.flash("Đã dùng lại request ban đầu của " + name(r) + ", " + Text.apiLabel(g.gid()));
    }

    private void pretty() {
        byte[] now = req.edited() != null ? req.edited() : held != null ? held.payload() : api == null || shown == null ? null : engine.editedRequestOf(api, shown);
        byte[] out = RawHttp.pretty(now);
        if (out == null) {
            ui.flash("Request này không có body JSON");
            return;
        }
        req.put(held != null ? held.service() : api.service(), RawHttp.wire(out));
    }

    // ------------------------------------------------------------------ sending
    private List<RoleResult> toSend() {
        if (view == View.MESSAGES || view == View.DIFF) {
            return shown == null ? List.of() : pickedRoles().size() > 1 ? pickedRoles() : List.of(shown);
        }
        return view == View.ROLES ? pickedRoles() : List.of();
    }

    private void sendWords() {
        List<RoleResult> rs = toSend();
        send.setText(rs.isEmpty() ? "Gửi lại mọi vai trò" : rs.size() > 1 ? "Gửi lại " + rs.size() + " vai trò"
                : rs.get(0).original() ? "Gửi lại request gốc" : "Gửi lại bằng " + Text.cut(rs.get(0).roleName(), 24));
        bar.row.revalidate();
        send.setToolTipText(rs.isEmpty() ? "Gửi API này tới site bằng mọi vai trò đang bật" : rs.size() == 1 && view == View.MESSAGES
                ? "Gửi request đang hiện ở khung Request tới site, gồm cả phần vừa sửa" : "Gửi API này tới site bằng các vai trò đang chọn");
    }

    private void send() {
        ApiGroup g = api;
        List<RoleResult> rs = toSend();
        if (rs.isEmpty()) {
            ui.send(List.of(g));
            return;
        }
        byte[] edited = view == View.MESSAGES && rs.size() == 1 ? req.edited() : null;
        boolean typed = edited != null && edited.length > 0;
        SiteSend.ask(ui, SiteSend.Plan.of(g, rs).note(typed ? "Gửi request vừa sửa" : ""), p -> {
            if (typed) {
                engine.setCustomRequest(g, p.rows().get(g).get(0), edited);
                if (api == g) {
                    req.show(g.service(), edited);
                }
            }
            p.rows().forEach(engine::replay);
        });
    }

    // ------------------------------------------------------------------ a request that is held at the Proxy
    void held(PendingRequest pr) {
        if (pr == null && held == null) {
            return;
        }
        keepHeld();
        held = pr;
        asked = List.of();
        answered = List.of();
        if (pr != null) {
            heldBar.show(pr);
            written = true;
            req.show(pr.service(), pr.originalRequest());
            if (pr.draft() != null) {
                req.put(pr.service(), pr.draft());
            }
            resp.show(pr.service(), TreeTab.heldPreviewBytes(pr));
            pair.say("đang giữ, sửa ở đây được rồi bấm Gửi tới site", null, "Chưa gửi tới site");
        }
        arrange();
        ui.api.heldShown(pr);
    }

    private void resolve(ResolutionKind kind) {
        PendingRequest pr = held;
        if (pr == null) {
            return;
        }
        if (!HeldSend.go(ui, List.of(pr), kind, this::keepHeld).stopped()) {
            held(null);
        }
    }

    /** What was typed into a held request stays with it, whatever is looked at next. */
    void keepHeld() {
        byte[] b = held == null ? null : req.edited();
        if (b != null) {
            held.draft(b);
        }
    }

    // ------------------------------------------------------------------ for tests
}
