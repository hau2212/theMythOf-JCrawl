package themythofcrawl.ui;

import java.awt.BorderLayout;
import java.awt.CardLayout;
import java.awt.Dimension;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.BooleanSupplier;

import javax.swing.BorderFactory;
import javax.swing.JButton;
import javax.swing.JComponent;
import javax.swing.JLabel;
import javax.swing.JPanel;

import themythofcrawl.app.Engine;
import themythofcrawl.core.Hierarchy;
import themythofcrawl.core.Text;
import themythofcrawl.model.ApiGroup;
import themythofcrawl.model.BranchRule;
import themythofcrawl.model.Role;
import themythofcrawl.model.RoleScopes;
import themythofcrawl.model.RoleScopes.Scope;
import themythofcrawl.ui.TickTable.Cell;
import themythofcrawl.ui.kit.FilterChip;
import themythofcrawl.ui.kit.LinkButton;
import themythofcrawl.ui.kit.ModernToggleSwitch;
import themythofcrawl.ui.kit.SearchField;
import themythofcrawl.ui.kit.SegmentedToggle;
import themythofcrawl.ui.kit.WrappedText;
import themythofcrawl.ui.theme.Theme;

/**
 * V_16.21 "Bật, tắt vai trò": which roles, on or off, and where: for every API, in some branches, for some APIs. Where a branch or an API already
 * goes its own way stands in its line and can be taken away there. Everything can be undone, the answers that were kept included. EDT.
 */
final class ScopeForm {
    private static final Scope[] WHERE = {Scope.GLOBAL, Scope.BRANCH, Scope.API};

    final JPanel panel = new JPanel(new BorderLayout(0, Theme.SPACE_3));
    final SegmentedToggle turn = new SegmentedToggle(SegmentedToggle.Option.of("Tắt", "JCrawl không gửi API bằng vai trò này nữa", t -> t.danger, null),
            SegmentedToggle.Option.of("Bật", "JCrawl gửi API bằng vai trò này", t -> t.success, null));
    final SegmentedToggle where = new SegmentedToggle("Mọi API", "Một số nhánh", "Một số API");
    final TickTable<String> roles = new TickTable<>("Vai trò", new String[] {"Vai trò", "Đang"}, new int[] {190, 60}, () -> told());
    final TickTable<String> branches = new TickTable<>("Nhánh", new String[] {"Nhánh", "API", "Đặt riêng"}, new int[] {400, 50, 190}, () -> told());
    final TickTable<Integer> apis = new TickTable<>("API", new String[] {"API", "Method", "Đường dẫn", "Nhánh", "Đặt riêng"}, new int[] {48, 74, 200, 180, 170}, () -> told());
    final SearchField find = new SearchField("Tìm nhánh", 16);
    final FilterChip own = new FilterChip("", t -> t.warning), picked = new FilterChip("", t -> t.accent);
    final ModernToggleSwitch now = new ModernToggleSwitch(true);
    final WrappedText everywhere = WrappedText.body(" ", 380);
    final LinkButton seeOwn = new LinkButton("Xem các chỗ đặt riêng", () -> see());
    final JButton go = Ui.solidPrimary("Tắt", null, () -> apply());
    private final JLabel nowSays = Ui.muted("Cả API đã bắt. Tắt đi thì chỉ API bắt sau này đổi");
    private final JPanel nowLine = Ui.flow(java.awt.FlowLayout.LEFT, now, nowSays);
    private final CardLayout cards = new CardLayout();
    private final JPanel right = new JPanel(cards);
    private final JPanel tools = new JPanel(new BorderLayout(Theme.SPACE_2, 0));
    private final MainPanel ui;
    private final Engine engine;
    private final List<ApiGroup> groups;
    private boolean onlyOwn, onlyPicked, busy, building = true;
    private String words = "";
    private Runnable done = () -> { };
    private java.util.function.BiConsumer<String, Boolean> say = (s, good) -> { };

