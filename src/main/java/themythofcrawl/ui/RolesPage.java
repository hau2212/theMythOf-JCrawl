package themythofcrawl.ui;

import java.awt.BorderLayout;
import java.awt.Component;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.awt.GridBagLayout;
import java.awt.event.HierarchyEvent;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.nio.charset.StandardCharsets;
import java.text.SimpleDateFormat;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Date;
import java.util.Deque;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;
import java.util.function.UnaryOperator;

import javax.swing.BorderFactory;
import javax.swing.JButton;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.SwingUtilities;
import javax.swing.Timer;

import themythofcrawl.app.Engine;
import themythofcrawl.core.HttpBytes;
import themythofcrawl.core.LoginLook;
import themythofcrawl.core.LoginPaste;
import themythofcrawl.core.Text;
import themythofcrawl.model.ApiGroup;
import themythofcrawl.model.Blob;
import themythofcrawl.model.HeaderRule;
import themythofcrawl.model.Role;
import themythofcrawl.model.RoleScopes;
import themythofcrawl.model.Roles;
import themythofcrawl.model.RuleMode;
import themythofcrawl.ui.GroupTable.Cell;
import themythofcrawl.ui.GroupTable.Column;
import themythofcrawl.ui.GroupTable.Line;
import themythofcrawl.ui.kit.BarButton;
import themythofcrawl.ui.kit.EmptyState;
import themythofcrawl.ui.kit.LinkButton;
import themythofcrawl.ui.kit.OneRow;
import themythofcrawl.ui.kit.ThemedTable;
import themythofcrawl.ui.theme.Theme;

/**
 * V_16.21 Phân quyền > Vai trò: the accounts every API is sent again with, what each logs in with and how long that still lasts. The one that
 * is picked is changed beside the table; everything is kept at once and can be taken back. EDT.
 */
final class RolesPage {
    private static final String KEY = "tmoc.roles.", CRAWL = "\u0000crawl";
    private static final int STEPS = 50;

    final JPanel panel = new JPanel(new BorderLayout());
    final GroupTable table = new GroupTable("Vai trò", this::picked);
    final RoleForm form;
    final EmptyState empty = new EmptyState(t -> Icons.role(t.muted, 28), " ", " ");
    final JButton emptyMain = Ui.solidPrimary("Thêm vai trò...", null, () -> addRole());
    final JButton emptyMore = Ui.secondaryBtn("Nạp 10 vai trò mẫu", null, () -> template());
    final BarButton check = new BarButton("Kiểm tra phiên...").glyph(Icons::refresh);
    final BarButton plus = new BarButton("Thêm vai trò...").glyph(Icons::plus).look(BarButton.Look.SOLID, t -> t.accent);
    final BarButton more = new BarButton("Thao tác");
    final javax.swing.JLabel count = Ui.bold(" ");
    final javax.swing.JLabel saved = Ui.muted("");
    final LinkButton over = new LinkButton("", t -> t.danger, () -> openExpired());
    final LinkButton back = new LinkButton("Hoàn tác", () -> undo());

    private final OneRow foot = new OneRow(Theme.CONTROL + 6);
    private final MainPanel ui;
    private final Engine engine;
    private final java.awt.CardLayout cards = new java.awt.CardLayout();
    private final JPanel side = new JPanel(cards);
    private final Timer clock = new Timer(20_000, e -> Ui.runSafe(this.panel, this::reload));
    /** What the site answered when a role was tried last, and with which login that was. */
    private final Map<String, Tried> tried = new HashMap<>();
    private final Deque<Step> steps = new ArrayDeque<>();
    private String shownId = "";
    /** What the captured requests log in with, and the name of their tenant header; read in the background. */
    private Set<String> crawls = Set.of();
    private String tenantName = "X-Tenant-ID";
    private int readAt = -1;
    private boolean reading;
    private boolean filling, keeping;
    private String aside;

    record Tried(Engine.ProbeResult result, List<HeaderRule> rules, long at) {
    }

    /** One change, as the list was before and after it; {@code from}, {@code to}: a role got another name in it;
     *  {@code aside}: where the results of a deleted role of that name went. */
    private record Step(String what, List<Role> before, List<Role> after, Role crawlBefore, Role crawlAfter, String from, String to, String aside) {
    }

