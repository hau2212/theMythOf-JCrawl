package themythofcrawl.ui;

import java.awt.Rectangle;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

import javax.swing.JComponent;
import javax.swing.SwingUtilities;

import themythofcrawl.app.Engine;
import themythofcrawl.app.Resends;
import themythofcrawl.core.Hierarchy;
import themythofcrawl.core.ProxyGate;
import themythofcrawl.core.Resend;
import themythofcrawl.core.Text;
import themythofcrawl.model.ActionPolicy;
import themythofcrawl.model.ApiGroup;
import themythofcrawl.ui.GroupTable.Cell;
import themythofcrawl.ui.GroupTable.Column;
import themythofcrawl.ui.GroupTable.Line;
import themythofcrawl.ui.kit.BarButton;
import themythofcrawl.ui.theme.Theme;

/**
 * V_16.22: what is sent again in another way than the rest: single APIs, then branches and the rules of a version before that say so. The way of an
 * API goes before that of its branch. Every change can be taken back on the page. EDT.
 */
final class ResendList extends ListLine {
    private static final long serialVersionUID = 1L;
    static final String KEY = "resend_own";
    private static final String BRANCHES = "Nhánh và luật, dùng khi API không có cách riêng", API = "api:", RULE = "rule:";
    /** Nothing else is sent in another way than it was captured. */
    private static final List<String> ALL = List.of("POST", "PUT", "PATCH", "DELETE");
    private static final List<Column> COLUMNS = List.of(new Column("Method", 150, 76, 220), new Column("API, nhánh", 400, 160, 0), new Column("Cách gửi lại", 170, 120, 220),
            new Column("API tạo bản ghi mới", 250, 120, 0));

    private final transient MainPanel ui;
    private final transient Engine engine;
    private final transient SettingsPage page;

    ResendList(MainPanel ui, SettingsPage page) {
        super(page, "Cách gửi lại riêng", new BarButton("Thêm").glyph(Icons::plus).look(BarButton.Look.TINT, t -> t.accent),
                "Bỏ mọi cách gửi lại riêng", "Tìm API, nhánh", COLUMNS);
        this.ui = ui;
        this.engine = ui.engine;
        this.page = page;
        add.opens(() -> adds().menu());
        more.opens(() -> menu().menu());
        Ui.key(table.table, "ENTER", this::edit);
        Ui.key(table.table, "F2", this::edit);
        Ui.key(table.table, "DELETE", this::remove);
        Ui.onPopup(table.table, e -> Ui.runSafe(table.table, () -> rowMenu().menu().show(table.table, e.getX(), e.getY())));
        table.table.addMouseListener(new MouseAdapter() {
            @Override
            public void mouseClicked(MouseEvent e) {
                if (e.getClickCount() == 2 && SwingUtilities.isLeftMouseButton(e)) {
                    Ui.runSafe(table.table, ResendList.this::edit);
                }
            }
        });
    }

    /** The APIs that have something of their own: a way, or what makes a new object for them. */
    static List<ApiGroup> apis(Engine e) {
        return e.groups().stream().filter(g -> g.actionModeOverride() != null || !g.maker().isEmpty())
                .sorted(Comparator.comparing((ApiGroup g) -> Text.fold(g.branch())).thenComparing(ApiGroup::path).thenComparing(ApiGroup::method)).toList();
    }