    ScopeForm(MainPanel ui, boolean enable, Scope scope, List<String> branchesOn, List<ApiGroup> apisOn, List<String> names) {
        this.ui = ui;
        this.engine = ui.engine;
        groups = new ArrayList<>(engine.groups());
        groups.sort(Comparator.comparingInt(ApiGroup::gid));
        turn.setSelectedIndex(enable ? 1 : 0, false);
        where.setSelectedIndex(List.of(WHERE).indexOf(scope == null ? Scope.GLOBAL : scope), false);
        turn.onChange(i -> told());
        where.onChange(i -> turnTo());
        turn.setFixedHeight(Theme.CONTROL);
        where.setFixedHeight(Theme.CONTROL);
        now.getAccessibleContext().setAccessibleName("Áp dụng cho cả API đã bắt");
        now.onChange(on -> told());
        find.onChange(q -> rows());
        Ui.key(find, "DOWN", () -> table().table.requestFocusInWindow());
        own.setToolTipText("Chỉ xem chỗ đang bật, tắt vai trò theo cách riêng");
        own.addActionListener(Ui.safe(e -> {
            onlyOwn = !onlyOwn;
            rows();
        }));
        picked.setToolTipText("Chỉ xem dòng đang chọn");
        picked.addActionListener(Ui.safe(e -> {
            onlyPicked = !onlyPicked;
            rows();
        }));
        branches.tall(1, 28, this::free);
        apis.tall(1, 28, gid -> free(engine.group(gid)));
        build();
        List<TickTable.Row<String>> l = new ArrayList<>();
        for (Role r : engine.roles().all()) {
            l.add(new TickTable.Row<>(r.name(), true, List.of(Cell.of(r.name()), r.enabled() ? Cell.in("bật", t -> t.success) : Cell.in("tắt", t -> t.neutral))));
        }
        roles.show(l);
        roles.tick(names == null ? List.of() : names.stream().filter(n -> l.stream().anyMatch(r -> r.key().equals(n))).toList());
        branches.tick(branchesOn == null ? List.of() : branchesOn.stream().map(this::spelled).toList());
        apis.tick(apisOn == null ? List.of() : apisOn.stream().map(ApiGroup::gid).toList());
        building = false;
        turnTo();
    }

    /** The branch as it is written in the list. */
    private String spelled(String path) {
        return RoleScopes.branchCounts(groups).stream().map(Map.Entry::getKey).filter(p -> Hierarchy.same(p, path)).findFirst().orElse(Hierarchy.normalize(path));
    }

    private void build() {
        panel.setOpaque(false);
        JPanel top = Ui.flow(java.awt.FlowLayout.LEFT, turn, new JLabel("ở"), where);
        top.setBorder(BorderFactory.createEmptyBorder(0, -4, 0, 0));
        panel.add(top, BorderLayout.NORTH);
        JPanel left = new JPanel(new BorderLayout(0, Theme.SPACE_2));
        left.setOpaque(false);
        left.add(line(new JLabel("Vai trò")), BorderLayout.NORTH);
        left.add(MainPanel.scroll(roles.table), BorderLayout.CENTER);
        left.setPreferredSize(new Dimension(Theme.current().scaled(290), 10));
        JPanel all = new JPanel(new BorderLayout());
        all.setOpaque(false);
        SidePane.Stack s = new SidePane.Stack(Theme.SPACE_2);
        s.add(everywhere);
        JPanel link = Ui.flow(java.awt.FlowLayout.LEFT, seeOwn);
        link.setBorder(BorderFactory.createEmptyBorder(0, -4, 0, 0));
        s.add(link);
        all.add(s, BorderLayout.NORTH);
        right.setOpaque(false);
        right.add(all, Scope.GLOBAL.name());
        right.add(MainPanel.scroll(branches.table), Scope.BRANCH.name());
        right.add(MainPanel.scroll(apis.table), Scope.API.name());
        tools.setOpaque(false);
        JPanel chips = new JPanel(new java.awt.GridBagLayout());     // level with the field, whatever is shown
        chips.setOpaque(false);
        java.awt.GridBagConstraints c = new java.awt.GridBagConstraints();
        chips.add(picked, c);
        c.insets = new java.awt.Insets(0, Theme.SPACE_1, 0, 0);
        chips.add(own, c);
        tools.add(find, BorderLayout.CENTER);
        tools.add(chips, BorderLayout.EAST);
        JPanel place = new JPanel(new BorderLayout(0, Theme.SPACE_2));
        place.setOpaque(false);
        place.add(line(tools), BorderLayout.NORTH);
        place.add(right, BorderLayout.CENTER);
        JPanel both = new JPanel(new BorderLayout(Theme.SPACE_4, 0));
        both.setOpaque(false);
        both.add(left, BorderLayout.WEST);
        both.add(place, BorderLayout.CENTER);
        both.setPreferredSize(new Dimension(10, Theme.current().scaled(360)));
        both.setMinimumSize(new Dimension(10, Theme.current().scaled(150)));
        panel.add(both, BorderLayout.CENTER);
        nowLine.setBorder(BorderFactory.createEmptyBorder(0, -9, 0, 0));
        panel.add(nowLine, BorderLayout.SOUTH);
    }