    RolesPage(MainPanel ui) {
        this.ui = ui;
        this.engine = ui.engine;
        form = new RoleForm(new RoleForm.Does() {
            @Override
            public String name(String to) {
                return rename(form.shown().role().name(), to);
            }

            @Override
            public Role now(RoleForm.Shown of) {
                int i = of.crawl() ? -1 : place(of);
                return of.crawl() ? engine.originalProfile() : i < 0 ? null : engine.roles().get(i);
            }

            @Override
            public void tier(Role.Tier t) {
                set(form.shown(), r -> r.withTier(t), "Đã đổi nhóm quyền của " + form.shown().role().name());
            }

            @Override
            public void rules(List<HeaderRule> now, String what) {
                setRules(form.shown(), now, what);
            }

            @Override
            public void paste() {
                RoleDialogs.paste(ui, RolesPage.this, form.shown());
            }

            @Override
            public void take() {
                RoleDialogs.take(ui, RolesPage.this, form.shown());
            }

            @Override
            public void check() {
                RoleCheck.open(ui, RolesPage.this, form.shown().crawl() ? null : List.of(form.shown().role().name()));
            }

            @Override
            public void applyBefore() {
                applyCrawl();
            }

            @Override
            public void token() {
                RoleDialogs.token(ui, form.shown().role());
            }

            @Override
            public ClusterMenu menu() {
                return roleMenu();
            }
        });
        table.free();
        table.columns(List.of(new Column("Số", 46, 40, 60), new Column("Bật", 56, 50, 66), new Column("Vai trò", 230, 110, 0), new Column("Đăng nhập bằng", 230, 100, 0),
                new Column("Phiên", 124, 96, 150)));
        JScrollPane s = MainPanel.scroll(table.table);
        s.setBorder(BorderFactory.createEmptyBorder());
        s.setMinimumSize(new Dimension(0, 0));
        JPanel box = new JPanel(new GridBagLayout());
        box.setOpaque(false);
        JPanel stack = new JPanel(new BorderLayout(0, Theme.SPACE_2));
        stack.setOpaque(false);
        stack.add(empty, BorderLayout.CENTER);
        for (JButton b : List.of(emptyMain, emptyMore)) {
            b.putClientProperty(Reachable.NOT_LISTED, Boolean.TRUE);
        }
        JPanel cta = Ui.flow(FlowLayout.CENTER, emptyMain, emptyMore);
        cta.setOpaque(false);
        stack.add(cta, BorderLayout.SOUTH);
        box.add(stack);
        side.add(form.panel, "form");
        side.add(box, "empty");
        side.setMinimumSize(new Dimension(Theme.current().scaled(260), 0));
        panel.add(new SideSplit(ui.uiPrefs, KEY, s, side).wide(500, 46).split, BorderLayout.CENTER);
        foot.left(count, over).right(saved, back);
        panel.add(ListPage.framed(foot, t -> t.surfaceAlt), BorderLayout.SOUTH);
        back.setToolTipText("Lấy lại như trước lần sửa vừa rồi (Ctrl+Z)");
        bars();
        mouse();
        keys();
        panel.addHierarchyListener(e -> {
            if ((e.getChangeFlags() & HierarchyEvent.SHOWING_CHANGED) != 0) {
                if (panel.isShowing()) {
                    reload();
                    clock.start();
                } else {
                    clock.stop();
                }
            }
        });
        reload();
    }

    private void bars() {
        check.setToolTipText("Gửi một request bằng từng vai trò để xem token, cookie còn dùng được không");
        check.addActionListener(Ui.safe(e -> RoleCheck.open(ui, this, null)));
        plus.setToolTipText("Thêm một tài khoản để thử quyền");
        plus.addActionListener(Ui.safe(e -> addRole()));
        more.setToolTipText("Việc với cả danh sách vai trò");
        more.opens(() -> pageMenu().menu());
    }

    /** What stands at the right of the page row while this page is open. */
    Component[] tools() {
        return new Component[] {more, check, plus};
    }

    ThemedTable roleTable() {
        return table.table;
    }

    // ------------------------------------------------------------------ what is shown
    static Function<Theme, Theme.Token> tone(Role.Tier t) {
        return switch (t) {
            case ADMIN -> x -> x.danger;
            case MANAGER -> x -> x.orange;
            case STAFF -> x -> x.info;
            case USER -> x -> x.teal;
            case GUEST -> x -> x.slate;
            case CUSTOM -> x -> x.neutral;
        };
    }

    static Function<Theme, Theme.Token> tone(LoginLook.State s) {
        return switch (s) {
            case GOOD -> t -> t.success;
            case SOON, SAMPLE -> t -> t.warning;
            case OVER -> t -> t.danger;
            case UNKNOWN, NONE -> t -> t.neutral;
        };
    }

    /** The lines are known by the name of the role; two of the same name (an old file) are told apart by their place among them. */
    private static List<String> ids(List<Role> all) {
        Set<String> had = new HashSet<>();
        List<String> out = new ArrayList<>();
        for (Role r : all) {
            String id = r.name();
            for (int n = 2; !had.add(id); n++) {
                id = r.name() + "\u0000" + n;
            }
            out.add(id);
        }
        return out;
    }

    /** Whether the crawl account sends something else than it was captured with. */
    private boolean crawlOn() {
        Role c = engine.originalProfile();
        return c.enabled() && !c.rules().isEmpty();
    }

    /** What the last try of this login said; null = it was not tried since it was changed. */
    private Tried tried(Role r) {
        Tried x = tried.get(r.name());
        return x != null && x.rules.equals(r.rules()) ? x : null;
    }

    /** In words: "200 lúc 04:06"; empty = not tried. */
    private String triedWords(Role r) {
        Tried x = tried(r);
        return x == null ? "" : RoleDialogs.said(x.result) + " lúc " + new SimpleDateFormat("HH:mm").format(new Date(x.at));
    }