    // ------------------------------------------------------------------ what is shown
    @Override
    public void fill() {
        List<ApiGroup> apis = apis(engine);
        List<ActionPolicy> rules = engine.resends().rules();
        List<Line> lines = new ArrayList<>();
        for (ApiGroup g : apis) {
            Resend way = g.actionModeOverride() == null ? null : Resend.of(g.actionModeOverride());
            ApiGroup maker = g.maker().isEmpty() ? null : engine.resends().chosen(g);
            String with = g.maker().isEmpty() ? "" : maker == null ? "Không còn trên cây" : Text.apiLabel(maker.gid()) + " " + maker.method() + " " + maker.path();
            if (found(Text.apiLabel(g.gid()) + " " + g.method() + " " + g.host() + g.path() + " " + g.branch() + " " + (way == null ? "" : way.label) + " " + with)) {
                lines.add(new Line(API + g.gid(), "", List.of(Cell.method(g.method()), new Cell(g.path(), null, GroupTable.Look.PATH, "", null, Text.apiLabel(g.gid()) + ", " + g.host() + "\n" + g.branch()),
                        way == null ? Cell.of("Như mọi API") : Cell.in(way.label, t -> t.accent), new Cell(with, g.maker().isEmpty() || maker != null ? null : t -> t.warning, GroupTable.Look.PLAIN, "", null, with.isEmpty() ? null : with)),
                        way == null ? null : way.says, null));
            }
        }
        for (ActionPolicy p : rules) {
            String b = Resends.branchOf(p), where = b.isEmpty() ? p.targetSummary() : b;
            List<String> ms = ProxyGate.ordered(p.methods());
            Resend way = Resend.of(p.replayMode());
            if (found(where + " " + p.name() + " " + way.label + " " + String.join(" ", ms))) {
                String also = p.stage().appliesToProxy() && p.proxyEffect() != ActionPolicy.ProxyEffect.PASS_NONE ? "\nLuật này cũng chặn: " + p.proxyEffect().label : "";
                boolean every = ms.isEmpty() || ms.containsAll(ALL);
                lines.add(new Line(RULE + p.id(), BRANCHES, List.of(ms.size() == 1 ? Cell.method(ms.get(0)) : new Cell(every ? "API thao tác" : String.join(", ", ms), null, GroupTable.Look.PLAIN, "", null, every ? String.join(", ", ALL) : null),
                        new Cell(where, null, GroupTable.Look.PLAIN, "", null, p.name() + also), Cell.in(way.label, t -> t.accent), Cell.of("")), way.says + also, null));
            }
        }
        int many = apis.size() + rules.size();
        show(lines, many, "dòng", many == 0 ? "Chưa có, mọi API thao tác theo cách ở trên. Thêm khi một API hay một nhánh cần gửi lại theo cách khác."
                : "Thắng cách ở trên. API có cách riêng thì không theo nhánh của nó.", new HashSet<>(rules.stream().filter(p -> !p.enabled()).map(p -> RULE + p.id()).toList()));
        more.setEnabled(many > 0);
    }

    // ------------------------------------------------------------------ what is picked
    List<ApiGroup> pickedApis() {
        Set<String> ids = new HashSet<>(table.pickedIds());
        return apis(engine).stream().filter(g -> ids.contains(API + g.gid())).toList();
    }

    List<ActionPolicy> pickedRules() {
        Set<String> ids = new HashSet<>(table.pickedIds());
        return engine.resends().rules().stream().filter(p -> ids.contains(RULE + p.id())).toList();
    }

    private static String some(List<ApiGroup> gs, List<ActionPolicy> ps) {
        int n = gs.size() + ps.size();
        if (n != 1) {
            return n + " dòng";
        }
        if (gs.size() == 1) {
            return Text.apiLabel(gs.get(0).gid());
        }
        String b = Resends.branchOf(ps.get(0));
        return b.isEmpty() ? "luật \"" + Text.cut(ps.get(0).name(), 60) + "\"" : "nhánh " + Text.cut(Hierarchy.leaf(b), 60);
    }

    // ------------------------------------------------------------------ what can be done
    private void did(String what, List<Resends.Change> of) {
        List<Resends.Change> l = of.stream().filter(c -> !c.none()).toList();
        if (l.isEmpty()) {
            fill();
            return;
        }
        List<Runnable> back = new ArrayList<>(l.stream().map(c -> ResendForm.back(ui, c)).toList());
        java.util.Collections.reverse(back);
        page.did(what, () -> back.forEach(Runnable::run));
    }

    void api(ApiGroup g) {
        ResendForm.open(ui, g, null, back -> {
            page.did("cách gửi lại của " + Text.apiLabel(g.gid()), back);
            pick(API + g.gid());
        });
    }

    void branch(String path, Resend way) {
        did("nhánh " + Text.cut(Hierarchy.leaf(path), 60) + " gửi lại kiểu \"" + way.label + "\"", List.of(engine.resends().branch(path, way.mode)));
        engine.resends().rules().stream().filter(p -> Hierarchy.same(Resends.branchOf(p), path)).findFirst().ifPresent(p -> pick(RULE + p.id()));
    }

    void turn(Resend way) {
        List<ApiGroup> gs = pickedApis();
        List<ActionPolicy> ps = pickedRules();
        List<Resends.Change> c = new ArrayList<>();
        if (!gs.isEmpty()) {
            c.add(engine.resends().set(gs, way.mode));
        }
        if (!ps.isEmpty()) {
            c.add(engine.resends().turn(ps, way.mode));
        }
        did(some(gs, ps) + " gửi lại kiểu \"" + way.label + "\"", c);
    }

    void remove() {
        List<ApiGroup> gs = pickedApis();
        List<ActionPolicy> ps = pickedRules();
        if (gs.size() + ps.size() > 0) {
            did("bỏ cách gửi lại riêng của " + some(gs, ps), List.of(engine.resends().remove(gs, ps)));
        }
    }