    /** Both columns begin at the same height. */
    private static JComponent line(JComponent c) {
        JPanel p = new JPanel(new BorderLayout()) {
            private static final long serialVersionUID = 1L;

            @Override
            public Dimension getPreferredSize() {
                return new Dimension(super.getPreferredSize().width, Theme.current().scaled(Theme.CONTROL));
            }
        };
        p.setOpaque(false);
        p.add(c, BorderLayout.CENTER);
        return p;
    }

    // ------------------------------------------------------------------ what is shown
    Scope scope() {
        return WHERE[Math.max(0, where.selectedIndex())];
    }

    boolean enable() {
        return turn.selectedIndex() == 1;
    }

    private TickTable<?> table() {
        return scope() == Scope.API ? apis : branches;
    }

    private void turnTo() {
        cards.show(right, scope().name());
        find.setPlaceholder(scope() == Scope.API ? "Tìm API, đường dẫn, nhánh" : "Tìm nhánh");
        tools.setVisible(scope() != Scope.GLOBAL);
        nowLine.setVisible(scope() != Scope.API);
        onlyOwn = false;
        onlyPicked = false;
        rows();
    }

    /** "Tắt B1, bật B2, B3"; empty when nothing is set. */
    static String set(Map<String, Boolean> m) {
        List<String> off = m.entrySet().stream().filter(e -> !e.getValue()).map(Map.Entry::getKey).sorted().toList();
        List<String> on = m.entrySet().stream().filter(Map.Entry::getValue).map(Map.Entry::getKey).sorted().toList();
        return off.isEmpty() ? on.isEmpty() ? "" : "Bật " + String.join(", ", on) : "Tắt " + String.join(", ", off) + (on.isEmpty() ? "" : ", bật " + String.join(", ", on));
    }

    private static Cell own(Map<String, Boolean> m) {
        String s = m == null ? "" : set(m);
        return s.isEmpty() ? Cell.of("") : Cell.in(s, t -> t.warning).link("Bỏ");
    }

    private Map<String, Map<String, Boolean>> rules() {
        Map<String, Map<String, Boolean>> m = new LinkedHashMap<>();
        for (BranchRule r : engine.branchRules()) {
            if (!r.roles().isEmpty()) {
                m.put(r.prefix(), r.roles());
            }
        }
        return m;
    }