    /** The site no longer takes this login. That it could not be reached says nothing about it. */
    static boolean gone(Engine.ProbeResult r) {
        return r.error() == null && r.status() != null && (r.status() == 401 || r.status() == 403);
    }

    private static Function<Theme, Theme.Token> tone(Tried x) {
        return x == null ? t -> t.neutral : x.result.alive() ? t -> t.success : gone(x.result) ? t -> t.danger : t -> t.warning;
    }

    /** The chip "Phiên" of a role; its text is empty when there is no login to speak of. */
    Cell session(Role r) {
        LoginLook.Session s = LoginLook.session(r.rules(), System.currentTimeMillis());
        Tried x = tried(r);
        if (x != null && s.state() != LoginLook.State.OVER && (gone(x.result) || x.result.alive() && s.state() == LoginLook.State.UNKNOWN)) {
            return Cell.chip(x.result.alive() ? "Dùng được" : RoleDialogs.brief(x.result), tone(x), triedWords(r)).by(x.result.alive() ? 5L : 1L);
        }
        if (s.state() == LoginLook.State.NONE) {
            return Cell.of("").by(9L);
        }
        String tip = s.untilMs() > 0 ? (s.state() == LoginLook.State.OVER ? "Hết lúc " : "Dùng được đến ") + LoginForm.when(s.untilMs()) : s.state() == LoginLook.State.SAMPLE
                ? "Giá trị mẫu, thay bằng token thật của vai trò này" : "Không đọc được hạn. Bấm Kiểm tra phiên để thử với site";
        return Cell.chip(s.words(), tone(s.state()), tip).by(switch (s.state()) {
            case OVER -> 0L;
            case SAMPLE -> 2L;
            case SOON -> 3L;
            case GOOD -> 4L;
            default -> 5L;
        });
    }

    void reload() {
        List<Role> all = engine.roles().all();
        Role c = engine.originalProfile();
        List<Line> lines = new ArrayList<>();
        boolean on = crawlOn();
        lines.add(new Line(CRAWL, "", List.of(Cell.mono("00").by(0L), c.rules().isEmpty() ? new Cell("", null, GroupTable.Look.PLAIN, "", 2) : Cell.flip(c.enabled(), "Bấm để bật hoặc tắt"),
                Cell.bold(Role.ORIGINAL_LABEL, "dùng để so sánh"), Cell.in(on ? LoginLook.with(c.rules()).isEmpty() ? c.rules().size() + " header" : LoginLook.with(c.rules()) : "Giữ nguyên request lúc bắt", t -> t.neutral),
                on ? session(c) : Cell.of("").by(9L)), null, t -> t.slate));
        List<String> ids = ids(all);
        for (int i = 0; i < all.size(); i++) {
            Role r = all.get(i);
            String with = LoginLook.with(r.rules());
            lines.add(new Line(ids.get(i), "", List.of(Cell.mono(String.format("%02d", i + 1)).by((long) i + 1), Cell.flip(r.enabled(), "Bấm để bật hoặc tắt"),
                    Cell.bold(r.name(), RoleForm.word(r.tier())), r.rules().isEmpty() ? Cell.in("Chưa có, gửi như tài khoản crawl", t -> r.enabled() ? t.warning : t.neutral)
                            : Cell.of(with.isEmpty() ? "Chỉ đổi " + String.join(", ", r.rules().stream().map(HeaderRule::name).toList()) : with), session(r)), null, tone(r.tier())));
        }
        table.grey(id -> {
            int i = ids.indexOf(id);
            return i >= 0 && i < all.size() && !all.get(i).enabled();
        });
        filling = true;
        try {
            table.show(lines);
        } finally {
            filling = false;
        }
        long live = all.stream().filter(Role::enabled).count();
        int bad = expiredEnabledRoles().size();
        count.setText(all.isEmpty() ? "Chưa có vai trò nào" : all.size() + " vai trò, " + live + " đang bật");
        over.setText(bad + " phiên không dùng được");
        foot.want(over, bad > 0);
        foot.want(back, !steps.isEmpty());
        picked();
        look();
    }

    void refreshIfVisible() {
        if (ui.isShowing(panel)) {
            reload();
        }
    }

    /** What the crawl account logs in with, read from the newest requests; done again when there are others. */
    private void look() {
        if (!reading && engine.groups().size() != readAt && panel.isShowing()) {
            read();
        }
    }

    void read() {
        int n = engine.groups().size();
        reading = true;
        List<ApiGroup> l = engine.groups();
        List<ApiGroup> of = List.copyOf(l.subList(Math.max(0, l.size() - 40), l.size()));
        ui.background("list-roles", () -> logins(of), got -> {
            reading = false;
            readAt = n;
            crawls = got.logins();
            tenantName = got.tenant() == null ? "X-Tenant-ID" : got.tenant();
            picked();
        });
    }

    record Logins(Set<String> logins, String tenant) {
    }

