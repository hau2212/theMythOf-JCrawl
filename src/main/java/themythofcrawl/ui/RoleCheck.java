package themythofcrawl.ui;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.Deque;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;

import javax.swing.JButton;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.SwingUtilities;

import themythofcrawl.app.Engine;
import themythofcrawl.core.LoginLook;
import themythofcrawl.core.Text;
import themythofcrawl.model.ApiGroup;
import themythofcrawl.model.HeaderRule;
import themythofcrawl.model.Role;
import themythofcrawl.model.RuleMode;
import themythofcrawl.ui.TickTable.Cell;
import themythofcrawl.ui.kit.LinkButton;
import themythofcrawl.ui.theme.Theme;

/**
 * V_16.21 "Kiểm tra phiên": sends one API with the login of each role and says which no longer works. It goes once without any login as well:
 * an API that answers to everybody says nothing about a session. EDT.
 */
final class RoleCheck {
    /** The line without a login. */
    static final String NOBODY = "\u0000";
    private static final Pattern WHO = Pattern.compile("(?i)/(me|my|profile|account|accounts|userinfo|user-info|whoami|session|current|currentuser|current-user|self|identity|permissions|menu|menus)(/|$|\\?)");

    final TickTable<String> table = new TickTable<>("Vai trò để kiểm tra phiên", new String[] {"Vai trò", "Đăng nhập bằng", "Hạn trong token", "Site trả lời"}, new int[] {230, 200, 130, 220}, () -> told());
    final javax.swing.JLabel api = Ui.bold(" ");
    final JButton go = Ui.solidSend("Gửi", null, () -> start());
    final JButton stop = Ui.secondaryBtn("Dừng", Icons::stop, () -> stop());
    private final MainPanel ui;
    private final RolesPage page;
    private final Map<String, Role> roles = new LinkedHashMap<>();
    private final Map<String, Engine.ProbeResult> said = new LinkedHashMap<>();
    private final Deque<String> left = new ArrayDeque<>();
    private DialogFrame frame;
    private ApiGroup sample;
    private boolean running, gone;
    private int all;

    RoleCheck(MainPanel ui, RolesPage page, List<String> names) {
        this.ui = ui;
        this.page = page;
        List<HeaderRule> off = new ArrayList<>(List.of(new HeaderRule("Authorization", "", RuleMode.REMOVE), new HeaderRule("Cookie", "", RuleMode.REMOVE)));
        for (String s : List.of("X-Auth-Token", "X-Access-Token", "X-Api-Key")) {
            off.add(new HeaderRule(s, "", RuleMode.REMOVE));
        }
        roles.put(NOBODY, new Role("Không đăng nhập", true, off, Role.Tier.GUEST));
        List<String> on = new ArrayList<>(List.of(NOBODY));
        for (Role r : ui.engine.roles().all()) {
            roles.putIfAbsent(r.name(), r);
            if (names != null ? names.contains(r.name()) : r.enabled() && LoginLook.logsIn(r.rules())) {
                on.add(r.name());
            }
        }
        sample = best(ui.engine.groups());
        rows();
        table.tick(on);
        stop.setVisible(false);
    }

    /** The API that tells best whether somebody is logged in: reads only, answered well, and is about the account itself. */
    static ApiGroup best(List<ApiGroup> all) {
        return all.stream().filter(g -> "GET".equalsIgnoreCase(g.method()) && !g.bare() && g.origRequest() != null && ok(g))
                .min(Comparator.comparing((ApiGroup g) -> !WHO.matcher(Text.stripQuery(g.path())).find()).thenComparing(g -> file(g.path())).thenComparing(g -> g.path().length()).thenComparing(ApiGroup::gid)).orElse(null);
    }

    private static boolean ok(ApiGroup g) {
        Integer s = g.origResult().status();
        return s != null && s >= 200 && s < 300;
    }

    private static boolean file(String path) {
        return Text.stripQuery(path).matches("(?i).*\\.(js|css|png|jpe?g|gif|svg|ico|woff2?|ttf|map|html?)$");
    }

    private void rows() {
        List<TickTable.Row<String>> l = new ArrayList<>();
        long now = System.currentTimeMillis();
        for (Map.Entry<String, Role> e : roles.entrySet()) {
            Role r = e.getValue();
            boolean nobody = e.getKey().equals(NOBODY);
            LoginLook.Session s = LoginLook.session(r.rules(), now);
            Engine.ProbeResult p = said.get(e.getKey());
            Cell answer = p == null ? Cell.of(left.contains(e.getKey()) ? running && e.getKey().equals(left.peek()) ? "Đang gửi..." : "Chờ gửi" : "")
                    : Cell.chip(RoleDialogs.said(p) + (p.elapsedMs() > 0 && p.error() == null ? ", " + p.elapsedMs() + " ms" : ""), nobody ? p.alive() ? t -> t.warning : t -> t.neutral
                            : p.alive() ? t -> t.success : p.dead() ? t -> t.danger : t -> t.warning);
            l.add(new TickTable.Row<>(e.getKey(), true, List.of(Cell.of(r.name()), Cell.of(nobody ? "để đối chứng" : r.rules().isEmpty() ? "như tài khoản crawl" : LoginLook.with(r.rules())),
                    nobody || s.state() == LoginLook.State.NONE ? Cell.of("") : Cell.chip(s.words(), RolesPage.tone(s.state())), answer)));
        }
        table.show(l);
    }

