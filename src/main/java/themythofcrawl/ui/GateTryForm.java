package themythofcrawl.ui;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Set;

import themythofcrawl.app.GateRules;
import themythofcrawl.core.ActionEngine;
import themythofcrawl.core.DataProtection;
import themythofcrawl.core.Hierarchy;
import themythofcrawl.core.ProxyGate;
import themythofcrawl.core.Text;
import themythofcrawl.model.ActionPolicy.ProxyEffect;
import themythofcrawl.model.ApiGroup;
import themythofcrawl.ui.GroupTable.Cell;
import themythofcrawl.ui.GroupTable.Column;
import themythofcrawl.ui.GroupTable.Line;
import themythofcrawl.ui.GroupTable.Look;
import themythofcrawl.ui.kit.BarButton;
import themythofcrawl.ui.theme.Theme;

/** V_16.22 "Thử với mọi API đã bắt": what would become of each when it is called again in the branch it is in. Nothing is sent. EDT. */
final class GateTryForm extends GateBoard {
    private static final List<Column> COLUMNS = List.of(new Column("API", 56, 48, 80), new Column("Method", 76, 66, 90), new Column("Đường dẫn", 330, 140, 0),
            new Column("Nhánh", 200, 90, 0), new Column("Khi đi qua Proxy", 160, 110, 200), new Column("Vì", 160, 90, 260), new Column("Cách gửi lại", 130, 90, 190));
    final BarButton branch = new BarButton("Mọi nhánh").glyph(Icons::folder);
    /** Only APIs in here; null = all. */
    private String in;
    private int turn;
    private boolean busy;

    static void open(MainPanel ui) {
        GateTryForm f = new GateTryForm(ui);
        f.follow();
        f.frame("Thử thiết lập chặn", "Mỗi API đã bắt sẽ ra sao nếu trình duyệt gọi lại. Chỉ xem trước, không gửi gì tới site.").show();
    }

    GateTryForm(MainPanel ui) {
        super(ui, "API và kết quả thử", "Chưa bắt API nào", "Crawl một lúc rồi mở lại để xem API nào sẽ bị giữ.", COLUMNS);
        branch.opens(() -> {
            ClusterMenu m = ClusterMenu.popup();
            String now = engine.activeBranch().name();
            m.pick("Mọi nhánh", null, in == null, () -> in(null));
            if (!Text.blank(now)) {
                m.pick("Nhánh đang crawl", Text.cut(now, 40), Hierarchy.same(now, in), () -> in(now));
            }
            m.item("Nhánh khác...", Icons::folder, () -> BranchPicker.open(ui, new BranchPicker.Ask("Xem API của nhánh nào", "Tính cả các nhánh con.", "Chọn nhánh"), p -> in(p.path())));
            return m.menu();
        });
        bar.left(branch);
        Ui.onDoubleClick(table.table, this::go);
        Ui.key(table.table, "ENTER", this::go);
    }

    void in(String path) {
        in = path;
        branch.setText(path == null ? "Mọi nhánh" : Text.cut(path, 40));
        read();
    }

    @Override
    void read() {
        int mine = ++turn;
        String only = in;
        busy = true;
        ui.background("dialog-try", () -> look(engine.groups().stream().filter(g -> only == null || Hierarchy.matchesPrefix(g.branch(), only)).toList()), l -> {
            if (mine == turn && !over()) {
                busy = false;
                show(l);
            }
        });
    }

    /** Not on the EDT with many APIs. */
    List<Row> look(List<ApiGroup> of) {
        List<Row> out = new ArrayList<>();
        java.util.Map<String, Integer> no = new java.util.HashMap<>();
        GateList.rules(engine).forEach(p -> no.put(p.id(), no.size() + 1));
        for (ApiGroup g : of) {
            GateRules.Look l = engine.gate().look(g.method(), g.host(), g.path(), g.branch());
            boolean through = l.rule() == null || l.file() || !l.effect().isBlock();
            ProxyEffect e = through ? ProxyEffect.PASS_NONE : l.effect();
            String by = l.rule() == null ? l.passedBy() == null ? "không luật nào khớp" : "thiết lập chung bỏ qua"
                    : ProxyGate.ID.equals(l.rule().id()) ? "thiết lập chung" : "luật " + no.getOrDefault(l.rule().id(), 0) + (l.file() ? ", file tĩnh" : "");
            String tip = l.rule() == null ? l.passedBy() : l.rule().name();
            String will = through ? "Đi thẳng" : e.label, resend = DataProtection.Resend.of(engine.effectiveActionMode(g)).label;
            out.add(new Row(Kind.of(e), ActionEngine.isDestructiveOrMutating(g.method(), g.path()),
                    Text.fold(Text.apiLabel(g.gid()) + " " + g.method() + " " + g.host() + g.path() + " " + g.branch() + " " + will + " " + by + " " + Text.nz(tip)).toLowerCase(Locale.ROOT),
                    new Line(String.valueOf(g.gid()), "", List.of(Cell.of(String.valueOf(g.gid())).by((long) g.gid()), Cell.method(g.method()),
                            new Cell(g.path(), null, Look.PATH, "", null, g.host() + g.path()), Cell.of(g.branch()), new Cell(will, t -> GateWords.tone(t, e), Look.DOT, "", null, null),
                            new Cell(by, null, Look.PLAIN, "", null, tip), Cell.of(resend)), null)));
        }
        return out;
    }

    @Override
    String says(int shown, int all) {
        return busy ? "Đang thử..." : shown == all ? HistoryPane.number(all) + " API" : HistoryPane.number(shown) + " trong " + HistoryPane.number(all) + " API";
    }

    List<ApiGroup> picks() {
        Set<String> ids = ids(table);
        return engine.groups().stream().filter(g -> ids.contains(String.valueOf(g.gid()))).toList();
    }

    @Override
    GateRules.Change now(ProxyEffect e) {
        return engine.gate().apis(picks(), e);
    }

    @Override
    void lines(ClusterMenu m) {
        List<ApiGroup> l = picks();
        if (l.size() != 1) {
            m.head(l.size() + " API", "đang bôi");
            return;
        }
        ApiGroup g = l.get(0);
        m.head(Text.apiLabel(g.gid()), g.method() + " " + Text.shortPath(g.path(), 60));
        m.cluster(Theme.Cluster.VIEW);
        m.item("Mở API", Icons::api, "Enter", this::go);
        m.item("Soạn request...", Icons::edit, () -> ComposerForm.open(panel, engine, g, null, () -> { }));
    }

    private void go() {
        List<ApiGroup> l = picks();
        if (l.size() == 1) {
            ui.jumpToGroup(l.get(0));
        }
    }
}