    static Logins logins(List<ApiGroup> of) {
        Set<String> out = new LinkedHashSet<>();
        String tenant = null;
        for (ApiGroup g : of) {
            byte[] b = g.bare() ? null : Blob.bytesOf(g.origRequest());
            if (b == null) {
                continue;
            }
            int end = HttpBytes.bodyOffset(b);
            String head = new String(b, 0, end > 0 ? end : Math.min(b.length, 65536), StandardCharsets.ISO_8859_1);
            out.addAll(LoginLook.carried(head));
            for (String line : head.split("\r?\n")) {
                int c = line.indexOf(':');
                if (tenant == null && c > 0 && line.substring(0, c).toLowerCase(java.util.Locale.ROOT).contains("tenant")) {
                    tenant = line.substring(0, c).trim();
                }
            }
        }
        return new Logins(out, tenant);
    }

    // ------------------------------------------------------------------ what is picked
    /** -1 = the crawl account, -2 = none. */
    private int index(String id) {
        return id == null ? -2 : id.equals(CRAWL) ? -1 : Math.max(-2, ids(engine.roles().all()).indexOf(id) < 0 ? -2 : ids(engine.roles().all()).indexOf(id));
    }

    private void picked() {
        if (form == null || filling || keeping) {
            return;                                                    // the table tells while the page is being built
        }
        String id = table.current();
        int i = index(id);
        List<String> ids = table.pickedIds();
        if (ids.size() > 1) {
            keep();
            shownId = "";
            empty.setMessage(ids.size() + " vai trò đang chọn", "Bấm chuột phải để bật, tắt hoặc xóa cùng lúc.");
            emptyMain.setVisible(false);
            emptyMore.setVisible(false);
            cards.show(side, "empty");
            return;
        }
        if (i == -2) {
            keep();
            shownId = "";
            boolean none = engine.roles().count() == 0;
            empty.setMessage(none ? "Chưa có vai trò nào" : "Chọn một vai trò", none ? "Mỗi vai trò là một tài khoản. API bắt được sẽ gửi lại bằng từng vai trò để xem ai gọi được gì."
                    : "Bấm vào một dòng để xem và sửa.");
            emptyMain.setVisible(none);
            emptyMore.setVisible(none);
            cards.show(side, "empty");
            return;
        }
        if (!id.equals(shownId)) {
            keep();
            i = index(id);
        }
        shownId = id;
        form.show(shown(i));
        cards.show(side, "form");
    }

    /** What is typed for the role that was shown is not lost when another one is picked. */
    private void keep() {
        if (shownId.isEmpty() || form.shown() == null) {
            return;
        }
        keeping = true;
        try {
            form.keep();
        } finally {
            keeping = false;
            shownId = "";
        }
        String left = form.unkept();
        if (!left.isEmpty()) {
            ui.flash(left);
        }
    }

    private RoleForm.Shown shown(int i) {
        boolean crawl = i < 0;
        Role r = crawl ? engine.originalProfile() : engine.roles().get(i);
        int before = 0;
        if (crawl) {
            List<HeaderRule> now = crawlOn() ? r.rules() : List.of();
            before = (int) engine.groups().stream().filter(g -> !g.origResult().rules().equals(now)).count();
        }
        return new RoleForm.Shown(r, i + 1, crawl, LoginLook.session(r.rules(), System.currentTimeMillis()), triedWords(r), tone(tried(r)), crawl ? List.of() : LoginLook.left(crawls, r.rules()),
                tenantName, before);
    }

    void selectOriginal() {
        table.pick(CRAWL);
    }

    void selectRole(int i) {
        List<String> ids = ids(engine.roles().all());
        if (i >= 0 && i < ids.size()) {
            if (!table.pick(ids.get(i))) {
                reload();
                table.pick(ids.get(i));
            }
        }
    }

    private void select(String name) {
        List<Role> all = engine.roles().all();
        for (int i = 0; i < all.size(); i++) {
            if (all.get(i).name().equals(name)) {
                selectRole(i);
                return;
            }
        }
    }

    /** The roles that are picked, without the crawl account. */
    List<Role> pickedRoles() {
        List<Role> all = engine.roles().all();
        List<String> ids = ids(all);
        return table.pickedIds().stream().map(ids::indexOf).filter(i -> i >= 0).map(all::get).toList();
    }

    private boolean crawlPicked() {
        return table.pickedIds().contains(CRAWL);
    }

    // ------------------------------------------------------------------ sessions
    /** The enabled roles whose login no longer works: the token says so, or the site did. Names only. */
    List<String> expiredEnabledRoles() {
        long now = System.currentTimeMillis();
        return engine.roles().all().stream().filter(Role::enabled)
                .filter(r -> LoginLook.session(r.rules(), now).state() == LoginLook.State.OVER || tried(r) != null && gone(tried(r).result)).map(Role::name).toList();
    }

    /** Opens this page on the first role that needs a new login. */
    void openExpired() {
        ui.selectTab(panel);
        List<String> l = expiredEnabledRoles();
        if (!l.isEmpty()) {
            select(l.get(0));
        }
    }