    private void rows() {
        String[] q = Text.fold(Text.nz(find.getText()).trim()).split("\\s+");
        Map<String, Map<String, Boolean>> rules = rules();
        int mine;
        if (scope() == Scope.API) {
            Set<Integer> on = apis.ticked();
            onlyPicked &= !on.isEmpty();
            mine = (int) groups.stream().filter(g -> !g.roleOverrides().isEmpty()).count();
            onlyOwn &= mine > 0;
            List<TickTable.Row<Integer>> l = new ArrayList<>();
            for (ApiGroup g : groups) {
                String path = Text.stripQuery(g.shownPath());
                if (onlyPicked && !on.contains(g.gid()) || onlyOwn && g.roleOverrides().isEmpty() || !fits(q, Text.apiLabel(g.gid()) + " " + g.method() + " " + path + " " + g.branch())) {
                    continue;
                }
                l.add(new TickTable.Row<>(g.gid(), true, List.of(Cell.of(String.valueOf(g.gid())), Cell.chip(g.method(), t -> t.method(g.method())), Cell.mono(path), Cell.of(g.branch()), own(g.roleOverrides()))));
            }
            apis.show(l);
        } else {
            Set<String> on = branches.ticked();
            onlyPicked &= !on.isEmpty();
            mine = rules.size();
            onlyOwn &= mine > 0;
            Map<String, Integer> all = new LinkedHashMap<>();
            RoleScopes.branchCounts(groups).forEach(e -> all.put(e.getKey(), e.getValue()));
            Set<String> known = new HashSet<>();
            all.keySet().forEach(p -> known.add(Hierarchy.key(p)));
            List<String> more = new ArrayList<>(on);                                                  // those without an API as well
            rules.keySet().forEach(more::add);
            engine.branches().forEach(b -> more.addAll(Hierarchy.levels(b.name())));
            for (String p : more) {
                if (known.add(Hierarchy.key(p))) {
                    all.put(p, 0);
                }
            }
            List<String> order = new ArrayList<>(all.keySet());
            order.sort(Comparator.comparing(Hierarchy::key));
            List<TickTable.Row<String>> l = new ArrayList<>();
            Map<String, Map<String, Boolean>> set = new HashMap<>();
            rules.forEach((p, m) -> set.put(Hierarchy.key(p), m));
            for (String p : order) {
                Map<String, Boolean> its = set.get(Hierarchy.key(p));
                if (onlyPicked && !on.contains(p) || onlyOwn && its == null || !fits(q, p)) {
                    continue;
                }
                l.add(new TickTable.Row<>(p, true, List.of(Cell.of(p), Cell.of(String.valueOf(all.get(p))), own(its))));
            }
            branches.show(l);
        }
        own.set("Đặt riêng", String.valueOf(mine), onlyOwn);
        own.setVisible(mine > 0);
        told();
    }

    private static boolean fits(String[] words, String of) {
        String s = Text.fold(of);
        for (String w : words) {
            if (!s.contains(w)) {
                return false;
            }
        }
        return true;
    }

    /** What is set for a branch or an API on its own. */
    private int[] ownCount() {
        return new int[] {rules().size(), (int) groups.stream().filter(g -> !g.roleOverrides().isEmpty()).count()};
    }

    private void see() {
        boolean api = ownCount()[0] == 0;
        where.setSelectedIndex(api ? 2 : 1, true);
        onlyOwn = true;
        rows();
    }

    // ------------------------------------------------------------------ what it would do
    List<?> targets() {
        if (scope() == Scope.API) {
            Set<Integer> on = apis.ticked();
            return groups.stream().filter(g -> on.contains(g.gid())).toList();
        }
        return scope() == Scope.BRANCH ? RoleScopes.needed(engine.roles().all(), engine.branchRules(), roles.ticked(), enable(), branches.ticked()) : List.of();
    }

    boolean existing() {
        return scope() == Scope.API || now.isOn();
    }

    private void told() {
        if (building || go == null) {
            return;
        }
        List<String> who = new ArrayList<>(roles.ticked());
        List<?> to = targets();
        int[] mine = ownCount();
        everywhere.setText("Đổi cho mọi API, cả API bắt sau này." + (mine[0] + mine[1] == 0 ? "" : " Riêng " + (mine[0] > 0 ? mine[0] + " nhánh" : "") + (mine[0] > 0 && mine[1] > 0 ? " và " : "")
                + (mine[1] > 0 ? mine[1] + " API" : "") + " đang đặt riêng thì giữ cách của mình."));
        seeOwn.setVisible(mine[0] + mine[1] > 0);
        int n = scope() == Scope.API ? apis.ticked().size() : branches.ticked().size();
        picked.set("Đang chọn", String.valueOf(n), onlyPicked);
        picked.setVisible(n > 0);
        String verb = enable() ? "Bật" : "Tắt";
        boolean some = scope() == Scope.GLOBAL || !to.isEmpty();
        go.setEnabled(!who.isEmpty() && some && !busy);
        String at = scope() == Scope.GLOBAL || n == 0 ? "" : scope() == Scope.BRANCH ? " ở " + n + " nhánh" : " cho " + n + " API";
        go.setText(who.isEmpty() ? verb + " vai trò" : verb + " " + (who.size() == 1 ? Text.cut(who.get(0), 24) : who.size() + " vai trò") + at);
        if (who.isEmpty() || !some) {
            say(who.isEmpty() ? "Chọn vai trò ở bên trái" : "Chọn " + (scope() == Scope.API ? "API" : "nhánh") + " ở bên phải", false);
        } else if (!existing()) {
            say("API đã bắt giữ nguyên, chỉ API bắt sau này đổi", true);
        } else {
            RoleScopes.Preview p = RoleScopes.preview(engine.roles().all(), groups, engine.branchRules(), who, enable(), scope(), to);
            say(p.changed() == 0 ? "Không API đã bắt nào đổi" : HistoryPane.number(p.changed()) + " API đã bắt sẽ đổi"
                    + (p.added() > 0 ? ", thêm " + HistoryPane.number(p.added()) + " dòng vai trò chưa gửi" : "")
                    + (p.removed() > 0 ? ", bỏ " + HistoryPane.number(p.removed()) + " dòng vai trò" + (p.answered() > 0 ? " (" + HistoryPane.number(p.answered()) + " dòng đã có kết quả, hoàn tác được)" : "") : ""), true);
        }
    }