    void clear() {
        List<ApiGroup> gs = apis(engine);
        List<ActionPolicy> ps = engine.resends().rules();
        did("bỏ mọi cách gửi lại riêng", List.of(engine.resends().remove(gs, ps)));
    }

    /** The form for one API; for a rule the ways to choose from. */
    void edit() {
        List<ApiGroup> gs = pickedApis();
        if (gs.size() == 1 && pickedRules().isEmpty()) {
            api(gs.get(0));
        } else if (!table.pickedIds().isEmpty()) {
            Rectangle r = table.table.getCellRect(Math.max(0, table.table.getSelectedRow()), 2, true);
            rowMenu().menu().show(table.table, r.x, r.y + r.height);
        }
    }

    // ------------------------------------------------------------------ menus
    ClusterMenu adds() {
        ClusterMenu m = ClusterMenu.popup();
        m.item("Cho một API...", Icons::api, () -> ApiChoose.open(ui, "Chọn API", "API này sẽ có cách gửi lại riêng.", "Tiếp theo", null,
                g -> themythofcrawl.core.ActionEngine.isActionMethod(g.method()), this::api));
        m.note("Cho cả một nhánh, kể cả nhánh con");
        for (Resend r : Resend.values()) {
            m.item(r.label + "...", Icons::branch, () -> BranchPicker.open(ui, new BranchPicker.Ask("Nhánh nào gửi lại kiểu \"" + r.label + "\"", r.says, "Chọn nhánh"), p -> branch(p.path(), r)));
        }
        return m;
    }

    ClusterMenu rowMenu() {
        ClusterMenu m = ClusterMenu.popup();
        List<ApiGroup> gs = pickedApis();
        List<ActionPolicy> ps = pickedRules();
        int n = gs.size() + ps.size();
        if (n == 0) {
            return m.head("Chưa bôi dòng nào", "");
        }
        m.head(n == 1 ? some(gs, ps) : n + " dòng", gs.size() == 1 && n == 1 ? gs.get(0).method() + " " + Text.shortPath(gs.get(0).path(), 60) : n == 1 ? "" : "đang bôi");
        if (gs.size() == 1 && n == 1) {
            m.cluster(Theme.Cluster.VIEW);
            m.item("Sửa...", Icons::edit, "Enter", this::edit);
            m.item("Mở API", Icons::api, () -> ui.jumpToGroup(gs.get(0)));
        }
        m.cluster(Theme.Cluster.ARRANGE);
        m.note("Cách gửi lại");
        Set<Resend> now = new HashSet<>(gs.stream().map(g -> g.actionModeOverride() == null ? null : Resend.of(g.actionModeOverride())).toList());
        ps.forEach(p -> now.add(Resend.of(p.replayMode())));
        for (Resend r : Resend.values()) {
            m.pick(r.label, null, now.size() == 1 && now.contains(r), () -> turn(r));
        }
        m.cluster(Theme.Cluster.DANGER);
        m.item("Bỏ cách riêng", Icons::trash, "Delete", this::remove);
        return m;
    }

    ClusterMenu menu() {
        ClusterMenu m = ClusterMenu.popup();
        int n = apis(engine).size() + engine.resends().rules().size();
        m.cluster(Theme.Cluster.DANGER);
        if (n == 0) {
            m.off("Bỏ mọi cách riêng", Icons::trash, "chưa có");
        } else {
            m.item("Bỏ mọi cách riêng", Icons::trash, n + " dòng", this::clear);
        }
        return m;
    }

    /** "Khi gửi lại": the way of every API that has none of its own. */
    static final class Ways extends GateLines.Line {
        private static final long serialVersionUID = 1L;
        static final String KEY = "action_mode";
        final GateLines.Answers<Resend> answers;
        private final transient SettingsPage page;

        Ways(SettingsPage page) {
            this.page = page;
            answers = new GateLines.Answers<>(List.of(Resend.values()), r -> r.label, r -> r.says, r -> page.keep(page.setting(KEY), r.mode.name()));
            add(answers);
        }

        @Override
        public void fill() {
            answers.show(java.util.Arrays.stream(Resend.values()).filter(r -> r.mode.name().equals(String.valueOf(page.value(KEY)))).findFirst().orElse(Resend.RAW));
        }

        @Override
        public JComponent first() {
            return answers.first();
        }

        @Override
        public int high(int width, boolean place) {
            int h = answers.high(width, false);
            if (place) {
                answers.setBounds(0, 0, width, h);
                answers.high(width, true);
            }
            return h;
        }
    }
}