    /** What the site answered to this login. */
    void tried(Role with, Engine.ProbeResult r) {
        tried.put(with.name(), new Tried(r, with.rules(), System.currentTimeMillis()));
        reload();
    }

    // ------------------------------------------------------------------ every change goes through here
    private void kept(String what, List<Role> before, Role crawlBefore, String from, String to, boolean say) {
        List<Role> after = engine.roles().all();
        steps.push(new Step(what, before, after, crawlBefore, engine.originalProfile(), from, to, aside));
        aside = null;
        while (steps.size() > STEPS) {
            steps.removeLast();
        }
        saved.setText("Đã lưu " + new SimpleDateFormat("HH:mm").format(new Date()));
        engine.log("Vai trò: " + what + ".", null);
        reload();
        ui.tick(true);
        if (say) {
            ui.toastPane.showUndoToast(what, "Hoàn tác", backTo(steps.peek()));
        }
    }

    /** {@code say}: with a message that can take it back; what is typed in the form only changes the line at the bottom. */
    boolean change(String what, UnaryOperator<List<Role>> how, boolean say) {
        List<Role> before = engine.roles().all(), after = how.apply(new ArrayList<>(before));
        if (after.equals(before)) {
            return false;
        }
        engine.roles().setAll(after);
        engine.saveRoles();
        kept(what, before, engine.originalProfile(), null, null, say);
        return true;
    }

    /** The place of the role the form shows, also when the list was changed meanwhile; -1 = it is gone. */
    private int place(RoleForm.Shown s) {
        List<Role> all = engine.roles().all();
        if (s.at() >= 1 && s.at() <= all.size() && all.get(s.at() - 1).name().equals(s.role().name())) {
            return s.at() - 1;
        }
        for (int i = 0; i < all.size(); i++) {
            if (all.get(i).name().equals(s.role().name())) {
                return i;
            }
        }
        return -1;
    }

    boolean set(RoleForm.Shown of, UnaryOperator<Role> how, String what) {
        int i = place(of);
        return i >= 0 && change(what, l -> {
            l.set(i, how.apply(l.get(i)));
            return l;
        }, false);
    }

    /** Other lines for a role or for the crawl account; one that gets its first line is switched on, else it would do nothing. */
    boolean setRules(RoleForm.Shown of, List<HeaderRule> now, String what) {
        if (!of.crawl()) {
            return set(of, r -> r.withRules(now), what + " của " + of.role().name());
        }
        Role was = engine.originalProfile();
        if (was.rules().equals(now)) {
            return false;
        }
        engine.saveOriginalProfile(was.withRules(now).withEnabled(was.enabled() && !now.isEmpty() || was.rules().isEmpty()));
        kept(what + " của tài khoản crawl", engine.roles().all(), was, null, null, false);
        return true;
    }

    /** Null = it is called that now. */
    String rename(String from, String to) {
        String bad = engine.wrongRoleName(to, from);
        if (bad != null) {
            return bad;
        }
        List<Role> before = engine.roles().all();
        String name = to.trim();
        if (from.equals(name)) {
            return null;
        }
        if (before.stream().filter(r -> r.name().equals(from)).count() > 1) {
            return set(form.shown(), r -> r.withName(name), "Đã đổi tên một vai trò " + from + " thành " + name) ? again(name) : "Chưa đổi được tên.";      // the results stay with the other one
        }
        aside = engine.setRoleAside(name);
        if (!engine.renameRole(from, name)) {
            aside = null;
            return "Chưa đổi được tên.";
        }
        Tried x = tried.remove(from);
        if (x != null) {
            tried.put(name, x);
        }
        boolean here = from.equals(table.current());
        boolean was = keeping;
        keeping = true;                                                // the name in the field is the new one already
        try {
            kept("Đã đổi tên " + from + " thành " + name, before, engine.originalProfile(), from, name, false);
        } finally {
            keeping = was;
        }
        ui.crawlRoles.forEach(CrawlRoleButton::sync);
        return here ? again(name) : null;
    }

    /** The role that was picked has another name now and stays picked. */
    private String again(String name) {
        shownId = "";
        select(name);
        return null;
    }

    boolean undo() {
        if (form.back()) {
            return true;                                               // first what is typed and not kept yet
        }
        return undoStep();
    }

    /** What the button of a message does: only that one change, not one that was made after it. */
    private Runnable backTo(Step of) {
        return () -> {
            if (steps.peek() == of) {
                undoStep();
            } else {
                ui.flash("Đã sửa tiếp sau đó. Bấm Hoàn tác ở cuối trang để lùi từng bước");
            }
        };
    }