    private void say(String s, boolean good) {
        words = s;
        say.accept(s, good);
    }

    String words() {
        return words;
    }

    // ------------------------------------------------------------------ doing it
    void apply() {
        List<String> who = new ArrayList<>(roles.ticked());
        List<?> to = targets();
        if (who.isEmpty() || scope() != Scope.GLOBAL && to.isEmpty()) {
            return;
        }
        int picked = scope() == Scope.API ? apis.ticked().size() : branches.ticked().size();
        String what = (enable() ? "bật " : "tắt ") + (who.size() == 1 ? who.get(0) : who.size() + " vai trò")
                + (scope() == Scope.GLOBAL ? " cho mọi API" : scope() == Scope.BRANCH ? " ở " + picked + " nhánh" : " cho " + picked + " API");
        boolean on = enable(), all = existing();
        Scope at = scope();
        work(what, true, () -> engine.applyRoleScope(who, on, at, to, all));
    }

    /** Not on the EDT: a large workspace takes its time. What was done can be taken back. */
    private void work(String what, boolean closes, java.util.function.IntSupplier run) {
        busy = true;
        told();
        BooleanSupplier[] back = {null};
        ui.background("list-role-scope", () -> {
            try {
                back[0] = engine.rolesBack();
                return run.getAsInt();
            } catch (RuntimeException e) {
                engine.log("Không " + what + " được: " + e, null);
                return -1;
            }
        }, n -> {
            busy = false;
            ui.roles.reload();
            if (n < 0) {
                told();
                say("Không " + what + " được. Xem Nhật ký để biết lý do.", false);
                return;
            }
            if (closes) {
                done.run();
            } else {
                rows();
            }
            ui.toastPane.showUndoToast("Đã " + what + (n > 0 ? ", " + HistoryPane.number(n) + " API đã bắt đổi theo" : ""), "Hoàn tác", () -> back(back[0]));
        });
    }

    private void back(BooleanSupplier way) {
        ui.background("list-role-scope", way::getAsBoolean, ok -> {
            ui.roles.reload();
            rows();
            ui.flash(ok ? "Đã trả vai trò về như trước" : "Không hoàn tác được: workspace hoặc tên vai trò đã đổi");
        });
    }

    /** The branch goes the way of all others again. */
    void free(String branch) {
        boolean all = now.isOn();
        work("bỏ phần đặt riêng của nhánh " + Text.cut(branch, 50), false, () -> engine.removeBranchRule(branch, all));
    }

    void free(ApiGroup g) {
        if (g != null) {
            work("bỏ phần đặt riêng của " + Text.apiLabel(g.gid()), false, () -> {
                engine.clearOverrides(g);
                return 0;
            });
        }
    }

    boolean busy() {
        return busy;
    }

    static void open(MainPanel ui, boolean enable, Scope scope, List<String> branches, List<ApiGroup> apis, List<String> names) {
        ScopeForm form = new ScopeForm(ui, enable, scope, branches, apis, names);
        DialogFrame f = new DialogFrame(ui, "Bật, tắt vai trò", "Vai trò đang tắt thì JCrawl không gửi API bằng vai trò đó. Đặt cho một API thắng đặt cho nhánh, nhánh con thắng nhánh cha.", 940).shrinks();
        f.fill(form.panel, 0);
        form.done = f::close;
        form.say = (s, good) -> f.say(s, t -> good ? t.neutral : t.warning);
        f.right(f.closeButton("Đóng"), form.go);
        form.told();
        f.show();
    }
}