    void told() {
        if (go == null || api == null) {
            return;                                                 // while it is being built
        }
        int n = table.ticked().size();
        go.setText(n == 0 ? "Gửi" : "Gửi " + n + " request");
        go.setEnabled(n > 0 && sample != null && !running);
        api.setText(sample == null ? "Chưa có API GET nào trả về 200" : "GET " + Text.shortPath(sample.path(), 80));
        api.setToolTipText(sample == null ? null : sample.service().host() + sample.path());
    }

    void start() {
        if (running || sample == null || !SiteSend.ok(ui.root(), List.of(sample), table.ticked().size())) {
            return;
        }
        Set<String> on = table.ticked();
        left.clear();
        roles.keySet().stream().filter(on::contains).forEach(left::add);
        left.forEach(said::remove);
        all = left.size();
        running = true;
        stop.setVisible(true);
        next();
    }

    private void next() {
        told();
        if (left.isEmpty() || gone) {
            running = false;
            stop.setVisible(false);
            told();
            rows();
            if (!gone) {
                verdict();
            }
            return;
        }
        String id = left.peek();
        rows();
        say("Đang gửi " + (all - left.size() + 1) + " trong " + all + " request...", null);
        Role r = roles.get(id);
        ui.engine.probeRoleAsync(sample, r, p -> SwingUtilities.invokeLater(() -> {
            said.put(id, p);
            if (!id.equals(NOBODY)) {
                page.tried(r, p);
            }
            left.remove(id);
            next();
        }));
    }

    void stop() {
        String now = left.peek();
        left.clear();
        if (now != null) {
            left.add(now);                                          // that one is on its way
        }
    }

    private void say(String s, java.util.function.Function<Theme, Theme.Token> tone) {
        if (frame != null) {
            frame.say(s, tone);
        }
        words = s;
    }

    private String words = "";

    String words() {
        return words;
    }

    private void verdict() {
        List<String> dead = said.entrySet().stream().filter(e -> !e.getKey().equals(NOBODY) && RolesPage.gone(e.getValue())).map(e -> roles.get(e.getKey()).name()).toList();
        long lost = said.values().stream().filter(p -> p.error() != null || p.status() == null).count();
        Engine.ProbeResult none = said.get(NOBODY);
        if (none != null && none.alive()) {
            say("API này trả lời cả khi không đăng nhập nên không cho biết phiên còn hay hết. Hãy chọn API khác.", t -> t.warning);
        } else if (lost > 0) {
            say(lost + " request không tới được site. Kiểm tra mạng, VPN rồi gửi lại.", t -> t.danger);
        } else if (dead.isEmpty()) {
            say("Các vai trò vừa thử đều còn dùng được.", t -> t.success);
        } else {
            say((dead.size() > 4 ? dead.size() + " vai trò" : String.join(", ", dead)) + " cần đăng nhập lại. Mở vai trò rồi bấm Dán đăng nhập.", t -> t.danger);
        }
    }

    // ------------------------------------------------------------------ the window
    static void open(MainPanel ui, RolesPage page, List<String> names) {
        RoleCheck c = new RoleCheck(ui, page, names);
        DialogFrame f = new DialogFrame(ui, "Kiểm tra phiên", "Gửi cùng một API bằng đăng nhập của từng vai trò để xem token, cookie nào không còn dùng được.", 860);
        c.frame = f;
        LinkButton other = new LinkButton("Chọn API khác...", () -> ApiChoose.open(ui, "Chọn API để kiểm tra", "API GET cần đăng nhập mới gọi được, ví dụ thông tin tài khoản", "Dùng API này", c.sample, g -> {
            c.sample = g;
            c.said.clear();
            c.rows();
            c.told();
        }));
        JPanel line = Ui.flow(java.awt.FlowLayout.LEFT, new javax.swing.JLabel("Gửi"), c.api, other);
        line.setOpaque(false);
        f.add(line);
        JScrollPane s = MainPanel.scroll(c.table.table);
        s.setPreferredSize(new java.awt.Dimension(10, Theme.current().scaled(Math.min(420, 60 + 30 * c.roles.size()))));
        f.fill(s, 0);
        f.left(c.stop);
        f.right(f.closeButton("Đóng"), c.go);
        f.onClose(() -> {
            c.gone = true;
            c.stop();
        });
        if (c.sample == null) {
            f.wrong("Bắt ít nhất một API GET trả về 200 rồi mới kiểm tra được.");
        }
        c.told();
        f.show();
    }

    boolean running() {
        return running;
    }

    ApiGroup sample() {
        return sample;
    }
}