    private boolean undoStep() {
        Step s = steps.peek();
        if (s == null) {
            ui.flash("Không còn gì để hoàn tác");
            return false;
        }
        if (!engine.roles().all().equals(s.after) || !engine.originalProfile().equals(s.crawlAfter)) {
            steps.clear();
            foot.want(back, false);
            ui.flash("Danh sách vai trò vừa được đổi ở chỗ khác nên không hoàn tác được nữa");
            return false;
        }
        steps.pop();
        String at = table.current();
        if (s.from != null) {
            engine.renameRole(s.to, s.from);
            if (s.aside != null) {
                engine.renameLeftRole(s.aside, s.to);
            }
            Tried x = tried.remove(s.to);
            if (x != null) {
                tried.put(s.from, x);
            }
            at = s.to.equals(at) ? s.from : at;
            shownId = "";
            ui.crawlRoles.forEach(CrawlRoleButton::sync);
        }
        engine.roles().setAll(s.before);
        engine.saveRoles();
        if (!engine.originalProfile().equals(s.crawlBefore)) {
            engine.saveOriginalProfile(s.crawlBefore);
        }
        engine.log("Vai trò: hoàn tác " + s.what + ".", null);
        reload();
        if (at != null && !at.equals(table.current())) {
            table.pick(at);
        }
        saved.setText("Đã hoàn tác");
        ui.tick(true);
        return true;
    }

    // ------------------------------------------------------------------ what can be done
    /** A role that is on is also put beside the APIs that were captured before it: offered, for it adds lines to all of them. */
    private void offer(List<String> names, String what) {
        long n = engine.groups().stream().filter(g -> names.stream().anyMatch(x -> g.results().stream().noneMatch(r -> x.equals(r.roleKey())))).count();
        if (n == 0) {
            ui.toastPane.showUndoToast(what, "Hoàn tác", backTo(steps.peek()));
        } else {
            ui.toastPane.showUndoToast(what + ". " + n + " API đã bắt chưa có " + (names.size() == 1 ? "vai trò này" : "các vai trò này"), "Hoàn tác", backTo(steps.peek()),
                    "Thêm vào " + n + " API đó", () -> addToCaptured(names));
        }
    }

    void addToCaptured(List<String> names) {
        ui.background("list-roles-add", () -> engine.applyRoleScope(names, true, RoleScopes.Scope.GLOBAL, List.of(), true),
                n -> ui.flash("Đã thêm " + (names.size() == 1 ? names.get(0) : names.size() + " vai trò") + " vào " + n + " API đã bắt, chưa gửi gì"));
    }

    void flip(List<Role> of, boolean on) {
        Set<String> names = new LinkedHashSet<>(of.stream().map(Role::name).toList());
        String what = (on ? "Đã bật " : "Đã tắt ") + (names.size() == 1 ? names.iterator().next() : names.size() + " vai trò");
        if (change(what, l -> {
            l.replaceAll(r -> names.contains(r.name()) ? r.withEnabled(on) : r);
            return l;
        }, false)) {
            if (on) {
                offer(List.copyOf(names), what);
            } else {
                ui.toastPane.showUndoToast(what + ", API bắt từ giờ không có vai trò này", "Hoàn tác", backTo(steps.peek()));
            }
        }
    }

    void flipCrawl() {
        Role was = engine.originalProfile();
        if (was.rules().isEmpty()) {
            ui.flash("Tài khoản crawl chưa có dòng nào để bật hoặc tắt, request gửi đúng như lúc bắt");
            return;
        }
        engine.saveOriginalProfile(was.withEnabled(!was.enabled()));
        kept(was.enabled() ? "Tài khoản crawl gửi lại đúng như lúc bắt" : "Đã bật các dòng của tài khoản crawl", engine.roles().all(), was, null, null, true);
    }

    private void applyCrawl() {
        ui.background("list-roles-crawl", engine::applyOriginalProfileToAll, n -> {
            reload();
            ui.flash("Đã áp cho " + n + " API đã bắt, chưa gửi gì");
        });
    }

    /** {@code also}: the APIs that were captured before get it too. */
    void addRole(Role r, boolean also) {
        if (change("Đã thêm " + r.name(), l -> {
            l.add(r);
            return l;
        }, false)) {
            select(r.name());
            if (also) {
                addToCaptured(List.of(r.name()));
            } else {
                offer(List.of(r.name()), "Đã thêm " + r.name());
            }
        }
    }

    private void addRole() {
        RoleDialogs.add(ui, this);
    }

    /** A name like this one that no role has. */
    String freeName(String like) {
        for (int n = 2; ; n++) {
            if (engine.wrongRoleName(like + "_" + n, null) == null) {
                return like + "_" + n;
            }
        }
    }

    void copyPicked() {
        Role of = pickedRoles().isEmpty() ? crawlPicked() ? engine.originalProfile().withName(Role.ORIGINAL_LABEL).withEnabled(true) : null : pickedRoles().get(0);
        if (of == null) {
            return;
        }
        Role copy = of.withName(freeName(of.name()));
        int at = place(form.shown());
        if (change("Đã nhân bản " + of.name(), l -> {
            l.add(at < 0 ? l.size() : at + 1, copy);
            return l;
        }, true)) {
            select(copy.name());
        }
    }

    void removePicked() {
        List<Role> of = pickedRoles();
        if (of.isEmpty()) {
            ui.flash(crawlPicked() ? "Không xóa được tài khoản crawl" : "Chọn một vai trò trước");
            return;
        }
        Set<String> ids = new HashSet<>(table.pickedIds());
        change(of.size() == 1 ? "Đã xóa " + of.get(0).name() : "Đã xóa " + of.size() + " vai trò", l -> {
            List<String> all = ids(l);
            List<Role> left = new ArrayList<>();
            for (int i = 0; i < l.size(); i++) {
                if (!ids.contains(all.get(i))) {
                    left.add(l.get(i));
                }
            }
            return left;
        }, true);
    }

    void move(int by) {
        if (table.sorted() >= 0) {
            ui.flash("Bảng đang xếp theo cột. Bấm lại đầu cột để về thứ tự của vai trò rồi hãy đưa lên hoặc xuống");
            return;
        }
        if (pickedRoles().size() != 1) {
            return;
        }
        int at = place(form.shown()), to = at + by;
        if (at < 0 || to < 0 || to >= engine.roles().count()) {
            return;
        }
        change("Đã đưa " + form.shown().role().name() + (by < 0 ? " lên" : " xuống"), l -> {
            java.util.Collections.swap(l, at, to);
            return l;
        }, false);
    }

    /** Sends without any login: what somebody who has none can call. */
    void strip() {
        RoleForm.Shown s = form.shown();
        List<HeaderRule> now = new ArrayList<>(s.role().rules().stream().filter(r -> !(r.mode().cookie() || LoginLook.login(r.name()))).toList());
        List<HeaderRule> off = new ArrayList<>(List.of(new HeaderRule("Authorization", "", RuleMode.REMOVE), new HeaderRule("Cookie", "", RuleMode.REMOVE)));
        crawls.stream().filter(c -> !c.startsWith("cookie ") && !c.equalsIgnoreCase("Authorization")).forEach(c -> off.add(new HeaderRule(c, "", RuleMode.REMOVE)));
        setRules(s, LoginPaste.into(now, off), "Đã bỏ token và cookie");
    }

    void template() {
        List<Role> now = engine.roles().all();
        if (!now.isEmpty() && !ui.confirmDialog("Thay " + now.size() + " vai trò đang có bằng 10 vai trò mẫu?\nBấm Hoàn tác thì lấy lại được, tới khi đóng Burp.")) {
            return;
        }
        if (change("Đã nạp 10 vai trò mẫu", l -> new ArrayList<>(Roles.template()), true)) {
            selectRole(0);
        }
    }

    /** A click on the switch of that row. */
    void toggle(int row) {
        String id = table.ids().get(row);
        int i = index(id);
        if (i == -1) {
            flipCrawl();
        } else if (i >= 0) {
            Role r = engine.roles().get(i);
            flip(List.of(r), !r.enabled());
        }
    }

    private void togglePicked() {
        List<Role> of = pickedRoles();
        if (!of.isEmpty()) {
            flip(of, !of.stream().allMatch(Role::enabled));
        } else if (crawlPicked()) {
            flipCrawl();
        }
    }

    // ------------------------------------------------------------------ mouse, keys, menus
    private void mouse() {
        table.table.addMouseListener(new MouseAdapter() {
            @Override
            public void mousePressed(MouseEvent e) {
                popup(e);
                int r = table.table.rowAtPoint(e.getPoint()), c = table.table.columnAtPoint(e.getPoint());
                if (SwingUtilities.isLeftMouseButton(e) && !e.isPopupTrigger() && !e.isShiftDown() && !e.isControlDown() && r >= 0 && table.table.convertColumnIndexToModel(c) == 1) {
                    Ui.runSafe(table.table, () -> toggle(r));
                }
            }

            @Override
            public void mouseReleased(MouseEvent e) {
                popup(e);
            }

            private void popup(MouseEvent e) {
                int r = table.table.rowAtPoint(e.getPoint());
                if (!e.isPopupTrigger() || r < 0) {
                    return;
                }
                if (!table.table.isRowSelected(r)) {
                    table.table.changeSelection(r, 2, false, false);
                }
                Ui.runSafe(table.table, () -> roleMenu().menu().show(table.table, e.getX(), e.getY()));
            }
        });
        Ui.onDoubleClick(table.table, this::edit);
    }

    private void edit() {
        if (form.shown() != null && !shownId.isEmpty()) {
            (form.shown().crawl() ? form.add : form.name).requestFocusInWindow();
            form.name.selectAll();
        }
    }

    private void keys() {
        Ui.key(table.table, "SPACE", this::togglePicked);
        Ui.key(table.table, "ENTER", this::edit);
        Ui.key(table.table, "F2", this::edit);
        Ui.key(table.table, "DELETE", this::removePicked);
        Ui.key(table.table, "alt UP", () -> move(-1));
        Ui.key(table.table, "alt DOWN", () -> move(1));
        panel.getInputMap(javax.swing.JComponent.WHEN_ANCESTOR_OF_FOCUSED_COMPONENT).put(javax.swing.KeyStroke.getKeyStroke("ctrl Z"), "roles-undo");
        panel.getActionMap().put("roles-undo", new javax.swing.AbstractAction() {
            private static final long serialVersionUID = 1L;

            @Override
            public void actionPerformed(java.awt.event.ActionEvent e) {
                Ui.runSafe(panel, RolesPage.this::undo);
            }
        });
    }

    /** What can be done with what is picked. */
    ClusterMenu roleMenu() {
        ClusterMenu m = ClusterMenu.popup();
        List<Role> of = pickedRoles();
        if (of.size() > 1) {
            m.head(of.size() + " vai trò", "đang chọn");
            m.cluster(Theme.Cluster.ROLE);
            m.item("Bật", Icons::check, () -> flip(of, true));
            m.item("Tắt", Icons::minus, () -> flip(of, false));
            m.item("Bật hoặc tắt ở một số nhánh, API...", Icons::branch, () -> ui.roleScopeDialog(true, RoleScopes.Scope.BRANCH, null, null, of.stream().map(Role::name).toList()));
            m.cluster(Theme.Cluster.SEND);
            m.item("Kiểm tra phiên...", Icons::refresh, () -> RoleCheck.open(ui, this, of.stream().map(Role::name).toList()));
            m.cluster(Theme.Cluster.DANGER);
            m.item("Xóa " + of.size() + " vai trò", Icons::trash, "Delete", this::removePicked);
            return m;
        }
        RoleForm.Shown s = form.shown();
        if (s == null || shownId.isEmpty()) {
            return m.head("Chưa chọn vai trò nào", "");
        }
        Role r = s.role();
        m.head(s.crawl() ? Role.ORIGINAL_LABEL : r.name(), s.crawl() ? "dùng để so sánh" : RoleForm.word(r.tier()));
        m.cluster(Theme.Cluster.ROLE);
        m.item("Dán đăng nhập...", Icons::key, () -> RoleDialogs.paste(ui, this, s));
        m.item("Lấy từ API đã bắt...", Icons::api, () -> RoleDialogs.take(ui, this, s));
        if (!s.crawl()) {
            m.item("Bỏ token và cookie", Icons::minus, this::strip);
            m.item("Kiểm tra phiên...", Icons::refresh, () -> RoleCheck.open(ui, this, List.of(r.name())));
        }
        m.cluster(Theme.Cluster.ARRANGE);
        if (s.crawl()) {
            if (!r.rules().isEmpty()) {
                m.item(r.enabled() ? "Tắt, gửi như lúc bắt" : "Bật các dòng", Icons::sliders, "Space", this::flipCrawl);
            }
            m.item("Tạo vai trò giống tài khoản này", Icons::document, this::copyPicked);
            return m;
        }
        m.item(r.enabled() ? "Tắt" : "Bật", Icons::sliders, "Space", () -> flip(List.of(r), !r.enabled()));
        m.item("Bật hoặc tắt ở một số nhánh, API...", Icons::branch, () -> ui.roleScopeDialog(!r.enabled(), RoleScopes.Scope.BRANCH, null, null, List.of(r.name())));
        m.item("Sửa tên", Icons::edit, "F2", this::edit);
        m.item("Nhân bản", Icons::document, this::copyPicked);
        m.item("Đưa lên", Icons::arrowUp, "Alt+Lên", () -> move(-1));
        m.item("Đưa xuống", Icons::arrowDown, "Alt+Xuống", () -> move(1));
        m.cluster(Theme.Cluster.VIEW);
        m.item("So sánh với vai trò khác...", Icons::compare, () -> RoleDialogs.compare(ui, r.name()));
        m.cluster(Theme.Cluster.DANGER);
        m.item("Xóa", Icons::trash, "Delete", this::removePicked);
        return m;
    }

    ClusterMenu pageMenu() {
        ClusterMenu m = ClusterMenu.popup();
        List<Role> all = engine.roles().all();
        m.cluster(Theme.Cluster.ROLE);
        if (!all.isEmpty()) {
            m.item("Bật tất cả", Icons::check, () -> flip(all, true));
            m.item("Tắt tất cả", Icons::minus, () -> flip(all, false));
            m.item("Bật hoặc tắt ở một số nhánh, API...", Icons::branch, () -> ui.roleScopeDialog(false, RoleScopes.Scope.BRANCH, null, null, null));
        }
        m.cluster(Theme.Cluster.VIEW);
        m.item("So sánh hai vai trò...", Icons::compare, () -> RoleDialogs.compare(ui, null));
        m.cluster(Theme.Cluster.ARRANGE);
        m.item("Nạp 10 vai trò mẫu", Icons::bolt, this::template);
        m.item("Nạp từ file JSON...", Icons::folder, () -> RoleDialogs.importJson(ui, this));
        if (!all.isEmpty()) {
            m.item("Xuất ra file JSON...", Icons::export, () -> RoleDialogs.exportJson(ui));
        }
        if (!steps.isEmpty()) {
            m.item("Hoàn tác: " + Text.cut(steps.peek().what, 40), Icons::undo, "Ctrl+Z", this::undo);
        }
        return m;
    }
}
